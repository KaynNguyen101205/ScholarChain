package scholarchain.contracts

import scholarchain.blocking._
import scholarchain.domain._

import ContractSupport._

// The policy-term corpora of contracts/candidate-vectors.independent.json (work order
// 4E-TEST-CONTRACTS-A, written by tests/contracts/tools/candidate_expected.py), turned into
// core values through the public API only: candidate-side-v1 sides, J03 observations and J04
// conflicts. Build variant: contractTests, Scala 3, against `core`. Every input is synthetic.
//
// The vectors carry placeholder group and conflict IDs (the policy reads them as opaque). Conflicts
// are rebuilt here as real core records (`ExactIdentifierConflict.oversize`), and `conflictIdOf`
// maps a placeholder to the rebuilt ID. C(x) is then taken from core's
// `CandidateFeatures.conflictContains`, never from the vectors.
object CandidateCorpus {

  val run: RunId = right(RunId.parse("run-4e00000000000000000000000000b2b2"))
  val producer = "contract.candidate-producer"

  final case class Author(mentionId: String, position: Int, name: String, rawName: String)

  final case class Work(
      workId: String,
      source: SourceRef,
      title: String,
      year: Option[Int],
      authors: Vector[Author]
  )

  final case class Obs(
      namespace: String,
      value: String,
      subjectKind: String,
      subjectId: String,
      source: SourceRef
  )

  final case class Corpus(
      name: String,
      works: Vector[Work],
      observations: Vector[Obs],
      groups: Vector[(String, String, String)],
      conflicts: Vector[ujson.Value]
  ) {
    val workById: Map[String, Work] = works.map(w => w.workId -> w).toMap
    val mentionById: Map[String, (Work, Author)] =
      works.flatMap(w => w.authors.map(a => a.mentionId -> (w, a))).toMap

    def workOf(kind: String, subjectId: String): Work =
      if (kind == "WORK") workById(subjectId) else mentionById(subjectId)._1

    /** Every string of the subject's work that the policy may pass to `bt`. */
    def strings(kind: String, subjectId: String): Vector[String] = {
      val w = workOf(kind, subjectId)
      w.title +: w.authors.map(_.name)
    }

    def sourceOf(kind: String, subjectId: String): SourceRef = workOf(kind, subjectId).source
  }

  def sourceRef(v: ujson.Value): SourceRef =
    right(
      SourceRef.create(
        rightE(SourceType.parse(v("sourceType").str)),
        v("snapshot").str,
        v("recordId").str
      )
    )

  def optInt(v: ujson.Value): Option[Int] = if (v.isNull) None else Some(v.num.toInt)
  def optStr(v: ujson.Value): Option[String] = if (v.isNull) None else Some(v.str)

  def corpus(v: ujson.Value): Corpus =
    Corpus(
      v("name").str,
      v("works").arr.toVector.map { w =>
        Work(
          w("workId").str,
          sourceRef(w("source")),
          w("normalizedTitle").str,
          optInt(w("year")),
          w("authors").arr.toVector.map(a =>
            Author(
              a("mentionId").str,
              a("position").num.toInt,
              a("normalizedName").str,
              a("rawName").str
            )
          )
        )
      },
      v("observations").arr.toVector.map(o =>
        Obs(
          o("namespace").str,
          o("normalizedValue").str,
          o("subjectKind").str,
          o("subjectId").str,
          sourceRef(o("source"))
        )
      ),
      v("groups").arr.toVector.map(g =>
        (g("groupId").str, g("namespace").str, g("normalizedValue").str)
      ),
      v("conflicts").arr.toVector
    )

  def ns(wire: String): IdentifierNamespace = rightE(IdentifierNamespace.parse(wire))

  def kindOf(wire: String): SourceSubjectKind = rightE(SourceSubjectKind.parse(wire))

  // ---- J03 observations as core records ------------------------------------------------------

  private def obsProvenance(src: SourceRef): Provenance =
    right(
      Provenance.create(
        "ExactIdentifierIndexJob",
        Vector(src),
        None,
        run,
        Some("exact-identifier-v1"),
        None,
        None,
        None
      )
    )

  /** One core observation per corpus observation. DBLP values are WORK_FIELD observations at the
    * J01 paths, OpenAlex values SOURCE_ASSERTION observations at distinct invented paths.
    */
  def observations(
      c: Corpus
  ): Vector[(Obs, Either[Vector[ValidationError], ExactIdentifierObservation])] = {
    val counters = scala.collection.mutable.Map.empty[(String, String), Int]
    c.observations.map { o =>
      val k = counters.getOrElse((o.subjectId, o.namespace), 0)
      counters((o.subjectId, o.namespace)) = k + 1
      val namespace = ns(o.namespace)
      val dblp = o.source.sourceType == SourceType.Dblp
      val position = c.mentionById.get(o.subjectId).map(_._2.position).getOrElse(0)
      val path =
        if (dblp) {
          if (o.namespace == "doi") s"sourceUrls[$k]"
          else s"authors[$position].sourceAuthorIds[$k]"
        } else
          o.namespace match {
            case "doi"           => s"dois[$k]"
            case "openalex-work" => s"ids.openalex[$k]"
            case "orcid"         => s"authorships[$position].author.orcids[$k]"
            case _               => s"authorships[$position].author.ids[$k]"
          }
      val origin =
        if (dblp) ExactObservationOrigin.WorkField else ExactObservationOrigin.SourceAssertion
      val assertion =
        if (dblp) None
        else Some(right(StableIds.sourceIdentifierAssertionId(o.source, path, namespace)))
      o -> (
        ExactIdentifierObservation.create(
          right(StableIds.exactIdentifierObservationId(o.source, origin, path, namespace)),
          namespace,
          o.value,
          kindOf(o.subjectKind),
          o.subjectId,
          origin,
          assertion,
          path,
          o.value,
          run,
          if (dblp) "dblp-slice-v1" else "openalex-slice-v1",
          obsProvenance(o.source)
        )
      )
    }
  }

