package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import scholarchain.domain.{
  ExactIdentifierObservation,
  ExactIdentifierRules,
  IdHash,
  IdentifierNamespace,
  OrcidDoiStatus,
  OrcidWorkClaim,
  Provenance,
  RunId,
  SourceIdentifierAssertion,
  SourceRef,
  SourceType,
  TextNormalization,
  ValidationError,
  WorkRecord
}

// J03's per-line rules, pure and Hadoop-free, so every rule is testable without a job. The
// contract rules (eligibility, normalization, IDs, paths) are core's: this file only decides which
// upstream value is offered to which core factory, and what is counted when none applies.

/** The facts a J03 mapper needs about the one upstream run its input belongs to.
  *
  * @param sourceType
  *   the source the run bound for the role (4H): DBLP, or OPENALEX or CROSSREF for
  *   SOURCE_NORMALIZE. Every record must come from it.
  * @param policy
  *   the upstream policy label the driver observed in its pre-scan (DBLP), or the label paired with
  *   the bound source (OpenAlex or Crossref). Every record must carry exactly it.
  */
final case class UpstreamContext(
    role: UpstreamRole,
    sourceType: SourceType,
    snapshot: String,
    originRunId: RunId,
    identifierRunId: RunId,
    maxObservationsPerRecord: Int,
    policy: String
)

/** What one upstream line gives. Exactly one outcome per line. */
sealed abstract class ObservationOutcome {
  def tally: CounterTally
}

/** The line is accepted: its observations, possibly none, and its counters. */
final case class Observed(observations: Vector[ExactIdentifierObservation], tally: CounterTally)
    extends ObservationOutcome

/** The record carries more observations than `maxObservationsPerRecord`: a counted reject, and no
  * observation of it is emitted.
  */
final case class RejectedObservationRecord(reject: IdentifierRejectRecord, tally: CounterTally)
    extends ObservationOutcome

/** Phase 4K: one J02 ORCID claim. `index` is the J03 key and `orcid-doi-index-v1` line of an
  * index-eligible claim (policy §4.1), or None for a claim that is counted and not indexed (§4.2).
  */
final case class ClaimOutcome(index: Option[(String, String)], tally: CounterTally)
    extends ObservationOutcome

/** An upstream integrity failure: the run FAILS, typed, with nothing published (08 §4). */
final case class IntegrityFailed(failure: IntegrityFailure) extends ObservationOutcome {
  def tally: CounterTally = CounterTally.empty
}

object IdentifierObservations {

  /** The upstream policies J03 interprets (08 §2 M2; 4F `22` §4). Any other is
    * UNSUPPORTED_UPSTREAM_POLICY. A DBLP run's one label is observed by the driver's pre-scan, and
    * the run records that label, never a constant.
    */
  val DblpPolicies: Set[String] = DblpFieldAssembly.AcceptedPolicyVersions
  val OpenAlexPolicies: Set[String] = OpenAlexWorkAssembly.PolicyVersions.toSet
  val CrossrefPolicy: String = CrossrefWorkAssembly.PolicyVersion
  val OrcidPolicy: String = OrcidWorksAssembly.PolicyVersion

  /** The Phase 4E candidate pin, which is the `blocking-key-v1` pin: DBLP policies, or
    * `openalex-slice-v1` for SOURCE_NORMALIZE (4C-HE-1). Neither run reads it: since 4H the
    * identifier run uses [[policiesFor]], and since 5A-HE-1 the candidate run takes its OpenAlex
    * pin per blocking label from `CandidateLabel.openAlexPin` (`openalex-slice-v2` under
    * `blocking-key-v2`, BK2 section 10), also through `CandidateUpstreams.acceptedPolicies`.
    */
  def acceptedPolicies(role: UpstreamRole): Set[String] =
    role match {
      case UpstreamRole.DblpExtract     => DblpPolicies
      case UpstreamRole.SourceNormalize => Set(OpenAlexWorkAssembly.CandidatePolicyVersion)
      // The candidate run never binds this role (record 21 R-2; JOBS.md S3).
      case UpstreamRole.OrcidClaims => Set.empty
    }

