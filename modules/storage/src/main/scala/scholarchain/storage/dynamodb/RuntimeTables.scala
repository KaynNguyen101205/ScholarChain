package scholarchain.storage.dynamodb

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.ArtifactId
import scholarchain.storage.s3.PublishedRun

// ---- EntityLinkCache -----------------------------------------------------------------------------

/** The resolution of one author mention under one resolution-policy revision.
  *
  * The policy revision is part of the key, so a policy change never reuses a cached decision. The
  * payload follows core `AuthorshipRecord`: `researcherId` is present exactly when the outcome is
  * ACCEPTED, so an unresolved mention is cached as unresolved and never as an identity.
  */
final case class EntityLinkEntry(
    mentionId: MentionId,
    workId: WorkId,
    policyVersion: String,
    outcome: MatchOutcome,
    researcherId: Option[ResearcherId],
    confidence: Option[Double],
    runId: RunId
) {

  def problems: Vector[String] = {
    val e = new Errors
    e.versionLabel("policyVersion", policyVersion)
    e.when(outcome == null, "outcome", "must not be null")
    e.optConfidence("confidence", confidence)
    if (outcome != null && researcherId != null) {
      val accepted = outcome == MatchOutcome.Accepted
      e.when(
        accepted && researcherId.isEmpty,
        "researcherId",
        "is required when outcome is ACCEPTED"
      )
      e.when(
        !accepted && researcherId.isDefined,
        "researcherId",
        "must be absent unless outcome is ACCEPTED"
      )
    }
    e.result.map(_.toString)
  }

  /** The decision itself. The producing run is provenance, not identity, so it is not hashed: a
    * later run under the same policy that reaches the same decision is an identical replay.
    */
  def payload: WireValue =
    Enc.obj(
      "mentionId" -> Enc.str(mentionId.value),
      "workId" -> Enc.str(workId.value),
      "policyVersion" -> Enc.str(policyVersion),
      "outcome" -> Enc.str(outcome.wire),
      "researcherId" -> Enc.optional(researcherId)(r => Enc.str(r.value)),
      "confidence" -> Enc.optional(confidence)(Enc.dbl)
    )

  def contentHash: String = ContentHash.ofWire(payload)
}

object EntityLinkEntry {

  /** From an evaluated core AuthorshipRecord: it needs a resolution and a provenance policy
    * version.
    */
  def fromAuthorship(a: AuthorshipRecord): Either[String, EntityLinkEntry] =
    for {
      outcome <- a.resolution.toRight("authorship " + a.mentionId.value + " has no resolution")
      policy <- a.provenance.policyVersion.toRight(
        "authorship " + a.mentionId.value + " has no policyVersion"
      )
    } yield EntityLinkEntry(
      a.mentionId,
      a.workId,
      policy,
      outcome,
      a.researcherId,
      a.confidence,
      a.provenance.runId
    )
}

/** EntityLinkCache table: `pk = MENTION#<mentionId>`, `sk = POLICY#<policyVersion>`. Create-only.
  * No TTL: these entries are audit-relevant and are retained.
  */
