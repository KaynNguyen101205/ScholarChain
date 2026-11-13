package scholarchain.storage.common

import java.nio.file.Files

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.fixture.TestSupport

/** The cloud-disabled default, checked on the source text: main sources hold no AWS SDK import, no
  * endpoint, no ARN, no Region name and no URL, and live only in the Phase 7A packages.
  */
class CloudDisabledSpec extends AnyFunSuite {

  private lazy val mainRoot = TestSupport.moduleDir.resolve("src/main/scala")

  private lazy val sources: Vector[(String, String)] =
    Files
      .walk(mainRoot)
      .iterator()
      .asScala
      .filter(p => Files.isRegularFile(p) && p.toString.endsWith(".scala"))
      .map(p => mainRoot.relativize(p).toString -> TestSupport.readText(p))
      .toVector
      .sortBy(_._1)

  private val forbidden = Vector(
    "software.amazon" -> "AWS SDK v2 import",
    "com.amazonaws" -> "AWS SDK v1 import",
    "amazonaws.com" -> "AWS endpoint",
    "arn:aws" -> "ARN",
    "http://" -> "URL",
    "https://" -> "URL",
    "AWS_ACCESS_KEY" -> "credential variable",
    "AWS_SECRET" -> "credential variable",
    "AWS_PROFILE" -> "credential variable"
  )

  private val region =
    "\\b(us|eu|ap|sa|ca|me|af|il|mx)-(east|west|north|south|central|northeast|southeast|northwest|southwest)-[0-9]\\b".r

  test("main sources exist") {
    assert(sources.nonEmpty)
  }

  test("no AWS SDK, endpoint, ARN, URL or credential variable appears in main sources") {
    val hits = for {
      (file, text) <- sources
      (needle, what) <- forbidden
      if text.contains(needle)
    } yield file + ": " + what + " (" + needle + ")"
    assert(hits.isEmpty, hits.mkString("\n"))
  }

  test("no AWS Region name appears in main sources") {
    val hits = sources.flatMap { case (file, text) => region.findAllIn(text).map(file + ": " + _) }
    assert(hits.isEmpty, hits.mkString("\n"))
  }

  test("main sources use only the Phase 7A packages, never scholarchain.storage.embedding") {
    val allowed = Set("common", "s3", "dynamodb", "neptune", "vectors", "replay").map(
      "scholarchain.storage." + _
    )
    val packages = sources.map { case (file, text) =>
      file -> text.linesIterator.find(_.startsWith("package ")).map(_.stripPrefix("package ").trim)
    }
    val bad = packages.filterNot { case (_, p) => p.exists(allowed.contains) }
    assert(bad.isEmpty, bad.mkString("\n"))
    assert(!sources.exists(_._2.contains("scholarchain.storage.embedding")))
  }
}
