package scholarchain.evaluation

/** The tracked aggregate report of EV §7, in markdown and JSON. It holds counts, metrics, rule IDs,
  * run IDs and digests only: no candidate ID, card number, source record, label of a pair, note or
  * feature value. Evaluation findings and tuning proposals are separate sections (EV §9).
  */
object Report {

  val SyntheticBanner =
    "SYNTHETIC-LABEL TEST MODE. Labels are derived from fixture construction (SYN- fixtures), not " +
      "human labels. Nothing in this report is an evaluation result."

  /** EV R7 §9 item 1 and §5 "Publication" (order 681 item 1): used only when the authorization
    * records that no report has been published on these 200 pairs and no label was seen during
    * tuning.
    */
  val HeldOutBanner =
    "HELD-OUT EVALUATION under the freeze manifest named below (EV R7 §9 item 1). The held-out " +
      "result on these 200 pairs is the first report published under any freeze manifest. It is " +
      "the held-out result only as the first report published on these 200 pairs under any " +
      "freeze manifest. The held-out result is immutable."

  /** Every other evaluate-mode report; its "not held-out" labels follow it (EV R7 §9). */
  val NotHeldOutBanner =
    "NOT HELD-OUT. This report is not the held-out result on these 200 pairs (EV R7 §9). It " +
      "never replaces or averages with the held-out result."

  /** An evaluate-mode result with no held-out status (not produced by the runner). */
  val HeldOutUnstated = "not held-out (the authorization states no held-out status)"

  /** The banner and the "not held-out" labels of a report, in that order. */
  def banners(r: EvaluationResult): (String, Vector[String]) =
    if (r.mode == Mode.Synthetic) (SyntheticBanner, Vector.empty)
    else
      r.heldOut match {
        case Some(h) if h.heldOutCandidate => (HeldOutBanner, Vector.empty)
        case Some(h)                       => (NotHeldOutBanner, h.labels)
        case None                          => (NotHeldOutBanner, Vector(HeldOutUnstated))
      }

  val Limits: Vector[String] = Vector(
    "Scores are not calibrated probabilities; every weight and threshold is a-priori (match-scoring-v1 §10).",
    "Recall is measured only among blocked candidates; blocking recall cannot be estimated.",
    "The LLM path is the offline stub: it always abstains, with zero real adjudication coverage.",
    "b2 estimates cover the 2,020 eligible pairs of base run B (WORK 136, MENTION 1,884) after the record-level held-out exclusions; they are not estimates over all candidate pairs (EV §4.6).",
    "Researcher-level precision over all minted researchers and blocking recall are not measured (EV §4.3 item 3).",
    "Decision time is the decision run's startedAt and endedAt from run-outcome.json (EV §2).",
    EvaluationCli.Residual
  )

  /** EV R7 §4.1: the name of the rounding rule of every printed percentage. */
  val RoundingRule = "HALF_UP_2DP_EXACT_BINARY"

  val Rounding: String =
    "Rule " + RoundingRule + " (EV §4.1): every metric and Wilson bound is a binary64 value (a " +
      "quotient of integer counts, or the pinned Wilson steps with z = 1.96 and exact ends at k = 0 " +
      "and k = N); a printed percentage is that value times 100.0 in binary64, rounded to 2 " +
      "decimals by RoundingMode.HALF_UP on its exact binary value (java.math.BigDecimal). The " +
      "JSON report carries every count and every unrounded value as a round-trip decimal, so " +
      "every value can be recomputed. F1 has no interval."

  private def halfUp(b: java.math.BigDecimal): String =
    b.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString

  /** EV R7 §4.1: `new BigDecimal(100.0 * x).setScale(2, HALF_UP)`, x the binary64 value. */
  def pctOf(v: Double): String = halfUp(new java.math.BigDecimal(100.0 * v)) + "%"

  /** The binary64 value num/den, printed by the rule above. */
  def pct(f: Frac): String = f.value.fold("N/A")(pctOf)

  def wilson(f: Frac): String =
    f.wilson.fold("N/A") { case (lo, hi) => "[" + pctOf(lo) + ", " + pctOf(hi) + "]" }

  private def metricLine(name: String, f: Frac, interval: String): String =
    "| " + name + " | " + pct(f) + " | " + f.num + "/" + f.den + " | " + interval + " |"

  def metricsTable(m: GroupMetrics): Vector[String] = {
    val f1 =
      m.f1.fold("| F1 | N/A | | |")(f => "| F1 | " + pct(f) + " | " + f.num + "/" + f.den + " | |")
    Vector(
      "| metric | value | num/den | Wilson 95% |",
      "|---|---|---|---|",
      metricLine("precision", m.precision, wilson(m.precision)),
      metricLine("recall", m.recall, wilson(m.recall)),
      f1,
      metricLine("coverage", m.coverage, wilson(m.coverage)),
      metricLine("unresolved rate", m.unresolved, wilson(m.unresolved)),
      metricLine("conflict rate", m.conflict, wilson(m.conflict))
    )
  }

