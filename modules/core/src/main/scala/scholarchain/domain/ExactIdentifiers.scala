package scholarchain.domain

import java.security.MessageDigest

import upickle.default.ReadWriter

// Phase 4D contract C5: exact-identifier observations, groups and conflicts (J03 and J04).
//
// These records are ADDITIVE. They change no existing record, codec or enum, and they are not part
// of DomainContracts (the 20 required records) or SourceAssertionContracts. Their own registry is
// ExactIdentifierContracts.
//
// IDENTIFIER AGREEMENT ONLY. An observation says that one source record carried one normalized
// identifier at one path. A group says that two or more distinct subjects carried the same
// normalized identifier. A conflict states a structural inconsistency among observations. None of
// them is an identity, a match, a match candidate or a match decision, none of them names a person,
// and nothing here chooses among values. An ORCID or OpenAlex author group stays provider-asserted:
// a checksum or a shape is lexical only.
//
// Design: docs/agent-runs/phase-04/phase-4d/03, amended by 08 §1, 10 (N1, N2, N5, N8) and the LOW
// items C1 to C3 of 11. The three conflict kinds are PROPOSALS for the human to confirm.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Sealed
// abstract classes and case objects, no Scala 3 `enum`, no `Option.when`, `distinctBy`,
// `toIntOption` or CollectionConverters. Tables are pattern-match methods, so object
// initialization order cannot matter in either variant.

/** Which record an observation was read from. Adding a member needs a new schema version of
  * exact-identifier-observation.
  */
sealed abstract class ExactObservationOrigin(val wire: String) extends WireEnum

object ExactObservationOrigin
    extends WireEnumCompanion[ExactObservationOrigin]("ExactObservationOrigin") {

  /** A `source-identifier-assertion-v1` record, at its own provider `sourcePath`. */
  case object SourceAssertion extends ExactObservationOrigin("SOURCE_ASSERTION")

  /** A `work-v1` record, at a path relative to the work record root. */
  case object WorkField extends ExactObservationOrigin("WORK_FIELD")

  val values: Vector[ExactObservationOrigin] = Vector(SourceAssertion, WorkField)

  implicit val rw: ReadWriter[ExactObservationOrigin] = readWriter

  /** The schema version of the origin record that each member reads. */
  def originSchemaVersion(origin: ExactObservationOrigin): String =
    origin match {
      case SourceAssertion => SourceIdentifierAssertion.schemaVersion
      case WorkField       => WorkRecord.schemaVersion
    }
}

/** The kind of a structural inconsistency among exact-identifier observations. Every kind is a
  * PROPOSAL (Phase 4D design 08 §1): the assignment asks for "exact conflicts" and conflict
  * counters but defines no kinds. No kind is evidence of duplicate records, of an identity or of a
  * match. Adding a member needs a new schema version of exact-identifier-conflict.
  */
sealed abstract class ExactConflictKind(val wire: String) extends WireEnum

object ExactConflictKind extends WireEnumCompanion[ExactConflictKind]("ExactConflictKind") {

  /** PROPOSAL. One subject carries two or more distinct normalized values of one namespace. */
  case object MultipleValuesOnSubject extends ExactConflictKind("MULTIPLE_VALUES_ON_SUBJECT")

  /** PROPOSAL. One work-namespace key appears on two or more records of one source snapshot. */
  case object KeyOnMultipleRecordsOfOneSnapshot
      extends ExactConflictKind("KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT")

  /** PROPOSAL. One record carries one mention-namespace key on two or more subjects. */
  case object KeyOnMultipleSubjectsOfOneRecord
      extends ExactConflictKind("KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD")

  val values: Vector[ExactConflictKind] =
    Vector(
      MultipleValuesOnSubject,
      KeyOnMultipleRecordsOfOneSnapshot,
      KeyOnMultipleSubjectsOfOneRecord
    )

  implicit val rw: ReadWriter[ExactConflictKind] = readWriter

  /** The closed applicability table: whether a conflict of `kind` exists for `namespace`. */
  def applies(kind: ExactConflictKind, namespace: IdentifierNamespace): Boolean =
    if (kind == null || namespace == null) false
    else
      kind match {
        case MultipleValuesOnSubject           => ExactIdentifierRules.isIndexable(namespace)
        case KeyOnMultipleRecordsOfOneSnapshot =>
          namespace == IdentifierNamespace.Doi || namespace == IdentifierNamespace.OpenAlexWork
        case KeyOnMultipleSubjectsOfOneRecord =>
          namespace == IdentifierNamespace.Orcid || namespace == IdentifierNamespace.OpenAlexAuthor
      }
}

/** The rules shared by the three C5 records. */
object ExactIdentifierRules {

  /** The namespaces indexed in this slice. `mag`, `pmid`, `pmcid`, `ror` and `openalex-ids-other`
    * never normalize. `openalex-institution` and `openalex-topic` are excluded (a PROPOSAL): their
    * subject ID is built from the value, so two distinct subjects can never agree on a key.
    */
  val indexable: Vector[IdentifierNamespace] = Vector(
    IdentifierNamespace.Doi,
    IdentifierNamespace.OpenAlexWork,
    IdentifierNamespace.Orcid,
    IdentifierNamespace.OpenAlexAuthor
  )

  def isIndexable(namespace: IdentifierNamespace): Boolean =
    namespace match {
      case IdentifierNamespace.Doi | IdentifierNamespace.OpenAlexWork | IdentifierNamespace.Orcid |
          IdentifierNamespace.OpenAlexAuthor =>
        true
      case _ => false
    }

  /** True when `raw` in `namespace` can be observed: the namespace is indexable and
    * `SourceIdentifierNormalization.normalize` gives a value. Everything else is excluded and
    * counted by the producer, never represented as an observation.
    */
  def isEligible(namespace: IdentifierNamespace, raw: String): Boolean =
    namespace != null && isIndexable(namespace) &&
      SourceIdentifierNormalization.normalize(namespace, raw).isDefined

  /** Ruling K1 (Phase 4D `16`): a key that a group or conflict carries must be a fixed point of the
    * normalizer, `SourceIdentifierNormalization.normalize(namespace, value) == Some(value)`. Only
    * then could an observation have produced it. A normalized DOI, a bare checksum-valid ORCID iD,
    * a bare `A<digits>` and a bare `W<digits>` are fixed points; an upper-case or NFD DOI, a URL
    * form and a fixture-prefixed ID are not. None when `value` is such a key, otherwise the reason.
    * A null namespace or value is left to the null checks of the caller.
    */
  def keyProblem(namespace: IdentifierNamespace, value: String): Option[String] =
    if (namespace == null || value == null || !isIndexable(namespace)) None
    else if (SourceIdentifierNormalization.normalize(namespace, value).contains(value)) None
    else
      Some(
        "must be a normalized " + namespace.wire + " key: a fixed point of " +
          SourceIdentifierNormalization.Version
      )

  /** Adds the [[keyProblem]] of `value`, if any, at `path`. */
  def checkKey(e: Errors, path: String, namespace: IdentifierNamespace, value: String): Unit =
    keyProblem(namespace, value).foreach(m => e.add(path, m))

  private def segmentShape(segment: String): (String, Int) = {
    val bracket = segment.indexOf('[')
    val key = if (bracket < 0) segment else segment.substring(0, bracket)
    (key, segment.count(_ == '['))
  }

  /** None when `path`, relative to a work-v1 record, is a WORK_FIELD path for `namespace`:
    * `sourceUrls[j]` for `doi`, and `authors[i].sourceAuthorIds[k]` for `orcid`. No other namespace
    * is read from a work field.
    */
  def workFieldPathProblem(namespace: IdentifierNamespace, path: String): Option[String] =
    SourcePath.problem(path) match {
      case Some(m) => Some(m)
      case None    =>
        // SourcePath grammar holds, so '.' separates segments and every '[' opens one index.
        val shape = path.split('.').toVector.map(segmentShape)
        namespace match {
          case IdentifierNamespace.Doi =>
            if (shape == Vector(("sourceUrls", 1))) None
            else Some("a WORK_FIELD doi path must be sourceUrls[<index>]")
          case IdentifierNamespace.Orcid =>
            if (shape == Vector(("authors", 1), ("sourceAuthorIds", 1))) None
            else Some("a WORK_FIELD orcid path must be authors[<index>].sourceAuthorIds[<index>]")
          case _ => Some("a WORK_FIELD observation carries only doi or orcid")
        }
    }

