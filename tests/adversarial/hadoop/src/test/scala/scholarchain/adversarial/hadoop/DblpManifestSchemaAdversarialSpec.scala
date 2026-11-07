package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{WireJson, WireValue}
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// EXT-2, schema-invalid completion manifests that are valid JSON.
//
// Specification: design section 7. A job completion holds the job name, run ID, snapshot, input
// digests, and each output file's path, size and SHA-256; a run completion names the job
// completions. A manifest whose arrays hold null, a primitive, or an object without those
// fields is not that record, so a consumer must refuse it rather than read the valid part of it
// (amendment 2: never skip uncertain content silently; human order ext/00, EXT-2). Reason codes
// are measured, not pinned: the specification names none for this.
//
// Each case is a copy of a real published run with one JSON edit. Controls show that the same
// edit machinery, applied with no change in meaning, is accepted, so a refusal comes from the
// invalid member. For J08 the run completion is re-pointed at the edited manifest's SHA-256, so
// only the invalid member can cause refusal. That a run completion names the SHA-256 of the job
// completion's bytes is checked first on the unedited run, not assumed.
class DblpManifestSchemaAdversarialSpec extends AnyFunSuite {

  import WireValue._

  private val doc = document(
    inproceedings("man/1", Seq("Man One", "Man Two", "Man Three"), "Manifest One"),
    inproceedings("man/2", Seq("Man Four", "Man Five"), "Manifest Two")
  )

  private lazy val base: Run = {
    val r = runBytes("manifest-base", doc)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    r
  }

  private val j01 = JobNames.Extract
  private val j08 = JobNames.Pairs
  private def manifestRel(job: String) =
    s"$job/${PublicationLayout.OutputDirName}/${PublicationLayout.JobCompletionFile}"
  private val runCompletionRel = PublicationLayout.RunCompletionFile

  // ---- JSON editing ----------------------------------------------------------------------------

  private def fieldsOf(bytes: Array[Byte]): Vector[(String, WireValue)] =
    WireJson.parse(new String(bytes, StandardCharsets.UTF_8)) match {
      case Right(WObject(fields)) => fields
      case other                  => fail(s"not a JSON object: $other")
    }

  private def render(fields: Vector[(String, WireValue)]): Array[Byte] =
    WireJson.render(WObject(fields)).getBytes(StandardCharsets.UTF_8)

  private def items(v: WireValue): Vector[WireValue] = v match {
    case WArray(xs) => xs
    case other      => fail(s"not an array: $other")
  }

  private def obj(v: WireValue): Vector[(String, WireValue)] = v match {
    case WObject(fs) => fs
    case other       => fail(s"not an object: $other")
  }

  /** Rewrites one top-level array field. */
  private def editArray(
      field: String
  )(f: Vector[WireValue] => Vector[WireValue]): Array[Byte] => Array[Byte] =
    bytes =>
      render(fieldsOf(bytes).map { case (k, v) =>
        if (k == field) k -> WArray(f(items(v))) else k -> v
      })

  private def sha(bytes: Array[Byte]): String = "sha256:" + sha256Hex(bytes)

  /** A copy of the base run directory with the edits applied to the named relative paths. */
  private def copyRun(label: String, edits: Map[String, Array[Byte] => Array[Byte]]): Path = {
    val target = freshWorkDir(label)
      .resolve("runs")
      .resolve("snapshot=" + base.snapshot)
      .resolve("run=" + base.runId.value)
    // A file the local runner deletes under the base run's hadoop-tmp during the copy is counted
    // and left out (4J-0 G-3); every other read failure is rethrown.
    val vanishable = VanishTolerance.vanishableRootOf(base.runDir)
    regularFiles(base.runDir).foreach { file =>
      val rel = base.runDir.relativize(file).toString
      VanishTolerance.readTolerant(file, vanishable).foreach { bytes =>
        val out = target.resolve(rel)
        Files.createDirectories(out.getParent)
        Files.write(out, edits.get(rel).map(_(bytes)).getOrElse(bytes))
      }
    }
    target
  }

  /** Edits J08's manifest, then points the run completion's J08 entry at the edited bytes. */
  private def copyWithJ08Edit(label: String, edit: Array[Byte] => Array[Byte]): Path = {
    val edited = edit(Files.readAllBytes(base.runDir.resolve(manifestRel(j08))))
    val repoint = editArray("jobs")(_.map { j =>
      val fs = obj(j)
      if (fs.exists { case (k, v) => k == "job" && v == WString(j08) })
        WObject(fs.map { case (k, v) =>
          if (k == "completionSha256") k -> WString(sha(edited)) else k -> v
        })
      else j
    })
    copyRun(label, Map(manifestRel(j08) -> (_ => edited), runCompletionRel -> repoint))
  }

