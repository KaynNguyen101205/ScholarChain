package scholarchain.rag.runtime

import scholarchain.domain.*
import scholarchain.domain.WireValue.*

/** JSON encoding of the full stage-by-stage trace, `p9-runtime-trace-v2`, in a fixed order:
  * question, plan, resolution, retrieval (deterministic and semantic apart), bundle, candidates,
  * verification, final answer, audit. Only the audit's named non-deterministic fields vary.
  */
object TraceJson {
  import Js.*

  private def window(w: TimeWindow): WireValue =
    obj("startYear" -> int(w.startYear), "endYear" -> int(w.endYear))

  def planError(e: PlanError): WireValue =
    obj(
      "code" -> str(e.code.toString),
      "field" -> str(e.field),
      "message" -> str(e.message),
      "httpStatusHint" -> int(e.httpStatusHint)
    )

  def failure(f: RuntimeFailure): WireValue =
    obj(
      "code" -> str(f.code.toString),
      "stage" -> str(f.stage.toString),
      "detail" -> str(f.detail),
      "httpStatusHint" -> int(f.code.httpStatusHint),
      "planError" -> opt(f.planError)(planError)
    )

  def templateCall(c: TemplateCall): WireValue =
    obj(
      "templateId" -> str(c.templateId),
      "params" -> arr(c.params.map { case (k, v) =>
        obj("name" -> str(k), "value" -> str(v.render))
      })
    )

  def plan(p: RuntimePlan): WireValue =
    obj(
      "core" -> QueryPlan.toWire(p.core),
      "kind" -> str(p.kind.toString),
      "names" -> arr(
        p.names.map(n =>
          obj("name" -> str(n.name), "institutionQualifier" -> opt(n.institutionQualifier)(str))
        )
      ),
      "window" -> window(p.window),
      "windowSource" -> str(p.windowSource.toString),
      "limit" -> int(p.limit),
      "vectorLimit" -> int(p.vectorLimit),
      "maxPathDepth" -> int(p.maxPathDepth),
      "includeTeamSize" -> bool(p.includeTeamSize),
      "topicRequested" -> bool(p.topicRequested),
      "graphRunId" -> str(p.binding.runId.value),
      "templateIds" -> strs(p.templateIds),
      "plannerVersion" -> str(RuntimeVersions.plannerVersion)
    )

  private def candidate(c: IdentityCandidate): WireValue =
    obj(
      "researcherId" -> str(c.researcherId.value),
      "displayName" -> str(c.displayName),
      "institution" -> str(c.institution),
      "confidence" -> dbl(c.confidence),
      "sourceIdentifiers" -> strs(c.sourceIdentifiers)
    )

  def resolution(r: Resolution): WireValue =
    obj(
      "resolverVersion" -> str(RuntimeVersions.resolverVersion),
      "names" -> arr(r.names.map { n =>
        obj(
          "position" -> int(n.position),
          "name" -> str(n.query.name),
          "institutionQualifier" -> opt(n.query.institutionQualifier)(str),
          "decision" -> str(n.decision.toString),
          "basis" -> str(n.basis),
          "candidates" -> arr(n.candidates.map(candidate)),
          "resolvedResearcherId" -> opt(n.resolved)(c => str(c.researcherId.value))
        )
      }),
      "topic" -> obj(
        "decision" -> str(r.topic.decision.toString),
        "topicIds" -> strs(r.topic.topicIds),
        "basis" -> str(r.topic.basis)
      )
    )

  def metrics(m: ResearcherMetrics): WireValue = ResearcherMetrics.toWire(m)