  /** The two array indexes of a valid `authors[i].sourceAuthorIds[k]` path. */
  private[domain] def authorIndexes(path: String): Option[(Int, Int)] =
    if (workFieldPathProblem(IdentifierNamespace.Orcid, path).isDefined) None
    else {
      val dot = path.indexOf('.')
      val i = SourcePath.lastIndex(path.substring(0, dot))
      val k = SourcePath.lastIndex(path)
      for { a <- i; b <- k } yield (a, b)
    }

  /** The provenance version rule of every C5 record: `policyVersion` is required, and no model or
    * prompt is involved.
    */
  def versionRules(e: Errors, provenance: Provenance): Unit =
    if (provenance != null) {
      e.when(
        provenance.policyVersion == null || provenance.policyVersion.isEmpty,
        "provenance.policyVersion",
        "is required: the exact-identifier policy that wrote this record"
      )
      e.when(
        provenance.modelVersion != null && provenance.modelVersion.isDefined,
        "provenance.modelVersion",
        "must be null: no model takes part in an exact-identifier record"
      )
      e.when(
        provenance.promptVersion != null && provenance.promptVersion.isDefined,
        "provenance.promptVersion",
        "must be null: no prompt takes part in an exact-identifier record"
      )
    }

  /** Adds an error unless `sourceType` is a dataset source with a work namespace. */
  def datasetSource(e: Errors, path: String, sourceType: SourceType): Unit =
    if (sourceType == null) e.add(path, "must not be null")
    else
      e.when(
        sourceType.namespace.isEmpty,
        path,
        "must be a dataset source with a work namespace, not " + sourceType.wire
      )

  /** (sourceType wire, snapshot, recordId), compared field by field under UnsignedUtf8. */
  def compareSources(a: SourceRef, b: SourceRef): Int = {
    val t = UnsignedUtf8.compare(a.sourceType.wire, b.sourceType.wire)
    if (t != 0) t
    else {
      val s = UnsignedUtf8.compare(a.snapshot, b.snapshot)
      if (s != 0) s else UnsignedUtf8.compare(a.recordId, b.recordId)
    }
  }

  /** The distinct source references, sorted by [[compareSources]]. */
  def sortedSources(sources: Vector[SourceRef]): Vector[SourceRef] =
    sources.distinct.sorted(Ordering.fromLessThan[SourceRef]((a, b) => compareSources(a, b) < 0))

  /** The distinct strings, sorted under UnsignedUtf8. */
  def sortedDistinct(values: Vector[String]): Vector[String] = UnsignedUtf8.sorted(values.distinct)

  private[domain] def idsAscending(ids: Vector[StableIdValue]): Boolean =
    UnsignedUtf8.isStrictlyAscending(ids.map(_.value))

  /** Sorts observations by ID and drops byte-identical repeats. A Left for a null or for one ID
    * carried by two different observations (an observation ID collision).
    */
  private[domain] def distinctObservations(
      observations: Vector[ExactIdentifierObservation]
  ): Either[Vector[ValidationError], Vector[ExactIdentifierObservation]] =
    if (observations == null || observations.exists(_ == null))
      Left(Vector(ValidationError("observations", "must not be null or contain null")))
    else {
      val sorted = observations.sortBy(_.observationId.value)(UnsignedUtf8.ordering)
      val out = Vector.newBuilder[ExactIdentifierObservation]
      var previous: ExactIdentifierObservation = null
      var collision = false
      sorted.foreach { o =>
        if (previous == null || previous.observationId != o.observationId) out += o
        else if (previous != o) collision = true
        previous = o
      }
      if (collision)
        Left(
          Vector(
            ValidationError(
              "observations",
              "one observation ID is carried by two different records"
            )
          )
        )
      else Right(out.result())
    }

  private[domain] def singleSourceOf(o: ExactIdentifierObservation): SourceRef =
    o.provenance.sources.head

  private[domain] def exactProvenance(
      producer: String,
      sources: Vector[SourceRef],
      pointer: Option[String],
      runId: RunId,
      policyVersion: String
  ): Either[Vector[ValidationError], Provenance] =
    Provenance.create(producer, sources, pointer, runId, Some(policyVersion), None, None, None)
}

/** The SHA-256 digest of a sorted, distinct set of observation IDs, written `sha256:<64 hex>`. The
  * preimage is `IdHash.preimage(tag, "v1", ids)`, with the tag
  * `scholarchain.exact-identifier-group-members` for a group and
  * `scholarchain.exact-identifier-conflict-members` for a conflict. The [[Builder]] computes the
  * same value incrementally, in bounded memory, and refuses input out of order.
  */
object ExactMemberDigest {

  val GroupTag: String = "scholarchain.exact-identifier-group-members"
  val ConflictTag: String = "scholarchain.exact-identifier-conflict-members"

  private val SchemeVersion = "v1"

  /** Builds the digest one observation ID at a time. IDs must arrive in strictly ascending
    * UnsignedUtf8 order, which also makes them distinct. `result` ends the digest: a later `add` is
    * refused, and `result` keeps returning the same value.
    */
  final class Builder private[ExactMemberDigest] (tag: String) {
    private val digest = MessageDigest.getInstance("SHA-256")
    digest.update(IdHash.field(tag))
    digest.update(IdHash.field(SchemeVersion))
    private var last: String = null
    private var n: Long = 0L
    private var finished: String = null

    /** Adds one ID and returns the count so far, or a Left with the reason it was refused. */
    def add(id: ExactObservationId): Either[Vector[ValidationError], Long] =
      if (id == null) Left(Vector(ValidationError("$", "an observation ID must not be null")))
      else if (finished != null)
        Left(Vector(ValidationError("$", "the digest is already finished")))
      else if (last != null && UnsignedUtf8.compare(last, id.value) >= 0)
        Left(
          Vector(
            ValidationError(
              "$",
              "observation IDs must be added in strictly ascending UnsignedUtf8 order"
            )
          )
        )
      else {
        digest.update(IdHash.field(id.value))
        last = id.value
        n += 1
        Right(n)
      }

    def count: Long = n

    def result: String = {
      if (finished == null) finished = "sha256:" + IdHash.hex(digest.digest())
      finished
    }
  }

  def groupBuilder(): Builder = new Builder(GroupTag)

  def conflictBuilder(): Builder = new Builder(ConflictTag)

  private def of(
      builder: Builder,
      ids: Vector[ExactObservationId]
  ): Either[Vector[ValidationError], String] =
    if (ids == null || ids.exists(_ == null))
      Left(Vector(ValidationError("$", "observation IDs must not be null")))
    else {
      UnsignedUtf8.sorted(ids.map(_.value).distinct).foreach { v =>
        // Each value came from a parsed ExactObservationId, and the sorted list is strictly
        // ascending, so `add` cannot refuse it.
        ExactObservationId.parse(v).foreach(id => builder.add(id))
      }
      Right(builder.result)
    }

  /** The group digest of `ids`, which are sorted and made distinct first. */
  def group(ids: Vector[ExactObservationId]): Either[Vector[ValidationError], String] =
    of(groupBuilder(), ids)

  /** The conflict digest of `ids`, which are sorted and made distinct first. */
  def conflict(ids: Vector[ExactObservationId]): Either[Vector[ValidationError], String] =
    of(conflictBuilder(), ids)
}

/** One normalized identifier that one source record carried at one path, about one subject.
  *
  *   - `observationId` must equal `StableIds.exactIdentifierObservationId(source, originKind,
  *     sourcePath, namespace)`, where `source` is the single SourceRef of `provenance`.
  *   - `namespace` is indexable (ExactIdentifierRules), and `subjectKind` is its primary subject.
  *   - `normalizedValue` must equal `SourceIdentifierNormalization.normalize(namespace, rawValue)`,
  *     and it must exist: a value that does not normalize is never observed.
  *   - `originKind` SOURCE_ASSERTION: `sourceAssertionId` is the assertion's ID, recomputed here
  *     from the source, `sourcePath` and `namespace`. WORK_FIELD: `sourceAssertionId` is null, and
  *     `sourcePath` is `sourceUrls[j]` (doi) or `authors[i].sourceAuthorIds[k]` (orcid), relative
  *     to the work-v1 record.
  *   - `originRunId` and `originPolicyVersion` are the run and the `provenance.policyVersion` of
  *     the origin record.
  *   - `provenance` holds exactly the origin record's SourceRef, no pointer, a `policyVersion` and
  *     no model or prompt version.
  *
  * Identifier agreement only: never an identity or a match.
  */
