package scholarchain.rag.runtime

import java.util.Locale

import scholarchain.domain.*

enum ResolutionDecision {
  case RESOLVED, AMBIGUOUS, NOT_FOUND
}

/** One identity candidate with the facts used for disambiguation (assignment lines 1508-1512).
  * `sourceIdentifiers` holds the registry's source identifiers; the fixture has only the `scr1:`
  * ID.
  */
final case class IdentityCandidate(
    researcherId: ResearcherId,
    displayName: String,
    institution: String,
    confidence: Double,
    sourceIdentifiers: Vector[String]
)

final case class NameResolution(
    position: Int,
    query: NameQuery,
    candidates: Vector[IdentityCandidate],
    decision: ResolutionDecision,
    resolved: Option[IdentityCandidate],
    basis: String
)

enum TopicDecision {
  case NO_TOPIC, UNRESOLVED, RESOLVED
}

final case class TopicResolution(decision: TopicDecision, topicIds: Vector[String], basis: String) {
  def constraint: TopicConstraint = decision match {
    case TopicDecision.NO_TOPIC   => TopicConstraint.NoTopic
    case TopicDecision.UNRESOLVED => TopicConstraint.Unresolved
    case TopicDecision.RESOLVED   => TopicConstraint.Resolved(topicIds)
  }
}

final case class Resolution(names: Vector[NameResolution], topic: TopicResolution) {
  def resolvedIds: Vector[ResearcherId] = names.flatMap(_.resolved.map(_.researcherId))
  def ambiguous: Vector[NameResolution] = names.filter(_.decision == ResolutionDecision.AMBIGUOUS)
  def missing: Vector[NameResolution] = names.filter(_.decision == ResolutionDecision.NOT_FOUND)
  def allResolved: Boolean = names.forall(_.decision == ResolutionDecision.RESOLVED)
}

/** Exact-match resolver over the identity registry. A name matches after trimming and case folding
  * (Locale.ROOT lower case), never by similarity. Two or more candidates are AMBIGUOUS unless an
  * institution qualifier leaves exactly one; no candidate is NOT_FOUND. It never guesses. The
  * fixture has no topic registry, so every requested topic is UNRESOLVED.
  */
final class ResearcherResolver(registry: IdentityRegistryPort) {

  private def fold(s: String): String = s.trim.toLowerCase(Locale.ROOT)

  def resolve(plan: RuntimePlan): Either[StoreError, Resolution] =
    registry.allEntries().map { entries =>
      val names = plan.names.zipWithIndex.map { case (q, i) =>
        val candidates = entries
          .filter(e => fold(e.displayName) == fold(q.name))
          .sortBy(_.id.value)(UnsignedUtf8.ordering)
          .map(e =>
            IdentityCandidate(e.id, e.displayName, e.institution, e.confidence, Vector(e.id.value))
          )
        val narrowed = q.institutionQualifier match {
          case Some(inst) => candidates.filter(c => fold(c.institution) == fold(inst))
          case None       => candidates
        }
        val (decision, basis) =
          if (candidates.isEmpty) (ResolutionDecision.NOT_FOUND, "no registry entry has this name")
          else if (narrowed.isEmpty)
            (
              ResolutionDecision.NOT_FOUND,
              "the institution qualifier matches no candidate with this name"
            )
          else if (narrowed.size > 1)
            (ResolutionDecision.AMBIGUOUS, "more than one registry entry has this name")
          else if (q.institutionQualifier.isDefined && candidates.size > 1)
            (
              ResolutionDecision.RESOLVED,
              "exact name match narrowed to one candidate by the institution qualifier"
            )
          else (ResolutionDecision.RESOLVED, "exact name match with a single candidate")
        val resolved = if (decision == ResolutionDecision.RESOLVED) narrowed.headOption else None
        NameResolution(i, q, candidates, decision, resolved, basis)
      }
      val topic =
        if (!plan.topicRequested)
          TopicResolution(TopicDecision.NO_TOPIC, Vector.empty, "no topic requested")
        else
          TopicResolution(
            TopicDecision.UNRESOLVED,
            Vector.empty,
            "the fixture has no topic registry and no topic evidence, so the topic filter cannot be applied"
          )
      Resolution(names, topic)
    }
}
