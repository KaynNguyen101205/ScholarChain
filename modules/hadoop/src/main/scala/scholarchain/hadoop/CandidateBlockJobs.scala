package scholarchain.hadoop

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

import scala.collection.mutable

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.Path
import org.apache.hadoop.io.{LongWritable, Text}

import scholarchain.blocking.{BlockingFamily, BlockingKeyBounds, BlockingPolicy, KeyResult}
import scholarchain.domain.{
  BlockDisposition,
  CandidateBlock,
  CandidateBlockId,
  CandidateBlockMember,
  CandidateCoverage,
  CandidateDigest,
  CandidateSide,
  CandidateSides,
  CandidateSourceCount,
  Enc,
  ExactGroupId,
  IdHash,
  NoBlockOutcome,
  Provenance,
  SourceRef,
  SourceType,
  StableIds,
  WireJson,
  WireValue
}

// J05-L0, J05-L1 and J05-L2 BlockKeyJob (12 §5.2 item 3, 14 A-5, 16 finding 4, 21 finding 4). One
// job per ladder level; all three always run. The contract is in the 4E section of
// modules/hadoop/JOBS.md. Every key and outcome comes from core `BlockingPolicy`; nothing here
// changes key or feature semantics.

/** J05-Li's named outputs. `blocks` and `coverage` are consumer outputs; `block-input`,
  * `oversize-keys` and `stats` are internal (listed in the job completion, never exposed by a
  * consumer gate).
  */
object CandidateBlockOutputs {
  val Blocks: NamedOutput = NamedOutput("blocks")
  val Coverage: NamedOutput = NamedOutput("coverage")
  val BlockInput: NamedOutput = NamedOutput("block-input")
  val OversizeKeys: NamedOutput = NamedOutput("oversize-keys")
  val Stats: NamedOutput = NamedOutput("stats")

  val All: Vector[NamedOutput] = Vector(Blocks, Coverage, BlockInput, OversizeKeys, Stats)
}

/** The hadoop-local `candidate-oversize-key-v1`: one oversize key of one level, with its full key
  * text kept for audit. The next level's mappers hold only its SHA-256 (11 A1).
  */
final case class OversizeKey(
    family: BlockingFamily,
    level: Int,
    keyText: String,
    blockId: CandidateBlockId,
    memberCount: Long
)

object OversizeKeyCodec {
  val SchemaVersion = "candidate-oversize-key-v1"

  private val Fields = Set("schemaVersion", "family", "level", "keyText", "blockId", "memberCount")

  def render(k: OversizeKey): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "family" -> Enc.str(k.family.wire),
        "level" -> Enc.int(k.level),
        "keyText" -> Enc.str(k.keyText),
        "blockId" -> Enc.str(k.blockId.value),
        "memberCount" -> Enc.long(k.memberCount)
      )
    )

  def parse(text: String): Option[OversizeKey] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      // Wire-name resolution against every label's families (BK2 section 8, "Decoding is not
      // iteration"); the reader then checks the family against the run's label.
      family <- StrictJson.string(fields("family")).flatMap(BlockingFamily.AllLabels.fromWire(_))
      level <- StrictJson.count(fields("level")) if level <= CandidateJobNames.MaxLevel
      keyText <- StrictJson.string(fields("keyText"))
      blockId <- StrictJson.string(fields("blockId")).flatMap(CandidateBlockId.parse(_).toOption)
      members <- StrictJson.count(fields("memberCount"))
    } yield OversizeKey(family, level.toInt, keyText, blockId, members)

  /** The SHA-256 a level mapper holds for one key: of `family␀level␀keyText`. */
  def hash(family: BlockingFamily, level: Int, keyText: String): ByteBuffer =
    ByteBuffer.wrap(
      IdHash.sha256(
        (family.wire + CandidateKeys.Separator + level + CandidateKeys.Separator + keyText)
          .getBytes(StandardCharsets.UTF_8)
      )
    )
}

