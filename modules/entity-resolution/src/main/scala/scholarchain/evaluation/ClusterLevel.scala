package scholarchain.evaluation

import scholarchain.domain.{
  MentionClass,
  ResearcherMembership,
  ResolutionRunCompletion,
  ResolutionUpstreamRole,
  ResolutionWire
}

/** Cluster-level input contract (EV §4.3 item 2): for each mention of a labeled MENTION pair, its
  * one RR §6.1 class and, exactly when MAPPED, its researcher ID. A J11 run supplies it through
  * `researcher-membership-v1` rows (`ClusterLevel.fromMemberships`).
  */
final case class MentionResolution(mentionClass: MentionClass, researcherId: Option[String])

object ClusterLevel {

  val DormancyStatement: String =
    "C-8 dormancy (RR §13): on a run bound to current J01 output C-8 fires on no component, so " +
      "two DBLP homonyms joined in one component are not blocked by it; C-8 = 0 means the check " +
      "could not fire, not that no DBLP homonym was present."

  /** The ordered mapping of EV §4.3: the first row that holds gives the prediction.
    *   1. accepted: both MAPPED to one researcher; 2. rejected: both MAPPED, different researchers;
    *      3. conflict: at least one CONFLICT; 4. rejected: the pair's own effective decision (RR
    *         D-3, D-4) is REJECTED; 5. unresolved: otherwise.
    */
  def predict(
      leftMention: String,
      rightMention: String,
      effective: Outcome,
      resolutions: Map[String, MentionResolution]
  ): Either[String, Outcome] =
    (resolutions.get(leftMention), resolutions.get(rightMention)) match {
      case (Some(a), Some(b)) =>
        val mapped = MentionClass.Mapped
        if (
          (a.mentionClass == mapped) != a.researcherId.isDefined ||
          (b.mentionClass == mapped) != b.researcherId.isDefined
        ) Left("a researcher ID is present exactly for MAPPED")
        else if (a.mentionClass == mapped && b.mentionClass == mapped)
          Right(if (a.researcherId == b.researcherId) Outcome.Accepted else Outcome.Rejected)
        else if (a.mentionClass == MentionClass.Conflict || b.mentionClass == MentionClass.Conflict)
          Right(Outcome.Conflict)
        else if (effective == Outcome.Rejected) Right(Outcome.Rejected)
        else Right(Outcome.Unresolved)
      case _ => Left("a mention of a labeled pair has no RR §6.1 class in the J11 input")
    }

  /** The cluster-level table. Left is not computed: its reason holds counts only (tracked text),
    * and its card lines go to the private refusal list (review 605 finding 3). `PreLabel` refuses a
    * set whose J11 input lacks a class before labels are read, so Left is defensive here.
    */
  def table(
      pairs: Vector[JoinedPair],
      resolutions: Map[String, MentionResolution]
  ): Either[NotComputed, GroupMetrics] = {
    val mentions = pairs.filter(_.kind == Kind.Mention)
    val predicted = mentions.map { p =>
      predict(p.decision.leftId, p.decision.rightId, p.effectiveOutcome, resolutions).left
        .map(m => f"set ${p.set}, card ${p.card}%03d: cluster level: " + m)
        .map(o => (p.label, o))
    }
    val bad = predicted.collect { case Left(m) => m }
    if (bad.nonEmpty)
      Left(
        NotComputed(
          bad.size.toString + " of " + mentions.size + " labeled MENTION pairs have a mention " +
            "with no usable RR §6.1 class in the J11 input; the reasons by pair are in the " +
            "private refusal list",
          bad
        )
      )
    else Right(Metrics.of(Confusion.of(predicted.collect { case Right(x) => x })))
  }

  def fromMemberships(
      rows: Vector[ResearcherMembership]
  ): Either[Vector[String], Map[String, MentionResolution]] = {
    val twice = rows.groupBy(_.mentionId.value).count(_._2.size > 1)
    if (twice > 0) Left(Vector(twice.toString + " mentions have more than one membership row"))
    else
      Right(
        rows
          .map(m =>
            m.mentionId.value -> MentionResolution(m.mentionClass, m.researcherId.map(_.value))
          )
          .toMap
      )
  }

  /** Reads `researcher-membership-v1` lines (LF excluded) through the core line reader. */
  def membershipLines(
      lines: Vector[Array[Byte]]
  ): Either[Vector[String], Vector[ResearcherMembership]] = {
    val read = lines.zipWithIndex.map { case (l, i) =>
      ResolutionWire.decodeLine(ResearcherMembership, l).left.map(_ => "membership line " + (i + 1))
    }
    val bad = read.collect { case Left(m) => m }
    if (bad.nonEmpty) Left(bad) else Right(read.collect { case Right(m) => m })
  }
}

/** EV §1.3 for the J11 run of a set: the completion opens through the core codec, its SHA-256 is
  * the freeze manifest's, its DECISION upstream is that set's decision run, and the evidence-class
  * rule of the mode holds.
  */
object J11Completion {
  def check(
      mode: Mode,
      bytes: Array[Byte],
      expectedSha256: String,
      decisionRunId: String
  ): Either[Vector[String], ResolutionRunCompletion] =
    if (Digests.sha256Hex(bytes) != expectedSha256)
      Left(Vector("the J11 completion SHA-256 differs from the freeze manifest"))
    else
      ResolutionWire.decodeStrict(ResolutionRunCompletion, bytes) match {
        case Left(_)    => Left(Vector("the J11 completion does not decode"))
        case Right(rrc) =>
          val problems = Vector.newBuilder[String]
          EvidenceClasses
            .problem(mode, "J11 resolution run", rrc.evidenceClass)
            .foreach(problems += _)
          val decision = rrc.upstreams.find(_.role == ResolutionUpstreamRole.Decision)
          if (!decision.exists(_.runId.value == decisionRunId))
            problems += "the J11 DECISION upstream is not the set's decision run"
          val found = problems.result()
          if (found.nonEmpty) Left(found) else Right(rrc)
      }
}
