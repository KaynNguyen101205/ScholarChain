package scholarchain.rag.runtime

import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scholarchain.domain.WireJson

/** Replay entry point for the SYNTHETIC_FIXTURE runtime slice.
  *
  * {{{
  * rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question <ID> [--inject <CASE>]
  *     [--fail <PORT>] [--timeout <PORT>] [--timeout-ms <n>] [--semantic-empty]
  *     [--max-bundle-items <n>] --out <dir under target/>
  * }}}
  *
  * Writes trace.json, answer.json and audit.json to the output directory and prints the trace. Exit
  * codes: 0 trace written with an answer (possibly abstained); 3 trace written with a typed runtime
  * failure; 4 trace written but an injection premise did not hold on the host bundle; 2 usage error
  * (unknown question, unknown case, missing or unsafe --out).
  */
object FixtureTraceMain {

  val usage: String =
    "usage: FixtureTraceMain --question <ID> [--inject <CASE>] [--fail <PORT>] [--timeout <PORT>] [--timeout-ms <n>] [--semantic-empty] [--max-bundle-items <n>] --out <dir under target/>"

  final case class Options(
      question: Option[String] = None,
      inject: Option[String] = None,
      out: Option[String] = None,
      fail: Vector[String] = Vector.empty,
      hang: Vector[String] = Vector.empty,
      semanticEmpty: Boolean = false,
      timeoutMs: Option[Long] = None,
      maxBundleItems: Option[Int] = None
  )

  def parse(args: List[String], o: Options = Options()): Either[String, Options] = args match {
    case Nil                       => Right(o)
    case "--question" :: v :: rest => parse(rest, o.copy(question = Some(v)))
    case "--inject" :: v :: rest   => parse(rest, o.copy(inject = Some(v)))
    case "--out" :: v :: rest      => parse(rest, o.copy(out = Some(v)))
    case "--fail" :: v :: rest     => parse(rest, o.copy(fail = o.fail :+ v))
    case "--timeout" :: v :: rest  => parse(rest, o.copy(hang = o.hang :+ v))
    case "--max-bundle-items" :: v :: rest if v.matches("[0-9]{1,4}") =>
      parse(rest, o.copy(maxBundleItems = Some(v.toInt)))
    case "--timeout-ms" :: v :: rest if v.matches("[0-9]{1,6}") =>
      parse(rest, o.copy(timeoutMs = Some(v.toLong)))
    case "--semantic-empty" :: rest => parse(rest, o.copy(semanticEmpty = true))
    case other :: _                 => Left("unknown or incomplete argument: " + other)
  }

  private def port(name: String): Either[String, PortName] =
    PortName.values
      .find(_.toString == name)
      .toRight(
        "unknown port " + name + "; expected one of " + PortName.values.mkString(", ")
      )

  /** The --out directory must be relative, inside the working directory, and under a `target`
    * directory, so a replay can never write outside build output.
    */
  def safeOut(raw: String): Either[String, Path] = {
    val p = Paths.get(raw).normalize()
    val names = (0 until p.getNameCount).map(i => p.getName(i).toString)
    if (p.isAbsolute) Left("--out must be a relative path under target/")
    else if (names.headOption.contains("..") || names.contains(".."))
      Left("--out must not leave the working directory")
    else if (!names.contains("target")) Left("--out must be under a target/ directory")
    else Right(p)
  }