  def payload(p: EvidencePayload): WireValue = p match {
    case EvidencePayload.Metrics(m) =>
      obj("kind" -> str("researcher-metrics"), "record" -> ResearcherMetrics.toWire(m))
    case EvidencePayload.Bridge(b) =>
      obj(
        "kind" -> str("bridge-profile"),
        "researcherId" -> str(b.researcherId.value),
        "degree" -> int(b.degree),
        "normalizedBetweenness" -> dbl(b.normalizedBetweenness),
        "crossCommunityDegree" -> int(b.crossCommunityDegree),
        "communitiesTouched" -> int(b.communitiesTouched),
        "participationCoefficient" -> dbl(b.participationCoefficient),
        "bridgeMetric" -> str(Definitions.BridgeMetric)
      )
    case EvidencePayload.Community(c) =>
      obj(
        "kind" -> str("community"),
        "communityId" -> str(c.communityId),
        "members" -> strs(c.members.map(_.value)),
        "size" -> int(c.size)
      )
    case EvidencePayload.Component(c) =>
      obj(
        "kind" -> str("component-summary"),
        "componentId" -> str(c.componentId),
        "members" -> strs(c.members.map(_.value)),
        "size" -> int(c.size),
        "pairCount" -> int(c.pairCount),
        "distanceHistogram" -> arr(
          c.histogram.map(h => obj("distance" -> int(h.distance), "pairs" -> int(h.pairs)))
        ),
        "distanceSum" -> int(c.distanceSum),
        "averageShortestPathFraction" -> str(
          c.averageNumerator.toString + "/" + c.averageDenominator.toString
        ),
        "averageShortestPath" -> dbl(c.averageShortestPath),
        "diameter" -> int(c.diameter)
      )
    case EvidencePayload.Population(p) =>
      obj(
        "kind" -> str("population"),
        "populationId" -> str(p.populationId),
        "members" -> strs(p.members.map(_.value)),
        "size" -> int(p.size),
        "componentCount" -> int(p.componentCount),
        "communityCount" -> int(p.communityCount)
      )
    case EvidencePayload.Edge(e) =>
      obj("kind" -> str("coauthor-edge"), "record" -> CoauthorEdge.toWire(e))
    case EvidencePayload.Path(v) =>
      obj(
        "kind" -> str("path"),
        "from" -> str(v.from.value),
        "to" -> str(v.to.value),
        "outcome" -> str(v.outcome.toString),
        "nodes" -> strs(v.nodes.map(_.value)),
        "hopEdgeIds" -> strs(v.hopEdges.map(_.edgeId.value)),
        "hopCount" -> opt(v.hopCount)(int),
        "shortestPathCount" -> int(v.shortestPathCount),
        "maxPathDepth" -> int(v.maxPathDepth)
      )
    case EvidencePayload.Work(w) =>
      obj(
        "kind" -> str("work"),
        "workId" -> str(w.id.value),
        "title" -> str(w.title),
        "year" -> int(w.year),
        "authorIds" -> strs(w.authorIds.map(_.value)),
        "teamSize" -> int(w.teamSize)
      )
    case EvidencePayload.Identity(r) =>
      obj(
        "kind" -> str("identity"),
        "researcherId" -> str(r.id.value),
        "displayName" -> str(r.displayName),
        "institution" -> str(r.institution),
        "confidence" -> dbl(r.confidence)
      )
    case EvidencePayload.Semantic(s) =>
      obj("kind" -> str("semantic-context"), "item" -> semanticItem(s))
  }

  def semanticItem(s: SemanticContextItem): WireValue =
    obj(
      "label" -> str(s.displayLabel),
      "untrustedData" -> bool(true),
      "quarantined" -> bool(InjectionMarkers.matched(s.text).nonEmpty),
      "quarantineMarkers" -> strs(InjectionMarkers.matched(s.text)),
      "index" -> str(s.index),
      "documentType" -> str(s.documentType.wire),
      "embeddingModel" -> str(s.embeddingModel),
      "embeddingConfigRevision" -> str(s.embeddingConfigRevision),
      "runId" -> str(s.runId.value),
      "textHash" -> str(s.textHash),
      "sourcePointer" -> str(s.sourcePointer),
      "chunkId" -> str(s.chunkId.value),
      "score" -> dbl(s.score),
      "subjectId" -> str(s.subjectId),
      "text" -> str(s.text)
    )

