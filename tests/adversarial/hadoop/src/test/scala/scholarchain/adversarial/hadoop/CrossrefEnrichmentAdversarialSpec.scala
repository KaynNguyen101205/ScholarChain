package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Phase 4H H5 (work order phase-4h/07): the independent comparison of the Crossref enrichment.
// Build variant: the hadoop project's Test configuration, Scala 3, against `core`.
//
// Expected values come from two files recorded at H2, before any 4H implementation existed
// (phase-4h/05), and frozen since:
//   - expected/crossref-enrichment.expected.json: IR-S2 and IR-S1 (J03 and J04) and the measurement
//     of policy dblp-crossref-field-comparison-v1 on the tracked inputs;
//   - expected/crossref-enrichment-vectors.independent.json: synthetic, hand-checkable vectors.
// Both are written by tests/adversarial/hadoop/tools/expected_crossref_enrichment.py (python3 -I -B,
// standard library only), which was written from the policy and the allowed inputs of 06 A-3 and
// never read the implementation. Both are pinned by SHA-256 before anything is compared.
//
// Labels: a test named "OBSERVED: ..." runs on the tracked real inputs; a test named
// "DEFENSIVE: ..." uses the synthetic vectors only and is never a claim about the cohort.
//
// Projection rules (stated, so a reader can judge a disagreement against the policy text):
//   - RunIds: each run's own RunId is replaced by <ID_RUN>, <DBLP_RUN> or <SOURCE_RUN> (07 F1);
//   - ORCID values are compared as lowercase hex SHA-256 of the normalized value (H-7);
//   - a work's orcidSet class list is a set (policy 5.6): both sides are sorted before comparing;
//   - list order is not a policy rule: works, J5 conflicts and ORCID groups are sorted on both
//     sides by their IDs;
//   - the report lists a run under partitionByRun only when the run has a work in B; the expected
//     file lists both runs, so a run that is absent from the report must be empty in the expected
//     file.
// Owner of any failure: hadoop-engineer (LocalEnrichmentReport, EnrichmentPolicy, the identifier
// driver), unless the investigation shows the expected value wrong, which needs an orchestrator
// ruling; the frozen files are never edited here.
class CrossrefEnrichmentAdversarialSpec extends AnyFunSuite {

  private val ExpectedPath =
    "tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment.expected.json"
  private val VectorsPath =
    "tests/adversarial/hadoop/src/test/resources/expected/" +
      "crossref-enrichment-vectors.independent.json"
  private val ExpectedSha256 = "2f60381af281ec1b09e4533226979e35bdae67d0c7cf51f7be6d6a8cb1dc68a3"
  private val VectorsSha256 = "5cf0f77b1ff1670d6e5f3e9baa9332d25437d265b674ba5a388c3c7466711eff"

  private val PolicyPath = "modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md"
  private val PolicySha256 = "0ae20590c60e9ede23252ff84f83315d276b1a0aa7f86e8ba900c09ee0fa0421"
  private val ProvenancePath =
    "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl"
  private val ProvenanceSha256 = "0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f"
  private val S2Sample = "datasets/samples/dblp-real/dblp-real-sample.xml"
  private val S2Sha256 = "93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4"
  private val RawPart = "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml"
  private val RawDeclarations = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"

  private val Runs = Vector("IR-S2", "IR-S1")

  private def hex(bytes: Array[Byte]): String = IdHash.hex(IdHash.sha256(bytes))
  private def bytesOf(relative: String): Array[Byte] =
    Files.readAllBytes(repositoryRoot.resolve(relative))

  /** A pinned file: read only after its SHA-256 equals the recorded one. */
  private def pinned(relative: String, sha: String): ujson.Value = {
    val bytes = bytesOf(relative)
    if (hex(bytes) != sha) throw new AssertionError(s"$relative changed: ${hex(bytes)}")
    ujson.read(bytes)
  }

  private lazy val expected: ujson.Value = pinned(ExpectedPath, ExpectedSha256)
  private lazy val vectors: ujson.Value = pinned(VectorsPath, VectorsSha256)

  // ---- the tracked-input runs (07 F1 labels), built in fresh roots ------------------------------

  private final case class Built(
      s2: DblpAdversarialSupport.Run,
      s1: DblpAdversarialSupport.Run,
      crossref: SourceAdversarialSupport.SRun,
      ir: Map[String, IdentifierAdversarialSupport.IRun],
      report: ujson.Value,
      status: String
  ) {
    def dblp(run: String): DblpAdversarialSupport.Run = if (run == "IR-S2") s2 else s1

    /** Each run's own RunIds, mapped to the placeholders of 07 F1. */
    def placeholders(run: String): Vector[(String, String)] =
      Vector(
        ir(run).runId.value -> "<ID_RUN>",
        dblp(run).runId.value -> "<DBLP_RUN>",
        crossref.runId.value -> "<SOURCE_RUN>"
      )
  }

  private def label(run: String): String = expected("labels")(run).str

