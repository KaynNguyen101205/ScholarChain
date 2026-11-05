package scholarchain.domain

/** Every stable-ID formula, in one place. Each function validates its inputs, then frames them with
  * `IdHash` and returns a typed ID. A function never reads a clock, a random source, or a Double.
  *
  * Formulas (`H` is the first 128 bits of SHA-256 over the framed preimage, as 32 lowercase hex
  * characters; the preimage is `field(tag) field("v1") field(input 1) ...`, see IdHash):
  *
  * work (authoritative) `<source namespace>:<source record ID>` work (fallback)
  * `scw1:H(source, normalizedTitle, year or empty, authorCount, author 0, ...)` mention
  * `mnt1:H(workId, position, rawName)` researcher (external) `orcid:<validated ORCID iD>`
  * researcher (anchor) `scr1:H(source, sourceAuthorId)` coauthor edge
  * `ce1:H(researcherA, researcherB, windowStartYear, windowEndYear, policyVersion)` with
  * `researcherA < researcherB` under UnsignedUtf8 graph edge
  * `ge1:H(edgeClass, from, to, policyVersion, sourceEvidence)`, endpoints in canonical order for an
  * undirected class source evidence `sev1:H(sorted distinct source record IDs)`; for
  * COAUTHORED_WITH the source evidence is the coauthor edge ID instead, which embeds the window
  * chunk or profile `chk1:H(entityId, sourceVersion, documentType, ordinal or empty, textHash)`
  * evidence `ev1:H(evidenceType, subjectId, payloadRef, runId or empty, textHash or empty)`
  * evidence bundle `evb1:H(queryId, sorted distinct evidence IDs)` match decision
  * `md1:H(sourceId, targetId, policyVersion, runId)` venue, institution, topic (no source ID)
  * `scv1:`, `sci1:`, `sct1:` + `H(source, normalizedName)` journal venue (no source ID)
  * `scv1:H(source, normalizedName)` under the tag `scholarchain.venue-journal` dataset snapshot
  * node `dss1:H(source, snapshot)` Crossref work `crossref:<CrossrefDoi.recordId(raw DOI)>`, the
  * authoritative form, no new hash
  *
  * A researcher is never identified by a name. The only anchor input is an AnchorKey, which is a
  * source-assigned author key, and there is no overload that accepts a name.
  */
object StableIds {

  private val SchemeVersion = "v1"

  private def invalid[A](path: String, message: String): Either[Vector[ValidationError], A] =
    Left(Vector(ValidationError(path, message)))

  private def checked[A](
      e: Errors
  )(make: => Either[Vector[ValidationError], A]): Either[Vector[ValidationError], A] = {
    val errors = e.result
    if (errors.nonEmpty) Left(errors) else make
  }

  private def hashed(prefix: String, tag: String, fields: Vector[String]): String =
    IdHash.id(prefix, tag, SchemeVersion, fields)

  // ---- work and mention -------------------------------------------------------------------------

  /** The authoritative work ID `<namespace>:<sourceRecordId>`. The source must have a namespace. */
  def workId(source: SourceType, sourceRecordId: String): Either[Vector[ValidationError], WorkId] =
    source.namespace match {
      case None => invalid("source", source.wire + " has no authoritative work namespace")
      case Some(_) if sourceRecordId == null => invalid("sourceRecordId", "must not be null")
      case Some(ns)                          => WorkId.parse(ns + ":" + sourceRecordId)
    }

  /** The fallback work ID for a source record that has no authoritative ID. */
  def workIdFallback(
      source: SourceType,
      normalizedTitle: String,
      year: Option[Int],
      authorSequence: Vector[String]
  ): Either[Vector[ValidationError], WorkId] = {
    val e = new Errors
    e.text("normalizedTitle", normalizedTitle)
    e.optYear("year", year)
    e.texts("authorSequence", authorSequence)
    checked(e) {
      val fields = Vector(
        source.wire,
        normalizedTitle,
        year.map(_.toString).getOrElse(""),
        authorSequence.size.toString
      ) ++ authorSequence
      WorkId.parse(hashed("scw1", "scholarchain.work", fields))
    }
  }

