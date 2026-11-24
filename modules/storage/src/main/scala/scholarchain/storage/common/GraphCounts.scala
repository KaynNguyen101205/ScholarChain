package scholarchain.storage.common

import scholarchain.domain.*

/** The complete supporting-work set of one coauthor edge, as stored in the supporting-works
  * artifact that `CoauthorEdge.supportingWorksPointer` names. `workIds` is strictly ascending in
  * unsigned UTF-8 order.
  */
final case class SupportingWorks(edgeId: CoauthorEdgeId, workIds: Vector[WorkId])

object SupportingWorks extends WireCodec[SupportingWorks] {
  val typeName = "SupportingWorks"
  val schemaVersion = "storage-supporting-works-v1"

  def create(
      edgeId: CoauthorEdgeId,
      workIds: Vector[WorkId]
  ): Either[Vector[ValidationError], SupportingWorks] = {
    val e = new Errors
    e.nonEmpty("workIds", workIds)
    if (workIds != null && workIds.nonEmpty)
      e.when(
        !UnsignedUtf8.isStrictlyAscending(workIds.map(_.value)),
        "workIds",
        "must be strictly ascending in unsigned UTF-8 order, without duplicates"
      )
    if (e.result.isEmpty) Right(SupportingWorks(edgeId, workIds)) else Left(e.result)
  }

  protected def encodeFields(v: SupportingWorks): Vector[(String, WireValue)] =
    Vector("edgeId" -> Enc.str(v.edgeId.value), "workIds" -> Enc.ids(v.workIds))

  protected def decodeFields(r: ObjReader): SupportingWorks = {
    val edgeId = r.id("edgeId", CoauthorEdgeId)
    val workIds = r.idVector("workIds", WorkId)
    r.finish()
    built(r)(create(edgeId, workIds))
  }
}

/** The ONE definition of an unresolved mention, shared by [[GraphCountCheck]] (over records) and
  * the Neptune `LoadValidation` (over serialized rows), and the meaning of
  * `SuppliedGraphCounts.unresolvedMentions`: a mention whose authorship resolution is UNRESOLVED,
  * REJECTED or CONFLICT, that is, any evaluated outcome other than ACCEPTED. Core keeps
  * `researcherId` absent for exactly these outcomes, so such a mention has no researcher, no
  * AUTHORED and no RESOLVES_TO. An authorship without a resolution ("not evaluated") is not
  * counted; a load refuses it before any file is built.
  */
object UnresolvedMentions {

  val Outcomes: Vector[MatchOutcome] =
    Vector(MatchOutcome.Rejected, MatchOutcome.Unresolved, MatchOutcome.Conflict)

  val Wires: Set[String] = Outcomes.map(_.wire).toSet

  def isUnresolved(resolution: Option[MatchOutcome]): Boolean = resolution.exists(Outcomes.contains)

  def isUnresolvedWire(resolution: String): Boolean = Wires.contains(resolution)
}

/** Graph counts SUPPLIED by the graph producer. Storage never computes analytics; it only checks
  * that the supplied numbers agree with the records it is about to load. `unresolvedMentions`
  * counts the mentions [[UnresolvedMentions]] defines (UNRESOLVED, REJECTED and CONFLICT together).
  */
final case class SuppliedGraphCounts(
    researcherNodes: Long,
    workNodes: Long,
    mentionNodes: Long,
    unresolvedMentions: Long,
    coauthorEdges: Long,
    isolatedResearchers: Long,
    edgeWeights: Vector[(CoauthorEdgeId, Long)]
)

object SuppliedGraphCounts extends WireCodec[SuppliedGraphCounts] {
  val typeName = "SuppliedGraphCounts"
  val schemaVersion = "storage-supplied-graph-counts-v1"

