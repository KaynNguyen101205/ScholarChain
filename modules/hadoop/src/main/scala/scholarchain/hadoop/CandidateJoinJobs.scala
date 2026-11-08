package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import scala.collection.mutable

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.Path
import org.apache.hadoop.io.{LongWritable, Text}

import scholarchain.blocking.BlockingFamily
import scholarchain.domain.{
  CandidateBlockId,
  CandidateBlockLink,
  CandidateDigest,
  CandidateOverflow,
  CandidateSide,
  CandidateSides,
  Enc,
  IdHash,
  MatchCandidate,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  UnsignedUtf8,
  WireJson,
  WireValue
}

// J06a CandidateJoinJob and J06b CandidateCapJob (12 §5.2 items 4 and 5, 14 A-1, A-6, A-12, A-18,
// 19 P1 and P2, 16 finding 3, 21 finding 3). Contracts are in the 4E section of
// modules/hadoop/JOBS.md.
//
// P2: a mention above blockingMaxCandidatesPerMention gets one candidate-overflow-v1 record, and
// every candidate with that mention on either side, and that candidate's links, is WITHHELD from
// the published `candidates` and `links`. Withheld candidates remain only in the internal staged
// outputs. They are NOT negative match decisions. The cap reduces published coverage; it is not
// top-k and not a resource bound. P2 does not touch J08 or any DBLP job.

/** J06a's and J06b's named outputs. `candidates`, `links` and `overflow` are consumer outputs; the
  * staged outputs, `fanout` and `stats` are internal.
  */
object CandidateJoinOutputs {
  val CandidatesStaged: NamedOutput = NamedOutput("candidates-staged")
  val LinksStaged: NamedOutput = NamedOutput("links-staged")
  val Fanout: NamedOutput = NamedOutput("fanout")
  val Stats: NamedOutput = NamedOutput("stats")
  val Candidates: NamedOutput = NamedOutput("candidates")
  val Links: NamedOutput = NamedOutput("links")
  val Overflow: NamedOutput = NamedOutput("overflow")

  val Join: Vector[NamedOutput] = Vector(CandidatesStaged, LinksStaged, Fanout, Stats)
  val Cap: Vector[NamedOutput] = Vector(Candidates, Links, Overflow, Stats)
}

/** The hadoop-local `candidate-staged-link-v1`: one `candidate-block-link-v1` with the candidate's
  * `leftId`, so J06b can route it under the left subject (14 A-1). Internal.
  */
object StagedLinkCodec {
  val SchemaVersion = "candidate-staged-link-v1"

  private val Fields = Set("schemaVersion", "leftId", "link")

  def render(leftId: String, link: CandidateBlockLink): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "leftId" -> Enc.str(leftId),
        "link" -> CandidateBlockLink.toWire(link)
      )
    )

  def parse(text: String): Option[(String, CandidateBlockLink)] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      left <- StrictJson.string(fields("leftId"))
      link <- CandidateBlockLink.decode(fields("link")).toOption
    } yield (left, link)
}

/** The hadoop-local `candidate-fanout-v1`: a subject's distinct cross-source partners from EXPANDED
  * blocks, after deduplication across blocks and before any withholding (P2, 16 finding 3).
  */
final case class Fanout(subjectId: String, kind: SourceSubjectKind, partners: Long)

object FanoutCodec {
  val SchemaVersion = "candidate-fanout-v1"

  private val Fields = Set("schemaVersion", "subjectId", "subjectKind", "partners")

  def render(f: Fanout): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "subjectId" -> Enc.str(f.subjectId),
        "subjectKind" -> Enc.str(f.kind.wire),
        "partners" -> Enc.long(f.partners)
      )
    )

  def parse(text: String): Option[Fanout] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      id <- StrictJson.string(fields("subjectId"))
      kind <- StrictJson
        .string(fields("subjectKind"))
        .flatMap(SourceSubjectKind.fromWire(_))
      partners <- StrictJson.count(fields("partners"))
    } yield Fanout(id, kind, partners)
}

/** The hadoop-local `candidate-overflow-subject-v1`: one line of J06b's side input, a mention above
  * the cap with its fanout. The driver writes it, sorted by subject ID, and lists its hash.
  */
