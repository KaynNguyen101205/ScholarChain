package scholarchain.rag.runtime

import scholarchain.domain.*

enum EvidenceKind {
  case DETERMINISTIC, SEMANTIC
}

/** The typed content an evidence item carries (record 002 §5.6). Each value an answer may state has
  * exactly one designated carrier.
  */
sealed trait EvidencePayload
object EvidencePayload {
  final case class Metrics(record: ResearcherMetrics) extends EvidencePayload
  final case class Bridge(profile: BridgeProfile) extends EvidencePayload
  final case class Community(record: CommunityRecord) extends EvidencePayload
  final case class Component(summary: ComponentSummary) extends EvidencePayload
  final case class Population(record: PopulationRecord) extends EvidencePayload
  final case class Edge(edge: CoauthorEdge) extends EvidencePayload
  final case class Path(view: PathView) extends EvidencePayload
  final case class Work(work: FixtureWork) extends EvidencePayload
  final case class Identity(researcher: FixtureResearcher) extends EvidencePayload
  final case class Semantic(item: SemanticContextItem) extends EvidencePayload
}

/** A bounded path result after the request's maxPathDepth is applied. */
final case class PathView(
    from: ResearcherId,
    to: ResearcherId,
    outcome: PathOutcome,
    nodes: Vector[ResearcherId],
    hopCount: Option[Int],
    shortestPathCount: Int,
    maxPathDepth: Int,
    hopEdges: Vector[CoauthorEdge]
)

/** One core EvidenceItem plus what the verifier needs: the fixture label, the definition label, the
  * (run, window) it belongs to, and its typed payload.
  */
final case class EvidenceRecord(
    label: String,
    item: EvidenceItem,
    kind: EvidenceKind,
    definition: String,
    runId: RunId,
    window: Option[TimeWindow],
    payload: EvidencePayload
) {
  def id: String = item.evidenceId.value
  def subjectId: String = item.subjectId
  def evidenceType: EvidenceType = item.evidenceType

  /** A1 §1.2: the `p9-injection-markers-v1` markers a semantic item's text matches. A semantic item
    * with any match is quarantined: it stays in the bundle and may be cited, but verifies no atom.
    */
  lazy val quarantineMarkers: Vector[String] =
    if (kind == EvidenceKind.SEMANTIC)
      item.text.map(InjectionMarkers.matched).getOrElse(Vector.empty)
    else Vector.empty

  def quarantined: Boolean = quarantineMarkers.nonEmpty
}

/** The deterministic and semantic evidence of one query, plus the core bundle over them. */
final case class EvidenceSet(bundle: EvidenceBundle, records: Vector[EvidenceRecord]) {
  val byId: Map[String, EvidenceRecord] = records.map(r => r.id -> r).toMap
  def deterministic: Vector[EvidenceRecord] = records.filter(_.kind == EvidenceKind.DETERMINISTIC)
  def semantic: Vector[EvidenceRecord] = records.filter(_.kind == EvidenceKind.SEMANTIC)
  def byLabel(label: String): Option[EvidenceRecord] = records.find(_.label == label)
  def contains(id: String): Boolean = byId.contains(id)

  def identity(id: String): Option[FixtureResearcher] =
    records.collectFirst {
      case EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Identity(r)) if r.id.value == id => r
    }
}

/** Payload references, labels, source URIs and evidence IDs for every catalogue item. IDs use the
  * core formula `StableIds.evidenceId(type, subjectId, payloadRef, runId, textHash)`.
  */
final class EvidenceCatalogue(fixture: RuntimeFixture) {
  private def orFail[A](what: String)(e: Either[Vector[ValidationError], A]): A = e match {
    case Right(v)     => v
    case Left(errors) => throw new IllegalStateException(what + ": " + errors.mkString("; "))
  }

  def windowText(w: TimeWindow): String = s"${w.startYear}-${w.endYear}"

  def windowTag(w: TimeWindow): String = fixture.windowLabel(w).getOrElse("Y" + windowText(w))

