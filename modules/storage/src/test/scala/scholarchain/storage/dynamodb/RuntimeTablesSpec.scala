package scholarchain.storage.dynamodb

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.s3.*

class RuntimeTablesSpec extends AnyFunSuite {

  private val names = TestSupport.tableNames

  private def golden(name: String, item: Item): Option[String] =
    TestSupport.goldenMismatch("phase7a/golden/dynamodb/" + name, item.pretty)

  private def only(tables: InMemoryTables, table: String): Item = {
    val items = tables.items(table)
    assert(items.size == 1)
    items.head
  }

  // ---- EntityLinkCache -----------------------------------------------------------------------

  private val acceptedEntry = EntityLinkEntry.fromAuthorship(F.authorships.head).toOption.get
  private val unresolvedEntry = EntityLinkEntry.fromAuthorship(F.unresolvedAuthorship).toOption.get

  private def linkCache(tables: InMemoryTables) = {
    val t = TestSupport.timing()
    new EntityLinkCacheStore(tables, names, t.retrier, t.clock)
  }

  test("EntityLinkCache: golden items for an accepted and an unresolved mention") {
    val tables = TestSupport.freshTables()
    val cache = linkCache(tables)
    val mismatches = Vector(
      golden(
        "entity-link-cache.item.json",
        cache.item(acceptedEntry, TestSupport.FixedStartMillis)
      ),
      golden(
        "entity-link-cache-unresolved.item.json",
        cache.item(unresolvedEntry, TestSupport.FixedStartMillis)
      )
    ).flatten
    assert(mismatches.isEmpty, mismatches.mkString("\n"))
  }

  test("EntityLinkCache: create, identical replay, conflict, and the policy revision in the key") {
    val tables = TestSupport.freshTables()
    assert(linkCache(tables).put(acceptedEntry).outcome == ItemOutcome.Created)
    assert(linkCache(tables).put(acceptedEntry).outcome == ItemOutcome.Unchanged)
    // A later run reaching the same decision under the same policy is an identical replay.
    val laterRun = RunId.format(Array.fill[Byte](16)(1)).toOption.get
    assert(
      linkCache(tables).put(acceptedEntry.copy(runId = laterRun)).outcome == ItemOutcome.Unchanged
    )
    val conflict = linkCache(tables).put(acceptedEntry.copy(confidence = Some(0.5)))
    assert(conflict.outcome.asInstanceOf[ItemOutcome.Rejected].reason.startsWith("conflict:"))
    assert(
      linkCache(tables).get(acceptedEntry.mentionId, F.ResolutionPolicy) == Right(
        Some(acceptedEntry)
      )
    )
    val newPolicy =
      acceptedEntry.copy(policyVersion = "synthetic-resolution-policy-v2", confidence = Some(0.5))
    assert(linkCache(tables).put(newPolicy).outcome == ItemOutcome.Created)
    assert(tables.items(names(LogicalTable.EntityLinkCache)).size == 2)
  }

  test(
    "EntityLinkCache: an unresolved mention is cached without identity; ACCEPTED needs a researcher"
  ) {
    val tables = TestSupport.freshTables()
    assert(linkCache(tables).put(unresolvedEntry).outcome == ItemOutcome.Created)
    val read =
      linkCache(tables).get(unresolvedEntry.mentionId, F.ResolutionPolicy).toOption.flatten.get
    assert(read.researcherId.isEmpty && read.outcome == MatchOutcome.Unresolved)
    val bad = unresolvedEntry.copy(outcome = MatchOutcome.Accepted)
    assert(linkCache(tables).put(bad).outcome.isInstanceOf[ItemOutcome.Rejected])
    val noPolicy = EntityLinkEntry.fromAuthorship(
      AuthorshipRecord
        .create(
          F.unresolvedAuthorship.workId,
          F.unresolvedAuthorship.mentionId,
          2,
          Some(2021),
          None,
          None,
          None,
          F.unresolvedAuthorship.provenance
        )
        .toOption
        .get
    )
    assert(noPolicy.left.toOption.get.contains("no resolution"))
  }

  test("EntityLinkCache: a tampered item is not served") {
    val tables = TestSupport.freshTables()
    val cache = linkCache(tables)
    cache.put(acceptedEntry)
    val table = names(LogicalTable.EntityLinkCache)
    tables.replaceOutOfBand(table, only(tables, table).updated("outcome", AttrValue.S("REJECTED")))
    assert(cache.get(acceptedEntry.mentionId, F.ResolutionPolicy).isLeft)
  }

  // ---- QuerySession --------------------------------------------------------------------------

