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
}