  def mentionId(
      workId: WorkId,
      position: Int,
      rawName: String
  ): Either[Vector[ValidationError], MentionId] = {
    val e = new Errors
    e.when(position < 0, "position", "must not be negative, got " + position)
    e.text("rawName", rawName)
    checked(e)(
      MentionId.parse(
        hashed(
          "mnt1",
          "scholarchain.author-mention",
          Vector(workId.value, position.toString, rawName)
        )
      )
    )
  }

  // ---- researcher ---------------------------------------------------------------------------------

  /** `orcid:<iD>` for a bare ORCID iD with a correct check character. */
  def researcherIdFromOrcid(bareOrcid: String): Either[Vector[ValidationError], ResearcherId] =
    if (bareOrcid == null) invalid("bareOrcid", "must not be null")
    else ResearcherId.parse("orcid:" + bareOrcid)

  /** `scr1:H(source, sourceAuthorId)`. Total: an AnchorKey is already validated, so an unresolved
    * or non-person OpenAlex anchor (empty, `null`, `deleted`) never reaches this function: it stops
    * earlier, as a Left from `AnchorKey.create`. A syntactically valid anchor yields only this
    * anchor-derived ID, never an `openalex:` ID and never a verified identity.
    */
  def researcherIdFromAnchor(anchor: AnchorKey): ResearcherId =
    ResearcherId.parse(
      hashed("scr1", "scholarchain.researcher", Vector(anchor.source.wire, anchor.sourceAuthorId))
    ) match {
      case Right(id)    => id
      case Left(errors) => throw new IllegalStateException(errors.mkString("; "))
    }

  /** Picks the canonical researcher ID from validated external IDs by
    * `ExternalId.canonicalPrecedence`. Two different ORCID iDs are a conflict, not a choice. With
    * no usable external ID the result is Left, and the caller falls back to an AnchorKey.
    */
  def researcherIdFromExternalIds(
      ids: Vector[ExternalId]
  ): Either[Vector[ValidationError], ResearcherId] = {
    val orcids = ids.filter(_.namespace == ExternalId.OrcidNamespace).map(_.value).distinct
    if (orcids.size > 1)
      invalid(
        "externalIds",
        "conflicting ORCID iDs " + orcids.mkString("[", ", ", "]") + "; the identity is not decided"
      )
    else if (orcids.size == 1) researcherIdFromOrcid(orcids.head)
    else if (ids.exists(_.namespace == ExternalId.OpenAlexNamespace))
      invalid(
        "externalIds",
        "only an openalex ID is present; direct openalex: canonical researcher IDs are not supported by the current identity policy (an OpenAlex SOURCE author anchor, AnchorKey(OPENALEX, A<digits>), is supported)"
      )
    else invalid("externalIds", "no external ID that can be canonical")
  }

  // ---- edges --------------------------------------------------------------------------------------

  /** Requires `a < b` under UnsignedUtf8. Use `PairOrder.canonicalizeIds` first for unordered
    * input.
    */
  def coauthorEdgeId(
      a: ResearcherId,
      b: ResearcherId,
      window: TimeWindow,
      policyVersion: String
  ): Either[Vector[ValidationError], CoauthorEdgeId] = {
    val e = new Errors
    PairOrder.problem(a.value, b.value).foreach(m => e.add("researcherB", m))
    e.versionLabel("policyVersion", policyVersion)
    checked(e) {
      CoauthorEdgeId.parse(
        hashed(
          "ce1",
          "scholarchain.coauthor-edge",
          Vector(
            a.value,
            b.value,
            window.startYear.toString,
            window.endYear.toString,
            policyVersion
          )
        )
      )
    }
  }