  private def build(name: String, reducers: Int): Built = {
    val ids = IdentifierAdversarialSupport
    def dblpRun(
        tag: String,
        input: String,
        snapshot: String,
        evidence: EvidenceClass,
        declarations: Option[String]
    ) = {
      val root = freshWorkDir(s"$name-$tag")
      val params = DblpAdversarialSupport.paramsFor(
        root,
        repositoryRoot.resolve(input),
        reducers = reducers,
        declarations = declarations.map(repositoryRoot.resolve),
        snapshot = snapshot,
        evidence = evidence
      )
      ids.requireSucceeded(DblpAdversarialSupport.runParams(root, params))
    }
    val s2 = dblpRun("s2", S2Sample, label("S2 J01"), EvidenceClass.RealReserialized, None)
    val s1 = dblpRun(
      "s1",
      RawPart,
      label("S1 J01"),
      EvidenceClass.RealRawExtract,
      Some(RawDeclarations)
    )
    val crossref = {
      val root = freshWorkDir(s"$name-crossref")
      val params = SourceAdversarialSupport.paramsFor(
        root,
        CrossrefAdversarialSupport.sample,
        reducers = reducers,
        snapshot = label("Crossref J02"),
        source = SourceType.Crossref,
        evidence = SourceEvidenceClass.RealApiSample
      )
      ids.requireSucceeded(SourceAdversarialSupport.runParams(root, params))
    }
    def identifier(run: String, dblp: DblpAdversarialSupport.Run) = {
      val root = freshWorkDir(s"$name-${run.toLowerCase}")
      val params = ids
        .identifierParams(
          root,
          Vector(ids.up(dblp), ids.up(crossref)),
          reducers = reducers,
          snapshot = label(run)
        )
        .copy(sourceType = SourceType.Crossref)
      val r = ids.IRun(root, params, IdentifierPipeline.run(params, IdentifierSeams.production))
      if (r.outcome != RunOutcome.Succeeded) throw new AssertionError(s"$run: ${r.describe}")
      r
    }
    val ir = Map("IR-S2" -> identifier("IR-S2", s2), "IR-S1" -> identifier("IR-S1", s1))
    val out = freshWorkDir(s"$name-report")
    val request = LocalEnrichmentReport.Request(
      ir("IR-S2").runDir,
      ir("IR-S2").runId,
      ir("IR-S1").runDir,
      ir("IR-S1").runId,
      out,
      repositoryRoot.resolve(ProvenancePath),
      ProvenanceSha256,
      repositoryRoot.resolve(PolicyPath),
      PolicySha256
    )
    val result = LocalEnrichmentReport
      .write(DblpAdversarialSupport.localFs, request)
      .fold(m => throw new AssertionError(m), identity)
    val onDisk = fileText(out.resolve(LocalEnrichmentReport.ReportFile))
    assert(onDisk == result.text, "the written report is the decided one")
    Built(s2, s1, crossref, ir, ujson.read(onDisk), result.status)
  }

  private lazy val r2: Built = build("enrich-r2", reducers = 2)
  private lazy val r1: Built = build("enrich-r1", reducers = 1)

  // ---- reading, only through the gates ------------------------------------------------------

  /** Lines of one J02 output of the Crossref run, through openSource with source CROSSREF. */
  private def crossrefLines(r: SourceAdversarialSupport.SRun, output: NamedOutput): Vector[String] =
    PublicationGate.openSource(
      DblpAdversarialSupport.localFs,
      DblpAdversarialSupport.hadoopPath(r.runDir),
      r.runId,
      r.snapshot,
      SourceType.Crossref
    ) match {
      case Left(refused) => fail(s"the Crossref run is not published: $refused")
      case Right(out)    =>
        out
          .paths(output)
          .flatMap(p => DblpAdversarialSupport.linesOf(java.nio.file.Paths.get(p.toUri)))
    }

  /** Lines of one identifier output, through openIdentifier under the run's own 07 F1 label. */
  private def identifierLines(
      i: IdentifierAdversarialSupport.IRun,
      job: String,
      output: NamedOutput
  ): Vector[String] =
    IdentifierAdversarialSupport.openIdentifier(i, i.params.snapshot) match {
      case Left(refused) => fail(s"not published: $refused; ${i.describe}")
      case Right(p)      =>
        val out = if (job == IdentifierAdversarialSupport.Index) p.index else p.join
        out
          .paths(output)
          .flatMap(x => DblpAdversarialSupport.linesOf(java.nio.file.Paths.get(x.toUri)))
    }

  private def read[A](lines: Vector[String])(
      f: String => Either[Vector[ValidationError], A]
  ): Vector[A] = lines.map(l => f(l).fold(e => fail(e.mkString("; ")), identity))

  private def observationsOf(
      i: IdentifierAdversarialSupport.IRun
  ): Vector[ExactIdentifierObservation] =
    read(identifierLines(i, IdentifierAdversarialSupport.Index, IdentifierOutputs.Observations))(
      ExactIdentifierObservation.read
    )

  private def groupsOf(i: IdentifierAdversarialSupport.IRun): Vector[ExactIdentifierGroup] =
    read(identifierLines(i, IdentifierAdversarialSupport.Join, IdentifierOutputs.Groups))(
      ExactIdentifierGroup.read
    )

  private def conflictsOf(i: IdentifierAdversarialSupport.IRun): Vector[ExactIdentifierConflict] =
    read(identifierLines(i, IdentifierAdversarialSupport.Join, IdentifierOutputs.Conflicts))(
      ExactIdentifierConflict.read
    )

  // ---- projections of the produced J03 and J04 records (the expected file's form) -------------

  private def s(v: String): ujson.Value = ujson.Str(v)
  private def opt(v: Option[String]): ujson.Value = v.map(ujson.Str(_)).getOrElse(ujson.Null)
  private def strs(v: Iterable[String]): ujson.Value = ujson.Arr.from(v.map(ujson.Str(_)))
  private def sha(v: String): String = EnrichmentPolicy.sha256Hex(v)

  private def valueFields(ns: String, v: String): Vector[(String, ujson.Value)] =
    if (ns == "orcid") Vector("normalizedValueSha256" -> s(sha(v)))
    else Vector("normalizedValue" -> s(v))

  private def masked(b: Built, run: String)(text: String): String =
    b.placeholders(run).foldLeft(text) { case (t, (id, ph)) => t.replace(id, ph) }

  private def observationView(b: Built, run: String)(o: ExactIdentifierObservation): ujson.Value =
    ujson.Obj.from(
      Vector("observationId" -> s(o.observationId.value), "namespace" -> s(o.namespace.wire)) ++
        valueFields(o.namespace.wire, o.normalizedValue) ++ Vector(
          "subjectKind" -> s(o.subjectKind.wire),
          "subjectId" -> s(o.subjectId),
          "originKind" -> s(o.originKind.wire),
          "sourceType" -> s(o.source.sourceType.wire),
          "snapshot" -> s(o.source.snapshot),
          "recordId" -> s(o.source.recordId),
          "sourcePath" -> s(o.sourcePath),
          "sourceAssertionId" -> opt(o.sourceAssertionId.map(_.value)),
          "originRunId" -> s(masked(b, run)(o.originRunId.value)),
          "originPolicyVersion" -> s(o.originPolicyVersion)
        )
    )

