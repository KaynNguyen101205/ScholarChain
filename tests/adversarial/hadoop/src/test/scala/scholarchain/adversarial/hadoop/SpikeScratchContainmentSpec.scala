package scholarchain.adversarial.hadoop

import java.nio.file.{Files, LinkOption, Path}

import org.apache.hadoop.security.UserGroupInformation
import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop.spike.{LocalJobSpike, SpikeOutcome, SpikeTokenMapper}

import AdversarialHadoopSupport._

// Finding F1: a real spike job must keep its Hadoop scratch files in its own work directory. Every
// check reads the filesystem, and none reads a configuration value: the real-job tests read it
// after a real job, and the two fabricated-layout tests read a layout built by fabricatedScratch.
//
// Hand derivation of the attempts: one input file gives one split, so one map attempt, and the job
// has two reducers. Each task runs once, so a job job_local<n>_<s> leaves exactly
// attempt_local<n>_<s>_m_000000_0, _r_000000_0 and _r_000001_0.
//
// What this does not catch: hadoop.tmp.dir and mapreduce.cluster.temp.dir leave no observable file
// in this job, because the local and staging paths are set on their own and nothing here creates
// a cluster-temp directory. Removing only those two settings passes, so nothing asserts on them.
class SpikeScratchContainmentSpec extends AnyFunSuite {

