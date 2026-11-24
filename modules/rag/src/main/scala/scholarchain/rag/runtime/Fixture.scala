package scholarchain.rag.runtime

import java.nio.charset.StandardCharsets

import scholarchain.domain.*

/** The graph run and window a store view is pinned to. */
final case class GraphBinding(runId: RunId, window: TimeWindow) {
  def windowText: String = s"${window.startYear}-${window.endYear}"
}

final case class FixtureRun(label: String, runId: RunId, role: String)
final case class FixtureWindow(label: String, window: TimeWindow, isDefault: Boolean)

final case class FixtureResearcher(
    label: String,
    id: ResearcherId,
    displayName: String,
    institution: String,
    confidence: Double
)

final case class FixtureWork(
    label: String,
    id: WorkId,
    year: Int,
    title: String,
    authorIds: Vector[ResearcherId]
) {
  def teamSize: Int = authorIds.size
}

final case class SemanticDoc(
    label: String,
    index: String,
    documentType: EvidenceType,
    subjectId: String,
    score: Double,
    text: String
)

/** Section 5.4 fields that EV-B carries. Betweenness and coreness stay on ResearcherMetrics. */
final case class BridgeProfile(
    researcherId: ResearcherId,
    degree: Int,
    normalizedBetweenness: Double,
    crossCommunityDegree: Int,
    communitiesTouched: Int,
    participationCoefficient: Double
)

final case class CommunityRecord(communityId: String, members: Vector[ResearcherId]) {
  def size: Int = members.size
}

final case class DistanceBucket(distance: Int, pairs: Int)

final case class ComponentSummary(
    componentId: String,
    members: Vector[ResearcherId],
    pairCount: Int,
    histogram: Vector[DistanceBucket],
    distanceSum: Int,
    averageNumerator: Int,
    averageDenominator: Int,
    diameter: Int
) {
  def size: Int = members.size
  def averageShortestPath: Double = averageNumerator.toDouble / averageDenominator.toDouble
}

final case class PopulationRecord(
    populationId: String,
    members: Vector[ResearcherId],
    componentCount: Int,
    communityCount: Int
) {
  def size: Int = members.size
}

enum PathOutcome {
  case FOUND, NO_PATH_DIFFERENT_COMPONENTS, NO_PATH_WITHIN_DEPTH
}

/** An unbounded shortest-path record for an ordered pair, as the Phase 6 stand-in stores it. */
final case class PathRecord(
    from: ResearcherId,
    to: ResearcherId,
    outcome: PathOutcome,
    nodes: Vector[ResearcherId],
    hopCount: Option[Int],
    shortestPathCount: Int
)

/** Record 002 §0-§5, loaded from the SYNTHETIC_FIXTURE resource files. Derived values (metrics,
  * edges, paths, components, communities, bridge profiles) are transcriptions of the hand-derived
  * values and stand in for Phase 6 outputs; they are never recomputed here.
  */
final case class RuntimeFixture(
    name: String,
    label: String,
    runs: Vector[FixtureRun],
    boundRun: RunId,
    windows: Vector[FixtureWindow],
    defaultWindow: TimeWindow,
    currentYear: Int,
    researchers: Vector[FixtureResearcher],
    works: Vector[FixtureWork],
    semanticDocs: Vector[SemanticDoc],
    embeddingModel: String,
    embeddingConfigRevision: String,
    semanticRunId: RunId,
    edgePolicyVersion: String,
    metricVersion: String,
    bridgeMeasureName: String,
    metrics: Map[GraphBinding, Vector[ResearcherMetrics]],
    edges: Map[GraphBinding, Vector[CoauthorEdge]],
    bridgeProfiles: Map[GraphBinding, Vector[BridgeProfile]],
    communities: Map[GraphBinding, Vector[CommunityRecord]],
    components: Map[GraphBinding, Vector[ComponentSummary]],
    populations: Map[GraphBinding, PopulationRecord],
    paths: Map[GraphBinding, Vector[PathRecord]],
    questions: Vector[FixtureQuestion]
) {
  def researcher(id: ResearcherId): Option[FixtureResearcher] = researchers.find(_.id == id)
  def researcherByLabel(label: String): FixtureResearcher =
    researchers
      .find(_.label == label)
      .getOrElse(throw new NoSuchElementException("no fixture researcher " + label))
  def labelOf(id: String): Option[String] = researchers.find(_.id.value == id).map(_.label)
  def work(id: WorkId): Option[FixtureWork] = works.find(_.id == id)
  def workByLabel(label: String): FixtureWork =
    works.find(_.label == label).getOrElse(throw new NoSuchElementException("no work " + label))
  def runByLabel(label: String): RunId =
    runs.find(_.label == label).map(_.runId).getOrElse(throw new NoSuchElementException(label))
  def windowByLabel(label: String): TimeWindow =
    windows.find(_.label == label).map(_.window).getOrElse(throw new NoSuchElementException(label))
  def windowLabel(w: TimeWindow): Option[String] = windows.find(_.window == w).map(_.label)
  def runLabel(r: RunId): Option[String] = runs.find(_.runId == r).map(_.label)
  def question(id: String): Option[FixtureQuestion] = questions.find(_.id == id)
}