sealed abstract case class ExactIdentifierObservation(
    observationId: ExactObservationId,
    namespace: IdentifierNamespace,
    normalizedValue: String,
    subjectKind: SourceSubjectKind,
    subjectId: String,
    originKind: ExactObservationOrigin,
    sourceAssertionId: Option[SourceAssertionId],
    sourcePath: String,
    rawValue: String,
    originRunId: RunId,
    originPolicyVersion: String,
    provenance: Provenance
) {
  def schemaVersion: String = ExactIdentifierObservation.schemaVersion

  /** The single source record this observation was read from. */
  def source: SourceRef = provenance.sources.head
}

object ExactIdentifierObservation extends WireCodec[ExactIdentifierObservation] {
  val typeName = "ExactIdentifierObservation"
  val schemaVersion = "exact-identifier-observation-v1"

  def create(
      observationId: ExactObservationId,
      namespace: IdentifierNamespace,
      normalizedValue: String,
      subjectKind: SourceSubjectKind,
      subjectId: String,
      originKind: ExactObservationOrigin,
      sourceAssertionId: Option[SourceAssertionId],
      sourcePath: String,
      rawValue: String,
      originRunId: RunId,
      originPolicyVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], ExactIdentifierObservation] =
    Validated.build[ExactIdentifierObservation](
      new ExactIdentifierObservation(
        observationId,
        namespace,
        normalizedValue,
        subjectKind,
        subjectId,
        originKind,
        sourceAssertionId,
        sourcePath,
        rawValue,
        originRunId,
        originPolicyVersion,
        provenance
      ) {}
    )(validate)

  private def ineligible: Vector[ValidationError] =
    Vector(
      ValidationError(
        "normalizedValue",
        "the value is not eligible: its namespace is not indexed or it does not normalize"
      )
    )

  private def derive(
      origin: ExactObservationOrigin,
      namespace: IdentifierNamespace,
      subjectId: String,
      sourceAssertionId: Option[SourceAssertionId],
      sourcePath: String,
      rawValue: String,
      originRunId: RunId,
      originPolicyVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], ExactIdentifierObservation] =
    SourceIdentifierNormalization.normalize(namespace, rawValue) match {
      case Some(normalized) if ExactIdentifierRules.isIndexable(namespace) =>
        SourceAssertionRules
          .singleSource(provenance)
          .flatMap(src =>
            StableIds.exactIdentifierObservationId(src, origin, sourcePath, namespace)
          )
          .flatMap { id =>
            create(
              id,
              namespace,
              normalized,
              IdentifierNamespace.primarySubject(namespace),
              subjectId,
              origin,
              sourceAssertionId,
              sourcePath,
              rawValue,
              originRunId,
              originPolicyVersion,
              provenance
            )
          }
      case _ => Left(ineligible)
    }

  private def sameSource(
      provenance: Provenance,
      origin: Provenance
  ): Either[Vector[ValidationError], Unit] =
    SourceAssertionRules.singleSource(provenance).flatMap { mine =>
      SourceAssertionRules.singleSource(origin) match {
        case Right(theirs) if theirs == mine => Right(())
        case _                               =>
          Left(
            Vector(
              ValidationError(
                "provenance.sources",
                "must hold exactly the origin record's single source reference"
              )
            )
          )
      }
    }

  private def originPolicy(origin: Provenance): Either[Vector[ValidationError], String] =
    if (origin == null || origin.policyVersion == null || origin.policyVersion.isEmpty)
      Left(Vector(ValidationError("originPolicyVersion", "the origin record has no policyVersion")))
    else Right(origin.policyVersion.get)

  /** The observation of one source identifier assertion, which must be eligible. The subject, path
    * and raw value are the assertion's own, and `originPolicyVersion` is its
    * `provenance.policyVersion`. `provenance` must hold the assertion's source reference.
    */
  def fromAssertion(
      assertion: SourceIdentifierAssertion,
      originRunId: RunId,
      provenance: Provenance
  ): Either[Vector[ValidationError], ExactIdentifierObservation] =
    if (assertion == null) Left(Vector(ValidationError("assertion", "must not be null")))
    else
      for {
        _ <- sameSource(provenance, assertion.provenance)
        policy <- originPolicy(assertion.provenance)
        observation <- derive(
          ExactObservationOrigin.SourceAssertion,
          assertion.namespace,
          assertion.subjectId,
          Some(assertion.assertionId),
          assertion.sourcePath,
          assertion.rawValue,
          originRunId,
          policy,
          provenance
        )
      } yield observation

  /** The WORK_FIELD paths of a work-v1 record that may carry an observation, in record order:
    * `sourceUrls[j]` as `doi`, then `authors[i].sourceAuthorIds[k]` as `orcid`. Whether a source's
    * `sourceAuthorIds` hold ORCID iDs is the producer's policy (for DBLP, `dblp-slice-v1` or
    * `dblp-slice-v2`), not a rule of work-v1.
    */
  def workFieldPaths(work: WorkRecord): Vector[(IdentifierNamespace, String)] = {
    val urls = work.sourceUrls.indices.toVector.map(j =>
      (IdentifierNamespace.Doi: IdentifierNamespace, "sourceUrls[" + j + "]")
    )
    val authorIds = work.authors.zipWithIndex.flatMap { case (a, i) =>
      a.sourceAuthorIds.indices.toVector.map(k =>
        (
          IdentifierNamespace.Orcid: IdentifierNamespace,
          "authors[" + i + "].sourceAuthorIds[" + k + "]"
        )
      )
    }
    urls ++ authorIds
  }

  /** The observation of the value at a WORK_FIELD `sourcePath` of `work`, which must be eligible.
    * The raw value and the subject are read from the record: the work itself for `sourceUrls[j]`,
    * and the mention `authors[i]` for `authors[i].sourceAuthorIds[k]`. `originPolicyVersion` is the
    * work's `provenance.policyVersion`, and `provenance` must hold the work's source reference.
    */
  def fromWorkField(
      work: WorkRecord,
      namespace: IdentifierNamespace,
      sourcePath: String,
      originRunId: RunId,
      provenance: Provenance
  ): Either[Vector[ValidationError], ExactIdentifierObservation] =
    if (work == null) Left(Vector(ValidationError("work", "must not be null")))
    else
      ExactIdentifierRules.workFieldPathProblem(namespace, sourcePath) match {
        case Some(m) => Left(Vector(ValidationError("sourcePath", m)))
        case None    =>
          val located: Option[(String, String)] =
            if (namespace == IdentifierNamespace.Doi) {
              SourcePath
                .lastIndex(sourcePath)
                .filter(j => j < work.sourceUrls.size)
                .map(j => (work.workId.value, work.sourceUrls(j)))
            } else
              ExactIdentifierRules.authorIndexes(sourcePath).flatMap { case (i, k) =>
                if (i < work.authors.size && k < work.authors(i).sourceAuthorIds.size)
                  Some((work.authors(i).mentionId.value, work.authors(i).sourceAuthorIds(k)))
                else None
              }
          located match {
            case None =>
              Left(Vector(ValidationError("sourcePath", "names no value of the work record")))
            case Some((subject, raw)) =>
              for {
                _ <- sameSource(provenance, work.provenance)
                policy <- originPolicy(work.provenance)
                observation <- derive(
                  ExactObservationOrigin.WorkField,
                  namespace,
                  subject,
                  None,
                  sourcePath,
                  raw,
                  originRunId,
                  policy,
                  provenance
                )
              } yield observation
          }
      }

  def validate(v: ExactIdentifierObservation): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.observationId == null, "observationId", "must not be null")
    if (v.namespace == null) e.add("namespace", "must not be null")
    else
      e.when(
        !ExactIdentifierRules.isIndexable(v.namespace),
        "namespace",
        v.namespace.wire + " is not an indexed exact-identifier namespace"
      )
    e.token("normalizedValue", v.normalizedValue)
    if (v.subjectKind == null) e.add("subjectKind", "must not be null")
    else if (v.namespace != null)
      e.when(
        IdentifierNamespace.primarySubject(v.namespace) != v.subjectKind,
        "subjectKind",
        "must be " + IdentifierNamespace.primarySubject(v.namespace).wire + " for " +
          v.namespace.wire
      )
    e.when(v.originKind == null, "originKind", "must not be null")
    e.when(v.sourceAssertionId == null, "sourceAssertionId", "must not be null")
    SourcePath.problem(v.sourcePath).foreach(m => e.add("sourcePath", m))
    SourceAssertionRules.rawValueProblem(v.rawValue).foreach(m => e.add("rawValue", m))
    e.when(v.originRunId == null, "originRunId", "must not be null")
    e.versionLabel("originPolicyVersion", v.originPolicyVersion)
    e.when(v.provenance == null, "provenance", "is required")
    val source = SourceAssertionRules.singleSource(e, v.provenance)
    ExactIdentifierRules.versionRules(e, v.provenance)
    SourceAssertionRules
      .subjectProblem(v.subjectKind, v.subjectId, source)
      .foreach(m => e.add("subjectId", m))
    if (v.originKind != null && v.sourceAssertionId != null)
      v.originKind match {
        case ExactObservationOrigin.SourceAssertion =>
          e.when(
            v.sourceAssertionId.isEmpty,
            "sourceAssertionId",
            "is required for a SOURCE_ASSERTION observation"
          )
        case ExactObservationOrigin.WorkField =>
          e.when(
            v.sourceAssertionId.isDefined,
            "sourceAssertionId",
            "must be null for a WORK_FIELD observation"
          )
          if (v.namespace != null && SourcePath.isValid(v.sourcePath))
            ExactIdentifierRules
              .workFieldPathProblem(v.namespace, v.sourcePath)
              .foreach(m => e.add("sourcePath", m))
      }
    if (e.result.isEmpty) {
      val expected = SourceIdentifierNormalization.normalize(v.namespace, v.rawValue)
      e.when(
        !expected.contains(v.normalizedValue),
        "normalizedValue",
        "must equal the " + SourceIdentifierNormalization.Version + " result of rawValue" +
          (if (expected.isEmpty) ", and rawValue does not normalize" else "")
      )
      source.foreach { src =>
        v.sourceAssertionId.foreach { stated =>
          StableIds.sourceIdentifierAssertionId(src, v.sourcePath, v.namespace) match {
            case Right(id) =>
              e.when(
                id != stated,
                "sourceAssertionId",
                "does not match sia1:H(sourceType, snapshot, recordId, sourcePath, namespace); expected " +
                  id.value
              )
            case Left(errors) => e.addAll("sourceAssertionId", errors)
          }
        }
        StableIds.exactIdentifierObservationId(src, v.originKind, v.sourcePath, v.namespace) match {
          case Right(id) =>
            e.when(
              id != v.observationId,
              "observationId",
              "does not match eio1:H(sourceType, snapshot, recordId, originKind, sourcePath, namespace); expected " +
                id.value
            )
          case Left(errors) => e.addAll("observationId", errors)
        }
      }
    }
    e.result
  }

  protected def encodeFields(v: ExactIdentifierObservation): Vector[(String, WireValue)] =
    Vector(
      "observationId" -> Enc.str(v.observationId.value),
      "namespace" -> Enc.str(v.namespace.wire),
      "normalizedValue" -> Enc.str(v.normalizedValue),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "subjectId" -> Enc.str(v.subjectId),
      "originKind" -> Enc.str(v.originKind.wire),
      "sourceAssertionId" -> Enc.optional(v.sourceAssertionId)(x => Enc.str(x.value)),
      "sourcePath" -> Enc.str(v.sourcePath),
      "rawValue" -> Enc.str(v.rawValue),
      "originRunId" -> Enc.str(v.originRunId.value),
      "originPolicyVersion" -> Enc.str(v.originPolicyVersion),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): ExactIdentifierObservation = {
    val observationId = r.id("observationId", ExactObservationId)
    val namespace = r.enumValue("namespace", IdentifierNamespace)
    val normalizedValue = r.string("normalizedValue")
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val subjectId = r.string("subjectId")
    val originKind = r.enumValue("originKind", ExactObservationOrigin)
    val sourceAssertionId = r.optId("sourceAssertionId", SourceAssertionId)
    val sourcePath = r.string("sourcePath")
    val rawValue = r.string("rawValue")
    val originRunId = r.id("originRunId", RunId)
    val originPolicyVersion = r.string("originPolicyVersion")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        observationId,
        namespace,
        normalizedValue,
        subjectKind,
        subjectId,
        originKind,
        sourceAssertionId,
        sourcePath,
        rawValue,
        originRunId,
        originPolicyVersion,
        provenance
      )
    )
  }
}

