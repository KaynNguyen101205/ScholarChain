package scholarchain.adversarial.embedding

// Temporary state for the independent embedding suites (work order P8-T2, item N3).
//
// Every directory lives under the build's own target directory, inside one root per suite
// instance, and that root is deleted after the suite has run, whether its tests passed or failed.
// Only directories this trait created are ever deleted. Nothing is created under the system
// temporary directory, so no `/tmp/p8t1-*` directory is left behind.

import java.io.IOException
import java.nio.file.{Files, Path, Paths}
import java.util.Comparator

import scala.jdk.CollectionConverters._

import org.scalatest.{BeforeAndAfterAll, Suite}

object TempDirs {

  /** Name of the directory under `target/` that holds every suite root. */
  val RootName: String = "p8-embedding-test-tmp"

  /** The nearest ancestor named `target` of the compiled test classes, plus [[RootName]]. Fails
    * rather than falling back to the system temporary directory.
    */
  lazy val base: Path = {
    val location =
      Option(classOf[TempDirs].getProtectionDomain.getCodeSource).flatMap(cs =>
        Option(cs.getLocation)
      )
    val classes = location
      .map(u => Paths.get(u.toURI).toAbsolutePath.normalize)
      .getOrElse(throw new IllegalStateException("no code source for the test classes"))
    val target = Iterator
      .iterate(classes)(_.getParent)
      .takeWhile(_ != null)
      .find(p => p.getFileName != null && p.getFileName.toString == "target")
      .getOrElse(
        throw new IllegalStateException(
          "the test classes are not under a target directory: " + classes
        )
      )
    Files.createDirectories(target.resolve(RootName))
  }

  /** Deletes `root` and everything under it without following symbolic links. Returns the paths
    * that could not be deleted.
    */
  def deleteTree(root: Path): Vector[String] =
    if (!Files.exists(root, java.nio.file.LinkOption.NOFOLLOW_LINKS)) Vector.empty
    else {
      val s = Files.walk(root)
      val paths =
        try s.sorted(Comparator.reverseOrder[Path]()).iterator().asScala.toVector
        finally s.close()
      paths.flatMap { p =>
        try {
          Files.deleteIfExists(p)
          None
        } catch { case e: IOException => Some(p.toString + ": " + e) }
      }
    }
}

/** Mix into a suite that needs temporary state. `tempDir` creates a fresh directory under this
  * suite instance's root; `afterAll` deletes the root, also when a test failed.
  */
trait TempDirs extends BeforeAndAfterAll { this: Suite =>

  private val createdLock = new Object
  @volatile private var root: Option[Path] = None

  /** This suite instance's root, created on first use. */
  protected def suiteTempRoot: Path = createdLock.synchronized {
    root.getOrElse {
      val safe = suiteName.replaceAll("[^A-Za-z0-9._-]", "_")
      val r = Files.createTempDirectory(TempDirs.base, safe + "-")
      root = Some(r)
      r
    }
  }

  /** A fresh, empty directory for one test's state. */
  def tempDir(tag: String): Path = Files.createTempDirectory(suiteTempRoot, "p8t1-" + tag + "-")

  override protected def afterAll(): Unit =
    try super.afterAll()
    finally {
      val r = createdLock.synchronized {
        val r = root
        root = None
        r
      }
      r.foreach { dir =>
        val left = TempDirs.deleteTree(dir)
        if (left.nonEmpty)
          throw new AssertionError(
            "temporary state of " + suiteName + " was not fully deleted:\n" + left.mkString("\n")
          )
      }
    }
}
