package scholarchain.hadoop

import java.io.{ByteArrayOutputStream, IOException, UncheckedIOException}
import java.nio.charset.StandardCharsets
import java.nio.file.{
  AccessDeniedException,
  DirectoryIteratorException,
  FileAlreadyExistsException,
  FileSystemException,
  FileVisitResult,
  Files,
  LinkOption,
  NoSuchFileException,
  Path,
  Paths
}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import PipelineTestSupport.*

/** Feature tests of the tolerant walks in `PipelineTestSupport` (work order 4J-0, H1): what is
  * counted, what is rethrown, the order a walk gives, how a settle ends, and what a copy gives.
  * Every genuine I/O failure here is injected without file permissions: a path through a regular
  * file (ENOTDIR), an existing copy target, or a missing root outside the scratch.
  *
  * Deletion scope: some tests delete files or directories that they created inside their own
  * `freshRoot`. Nothing else is deleted.
  */
class TolerantWalkSpec extends AnyFunSuite {

  private val scratchName = LocalJobConfig.ScratchDirName

  private def put(path: Path, text: String = "x"): Path = {
    Files.createDirectories(path.getParent)
    Files.write(path, text.getBytes(StandardCharsets.UTF_8))
  }

  private val attemptFile = "local/localRunner/u/jobcache/job_1/attempt_1/output/file.out"

  /** A run directory with a scratch tree and a committed output, none of them changing. */
  private def plainRun(label: String): Path = {
    val runDir = freshRoot(label).resolve("run")
    put(runDir.resolve("run-manifest.json"), "{}")
    put(runDir.resolve("j01/output/part-r-00000"), "a\nb\n")
    put(runDir.resolve("j01/output/.part-r-00000.crc"), "c")
    put(runDir.resolve(scratchName).resolve(attemptFile), "attempt")
    Files.createDirectories(runDir.resolve(scratchName).resolve("staging/u1/.staging"))
    runDir
  }