  private def bounds(table: Confusion): String = {
    val same = Metrics.of(table.uncertainAs(Label.Same))
    val diff = Metrics.of(table.uncertainAs(Label.Different))
    "UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: " +
      "UNCERTAIN as SAME gives P " + pct(same.precision) + ", R " + pct(same.recall) + ", F1 " +
      same.f1.fold("N/A")(pct) + "; UNCERTAIN as DIFFERENT gives P " + pct(diff.precision) +
      ", R " + pct(diff.recall) + ", F1 " + diff.f1.fold("N/A")(pct) + "."
  }

  def confusionTable(t: Confusion): Vector[String] = {
    val head =
      "| label \\ decision | " + Outcome.ordered.map(_.token).mkString(" | ") + " | total |"
    val sep = "|---" * (Outcome.ordered.size + 2) + "|"
    val rows = Label.ordered.map { l =>
      "| " + l.token + " | " + Outcome.ordered.map(o => t(l, o).toString).mkString(" | ") +
        " | " + t.rowTotal(l) + " |"
    }
    val total = "| total | " + Outcome.ordered.map(o => t.colTotal(o).toString).mkString(" | ") +
      " | " + t.total + " |"
    Vector(head, sep) ++ rows :+ total
  }

  private def cells(t: Confusion, l: Label): String =
    Outcome.ordered.map(o => t(l, o).toString).mkString("/")

  def pathTable(kind: KindResult): Vector[String] = {
    val head = Vector(
      "| path | n | SAME a/r/u/c | DIFF a/r/u/c | UNC a/r/u/c | precision | recall within path | F1 | coverage | unresolved | conflict |",
      "|---|---|---|---|---|---|---|---|---|---|---|"
    )
    def row(name: String, m: GroupMetrics) =
      "| " + name + " | " + m.table.total + " | " + Label.ordered
        .map(cells(m.table, _))
        .mkString(" | ") +
        " | " + pct(m.precision) + " | " + pct(m.recall) + " | " + m.f1.fold("N/A")(pct) + " | " +
        pct(m.coverage) + " | " + pct(m.unresolved) + " | " + pct(m.conflict) + " |"
    val rows = kind.paths.map { g =>
      val name =
        if (g.path.contains(scholarchain.domain.MatchPath.LlmAdjudicated))
          g.name + " (" + PathTables.LlmHeading + ")"
        else g.name
      row(name, g.metrics)
    }
    head ++ rows :+ row("**sum = " + kind.kind.token + "**", kind.headline) :+
      "" :+ ("Reconciliation: the path tables add up, cell by cell, to the kind table (this holds " +
        "by construction: each pair has one path). Independently, the kind table's row totals " +
        "equal the label counts of the return file, its column totals equal the outcome counts " +
        "of the decision records, and its n equals the manifest entries of the kind.")
  }

  private def ruleTable(kind: KindResult): Vector[String] =
    Vector("| path | outcomes a/r/u/c | rules fired (count) |", "|---|---|---|") ++
      kind.paths.map { g =>
        "| " + g.name + " | " + g.outcomeCounts.map(_._2.toString).mkString("/") + " | " +
          (if (g.ruleCounts.isEmpty) "none"
           else g.ruleCounts.map { case (r, n) => "`" + r + "` " + n }.mkString(", ")) +
          " |"
      }

  private def idConflictTable(k: KindResult): Vector[String] = {
    val t = k.idConflict
    Vector(
      "| id_conflict | n | " + Outcome.ordered.map(_.token).mkString(" | ") + " | " +
        IdConflictTab.Codes.mkString(" | ") + " |",
      "|---" * (2 + Outcome.ordered.size + IdConflictTab.Codes.size) + "|"
    ) ++ IdConflict.ordered.map { c =>
      "| " + c.token + " | " + t.rowTotals(c) + " | " +
        Outcome.ordered.map(o => t.byOutcome((c, o)).toString).mkString(" | ") + " | " +
        IdConflictTab.Codes.map(code => t.byCode((c, code)).toString).mkString(" | ") + " |"
    } :+ "" :+ ("R-G1 check: accepted pairs with id_conflict = Y: " + k.rg1AcceptedWithIdConflict +
      ". id_conflict covers DOIs only; MENTION ORCID conflicts are not human-checked.")
  }

  private def gridTable(cellsOf: Vector[SensitivityCell], showTier1: Boolean): Vector[String] =
    Vector(
      "| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate |" +
        (if (showTier1) " tier-1 conflicts | tier-1 rejections |" else ""),
      "|---" * (if (showTier1) 12 else 10) + "|"
    ) ++ cellsOf.map { c =>
      val m = c.metrics
      val frozen = if (c.thresholds == Sensitivity.Frozen) " (frozen)" else ""
      "| " + c.thresholds.a + frozen + " | " + c.thresholds.r + " | " + c.thresholds.tl + " | " +
        pct(m.precision) + " | " + pct(m.recall) + " | " + m.f1.fold("N/A")(pct) + " | " +
        pct(m.coverage) + " | " + pct(m.unresolved) + " | " + pct(m.conflict) + " | " +
        (if (c.indeterminate == 0L) "0" else c.indeterminate.toString + " (INCOMPLETE)") + " |" +
        (if (showTier1) " " + c.tier1Conflicts + " | " + c.tier1Rejections + " |" else "")
    }