object OverflowSubjectCodec {
  val SchemaVersion = "candidate-overflow-subject-v1"

  private val Fields = Set("schemaVersion", "subjectId", "partners")

  def render(subjectId: String, partners: Long): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "subjectId" -> Enc.str(subjectId),
        "partners" -> Enc.long(partners)
      )
    )

  def parse(text: String): Option[(String, Long)] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      id <- StrictJson.string(fields("subjectId"))
      partners <- StrictJson.count(fields("partners"))
    } yield (id, partners)
}

/** The derived fragment bound of 12 §5.2 item 4: max(1, context cap) for R1, plus
  * `maxKeysPerSubject` for each of RX, RW and WX, plus 1 for each of W1, W2 and W3. Under
  * `blocking-key-v2` (BK2 section 7) also `maxKeysPerSubject` for RA (one key per institution) and
  * 1 for WV (one key per level, and only one level of a family can be EXPANDED for a subject).
  */
object FragmentBound {
  def of(maxKeysPerSubject: Int, maxContextKeysPerMention: Int): Long =
    Math.max(1L, maxContextKeysPerMention.toLong) + 3L * maxKeysPerSubject.toLong + 3L

  /** The bound of a label: [[of]] under `blocking-key-v1`, unchanged. */
  def of(label: CandidateLabel, maxKeysPerSubject: Int, maxContextKeysPerMention: Int): Long =
    if (label.isV2) of(maxKeysPerSubject, maxContextKeysPerMention) + maxKeysPerSubject.toLong + 1L
    else of(maxKeysPerSubject, maxContextKeysPerMention)
}

/** J06a mapper. Input: `block-input` lines of the three levels. For each block it streams the D×O
  * pairs (D the DBLP members, O the OpenAlex members) with no list of pairs, counts the exclusions
  * explicitly (self-pair, same work, same record) and the within-source pairs arithmetically (never
  * emitted, P1), and emits each kept pair twice, directed: `(P␀a␀b, fragment)` and
  * `(P␀b␀a, fragment)`. A fragment holds the block ID, family, level and both sides. More than
  * `maxPairsPerTask` pairs in one task is BOUND_EXCEEDED MAX_PAIRS_PER_TASK.
  */
class PairMapper extends CandidateMapper {
  private var maxPairsPerTask = 0L
  private var pairs = 0L
  private var label: CandidateLabel = null

  override protected def setup(context: Ctx): Unit = {
    maxPairsPerTask =
      CandidateJobKeys.long(context.getConfiguration, CandidateJobKeys.MaxPairsPerTask)
    label = runLabel(context)
  }

  private final class Rendered(val side: CandidateSide, val json: String)

  private def sides(
      items: Vector[WireValue],
      expected: SourceType,
      context: Ctx
  ): Vector[Rendered] =
    items.map { v =>
      val side = runSide(context, label, "a block-input side")(CandidateSides.decode(v))
      if (side.source.sourceType != expected)
        throw integrity(
          context,
          CandidateIntegrityReason.SchemaFailure,
          "a block-input side of " + side.source.sourceType.wire + " is listed as " + expected.wire
        )
      new Rendered(side, WireJson.render(v))
    }

  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val input = BlockInputCodec
      .parse(line.toString)
      .filter(i => label.has(i.family))
      .getOrElse(
        throw integrity(context, CandidateIntegrityReason.SchemaFailure, "a block-input line")
      )
    count(context, CandidateCounters.Input)
    count(context, CandidateCounters.Accepted)
    val d = sides(input.dblp, SourceType.Dblp, context)
    val o = sides(input.openAlex, SourceType.OpenAlex, context)
    count(
      context,
      CandidateCounters.WithinSourcePairsNotEmitted,
      BlockKeyReducer.choose2(d.size.toLong) + BlockKeyReducer.choose2(o.size.toLong)
    )
    val head = "{\"blockId\":" + WireJson.render(Enc.str(input.blockId)) + ",\"family\":" +
      WireJson.render(Enc.str(input.family.wire)) + ",\"level\":" + input.level + ",\"first\":"
    d.foreach { a =>
      o.foreach { b =>
        if (a.side.subjectId == b.side.subjectId) count(context, CandidateCounters.ExcludedSelfPair)
        else if (a.side.source == b.side.source)
          count(
            context,
            if (a.side.subjectKind == SourceSubjectKind.Mention) CandidateCounters.ExcludedSameWork
            else CandidateCounters.ExcludedSameRecord
          )
        else {
          pairs += 1L
          if (pairs > maxPairsPerTask)
            throw CandidateTask.bound(
              context.getConfiguration,
              context.getTaskAttemptID.toString,
              CandidateBoundKind.PairsPerTask,
              "one J06a task emits more than maxPairsPerTask " + maxPairsPerTask + " pairs"
            )
          emit(
            context,
            CandidateKeys.Pair,
            head + a.json + ",\"second\":" + b.json + "}",
            a.side.subjectId,
            b.side.subjectId
          )
          emit(
            context,
            CandidateKeys.Pair,
            head + b.json + ",\"second\":" + a.json + "}",
            b.side.subjectId,
            a.side.subjectId
          )
          count(context, CandidateCounters.PairFragments, 2L)
        }
      }
    }
  }
}

