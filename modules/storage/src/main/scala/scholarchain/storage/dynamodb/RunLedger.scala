package scholarchain.storage.dynamodb

import scholarchain.domain.*
import scholarchain.storage.common.*

/** The state of one run.
  *
  * {{{
  * PLANNED ----> LOADING ----> VALIDATING ----> PUBLISHED (terminal)
  *    |            |               |
  *    |            v               v
  *    |          FAILED <----------+
  *    |            |  \
  *    v            v   +--> LOADING (recovery)
  * ABANDONED <-----+        ABANDONED is terminal
  * }}}
  *
  * VALIDATING -> PUBLISHED additionally requires every required store stage to be VERIFIED.
  */
enum RunState(val wire: String) {
  case Planned extends RunState("PLANNED")
  case Loading extends RunState("LOADING")
  case Validating extends RunState("VALIDATING")
  case Published extends RunState("PUBLISHED")
  case Failed extends RunState("FAILED")
  case Abandoned extends RunState("ABANDONED")
}

object RunState {

  val transitions: Map[RunState, Set[RunState]] = Map(
    Planned -> Set(Loading, Abandoned),
    Loading -> Set(Validating, Failed),
    Validating -> Set(Published, Failed),
    Failed -> Set(Loading, Abandoned),
    Published -> Set.empty,
    Abandoned -> Set.empty
  )

  def allowed(from: RunState, to: RunState): Boolean = transitions(from).contains(to)

  def parse(wire: String): Either[String, RunState] =
    RunState.values.find(_.wire == wire).toRight("unknown run state " + wire)
}

/** The state of one store's part of a run: PENDING -> LOADING -> LOADED -> VERIFIED (terminal);
  * LOADING or LOADED -> FAILED; FAILED -> LOADING (recovery).
  */
enum StageState(val wire: String) {
  case Pending extends StageState("PENDING")
  case Loading extends StageState("LOADING")
  case Loaded extends StageState("LOADED")
  case Verified extends StageState("VERIFIED")
  case Failed extends StageState("FAILED")
}

object StageState {

  val transitions: Map[StageState, Set[StageState]] = Map(
    Pending -> Set(Loading),
    Loading -> Set(Loaded, Failed),
    Loaded -> Set(Verified, Failed),
    Failed -> Set(Loading),
    Verified -> Set.empty
  )

  def allowed(from: StageState, to: StageState): Boolean = transitions(from).contains(to)

  def parse(wire: String): Either[String, StageState] =
    StageState.values.find(_.wire == wire).toRight("unknown stage state " + wire)
}

/** The four stores a run may load. */
enum StoreKind(val wire: String) {
  case S3 extends StoreKind("S3")
  case Neptune extends StoreKind("NEPTUNE")
  case DynamoDb extends StoreKind("DYNAMODB")
  case S3Vectors extends StoreKind("S3_VECTORS")
}

object StoreKind {
  def parse(wire: String): Either[String, StoreKind] =
    StoreKind.values.find(_.wire == wire).toRight("unknown store " + wire)
}

/** The identity of a run in the ledger: everything that decides what the run loads. Two creates
  * with equal entries are one run; two different entries under one RunId are a conflict.
  */
final case class RunLedgerEntry(
    runId: RunId,
    snapshot: String,
    schemaRevision: String,
    policyRevision: String,
    modelRevision: Option[String],
    promptRevision: Option[String],
    window: TimeWindow,
    planHash: String,
    requiredStores: Vector[StoreKind]
) {

  def problems: Vector[String] = {
    val e = new Errors
    e.when(runId == null, "runId", "must not be null")
    e.token("snapshot", snapshot)
    e.versionLabel("schemaRevision", schemaRevision)
    e.versionLabel("policyRevision", policyRevision)
    e.optVersionLabel("modelRevision", modelRevision)
    e.optVersionLabel("promptRevision", promptRevision)
    e.when(window == null, "window", "must not be null")
    e.textHash("planHash", planHash)
    e.nonEmpty("requiredStores", requiredStores)
    e.distinct("requiredStores", requiredStores)
    e.result.map(_.toString)
  }

  /** The identity payload; its canonical hash is the item's contentHash. */
  def payload: WireValue =
    Enc.obj(
      "runId" -> Enc.str(runId.value),
      "snapshot" -> Enc.str(snapshot),
      "schemaRevision" -> Enc.str(schemaRevision),
      "policyRevision" -> Enc.str(policyRevision),
      "modelRevision" -> Enc.optional(modelRevision)(Enc.str),
      "promptRevision" -> Enc.optional(promptRevision)(Enc.str),
      "windowStartYear" -> Enc.int(window.startYear),
      "windowEndYear" -> Enc.int(window.endYear),
      "planHash" -> Enc.str(planHash),
      "requiredStores" -> Enc.strings(requiredStores.map(_.wire))
    )

  def contentHash: String = ContentHash.ofWire(payload)
}

