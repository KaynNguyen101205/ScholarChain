package scholarchain.evaluation

/** One manifest entry checked against its decision record, before any label is read. */
final case class CheckedEntry(entry: PackageEntry, decision: ScoredDecision, effective: Outcome)

/** A POST-HOC section that is not computed. `reason` holds counts only and may enter the tracked
  * report; `cardLines` name card numbers and go to the private refusal list only (review 605
  * finding 3).
  */
final case class NotComputed(reason: String, cardLines: Vector[String])

/** One set after every label-free check (review 605 finding 1). */
final case class PreparedSet(
    set: String,
    entries: PackageEntries,
    run: DecisionRun,
    checked: Vector[CheckedEntry],
    resolutions: Option[Map[String, MentionResolution]],
    times: Option[(String, String)],
    sensitivity: Vector[(Kind, Option[NotComputed])]
)

/** The label-free checks of one set, run before the session reads any label, so that a decision-
  * side, J11 or tool defect is found while the labels are untouched (EV §13 L2; review 605 finding
  * 1):
  *   - every manifest entry (not only the labeled rows) against its decision: present, kind,
  *     (leftId, rightId) when the manifest carries them, `provenance.sources` member by member, and
  *     K and P recomputed (EV §2) — any failure refuses;
  *   - J11 class coverage for every MENTION entry: both mentions have an RR §6.1 class, with a
  *     researcher ID exactly for MAPPED (EV §4.3; `researcher-membership-v1` has one row per
  *     mention of B-3, RR §7.4) — any failure refuses;
  *   - the sensitivity self-check and rule coverage over every grid and sweep cell, and the
  *     ablation's frozen-cell self-check through the core scorer (EV §6; work order 783) — a
  *     failure never refuses: that kind's grid, sweep and ablation are "not computed", with a
  *     count-only reason.
  *
  * The path checks, the reservation, the freeze verification and the report-location check of E3
  * are the runner's (`Runner.fromFiles`), all before any return file is opened.
  */
object PreLabel {

  private def at(set: String, card: Int) = f"set $set, card $card%03d: "

  def checkEntries(
      set: String,
      entries: PackageEntries,
      run: DecisionRun
  ): Either[Vector[String], Vector[CheckedEntry]] = {
    val problems = Vector.newBuilder[String]
    val checked = Vector.newBuilder[CheckedEntry]
    entries.entries.sortBy(_.card).foreach { e =>
      def fail(m: String): Unit = problems += at(set, e.card) + m
      run.byCandidate.get(e.candidateId) match {
        case None    => fail("no decision record")
        case Some(d) =>
          if (e.kind != d.kind) fail("the manifest kind differs from the decision kind")
          else if (e.ids.exists(_ != ((d.leftId, d.rightId))))
            fail("the manifest leftId and rightId differ from the decision's")
          else if (d.sources != Vector(e.left, e.right))
            fail("decision provenance.sources differ from the manifest SourceRefs")
          else
            PackageEntries.keys(e.kind, e.left, e.right, e.leftPosition, e.rightPosition) match {
              case Left(m)                               => fail(m)
              case Right((k, p)) if k != e.k || p != e.p => fail("recomputed K or P differs")
              case Right(_)                              =>
                val eff = run.effective.getOrElse((d.kind, d.leftId, d.rightId), d.outcome)
                checked += CheckedEntry(e, d, eff)
            }
      }
    }
    val found = problems.result()
    if (found.nonEmpty) Left(found) else Right(checked.result())
  }

  def clusterCoverage(
      set: String,
      checked: Vector[CheckedEntry],
      resolutions: Map[String, MentionResolution]
  ): Vector[String] =
    checked.filter(_.entry.kind == Kind.Mention).flatMap { c =>
      ClusterLevel
        .predict(c.decision.leftId, c.decision.rightId, c.effective, resolutions)
        .left
        .toOption
        .map(m => at(set, c.entry.card) + m)
    }

  def sensitivity(set: String, checked: Vector[CheckedEntry]): Vector[(Kind, Option[NotComputed])] =
    Kind.ordered.map { k =>
      val items = checked.filter(_.entry.kind == k).map(c => (c.entry.card, c.decision))
      val found = Sensitivity.preCheck(items)
      k -> (
        if (found.isEmpty) None
        else {
          val cards = found.map(_._1).distinct.size
          Some(
            NotComputed(
              "the sensitivity self-check (grid rule and W, and the ablation's frozen guard " +
                "variant through the core scorer) or rule coverage failed on " + cards + " of " +
                items.size + " " + k.token + " pairs; the reasons by pair are in the private " +
                "refusal list; the headline is unaffected",
              found.map { case (card, m) => at(set, card) + "sensitivity: " + m }
            )
          )
        }
      )
    }

  def prepare(
      set: String,
      entries: PackageEntries,
      run: DecisionRun,
      resolutions: Option[Map[String, MentionResolution]],
      times: Option[(String, String)]
  ): Either[Vector[Refusal], PreparedSet] =
    checkEntries(set, entries, run).left.map(Refusal.tag(Codes.EntryDecisionMismatch, _)).flatMap {
      checked =>
        val coverage = resolutions.fold(Vector.empty[String])(clusterCoverage(set, checked, _))
        if (coverage.nonEmpty) Left(Refusal.tag(Codes.J11Coverage, coverage))
        else
          Right(
            PreparedSet(set, entries, run, checked, resolutions, times, sensitivity(set, checked))
          )
    }
}
