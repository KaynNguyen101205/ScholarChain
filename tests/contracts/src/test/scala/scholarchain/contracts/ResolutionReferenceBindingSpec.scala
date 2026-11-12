package scholarchain.contracts

import java.nio.charset.StandardCharsets

import scala.util.control.NonFatal

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ReferenceJson._

// Work orders 5A-TE-18 (docs/agent-runs/phase-05/phase-5a/408, human order 358 D11), 5A-TE-19
// (422: records 412, 415, 418 and 421), 5A-TE-20 (432: records 428 and 430, the FINDING-4
// pins converted), 5A-TE-21 (442: record 441 F-1, every disposition count is pinned) and 5A-TE-22
// (479: human order 453 s1, the A17, A17b and A17c passes; #77 is (aj), fully determined, so no
// T-id is open under the policy any more; #73 is (ai); the new failure inputs (ak), (al), W-e6
// and record 461 item 4 are pinned; (ao) has no stated failing set) and 5A-TE-23 (489: the A17d
// pass, record 488: s2.2 GRP counts distinct group IDs, the new s11 input (ao') is bound; record
// 486 F-3: the (ao) vector stores no failing set) and 5A-TE-ACC (574: human order 556 s2, the
// re-pin to the accepted bytes; the DRAFT state on the pinned DRAFT fixture). BUILD VARIANT:
// contractTests, Scala 3, against `core` only.
// The shared core source also compiles as core212 (Scala 2.12); the Scala 2.12 independent binding
// is NOT built here (D11): a recorded gap.
//
// Binds the Scala 3 core implementation of policy researcher-resolution-v1 (ACCEPTED: human
// acceptance record docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md; the
// accepted SHA-256 is in the vectors file, d537eacd... at order 574) to the independent reference
// vectors
// contracts/researcher-resolution-v1-vectors.synthetic.independent.json, written by
// tests/contracts/tools/researcher_resolution_expected.py from the policy text only. The vectors
// are never regenerated to match core. A failing INDEPENDENT test is a disagreement between core
// (domain-engineer), the policy (entity-resolution-engineer) and the reference (test-engineer): it
// is left in place and reported, never resolved by editing the expectation.
//
// Three groups, named in every test:
//   INDEPENDENT            core's output equals the reference's independently derived expectation
//                          (state, listing, stop or refusal or completion, the outputs, and the
//                          invariants over every bindable outputFailureInputs entry);
//   SELF-CONSISTENCY       core compared with itself (codec round trips, determinism, agreement of
//                          the public functions with one another, invariants on core's own OUT);
//   REFERENCE-CONSISTENCY  the reference compared with itself (record 418 L-2): kept out of the
//                          other two groups and counted on its own.
//
// The harness maps the reference's abstract input onto core's public input type,
// ResolutionGatePass. What the gates decide (hadoop-engineer's DecisionRunGate, CandidateGate,
// openIdentifier and the J01/J02 gates) is not reachable from contractTests, which may depend on
// core only; the harness transcribes the reference's own gate model for it (`entryRead`, the
// classification table of policy s2.1 as the reference states its abstract file states). A vector
// whose input reaches any part of that transcription other than the plain path (a secure run
// directory, a regular completion and outcome read, regular listed files, every other slot's gate
// open with one entry, every line presented to core's codecs) is counted Partial with the gap
// "gate classification is the reference model, transcribed (hadoop gates)" (record 418 M-1).
// Core decides everything after the gates: the Dc, CFG, author-mention-v1, provenance-v1 and
// work-v1 codecs, decision-line classification, B-2 binding, S1-S4, X-1..X-9 and X-11..X-14, the
// computation, X-15, X-10 over T-1..T-14, every output record and the completion value.
//
// Stand-in mappings that remain after 5A-TE-19 (the reference now writes the nested provenance-v1
// schemaVersion, a provenance the frozen validator accepts, and a non-empty Dc `jobs`):
//   (a) CFG member names (A-40): options, maxClusterMembers, outsideInputs and a slot entry's dir
//       become identityOptions, maxClusterMembers, otherInputs and runDir (`cfgBytes`);
//   (b) a works line models only the policyVersion of the work and of each embedded mention, so
//       the work and its embedded mentions get a synthetic work-v1 provenance with that label
//       (`workOf`);
//   (c) researcher-count-v1 member layout, which Appendix A.5 leaves to domain-engineer
//       (`tableAsReference`, and its inverse `tableFromReference` for outputFailureInputs);
//   (d) the completion value without `files`, `jobs`, each upstream's `runDir` and
//       `schemaVersion`, which no invariant recomputes (A-30, s2.2 'Closed'; `expectedCompletion`);
//   (e) for outputFailureInputs (record 418 M-2): a changed output value that core's codec refuses
//       is presented as an encode refusal of its artifact, because a computed record that its
//       encoder refuses is an invariant failure (policy s11 X-10 :687).
object ResolutionReferenceBindingSpec {

  val Resource = "contracts/researcher-resolution-v1-vectors.synthetic.independent.json"

  lazy val doc: JObj = obj(parse(ContractSupport.resourceText(Resource)))

  val Gb: Long = 67108864L
  val CfgStop = "CONFIG_UNREADABLE"
  val RunPathStop = "UNSAFE_RUN_PATH"
  val EncoderStop = "COMPLETION_ENCODER_REFUSED"
  val GateGap = "gate classification is the reference model, transcribed (hadoop gates)"

  /** P for a run of the live (accepted) policy file: the vectors file's policy SHA-256. */
  def policySha: String = "sha256:" + str(obj(doc("policy"))("sha256"))

  // Order 574 (human order 556 s2; acceptance record): the accepted bytes, and the final DRAFT
  // pinned as a fixture. The DRAFT state (the vectors that set DRAFT, and every expectedDraft) and
  // the unaccepted-hash regression present the fixture's bytes, never the live file.
  val AcceptedSha256 = "d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"
  val DraftResource = "contracts/researcher-resolution-v1.draft-cf75487f.md"
  val DraftSha256 = "cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627"
  val DraftStatusRow = "| Status | **DRAFT. Not effective.**"

  def resourceBytes(name: String): Array[Byte] = {
    val stream = getClass.getClassLoader.getResourceAsStream(name)
    if (stream == null) throw new IllegalStateException(s"missing resource $name")
    try stream.readAllBytes()
    finally stream.close()
  }

  lazy val draftBytes: Array[Byte] = resourceBytes(DraftResource)

  /** P for a run of the pinned DRAFT bytes, computed from the fixture and checked against the pin.
    */
  lazy val draftSha: String = {
    val h = sha256Hex(draftBytes)
    if (h != DraftSha256)
      throw new IllegalStateException(
        s"DRAFT fixture $DraftResource hashes to $h, not $DraftSha256"
      )
    "sha256:" + h
  }

  /** The vectors whose spec sets the DRAFT state (authoring key config.policyStatus DRAFT). */
  def setsDraft(v: JObj): Boolean =
    v.get("spec")
      .map(obj)
      .flatMap(_.get("config"))
      .map(obj)
      .flatMap(_.get("policyStatus"))
      .contains(JStr("DRAFT"))

  // ---- small readers ----------------------------------------------------------------------------