final class EntityLinkCacheStore(
    port: ConditionalTablePort,
    tables: TableNames,
    retrier: Retrier,
    clock: Clock
) {

  val table: String = tables(LogicalTable.EntityLinkCache)
  private val writer = new ConditionalItemWriter(port, table, retrier)
  val RecordType = "entity-link-cache-v1"

  def key(mentionId: MentionId, policyVersion: String): ItemKey =
    ItemKey("MENTION#" + mentionId.value, "POLICY#" + policyVersion)

  def item(entry: EntityLinkEntry, nowMillis: Long): Item = {
    val k = key(entry.mentionId, entry.policyVersion)
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S(k.pk),
      KeySchema.SortKey -> AttrValue.S(k.sk),
      CommonAttributes.RecordType -> AttrValue.S(RecordType),
      "mentionId" -> AttrValue.S(entry.mentionId.value),
      "workId" -> AttrValue.S(entry.workId.value),
      "policyVersion" -> AttrValue.S(entry.policyVersion),
      "outcome" -> AttrValue.S(entry.outcome.wire),
      "researcherId" -> AttrValue.opt(entry.researcherId.map(_.value)),
      "confidence" -> entry.confidence.fold(AttrValue.Null)(c =>
        AttrValue.N(WireJson.render(Enc.dbl(c)))
      ),
      "runId" -> AttrValue.S(entry.runId.value),
      CommonAttributes.ContentHash -> AttrValue.S(entry.contentHash),
      "createdAtMillis" -> AttrValue.n(nowMillis)
    )
  }

  def put(entry: EntityLinkEntry): ItemResult =
    entry.problems match {
      case Vector() => writer.createOnly(item(entry, clock.nowMillis()))
      case ps       =>
        ItemResult(
          key(entry.mentionId, entry.policyVersion).toString,
          ItemOutcome.Rejected(ps.mkString("; ")),
          0
        )
    }

  def get(mentionId: MentionId, policyVersion: String): Either[String, Option[EntityLinkEntry]] =
    port.getItem(table, key(mentionId, policyVersion)).left.map(_.toString).flatMap {
      case None    => Right(None)
      case Some(i) =>
        val f = new ItemFields(i)
        (for {
          _ <- f.recordType(RecordType)
          m <- f.s("mentionId").flatMap(ItemFields.id(MentionId, _))
          w <- f.s("workId").flatMap(ItemFields.id(WorkId, _))
          p <- f.s("policyVersion")
          _ <- f.key(key(m, p))
          o <- f.s("outcome").flatMap(ItemFields.wireEnum(MatchOutcome, _))
          r <- f.optS("researcherId").flatMap {
            case None    => Right(None)
            case Some(s) => ItemFields.id(ResearcherId, s).map(Some(_))
          }
          c <- f.optDouble("confidence")
          run <- f.s("runId").flatMap(ItemFields.id(RunId, _))
          entry = EntityLinkEntry(m, w, p, o, r, c, run)
          _ <- Either.cond(entry.problems.isEmpty, (), entry.problems.mkString("; "))
          _ <- f.contentHash(entry.contentHash)
        } yield entry).map(Some(_))
    }
}

// ---- QuerySession --------------------------------------------------------------------------------

/** One runtime query session. The question text is not stored, only its hash. The configuration,
  * prompt, model and fusion-policy versions decide how the query was answered, so they are part of
  * the payload: a replay with other versions is a conflict, not a silent update.
  */
final case class QuerySession(
    queryId: QueryId,
    questionHash: String,
    configVersion: String,
    promptVersion: String,
    modelVersion: String,
    fusionPolicyVersion: String
) {

  def problems: Vector[String] = {
    val e = new Errors
    e.textHash("questionHash", questionHash)
    e.versionLabel("configVersion", configVersion)
    e.versionLabel("promptVersion", promptVersion)
    e.versionLabel("modelVersion", modelVersion)
    e.versionLabel("fusionPolicyVersion", fusionPolicyVersion)
    e.result.map(_.toString)
  }

  def payload: WireValue =
    Enc.obj(
      "queryId" -> Enc.str(queryId.value),
      "questionHash" -> Enc.str(questionHash),
      "configVersion" -> Enc.str(configVersion),
      "promptVersion" -> Enc.str(promptVersion),
      "modelVersion" -> Enc.str(modelVersion),
      "fusionPolicyVersion" -> Enc.str(fusionPolicyVersion)
    )

  def contentHash: String = ContentHash.ofWire(payload)
}

final case class QuerySessionView(
    session: QuerySession,
    state: String,
    answerBundleId: Option[EvidenceBundleId],
    createdAtMillis: Long,
    expiresAtEpochSeconds: Long
)

/** QuerySession table: `pk = QUERY#<queryId>`, `sk = SESSION`.
  *
  * The ONLY table with a TTL: `expiresAt` is a Number in Unix epoch seconds, set to creation time
  * plus the caller's `ttlSeconds`. A session is disposable; the evidence bundle it produced is kept
  * in the EvidenceBundle table, which has no TTL. Because the documentation says expired items stay
  * readable until deletion, `get` treats `expiresAt <= now` as absent.
  *
  * `create` never reports success for a session `get` treats as absent: over an expired item that
  * is not yet deleted it is Rejected, and the expired item is not overwritten (a query ID is not
  * reused; its evidence bundles stay under the same `QUERY#<queryId>` partition). Once TTL has
  * deleted the item, the key is free and `create` is Created; preventing reuse of a query ID across
  * that deletion is the job of whoever mints query IDs.
  *
  * Construction constraint (finding N4): because the expiry check runs before the hash comparison,
  * a lost-acknowledgement retry that re-reads this create's own item after `expiresAt` would report
  * Rejected. The constructor therefore refuses a `ttlSeconds` below
  * [[QuerySessionStore.minimumTtlSeconds]] of the retrier's policy. See STORAGE.md, QuerySession,
  * for the derivation and the residual the check cannot bound (the duration of the final attempt).
  */
