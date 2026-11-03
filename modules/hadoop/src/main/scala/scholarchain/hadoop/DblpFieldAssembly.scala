package scholarchain.hadoop

import scholarchain.domain.{
  AuthorMention,
  Limits,
  MentionId,
  Provenance,
  RunId,
  SourceRef,
  SourceType,
  StableIds,
  Text,
  TextNormalization,
  ValidationError,
  Venue,
  VenueId,
  WorkId,
  WorkRecord
}

/** The rule R3 applies to one work's distinct shaped values, compared on `normalized`. No outcome
  * ever selects one of several values. A populated value is a lexical result: it is not verified,
  * and it is no evidence that a DOI was registered or that two records name one thing.
  */
enum DoiOutcome(val counter: CounterName) {
  case Populated(value: String) extends DoiOutcome(DblpCounters.DoiPopulated)
  case Multiple extends DoiOutcome(DblpCounters.MultiDoiWork)
  case AboveLimit extends DoiOutcome(DblpCounters.DoiAboveTokenLimit)
  case ContractInvalid extends DoiOutcome(DblpCounters.DoiContractInvalid)
  case NotShaped extends DoiOutcome(DblpCounters.DoiNotShaped)
}

object DoiOutcome {

  /** @param distinctShaped
    *   the distinct `normalized` values with `hasDoiShape` true.
    */
  def decide(distinctShaped: Vector[String]): DoiOutcome =
    distinctShaped match {
      case Vector()                                              => DoiOutcome.NotShaped
      case Vector(value) if Text.isToken(value)                  => DoiOutcome.Populated(value)
      case Vector(value) if value.length > Limits.MaxTokenLength => DoiOutcome.AboveLimit
      case Vector(_)                                             => DoiOutcome.ContractInvalid
      case _                                                     => DoiOutcome.Multiple
    }
}

/** What `lexicalDoi` found across a record's links. Each occurrence of a value counts.
  *
  * @param distinctShaped
  *   the distinct normalized values with `hasDoiShape` true, in first-seen order. The order is
  *   never used to choose.
  */
final case class LinkInspection(
    inspected: Long,
    shaped: Long,
    lexicalLeft: Long,
    distinctShaped: Vector[String]
) {
  def tally: CounterTally =
    CounterTally.empty
      .add(DblpCounters.LinkValuesInspected, inspected)
      .add(DblpCounters.LinkValuesDoiShaped, shaped)
      .add(DblpCounters.LinkValuesLexicalLeft, lexicalLeft)
}

object LinkInspection {

  /** Calls `lexicalDoi` on every value. A Left is counted and is not a DOI. */
  def of(links: Vector[String]): LinkInspection = {
    val results = links.map(TextNormalization.lexicalDoi)
    val shaped = results.collect {
      case Right(lexical) if lexical.hasDoiShape => lexical.normalized
    }
    LinkInspection(
      links.size.toLong,
      shaped.size.toLong,
      results.count(_.isLeft).toLong,
      shaped.distinct
    )
  }
}

/** The fields every record of one run shares.
  *
  * @param producer
  *   the job name, written as `producer` in provenance and `job` in a reject.
  * @param snapshot
  *   the source snapshot label.
  */
final case class AssemblyContext(producer: String, snapshot: String, runId: RunId)

/** One assembled source record: the work, its mentions inside it, and its venue when it has one. */
final case class AssembledRecord(work: WorkRecord, venue: Option[Venue], tally: CounterTally)

/** Field assembly, Hadoop-owned, from a parsed `inproceedings` record to the core contracts. Each
  * rule is in the frozen design, section 5.
  *
  * R2: there is no suffix logic. `rawName` stays exact, `normalizedName` is the folded `rawName`,
  * trailing digits included, and `homonymSuffix` is always None. R3: see [[DoiOutcome]]. Nothing
  * here decides an identity: an `orcid` attribute is a source assertion, not validated, and a name
  * stays a mention.
  *
  * Rules run in table order, so a record that breaks several gets the first reason, and the choice
  * does not depend on anything but the record.
  */