/** One listed member of an inline group: an observation, the source record it was read from, its
  * subject and its path. A nested value with no schema version of its own.
  */
sealed abstract case class ExactGroupMember(
    observationId: ExactObservationId,
    source: SourceRef,
    subjectId: String,
    sourcePath: String
)

object ExactGroupMember extends ValueCodec[ExactGroupMember] {
  val typeName = "ExactGroupMember"

  def create(
      observationId: ExactObservationId,
      source: SourceRef,
      subjectId: String,
      sourcePath: String
  ): Either[Vector[ValidationError], ExactGroupMember] =
    Validated.build[ExactGroupMember](
      new ExactGroupMember(observationId, source, subjectId, sourcePath) {}
    )(validate)

  /** The member that lists `observation`. */
  def of(
      observation: ExactIdentifierObservation
  ): Either[Vector[ValidationError], ExactGroupMember] =
    if (observation == null) Left(Vector(ValidationError("observation", "must not be null")))
    else
      create(
        observation.observationId,
        observation.source,
        observation.subjectId,
        observation.sourcePath
      )

  def validate(v: ExactGroupMember): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.observationId == null, "observationId", "must not be null")
    if (v.source == null) e.add("source", "must not be null")
    else ExactIdentifierRules.datasetSource(e, "source.sourceType", v.source.sourceType)
    e.token("subjectId", v.subjectId)
    SourcePath.problem(v.sourcePath).foreach(m => e.add("sourcePath", m))
    e.result
  }

  protected def encodeFields(v: ExactGroupMember): Vector[(String, WireValue)] =
    Vector(
      "observationId" -> Enc.str(v.observationId.value),
      "source" -> SourceRef.toWire(v.source),
      "subjectId" -> Enc.str(v.subjectId),
      "sourcePath" -> Enc.str(v.sourcePath)
    )

  protected def decodeFields(r: ObjReader): ExactGroupMember = {
    val observationId = r.id("observationId", ExactObservationId)
    val source = r.record("source", SourceRef)
    val subjectId = r.string("subjectId")
    val sourcePath = r.string("sourcePath")
    r.finish()
    built(r)(create(observationId, source, subjectId, sourcePath))
  }
}

/** Two or more distinct subjects that carried one exact-identifier key (namespace,
  * normalizedValue). Identifier agreement only: a group of works is not one work, and a group of
  * mentions is not one person.
  *
  *   - `memberCount` counts observations and `subjectCount` distinct subjects; both are at least 2,
  *     and `subjectCount <= memberCount`.
  *   - `oversize == memberCount > memberLimit`. `memberLimit` is the producer's run parameter, at
  *     least 2.
  *   - Inline: `members` lists every observation, strictly ascending by `observationId` under
  *     UnsignedUtf8; its distinct subjects number `subjectCount`; each subject belongs to one
  *     source; `memberDigest` is recomputed; `provenance.sources` is exactly the distinct member
  *     sources, sorted, with no pointer.
  *   - Oversize: `members = []`, `provenance.sources = []`, and `provenance.sourcesPointer =
  *     observations-by-group:<groupId>`, which resolves to every observation with this key. Members
  *     are never truncated.
  *   - `groupId = eig1:H(namespace, normalizedValue, memberCount, memberDigest)`.
  */