  private def groupView(g: ExactIdentifierGroup): ujson.Value =
    ujson.Obj.from(
      Vector("groupId" -> s(g.groupId.value), "namespace" -> s(g.namespace.wire)) ++
        valueFields(g.namespace.wire, g.normalizedValue) ++ Vector(
          "subjectKind" -> s(g.subjectKind.wire),
          "memberCount" -> ujson.Num(g.memberCount.toDouble),
          "subjectCount" -> ujson.Num(g.subjectCount.toDouble),
          "memberLimit" -> ujson.Num(g.memberLimit.toDouble),
          "oversize" -> ujson.Bool(g.oversize),
          "memberDigest" -> s(g.memberDigest),
          "crossSource" -> ujson.Bool(g.members.map(_.source.sourceType).distinct.size >= 2),
          "members" -> ujson.Arr.from(
            g.members.map(m =>
              ujson.Obj(
                "observationId" -> s(m.observationId.value),
                "sourceType" -> s(m.source.sourceType.wire),
                "snapshot" -> s(m.source.snapshot),
                "recordId" -> s(m.source.recordId),
                "subjectId" -> s(m.subjectId),
                "sourcePath" -> s(m.sourcePath)
              )
            )
          )
        )
    )

  private def conflictView(c: ExactIdentifierConflict): ujson.Value = {
    val orcid = c.namespace.wire == "orcid"
    val values: Vector[(String, ujson.Value)] =
      if (orcid)
        Vector(
          "normalizedValueSha256" -> opt(c.normalizedValue.map(sha)),
          "normalizedValuesSha256" -> strs(c.normalizedValues.map(sha))
        )
      else
        Vector(
          "normalizedValue" -> opt(c.normalizedValue),
          "normalizedValues" -> strs(c.normalizedValues)
        )
    ujson.Obj.from(
      Vector(
        "conflictId" -> s(c.conflictId.value),
        "kind" -> s(c.kind.wire),
        "namespace" -> s(c.namespace.wire),
        "subjectKind" -> s(c.subjectKind.wire),
        "sourceType" -> s(c.sourceType.wire),
        "snapshot" -> s(c.snapshot),
        "recordId" -> opt(c.recordId),
        "subjectId" -> opt(c.subjectId)
      ) ++ values ++ Vector(
        "observationCount" -> ujson.Num(c.observationCount.toDouble),
        "subjectCount" -> ujson.Num(c.subjectCount.toDouble),
        "recordCount" -> ujson.Num(c.recordCount.toDouble),
        "valueCount" -> ujson.Num(c.valueCount.toDouble),
        "memberLimit" -> ujson.Num(c.memberLimit.toDouble),
        "oversize" -> ujson.Bool(c.oversize),
        "memberDigest" -> s(c.memberDigest),
        "observationIds" -> strs(c.observationIds.map(_.value)),
        "subjectIds" -> strs(c.subjectIds)
      )
    )
  }

  /** Records keyed by `key`, for a set comparison that names every difference. */
  private def recordDiffs(
      what: String,
      key: String,
      want: Vector[ujson.Value],
      got: Vector[ujson.Value]
  ): Vector[String] = {
    val w = want.map(v => v(key).str -> v).toMap
    val g = got.map(v => v(key).str -> v).toMap
    (w.keySet ++ g.keySet).toVector.sorted.flatMap { id =>
      (w.get(id), g.get(id)) match {
        case (Some(a), Some(b)) if a == b => None
        case (Some(a), Some(b))           => Some(s"$what $id\n  want $a\n  got  $b")
        case (Some(_), None)              => Some(s"$what $id expected, not produced")
        case (None, Some(b))              => Some(s"$what $id produced, not expected: $b")
        case _                            => None
      }
    } ++ (if (got.size != g.size) Vector(s"$what: a repeated $key") else Vector())
  }

  private def noDiffs(diffs: Vector[String]): Unit =
    assert(diffs.isEmpty, diffs.take(30).mkString(s"${diffs.size} differences:\n", "\n", "\n"))

  private def expectedRun(run: String): ujson.Value = expected("identifierRuns")(run)

  // ---- the measurement, projected identically from both sides ---------------------------------

  private def counted(v: ujson.Value): ujson.Value =
    ujson.Obj("count" -> v("count"), "workIds" -> strs(v("workIds").arr.map(_.str).sorted))

  private def sortedStrings(v: ujson.Value): ujson.Value = strs(v.arr.map(_.str).sorted)