object DblpFieldAssembly {

  /** The version label of these rules, written to every record's provenance. */
  val PolicyVersion = "dblp-slice-v1"

  private type Assembled[A] = Either[RejectReason, A]

  private def ensure(ok: Boolean, reason: RejectReason): Assembled[Unit] =
    if (ok) Right(()) else Left(reason)

  private def schema[A](result: Either[Vector[ValidationError], A]): Assembled[A] =
    result.left.map(_ => RejectReason.SchemaFailure)

  /** The one key a parsed record has, or the reason it has none. */
  private def sourceRecordId(parsed: ParsedRecord): Assembled[String] =
    parsed.key match {
      case None                           => Left(RejectReason.MissingKey)
      case Some(key) if Text.isToken(key) => Right(key)
      case Some(_)                        => Left(RejectReason.InvalidKey)
    }

  private def title(parsed: ParsedRecord): Assembled[(String, String)] =
    parsed.titles.distinct match {
      case Vector()      => Left(RejectReason.MissingTitle)
      case Vector(value) =>
        if (Text.isBlank(value)) Left(RejectReason.MissingTitle)
        else
          TextNormalization
            .folded(value)
            .left
            .map(_ => RejectReason.MissingTitle)
            .map(folded => (value, folded))
      case _ => Left(RejectReason.MultipleTitles)
    }

  private def year(parsed: ParsedRecord): Assembled[Option[Int]] =
    parsed.years.distinct match {
      case Vector()      => Right(None)
      case Vector(value) =>
        val fourDigits = value.length == 4 && value.forall(c => c >= '0' && c <= '9')
        if (!fourDigits) Left(RejectReason.InvalidYear)
        else {
          val number = value.toInt
          if (number < Limits.MinYear || number > Limits.MaxYear) Left(RejectReason.InvalidYear)
          else Right(Some(number))
        }
      case _ => Left(RejectReason.InvalidYear)
    }

  private def sourceUrls(parsed: ParsedRecord): Assembled[Vector[String]] =
    ensure(parsed.links.forall(Text.isToken), RejectReason.SourceUrlNotToken)
      .map(_ => parsed.links.distinct)

  private def checkAuthors(parsed: ParsedRecord): Assembled[Vector[(ParsedAuthor, String)]] = {
    val folded = parsed.authors.map(a => (a, TextNormalization.folded(a.rawName).toOption))
    if (folded.exists { case (a, f) => Text.isBlank(a.rawName) || f.isEmpty })
      Left(RejectReason.BlankAuthor)
    else if (parsed.authors.exists(_.orcid.exists(id => !Text.isToken(id))))
      Left(RejectReason.SourceAuthorIdNotToken)
    else Right(folded.collect { case (a, Some(f)) => (a, f) })
  }

  /** The venue's raw name and folded name, or None for a record with no `booktitle`. */
  private def venueName(parsed: ParsedRecord): Assembled[Option[(String, String)]] =
    parsed.booktitles.distinct match {
      case Vector()      => Right(None)
      case Vector(value) =>
        schema(TextNormalization.folded(value)).map(folded => Some((value, folded)))
      case _ => Left(RejectReason.MultipleVenues)
    }

  private def provenance(context: AssemblyContext, key: String): Assembled[Provenance] =
    schema(
      for {
        source <- SourceRef.create(SourceType.Dblp, context.snapshot, key)
        made <- Provenance.create(
          context.producer,
          Vector(source),
          None,
          context.runId,
          Some(PolicyVersion),
          None,
          None,
          None
        )
      } yield made
    )

  /** `sourcesPointer` of a venue. A venue is an aggregate over many works, so listing them would
    * buffer without bound. The pointer names the join on `WorkRecord.venueId` in this run's `works`
    * output. It holds no path, and it does not depend on which work came first.
    */
  def venueSourcesPointer(venueId: VenueId): String = "works-by-venueId:" + venueId.value

  private def venueProvenance(
      context: AssemblyContext,
      venueId: VenueId
  ): Either[Vector[ValidationError], Provenance] =
    Provenance.create(
      context.producer,
      Vector.empty,
      Some(venueSourcesPointer(venueId)),
      context.runId,
      Some(PolicyVersion),
      None,
      None,
      None
    )

