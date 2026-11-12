package scholarchain.evaluation

import scholarchain.domain.MatchPath

/** One listed error (EV §5). The tracked view is `ordinal`, kind, path, outcome, `rulesFired` and
  * the diagnosis; the pair itself goes only to the private error file.
  */
final case class ErrorEntry(
    ordinal: String,
    errorClass: String,
    kind: Kind,
    path: MatchPath,
    outcome: Outcome,
    rulesFired: Vector[String],
    diagnosis: String,
    pair: JoinedPair
)

final case class ErrorSelection(
    set: String,
    kind: Kind,
    fpTotal: Long,
    fnTotal: Long,
    fnByOutcome: Vector[(Outcome, Long)],
    rg1Total: Long,
    entries: Vector[ErrorEntry]
)

object ErrorAnalysis {

  val Salt = "er-eval-errors-v1"
  val Limit = 10

  val ResidualStatement: String =
    "Tracked entries carry ordinal, kind, matchPath, outcome, rulesFired and a rule-level " +
      "diagnosis only (SD-8). An ordinal entry carries its kind, path, outcome and rule IDs. " +
      "Anyone who holds the base candidate run can narrow an entry to the candidates that took " +
      "the same rule path, and when that set is small, can learn the label class of that entry's " +
      "pair (EV §5)."

  /** `sha256("er-eval-errors-v1" + U+001F + candidateId)`: reads no feature, score or path. */
  def rank(candidateId: String): String = Digests.sha256Hex(Salt + "\u001f" + candidateId)

  def diagnosis(errorClass: String, p: JoinedPair): String = {
    val d = p.decision
    val rule = d.rulesFired.headOption.getOrElse("(no rule)")
    val split = errorClass match {
      case "FN" =>
        d.outcome match {
          case Outcome.Rejected   => " (hard miss)"
          case Outcome.Conflict   => " (conflict)"
          case Outcome.Unresolved => " (unresolved)"
          case Outcome.Accepted   => ""
        }
      case _ => ""
    }
    d.outcome.token + " by `" + rule + "` on path " + d.path.wire + split
  }

  private def take(pairs: Vector[JoinedPair]): Vector[JoinedPair] =
    pairs.sortBy(p => rank(p.candidateId)).take(Limit)

  def select(set: String, kind: Kind, pairs: Vector[JoinedPair]): ErrorSelection = {
    val ofKind = pairs.filter(_.kind == kind)
    val fp =
      ofKind.filter(p => p.label == Label.Different && p.decision.outcome == Outcome.Accepted)
    val fn = ofKind.filter(p => p.label == Label.Same && p.decision.outcome != Outcome.Accepted)
    val rg1 =
      ofKind.filter(p => p.idConflict == IdConflict.Yes && p.decision.outcome == Outcome.Accepted)
    def entries(cls: String, chosen: Vector[JoinedPair]): Vector[ErrorEntry] =
      chosen.zipWithIndex.map { case (p, i) =>
        ErrorEntry(
          f"$cls-${kind.letter}-${i + 1}%02d",
          cls,
          kind,
          p.decision.path,
          p.decision.outcome,
          p.decision.rulesFired,
          diagnosis(cls, p),
          p
        )
      }
    // R-G1 (EV §3): every accepted pair with id_conflict = Y is listed, whatever its label.
    val rg1Sorted = rg1.sortBy(p => rank(p.candidateId))
    ErrorSelection(
      set,
      kind,
      fp.size.toLong,
      fn.size.toLong,
      Vector(Outcome.Rejected, Outcome.Conflict, Outcome.Unresolved).map(o =>
        o -> fn.count(_.decision.outcome == o).toLong
      ),
      rg1.size.toLong,
      entries("FP", take(fp)) ++ entries("FN", take(fn)) ++ entries("RG1", rg1Sorted)
    )
  }

  /** One private error-file line (JSON). Holds the candidate ID, card, W, score and features. */
  def privateLine(e: ErrorEntry): String = {
    val d = e.pair.decision
    ujson.write(
      ujson.Obj(
        "set" -> e.pair.set,
        "ordinal" -> e.ordinal,
        "errorClass" -> e.errorClass,
        "candidateId" -> e.pair.candidateId,
        "card" -> e.pair.card,
        "kind" -> e.kind.token,
        "matchPath" -> d.path.wire,
        "outcome" -> d.outcome.token,
        "rulesFired" -> ujson.Arr.from(d.rulesFired.map(ujson.Str(_))),
        "reasonCodes" -> ujson.Arr.from(d.reasonCodes.map(ujson.Str(_))),
        "W" -> d.w.toDouble,
        "score" -> d.score.fold[ujson.Value](ujson.Null)(ujson.Num(_)),
        "features" -> ujson.Arr.from(d.features.map { f =>
          ujson.Obj(
            "name" -> f.name,
            "status" -> f.status.wire,
            "value" -> f.value.fold[ujson.Value](ujson.Null)(v => ujson.Num(v.toDouble))
          )
        }),
        "diagnosis" -> e.diagnosis
      )
    )
  }
}