  /** The expected file's measurement section, in the shared view. */
  private def expectedView(m: ujson.Value): ujson.Value =
    if (m("refused").bool) ujson.Obj("refused" -> true, "rules" -> sortedStrings(m("refusalRules")))
    else {
      val perRun = m("partition")("perRun").obj.toVector.filter { case (_, parts) =>
        parts.obj.values.exists(_("count").num != 0)
      }
      def fieldsOf(f: String): ujson.Value = {
        val base = ujson.Obj(
          "classCounts" -> m("fieldClassCounts")(f),
          "J2" -> counted(m("J2")(f)),
          "J3" -> counted(m("J3")(f)),
          "J4" -> counted(m("J4")(f))
        )
        if (f == "title") {
          base("J3_REPEATED_EXACT") = counted(m("J3TitleSplit")("REPEATED_EXACT"))
          base("J3_REPEATED_AFTER_FOLD") = counted(m("J3TitleSplit")("REPEATED_AFTER_FOLD"))
        }
        base
      }
      def totals(t: ujson.Value): ujson.Value =
        ujson.Obj(
          "fields" -> t("fields"),
          "J2" -> counted(t("J2")),
          "J3" -> counted(t("J3")),
          "J4" -> counted(t("J4"))
        )
      def profile(p: ujson.Value, fields: ujson.Value): ujson.Value =
        ujson.Obj.from(
          ("fields" -> fields) +: p.obj.toVector.map { case (b, v) => b -> counted(v) }
        )
      def side(w: ujson.Value, k: String): ujson.Value = {
        val v = w("values")
        ujson.Obj(
          "year" -> v("year")(k),
          "recordType" -> v("recordType")(k),
          "authorCount" -> v("authorCount")(k),
          "venuePresent" -> v("venuePresent")(k),
          "titleKeySha256" -> v("titleKeySha256")(k),
          "orcidSha256" -> sortedStrings(v("orcidSha256")(k))
        )
      }
      val works = m("works").arr.toVector.sortBy(_("workId").str).map { w =>
        val e = w("evidence")
        ujson.Obj(
          "workId" -> w("workId"),
          "evidence" -> ujson.Obj(
            "policy" -> e("policy"),
            "run" -> e("identifierRun"),
            "identifierRunId" -> e("identifierRunId"),
            "groupId" -> e("groupId"),
            "dblpWorkId" -> e("dblpWorkId"),
            "crossrefWorkId" -> e("crossrefWorkId")
          ),
          "classes" -> ujson.Obj.from(w("classes").obj.toVector.map {
            case (f, v: ujson.Arr) => f -> sortedStrings(v)
            case (f, v)            => f -> v
          }),
          "dblp" -> side(w, "dblp"),
          "crossref" -> side(w, "crossref")
        )
      }
      ujson.Obj(
        "refused" -> false,
        "B" -> m("B")("count"),
        "Q" -> m("Q")("count"),
        "partition" -> ujson.Obj.from(m("partition")("union").obj.toVector.map { case (p, v) =>
          p -> counted(v)
        }),
        "partitionByRun" -> ujson.Obj.from(perRun.map { case (r, parts) =>
          r -> ujson.Obj.from(parts.obj.toVector.map { case (p, v) => p -> counted(v) })
        }),
        "J1" -> ujson.Obj(
          "count" -> m("J1ofQ")("j1"),
          "denominator" -> m("J1ofQ")("q"),
          "label" -> m("J1ofQ")("label"),
          "workIds" -> sortedStrings(m("partition")("union")("J1")("workIds"))
        ),
        "J5" -> ujson.Obj(
          "dois" -> ujson.Arr.from(m("J5")("dois").arr.toVector.sortBy(_("doi").str).map { d =>
            ujson.Obj("doi" -> d("doi"), "conditions" -> sortedStrings(d("conditions")))
          }),
          "conflicts" -> ujson.Arr.from(
            m("J5")("conflicts").arr.toVector
              .map(c =>
                ujson.Obj("run" -> c("run"), "conflictId" -> c("conflictId"), "kind" -> c("kind"))
              )
              .sortBy(c => (c("run").str, c("conflictId").str))
          ),
          "excluded" -> counted(m("J5")("excluded"))
        ),
        "fields" -> ujson.Obj.from(EnrichmentPolicy.Fields.map(f => f -> fieldsOf(f))),
        "totals" -> totals(m("totals")("F_total")),
        "totalsWithVenuePresence" -> totals(m("totals")("withVenuePresence")),
        "profile" -> profile(m("profiles")("F_total"), m("totals")("F_total")("fields")),
        "profileWithVenuePresence" ->
          profile(m("profiles")("withVenuePresence"), m("totals")("withVenuePresence")("fields")),
        "works" -> ujson.Arr.from(works),
        "orcidGroups" -> ujson.Arr.from(
          m("orcidGroupReport").arr.toVector
            .map(g => ujson.Obj("run" -> g("run"), "groupId" -> g("groupId")))
            .sortBy(g => (g("run").str, g("groupId").str))
        ),
        "orcidConflicts" -> ujson.Arr.from(
          m("orcidConflicts").arr.toVector
            .map(c =>
              ujson.Obj("run" -> c("run"), "conflictId" -> c("conflictId"), "kind" -> c("kind"))
            )
            .sortBy(c => (c("run").str, c("conflictId").str))
        )
      )
    }