sealed abstract case class ExactIdentifierGroup(
    groupId: ExactGroupId,
    namespace: IdentifierNamespace,
    normalizedValue: String,
    subjectKind: SourceSubjectKind,
    memberCount: Long,
    subjectCount: Long,
    memberLimit: Int,
    oversize: Boolean,
    memberDigest: String,
    members: Vector[ExactGroupMember],
    provenance: Provenance
) {
  def schemaVersion: String = ExactIdentifierGroup.schemaVersion
}

object ExactIdentifierGroup extends WireCodec[ExactIdentifierGroup] {
  val typeName = "ExactIdentifierGroup"
  val schemaVersion = "exact-identifier-group-v1"

  /** The pointer prefix of an oversize group. */
  val PointerPrefix: String = "observations-by-group:"

  def create(
      groupId: ExactGroupId,
      namespace: IdentifierNamespace,
      normalizedValue: String,
      subjectKind: SourceSubjectKind,
      memberCount: Long,
      subjectCount: Long,
      memberLimit: Int,
      oversize: Boolean,
      memberDigest: String,
      members: Vector[ExactGroupMember],
      provenance: Provenance
  ): Either[Vector[ValidationError], ExactIdentifierGroup] =
    Validated.build[ExactIdentifierGroup](
      new ExactIdentifierGroup(
        groupId,
        namespace,
        normalizedValue,
        subjectKind,
        memberCount,
        subjectCount,
        memberLimit,
        oversize,
        memberDigest,
        members,
        provenance
      ) {}
    )(validate)

  /** The group of one key's observations. Byte-identical repeats collapse. Above `memberLimit`
    * observations the group is oversize and lists no member. Fewer than 2 distinct subjects is a
    * Left: such a key is not a group.
    */
  def fromObservations(
      observations: Vector[ExactIdentifierObservation],
      memberLimit: Int,
      producer: String,
      runId: RunId,
      policyVersion: String
  ): Either[Vector[ValidationError], ExactIdentifierGroup] =
    ExactIdentifierRules.distinctObservations(observations).flatMap { list =>
      if (list.isEmpty)
        Left(Vector(ValidationError("observations", "must not be empty")))
      else {
        val first = list.head
        if (
          list.exists(o =>
            o.namespace != first.namespace || o.normalizedValue != first.normalizedValue
          )
        )
          Left(Vector(ValidationError("observations", "must all carry one key")))
        else {
          val count = list.size.toLong
          val subjects = list.map(_.subjectId).distinct.size.toLong
          val over = count > memberLimit
          for {
            digest <- ExactMemberDigest.group(list.map(_.observationId))
            members <- sequence(list.map(ExactGroupMember.of))
            id <- StableIds.exactIdentifierGroupId(
              first.namespace,
              first.normalizedValue,
              count,
              digest
            )
            prov <-
              if (over)
                ExactIdentifierRules.exactProvenance(
                  producer,
                  Vector(),
                  Some(PointerPrefix + id.value),
                  runId,
                  policyVersion
                )
              else
                ExactIdentifierRules.exactProvenance(
                  producer,
                  ExactIdentifierRules.sortedSources(list.map(_.source)),
                  None,
                  runId,
                  policyVersion
                )
            group <- create(
              id,
              first.namespace,
              first.normalizedValue,
              first.subjectKind,
              count,
              subjects,
              memberLimit,
              over,
              digest,
              if (over) Vector() else members,
              prov
            )
          } yield group
        }
      }
    }

  /** An oversize group from streamed counts and a streamed digest (ExactMemberDigest.Builder). */
  def oversize(
      namespace: IdentifierNamespace,
      normalizedValue: String,
      memberCount: Long,
      subjectCount: Long,
      memberDigest: String,
      memberLimit: Int,
      producer: String,
      runId: RunId,
      policyVersion: String
  ): Either[Vector[ValidationError], ExactIdentifierGroup] =
    if (namespace == null) Left(Vector(ValidationError("namespace", "must not be null")))
    else
      for {
        id <- StableIds.exactIdentifierGroupId(
          namespace,
          normalizedValue,
          memberCount,
          memberDigest
        )
        prov <- ExactIdentifierRules.exactProvenance(
          producer,
          Vector(),
          Some(PointerPrefix + id.value),
          runId,
          policyVersion
        )
        group <- create(
          id,
          namespace,
          normalizedValue,
          IdentifierNamespace.primarySubject(namespace),
          memberCount,
          subjectCount,
          memberLimit,
          true,
          memberDigest,
          Vector(),
          prov
        )
      } yield group

  private[domain] def sequence[A](
      results: Vector[Either[Vector[ValidationError], A]]
  ): Either[Vector[ValidationError], Vector[A]] = {
    val errors = results.collect { case Left(es) => es }.flatten
    if (errors.nonEmpty) Left(errors) else Right(results.collect { case Right(a) => a })
  }

  def validate(v: ExactIdentifierGroup): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.groupId == null, "groupId", "must not be null")
    if (v.namespace == null) e.add("namespace", "must not be null")
    else
      e.when(
        !ExactIdentifierRules.isIndexable(v.namespace),
        "namespace",
        v.namespace.wire + " is not an indexed exact-identifier namespace"
      )
    e.token("normalizedValue", v.normalizedValue)
    if (v.normalizedValue != null && Text.isToken(v.normalizedValue))
      ExactIdentifierRules.checkKey(e, "normalizedValue", v.namespace, v.normalizedValue)
    if (v.subjectKind == null) e.add("subjectKind", "must not be null")
    else if (v.namespace != null)
      e.when(
        IdentifierNamespace.primarySubject(v.namespace) != v.subjectKind,
        "subjectKind",
        "must be " + IdentifierNamespace.primarySubject(v.namespace).wire + " for " +
          v.namespace.wire
      )
    e.count("memberCount", v.memberCount)
    e.when(v.memberCount < 2, "memberCount", "a group needs at least 2 observations")
    e.count("subjectCount", v.subjectCount)
    e.when(
      v.subjectCount < 2,
      "subjectCount",
      "a group needs at least 2 distinct subjects; one subject is not agreement"
    )
    e.when(
      v.subjectCount > v.memberCount,
      "subjectCount",
      "must not exceed memberCount: every subject has an observation"
    )
    e.when(v.memberLimit < 2, "memberLimit", "must be at least 2, got " + v.memberLimit)
    e.when(
      v.oversize != (v.memberCount > v.memberLimit),
      "oversize",
      "must be true exactly when memberCount exceeds memberLimit"
    )
    e.textHash("memberDigest", v.memberDigest)
    e.when(v.members == null, "members", "must not be null")
    if (v.members != null) e.distinct("members", v.members)
    e.when(v.provenance == null, "provenance", "is required")
    ExactIdentifierRules.versionRules(e, v.provenance)
    if (e.result.isEmpty) {
      if (v.oversize) {
        e.when(v.members.nonEmpty, "members", "must be empty when the group is oversize")
        e.when(
          v.provenance.sources.nonEmpty,
          "provenance.sources",
          "must be empty when the group is oversize"
        )
        e.when(
          !v.provenance.sourcesPointer.contains(PointerPrefix + v.groupId.value),
          "provenance.sourcesPointer",
          "must be " + PointerPrefix + v.groupId.value + " when the group is oversize"
        )
      } else {
        e.when(
          v.members.size.toLong != v.memberCount,
          "members",
          "must list exactly memberCount observations when the group is inline"
        )
        e.when(
          !ExactIdentifierRules.idsAscending(v.members.map(_.observationId)),
          "members",
          "must be strictly ascending by observationId under UnsignedUtf8"
        )
        v.members.zipWithIndex.foreach { case (m, i) =>
          SourceAssertionRules
            .subjectProblem(v.subjectKind, m.subjectId, Some(m.source))
            .foreach(msg => e.add("members[" + i + "].subjectId", msg))
        }
        val subjects = v.members.map(_.subjectId).distinct
        e.when(
          subjects.size.toLong != v.subjectCount,
          "subjectCount",
          "must equal the number of distinct member subjects, " + subjects.size
        )
        e.when(
          subjects.exists(s => v.members.filter(_.subjectId == s).map(_.source).distinct.size > 1),
          "members",
          "a subject must belong to one source record"
        )
        e.when(
          v.provenance.sourcesPointer.isDefined,
          "provenance.sourcesPointer",
          "must be null when the group is inline"
        )
        e.when(
          v.provenance.sources != ExactIdentifierRules.sortedSources(v.members.map(_.source)),
          "provenance.sources",
          "must be exactly the distinct member sources, sorted by (sourceType, snapshot, recordId)"
        )
        ExactMemberDigest.group(v.members.map(_.observationId)) match {
          case Right(d) =>
            e.when(
              d != v.memberDigest,
              "memberDigest",
              "does not match the digest of the member observation IDs; expected " + d
            )
          case Left(errors) => e.addAll("memberDigest", errors)
        }
      }
      StableIds.exactIdentifierGroupId(
        v.namespace,
        v.normalizedValue,
        v.memberCount,
        v.memberDigest
      ) match {
        case Right(id) =>
          e.when(
            id != v.groupId,
            "groupId",
            "does not match eig1:H(namespace, normalizedValue, memberCount, memberDigest); expected " +
              id.value
          )
        case Left(errors) => e.addAll("groupId", errors)
      }
    }
    e.result
  }

  protected def encodeFields(v: ExactIdentifierGroup): Vector[(String, WireValue)] =
    Vector(
      "groupId" -> Enc.str(v.groupId.value),
      "namespace" -> Enc.str(v.namespace.wire),
      "normalizedValue" -> Enc.str(v.normalizedValue),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "memberCount" -> Enc.long(v.memberCount),
      "subjectCount" -> Enc.long(v.subjectCount),
      "memberLimit" -> Enc.int(v.memberLimit),
      "oversize" -> Enc.bool(v.oversize),
      "memberDigest" -> Enc.str(v.memberDigest),
      "members" -> Enc.array(v.members)(m => ExactGroupMember.toWire(m)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): ExactIdentifierGroup = {
    val groupId = r.id("groupId", ExactGroupId)
    val namespace = r.enumValue("namespace", IdentifierNamespace)
    val normalizedValue = r.string("normalizedValue")
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val memberCount = r.long("memberCount")
    val subjectCount = r.long("subjectCount")
    val memberLimit = r.int("memberLimit")
    val oversize = r.boolean("oversize")
    val memberDigest = r.string("memberDigest")
    val members = r.recordVector("members", ExactGroupMember)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        groupId,
        namespace,
        normalizedValue,
        subjectKind,
        memberCount,
        subjectCount,
        memberLimit,
        oversize,
        memberDigest,
        members,
        provenance
      )
    )
  }
}