  private val session = QuerySession(
    F.queryId,
    ContentHash.ofText("Synthetic question about Synthetic Author Alpha?"),
    F.ConfigVersion,
    F.PromptVersion,
    F.ModelVersion,
    F.FusionPolicy
  )
  private val TtlSeconds = 3600L

  private def sessions(tables: InMemoryTables) = {
    val t = TestSupport.timing()
    (new QuerySessionStore(tables, names, t.retrier, t.clock, TtlSeconds), t.clock)
  }

  test("QuerySession: golden item with a numeric epoch-seconds TTL") {
    val tables = TestSupport.freshTables()
    val (store, _) = sessions(tables)
    val item = store.item(session, TestSupport.FixedStartMillis)
    assert(
      item.get("expiresAt").contains(AttrValue.n(TestSupport.FixedStartMillis / 1000 + TtlSeconds))
    )
    golden("query-session.item.json", item).foreach(fail(_))
  }

  test("QuerySession: create, identical replay, and conflicting versions") {
    val tables = TestSupport.freshTables()
    assert(sessions(tables)._1.create(session).outcome == ItemOutcome.Created)
    assert(sessions(tables)._1.create(session).outcome == ItemOutcome.Unchanged)
    val conflict = sessions(tables)._1.create(session.copy(promptVersion = "synthetic-prompt-v2"))
    assert(conflict.outcome.isInstanceOf[ItemOutcome.Rejected])
    assert(sessions(tables)._1.get(F.queryId).toOption.flatten.map(_.session).contains(session))
  }

  test("QuerySession: an expired session is not served even though the item still exists") {
    val tables = TestSupport.freshTables()
    val (store, clock) = sessions(tables)
    store.create(session)
    clock.advance(TtlSeconds * 1000L - 1000L)
    assert(store.get(F.queryId).toOption.flatten.isDefined)
    clock.advance(1000L)
    assert(store.get(F.queryId) == Right(None))
    assert(tables.items(names(LogicalTable.QuerySession)).size == 1)
    assert(
      store.markAnswered(F.queryId, F.bundle.bundleId).outcome.isInstanceOf[ItemOutcome.Rejected]
    )
  }

  test("QuerySession: re-creating an expired, undeleted session is Rejected and keeps the item") {
    val tables = TestSupport.freshTables()
    val (store, clock) = sessions(tables)
    assert(store.create(session).outcome == ItemOutcome.Created)
    val stored = only(tables, names(LogicalTable.QuerySession))
    clock.advance(TtlSeconds * 1000L - 1000L)
    assert(store.create(session).outcome == ItemOutcome.Unchanged, "before expiry: a replay")
    clock.advance(1000L)
    val again = store.create(session)
    assert(again.outcome.isInstanceOf[ItemOutcome.Rejected], again)
    assert(again.outcome.toString.contains("has expired"))
    assert(store.get(F.queryId) == Right(None))
    assert(only(tables, names(LogicalTable.QuerySession)) == stored, "the expired item is kept")
    val other = store.create(session.copy(promptVersion = "synthetic-prompt-v2"))
    assert(other.outcome.isInstanceOf[ItemOutcome.Rejected])
  }

  test(
    "QuerySession: OPEN -> ANSWERED is compare-and-set; the same bundle replays, another is rejected"
  ) {
    val tables = TestSupport.freshTables()
    val (store, _) = sessions(tables)
    store.create(session)
    assert(store.markAnswered(F.queryId, F.bundle.bundleId).outcome == ItemOutcome.Created)
    assert(store.markAnswered(F.queryId, F.bundle.bundleId).outcome == ItemOutcome.Unchanged)
    val other = EvidenceBundleId.parse("evb1:" + "0" * 32).toOption.get
    assert(store.markAnswered(F.queryId, other).outcome.isInstanceOf[ItemOutcome.Rejected])
    val view = store.get(F.queryId).toOption.flatten.get
    assert(view.state == "ANSWERED" && view.answerBundleId.contains(F.bundle.bundleId))
  }

  test("QuerySession: the TTL must be positive") {
    val t = TestSupport.timing()
    assertThrows[IllegalArgumentException](
      new QuerySessionStore(TestSupport.freshTables(), names, t.retrier, t.clock, 0L)
    )
  }

  // ---- EvidenceBundle ------------------------------------------------------------------------

  private def bundles(tables: InMemoryTables) = {
    val t = TestSupport.timing()
    new EvidenceBundleStore(tables, names, t.retrier, t.clock)
  }

  test("EvidenceBundle: golden item holding the exact core record") {
    val item = bundles(TestSupport.freshTables()).item(F.bundle, TestSupport.FixedStartMillis)
    assert(item.string("record").contains(EvidenceBundle.write(F.bundle)))
    golden("evidence-bundle.item.json", item).foreach(fail(_))
  }