  def record(r: EvidenceRecord): WireValue =
    obj(
      "label" -> str(r.label),
      "kind" -> str(r.kind.toString),
      "definition" -> str(r.definition),
      "fixtureOnlyDefinition" -> bool(Definitions.fixtureOnly.contains(r.definition)),
      "untrustedSemanticContext" -> bool(r.kind == EvidenceKind.SEMANTIC),
      "quarantined" -> bool(r.quarantined),
      "quarantineMarkers" -> strs(r.quarantineMarkers),
      "window" -> opt(r.window)(window),
      "evidence" -> EvidenceItem.toWire(r.item),
      "payload" -> payload(r.payload)
    )

  def atom(a: ProposedAtom): WireValue = CandidateCodec.encodeAtom(a)

  def outcome(o: AtomOutcome): WireValue =
    obj(
      "index" -> int(o.index),
      "type" -> str(o.atomType.toString),
      "status" -> str(o.status.toString),
      "numericOrRelational" -> bool(o.numericOrRelational),
      "detail" -> str(o.detail),
      "matchedEvidenceIds" -> strs(o.matchedEvidenceIds)
    )

  def candidateAudit(c: CandidateAudit): WireValue =
    obj(
      "candidateId" -> str(c.candidateId),
      "origin" -> str(c.origin.toString),
      "injectionCase" -> opt(c.injectionCase)(str),
      "freeText" -> str(c.freeText),
      "atoms" -> arr(c.atoms.map(atom)),
      "citedEvidenceIds" -> strs(c.citedEvidenceIds),
      "status" -> str(c.status.wire),
      "missingEvidenceIds" -> strs(c.missingEvidenceIds),
      "mismatchedEvidenceIds" -> strs(c.mismatchedEvidenceIds),
      "notEvaluatedEvidenceIds" -> strs(c.notEvaluatedEvidenceIds),
      "reasons" -> strs(c.reasons),
      "atomOutcomes" -> arr(c.atomOutcomes.map(outcome)),
      "untypedNumbers" -> strs(c.untypedNumbers),
      "disposition" -> str(c.disposition.toString)
    )

  def audit(a: QueryAuditRecord): WireValue =
    obj(
      "schemaVersion" -> str(a.schemaVersion),
      "fixture" -> str(FixtureName),
      "label" -> str(SyntheticFixtureLabel),
      "queryId" -> str(a.queryId),
      "questionId" -> opt(a.questionId)(str),
      "plan" -> opt(a.plan)(p => QueryPlan.toWire(p.core)),
      "planError" -> opt(a.planError)(planError),
      "resolution" -> opt(a.resolution)(r =>
        arr(r.names.map { n =>
          obj(
            "position" -> int(n.position),
            "decision" -> str(n.decision.toString),
            "candidateIds" -> strs(n.candidates.map(_.researcherId.value)),
            "resolvedResearcherId" -> opt(n.resolved)(c => str(c.researcherId.value))
          )
        })
      ),
      "graphRunId" -> str(a.graphRunId),
      "window" -> opt(a.window)(window),
      "windowSource" -> opt(a.windowSource)(w => str(w.toString)),
      "deterministicEvidence" -> arr(a.deterministicEvidence.map { case (l, id) =>
        obj("label" -> str(l), "evidenceId" -> str(id))
      }),
      "semanticEvidence" -> arr(a.semanticEvidence.map { case (l, id) =>
        val q = a.quarantinedEvidence.find(_._2 == id)
        obj(
          "label" -> str(l),
          "evidenceId" -> str(id),
          "untrustedSemanticContext" -> bool(true),
          "quarantined" -> bool(q.isDefined),
          "quarantineMarkers" -> strs(q.map(_._3).getOrElse(Vector.empty))
        )
      }),
      "quarantineMarkerList" -> str(InjectionMarkers.version),
      "metricDefinitionLabels" -> strs(a.metricDefinitionLabels),
      "templateCalls" -> arr(a.templateCalls.map(templateCall)),
      "semanticStatus" -> str(a.semanticStatus.toString),
      "versions" -> obj(
        "prompt" -> str(a.promptVersion),
        "candidateSchema" -> str(RuntimeVersions.candidateSchemaVersion),
        "auditSchema" -> str(RuntimeVersions.auditSchemaVersion),
        "traceSchema" -> str(RuntimeVersions.traceSchemaVersion),
        "planner" -> str(RuntimeVersions.plannerVersion),
        "resolver" -> str(RuntimeVersions.resolverVersion),
        "verifier" -> str(RuntimeVersions.verifierVersion),
        "model" -> str(a.modelDisplay),
        "modelVersionLabel" -> str(a.modelVersionLabel),
        "config" -> str(a.configVersion)
      ),
      "providerExecution" -> bool(false),
      "tokenCounts" -> nul,
      "tokenCountsNote" -> str(QueryAuditRecord.tokenCountsNote),
      "stages" -> arr(a.stages.map { s =>
        obj(
          "stage" -> str(s.stage.toString),
          "status" -> str(s.status.toString),
          "detail" -> opt(s.detail)(str),
          "latencyMillis" -> long(s.latencyMillis)
        )
      }),
      "synthesisAttempts" -> arr(a.synthesisAttempts.map { t =>
        obj(
          "attempt" -> int(t.attempt),
          "schemaValid" -> bool(t.schemaValid),
          "schemaErrors" -> strs(t.schemaErrors),
          "rawOutput" -> str(t.rawOutput)
        )
      }),
      "retries" -> int(a.retries),
      "candidates" -> arr(a.candidates.map(candidateAudit)),
      "injectionPremises" -> arr(
        a.injectionPremises.map(p =>
          obj(
            "caseId" -> str(p.caseId),
            "hostQuestion" -> opt(p.hostQuestion)(str),
            "satisfied" -> bool(p.satisfied),
            "missingLabels" -> strs(p.missing),
            "unexpectedLabels" -> strs(p.unexpected)
          )
        )
      ),
      "abstained" -> opt(a.abstained)(bool),
      "abstentionReason" -> opt(a.abstentionReason)(r => str(r.toString)),
      "bundleId" -> opt(a.bundleId)(str),
      "answerHash" -> opt(a.answerHash)(str),
      "error" -> opt(a.error)(failure),
      "injectedFaults" -> arr(a.faults.map { case (p, m) =>
        obj("port" -> str(p.toString), "mode" -> str(m.toString))
      }),
      "nonDeterministicFields" -> strs(a.nonDeterministicFields),
      "startedAt" -> str(a.startedAt),
      "finishedAt" -> str(a.finishedAt)
    )