final class QuerySessionStore(
    port: ConditionalTablePort,
    tables: TableNames,
    retrier: Retrier,
    clock: Clock,
    ttlSeconds: Long
) {
  require(ttlSeconds > 0, "ttlSeconds must be positive")
  {
    val problem = QuerySessionStore.ttlProblem(ttlSeconds, retrier.policy)
    require(problem.isEmpty, problem.getOrElse(""))
  }

  val table: String = tables(LogicalTable.QuerySession)
  private val writer = new ConditionalItemWriter(port, table, retrier)
  val RecordType = "query-session-v1"
  val TtlAttribute = "expiresAt"
  val Open = "OPEN"
  val Answered = "ANSWERED"

  def key(queryId: QueryId): ItemKey = ItemKey("QUERY#" + queryId.value, "SESSION")

  def item(session: QuerySession, nowMillis: Long): Item = {
    val k = key(session.queryId)
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S(k.pk),
      KeySchema.SortKey -> AttrValue.S(k.sk),
      CommonAttributes.RecordType -> AttrValue.S(RecordType),
      "queryId" -> AttrValue.S(session.queryId.value),
      "questionHash" -> AttrValue.S(session.questionHash),
      "configVersion" -> AttrValue.S(session.configVersion),
      "promptVersion" -> AttrValue.S(session.promptVersion),
      "modelVersion" -> AttrValue.S(session.modelVersion),
      "fusionPolicyVersion" -> AttrValue.S(session.fusionPolicyVersion),
      CommonAttributes.ContentHash -> AttrValue.S(session.contentHash),
      "state" -> AttrValue.S(Open),
      "answerBundleId" -> AttrValue.Null,
      "createdAtMillis" -> AttrValue.n(nowMillis),
      TtlAttribute -> AttrValue.n(Math.floorDiv(nowMillis, 1000L) + ttlSeconds)
    )
  }

  def create(session: QuerySession): ItemResult =
    session.problems match {
      case Vector() =>
        writer.createOnly(
          item(session, clock.nowMillis()),
          refuseExisting = i =>
            Option.when(expired(i))(
              "session " + session.queryId.value + " has expired and is not re-created; " +
                "a new session needs a new queryId"
            )
        )
      case ps =>
        ItemResult(key(session.queryId).toString, ItemOutcome.Rejected(ps.mkString("; ")), 0)
    }

  private def expired(item: Item): Boolean =
    item.long(TtlAttribute).forall(_ <= Math.floorDiv(clock.nowMillis(), 1000L))

  /** OPEN -> ANSWERED with the bundle that answered it. Answering again with the same bundle is
    * Unchanged; with another bundle, or after expiry, it is Rejected.
    */
  def markAnswered(queryId: QueryId, bundleId: EvidenceBundleId): ItemResult =
    writer.compareAndSet(key(queryId))(
      isDone = i =>
        i.string("state").contains(Answered) && i.string("answerBundleId").contains(bundleId.value),
      refuse = i =>
        if (expired(i)) Some("session " + queryId.value + " has expired")
        else if (!i.string("state").contains(Open))
          Some(
            "session " + queryId.value + " is " + i
              .string("state")
              .getOrElse("<none>") + ", not OPEN"
          )
        else None,
      condition = _ => Condition.AttributeEquals("state", AttrValue.S(Open)),
      set =
        _ => Map("state" -> AttrValue.S(Answered), "answerBundleId" -> AttrValue.S(bundleId.value))
    )

  /** The session, or None when absent or expired but not yet deleted. */
  def get(queryId: QueryId): Either[String, Option[QuerySessionView]] =
    port.getItem(table, key(queryId)).left.map(_.toString).flatMap {
      case None                  => Right(None)
      case Some(i) if expired(i) => Right(None)
      case Some(i)               =>
        val f = new ItemFields(i)
        (for {
          _ <- f.recordType(RecordType)
          q <- f.s("queryId").flatMap(ItemFields.id(QueryId, _))
          _ <- f.key(key(q))
          session <-
            for {
              qh <- f.s("questionHash")
              cv <- f.s("configVersion")
              pv <- f.s("promptVersion")
              mv <- f.s("modelVersion")
              fv <- f.s("fusionPolicyVersion")
            } yield QuerySession(q, qh, cv, pv, mv, fv)
          _ <- Either.cond(session.problems.isEmpty, (), session.problems.mkString("; "))
          _ <- f.contentHash(session.contentHash)
          state <- f.s("state")
          bundle <- f.optS("answerBundleId").flatMap {
            case None    => Right(None)
            case Some(b) => ItemFields.id(EvidenceBundleId, b).map(Some(_))
          }
          created <- f.n("createdAtMillis")
          expires <- f.n(TtlAttribute)
        } yield QuerySessionView(session, state, bundle, created, expires)).map(Some(_))
    }
}