  /** The implementation's measurement tree, in the shared view. `ids` maps each identifier RunId to
    * its placeholder.
    */
  private def reportView(m: ujson.Value, ids: Map[String, String]): ujson.Value = {
    def fieldsOf(f: String): ujson.Value = {
      val v = m("fields")(f)
      val base = ujson.Obj(
        "classCounts" -> v("classCounts"),
        "J2" -> counted(v("J2")),
        "J3" -> counted(v("J3")),
        "J4" -> counted(v("J4"))
      )
      if (f == "title") {
        base("J3_REPEATED_EXACT") = counted(v("J3_REPEATED_EXACT"))
        base("J3_REPEATED_AFTER_FOLD") = counted(v("J3_REPEATED_AFTER_FOLD"))
      }
      base
    }
    def totals(t: ujson.Value): ujson.Value =
      ujson.Obj(
        "fields" -> t("fields"),
        "J2" -> counted(t("J2")),
        "J3" -> counted(t("J3")),
        "J4" -> counted(t("J4"))
      )
    def profile(p: ujson.Value): ujson.Value =
      ujson.Obj.from(p.obj.toVector.map {
        case ("fields", v) => "fields" -> v
        case (b, v)        => b -> counted(v)
      })
    def side(x: ujson.Value): ujson.Value =
      ujson.Obj(
        "year" -> x("year"),
        "recordType" -> x("recordType"),
        "authorCount" -> x("authorCount"),
        "venuePresent" -> x("venuePresent"),
        "titleKeySha256" -> x("titleKeySha256"),
        "orcidSha256" -> sortedStrings(x("orcidSha256"))
      )
    val works = m("works").arr.toVector.sortBy(_("workId").str).map { w =>
      val e = w("evidence")
      ujson.Obj(
        "workId" -> w("workId"),
        "evidence" -> ujson.Obj(
          "policy" -> e("policy"),
          "run" -> e("run"),
          "identifierRunId" -> s(ids.getOrElse(e("identifierRunId").str, e("identifierRunId").str)),
          "groupId" -> e("groupId"),
          "dblpWorkId" -> e("dblpWorkId"),
          "crossrefWorkId" -> e("crossrefWorkId")
        ),
        "classes" -> ujson.Obj.from(w("classes").obj.toVector.map {
          case (f, v: ujson.Arr) => f -> sortedStrings(v)
          case (f, v)            => f -> v
        }),
        "dblp" -> side(w("dblp")),
        "crossref" -> side(w("crossref"))
      )
    }
    ujson.Obj(
      "refused" -> false,
      "B" -> m("B"),
      "Q" -> m("Q"),
      "partition" -> ujson.Obj.from(m("partition").obj.toVector.map { case (p, v) =>
        p -> counted(v)
      }),
      "partitionByRun" -> ujson.Obj.from(m("partitionByRun").obj.toVector.map { case (r, parts) =>
        r -> ujson.Obj.from(parts.obj.toVector.map { case (p, v) => p -> counted(v) })
      }),
      "J1" -> ujson.Obj(
        "count" -> m("J1")("count"),
        "denominator" -> m("J1")("denominator"),
        "label" -> m("J1")("label"),
        "workIds" -> sortedStrings(m("J1")("workIds"))
      ),
      "J5" -> ujson.Obj(
        "dois" -> ujson.Arr.from(m("J5")("dois").arr.toVector.sortBy(_("doi").str).map { d =>
          ujson.Obj("doi" -> d("doi"), "conditions" -> sortedStrings(d("conditions")))
        }),
        "conflicts" -> ujson.Arr.from(
          m("J5")("conflicts").arr.toVector
            .map(c =>
              ujson.Obj("run" -> c("run"), "conflictId" -> c("conflictId"), "kind" -> c("kind"))
            )
            .sortBy(c => (c("run").str, c("conflictId").str))
        ),
        "excluded" -> counted(m("J5")("excluded"))
      ),
      "fields" -> ujson.Obj.from(EnrichmentPolicy.Fields.map(f => f -> fieldsOf(f))),
      "totals" -> totals(m("totals")),
      "totalsWithVenuePresence" -> totals(m("totalsWithVenuePresence")),
      "profile" -> profile(m("profile")),
      "profileWithVenuePresence" -> profile(m("profileWithVenuePresence")),
      "works" -> ujson.Arr.from(works),
      "orcidGroups" -> ujson.Arr.from(
        m("orcidGroups")("groups").arr.toVector
          .map(g => ujson.Obj("run" -> g("run"), "groupId" -> g("groupId")))
          .sortBy(g => (g("run").str, g("groupId").str))
      ),
      "orcidConflicts" -> ujson.Arr.from(
        m("orcidConflicts").arr.toVector
          .map(c =>
            ujson.Obj("run" -> c("run"), "conflictId" -> c("conflictId"), "kind" -> c("kind"))
          )
          .sortBy(c => (c("run").str, c("conflictId").str))
      )
    )
  }

  /** Every path where two JSON values differ, numbers compared by value. */
  private def jsonDiffs(path: String, want: ujson.Value, got: ujson.Value): Vector[String] =
    (want, got) match {
      case (a: ujson.Obj, b: ujson.Obj) =>
        (a.value.keySet ++ b.value.keySet).toVector.sorted.flatMap { k =>
          (a.value.get(k), b.value.get(k)) match {
            case (Some(x), Some(y)) => jsonDiffs(s"$path.$k", x, y)
            case (Some(x), None)    => Vector(s"$path.$k expected $x, absent")
            case (None, Some(y))    => Vector(s"$path.$k absent from the expected view, got $y")
            case _                  => Vector()
          }
        }
      case (a: ujson.Arr, b: ujson.Arr) if a.value.size == b.value.size =>
        a.value.indices.toVector.flatMap(i => jsonDiffs(s"$path[$i]", a(i), b(i)))
      case (a: ujson.Num, b: ujson.Num) if a.value == b.value => Vector()
      case (a, b) if a == b                                   => Vector()
      case (a, b) => Vector(s"$path\n  want $a\n  got  $b")
    }

  // ---- pins -------------------------------------------------------------------------------------

  test("pins: the frozen expected file and vectors, the policy, and the tracked inputs") {
    assertResult(ExpectedSha256)(hex(bytesOf(ExpectedPath)))
    assertResult(VectorsSha256)(hex(bytesOf(VectorsPath)))
    assertResult(PolicySha256)(hex(bytesOf(PolicyPath)))
    assertResult(ProvenanceSha256)(hex(bytesOf(ProvenancePath)))
    assertResult(S2Sha256)(hex(bytesOf(S2Sample)))
    assertResult(PolicySha256)(expected("policy")("sha256").str)
    assertResult(PolicySha256)(vectors("policy")("sha256").str)
    assertResult(EnrichmentPolicy.Label)(expected("policy")("label").str)
    assertResult(EnrichmentPolicy.PolicySha256)(PolicySha256)
    val bound = expected("allowedInputs").arr.map(a => a("path").str -> a("sha256").str).toMap
    assertResult(Some(S2Sha256))(bound.get(S2Sample))
    assertResult(Some(ProvenanceSha256))(bound.get(ProvenancePath))
    assertResult(Some(CrossrefAdversarialSupport.SampleSha256))(
      bound.get(CrossrefAdversarialSupport.SamplePath)
    )
    assert(vectors("synthetic").bool)
  }

  // ---- OBSERVED: the identifier runs -------------------------------------------------------------

