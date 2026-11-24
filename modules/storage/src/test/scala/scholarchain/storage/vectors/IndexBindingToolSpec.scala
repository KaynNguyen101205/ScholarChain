package scholarchain.storage.vectors

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.domain.WireValue.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.Provisioning
import scholarchain.storage.fixture.TestSupport

/** WO-7C-5: the local binding render/verify tool, run in process through `IndexBindingTool.run`.
  * Files are written only under a fresh temporary directory in `modules/storage/target/phase7c/
  * binding-tool/`. Lengths and digests are recomputed independently with `MessageDigest`.
  */
class IndexBindingToolSpec extends AnyFunSuite {

  import IndexBindingToolSpec.*

  test("item 6: embeddingModel (Text.isToken) admits a value that needs JSON escaping") {
    // The only binding field whose existing grammar admits '"' or '\': EmbeddingPin.problems
    // requires Text.isToken(model): non-empty, bounded, well-formed, no whitespace or control.
    assert(Text.isToken(EscapingModel))
    assert(EscapingModel.contains("\"") && EscapingModel.contains("\\"))
    assert(EmbeddingPin(EscapingModel, G.EmbeddingConfig).problems.isEmpty)
    // Control characters are excluded by the same rule; the other fields' grammars exclude both.
    assert(!Text.isToken("model\u0001v1"))
    assert(IndexBinding.nameProblem("releaseId", "a\"b").isDefined)
    assert(!Text.isVersionLabel("config\"v1"))
    assert(IndexBinding.problems(binding).isEmpty)
  }

  test("render then verify: free key order and whitespace in, canonical bytes out, escapes kept") {
    val dir = freshDir()
    val input = dir.resolve("input.json")
    val output = dir.resolve("binding.json")
    Files.write(input, freeFormInput.getBytes(StandardCharsets.UTF_8))
    val (code, out, err) = tool("render", input.toString, output.toString)
    assert(code == IndexBindingTool.ExitOk, err)
    val bytes = Files.readAllBytes(output)
    assert(java.util.Arrays.equals(bytes, binding.bytes.toArray), "exactly IndexBindingV2.bytes")
    val text = new String(bytes, StandardCharsets.UTF_8)
    assert(text.contains("\"embeddingModel\": \"synthetic-\\\"quoted\\\"\\\\model-v1\""), text)
    assert(text.endsWith("}\n") && !text.endsWith("}\n\n"))
    // The report carries the independently computed length and digest; the file holds no report.
    assert(out.contains("render: CREATED"))
    assert(out.contains("bytes=" + bytes.length + " " + sha256(bytes)), out)
    assert(!text.contains("render:"))
    assert(IndexBinding.parse(ByteContent(bytes)) == Right(binding))

    val (vcode, vout, verr) = tool("verify", output.toString)
    assert(vcode == IndexBindingTool.ExitOk, verr)
    assert(vout.contains("verify: OK"))
    assert(vout.contains("bytes=" + bytes.length + " " + sha256(bytes)), vout)
    assert(listing(dir) == Vector("binding.json", "input.json"), "no temporary file is left")
  }

  test("verify rejects one extra LF, reformatted bytes and a v1 binding, each nonzero") {
    val dir = freshDir()
    val valid = binding.bytes.toArray
    val extraLf = dir.resolve("extra-lf.json")
    Files.write(extraLf, valid :+ 0x0a.toByte)
    val written = Files.readAllBytes(extraLf)
    assert(written.length == valid.length + 1)
    assert(java.util.Arrays.equals(written.take(valid.length), valid))
    val (c1, _, e1) = tool("verify", extraLf.toString)
    assert(c1 == IndexBindingTool.ExitInvalid)
    assert(e1.contains("verify: INVALID") && e1.contains("canonical rendering"), e1)
    assert(e1.contains("bytes=" + written.length + " " + sha256(written)), e1)

    val reformatted = dir.resolve("reformatted.json")
    Files.write(reformatted, freeFormInput.getBytes(StandardCharsets.UTF_8))
    val (c2, _, e2) = tool("verify", reformatted.toString)
    assert(c2 == IndexBindingTool.ExitInvalid, e2)

    val v1 = dir.resolve("v1.json")
    val legacy = new VectorLoader(
      new InMemoryVectorStore(IndexMode.Classic),
      new scholarchain.storage.s3.InMemoryObjectStore,
      TestSupport.zones,
      G.VectorBucket,
      TestSupport.timing().retrier
    ).bindingBytes(G.spec(VectorIndexKind.ResearcherProfile))
    Files.write(v1, legacy.toArray)
    val (c3, _, e3) = tool("verify", v1.toString)
    assert(c3 == IndexBindingTool.ExitInvalid)
    assert(e3.contains("storage-vector-index-binding-v1 is not accepted"), e3)
    // Verify never repairs its input.
    assert(java.util.Arrays.equals(Files.readAllBytes(extraLf), written))
  }

