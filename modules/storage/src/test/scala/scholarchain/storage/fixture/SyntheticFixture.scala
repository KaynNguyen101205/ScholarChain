package scholarchain.storage.fixture

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*

/** The Phase 7A synthetic fixture, built only through core constructors.
  *
  * SYNTHETIC: every source key is under `synthetic/phase7a/`, every name says "Synthetic", and the
  * vectors are derived from hashes. It proves storage behavior only. It is not an accepted upstream
  * interface and says nothing about any real researcher, work, or semantic quality.
  *
  * Contents: three works in the window 2020-2022; researchers Alpha and Beta coauthor works 1
  * (2020) and 2 (2021), a repeated collaboration; work 2 also has an UNRESOLVED mention kept as
  * mention evidence with no researcher; Delta is an isolated researcher with a solo work 3 (2022).
  * One coauthor edge carries the complete supporting-work set through `supportingWorksPointer`.
  */
object SyntheticFixture {

  private def ok[A](what: String)(e: Either[Vector[ValidationError], A]): A =
    e.fold(errors => sys.error(what + ": " + errors.mkString("; ")), identity)

  val FixtureName = "synthetic-phase7a"
  val Producer = "synthetic-phase7a-fixture"
  val Snapshot = "synthetic-phase7a-snapshot-v1"
  val SchemaRevision = "storage-fixture-v1"
  val ResolutionPolicy = "synthetic-resolution-policy-v1"
  val PromptVersion = "synthetic-prompt-v1"
  val ModelVersion = "synthetic-model-v1"
  val ConfigVersion = "synthetic-config-v1"
  val FusionPolicy = "synthetic-fusion-v1"

  /** run-<first 16 bytes of SHA-256("synthetic/phase7a/run-1")>, formatted by core. */
  val runId: RunId =
    ok("runId")(
      RunId.format(IdHash.sha256(Utf8.encode("synthetic/phase7a/run-1")).take(RunId.ByteLength))
    )

  val window: TimeWindow = ok("window")(TimeWindow.create(2020, 2022))

  private def ref(recordId: String): SourceRef =
    ok("sourceRef")(SourceRef.create(SourceType.Dblp, Snapshot, recordId))

  private def provenance(recordIds: Vector[String], textHash: Option[String] = None): Provenance =
    ok("provenance")(
      Provenance.create(
        Producer,
        recordIds.map(ref),
        None,
        runId,
        Some(ResolutionPolicy),
        None,
        None,
        textHash
      )
    )

  /** A provenance like the fixture's, with another run or policy, for provenance-mismatch tests. */
  def provenanceWith(
      recordIds: Vector[String],
      run: RunId = runId,
      policy: Option[String] = Some(ResolutionPolicy)
  ): Provenance =
    ok("provenance")(
      Provenance.create(
        Producer,
        recordIds.map(ref),
        None,
        run,
        policy,
        policy.fold(Some(ModelVersion))(_ => None),
        None,
        None
      )
    )

  // ---- researchers ----------------------------------------------------------------------------

  final case class Person(key: String, displayName: String, rawName: String)

  val alpha =
    Person("synthetic/phase7a/pid/alpha", "Synthetic Author Alpha", "Synthetic Author Alpha")
  val beta = Person("synthetic/phase7a/pid/beta", "Synthetic Author Beta", "Synthetic Author Beta")
  val delta =
    Person("synthetic/phase7a/pid/delta", "Synthetic Author Delta", "Synthetic Author Delta")
  val unresolvedRawName = "Synthetic Unresolved Gamma"

  private def anchor(p: Person): AnchorKey = ok("anchor")(AnchorKey.create(SourceType.Dblp, p.key))

  def researcherId(p: Person): ResearcherId = StableIds.researcherIdFromAnchor(anchor(p))

  lazy val researchers: Vector[CanonicalResearcher] =
    Vector(alpha, beta, delta)
      .map { p =>
        ok("researcher")(
          CanonicalResearcher.create(
            researcherId(p),
            p.displayName,
            Vector.empty,
            Vector.empty,
            IdentityBasis.SourceAuthorKey,
            Some(anchor(p)),
            None,
            Vector.empty,
            provenance(Vector(p.key))
          )
        )
      }
      .sortBy(_.researcherId.value)(UnsignedUtf8.ordering)

  // ---- works, mentions, authorships ------------------------------------------------------------

  final case class WorkSpec(
      recordId: String,
      title: String,
      year: Int,
      authors: Vector[Either[String, Person]]
  )