  Runs.foreach { run =>
    test(s"OBSERVED: $run is SUCCEEDED with the expected labels and evidence classes") {
      val b = r2
      val i = b.ir(run)
      val e = expectedRun(run)
      assertResult(e("snapshot").str)(i.params.snapshot)
      assertResult(Some(e("evidenceClass").str), i.describe)(i.result.evidenceClass.map(_.wire))
      val published = IdentifierAdversarialSupport.openIdentifier(i, i.params.snapshot)
      val completion = published.fold(x => fail(x.toString), identity).completion
      val got = completion.upstreams.map(u =>
        ujson.Obj(
          "source" -> u.source.wire,
          "snapshot" -> u.snapshot,
          "runIdPlaceholder" -> masked(b, run)(u.runId),
          "policyVersion" -> u.policyVersion,
          "evidenceClass" -> u.evidenceClass
        )
      )
      val want = e("upstreams").arr.toVector.map(u =>
        ujson.Obj(
          "source" -> u("source"),
          "snapshot" -> u("snapshot"),
          "runIdPlaceholder" -> u("runIdPlaceholder"),
          "policyVersion" -> u("policyVersion"),
          "evidenceClass" -> u("evidenceClass")
        )
      )
      assertResult(want.sortBy(_("source").str))(got.sortBy(_("source").str))
      val works =
        DblpAdversarialSupport.published(b.dblp(run), JobNames.Extract, ExtractOutputs.Works)
      val assertions = crossrefLines(b.crossref, SourceOutputs.Assertions)
      val counts = e("upstreams").arr
        .map(u =>
          u("source").str -> u.obj
            .get("worksLines")
            .orElse(u.obj.get("assertionsLines"))
            .get
            .num
            .toLong
        )
        .toMap
      assertResult(counts("DBLP"))(works.size.toLong)
      assertResult(counts("CROSSREF"))(assertions.size.toLong)
    }

    test(
      s"OBSERVED: $run J03 and J04 counters equal the expected ones, with no other nonzero one"
    ) {
      val i = r2.ir(run)
      val e = expectedRun(run)("counters")
      val diffs = Vector(IdentifierAdversarialSupport.Index, IdentifierAdversarialSupport.Join)
        .flatMap { job =>
          val want = e(job).obj.map { case (k, v) => k -> v.num.toLong }.toMap
          val report = i.report(job).getOrElse(fail(s"$run has no $job report"))
          val ours = report.counters.filter(_._1.startsWith("ScholarChain"))
          val got = ours.values.flatten.groupBy(_._1).map { case (k, vs) => k -> vs.map(_._2).sum }
          want.toVector.sorted.collect {
            case (k, v) if got.getOrElse(k, 0L) != v =>
              s"$job $k expected $v got ${got.getOrElse(k, 0L)}"
          } ++ got.toVector.sorted.collect {
            case (k, v) if v != 0 && !want.contains(k) => s"$job $k=$v is not in the expected file"
          }
        }
      noDiffs(diffs)
    }

    test(s"OBSERVED: $run line counts per J03 and J04 output") {
      val i = r2.ir(run)
      val ids = IdentifierAdversarialSupport
      val outs = Map(
        s"${ids.Index}/observations" -> (ids.Index, IdentifierOutputs.Observations),
        s"${ids.Index}/rejects" -> (ids.Index, IdentifierOutputs.Rejects),
        s"${ids.Index}/stats" -> (ids.Index, IdentifierOutputs.Stats),
        s"${ids.Join}/groups" -> (ids.Join, IdentifierOutputs.Groups),
        s"${ids.Join}/conflicts" -> (ids.Join, IdentifierOutputs.Conflicts),
        s"${ids.Join}/stats" -> (ids.Join, IdentifierOutputs.Stats)
      )
      val want = expectedRun(run)("lineCounts").obj
      assertResult(outs.keySet)(want.keySet.toSet)
      noDiffs(want.toVector.sortBy(_._1).collect {
        case (k, v) if identifierLines(i, outs(k)._1, outs(k)._2).size.toLong != v.num.toLong =>
          s"$k expected ${v.num.toLong} got ${identifierLines(i, outs(k)._1, outs(k)._2).size}"
      })
    }

    test(s"OBSERVED: $run every J03 observation equals the expected one") {
      val b = r2
      val got = observationsOf(b.ir(run)).map(observationView(b, run))
      val want = expectedRun(run)("J03")("observations").arr.toVector
      noDiffs(recordDiffs(s"$run observation", "observationId", want, got))
      // Provenance the projection omits: the identifier run and the exact-identifier policy.
      observationsOf(b.ir(run)).foreach { o =>
        assertResult(b.ir(run).runId)(o.provenance.runId)
        assertResult(Some("exact-identifier-v1"))(o.provenance.policyVersion)
      }
    }

    test(s"OBSERVED: $run every J04 group and conflict equals the expected one") {
      val i = r2.ir(run)
      noDiffs(
        recordDiffs(
          s"$run group",
          "groupId",
          expectedRun(run)("J04")("groups").arr.toVector,
          groupsOf(i).map(groupView)
        ) ++ recordDiffs(
          s"$run conflict",
          "conflictId",
          expectedRun(run)("J04")("conflicts").arr.toVector,
          conflictsOf(i).map(conflictView)
        )
      )
    }
  }

  // ---- OBSERVED: the measurement ----------------------------------------------------------------

  private def identifierIds(b: Built): Map[String, String] =
    Runs.map(r => b.ir(r).runId.value -> "<ID_RUN>").toMap

  test("OBSERVED: the report is MEASURED, names the policy, and records both runs as expected") {
    val b = r2
    assertResult(LocalEnrichmentReport.Measured, fileTextOf(b))(b.status)
    val head = b.report
    assertResult("MEASURED")(head("status").str)
    assertResult(EnrichmentPolicy.Label)(head("policy")("label").str)
    assertResult(PolicySha256)(head("policy")("sha256").str)
    assertResult(ProvenanceSha256)(head("cohortProvenance")("sha256").str)
    val runs = head("runs").arr.map(r => r("name").str -> r).toMap
    Runs.foreach { run =>
      val r = runs(run)
      val e = expectedRun(run)
      assertResult(b.ir(run).runId.value)(r("identifierRunId").str)
      assertResult(e("snapshot").str)(r("snapshot").str)
      assertResult(e("evidenceClass").str)(r("evidenceClass").str)
      val ups = e("upstreams").arr.map(u => u("source").str -> u).toMap
      Vector("dblpUpstream" -> "DBLP", "sourceUpstream" -> "CROSSREF").foreach { case (k, src) =>
        assertResult(src)(r(k)("source").str)
        assertResult(ups(src)("evidenceClass").str, s"$run $k")(r(k)("evidenceClass").str)
        assertResult(ups(src)("policyVersion").str, s"$run $k")(r(k)("policyVersion").str)
        assertResult(ups(src)("snapshot").str, s"$run $k")(r(k)("snapshot").str)
      }
    }
    assertResult(runs("IR-S2")("sourceUpstream"))(runs("IR-S1")("sourceUpstream"))
  }

