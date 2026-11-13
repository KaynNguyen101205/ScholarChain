package scholarchain.storage.docs

import java.nio.file.Files

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.fixture.TestSupport

/** STORAGE.md embeds every golden example byte for byte. A block is introduced by the marker line
  * `<!-- golden: <path under src/test/resources> -->`, followed by a fenced block whose lines, each
  * ended by a newline, must equal the golden file exactly. The marker
  * `<!-- golden-crlf: <path> -->` does the same for a file whose records end with CRLF (the RFC
  * 4180 load files): each block line is followed by CRLF. The golden files themselves are checked
  * against the serializers by the store suites, so the document, the files and the code agree.
  */
class StorageDocGoldenSpec extends AnyFunSuite {

  private lazy val doc: Vector[String] =
    TestSupport.readText(TestSupport.moduleDir.resolve("STORAGE.md")).split("\n", -1).toVector

  private val Marker = "<!-- golden(-crlf)?: (.+) -->".r

  private lazy val blocks: Vector[(String, Either[String, String])] =
    doc.zipWithIndex.collect { case (Marker(crlf, path), i) =>
      val terminator = if (crlf == null) "\n" else "\r\n"
      val fence = doc.lift(i + 1)
      val body =
        if (!fence.exists(_.startsWith("```"))) Left("no fenced block after the marker for " + path)
        else {
          val rest = doc.drop(i + 2)
          val end = rest.indexWhere(_ == "```")
          if (end < 0) Left("unterminated block for " + path)
          else Right(rest.take(end).map(_ + terminator).mkString)
        }
      path -> body
    }

  private lazy val goldenFiles: Vector[String] = {
    val root = TestSupport.testResource("phase7a/golden")
    Files
      .walk(root)
      .iterator()
      .asScala
      .filter(Files.isRegularFile(_))
      .map(p => "phase7a/golden/" + root.relativize(p).toString.replace('\\', '/'))
      .toVector
      .sorted
  }

  test("every golden example in STORAGE.md equals its golden file byte for byte") {
    assert(blocks.nonEmpty)
    val problems = blocks.flatMap {
      case (path, Left(message)) => Some(message)
      case (path, Right(body))   =>
        val file = TestSupport.testResource(path)
        if (!Files.exists(file)) Some("missing golden file " + path)
        else if (TestSupport.readText(file) != body) Some("STORAGE.md block differs from " + path)
        else None
    }
    assert(problems.isEmpty, problems.mkString("\n"))
  }

  test("every golden file is embedded in STORAGE.md exactly once") {
    val embedded = blocks.map(_._1)
    assert(embedded.distinct.size == embedded.size)
    assert(embedded.sorted == goldenFiles)
  }

  test("the five DynamoDB tables each have a golden item example") {
    val tables = Vector(
      "run-ledger",
      "entity-link-cache",
      "query-session",
      "evidence-bundle",
      "artifact-registry"
    )
    tables.foreach(t =>
      assert(goldenFiles.contains("phase7a/golden/dynamodb/" + t + ".item.json"), t)
    )
    assert(LogicalTable.values.toVector.map(_.wire) == tables)
  }

  test("each store section has an access-pattern table with the required columns") {
    val header =
      "| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |"
    assert(doc.count(_ == header) >= 8)
    Vector(
      "## Ordinary S3",
      "### RunLedger",
      "### EntityLinkCache",
      "### QuerySession",
      "### EvidenceBundle",
      "### ArtifactRegistry",
      "## Neptune Database",
      "## S3 Vectors",
      "## Cross-store publication rule"
    )
      .foreach(h => assert(doc.contains(h), h))
  }

  test("the edge-class status table in STORAGE.md matches the code") {
    scholarchain.storage.neptune.EdgeClassBindings.all.foreach { b =>
      val row = "| `" + b.edgeClass.wire + "` | " + b.status.wire + " |"
      assert(doc.exists(_.startsWith(row)), row)
    }
  }
}