/** The hadoop-local `candidate-block-input-v1`: one EXPANDED block with at least one DBLP and one
  * OpenAlex member, and the sides of its members by source, each list ascending by subject ID.
  * Internal: J06a reads it, nothing else does.
  */
object BlockInputCodec {
  val SchemaVersion = "candidate-block-input-v1"

  private val Fields =
    Set("schemaVersion", "blockId", "family", "level", "subjectKind", "dblp", "openAlex")

  final case class BlockInput(
      blockId: String,
      family: BlockingFamily,
      level: Int,
      dblp: Vector[WireValue],
      openAlex: Vector[WireValue]
  )

  def render(
      block: CandidateBlock,
      dblp: Vector[WireValue],
      openAlex: Vector[WireValue]
  ): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "blockId" -> Enc.str(block.blockId.value),
        "family" -> Enc.str(block.family.wire),
        "level" -> Enc.int(block.level),
        "subjectKind" -> Enc.str(block.subjectKind.wire),
        "dblp" -> WireValue.WArray(dblp),
        "openAlex" -> WireValue.WArray(openAlex)
      )
    )

  def parse(text: String): Option[BlockInput] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      blockId <- StrictJson.string(fields("blockId"))
      family <- StrictJson.string(fields("family")).flatMap(BlockingFamily.AllLabels.fromWire(_))
      level <- StrictJson.count(fields("level")) if level <= CandidateJobNames.MaxLevel
      _ <- StrictJson.string(fields("subjectKind"))
      dblp <- fields("dblp") match {
        case WireValue.WArray(items) => Some(items)
        case _                       => None
      }
      openAlex <- fields("openAlex") match {
        case WireValue.WArray(items) => Some(items)
        case _                       => None
      }
    } yield BlockInput(blockId, family, level.toInt, dblp, openAlex)
}

/** J05-Li mapper. Input: every J05s `subjects` line. At level 0 each side reaches every family of
  * its kind. At level i ≥ 1 a (side, family) reaches the level only when the side's level-(i−1) key
  * of that family is in the side input, the previous level's `oversize-keys` held as SHA-256 key
  * hashes and checked against the hashes listed by the driver (SIDE_INPUT_CHANGED otherwise).
  * `BlockingPolicy.evaluate` is called only at a level the (side, family) reaches (BK §12, 16
  * finding 4). Output:
  *   - membership: `(B␀family␀level␀keyText␀subjectId, side line)`, one per key;
  *   - a no-block outcome: `(N␀subjectId␀family␀level, candidate-coverage-v1 line)`.
  */
class BlockKeyMapper extends CandidateMapper {
  private var level = 0
  private var bounds: BlockingKeyBounds = null
  private val oversize = mutable.HashSet.empty[ByteBuffer]
  private var producer: String = null
  private var runId: scholarchain.domain.RunId = null
  private var label: CandidateLabel = null

  override protected def setup(context: Ctx): Unit = {
    val conf = context.getConfiguration
    label = runLabel(context)
    level = CandidateJobKeys.int(conf, CandidateJobKeys.Level)
    producer = CandidateJobNames.level(level)
    runId = JobKeys.runId(conf)
    bounds = BlockingKeyBounds.create(
      CandidateJobKeys.int(conf, CandidateJobKeys.MaxKeysPerSubject),
      CandidateJobKeys.int(conf, CandidateJobKeys.MaxKeyBytes),
      CandidateJobKeys.int(conf, CandidateJobKeys.MaxContextKeysPerMention)
    ) match {
      case Right(b)     => b
      case Left(errors) => throw new IllegalStateException(errors.mkString("; "))
    }
    if (level >= 1) loadSideInput(conf, context)
  }