final case class FixtureQuestion(id: String, queryId: String, text: String)

object RuntimeFixture {
  val resourceDir: String = "runtime/" + FixtureName

  val resourceFiles: Vector[String] = Vector(
    "fixture.json",
    "researchers.json",
    "works.json",
    "semantic-corpus.json",
    "edges.json",
    "metrics.json",
    "bridge-profiles.json",
    "communities-components.json",
    "paths.json",
    "questions.json"
  )

  def readResource(file: String): String = {
    val path = resourceDir + "/" + file
    val in = Option(getClass.getClassLoader.getResourceAsStream(path))
      .getOrElse(throw new FixtureFormatError("missing classpath resource " + path))
    try new String(in.readAllBytes(), StandardCharsets.UTF_8)
    finally in.close()
  }

  private def json(file: String): WireValue = Jr.parse(readResource(file), file)

  private def orFail[A](what: String)(e: Either[Vector[ValidationError], A]): A = e match {
    case Right(v)     => v
    case Left(errors) => throw new FixtureFormatError(what + ": " + errors.mkString("; "))
  }

  private def checkLabel(v: WireValue, file: String): Unit = {
    val f = Jr.strField(v, "fixture", file)
    val l = Jr.strField(v, "label", file)
    if (f != FixtureName || l != SyntheticFixtureLabel)
      throw new FixtureFormatError(
        file + ": not labelled " + FixtureName + " / " + SyntheticFixtureLabel
      )
  }

  /** Provenance for a fixture record. The producer and source make the synthetic origin visible. */
  def provenance(
      stage: String,
      recordPath: String,
      runId: RunId,
      policyVersion: String,
      textHash: Option[String] = None,
      modelVersion: Option[String] = None
  ): Provenance =
    orFail("provenance " + recordPath)(
      for {
        src <- SourceRef.create(SourceType.ScholarchainDerived, FixtureName, recordPath)
        p <- Provenance.create(
          FixtureName + "." + SyntheticFixtureLabel + "." + stage,
          Vector(src),
          None,
          runId,
          Some(policyVersion),
          modelVersion,
          None,
          textHash
        )
      } yield p
    )

  lazy val load: RuntimeFixture = loadFromResources()