  /** For an undirected class both endpoints must already be canonical: `from < to`. */
  def graphEdgeId(
      edgeClass: EdgeClass,
      from: String,
      to: String,
      policyVersion: String,
      sourceEvidence: String
  ): Either[Vector[ValidationError], GraphEdgeId] = {
    val e = new Errors
    // The ID grammar of each endpoint is checked first. The pair-order check needs two endpoints
    // that are non-null, well-formed IDs, so it runs only when both passed.
    val fromProblem = IdGrammar.anyNodeIdProblem(from)
    val toProblem = IdGrammar.anyNodeIdProblem(to)
    fromProblem.foreach(m => e.add("fromId", m))
    toProblem.foreach(m => e.add("toId", m))
    e.when(from == to, "toId", "an edge needs two different endpoints")
    if (!edgeClass.directed && fromProblem.isEmpty && toProblem.isEmpty)
      PairOrder.problem(from, to).foreach(m => e.add("toId", m))
    e.versionLabel("policyVersion", policyVersion)
    e.token("sourceEvidence", sourceEvidence)
    checked(e) {
      GraphEdgeId.parse(
        hashed(
          "ge1",
          "scholarchain.graph-edge",
          Vector(edgeClass.wire, from, to, policyVersion, sourceEvidence)
        )
      )
    }
  }

  /** `sev1:H(sorted distinct IDs)`, the source evidence of a graph edge that is not
    * COAUTHORED_WITH.
    */
  def sourceEvidenceDigest(
      sourceRecordIds: Vector[String]
  ): Either[Vector[ValidationError], String] = {
    val e = new Errors
    e.nonEmpty("sourceRecordIds", sourceRecordIds)
    e.tokens("sourceRecordIds", sourceRecordIds)
    checked(e)(
      Right(
        hashed(
          "sev1",
          "scholarchain.source-evidence",
          UnsignedUtf8.sorted(sourceRecordIds.distinct)
        )
      )
    )
  }

  def datasetSnapshotNodeId(
      source: SourceType,
      snapshot: String
  ): Either[Vector[ValidationError], String] = {
    val e = new Errors
    e.token("snapshot", snapshot)
    checked(e)(
      Right(hashed("dss1", "scholarchain.dataset-snapshot", Vector(source.wire, snapshot)))
    )
  }

  // ---- chunks, evidence, decisions ----------------------------------------------------------------

  def chunkId(
      entityId: String,
      sourceVersion: String,
      documentType: String,
      ordinal: Option[Int],
      textHash: String
  ): Either[Vector[ValidationError], ChunkId] = {
    val e = new Errors
    e.token("entityId", entityId)
    e.token("sourceVersion", sourceVersion)
    e.token("documentType", documentType)
    ordinal.foreach(o => e.when(o < 0, "ordinal", "must not be negative, got " + o))
    e.textHash("textHash", textHash)
    checked(e) {
      ChunkId.parse(
        hashed(
          "chk1",
          "scholarchain.chunk",
          Vector(
            entityId,
            sourceVersion,
            documentType,
            ordinal.map(_.toString).getOrElse(""),
            textHash
          )
        )
      )
    }
  }

  def evidenceId(
      evidenceType: EvidenceType,
      subjectId: String,
      payloadRef: String,
      runId: Option[RunId],
      textHash: Option[String]
  ): Either[Vector[ValidationError], EvidenceId] = {
    val e = new Errors
    e.token("subjectId", subjectId)
    e.token("payloadRef", payloadRef)
    e.optTextHash("textHash", textHash)
    checked(e) {
      EvidenceId.parse(
        hashed(
          "ev1",
          "scholarchain.evidence",
          Vector(
            evidenceType.wire,
            subjectId,
            payloadRef,
            runId.map(_.value).getOrElse(""),
            textHash.getOrElse("")
          )
        )
      )
    }
  }

  def evidenceBundleId(
      queryId: QueryId,
      evidenceIds: Vector[EvidenceId]
  ): Either[Vector[ValidationError], EvidenceBundleId] =
    EvidenceBundleId.parse(
      hashed(
        "evb1",
        "scholarchain.evidence-bundle",
        queryId.value +: UnsignedUtf8.sorted(evidenceIds.map(_.value).distinct)
      )
    )