/** A ledger entry as read back, with its current state and audit fields. */
final case class RunLedgerView(
    entry: RunLedgerEntry,
    state: RunState,
    version: Long,
    createdAtMillis: Long,
    updatedAtMillis: Long
)

/** RunLedger table.
  *
  * Keys: run item `pk = RUN#<runId>`, `sk = LEDGER`; one stage item per required store,
  * `pk = RUN#<runId>`, `sk = STAGE#<store>`. Creation is create-only; every state change is a
  * compare-and-set on `state` and `version`. Ledger items never carry a TTL attribute: they are
  * retained run and audit records.
  */
final class RunLedgerStore(
    port: ConditionalTablePort,
    tables: TableNames,
    retrier: Retrier,
    clock: Clock
) {

  val table: String = tables(LogicalTable.RunLedger)
  private val writer = new ConditionalItemWriter(port, table, retrier)

  val RecordType = "run-ledger-v1"
  val StageRecordType = "run-ledger-stage-v1"

  def runKey(runId: RunId): ItemKey = ItemKey("RUN#" + runId.value, "LEDGER")
  def stageKey(runId: RunId, store: StoreKind): ItemKey =
    ItemKey("RUN#" + runId.value, "STAGE#" + store.wire)

  def runItem(entry: RunLedgerEntry, nowMillis: Long): Item = {
    val key = runKey(entry.runId)
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S(key.pk),
      KeySchema.SortKey -> AttrValue.S(key.sk),
      CommonAttributes.RecordType -> AttrValue.S(RecordType),
      "runId" -> AttrValue.S(entry.runId.value),
      "snapshot" -> AttrValue.S(entry.snapshot),
      "schemaRevision" -> AttrValue.S(entry.schemaRevision),
      "policyRevision" -> AttrValue.S(entry.policyRevision),
      "modelRevision" -> AttrValue.opt(entry.modelRevision),
      "promptRevision" -> AttrValue.opt(entry.promptRevision),
      "windowStartYear" -> AttrValue.n(entry.window.startYear.toLong),
      "windowEndYear" -> AttrValue.n(entry.window.endYear.toLong),
      "planHash" -> AttrValue.S(entry.planHash),
      "requiredStores" -> AttrValue.L(entry.requiredStores.map(s => AttrValue.S(s.wire))),
      CommonAttributes.ContentHash -> AttrValue.S(entry.contentHash),
      "state" -> AttrValue.S(RunState.Planned.wire),
      "version" -> AttrValue.n(1L),
      "createdAtMillis" -> AttrValue.n(nowMillis),
      "updatedAtMillis" -> AttrValue.n(nowMillis)
    )
  }

  def stageItem(runId: RunId, store: StoreKind, nowMillis: Long): Item = {
    val key = stageKey(runId, store)
    val payload = Enc.obj("runId" -> Enc.str(runId.value), "store" -> Enc.str(store.wire))
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S(key.pk),
      KeySchema.SortKey -> AttrValue.S(key.sk),
      CommonAttributes.RecordType -> AttrValue.S(StageRecordType),
      "runId" -> AttrValue.S(runId.value),
      "store" -> AttrValue.S(store.wire),
      CommonAttributes.ContentHash -> AttrValue.S(ContentHash.ofWire(payload)),
      "state" -> AttrValue.S(StageState.Pending.wire),
      "version" -> AttrValue.n(1L),
      "createdAtMillis" -> AttrValue.n(nowMillis),
      "updatedAtMillis" -> AttrValue.n(nowMillis)
    )
  }

  /** Creates the run item in PLANNED, then one PENDING stage item per required store. The run item
    * is written first; if it is Rejected (conflict), no stage item is written.
    */
  def create(entry: RunLedgerEntry): Vector[ItemResult] = {
    val problems = entry.problems
    if (problems.nonEmpty)
      Vector(
        ItemResult(runKey(entry.runId).toString, ItemOutcome.Rejected(problems.mkString("; ")), 0)
      )
    else {
      val now = clock.nowMillis()
      val run = writer.createOnly(runItem(entry, now))
      if (!run.outcome.succeeded) Vector(run)
      else run +: entry.requiredStores.map(s => writer.createOnly(stageItem(entry.runId, s, now)))
    }
  }

  private def stateOf(item: Item): Option[String] = item.string("state")

  private def advance(
      key: ItemKey,
      from: String,
      to: String,
      guard: Item => Option[String]
  ): ItemResult =
    writer.compareAndSet(key)(
      isDone = item => stateOf(item).contains(to),
      refuse = item =>
        stateOf(item) match {
          case Some(s) if s != from =>
            Some("stale transition at " + key + ": state is " + s + ", expected " + from)
          case None => Some("item at " + key + " has no state")
          case _    => guard(item)
        },
      condition = item =>
        Condition.All(
          Vector(
            Condition.AttributeEquals("state", AttrValue.S(from)),
            Condition.AttributeEquals("version", item.get("version").getOrElse(AttrValue.Null))
          )
        ),
      set = item =>
        Map(
          "state" -> AttrValue.S(to),
          "version" -> AttrValue.n(item.long("version").getOrElse(0L) + 1L),
          "updatedAtMillis" -> AttrValue.n(clock.nowMillis())
        )
    )

  /** Moves a run from `from` to `to`. An invalid transition is Rejected with no store call. When
    * the run is already in `to`, the result is Unchanged (idempotent replay, or a lost
    * acknowledgement of this caller's own update).
    */
  def transition(runId: RunId, from: RunState, to: RunState): ItemResult =
    if (!RunState.allowed(from, to))
      ItemResult(
        runKey(runId).toString,
        ItemOutcome.Rejected("invalid run transition " + from.wire + " -> " + to.wire),
        0
      )
    else {
      val guard: Item => Option[String] =
        if (to != RunState.Published) _ => None
        else
          item =>
            new ItemFields(item).strings("requiredStores") match {
              case Left(message)   => Some(message)
              case Right(required) =>
                stages(runId) match {
                  case Left(message) => Some(message)
                  case Right(found)  =>
                    val verified = found.collect { case (s, StageState.Verified) => s.wire }.toSet
                    val missing = required.filterNot(verified.contains)
                    Option.when(missing.nonEmpty)(
                      "cannot publish: stages not VERIFIED: " + missing.mkString(", ")
                    )
                }
            }
      advance(runKey(runId), from.wire, to.wire, guard)
    }

  /** Moves one store stage of a run, under the same rules as [[transition]]. */
  def transitionStage(
      runId: RunId,
      store: StoreKind,
      from: StageState,
      to: StageState
  ): ItemResult =
    if (!StageState.allowed(from, to))
      ItemResult(
        stageKey(runId, store).toString,
        ItemOutcome.Rejected("invalid stage transition " + from.wire + " -> " + to.wire),
        0
      )
    else advance(stageKey(runId, store), from.wire, to.wire, _ => None)

  /** The run item, decoded and checked against its contentHash. */
  def read(runId: RunId): Either[String, Option[RunLedgerView]] =
    port.getItem(table, runKey(runId)).left.map(_.toString).flatMap {
      case None       => Right(None)
      case Some(item) => decode(item).map(Some(_))
    }

  def decode(item: Item): Either[String, RunLedgerView] = {
    val f = new ItemFields(item)
    for {
      _ <- f.recordType(RecordType)
      runId <- f.s("runId").flatMap(ItemFields.id(RunId, _))
      _ <- f.key(runKey(runId))
      snapshot <- f.s("snapshot")
      schema <- f.s("schemaRevision")
      policy <- f.s("policyRevision")
      model <- f.optS("modelRevision")
      prompt <- f.optS("promptRevision")
      start <- f.n("windowStartYear")
      end <- f.n("windowEndYear")
      window <- TimeWindow.create(start.toInt, end.toInt).left.map(ItemFields.errors)
      planHash <- f.s("planHash")
      stores <- f
        .strings("requiredStores")
        .flatMap(
          _.foldLeft[Either[String, Vector[StoreKind]]](Right(Vector.empty))((acc, s) =>
            acc.flatMap(v => StoreKind.parse(s).map(v :+ _))
          )
        )
      entry = RunLedgerEntry(
        runId,
        snapshot,
        schema,
        policy,
        model,
        prompt,
        window,
        planHash,
        stores
      )
      _ <- Either.cond(entry.problems.isEmpty, (), entry.problems.mkString("; "))
      _ <- f.contentHash(entry.contentHash)
      state <- f.s("state").flatMap(RunState.parse)
      version <- f.n("version")
      created <- f.n("createdAtMillis")
      updated <- f.n("updatedAtMillis")
    } yield RunLedgerView(entry, state, version, created, updated)
  }

  /** Every stage of a run, in store order. Bounded: at most one item per store kind. */
  def stages(runId: RunId): Either[String, Vector[(StoreKind, StageState)]] =
    port
      .query(table, runKey(runId).pk, Some("STAGE#"), StoreKind.values.length)
      .left
      .map(_.toString)
      .flatMap(
        _.foldLeft[Either[String, Vector[(StoreKind, StageState)]]](Right(Vector.empty)) {
          (acc, item) =>
            val f = new ItemFields(item)
            for {
              v <- acc
              _ <- f.recordType(StageRecordType)
              store <- f.s("store").flatMap(StoreKind.parse)
              state <- f.s("state").flatMap(StageState.parse)
            } yield v :+ (store -> state)
        }
      )
}