  /** `plainRun`, plus a link to a file and a dangling link. */
  private def staticRun(label: String): Path = {
    val runDir = plainRun(label)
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

  /** What `body` printed, and its result. */
  private def printed[A](body: => A): (A, String) = {
    val out = new ByteArrayOutputStream()
    val result = Console.withOut(out)(body)
    (result, out.toString(StandardCharsets.UTF_8))
  }

  private def vanishLines(text: String): Vector[String] =
    text.linesIterator.filter(_.startsWith("HADOOP-WALK-VANISHED")).toVector

  private val siteLine = "site=TolerantWalkSpec\\.scala:\\d+"

  test("on a static tree, the tolerant walk gives Files.walk's entries, in Files.walk's order") {
    val runDir = staticRun("tw-static")
    val (walk, out) = printed(walkTolerant(runDir))
    assertResult(plainWalk(runDir))(walk.entries.map(_.path))
    assertResult(plainWalk(runDir).filter(Files.isRegularFile(_, LinkOption.NOFOLLOW_LINKS)))(
      walk.files
    )
    assertResult(plainWalk(runDir).filter(Files.isDirectory(_, LinkOption.NOFOLLOW_LINKS)))(
      walk.directories
    )
    assertResult(0L)(walk.vanished)
    assertResult(Vector.empty)(vanishLines(out))
    assertResult(walk.files)(regularFiles(runDir))
    assertResult(walk.files.map(Files.size(_)).sum)(walk.regularFileBytes)
    assertResult(walk.files.map(f => f -> Files.size(f)))(walk.regularFileSizes)
    assertResult(Vector.empty)(regularFiles(runDir.resolve("absent")))
  }

  test("only a NoSuchFileException strictly below a run's scratch, bare or as a cause, vanishes") {
    val runDir = Paths.get("/work/runs/snapshot=s/run=1")
    val scratch = runDir.resolve(scratchName)
    val in = scratch.resolve("staging/u1/.staging/job_1/job.xml")
    val out = runDir.resolve("j01/output/part-r-00000")
    val gone = new NoSuchFileException(in.toString)
    assert(vanishedUnder(gone, in, runDir))
    assert(vanishedUnder(new UncheckedIOException(gone), in, runDir))
    assert(vanishedUnder(new DirectoryIteratorException(gone), in, runDir))
    assert(vanishedUnder(gone, in, Paths.get("/work/runs")), "a walk above the run directory")
    assert(vanishedUnder(gone, in, scratch.resolve("staging")), "a walk inside the scratch")
    assert(!vanishedUnder(new NoSuchFileException(out.toString), out, runDir))
    assert(!vanishedUnder(new NoSuchFileException(out.toString), in, runDir))
    assert(!vanishedUnder(new NoSuchFileException(scratch.toString), scratch, runDir))
    assert(!vanishedUnder(gone, in, runDir.resolve("j01/output")), "a walk of an output only")
    assert(!vanishedUnder(new AccessDeniedException(in.toString), in, runDir))
    assert(
      !vanishedUnder(new FileSystemException(in.toString, null, "Not a directory"), in, runDir)
    )
    assert(!vanishedUnder(new IOException("disk"), in, runDir))
    assert(!vanishedUnder(new UncheckedIOException(new IOException("disk")), in, runDir))
    assert(!vanishedUnder(new DirectoryIteratorException(new IOException("disk")), in, runDir))
    assert(!vanishedUnder(new IllegalStateException("other"), in, runDir))
    val shared = SharedLocalRunnerTmp.resolve("mapred/staging/x")
    val sharedGone = new NoSuchFileException(shared.toString)
    assert(vanishedUnder(sharedGone, shared, SharedLocalRunnerTmp))
    assert(!vanishedUnder(sharedGone, shared, runDir), "/tmp/hadoop only when it is the root")
    assert(
      !vanishedUnder(
        new NoSuchFileException(SharedLocalRunnerTmp.toString),
        SharedLocalRunnerTmp,
        SharedLocalRunnerTmp
      ),
      "the root /tmp/hadoop itself"
    )
  }

  test("a root that vanished below the scratch is counted and printed; elsewhere it is rethrown") {
    val runDir = plainRun("tw-missing-root")
    val scratch = runDir.resolve(scratchName)
    val (walk, out) = printed(walkTolerant(scratch.resolve("staging/u1/.staging/job_9")))
    assertResult(Vector.empty)(walk.entries)
    assertResult(1L)(walk.vanished)
    val lines = vanishLines(out)
    assertResult(1)(lines.size)
    assert(lines.head.matches(s"HADOOP-WALK-VANISHED op=walk $siteLine count=1"), lines)
    val (error, quiet) = printed(intercept[NoSuchFileException](walkTolerant(runDir.resolve("j9"))))
    assertResult(runDir.resolve("j9").toString)(error.getFile)
    assertResult(Vector.empty)(vanishLines(quiet))
  }

  test("entries deleted mid-walk below the scratch are counted, and above it are rethrown") {
    // The first file a directory read gives deletes its siblings. They are already in that
    // directory read, so the walk meets each of them as a vanish, deterministically.
    def deletingSiblings(dir: Path): Path => Unit = {
      var done = false
      file =>
        if (!done && file.getParent == dir) {
          done = true
          Vector("a", "b", "c", "d").map(dir.resolve).filter(_ != file).foreach(Files.delete)
        }
    }
    val runDir = plainRun("tw-mid-walk")
    val job = runDir.resolve(scratchName).resolve("staging/u1/.staging/job_1")
    Vector("a", "b", "c", "d").foreach(n => put(job.resolve(n)))
    val walk = scanTolerant(runDir, deletingSiblings(job))
    assertResult(3L)(walk.vanished)
    assertResult(1)(walk.files.count(_.getParent == job))
    assertResult(Vector("a", "b", "c", "d").map(job.resolve).filter(Files.exists(_)))(
      walk.files.filter(_.getParent == job)
    )
    val output = runDir.resolve("j02/output")
    Vector("a", "b", "c", "d").foreach(n => put(output.resolve(n)))
    val error = intercept[NoSuchFileException](scanTolerant(runDir, deletingSiblings(output)))
    assert(Paths.get(error.getFile).startsWith(output), error)
  }

  test("a non-vanish I/O failure below the scratch is rethrown, with no permission needed") {
    val runDir = plainRun("tw-not-a-directory")
    val scratch = runDir.resolve(scratchName)
    val file = scratch.resolve(attemptFile)
    assert(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
    // A path through a regular file fails with ENOTDIR: a FileSystemException that is not a
    // NoSuchFileException, below the scratch, injected with no capability or timing.
    val through = file.resolve("child")
    assert(vanishable(through, through))
    val (walkError, out) = printed(intercept[FileSystemException](walkTolerant(through)))
    assert(!walkError.isInstanceOf[NoSuchFileException], walkError)
    assert(!walkError.isInstanceOf[AccessDeniedException], walkError)
    assertResult(through.toString)(walkError.getFile)
    assertResult(Vector.empty)(vanishLines(out))
    val scanError = intercept[FileSystemException](scanTolerant(through))
    assert(!scanError.isInstanceOf[NoSuchFileException], scanError)
    intercept[FileSystemException](settledRun(through))
  }

  test("the visitor's two failure callbacks count a vanish and rethrow anything else") {
    val runDir = plainRun("tw-visitor")
    val scratch = runDir.resolve(scratchName)
    val inFile = scratch.resolve(attemptFile)
    val inDir = scratch.resolve("staging/u1/.staging")
    val visitor = new TolerantVisitor(runDir)
    assertResult(FileVisitResult.CONTINUE)(
      visitor.visitFileFailed(inFile, new NoSuchFileException(inFile.toString))
    )
    assertResult(FileVisitResult.CONTINUE)(
      visitor.postVisitDirectory(inDir, new NoSuchFileException(inDir.toString))
    )
    assertResult(FileVisitResult.CONTINUE)(visitor.postVisitDirectory(inDir, null))
    intercept[AccessDeniedException](
      visitor.visitFileFailed(inFile, new AccessDeniedException(inFile.toString))
    )
    val disk = new IOException("disk")
    assert(intercept[IOException](visitor.postVisitDirectory(inDir, disk)) eq disk)
    val outFile = runDir.resolve("j01/output/part-r-00000")
    intercept[NoSuchFileException](
      visitor.visitFileFailed(outFile, new NoSuchFileException(outFile.toString))
    )
    assertResult(2L)(visitor.result.vanished)
  }

  test("pending cleanup is the staging job tree and the local job file, not attempt output") {
    val runDir = plainRun("tw-pending")
    val scratch = runDir.resolve(scratchName)
    val pending = Vector(
      "staging/u1/.staging/job_local1_0001/job.xml",
      "staging/u1/.staging/job_local1_0001/.job.xml.crc",
      "local/localRunner/u/job_local1_0001/job_local1_0001.xml",
      "local/localRunner/u/job_local1_0001/.job_local1_0001.xml.crc"
    ).map(n => put(scratch.resolve(n)))
    put(scratch.resolve("local/localRunner/u/jobcache/job_1/attempt_1/output/map_0.out.merged"))
    put(scratch.resolve("local/localRunner/u/job_local1_0001/other.xml"))
    assertResult(pending.toSet)(pendingCleanup(scratch, walkTolerant(scratch)).toSet)
  }

  test("a settle passes at once on a quiet run, attempt leftovers included") {
    val runDir = plainRun("tw-settle-quiet")
    val settled = settledRun(runDir)
    assertResult(1)(settled.attempts)
    assertResult(0L)(settled.vanished)
    assertResult(regularFiles(runDir))(settled.walk.files)
    assert(settled.walk.files.contains(runDir.resolve(scratchName).resolve(attemptFile)))
    assertResult(regularFiles(runDir).map(Files.size(_)).sum)(settled.walk.regularFileBytes)
    val bare = freshRoot("tw-settle-no-scratch").resolve("run")
    put(bare.resolve("run-outcome.json"), "{}")
    assertResult(1)(settledRun(bare, Settle.ScratchEmpty).attempts)
  }

  test("a settle waits for a pending cleanup that finishes after its first attempt") {
    val runDir = plainRun("tw-settle-wait")
    val scratch = runDir.resolve(scratchName)
    val job = scratch.resolve("staging/u1/.staging/job_local1_0001")
    val targets = Set(put(job.resolve("job.xml")), put(job.resolve(".job.xml.crc")))
    // The hook stands in for the runner's cleanup, with the same receiver and delete method. It
    // runs on the test thread after an unsettled attempt and deletes the job tree after attempt 1
    // only, so the settle meets the target pending once and deleted afterwards, by construction
    // and with no dependence on wall-clock timing.
    val seen = Vector.newBuilder[(Int, Set[Path])]
    val settled = settledRun(
      runDir,
      Settle.CleanupDone,
      30.seconds,
      onAttempt = attempt => {
        seen += attempt -> pendingCleanup(scratch, scanTolerant(scratch)).toSet
        if (attempt == 1) assert(localFileSystem.delete(hadoopPath(job), true))
      }
    )
    assert(settled.attempts > 1, settled)
    assertResult(Vector(1 -> targets))(seen.result())
    assertResult(Vector.empty)(pendingCleanup(scratch, scanTolerant(scratch)))
    assertResult(0L)(settled.vanished)
    assertResult(Vector.empty)(pendingCleanup(runDir.resolve(scratchName), settled.walk))
    assert(!Files.exists(job))
    assertResult(regularFiles(runDir))(settled.walk.files)
  }

  test("the settle hook runs only between unsettled attempts, and what it throws propagates") {
    val calls = Vector.newBuilder[Int]
    val quiet = settledRun(plainRun("tw-hook-quiet"), onAttempt = n => { calls += n; () })
    assertResult(1)(quiet.attempts)
    assertResult(Vector.empty)(calls.result())
    val runDir = plainRun("tw-hook-throws")
    put(runDir.resolve(scratchName).resolve("staging/u1/.staging/job_1/job.xml"))
    val boom = new IllegalStateException("hook")
    val thrown = intercept[IllegalStateException](
      settledRun(runDir, Settle.CleanupDone, 30.seconds, _ => throw boom)
    )
    assert(thrown eq boom, thrown)
  }

  test("a settle that cannot finish fails loudly at its bound, naming what is left") {
    val runDir = plainRun("tw-settle-bound")
    val leftover =
      intercept[IllegalStateException](settledRun(runDir, Settle.ScratchEmpty, 1.second))
    assert(leftover.getMessage.startsWith("the run directory did not settle in 1 s"), leftover)
    assert(leftover.getMessage.contains("settle=ScratchEmpty"), leftover)
    assert(leftover.getMessage.contains(attemptFile), leftover)
    put(runDir.resolve(scratchName).resolve("staging/u1/.staging/job_1/job.xml"))
    val pending = intercept[IllegalStateException](settledRun(runDir, Settle.CleanupDone, 1.second))
    assert(pending.getMessage.startsWith("the run directory did not settle in 1 s"), pending)
    assert(pending.getMessage.contains("staging/u1/.staging/job_1/job.xml"), pending)
    intercept[NoSuchFileException](settledRun(runDir.resolveSibling("absent")))
  }

  test("the re-stat keeps linked directories, and counts a vanish below the scratch only") {
    val runDir = staticRun("tw-restat")
    val scratch = runDir.resolve(scratchName)
    Files.createSymbolicLink(runDir.resolve("link-to-output"), runDir.resolve("j01/output"))
    val job = scratch.resolve("staging/u1/.staging/job_1")
    put(job.resolve("job.xml"))
    put(job.resolve(".job.xml.crc"))
    val sub = runDir.resolve("j02/output/sub")
    Files.createDirectories(sub)
    val headDirectories = plainWalk(runDir).filter(Files.isDirectory(_))
    assert(headDirectories.contains(runDir.resolve("link-to-output")), headDirectories)
    assertResult((headDirectories, 0L))(liveDirectories(runDir, walkTolerant(runDir)))
    val walk = walkTolerant(runDir)
    // The deletions of this test: a job tree and a directory it created in its own freshRoot.
    assert(localFileSystem.delete(hadoopPath(job), true))
    val (live, vanished) = liveDirectories(runDir, walk)
    assertResult(1L, "the job directory, not its two files")(vanished)
    assertResult(headDirectories.filter(_ != job))(live)
    Files.delete(sub)
    val error = intercept[NoSuchFileException](liveDirectories(runDir, walk))
    assertResult(sub.toString)(error.getFile)
  }

  private def contents(root: Path): Vector[(String, String, Vector[Byte])] =
    plainWalk(root)
      .map { p =>
        val kind = if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) "d" else "f"
        val bytes = if (kind == "f") Files.readAllBytes(p).toVector else Vector.empty
        (root.relativize(p).toString, kind, bytes)
      }
      .sortBy(_._1)

  test("copyTree gives a byte-identical copy of a static tree") {
    val runDir = plainRun("tw-copy")
    val to = freshRoot("tw-copy-target").resolve("run")
    val (_, out) = printed(copyTree(runDir, to))
    assertResult(contents(runDir))(contents(to))
    assertResult(Vector.empty)(vanishLines(out))
  }

  test("a copy skips and counts a file that vanished below the scratch, and rethrows the rest") {
    val runDir = plainRun("tw-copy-vanish")
    val walk = walkTolerant(runDir)
    Files.delete(runDir.resolve(scratchName).resolve(attemptFile))
    val to = freshRoot("tw-copy-vanish-target").resolve("run")
    val (skipped, out) = printed(copyEntries(runDir, to, walk))
    assertResult(1L)(skipped)
    val lines = vanishLines(out)
    assert(lines.size == 1 && lines.head.matches(s"HADOOP-WALK-VANISHED op=copy $siteLine count=1"))
    assertResult(contents(runDir))(contents(to))
    Files.delete(runDir.resolve("j01/output/part-r-00000"))
    val again = freshRoot("tw-copy-output-target").resolve("run")
    intercept[NoSuchFileException](copyEntries(runDir, again, walk))
    val existing = freshRoot("tw-copy-existing").resolve("run")
    put(existing.resolve("run-manifest.json"), "{}")
    intercept[FileAlreadyExistsException](copyTree(runDir, existing))
  }
}
