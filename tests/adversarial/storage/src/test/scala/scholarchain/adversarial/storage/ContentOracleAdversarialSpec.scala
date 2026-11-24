package scholarchain.adversarial.storage

import java.nio.charset.StandardCharsets
import java.util.Locale

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

import AdversarialStorageSupport.*

// Work order T2 (Phase 7A), Part B: independent oracles for storage content invariants that were
// checked only against golden files the storage code generated, or only for replay stability.
//
// Every expected value is derived by hand from the STORAGE.md text and the inputs built here, or
// computed with core (StableIds, IdHash, PairOrder, EvidenceBundle.write). None comes from a
// storage serializer, key builder or hash. Stored bytes are read back from the fake backends and
// decoded with core WireJson or a hand CSV split, never with a storage decoder. Property NAMES of
// domain fields (for example `displayName`, `title`) follow the reviewed goldens; their VALUES are
// derived independently. Owner of any production defect these expose: storage-engineer.
class ContentOracleAdversarialSpec extends AnyFunSuite {

  // ---- independent helpers ----------------------------------------------------------------------

  /** `sha256:` plus lowercase hex of the exact bytes, through core only. */
  private def sha(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))
  private def sha(c: ByteContent): String = sha(c.toArray)
  private def utf8Bytes(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)
  private def text(c: ByteContent): String = new String(c.toArray, StandardCharsets.UTF_8)

  private def stored(objects: InMemoryObjectStore, key: String): ByteContent =
    objects.snapshot
      .find(_._1 == ObjectRef(Bucket, key))
      .map(_._2)
      .getOrElse(fail("no object " + key + " among " + objects.snapshot.map(_._1.key)))

  private def json(c: ByteContent): WireValue = ok(WireJson.parse(text(c)))

  private def at(v: WireValue, name: String): WireValue = v match {
    case WireValue.WObject(fields) =>
      fields.find(_._1 == name).map(_._2).getOrElse(fail("no field " + name + " in " + v))
    case other => fail("not an object: " + other)
  }

  private def str(v: WireValue, name: String): String = at(v, name) match {
    case WireValue.WString(s) => s
    case other                => fail(name + " is not a string: " + other)
  }

  private def num(v: WireValue, name: String): String = at(v, name) match {
    case WireValue.WNumber(t) => t
    case other                => fail(name + " is not a number: " + other)
  }

  private def arr(v: WireValue, name: String): Vector[WireValue] = at(v, name) match {
    case WireValue.WArray(items) => items
    case other                   => fail(name + " is not an array: " + other)
  }

  // ---- ordinary S3: object keys, manifest and completion pointer --------------------------------

  private val WorksText = "{\"w\":1}\n{\"w\":2}\n"
  private val EdgesText = "{\"e\":1}\n"

  // STORAGE.md "Keys and identity": <name>/schema=<schemaRevision>/run=<runId>/<fileName>, and
  // runs/run=<runId>/manifest.json and runs/run=<runId>/_COMPLETE.json in the reports zone. The
  // fake zone prefixes are "adv-<zone>" (AdversarialStorageSupport.zones).
  private def worksRel(r: RunId) =
    "works/schema=" + SchemaRevision + "/run=" + r.value + "/part-00000.jsonl"
  private def edgesRel(r: RunId) =
    "edges/window=2020-2022/schema=" + SchemaRevision + "/run=" + r.value + "/part-00000.jsonl"
  private def manifestRel(r: RunId) = "runs/run=" + r.value + "/manifest.json"
  private def completionRel(r: RunId) = "runs/run=" + r.value + "/_COMPLETE.json"

  private def publishedS3(r: RunId): InMemoryObjectStore = {
    val objects = new InMemoryObjectStore()
    assert(
      new S3RunPublisher(objects, zones, timing().retrier).publish(twoArtifactPlan(r)).published
    )
    objects
  }

  private val s3Run = runId("oracle-s3")

  test("S3: a published run holds exactly the documented keys, each with the plan's bytes") {
    val objects = publishedS3(s3Run)
    assert(
      objects.snapshot.map(_._1.key).toSet == Set(
        "adv-curated/" + worksRel(s3Run),
        "adv-graph/" + edgesRel(s3Run),
        "adv-reports/" + manifestRel(s3Run),
        "adv-reports/" + completionRel(s3Run)
      )
    )
    assert(text(stored(objects, "adv-curated/" + worksRel(s3Run))) == WorksText)
    assert(text(stored(objects, "adv-graph/" + edgesRel(s3Run))) == EdgesText)
  }

  test("S3: every manifest entry pins its artifact's key, checksum, length and count") {
    val objects = publishedS3(s3Run)
    val m = json(stored(objects, "adv-reports/" + manifestRel(s3Run)))
    assert(str(m, "schemaVersion") == "storage-run-manifest-v1")
    assert(str(m, "runId") == s3Run.value)
    assert(str(m, "snapshot") == Snapshot)
    assert(str(m, "schemaRevision") == SchemaRevision)
    assert(str(m, "policyRevision") == PolicyRevision)
    assert(num(at(m, "window"), "startYear") == "2020" && num(at(m, "window"), "endYear") == "2022")

    val entries = arr(m, "artifacts").map(e => str(e, "artifactName") -> e).toMap
    assert(entries.keySet == Set("works", "edges/window=2020-2022"))
    val worksHash = sha(utf8Bytes(WorksText))

    val works = entries("works")
    assert(str(works, "zone") == "curated")
    assert(str(works, "fileName") == "part-00000.jsonl")
    assert(str(works, "relativeKey") == worksRel(s3Run))
    assert(str(works, "schemaRevision") == SchemaRevision)
    assert(str(works, "contentChecksum") == worksHash)
    assert(sha(stored(objects, "adv-curated/" + worksRel(s3Run))) == worksHash)
    assert(num(works, "byteLength") == utf8Bytes(WorksText).length.toString)
    assert(num(works, "recordCount") == "2")
    assert(arr(works, "sourceRefs") == Vector(WireValue.WString("dblp:adv/work-1")))
    assert(arr(works, "evidenceRefs").isEmpty)

    val edges = entries("edges/window=2020-2022")
    assert(str(edges, "zone") == "graph")
    assert(str(edges, "relativeKey") == edgesRel(s3Run))
    assert(str(edges, "contentChecksum") == sha(utf8Bytes(EdgesText)))
    assert(num(edges, "byteLength") == utf8Bytes(EdgesText).length.toString)
    assert(num(edges, "recordCount") == "1")
    // The edges artifact cites the works artifact: the reference pins the cited bytes.
    val refs = arr(edges, "evidenceRefs")
    assert(refs.size == 1, refs)
    assert(str(refs.head, "zone") == "curated")
    assert(str(refs.head, "relativeKey") == worksRel(s3Run))
    assert(str(refs.head, "contentChecksum") == worksHash)
  }

  test(
    "S3: the completion pointer pins the stored manifest bytes, its key and the artifact count"
  ) {
    val objects = publishedS3(s3Run)
    val manifestBytes = stored(objects, "adv-reports/" + manifestRel(s3Run))
    val p = json(stored(objects, "adv-reports/" + completionRel(s3Run)))
    assert(str(p, "schemaVersion") == "storage-completion-pointer-v1")
    assert(str(p, "runId") == s3Run.value)
    assert(str(p, "manifestRelativeKey") == manifestRel(s3Run))
    assert(str(p, "manifestChecksum") == sha(manifestBytes))
    assert(num(p, "artifactCount") == "2")
  }

  // ---- DynamoDB: PK/SK of the five tables and pinned attributes ---------------------------------

  private final class Tables {
    val time: Timing = timing()
    val backend: InMemoryTables = tables()
    def items(t: LogicalTable): Vector[Item] = backend.items(tableNames(t))
    def keys(t: LogicalTable): Set[(String, String)] =
      items(t)
        .map(i => (i.string("pk").getOrElse("<none>"), i.string("sk").getOrElse("<none>")))
        .toSet
    def byPk(t: LogicalTable): Map[String, Item] =
      items(t).map(i => i.string("pk").getOrElse("<none>") -> i).toMap
  }

  private val dynRun = runId("oracle-dynamo")
  private val queryId = ok(QueryId.parse("qry-adv0orc01"))

  private def bundle(q: QueryId): EvidenceBundle = {
    val evidence = ok(
      StableIds.evidenceId(
        EvidenceType.GraphEdge,
        "ce1:" + hex32("oracle-ev"),
        "adv-payload",
        Some(dynRun),
        None
      )
    )
    val provenance = ok(
      Provenance.create(
        "adv-producer",
        Vector(ok(SourceRef.create(SourceType.Dblp, Snapshot, "adv/work-1"))),
        None,
        dynRun,
        Some(PolicyRevision),
        Some("adv-model-v1"),
        Some("adv-prompt-v1"),
        None
      )
    )
    ok(
      EvidenceBundle.create(
        ok(StableIds.evidenceBundleId(q, Vector(evidence))),
        q,
        Vector(researcher("oracle-bundle")),
        Vector(evidence),
        Vector.empty,
        Some(window(2020, 2022)),
        None,
        provenance
      )
    )
  }

  test("DynamoDB: pk and sk of all five tables compose core IDs exactly as STORAGE.md states") {
    val t = new Tables
    val ledger = new RunLedgerStore(t.backend, tableNames, t.time.retrier, t.time.clock)
    assert(ledger.create(ledgerEntry(dynRun)).forall(_.outcome == ItemOutcome.Created))
    // STORAGE.md "RunLedger": RUN#<runId> / LEDGER, and RUN#<runId> / STAGE#<S3|NEPTUNE|DYNAMODB|S3_VECTORS>.
    assert(
      t.keys(LogicalTable.RunLedger) ==
        Set("LEDGER", "STAGE#S3", "STAGE#NEPTUNE", "STAGE#DYNAMODB", "STAGE#S3_VECTORS")
          .map(sk => ("RUN#" + dynRun.value, sk))
    )

    // STORAGE.md "EntityLinkCache": MENTION#<mentionId> / POLICY#<policyVersion>.
    val links = new EntityLinkCacheStore(t.backend, tableNames, t.time.retrier, t.time.clock)
    val m1 = ok(MentionId.parse("mnt1:" + hex32("oracle-m1")))
    val m2 = ok(MentionId.parse("mnt1:" + hex32("oracle-m2")))
    val alpha = researcher("oracle-alpha")
    assert(
      links
        .put(
          EntityLinkEntry(
            m1,
            work(1),
            PolicyRevision,
            MatchOutcome.Accepted,
            Some(alpha),
            None,
            dynRun
          )
        )
        .outcome == ItemOutcome.Created
    )
    assert(
      links
        .put(
          EntityLinkEntry(m2, work(2), PolicyRevision, MatchOutcome.Unresolved, None, None, dynRun)
        )
        .outcome == ItemOutcome.Created
    )
    assert(
      t.keys(LogicalTable.EntityLinkCache) == Set(
        ("MENTION#" + m1.value, "POLICY#" + PolicyRevision),
        ("MENTION#" + m2.value, "POLICY#" + PolicyRevision)
      )
    )

    // STORAGE.md "QuerySession": QUERY#<queryId> / SESSION.
    val sessions =
      new QuerySessionStore(t.backend, tableNames, t.time.retrier, t.time.clock, 3600L)
    val session = QuerySession(
      queryId,
      IdHash.textHash("oracle question"),
      "adv-config-v1",
      "adv-prompt-v1",
      "adv-model-v1",
      "adv-fusion-v1"
    )
    assert(sessions.create(session).outcome == ItemOutcome.Created)
    assert(t.keys(LogicalTable.QuerySession) == Set(("QUERY#" + queryId.value, "SESSION")))

    // STORAGE.md "EvidenceBundle": QUERY#<queryId> / BUNDLE#<bundleId>.
    val b = bundle(queryId)
    val bundles = new EvidenceBundleStore(t.backend, tableNames, t.time.retrier, t.time.clock)
    assert(bundles.put(b).outcome == ItemOutcome.Created)
    assert(
      t.keys(LogicalTable.EvidenceBundle) ==
        Set(("QUERY#" + queryId.value, "BUNDLE#" + b.bundleId.value))
    )

    // STORAGE.md "ArtifactRegistry": ARTIFACT#<zone>#<artifactName> / RUN#<runId>.
    val objects = publishedS3(dynRun)
    val published = ok(new S3RunReader(objects, zones).open(dynRun))
    val registry = new ArtifactRegistryStore(t.backend, tableNames, t.time.retrier, t.time.clock)
    assert(ok(registry.registerRun(published)).forall(_.outcome == ItemOutcome.Created))
    assert(
      t.keys(LogicalTable.ArtifactRegistry) == Set(
        ("ARTIFACT#curated#works", "RUN#" + dynRun.value),
        ("ARTIFACT#graph#edges/window=2020-2022", "RUN#" + dynRun.value)
      )
    )
  }

  test("DynamoDB: guarded and pinned attributes hold the independently derived values") {
    val t = new Tables
    val ledger = new RunLedgerStore(t.backend, tableNames, t.time.retrier, t.time.clock)
    val entry = ledgerEntry(dynRun)
    assert(ledger.create(entry).forall(_.outcome == ItemOutcome.Created))
    val ledgerItems = t.items(LogicalTable.RunLedger)
    val runItem = ledgerItems.find(_.string("sk").contains("LEDGER")).get
    assert(runItem.string("state") == Some("PLANNED"))
    assert(runItem.string("planHash") == Some(entry.planHash))
    assert(runItem.string("runId") == Some(dynRun.value))
    ledgerItems.filter(_.string("sk").exists(_.startsWith("STAGE#"))).foreach { s =>
      assert(s.string("state") == Some("PENDING"), s.keyText)
      assert(s.string("store") == s.string("sk").map(_.stripPrefix("STAGE#")), s.keyText)
    }

    // EntityLinkCache: researcherId is present exactly when the outcome is ACCEPTED.
    val links = new EntityLinkCacheStore(t.backend, tableNames, t.time.retrier, t.time.clock)
    val m1 = ok(MentionId.parse("mnt1:" + hex32("oracle-attr-m1")))
    val m2 = ok(MentionId.parse("mnt1:" + hex32("oracle-attr-m2")))
    val alpha = researcher("oracle-attr-alpha")
    links.put(
      EntityLinkEntry(m1, work(1), PolicyRevision, MatchOutcome.Accepted, Some(alpha), None, dynRun)
    )
    links.put(
      EntityLinkEntry(m2, work(2), PolicyRevision, MatchOutcome.Unresolved, None, None, dynRun)
    )
    val linkItems = t.byPk(LogicalTable.EntityLinkCache)
    val accepted = linkItems("MENTION#" + m1.value)
    assert(accepted.string("outcome") == Some("ACCEPTED"))
    assert(accepted.string("researcherId") == Some(alpha.value))
    assert(accepted.string("mentionId") == Some(m1.value))
    assert(accepted.string("workId") == Some(work(1).value))
    assert(accepted.string("policyVersion") == Some(PolicyRevision))
    assert(accepted.string("runId") == Some(dynRun.value))
    val unresolved = linkItems("MENTION#" + m2.value)
    assert(unresolved.string("outcome") == Some("UNRESOLVED"))
    assert(unresolved.string("researcherId").isEmpty, unresolved)

    // QuerySession: the question hash is stored, the question text is not, and a new session is OPEN.
    val sessions =
      new QuerySessionStore(t.backend, tableNames, t.time.retrier, t.time.clock, 3600L)
    val questionHash = IdHash.textHash("oracle question")
    sessions.create(
      QuerySession(
        queryId,
        questionHash,
        "adv-config-v1",
        "adv-prompt-v1",
        "adv-model-v1",
        "adv-fusion-v1"
      )
    )
    val sessionItem = t.items(LogicalTable.QuerySession).head
    assert(sessionItem.string("questionHash") == Some(questionHash))
    assert(sessionItem.string("state") == Some("OPEN"))
    assert(!sessionItem.attributes.values.exists(_ == AttrValue.S("oracle question")))

    // EvidenceBundle: the record is core's exact text and contentHash is the SHA-256 of that text.
    val b = bundle(queryId)
    new EvidenceBundleStore(t.backend, tableNames, t.time.retrier, t.time.clock).put(b)
    val bundleItem = t.items(LogicalTable.EvidenceBundle).head
    val record = EvidenceBundle.write(b)
    assert(bundleItem.string("record") == Some(record))
    assert(bundleItem.string("contentHash") == Some(IdHash.textHash(record)))
    assert(bundleItem.string("bundleId") == Some(b.bundleId.value))
    assert(bundleItem.string("runId") == Some(dynRun.value))

    // ArtifactRegistry: each entry pins the object key, its checksum, length and count, and the
    // manifest key and checksum, all of a run opened through its completion pointer.
    val objects = publishedS3(dynRun)
    val manifestHash = sha(stored(objects, "adv-reports/" + manifestRel(dynRun)))
    val published = ok(new S3RunReader(objects, zones).open(dynRun))
    new ArtifactRegistryStore(t.backend, tableNames, t.time.retrier, t.time.clock)
      .registerRun(published)
    val reg = t.byPk(LogicalTable.ArtifactRegistry)("ARTIFACT#curated#works")
    assert(reg.string("zone") == Some("curated"))
    assert(reg.string("artifactName") == Some("works"))
    assert(reg.string("runId") == Some(dynRun.value))
    assert(reg.string("snapshot") == Some(Snapshot))
    assert(reg.string("schemaRevision") == Some(SchemaRevision))
    assert(reg.string("policyRevision") == Some(PolicyRevision))
    assert(reg.string("relativeKey") == Some(worksRel(dynRun)))
    assert(reg.string("contentChecksum") == Some(sha(utf8Bytes(WorksText))))
    assert(reg.get("byteLength") == Some(AttrValue.n(utf8Bytes(WorksText).length.toLong)))
    assert(reg.get("recordCount") == Some(AttrValue.n(2L)))
    assert(reg.string("manifestRelativeKey") == Some(manifestRel(dynRun)))
    assert(reg.string("manifestChecksum") == Some(manifestHash))
  }

  // ---- S3 Vectors: one stored record, every metadata value ---------------------------------------

  test("S3 Vectors: a stored record's data and every metadata value follow from its document") {
    val VectorBucket = "adv-vector-bucket"
    val objects = new InMemoryObjectStore()
    val store = new InMemoryVectorStore(IndexMode.Classic)
    val loader = new VectorLoader(store, objects, zones, VectorBucket, timing().retrier)
    val pin = EmbeddingPin("adv-embedding-model-v1", "adv-embedding-config-v1")
    val spec = VectorIndexSpec(
      VectorIndexKind.ResearcherProfile,
      IndexDefinition(
        "researcher-profile-v1",
        VectorLimits.DataType,
        8,
        DistanceMetric.Cosine,
        MetadataSchema.NonFilterableKeys
      ),
      pin,
      IndexMode.Classic
    )
    val subject = researcher("oracle-vector")
    val docText = "oracle profile text"
    val embedding = Vector(0.5, -0.25, 0.125, 1.0, -1.0, 0.0625, 0.75, -0.5)
    val chunkId = chunk("oracle-vector-chunk")
    val docRun = runId("oracle-vector-run")
    val doc = VectorDocument(
      VectorIndexKind.ResearcherProfile,
      Vector(subject.value),
      window(2020, 2022),
      0,
      chunkId,
      docText,
      SourceType.Dblp,
      Map("researcherId" -> MetaValue.Str(subject.value)),
      docRun,
      embedding
    )
    // WO-7C-4: the consume-only loader needs the index and binding v2 provisioned (test-side, raw).
    AdversarialProvisioning.provision(store, objects, zones, VectorBucket, spec)
    assert(loader.load(spec, Vector(doc)).vectors.map(_.outcome) == Vector(ItemOutcome.Created))
    val records = store.vectorsOf(VectorBucket, "researcher-profile-v1")
    assert(records.size == 1)
    val r = records.head

    // Exactly representable values, so float32 conversion is exact.
    assert(r.data == Vector(0.5f, -0.25f, 0.125f, 1.0f, -1.0f, 0.0625f, 0.75f, -0.5f))

    // STORAGE.md "Keys, metadata and text": text at semantic-text/<documentType>/sha256=<hex>.txt
    // in the semantic-context zone; textHash equals that object's checksum; runId is the
    // document's (load) run; the seven non-filterable keys plus the filterable common keys and
    // the index's references.
    val hex = IdHash.hex(IdHash.sha256(utf8Bytes(docText)))
    val textKey = "adv-semantic-context/semantic-text/researcher-profile/sha256=" + hex + ".txt"
    val expected: Map[String, MetaValue] = Map(
      "researcherId" -> MetaValue.Str(subject.value),
      "documentType" -> MetaValue.Str("researcher-profile"),
      "sourceDataset" -> MetaValue.Str("DBLP"),
      "windowStartYear" -> MetaValue.num(2020L),
      "windowEndYear" -> MetaValue.num(2022L),
      "chunkId" -> MetaValue.Str(chunkId.value),
      "embeddingModel" -> MetaValue.Str("adv-embedding-model-v1"),
      "embeddingConfigRevision" -> MetaValue.Str("adv-embedding-config-v1"),
      "metadataSchema" -> MetaValue.Str("storage-vector-metadata-v1"),
      "runId" -> MetaValue.Str(docRun.value),
      "textHash" -> MetaValue.Str("sha256:" + hex),
      "textS3Uri" -> MetaValue.Str("s3://" + Bucket + "/" + textKey)
    )
    assert(r.metadata == expected)
    assert(text(stored(objects, textKey)) == docText)
  }

  // ---- Neptune: every load-file row and the load manifest, from core records ---------------------

  private object Oracle {
    val load: RunId = runId("oracle-neptune-load")
    val producer: RunId = runId("oracle-neptune-producer")
    val win: TimeWindow = window(2020, 2022)
    val Pointer = "scholarchain-artifact://graph/coauthor-supporting-works/window=2020-2022"

    def prov(recordId: String): Provenance =
      ok(
        Provenance.create(
          "adv-oracle-producer",
          Vector(ok(SourceRef.create(SourceType.Dblp, Snapshot, recordId))),
          None,
          producer,
          Some(PolicyRevision),
          None,
          None,
          None
        )
      )

    final case class Person(key: String, name: String) {
      val anchor: AnchorKey = ok(AnchorKey.create(SourceType.Dblp, key))
      val id: ResearcherId = StableIds.researcherIdFromAnchor(anchor)
    }
    val p: Person = Person("adv/oracle/pid/p", "Oracle Person P")
    val q: Person = Person("adv/oracle/pid/q", "Oracle Person Q")

    final case class W(recordId: String, title: String, year: Int, authors: Vector[Person]) {
      val id: WorkId = ok(StableIds.workId(SourceType.Dblp, recordId))
      def mention(i: Int): MentionId = ok(StableIds.mentionId(id, i, authors(i).name))
    }
    val w1: W = W("adv/oracle/work-1", "Oracle Work One", 2020, Vector(p, q))
    val w2: W = W("adv/oracle/work-2", "Oracle Work Two", 2022, Vector(q, p))
    val ws: Vector[W] = Vector(w1, w2)
    val positions: Vector[(W, Int)] = ws.flatMap(w => w.authors.indices.map(i => w -> i))

    val researchers: Vector[CanonicalResearcher] = Vector(p, q).map { x =>
      ok(
        CanonicalResearcher.create(
          x.id,
          x.name,
          Vector.empty,
          Vector.empty,
          IdentityBasis.SourceAuthorKey,
          Some(x.anchor),
          None,
          Vector.empty,
          prov(x.key)
        )
      )
    }

    val works: Vector[WorkRecord] = ws.map { w =>
      val mentions = w.authors.indices.toVector.map { i =>
        val a = w.authors(i)
        ok(
          AuthorMention.create(
            w.mention(i),
            w.id,
            i,
            a.name,
            a.name.toLowerCase(Locale.ROOT),
            None,
            Vector(a.key),
            Vector.empty,
            prov(w.recordId)
          )
        )
      }
      ok(
        WorkRecord.create(
          w.id,
          SourceType.Dblp,
          w.recordId,
          w.title,
          w.title.toLowerCase(Locale.ROOT),
          Some(w.year),
          None,
          None,
          None,
          None,
          Vector.empty,
          mentions,
          None,
          prov(w.recordId)
        )
      )
    }

    val authorships: Vector[AuthorshipRecord] = positions.map { case (w, i) =>
      ok(
        AuthorshipRecord.create(
          w.id,
          w.mention(i),
          i,
          Some(w.year),
          Some(w.authors(i).id),
          Some(MatchOutcome.Accepted),
          Some(0.9),
          prov(w.recordId)
        )
      )
    }

    val (a, b) = ok(PairOrder.canonicalizeIds(p.id, q.id))
    val edgeId: CoauthorEdgeId = ok(StableIds.coauthorEdgeId(a, b, win, PolicyRevision))
    val supporting: Vector[WorkId] =
      UnsignedUtf8.sorted(ws.map(_.id.value)).map(s => ok(WorkId.parse(s)))
    val edge: CoauthorEdge = ok(
      CoauthorEdge.create(
        edgeId,
        a,
        b,
        2020,
        2022,
        2L,
        2020,
        2022,
        supporting,
        Some(Pointer),
        None,
        PolicyRevision,
        prov(w1.recordId)
      )
    )

    val input: NeptuneLoadInput = NeptuneLoadInput(
      load,
      SourceType.Dblp,
      Snapshot,
      SchemaRevision,
      PolicyRevision,
      win,
      GraphLoadInput(
        researchers,
        works,
        authorships,
        Vector(edge),
        Vector(SupportingWorks(edgeId, supporting))
      ),
      ok(SuppliedGraphCounts.create(2, 2, 4, 0, 1, 0, Vector(edgeId -> 2L))),
      Vector.empty
    )

    // ---- expected rows, by hand from STORAGE.md "Represented model" -----------------------------

    def sev(recordId: String): String = ok(StableIds.sourceEvidenceDigest(Vector(recordId)))
    val snapshotNode: String = ok(StableIds.datasetSnapshotNodeId(SourceType.Dblp, Snapshot))
    def ge(c: EdgeClass, from: String, to: String, recordId: String): String =
      ok(StableIds.graphEdgeId(c, from, to, PolicyRevision, sev(recordId))).value

    private val runs = Map("producerRunId" -> producer.value, "runId" -> load.value)

    val expected: Map[String, Set[Map[String, String]]] = Map(
      "nodes-Researcher.csv" -> Vector(p, q).map { x =>
        runs ++ Map(
          ":ID" -> x.id.value,
          ":LABEL" -> "Researcher",
          "displayName" -> x.name,
          "identityBasis" -> "SOURCE_AUTHOR_KEY",
          "nodeId" -> x.id.value,
          "policyVersion" -> PolicyRevision,
          "snapshot" -> Snapshot,
          "sourceEvidence" -> sev(x.key)
        )
      }.toSet,
      "nodes-Work.csv" -> ws.map { w =>
        runs ++ Map(
          ":ID" -> w.id.value,
          ":LABEL" -> "Work",
          "nodeId" -> w.id.value,
          "snapshot" -> Snapshot,
          "source" -> "DBLP",
          "sourceRecordId" -> w.recordId,
          "title" -> w.title,
          "year" -> w.year.toString
        )
      }.toSet,
      "nodes-AuthorMention.csv" -> positions.map { case (w, i) =>
        runs ++ Map(
          ":ID" -> w.mention(i).value,
          ":LABEL" -> "AuthorMention",
          "nodeId" -> w.mention(i).value,
          "policyVersion" -> PolicyRevision,
          "position" -> i.toString,
          "rawName" -> w.authors(i).name,
          "resolution" -> "ACCEPTED",
          "sourceEvidence" -> sev(w.recordId),
          "workId" -> w.id.value
        )
      }.toSet,
      "nodes-DatasetSnapshot.csv" -> Set(
        Map(
          ":ID" -> snapshotNode,
          ":LABEL" -> "DatasetSnapshot",
          "nodeId" -> snapshotNode,
          "snapshot" -> Snapshot,
          "source" -> "DBLP"
        )
      ),
      "relationships-AUTHORED.csv" -> positions.map { case (w, i) =>
        val r = w.authors(i).id.value
        val id = ge(EdgeClass.Authored, r, w.id.value, w.recordId)
        runs ++ Map(
          ":ID" -> id,
          ":START_ID" -> r,
          ":END_ID" -> w.id.value,
          ":TYPE" -> "AUTHORED",
          "edgeId" -> id,
          "mentionId" -> w.mention(i).value,
          "policyVersion" -> PolicyRevision,
          "position" -> i.toString,
          "sourceEvidence" -> sev(w.recordId)
        )
      }.toSet,
      "relationships-RESOLVES_TO.csv" -> positions.map { case (w, i) =>
        val m = w.mention(i).value
        val r = w.authors(i).id.value
        val id = ge(EdgeClass.ResolvesTo, m, r, w.recordId)
        runs ++ Map(
          ":ID" -> id,
          ":START_ID" -> m,
          ":END_ID" -> r,
          ":TYPE" -> "RESOLVES_TO",
          "edgeId" -> id,
          "policyVersion" -> PolicyRevision,
          "sourceEvidence" -> sev(w.recordId),
          "workId" -> w.id.value
        )
      }.toSet,
      "relationships-DERIVED_FROM.csv" -> ws.map { w =>
        val id = ge(EdgeClass.DerivedFrom, w.id.value, snapshotNode, w.recordId)
        Map(
          ":ID" -> id,
          ":START_ID" -> w.id.value,
          ":END_ID" -> snapshotNode,
          ":TYPE" -> "DERIVED_FROM",
          "edgeId" -> id,
          "policyVersion" -> PolicyRevision,
          "runId" -> load.value,
          "sourceEvidence" -> sev(w.recordId)
        )
      }.toSet,
      "relationships-COAUTHORED_WITH.csv" -> Set(
        runs ++ Map(
          ":ID" -> edgeId.value,
          ":START_ID" -> a.value,
          ":END_ID" -> b.value,
          ":TYPE" -> "COAUTHORED_WITH",
          "edgeId" -> edgeId.value,
          "firstCollaborationYear" -> "2020",
          "jointPublicationCount" -> "2",
          "lastCollaborationYear" -> "2022",
          "policyVersion" -> PolicyRevision,
          "sourceEvidence" -> edgeId.value,
          "supportingWorksPointer" -> Pointer,
          "windowEndYear" -> "2022",
          "windowStartYear" -> "2020"
        )
      )
    )
  }

  /** A hand split of an RFC 4180 file whose fields need no quoting (checked). */
  private def csvRows(fileText: String): Vector[Map[String, String]] = {
    assert(fileText.endsWith("\r\n") && !fileText.contains("\""), "oracle rows need no quoting")
    val lines = fileText.stripSuffix("\r\n").split("\r\n", -1).toVector
    val names = lines.head
      .split(",", -1)
      .toVector
      .map(h => if (h.startsWith(":")) h else h.takeWhile(_ != ':'))
    lines.tail.map { l =>
      val fields = l.split(",", -1).toVector
      assert(fields.size == names.size, l)
      names.zip(fields).toMap
    }
  }

  private def loadedOracle(): InMemoryObjectStore = {
    val objects = new InMemoryObjectStore()
    val neptune = new InMemoryNeptune(objects)
    val report =
      new NeptuneGraphLoader(objects, zones, neptune, neptune, timing().retrier).load(Oracle.input)
    assert(report.loaded, report.state)
    objects
  }

  // STORAGE.md "Load files": neptune-load/csv/schema=<schemaRevision>/run=<runId>/<fileName> and
  // neptune-load/manifest/schema=<schemaRevision>/run=<runId>/load-manifest.json, graph zone.
  private val csvPrefix =
    "neptune-load/csv/schema=" + SchemaRevision + "/run=" + Oracle.load.value + "/"
  private val loadManifestKey =
    "adv-graph/neptune-load/manifest/schema=" + SchemaRevision + "/run=" + Oracle.load.value +
      "/load-manifest.json"

  test("Neptune: every staged row equals the row derived from the core records and STORAGE.md") {
    val objects = loadedOracle()
    val staged = objects.snapshot.map(_._1.key).filter(_.startsWith("adv-graph/" + csvPrefix))
    assert(
      staged.map(_.stripPrefix("adv-graph/" + csvPrefix)).toSet == Oracle.expected.keySet,
      staged
    )
    Oracle.expected.foreach { case (fileName, rows) =>
      val actual = csvRows(text(stored(objects, "adv-graph/" + csvPrefix + fileName)))
      assert(actual.size == rows.size, fileName)
      val missing = rows -- actual.toSet
      val unexpected = actual.toSet -- rows
      assert(
        missing.isEmpty && unexpected.isEmpty,
        fileName + "\nexpected, not found: " + missing + "\nfound, not expected: " + unexpected
      )
    }
  }

  test("Neptune: the load manifest pins every staged file's bytes, length and row count") {
    val objects = loadedOracle()
    val m = json(stored(objects, loadManifestKey))
    assert(str(m, "schemaVersion") == "storage-neptune-load-manifest-v1")
    assert(str(m, "runId") == Oracle.load.value)
    assert(str(m, "snapshot") == Snapshot)
    assert(str(m, "schemaRevision") == SchemaRevision)
    assert(str(m, "policyRevision") == PolicyRevision)
    assert(num(at(m, "window"), "startYear") == "2020" && num(at(m, "window"), "endYear") == "2022")
    // Nodes: 2 researchers, 2 works, 4 mentions, 1 snapshot. Relationships: 4 AUTHORED,
    // 4 RESOLVES_TO, 2 DERIVED_FROM, 1 COAUTHORED_WITH.
    assert(num(m, "nodeCount") == "9")
    assert(num(m, "relationshipCount") == "11")

    val files = arr(m, "files")
    assert(files.map(f => str(f, "fileName")).toSet == Oracle.expected.keySet)
    files.foreach { f =>
      val name = str(f, "fileName")
      val bytes = stored(objects, "adv-graph/" + csvPrefix + name)
      assert(str(f, "relativeKey") == csvPrefix + name, name)
      assert(str(f, "contentChecksum") == sha(bytes), name)
      assert(num(f, "byteLength") == bytes.size.toString, name)
      assert(num(f, "rowCount") == Oracle.expected(name).size.toString, name)
    }
  }

  // ---- Neptune: header types and typed values of every staged file (T1, Phase 7B, R3-6) ---------
  //
  // R3-6 (phase-7a records 025 and 028): the row oracle above drops each header's `:Type`, so
  // property types were not checked independently. This section checks them.
  //
  // Sources of every expectation, all hand-written below:
  //  - Format rules: phase-7b record 003, quoting the AWS openCypher CSV page (system columns,
  //    `name:Type` headers, the type list and the Int and Long ranges, no space, comma, CR or LF
  //    in a header, each system column once and case-sensitive, RFC 4180).
  //  - Types: core field types. TimeWindow(startYear: Int, endYear: Int) (Values.scala:45);
  //    CoauthorEdge jointPublicationCount: Long, firstCollaborationYear and lastCollaborationYear:
  //    Int (GraphRecords.scala:24-26, encoded Enc.long and Enc.int at :148-150); WorkRecord
  //    year: Option[Int] (SourceRecords.scala:251, always Some here); AuthorMention position: Int,
  //    not negative (SourceRecords.scala:135, :177); AuthorshipRecord position: Int
  //    (SourceRecords.scala:601). Every ID, name, title, version, digest, outcome and pointer is
  //    text in core, so String.
  //  - Property lists, required values and the used type set: STORAGE.md "Load files" ("Types
  //    used: String, Int, Long"; "No field is empty"; system column order; property columns in
  //    unsigned UTF-8 order; nodeId and edgeId equal :ID) and "Represented model" (provenance per
  //    class; the COAUTHORED_WITH property list; producerRunId on Researcher, Work, AuthorMention,
  //    AUTHORED, RESOLVES_TO and COAUTHORED_WITH; DatasetSnapshot carries no run), "Edge-class
  //    status" (endpoint labels), "Validation of the serialized files" (window, years) and
  //    "Keys and identity" (the scholarchain-artifact:// pointer form).
  //  - Names STORAGE.md's tables do not list (displayName, identityBasis, title, rawName,
  //    mentionId and position on AUTHORED, workId on RESOLVES_TO) are the names the reviewed T2
  //    row oracle above already pins; only their types are new here, from core.
  // Nothing here calls LoadFileBuilder, OpenCypherCsv, LoadFileParser or any storage serializer
  // or parser, and nothing reads the golden CSV files.
  //
  // Empty values: STORAGE.md says "No field is empty" (record 003 allows an empty typed value,
  // but the project contract is stricter, and every listed property is required on its class),
  // so an empty value is a problem in every column. Whole numbers must be canonical decimal (an
  // optional minus, no leading zero), the project's stricter reading of "a whole number".
  private object TypeOracle {

    /** Record 003, "Data types": every type the openCypher CSV format defines. */
    val FormatTypes: Set[String] = Set(
      "Bool",
      "Boolean",
      "Byte",
      "Short",
      "Int",
      "Long",
      "Float",
      "Double",
      "String",
      "DateTime",
      "Char",
      "Date",
      "LocalDate",
      "LocalDateTime",
      "Duration",
      "Point"
    )

    /** STORAGE.md "Load files": "Types used: String, Int, Long". */
    val UsedTypes: Set[String] = Set("String", "Int", "Long")

    // Record 003: Int is -2^31 through 2^31 - 1, Long is -2^63 through 2^63 - 1. BigInt, so an
    // overflowing value is detected rather than wrapped.
    val IntMin: BigInt = -BigInt(2).pow(31)
    val IntMax: BigInt = BigInt(2).pow(31) - 1
    val LongMin: BigInt = -BigInt(2).pow(63)
    val LongMax: BigInt = BigInt(2).pow(63) - 1

    private val Whole = "-?(0|[1-9][0-9]*)".r

    def range(t: String): Option[(BigInt, BigInt)] = t match {
      case "Int"  => Some(IntMin -> IntMax)
      case "Long" => Some(LongMin -> LongMax)
      case _      => None
    }

    /** Why `v` is not a value of type `t`, or None. Only Int and Long constrain a value; String
      * accepts any text (record 003).
      */
    def valueProblem(v: String, t: String): Option[String] = range(t) match {
      case None             => None
      case Some((min, max)) =>
        if (!Whole.matches(v)) Some("'" + v + "' is not a whole number, so not a valid " + t)
        else {
          val n = BigInt(v)
          Option.when(n < min || n > max)(
            "'" + v + "' is outside the " + t + " range [" + min + ", " + max + "]"
          )
        }
    }

    def wholeValue(v: String): Option[BigInt] = Option.when(Whole.matches(v))(BigInt(v))

    enum Kind {
      case Node(label: String)
      case Rel(relType: String, startLabel: String, endLabel: String)
    }

    final case class FileSpec(kind: Kind, props: Vector[(String, String)]) {
      def system: Vector[String] = kind match {
        case Kind.Node(_)      => Vector(":ID", ":LABEL")
        case Kind.Rel(_, _, _) => Vector(":ID", ":START_ID", ":END_ID", ":TYPE")
      }
    }

    final case class Ctx(loadRun: String, policy: String, windowStart: Int, windowEnd: Int)

    private val S = "String"
    private val I = "Int"
    private val L = "Long"

    /** The hand-written expected (name, type) list of every file of the oracle load. */
    val expected: Map[String, FileSpec] = Map(
      "nodes-Researcher.csv" -> FileSpec(
        Kind.Node("Researcher"),
        Vector(
          "displayName" -> S,
          "identityBasis" -> S,
          "nodeId" -> S,
          "policyVersion" -> S,
          "producerRunId" -> S,
          "runId" -> S,
          "snapshot" -> S,
          "sourceEvidence" -> S
        )
      ),
      "nodes-Work.csv" -> FileSpec(
        Kind.Node("Work"),
        Vector(
          "nodeId" -> S,
          "producerRunId" -> S,
          "runId" -> S,
          "snapshot" -> S,
          "source" -> S,
          "sourceRecordId" -> S,
          "title" -> S,
          "year" -> I
        )
      ),
      "nodes-AuthorMention.csv" -> FileSpec(
        Kind.Node("AuthorMention"),
        Vector(
          "nodeId" -> S,
          "policyVersion" -> S,
          "position" -> I,
          "producerRunId" -> S,
          "rawName" -> S,
          "resolution" -> S,
          "runId" -> S,
          "sourceEvidence" -> S,
          "workId" -> S
        )
      ),
      "nodes-DatasetSnapshot.csv" -> FileSpec(
        Kind.Node("DatasetSnapshot"),
        Vector("nodeId" -> S, "snapshot" -> S, "source" -> S)
      ),
      "relationships-AUTHORED.csv" -> FileSpec(
        Kind.Rel("AUTHORED", "Researcher", "Work"),
        Vector(
          "edgeId" -> S,
          "mentionId" -> S,
          "policyVersion" -> S,
          "position" -> I,
          "producerRunId" -> S,
          "runId" -> S,
          "sourceEvidence" -> S
        )
      ),
      "relationships-RESOLVES_TO.csv" -> FileSpec(
        Kind.Rel("RESOLVES_TO", "AuthorMention", "Researcher"),
        Vector(
          "edgeId" -> S,
          "policyVersion" -> S,
          "producerRunId" -> S,
          "runId" -> S,
          "sourceEvidence" -> S,
          "workId" -> S
        )
      ),
      "relationships-DERIVED_FROM.csv" -> FileSpec(
        Kind.Rel("DERIVED_FROM", "Work", "DatasetSnapshot"),
        Vector("edgeId" -> S, "policyVersion" -> S, "runId" -> S, "sourceEvidence" -> S)
      ),
      "relationships-COAUTHORED_WITH.csv" -> FileSpec(
        Kind.Rel("COAUTHORED_WITH", "Researcher", "Researcher"),
        Vector(
          "edgeId" -> S,
          "firstCollaborationYear" -> I,
          "jointPublicationCount" -> L,
          "lastCollaborationYear" -> I,
          "policyVersion" -> S,
          "producerRunId" -> S,
          "runId" -> S,
          "sourceEvidence" -> S,
          "supportingWorksPointer" -> S,
          "windowEndYear" -> I,
          "windowStartYear" -> I
        )
      )
    )

    /** The file names of the oracle load, in a fixed order. */
    val fileNames: Vector[String] = expected.toVector.map(_._1).sorted

    /** Provenance and evidence properties (work order T1, B.6): String-typed and non-empty. */
    val ProvenanceNames: Vector[String] =
      Vector("policyVersion", "runId", "producerRunId", "sourceEvidence", "supportingWorksPointer")

    /** How many data rows, and how many values of each declared type, were judged. */
    final case class Tally(rows: Int, typed: Map[String, Int]) {
      def +(o: Tally): Tally = {
        val types = (typed.toVector ++ o.typed.toVector).map(_._1).distinct
        Tally(
          rows + o.rows,
          types.map(t => t -> (typed.getOrElse(t, 0) + o.typed.getOrElse(t, 0))).toMap
        )
      }
    }

    /** Record terminators: every CR is followed by LF, every LF follows a CR, and the file ends
      * with CRLF (RFC 4180 and the project's CRLF contract). Returns the problems and the records.
      */
    def records(text: String): (Vector[String], Vector[String]) = {
      val problems = Vector.newBuilder[String]
      if (!text.endsWith("\r\n")) problems += "the file does not end with CRLF"
      text.indices.foreach { i =>
        val ch = text.charAt(i)
        if (ch == '\n' && (i == 0 || text.charAt(i - 1) != '\r'))
          problems += "bare LF at character " + i
        if (ch == '\r' && (i + 1 >= text.length || text.charAt(i + 1) != '\n'))
          problems += "bare CR at character " + i
      }
      if (text.contains("\"")) problems += "a quoted field: this oracle's inputs need no quoting"
      val body = if (text.endsWith("\r\n")) text.dropRight(2) else text
      val recs = if (body.isEmpty) Vector.empty else body.split("\r\n", -1).toVector
      (problems.result(), recs)
    }

    private def baseName(h: String): String =
      if (h.startsWith(":")) h else h.takeWhile(_ != ':')

    private def fieldsOf(record: String): Vector[String] = record.split(",", -1).toVector

    /** Node ID to label from the :ID and :LABEL columns of node files, and duplicate node IDs. */
    def nodeLabels(texts: Vector[(String, String)]): (Map[String, String], Vector[String]) = {
      val pairs = texts.flatMap { case (name, text) =>
        expected.get(name).map(_.kind) match {
          case Some(Kind.Node(_)) =>
            val recs = records(text)._2
            if (recs.isEmpty) Vector.empty
            else {
              val header = fieldsOf(recs.head)
              val (iId, iLabel) = (header.indexOf(":ID"), header.indexOf(":LABEL"))
              if (iId < 0 || iLabel < 0) Vector.empty
              else
                recs.tail.map(fieldsOf).collect {
                  case f if f.size == header.size => f(iId) -> f(iLabel)
                }
            }
          case _ => Vector.empty
        }
      }
      val duplicates = pairs.groupBy(_._1).toVector.collect {
        case (id, ps) if ps.size > 1 => "node :ID " + id + " is staged " + ps.size + " times"
      }
      (pairs.toMap, duplicates.sorted)
    }

    /** Every problem of one file against its hand-written spec, and what was judged. */
    def checkFile(
        fileName: String,
        text: String,
        spec: FileSpec,
        nodes: Map[String, String],
        ctx: Ctx
    ): (Vector[String], Tally) = {
      val out = Vector.newBuilder[String]
      def problem(m: String): Unit = out += fileName + ": " + m
      val typedCount = scala.collection.mutable.Map.empty[String, Int]

      val (terminators, recs) = records(text)
      terminators.foreach(problem)
      if (recs.isEmpty) problem("no header row")
      val header = recs.headOption.map(fieldsOf).getOrElse(Vector.empty)

      // 1. Header characters and system columns.
      header.foreach { h =>
        if (h.exists(c => c == ' ' || c == ',' || c == '\r' || c == '\n'))
          problem("header '" + h + "' contains a space, comma, CR or LF")
        if (h.isEmpty) problem("an empty header")
      }
      spec.system.foreach { sc =>
        val n = header.count(_ == sc)
        if (n != 1) problem("system column " + sc + " appears " + n + " times, expected once")
      }
      header.filter(h => h.startsWith(":") && !spec.system.contains(h)).foreach { h =>
        problem("unexpected system column " + h + " (system headers are case-sensitive)")
      }
      if (header.take(spec.system.size) != spec.system)
        problem("header starts " + header.take(spec.system.size) + ", expected " + spec.system)

      // 2. Property headers: name:Type, a format type, a used type, the expected (name, type).
      val declared: Vector[(String, String)] = header.filterNot(_.startsWith(":")).flatMap { h =>
        h.split(":", -1).toVector match {
          case Vector(n, t) if n.nonEmpty && t.nonEmpty =>
            if (!FormatTypes.contains(t))
              problem("header " + h + ": " + t + " is not an openCypher CSV type (record 003)")
            else if (!UsedTypes.contains(t))
              problem(
                "header " + h + ": " + t + " is not a type STORAGE.md uses (String, Int, Long)"
              )
            Vector(n -> t)
          case _ =>
            problem("header '" + h + "' is not name:Type")
            Vector.empty
        }
      }
      declared.groupBy(_._1).toVector.foreach { case (n, ds) =>
        if (ds.size > 1) problem("property " + n + " is declared " + ds.size + " times")
      }
      val declaredType = declared.toMap
      val expectedType = spec.props.toMap
      spec.props.foreach { case (n, t) =>
        declaredType.get(n) match {
          case None              => problem("missing property column " + n + ":" + t)
          case Some(d) if d != t => problem("property " + n + " declared " + d + ", expected " + t)
          case _                 => ()
        }
      }
      declared.filterNot(d => expectedType.contains(d._1)).foreach { case (n, t) =>
        problem("unexpected property column " + n + ":" + t)
      }
      val names = declared.map(_._1)
      if (names.zip(names.drop(1)).exists { case (x, y) => UnsignedUtf8.compare(x, y) >= 0 })
        problem("property columns are not in unsigned UTF-8 order: " + names)

      // 3 to 6. Values.
      val rows = recs.drop(1)
      rows.zipWithIndex.foreach { case (rec, ix) =>
        val r = "row " + (ix + 1)
        val fields = fieldsOf(rec)
        if (fields.size != header.size)
          problem(r + " has " + fields.size + " fields, header has " + header.size)
        else {
          val row = header.map(baseName).zip(fields).toMap
          header.zip(fields).foreach { case (h, v) =>
            if (v.isEmpty)
              problem(r + " " + baseName(h) + " is empty (STORAGE.md: no field is empty)")
          }
          // 3. Every value conforms to its declared type, and to its expected type.
          declared.foreach { case (n, t) =>
            row.get(n).filter(_.nonEmpty).foreach { v =>
              typedCount(t) = typedCount.getOrElse(t, 0) + 1
              valueProblem(v, t).foreach(m => problem(r + " " + n + ":" + t + ": " + m))
              expectedType
                .get(n)
                .filter(_ != t)
                .flatMap(valueProblem(v, _))
                .foreach(m => problem(r + " " + n + " (expected type): " + m))
            }
          }
          // 4. Identifiers, labels, types and endpoints.
          val id = row.getOrElse(":ID", "")
          spec.kind match {
            case Kind.Node(label) =>
              if (!row.get("nodeId").contains(id)) problem(r + " nodeId differs from :ID " + id)
              if (!row.get(":LABEL").contains(label))
                problem(r + " :LABEL is " + row.get(":LABEL") + ", expected " + label)
            case Kind.Rel(relType, startLabel, endLabel) =>
              if (!row.get("edgeId").contains(id)) problem(r + " edgeId differs from :ID " + id)
              if (!row.get(":TYPE").contains(relType))
                problem(r + " :TYPE is " + row.get(":TYPE") + ", expected " + relType)
              Vector(":START_ID" -> startLabel, ":END_ID" -> endLabel).foreach { case (c, want) =>
                val target = row.getOrElse(c, "")
                nodes.get(target) match {
                  case None => problem(r + " " + c + " " + target + " is not a staged node :ID")
                  case Some(got) if got != want =>
                    problem(r + " " + c + " " + target + " is a " + got + ", expected " + want)
                  case _ => ()
                }
              }
          }
          // 5. Numeric and year properties.
          def num(n: String): Option[BigInt] = row.get(n).flatMap(wholeValue)
          num("position").foreach { p =>
            if (p < 0) problem(r + " position " + p + " is negative (core: must not be negative)")
          }
          num("windowStartYear").foreach { y =>
            if (y != ctx.windowStart)
              problem(r + " windowStartYear " + y + " is not the load window start")
          }
          num("windowEndYear").foreach { y =>
            if (y != ctx.windowEnd)
              problem(r + " windowEndYear " + y + " is not the load window end")
          }
          val first = num("firstCollaborationYear")
          val last = num("lastCollaborationYear")
          (first.toVector ++ last.toVector).foreach { y =>
            if (y < ctx.windowStart || y > ctx.windowEnd)
              problem(r + " collaboration year " + y + " is outside the load window")
          }
          for (f <- first; l <- last if f > l)
            problem(r + " first collaboration year " + f + " is after the last " + l)
          num("jointPublicationCount").foreach { c =>
            if (c < 1) problem(r + " jointPublicationCount " + c + " is not >= 1")
          }
          // 6. Provenance and evidence: String-typed, non-empty (above), well formed.
          ProvenanceNames.filter(row.contains).foreach { n =>
            if (!declaredType.get(n).contains("String"))
              problem(r + " " + n + " is declared " + declaredType.get(n) + ", expected String")
          }
          row.get("runId").foreach { v =>
            if (v != ctx.loadRun) problem(r + " runId " + v + " is not the load run")
            if (RunId.parse(v).isLeft) problem(r + " runId " + v + " is not a core run ID")
          }
          row.get("producerRunId").filter(_.nonEmpty).foreach { v =>
            if (RunId.parse(v).isLeft) problem(r + " producerRunId " + v + " is not a core run ID")
          }
          row.get("policyVersion").foreach { v =>
            if (v != ctx.policy) problem(r + " policyVersion " + v + " is not the load policy")
          }
          row.get("supportingWorksPointer").filter(_.nonEmpty).foreach { v =>
            if (!v.startsWith("scholarchain-artifact://"))
              problem(
                r + " supportingWorksPointer " + v + " is not a scholarchain-artifact:// pointer"
              )
          }
        }
      }
      val iId = header.indexOf(":ID")
      val ids = rows.map(fieldsOf).collect { case f if iId >= 0 && iId < f.size => f(iId) }
      ids.groupBy(identity).toVector.foreach { case (i, xs) =>
        if (xs.size > 1) problem(":ID " + i + " appears " + xs.size + " times")
      }
      (out.result(), Tally(rows.size, typedCount.toMap))
    }

    /** Every problem of a whole load: node IDs across files, relationship IDs, each file. */
    def checkLoad(texts: Vector[(String, String)], ctx: Ctx): (Vector[String], Tally) = {
      val (nodes, duplicateNodes) = nodeLabels(texts)
      val relIds = texts.flatMap { case (name, text) =>
        expected.get(name).map(_.kind) match {
          case Some(Kind.Rel(_, _, _)) =>
            records(text)._2.drop(1).map(r => fieldsOf(r).headOption.getOrElse(""))
          case _ => Vector.empty
        }
      }
      val duplicateRels = relIds.groupBy(identity).toVector.collect {
        case (i, xs) if xs.size > 1 => "relationship :ID " + i + " is staged " + xs.size + " times"
      }
      val perFile = texts.flatMap { case (name, text) =>
        expected.get(name) match {
          case Some(spec) => Vector(checkFile(name, text, spec, nodes, ctx))
          case None       => Vector(Vector("unexpected file " + name) -> Tally(0, Map.empty))
        }
      }
      (
        duplicateNodes ++ duplicateRels.sorted ++ perFile.flatMap(_._1),
        perFile.map(_._2).foldLeft(Tally(0, Map.empty))(_ + _)
      )
    }
  }

  private val oracleCtx =
    TypeOracle.Ctx(Oracle.load.value, PolicyRevision, Oracle.win.startYear, Oracle.win.endYear)

  test("Neptune types: every staged file has the format's system columns and hand-derived types") {
    // The staged file set itself is pinned by "every staged row equals the row derived ...";
    // `stored` fails here if any expected file is missing.
    val objects = loadedOracle()
    val texts = TypeOracle.fileNames.map { n =>
      n -> text(stored(objects, "adv-graph/" + csvPrefix + n))
    }
    val (problems, tally) = TypeOracle.checkLoad(texts, oracleCtx)
    assert(problems.isEmpty, problems.mkString("\n"))
    // Not vacuous on the real load: 9 node rows and 11 relationship rows were judged, with
    // Int values (2 work years, 4 mention positions, 4 AUTHORED positions, 4 COAUTHORED_WITH
    // years) and the one Long jointPublicationCount among them.
    assert(tally.rows == 20, tally)
    assert(tally.typed.get("Int").contains(2 + 4 + 4 + 4), tally)
    assert(tally.typed.get("Long").contains(1), tally)
    assert(tally.typed.toVector.map(_._1).toSet == Set("String", "Int", "Long"), tally)
  }

  // ---- the type oracle is not vacuous: hand-written bad files are each reported ----------------

  private object Bad {
    val prod: String = Oracle.producer.value
    val load: String = Oracle.load.value
    val WorkSpec: TypeOracle.FileSpec = TypeOracle.expected("nodes-Work.csv")
    val CoSpec: TypeOracle.FileSpec = TypeOracle.expected("relationships-COAUTHORED_WITH.csv")
    val GoodWork: String =
      ":ID,:LABEL,nodeId:String,producerRunId:String,runId:String,snapshot:String,source:String," +
        "sourceRecordId:String,title:String,year:Int\r\n" +
        "dblp:adv/v-1,Work,dblp:adv/v-1," + prod + "," + load +
        ",adv-snapshot-v1,DBLP,adv/v-1,Vacuity Work,2021\r\n"
    val GoodCo: String =
      ":ID,:START_ID,:END_ID,:TYPE,edgeId:String,firstCollaborationYear:Int," +
        "jointPublicationCount:Long,lastCollaborationYear:Int,policyVersion:String," +
        "producerRunId:String,runId:String,sourceEvidence:String,supportingWorksPointer:String," +
        "windowEndYear:Int,windowStartYear:Int\r\n" +
        "ce1:vac,scr1:va,scr1:vb,COAUTHORED_WITH,ce1:vac,2020,2,2022," + PolicyRevision + "," +
        prod + "," + load + ",ce1:vac,scholarchain-artifact://graph/vacuity,2022,2020\r\n"
    val CoNodes: Map[String, String] = Map("scr1:va" -> "Researcher", "scr1:vb" -> "Researcher")

    def work(t: String): Vector[String] =
      TypeOracle.checkFile("nodes-Work.csv", t, WorkSpec, Map.empty, oracleCtx)._1
    def co(t: String, nodes: Map[String, String] = CoNodes): Vector[String] =
      TypeOracle.checkFile("relationships-COAUTHORED_WITH.csv", t, CoSpec, nodes, oracleCtx)._1

    /** `good` with the first `from` replaced by `to`; fails if `from` is absent. */
    def mutate(good: String, from: String, to: String): String = {
      val i = good.indexOf(from)
      assert(i >= 0, "mutation target '" + from + "' is not in the good text")
      good.substring(0, i) + to + good.substring(i + from.length)
    }

    def reports(problems: Vector[String], needle: String, what: String): Unit =
      assert(
        problems.exists(_.contains(needle)),
        what + ": no problem contains '" + needle + "' in " + problems
      )
  }

  test("Neptune types: the checker accepts the hand-written good files and the range boundaries") {
    import Bad.*
    assert(work(GoodWork).isEmpty, work(GoodWork))
    assert(co(GoodCo).isEmpty, co(GoodCo))
    // The range boundaries are accepted, so the ranges are not too tight. The extreme Int year
    // is a type check only: STORAGE.md places no window rule on Work.year.
    assert(work(mutate(GoodWork, ",2021\r\n", ",2147483647\r\n")).isEmpty)
    assert(work(mutate(GoodWork, ",2021\r\n", ",-2147483648\r\n")).isEmpty)
    assert(co(mutate(GoodCo, ",2020,2,2022,", ",2020,9223372036854775807,2022,")).isEmpty)
  }

  test("Neptune types: each hand-written bad file is reported (the checker is not vacuous)") {
    import Bad.*
    // Header types.
    reports(
      work(mutate(GoodWork, "year:Int", "year:String")),
      "year declared String, expected Int",
      "year:String"
    )
    reports(
      work(mutate(GoodWork, "year:Int", "year:Integer")),
      "not an openCypher CSV type",
      "year:Integer"
    )
    reports(
      work(mutate(GoodWork, "year:Int", "year:Double")),
      "not a type STORAGE.md uses",
      "year:Double"
    )
    reports(work(mutate(GoodWork, "year:Int", "year")), "is not name:Type", "untyped header")
    reports(
      co(mutate(GoodCo, "jointPublicationCount:Long", "jointPublicationCount:Int")),
      "jointPublicationCount declared Int, expected Long",
      "count declared Int"
    )
    reports(
      work(mutate(GoodWork, ",title:String", "")),
      "missing property column title:String",
      "missing column"
    )
    // Header characters and system columns.
    reports(
      work(mutate(GoodWork, "sourceRecordId:String", "source RecordId:String")),
      "contains a space",
      "space in a header"
    )
    reports(
      work(mutate(GoodWork, ":ID,:LABEL", ":id,:LABEL")),
      "unexpected system column :id",
      "lower-case :id"
    )
    reports(
      work(mutate(GoodWork, ":ID,:LABEL", ":id,:LABEL")),
      "system column :ID appears 0 times",
      "no :ID"
    )
    reports(
      work(mutate(GoodWork, ":ID,:LABEL,", ":ID,:LABEL,:LABEL,")),
      "system column :LABEL appears 2 times",
      ":LABEL twice"
    )
    reports(
      co(mutate(GoodCo, ",:TYPE,", ",:LABEL,")),
      "unexpected system column :LABEL",
      ":LABEL in a relationship file"
    )
    // Values against their types.
    reports(
      work(mutate(GoodWork, ",2021\r\n", ",2147483648\r\n")),
      "outside the Int range",
      "Int 2^31"
    )
    reports(
      work(mutate(GoodWork, ",2021\r\n", ",-2147483649\r\n")),
      "outside the Int range",
      "Int -2^31 - 1"
    )
    reports(work(mutate(GoodWork, ",2021\r\n", ",2021.0\r\n")), "not a whole number", "2021.0")
    reports(
      co(mutate(GoodCo, ",2020,2,2022,", ",2020,9223372036854775808,2022,")),
      "outside the Long range",
      "Long 2^63"
    )
    reports(work(mutate(GoodWork, ",Vacuity Work,", ",,")), "title is empty", "empty value")
    // Identifiers and endpoints.
    reports(
      work(mutate(GoodWork, "Work,dblp:adv/v-1,", "Work,dblp:adv/v-2,")),
      "nodeId differs from :ID",
      "nodeId"
    )
    reports(
      work(mutate(GoodWork, "dblp:adv/v-1,Work,", "dblp:adv/v-1,Venue,")),
      ":LABEL is Some(Venue)",
      "label"
    )
    reports(
      co(mutate(GoodCo, "COAUTHORED_WITH,ce1:vac,", "COAUTHORED_WITH,ce1:other,")),
      "edgeId differs from :ID",
      "edgeId"
    )
    reports(co(GoodCo, CoNodes - "scr1:vb"), ":END_ID scr1:vb is not a staged node", "endpoint")
    reports(
      co(GoodCo, CoNodes + ("scr1:vb" -> "Work")),
      "is a Work, expected Researcher",
      "endpoint label"
    )
    // Numeric and year properties.
    reports(
      co(mutate(GoodCo, ",2020,2,2022,", ",2022,2,2020,")),
      "is after the last",
      "first > last"
    )
    reports(
      co(mutate(GoodCo, ",2020,2,2022,", ",2019,2,2022,")),
      "outside the load window",
      "year 2019"
    )
    reports(co(mutate(GoodCo, ",2020,2,2022,", ",2020,0,2022,")), "is not >= 1", "count 0")
    reports(
      co(mutate(GoodCo, ",2022,2020\r\n", ",2023,2020\r\n")),
      "is not the load window end",
      "window end"
    )
    // Provenance and evidence.
    reports(co(mutate(GoodCo, "," + load + ",", ",run-other,")), "is not the load run", "runId")
    reports(
      co(mutate(GoodCo, "scholarchain-artifact://graph/vacuity", "")),
      "supportingWorksPointer is empty",
      "empty pointer"
    )
    reports(
      co(mutate(GoodCo, "scholarchain-artifact://graph/vacuity", "s3://x/y")),
      "is not a scholarchain-artifact:// pointer",
      "pointer form"
    )
    // CRLF.
    reports(work(mutate(GoodWork, "year:Int\r\n", "year:Int\n")), "bare LF", "bare LF")
    reports(work(mutate(GoodWork, "Vacuity Work", "Vacuity\rWork")), "bare CR", "bare CR")
    reports(work(GoodWork.stripSuffix("\r\n")), "does not end with CRLF", "no final CRLF")
  }
}