  def bool(j: J): Boolean =
    j match {
      case JBool(b) => b
      case other    => throw new IllegalArgumentException("not a boolean: " + other)
    }
  def long(j: J): Long =
    j match {
      case JNum(t) => t.toLong
      case other   => throw new IllegalArgumentException("not an integer: " + other)
    }
  def u8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)
  def isHashForm(j: J): Boolean =
    j match {
      case JStr(s) =>
        s.length == 71 && s.startsWith("sha256:") &&
        s.drop(7).forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))
      case _ => false
    }

  /** s2.2 'Numeric forms' (2) as the reference reads it: a JSON integer token of ASCII digits. */
  def isCount(j: J): Boolean =
    j match {
      case JNum(t) =>
        t.nonEmpty && t.forall(_.isDigit) && (t == "0" || t.head != '0') &&
        BigInt(t) < BigInt(2).pow(63)
      case _ => false
    }

  def counter(j: Option[J]): RecordedCounter =
    j match {
      case None                  => RecordedCounter.NotRecorded
      case Some(v) if isCount(v) => RecordedCounter.Value(long(v))
      case Some(_)               => RecordedCounter.OtherForm
    }

  final class AdapterFailure(msg: String) extends RuntimeException(msg)
  def ok[A](e: Either[Vector[ValidationError], A], what: String): A =
    e match {
      case Right(a)   => a
      case Left(errs) => throw new AdapterFailure(what + ": " + errs.mkString("; "))
    }

  /** The parts of the transcribed gate model a vector's input reached off the plain path. */
  final class GateLog {
    val reasons = scala.collection.mutable.LinkedHashSet.empty[String]
    def apply(r: String): Unit = reasons += r
  }

  // ---- CFG ---------------------------------------------------------------------------------------

  /** The presented `researcher-resolution-run-config-v1` bytes (A-40): the model's options,
    * maxClusterMembers token and outsideInputs as identityOptions, maxClusterMembers and
    * otherInputs; every slot entry's dir, runId and snapshot as runDir, runId and snapshot; any
    * other config member kept as presented. Written ASCII with JSON escapes, so a lone surrogate
    * stays a JSON escape for the codec to judge.
    */
  def cfgBytes(input: JObj): Array[Byte] = {
    val cfg = obj(input("config"))
    val slots = obj(input("slots"))
    def entries(slot: String): J =
      JArr(arr(slots(slot)).map { e0 =>
        val e = obj(e0)
        JObj(
          Vector("runDir" -> "dir", "runId" -> "runId", "snapshot" -> "snapshot").flatMap {
            case (m, k) => e.get(k).map(m -> _)
          }
        )
      })
    val named = Set("options", "maxClusterMembers", "outsideInputs")
    val fields: Vector[(String, J)] =
      Vector(
        "schemaVersion" -> JStr(ResolutionRunConfig.schemaVersion),
        "decision" -> entries("decision"),
        "candidate" -> entries("candidate"),
        "identifier" -> entries("identifier"),
        "dblpExtract" -> entries("j01"),
        "sourceNormalize" -> entries("j02")
      ) ++ cfg.get("options").map("identityOptions" -> _).toVector ++
        cfg.get("maxClusterMembers").map(t => "maxClusterMembers" -> parse(str(t))).toVector ++
        cfg.get("outsideInputs").map("otherInputs" -> _).toVector ++
        cfg.fields.filterNot(f => named(f._1))
    u8(write(JObj(fields), sorted = false, ascii = true))
  }

  // ---- the decision-slot gate (reference model, transcribed) ------------------------------------

  val AbsentStates = Set("segment-missing", "segment-symlink", "missing", "symlink")

  /** The bytes of a tree node, as the reference presents them (since 5A-TE-19 every decision line
    * of the reference is the frozen codec's form, nested provenance-v1 schemaVersion included).
    */
  def nodeBytes(node: JObj): Array[Byte] = {
    val out = new java.io.ByteArrayOutputStream
    node.get("lines").map(arr).getOrElse(Vector.empty).foreach { l =>
      l match {
        case JStr(s) => out.write(u8(s))
        case o: JObj =>
          val h = str(o("hex"))
          out.write(h.grouped(2).map(x => Integer.parseInt(x, 16).toByte).toArray)
        case other => throw new AdapterFailure("line " + other)
      }
      out.write('\n')
    }
    val b = out.toByteArray
    if (node.get("finalLF").contains(JBool(false)) && b.nonEmpty && b.last == '\n') b.init else b
  }

  def splitLines(b: Array[Byte]): Vector[Array[Byte]] = {
    val parts = Vector.newBuilder[Array[Byte]]
    var start = 0
    var i = 0
    while (i < b.length) {
      if (b(i) == '\n') { parts += b.slice(start, i); start = i + 1 }
      i += 1
    }
    if (start < b.length) parts += b.slice(start, b.length)
    parts.result()
  }

  def overBound(j: Option[J]): Boolean = j.exists(v => BigInt(long(v)) > BigInt(Gb))

  /** The decision run's outcome read (o), J10's outcome rule (hadoop-local), as the reference
    * models it (A-29). None when accepted.
    */
  def outcomeProblem(o: Option[J], dc: JObj): Option[String] =
    o match {
      case None | Some(JNull) => Some("no run-outcome.json")
      case Some(v)            =>
        val oc = obj(v)
        val st = strOpt(oc.get("state")).getOrElse("regular")
        if (st != "regular") Some("outcome state " + st)
        else if (overBound(oc.get("channelBytes"))) Some("outcome over the byte bound")
        else if (oc.get("decodes").contains(JBool(false))) Some("outcome does not decode")
        // policy s7.6 Q-3 (A17, A17c): J10's outcome rule requires distinct jobs[].job values
        else if (oc.get("jobs").map(arr).exists(js => js.map(str).distinct.size != js.size))
          Some("outcome jobs repeat a job value (Q-3)")
        else if (oc.get("runId").getOrElse(dc("runId")) != dc("runId")) Some("outcome run")
        else if (oc.get("snapshot").getOrElse(dc("snapshot")) != dc("snapshot"))
          Some("outcome snapshot")
        else if (
          !(oc.get("outcome").contains(JStr("SUCCEEDED")) &&
            oc.get("completionState").contains(JStr("COMMITTED")) &&
            oc.get("published").contains(JBool(true)))
        ) Some("outcome rule")
        else None
    }

  /** The Dc bytes the codec reads, exactly the members the vector holds (since 5A-TE-19 the
    * reference's Dc `jobs` holds J10's one job, so no stand-in is needed).
    */
  def dcCodecBytes(dc: JObj, notJson: Boolean): Array[Byte] = {
    val text = write(dc, sorted = true, ascii = true)
    u8(if (notJson) text.dropRight(1) else text)
  }

  /** s2.1 (i), (c), the Dc codec, (o) and the listed files, for one decision-slot entry, on the
    * reference's abstract states (A-17). Core decodes the Dc; the rest is the gate's, and every
    * departure from the plain path is logged (record 418 M-1).
    */
  def entryRead(e: JObj, gate: GateLog): DecisionEntryRead = {
    val dc = e.get("dc").filter(_ != JNull).map(obj)
    val st = if (dc.isEmpty) "missing" else strOpt(e.get("dcState")).getOrElse("regular")
    val rd = strOpt(e.get("runDir")).getOrElse("secure")
    if (rd != "secure") { gate("run directory " + rd); DecisionEntryRead.NotStrict }
    else if (st == "missing") { gate("completion absent"); DecisionEntryRead.Absent }
    else if (st != "regular") { gate("completion state " + st); DecisionEntryRead.NotStrict }
    else if (overBound(e.get("dcChannelBytes"))) {
      gate("completion over the byte bound"); DecisionEntryRead.NotStrict
    } else {
      val d = dc.get
      DecisionRunCompletion.readBytes(
        dcCodecBytes(d, e.get("dcBytesNotJson").contains(JBool(true)))
      ) match {
        case Left(_)           => DecisionEntryRead.NotStrict
        case Right(completion) =>
          outcomeProblem(e.get("outcome"), d) match {
            case Some(why) => gate(why); DecisionEntryRead.NotStrict
            case None      =>
              val tree = obj(e("tree"))
              val keys = scala.collection.mutable.Set.empty[String]
              var strict = true
              val files = arr(d("files")).map { f0 =>
                val path = str(obj(f0)("path"))
                val node =
                  tree.get(path).map(obj).getOrElse(JObj(Vector("state" -> JStr("missing"))))
                val ns = str(node("state"))
                if (ns == "regular") {
                  if (overBound(node.get("channelBytes"))) {
                    gate("listed file over the byte bound"); strict = false
                  }
                  val k = node.get("fileKey").map(write(_, true, true)).getOrElse("null")
                  if (!keys.add(k)) { gate("listed files share a fileKey"); strict = false }
                  val b = nodeBytes(node)
                  ListedFileRead.Present(path, "sha256:" + sha256Hex(b), splitLines(b))
                } else {
                  gate("listed file state " + ns)
                  if (!AbsentStates(ns)) strict = false
                  ListedFileRead.Absent(path)
                }
              }
              if (!strict) DecisionEntryRead.NotStrict
              else
                DecisionEntryRead.Present(
                  completion,
                  "sha256:" + sha256Hex(canonBytes(d)),
                  files
                )
          }
      }
    }
  }

  // ---- the other gates and the lines of the bound runs -------------------------------------------

  /** A provenance-v1 value exactly as the reference presents its members (no member supplied). */
  def provenance(p: JObj, run: String): Provenance =
    ok(
      Provenance.create(
        str(p("producer")),
        p.get("sources").map(arr).getOrElse(Vector.empty).map { s0 =>
          val s = obj(s0)
          ok(
            SourceRef.create(
              SourceType
                .fromWire(str(s("sourceType")))
                .getOrElse(
                  throw new AdapterFailure("sourceType")
                ),
              str(s("snapshot")),
              str(s("recordId"))
            ),
            "SourceRef"
          )
        },
        strOpt(p.get("sourcesPointer")),
        ok(RunId.parse(strOpt(p.get("runId")).getOrElse(run)), "provenance runId"),
        strOpt(p.get("policyVersion")),
        strOpt(p.get("modelVersion")),
        strOpt(p.get("promptVersion")),
        strOpt(p.get("textHash"))
      ),
      "Provenance"
    )

  def mentionOf(m: JObj, policy: Option[Option[String]]): AuthorMention = {
    val p0 = obj(m("provenance"))
    val p = policy match {
      case None    => p0
      case Some(v) =>
        JObj(
          p0.fields.filterNot(_._1 == "policyVersion") :+ ("policyVersion" -> v.fold[J](
            JNull
          )(JStr(_)))
        )
    }
    val raw = str(m("rawName"))
    ok(
      AuthorMention.create(
        ok(MentionId.parse(str(m("mentionId"))), "mentionId"),
        ok(WorkId.parse(str(m("workId"))), "workId"),
        long(m("position")).toInt,
        raw,
        ok(TextNormalization.folded(raw), "folded"),
        strOpt(m.get("homonymSuffix")),
        Vector.empty,
        Vector.empty,
        provenance(p, "")
      ),
      "AuthorMention"
    )
  }

  /** Stand-in (b): the reference's works line carries, of the work and of each embedded mention,
    * only its policyVersion, so both get a synthetic work-v1 provenance with that label.
    */
  def workOf(w: JObj, mentions: Map[String, JObj], runId: String, snapshot: String): WorkRecord = {
    val workId = str(w("workId"))
    val (source, key) =
      if (workId.startsWith("dblp:")) (SourceType.Dblp, workId.drop(5))
      else if (workId.startsWith("openalex:")) (SourceType.OpenAlex, workId.drop(9))
      else throw new AdapterFailure("work namespace " + workId)
    val versions = w.get("authorPolicyVersions").map(arr).getOrElse(Vector.empty)
    def prov(label: J): JObj =
      JObj(
        Vector(
          "producer" -> JStr("SyntheticSourceJob"),
          "sources" -> JArr(
            Vector(
              JObj(
                Vector(
                  "sourceType" -> JStr(source.wire),
                  "snapshot" -> JStr(snapshot),
                  "recordId" -> JStr("syn-record/" + key)
                )
              )
            )
          ),
          "runId" -> JStr(runId),
          "policyVersion" -> label
        )
      )
    val authors = arr(w("authors")).zipWithIndex.map { case (a, i) =>
      val m = mentions.getOrElse(str(a), throw new AdapterFailure("work author not presented"))
      val label = versions.lift(i).getOrElse(JNull)
      val embedded = JObj(m.fields.filterNot(_._1 == "provenance") :+ ("provenance" -> prov(label)))
      mentionOf(embedded, None)
    }
    val wp = obj(w("provenance"))
    val year = w.get("year") match {
      case Some(JNum(t)) => Some(t.toInt)
      case _             => None
    }
    ok(
      WorkRecord.create(
        ok(WorkId.parse(workId), "workId"),
        source,
        key,
        "A Synthetic Work",
        "a synthetic work",
        year,
        None,
        None,
        None,
        None,
        Vector.empty,
        authors,
        None,
        provenance(prov(wp.get("policyVersion").getOrElse(JNull)), runId)
      ),
      "WorkRecord"
    )
  }

  val FrozenRefusals: Vector[String] = Vector("AuthorMention:", "Provenance:", "WorkRecord:")

  /** The vectors this binding cannot express, each with its reason in the ACCOUNTING test. */
  val NotBindableNames: Set[String] = Set("adv-oversize-1024", "adv-oversize-1025")

  /** Vectors with a line the frozen author-mention-v1, provenance-v1 or work-v1 contract refuses,
    * presented to core and refused there (counted as not decoding at the J01/J02 gate).
    */
  val frozenRefused: scala.collection.concurrent.TrieMap[String, Unit] =
    scala.collection.concurrent.TrieMap.empty
  val currentVector = new ThreadLocal[String]

  def pass(
      input: JObj,
      config: ResolutionRunConfig,
      acc: Set[String],
      gate: GateLog,
      presented: String
  ): ResolutionGatePass = {
    val slots = obj(input("slots"))
    def one(slot: String): Option[JObj] = arr(slots(slot)) match {
      case Vector(e) => Some(obj(e))
      case es        => gate(s"$slot slot presents ${es.size} entries"); None
    }
    def opens(slot: String, e: JObj): Boolean = {
      val b = bool(e("gateOpens"))
      if (!b) gate(s"$slot gate closed")
      b
    }
    val decisionReads = arr(slots("decision")).map(e => entryRead(obj(e), gate))
    val counters = obj(input("counters"))
    val candidate = one("candidate").flatMap { c =>
      val ups = obj(c("upstreams"))
      val formsOk = ups.fields.forall { case (_, u) =>
        obj(u).get("runCompletionSha256").forall(isHashForm)
      }
      if (!formsOk) gate("candidate upstream hash form")
      if (!opens("candidate", c) || !formsOk) None
      else {
        def rec(role: String): Option[RecordedUpstream] =
          ups
            .get(role)
            .map(obj)
            .map(u =>
              RecordedUpstream(
                str(u("runId")),
                str(u("snapshot")),
                strOpt(u.get("policyVersion")),
                str(u("evidenceClass")),
                str(u("runCompletionSha256"))
              )
            )
        Some(
          CandidateRunRead(
            str(c("runId")),
            str(c("snapshot")),
            str(c("blockingPolicyVersion")),
            str(c("featureSetVersion")),
            str(c("evidenceClass")),
            str(c("completionSha256")),
            rec("IDENTIFIER"),
            rec("DBLP_EXTRACT"),
            rec("SOURCE_NORMALIZE"),
            arr(input("candidates")).map { p0 =>
              val p = obj(p0)
              PublishedCandidate(
                ok(MatchCandidateId.parse(str(p("candidateId"))), "candidateId"),
                SourceSubjectKind
                  .fromWire(str(p("subjectKind")))
                  .getOrElse(
                    throw new AdapterFailure("subjectKind")
                  ),
                str(p("leftId")),
                str(p("rightId"))
              )
            },
            counter(counters.get("SIDES_MENTION")),
            counter(counters.get("RECORDS_WITHOUT_CANDIDATE_NO_CROSS_SOURCE_PARTNER_MENTION")),
            counter(counters.get("RECORDS_WITHOUT_CANDIDATE_OVER_CAP_MENTION")),
            counter(counters.get("RECORDS_WITHOUT_CANDIDATE_ALL_PARTNERS_WITHHELD_MENTION")),
            counter(counters.get("PARTNERS_WITH_WITHHELD"))
          )
        )
      }
    }
    val identifier = one("identifier").flatMap { i =>
      val rr = i.get("rejectedRecords").getOrElse(JNum("0"))
      if (!isCount(rr)) gate("identifier rejectedRecords form")
      if (!opens("identifier", i) || !isCount(rr)) None
      else {
        val obs = arr(input("observations")).map(obj)
        val grp = arr(input("groups")).map(obj)
        def ns(s: String) =
          IdentifierNamespace.fromWire(s).getOrElse(throw new AdapterFailure("namespace " + s))
        val decodedObs = obs
          .filterNot(_.get("decodes").contains(JBool(false)))
          .map(o =>
            ObservationRead(
              ok(ExactObservationId.parse(str(o("observationId"))), "observationId"),
              ns(str(o("namespace"))),
              str(o("value")),
              SourceSubjectKind.Mention,
              str(o("subjectMentionId"))
            )
          )
        val decodedGrp = grp
          .filterNot(_.get("decodes").contains(JBool(false)))
          .map(g =>
            GroupRead(
              ok(ExactGroupId.parse(str(g("groupId"))), "groupId"),
              ns(str(g("namespace"))),
              str(g("value"))
            )
          )
        if (decodedObs.size != obs.size || decodedGrp.size != grp.size)
          gate("identifier lines presented as not decoding (J03/J04 codec, not presented)")
        Some(
          IdentifierRunRead(
            str(i("runId")),
            str(i("snapshot")),
            str(i("evidenceClass")),
            str(i("completionSha256")),
            long(rr),
            DecodedLines(decodedObs, (obs.size - decodedObs.size).toLong),
            DecodedLines(decodedGrp, (grp.size - decodedGrp.size).toLong),
            counter(counters.get("NOT_NORMALIZED_ORCID")),
            counter(counters.get("NOT_NORMALIZED_OPENALEX_AUTHOR"))
          )
        )
      }
    }
    val mentionLines = arr(input("mentions")).map(obj)
    val byId = mentionLines.map(m => str(m("mentionId")) -> m).reverse.toMap
    val workLines = arr(input("works")).map(obj)
    def source(slot: String, origin: String): Option[SourceRunRead] =
      one(slot).filter(s => opens(slot, s)).map { s =>
        val runId = str(s("runId"))
        val ms = mentionLines.filter(m => str(m("runOfOrigin")) == origin)
        val ws = workLines.filter(w => str(w("runOfOrigin")) == origin)
        val good = (x: JObj) => !x.get("decodes").contains(JBool(false))
        if (!ms.forall(good) || !ws.forall(good))
          gate(s"$slot lines presented as not decoding (flag, not presented)")
        // a line that the frozen author-mention-v1, provenance-v1 or work-v1 contract refuses
        // (its validator rejects the line's own values: no provenance source and no
        // sourcesPointer, a repeated source, a blank homonymSuffix, an author out of position)
        // does not decode at the J01/J02 gate (policy s11 X-7 :684, 'Per record' :738); such
        // lines are presented to core's codec, refused there, and counted, not built
        def frozen[A](x: => A): Option[A] =
          try Some(x)
          catch {
            case e: AdapterFailure if FrozenRefusals.exists(e.getMessage.startsWith) =>
              frozenRefused.put(currentVector.get, ()); None
          }
        val dm = ms.filter(good).flatMap(m => frozen(mentionOf(m, None)))
        val dw = ws.filter(good).flatMap(w => frozen(workOf(w, byId, runId, str(s("snapshot")))))
        SourceRunRead(
          runId,
          str(s("snapshot")),
          str(s("evidenceClass")),
          str(s("completionSha256")),
          DecodedLines(dm, (ms.size - dm.size).toLong),
          DecodedLines(dw, (ws.size - dw.size).toLong)
        )
      }
    ResolutionGatePass(
      config,
      presented,
      acc,
      decisionReads,
      candidate,
      identifier,
      source("j01", "J01"),
      source("j02", "J02")
    )
  }

  // ---- core's outputs as JSON, and the comparisons ----------------------------------------------

  final case class CoreOutputs(
      authorship: Vector[J],
      membership: Vector[J],
      mappingDecisions: Vector[J],
      researchers: Vector[J],
      reviewItems: Vector[J],
      table: Option[J],
      refused: Vector[String],
      encoded: Vector[String]
  )

  def coreOutputs(model: ResolutionModel): CoreOutputs = {
    val o = ResolutionProducers.outputs(model)
    val refused = Vector.newBuilder[String]
    val encoded = Vector.newBuilder[String]
    def each[A](name: String, xs: Vector[Either[Vector[ValidationError], A]])(
        enc: A => Either[Vector[ValidationError], String]
    ): Vector[J] =
      xs.flatMap {
        case Left(e)  => refused += (name + ": " + e.mkString("; ")); None
        case Right(a) =>
          enc(a) match {
            case Left(e)  => refused += (name + " encoder: " + e.mkString("; ")); None
            case Right(t) => encoded += t; Some(parse(t))
          }
      }
    val a = each("authorship", o.authorships)(x =>
      ResolutionBoundary.encodeAuthorship(x).map(b => new String(b, StandardCharsets.UTF_8))
    )
    val m = each("membership", o.membership)(x => Right(ResearcherMembership.write(x)))
    val d = each("derived", o.derivedDecisions)(x => Right(MatchDecisionV2.write(x)))
    val r = each("researcher", o.researchers)(x => Right(CanonicalResearcher.write(x)))
    val i = each("reviewItem", o.reviewItems)(x => Right(ReviewQueueItem.write(x)))
    val t = each("counts", Vector(o.counts))(x => Right(ResearcherCount.write(x))).headOption
    CoreOutputs(a, m, d, r, i, t, refused.result(), encoded.result())
  }

  def completionJson(c: CompletionValue): J =
    JObj(
      Vector(
        "runId" -> JStr(c.runId),
        "snapshot" -> (if (c.snapshot == null) JNull else JStr(c.snapshot)),
        "policyVersion" -> JStr(c.policyVersion),
        "policySha256" -> JStr(c.policySha256),
        "evidenceClass" -> JStr(c.evidenceClass),
        "producer" -> JStr(c.producer),
        "decisionGateByteBound" -> c.decisionGateByteBound.fold[J](JNull)(n => JNum(n.toString)),
        "upstreams" -> JArr(c.upstreams.map { u =>
          JObj(
            Vector(
              "role" -> JStr(u.role.wire),
              "runId" -> JStr(u.runId),
              "snapshot" -> JStr(u.snapshot),
              "completionSha256" -> JStr(u.completionSha256),
              "evidenceClass" -> JStr(u.evidenceClass)
            ) ++ u.role.labelMembers.zip(u.labels).map { case (k, v) => k -> JStr(v) }
          )
        }),
        "artifacts" -> JArr(c.artifacts.map { a =>
          JObj(
            Vector(
              "artifact" -> JStr(a.artifact.wire),
              "schemaVersion" -> JStr(a.schemaVersion),
              "records" -> JNum(a.records.toString)
            )
          )
        })
      )
    )

  /** Stand-in (d): the reference's completion without what no invariant recomputes and the
    * reference does not model (A-30: `files`, `jobs`, each upstream's `runDir`) and `schemaVersion`
    * (A-26).
    */
  def expectedCompletion(e: J): J = {
    val c = obj(e)
    JObj(c.fields.filterNot(f => Set("files", "jobs", "schemaVersion")(f._1)).map {
      case ("upstreams", JArr(us)) =>
        "upstreams" -> JArr(us.map(u => JObj(obj(u).fields.filterNot(_._1 == "runDir"))))
      case ("artifacts", JArr(as)) =>
        "artifacts" -> JArr(as.map(a => JObj(obj(a).fields.filterNot(_._1 == "files"))))
      case f => f
    })
  }

  /** The reference's completion value (as `expectedCompletion` gives it) as core's typed value. */
  def completionValue(j: J): CompletionValue = {
    val c = obj(j)
    CompletionValue(
      str(c("runId")),
      c("snapshot") match {
        case JNull => null
        case v     => str(v)
      },
      str(c("policyVersion")),
      str(c("policySha256")),
      str(c("evidenceClass")),
      str(c("producer")),
      c("decisionGateByteBound") match {
        case JNull => None
        case v     => Some(long(v))
      },
      arr(c("upstreams")).map { u0 =>
        val u = obj(u0)
        val role = ResolutionUpstreamRole
          .fromWire(str(u("role")))
          .getOrElse(throw new AdapterFailure("role"))
        CompletionUpstream(
          role,
          str(u("runId")),
          str(u("snapshot")),
          str(u("completionSha256")),
          str(u("evidenceClass")),
          role.labelMembers.map(k => str(u(k)))
        )
      },
      arr(c("artifacts")).map { a0 =>
        val a = obj(a0)
        CompletionArtifact(
          ResolutionArtifact
            .fromWire(str(a("artifact")))
            .getOrElse(throw new AdapterFailure("artifact")),
          str(a("schemaVersion")),
          long(a("records"))
        )
      }
    )
  }

  /** Stand-in (c): core's `researcher-count-v1` in the reference's record model (A-26). Appendix
    * A.5 leaves the member names to domain-engineer ("member names `domain-engineer`'s"), so only
    * the layout is mapped: header `dblpSnapshot`/`openalexSnapshot` to `snapshots` {dblp,
    * openalex}; the header `counters` entries {token, value} to one member per token; `rows`, a
    * list of objects with `row`, to an object keyed by row. Every value is compared unchanged.
    */
  def tableAsReference(j: J): J = {
    val t = obj(j)
    val h = obj(t("header"))
    val header = JObj(h.fields.flatMap {
      case ("dblpSnapshot", v) =>
        Vector("snapshots" -> JObj(Vector("dblp" -> v, "openalex" -> h("openalexSnapshot"))))
      case ("openalexSnapshot", _) => Vector.empty
      case ("counters", JArr(es))  => es.map(e => str(obj(e)("token")) -> obj(e)("value"))
      case f                       => Vector(f)
    })
    val rows = JObj(arr(t("rows")).map { r =>
      val ro = obj(r)
      str(ro("row")) -> JObj(ro.fields.filterNot(_._1 == "row"))
    })
    JObj(t.fields.map {
      case ("header", _) => "header" -> header
      case ("rows", _)   => "rows" -> rows
      case f             => f
    })
  }

  /** The inverse of `tableAsReference` on a changed reference table, with core's table as the
    * template of the layout; a member the template does not have, or lacks, is not mappable.
    */
  def tableFromReference(template: J, ref: J): J = {
    val t = obj(template)
    val r = obj(ref)
    val rh = obj(r("header"))
    val th = obj(t("header"))
    val mapped = scala.collection.mutable.Set("snapshots")
    def need(o: JObj, k: String): J = o.get(k).getOrElse(throw new AdapterFailure("table " + k))
    val header = JObj(th.fields.map {
      case ("dblpSnapshot", _)     => "dblpSnapshot" -> need(obj(need(rh, "snapshots")), "dblp")
      case ("openalexSnapshot", _) =>
        "openalexSnapshot" -> need(obj(need(rh, "snapshots")), "openalex")
      case ("counters", JArr(es)) =>
        "counters" -> JArr(es.map { e =>
          val tok = str(obj(e)("token"))
          mapped += tok
          JObj(Vector("token" -> JStr(tok), "value" -> need(rh, tok)))
        })
      case (k, _) => mapped += k; k -> need(rh, k)
    })
    if (!rh.keys.forall(mapped)) throw new AdapterFailure("table header member added")
    val rr = obj(r("rows"))
    val rows = JArr(arr(t("rows")).map { row0 =>
      val row = obj(row0)
      val name = str(row("row"))
      val src = obj(need(rr, name))
      if (src.keys.toSet != row.keys.filterNot(_ == "row").toSet)
        throw new AdapterFailure("table row members differ")
      JObj(row.fields.map { case (k, v) => if (k == "row") k -> v else k -> src(k) })
    })
    if (rr.keys.size != arr(t("rows")).size) throw new AdapterFailure("table row added")
    if (r.keys.toSet != t.keys.toSet) throw new AdapterFailure("table members differ")
    JObj(t.fields.map {
      case ("header", _) => "header" -> header
      case ("rows", _)   => "rows" -> rows
      case (k, _)        => k -> r(k)
    })
  }

  /** The first path at which two values differ under `same`, with both sides there. */
  def firstDiff(a: J, b: J, path: String): Option[String] =
    (a, b) match {
      case (JObj(x), JObj(y)) =>
        val ks = (x.map(_._1) ++ y.map(_._1)).distinct
        ks.iterator
          .map { k =>
            (x.collectFirst { case (`k`, v) => v }, y.collectFirst { case (`k`, v) => v }) match {
              case (Some(p), Some(q)) => firstDiff(p, q, path + "." + k)
              case (p, q)             =>
                Some(s"$path.$k: reference ${p.map(key)}, core ${q.map(key)}")
            }
          }
          .collectFirst { case Some(d) => d }
      case (JArr(x), JArr(y)) if x.size == y.size =>
        x.zip(y)
          .zipWithIndex
          .iterator
          .map { case ((p, q), i) => firstDiff(p, q, s"$path[$i]") }
          .collectFirst { case Some(d) => d }
      case _ => if (same(a, b)) None else Some(s"$path: reference ${key(a)}, core ${key(b)}")
    }

  def multiset(name: String, expected: Vector[J], actual: Vector[J]): Option[String] = {
    val e = expected.map(key).sorted
    val a = actual.map(key).sorted
    if (e == a) None
    else
      Some(
        s"$name: expected ${e.size} records, core ${a.size}; first expected-only " +
          (e.diff(a)).headOption.getOrElse("-") + "; first core-only " +
          (a.diff(e)).headOption.getOrElse("-")
      )
  }

  /** Arrays the policy orders (record 418 L-3): every breakdown of a table row ("each breakdown a
    * list of entries ... in the order of the column above", s7.3 :473) and the histogram
    * ("ascending member count", :473); the completion's upstreams and artifacts ("exactly five,
    * sorted", "exactly six, sorted", A.9). Member order within an object is domain-engineer's (:473
    * "Member names and order are `domain-engineer`'s") and is not compared.
    */
  val OrderedColumns: Set[String] = Set(
    "mentionsConflictByReason",
    "mentionsConflictByCheck",
    "mentionsUnresolvedByReason",
    "mentionsUncoveredByReason",
    "clusterSizeHistogram"
  )
  def tableOrdered(path: Vector[String]): Boolean =
    path.size == 3 && path(0) == "rows" && OrderedColumns(path(2))
  def completionOrdered(path: Vector[String]): Boolean =
    path == Vector("upstreams") || path == Vector("artifacts")

  /** Equality where arrays at `ordered` paths are compared in order and other arrays of objects as
    * multisets.
    */
  def sameAs(
      name: String,
      expected: J,
      actual: J,
      ordered: Vector[String] => Boolean
  ): Option[String] = {
    def norm(j: J, path: Vector[String]): J =
      j match {
        case JObj(fs) =>
          JObj(fs.map { case (k, v) => k -> norm(v, path :+ k) })
        case JArr(xs) if !ordered(path) && xs.nonEmpty && xs.forall(_.isInstanceOf[JObj]) =>
          JArr(xs.map(norm(_, path)).sortBy(key))
        case JArr(xs) => JArr(xs.map(norm(_, path)))
        case other    => other
      }
    val (e, a) = (norm(expected, Vector.empty), norm(actual, Vector.empty))
    if (same(e, a)) None
    else Some(s"$name: first difference " + firstDiff(e, a, "$").getOrElse("?"))
  }

  // ---- one vector ---------------------------------------------------------------------------------

  sealed abstract class Disposition
  case object Bound extends Disposition
  final case class Partial(gap: String) extends Disposition
  final case class NotBindable(reason: String) extends Disposition

  final case class Computed(model: ResolutionModel, completion: CompletionValue, out: CoreOutputs)

  final case class Result(
      name: String,
      disposition: Disposition,
      independent: Vector[String],
      independentChecks: Int,
      selfConsistency: Vector[String],
      selfChecks: Int,
      reference: Vector[String],
      referenceChecks: Int,
      computed: Option[Computed]
  )

  final class Checks {
    val failures = Vector.newBuilder[String]
    var n = 0
    def check(what: String, cond: => Boolean, detail: => String = ""): Unit = {
      n += 1
      val ok =
        try cond
        catch { case NonFatal(e) => failures += s"$what threw ${e}"; return }
      if (!ok) failures += (what + (if (detail.isEmpty) "" else ": " + detail))
    }
    def opt(m: Option[String]): Unit = { n += 1; m.foreach(failures += _) }
  }

  def listing(j: J): Vector[String] = arr(j).map(str)

  /** Binds one vector. `expected` and `draft` may be perturbed by a negative control. */
  /** `keep`: retain core's computed OUT for the outputFailureInputs that use this vector as their
    * base (the others are dropped, to bound memory in the shared `sbt check` JVM).
    */
  def bind(v: JObj, expected: JObj, draft: JObj, keep: Boolean = false): Result = {
    val name = str(v("name"))
    if (!v.has("input"))
      return Result(
        name,
        NotBindable("input stored as inputSha256 only (above 64 mentions, the star generator)"),
        Vector.empty,
        0,
        Vector.empty,
        0,
        Vector.empty,
        0,
        None
      )
    val input = obj(v("input"))
    currentVector.set(name)
    val ind = new Checks
    val self = new Checks
    val refc = new Checks
    val gate = new GateLog
    val stop = strOpt(expected.get("operationalStop"))
    val gaps = Vector.newBuilder[String]
    var computed: Option[Computed] = None
    def finish(): Result = {
      if (gate.reasons.nonEmpty) gaps += GateGap
      val g = gaps.result().distinct
      Result(
        name,
        if (g.isEmpty) Bound else Partial(g.mkString("; ")),
        ind.failures.result(),
        ind.n,
        self.failures.result(),
        self.n,
        refc.failures.result(),
        refc.n,
        computed
      )
    }
    try {
      val cfgRead = ResolutionRunConfig.readBytes(cfgBytes(input))
      ind.check(
        "CFG: cannot be read exactly when the reference stops with CONFIG_UNREADABLE",
        cfgRead.isLeft == stop.contains(CfgStop),
        s"reference stop $stop; core ${cfgRead.left.toOption.map(_.mkString("; "))}"
      )
      refc.check(
        "CFG DRAFT: the reference's stop before the gate pass holds while DRAFT too " +
          "(expectedDraft: no state, [])",
        !stop.contains(CfgStop) || (draft.get("state").contains(JNull) && listing(
          draft("refusals")
        ).isEmpty && draft.get("refused").contains(JBool(false)))
      )
      cfgRead.toOption.foreach { cfg =>
        self.check(
          "CFG round trip: write then read gives the same configuration",
          ResolutionRunConfig.readBytes(u8(ResolutionRunConfig.write(cfg))) == Right(cfg)
        )
      }
      if (stop.contains(CfgStop) || cfgRead.isLeft) return finish()
      val cfg = cfgRead.toOption.get
      if (stop.contains(RunPathStop)) {
        // B-2 'Run paths' is the runner's (hadoop-engineer's ResolutionPipeline.slotRunDirProblem):
        // core's codec must represent the configuration (bound above); the stop is not reachable
        gaps += "UNSAFE_RUN_PATH stop is hadoop-only (F-17: ResolutionPipelineSpec)"
        return finish()
      }
      val acc = arr(input("acc")).map(str).toSet
      // order 574: a vector that sets DRAFT presents the pinned DRAFT bytes; every other vector
      // presents the live (accepted) file
      val presented = if (setsDraft(v)) draftSha else policySha
      val p = pass(input, cfg, acc, gate, presented)
      val pre = ResolutionRules.evaluate(p)
      // s11 item 3, order 574: while DRAFT, P is the pinned DRAFT bytes' SHA-256 and ACC is empty
      val preDraft =
        ResolutionRules.evaluate(p.copy(policySha256 = draftSha, acceptedPolicySha256 = Set.empty))
      // order 574 unaccepted-hash regression: the DRAFT bytes against ACC holding only the
      // accepted SHA-256 refuse by X-9 exactly as the DRAFT state does
      val preUnaccepted =
        ResolutionRules.evaluate(
          p.copy(policySha256 = draftSha, acceptedPolicySha256 = Set(policySha))
        )
      val expState = expected.get("state").flatMap(s => strOpt(Some(s)))
      val expList = listing(expected("refusals"))
      val post = Set("X-10", "X-15")
      ind.check(
        "binding state",
        expState.contains(pre.state.wire),
        s"reference $expState, core ${pre.state.wire}"
      )
      ind.check(
        "refusal listing decided before computation",
        pre.listing == expList.filterNot(post),
        s"reference ${expList.filterNot(post)}, core ${pre.findings}; " + lineDiagnosis(p)
      )
      ind.check(
        "DRAFT: state and listing (s11 item 3)",
        preDraft.state.wire == strOpt(draft.get("state")).getOrElse("") &&
          preDraft.listing == listing(draft("refusals")),
        s"reference ${draft.get("state")} ${listing(draft("refusals"))}, core " +
          s"${preDraft.state.wire} ${preDraft.listing}"
      )
      ind.check(
        "unaccepted hash: the DRAFT bytes against ACC = [accepted SHA-256] give the DRAFT state " +
          "and listing (X-9; order 574)",
        preUnaccepted.state.wire == strOpt(draft.get("state")).getOrElse("") &&
          preUnaccepted.listing == listing(draft("refusals")) &&
          preUnaccepted.listing.contains("X-9"),
        s"reference ${draft.get("state")} ${listing(draft("refusals"))}, core " +
          s"${preUnaccepted.state.wire} ${preUnaccepted.listing}"
      )
      self.check("evaluate is deterministic", ResolutionRules.evaluate(p) == pre)
      self.check(
        "state and binding agree with evaluate",
        ResolutionRules.state(p) == ((pre.state, pre.binding)) &&
          ResolutionRules.binding(p) == pre.binding
      )
      self.check(
        "the binding state does not depend on ACC or on P (the DRAFT bytes, order 574)",
        preDraft.state == pre.state && preDraft.binding == pre.binding
      )
      p.decisionReads.foreach {
        case DecisionEntryRead.Present(dc, _, _) =>
          self.check(
            "Dc round trip",
            DecisionRunCompletion.readBytes(u8(DecisionRunCompletion.write(dc))) == Right(dc)
          )
        case _ => ()
      }
      if (pre.refused || pre.state != BindingState.S4) return finish()
      val runs = ResolutionRules.boundRuns(p)
      self.check("S4 with no listing has bound runs (evaluate and boundRuns agree)", runs.isDefined)
      if (runs.isEmpty) return finish()
      val context = ResolutionRunContext(
        ok(RunId.parse(str(obj(input("resolution"))("runId"))), "RID"),
        presented,
        cfg,
        Some(long(obj(input("resolution"))("gateByteBound")))
      )
      val model = ResolutionModel.compute(runs.get, context)
      val completion = ResolutionProducers.expectedCompletion(model)
      val written = ResolutionInvariants.writtenFromModel(model, Some(completion))
      val after = ResolutionInvariants.evaluate(model, written)
      // record 486 F-3 (order 489): the (ao) vector stores no failing set, so this is read only
      // where one is stored
      lazy val expFailed = listing(expected("failedInvariants"))
      ind.check(
        "X-15 after computation",
        after.listing.contains("X-15") == expList.contains("X-15"),
        s"reference ${expList.filter(post)}, core ${after.listing}"
      )
      if (expList.contains("X-10") && NoStatedFailingSet(name)) {
        // policy s11 (ao), s7.4 T-9 'Two or more groups' (A17, A17b): the listing is stated; the
        // failing set is not, so the T-9 consequence is checked on core's own written rows
        refc.check(
          "s11 (ao): the reference stores the listing only, no failedInvariants and no " +
            "failureMessages (record 486 F-3)",
          expected.get("failedInvariants").isEmpty && expected.get("failureMessages").isEmpty
        )
        ind.check(
          "X-10 after computation (s11 (ao): no exact failing set stated)",
          after.listing == Vector("X-10"),
          s"reference ${expList.filter(post)}, core ${after.listing} ${after.failedInvariants}"
        )
        val carried = written.membership.exists(_.researcherId.isDefined)
        val fi = after.failedInvariants.toSet
        ind.check(
          "s7.4 T-9 two or more groups: T-9 fails when a written row carries the ID, else it has " +
            "no input and T-1, T-10 and T-14 fail",
          if (carried) fi("T-9") else !fi("T-9") && Set("T-1", "T-10", "T-14").subsetOf(fi),
          s"rows carrying a researcherId: $carried; core ${after.failedInvariants}"
        )
      } else if (expList.contains("X-10"))
        ind.check(
          "X-10 after computation, with the failed T-ids",
          after.listing == Vector("X-10") && after.failedInvariants == expFailed,
          s"reference ${expList.filter(post)} $expFailed, core ${after.listing} " +
            s"${after.failedInvariants}"
        )
      else if (!expList.contains("X-15"))
        self.check(
          "every invariant holds on core's own OUT (writtenFromModel)",
          after.listing.isEmpty && after.failedInvariants.isEmpty,
          s"core ${after.listing} ${after.failedInvariants}"
        )
      val out = coreOutputs(model)
      if (keep) computed = Some(Computed(model, completion, out))
      self.check(
        "compute is deterministic",
        coreOutputs(ResolutionModel.compute(runs.get, context)).encoded == out.encoded
      )
      self.check(
        "every computed record's encoding decodes and re-encodes to the same bytes",
        roundTrips(out),
        "a record did not round-trip"
      )
      self.check(
        "invariants on OUT re-read through the codecs equal those on the model's OUT",
        ResolutionInvariants.evaluate(model, reread(out, Some(completion))) == after
      )
      stop match {
        case Some(EncoderStop) =>
          gaps += "completion-encoder refusal is abstract (A-37) and hadoop's stop"
        case Some(s) =>
          gaps += s"copy-pass stop $s is hadoop-only (F-17: ResolutionPipelineSpec)"
        case None =>
          expected.get("outputs").map(obj).foreach { eo =>
            ind.check(
              "no producer or encoder refuses a computed record",
              out.refused.isEmpty,
              out.refused.mkString("; ")
            )
            ind.opt(multiset("authorship-v1", arr(eo("authorship")), out.authorship))
            ind.opt(multiset("researcher-membership-v1", arr(eo("membership")), out.membership))
            ind.opt(
              multiset(
                "derived match-decision-v2",
                arr(eo("mappingDecisions")),
                out.mappingDecisions
              )
            )
            ind.opt(multiset("researcher-v1", arr(eo("researchers")), out.researchers))
            ind.opt(multiset("review-queue-item-v1", arr(eo("reviewItems")), out.reviewItems))
            ind.check("researcher-count-v1 present", out.table.isDefined)
            out.table.foreach(t =>
              ind.opt(
                sameAs("researcher-count-v1", eo("table"), tableAsReference(t), tableOrdered)
              )
            )
            ind.opt(
              sameAs(
                "resolution-run-completion-v1 value",
                expectedCompletion(eo("completion")),
                completionJson(completion),
                completionOrdered
              )
            )
          }
          refc.check(
            "a vector the reference completes carries outputs",
            expected.has("outputs") == (expList.isEmpty)
          )
      }
    } catch {
      case e: AdapterFailure =>
        return Result(
          name,
          NotBindable("adapter: " + e.getMessage),
          Vector.empty,
          0,
          Vector.empty,
          0,
          Vector.empty,
          0,
          None
        )
      case NonFatal(e) =>
        ind.check("core threw", false, e.toString)
    }
    finish()
  }

  /** For a mismatch message: the first decision line core does not read as a record, and why. */
  def lineDiagnosis(p: ResolutionGatePass): String =
    p.decisionReads
      .flatMap(r => ResolutionRules.decisionLines(r))
      .iterator
      .map(l => MatchDecisionV2.readLine(l) -> l)
      .collectFirst { case (Left(e), l) =>
        "first non-record line: " + e.mkString("; ") + " in " +
          new String(l, StandardCharsets.UTF_8).take(400)
      }
      .getOrElse("every decision line is a record")

  def roundTrips(o: CoreOutputs): Boolean = {
    def rt[A](codec: WireCodec[A], js: Vector[J]): Boolean =
      js.forall { j =>
        val t = write(j, sorted = false, ascii = false)
        codec.read(t).map(codec.write) == Right(t)
      }
    rt(ResearcherMembership, o.membership) && rt(MatchDecisionV2, o.mappingDecisions) &&
    rt(CanonicalResearcher, o.researchers) && rt(ReviewQueueItem, o.reviewItems) &&
    rt(ResearcherCount, o.table.toVector) && o.authorship.forall { j =>
      val t = write(j, sorted = false, ascii = false)
      AuthorshipRecord
        .read(t)
        .flatMap(ResolutionBoundary.encodeAuthorship)
        .map(b => new String(b, StandardCharsets.UTF_8)) == Right(t)
    }
  }

  def reread(o: CoreOutputs, completion: Option[CompletionValue]): ResolutionWritten = {
    def rd[A](codec: WireCodec[A], js: Vector[J]): Vector[A] =
      js.map(j => ok(codec.read(write(j, sorted = false, ascii = false)), codec.toString))
    ResolutionWritten(
      rd(AuthorshipRecord, o.authorship),
      rd(ResearcherMembership, o.membership),
      rd(MatchDecisionV2, o.mappingDecisions),
      rd(CanonicalResearcher, o.researchers),
      rd(ReviewQueueItem, o.reviewItems),
      rd(ResearcherCount, o.table.toVector),
      Vector.empty,
      completion
    )
  }

  // ---- outputFailureInputs (record 418 M-2): T-1, T-9..T-14 and X-10 over changed outputs -------

  final case class FailureResult(
      index: Int,
      base: String,
      description: String,
      disposition: Disposition,
      independent: Vector[String],
      checks: Int,
      viaEncodeRefusal: Boolean,
      invariants: Option[(Vector[String], Vector[String])]
  ) {
    def label: String = s"#$index $base: ${description.take(90)}"
  }

  val StandInEGap: String =
    "stand-in (e): a changed value core's codec refuses is presented as an encode refusal of its " +
      "artifact; the policy states X-10 for it (s11 X-10 :687) but not which T-ids then fail, so " +
      "the listing is compared and the reference's T-id set, which reads the refused value as " +
      "written, is not"

  /** Record 428 B: the failed invariants the ruling states for the six FINDING-4 inputs. #77 is
    * policy s11 (aj) since A17 (human order 453 s1, W-e2 and W-e3; order 479): exactly [T-1, T-6,
    * T-7, T-14], no T-id open any more; #73 is s11 (ai), exactly [T-10]. The reference must state
    * exactly these, and each is an ordinary INDEPENDENT check.
    */
  val Record428: Vector[((String, String), Vector[String])] = Vector(
    (
      "combined-x1-x2-x6-x7",
      "(z) T-10 (c) extra: a derived decision for a mention that is not MAPPED"
    ) -> Vector("T-10"),
    ("x1", "(z) T-14 extra: a membership row for a mentionId outside B-3") ->
      Vector("T-1", "T-6", "T-7", "T-14"),
    ("x1", "(z) T-14 duplicate: two researcher rows carry one researcherId") -> Vector("T-14"),
    ("x1", "(z) T-14 extra: a researcher row for no recomputed researcher") -> Vector("T-14"),
    (
      "x1",
      "(ah) T-14 the computed researcher row is missing (the implementation could not build it)"
    ) -> Vector("T-14"),
    ("x1", "(d3) encoder refuses and T-14 fails: the computed researcher row is missing") ->
      Vector("T-14")
  )

  /** Order 479 (human order 453 s1): the failed invariants policy s11 states for the A17
    * output-failure inputs (ak) and (al) ((ai) is #73 and (aj) is #77, both in Record428), the set
    * derived for the record 433 W-e6 input from s7.4 T-9 (a decision's rightId) and T-10 (d) and
    * (e), and the set derived for record 461 item 4 (as (al), the anchor carrier o11's row written
    * UNRESOLVED: T-9 recomputes rung 4 from the written members, s7.4 T-9 'Scope'). Keyed by base
    * vector and the description's prefix. The reference must state exactly these, and core is
    * compared with them.
    */
  val RecordA17: Vector[((String, String), Vector[String])] = Vector(
    ("x1", "(ak) ") -> Vector("T-6", "T-7", "T-14"),
    ("x1", "(al) ") -> Vector("T-1", "T-6", "T-8", "T-10", "T-14"),
    ("x1", "(W-e6) ") -> Vector("T-9", "T-10"),
    ("x1", "(r461-4) ") -> Vector("T-1", "T-6", "T-8", "T-9", "T-10", "T-14")
  )

  /** Policy s11 (ao) (A17, A17b record 467 option (i)): X-10 once accepted, with no exact failing
    * set stated for the output of the modules/core producers. Since order 489 (record 486 F-3) the
    * vector stores no failedInvariants and no failureMessages (the reference producer selects no
    * group, and nothing derived from its output is stored); s7.4 T-9 'Two or more groups' is
    * checked instead on core's own output (a written row carrying the ID makes T-9 fail; none makes
    * T-9 have no input, with T-1, T-10 and T-14 failing).
    */
  val NoStatedFailingSet: Set[String] = Set("a17-ao-two-groups")

  /** The outputFailureInputs entries bound in full (order 479: 76 before, #77 and four A17 inputs
    * added).
    */
  val BoundFailureInputs: Int = 81

  /** The artifact lists of the reference's outputs, with their contract and core's codec. */
  final case class ListArtifact(
      member: String,
      artifact: ResolutionArtifact,
      core: CoreOutputs => Vector[J]
  )
  val ListArtifacts: Vector[ListArtifact] = Vector(
    ListArtifact("authorship", ResolutionArtifact.Authorships, _.authorship),
    ListArtifact("membership", ResolutionArtifact.Membership, _.membership),
    ListArtifact("mappingDecisions", ResolutionArtifact.DerivedDecisions, _.mappingDecisions),
    ListArtifact("researchers", ResolutionArtifact.Researchers, _.researchers),
    ListArtifact("reviewItems", ResolutionArtifact.ReviewItems, _.reviewItems)
  )

  /** Binds one failure input: core's OUT of its base vector, changed by the input's outputChange,
    * read through core's codecs (a value a codec refuses becomes an encode refusal of its artifact,
    * stand-in (e)), and judged by core's ResolutionInvariants against the reference's failed
    * invariants and listing once accepted.
    */
  def bindFailure(index: Int, fi: JObj, base: Option[Result]): FailureResult = {
    val baseName = str(fi("baseVector"))
    val desc = str(fi("description"))
    var tids: Option[(Vector[String], Vector[String])] = None
    def result(d: Disposition, ind: Checks, via: Boolean) =
      FailureResult(index, baseName, desc, d, ind.failures.result(), ind.n, via, tids)
    def nb(reason: String) = result(NotBindable(reason), new Checks, false)
    val computed = base.flatMap(_.computed) match {
      case Some(c) => c
      case None    =>
        return nb(
          "base vector not computed by this binding: " +
            base.map(_.disposition.toString).getOrElse("absent")
        )
    }
    val ch = obj(fi("outputChange"))
    val encoderRefuses = str(fi("completionEncoder")) == "refuses"
    val ind = new Checks
    var via = false
    val refusals = Vector.newBuilder[EncodeRefusal]
    try {
      // every list change, on core's own JSON records
      val lists: Map[String, Vector[J]] = ListArtifacts.map { la =>
        val core0 = la.core(computed.out)
        val change = ch.get(la.member).map(obj)
        val core1 = change.fold(core0) { c =>
          var xs = core0
          arr(c("removed")).foreach { r =>
            val i = xs.indexWhere(x => same(x, r))
            if (i < 0) throw new AdapterFailure(s"${la.member}: a removed record is not core's")
            xs = xs.patch(i, Nil, 1)
          }
          arr(c("added")).foreach { a =>
            obj(a).get("schemaVersion").foreach { sv =>
              if (sv != JStr(la.artifact.schemaVersion))
                throw new AdapterFailure(
                  s"${la.member}: an added record carries schemaVersion ${key(sv)}, the codec's " +
                    "own constant, which no decoded record value carries"
                )
            }
          }
          xs ++ arr(c("added"))
        }
        la.member -> core1
      }.toMap
      def decode[A](la: String, artifact: ResolutionArtifact)(
          read: String => Either[Vector[ValidationError], A]
      ): Vector[A] =
        lists(la).flatMap { j =>
          read(write(j, sorted = false, ascii = false)) match {
            case Right(a) => Some(a)
            case Left(_)  =>
              via = true
              refusals += EncodeRefusal(artifact, "changed " + la); None
          }
        }
      val authorships =
        decode("authorship", ResolutionArtifact.Authorships)(t => AuthorshipRecord.read(t))
      val membership =
        decode("membership", ResolutionArtifact.Membership)(t => ResearcherMembership.read(t))
      val derived =
        decode("mappingDecisions", ResolutionArtifact.DerivedDecisions)(t =>
          MatchDecisionV2.read(t)
        )
      val researchers =
        decode("researchers", ResolutionArtifact.Researchers)(t => CanonicalResearcher.read(t))
      val items =
        decode("reviewItems", ResolutionArtifact.ReviewItems)(t => ReviewQueueItem.read(t))
      val counts: Vector[ResearcherCount] = ch.get("table") match {
        case None =>
          computed.out.table.toVector.map(t =>
            ok(ResearcherCount.read(write(t, false, false)), "table")
          )
        case Some(t) =>
          val template = computed.out.table.getOrElse(throw new AdapterFailure("no core table"))
          ResearcherCount.read(write(tableFromReference(template, t), false, false)) match {
            case Right(c) => Vector(c)
            case Left(_)  =>
              via = true
              refusals += EncodeRefusal(ResolutionArtifact.Counts, "changed table"); Vector.empty
          }
      }
      val completion: CompletionValue = ch.get("completion") match {
        case None    => computed.completion
        case Some(c) => completionValue(expectedCompletion(c))
      }
      // a change that core's typed OUT cannot carry at all: nothing to bind
      val coreVisible =
        ListArtifacts.exists(la => ch.has(la.member)) || ch.has("table") ||
          (ch.has("completion") && completion != computed.completion)
      if (!ch.fields.isEmpty && !coreVisible)
        return nb(
          "the change is only in completion members core's CompletionValue does not carry " +
            "(files, jobs, an upstream's runDir; no invariant recomputes them, s2.2 'Closed')"
        )
      val written = ResolutionWritten(
        authorships,
        membership,
        derived,
        researchers,
        items,
        counts,
        refusals.result(),
        Some(completion)
      )
      val got = ResolutionInvariants.evaluate(computed.model, written)
      val expFailed = listing(fi("failedInvariants"))
      val expListing = listing(fi("refusalsAccepted")).filter(Set("X-10", "X-15"))
      tids = Some((expFailed, got.failedInvariants))
      if (!via)
        ind.check(
          "failed invariants",
          got.failedInvariants == expFailed,
          s"reference $expFailed, core ${got.failedInvariants}"
        )
      ind.check(
        "listing after computation (once accepted)",
        got.listing == expListing,
        s"reference $expListing, core ${got.listing}"
      )
    } catch {
      case e: AdapterFailure => return nb("adapter: " + e.getMessage)
      case NonFatal(e)       => ind.check("core threw", false, e.toString)
    }
    val gaps =
      (if (encoderRefuses)
         Vector("completion-encoder refusal is abstract (A-37) and the stop is hadoop's")
       else Vector.empty) ++ (if (via) Vector(StandInEGap) else Vector.empty)
    result(if (gaps.isEmpty) Bound else Partial(gaps.mkString("; ")), ind, via)
  }

  // ---- resolution-run-outcome-v1 cases (s7.6 'Outcome-codec requirements', D7) ------------------

  final case class OutcomeResult(name: String, independent: Vector[String], self: Vector[String])

  def bindOutcome(c: JObj, expected: JObj): OutcomeResult = {
    val ind = new Checks
    val self = new Checks
    val rec = obj(c("record"))
    val bytes = u8(write(rec, sorted = false, ascii = true))
    val read = ResolutionRunOutcome.readBytes(bytes)
    val decodes = bool(expected("decodes"))
    ind.check(
      "decodes exactly when the policy's requirements and Q-1/Q-2 allow it",
      read.isRight == decodes,
      s"reference decodes=$decodes refusedBy=${expected("refusedBy")}; core ${read.left.toOption
          .map(_.mkString("; "))}"
    )
    val g = str(expected("readerG"))
    val coreG = read match {
      case Left(_)  => "NOT_READABLE"
      case Right(o) =>
        if (
          ResolutionOutcomeRule.accepts(
            o,
            ok(RunId.parse(str(rec("runId"))), "RID"),
            str(rec("snapshot"))
          )
        ) "ACCEPTED"
        else "REFUSED_BY_OUTCOME_RULE"
    }
    ind.check(
      "(g): unreadable, refused by the outcome rule, or accepted",
      coreG == g,
      s"reference $g, core $coreG"
    )
    read.toOption.foreach { o =>
      self.check(
        "outcome round trip: decode, encode, decode",
        ResolutionRunOutcome.readBytes(u8(ResolutionRunOutcome.write(o))) == Right(o)
      )
    }
    OutcomeResult(str(c("name")), ind.failures.result(), self.failures.result())
  }
}

