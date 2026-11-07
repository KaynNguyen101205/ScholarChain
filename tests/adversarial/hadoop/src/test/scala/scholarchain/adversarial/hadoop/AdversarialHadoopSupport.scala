package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.util.UUID

// Helpers for the independent Hadoop tests. Nothing here comes from the spike or its spec.
//
// Directories under modules/hadoop/target/ are never deleted by these tests. Each test takes a
// fresh, randomly named directory, because suites in the hadoop project run in parallel in one JVM.
object AdversarialHadoopSupport {

  // modules/hadoop/target, found from where this class was loaded. It is derived here, and not read
  // from the spike, so the wiring spec can compare the two.
  lazy val hadoopTarget: Path = {
    val location = Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI)
    Iterator
      .iterate(location)(_.getParent)
      .takeWhile(_ != null)
      .find { directory =>
        directory.getFileName != null && directory.getFileName.toString == "target" &&
        directory.getParent != null && directory.getParent.endsWith(Paths.get("modules", "hadoop"))
      }
      .getOrElse(throw new IllegalStateException(s"no modules/hadoop/target above $location"))
  }

  lazy val repositoryRoot: Path = hadoopTarget.getParent.getParent.getParent

  // A path that does not exist yet, directly under a directory that does.
  def freshWorkDir(label: String): Path = {
    val base = Files.createDirectories(hadoopTarget.resolve("adversarial-hadoop"))
    base.resolve(s"$label-${UUID.randomUUID}")
  }

  // A listing that tolerates a vanish only under the directory's own run scratch or /tmp/hadoop
  // (VanishTolerance, 4J-0 G-3); anywhere else a vanished directory is still a failure.
  def entryNames(directory: Path): Set[String] =
    VanishTolerance.listNamesTolerant(directory, VanishTolerance.vanishableRootOf(directory))

  // The names Hadoop's job machinery shows to a reader: hidden .crc files are not output.
  def visibleEntryNames(directory: Path): Set[String] =
    entryNames(directory).filterNot(_.startsWith("."))

  def fileText(path: Path): String =
    new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  val TaskCounterGroup = "org.apache.hadoop.mapreduce.TaskCounter"
}