  val work1 = WorkSpec(
    "synthetic/phase7a/work-1",
    "Synthetic Work One",
    2020,
    Vector(Right(alpha), Right(beta))
  )
  val work2 = WorkSpec(
    "synthetic/phase7a/work-2",
    "Synthetic Work Two",
    2021,
    Vector(Right(beta), Right(alpha), Left(unresolvedRawName))
  )
  val work3 =
    WorkSpec("synthetic/phase7a/work-3", "Synthetic Work Three", 2022, Vector(Right(delta)))
  val workSpecs: Vector[WorkSpec] = Vector(work1, work2, work3)

  def workId(w: WorkSpec): WorkId = ok("workId")(StableIds.workId(SourceType.Dblp, w.recordId))

  private def rawName(a: Either[String, Person]): String = a.fold(identity, _.rawName)

  private def mention(w: WorkSpec, position: Int): AuthorMention = {
    val author = w.authors(position)
    val raw = rawName(author)
    ok("mention")(
      AuthorMention.create(
        ok("mentionId")(StableIds.mentionId(workId(w), position, raw)),
        workId(w),
        position,
        raw,
        raw.toLowerCase(java.util.Locale.ROOT),
        None,
        author.fold(_ => Vector.empty, p => Vector(p.key)),
        Vector.empty,
        provenance(Vector(w.recordId))
      )
    )
  }

  lazy val works: Vector[WorkRecord] = workSpecs.map { w =>
    ok("work")(
      WorkRecord.create(
        workId(w),
        SourceType.Dblp,
        w.recordId,
        w.title,
        w.title.toLowerCase(java.util.Locale.ROOT),
        Some(w.year),
        None,
        None,
        None,
        Some("synthetic"),
        Vector.empty,
        w.authors.indices.toVector.map(i => mention(w, i)),
        None,
        provenance(Vector(w.recordId))
      )
    )
  }

  val AcceptedConfidence = 0.97

  lazy val authorships: Vector[AuthorshipRecord] = workSpecs.flatMap { w =>
    w.authors.indices.toVector.map { i =>
      val m = mention(w, i)
      w.authors(i) match {
        case Right(p) =>
          ok("authorship")(
            AuthorshipRecord.create(
              workId(w),
              m.mentionId,
              i,
              Some(w.year),
              Some(researcherId(p)),
              Some(MatchOutcome.Accepted),
              Some(AcceptedConfidence),
              provenance(Vector(w.recordId))
            )
          )
        case Left(_) =>
          ok("authorship")(
            AuthorshipRecord.create(
              workId(w),
              m.mentionId,
              i,
              Some(w.year),
              None,
              Some(MatchOutcome.Unresolved),
              None,
              provenance(Vector(w.recordId))
            )
          )
      }
    }
  }

  lazy val unresolvedAuthorship: AuthorshipRecord = authorships.find(_.researcherId.isEmpty).get

  // ---- the coauthor edge and its complete supporting-work set ----------------------------------

  val supportingWorksArtifact: ArtifactId =
    ArtifactId.create(LogicalZone.Graph, "coauthor-supporting-works/window=2020-2022").toOption.get

  lazy val edge: CoauthorEdge = {
    val (a, b) = ok("pair")(PairOrder.canonicalizeIds(researcherId(alpha), researcherId(beta)))
    val supporting = UnsignedUtf8
      .sorted(Vector(work1, work2).map(workId(_).value))
      .map(s => ok("w")(WorkId.parse(s)))
    ok("edge")(
      CoauthorEdge.create(
        ok("edgeId")(StableIds.coauthorEdgeId(a, b, window, ResolutionPolicy)),
        a,
        b,
        window.startYear,
        window.endYear,
        2L,
        2020,
        2021,
        supporting,
        Some(supportingWorksArtifact.pointer),
        None,
        ResolutionPolicy,
        provenance(Vector(work1.recordId, work2.recordId))
      )
    )
  }

  lazy val supportingWorks: SupportingWorks =
    ok("supporting")(SupportingWorks.create(edge.edgeId, edge.representativeWorkIds))

  lazy val graphCounts: SuppliedGraphCounts =
    ok("counts")(SuppliedGraphCounts.create(3L, 3L, 6L, 1L, 1L, 1L, Vector(edge.edgeId -> 2L)))

  lazy val graphInput: GraphLoadInput =
    GraphLoadInput(researchers, works, authorships, Vector(edge), Vector(supportingWorks))

  // ---- one semantic document and deterministic synthetic vectors -------------------------------

  val DocumentType = "researcher-profile"
  val documentText: String =
    "Synthetic researcher profile for storage tests only. It describes no real person: Synthetic " +
      "Author Alpha coauthored two synthetic works with Synthetic Author Beta in 2020 and 2021."

  lazy val documentTextHash: String = IdHash.textHash(documentText)