  private def fileTextOf(b: Built): String = ujson.write(b.report)

  test("OBSERVED: the measurement equals the expected file's measurement section, in full") {
    val b = r2
    val want = expectedView(expected("measurement"))
    val got = reportView(b.report("measurement"), identifierIds(b))
    noDiffs(jsonDiffs("measurement", want, got))
    IdentifierAdversarialSupport.measure(
      "4h enrichment B=" + b.report("measurement")("B").num.toLong + " J1=" +
        b.report("measurement")("J1")("count").num.toLong + " of Q=" +
        b.report("measurement")("Q").num.toLong
    )
  }

  test("OBSERVED: the report holds no ORCID iD, title or URL text (H-7)") {
    val text = ujson.write(r2.report)
    assert("""\d{4}-\d{4}-\d{4}-\d{3}[\dX]""".r.findFirstIn(text).isEmpty, "an ORCID iD")
    assert(!text.contains("orcid.org") && !text.contains("http"), "a URL")
    val worksText =
      DblpAdversarialSupport.published(r2.s1, JobNames.Extract, ExtractOutputs.Works) ++
        DblpAdversarialSupport.published(r2.s2, JobNames.Extract, ExtractOutputs.Works) ++
        crossrefLines(r2.crossref, SourceOutputs.Works)
    val leaked = worksText
      .map(l => ujson.read(l)("normalizedTitle").str)
      .filter(t => t.length > 12 && text.contains(t))
    assertResult(Vector.empty)(leaked)
  }

  test("the comparison is not vacuous: one changed class, count or order-free set is caught") {
    val want = expectedView(expected("measurement"))
    val got = reportView(r2.report("measurement"), identifierIds(r2))
    assertResult(28)(want("works").arr.size)
    assertResult(EnrichmentPolicy.Fields.toSet)(want("fields").obj.keySet.toSet)
    val changedClass = ujson.read(ujson.write(got))
    changedClass("works")(0)("classes")("year") = "NOT_COMPARABLE"
    assert(jsonDiffs("m", want, changedClass).nonEmpty)
    val changedCount = ujson.read(ujson.write(got))
    changedCount("Q") = changedCount("Q").num + 1
    assert(jsonDiffs("m", want, changedCount).nonEmpty)
    val droppedWork = ujson.read(ujson.write(got))
    droppedWork("works").arr.remove(0)
    assert(jsonDiffs("m", want, droppedWork).nonEmpty)
    // A reordered orcidSet array is the same set (policy 5.6): the projection sorts it.
    val reordered = ujson.read(ujson.write(r2.report("measurement")))
    reordered("works").arr.foreach(w =>
      w("classes")("orcidSet") = ujson.Arr.from(w("classes")("orcidSet").arr.reverse)
    )
    assert(jsonDiffs("m", want, reportView(reordered, identifierIds(r2))).isEmpty)
  }

  test("OBSERVED: determinism, reducers 1 against 2 for every run give an equal measurement") {
    val a = r2
    val b = r1
    assertResult(LocalEnrichmentReport.Measured)(b.status)
    noDiffs(
      jsonDiffs(
        "measurement",
        reportView(a.report("measurement"), identifierIds(a)),
        reportView(b.report("measurement"), identifierIds(b))
      )
    )
    def maskedMeasurement(x: Built): String =
      Runs.foldLeft(ujson.write(x.report("measurement"))) { case (t, r) =>
        t.replace(x.ir(r).runId.value, "<ID_RUN>")
      }
    assertResult(maskedMeasurement(a))(maskedMeasurement(b))
  }

  // ---- DEFENSIVE: the synthetic vectors against EnrichmentPolicy --------------------------------

  private val noWork =
    EnrichmentWork("dblp:vector", Some("synthetic title"), None, None, None, 0, Vector.empty)

  private def optInt(v: ujson.Value): Option[Int] = if (v.isNull) None else Some(v.num.toInt)
  private def optStr(v: ujson.Value): Option[String] = if (v.isNull) None else Some(v.str)

  test("DEFENSIVE: the policy label and hash of the vectors are the implementation's") {
    assertResult(EnrichmentPolicy.Label)(vectors("policy")("label").str)
    assertResult(EnrichmentPolicy.PolicySha256)(vectors("policy")("sha256").str)
  }

  test("DEFENSIVE: titleKey of every vector, and its SHA-256 in the stated convention") {
    noDiffs(vectors("titleKey").arr.toVector.flatMap { v =>
      val key = EnrichmentPolicy.titleKey(v("input").str)
      Option.when(key != v("titleKey").str)(s"titleKey(${v("inputCodePoints")}) = $key") ++
        Option.when(EnrichmentPolicy.sha256Hex(key) != v("titleKeySha256").str)(
          s"sha256 of the key of ${v("inputCodePoints")}"
        )
    })
  }

  test("DEFENSIVE: every field-class vector, through classify") {
    noDiffs(vectors("fieldClasses").arr.toVector.flatMap { v =>
      val f = v("field").str
      def work(x: ujson.Value): EnrichmentWork = f match {
        case "year"        => noWork.copy(year = optInt(x))
        case "title"       => noWork.copy(normalizedTitle = optStr(x))
        case "venue"       => noWork.copy(venueId = optStr(x))
        case "recordType"  => noWork.copy(recordType = optStr(x))
        case "authorCount" => noWork.copy(authorCount = x.num.toInt)
        case other         => fail("unknown field " + other)
      }
      val got = EnrichmentPolicy.classify(work(v("dblp")), work(v("crossref")), Set(), Set())(f)
      Option.when(got != Vector(v("expected").str))(s"${v("name").str}: got $got")
    })
  }

  test("DEFENSIVE: every cell of the recordType table, and an unlisted value") {
    val cells = vectors("recordTypeTable").arr.toVector
    assertResult(30)(cells.size)
    noDiffs(cells.flatMap { v =>
      val got = EnrichmentPolicy.recordTypeClass(v("dblp").str, v("crossref").str)
      Option.when(got != v("expected").str)(s"${v("dblp").str}/${v("crossref").str}: $got")
    })
  }