  private def isRealDirectory(path: Path): Boolean =
    Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)

  // Every root walked here lies in a work directory's hadoop-tmp, where the local runner's cleanup
  // can delete entries after the job's terminal state. Such a vanish is counted and left out (4J-0
  // G-3); any other error is rethrown.
  private def directoriesBelow(root: Path): Vector[Path] =
    VanishTolerance.walkTolerant(root, VanishTolerance.vanishableRootOf(root)).directories

  // A job's staging directory is named exactly <Hadoop user><local ID>. A suffix match is not enough:
  // it would accept another job's <user><other digits><ID>, and a real ID ending in a fake one.
  private def stagingParentName(localId: String): String =
    UserGroupInformation.getCurrentUser.getShortUserName + localId

  // Everything wrong with one work directory, as read from the filesystem. Empty means contained.
  private def scratchFindings(workDir: Path, jobId: String): Vector[String] = {
    val hadoopTmp = workDir.resolve("hadoop-tmp")
    val local = hadoopTmp.resolve("local")
    val staging = hadoopTmp.resolve("staging")
    val missing = Vector(hadoopTmp, local, staging)
      .filterNot(isRealDirectory)
      .map(path => s"$path is not a real directory")
    if (missing.nonEmpty) missing
    else {
      val localId = jobId.stripPrefix("job_local").takeWhile(_ != '_')
      val attemptStem = "attempt_" + jobId.stripPrefix("job_")
      val attempts = directoriesBelow(local).filter(_.getFileName.toString.startsWith(attemptStem))
      val expected = Set("_m_000000_0", "_r_000000_0", "_r_000001_0").map(attemptStem + _)
      val observed = attempts.map(_.getFileName.toString).toSet
      val wrongAttempts =
        Option.when(observed != expected)(s"attempts below $local: $observed, expected $expected")
      val wrongParents = attempts
        .filterNot(_.getParent.getFileName.toString == jobId)
        .map(attempt => s"$attempt is not in a directory named $jobId")
      val stagingMarkers = directoriesBelow(staging).filter { directory =>
        directory.getFileName.toString == ".staging" &&
        directory.getParent.getFileName.toString == stagingParentName(localId)
      }
      val noStaging =
        Option.when(stagingMarkers.isEmpty)(s"no .staging directory for $localId below $staging")
      wrongAttempts.toVector ++ wrongParents ++ noStaging.toVector
    }
  }

  private lazy val workDir: Path = freshWorkDir("scratch-containment")
  private lazy val outcome: SpikeOutcome =
    LocalJobSpike.run(
      workDir,
      LocalJobSpike.InputLines,
      classOf[SpikeTokenMapper],
      LocalJobSpike.DefaultDeadline
    )

  // The layout of a finished job, built by hand so a test can fix its IDs. No job runs here.
  private def fabricatedScratch(label: String, attemptsId: String, stagingId: String): Path = {
    val hadoopTmp = Files.createDirectories(freshWorkDir(label)).resolve("hadoop-tmp")
    val jobCache = hadoopTmp
      .resolve("local")
      .resolve("localRunner")
      .resolve("user")
      .resolve("jobcache")
      .resolve(s"job_local${attemptsId}_0001")
    Vector("m_000000_0", "r_000000_0", "r_000001_0").foreach { task =>
      Files.createDirectories(jobCache.resolve(s"attempt_local${attemptsId}_0001_$task"))
    }
    Files.createDirectories(
      hadoopTmp.resolve("staging").resolve(stagingParentName(stagingId)).resolve(".staging")
    )
    hadoopTmp.getParent
  }

  test("a real job leaves its local and staging scratch in hadoop-tmp, in its work directory") {
    assert(outcome.succeeded, outcome)
    assertResult(Vector.empty)(LocalJobSpike.verify(outcome))
    assertResult(Vector.empty)(scratchFindings(workDir, outcome.jobId))
  }

  test("the attempt material below hadoop-tmp/local is this job's map and two reduce attempts") {
    val stem = "attempt_" + outcome.jobId.stripPrefix("job_")
    val attempts = directoriesBelow(workDir.resolve("hadoop-tmp").resolve("local"))
      .map(_.getFileName.toString)
      .filter(_.startsWith("attempt_"))
    assertResult(Vector(s"${stem}_m_000000_0", s"${stem}_r_000000_0", s"${stem}_r_000001_0"))(
      attempts.sorted
    )
  }

  // The controls below keep the check from passing by being empty. Each one gives it a directory
  // whose scratch is absent, belongs to another job, or is reached by leaving the work directory.

  test("the check reports a work directory that holds no scratch") {
    val empty = Files.createDirectories(freshWorkDir("scratch-control-empty"))
    val findings = scratchFindings(empty, outcome.jobId)
    assertResult(3, findings)(findings.size)
  }

  // A real local ID holds only digits, so this ID cannot equal or end any real one.
  test("the check reports scratch that belongs to a different job") {
    assert(outcome.succeeded, outcome)
    val findings = scratchFindings(workDir, "job_localother_0001")
    assertResult(2, findings)(findings.size)
    assert(findings.exists(_.contains("attempts below")), findings)
    assert(findings.exists(_.contains("no .staging directory")), findings)
  }

  // Finding N1: with a suffix match, a real ID ending in the other ID's digits hid the difference.
  test("the check reports a different job even when the real ID ends in that job's digits") {
    val realId = "925053961"
    val scratch = fabricatedScratch("scratch-control-suffix", realId, realId)
    assertResult(Vector.empty)(scratchFindings(scratch, s"job_local${realId}_0001"))
    Vector("1", "61", "53961").foreach { otherId =>
      assert(realId.endsWith(otherId))
      val findings = scratchFindings(scratch, s"job_local${otherId}_0001")
      assertResult(2, findings)(findings.size)
      assert(findings.exists(_.contains("attempts below")), findings)
      assert(findings.exists(_.contains("no .staging directory")), findings)
    }
  }

  test("the check rejects staging whose name only ends in this job's ID") {
    val thisId = "925053961"
    val scratch = fabricatedScratch("scratch-control-longer-id", thisId, "7" + thisId)
    val findings = scratchFindings(scratch, s"job_local${thisId}_0001")
    assertResult(1, findings)(findings.size)
    assert(findings.head.contains("no .staging directory"), findings)
  }

  test("the check reports scratch reached through a link, as if it had left the work directory") {
    assert(outcome.succeeded, outcome)
    val linked = Files.createDirectories(freshWorkDir("scratch-control-link"))
    Files.createSymbolicLink(linked.resolve("hadoop-tmp"), workDir.resolve("hadoop-tmp"))
    val findings = scratchFindings(linked, outcome.jobId)
    assert(findings.nonEmpty)
    assert(findings.head.contains("hadoop-tmp is not a real directory"), findings)
  }
}