class ResolutionReferenceBindingSpec extends AnyFunSuite {
  import ResolutionReferenceBindingSpec._

  private val vectors: Vector[JObj] = arr(doc("vectors")).map(obj)
  private val failureInputs: Vector[JObj] = arr(doc("outputFailureInputs")).map(obj)
  private val failureBases: Set[String] = failureInputs.map(fi => str(fi("baseVector"))).toSet
  private val results: Vector[Result] =
    vectors.map(v =>
      bind(v, obj(v("expected")), obj(v("expectedDraft")), failureBases(str(v("name"))))
    )
  private val byName: Map[String, Result] = results.map(r => r.name -> r).toMap
  private val cases: Vector[JObj] = arr(doc("outcomeCodecCases")).map(obj)
  private val outcomeResults = cases.map(c => bindOutcome(c, obj(c("expected"))))
  private val failureResults: Vector[FailureResult] = failureInputs.zipWithIndex.map {
    case (fi, i) => bindFailure(i, fi, byName.get(str(fi("baseVector"))))
  }

  results.filter(r => !r.disposition.isInstanceOf[NotBindable]).foreach { r =>
    test(s"INDEPENDENT ${r.name} (${r.independentChecks} checks)") {
      assert(r.independent.isEmpty, r.independent.mkString(" | "))
    }
    test(s"SELF-CONSISTENCY ${r.name} (${r.selfChecks} checks)") {
      assert(r.selfConsistency.isEmpty, r.selfConsistency.mkString(" | "))
    }
  }