  private def loadSideInput(conf: Configuration, context: Ctx): Unit =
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
          "a level " + (level - 1) + " oversize-keys file differs from its listed hash"
        )
      new String(bytes, StandardCharsets.UTF_8).split("\n").filter(_.nonEmpty).foreach { line =>
        OversizeKeyCodec.parse(line) match {
          case Some(k) if k.level == level - 1 && label.has(k.family) =>
            oversize += OversizeKeyCodec.hash(k.family, k.level, k.keyText)
          case _ =>
            throw integrity(
              context,
              CandidateIntegrityReason.SideInputChanged,
              "a side-input line is not a level " + (level - 1) + " oversize key"
            )
        }
      }
    }

  /** BK §11: TOO_MANY_KEYS never at W1, W2 or W3, and KEY_TOO_LONG with keyCount ≥ 2 only at a
    * multi-key level (R1/2, RX, RW, WX; under v2 also RA). Optional in-run invariant of 21 finding
    *   4. BK2 section 5.5: WV has one key per level, so it is a single-key family at every level.
    */
  private def singleKeyLevel(family: BlockingFamily, at: Int): Boolean =
    family match {
      case BlockingFamily.R1                                         => at < 2
      case BlockingFamily.W1 | BlockingFamily.W2 | BlockingFamily.W3 => true
      case BlockingFamily.WV                                         => true
      case _                                                         => false
    }

  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val side = runSide(context, label, "a J05s side")(CandidateSides.read(text))
    count(context, CandidateCounters.Input)
    count(context, CandidateCounters.Accepted)
    count(context, CandidateCounters.SubjectsIn)
    // The run label's families of the side's kind, never a global list (BK2 section 8).
    label.familiesOf(side.subjectKind).filter(_.lastLevel >= level).foreach { family =>
      val reached =
        if (level == 0) 1
        else {
          val parents = BlockingPolicy.keys(side, family, level - 1) match {
            case Right(k)     => k
            case Left(errors) =>
              throw integrity(
                context,
                CandidateIntegrityReason.KeyRuleViolated,
                CandidateTask.first(errors)
              )
          }
          val hits =
            parents.count(k => oversize.contains(OversizeKeyCodec.hash(family, level - 1, k)))
          count(context, CandidateCounters.ParentMembershipsIn, hits.toLong)
          hits
        }
      if (reached > 1)
        throw integrity(
          context,
          CandidateIntegrityReason.KeyRuleViolated,
          side.subjectId + " has " + reached + " oversize parent keys in " + family.wire +
            ", a single-key level"
        )
      if (reached == 1) evaluate(side, family, text, context)
    }
  }

  private def evaluate(
      side: CandidateSide,
      family: BlockingFamily,
      text: String,
      context: Ctx
  ): Unit =
    BlockingPolicy.evaluate(side, family, level, bounds) match {
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.KeyRuleViolated,
          CandidateTask.first(errors)
        )
      case Right(KeyResult.Keys(keys)) =>
        keys.foreach { k =>
          emit(
            context,
            CandidateKeys.Block,
            text,
            family.wire,
            level.toString,
            k,
            side.subjectId
          )
        }
        count(context, CandidateCounters.keys(family), keys.size.toLong)
        count(context, CandidateCounters.ParentsWithKeys)
      case Right(KeyResult.NoBlock(outcome, keyCount)) =>
        val violates =
          (outcome == NoBlockOutcome.TooManyKeys && singleKeyLevel(family, level)) ||
            (outcome == NoBlockOutcome.KeyTooLong && keyCount >= 2L &&
              singleKeyLevel(family, level))
        if (violates || !CandidateCounters.allowed(outcome, family))
          throw integrity(
            context,
            CandidateIntegrityReason.KeyRuleViolated,
            outcome.wire + " with keyCount " + keyCount + " at " + family.wire + "/" + level
          )
        val coverage = CandidateCoverage.noBlock(
          side.subjectKind,
          side.subjectId,
          side.source,
          family,
          level,
          outcome,
          keyCount,
          label.blocking,
          producer,
          runId
        ) match {
          case Right(c)     => c
          case Left(errors) =>
            // The coverage codec admits an outcome only where BK §11 allows it; a refusal here is
            // an integrity failure, never a line to filter (16 finding 4).
            throw integrity(
              context,
              CandidateIntegrityReason.KeyRuleViolated,
              "the coverage codec refused " + outcome.wire + " at " + family.wire + "/" + level +
                ": " + CandidateTask.first(errors)
            )
        }
        emit(
          context,
          CandidateKeys.NoBlock,
          CandidateCoverage.write(coverage),
          side.subjectId,
          family.wire,
          level.toString
        )
        count(context, CandidateCounters.noBlock(outcome, family))
        if (outcome == NoBlockOutcome.NoKey) count(context, CandidateCounters.MissingKey)
    }
}