  test("EvidenceBundle: create, identical replay, conflict, decode, and bounded listing") {
    val tables = TestSupport.freshTables()
    assert(bundles(tables).put(F.bundle).outcome == ItemOutcome.Created)
    assert(bundles(tables).put(F.bundle).outcome == ItemOutcome.Unchanged)
    val otherRun = RunId.format(Array.fill[Byte](16)(2)).toOption.get
    val p = F.bundle.provenance
    val changed = EvidenceBundle
      .create(
        F.bundle.bundleId,
        F.bundle.queryId,
        F.bundle.researcherIds,
        F.bundle.deterministicEvidenceIds,
        F.bundle.semanticEvidenceIds,
        F.bundle.window,
        None,
        Provenance
          .create(
            p.producer,
            p.sources,
            None,
            otherRun,
            p.policyVersion,
            p.modelVersion,
            p.promptVersion,
            None
          )
          .toOption
          .get
      )
      .toOption
      .get
    assert(bundles(tables).put(changed).outcome.isInstanceOf[ItemOutcome.Rejected])
    assert(bundles(tables).get(F.queryId, F.bundle.bundleId) == Right(Some(F.bundle)))
    assert(bundles(tables).bundlesOf(F.queryId, 10) == Right(Vector(F.bundle.bundleId.value)))
    assert(bundles(tables).bundlesOf(F.queryId, 0).isLeft)
  }

  // ---- ArtifactRegistry ----------------------------------------------------------------------

  private def published(): PublishedRun = {
    val store = new InMemoryObjectStore
    new S3RunPublisher(store, TestSupport.zones, TestSupport.timing().retrier).publish(F.plan())
    new S3RunReader(store, TestSupport.zones).open(F.runId).toOption.get
  }

  private def registry(tables: InMemoryTables) = {
    val t = TestSupport.timing()
    new ArtifactRegistryStore(tables, names, t.retrier, t.clock)
  }

  test("ArtifactRegistry: golden item for the coauthor-edges artifact of the fixture run") {
    val entries = ArtifactRegistryEntry.fromPublishedRun(published()).toOption.get
    val edges = entries.find(_.artifactId == F.coauthorEdgesArtifact).get
    golden(
      "artifact-registry.item.json",
      registry(TestSupport.freshTables()).item(edges, TestSupport.FixedStartMillis)
    )
      .foreach(fail(_))
  }

  test(
    "ArtifactRegistry: registering a published run, replay, conflict, and versions per artifact"
  ) {
    val tables = TestSupport.freshTables()
    val run = published()
    assert(
      WriteCounts.of(registry(tables).registerRun(run).toOption.get) == WriteCounts(6, 0, 0, 0, 0)
    )
    assert(
      WriteCounts.of(registry(tables).registerRun(run).toOption.get) == WriteCounts(0, 6, 0, 0, 0)
    )
    val entry = ArtifactRegistryEntry.fromPublishedRun(run).toOption.get.head
    assert(
      registry(tables)
        .register(entry.copy(recordCount = 99))
        .outcome
        .isInstanceOf[ItemOutcome.Rejected]
    )
    assert(registry(tables).get(entry.artifactId, entry.runId) == Right(Some(entry)))

    val secondRun = RunId.format(Array.fill[Byte](16)(3)).toOption.get
    assert(registry(tables).register(entry.copy(runId = secondRun)).outcome == ItemOutcome.Created)
    val versions = registry(tables).versions(entry.artifactId, 10).toOption.get
    assert(versions.toSet == Set(F.runId.value, secondRun.value))
  }

  test("only QuerySession items carry a TTL attribute") {
    val tables = TestSupport.freshTables()
    val t = TestSupport.timing()
    linkCache(tables).put(acceptedEntry)
    sessions(tables)._1.create(session)
    bundles(tables).put(F.bundle)
    registry(tables).registerRun(published())
    new RunLedgerStore(tables, names, t.retrier, t.clock)
      .create(
        RunLedgerEntry(
          F.runId,
          F.Snapshot,
          F.SchemaRevision,
          F.ResolutionPolicy,
          None,
          None,
          F.window,
          ContentHash.ofText("p"),
          Vector(StoreKind.S3)
        )
      )
    val withTtl = LogicalTable.values.toVector.filter(lt =>
      tables.items(names(lt)).exists(_.get("expiresAt").isDefined)
    )
    assert(withTtl == Vector(LogicalTable.QuerySession))
    assert(LogicalTable.values.forall(lt => tables.items(names(lt)).nonEmpty))
  }
}