/** One structural inconsistency among the observations of one source snapshot (sourceType,
  * snapshot). The kinds are PROPOSALS. A conflict never removes a group, and no value is chosen.
  *
  * Per kind (design 10 N2):
  *
  * | kind                                    | counts                                                      | scalars present           | scalars null        |
  * |:----------------------------------------|:------------------------------------------------------------|:--------------------------|:--------------------|
  * | MULTIPLE_VALUES_ON_SUBJECT              | subjectCount 1, recordCount 1, valueCount >= 2              | recordId, subjectId       | normalizedValue     |
  * | KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT | valueCount 1, recordCount >= 2, subjectCount == recordCount | normalizedValue           | recordId, subjectId |
  * | KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD  | recordCount 1, valueCount 1, subjectCount >= 2              | recordId, normalizedValue | subjectId           |
  *
  *   - `observationCount` is at least 2, and `oversize == observationCount > memberLimit`.
  *   - Inline: `observationIds`, `subjectIds` and `normalizedValues` are complete, strictly
  *     ascending under UnsignedUtf8, and as long as their counts; a present scalar is the only
  *     member of its list; `memberDigest` is recomputed; `provenance.sources` is exactly the
  *     involved records, sorted, with no pointer.
  *   - Oversize: the three lists and `provenance.sources` are empty, the scalars and counts stay,
  *     and `provenance.sourcesPointer = observations-by-conflict:<conflictId>`.
  *   - `conflictId = exc1:H(kind, namespace, sourceType, snapshot, recordId|"", subjectId|"",
  *     normalizedValue|"", observationCount, memberDigest)`.
  */
sealed abstract case class ExactIdentifierConflict(
    conflictId: ExactConflictId,
    kind: ExactConflictKind,
    namespace: IdentifierNamespace,
    subjectKind: SourceSubjectKind,
    sourceType: SourceType,
    snapshot: String,
    recordId: Option[String],
    subjectId: Option[String],
    normalizedValue: Option[String],
    observationCount: Long,
    subjectCount: Long,
    recordCount: Long,
    valueCount: Long,
    memberLimit: Int,
    oversize: Boolean,
    memberDigest: String,
    observationIds: Vector[ExactObservationId],
    subjectIds: Vector[String],
    normalizedValues: Vector[String],
    provenance: Provenance
) {
  def schemaVersion: String = ExactIdentifierConflict.schemaVersion
}

object ExactIdentifierConflict extends WireCodec[ExactIdentifierConflict] {
  val typeName = "ExactIdentifierConflict"
  val schemaVersion = "exact-identifier-conflict-v1"

  /** The pointer prefix of an oversize conflict. */
  val PointerPrefix: String = "observations-by-conflict:"

  def create(
      conflictId: ExactConflictId,
      kind: ExactConflictKind,
      namespace: IdentifierNamespace,
      subjectKind: SourceSubjectKind,
      sourceType: SourceType,
      snapshot: String,
      recordId: Option[String],
      subjectId: Option[String],
      normalizedValue: Option[String],
      observationCount: Long,
      subjectCount: Long,
      recordCount: Long,
      valueCount: Long,
      memberLimit: Int,
      oversize: Boolean,
      memberDigest: String,
      observationIds: Vector[ExactObservationId],
      subjectIds: Vector[String],
      normalizedValues: Vector[String],
      provenance: Provenance
  ): Either[Vector[ValidationError], ExactIdentifierConflict] =
    Validated.build[ExactIdentifierConflict](
      new ExactIdentifierConflict(
        conflictId,
        kind,
        namespace,
        subjectKind,
        sourceType,
        snapshot,
        recordId,
        subjectId,
        normalizedValue,
        observationCount,
        subjectCount,
        recordCount,
        valueCount,
        memberLimit,
        oversize,
        memberDigest,
        observationIds,
        subjectIds,
        normalizedValues,
        provenance
      ) {}
    )(validate)

  private def fail(message: String): Either[Vector[ValidationError], Nothing] =
    Left(Vector(ValidationError("observations", message)))