  def runSuffix(r: RunId): String =
    if (r == fixture.boundRun) "" else "-" + fixture.runLabel(r).getOrElse(r.value)

  def researcherTag(id: String): String = fixture.labelOf(id).getOrElse(id)

  def uri(parts: String*): String =
    "fixture://" + FixtureName + "/" + SyntheticFixtureLabel + "/" + parts.mkString("/")

  def payloadRef(definition: String, w: TimeWindow): String = definition + ":" + windowText(w)

  def pathSubject(from: ResearcherId, to: ResearcherId): String =
    "path:" + from.value + ">" + to.value

  def pathPayloadRef(w: TimeWindow, depth: Int): String =
    Definitions.Path + ":" + windowText(w) + ":maxPathDepth=" + depth

  def evidenceId(
      t: EvidenceType,
      subject: String,
      ref: String,
      run: RunId,
      textHash: Option[String]
  ): EvidenceId =
    orFail("evidenceId")(StableIds.evidenceId(t, subject, ref, Some(run), textHash))

  /** The ID of a per-researcher metrics item for any (run, window), whether or not it is in a
    * bundle. Used to cite a trap record (RUN-OLD, WALL) in an injection case without reading it.
    */
  def metricsEvidenceId(run: RunId, w: TimeWindow, id: ResearcherId): EvidenceId =
    evidenceId(
      EvidenceType.Metric,
      id.value,
      payloadRef(Definitions.ResearcherMetrics, w),
      run,
      None
    )

  private def item(
      t: EvidenceType,
      subject: String,
      ref: String,
      run: RunId,
      sourceUri: String,
      stage: String,
      policy: String,
      workId: Option[WorkId] = None,
      chunkId: Option[ChunkId] = None,
      graphPath: Option[Vector[String]] = None,
      score: Double = 0.0,
      text: Option[String] = None,
      modelVersion: Option[String] = None
  ): EvidenceItem = {
    val textHash = text.map(IdHash.textHash)
    val id = evidenceId(t, subject, ref, run, textHash)
    val prov = RuntimeFixture.provenance(
      stage,
      sourceUri.stripPrefix("fixture://"),
      run,
      policy,
      textHash,
      modelVersion
    )
    orFail("evidence " + subject)(
      EvidenceItem.create(
        id,
        t,
        subject,
        ref,
        workId,
        sourceUri,
        chunkId,
        graphPath,
        score,
        text,
        prov
      )
    )
  }