  /** The ablation text of EV §6 (work order 783 item 3). */
  val AblationStatement: String =
    "Ablation (EV §6): at the frozen thresholds, the core scorer " +
      "(scholarchain.matching.MatchScoringVariants.evaluateUnderVariant) reruns tiers 1 to 3 on " +
      "each joined decision's recorded features with the guard variant named in the row; this " +
      "tool computes no score. Every ablation changes the guard only: tiers 1 and 2, every weight " +
      "and W stay frozen. Under the offline stub every band pair is UNRESOLVED. The frozen guard " +
      "variant reproduced every joined decision's rule, W and outcome before any label was read; " +
      "otherwise the kind's grid, sweep and ablation are not computed. \"changed\" counts pairs " +
      "whose outcome differs from the recorded one. Post-hoc only; no ablation selects a guard."

  private def ablationTable(cells: Vector[AblationCell]): Vector[String] =
    Vector(
      "| ablation | changed | changes | precision | recall | F1 | coverage | unresolved | conflict |",
      "|---" * 9 + "|"
    ) ++ cells.map { c =>
      val m = c.metrics
      val moves =
        if (c.transitions.isEmpty) "none"
        else
          c.transitions
            .map { case ((f, t), n) => f.token + " to " + t.token + ": " + n }
            .mkString("; ")
      "| " + c.spec.description + " | " + c.changed + " | " + moves + " | " + pct(m.precision) +
        " | " + pct(m.recall) + " | " + m.f1.fold("N/A")(pct) + " | " + pct(m.coverage) + " | " +
        pct(m.unresolved) + " | " + pct(m.conflict) + " |"
    }

  /** EV §1.3 (record 607 O4): in synthetic-label test mode every value that stands in for a
    * real-run value (a commit, a run ID, a SHA-256, a digest) is written with the prefix `SYN-`.
    */
  def syn(r: EvaluationResult, value: String): String =
    if (r.mode == Mode.Synthetic) "SYN-" + value else value

  /** SD-2 and SD-6 (EV §7; match-scoring-v1 §6). */
  val ThresholdStatement: String =
    "The thresholds and the weights were chosen before evaluation and are not empirically " +
      "calibrated (SD-2). The README's numerical example thresholds are used under this " +
      "repository's label match-scoring-v1 (threshold set match-thresholds-v1), not under the " +
      "example's label; the example is a configuration example, not a mandatory accuracy target " +
      "(SD-6)."

  /** The weights of match-scoring-v1 §3.3 and §4.3 (integers in tenths of a bit; a-priori). */
  val Weights: Vector[String] = Vector(
    "WORK, W = TITLE + YEAR + AUTHORS in [-100, 80]. TITLE: no tokens 0; tokens equal with at least 3 tokens +40; tokens equal (short) +10; Jt >= 9/10 +30; >= 7/10 +15; >= 5/10 0; >= 3/10 -20; otherwise -40. YEAR: absent 0; distance 0 +10; 1 +3; 2 -5; >= 3 -20. AUTHORS: first family equal +10, different -10, absent 0; author keys none 0, Ja >= 8/10 +15, >= 5/10 +5, >= 2/10 -5, otherwise -20; team size unknown 0, equal +5, near (1 to 2) 0, far (>= 3) -10.",
    "MENTION, W = NAME + WORK_CONTEXT + COAUTHOR in [-35, 55]. NAME: family absent 0; family equal and given different -25; family equal and initials incompatible -25; folded equal +25; family and given equal +25; family equal and initials compatible +12; family equal only +5; family edit distance 1 +5; family different -30. WORK_CONTEXT: same work by DOI +20, by title +15; then same position +10 more, different position -5 more; no shared work 0. COAUTHOR (only with no shared work): absent 0; >= 3 +25; 2 +18; 1 +10; none of >= 4 keys -5; none 0."
  )

  private def attemptCodes(a: AttemptLog.AttemptSummary): String =
    if (a.refusalCodes.isEmpty) "none"
    else a.refusalCodes.map { case (c, n) => c + " " + n }.mkString(", ")