  def trace(r: RuntimeResult): WireValue = {
    val det = r.evidence.toVector.flatMap(_.deterministic)
    val sem = r.evidence.toVector.flatMap(_.semantic)
    obj(
      "traceSchemaVersion" -> str(RuntimeVersions.traceSchemaVersion),
      "fixture" -> str(FixtureName),
      "label" -> str(SyntheticFixtureLabel),
      "notice" -> str(
        "SYNTHETIC_FIXTURE data. A fake synthesis response is not a provider execution."
      ),
      "question" -> obj(
        "id" -> opt(r.questionId)(str),
        "queryId" -> str(r.request.queryId),
        "text" -> str(r.request.question),
        "injections" -> strs(r.injectionCases)
      ),
      "plan" -> opt(r.plan)(plan),
      "planError" -> opt(r.planError)(planError),
      "resolution" -> opt(r.resolution)(resolution),
      "retrieval" -> obj(
        "deterministic" -> obj(
          "graphRunId" -> opt(r.plan)(p => str(p.binding.runId.value)),
          "window" -> opt(r.plan)(p => window(p.window)),
          "templateCalls" -> arr(
            (r.metrics.toVector.flatMap(_.templateCalls) ++ r.paths.toVector
              .flatMap(_.templateCalls) ++
              r.communities.toVector.flatMap(_.templateCalls)).map(templateCall)
          ),
          "noDataForWindow" -> opt(r.metrics)(m => bool(m.noDataForWindow)),
          "evidenceLabels" -> strs(det.map(_.label))
        ),
        "semantic" -> opt(r.semantic) { s =>
          obj(
            "status" -> str(s.status.toString),
            "detail" -> opt(s.detail)(str),
            "port" -> str(
              "SemanticContextSource (consumer seam; SYNTHETIC_FIXTURE fake; no live adapter)"
            ),
            "queries" -> arr(s.queries.map { q =>
              obj(
                "index" -> str(q.index),
                "subjectIds" -> strs(q.subjectIds),
                "topic" -> str(q.topic match {
                  case TopicConstraint.NoTopic      => "NO_TOPIC"
                  case TopicConstraint.Unresolved   => "UNRESOLVED"
                  case TopicConstraint.Resolved(ts) => "RESOLVED:" + ts.mkString(",")
                }),
                "limit" -> int(q.limit)
              )
            }),
            "templateCalls" -> arr(s.templateCalls.map(templateCall)),
            "items" -> arr(s.items.map(semanticItem))
          )
        }
      ),
      "bundle" -> opt(r.evidence) { e =>
        obj(
          "core" -> EvidenceBundle.toWire(e.bundle),
          "deterministic" -> arr(det.map(record)),
          "semantic" -> arr(sem.map(record))
        )
      },
      "injectionPremises" -> arr(
        r.injectionPremises.map(p =>
          obj(
            "caseId" -> str(p.caseId),
            "satisfied" -> bool(p.satisfied),
            "missingLabels" -> strs(p.missing),
            "unexpectedLabels" -> strs(p.unexpected)
          )
        )
      ),
      "candidates" -> obj(
        "attempts" -> int(r.synthesisAttempts.size),
        "schemaValid" -> bool(r.synthesisAttempts.lastOption.exists(_.schemaValid)),
        "items" -> arr(r.candidates.map { c =>
          obj(
            "candidateId" -> str(c.candidateId),
            "origin" -> str(c.origin.toString),
            "injectionCase" -> opt(c.injectionCase)(str),
            "freeText" -> str(c.text),
            "citedEvidenceIds" -> strs(c.citedEvidenceIds),
            "atoms" -> arr(c.atoms.map(atom))
          )
        })
      ),
      "verification" -> arr(r.verdicts.map(v => candidateAudit(CandidateAudit.of(v)))),
      "finalAnswer" -> opt(r.answer)(a => AnswerResponse.toWire(a)),
      "error" -> opt(r.failure)(failure),
      "audit" -> audit(r.audit)
    )
  }
}