  private def openJ01(runDir: Path) =
    PublicationGate.open(
      localFs,
      PublicationLayout.outputOf(hadoopPath(runDir), j01),
      j01,
      base.runId,
      base.snapshot
    )

  private def openPairs(runDir: Path) =
    PublicationGate.openPairs(localFs, hadoopPath(runDir), base.runId, base.snapshot)

  private def wire[A](gate: Either[PublicationRefused, A]): String =
    gate.fold(r => r.reason.wire, _ => "ACCEPTED")

  // ---- invalid members ---------------------------------------------------------------------------

  private def firstOf(xs: Vector[WireValue]) = xs.headOption.getOrElse(fail("empty array"))
  private def without(name: String)(v: WireValue) = WObject(obj(v).filterNot(_._1 == name))
  private def retyped(name: String, value: WireValue)(v: WireValue) =
    WObject(obj(v).map { case (k, x) => if (k == name) k -> value else k -> x })

  /** Edits for an array of digest objects (`inputs` or `files`). Each keeps every valid member,
    * except the first, which replaces the array, so the valid entries stay listed where they can.
    */
  private def digestArrayCases(field: String): Vector[(String, Array[Byte] => Array[Byte])] = {
    def add(extra: Vector[WireValue] => Vector[WireValue]) = editArray(field)(xs => xs ++ extra(xs))
    Vector(
      s"$field replaced by [null]" -> editArray(field)(_ => Vector(WNull)),
      s"$field with null appended" -> add(_ => Vector(WNull)),
      s"$field with a number appended" -> add(_ => Vector(WNumber("1"))),
      s"$field with a string appended" -> add(_ => Vector(WString("x"))),
      s"$field with true appended" -> add(_ => Vector(WBool(true))),
      s"$field with an array appended" -> add(_ => Vector(WArray(Vector.empty))),
      s"$field mixed: null first, a number last" -> editArray(field)(xs =>
        WNull +: xs :+ WNumber("7")
      ),
      s"$field with an empty object appended" -> add(_ => Vector(WObject(Vector.empty))),
      // A copy of a valid member with one field removed or retyped. A reader that dropped the
      // member, or read the bad field as a default, would still find the valid original.
      s"$field with a copy lacking path" -> add(xs => Vector(without("path")(firstOf(xs)))),
      s"$field with a copy lacking bytes" -> add(xs => Vector(without("bytes")(firstOf(xs)))),
      s"$field with a copy lacking sha256" -> add(xs => Vector(without("sha256")(firstOf(xs)))),
      s"$field with a copy whose bytes is a string" -> add { xs =>
        val b = obj(firstOf(xs)).collectFirst { case ("bytes", WNumber(t)) => t }.getOrElse("0")
        Vector(retyped("bytes", WString(b))(firstOf(xs)))
      },
      s"$field with a copy whose sha256 is a number" -> add(xs =>
        Vector(retyped("sha256", WNumber("0"))(firstOf(xs)))
      )
    )
  }

  private def check(
      label: String,
      cases: Vector[(String, Path)],
      gate: Path => Either[PublicationRefused, ?]
  ): Unit = {
    val observed = cases.map { case (name, dir) => name -> gate(dir) }
    observed.foreach { case (name, g) => measure(s"ext2 $label case=$name gate=${wire(g)}") }
    val accepted = observed.collect { case (name, g) if g.isRight => name }
    assertResult(Vector.empty, s"$label accepted a schema-invalid manifest")(accepted)
  }

  // ---- tests -------------------------------------------------------------------------------------

  test(
    "controls: the unedited run, and a re-rendered manifest with the same meaning, are accepted"
  ) {
    assert(openJ01(base.runDir).isRight)
    assert(openPairs(base.runDir).isRight)
    // The run completion names the SHA-256 of each job completion's bytes.
    val jobs =
      items(fieldsOf(Files.readAllBytes(base.runDir.resolve(runCompletionRel))).toMap.apply("jobs"))
    val named = jobs.map(obj).map(_.toMap).map(m => m("job") -> m("completionSha256")).toMap
    Vector(j01, JobNames.Team, j08).foreach { job =>
      assertResult(WString(sha(Files.readAllBytes(base.runDir.resolve(manifestRel(job))))), job)(
        named(WString(job))
      )
    }
    val same = editArray("files")(identity)
    assert(openJ01(copyRun("manifest-j01-same", Map(manifestRel(j01) -> same))).isRight)
    assert(openPairs(copyWithJ08Edit("manifest-j08-same", same)).isRight)
    assert(
      openPairs(
        copyRun("manifest-run-same", Map(runCompletionRel -> editArray("jobs")(identity)))
      ).isRight
    )
  }

