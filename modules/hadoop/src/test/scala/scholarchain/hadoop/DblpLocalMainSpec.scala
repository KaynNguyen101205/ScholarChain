package scholarchain.hadoop

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.file.{Files, Paths}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunId

import DblpTestSupport.*
import PipelineTestSupport.*

// The argv parse and exit wiring of DblpLocalMain. No System.exit, no job, no driver run.
class DblpLocalMainSpec extends AnyFunSuite {

  private val runIdText = "run-" + "0123456789abcdef" * 2
  private val runId = RunId.parse(runIdText).toOption.get

  private val required: Vector[(String, String)] = Vector(
    "--input" -> "/tmp/in.xml",
    "--evidence-class" -> "SYNTHETIC",
    "--snapshot" -> "snap-1",
    "--run-id" -> runIdText,
    "--run-root" -> "/tmp/root",
    "--base-commit" -> "abc123",
    "--tree-statement" -> "clean tree"
  )

  private def argv(pairs: Seq[(String, String)]): Array[String] =
    pairs.flatMap { case (k, v) => Seq(k, v) }.toArray

  private def stream(): (ByteArrayOutputStream, PrintStream) = {
    val bytes = new ByteArrayOutputStream()
    (bytes, new PrintStream(bytes, true, "UTF-8"))
  }

  private def result(outcome: RunOutcome, detail: String = "detail"): PipelineResult =
    PipelineResult(
      outcome,
      detail,
      None,
      runId,
      Paths.get("/tmp/root/snapshot=snap-1/run=" + runIdText),
      Vector.empty,
      Vector.empty,
      None,
      0L,
      0L,
      0L,
      false,
      "NOT_STAGED"
    )

  test("required flags parse with defaults and design bounds") {
    val params = DblpLocalMain.parse(argv(required)).toOption.get
    assertResult(Paths.get("/tmp/in.xml"))(params.input)
    assertResult(EvidenceClass.Synthetic)(params.evidenceClass)
    assertResult("snap-1")(params.snapshot)
    assertResult(runId)(params.runId)
    assertResult(Paths.get("/tmp/root"))(params.runRoot)
    assertResult("abc123")(params.baseCommit)
    assertResult("clean tree")(params.treeStatement)
    assertResult(1L << 30)(params.splitBytes)
    assertResult(2)(params.reducers)
    assertResult(None)(params.declarations)
    assertResult(PipelineBounds.design)(params.bounds)
  }

  test("optional flags parse, in any order") {
    val optional = Vector(
      "--declarations" -> "/tmp/d.dtd",
      "--reducers" -> "4",
      "--split-bytes" -> "65536"
    )
    val params = DblpLocalMain.parse(argv(optional ++ required.reverse)).toOption.get
    assertResult(65536L)(params.splitBytes)
    assertResult(4)(params.reducers)
    assertResult(Some(Paths.get("/tmp/d.dtd")))(params.declarations)
    assertResult(PipelineBounds.design)(params.bounds)
  }

  test("all three evidence classes parse") {
    for (e <- EvidenceClass.values) {
      val pairs = required.map(p => if (p._1 == "--evidence-class") p._1 -> e.wire else p)
      assertResult(e)(DblpLocalMain.parse(argv(pairs)).toOption.get.evidenceClass)
    }
  }

  test("each missing required flag is refused") {
    for ((name, _) <- required)
      assert(DblpLocalMain.parse(argv(required.filter(_._1 != name))).isLeft, name)
  }

  test("unknown, duplicate and valueless flags are refused") {
    assert(DblpLocalMain.parse(argv(required :+ ("--bogus" -> "x"))).isLeft)
    assert(DblpLocalMain.parse(argv(required :+ ("--snapshot" -> "other"))).isLeft)
    assert(DblpLocalMain.parse(argv(required) :+ "--reducers").isLeft)
    assert(DblpLocalMain.parse(argv(required) ++ Array("--reducers", "--declarations")).isLeft)
    assert(DblpLocalMain.parse(argv(required) ++ Array("--reducers", "")).isLeft)
    assert(DblpLocalMain.parse(Array("stray") ++ argv(required)).isLeft)
    assert(DblpLocalMain.parse(Array.empty[String]).isLeft)
  }