object QuerySessionStore {

  /** The smallest `ttlSeconds` under which a retry of `create` cannot START after the session's
    * expiry instant, for the given retry policy.
    *
    * Timeline, all on the one injected clock: `t0` is the time `create` reads (`createdAtMillis`);
    * `expiresAt = floorDiv(t0, 1000) + ttlSeconds`; an item is expired at `t` when `expiresAt <=
    * floorDiv(t, 1000)`, that is from the instant `1000 * expiresAt`, which can be as early as `t0 -
    * 999 + 1000 * ttlSeconds` (floor rounding loses up to 999 ms). A self-write re-read happens
    * only in attempt 2 or later, and the Retrier starts no attempt more than `maxElapsedMillis`
    * after the first attempt began. So the latest attempt start is before the expiry instant iff
    * `t0 + maxElapsedMillis < t0 - 999 + 1000 * ttlSeconds`, i.e. `1000 * ttlSeconds >=
    * maxElapsedMillis + 1000`.
    *
    * With `maxAttempts == 1` there is no retry, so no self-write re-read can occur and the minimum
    * is 1. The backoff sum is NOT used as a tighter bound: operation durations add to elapsed time
    * and the policy has no per-attempt timeout, so only `maxElapsedMillis` bounds attempt starts.
    */
  def minimumTtlSeconds(policy: RetryPolicy): Long =
    if (policy.maxAttempts <= 1) 1L
    else {
      val m = policy.maxElapsedMillis
      // ceil((m + 1000) / 1000), written without overflow for any m >= 0.
      m / 1000L + 1L + (if (m % 1000L == 0L) 0L else 1L)
    }

  /** Why `ttlSeconds` is too short for `policy`, or None. */
  def ttlProblem(ttlSeconds: Long, policy: RetryPolicy): Option[String] = {
    val minimum = minimumTtlSeconds(policy)
    Option.when(ttlSeconds < minimum)(
      "ttlSeconds (" + ttlSeconds + " s) must be at least " + minimum + " s for this retry " +
        "policy: with maxAttempts " + policy.maxAttempts + " a retry may start up to " +
        "maxElapsedMillis (" + policy.maxElapsedMillis + " ms) after the first attempt, and " +
        "expiresAt is rounded down to whole seconds (up to 999 ms), so ttlSeconds * 1000 must be " +
        ">= maxElapsedMillis + 1000 ms, or a lost-acknowledgement retry could find its own " +
        "session expired"
    )
  }
}

// ---- EvidenceBundle ------------------------------------------------------------------------------

/** EvidenceBundle table: `pk = QUERY#<queryId>`, `sk = BUNDLE#<bundleId>`. The item holds the core
  * `EvidenceBundle` JSON exactly as core writes it, and its contentHash is the SHA-256 of that
  * text. Create-only and retained (no TTL): a bundle is the audit record of what an answer cited.
  */