/** J06a reducer. Input: `(P␀a␀b, fragments)`, partitioned on `a`, so every partner of `a` reaches
  * one reducer in byte order. Per pair it keeps the first fragment's sides and compares every later
  * fragment with them (MEMBER_SUMMARY_MISMATCH), holds only the block IDs, at most the derived
  * fragment bound (INTEGRITY above it), and computes the candidate once, through
  * `MatchCandidate.fromSides`, only where a < b under UnsignedUtf8. A candidate above
  * `maxInlineBlockIds` blocks takes the pointer form, and its links go to `links-staged`. A
  * candidate line above `maxCandidateLineBytes` is BOUND_EXCEEDED CANDIDATE_LINE_TOO_LARGE, and a
  * staged link line above `maxLinkLineBytes` is BOUND_EXCEEDED LINK_LINE_TOO_LARGE: never a
  * shortened line. Each subject's distinct partners go to `fanout`.
  */
class PairReducer extends CandidateReducer {
  protected def catalog: Vector[CounterName] = CandidateCounters.JoinCatalog

  private var maxInlineBlockIds = 0
  private var maxCandidateLineBytes = 0L
  private var maxLinkLineBytes = 0L
  private var fragmentBound = 0L

  private var subject: String = null
  private var kind: SourceSubjectKind = null
  private var partners = 0L

  override protected def setup(context: Ctx): Unit = {
    super.setup(context)
    val conf = context.getConfiguration
    maxInlineBlockIds = CandidateJobKeys.int(conf, CandidateJobKeys.MaxInlineBlockIds)
    maxCandidateLineBytes = CandidateJobKeys.long(conf, CandidateJobKeys.MaxCandidateLineBytes)
    maxLinkLineBytes = CandidateJobKeys.long(conf, CandidateJobKeys.MaxLinkLineBytes)
    fragmentBound = FragmentBound.of(
      label,
      CandidateJobKeys.int(conf, CandidateJobKeys.MaxKeysPerSubject),
      CandidateJobKeys.int(conf, CandidateJobKeys.MaxContextKeysPerMention)
    )
  }

  private def flush(context: Ctx): Unit =
    if (subject != null) {
      CandidateJoinOutputs.Fanout.write(
        outputs,
        FanoutCodec.render(Fanout(subject, kind, partners))
      )
      count(context, CandidateCounters.FanoutSubjects)
      subject = null
      partners = 0L
    }

  private final class Fragment(
      val blockId: String,
      val family: BlockingFamily,
      val level: Int,
      val first: WireValue,
      val second: WireValue
  )

  private val FragmentFields = Set("blockId", "family", "level", "first", "second")