/** J05-Li reducer. Input: membership keys partitioned on (family, level, keyText), members of one
  * block in ascending subject-ID order; then no-block keys. For each block it buffers at most
  * `blockingMaxBlockSize` sides within `maxBlockBytes` (BOUND_EXCEEDED MAX_BLOCK_BYTES otherwise,
  * never an oversize switch). Past `blockingMaxBlockSize` members the block is oversize: its member
  * digest is streamed with `CandidateDigest.Builder`, and a coverage line is written for every
  * member as it streams. At the end of a block it writes, in this order, the members' coverage
  * lines (unless already streamed), the `blocks` record, `block-input` (EXPANDED, at least one DBLP
  * and one OpenAlex member), `oversize-keys` (oversize blocks) and one `stats` line. No-block
  * coverage lines are written as they come. No oversize scope is ever compared pairwise.
  */
class BlockKeyReducer extends CandidateReducer {
  protected def catalog: Vector[CounterName] = CandidateCounters.levelCatalog(label)

  private var level = 0
  private var maxBlockSize = 0
  private var maxBlockBytes = 0L
  private var producer: String = null

  private final class Member(val id: String, val source: SourceRef, val line: String)

  private final class BlockState(
      val scope: String,
      val family: BlockingFamily,
      val keyText: String
  ) {
    var members = 0L
    var buffer = Vector.empty[Member]
    var bufferedBytes = 0L
    var builder: CandidateDigest.Builder = null
    var counts = Map.empty[SourceType, Long]
    var bytes = Map.empty[SourceType, Long]
    var group: Option[Option[ExactGroupId]] = None
  }

  private var state: BlockState = null
  private var id: CandidateBlockId = null

  override protected def setup(context: Ctx): Unit = {
    super.setup(context)
    val conf = context.getConfiguration
    level = CandidateJobKeys.int(conf, CandidateJobKeys.Level)
    maxBlockSize = CandidateJobKeys.int(conf, CandidateJobKeys.MaxBlockSize)
    maxBlockBytes = CandidateJobKeys.long(conf, CandidateJobKeys.MaxBlockBytes)
    producer = CandidateJobNames.level(level)
  }

  private def disposition(s: BlockState): BlockDisposition =
    BlockDisposition.of(s.family, level, s.members, maxBlockSize)

  private def provenance(source: SourceRef, context: Ctx): Provenance =
    schema(context, "a coverage provenance")(
      Provenance.create(
        producer,
        Vector(source),
        None,
        runId,
        Some(label.blocking),
        None,
        None,
        None
      )
    )

  private def streamCoverage(s: BlockState, m: Member, context: Ctx): Unit = {
    schema(context, "a streamed member digest")(s.builder.add(m.id))
    val line = schema(context, "a coverage line")(
      CandidateCoverage.create(
        s.family.subjectKind,
        m.id,
        s.family,
        level,
        disposition(s),
        Some(id),
        None,
        label.blocking,
        provenance(m.source, context)
      )
    )
    CandidateBlockOutputs.Coverage.write(outputs, CandidateCoverage.write(line))
  }

  private def groupOf(s: BlockState, side: CandidateSide): Option[ExactGroupId] =
    BlockingPolicy.citedKey(s.family, level, s.keyText) match {
      case None          => None
      case Some((ns, v)) =>
        side.identifiers.find(i => i.namespace == ns && i.normalizedValue == v).flatMap(_.groupId)
    }

