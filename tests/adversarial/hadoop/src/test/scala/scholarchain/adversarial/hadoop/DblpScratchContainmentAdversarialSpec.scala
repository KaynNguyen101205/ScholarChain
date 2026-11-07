package scholarchain.adversarial.hadoop

import java.nio.file.{Files, LinkOption, Path, Paths}

import org.apache.hadoop.security.UserGroupInformation
import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 9, real-job scratch containment, on the three real jobs of one pipeline run.
//
// Specification: design section 8, "Scratch paths: hadoop.tmp.dir, mapreduce.cluster.local.dir,
// mapreduce.jobtracker.staging.root.dir, mapreduce.cluster.temp.dir all under the run
// directory", and the run layout of section 8. Every check reads the filesystem after real jobs.
//
// Hand derivation, from Hadoop's local runner as observed in 4B1: a job job_local<n>_<s> stages in
// <user><n> under the staging root, and its attempts live under local/localRunner/<user>/. Three
// jobs give three such names, none of which may appear outside the run directory.
//
// /tmp/hadoop exists on this machine from before Phase 4B1 and is left as the human left it. This
// spec compares a full listing of it, and the Hadoop-like names in the shared temporary
// directories and the working directory, before and after its run. Suites run in parallel, so a
// difference names no culprit, but any job that is contained adds nothing to these places.
class DblpScratchContainmentAdversarialSpec extends AnyFunSuite {

  // /tmp/hadoop is the local runner's shared scratch: an entry that vanishes under it while it is
  // walked is counted and left out (4J-0 G-3). Any other error is rethrown.
  private def listing(root: Path): Vector[String] =
    if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) Vector("absent")
    else
      VanishTolerance
        .walkTolerant(root, VanishTolerance.SharedLocalRunnerTmp)
        .entries
        .map(e => (if (e.kind == VanishTolerance.Kind.Directory) "d " else "f ") + e.path)
        .sorted

  private def hadoopNames(directory: String): Set[String] =
    entryNames(Paths.get(directory)).filter(n => n.startsWith("hadoop") || n.startsWith("mapred"))

  private val shared = Vector("/tmp", sys.props("java.io.tmpdir")).distinct

  private def outside(): Map[String, Any] =
    shared.map(d => d -> hadoopNames(d)).toMap ++ Map(
      "/tmp/hadoop" -> listing(Paths.get("/tmp/hadoop")),
      "working directory" -> entryNames(Paths.get(sys.props("user.dir")))
    )

  private lazy val (before, run, after) = {
    val b = outside()
    val r = runBytes(
      "scratch",
      document(
        inproceedings("scratch/1", Seq("Scratch One", "Scratch Two"), "Scratch One"),
        inproceedings("scratch/2", Seq("Scratch Three", "Scratch Four"), "Scratch Two")
      )
    )
    (b, r, outside())
  }

  private def localIds(r: Run): Vector[String] =
    r.result.jobs.map(_.jobId).map { id =>
      assert(id.startsWith("job_local"), id)
      id.stripPrefix("job_local").takeWhile(_ != '_')
    }

  test("the three real jobs succeed and the run directory lies below modules/hadoop/target") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(3)(run.result.jobs.size)
    assert(run.runDir.toRealPath().startsWith(hadoopTarget.toRealPath()))
  }

  test("each job's staging and attempt material is inside the run directory's scratch") {
    val scratch = run.runDir.resolve(LocalJobConfig.ScratchDirName)
    val user = UserGroupInformation.getCurrentUser.getShortUserName
    val staging = entryNames(scratch.resolve("staging"))
    val jobDirs =
      entryNames(scratch.resolve("local").resolve("localRunner").resolve(user).resolve("jobcache"))
    localIds(run).zip(run.result.jobs.map(_.jobId)).foreach { case (localId, jobId) =>
      assert(staging(user + localId), s"$user$localId not in $staging")
      assert(jobDirs(jobId), s"$jobId not in $jobDirs")
    }
  }

  test(
    "no job ID of this run appears anywhere in /tmp/hadoop or the shared temporary directories"
  ) {
    val ids = run.result.jobs.map(_.jobId) ++ localIds(run)
    val elsewhere =
      (listing(Paths.get("/tmp/hadoop")) ++ shared.flatMap(d => entryNames(Paths.get(d))))
        .filter(entry => ids.exists(entry.contains))
    assertResult(Vector.empty)(elsewhere)
  }

  test("/tmp/hadoop, the shared temporary names and the working directory are unchanged") {
    assert(run.outcome == RunOutcome.Succeeded)
    assertResult(before)(after)
  }
}