final class EvidenceBundleStore(
    port: ConditionalTablePort,
    tables: TableNames,
    retrier: Retrier,
    clock: Clock
) {

  val table: String = tables(LogicalTable.EvidenceBundle)
  private val writer = new ConditionalItemWriter(port, table, retrier)
  val RecordType = "evidence-bundle-item-v1"

  def key(queryId: QueryId, bundleId: EvidenceBundleId): ItemKey =
    ItemKey("QUERY#" + queryId.value, "BUNDLE#" + bundleId.value)

  def item(bundle: EvidenceBundle, nowMillis: Long): Item = {
    val k = key(bundle.queryId, bundle.bundleId)
    val record = EvidenceBundle.write(bundle)
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S(k.pk),
      KeySchema.SortKey -> AttrValue.S(k.sk),
      CommonAttributes.RecordType -> AttrValue.S(RecordType),
      "coreSchemaVersion" -> AttrValue.S(EvidenceBundle.schemaVersion),
      "bundleId" -> AttrValue.S(bundle.bundleId.value),
      "queryId" -> AttrValue.S(bundle.queryId.value),
      "runId" -> AttrValue.S(bundle.provenance.runId.value),
      "policyVersion" -> AttrValue.opt(bundle.provenance.policyVersion),
      "modelVersion" -> AttrValue.opt(bundle.provenance.modelVersion),
      "promptVersion" -> AttrValue.opt(bundle.provenance.promptVersion),
      "record" -> AttrValue.S(record),
      CommonAttributes.ContentHash -> AttrValue.S(ContentHash.ofText(record)),
      "createdAtMillis" -> AttrValue.n(nowMillis)
    )
  }

  def put(bundle: EvidenceBundle): ItemResult = writer.createOnly(item(bundle, clock.nowMillis()))

  def get(queryId: QueryId, bundleId: EvidenceBundleId): Either[String, Option[EvidenceBundle]] =
    port.getItem(table, key(queryId, bundleId)).left.map(_.toString).flatMap {
      case None    => Right(None)
      case Some(i) =>
        val f = new ItemFields(i)
        (for {
          _ <- f.recordType(RecordType)
          record <- f.s("record")
          _ <- f.contentHash(ContentHash.ofText(record))
          bundle <- EvidenceBundle.read(record).left.map(ItemFields.errors)
          _ <- f.key(key(bundle.queryId, bundle.bundleId))
        } yield bundle).map(Some(_))
    }

  /** Bundle IDs of one query, in sort-key order, at most `limit`. */
  def bundlesOf(queryId: QueryId, limit: Int): Either[String, Vector[String]] =
    port
      .query(table, "QUERY#" + queryId.value, Some("BUNDLE#"), limit)
      .left
      .map(_.toString)
      .map(_.flatMap(_.string("bundleId")))
}

// ---- ArtifactRegistry ----------------------------------------------------------------------------

/** One registered artifact version: the stable artifact identity, the run that published it, and
  * the manifest that pins it.
  */
final case class ArtifactRegistryEntry(
    artifactId: ArtifactId,
    runId: RunId,
    snapshot: String,
    schemaRevision: String,
    policyRevision: String,
    relativeKey: String,
    contentChecksum: String,
    byteLength: Long,
    recordCount: Long,
    manifestRelativeKey: String,
    manifestChecksum: String
) {

  def payload: WireValue =
    Enc.obj(
      "zone" -> Enc.str(artifactId.zone.wire),
      "artifactName" -> Enc.str(artifactId.name),
      "runId" -> Enc.str(runId.value),
      "snapshot" -> Enc.str(snapshot),
      "schemaRevision" -> Enc.str(schemaRevision),
      "policyRevision" -> Enc.str(policyRevision),
      "relativeKey" -> Enc.str(relativeKey),
      "contentChecksum" -> Enc.str(contentChecksum),
      "byteLength" -> Enc.long(byteLength),
      "recordCount" -> Enc.long(recordCount),
      "manifestRelativeKey" -> Enc.str(manifestRelativeKey),
      "manifestChecksum" -> Enc.str(manifestChecksum)
    )

  def contentHash: String = ContentHash.ofWire(payload)
}

object ArtifactRegistryEntry {

  /** One entry per artifact of a run that a reader opened through its completion pointer, so only
    * published runs can be registered.
    */
  def fromPublishedRun(run: PublishedRun): Either[String, Vector[ArtifactRegistryEntry]] = {
    val m = run.manifest
    m.artifacts.foldLeft[Either[String, Vector[ArtifactRegistryEntry]]](Right(Vector.empty)) {
      (acc, a) =>
        for {
          v <- acc
          id <- a.artifactId.left.map(_.mkString("; "))
        } yield v :+ ArtifactRegistryEntry(
          id,
          m.runId,
          m.snapshot,
          a.schemaRevision,
          m.policyRevision,
          a.relativeKey,
          a.contentChecksum,
          a.byteLength,
          a.recordCount,
          run.pointer.manifestRelativeKey,
          run.pointer.manifestChecksum
        )
    }
  }
}