  /** The conflict of `kind` among `observations`. Byte-identical repeats collapse. The scope comes
    * from the observations: they must share one namespace and one (sourceType, snapshot), and the
    * scalars of the kind (one subject; one value; one value and one record). Whether the kind's
    * condition holds is checked by `create`. Above `memberLimit` observations the lists are
    * emptied.
    */
  def fromObservations(
      kind: ExactConflictKind,
      observations: Vector[ExactIdentifierObservation],
      memberLimit: Int,
      producer: String,
      runId: RunId,
      policyVersion: String
  ): Either[Vector[ValidationError], ExactIdentifierConflict] =
    if (kind == null) Left(Vector(ValidationError("kind", "must not be null")))
    else
      ExactIdentifierRules.distinctObservations(observations).flatMap { list =>
        if (list.isEmpty) fail("must not be empty")
        else {
          val first = list.head
          val src = first.source
          if (list.exists(_.namespace != first.namespace)) fail("must all carry one namespace")
          else if (
            list.exists(o =>
              o.source.sourceType != src.sourceType || o.source.snapshot != src.snapshot
            )
          ) fail("must all come from one (sourceType, snapshot)")
          else {
            val subjects = ExactIdentifierRules.sortedDistinct(list.map(_.subjectId))
            val values = ExactIdentifierRules.sortedDistinct(list.map(_.normalizedValue))
            val records = ExactIdentifierRules.sortedDistinct(list.map(_.source.recordId))
            val scope: Either[Vector[
              ValidationError
            ], (Option[String], Option[String], Option[String])] =
              kind match {
                case ExactConflictKind.MultipleValuesOnSubject =>
                  if (subjects.size != 1 || records.size != 1) fail("must share one subject")
                  else Right((Some(records.head), Some(subjects.head), None))
                case ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot =>
                  if (values.size != 1) fail("must share one normalized value")
                  else Right((None, None, Some(values.head)))
                case ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord =>
                  if (values.size != 1 || records.size != 1)
                    fail("must share one normalized value and one record")
                  else Right((Some(records.head), None, Some(values.head)))
              }
            scope.flatMap { case (recordId, subjectId, normalizedValue) =>
              val count = list.size.toLong
              val over = count > memberLimit
              val ids = list.map(_.observationId)
              ExactMemberDigest.conflict(ids).flatMap { digest =>
                StableIds
                  .exactIdentifierConflictId(
                    kind,
                    first.namespace,
                    src.sourceType,
                    src.snapshot,
                    recordId,
                    subjectId,
                    normalizedValue,
                    count,
                    digest
                  )
                  .flatMap { id =>
                    val prov =
                      if (over)
                        ExactIdentifierRules.exactProvenance(
                          producer,
                          Vector(),
                          Some(PointerPrefix + id.value),
                          runId,
                          policyVersion
                        )
                      else
                        ExactIdentifierRules.exactProvenance(
                          producer,
                          ExactIdentifierRules.sortedSources(list.map(_.source)),
                          None,
                          runId,
                          policyVersion
                        )
                    prov.flatMap { p =>
                      create(
                        id,
                        kind,
                        first.namespace,
                        first.subjectKind,
                        src.sourceType,
                        src.snapshot,
                        recordId,
                        subjectId,
                        normalizedValue,
                        count,
                        subjects.size.toLong,
                        records.size.toLong,
                        values.size.toLong,
                        memberLimit,
                        over,
                        digest,
                        if (over) Vector() else ids,
                        if (over) Vector() else subjects,
                        if (over) Vector() else values,
                        p
                      )
                    }
                  }
              }
            }
          }
        }
      }

  /** An oversize conflict from streamed counts and a streamed digest (ExactMemberDigest.Builder).
    */
  def oversize(
      kind: ExactConflictKind,
      namespace: IdentifierNamespace,
      sourceType: SourceType,
      snapshot: String,
      recordId: Option[String],
      subjectId: Option[String],
      normalizedValue: Option[String],
      observationCount: Long,
      subjectCount: Long,
      recordCount: Long,
      valueCount: Long,
      memberDigest: String,
      memberLimit: Int,
      producer: String,
      runId: RunId,
      policyVersion: String
  ): Either[Vector[ValidationError], ExactIdentifierConflict] =
    if (namespace == null) Left(Vector(ValidationError("namespace", "must not be null")))
    else
      for {
        id <- StableIds.exactIdentifierConflictId(
          kind,
          namespace,
          sourceType,
          snapshot,
          recordId,
          subjectId,
          normalizedValue,
          observationCount,
          memberDigest
        )
        prov <- ExactIdentifierRules.exactProvenance(
          producer,
          Vector(),
          Some(PointerPrefix + id.value),
          runId,
          policyVersion
        )
        conflict <- create(
          id,
          kind,
          namespace,
          IdentifierNamespace.primarySubject(namespace),
          sourceType,
          snapshot,
          recordId,
          subjectId,
          normalizedValue,
          observationCount,
          subjectCount,
          recordCount,
          valueCount,
          memberLimit,
          true,
          memberDigest,
          Vector(),
          Vector(),
          Vector(),
          prov
        )
      } yield conflict

  private def present(e: Errors, path: String, value: Option[String], required: Boolean): Unit =
    if (value != null) {
      if (required) e.when(value.isEmpty, path, "is required for this kind")
      else e.when(value.isDefined, path, "must be null for this kind")
    }

  // The record of a WORK subject `<namespace>:<recordId>` of a source, or None.
  private def workRecordId(sourceType: SourceType, subject: String): Option[String] =
    IdGrammar.split(subject) match {
      case Some((ns, local)) if sourceType.namespace.contains(ns) => Some(local)
      case _                                                      => None
    }