  outcomeResults.foreach { r =>
    test(s"INDEPENDENT outcome codec ${r.name}") {
      assert(r.independent.isEmpty, r.independent.mkString(" | "))
    }
    test(s"SELF-CONSISTENCY outcome codec ${r.name}") {
      assert(r.self.isEmpty, r.self.mkString(" | "))
    }
  }

  failureResults.filter(r => !r.disposition.isInstanceOf[NotBindable]).foreach { r =>
    test(s"INDEPENDENT failure input ${r.label} (${r.checks} checks)") {
      assert(r.independent.isEmpty, r.independent.mkString(" | "))
    }
  }

  test(
    "A17 (human order 453 s1; order 479): #77 is s11 (aj), fully determined and Bound; no failure " +
      "input has a T-id left open under the policy"
  ) {
    val r = failureResults.find(f =>
      f.base == "x1" && f.description == "(z) T-14 extra: a membership row for a mentionId outside B-3"
    )
    assert(r.isDefined)
    assert(r.get.index == 77 && r.get.disposition == Bound, r.get.toString)
    assert(r.get.invariants.exists(_._1 == Vector("T-1", "T-6", "T-7", "T-14")), r.get.toString)
  }

  test(
    "A17 (order 479): the (ak), (al), W-e6 and record 461 item 4 inputs are compared, and the reference states " +
      "exactly the policy's failed invariants"
  ) {
    RecordA17.foreach { case ((base, prefix), stated) =>
      val r = failureResults.filter(f => f.base == base && f.description.startsWith(prefix))
      assert(r.size == 1, s"$base: $prefix")
      assert(r.head.disposition == Bound && !r.head.viaEncodeRefusal, r.head.toString)
      assert(r.head.checks >= 2, s"not compared: ${r.head}")
      assert(r.head.invariants.exists(_._1 == stated), r.head.toString)
    }
  }

