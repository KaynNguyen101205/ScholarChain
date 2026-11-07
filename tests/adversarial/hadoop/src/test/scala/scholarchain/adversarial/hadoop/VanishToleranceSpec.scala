package scholarchain.adversarial.hadoop

import java.io.{IOException, UncheckedIOException}
import java.nio.file.{
  AccessDeniedException,
  DirectoryIteratorException,
  FileSystemException,
  Files,
  LinkOption,
  NoSuchFileException,
  Path,
  Paths
}
import java.nio.file.attribute.PosixFilePermissions

import scala.jdk.CollectionConverters._
import scala.util.Try

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop.LocalJobConfig

import AdversarialHadoopSupport._
import VanishTolerance._

/** Feature tests of `VanishTolerance`, the tolerant walks of work order 4J-0 (G-3). R4
  * (`VanishingEntryWalkMechanismSpec`) covers a real concurrent deletion; this spec covers the rule
  * itself, deterministically: what is counted, what is rethrown, the order a walk gives, and how a
  * settle ends.
  *
  * Deletion scope, the same narrow, stated exception to `AdversarialHadoopSupport.scala:11-12` as
  * R4's: one test deletes one file that it created inside its own `freshWorkDir`. Nothing else is
  * deleted.
  */
class VanishToleranceSpec extends AnyFunSuite {

  private def put(path: Path, text: String = "x"): Path = {
    Files.createDirectories(path.getParent)
    Files.write(path, text.getBytes("UTF-8"))
  }

  /** A run directory with a scratch tree, a committed output and links, none of them changing. */
  private def staticRun(label: String): Path = {
    val runDir = Files.createDirectories(freshWorkDir(label)).resolve("run")
    put(runDir.resolve("run-manifest.json"), "{}")
    put(runDir.resolve("j01/output/part-r-00000"), "a\nb\n")
    put(runDir.resolve("j01/output/.part-r-00000.crc"), "c")
    put(runDir.resolve("hadoop-tmp/local/localRunner/u/jobcache/job_1/attempt_1/output/file.out"))
    Files.createDirectories(runDir.resolve("hadoop-tmp/staging/u1/.staging"))
    Files.createSymbolicLink(
      runDir.resolve("link-to-manifest"),
      runDir.resolve("run-manifest.json")
    )
    Files.createSymbolicLink(runDir.resolve("dangling"), runDir.resolve("nowhere"))
    runDir
  }

  private def plainWalk(root: Path): Vector[Path] = {
    val walk = Files.walk(root)
    try walk.iterator.asScala.toVector
    finally walk.close()
  }

  test("on a static tree, the tolerant walk gives Files.walk's entries, in Files.walk's order") {
    val runDir = staticRun("vt-static")
    val s = walkTolerant(runDir, vanishableRootOf(runDir))
    assertResult(plainWalk(runDir))(s.entries.map(_.path))
    assertResult(plainWalk(runDir).filter(Files.isRegularFile(_, LinkOption.NOFOLLOW_LINKS)))(
      s.files
    )
    assertResult(plainWalk(runDir).filter(Files.isDirectory(_, LinkOption.NOFOLLOW_LINKS)))(
      s.directories
    )
    assertResult(0L)(s.vanished)
    assertResult(DblpAdversarialSupport.regularFiles(runDir))(s.files)
    assertResult(s.files.map(Files.size).sum)(s.regularFileSizes.map(_._2).sum)
  }

  test("the vanishable root is the nearest hadoop-tmp, /tmp/hadoop, or the run's own hadoop-tmp") {
    val runDir = Paths.get("/work/runs/run=1")
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    assertResult(scratch)(vanishableRootOf(runDir))
    assertResult(scratch)(vanishableRootOf(scratch.resolve("staging/u1/.staging")))
    assertResult(SharedLocalRunnerTmp)(vanishableRootOf(SharedLocalRunnerTmp.resolve("a/b")))
    val output = runDir.resolve("j01/output")
    assertResult(output.resolve(LocalJobConfig.ScratchDirName))(vanishableRootOf(output))
  }