  def matchDecisionId(
      sourceId: String,
      targetId: String,
      policyVersion: String,
      runId: RunId
  ): Either[Vector[ValidationError], MatchDecisionId] = {
    val e = new Errors
    IdGrammar.anyNodeIdProblem(sourceId).foreach(m => e.add("sourceId", m))
    IdGrammar.anyNodeIdProblem(targetId).foreach(m => e.add("targetId", m))
    e.versionLabel("policyVersion", policyVersion)
    checked(e)(
      MatchDecisionId.parse(
        hashed(
          "md1",
          "scholarchain.match-decision",
          Vector(sourceId, targetId, policyVersion, runId.value)
        )
      )
    )
  }

  // ---- venue, institution, topic ------------------------------------------------------------------

  private def namedEntity(
      prefix: String,
      tag: String,
      source: SourceType,
      normalizedName: String
  ): Either[Vector[ValidationError], String] = {
    val e = new Errors
    e.text("normalizedName", normalizedName)
    checked(e)(Right(hashed(prefix, tag, Vector(source.wire, normalizedName))))
  }

  def venueIdFromName(
      source: SourceType,
      normalizedName: String
  ): Either[Vector[ValidationError], VenueId] =
    namedEntity("scv1", "scholarchain.venue", source, normalizedName).flatMap(VenueId.parse)

  /** The ID of a venue named by a DBLP `journal` element: `scv1:H(source, normalizedName)` under
    * the tag `scholarchain.venue-journal`. It differs from [[venueIdFromName]] (tag
    * `scholarchain.venue`, used for `booktitle`) by the tag only, so a journal and a booktitle with
    * one name get two IDs, and the `scv1` prefix, the VenueId grammar and every existing ID are
    * unchanged. The caller passes the `TextNormalization.folded` (text-normalization-v1) form; this
    * function hashes the input as given and does not fold again. A null, blank or ill-formed
    * (unpaired surrogate) name is a Left at `normalizedName`.
    */
  def venueIdFromJournalName(
      source: SourceType,
      normalizedName: String
  ): Either[Vector[ValidationError], VenueId] =
    namedEntity("scv1", "scholarchain.venue-journal", source, normalizedName).flatMap(VenueId.parse)

  def institutionIdFromName(
      source: SourceType,
      normalizedName: String
  ): Either[Vector[ValidationError], InstitutionId] =
    namedEntity("sci1", "scholarchain.institution", source, normalizedName).flatMap(
      InstitutionId.parse
    )

  def topicIdFromName(
      source: SourceType,
      normalizedName: String
  ): Either[Vector[ValidationError], TopicId] =
    namedEntity("sct1", "scholarchain.topic", source, normalizedName).flatMap(TopicId.parse)

  // ---- answers ------------------------------------------------------------------------------------

  /** The hash stored in AnswerResponse.answerHash: `sha256:` plus the full SHA-256 of the framed
    * fields `queryId, summary, abstained, claimCount`, then for each claim in order `claimId, text,
    * verificationStatus wire, evidenceCount, evidence ID...`.
    */
  def answerHash(
      queryId: QueryId,
      summary: String,
      abstained: Boolean,
      claims: Vector[AnswerClaim]
  ): String = {
    val claimFields = claims.flatMap { c =>
      Vector(
        c.claimId,
        c.text,
        c.verificationStatus.wire,
        c.evidenceIds.size.toString
      ) ++ c.evidenceIds.map(_.value)
    }
    val fields = Vector(
      queryId.value,
      summary,
      if (abstained) "true" else "false",
      claims.size.toString
    ) ++ claimFields
    "sha256:" + IdHash.hex(
      IdHash.sha256(IdHash.preimage("scholarchain.answer", SchemeVersion, fields))
    )
  }