  test(
    "RECORD 428: the six FINDING-4 inputs are compared, and the reference states the ruling's " +
      "failed invariants"
  ) {
    Record428.foreach { case ((base, desc), ruled) =>
      val r = failureResults.find(f => f.base == base && f.description == desc)
      assert(r.isDefined, s"$base: $desc")
      assert(!r.get.viaEncodeRefusal && r.get.invariants.isDefined, r.get.toString)
      assert(r.get.checks >= 2, s"not compared: ${r.get}")
      assert(r.get.invariants.get._1 == ruled, r.get.toString)
    }
  }

  test("REFERENCE-CONSISTENCY: the reference's own statements agree with each other") {
    val n = results.map(_.referenceChecks).sum
    val bad = results.filter(_.reference.nonEmpty)
    info(s"REFERENCE-CONSISTENCY checks $n, failing vectors ${bad.size}")
    assert(bad.isEmpty, bad.map(r => r.name + ": " + r.reference.mkString(" | ")).mkString("; "))
  }

  test(
    "ACCOUNTING: every vector and every outputFailureInputs entry is bound, partly bound with a " +
      "named gap, or not bindable with a reason"
  ) {
    def report(what: String, ds: Vector[(String, Disposition)]): (Int, Int, Int) = {
      val bound = ds.count(_._2 == Bound)
      val partial = ds.collect { case (n, Partial(g)) => n -> g }
      val not = ds.collect { case (n, NotBindable(g)) => n -> g }
      info(
        s"$what ${ds.size}: bound $bound, partly bound ${partial.size}, not bindable ${not.size}"
      )
      partial.groupBy(_._2).toVector.sortBy(_._1).foreach { case (g, ns) =>
        info(s"$what PARTIAL (${ns.size}) $g: ${ns.map(_._1).mkString(", ")}")
      }
      not.groupBy(_._2).toVector.sortBy(_._1).foreach { case (g, ns) =>
        info(s"$what NOT BINDABLE (${ns.size}) $g: ${ns.map(_._1).mkString(", ")}")
      }
      (bound, partial.size, not.size)
    }
    val (vb, vp, vn) = report("vectors", results.map(r => r.name -> r.disposition))
    val (fb, fp, fn) =
      report("outputFailureInputs", failureResults.map(r => r.label -> r.disposition))
    val ind = results.map(_.independentChecks).sum
    val self = results.map(_.selfChecks).sum
    info(
      s"INDEPENDENT vector checks $ind, mismatching vectors ${results.count(_.independent.nonEmpty)}"
    )
    info(
      s"SELF-CONSISTENCY vector checks $self, failing vectors " +
        s"${results.count(_.selfConsistency.nonEmpty)}"
    )
    info(
      s"INDEPENDENT failure-input checks ${failureResults.map(_.checks).sum}, mismatching " +
        s"${failureResults.count(_.independent.nonEmpty)}; bound through stand-in (e) (a changed " +
        s"value core's codec refuses, presented as an encode refusal): " +
        s"${failureResults.count(r => r.viaEncodeRefusal && !r.disposition.isInstanceOf[NotBindable])}"
    )
    val viaE = failureResults.filter(r => r.viaEncodeRefusal && r.invariants.isDefined)
    val viaEDiffer = viaE.filter(r => r.invariants.exists { case (a, b) => a != b })
    info(
      s"stand-in (e) inputs ${viaE.size}: T-id sets not compared; equal on " +
        s"${viaE.size - viaEDiffer.size}, different on ${viaEDiffer.size}: " +
        viaEDiffer
          .map(r => r.label + " " + r.invariants.map { case (a, b) => s"reference $a core $b" }.get)
          .mkString("; ")
    )
    info(
      s"outcome-codec cases ${outcomeResults.size}: INDEPENDENT mismatching " +
        s"${outcomeResults.count(_.independent.nonEmpty)}"
    )
    info(
      s"vectors with a line the frozen author-mention-v1/provenance-v1/work-v1 contracts refuse " +
        s"(presented, refused by core, counted as not decoding): " +
        s"${frozenRefused.keys.toVector.sorted.mkString(", ")}"
    )
    assert(results.size == vectors.size && vectors.size == 551)
    assert(vb + vp + vn == results.size)
    assert(
      results.collect { case Result(n, NotBindable(_), _, _, _, _, _, _, _) => n }.toSet ==
        NotBindableNames
    )
    assert(failureResults.size == failureInputs.size && failureInputs.size == 129)
    assert(fb + fp + fn == failureResults.size)
    assert(outcomeResults.size == 15)

    // Order 442 (record 441 F-1): every disposition count, its gap breakdown and the
    // not-bindable failure inputs are pinned, so drift fails instead of only printing. Order 479:
    // nine A17 vectors (eight Bound, (am) through the transcribed gate), four A17 failure inputs
    // (Bound), #77 Bound, one Q-3 outcome case. Order 489: the A17d vector (ao'), Bound.
    def breakdown(ds: Vector[Disposition]): Map[String, Int] =
      ds.collect {
        case Partial(g)     => "PARTIAL " + g
        case NotBindable(g) => "NOT BINDABLE " + g
      }.groupBy(identity)
        .map { case (g, xs) => g -> xs.size }
    val hadoopOnly = " is hadoop-only (F-17: ResolutionPipelineSpec)"
    val encoderGap = "completion-encoder refusal is abstract (A-37) and the stop is hadoop's"
    val vectorBreakdown = Map(
      "PARTIAL " + GateGap -> 115,
      "PARTIAL UNSAFE_RUN_PATH stop" + hadoopOnly -> 6,
      "PARTIAL completion-encoder refusal is abstract (A-37) and hadoop's stop" -> 1,
      "PARTIAL copy-pass stop COPY_NOT_WRITTEN" + hadoopOnly -> 1,
      "PARTIAL copy-pass stop COPY_PASS_COMPLETION_CHANGED" + hadoopOnly -> 4,
      "PARTIAL copy-pass stop COPY_PASS_COMPLETION_NOT_PRESENT" + hadoopOnly -> 6,
      "PARTIAL copy-pass stop COPY_PASS_FILE_NOT_PRESENT" + hadoopOnly -> 9,
      "PARTIAL copy-pass stop COPY_PASS_OUTCOME_NOT_ACCEPTED" + hadoopOnly -> 12,
      "PARTIAL copy-pass stop COPY_PASS_RUN_DIRECTORY" + hadoopOnly -> 3,
      "PARTIAL copy-pass stop COPY_SHA_MISMATCH" + hadoopOnly -> 1,
      "NOT BINDABLE input stored as inputSha256 only (above 64 mentions, the star generator)" -> 2
    )
    assert((vb, vp, vn) == (391, 158, 2), (vb, vp, vn))
    assert(vectorBreakdown.values.sum == vp + vn)
    assert(breakdown(results.map(_.disposition)) == vectorBreakdown)
    val failureBreakdown = Map(
      "PARTIAL " + encoderGap -> 5,
      "PARTIAL " + encoderGap + "; " + StandInEGap -> 1,
      "PARTIAL " + StandInEGap -> 35,
      "NOT BINDABLE adapter: membership: an added record carries schemaVersion " +
        "s:\"researcher-membership-v9\", the codec's own constant, which no decoded record " +
        "value carries" -> 1,
      "NOT BINDABLE base vector not computed by this binding: NotBindable(input stored as " +
        "inputSha256 only (above 64 mentions, the star generator))" -> 1,
      "NOT BINDABLE the change is only in completion members core's CompletionValue does not " +
        "carry (files, jobs, an upstream's runDir; no invariant recomputes them, s2.2 'Closed')" ->
        5
    )
    assert((fb, fp, fn) == (BoundFailureInputs, 41, 7), (fb, fp, fn))
    assert(failureBreakdown.values.sum == fp + fn)
    assert(breakdown(failureResults.map(_.disposition)) == failureBreakdown)
    assert(
      failureResults.collect {
        case r if r.disposition.isInstanceOf[NotBindable] => r.label
      }.toSet ==
        Set(
          "#54 adv-oversize-1025: (p) T-13 differing: C-6 fact maxClusterMembers",
          "#111 x1: (closed) the completion's upstream runDir differs (not compared, B-2)",
          "#112 x1: (closed) the completion's artifact files differ (gate and codec only)",
          "#113 x1: (closed) the completion's jobs differ (hadoop-engineer's)",
          "#114 x1: (closed) a membership row's schemaVersion differs (the codec's)",
          "#116 x1: (d3) encoder refuses; no invariant fails: an upstream runDir of the " +
            "completion is not abso",
          "#117 x1: (d3) encoder refuses; no invariant fails: the completion's jobs are not of " +
            "hadoop-engineer"
        )
    )
  }