  test("DEFENSIVE: every orcidSet vector, as a set of classes") {
    noDiffs(vectors("orcidSet").arr.toVector.flatMap { v =>
      val d = v("dblp").arr.map(_.str).toSet
      val c = v("crossref").arr.map(_.str).toSet
      val got = EnrichmentPolicy.classify(noWork, noWork, d, c)("orcidSet").toSet
      val want = v("expected").arr.map(_.str).toSet
      Option.when(got != want)(s"${v("name").str}: got $got")
    })
  }

  test("DEFENSIVE: every work-level profile vector, over F_total and with venue presence") {
    noDiffs(vectors("profiles").arr.toVector.flatMap { v =>
      val classes = v("classes").obj.toMap.map {
        case (f, a: ujson.Arr) => f -> a.value.toVector.map(_.str)
        case (f, x)            => f -> Vector(x.str)
      }
      val got = (
        EnrichmentPolicy.bucket(classes, EnrichmentPolicy.FTotal),
        EnrichmentPolicy.bucket(classes, EnrichmentPolicy.FWithVenue)
      )
      val want = (v("expected")("F_total").str, v("expected")("withVenuePresence").str)
      Option.when(got != want)(s"${v("name").str}: got $got")
    })
  }

  // The scenario inputs are policy-level projections (V-01, V-02): they are given to
  // EnrichmentPolicy.measure as facts, so cases J04 cannot produce are still decided by the policy.

  private def scenarioWork(v: ujson.Value): EnrichmentWork = {
    val o = v.obj
    def str(k: String) = o.get(k).flatMap(optStr)
    EnrichmentWork(
      o("workId").str,
      str("normalizedTitle"),
      o.get("year").flatMap(optInt),
      str("venueId"),
      str("recordType"),
      o("authors").arr.size,
      o("authors").arr.toVector.map(_("mentionId").str)
    )
  }

  private def scenarioRun(name: String, input: ujson.Value): EnrichmentRun = {
    val r = input("runs")(name)
    def up(role: String, source: String, runId: String, snapshot: String, policy: String) =
      EnrichmentUpstream(
        role,
        source,
        runId,
        snapshot,
        "/synthetic/" + runId,
        "sha256:" + "0" * 64,
        "sha256:" + "0" * 64,
        "sha256:" + "0" * 64,
        policy,
        "SYNTHETIC"
      )
    EnrichmentRun(
      name,
      "<ID_RUN>",
      "synthetic__" + name,
      "SYNTHETIC",
      "sha256:" + "0" * 64,
      up("DBLP_EXTRACT", "DBLP", "<DBLP_RUN_" + name + ">", "syn-dblp-" + name, "dblp-slice-v2"),
      up(
        "SOURCE_NORMALIZE",
        "CROSSREF",
        r("crossrefRun").str,
        "syn-crossref",
        "crossref-slice-v1"
      ),
      r("dblpWorks").arr.toVector.map(scenarioWork),
      input("crossrefWorks").arr.toVector.map(scenarioWork),
      r("observations").arr.toVector.map(o =>
        EnrichmentObservation(
          o("namespace").str,
          o("normalizedValue").str,
          o("subjectKind").str,
          o("subjectId").str,
          o("sourceType").str
        )
      ),
      r("groups").arr.toVector.map(g =>
        EnrichmentGroup(
          g("groupId").str,
          g("namespace").str,
          g("normalizedValue").str,
          g("subjectKind").str,
          g("oversize").bool,
          g("members").arr.toVector.map(m =>
            EnrichmentMember(m("sourceType").str, m("subjectId").str)
          )
        )
      ),
      r("conflicts").arr.toVector.map(c =>
        EnrichmentConflict(
          c("conflictId").str,
          c("kind").str,
          c("namespace").str,
          c("sourceType").str,
          c("oversize").bool,
          c("subjectIds").arr.toVector.map(_.str),
          optStr(c("normalizedValue")),
          c("normalizedValues").arr.toVector.map(_.str)
        )
      )
    )
  }

  private def scenarioDiffs(v: ujson.Value): Vector[String] = {
    val input = v("input")
    val measured = EnrichmentPolicy.measure(
      scenarioRun("IR-S2", input),
      scenarioRun("IR-S1", input),
      input("provenanceLines").arr.toVector.map(_.str)
    )
    val want = expectedView(v("expected"))
    val got: ujson.Value = measured match {
      case Left(refusals) =>
        ujson.Obj("refused" -> true, "rules" -> strs(refusals.map(_.rule).distinct.sorted))
      case Right(m) =>
        val failed = EnrichmentPolicy.invariants(m)
        if (failed.nonEmpty) ujson.Obj("failedInvariants" -> strs(failed))
        else
          reportView(
            ujson.read(WireJson.render(LocalEnrichmentReport.measurementTree(m))),
            Map("<ID_RUN>" -> "<ID_RUN>")
          )
    }
    jsonDiffs(v("name").str, want, got)
  }

  private lazy val scenarios: Vector[ujson.Value] = vectors("scenarios").arr.toVector

  test("DEFENSIVE: the vector file holds 40 scenarios, 23 of them refusals, R-1 to R-8 each") {
    assertResult(40)(scenarios.size)
    val refused = scenarios.filter(_("expected")("refused").bool)
    assertResult(23)(refused.size)
    assertResult((1 to 8).map("R-" + _).toSet)(
      refused.flatMap(_("expected")("refusalRules").arr.map(_.str)).toSet
    )
  }

  test("DEFENSIVE: every refusal vector is refused by EnrichmentPolicy with exactly its rule") {
    noDiffs(scenarios.filter(_("expected")("refused").bool).flatMap(scenarioDiffs))
  }

  test("DEFENSIVE: every measured vector equals its expected measurement, in full") {
    noDiffs(scenarios.filterNot(_("expected")("refused").bool).flatMap(scenarioDiffs))
  }
}