  lazy val chunkId: ChunkId =
    ok("chunkId")(
      StableIds.chunkId(researcherId(alpha).value, Snapshot, DocumentType, None, documentTextHash)
    )

  lazy val semanticDocument: WireValue =
    Enc.obj(
      "chunkId" -> Enc.str(chunkId.value),
      "entityId" -> Enc.str(researcherId(alpha).value),
      "documentType" -> Enc.str(DocumentType),
      "sourceVersion" -> Enc.str(Snapshot),
      "textHash" -> Enc.str(documentTextHash),
      "text" -> Enc.str(documentText),
      "runId" -> Enc.str(runId.value),
      "windowStartYear" -> Enc.int(window.startYear),
      "windowEndYear" -> Enc.int(window.endYear),
      "synthetic" -> Enc.bool(true)
    )

  val VectorDimension = 8

  /** Value i is ((byte i of SHA-256(seed)) & 0x0f - 8) / 8: exact binary fractions in [-1, 0.875].
    */
  def syntheticVector(seed: String): Vector[Double] =
    IdHash.sha256(Utf8.encode(seed)).take(VectorDimension).toVector.map(b => ((b & 0x0f) - 8) / 8.0)

  lazy val vectorSeeds: Vector[String] = Vector(chunkId.value, edge.edgeId.value)

  lazy val vectors: WireValue =
    Enc.obj(
      "synthetic" -> Enc.bool(true),
      "note" -> Enc.str(
        "Synthetic vectors prove storage behavior only; they carry no semantic meaning."
      ),
      "dimension" -> Enc.int(VectorDimension),
      "derivation" -> Enc.str("value[i] = ((SHA-256(utf8(seed))[i] & 0x0f) - 8) / 8"),
      "vectors" -> Enc.array(vectorSeeds)(s =>
        Enc.obj("seed" -> Enc.str(s), "values" -> Enc.array(syntheticVector(s))(Enc.dbl))
      )
    )

  // ---- evidence and one evidence bundle ---------------------------------------------------------

  val queryId: QueryId = ok("queryId")(QueryId.parse("qry-synthetic7a0001"))

  lazy val edgeEvidence: EvidenceItem = {
    val pointer = supportingWorksArtifact.pointer
    ok("edgeEvidence")(
      EvidenceItem.create(
        ok("evidenceId")(
          StableIds
            .evidenceId(EvidenceType.GraphEdge, edge.edgeId.value, pointer, Some(runId), None)
        ),
        EvidenceType.GraphEdge,
        edge.edgeId.value,
        pointer,
        None,
        pointer,
        None,
        None,
        1.0,
        None,
        provenance(Vector(work1.recordId, work2.recordId))
      )
    )
  }

  val semanticDocumentsArtifact: ArtifactId =
    ArtifactId
      .create(LogicalZone.SemanticContext, "semantic-documents/researcher-profile")
      .toOption
      .get

  lazy val textEvidence: EvidenceItem =
    ok("textEvidence")(
      EvidenceItem.create(
        ok("evidenceId")(
          StableIds.evidenceId(
            EvidenceType.TextChunk,
            researcherId(alpha).value,
            chunkId.value,
            Some(runId),
            Some(documentTextHash)
          )
        ),
        EvidenceType.TextChunk,
        researcherId(alpha).value,
        chunkId.value,
        None,
        semanticDocumentsArtifact.pointer,
        Some(chunkId),
        None,
        0.5,
        Some(documentText),
        provenance(Vector(alpha.key), Some(documentTextHash))
      )
    )

  lazy val bundle: EvidenceBundle = {
    val ids = Vector(edgeEvidence.evidenceId, textEvidence.evidenceId)
    ok("bundle")(
      EvidenceBundle.create(
        ok("bundleId")(StableIds.evidenceBundleId(queryId, ids)),
        queryId,
        Vector(edge.researcherA, edge.researcherB),
        Vector(edgeEvidence.evidenceId),
        Vector(textEvidence.evidenceId),
        Some(window),
        None,
        ok("bundleProvenance")(
          Provenance.create(
            Producer,
            Vector(ref(work1.recordId), ref(work2.recordId)),
            None,
            runId,
            Some(ResolutionPolicy),
            Some(ModelVersion),
            Some(PromptVersion),
            None
          )
        )
      )
    )
  }

  // ---- serialized fixture files ---------------------------------------------------------------

  private def jsonl(lines: Vector[String]): String = lines.map(_ + "\n").mkString