  test(
    "control: a valid empty files array, on output that holds no file, is not refused for being empty"
  ) {
    // A J01 output reduced to _SUCCESS and its manifest, with files []. Every listed file matches
    // and no unlisted file exists, so section 7 rules 1 to 3 hold.
    val target = freshWorkDir("manifest-j01-empty")
      .resolve("runs")
      .resolve("snapshot=" + base.snapshot)
      .resolve("run=" + base.runId.value)
    val out = s"$j01/${PublicationLayout.OutputDirName}/"
    val vanishable = VanishTolerance.vanishableRootOf(base.runDir)
    regularFiles(base.runDir).foreach { file =>
      val rel = base.runDir.relativize(file).toString
      val keep =
        !rel.startsWith(out) || rel == out + PublicationLayout.SuccessMarker || rel == manifestRel(
          j01
        )
      if (keep) VanishTolerance.readTolerant(file, vanishable).foreach { bytes =>
        val o = target.resolve(rel)
        Files.createDirectories(o.getParent)
        Files.write(
          o,
          if (rel == manifestRel(j01)) editArray("files")(_ => Vector.empty)(bytes) else bytes
        )
      }
    }
    val g = openJ01(target)
    measure(s"ext2 j01 case=files [] on an empty output gate=${wire(g)}")
    assert(g.isRight, s"a valid empty files array was refused: ${wire(g)}")
    val inputsEmpty = openJ01(
      copyRun(
        "manifest-j01-noinputs",
        Map(manifestRel(j01) -> editArray("inputs")(_ => Vector.empty))
      )
    )
    measure(s"ext2 j01 case=inputs [] (measured only) gate=${wire(inputsEmpty)}")
  }

  test("J01 job completion: null, primitive, mixed and incomplete members are refused by open") {
    val cases = (digestArrayCases("inputs") ++ digestArrayCases("files")).zipWithIndex.map {
      case ((name, edit), i) =>
        name -> copyRun(s"manifest-j01-$i", Map(manifestRel(j01) -> edit))
    }
    check("j01", cases, openJ01)
  }

  test(
    "J08 job completion, re-pointed by the run completion: invalid members are refused by openPairs"
  ) {
    val cases = (digestArrayCases("inputs") ++ digestArrayCases("files")).zipWithIndex.map {
      case ((name, edit), i) =>
        name -> copyWithJ08Edit(s"manifest-j08-$i", edit)
    }
    check("j08", cases, openPairs)
  }

  test(
    "run completion jobs: null, primitive, mixed and incomplete members are refused by openPairs"
  ) {
    def add(extra: Vector[WireValue] => Vector[WireValue]) =
      editArray("jobs")(xs => xs ++ extra(xs))
    def j08Entry(xs: Vector[WireValue]) =
      xs.find(j => obj(j).contains("job" -> WString(j08))).getOrElse(fail("no J08 entry"))
    val edits: Vector[(String, Array[Byte] => Array[Byte])] = Vector(
      "jobs with null appended" -> add(_ => Vector(WNull)),
      "jobs with a number appended" -> add(_ => Vector(WNumber("1"))),
      "jobs with a string appended" -> add(_ => Vector(WString("x"))),
      "jobs with true appended" -> add(_ => Vector(WBool(true))),
      "jobs mixed: null first, a number last" -> editArray("jobs")(xs =>
        WNull +: xs :+ WNumber("7")
      ),
      "jobs with an empty object appended" -> add(_ => Vector(WObject(Vector.empty))),
      "jobs with a copy of J08 lacking job" -> add(xs => Vector(without("job")(j08Entry(xs)))),
      "jobs with a copy of J08 lacking completionSha256" -> add(xs =>
        Vector(without("completionSha256")(j08Entry(xs)))
      ),
      "jobs with a copy of J08 whose completionSha256 is a number" ->
        add(xs => Vector(retyped("completionSha256", WNumber("0"))(j08Entry(xs)))),
      "jobs with a copy of J08 whose job is null" -> add(xs =>
        Vector(retyped("job", WNull)(j08Entry(xs)))
      )
    )
    val cases = edits.zipWithIndex.map { case ((name, edit), i) =>
      name -> copyRun(s"manifest-run-$i", Map(runCompletionRel -> edit))
    }
    check("run-completion", cases, openPairs)
  }
}