  // ---- Phase 4C additions (additive only) -------------------------------------------------------
  //
  // Provider-identified OpenAlex entities. No new hash: the authoritative `<namespace>:<source ID>`
  // form is already legal for WorkId, InstitutionId and TopicId. These constructors add the one
  // thing `parse` alone cannot: the OpenAlex grammar of the local part (see OpenAlexEntityId), so a
  // URL spelling, a wrong letter or a fixture namespace never becomes an ID. Nothing here derives an
  // ID from a name.

  /** `openalex:W<digits>` for a raw OpenAlex work ID, bare or in the URL form. */
  def openAlexWorkId(raw: String): Either[Vector[ValidationError], WorkId] =
    OpenAlexEntityId
      .normalize(OpenAlexEntityId.Kind.Work, raw)
      .flatMap(bare => workId(SourceType.OpenAlex, bare))

  /** `openalex:I<digits>` for a raw OpenAlex institution ID, bare or in the URL form. */
  def openAlexInstitutionId(raw: String): Either[Vector[ValidationError], InstitutionId] =
    OpenAlexEntityId
      .normalize(OpenAlexEntityId.Kind.Institution, raw)
      .flatMap(bare => InstitutionId.parse(openAlexPrefix + bare))

  /** `openalex:T<digits>` for a raw OpenAlex topic ID, bare or in the URL form. */
  def openAlexTopicId(raw: String): Either[Vector[ValidationError], TopicId] =
    OpenAlexEntityId
      .normalize(OpenAlexEntityId.Kind.Topic, raw)
      .flatMap(bare => TopicId.parse(openAlexPrefix + bare))

  // `openalex:`, taken from SourceType so the namespace is written in one place only.
  private def openAlexPrefix: String = SourceType.OpenAlex.namespace.getOrElse("") + ":"

  /** `sia1:H(sourceType, snapshot, recordId, sourcePath, namespace)`, the ID of one source
    * identifier assertion. It is location identity: the snapshot, the source record, the path
    * inside that record and the namespace. The asserted value, its normalized form, the subject,
    * the run and the policy are not inputs, so a re-run gives the same ID, the same value at two
    * paths or in two snapshots gives two IDs, and two records with one ID and different content are
    * a visible conflict.
    */
  def sourceIdentifierAssertionId(
      source: SourceRef,
      sourcePath: String,
      namespace: IdentifierNamespace
  ): Either[Vector[ValidationError], SourceAssertionId] = {
    val e = new Errors
    e.when(source == null, "source", "must not be null")
    SourcePath.problem(sourcePath).foreach(m => e.add("sourcePath", m))
    e.when(namespace == null, "namespace", "must not be null")
    checked(e)(
      SourceAssertionId.parse(
        hashed(
          "sia1",
          "scholarchain.source-identifier-assertion",
          Vector(
            source.sourceType.wire,
            source.snapshot,
            source.recordId,
            sourcePath,
            namespace.wire
          )
        )
      )
    )
  }

  /** `sas1:H(sourceType, snapshot, recordId, sourcePath, kind)`, the ID of one source association,
    * with the same location-identity rule as [[sourceIdentifierAssertionId]]. The score is not an
    * input.
    */
  def sourceAssociationId(
      source: SourceRef,
      sourcePath: String,
      kind: SourceAssociationKind
  ): Either[Vector[ValidationError], SourceAssociationId] = {
    val e = new Errors
    e.when(source == null, "source", "must not be null")
    SourcePath.problem(sourcePath).foreach(m => e.add("sourcePath", m))
    e.when(kind == null, "kind", "must not be null")
    checked(e)(
      SourceAssociationId.parse(
        hashed(
          "sas1",
          "scholarchain.source-association",
          Vector(source.sourceType.wire, source.snapshot, source.recordId, sourcePath, kind.wire)
        )
      )
    )
  }

  // ---- Phase 4D additions (additive only) -------------------------------------------------------
  //
  // The three exact-identifier IDs (ExactIdentifiers.scala). None of them is an identity, a match
  // or a decision ID, and none has a run, a time or a policy input.