  /** The candidate run's pin (Phase 4E): DBLP, or OPENALEX for SOURCE_NORMALIZE. Since 4H the
    * identifier run no longer reads it; it uses [[acceptedSources]] and the bound source.
    */
  def expectedSource(role: UpstreamRole): SourceType =
    role match {
      case UpstreamRole.DblpExtract     => SourceType.Dblp
      case UpstreamRole.SourceNormalize => SourceType.OpenAlex
      case UpstreamRole.OrcidClaims     => SourceType.Orcid
    }

  /** The sources an identifier run accepts for a role (4H): DBLP for DBLP_EXTRACT; OPENALEX or
    * CROSSREF for SOURCE_NORMALIZE; and since 4K ORCID for ORCID_CLAIMS only (record 21 R-2), so an
    * ORCID run bound as SOURCE_NORMALIZE is still refused. One run binds one source per role (R5).
    */
  def acceptedSources(role: UpstreamRole): Set[SourceType] =
    role match {
      case UpstreamRole.DblpExtract     => Set(SourceType.Dblp)
      case UpstreamRole.SourceNormalize => Set(SourceType.OpenAlex, SourceType.Crossref)
      case UpstreamRole.OrcidClaims     => Set(SourceType.Orcid)
    }

  /** The upstream policies an identifier run accepts for a (role, source) pair (4H): each source is
    * paired with its own labels, OPENALEX with `openalex-slice-v1` or, since 4C-HE-1,
    * `openalex-slice-v2`, and CROSSREF with `crossref-slice-v1`; DBLP with the DBLP policies. Any
    * other pair, null included, is empty. A run records the one label its driver observed.
    */
  def policiesFor(role: UpstreamRole, source: SourceType): Set[String] =
    (role, source) match {
      case (UpstreamRole.DblpExtract, SourceType.Dblp)         => DblpPolicies
      case (UpstreamRole.SourceNormalize, SourceType.OpenAlex) => OpenAlexPolicies
      case (UpstreamRole.SourceNormalize, SourceType.Crossref) => Set(CrossrefPolicy)
      case (UpstreamRole.OrcidClaims, SourceType.Orcid)        => Set(OrcidPolicy)
      case _                                                   => Set.empty
    }

  private[hadoop] def failed(reason: IntegrityReason, detail: String): IntegrityFailed =
    IntegrityFailed(IntegrityFailure(reason, detail))

  // Validation messages name paths and rules, never the input text.
  private def first(errors: Vector[ValidationError]): String =
    errors.headOption.map(e => e.path + " " + e.message).getOrElse("no detail")

  private def provenanceOf(source: SourceRef, context: UpstreamContext): Provenance =
    Provenance.create(
      IdentifierJobNames.Index,
      Vector(source),
      None,
      context.identifierRunId,
      Some(IdentifierJobNames.PolicyVersion),
      None,
      None,
      None
    ) match {
      case Right(value) => value
      case Left(errors) =>
        throw new IllegalStateException("an observation provenance: " + first(errors))
    }

  private def lineSha256(line: String): (Long, String) = {
    val bytes = line.getBytes(StandardCharsets.UTF_8)
    (bytes.length.toLong, "sha256:" + IdHash.hex(IdHash.sha256(bytes)))
  }

  /** The upstream checks every record passes first, in this order: its source and snapshot, its
    * run, then its policy. The source is the one the run bound for the role (`context.sourceType`,
    * which must be one the role accepts), and the policy must be the label paired with it.
    */
  private[hadoop] def checkOrigin(
      what: String,
      provenance: Provenance,
      context: UpstreamContext
  ): Option[IntegrityFailed] = {
    val expected = context.sourceType
    val source = provenance.sources.headOption
    if (expected == null || !acceptedSources(context.role).contains(expected))
      Some(
        failed(
          IntegrityReason.UpstreamSourceMismatch,
          s"the ${context.role.wire} role does not accept the bound source " +
            String.valueOf(Option(expected).map(_.wire).orNull)
        )
      )
    else if (
      provenance.sources.size != 1 || !source
        .exists(s => s.sourceType == expected && s.snapshot == context.snapshot)
    )
      Some(
        failed(
          IntegrityReason.UpstreamSourceMismatch,
          s"a $what does not come from ${expected.wire} snapshot ${context.snapshot}"
        )
      )
    else if (provenance.runId != context.originRunId)
      Some(
        failed(
          IntegrityReason.UpstreamSourceMismatch,
          s"a $what names run ${provenance.runId.value}, not the gated run " +
            context.originRunId.value
        )
      )
    else if (
      !provenance.policyVersion
        .exists(p => policiesFor(context.role, expected).contains(p) && p == context.policy)
    )
      Some(
        failed(
          IntegrityReason.UnsupportedUpstreamPolicy,
          s"a $what carries policyVersion ${provenance.policyVersion.getOrElse("null")}, not " +
            "the observed " + context.policy
        )
      )
    else None
  }