  // ---- J04 conflicts as core records -----------------------------------------------------------

  private val digest = "sha256:" + "ab" * 32

  /** One oversize core conflict per corpus conflict: only the scope scalars matter for C(x). */
  def conflicts(c: Corpus): Vector[ExactIdentifierConflict] =
    c.conflicts.map { x =>
      val kind = rightE(ExactConflictKind.parse(x("kind").str))
      val (subjects, records, values) = kind match {
        case ExactConflictKind.MultipleValuesOnSubject           => (1L, 1L, 3L)
        case ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot => (3L, 3L, 1L)
        case ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord  => (3L, 1L, 1L)
      }
      right(
        ExactIdentifierConflict.oversize(
          kind,
          ns(x("namespace").str),
          rightE(SourceType.parse(x("sourceType").str)),
          x("snapshot").str,
          optStr(x("recordId")),
          optStr(x("subjectId")),
          optStr(x("normalizedValue")),
          3L,
          subjects,
          records,
          values,
          digest,
          2,
          "ExactIdentifierJoinJob",
          run,
          "exact-identifier-v1"
        ),
        s"conflict $x"
      )
    }

  /** Placeholder conflict ID of the vectors to the ID of the rebuilt core conflict. */
  def conflictIdOf(c: Corpus, built: Vector[ExactIdentifierConflict]): Map[String, String] =
    c.conflicts.map(_("conflictId").str).zip(built.map(_.conflictId.value)).toMap

  /** C(x) through core's `CandidateFeatures.conflictContains`. */
  def conflictSet(
      c: Corpus,
      obs: Vector[ExactIdentifierObservation],
      built: Vector[ExactIdentifierConflict],
      kind: String,
      subjectId: String
  ): Vector[ExactConflictId] = {
    val own = obs.filter(_.subjectId == subjectId)
    val src = c.sourceOf(kind, subjectId)
    built
      .filter(x => CandidateFeatures.conflictContains(x, kindOf(kind), subjectId, src, own))
      .map(_.conflictId)
      .sortWith((a, b) => utf8Compare(a.value, b.value) < 0)
  }

  // ---- candidate-side-v1 ------------------------------------------------------------------------

  def sideProvenance(src: SourceRef): Provenance =
    right(
      Provenance.create(
        producer,
        Vector(src),
        None,
        run,
        Some(BlockingPolicy.Version),
        None,
        None,
        None
      )
    )

  /** The carried identifiers of the subject (candidate-features-v1 6, 7). */
  def carried(c: Corpus, kind: String, subjectId: String): Vector[(String, String)] = {
    val w = c.workOf(kind, subjectId)
    val work = c.observations
      .filter(o =>
        o.subjectKind == "WORK" && o.subjectId == w.workId &&
          (o.namespace == "doi" || o.namespace == "openalex-work")
      )
      .map(o => (o.namespace, o.value))
    val own =
      if (kind == "MENTION")
        c.observations
          .filter(o =>
            o.subjectKind == "MENTION" && o.subjectId == subjectId &&
              (o.namespace == "orcid" || o.namespace == "openalex-author")
          )
          .map(o => (o.namespace, o.value))
      else Vector()
    (work ++ own).distinct
  }

  def sequence[A](
      xs: Vector[Either[Vector[ValidationError], A]]
  ): Either[Vector[ValidationError], Vector[A]] = {
    val errors = xs.collect { case Left(es) => es }.flatten
    if (errors.nonEmpty) Left(errors) else Right(xs.collect { case Right(a) => a })
  }

  def side(
      c: Corpus,
      conflictIds: Vector[ExactConflictId],
      kind: String,
      subjectId: String
  ): Either[Vector[ValidationError], CandidateSide] = {
    val w = c.workOf(kind, subjectId)
    val author = if (kind == "MENTION") Some(c.mentionById(subjectId)._2) else None
    val idents = sequence(carried(c, kind, subjectId).map { case (n, v) =>
      val group =
        c.groups.find(g => g._2 == n && g._3 == v).map(g => right(ExactGroupId.parse(g._1)))
      CandidateSideIdentifier.create(ns(n), v, group)
    })
    for {
      ids <- idents
      sorted <- CandidateSide.sortedIdentifiers(ids)
      s <- CandidateSide.create(
        kindOf(kind),
        subjectId,
        author.map(_.name),
        author.map(_.position),
        w.title,
        w.year,
        w.authors.sortBy(_.position).map(_.name),
        sorted,
        conflictIds,
        BlockingPolicy.Version,
        CandidateFeatures.Version,
        sideProvenance(w.source)
      )
    } yield s
  }
}