  private def mention(
      workId: WorkId,
      position: Int,
      author: ParsedAuthor,
      normalizedName: String,
      made: Provenance
  ): Assembled[AuthorMention] =
    schema(
      for {
        id: MentionId <- StableIds.mentionId(workId, position, author.rawName)
        value <- AuthorMention.create(
          id,
          workId,
          position,
          author.rawName,
          normalizedName,
          None,
          author.orcid.toVector,
          Vector.empty,
          made
        )
      } yield value
    )

  private def mentions(
      workId: WorkId,
      authors: Vector[(ParsedAuthor, String)],
      made: Provenance
  ): Assembled[Vector[AuthorMention]] =
    authors.zipWithIndex.foldLeft[Assembled[Vector[AuthorMention]]](Right(Vector.empty)) {
      case (accumulated, ((author, folded), position)) =>
        for {
          done <- accumulated
          next <- mention(workId, position, author, folded, made)
        } yield done :+ next
    }

  /** Assembles one parsed `inproceedings` record. `Left` holds the reject reason. */
  def assemble(
      parsed: ParsedRecord,
      context: AssemblyContext,
      links: LinkInspection
  ): Either[RejectReason, AssembledRecord] =
    for {
      key <- sourceRecordId(parsed)
      workId <- schema(StableIds.workId(SourceType.Dblp, key))
      titles <- title(parsed)
      yearValue <- year(parsed)
      urls <- sourceUrls(parsed)
      authors <- checkAuthors(parsed)
      venue <- venueName(parsed)
      made <- provenance(context, key)
      venueId <- schema(
        venue match {
          case Some((_, folded)) =>
            StableIds.venueIdFromName(SourceType.Dblp, folded).map(id => Option[VenueId](id))
          case None => Right(None)
        }
      )
      authorMentions <- mentions(workId, authors, made)
      doi = DoiOutcome.decide(links.distinctShaped)
      work <- schema(
        WorkRecord.create(
          workId,
          SourceType.Dblp,
          key,
          titles._1,
          titles._2,
          yearValue,
          venueId,
          doi match {
            case DoiOutcome.Populated(value) => Some(value)
            case _                           => None
          },
          None,
          Some(DblpRecordTypes.Accepted),
          urls,
          authorMentions,
          None,
          made
        )
      )
      venueRecord <- schema(
        (venue, venueId) match {
          case (Some((name, folded)), Some(id)) =>
            venueProvenance(context, id).flatMap(aggregate =>
              Venue.create(id, name, folded, None, Vector.empty, aggregate).map(Option(_))
            )
          case _ => Right(None)
        }
      )
    } yield AssembledRecord(
      work,
      venueRecord,
      CounterTally.empty
        .add(doi.counter)
        .add(DblpCounters.Mentions, authorMentions.size.toLong)
        .add(
          DblpCounters.AuthorOrcidAssertions,
          parsed.authors.count(_.orcid.isDefined).toLong
        )
        .add(DblpCounters.UnmappedChildElement, parsed.unmappedChildren)
        .add(DblpCounters.UnmappedRecordText, parsed.unmappedTextRuns)
        .add(DblpCounters.UnmappedAttribute, parsed.unmappedAttributes)
        .add(DblpCounters.SourceUrlExactDuplicate, (parsed.links.size - urls.size).toLong)
    )
}

/** R1: the record types of this slice. Only `inproceedings` is accepted, and only it has evidence
  * (OBSERVED, re-serialized). The other names have none, and none of this is upstream evidence.
  */
object DblpRecordTypes {
  val Accepted = "inproceedings"

  val Unsupported: Set[String] = Set(
    "article",
    "proceedings",
    "book",
    "incollection",
    "phdthesis",
    "mastersthesis",
    "www",
    "person",
    "data"
  )

  /** Every name that has a `RECORD_TYPE_<tag>` counter. */
  val Listed: Set[String] = Unsupported + Accepted
}
