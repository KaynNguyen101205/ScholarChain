package scholarchain.domain

/** The v2-only per-record part of reader check (f). Call only after canonical line decoding and
  * completion validation; the reader maps any returned errors to RECORD_POLICY_LABEL_MISMATCH. This
  * checks bindings, not acceptance, inventory integrity or producer recomputation.
  */
object ResolutionRecordPolicyBinding {
  def validateV2(
      artifact: ResolutionArtifact,
      record: Any,
      policyVersion: String,
      policySha256: String
  ): Vector[ValidationError] = {
    val e = new Errors
    e.when(
      policyVersion != ResolutionRulesProfile.V2.policyVersion,
      "policyVersion",
      "expected the v2 completion policy label"
    )
    e.textHash("policySha256", policySha256)
    def provenance(p: Provenance): Unit =
      e.when(
        p == null || p.policyVersion != Some(policyVersion),
        "provenance.policyVersion",
        "must equal the completion policyVersion"
      )
    def rung(rules: Vector[String]): Unit =
      e.when(
        rules == null || rules.headOption != Some(policyVersion + "/S-4.2"),
        "rulesFired",
        "must start with the v2 S-4.2 rung token"
      )
    (artifact, record) match {
      case (ResolutionArtifact.Authorships, r: AuthorshipRecord)    => provenance(r.provenance)
      case (ResolutionArtifact.Researchers, r: CanonicalResearcher) => provenance(r.provenance)
      case (ResolutionArtifact.ReviewItems, r: ReviewQueueItem)     => provenance(r.provenance)
      case (ResolutionArtifact.Membership, r: ResearcherMembership) =>
        provenance(r.provenance)
        if (r.mentionClass == MentionClass.Mapped)
          if (r.rulesFired == null || r.rulesFired.isEmpty)
            e.add("rulesFired", "MAPPED membership must carry the v2 S-4.2 rung token")
          else rung(r.rulesFired.get)
      case (ResolutionArtifact.DerivedDecisions, r: MatchDecisionV2) =>
        provenance(r.provenance)
        e.when(
          r.decisionPolicyVersion != policyVersion,
          "decisionPolicyVersion",
          "must equal the completion policyVersion"
        )
        rung(r.rulesFired)
      case (ResolutionArtifact.Counts, r: ResearcherCount) =>
        provenance(r.provenance)
        if (r.header == null) e.add("header", "must not be null")
        else {
          e.when(
            r.header.resolutionPolicyVersion != policyVersion,
            "header.resolution.policyVersion",
            "must equal the completion policyVersion"
          )
          e.when(
            r.header.policySha256 != policySha256,
            "header.resolution.policySha256",
            "must equal the completion policySha256"
          )
        }
      case _ => e.add("artifact", "decoded record type does not match the artifact")
    }
    e.result
  }
}