  // ---- negative controls: the binding detects a perturbed expectation ---------------------------

  private def vector(name: String): JObj = vectors.find(v => str(v("name")) == name).get

  private def set(o: JObj, path: List[Any], value: J): JObj =
    path match {
      case (k: String) :: Nil =>
        JObj(o.fields.map { case (n, v) => if (n == k) n -> value else n -> v })
      case (k: String) :: rest =>
        JObj(o.fields.map { case (n, v) =>
          if (n != k) n -> v
          else
            n -> (rest.head match {
              case i: Int =>
                val xs = arr(v)
                val inner = obj(xs(i))
                JArr(xs.updated(i, if (rest.tail.isEmpty) value else set(inner, rest.tail, value)))
              case _ => set(obj(v), rest, value)
            })
        })
      case _ => throw new IllegalArgumentException(path.toString)
    }

  private def bindWith(name: String, e: JObj => JObj, d: JObj => JObj = identity): Result = {
    val v = vector(name)
    bind(v, e(obj(v("expected"))), d(obj(v("expectedDraft"))))
  }

  private def outputs(name: String): JObj = obj(obj(vector(name)("expected"))("outputs"))

  test(
    "NEGATIVE CONTROL INDEPENDENT: the unperturbed controls are fully bound (no transcribed gate " +
      "decides them) and bind cleanly"
  ) {
    Vector("x1", "x2", "x9", "r364-d2-added-member").foreach { n =>
      val r = bindWith(n, identity)
      assert(r.disposition == Bound, n + " " + r.disposition)
      assert(r.independent.isEmpty, n)
    }
  }