  private def fragment(text: String, context: Ctx): Fragment =
    (for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, FragmentFields)
      blockId <- StrictJson.string(fields("blockId"))
      family <- StrictJson
        .string(fields("family"))
        .flatMap(BlockingFamily.AllLabels.fromWire(_))
        .filter(label.has)
      level <- StrictJson.count(fields("level"))
    } yield new Fragment(blockId, family, level.toInt, fields("first"), fields("second")))
      .getOrElse(throw integrity(context, CandidateIntegrityReason.SchemaFailure, "a fragment"))

  private def side(value: WireValue, context: Ctx): CandidateSide = {
    val s = CandidateSides.decode(value) match {
      case Right(s)     => s
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamDecodeFailed,
          "a fragment side did not decode: " + CandidateTask.first(errors)
        )
    }
    CandidateTask.labelProblem(s, label).foreach { p =>
      throw integrity(
        context,
        CandidateIntegrityReason.UnsupportedUpstreamPolicy,
        "a fragment side " + p
      )
    }
    s
  }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Ctx
  ): Unit = {
    val f = CandidateKeys.fields(key.toString)
    val (a, b) = (f(0), f(1))
    if (a != subject) {
      flush(context)
      subject = a
    }
    partners += 1L
    val blocks = mutable.LinkedHashMap.empty[String, (BlockingFamily, Int)]
    var first: Fragment = null
    var n = 0L
    val iterator = values.iterator()
    while (iterator.hasNext) {
      val frag = fragment(iterator.next().toString, context)
      n += 1L
      if (n > fragmentBound)
        throw integrity(
          context,
          CandidateIntegrityReason.FragmentBoundExceeded,
          "pair " + a + " " + b + " has more than " + fragmentBound + " fragments"
        )
      if (blocks.contains(frag.blockId))
        throw integrity(
          context,
          CandidateIntegrityReason.FragmentBoundExceeded,
          "pair " + a + " " + b + " cites block " + frag.blockId + " twice"
        )
      blocks.put(frag.blockId, (frag.family, frag.level))
      if (first == null) first = frag
      else if (frag.first != first.first || frag.second != first.second)
        throw integrity(
          context,
          CandidateIntegrityReason.MemberSummaryMismatch,
          "pair " + a + " " + b + " has fragments with different sides"
        )
    }
    val left = side(first.first, context)
    val right = side(first.second, context)
    if (left.subjectId != a || right.subjectId != b)
      throw integrity(
        context,
        CandidateIntegrityReason.MemberSummaryMismatch,
        "a fragment's sides are not those of its key"
      )
    kind = left.subjectKind
    if (UnsignedUtf8.compare(a, b) < 0) stage(left, right, blocks, n, context)
  }

  private def stage(
      a: CandidateSide,
      b: CandidateSide,
      blocks: mutable.LinkedHashMap[String, (BlockingFamily, Int)],
      fragments: Long,
      context: Ctx
  ): Unit = {
    val ids = blocks.keys.toVector.map(v =>
      CandidateBlockId.parse(v) match {
        case Right(id) => id
        case Left(_)   =>
          throw integrity(context, CandidateIntegrityReason.SchemaFailure, "block ID " + v)
      }
    )
    val candidate = schema(context, "a candidate")(
      MatchCandidate.fromSides(a, b, ids, maxInlineBlockIds, CandidateJobNames.Join, runId)
    )
    val line = MatchCandidate.write(candidate)
    val size = CandidateTask.bytes(line)
    if (size > maxCandidateLineBytes)
      throw bound(
        context,
        CandidateBoundKind.CandidateLineTooLarge,
        "candidate " + candidate.candidateId.value + " renders " + size +
          " bytes, above maxCandidateLineBytes " + maxCandidateLineBytes
      )
    CandidateJoinOutputs.CandidatesStaged.write(outputs, line)
    count(context, CandidateCounters.EmittedPair)
    count(context, CandidateCounters.Duplicate, fragments - 1L)
    count(
      context,
      if (candidate.subjectKind == SourceSubjectKind.Mention) CandidateCounters.CandidatesMention
      else CandidateCounters.CandidatesWork
    )
    var longestLink = 0L
    if (candidate.isPointerForm) {
      count(context, CandidateCounters.PointerFormCandidates)
      UnsignedUtf8.sorted(blocks.keys.toVector).foreach { id =>
        val (family, level) = blocks(id)
        val link = schema(context, "a block link")(
          CandidateBlockLink.of(
            candidate,
            CandidateBlockId.parse(id).toOption.get,
            family,
            level,
            CandidateJobNames.Join,
            runId
          )
        )
        val staged = StagedLinkCodec.render(candidate.leftId, link)
        val linkSize = CandidateTask.bytes(staged)
        if (linkSize > maxLinkLineBytes)
          throw bound(
            context,
            CandidateBoundKind.LinkLineTooLarge,
            "a staged link of " + candidate.candidateId.value + " renders " + linkSize +
              " bytes, above maxLinkLineBytes " + maxLinkLineBytes
          )
        longestLink = Math.max(longestLink, linkSize)
        CandidateJoinOutputs.LinksStaged.write(outputs, staged)
        count(context, CandidateCounters.StagedLinks)
      }
    }
    CandidateJoinOutputs.Stats.write(
      outputs,
      JobFailure.line(
        "kind" -> Enc.str("candidate"),
        "candidateId" -> Enc.str(candidate.candidateId.value),
        "subjectKind" -> Enc.str(candidate.subjectKind.wire),
        "blockCount" -> Enc.long(candidate.blockCount),
        "pointerForm" -> Enc.bool(candidate.isPointerForm),
        "lineBytes" -> Enc.long(size),
        "maxStagedLinkLineBytes" -> Enc.long(longestLink)
      )
    )
  }

  protected def finishOpen(context: Ctx): Unit = flush(context)
}