  private def attemptsSection(r: EvaluationResult): Vector[String] =
    if (r.attempts.isEmpty) Vector.empty
    else
      Vector(
        "## Attempts",
        "",
        "Every attempt in the attempt log up to and including the publishing attempt (EV §5 item " +
          "6), counts and codes only.",
        "",
        "| attempt | UTC | mode | outcome | step | labels read | refusal codes (count) | error code | return-file SHA-256 (set: observed, match) | publication |",
        "|---|---|---|---|---|---|---|---|---|---|"
      ) ++ r.attempts.map { a =>
        "| " + a.attempt + " | " + a.utc.getOrElse("-") + " | " + a.mode.getOrElse("-") + " | " +
          a.outcome + " | " + a.step.getOrElse("-") + " | " + a.labelsRead + " | " +
          attemptCodes(a) + " | " + a.errorCode.getOrElse("none") + " | " +
          (if (a.opened.isEmpty) "none"
           else
             a.opened
               .map { case (set, obs, ok) =>
                 set + ": " + obs.fold("not read")(h => "`" + syn(r, h) + "`") + ", " + ok
               }
               .mkString("; ")) +
          " | " + a.publication + " |"
      } ++ Vector(
        "",
        "Authorization SHA-256 `" + r.attempts
          .flatMap(_.authorizationSha256)
          .headOption
          .fold("-")(syn(r, _)) + "`; freeze-manifest SHA-256 `" +
          r.attempts.flatMap(_.freezeSha256).headOption.fold("-")(syn(r, _)) + "` (every " +
          "attempt carries both). Recorded torn lines of the attempt log: " +
          (if (r.tornLines.isEmpty) "none" else r.tornLines.mkString(", ")) + ".",
        ""
      )