  def create(
      researcherNodes: Long,
      workNodes: Long,
      mentionNodes: Long,
      unresolvedMentions: Long,
      coauthorEdges: Long,
      isolatedResearchers: Long,
      edgeWeights: Vector[(CoauthorEdgeId, Long)]
  ): Either[Vector[ValidationError], SuppliedGraphCounts] = {
    val e = new Errors
    e.count("researcherNodes", researcherNodes)
    e.count("workNodes", workNodes)
    e.count("mentionNodes", mentionNodes)
    e.count("unresolvedMentions", unresolvedMentions)
    e.count("coauthorEdges", coauthorEdges)
    e.count("isolatedResearchers", isolatedResearchers)
    if (edgeWeights == null) e.add("edgeWeights", "must not be null")
    else {
      edgeWeights.zipWithIndex.foreach { case ((_, w), i) =>
        e.count("edgeWeights[" + i + "].jointPublicationCount", w)
      }
      e.when(
        !UnsignedUtf8.isStrictlyAscending(edgeWeights.map(_._1.value)),
        "edgeWeights",
        "must be strictly ascending by edgeId, without duplicates"
      )
    }
    if (e.result.isEmpty)
      Right(
        SuppliedGraphCounts(
          researcherNodes,
          workNodes,
          mentionNodes,
          unresolvedMentions,
          coauthorEdges,
          isolatedResearchers,
          edgeWeights
        )
      )
    else Left(e.result)
  }

  protected def encodeFields(v: SuppliedGraphCounts): Vector[(String, WireValue)] =
    Vector(
      "researcherNodes" -> Enc.long(v.researcherNodes),
      "workNodes" -> Enc.long(v.workNodes),
      "mentionNodes" -> Enc.long(v.mentionNodes),
      "unresolvedMentions" -> Enc.long(v.unresolvedMentions),
      "coauthorEdges" -> Enc.long(v.coauthorEdges),
      "isolatedResearchers" -> Enc.long(v.isolatedResearchers),
      "edgeWeights" -> Enc.array(v.edgeWeights) { case (id, w) =>
        Enc.obj("edgeId" -> Enc.str(id.value), "jointPublicationCount" -> Enc.long(w))
      }
    )

  protected def decodeFields(r: ObjReader): SuppliedGraphCounts = {
    val researcherNodes = r.long("researcherNodes")
    val workNodes = r.long("workNodes")
    val mentionNodes = r.long("mentionNodes")
    val unresolvedMentions = r.long("unresolvedMentions")
    val coauthorEdges = r.long("coauthorEdges")
    val isolatedResearchers = r.long("isolatedResearchers")
    val weights = r.recordVector("edgeWeights", EdgeWeightCodec)
    r.finish()
    built(r)(
      create(
        researcherNodes,
        workNodes,
        mentionNodes,
        unresolvedMentions,
        coauthorEdges,
        isolatedResearchers,
        weights
      )
    )
  }

  private object EdgeWeightCodec extends ValueCodec[(CoauthorEdgeId, Long)] {
    val typeName = "EdgeWeight"
    protected def encodeFields(v: (CoauthorEdgeId, Long)): Vector[(String, WireValue)] =
      Vector("edgeId" -> Enc.str(v._1.value), "jointPublicationCount" -> Enc.long(v._2))
    protected def decodeFields(r: ObjReader): (CoauthorEdgeId, Long) = {
      val id = r.id("edgeId", CoauthorEdgeId)
      val w = r.long("jointPublicationCount")
      r.finish()
      (id, w)
    }
  }
}

/** The records a graph load is about to write, gathered for validation. */
final case class GraphLoadInput(
    researchers: Vector[CanonicalResearcher],
    works: Vector[WorkRecord],
    authorships: Vector[AuthorshipRecord],
    edges: Vector[CoauthorEdge],
    supportingWorks: Vector[SupportingWorks]
)

/** Checks supplied counts and edge evidence against the records to be loaded. Every rule is a
  * consistency check over supplied data, not an analytic computed from scratch: it never derives an
  * edge, a weight, or a metric that the input does not already state.
  */
object GraphCountCheck {