// ---- J06b -----------------------------------------------------------------------------------------

/** J06b mapper for J06a `candidates-staged`: the full staged line under its left subject,
  * `(S␀left␀1␀candidateId␀0, line)`, and a marker under its right subject,
  * `(S␀right␀2␀candidateId, leftId)`.
  */
class CapCandidateMapper extends CandidateMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val c = MatchCandidate.read(text) match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.SchemaFailure,
          "a staged candidate did not decode: " + CandidateTask.first(errors)
        )
    }
    emit(context, CandidateKeys.Subject, text, c.leftId, "1", c.candidateId.value, "0")
    emit(context, CandidateKeys.Subject, c.leftId, c.rightId, "2", c.candidateId.value)
    count(context, CandidateCounters.Input)
  }
}

/** J06b mapper for J06a `links-staged`: `(S␀left␀1␀candidateId␀1␀blockId, line)`, so a candidate's
  * links arrive right after it (14 A-1).
  */
class CapLinkMapper extends CandidateMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val (left, link) = StagedLinkCodec
      .parse(text)
      .getOrElse(throw integrity(context, CandidateIntegrityReason.SchemaFailure, "a staged link"))
    emit(
      context,
      CandidateKeys.Subject,
      text,
      left,
      "1",
      link.candidateId.value,
      "1",
      link.blockId.value
    )
    count(context, CandidateCounters.Input)
  }
}

/** J06b mapper for J05s `subjects`: one marker per side, `(S␀subjectId␀0, {kind, source})`. */
class CapSubjectMapper extends CandidateMapper {
  private var label: CandidateLabel = null

  override protected def setup(context: Ctx): Unit = label = runLabel(context)

  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val side =
      runSide(context, label, "a J05s side in J06b")(CandidateSides.read(line.toString))
    emit(
      context,
      CandidateKeys.Subject,
      WireJson.render(
        Enc.obj(
          "subjectKind" -> Enc.str(side.subjectKind.wire),
          "source" -> SourceRef.toWire(side.source)
        )
      ),
      side.subjectId,
      "0"
    )
    count(context, CandidateCounters.Input)
  }
}

/** J06b reducer, per subject: the J05s marker first, then the staged candidates whose left side it
  * is, each followed by its staged links, then the markers of candidates whose right side it is.
  * The overflow set is the driver's hash-checked side input, held as a map of at most
  * `maxOverflowSubjects` mentions. For an overflowing mention it writes one `candidate-overflow-v1`
  * record. A candidate is kept only when neither side overflows, and it is written from the left
  * scope; its links are published exactly when it is kept (WITHHELD_LINK otherwise). Each withheld
  * candidate is counted once, as WITHHELD_PAIR, from its left scope. Every subject counts once:
  * SUBJECTS_WITH_CANDIDATE, or RECORDS_WITHOUT_CANDIDATE by reason and kind. Memory is O(1) per
  * subject beyond the overflow map.
  */
class CapReducer extends CandidateReducer {
  protected def catalog: Vector[CounterName] = CandidateCounters.CapCatalog

  private var cap = 0
  private var maxInlineBlockIds = 0
  private val overflow = mutable.HashMap.empty[String, Long]