  def markdown(r: EvaluationResult): String = {
    val b = Vector.newBuilder[String]
    b += "# ER evaluation report (`er-evaluation-v1`)"
    b += ""
    val (banner, labels) = banners(r)
    b += banner
    labels.foreach { l =>
      b += ""
      b += "**" + l + "**"
    }
    b += ""
    b += "## Provenance"
    b += ""
    b += "- Mode: `" + r.mode.token + "`"
    b += "- Tool revision: `" + EvaluationCli.ToolRevision + "` (" + EvaluationCli.RevisionStatement + ")"
    b += "- Freeze manifest SHA-256: `" + syn(
      r,
      r.freezeSha256
    ) + "` (evidence class " + r.freeze.evidenceClass + ")"
    r.freeze.policies.foreach(p =>
      b += "- Policy `" + p.label + "`: `" + syn(r, p.sha256) + "` (" + p.status + ")"
    )
    val t = r.freeze.thresholds
    b += "- Thresholds `" + t.thresholdSetVersion + "`: T_A = " + t.tA + ", T_L = " + t.tL + ", T_R = " + t.tR +
      ", G_S = " + t.gS + "; score = " + t.scoreFunction
    b += "- Feature and blocking labels: `" + r.freeze.featureSetVersion + "`, `" + r.freeze.blockingPolicyVersion + "`"
    val a = r.freeze.adjudicator
    b += "- Adjudicator: `" + a.policyVersion + "`, model `" + a.modelVersion + "`, prompt `" + a.promptVersion +
      "` (offline stub, SYNTHETIC/OFFLINE marking); live prompt pin `" + a.promptPin.promptVersion + "` `" +
      syn(r, a.promptPin.promptSha256) + "` (not used by the stub)"
    // Record 607 O4: the synthetic fixture's commit is a placeholder, not a commit.
    b += "- Code commit: `" + syn(r, r.freeze.code.commit) + "`" +
      (if (r.mode == Mode.Synthetic) " (SYN placeholder: not a commit)"
       else " (as stated by the freeze manifest; see the residual under Limits)")
    r.attempt.foreach(n =>
      b += "- Attempt " + n + " (publishing: this report; every attempt is listed under Attempts)"
    )
    b += "- Number formats: " + Rounding
    b += "- Thresholds and weights: " + ThresholdStatement
    Weights.foreach(w => b += "- Weights (match-scoring-v1 §3.3 and §4.3): " + w)
    r.sets.foreach { s =>
      b += "- Set `" + s.set + "`: return file SHA-256 `" + syn(
        r,
        s.returnSummary.sha256
      ) + "`; decision run `" +
        syn(r, s.decisionRunId) + "`, Dc SHA-256 `" + syn(r, s.dcSha256) + "`; decision time " +
        s.decisionTimes.fold("not supplied")(x => x._1 + " to " + x._2)
    }
    r.privateOutputs.foreach { case (n, sha) =>
      b += "- Private output `" + n + "` SHA-256 `" + syn(r, sha) + "`"
    }
    b += ""
    b ++= attemptsSection(r)
    b += "## Evaluation findings"
    r.sets.foreach { s =>
      b += ""
      b += "### Set `" + s.set + "`"
      b += ""
      val rs = s.returnSummary
      b += "Return file: " + rs.rows + " rows; BOM removed: " + rs.bomRemoved + "; labels trimmed " +
        rs.labelsTrimmed + ", case-folded " + rs.labelsFolded + "; id_conflict trimmed " + rs.idConflictsTrimmed +
        ", case-folded " + rs.idConflictsFolded + ", UNSTATED " + rs.idConflictUnstated + "; non-blank notes " +
        rs.nonBlankNotes + "."
      s.kinds.foreach { k =>
        b += ""
        b += "#### " + s.set + " / " + k.kind.token + (if (k.kind == Kind.Work) " (work resolution)"
                                                       else " (researcher resolution, pair level)")
        b += ""
        b ++= confusionTable(k.headline.table)
        b += ""
        b ++= metricsTable(k.headline)
        b += ""
        b += bounds(k.headline.table)
        b += ""
        b += "By match path (recall within a path is recall among the SAME pairs that path decided):"
        b += ""
        b ++= pathTable(k)
        b += ""
        b ++= ruleTable(k)
        b += ""
        b ++= idConflictTable(k)
      }
      b += ""
      b += "#### " + s.set + " / MENTION cluster level (J11)"
      b += ""
      s.cluster match {
        case Left(reason) => b += "Not computed: " + reason + "."
        case Right(m)     =>
          b ++= confusionTable(m.table)
          b += ""
          b ++= metricsTable(m)
          b += ""
          b += bounds(m.table)
      }
      b += ""
      b += ClusterLevel.DormancyStatement
      b += ""
      b += "#### " + s.set + " / representative errors (EV §5)"
      b += ""
      b += ErrorAnalysis.ResidualStatement
      s.errors.foreach { e =>
        b += ""
        b += e.kind.token + ": FP " + e.fpTotal + ", FN " + e.fnTotal + " (" +
          e.fnByOutcome
            .map { case (o, n) => o.token + " " + n }
            .mkString(", ") + "), R-G1 " + e.rg1Total +
          ". Selection: all when at most " + ErrorAnalysis.Limit + ", otherwise the first " + ErrorAnalysis.Limit +
          " by salted hash rank."
        if (e.entries.nonEmpty) {
          b += ""
          b += "| ordinal | kind | path | outcome | rulesFired | diagnosis |"
          b += "|---|---|---|---|---|---|"
          e.entries.foreach { x =>
            b += "| " + s.set + " " + x.ordinal + " | " + x.kind.token + " | " + x.path.wire + " | " +
              x.outcome.token + " | " + x.rulesFired
                .map("`" + _ + "`")
                .mkString(", ") + " | " + x.diagnosis + " |"
          }
        }
      }
    }
    b += ""
    b += "### Pooled (" + r.sets.map(_.set).mkString(" + ") + ")"
    b += ""
    b += "Pooled counts mix sets drawn by different selection rules, so this is not a population estimate. The headline is the primary set."
    r.pooled.foreach { case (k, m) =>
      b += ""
      b += "#### pooled / " + k.token
      b += ""
      b ++= confusionTable(m.table)
      b += ""
      b ++= metricsTable(m)
      b += ""
      b += bounds(m.table)
    }
    b += ""
    b += "## Threshold sensitivity: " + Sensitivity.Heading
    b += ""
    b += "No cell is the policy's performance; the headline is the frozen cell. Cells are recomputed " +
      "from each decision's deciding rule and POINTS=<W>. INCOMPLETE marks cells where a pair's " +
      "outcome needs the core scorer's guard status; those pairs are read as unresolved."
    b += ""
    b += AblationStatement
    r.sets.foreach { s =>
      s.grid.foreach { case (k, cs) =>
        b += ""
        b += "#### " + s.set + " / " + k.token + ": grid (T_L = " + Sensitivity.Frozen.tl + ")"
        b += ""
        cs match {
          case Left(reason) => b += "Not computed: " + reason + "."
          case Right(c)     => b ++= gridTable(c, showTier1 = false)
        }
      }
      s.sweep.foreach { case (k, cs) =>
        b += ""
        b += "#### " + s.set + " / " + k.token + ": T_L sweep (A = 38, R = -9)"
        b += ""
        cs match {
          case Left(reason) => b += "Not computed: " + reason + "."
          case Right(c)     => b ++= gridTable(c, showTier1 = true)
        }
      }
      s.ablation.foreach { case (k, cs) =>
        b += ""
        b += "#### " + s.set + " / " + k.token + ": ablation (A = 38, R = -9, T_L = 9)"
        b += ""
        cs match {
          case Left(reason) => b += "Not computed: " + reason + "."
          case Right(c)     => b ++= ablationTable(c)
        }
      }
    }
    b += ""
    b += "## Limits"
    b += ""
    Limits.foreach(l => b += "- " + l)
    b += ""
    b += "## Tuning proposals"
    b += ""
    b += "None. This report proposes no change. Any change to a weight, threshold, rule, guard, " +
      "feature use, prompt or model is a tuning change under a new label, with its own reason and " +
      "an ER consult review, and a result on these pairs after it is not held-out (EV §9)."
    b.result().mkString("", "\n", "\n")
  }

  /** A metric: counts, the binary64 value, the printed form and its Wilson bounds (EV §4.1). */
  private def fracJson(f: Frac): ujson.Value = ujson.Obj(
    "num" -> f.num.toDouble,
    "den" -> f.den.toDouble,
    "value" -> f.value.fold[ujson.Value](ujson.Null)(ujson.Num(_)),
    "printed" -> pct(f),
    "wilson95" -> f.wilson.fold[ujson.Value](ujson.Null) { case (lo, hi) => ujson.Arr(lo, hi) }
  )

