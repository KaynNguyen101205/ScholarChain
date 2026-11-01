import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, StandardCopyOption}
import java.time.Instant

import sbt.Tests

/** Compares the two ratified version mirrors with their ledger keys. */
object VersionMirrors {

  private val ScalafmtVersion =
    """^\s*version\s*[=:]\s*"?([^"\s#]+)"?\s*((#|//).*)?$""".r

  /** One message per problem. An empty result means that both mirrors agree with the ledger. */
  def problems(root: File): Seq[String] = {
    val ledgerFile = new File(root, "project/versions.properties")
    val buildProperties = new File(root, "project/build.properties")
    val scalafmtConf = new File(root, ".scalafmt.conf")
    if (!ledgerFile.isFile) Seq(s"ledger file is missing: $ledgerFile")
    else {
      val ledger = Ledger.readProperties(ledgerFile)
      Seq(
        compare(ledger, "sbt", buildProperties, "sbt.version", sbtVersions(buildProperties)),
        compare(ledger, "scalafmt", scalafmtConf, "version", scalafmtVersions(scalafmtConf))
      ).flatten
    }
  }

  private def compare(
      ledger: Map[String, String],
      ledgerKey: String,
      mirror: File,
      mirrorKey: String,
      mirrorValues: Seq[String]
  ): Option[String] =
    (ledger.get(ledgerKey), mirrorValues) match {
      case (None, _) =>
        Some(s"ledger key '$ledgerKey' is missing from project/versions.properties")
      case (Some(expected), Seq()) =>
        Some(s"key '$mirrorKey' is missing from $mirror (ledger $ledgerKey=$expected)")
      case (Some(expected), Seq(actual)) if actual == expected => None
      case (Some(expected), Seq(actual))                       =>
        Some(s"ledger $ledgerKey=$expected differs from $mirrorKey=$actual in $mirror")
      case (Some(expected), several) =>
        Some(
          s"key '$mirrorKey' is set ${several.size} times in $mirror " +
            s"(${several.mkString(", ")}; ledger $ledgerKey=$expected)"
        )
    }

  private def sbtVersions(file: File): Seq[String] =
    if (file.isFile) Ledger.readProperties(file).get("sbt.version").toSeq else Nil

  /** The values assigned to the top-level HOCON key `version`, ignoring nested blocks. */
  private def scalafmtVersions(file: File): Seq[String] =
    if (!file.isFile) Nil
    else {
      val lines = new String(Files.readAllBytes(file.toPath), StandardCharsets.UTF_8).split("\n")
      var depth = 0
      lines.toSeq.flatMap { line =>
        val assigned = line match {
          case ScalafmtVersion(value, _, _) if depth == 0 => Some(value)
          case _                                          => None
        }
        val code = line.replaceAll("\"[^\"]*\"", "").replaceAll("(#|//).*", "")
        depth += code.count(_ == '{') - code.count(_ == '}')
        assigned
      }
    }
}

/** The decision and the marker write behind the markTestRun task. */
object TestGate {

  /** Tests that really ran. Skipped, ignored, canceled, and pending tests do not count. */
  def executed(output: Tests.Output): Int =
    output.events.values.map(s => s.passedCount + s.failureCount + s.errorCount).sum

  /** One message per problem. A required project with no outcome counts as zero tests. */
  def problems(outcomes: Map[String, Tests.Output], required: Seq[String]): Seq[String] = {
    val failed = outcomes.toSeq.sortBy(_._1).collect {
      case (project, output) if output.overall != sbt.protocol.testing.TestResult.Passed =>
        s"$project: tests finished with result ${output.overall}"
    }
    val empty = required.filter(project => outcomes.get(project).forall(executed(_) == 0)).map {
      project => s"$project: required project ran zero tests"
    }
    failed ++ empty
  }

  /** Writes a temporary file beside the marker, then moves it over the marker atomically. */
  def writeMarker(marker: File): Unit = {
    val directory = marker.getParentFile.toPath
    val temporary = Files.createTempFile(directory, marker.getName, ".tmp")
    try {
      Files.write(temporary, s"${Instant.now}\n".getBytes(StandardCharsets.UTF_8))
      Files.move(
        temporary,
        marker.toPath,
        StandardCopyOption.ATOMIC_MOVE,
        StandardCopyOption.REPLACE_EXISTING
      )
    } finally Files.deleteIfExists(temporary)
    ()
  }
}