  test("render preserves an existing output with different bytes and reports the conflict") {
    val dir = freshDir()
    val input = dir.resolve("input.json")
    val output = dir.resolve("binding.json")
    Files.write(input, freeFormInput.getBytes(StandardCharsets.UTF_8))
    val other = "{\"preexisting\": true}\n".getBytes(StandardCharsets.UTF_8)
    Files.write(output, other)
    val (code, out, err) = tool("render", input.toString, output.toString)
    assert(code == IndexBindingTool.ExitConflict)
    assert(err.contains("render: CONFLICT") && err.contains("preserved"), err)
    assert(err.contains("bytes=" + other.length + " " + sha256(other)), err)
    assert(out.isEmpty)
    assert(java.util.Arrays.equals(Files.readAllBytes(output), other), "existing file untouched")
    assert(listing(dir) == Vector("binding.json", "input.json"), "no temporary file is left")
  }

  test("render accepts an identical existing output and leaves it untouched") {
    val dir = freshDir()
    val input = dir.resolve("input.json")
    val output = dir.resolve("binding.json")
    Files.write(input, freeFormInput.getBytes(StandardCharsets.UTF_8))
    Files.write(output, binding.bytes.toArray)
    val before = Files.getLastModifiedTime(output)
    val (code, out, err) = tool("render", input.toString, output.toString)
    assert(code == IndexBindingTool.ExitOk, err)
    assert(out.contains("render: UNCHANGED"), out)
    assert(Files.getLastModifiedTime(output) == before)
    assert(java.util.Arrays.equals(Files.readAllBytes(output), binding.bytes.toArray))
  }

  test("R10-1 a CREATED output is rw-r--r-- (0644) on a POSIX file system") {
    val dir = freshDir()
    assume(
      Files
        .getFileStore(dir)
        .supportsFileAttributeView(classOf[java.nio.file.attribute.PosixFileAttributeView]),
      "the file system under modules/storage/target has no POSIX attributes"
    )
    val input = dir.resolve("input.json")
    val output = dir.resolve("binding.json")
    Files.write(input, freeFormInput.getBytes(StandardCharsets.UTF_8))
    val (code, _, err) = tool("render", input.toString, output.toString)
    assert(code == IndexBindingTool.ExitOk, err)
    assert(
      java.nio.file.attribute.PosixFilePermissions
        .toString(Files.getPosixFilePermissions(output)) == "rw-r--r--"
    )
  }

  test("R10-2 a failed temporary-file removal warns on stderr and keeps the exit code") {
    val dir = freshDir()
    val input = dir.resolve("input.json")
    val output = dir.resolve("binding.json")
    Files.write(input, freeFormInput.getBytes(StandardCharsets.UTF_8))
    val out = new ByteArrayOutputStream
    val err = new ByteArrayOutputStream
    val failing: Path => Unit = _ => throw new java.io.IOException("injected removal failure")
    val code = IndexBindingTool.render(
      input,
      output,
      new PrintStream(out, true, "UTF-8"),
      new PrintStream(err, true, "UTF-8"),
      failing
    )
    val stdout = out.toString("UTF-8")
    val stderr = err.toString("UTF-8")
    assert(code == IndexBindingTool.ExitOk, stderr)
    assert(stdout.contains("render: CREATED"))
    assert(stderr.contains("render: WARNING temporary file") && stderr.contains("injected"), stderr)
    assert(java.util.Arrays.equals(Files.readAllBytes(output), binding.bytes.toArray))
    // The injected failure left the temporary file; it holds the same bytes (a hard link).
    val leftover = listing(dir).filter(_.startsWith(".binding-render-"))
    assert(leftover.size == 1)
    leftover.foreach(n => Files.delete(dir.resolve(n)))
  }