  def problems(counts: SuppliedGraphCounts, input: GraphLoadInput): Vector[String] = {
    val out = Vector.newBuilder[String]
    def same(name: String, supplied: Long, actual: Long): Unit =
      if (supplied != actual) out += name + ": supplied " + supplied + ", records hold " + actual

    val researcherIds = input.researchers.map(_.researcherId).toSet
    val endpointIds = input.edges.flatMap(e => Vector(e.researcherA, e.researcherB)).toSet
    same("researcherNodes", counts.researcherNodes, input.researchers.size.toLong)
    same("workNodes", counts.workNodes, input.works.size.toLong)
    same("mentionNodes", counts.mentionNodes, input.authorships.size.toLong)
    same(
      "unresolvedMentions",
      counts.unresolvedMentions,
      input.authorships.count(a => UnresolvedMentions.isUnresolved(a.resolution)).toLong
    )
    same("coauthorEdges", counts.coauthorEdges, input.edges.size.toLong)
    same(
      "isolatedResearchers",
      counts.isolatedResearchers,
      researcherIds.count(r => !endpointIds.contains(r)).toLong
    )

    val edgeIds = input.edges.map(_.edgeId)
    if (edgeIds.distinct.size != edgeIds.size) out += "edges: duplicate edgeId"
    val supplied = counts.edgeWeights.toMap
    val supporting = input.supportingWorks.map(s => s.edgeId -> s.workIds).toMap
    if (input.supportingWorks.map(_.edgeId).distinct.size != input.supportingWorks.size)
      out += "supportingWorks: more than one set for one edge"
    val worksById = input.works.map(w => w.workId -> w).toMap
    val acceptedAuthors: Map[WorkId, Set[ResearcherId]] =
      input.authorships.groupBy(_.workId).map { case (w, as) =>
        w -> as.flatMap(_.researcherId).toSet
      }

    input.edges.foreach { edge =>
      val id = edge.edgeId.value
      if (!researcherIds.contains(edge.researcherA))
        out += id + ": unknown endpoint " + edge.researcherA.value
      if (!researcherIds.contains(edge.researcherB))
        out += id + ": unknown endpoint " + edge.researcherB.value
      supplied.get(edge.edgeId) match {
        case None    => out += id + ": no supplied edge weight"
        case Some(w) =>
          if (w != edge.jointPublicationCount)
            out += id + ": supplied weight " + w + " differs from jointPublicationCount " + edge.jointPublicationCount
      }
      supporting.get(edge.edgeId) match {
        case None          => out += id + ": no supporting-work set"
        case Some(workIds) =>
          if (workIds.size.toLong != edge.jointPublicationCount)
            out += id + ": " + workIds.size + " supporting works, jointPublicationCount " + edge.jointPublicationCount
          if (!edge.representativeWorkIds.forall(workIds.contains))
            out += id + ": a representative work is not in the supporting-work set"
          val years = workIds.flatMap { w =>
            worksById.get(w) match {
              case None =>
                out += id + ": supporting work " + w.value + " is not in the load"
                None
              case Some(work) =>
                val authors = acceptedAuthors.getOrElse(w, Set.empty)
                if (!authors.contains(edge.researcherA) || !authors.contains(edge.researcherB))
                  out += id + ": supporting work " + w.value + " does not list both endpoints as accepted authors"
                work.year match {
                  case None =>
                    out += id + ": supporting work " + w.value + " has no year"
                    None
                  case some => some
                }
            }
          }
          if (years.nonEmpty) {
            if (years.exists(y => y < edge.windowStartYear || y > edge.windowEndYear))
              out += id + ": a supporting work lies outside the window"
            if (years.min != edge.firstCollaborationYear)
              out += id + ": firstCollaborationYear " + edge.firstCollaborationYear + " differs from earliest supporting year " + years.min
            if (years.max != edge.lastCollaborationYear)
              out += id + ": lastCollaborationYear " + edge.lastCollaborationYear + " differs from latest supporting year " + years.max
          }
      }
    }
    supplied.keySet
      .diff(edgeIds.toSet)
      .foreach(id => out += id.value + ": supplied weight for an edge that is not loaded")
    out.result()
  }
}