  test("NEGATIVE CONTROL INDEPENDENT: one listed rule added (x1 [] -> [X-3]) is detected") {
    assert(
      bindWith("x1", e => set(e, List("refusals"), JArr(Vector(JStr("X-3"))))).independent
        .exists(_.startsWith("refusal listing"))
    )
  }

  test(
    "NEGATIVE CONTROL INDEPENDENT: one listed rule flipped (rc4-provenance-sources-empty " +
      "X-5 -> X-6) is detected"
  ) {
    val n = "rc4-provenance-sources-empty"
    val e0 = obj(vector(n)("expected"))
    val flipped = JArr(listing(e0("refusals")).map(r => JStr(if (r == "X-5") "X-6" else r)))
    assert(listing(e0("refusals")) == Vector("X-5", "X-7"))
    assert(bindWith(n, e => set(e, List("refusals"), flipped)).independent.nonEmpty)
  }

  test("NEGATIVE CONTROL INDEPENDENT: one output byte changed (x1 authorship workId) is detected") {
    val a0 = obj(arr(outputs("x1")("authorship"))(0))
    val w = str(a0("workId"))
    val changed = w.init + (if (w.last == '1') '2' else '1')
    val r = bindWith("x1", e => set(e, List("outputs", "authorship", 0, "workId"), JStr(changed)))
    assert(r.independent.exists(_.startsWith("authorship-v1")), r.independent.toString)
  }

  test("NEGATIVE CONTROL INDEPENDENT: one table cell changed (x1 ALL mentions) is detected") {
    val r = bindWith(
      "x1",
      e => set(e, List("outputs", "table", "rows", "ALL", "mentions"), JStr("3"))
    )
    assert(r.independent.exists(_.startsWith("researcher-count-v1")), r.independent.toString)
  }