  test("only a NoSuchFileException under the root, bare or as a cause, counts as a vanish") {
    val root = Paths.get("/work/run/hadoop-tmp")
    val in = root.resolve("staging/job.xml")
    val out = Paths.get("/work/run/j01/output/part-r-00000")
    val gone = new NoSuchFileException(in.toString)
    assert(vanishedUnder(gone, in, root))
    assert(vanishedUnder(new UncheckedIOException(gone), in, root))
    assert(vanishedUnder(new DirectoryIteratorException(gone), in, root))
    assert(!vanishedUnder(new NoSuchFileException(out.toString), out, root))
    assert(!vanishedUnder(new NoSuchFileException(out.toString), in, root))
    assert(!vanishedUnder(new AccessDeniedException(in.toString), in, root))
    assert(!vanishedUnder(new IOException("disk"), in, root))
    assert(!vanishedUnder(new UncheckedIOException(new IOException("disk")), in, root))
    assert(!vanishedUnder(new IllegalStateException("other"), in, root))
  }

  test("a root that vanished under the vanishable root is counted; outside it, it is rethrown") {
    val base = Files.createDirectories(freshWorkDir("vt-missing-root"))
    val scratch = base.resolve(LocalJobConfig.ScratchDirName)
    val (s, sites) = collecting(walkTolerant(scratch.resolve("staging"), scratch))
    assertResult(Vector.empty)(s.entries)
    assertResult(1L)(s.vanished)
    assertResult(1)(sites.size)
    assert(sites.keys.forall(_.matches("VanishToleranceSpec\\.scala:\\d+")), sites)
    assertResult(Vector(1L))(sites.values.toVector)
    intercept[NoSuchFileException](walkTolerant(base.resolve("absent"), scratch))
  }

  test("an unreadable directory is rethrown, even under the vanishable root") {
    assume(System.getProperty("user.name") != "root", "permissions are not enforced for root")
    val runDir = staticRun("vt-locked")
    val locked = Files.createDirectories(runDir.resolve("hadoop-tmp/locked"))
    put(locked.resolve("inside"))
    Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"))
    try {
      // Kept capabilities (offline-sbt.sh runs `unshare --keep-caps`) let this process open a
      // mode-000 directory it owns, while access(2), behind Files.isReadable, still says no. Both
      // are checked, so the test is canceled, not failed, wherever the lock does not hold. The
      // capability-free test below keeps a genuine I/O failure visible in every environment.
      assume(
        !Files.isReadable(locked) && !opens(locked),
        "this process can read a mode-000 directory it owns (root or kept capabilities)"
      )
      intercept[AccessDeniedException](walkTolerant(runDir, vanishableRootOf(runDir)))
    } finally Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"))
  }

  /** True when this process can open and list `directory`. */
  private def opens(directory: Path): Boolean =
    Try {
      val stream = Files.newDirectoryStream(directory)
      try stream.iterator.asScala.size
      finally stream.close()
    }.isSuccess