  /** One J01 `works` line (work-v1, mentions inside), under (DBLP, the run's observed label). */
  def dblpWork(line: String, context: UpstreamContext): ObservationOutcome =
    WorkRecord.read(line) match {
      case Left(errors) =>
        failed(
          IntegrityReason.UpstreamDecodeFailed,
          "a gated J01 works line did not decode as work-v1: " + first(errors)
        )
      case Right(work) =>
        val origin =
          (if (work.source != SourceType.Dblp)
             Some(
               failed(
                 IntegrityReason.UpstreamSourceMismatch,
                 "a J01 work has source " + work.source.wire
               )
             )
           else None)
            .orElse(checkOrigin("J01 work", work.provenance, context))
            .orElse(
              work.authors.iterator
                .map(m => checkOrigin("J01 mention", m.provenance, context))
                .collectFirst { case Some(f) => f }
            )
        origin.getOrElse(observeWork(line, work, context))
    }

  private def observeWork(
      line: String,
      work: WorkRecord,
      context: UpstreamContext
  ): ObservationOutcome = {
    val provenance = provenanceOf(work.provenance.sources.head, context)
    var tally = CounterTally.empty
      .add(IdentifierCounters.Input)
      .add(IdentifierCounters.InputDblpWorks)
      .add(IdentifierCounters.DblpMentionsSeen, work.authors.size.toLong)
    var observations = Vector.empty[ExactIdentifierObservation]
    var failure: Option[IntegrityFailed] = None
    var links = CounterTally.empty
    ExactIdentifierObservation.workFieldPaths(work).foreach { case (namespace, path) =>
      if (failure.isEmpty) {
        val raw = rawAt(work, namespace, path)
        if (ExactIdentifierRules.isEligible(namespace, raw))
          ExactIdentifierObservation.fromWorkField(
            work,
            namespace,
            path,
            context.originRunId,
            provenance
          ) match {
            case Right(o)     => observations = observations :+ o
            case Left(errors) =>
              failure = Some(
                failed(
                  IntegrityReason.SchemaFailure,
                  "a J01 work field was refused by the observation contract: " + first(errors)
                )
              )
          }
        else links = links.add(ineligibleCounter(namespace, raw))
      }
    }
    failure.getOrElse {
      val dois = observations
        .filter(_.namespace == IdentifierNamespace.Doi)
        .map(_.normalizedValue)
        .distinct
      // R3, one way only (08 §2 M1): `doi = Some(d)` implies the keys are exactly {d}, and two or
      // more keys imply `doi = None`.
      val inconsistent = work.doi match {
        case Some(d) => dois != Vector(d)
        case None    => false
      }
      if (inconsistent || (dois.size >= 2 && work.doi.isDefined))
        failed(
          IntegrityReason.DblpDoiInconsistent,
          s"J01 work ${work.workId.value} has doi ${work.doi.fold("null")(_ => "set")} and " +
            s"${dois.size} DOI keys from sourceUrls"
        )
      else if (observations.size > context.maxObservationsPerRecord) {
        val (bytes, sha) = lineSha256(line)
        RejectedObservationRecord(
          IdentifierRejectRecord(
            IdentifierRejectReason.TooManyObservations,
            IdentifierJobNames.Index,
            context.role,
            SourceType.Dblp,
            context.snapshot,
            work.sourceRecordId,
            context.originRunId,
            observations.size.toLong,
            context.maxObservationsPerRecord,
            bytes,
            sha
          ),
          tally
            .add(IdentifierCounters.Rejected)
            .add(IdentifierCounters.RejectTooManyObservations)
        )
      } else {
        val mentionsWithout = work.authors.count(m =>
          !observations.exists(o =>
            o.namespace == IdentifierNamespace.Orcid && o.subjectId == m.mentionId.value
          )
        )
        tally = tally
          .add(IdentifierCounters.Accepted)
          .add(IdentifierCounters.DblpLinksInspected, work.sourceUrls.size.toLong)
          .add(IdentifierCounters.MentionsWithoutIdentifier, mentionsWithout.toLong)
          .merge(links)
        if (!observations.exists(_.namespace == IdentifierNamespace.Doi))
          tally = tally.add(IdentifierCounters.MissingKey)
        observations.foreach(o => tally = tally.add(IdentifierCounters.observations(o.namespace)))
        Observed(observations, tally)
      }
    }
  }