  /** F1 (EV §4.1): no interval, because 2TP/(2TP+FP+FN) is not a binomial proportion. */
  private def f1Json(f: Frac): ujson.Value = ujson.Obj(
    "num" -> f.num.toDouble,
    "den" -> f.den.toDouble,
    "value" -> f.value.fold[ujson.Value](ujson.Null)(ujson.Num(_)),
    "printed" -> pct(f)
  )

  /** Every cell, with row and column totals and n (record 607 request). */
  def tableJson(t: Confusion): ujson.Value =
    ujson.Obj(
      "cells" -> ujson.Obj.from(Label.ordered.map { l =>
        l.token -> ujson.Obj.from(Outcome.ordered.map(o => o.token -> ujson.Num(t(l, o).toDouble)))
      }),
      "rowTotals" -> ujson.Obj.from(
        Label.ordered.map(l => l.token -> ujson.Num(t.rowTotal(l).toDouble))
      ),
      "columnTotals" -> ujson.Obj.from(
        Outcome.ordered.map(o => o.token -> ujson.Num(t.colTotal(o).toDouble))
      ),
      "n" -> t.total.toDouble
    )

  def metricsJson(m: GroupMetrics): ujson.Value = ujson.Obj(
    "table" -> tableJson(m.table),
    "precision" -> fracJson(m.precision),
    "recall" -> fracJson(m.recall),
    "f1" -> m.f1.fold[ujson.Value](ujson.Null)(f1Json),
    "coverage" -> fracJson(m.coverage),
    "unresolvedRate" -> fracJson(m.unresolved),
    "conflictRate" -> fracJson(m.conflict)
  )

  private def boundsJson(t: Confusion): ujson.Value = ujson.Obj(
    "uncertainAsSame" -> metricsJson(Metrics.of(t.uncertainAs(Label.Same))),
    "uncertainAsDifferent" -> metricsJson(Metrics.of(t.uncertainAs(Label.Different)))
  )

  private def idConflictJson(t: IdConflictTab): ujson.Value = ujson.Obj.from(
    IdConflict.ordered.map { c =>
      c.token -> ujson.Obj(
        "n" -> t.rowTotals(c).toDouble,
        "byOutcome" -> ujson.Obj.from(
          Outcome.ordered.map(o => o.token -> ujson.Num(t.byOutcome((c, o)).toDouble))
        ),
        "byReasonCode" -> ujson.Obj.from(
          IdConflictTab.Codes.map(code => code -> ujson.Num(t.byCode((c, code)).toDouble))
        )
      )
    }
  )

  private def cellsJson(e: Either[String, Vector[SensitivityCell]]): ujson.Value =
    e.fold(reason => ujson.Obj("notComputed" -> reason), cs => ujson.Arr.from(cs.map(cellJson)))

  private def cellJson(c: SensitivityCell): ujson.Value = ujson.Obj(
    "A" -> c.thresholds.a.toDouble,
    "R" -> c.thresholds.r.toDouble,
    "T_L" -> c.thresholds.tl.toDouble,
    "metrics" -> metricsJson(c.metrics),
    "indeterminate" -> c.indeterminate.toDouble,
    "tier1Conflicts" -> c.tier1Conflicts.toDouble,
    "tier1Rejections" -> c.tier1Rejections.toDouble
  )

  private def ablationJson(e: Either[String, Vector[AblationCell]]): ujson.Value =
    e.fold(
      reason => ujson.Obj("notComputed" -> reason),
      cs =>
        ujson.Arr.from(cs.map { c =>
          ujson.Obj(
            "id" -> c.spec.id,
            "description" -> c.spec.description,
            "variant" -> ujson.Obj(
              "singleGroupGuard" -> c.spec.variant.singleGroupGuard,
              "sideConflictGuard" -> c.spec.variant.sideConflictGuard,
              "sameWorkPositionGuard" -> c.spec.variant.sameWorkPositionGuard,
              "namedRowRequired" -> c.spec.variant.namedRowRequired,
              "G_S" -> c.spec.variant.supportingGroupMin.toDouble
            ),
            "changed" -> c.changed.toDouble,
            "transitions" -> ujson.Arr.from(c.transitions.map { case ((f, t), n) =>
              ujson.Obj("from" -> f.token, "to" -> t.token, "n" -> n.toDouble)
            }),
            "metrics" -> metricsJson(c.metrics)
          )
        })
    )