  test("bad numbers, evidence class and run ID are refused without echoing the value") {
    def bad(name: String, value: String) =
      DblpLocalMain.parse(argv(required :+ (name -> value)))
    assert(bad("--split-bytes", "ten").isLeft)
    assert(bad("--split-bytes", "1.5").isLeft)
    assert(bad("--reducers", "x").isLeft)
    assert(bad("--reducers", "99999999999").isLeft)
    def replaced(name: String, value: String) =
      DblpLocalMain.parse(argv(required.map(p => if (p._1 == name) name -> value else p)))
    val secret = "s3cr3t-value"
    val evidence = replaced("--evidence-class", secret)
    val id = replaced("--run-id", secret)
    assert(evidence.isLeft && id.isLeft)
    assert(!evidence.left.toOption.get.contains(secret))
    assert(!id.left.toOption.get.contains(secret))
    assert(replaced("--run-id", "run-ABCDEF").isLeft)
    assert(replaced("--evidence-class", "synthetic").isLeft)
  }

  test("a parse failure creates no file or directory and never calls the runner") {
    val root = freshRoot("local-main-badargv")
    val pairs = required.map(p => if (p._1 == "--run-root") "--run-root" -> root.toString else p)
    var calls = 0
    val (_, out) = stream()
    val (errBytes, err) = stream()
    val code = DblpLocalMain.execute(
      argv(pairs.filter(_._1 != "--snapshot")),
      _ => { calls += 1; result(RunOutcome.Succeeded) },
      out,
      err
    )
    assertResult(2)(code)
    assertResult(0)(calls)
    assert(!Files.exists(root))
    assert(errBytes.toString("UTF-8").contains("usage:"))
  }

  test("a good argv calls the runner once with the parsed params and exits with its code") {
    for (outcome <- RunOutcome.values) {
      var seen = Vector.empty[PipelineParams]
      val (outBytes, out) = stream()
      val (errBytes, err) = stream()
      val code = DblpLocalMain.execute(
        argv(required),
        p => { seen = seen :+ p; result(outcome) },
        out,
        err
      )
      assertResult(outcome.exitCode)(code)
      assertResult(1)(seen.size)
      assertResult(DblpLocalMain.parse(argv(required)).toOption.get)(seen.head)
      assertResult(PipelineBounds.design)(seen.head.bounds)
      val text = outBytes.toString("UTF-8")
      assert(text.contains("outcome=" + outcome.wire), text)
      assert(text.contains("runDir=/tmp/root/snapshot=snap-1/run=" + runIdText), text)
      assert(text.contains("runCompletion=NOT_STAGED"), text)
      assert(text.trim.endsWith(" detail=detail"), text)
      assertResult("")(errBytes.toString("UTF-8"))
    }
  }

  test("the detail is emitted once on one line, escaped, with stderr empty") {
    val detail = "first line\nsecond\r\nthird \\ end"
    val (outBytes, out) = stream()
    val (errBytes, err) = stream()
    val code = DblpLocalMain.execute(
      argv(required),
      _ => result(RunOutcome.Failed, detail),
      out,
      err
    )
    assertResult(RunOutcome.Failed.exitCode)(code)
    val text = outBytes.toString("UTF-8")
    assertResult(1)(text.linesIterator.size)
    assert(text.endsWith("\n") && text.count(_ == '\n') == 1, text)
    val escaped = "first line\\nsecond\\r\\nthird \\\\ end"
    assert(text.trim.endsWith(" detail=" + escaped), text)
    assertResult(1)(text.sliding(escaped.length).count(_ == escaped))
    assert(text.startsWith("outcome=FAILED runDir="), text)
    assertResult("")(errBytes.toString("UTF-8"))
  }

  test("a distinctive single-line detail appears exactly once, unchanged") {
    val marker = "distinctive-detail-7f3a"
    val (outBytes, out) = stream()
    DblpLocalMain.execute(argv(required), _ => result(RunOutcome.Refused, marker), out, stream()._2)
    assertResult(1)(outBytes.toString("UTF-8").split(marker, -1).length - 1)
  }

  test("production wiring is the driver with the production seams") {
    val relative = "modules/hadoop/src/main/scala/scholarchain/hadoop/DblpLocalMain.scala"
    val source = new String(
      Files.readAllBytes(repositoryRoot.resolve(relative)),
      java.nio.charset.StandardCharsets.UTF_8
    )
    val code = source.replaceAll("(?m)^\\s*(\\*|//).*$", "")
    val driverCall = "DblpPipeline\\.run\\(".r
    assert(source.contains("DblpPipeline.run(params, PipelineSeams.production)"))
    assert(source.contains("execute(args, production, System.out, System.err)"))
    assertResult(1)(driverCall.findAllIn(code).size)
  }
}