  /** `eio1:H(sourceType, snapshot, recordId, originKind, sourcePath, namespace)`, the ID of one
    * exact-identifier observation. Location identity, as for [[sourceIdentifierAssertionId]]: the
    * subject and the value are functions of the location, so they are not inputs.
    */
  def exactIdentifierObservationId(
      source: SourceRef,
      originKind: ExactObservationOrigin,
      sourcePath: String,
      namespace: IdentifierNamespace
  ): Either[Vector[ValidationError], ExactObservationId] = {
    val e = new Errors
    e.when(source == null, "source", "must not be null")
    e.when(originKind == null, "originKind", "must not be null")
    SourcePath.problem(sourcePath).foreach(m => e.add("sourcePath", m))
    e.when(namespace == null, "namespace", "must not be null")
    checked(e)(
      ExactObservationId.parse(
        hashed(
          "eio1",
          "scholarchain.exact-identifier-observation",
          Vector(
            source.sourceType.wire,
            source.snapshot,
            source.recordId,
            originKind.wire,
            sourcePath,
            namespace.wire
          )
        )
      )
    )
  }

  /** `eig1:H(namespace, normalizedValue, memberCount, memberDigest)`, the ID of one
    * exact-identifier group. Content-addressed: the same members give the same ID whether or not
    * they are listed, and a different member set gives a different ID.
    */
  def exactIdentifierGroupId(
      namespace: IdentifierNamespace,
      normalizedValue: String,
      memberCount: Long,
      memberDigest: String
  ): Either[Vector[ValidationError], ExactGroupId] = {
    val e = new Errors
    e.when(namespace == null, "namespace", "must not be null")
    e.token("normalizedValue", normalizedValue)
    e.count("memberCount", memberCount)
    e.textHash("memberDigest", memberDigest)
    checked(e)(
      ExactGroupId.parse(
        hashed(
          "eig1",
          "scholarchain.exact-identifier-group",
          Vector(namespace.wire, normalizedValue, memberCount.toString, memberDigest)
        )
      )
    )
  }

  /** `exc1:H(kind, namespace, sourceType, snapshot, recordId|"", subjectId|"", normalizedValue|"",
    * observationCount, memberDigest)`, the ID of one exact-identifier conflict. A present scalar is
    * a non-empty token, so the empty field of an absent one is unambiguous.
    */
  def exactIdentifierConflictId(
      kind: ExactConflictKind,
      namespace: IdentifierNamespace,
      sourceType: SourceType,
      snapshot: String,
      recordId: Option[String],
      subjectId: Option[String],
      normalizedValue: Option[String],
      observationCount: Long,
      memberDigest: String
  ): Either[Vector[ValidationError], ExactConflictId] = {
    val e = new Errors
    e.when(kind == null, "kind", "must not be null")
    e.when(namespace == null, "namespace", "must not be null")
    e.when(sourceType == null, "sourceType", "must not be null")
    e.token("snapshot", snapshot)
    e.optToken("recordId", recordId)
    e.optToken("subjectId", subjectId)
    e.optToken("normalizedValue", normalizedValue)
    e.count("observationCount", observationCount)
    e.textHash("memberDigest", memberDigest)
    checked(e)(
      ExactConflictId.parse(
        hashed(
          "exc1",
          "scholarchain.exact-identifier-conflict",
          Vector(
            kind.wire,
            namespace.wire,
            sourceType.wire,
            snapshot,
            recordId.getOrElse(""),
            subjectId.getOrElse(""),
            normalizedValue.getOrElse(""),
            observationCount.toString,
            memberDigest
          )
        )
      )
    )
  }

  // ---- Phase 4E additions (additive only) -------------------------------------------------------
  //
  // The two candidate-generation IDs (MatchCandidates.scala). Candidate generation only: neither is
  // an identity, a match or a decision ID, and neither has a run, a clock, a bound or a block-content
  // input.