  lazy val descriptor: WireValue =
    Enc.obj(
      "fixture" -> Enc.str(FixtureName),
      "synthetic" -> Enc.bool(true),
      "note" -> Enc.str(
        "Synthetic fixture: source keys under synthetic/phase7a/. Proves storage behavior only; not an accepted upstream interface."
      ),
      "runId" -> Enc.str(runId.value),
      "snapshot" -> Enc.str(Snapshot),
      "schemaRevision" -> Enc.str(SchemaRevision),
      "resolutionPolicyRevision" -> Enc.str(ResolutionPolicy),
      "windowStartYear" -> Enc.int(window.startYear),
      "windowEndYear" -> Enc.int(window.endYear)
    )

  /** Every fixture file: path under src/test/resources and its exact text. */
  lazy val files: Vector[(String, String)] = Vector(
    "phase7a/fixture/fixture.json" -> CanonicalJson.pretty(descriptor),
    "phase7a/fixture/works.jsonl" -> jsonl(works.map(WorkRecord.write)),
    "phase7a/fixture/researchers.jsonl" -> jsonl(researchers.map(CanonicalResearcher.write)),
    "phase7a/fixture/authorships.jsonl" -> jsonl(authorships.map(AuthorshipRecord.write)),
    "phase7a/fixture/coauthor-edges.jsonl" -> jsonl(Vector(CoauthorEdge.write(edge))),
    "phase7a/fixture/supporting-works.jsonl" -> jsonl(
      Vector(SupportingWorks.write(supportingWorks))
    ),
    "phase7a/fixture/graph-counts.json" -> CanonicalJson.pretty(
      SuppliedGraphCounts.toWire(graphCounts)
    ),
    "phase7a/fixture/semantic-documents.jsonl" -> jsonl(
      Vector(CanonicalJson.render(semanticDocument))
    ),
    "phase7a/fixture/vectors.json" -> CanonicalJson.pretty(vectors),
    "phase7a/fixture/evidence.jsonl" -> jsonl(
      Vector(edgeEvidence, textEvidence).map(EvidenceItem.write)
    ),
    "phase7a/fixture/evidence-bundles.jsonl" -> jsonl(Vector(EvidenceBundle.write(bundle)))
  )

  def file(name: String): String = files.find(_._1 == "phase7a/fixture/" + name).get._2

  // ---- the ordinary-S3 publication plan of the fixture -----------------------------------------

  private def artifact(
      zone: LogicalZone,
      name: String,
      fileName: String,
      text: String,
      count: Long,
      sources: Vector[String],
      evidence: Vector[EvidenceRef] = Vector.empty
  ): ArtifactSpec =
    ArtifactSpec(
      ArtifactId.create(zone, name).toOption.get,
      fileName,
      SchemaRevision,
      ByteContent.utf8(text),
      count,
      sources,
      evidence
    )

  private val workRefs = workSpecs.map(w => "dblp:" + w.recordId)

  /** Artifacts without the edge's evidence reference; [[plan]] adds it. */
  private lazy val baseArtifacts: Vector[ArtifactSpec] = Vector(
    artifact(LogicalZone.Curated, "works", "part-00000.jsonl", file("works.jsonl"), 3, workRefs),
    artifact(
      LogicalZone.Curated,
      "researchers",
      "part-00000.jsonl",
      file("researchers.jsonl"),
      3,
      workRefs
    ),
    artifact(
      LogicalZone.Curated,
      "authorships",
      "part-00000.jsonl",
      file("authorships.jsonl"),
      6,
      workRefs
    ),
    artifact(
      LogicalZone.Graph,
      supportingWorksArtifact.name,
      "part-00000.jsonl",
      file("supporting-works.jsonl"),
      1,
      workRefs.take(2)
    ),
    artifact(
      LogicalZone.SemanticContext,
      semanticDocumentsArtifact.name,
      "part-00000.jsonl",
      file("semantic-documents.jsonl"),
      1,
      Vector("dblp:" + work1.recordId, "dblp:" + work2.recordId)
    )
  )

  val coauthorEdgesArtifact: ArtifactId =
    ArtifactId.create(LogicalZone.Graph, "coauthor-edges/window=2020-2022").toOption.get

  /** The fixture run plan. The coauthor-edges artifact pins the supporting-works artifact as its
    * evidence, so a missing or changed supporting-work set blocks publication.
    */
  def plan(id: RunId = runId): RunPlan = {
    val base = RunPlan(id, Snapshot, SchemaRevision, ResolutionPolicy, window, baseArtifacts)
    val edges = artifact(
      LogicalZone.Graph,
      coauthorEdgesArtifact.name,
      "part-00000.jsonl",
      file("coauthor-edges.jsonl"),
      1,
      workRefs.take(2),
      base.evidenceRefTo(supportingWorksArtifact).toVector
    )
    base.copy(artifacts = base.artifacts :+ edges)
  }
}