  private def add(s: BlockState, subjectId: String, line: String, context: Ctx): Unit = {
    val side = CandidateSides.read(line) match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamDecodeFailed,
          "a J05s side did not decode in a block: " + CandidateTask.first(errors)
        )
    }
    CandidateTask.labelProblem(side, label).foreach { p =>
      throw integrity(
        context,
        CandidateIntegrityReason.UnsupportedUpstreamPolicy,
        "a J05s side in a block " + p
      )
    }
    if (side.subjectId != subjectId)
      throw integrity(
        context,
        CandidateIntegrityReason.SubjectIdCollision,
        "a side reached the block of another subject ID"
      )
    val cited = groupOf(s, side)
    s.group match {
      case None                          => s.group = Some(cited)
      case Some(first) if first != cited =>
        throw integrity(
          context,
          CandidateIntegrityReason.ExactGroupMismatch,
          "two members of block " + s.keyText + " cite different J04 groups"
        )
      case _ => ()
    }
    val t = side.source.sourceType
    val size = CandidateTask.bytes(line)
    s.counts = s.counts.updated(t, s.counts.getOrElse(t, 0L) + 1L)
    s.bytes = s.bytes.updated(t, s.bytes.getOrElse(t, 0L) + size)
    s.members += 1L
    val member = new Member(subjectId, side.source, line)
    if (s.builder == null && s.members <= maxBlockSize) {
      s.bufferedBytes += size
      if (s.bufferedBytes > maxBlockBytes)
        throw bound(
          context,
          CandidateBoundKind.BlockBytes,
          "block " + s.family.wire + "/" + level + " buffers more than maxBlockBytes " +
            maxBlockBytes + " before it reaches blockingMaxBlockSize"
        )
      s.buffer = s.buffer :+ member
    } else {
      if (s.builder == null) {
        // The block has just become oversize: every buffered member's coverage line is written now,
        // in ascending order, and every later member's as it streams.
        s.builder = CandidateDigest.blockMembersBuilder()
        s.buffer.foreach(b => streamCoverage(s, b, context))
        s.buffer = Vector.empty
        s.bufferedBytes = 0L
      }
      streamCoverage(s, member, context)
    }
  }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Ctx
  ): Unit = {
    val text = key.toString
    CandidateKeys.family(text) match {
      case CandidateKeys.Block =>
        val here = CandidateKeys.scope(text)
        val f = CandidateKeys.fields(text)
        if (state == null || state.scope != here) {
          finish(context)
          val family = BlockingFamily.AllLabels
            .fromWire(f(0))
            .filter(label.has)
            .getOrElse(
              throw integrity(context, CandidateIntegrityReason.KeyRuleViolated, "family " + f(0))
            )
          state = new BlockState(here, family, f(2))
          id = schema(context, "a block ID")(
            StableIds.candidateBlockId(
              label.blocking,
              family.subjectKind,
              family,
              level,
              f(2)
            )
          )
        }
        val line = only(context, values, CandidateIntegrityReason.SubjectIdCollision, "a member")
        add(state, f(3), line, context)
      case CandidateKeys.NoBlock =>
        finish(context)
        val line =
          only(context, values, CandidateIntegrityReason.SubjectIdCollision, "a no-block outcome")
        CandidateBlockOutputs.Coverage.write(outputs, line)
      case other =>
        throw new IllegalStateException("a J05-L key with no known family: " + other)
    }
  }

  private def finish(context: Ctx): Unit =
    if (state != null) {
      val s = state
      state = null
      val d = disposition(s)
      val exact = s.group.flatten
      val block =
        if (s.builder != null)
          schema(context, "an oversize block")(
            CandidateBlock.oversize(
              label.blocking,
              s.family,
              level,
              s.keyText,
              s.members,
              BlockKeyReducer.counts(s.counts) match {
                case Right(c)     => c
                case Left(errors) =>
                  throw integrity(
                    context,
                    CandidateIntegrityReason.SchemaFailure,
                    CandidateTask.first(errors)
                  )
              },
              s.builder.result,
              maxBlockSize,
              exact,
              producer,
              runId
            )
          )
        else {
          val members = s.buffer.map(m =>
            schema(context, "a block member")(CandidateBlockMember.create(m.id, m.source))
          )
          val built = schema(context, "a block")(
            CandidateBlock.fromMembers(
              label.blocking,
              s.family,
              level,
              s.keyText,
              members,
              maxBlockSize,
              exact,
              producer,
              runId
            )
          )
          s.buffer.foreach { m =>
            val c = schema(context, "a coverage line")(
              CandidateCoverage.membership(m.id, m.source, built, producer, runId)
            )
            CandidateBlockOutputs.Coverage.write(outputs, CandidateCoverage.write(c))
          }
          built
        }
      if (block.blockId != id || block.disposition != d)
        throw integrity(
          context,
          CandidateIntegrityReason.SchemaFailure,
          "the block record differs from the streamed block"
        )
      CandidateBlockOutputs.Blocks.write(outputs, CandidateBlock.write(block))
      val dblp = s.counts.getOrElse(SourceType.Dblp, 0L)
      val openAlex = s.counts.getOrElse(SourceType.OpenAlex, 0L)
      val mixed = d == BlockDisposition.Expanded && dblp > 0L && openAlex > 0L
      if (mixed) {
        def sides(t: SourceType): Vector[WireValue] =
          s.buffer.filter(_.source.sourceType == t).map { m =>
            WireJson.parse(m.line) match {
              case Right(v) => v
              case Left(_)  =>
                throw integrity(
                  context,
                  CandidateIntegrityReason.UpstreamDecodeFailed,
                  "a buffered side did not parse"
                )
            }
          }
        CandidateBlockOutputs.BlockInput.write(
          outputs,
          BlockInputCodec.render(block, sides(SourceType.Dblp), sides(SourceType.OpenAlex))
        )
      }
      if (block.oversize) {
        CandidateBlockOutputs.OversizeKeys.write(
          outputs,
          OversizeKeyCodec.render(OversizeKey(s.family, level, s.keyText, id, s.members))
        )
        count(context, CandidateCounters.OversizeBlock)
      }
      val expanded = d == BlockDisposition.Expanded
      CandidateBlockOutputs.Stats.write(
        outputs,
        JobFailure.line(
          "kind" -> Enc.str("block"),
          "blockId" -> Enc.str(id.value),
          "family" -> Enc.str(s.family.wire),
          "level" -> Enc.int(level),
          "disposition" -> Enc.str(d.wire),
          "memberCount" -> Enc.long(s.members),
          "dblp" -> Enc.long(dblp),
          "openAlex" -> Enc.long(openAlex),
          "dblpBytes" -> Enc.long(s.bytes.getOrElse(SourceType.Dblp, 0L)),
          "openAlexBytes" -> Enc.long(s.bytes.getOrElse(SourceType.OpenAlex, 0L)),
          "pairs" -> Enc.long(if (mixed) Math.multiplyExact(dblp, openAlex) else 0L),
          "withinSourcePairs" -> Enc.long(
            if (expanded) BlockKeyReducer.choose2(dblp) + BlockKeyReducer.choose2(openAlex) else 0L
          ),
          "blockInput" -> Enc.bool(mixed)
        )
      )
      count(context, CandidateCounters.blocks(d))
    }

  protected def finishOpen(context: Ctx): Unit = finish(context)
}

object BlockKeyReducer {

  /** n(n−1)/2 in exact Long arithmetic. */
  def choose2(n: Long): Long =
    if (n < 2L) 0L else Math.multiplyExact(n, n - 1L) / 2L

  /** The source counts of a block, sorted by source-type wire value, each at least 1. */
  def counts(
      counts: Map[SourceType, Long]
  ): Either[Vector[scholarchain.domain.ValidationError], Vector[CandidateSourceCount]] = {
    val built = counts.toVector
      .filter(_._2 > 0L)
      .sortBy(_._1.wire)(scholarchain.domain.UnsignedUtf8.ordering)
      .map { case (t, n) => CandidateSourceCount.create(t, n) }
    val errors = built.collect { case Left(es) => es }.flatten
    if (errors.nonEmpty) Left(errors) else Right(built.collect { case Right(c) => c })
  }
}