  // The value at a path that ExactIdentifierObservation.workFieldPaths itself produced.
  private def rawAt(work: WorkRecord, namespace: IdentifierNamespace, path: String): String = {
    def index(segment: String): Int =
      segment.substring(segment.indexOf('[') + 1, segment.indexOf(']')).toInt
    if (namespace == IdentifierNamespace.Doi) work.sourceUrls(index(path))
    else {
      val dot = path.indexOf('.')
      work.authors(index(path.substring(0, dot))).sourceAuthorIds(index(path.substring(dot + 1)))
    }
  }

  /** 10 N4: a DOI-shaped link that `normalize` refuses is NOT_NORMALIZED_DOI; any other link with
    * no DOI result is DBLP_LINKS_NOT_DOI. An ORCID that does not normalize is NOT_NORMALIZED_ORCID.
    */
  def ineligibleCounter(namespace: IdentifierNamespace, raw: String): CounterName =
    if (namespace == IdentifierNamespace.Doi)
      TextNormalization.lexicalDoi(raw) match {
        case Right(lexical) if lexical.hasDoiShape => IdentifierCounters.notNormalized(namespace)
        case _                                     => IdentifierCounters.DblpLinksNotDoi
      }
    else IdentifierCounters.notNormalized(namespace)

  /** One J02 `assertions` line (source-identifier-assertion-v1), under the bound source and its
    * paired policy: (OPENALEX, the observed `openalex-slice-v1` or `openalex-slice-v2`) or, since
    * 4H, (CROSSREF, `crossref-slice-v1`). Decoding goes through `create`, so a stored
    * `normalizedValue` that is not the normalizer's result is refused here, as
    * UPSTREAM_DECODE_FAILED (08 §4: no drift outcome).
    */
  def assertion(line: String, context: UpstreamContext): ObservationOutcome =
    SourceIdentifierAssertion.read(line) match {
      case Left(errors) =>
        failed(
          IntegrityReason.UpstreamDecodeFailed,
          "a gated J02 assertions line did not decode as source-identifier-assertion-v1: " +
            first(errors)
        )
      case Right(assertion) =>
        checkOrigin("J02 assertion", assertion.provenance, context).getOrElse {
          val tally = CounterTally.empty
            .add(IdentifierCounters.Input)
            .add(IdentifierCounters.Accepted)
            .add(IdentifierCounters.InputSourceAssertions)
          val namespace = assertion.namespace
          if (assertion.normalizedValue.isEmpty)
            Observed(Vector.empty, tally.add(IdentifierCounters.notNormalized(namespace)))
          else if (!ExactIdentifierRules.isIndexable(namespace))
            Observed(Vector.empty, tally.add(IdentifierCounters.notIndexed(namespace)))
          else
            ExactIdentifierObservation.fromAssertion(
              assertion,
              context.originRunId,
              provenanceOf(assertion.provenance.sources.head, context)
            ) match {
              case Right(o) =>
                Observed(Vector(o), tally.add(IdentifierCounters.observations(namespace)))
              case Left(errors) =>
                failed(
                  IntegrityReason.SchemaFailure,
                  "a J02 assertion was refused by the observation contract: " + first(errors)
                )
            }
        }
    }
}

/** Phase 4K: J03's rule for one J02 ORCID claim (policy `orcid-doi-listing-join-v1` §4). */
object OrcidClaimObservations {

  private def failed(reason: IntegrityReason, detail: String): IntegrityFailed =
    IdentifierObservations.failed(reason, detail)