  def validate(v: ExactIdentifierConflict): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.conflictId == null, "conflictId", "must not be null")
    e.when(v.kind == null, "kind", "must not be null")
    if (v.namespace == null) e.add("namespace", "must not be null")
    else
      e.when(
        !ExactIdentifierRules.isIndexable(v.namespace),
        "namespace",
        v.namespace.wire + " is not an indexed exact-identifier namespace"
      )
    if (v.kind != null && v.namespace != null)
      e.when(
        !ExactConflictKind.applies(v.kind, v.namespace),
        "kind",
        v.kind.wire + " does not apply to " + v.namespace.wire
      )
    if (v.subjectKind == null) e.add("subjectKind", "must not be null")
    else if (v.namespace != null)
      e.when(
        IdentifierNamespace.primarySubject(v.namespace) != v.subjectKind,
        "subjectKind",
        "must be " + IdentifierNamespace.primarySubject(v.namespace).wire + " for " +
          v.namespace.wire
      )
    ExactIdentifierRules.datasetSource(e, "sourceType", v.sourceType)
    e.token("snapshot", v.snapshot)
    e.optToken("recordId", v.recordId)
    e.optToken("subjectId", v.subjectId)
    e.optToken("normalizedValue", v.normalizedValue)
    if (v.normalizedValue != null)
      v.normalizedValue
        .filter(Text.isToken)
        .foreach(n => ExactIdentifierRules.checkKey(e, "normalizedValue", v.namespace, n))
    e.count("observationCount", v.observationCount)
    e.count("subjectCount", v.subjectCount)
    e.count("recordCount", v.recordCount)
    e.count("valueCount", v.valueCount)
    e.when(v.observationCount < 2, "observationCount", "a conflict needs at least 2 observations")
    e.when(
      v.subjectCount > v.observationCount,
      "subjectCount",
      "must not exceed observationCount"
    )
    e.when(v.valueCount > v.observationCount, "valueCount", "must not exceed observationCount")
    e.when(v.recordCount > v.subjectCount, "recordCount", "must not exceed subjectCount")
    e.when(v.memberLimit < 2, "memberLimit", "must be at least 2, got " + v.memberLimit)
    e.when(
      v.oversize != (v.observationCount > v.memberLimit),
      "oversize",
      "must be true exactly when observationCount exceeds memberLimit"
    )
    e.textHash("memberDigest", v.memberDigest)
    e.when(v.observationIds == null, "observationIds", "must not be null")
    e.when(v.subjectIds == null, "subjectIds", "must not be null")
    e.tokens("normalizedValues", v.normalizedValues)
    if (v.normalizedValues != null)
      v.normalizedValues.zipWithIndex.foreach { case (n, i) =>
        if (n != null && Text.isToken(n))
          ExactIdentifierRules.checkKey(e, "normalizedValues[" + i + "]", v.namespace, n)
      }
    if (v.subjectIds != null) e.tokens("subjectIds", v.subjectIds)
    if (v.observationIds != null) e.distinct("observationIds", v.observationIds)
    e.when(v.provenance == null, "provenance", "is required")
    ExactIdentifierRules.versionRules(e, v.provenance)
    if (v.kind != null) {
      v.kind match {
        case ExactConflictKind.MultipleValuesOnSubject =>
          present(e, "recordId", v.recordId, required = true)
          present(e, "subjectId", v.subjectId, required = true)
          present(e, "normalizedValue", v.normalizedValue, required = false)
          e.when(v.subjectCount != 1, "subjectCount", "must be 1 for " + v.kind.wire)
          e.when(v.recordCount != 1, "recordCount", "must be 1 for " + v.kind.wire)
          e.when(v.valueCount < 2, "valueCount", "must be at least 2 for " + v.kind.wire)
        case ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot =>
          present(e, "recordId", v.recordId, required = false)
          present(e, "subjectId", v.subjectId, required = false)
          present(e, "normalizedValue", v.normalizedValue, required = true)
          e.when(v.valueCount != 1, "valueCount", "must be 1 for " + v.kind.wire)
          e.when(v.recordCount < 2, "recordCount", "must be at least 2 for " + v.kind.wire)
          e.when(
            v.subjectCount != v.recordCount,
            "subjectCount",
            "must equal recordCount for " + v.kind.wire + ": a work subject is its record's work"
          )
        case ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord =>
          present(e, "recordId", v.recordId, required = true)
          present(e, "subjectId", v.subjectId, required = false)
          present(e, "normalizedValue", v.normalizedValue, required = true)
          e.when(v.recordCount != 1, "recordCount", "must be 1 for " + v.kind.wire)
          e.when(v.valueCount != 1, "valueCount", "must be 1 for " + v.kind.wire)
          e.when(v.subjectCount < 2, "subjectCount", "must be at least 2 for " + v.kind.wire)
      }
    }
    if (e.result.isEmpty) {
      val scopeRecord: Option[SourceRef] =
        v.recordId.flatMap(r => SourceRef.create(v.sourceType, v.snapshot, r).toOption)
      v.subjectId.foreach { s =>
        SourceAssertionRules
          .subjectProblem(v.subjectKind, s, scopeRecord)
          .foreach(m => e.add("subjectId", m))
      }
      if (v.oversize) {
        e.when(v.observationIds.nonEmpty, "observationIds", "must be empty when oversize")
        e.when(v.subjectIds.nonEmpty, "subjectIds", "must be empty when oversize")
        e.when(v.normalizedValues.nonEmpty, "normalizedValues", "must be empty when oversize")
        e.when(
          v.provenance.sources.nonEmpty,
          "provenance.sources",
          "must be empty when the conflict is oversize"
        )
        e.when(
          !v.provenance.sourcesPointer.contains(PointerPrefix + v.conflictId.value),
          "provenance.sourcesPointer",
          "must be " + PointerPrefix + v.conflictId.value + " when the conflict is oversize"
        )
      } else {
        e.when(
          v.observationIds.size.toLong != v.observationCount,
          "observationIds",
          "must list exactly observationCount IDs when inline"
        )
        e.when(
          !ExactIdentifierRules.idsAscending(v.observationIds),
          "observationIds",
          "must be strictly ascending under UnsignedUtf8"
        )
        e.when(
          v.subjectIds.size.toLong != v.subjectCount,
          "subjectIds",
          "must list exactly subjectCount subjects when inline"
        )
        e.when(
          !UnsignedUtf8.isStrictlyAscending(v.subjectIds),
          "subjectIds",
          "must be strictly ascending under UnsignedUtf8"
        )
        e.when(
          v.normalizedValues.size.toLong != v.valueCount,
          "normalizedValues",
          "must list exactly valueCount values when inline"
        )
        e.when(
          !UnsignedUtf8.isStrictlyAscending(v.normalizedValues),
          "normalizedValues",
          "must be strictly ascending under UnsignedUtf8"
        )
        v.subjectId.foreach { s =>
          e.when(v.subjectIds != Vector(s), "subjectIds", "must be exactly [subjectId]")
        }
        v.normalizedValue.foreach { n =>
          e.when(
            v.normalizedValues != Vector(n),
            "normalizedValues",
            "must be exactly [normalizedValue]"
          )
        }
        v.subjectIds.zipWithIndex.foreach { case (s, i) =>
          SourceAssertionRules
            .subjectProblem(v.subjectKind, s, scopeRecord)
            .foreach(m => e.add("subjectIds[" + i + "]", m))
        }
        val involved: Vector[SourceRef] = v.recordId match {
          case Some(_) => scopeRecord.toVector
          case None    =>
            // KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT: each WORK subject names its own record.
            val records = v.subjectIds.map(s => workRecordId(v.sourceType, s))
            v.subjectIds.zip(records).zipWithIndex.foreach { case ((_, r), i) =>
              e.when(
                r.isEmpty,
                "subjectIds[" + i + "]",
                "must be a work ID of " + v.sourceType.wire + ": <namespace>:<recordId>"
              )
            }
            records.flatten.flatMap(r => SourceRef.create(v.sourceType, v.snapshot, r).toOption)
        }
        e.when(
          involved.distinct.size.toLong != v.recordCount,
          "recordCount",
          "must equal the number of distinct records of the listed subjects, " +
            involved.distinct.size
        )
        e.when(
          v.provenance.sourcesPointer.isDefined,
          "provenance.sourcesPointer",
          "must be null when the conflict is inline"
        )
        e.when(
          v.provenance.sources != ExactIdentifierRules.sortedSources(involved),
          "provenance.sources",
          "must be exactly the involved records, sorted by (sourceType, snapshot, recordId)"
        )
        ExactMemberDigest.conflict(v.observationIds) match {
          case Right(d) =>
            e.when(
              d != v.memberDigest,
              "memberDigest",
              "does not match the digest of the observation IDs; expected " + d
            )
          case Left(errors) => e.addAll("memberDigest", errors)
        }
      }
      StableIds.exactIdentifierConflictId(
        v.kind,
        v.namespace,
        v.sourceType,
        v.snapshot,
        v.recordId,
        v.subjectId,
        v.normalizedValue,
        v.observationCount,
        v.memberDigest
      ) match {
        case Right(id) =>
          e.when(
            id != v.conflictId,
            "conflictId",
            "does not match exc1:H(kind, namespace, sourceType, snapshot, recordId, subjectId, normalizedValue, observationCount, memberDigest); expected " +
              id.value
          )
        case Left(errors) => e.addAll("conflictId", errors)
      }
    }
    e.result
  }

  protected def encodeFields(v: ExactIdentifierConflict): Vector[(String, WireValue)] =
    Vector(
      "conflictId" -> Enc.str(v.conflictId.value),
      "kind" -> Enc.str(v.kind.wire),
      "namespace" -> Enc.str(v.namespace.wire),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "sourceType" -> Enc.str(v.sourceType.wire),
      "snapshot" -> Enc.str(v.snapshot),
      "recordId" -> Enc.optional(v.recordId)(Enc.str),
      "subjectId" -> Enc.optional(v.subjectId)(Enc.str),
      "normalizedValue" -> Enc.optional(v.normalizedValue)(Enc.str),
      "observationCount" -> Enc.long(v.observationCount),
      "subjectCount" -> Enc.long(v.subjectCount),
      "recordCount" -> Enc.long(v.recordCount),
      "valueCount" -> Enc.long(v.valueCount),
      "memberLimit" -> Enc.int(v.memberLimit),
      "oversize" -> Enc.bool(v.oversize),
      "memberDigest" -> Enc.str(v.memberDigest),
      "observationIds" -> Enc.ids(v.observationIds),
      "subjectIds" -> Enc.strings(v.subjectIds),
      "normalizedValues" -> Enc.strings(v.normalizedValues),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): ExactIdentifierConflict = {
    val conflictId = r.id("conflictId", ExactConflictId)
    val kind = r.enumValue("kind", ExactConflictKind)
    val namespace = r.enumValue("namespace", IdentifierNamespace)
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val sourceType = r.enumValue("sourceType", SourceType)
    val snapshot = r.string("snapshot")
    val recordId = r.optString("recordId")
    val subjectId = r.optString("subjectId")
    val normalizedValue = r.optString("normalizedValue")
    val observationCount = r.long("observationCount")
    val subjectCount = r.long("subjectCount")
    val recordCount = r.long("recordCount")
    val valueCount = r.long("valueCount")
    val memberLimit = r.int("memberLimit")
    val oversize = r.boolean("oversize")
    val memberDigest = r.string("memberDigest")
    val observationIds = r.idVector("observationIds", ExactObservationId)
    val subjectIds = r.stringVector("subjectIds")
    val normalizedValues = r.stringVector("normalizedValues")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        conflictId,
        kind,
        namespace,
        subjectKind,
        sourceType,
        snapshot,
        recordId,
        subjectId,
        normalizedValue,
        observationCount,
        subjectCount,
        recordCount,
        valueCount,
        memberLimit,
        oversize,
        memberDigest,
        observationIds,
        subjectIds,
        normalizedValues,
        provenance
      )
    )
  }
}

/** The registry of the Phase 4D exact-identifier records. It is separate from DomainContracts,
  * whose 20 required records are unchanged, and from SourceAssertionContracts.
  */
object ExactIdentifierContracts {
  val records: Vector[WireCodec[_]] =
    Vector(ExactIdentifierObservation, ExactIdentifierGroup, ExactIdentifierConflict)

  val schemaVersions: Vector[String] = records.map(_.schemaVersion)
}