  test("invalid input, I/O errors and usage errors have distinct nonzero codes") {
    val dir = freshDir()
    val bad = dir.resolve("bad.json")
    val output = dir.resolve("binding.json")
    Files.write(bad, binding.copy(modelFingerprint = "efp1-XYZ").bytes.toArray)
    val (c1, _, e1) = tool("render", bad.toString, output.toString)
    assert(c1 == IndexBindingTool.ExitInvalid && e1.contains("modelFingerprint"), e1)
    assert(!Files.exists(output), "nothing is written for invalid input")
    val (c2, _, _) = tool("render", dir.resolve("missing.json").toString, output.toString)
    assert(c2 == IndexBindingTool.ExitIo)
    val (c3, _, _) = tool("verify", dir.resolve("missing.json").toString)
    assert(c3 == IndexBindingTool.ExitIo)
    val (c4, _, e4) = tool("render", bad.toString)
    assert(c4 == IndexBindingTool.ExitUsage && e4.contains("usage"))
    val (c5, _, _) = tool()
    assert(c5 == IndexBindingTool.ExitUsage)
    assert(
      Set(
        IndexBindingTool.ExitOk,
        IndexBindingTool.ExitUsage,
        IndexBindingTool.ExitInvalid,
        IndexBindingTool.ExitIo,
        IndexBindingTool.ExitConflict
      ).size == 5
    )
  }
}

object IndexBindingToolSpec {

  /** A valid embedding model needing JSON escaping: a double quote and a backslash. */
  val EscapingModel: String = "synthetic-\"quoted\"\\model-v1"

  val spec: VectorIndexSpec =
    G.spec(
      VectorIndexKind.ResearcherProfile,
      embedding = EmbeddingPin(EscapingModel, G.EmbeddingConfig)
    )

  val binding: IndexBindingV2 =
    IndexBinding.expected(
      spec,
      G.VectorBucket,
      Provisioning.ReleaseId,
      Provisioning.declaration(spec)
    )

  private def reversed(v: WireValue): WireValue = v match {
    case WObject(fields) => WObject(fields.reverse.map { case (k, x) => k -> reversed(x) })
    case other           => other
  }

  /** The binding's fields in reverse key order, compact, with surrounding whitespace. */
  lazy val freeFormInput: String = "  \n" + WireJson.render(reversed(binding.wire)) + "\n\n"

  def sha256(bytes: Array[Byte]): String =
    "sha256:" + MessageDigest
      .getInstance("SHA-256")
      .digest(bytes)
      .map(b => f"${b & 0xff}%02x")
      .mkString

  lazy val baseDir: Path = {
    val d = TestSupport.moduleDir.resolve("target/phase7c/binding-tool")
    Files.createDirectories(d)
    d
  }

  def freshDir(): Path = Files.createTempDirectory(baseDir, "case-")

  def listing(dir: Path): Vector[String] = {
    val s = Files.list(dir)
    try s.iterator().asScala.map(_.getFileName.toString).toVector.sorted
    finally s.close()
  }

  def tool(args: String*): (Int, String, String) = {
    val out = new ByteArrayOutputStream
    val err = new ByteArrayOutputStream
    val code = IndexBindingTool.run(
      args.toVector,
      new PrintStream(out, true, "UTF-8"),
      new PrintStream(err, true, "UTF-8")
    )
    (code, out.toString("UTF-8"), err.toString("UTF-8"))
  }
}