  test("NEGATIVE CONTROL INDEPENDENT: a partial-row cell changed (x1 DBLP mentionsMapped)") {
    val r = bindWith(
      "x1",
      e => set(e, List("outputs", "table", "rows", "DBLP", "mentionsMapped"), JStr("9"))
    )
    assert(r.independent.exists(_.startsWith("researcher-count-v1")), r.independent.toString)
  }

  test(
    "NEGATIVE CONTROL INDEPENDENT: a source row's uncovered split written as the scalar N/A " +
      "(the form record 415 refused) is detected"
  ) {
    val r = bindWith(
      "x1",
      e =>
        set(
          e,
          List("outputs", "table", "rows", "OPENALEX", "mentionsUncoveredByReason"),
          JStr("N/A")
        )
    )
    assert(r.independent.exists(_.startsWith("researcher-count-v1")), r.independent.toString)
  }

  test(
    "NEGATIVE CONTROL INDEPENDENT: a breakdown in another order (x1 ALL mentionsConflictByCheck " +
      "reversed) is detected (record 418 L-3)"
  ) {
    val row = obj(obj(outputs("x1")("table"))("rows"))
    val col = arr(obj(row("ALL"))("mentionsConflictByCheck"))
    val r = bindWith(
      "x1",
      e =>
        set(
          e,
          List("outputs", "table", "rows", "ALL", "mentionsConflictByCheck"),
          JArr(col.reverse)
        )
    )
    assert(r.independent.exists(_.startsWith("researcher-count-v1")), r.independent.toString)
  }

  test("NEGATIVE CONTROL INDEPENDENT: the completion value changed (x1 runId) is detected") {
    val r = bindWith(
      "x1",
      e => set(e, List("outputs", "completion", "runId"), JStr("run-" + "0" * 32))
    )
    assert(
      r.independent.exists(_.startsWith("resolution-run-completion-v1")),
      r.independent.toString
    )
  }

  test(
    "NEGATIVE CONTROL INDEPENDENT: the completion's upstreams in another order (x1) are detected"
  ) {
    val ups = arr(obj(outputs("x1")("completion"))("upstreams"))
    val r =
      bindWith("x1", e => set(e, List("outputs", "completion", "upstreams"), JArr(ups.reverse)))
    assert(
      r.independent.exists(_.startsWith("resolution-run-completion-v1")),
      r.independent.toString
    )
  }

  test("NEGATIVE CONTROL INDEPENDENT: a membership row changed (x1 class) is detected") {
    val r = bindWith(
      "x1",
      e => set(e, List("outputs", "membership", 0, "class"), JStr("UNRESOLVED"))
    )
    assert(r.independent.exists(_.startsWith("researcher-membership-v1")), r.independent.toString)
  }

  test("NEGATIVE CONTROL INDEPENDENT: a researcher row changed (x1 displayName) is detected") {
    val r = bindWith(
      "x1",
      e => set(e, List("outputs", "researchers", 0, "displayName"), JStr("Someone Else"))
    )
    assert(r.independent.exists(_.startsWith("researcher-v1")), r.independent.toString)
  }

  test("NEGATIVE CONTROL INDEPENDENT: a review item changed (x2 kind) is detected") {
    val r = bindWith(
      "x2",
      e => set(e, List("outputs", "reviewItems", 0, "kind"), JStr("ORCID_SPLIT_ACROSS_RESEARCHERS"))
    )
    assert(r.independent.exists(_.startsWith("review-queue-item-v1")), r.independent.toString)
  }

  test("NEGATIVE CONTROL INDEPENDENT: binding state, DRAFT listing and a CFG stop changed") {
    assert(bindWith("x1", e => set(e, List("state"), JStr("S3"))).independent.nonEmpty)
    assert(
      bindWith(
        "x1",
        identity,
        d => set(d, List("refusals"), JArr(Vector.empty))
      ).independent.nonEmpty
    )
    assert(
      bindWith(
        "r364-d2-added-member",
        e => set(e, List("operationalStop"), JStr("X"))
      ).independent.nonEmpty
    )
  }

  test(
    "NEGATIVE CONTROL INDEPENDENT: (ao) with X-15 for X-10, and a17-an with X-4 dropped, are " +
      "detected (order 479)"
  ) {
    assert(
      bindWith(
        "a17-ao-two-groups",
        e => set(e, List("refusals"), JArr(Vector(JStr("X-15"))))
      ).independent
        .exists(_.startsWith("X-15 after computation"))
    )
    assert(
      bindWith(
        "a17-an-two-candidates",
        e => set(e, List("refusals"), JArr(Vector(JStr("X-3"))))
      ).independent
        .exists(_.startsWith("refusal listing"))
    )
  }

  test(
    "A17d (order 489; s2.2 GRP, s11 (ao')): the byte-identical repeated family-G line binds " +
      "cleanly and Bound, with X8's outputs, [] once accepted and [X-9] while DRAFT"
  ) {
    val n = "a17-ao-prime-repeated-group-line"
    val r = bindWith(n, identity)
    assert(r.disposition == Bound, r.toString)
    assert(r.independent.isEmpty && r.selfConsistency.isEmpty && r.reference.isEmpty, r.toString)
    assert(r.independentChecks > 0, r.toString)
    val e = obj(vector(n)("expected"))
    assert(listing(e("refusals")).isEmpty && listing(e("failedInvariants")).isEmpty)
    assert(listing(obj(vector(n)("expectedDraft"))("refusals")) == Vector("X-9"))
    assert(outputs(n) == outputs("x8"))
  }

  test(
    "NEGATIVE CONTROL (order 489): (ao') under the groups-counted-as-lines reading ([X-10]) and " +
      "(ao) with a stored failing set (record 486 F-3) are detected"
  ) {
    assert(
      bindWith(
        "a17-ao-prime-repeated-group-line",
        e => set(e, List("refusals"), JArr(Vector(JStr("X-10"))))
      ).independent.nonEmpty
    )
    val clean = bindWith("a17-ao-two-groups", identity)
    assert(clean.independent.isEmpty && clean.reference.isEmpty, clean.toString)
    assert(
      bindWith(
        "a17-ao-two-groups",
        e => JObj(e.fields :+ ("failedInvariants" -> JArr(Vector(JStr("T-9")))))
      ).reference
        .exists(_.contains("record 486 F-3"))
    )
  }

  test("NEGATIVE CONTROL INDEPENDENT: an outcome case's decodes flag flipped is detected") {
    cases.foreach { c =>
      val e = obj(c("expected"))
      val flipped = set(e, List("decodes"), JBool(!bool(e("decodes"))))
      assert(bindOutcome(c, flipped).independent.nonEmpty, str(c("name")))
    }
  }

  test(
    "NEGATIVE CONTROL INDEPENDENT: a failure input's failed invariants emptied, or its added " +
      "record dropped, is detected"
  ) {
    // order 479: #77 is Bound since A17, so every Bound input is covered
    val bound = failureResults.filter(r => !r.viaEncodeRefusal && r.disposition == Bound)
    assert(bound.size == BoundFailureInputs, bound.size)
    bound.foreach { r =>
      val fi = failureInputs(r.index)
      val perturbed = set(fi, List("failedInvariants"), JArr(Vector.empty))
      val got = bindFailure(r.index, perturbed, byName.get(r.base))
      assert(got.independent.exists(_.startsWith("failed invariants")), r.label)
    }
    val dup = failureResults
      .find(r => r.description.startsWith("(o) T-12 (b) duplicate: a second, byte-equal line"))
      .get
    val fi = failureInputs(dup.index)
    val ch = obj(fi("outputChange"))
    val dropped = set(
      fi,
      List("outputChange"),
      set(
        ch,
        List("authorship"),
        JObj(Vector("removed" -> JArr(Vector.empty), "added" -> JArr(Vector.empty)))
      )
    )
    assert(bindFailure(dup.index, dropped, byName.get(dup.base)).independent.nonEmpty)
  }

  // ---- order 574 (human order 556 s2): the accepted bytes, and the pinned DRAFT fixture ---------

  private val DraftNames = Set(
    "refuse-x9-draft",
    "x13-with-other-refusals",
    "x1-failure-a-draft",
    "x1-failure-b-draft",
    "x1-failure-c-draft",
    "x1-scope-with-x6-x9"
  )

  test(
    "ACCEPTANCE (order 574): the vectors pin the accepted SHA-256 and status, and the DRAFT " +
      "fixture is the exact cf75487f bytes"
  ) {
    val pol = obj(doc("policy"))
    assert(policySha == "sha256:" + AcceptedSha256, policySha)
    assert(str(pol("status")) == "ACCEPTED")
    assert(
      str(pol("acceptanceRecord")) ==
        "docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md"
    )
    assert(sha256Hex(draftBytes) == DraftSha256)
    assert(draftSha == "sha256:" + DraftSha256 && draftSha != policySha)
    val lines = new String(draftBytes, StandardCharsets.UTF_8).split("\n", -1)
    assert(lines.length > 749 && lines(6).startsWith(DraftStatusRow))
    assert(!ContractSupport.resourceText(Resource).contains(DraftSha256))
  }

  test(
    "ACCEPTANCE (order 574): the six vectors that set DRAFT present the DRAFT fixture's bytes " +
      "with ACC empty, are refused by X-9 and bind cleanly"
  ) {
    val ds = vectors.filter(setsDraft)
    assert(ds.map(v => str(v("name"))).toSet == DraftNames)
    ds.foreach { v =>
      val n = str(v("name"))
      assert(arr(obj(v("input"))("acc")).isEmpty, n)
      assert(listing(obj(v("expected"))("refusals")).contains("X-9"), n)
      val r = byName(n)
      assert(r.independent.isEmpty && r.selfConsistency.isEmpty, r.toString)
      assert(r.independentChecks > 0, n)
    }
  }

  test(
    "ACCEPTANCE (order 574): core's X-9 compares P with ACC: x1 is not refused with the accepted " +
      "bytes, and is refused by X-9 alone for the DRAFT bytes against the accepted ACC and for " +
      "the accepted bytes against ACC = [DRAFT SHA-256]"
  ) {
    val input = obj(vector("x1")("input"))
    val cfg = ResolutionRunConfig.readBytes(cfgBytes(input)).toOption.get
    val gate = new GateLog
    val p = pass(input, cfg, arr(input("acc")).map(str).toSet, gate, policySha)
    assert(gate.reasons.isEmpty, gate.reasons.toString)
    assert(p.acceptedPolicySha256 == Set(policySha))
    assert(ResolutionRules.evaluate(p).listing.isEmpty)
    assert(ResolutionRules.evaluate(p.copy(policySha256 = draftSha)).listing == Vector("X-9"))
    assert(
      ResolutionRules.evaluate(p.copy(acceptedPolicySha256 = Set(draftSha))).listing ==
        Vector("X-9")
    )
  }

  test(
    "NEGATIVE CONTROL INDEPENDENT (order 574): an emptied DRAFT listing fails the DRAFT and the " +
      "unaccepted-hash checks, and a DRAFT vector expected unrefused is detected"
  ) {
    val r = bindWith("x1", identity, d => set(d, List("refusals"), JArr(Vector.empty)))
    assert(r.independent.exists(_.startsWith("DRAFT: state and listing")), r.independent.toString)
    assert(r.independent.exists(_.startsWith("unaccepted hash")), r.independent.toString)
    val n = "refuse-x9-draft"
    assert(
      bindWith(n, e => set(e, List("refusals"), JArr(Vector.empty))).independent
        .exists(_.startsWith("refusal listing"))
    )
  }
}