/** ArtifactRegistry table: `pk = ARTIFACT#<zone>#<artifactName>` (stable identity), `sk =
  * RUN#<runId>` (one version per run). Create-only and retained (no TTL).
  */
final class ArtifactRegistryStore(
    port: ConditionalTablePort,
    tables: TableNames,
    retrier: Retrier,
    clock: Clock
) {

  val table: String = tables(LogicalTable.ArtifactRegistry)
  private val writer = new ConditionalItemWriter(port, table, retrier)
  val RecordType = "artifact-registry-v1"

  def partitionKey(id: ArtifactId): String = "ARTIFACT#" + id.zone.wire + "#" + id.name
  def key(id: ArtifactId, runId: RunId): ItemKey = ItemKey(partitionKey(id), "RUN#" + runId.value)

  def item(entry: ArtifactRegistryEntry, nowMillis: Long): Item = {
    val k = key(entry.artifactId, entry.runId)
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S(k.pk),
      KeySchema.SortKey -> AttrValue.S(k.sk),
      CommonAttributes.RecordType -> AttrValue.S(RecordType),
      "zone" -> AttrValue.S(entry.artifactId.zone.wire),
      "artifactName" -> AttrValue.S(entry.artifactId.name),
      "runId" -> AttrValue.S(entry.runId.value),
      "snapshot" -> AttrValue.S(entry.snapshot),
      "schemaRevision" -> AttrValue.S(entry.schemaRevision),
      "policyRevision" -> AttrValue.S(entry.policyRevision),
      "relativeKey" -> AttrValue.S(entry.relativeKey),
      "contentChecksum" -> AttrValue.S(entry.contentChecksum),
      "byteLength" -> AttrValue.n(entry.byteLength),
      "recordCount" -> AttrValue.n(entry.recordCount),
      "manifestRelativeKey" -> AttrValue.S(entry.manifestRelativeKey),
      "manifestChecksum" -> AttrValue.S(entry.manifestChecksum),
      CommonAttributes.ContentHash -> AttrValue.S(entry.contentHash),
      "createdAtMillis" -> AttrValue.n(nowMillis)
    )
  }

  def register(entry: ArtifactRegistryEntry): ItemResult =
    writer.createOnly(item(entry, clock.nowMillis()))

  def registerRun(run: PublishedRun): Either[String, Vector[ItemResult]] =
    ArtifactRegistryEntry.fromPublishedRun(run).map(_.map(register))

  /** Run IDs of the registered versions of one artifact, in sort-key order, at most `limit`. */
  def versions(id: ArtifactId, limit: Int): Either[String, Vector[String]] =
    port
      .query(table, partitionKey(id), Some("RUN#"), limit)
      .left
      .map(_.toString)
      .map(_.flatMap(_.string("runId")))

  def get(id: ArtifactId, runId: RunId): Either[String, Option[ArtifactRegistryEntry]] =
    port.getItem(table, key(id, runId)).left.map(_.toString).flatMap {
      case None    => Right(None)
      case Some(i) =>
        val f = new ItemFields(i)
        (for {
          _ <- f.recordType(RecordType)
          r <- f.s("runId").flatMap(ItemFields.id(RunId, _))
          _ <- f.key(key(id, r))
          entry <-
            for {
              snapshot <- f.s("snapshot")
              schema <- f.s("schemaRevision")
              policy <- f.s("policyRevision")
              rel <- f.s("relativeKey")
              sum <- f.s("contentChecksum")
              bytes <- f.n("byteLength")
              count <- f.n("recordCount")
              mk <- f.s("manifestRelativeKey")
              ms <- f.s("manifestChecksum")
            } yield ArtifactRegistryEntry(
              id,
              r,
              snapshot,
              schema,
              policy,
              rel,
              sum,
              bytes,
              count,
              mk,
              ms
            )
          _ <- f.contentHash(entry.contentHash)
        } yield entry).map(Some(_))
    }
}