  private var subject: String = null
  private var marked = false
  private var kind: SourceSubjectKind = null
  private var involved = 0L
  private var keptAny = false
  private var withheldAny = false

  private var candidate: MatchCandidate = null
  private var candidateKept = false
  private var links = 0L
  private var linkDigest: CandidateDigest.Builder = null

  override protected def setup(context: Ctx): Unit = {
    super.setup(context)
    val conf = context.getConfiguration
    cap = CandidateJobKeys.int(conf, CandidateJobKeys.MaxCandidatesPerMention)
    maxInlineBlockIds = CandidateJobKeys.int(conf, CandidateJobKeys.MaxInlineBlockIds)
    loadOverflow(conf, context)
  }

  private def loadOverflow(conf: Configuration, context: Ctx): Unit =
    CandidateJobKeys.sideInputs(conf).foreach { case (path, sha) =>
      val p = new Path(path)
      val fs = PublicationIo.raw(p.getFileSystem(conf))
      val bytes = {
        val in = fs.open(p)
        try in.readAllBytes()
        finally in.close()
      }
      if ("sha256:" + IdHash.hex(IdHash.sha256(bytes)) != sha)
        throw integrity(
          context,
          CandidateIntegrityReason.SideInputChanged,
          "the overflow set differs from its listed hash"
        )
      new String(bytes, StandardCharsets.UTF_8).split("\n").filter(_.nonEmpty).foreach { line =>
        OverflowSubjectCodec.parse(line) match {
          case Some((id, partners)) if partners > cap => overflow.put(id, partners)
          case _                                      =>
            throw integrity(
              context,
              CandidateIntegrityReason.SideInputChanged,
              "an overflow-set line is not a mention above the cap"
            )
        }
      }
    }

  private def finishCandidate(context: Ctx): Unit =
    if (candidate != null) {
      val c = candidate
      candidate = null
      val ok =
        if (c.isPointerForm) links == c.blockCount && linkDigest.result == c.blockDigest
        else links == 0L
      if (!ok)
        throw integrity(
          context,
          CandidateIntegrityReason.LinkMismatch,
          "candidate " + c.candidateId.value + " has " + links + " staged links for blockCount " +
            c.blockCount + (if (c.isPointerForm) " or a different block digest" else "")
        )
    }

  private def finishSubject(context: Ctx): Unit =
    if (subject != null) {
      finishCandidate(context)
      overflow.get(subject).foreach { partners =>
        if (partners != involved)
          throw integrity(
            context,
            CandidateIntegrityReason.FanoutMismatch,
            subject + " has fanout " + partners + " and " + involved + " staged candidates"
          )
      }
      if (keptAny) count(context, CandidateCounters.SubjectsWithCandidate)
      else {
        val reason =
          if (involved == 0L) "NO_CROSS_SOURCE_PARTNER"
          else if (overflow.contains(subject)) "OVER_CAP"
          else "ALL_PARTNERS_WITHHELD"
        count(context, CandidateCounters.withoutCandidate(reason, kind))
      }
      if (withheldAny && !overflow.contains(subject))
        count(context, CandidateCounters.PartnersWithWithheld)
      subject = null
      marked = false
      kind = null
      involved = 0L
      keptAny = false
      withheldAny = false
    }