  private def first(errors: Vector[scholarchain.domain.ValidationError]): String =
    errors.headOption.map(e => e.path + " " + e.message).getOrElse("no detail")

  /** One J02 `claims` line (`orcid-work-claim-v1`) under (ORCID, `orcid-works-slice-v1`). Decoding
    * re-applies every contract rule (E-1, E-3). The origin checks are the shared ones plus the
    * producer (E-2). An undecodable or foreign claim FAILS the run; it is never an exclusion. A
    * claim is indexed only when its status is ONE and its `joinableDoi` is defined (E-4, E-5), and
    * that DOI must be a normalized key (E-6). Every other claim is counted by its status (§4.2). No
    * `orcid` observation is ever made (§4.3). Messages name rules only, never the holder or the
    * DOI.
    */
  def claim(line: String, context: UpstreamContext): ObservationOutcome =
    OrcidWorkClaim.read(line) match {
      case Left(errors) =>
        failed(
          IntegrityReason.UpstreamDecodeFailed,
          "a gated J02 claims line did not decode as orcid-work-claim-v1: " + first(errors)
        )
      case Right(c) =>
        IdentifierObservations
          .checkOrigin("J02 claim", c.provenance, context)
          .orElse(
            if (c.provenance.producer != SourceJobNames.Normalize)
              Some(
                failed(
                  IntegrityReason.UpstreamSourceMismatch,
                  "a J02 claim was not produced by " + SourceJobNames.Normalize
                )
              )
            else None
          )
          .getOrElse(observeClaim(line, c, context))
    }

  private def observeClaim(
      line: String,
      c: OrcidWorkClaim,
      context: UpstreamContext
  ): ObservationOutcome = {
    var tally = CounterTally.empty
      .add(IdentifierCounters.Input)
      .add(IdentifierCounters.Accepted)
      .add(IdentifierCounters.InputOrcidClaims)
    if (c.nonSelfDoiCount >= 1) tally = tally.add(IdentifierCounters.OrcidClaimsWithNonSelfDoi)
    c.doiStatus match {
      case OrcidDoiStatus.NoDoi =>
        tally = tally.add(IdentifierCounters.OrcidClaimsDoiNone)
        if (c.nonSelfDoiCount >= 1) tally = tally.add(IdentifierCounters.OrcidClaimsDoiNoneNonSelf)
        ClaimOutcome(None, tally)
      case OrcidDoiStatus.Malformed =>
        ClaimOutcome(None, tally.add(IdentifierCounters.OrcidClaimsDoiMalformed))
      case OrcidDoiStatus.Conflict =>
        ClaimOutcome(None, tally.add(IdentifierCounters.OrcidClaimsDoiConflict))
      case _ =>
        c.joinableDoi match {
          case None => ClaimOutcome(None, tally.add(IdentifierCounters.OrcidClaimsRedactedDoi))
          case Some(doi)
              if ExactIdentifierRules.keyProblem(IdentifierNamespace.Doi, doi).isDefined =>
            failed(IntegrityReason.SchemaFailure, "a J02 claim's DOI is not a normalized key")
          case Some(doi) =>
            OrcidDoiIndexRecord.provenanceFor(c, context.identifierRunId) match {
              case Left(problem) =>
                failed(IntegrityReason.SchemaFailure, "an index provenance: " + problem)
              case Right(provenance) =>
                val record =
                  OrcidDoiIndexRecord(doi, c, OrcidListingKeys.lineSha256(line), provenance)
                val mapKey = IdentifierKeys.key(
                  IdentifierKeys.Listing,
                  Vector(
                    IdentifierNamespace.Doi.wire,
                    doi,
                    c.orcid,
                    OrcidListingKeys.ordinal(c.putCodeOrdinal)
                  )
                )
                ClaimOutcome(
                  Some(mapKey -> OrcidDoiIndexRecord.write(record)),
                  tally.add(IdentifierCounters.OrcidClaimsIndexed)
                )
            }
        }
    }
  }
}