  def execute(args: Array[String], out: PrintStream, err: PrintStream): Int = {
    val fixture = RuntimeFixture.load
    val parsed = for {
      o <- parse(args.toList)
      qid <- o.question.toRight("--question is required")
      q <- fixture
        .question(qid)
        .toRight(
          "unknown question " + qid + "; expected one of " + fixture.questions
            .map(_.id)
            .mkString(", ")
        )
      inj <- o.inject match {
        case None    => Right(None)
        case Some(c) =>
          InjectionCases
            .byId(c)
            .map(Some(_))
            .toRight(
              "unknown injection case " + c + "; expected one of " + InjectionCases.ids
                .mkString(", ")
            )
      }
      dir <- o.out.toRight("--out is required").flatMap(safeOut)
      fails <- o.fail.foldLeft[Either[String, Vector[PortName]]](Right(Vector.empty))((a, n) =>
        a.flatMap(v => port(n).map(v :+ _))
      )
      hangs <- o.hang.foldLeft[Either[String, Vector[PortName]]](Right(Vector.empty))((a, n) =>
        a.flatMap(v => port(n).map(v :+ _))
      )
    } yield (o, q, inj, dir, fails, hangs)

    parsed match {
      case Left(message) =>
        err.println("FixtureTraceMain: " + message)
        err.println(usage)
        2
      case Right((o, q, inj, dir, fails, hangs)) =>
        val faults = new FaultInjector
        fails.foreach(p => faults.set(p, FaultMode.FAIL))
        hangs.foreach(p => faults.set(p, FaultMode.HANG))
        if (o.semanticEmpty) faults.set(PortName.SEMANTIC_SOURCE, FaultMode.EMPTY)
        val base = RuntimeConfig.default
        val timed = o.timeoutMs.fold(base)(ms =>
          StageName.values.foldLeft(base)((c, s) => c.withTimeout(s, ms))
        )
        val config = o.maxBundleItems.fold(timed)(n => timed.copy(maxBundleItems = n))
        val pipeline = RuntimePipeline.fixture(config = config, faults = faults, fixture = fixture)
        inj.foreach(c =>
          if (c.hostQuestion != q.id)
            err.println(
              "FixtureTraceMain: note: the documented host question of " + c.caseId + " is " + c.hostQuestion
            )
        )
        val result =
          pipeline.run(PlanRequest(q.queryId, q.text), inj.map(_.injection).toVector, Some(q.id))
        val trace = Js.pretty(TraceJson.trace(result))
        Files.createDirectories(dir)
        Files.write(dir.resolve("trace.json"), trace.getBytes(StandardCharsets.UTF_8))
        Files.write(
          dir.resolve("answer.json"),
          Js.pretty(result.answer.fold(Js.nul)(a => scholarchain.domain.AnswerResponse.toWire(a)))
            .getBytes(StandardCharsets.UTF_8)
        )
        Files.write(
          dir.resolve("audit.json"),
          Js.pretty(TraceJson.audit(result.audit)).getBytes(StandardCharsets.UTF_8)
        )
        out.print(trace)
        out.println(
          "FixtureTraceMain: wrote " + dir.resolve(
            "trace.json"
          ) + ", answer.json and audit.json (" + SyntheticFixtureLabel + ")"
        )
        if (result.injectionPremises.exists(!_.satisfied)) {
          err.println(
            "FixtureTraceMain: an injection premise does not hold on this bundle: " + result.injectionPremises
              .filterNot(_.satisfied)
              .map(_.caseId)
              .mkString(", ")
          )
          4
        } else if (result.failure.isDefined) {
          err.println(
            "FixtureTraceMain: typed runtime failure " + result.failure.get.code + " at stage " + result.failure.get.stage
          )
          3
        } else 0
    }
  }

  def main(args: Array[String]): Unit = {
    val code = execute(args, System.out, System.err)
    System.out.flush()
    if (code != 0) sys.exit(code)
  }
}

/** Compares two replay directories' trace.json files. Only the named non-deterministic audit fields
  * may differ. Exit 0 when the deterministic fields are identical, 1 otherwise, 2 on usage error.
  */
object TraceDiffMain {
  def execute(args: Array[String], out: PrintStream, err: PrintStream): Int = args.toList match {
    case a :: b :: Nil =>
      def load(d: String) = WireJson.parse(
        new String(Files.readAllBytes(Paths.get(d, "trace.json")), StandardCharsets.UTF_8)
      )
      (load(a), load(b)) match {
        case (Right(x), Right(y)) =>
          val (unexpected, allowedDiffs) = TraceDiff.compare(x, y)
          val viewsEqual = WireJson.render(TraceDiff.deterministicView(x)) == WireJson.render(
            TraceDiff.deterministicView(y)
          )
          out.println(
            "TraceDiff: allowed non-deterministic fields: " + TraceDiff.allowed.mkString(", ")
          )
          out.println(
            "TraceDiff: differing allowed fields (" + allowedDiffs.size + "): " + allowedDiffs
              .mkString(", ")
          )
          out.println(
            "TraceDiff: differing deterministic fields (" + unexpected.size + "): " + unexpected
              .mkString(", ")
          )
          out.println("TraceDiff: deterministic views byte-identical: " + viewsEqual)
          if (unexpected.isEmpty && viewsEqual) 0 else 1
        case _ =>
          err.println("TraceDiff: a trace.json could not be parsed")
          2
      }
    case _ =>
      err.println("usage: TraceDiffMain <run1 dir> <run2 dir>")
      2
  }

  def main(args: Array[String]): Unit = {
    val code = execute(args, System.out, System.err)
    System.out.flush()
    if (code != 0) sys.exit(code)
  }
}