  def loadFromResources(): RuntimeFixture = {
    val fx = json("fixture.json")
    checkLabel(fx, "fixture.json")
    val runs = Jr.arrField(fx, "graphRuns", "fixture.json").map { r =>
      FixtureRun(
        Jr.strField(r, "label", "graphRuns"),
        orFail("runId")(RunId.parse(Jr.strField(r, "runId", "graphRuns"))),
        Jr.strField(r, "role", "graphRuns")
      )
    }
    val boundLabel = Jr.strField(fx, "boundRun", "fixture.json")
    val boundRun = runs.find(_.label == boundLabel).map(_.runId).get
    val windows = Jr.arrField(fx, "windows", "fixture.json").map { w =>
      FixtureWindow(
        Jr.strField(w, "label", "windows"),
        orFail("window")(
          TimeWindow
            .create(Jr.intField(w, "startYear", "windows"), Jr.intField(w, "endYear", "windows"))
        ),
        Jr.bool(Jr.get(w, "default", "windows"), "windows.default")
      )
    }
    val defaultWindow = windows.find(_.isDefault).map(_.window).get
    def runL(l: String): RunId = runs.find(_.label == l).map(_.runId).get
    def winL(l: String): TimeWindow = windows.find(_.label == l).map(_.window).get

    val rj = json("researchers.json")
    checkLabel(rj, "researchers.json")
    val researchers = Jr.arrField(rj, "researchers", "researchers.json").map { r =>
      FixtureResearcher(
        Jr.strField(r, "label", "researchers"),
        orFail("researcherId")(ResearcherId.parse(Jr.strField(r, "researcherId", "researchers"))),
        Jr.strField(r, "displayName", "researchers"),
        Jr.strField(r, "institution", "researchers"),
        Jr.dbl(Jr.get(r, "identityConfidence", "researchers"), "identityConfidence")
      )
    }
    def rid(label: String): ResearcherId =
      researchers
        .find(_.label == label)
        .map(_.id)
        .getOrElse(throw new FixtureFormatError("unknown researcher label " + label))

    val wj = json("works.json")
    checkLabel(wj, "works.json")
    val works = Jr.arrField(wj, "works", "works.json").map { w =>
      val authors = Jr.strVector(w, "authors", "works").map(rid)
      val work = FixtureWork(
        Jr.strField(w, "label", "works"),
        orFail("workId")(WorkId.parse(Jr.strField(w, "workId", "works"))),
        Jr.intField(w, "year", "works"),
        Jr.strField(w, "title", "works"),
        authors
      )
      if (work.teamSize != Jr.intField(w, "teamSize", "works"))
        throw new FixtureFormatError(
          "works.json: teamSize disagrees with authors for " + work.label
        )
      work
    }
    def wid(label: String): WorkId =
      works
        .find(_.label == label)
        .map(_.id)
        .getOrElse(throw new FixtureFormatError("unknown work label " + label))

    val sj = json("semantic-corpus.json")
    checkLabel(sj, "semantic-corpus.json")
    val docTypes = Jr
      .fields(Jr.get(sj, "indexDocumentTypes", "semantic-corpus.json"), "indexDocumentTypes")
      .map { case (k, v) =>
        k -> EvidenceType
          .fromWire(Jr.str(v, "indexDocumentTypes"))
          .getOrElse(throw new FixtureFormatError("unknown evidence type"))
      }
      .toMap
    val semanticDocs = Jr.arrField(sj, "documents", "semantic-corpus.json").map { d =>
      val subject = Jr.strField(d, "subject", "documents")
      val subjectId =
        if (subject.startsWith("COM")) "com-fixture-" + subject.stripPrefix("COM")
        else rid(subject).value
      val index = Jr.strField(d, "index", "documents")
      SemanticDoc(
        Jr.strField(d, "label", "documents"),
        index,
        docTypes.getOrElse(index, throw new FixtureFormatError("no document type for " + index)),
        subjectId,
        Jr.dbl(Jr.get(d, "score", "documents"), "score"),
        Jr.strField(d, "text", "documents")
      )
    }

    val ej = json("edges.json")
    checkLabel(ej, "edges.json")
    val edgePolicy = Jr.strField(ej, "edgePolicyVersion", "edges.json")
    val edges = Jr
      .arrField(ej, "slices", "edges.json")
      .map { s =>
        val binding = GraphBinding(
          runL(Jr.strField(s, "run", "slices")),
          winL(Jr.strField(s, "window", "slices"))
        )
        binding -> Jr.arrField(s, "edges", "slices").map { e =>
          val pair = Jr.strVector(e, "pair", "edges").map(rid)
          val (a, b) = (pair(0), pair(1))
          if (UnsignedUtf8.compare(a.value, b.value) >= 0)
            throw new FixtureFormatError("edges.json: pair not canonical " + pair)
          val ws = Jr.strVector(e, "works", "edges").map(wid).sortBy(_.value)(UnsignedUtf8.ordering)
          val edgeId = orFail("edgeId")(StableIds.coauthorEdgeId(a, b, binding.window, edgePolicy))
          orFail("edge")(
            CoauthorEdge.create(
              edgeId,
              a,
              b,
              binding.window.startYear,
              binding.window.endYear,
              Jr.intField(e, "weight", "edges").toLong,
              Jr.intField(e, "firstYear", "edges"),
              Jr.intField(e, "lastYear", "edges"),
              ws,
              None,
              None,
              edgePolicy,
              provenance(
                "path-store",
                "coauthor-edge-v1/" + binding.runId.value + "/" + binding.windowText + "/" + a.value + "/" + b.value,
                binding.runId,
                "coauthor-edge-v1"
              )
            )
          )
        }
      }
      .toMap

    val mj = json("metrics.json")
    checkLabel(mj, "metrics.json")
    val metricVersion = Jr.strField(mj, "metricVersion", "metrics.json")
    val bridgeName = Jr.strField(mj, "bridgeMeasureName", "metrics.json")
    val metrics = Jr
      .arrField(mj, "slices", "metrics.json")
      .map { s =>
        val binding = GraphBinding(
          runL(Jr.strField(s, "run", "slices")),
          winL(Jr.strField(s, "window", "slices"))
        )
        binding -> Jr.arrField(s, "records", "slices").map { m =>
          val p = "metrics"
          val id = rid(Jr.strField(m, "r", p))
          val bridge = Jr.opt(m, "bridgeScore", p).map(v => Jr.dbl(v, p + ".bridgeScore"))
          orFail("metrics " + id.value)(
            ResearcherMetrics.create(
              id,
              Jr.intField(m, "P", p).toLong,
              Jr.intField(m, "C", p).toLong,
              Jr.intField(m, "T", p).toLong,
              Jr.ratio(Jr.get(m, "A_r", p), p + ".A_r"),
              Jr.intField(m, "M", p).toLong,
              Jr.strVector(m, "maxTeamWorks", p).map(wid).sortBy(_.value)(UnsignedUtf8.ordering),
              Jr.intField(m, "W", p).toLong,
              Jr.strField(m, "component", p),
              Jr.intField(m, "componentSize", p).toLong,
              Jr.opt(m, "community", p).map(v => Jr.str(v, p + ".community")),
              bridge,
              bridge.map(_ => bridgeName),
              Jr.opt(m, "coreness", p).map(v => Jr.int(v, p + ".coreness")),
              binding.window.startYear,
              binding.window.endYear,
              metricVersion,
              0L,
              provenance(
                "metrics-store",
                "researcher-metrics-v1/" + binding.runId.value + "/" + binding.windowText + "/" + id.value,
                binding.runId,
                metricVersion
              )
            )
          )
        }
      }
      .toMap

    val bj = json("bridge-profiles.json")
    checkLabel(bj, "bridge-profiles.json")
    val bridgeProfiles = Jr
      .arrField(bj, "slices", "bridge-profiles.json")
      .map { s =>
        val binding = GraphBinding(
          runL(Jr.strField(s, "run", "slices")),
          winL(Jr.strField(s, "window", "slices"))
        )
        binding -> Jr.arrField(s, "profiles", "slices").map { b =>
          val p = "profiles"
          BridgeProfile(
            rid(Jr.strField(b, "r", p)),
            Jr.intField(b, "degree", p),
            Jr.ratio(Jr.get(b, "normalizedBetweenness", p), p),
            Jr.intField(b, "crossCommunityDegree", p),
            Jr.intField(b, "communitiesTouched", p),
            Jr.ratio(Jr.get(b, "participationCoefficient", p), p)
          )
        }
      }
      .toMap

    val cj = json("communities-components.json")
    checkLabel(cj, "communities-components.json")
    val ccSlices = Jr.arrField(cj, "slices", "communities-components.json").map { s =>
      val binding = GraphBinding(
        runL(Jr.strField(s, "run", "slices")),
        winL(Jr.strField(s, "window", "slices"))
      )
      val comms = Jr.arrField(s, "communities", "slices").map { c =>
        val rec = CommunityRecord(
          Jr.strField(c, "communityId", "communities"),
          Jr.strVector(c, "members", "communities").map(rid)
        )
        if (rec.size != Jr.intField(c, "size", "communities"))
          throw new FixtureFormatError("community size disagrees with members: " + rec.communityId)
        rec
      }
      val comps = Jr.arrField(s, "components", "slices").map { c =>
        val p = "components"
        val avg = Jr.get(c, "averageShortestPath", p)
        val rec = ComponentSummary(
          Jr.strField(c, "componentId", p),
          Jr.strVector(c, "members", p).map(rid),
          Jr.intField(c, "pairCount", p),
          Jr.arrField(c, "distanceHistogram", p)
            .map(h => DistanceBucket(Jr.intField(h, "distance", p), Jr.intField(h, "pairs", p))),
          Jr.intField(c, "distanceSum", p),
          Jr.intField(avg, "num", p),
          Jr.intField(avg, "den", p),
          Jr.intField(c, "diameter", p)
        )
        if (rec.size != Jr.intField(c, "size", p))
          throw new FixtureFormatError("component size disagrees with members: " + rec.componentId)
        rec
      }
      val pj = Jr.get(s, "population", "slices")
      val pop = PopulationRecord(
        Jr.strField(pj, "populationId", "population"),
        Jr.strVector(pj, "members", "population").map(rid),
        Jr.intField(pj, "componentCount", "population"),
        Jr.intField(pj, "communityCount", "population")
      )
      if (pop.size != Jr.intField(pj, "size", "population"))
        throw new FixtureFormatError("population size disagrees with members")
      (binding, comms, comps, pop)
    }

    val pthj = json("paths.json")
    checkLabel(pthj, "paths.json")
    val paths = Jr
      .arrField(pthj, "slices", "paths.json")
      .map { s =>
        val binding = GraphBinding(
          runL(Jr.strField(s, "run", "slices")),
          winL(Jr.strField(s, "window", "slices"))
        )
        binding -> Jr.arrField(s, "paths", "slices").map { r =>
          val p = "paths"
          PathRecord(
            rid(Jr.strField(r, "from", p)),
            rid(Jr.strField(r, "to", p)),
            PathOutcome.valueOf(Jr.strField(r, "outcome", p)),
            Jr.strVector(r, "nodes", p).map(rid),
            Jr.opt(r, "hopCount", p).map(v => Jr.int(v, p + ".hopCount")),
            Jr.intField(r, "shortestPathCount", p)
          )
        }
      }
      .toMap

    val qj = json("questions.json")
    checkLabel(qj, "questions.json")
    val questions = Jr.arrField(qj, "questions", "questions.json").map { q =>
      FixtureQuestion(
        Jr.strField(q, "id", "questions"),
        Jr.strField(q, "queryId", "questions"),
        Jr.strField(q, "text", "questions")
      )
    }

    RuntimeFixture(
      name = Jr.strField(fx, "fixture", "fixture.json"),
      label = Jr.strField(fx, "label", "fixture.json"),
      runs = runs,
      boundRun = boundRun,
      windows = windows,
      defaultWindow = defaultWindow,
      currentYear = Jr.intField(fx, "currentYear", "fixture.json"),
      researchers = researchers,
      works = works,
      semanticDocs = semanticDocs,
      embeddingModel = Jr.strField(sj, "embeddingModel", "semantic-corpus.json"),
      embeddingConfigRevision = Jr.strField(sj, "embeddingConfigRevision", "semantic-corpus.json"),
      semanticRunId = runL(Jr.strField(sj, "runLabel", "semantic-corpus.json")),
      edgePolicyVersion = edgePolicy,
      metricVersion = metricVersion,
      bridgeMeasureName = bridgeName,
      metrics = metrics,
      edges = edges,
      bridgeProfiles = bridgeProfiles,
      communities = ccSlices.map(t => t._1 -> t._2).toMap,
      components = ccSlices.map(t => t._1 -> t._3).toMap,
      populations = ccSlices.map(t => t._1 -> t._4).toMap,
      paths = paths,
      questions = questions
    )
  }
}