/** The Hadoop map keys of J03 and J04 (08 §3 L4). Fields are separated by U+0000, which no token
  * contains and which is the smallest byte, so a key parses unambiguously and sorts as the tuple of
  * its fields under UnsignedUtf8. A key is a family letter, then its scope fields, then the fields
  * that order the scope's records. Every key of one scope shares the scope prefix, so it reaches
  * one reducer, contiguously.
  *
  * | family | scope                                              | then                 |
  * |:-------|:---------------------------------------------------|:---------------------|
  * | `O`    | namespace, value                                   | observationId (J03)  |
  * | `C`    | observationId                                      | (J03 collisions)     |
  * | `R`    | line SHA-256                                       | (J03 rejects)        |
  * | `G`    | namespace, value                                   | pass, ordering (J04) |
  * | `K`    | namespace, value, sourceType, snapshot             | pass, ordering (J04) |
  * | `M`    | namespace, value, sourceType, snapshot, recordId   | pass, ordering (J04) |
  * | `S`    | namespace, sourceType, snapshot, recordId, subject | pass, ordering (J04) |
  * | `L`    | `doi`, value                                       | see below (4K)       |
  *
  * Phase 4K: `L` carries ORCID listings. In J03 a key is `L, doi, value, holder, ordinal`, with the
  * `orcid-doi-index-v1` line. In J04, only with an ORCID_CLAIMS upstream, pass `A` orders a key's
  * observations by `0, sourceType, subjectId, observationId` and its listings by `1, holder,
  * ordinal`, with empty values; pass `B` carries observation lines under `0, observationId` and
  * index lines under `1, holder, ordinal`.
  *
  * In J04 each observation is emitted twice per family: pass `A`, ordered by the entity the scope
  * counts (so the count streams in constant memory), with an empty value; then pass `B`, ordered by
  * observationId, with the observation line (so the member digest streams in order). `A` sorts
  * before `B`, so a scope's counts are complete before its observations arrive.
  */
object IdentifierKeys {
  val Separator: Char = '\u0000'

  val Observation = 'O'
  val Collision = 'C'
  val Reject = 'R'
  val Group = 'G'
  val Records = 'K'
  val RecordSubjects = 'M'
  val SubjectValues = 'S'
  val Listing = 'L'

  val CountPass = "A"
  val MemberPass = "B"

  /** The number of scope fields of each family. */
  def scopeFields(family: Char): Int =
    family match {
      case Observation    => 2
      case Collision      => 1
      case Reject         => 1
      case Group          => 2
      case Records        => 4
      case RecordSubjects => 5
      case SubjectValues  => 5
      case Listing        => 2
      case other          => throw new IllegalStateException("an identifier key family " + other)
    }

  def key(family: Char, fields: Vector[String]): String = {
    fields.foreach { f =>
      if (f == null || f.indexOf(Separator) >= 0)
        throw new IllegalStateException("an identifier key field is null or holds U+0000")
    }
    val sb = new java.lang.StringBuilder
    sb.append(family)
    fields.foreach(f => sb.append(Separator).append(f))
    sb.toString
  }

  def fields(key: String): Vector[String] = key.split(Separator).toVector.drop(1)

  def family(key: String): Char = key.charAt(0)

  /** The scope prefix of a key: its family letter and scope fields. */
  def scope(key: String): String = {
    val n = scopeFields(family(key))
    var seen = 0
    var i = 1
    var end = key.length
    while (i < key.length && end == key.length) {
      if (key.charAt(i) == Separator) {
        if (seen == n) end = i
        seen += 1
      }
      i += 1
    }
    key.substring(0, end)
  }

  /** The byte length of a UTF-8 key's scope prefix, found without decoding. */
  def scopeLength(bytes: Array[Byte], length: Int): Int = {
    val n = scopeFields(bytes(0).toChar)
    var seen = 0
    var i = 1
    var end = length
    while (i < length && end == length) {
      if (bytes(i) == 0) {
        if (seen == n) end = i
        seen += 1
      }
      i += 1
    }
    end
  }
}

/** Partitions J03 and J04 keys on their scope prefix (the first 8 bytes of its SHA-256, unsigned,
  * modulo the reducer count), so every key of one scope reaches one reducer. The file content
  * depends on the reducer count and nothing else.
  */
class IdentifierScopePartitioner extends StableKeyPartitioner {
  override protected def partitionLength(key: org.apache.hadoop.io.Text): Int =
    IdentifierKeys.scopeLength(key.getBytes, key.getLength)
}