  private def attemptJson(r: EvaluationResult, a: AttemptLog.AttemptSummary): ujson.Value =
    ujson.Obj(
      "attempt" -> a.attempt.toDouble,
      "utc" -> a.utc.fold[ujson.Value](ujson.Null)(ujson.Str(_)),
      "mode" -> a.mode.fold[ujson.Value](ujson.Null)(ujson.Str(_)),
      "authorizationSha256" -> a.authorizationSha256.fold[ujson.Value](ujson.Null)(h =>
        ujson.Str(syn(r, h))
      ),
      "freezeManifestSha256" -> a.freezeSha256.fold[ujson.Value](ujson.Null)(h =>
        ujson.Str(syn(r, h))
      ),
      "returnFiles" -> ujson.Arr.from(a.opened.map { case (set, obs, ok) =>
        ujson.Obj(
          "set" -> set,
          "observedSha256" -> obs.fold[ujson.Value](ujson.Null)(h => ujson.Str(syn(r, h))),
          "match" -> ok
        )
      }),
      "labelsRead" -> a.labelsRead,
      "outcome" -> a.outcome,
      "step" -> a.step.fold[ujson.Value](ujson.Null)(ujson.Str(_)),
      "refusalCodes" -> ujson.Obj.from(a.refusalCodes.map { case (c, n) =>
        c -> ujson.Num(n.toDouble)
      }),
      "errorCode" -> a.errorCode.fold[ujson.Value](ujson.Null)(ujson.Str(_)),
      "publication" -> a.publication
    )

  /** The JSON report. Before writing, the writer re-reads its own text and checks that every number
    * reads back to exactly the binary64 value written (EV §4.1); otherwise it refuses by throwing,
    * and no report is written.
    */
  def json(r: EvaluationResult): String = {
    val tree = jsonTree(r)
    val text = ujson.write(tree, indent = 2) + "\n"
    if (!RoundTrip.same(tree, ujson.read(text)))
      throw new IllegalStateException("a JSON number does not read back to its binary64 value")
    text
  }

  /** Evaluate mode only (order 681 item 1); a synthetic report's members are unchanged. */
  private def heldOutJson(r: EvaluationResult): Vector[(String, ujson.Value)] =
    if (r.mode == Mode.Synthetic) Vector.empty
    else {
      val (_, labels) = banners(r)
      Vector(
        "heldOut" -> ujson.Obj(
          "heldOutResultFreezeSha256" -> r.heldOut
            .flatMap(_.firstPublishedFreezeSha256)
            .fold[ujson.Value](ujson.Null)(ujson.Str(_)),
          "labelsSeenDuringTuning" -> r.heldOut.fold[ujson.Value](ujson.Null)(h =>
            ujson.Bool(h.labelsSeenDuringTuning)
          ),
          "heldOutCandidate" -> r.heldOut.exists(_.heldOutCandidate),
          "labels" -> ujson.Arr.from(labels.map(ujson.Str(_)))
        )
      )
    }

  private def jsonTree(r: EvaluationResult): ujson.Value = {
    val tree = jsonBody(r)
    val extra = heldOutJson(r)
    if (extra.isEmpty) tree
    else {
      // The held-out status follows the banner.
      val members = tree.obj.toVector
      val at = members.indexWhere(_._1 == "banner") + 1
      ujson.Obj.from(members.take(at) ++ extra ++ members.drop(at))
    }
  }