  private def orphan(context: Ctx, what: String): RuntimeException =
    integrity(
      context,
      CandidateIntegrityReason.OrphanCandidate,
      what + " names subject " + subject + ", which has no J05s side"
    )

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Ctx
  ): Unit = {
    val f = CandidateKeys.fields(key.toString)
    if (f(0) != subject) {
      finishSubject(context)
      subject = f(0)
    }
    f(1) match {
      case "0" => marker(context, values)
      case "1" =>
        if (!marked) throw orphan(context, "a staged candidate or link")
        if (f(3) == "0") stagedCandidate(f(2), context, values)
        else stagedLink(f(2), f(4), context, values)
      case _ =>
        if (!marked) throw orphan(context, "a right-side marker")
        finishCandidate(context)
        val left = only(context, values, CandidateIntegrityReason.CandidateIdCollision, "a marker")
        involved += 1L
        if (overflow.contains(left) || overflow.contains(subject)) withheldAny = true
        else keptAny = true
    }
  }

  private val MarkerFields = Set("subjectKind", "source")

  private def marker(context: Ctx, values: java.lang.Iterable[Text]): Unit = {
    val text = only(context, values, CandidateIntegrityReason.SubjectIdCollision, "a subject")
    val (k, source) = (for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, MarkerFields)
      k <- StrictJson.string(fields("subjectKind")).flatMap(SourceSubjectKind.fromWire(_))
      s <- SourceRef.decode(fields("source")).toOption
    } yield (k, s)).getOrElse(
      throw integrity(context, CandidateIntegrityReason.SchemaFailure, "a subject marker")
    )
    marked = true
    kind = k
    count(context, CandidateCounters.CapSubjectsIn)
    overflow.get(subject).foreach { partners =>
      if (k != SourceSubjectKind.Mention)
        throw integrity(
          context,
          CandidateIntegrityReason.SchemaFailure,
          "the overflow set names a " + k.wire + "; works have no cap"
        )
      val record = schema(context, "an overflow record")(
        CandidateOverflow.of(
          subject,
          source,
          partners,
          cap,
          label.blocking,
          label.features,
          CandidateJobNames.Cap,
          runId
        )
      )
      CandidateJoinOutputs.Overflow.write(outputs, CandidateOverflow.write(record))
      count(context, CandidateCounters.CandidateOverflow)
    }
  }

  private def stagedCandidate(
      id: String,
      context: Ctx,
      values: java.lang.Iterable[Text]
  ): Unit = {
    finishCandidate(context)
    val iterator = values.iterator()
    val text = iterator.next().toString
    if (iterator.hasNext)
      throw integrity(
        context,
        CandidateIntegrityReason.CandidateIdCollision,
        "candidate " + id + " is staged more than once"
      )
    val c = MatchCandidate.read(text) match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.SchemaFailure,
          "a staged candidate did not decode in J06b: " + CandidateTask.first(errors)
        )
    }
    if (c.leftId != subject || c.candidateId.value != id)
      throw integrity(
        context,
        CandidateIntegrityReason.CandidateIdCollision,
        "candidate " + id + " is not the candidate its key names"
      )
    val form = MatchCandidate.formProblems(c, maxInlineBlockIds)
    if (form.nonEmpty)
      throw integrity(
        context,
        CandidateIntegrityReason.CandidateFormMismatch,
        "candidate " + id + ": " + CandidateTask.first(form)
      )
    involved += 1L
    candidate = c
    links = 0L
    linkDigest = CandidateDigest.candidateBlocksBuilder()
    candidateKept = !overflow.contains(c.leftId) && !overflow.contains(c.rightId)
    if (candidateKept) {
      CandidateJoinOutputs.Candidates.write(outputs, text)
      count(context, CandidateCounters.Kept)
      count(context, CandidateCounters.EmittedPair)
      keptAny = true
    } else {
      count(context, CandidateCounters.WithheldPair)
      withheldAny = true
    }
  }

  private def stagedLink(
      id: String,
      blockId: String,
      context: Ctx,
      values: java.lang.Iterable[Text]
  ): Unit = {
    if (candidate == null || candidate.candidateId.value != id || !candidate.isPointerForm)
      throw integrity(
        context,
        CandidateIntegrityReason.LinkMismatch,
        "a link of " + id + " has no pointer-form candidate before it"
      )
    val text = only(context, values, CandidateIntegrityReason.LinkMismatch, "a link")
    val (_, link) = StagedLinkCodec
      .parse(text)
      .getOrElse(throw integrity(context, CandidateIntegrityReason.SchemaFailure, "a staged link"))
    if (link.candidateId.value != id || link.blockId.value != blockId)
      throw integrity(context, CandidateIntegrityReason.LinkMismatch, "a link is not its key's")
    schema(context, "a link digest")(linkDigest.add(blockId))
    links += 1L
    if (candidateKept) {
      CandidateJoinOutputs.Links.write(outputs, CandidateBlockLink.write(link))
      count(context, CandidateCounters.PublishedLinks)
    } else count(context, CandidateCounters.WithheldLink)
  }

  protected def finishOpen(context: Ctx): Unit = finishSubject(context)
}