  test(
    "a non-vanish I/O failure under the vanishable root is rethrown, with no permission needed"
  ) {
    val runDir = staticRun("vt-not-a-directory")
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    val file = scratch.resolve("local/localRunner/u/jobcache/job_1/attempt_1/output/file.out")
    assert(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
    // A path through a regular file fails with ENOTDIR: a FileSystemException that is not a
    // NoSuchFileException, under the vanishable root, injected with no capability or timing.
    val through = file.resolve("child")
    assert(within(through, scratch))
    val (walkError, walkSites) =
      collecting(intercept[FileSystemException](walkTolerant(through, scratch)))
    assert(!walkError.isInstanceOf[NoSuchFileException], walkError)
    assert(!walkError.isInstanceOf[AccessDeniedException], walkError)
    assertResult(through.toString)(walkError.getFile)
    assertResult(Map.empty)(walkSites)
    val scanError = intercept[FileSystemException](scan(through, scratch))
    assert(!scanError.isInstanceOf[NoSuchFileException], scanError)
    // Reading a directory fails with EISDIR, a plain IOException under the root: also rethrown.
    val (readError, readSites) = collecting(intercept[IOException](readTolerant(scratch, scratch)))
    assert(!readError.isInstanceOf[NoSuchFileException], readError)
    assertResult(Map.empty)(readSites)
  }

  test("a read or other operation tolerates only a vanish under the root") {
    val base = Files.createDirectories(freshWorkDir("vt-read"))
    val scratch = base.resolve(LocalJobConfig.ScratchDirName)
    val present = put(scratch.resolve("present"), "kept")
    assertResult(Some("kept"))(readTolerant(present, scratch).map(new String(_, "UTF-8")))
    val (missing, sites) = collecting(readTolerant(scratch.resolve("gone"), scratch))
    assertResult(None)(missing)
    assertResult(Vector(1L))(sites.values.toVector)
    intercept[NoSuchFileException](readTolerant(base.resolve("gone"), scratch))
    val wrapped = new UncheckedIOException(new NoSuchFileException(scratch.resolve("x").toString))
    assertResult(None)(tolerating(scratch.resolve("x"), scratch)(throw wrapped))
    intercept[IllegalStateException](
      tolerating(scratch.resolve("x"), scratch)(throw new IllegalStateException("not a vanish"))
    )
  }

  test("a listing gives the entry names, and nothing for a missing directory") {
    val runDir = staticRun("vt-list")
    assertResult(Set("u1"))(listNamesTolerant(runDir.resolve("hadoop-tmp/staging"), runDir))
    assertResult(Set.empty)(listNamesTolerant(runDir.resolve("absent"), runDir))
    assertResult(entryNames(runDir))(
      listNamesTolerant(runDir, vanishableRootOf(runDir))
    )
  }

  test("pending cleanup is the staging job tree and the local job file, not attempt output") {
    val runDir = staticRun("vt-pending")
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    val staged = put(scratch.resolve("staging/u1/.staging/job_local1_0001/job.xml"))
    val stagedCrc = put(scratch.resolve("staging/u1/.staging/job_local1_0001/.job.xml.crc"))
    val jobFile = put(scratch.resolve("local/localRunner/u/job_local1_0001/job_local1_0001.xml"))
    val jobCrc =
      put(scratch.resolve("local/localRunner/u/job_local1_0001/.job_local1_0001.xml.crc"))
    val pending = pendingCleanup(scratch, scan(scratch, scratch)).toSet
    assertResult(Set(staged, stagedCrc, jobFile, jobCrc))(pending)
  }

  test("a settled run directory settles at once; a leftover attempt file does not hold it up") {
    val runDir = staticRun("vt-settled")
    val settled = awaitScratchSettled(runDir, 5L)
    assertResult(1)(settled.attempts)
    assertResult(0L)(settled.vanished)
  }

  test("settling waits for the pending cleanup to finish") {
    val runDir = staticRun("vt-settling")
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    val staged = put(runDir.resolve("hadoop-tmp/staging/u1/.staging/job_local2_0001/job.split"))
    // The hook stands in for the runner's cleanup. It runs on the test thread after an unsettled
    // attempt and deletes the target after attempt 1 only, so the settle meets the target pending
    // once and deleted afterwards, by construction and with no dependence on wall-clock timing.
    val seen = Vector.newBuilder[(Int, Vector[Path])]
    val settled = awaitScratchSettled(
      runDir,
      30L,
      onAttempt = attempt => {
        seen += attempt -> pendingCleanup(scratch, scan(scratch, scratch))
        // The one deletion of this spec: a file this test created in its own freshWorkDir.
        if (attempt == 1) Files.delete(staged)
      }
    )
    assertResult(Vector(1 -> Vector(staged)))(seen.result())
    assert(settled.attempts > 1, settled)
    assert(!Files.exists(staged))
    assertResult(Vector.empty)(pendingCleanup(scratch, scan(scratch, scratch)))
    assertResult(0L)(settled.vanished)
  }

  test("a run directory whose cleanup never finishes fails loudly at the bound") {
    val runDir = staticRun("vt-unsettled")
    put(runDir.resolve("hadoop-tmp/staging/u1/.staging/job_local3_0001/job.xml"))
    val e = intercept[AssertionError](awaitScratchSettled(runDir, 1L))
    assert(e.getMessage.contains("did not settle"), e.getMessage)
    assert(e.getMessage.contains("job_local3_0001/job.xml"), e.getMessage)
  }
}