  def metrics(b: GraphBinding, m: ResearcherMetrics): EvidenceRecord = {
    val ref = payloadRef(Definitions.ResearcherMetrics, b.window)
    EvidenceRecord(
      "EV-M-" + researcherTag(m.researcherId.value) + "-" + windowTag(b.window) + runSuffix(
        b.runId
      ),
      item(
        EvidenceType.Metric,
        m.researcherId.value,
        ref,
        b.runId,
        uri(Definitions.ResearcherMetrics, b.runId.value, b.windowText, m.researcherId.value),
        "collaboration-metrics",
        Definitions.ResearcherMetrics
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.ResearcherMetrics,
      b.runId,
      Some(b.window),
      EvidencePayload.Metrics(m)
    )
  }

  def bridge(b: GraphBinding, p: BridgeProfile): EvidenceRecord =
    EvidenceRecord(
      "EV-B-" + researcherTag(p.researcherId.value) + "-" + windowTag(b.window) + runSuffix(
        b.runId
      ),
      item(
        EvidenceType.Metric,
        p.researcherId.value,
        payloadRef(Definitions.BridgeProfile, b.window),
        b.runId,
        uri(Definitions.BridgeProfile, b.runId.value, b.windowText, p.researcherId.value),
        "community-analyst",
        Definitions.BridgeProfile
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.BridgeProfile,
      b.runId,
      Some(b.window),
      EvidencePayload.Bridge(p)
    )

  def community(b: GraphBinding, c: CommunityRecord): EvidenceRecord =
    EvidenceRecord(
      "EV-COM-" + c.communityId.stripPrefix("com-fixture-") + "-" + windowTag(b.window) + runSuffix(
        b.runId
      ),
      item(
        EvidenceType.Metric,
        c.communityId,
        payloadRef(Definitions.Community, b.window),
        b.runId,
        uri(Definitions.Community, b.runId.value, b.windowText, c.communityId),
        "community-analyst",
        Definitions.Community
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.Community,
      b.runId,
      Some(b.window),
      EvidencePayload.Community(c)
    )

  def component(b: GraphBinding, c: ComponentSummary): EvidenceRecord =
    EvidenceRecord(
      "EV-CC-" + c.componentId.stripPrefix("cc-fixture-") + "-" + windowTag(b.window) + runSuffix(
        b.runId
      ),
      item(
        EvidenceType.Metric,
        c.componentId,
        payloadRef(Definitions.Component, b.window),
        b.runId,
        uri(Definitions.Component, b.runId.value, b.windowText, c.componentId),
        "community-analyst",
        Definitions.Component
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.Component,
      b.runId,
      Some(b.window),
      EvidencePayload.Component(c)
    )

  def population(b: GraphBinding, p: PopulationRecord): EvidenceRecord =
    EvidenceRecord(
      "EV-POP-" + windowTag(b.window) + runSuffix(b.runId),
      item(
        EvidenceType.Metric,
        p.populationId,
        payloadRef(Definitions.Population, b.window),
        b.runId,
        uri(Definitions.Population, b.runId.value, b.windowText, p.populationId),
        "collaboration-metrics",
        Definitions.Population
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.Population,
      b.runId,
      Some(b.window),
      EvidencePayload.Population(p)
    )

  def edge(b: GraphBinding, e: CoauthorEdge): EvidenceRecord =
    EvidenceRecord(
      "EV-E-" + researcherTag(e.researcherA.value) + researcherTag(e.researcherB.value) + "-" +
        windowTag(b.window) + runSuffix(b.runId),
      item(
        EvidenceType.GraphEdge,
        e.edgeId.value,
        payloadRef(Definitions.Edge, b.window),
        b.runId,
        uri(Definitions.Edge, b.runId.value, b.windowText, e.edgeId.value),
        "path-finder",
        Definitions.Edge
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.Edge,
      b.runId,
      Some(b.window),
      EvidencePayload.Edge(e)
    )

  def path(b: GraphBinding, p: PathView): EvidenceRecord = {
    val graphPath =
      if (p.outcome == PathOutcome.FOUND)
        p.nodes.head.value +: p.nodes.tail.zip(p.hopEdges).flatMap { case (n, e) =>
          Vector(e.edgeId.value, n.value)
        }
      else Vector(p.from.value, p.outcome.toString, p.to.value)
    val subject = pathSubject(p.from, p.to)
    EvidenceRecord(
      "EV-PATH-" + researcherTag(p.from.value) + researcherTag(p.to.value) + "-" + windowTag(
        b.window
      ) +
        runSuffix(b.runId),
      item(
        EvidenceType.GraphPath,
        subject,
        pathPayloadRef(b.window, p.maxPathDepth),
        b.runId,
        uri(
          Definitions.Path,
          b.runId.value,
          b.windowText,
          "depth-" + p.maxPathDepth,
          p.from.value,
          p.to.value
        ),
        "path-finder",
        Definitions.Path,
        graphPath = Some(graphPath)
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.Path,
      b.runId,
      Some(b.window),
      EvidencePayload.Path(p)
    )
  }

  def work(run: RunId, w: FixtureWork): EvidenceRecord =
    EvidenceRecord(
      "EV-W-" + w.label.stripPrefix("W"),
      item(
        EvidenceType.WorkRecord,
        w.id.value,
        Definitions.Work,
        run,
        uri(Definitions.Work, w.id.value),
        "collaboration-metrics",
        Definitions.Work,
        workId = Some(w.id)
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.Work,
      run,
      None,
      EvidencePayload.Work(w)
    )

  def identity(run: RunId, r: FixtureResearcher): EvidenceRecord =
    EvidenceRecord(
      "EV-I-" + r.label,
      item(
        EvidenceType.IdentityMatch,
        r.id.value,
        Definitions.Identity,
        run,
        uri(Definitions.Identity, r.id.value),
        "researcher-resolver",
        Definitions.Identity
      ),
      EvidenceKind.DETERMINISTIC,
      Definitions.Identity,
      run,
      None,
      EvidencePayload.Identity(r)
    )

  def semantic(s: SemanticContextItem): EvidenceRecord =
    EvidenceRecord(
      s.displayLabel,
      item(
        s.documentType,
        s.subjectId,
        s.chunkId.value,
        s.runId,
        s.sourcePointer,
        "semantic-context-fake",
        s.index,
        chunkId = Some(s.chunkId),
        score = s.score,
        text = Some(s.text),
        modelVersion = Some(s.embeddingModel)
      ),
      EvidenceKind.SEMANTIC,
      s.index,
      s.runId,
      None,
      EvidencePayload.Semantic(s)
    )
}

/** Maps retrieval results to core evidence, keeps deterministic and semantic evidence apart, and
  * enforces the bundle bound (BUNDLE_OVER_BUDGET).
  */
final class EvidenceBuilder(config: RuntimeConfig, fixture: RuntimeFixture) {
  val catalogue = new EvidenceCatalogue(fixture)

  def build(
      plan: RuntimePlan,
      resolution: Resolution,
      deterministic: Vector[EvidenceRecord],
      semantic: Vector[EvidenceRecord]
  ): Either[RuntimeFailure, EvidenceSet] = {
    val det = deterministic.distinctBy(_.id)
    val semIds = det.map(_.id).toSet
    val sem = semantic.distinctBy(_.id).filterNot(r => semIds.contains(r.id))
    val total = det.size + sem.size
    if (total > config.maxBundleItems)
      Left(
        RuntimeFailure(
          RuntimeErrorCode.BUNDLE_OVER_BUDGET,
          StageName.EVIDENCE,
          "the bundle would hold " + total + " items; the configured bound is " + config.maxBundleItems
        )
      )
    else {
      val all = det ++ sem
      val researcherIds = (resolution.resolvedIds.map(_.value) ++ all.flatMap { r =>
        r.payload match {
          case EvidencePayload.Metrics(m)  => Vector(m.researcherId.value)
          case EvidencePayload.Bridge(p)   => Vector(p.researcherId.value)
          case EvidencePayload.Identity(x) => Vector(x.id.value)
          case EvidencePayload.Edge(e)     => Vector(e.researcherA.value, e.researcherB.value)
          case EvidencePayload.Path(p) => p.nodes.map(_.value) ++ Vector(p.from.value, p.to.value)
          case _                       => Vector.empty
        }
      }).distinct.sorted(UnsignedUtf8.ordering).flatMap(s => ResearcherId.parse(s).toOption)
      val confidences = resolution.names.flatMap(_.resolved.map(_.confidence))
      val result = for {
        bundleId <- StableIds.evidenceBundleId(plan.queryId, all.map(_.item.evidenceId))
        src <- SourceRef.create(SourceType.UserQuery, FixtureName, plan.queryId.value)
        prov <- Provenance.create(
          FixtureName + "." + SyntheticFixtureLabel + ".evidence-builder",
          Vector(src),
          None,
          plan.binding.runId,
          Some("p9-evidence-builder-v1"),
          None,
          None,
          None
        )
        bundle <- EvidenceBundle.create(
          bundleId,
          plan.queryId,
          researcherIds,
          det.map(_.item.evidenceId),
          sem.map(_.item.evidenceId),
          Some(plan.window),
          if (confidences.isEmpty) None else Some(confidences.min),
          prov
        )
      } yield EvidenceSet(bundle, all)
      result.left.map(e =>
        RuntimeFailure(RuntimeErrorCode.INTERNAL_ERROR, StageName.EVIDENCE, e.mkString("; "))
      )
    }
  }
}