  /** `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`, the ID of one candidate
    * block. It names the blocking key, not its members: a task can cite a block without holding
    * them. `level` is decimal text. The family and the level must belong to the subject kind's
    * ladder; whether `keyText` has the layout of its level is the record's rule
    * (`BlockingPolicy.rootKeyText`).
    */
  def candidateBlockId(
      blockingPolicyVersion: String,
      subjectKind: SourceSubjectKind,
      family: scholarchain.blocking.BlockingFamily,
      level: Int,
      keyText: String
  ): Either[Vector[ValidationError], CandidateBlockId] = {
    val e = new Errors
    e.versionLabel("blockingPolicyVersion", blockingPolicyVersion)
    e.when(subjectKind == null, "subjectKind", "must not be null")
    e.when(family == null, "family", "must not be null")
    if (subjectKind != null && family != null)
      e.when(
        family.subjectKind != subjectKind,
        "subjectKind",
        "must be " + family.subjectKind.wire + " for family " + family.wire
      )
    if (family != null)
      e.when(
        level < 0 || level > family.lastLevel,
        "level",
        "must be between 0 and " + family.lastLevel + " for family " + family.wire + ", got " + level
      )
    e.text("keyText", keyText)
    checked(e)(
      CandidateBlockId.parse(
        hashed(
          "cbk1",
          "scholarchain.candidate-block",
          Vector(blockingPolicyVersion, subjectKind.wire, family.wire, level.toString, keyText)
        )
      )
    )
  }

  /** `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType,
    * right.snapshot, blockingPolicyVersion, featureSetVersion)`, the ID of one match candidate.
    * `leftId < rightId` strictly under UnsignedUtf8 (PairOrder), and each ID must parse for the
    * subject kind. No run, bound, block, feature value or clock is an input, so another RunId gives
    * the same ID.
    */
  def matchCandidateId(
      subjectKind: SourceSubjectKind,
      leftId: String,
      rightId: String,
      left: SourceRef,
      right: SourceRef,
      blockingPolicyVersion: String,
      featureSetVersion: String
  ): Either[Vector[ValidationError], MatchCandidateId] = {
    val e = new Errors
    if (subjectKind == null) e.add("subjectKind", "must not be null")
    else
      e.when(
        subjectKind != SourceSubjectKind.Work && subjectKind != SourceSubjectKind.Mention,
        "subjectKind",
        "must be WORK or MENTION, got " + subjectKind.wire
      )
    val leftProblem = SourceAssertionRules.subjectProblem(subjectKind, leftId, None)
    val rightProblem = SourceAssertionRules.subjectProblem(subjectKind, rightId, None)
    leftProblem.foreach(m => e.add("leftId", m))
    rightProblem.foreach(m => e.add("rightId", m))
    if (leftId != null && rightId != null && leftProblem.isEmpty && rightProblem.isEmpty)
      PairOrder.problem(leftId, rightId).foreach(m => e.add("rightId", m))
    e.when(left == null, "left", "must not be null")
    e.when(right == null, "right", "must not be null")
    e.versionLabel("blockingPolicyVersion", blockingPolicyVersion)
    e.versionLabel("featureSetVersion", featureSetVersion)
    checked(e)(
      MatchCandidateId.parse(
        hashed(
          "mc1",
          "scholarchain.match-candidate",
          Vector(
            subjectKind.wire,
            leftId,
            rightId,
            left.sourceType.wire,
            left.snapshot,
            right.sourceType.wire,
            right.snapshot,
            blockingPolicyVersion,
            featureSetVersion
          )
        )
      )
    )
  }

  // ---- Phase 4G addition (additive only) --------------------------------------------------------

  /** `crossref:<recordId>` for the raw `DOI` of a Crossref works record, where `recordId` is
    * `CrossrefDoi.recordId(raw)`. No new hash and no new prefix: the existing authoritative form.
    */
  def crossrefWorkId(raw: String): Either[Vector[ValidationError], WorkId] =
    CrossrefDoi.recordId(raw).flatMap(workId(SourceType.Crossref, _))
}