  private def jsonBody(r: EvaluationResult): ujson.Value =
    ujson.Obj(
      "schemaVersion" -> "er-evaluation-report-v1",
      "toolRevision" -> EvaluationCli.ToolRevision,
      "mode" -> r.mode.token,
      "banner" -> banners(r)._1,
      "freezeManifestSha256" -> syn(r, r.freezeSha256),
      "freezeEvidenceClass" -> r.freeze.evidenceClass,
      "codeCommit" -> syn(r, r.freeze.code.commit),
      "codeCommitIsSynPlaceholder" -> (r.mode == Mode.Synthetic),
      "synPrefixed" -> (r.mode == Mode.Synthetic),
      "attempt" -> r.attempt.fold[ujson.Value](ujson.Null)(n => ujson.Num(n.toDouble)),
      "attempts" -> ujson.Arr.from(r.attempts.map(attemptJson(r, _))),
      "attemptLogTornLines" -> ujson.Arr.from(r.tornLines.map(n => ujson.Num(n.toDouble))),
      "numberFormat" -> ujson.Obj(
        "rule" -> RoundingRule,
        "roundingMode" -> "HALF_UP",
        "decimals" -> 2,
        "percentFrom" -> "binary64 value x 100.0 in binary64, exact BigDecimal of that product",
        "valueForm" -> "round-trip decimal of the binary64 value; compare values, not strings",
        "wilson" -> "EV §4.1 pinned binary64 steps; lower 0.0 at k = 0, upper 1.0 at k = N",
        "wilsonZ" -> Metrics.Z,
        "intervals" -> ujson.Arr(
          "precision",
          "recall",
          "coverage",
          "unresolvedRate",
          "conflictRate"
        ),
        "f1Interval" -> false
      ),
      "residual" -> EvaluationCli.Residual,
      "thresholdStatement" -> ThresholdStatement,
      "weights" -> ujson.Arr.from(Weights.map(ujson.Str(_))),
      "errorAnalysisStatement" -> ErrorAnalysis.ResidualStatement,
      "policies" -> ujson.Obj.from(
        r.freeze.policies.map(p => p.label -> ujson.Str(syn(r, p.sha256)))
      ),
      "privateOutputs" -> ujson.Obj.from(r.privateOutputs.map { case (n, s) =>
        n -> ujson.Str(syn(r, s))
      }),
      "findings" -> ujson.Arr.from(r.sets.map { s =>
        ujson.Obj(
          "set" -> s.set,
          "returnFileSha256" -> syn(r, s.returnSummary.sha256),
          "returnFile" -> ujson.Obj(
            "rows" -> s.returnSummary.rows,
            "bomRemoved" -> s.returnSummary.bomRemoved,
            "labelsTrimmed" -> s.returnSummary.labelsTrimmed,
            "labelsFolded" -> s.returnSummary.labelsFolded,
            "idConflictsTrimmed" -> s.returnSummary.idConflictsTrimmed,
            "idConflictsFolded" -> s.returnSummary.idConflictsFolded,
            "idConflictUnstated" -> s.returnSummary.idConflictUnstated,
            "nonBlankNotes" -> s.returnSummary.nonBlankNotes
          ),
          "decisionRunId" -> syn(r, s.decisionRunId),
          "dcSha256" -> syn(r, s.dcSha256),
          "kinds" -> ujson.Arr.from(s.kinds.map { k =>
            ujson.Obj(
              "kind" -> k.kind.token,
              "headline" -> metricsJson(k.headline),
              "uncertainAsSame" -> metricsJson(k.uncertainAsSame),
              "uncertainAsDifferent" -> metricsJson(k.uncertainAsDifferent),
              "byPath" -> ujson.Arr.from(k.paths.map { g =>
                ujson.Obj(
                  "path" -> g.name,
                  "metrics" -> metricsJson(g.metrics),
                  "rules" -> ujson.Obj.from(g.ruleCounts.map { case (n, c) =>
                    n -> ujson.Num(c.toDouble)
                  }),
                  "outcomes" -> ujson.Obj.from(g.outcomeCounts.map { case (o, c) =>
                    o.token -> ujson.Num(c.toDouble)
                  })
                )
              }),
              "idConflict" -> idConflictJson(k.idConflict),
              "rg1AcceptedWithIdConflict" -> k.rg1AcceptedWithIdConflict.toDouble
            )
          }),
          "clusterLevel" -> s.cluster.fold[ujson.Value](
            reason => ujson.Obj("notComputed" -> reason),
            m => ujson.Obj("headline" -> metricsJson(m), "bounds" -> boundsJson(m.table))
          ),
          "errors" -> ujson.Arr.from(s.errors.map { e =>
            ujson.Obj(
              "kind" -> e.kind.token,
              "fp" -> e.fpTotal.toDouble,
              "fn" -> e.fnTotal.toDouble,
              "rg1" -> e.rg1Total.toDouble,
              "fnByOutcome" -> ujson.Obj.from(e.fnByOutcome.map { case (o, n) =>
                o.token -> ujson.Num(n.toDouble)
              }),
              "entries" -> ujson.Arr.from(e.entries.map { x =>
                ujson.Obj(
                  "ordinal" -> (s.set + " " + x.ordinal),
                  "kind" -> x.kind.token,
                  "matchPath" -> x.path.wire,
                  "outcome" -> x.outcome.token,
                  "rulesFired" -> ujson.Arr.from(x.rulesFired.map(ujson.Str(_))),
                  "diagnosis" -> x.diagnosis
                )
              })
            )
          }),
          "sensitivityPostHoc" -> ujson.Obj(
            "heading" -> Sensitivity.Heading,
            "grid" -> ujson.Obj.from(s.grid.map { case (k, cs) => k.token -> cellsJson(cs) }),
            "tlSweep" -> ujson.Obj.from(s.sweep.map { case (k, cs) => k.token -> cellsJson(cs) }),
            "ablationStatement" -> AblationStatement,
            "ablation" -> ujson.Obj.from(s.ablation.map { case (k, cs) =>
              k.token -> ablationJson(cs)
            })
          )
        )
      }),
      "pooled" -> ujson.Obj.from(r.pooled.map { case (k, m) => k.token -> metricsJson(m) }),
      "pooledBounds" -> ujson.Obj.from(r.pooled.map { case (k, m) =>
        k.token -> boundsJson(m.table)
      }),
      "tuningProposals" -> ujson.Arr()
    )
}

/** The writer's round-trip check of EV §4.1: two JSON trees are the same, every number compared by
  * its binary64 bits.
  */
object RoundTrip {
  def same(a: ujson.Value, b: ujson.Value): Boolean = (a, b) match {
    case (ujson.Num(x), ujson.Num(y)) =>
      java.lang.Double.doubleToRawLongBits(x) == java.lang.Double.doubleToRawLongBits(y)
    case (ujson.Arr(xs), ujson.Arr(ys)) =>
      xs.size == ys.size && xs.zip(ys).forall { case (x, y) => same(x, y) }
    case (ujson.Obj(xs), ujson.Obj(ys)) =>
      xs.keys.toVector == ys.keys.toVector && xs.keys.forall(k => same(xs(k), ys(k)))
    case _ => a == b
  }
}