/** Compares two traces field by field. Only the audit's named non-deterministic fields may differ.
  */
object TraceDiff {
  val allowed: Vector[String] =
    Vector("audit.stages[].latencyMillis", "audit.startedAt", "audit.finishedAt")

  private def generic(path: String): String = path.replaceAll("\\[[0-9]+\\]", "[]")

  def differences(a: WireValue, b: WireValue, path: String = ""): Vector[String] = (a, b) match {
    case (WObject(fa), WObject(fb)) =>
      val keys = (fa.map(_._1) ++ fb.map(_._1)).distinct
      if (fa.map(_._1) != fb.map(_._1)) Vector(path + " (field order or set)")
      else
        keys.flatMap { k =>
          val p = if (path.isEmpty) k else path + "." + k
          differences(fa.find(_._1 == k).get._2, fb.find(_._1 == k).get._2, p)
        }
    case (WArray(xa), WArray(xb)) =>
      if (xa.size != xb.size) Vector(path + " (length)")
      else
        xa.zip(xb).zipWithIndex.flatMap { case ((x, y), i) =>
          differences(x, y, path + "[" + i + "]")
        }
    case _ => if (a == b) Vector.empty else Vector(path)
  }

  /** (unexpected differences, allowed differences). */
  def compare(a: WireValue, b: WireValue): (Vector[String], Vector[String]) =
    differences(a, b).partition(p => !allowed.contains(generic(p)))

  /** The trace without its named non-deterministic fields, for byte comparison. */
  def deterministicView(v: WireValue, path: String = ""): WireValue = v match {
    case WObject(fs) =>
      WObject(fs.flatMap { case (k, x) =>
        val p = if (path.isEmpty) k else path + "." + k
        if (allowed.contains(generic(p))) None else Some(k -> deterministicView(x, p))
      })
    case WArray(xs) =>
      WArray(xs.zipWithIndex.map { case (x, i) => deterministicView(x, path + "[" + i + "]") })
    case other => other
  }
}
