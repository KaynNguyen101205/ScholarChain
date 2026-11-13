package scholarchain.rag.embedding

// LOCAL PREPARATION P8-L1: not an accepted integration contract.
//
// Render templates `render-v1`, documented in prompts/embedding/render-v1.md. Every function here
// is a pure function of its typed input: no clock, no locale, no hash-map iteration order, no run ID
// and no model identity enter the rendered text.

import java.text.Normalizer

import scholarchain.domain.{
  IdHash,
  InstitutionId,
  ResearcherId,
  StableIdValue,
  Text,
  TimeWindow,
  TopicId,
  UnsignedUtf8,
  WorkId
}
import scholarchain.storage.embedding.LogicalIndex

/** A researcher ID with a display label. */
final case class LabeledResearcher(id: ResearcherId, label: String)

/** A topic ID with a display label. */
final case class LabeledTopic(id: TopicId, label: String)

/** An institution ID with a display label. */
final case class LabeledInstitution(id: InstitutionId, label: String)

/** A work ID with its title label. */
final case class LabeledWork(id: WorkId, label: String)

/** The typed input of one render-v1 document. */
sealed abstract class RenderInput(val documentType: String, val logicalIndex: LogicalIndex)

object RenderInput {

  /** A researcher profile. `coauthors`, `topics`, `institutions` and `representativeWorks` are
    * sets: their input order never changes the text.
    */
  final case class ResearcherProfile(
      researcher: LabeledResearcher,
      window: Option[TimeWindow],
      topics: Vector[LabeledTopic],
      institutions: Vector[LabeledInstitution],
      coauthors: Vector[LabeledResearcher],
      representativeWorks: Vector[LabeledWork],
      description: String
  ) extends RenderInput("researcher-profile", LogicalIndex.ResearcherProfile)

  /** A collaboration community. `communityId` is an opaque token (core has no community ID type).
    */
  final case class CollaborationCommunity(
      communityId: String,
      label: String,
      window: Option[TimeWindow],
      members: Vector[LabeledResearcher],
      topics: Vector[LabeledTopic],
      institutions: Vector[LabeledInstitution],
      description: String
  ) extends RenderInput("collaboration-community", LogicalIndex.CollaborationCommunity)

  /** A representative paper. `syntheticSummary` is a synthetic summary and never a real abstract.
    * Authors are a set in render-v1: author order is not represented.
    */
  final case class RepresentativePaper(
      work: LabeledWork,
      year: Option[Int],
      authors: Vector[LabeledResearcher],
      topics: Vector[LabeledTopic],
      syntheticSummary: String
  ) extends RenderInput("representative-paper", LogicalIndex.PaperAbstract)

  /** A verified coauthor path. `researchers` is ordered (the path order is meaning, not a set);
    * `hopWorks(k)` are the supporting works of the hop from `researchers(k)` to
    * `researchers(k + 1)`, a set per hop.
    */
  final case class CollaborationPath(
      researchers: Vector[LabeledResearcher],
      hopWorks: Vector[Vector[LabeledWork]],
      window: Option[TimeWindow],
      description: String
  ) extends RenderInput("collaboration-path", LogicalIndex.CollaborationPath)

  /** A topic summary, an institution summary or both. At least one of the two is present. */
  final case class TopicInstitutionSummary(
      topic: Option[LabeledTopic],
      institution: Option[LabeledInstitution],
      window: Option[TimeWindow],
      researchers: Vector[LabeledResearcher],
      description: String
  ) extends RenderInput("topic-institution-summary", LogicalIndex.TopicInstitutionSummary)
}

/** One rendered document: the exact text and the IDs that go into vector metadata. ID lists are
  * distinct; set-like lists are in unsigned UTF-8 order of the ID, and the path list is in path
  * order.
  */
final case class RenderedDocument(
    logicalIndex: LogicalIndex,
    documentType: String,
    logicalDocumentId: String,
    text: String,
    researcherIds: Vector[ResearcherId],
    communityIds: Vector[String],
    workIds: Vector[WorkId],
    timeWindow: Option[TimeWindow],
    topicIds: Vector[TopicId],
    institutionIds: Vector[InstitutionId],
    renderPolicyVersion: String
)

/** Render templates version `render-v1`. */
object RenderV1 {

  val Version: String = "render-v1"

  /** Longest label, in characters. */
  val MaxLabelChars: Int = 200

  /** Longest description or synthetic summary, in characters. */
  val MaxDescriptionChars: Int = 1500

  /** Longest set-like list in one document. */
  val MaxListItems: Int = 64

  /** Longest path, in researchers. */
  val MaxPathResearchers: Int = 16

  private val PathTag = "scholarchain.p8l1.render.collaboration-path"
  private val TopicInstitutionTag = "scholarchain.p8l1.render.topic-institution-summary"

  /** Renders `input`, or every problem with it. */
  def render(input: RenderInput): Either[Vector[String], RenderedDocument] = {
    val problems = validate(input)
    if (problems.nonEmpty) Left(problems) else Right(renderValid(input))
  }

  // ---- validation -------------------------------------------------------------------------------

  /** Field text rules: non-null, well-formed, NFC, no control character, no leading, trailing or
    * repeated whitespace, not blank, bounded. Labels also exclude `[` and `]`, which delimit IDs.
    */
  private[embedding] def fieldProblem(name: String, v: String, max: Int, label: Boolean) = {
    if (v == null) Some(name + " must not be null")
    else if (!Text.isWellFormed(v)) Some(name + " contains an unpaired surrogate")
    else if (Text.isBlank(v)) Some(name + " must not be blank")
    else if (v.length > max) Some(name + " is longer than " + max + " characters")
    else if (!Normalizer.isNormalized(v, Normalizer.Form.NFC)) Some(name + " must be in NFC")
    else if (v.codePoints().anyMatch(cp => Character.isISOControl(cp)))
      Some(name + " must not contain a control character or line break")
    else if (v.codePoints().anyMatch(cp => Character.isWhitespace(cp) && cp != ' '))
      Some(name + " may contain U+0020 as its only whitespace")
    else if (v.startsWith(" ") || v.endsWith(" ") || v.contains("  "))
      Some(name + " must not have leading, trailing or repeated spaces")
    else if (label && (v.contains("[") || v.contains("]")))
      Some(name + " must not contain [ or ]")
    else None
  }

  private def validate(input: RenderInput): Vector[String] = {
    val out = Vector.newBuilder[String]
    def label(name: String, v: String): Unit =
      fieldProblem(name, v, MaxLabelChars, label = true).foreach(out += _)
    def description(name: String, v: String): Unit =
      fieldProblem(name, v, MaxDescriptionChars, label = false).foreach(out += _)
    def window(name: String, w: Option[TimeWindow]): Unit =
      if (w == null || w.exists(_ == null)) out += name + " must not be null"
    def set[A](name: String, items: Vector[A], max: Int = MaxListItems)(
        id: A => String,
        lab: A => String
    ): Unit =
      if (items == null) out += name + " must not be null"
      else if (items.exists(_ == null)) out += name + " has a null element"
      else {
        if (items.size > max) out += name + " has more than " + max + " items"
        items.zipWithIndex.foreach { case (a, i) =>
          if (id(a) == null) out += name + "(" + i + ") has a null ID"
          label(name + "(" + i + ").label", lab(a))
        }
        val ids = items.map(id)
        if (ids.distinct.size != ids.size) out += name + " must not repeat an ID"
      }
    def researchers(name: String, v: Vector[LabeledResearcher], max: Int = MaxListItems): Unit =
      set(name, v, max)(r => if (r.id == null) null else r.id.value, _.label)
    def topics(name: String, v: Vector[LabeledTopic]): Unit =
      set(name, v)(t => if (t.id == null) null else t.id.value, _.label)
    def institutions(name: String, v: Vector[LabeledInstitution]): Unit =
      set(name, v)(t => if (t.id == null) null else t.id.value, _.label)
    def works(name: String, v: Vector[LabeledWork]): Unit =
      set(name, v)(t => if (t.id == null) null else t.id.value, _.label)

    input match {
      case null                             => out += "input must not be null"
      case p: RenderInput.ResearcherProfile =>
        if (p.researcher == null || p.researcher.id == null)
          out += "researcher must not be null"
        else label("researcher.label", p.researcher.label)
        window("window", p.window)
        topics("topics", p.topics)
        institutions("institutions", p.institutions)
        researchers("coauthors", p.coauthors)
        if (
          p.researcher != null && p.coauthors != null && p.coauthors
            .exists(c => c != null && p.researcher.id != null && c.id == p.researcher.id)
        )
          out += "coauthors must not contain the profiled researcher"
        works("representativeWorks", p.representativeWorks)
        description("description", p.description)
      case c: RenderInput.CollaborationCommunity =>
        if (c.communityId == null || !Text.isToken(c.communityId))
          out += "communityId must be a non-empty token"
        label("label", c.label)
        window("window", c.window)
        researchers("members", c.members)
        if (c.members != null && c.members.isEmpty) out += "members must not be empty"
        topics("topics", c.topics)
        institutions("institutions", c.institutions)
        description("description", c.description)
      case w: RenderInput.RepresentativePaper =>
        if (w.work == null || w.work.id == null) out += "work must not be null"
        else label("work.label", w.work.label)
        if (w.year == null) out += "year must not be null"
        else
          w.year.foreach { y =>
            TimeWindow.create(y, y).left.foreach(_ => out += "year " + y + " is not a valid year")
          }
        researchers("authors", w.authors)
        topics("topics", w.topics)
        description("syntheticSummary", w.syntheticSummary)
      case p: RenderInput.CollaborationPath =>
        researchers("researchers", p.researchers, MaxPathResearchers)
        if (p.researchers != null && p.researchers.size < 2)
          out += "researchers must name at least 2 researchers"
        if (p.hopWorks == null) out += "hopWorks must not be null"
        else {
          if (p.researchers != null && p.hopWorks.size != p.researchers.size - 1)
            out += "hopWorks must have one entry per hop (" + (p.researchers.size - 1) + ")"
          p.hopWorks.zipWithIndex.foreach { case (hop, k) =>
            works("hopWorks(" + k + ")", hop)
            if (hop != null && hop.isEmpty) out += "hopWorks(" + k + ") must not be empty"
          }
          val all = p.hopWorks.filter(_ != null).flatten.filter(w => w != null && w.id != null)
          if (all.groupBy(_.id).exists { case (_, ws) => ws.map(_.label).distinct.size > 1 })
            out += "a work ID in hopWorks must carry one label"
        }
        window("window", p.window)
        description("description", p.description)
      case t: RenderInput.TopicInstitutionSummary =>
        if (t.topic == null || t.institution == null)
          out += "topic and institution must not be null"
        else {
          if (t.topic.isEmpty && t.institution.isEmpty)
            out += "at least one of topic and institution must be present"
          t.topic.foreach(x => topics("topic", Vector(x)))
          t.institution.foreach(x => institutions("institution", Vector(x)))
        }
        window("window", t.window)
        researchers("researchers", t.researchers)
        description("description", t.description)
    }
    out.result()
  }

  // ---- rendering --------------------------------------------------------------------------------

  private def byId[A](items: Vector[A])(id: A => StableIdValue): Vector[A] =
    items.sortBy(a => id(a).value)(UnsignedUtf8.ordering)

  private def ref(label: String, id: String): String = label + " [" + id + "]"

  private def listLine[A](name: String, items: Vector[A])(f: A => String): Option[String] =
    if (items.isEmpty) None else Some(name + ": " + items.map(f).mkString("; "))

  private def yearsLine(w: Option[TimeWindow]): Option[String] =
    w.map(x => "Active years: " + x.startYear.toString + "-" + x.endYear.toString)

  private def researcherRef(r: LabeledResearcher) = ref(r.label, r.id.value)
  private def topicRef(t: LabeledTopic) = ref(t.label, t.id.value)
  private def institutionRef(i: LabeledInstitution) = ref(i.label, i.id.value)
  private def workRef(w: LabeledWork) = ref(w.label, w.id.value)

  private def lines(parts: Option[String]*): String = parts.flatten.mkString("\n")

  private def renderValid(input: RenderInput): RenderedDocument = input match {
    case p: RenderInput.ResearcherProfile =>
      val topics = byId(p.topics)(_.id)
      val institutions = byId(p.institutions)(_.id)
      val coauthors = byId(p.coauthors)(_.id)
      val works = byId(p.representativeWorks)(_.id)
      val text = lines(
        Some("Researcher profile"),
        Some("Researcher: " + researcherRef(p.researcher)),
        yearsLine(p.window),
        listLine("Topics", topics)(topicRef),
        listLine("Institutions", institutions)(institutionRef),
        listLine("Coauthors", coauthors)(researcherRef),
        listLine("Representative works", works)(workRef),
        Some("Description: " + p.description)
      )
      RenderedDocument(
        p.logicalIndex,
        p.documentType,
        p.documentType + ":" + p.researcher.id.value,
        text,
        Vector(p.researcher.id),
        Vector.empty,
        works.map(_.id),
        p.window,
        topics.map(_.id),
        institutions.map(_.id),
        Version
      )
    case c: RenderInput.CollaborationCommunity =>
      val members = byId(c.members)(_.id)
      val topics = byId(c.topics)(_.id)
      val institutions = byId(c.institutions)(_.id)
      val text = lines(
        Some("Collaboration community"),
        Some("Community: " + ref(c.label, c.communityId)),
        yearsLine(c.window),
        listLine("Members", members)(researcherRef),
        listLine("Topics", topics)(topicRef),
        listLine("Institutions", institutions)(institutionRef),
        Some("Description: " + c.description)
      )
      RenderedDocument(
        c.logicalIndex,
        c.documentType,
        c.documentType + ":" + c.communityId,
        text,
        members.map(_.id),
        Vector(c.communityId),
        Vector.empty,
        c.window,
        topics.map(_.id),
        institutions.map(_.id),
        Version
      )
    case w: RenderInput.RepresentativePaper =>
      val authors = byId(w.authors)(_.id)
      val topics = byId(w.topics)(_.id)
      val text = lines(
        Some("Representative paper"),
        Some("Work: " + workRef(w.work)),
        w.year.map(y => "Year: " + y.toString),
        listLine("Authors", authors)(researcherRef),
        listLine("Topics", topics)(topicRef),
        Some("Synthetic summary (not a real abstract): " + w.syntheticSummary)
      )
      RenderedDocument(
        w.logicalIndex,
        w.documentType,
        w.documentType + ":" + w.work.id.value,
        text,
        authors.map(_.id),
        Vector.empty,
        Vector(w.work.id),
        w.year.flatMap(y => TimeWindow.create(y, y).toOption),
        topics.map(_.id),
        Vector.empty,
        Version
      )
    case p: RenderInput.CollaborationPath =>
      val hops = p.hopWorks.map(h => byId(h)(_.id))
      val hopLines = hops.zipWithIndex.map { case (works, k) =>
        Some(
          "Hop " + (k + 1).toString + ": " + researcherRef(p.researchers(k)) + " to " +
            researcherRef(p.researchers(k + 1)) + " via " + works.map(workRef).mkString("; ")
        )
      }
      val text = lines(
        (Vector(
          Some("Collaboration path"),
          Some("Path: " + p.researchers.map(researcherRef).mkString(" -> ")),
          yearsLine(p.window)
        ) ++ hopLines :+ Some("Description: " + p.description))*
      )
      val pathId =
        IdHash.id("cp1", PathTag, "v1", p.researchers.map(_.id.value))
      RenderedDocument(
        p.logicalIndex,
        p.documentType,
        p.documentType + ":" + pathId,
        text,
        p.researchers.map(_.id),
        Vector.empty,
        byId(hops.flatten.distinctBy(_.id))(_.id).map(_.id),
        p.window,
        Vector.empty,
        Vector.empty,
        Version
      )
    case t: RenderInput.TopicInstitutionSummary =>
      val researchers = byId(t.researchers)(_.id)
      val text = lines(
        Some("Topic and institution summary"),
        t.topic.map(x => "Topic: " + topicRef(x)),
        t.institution.map(x => "Institution: " + institutionRef(x)),
        yearsLine(t.window),
        listLine("Researchers", researchers)(researcherRef),
        Some("Description: " + t.description)
      )
      val summaryId = IdHash.id(
        "tis1",
        TopicInstitutionTag,
        "v1",
        Vector(
          "topic=" + t.topic.fold("")(_.id.value),
          "institution=" + t.institution.fold("")(_.id.value)
        )
      )
      RenderedDocument(
        t.logicalIndex,
        t.documentType,
        t.documentType + ":" + summaryId,
        text,
        researchers.map(_.id),
        Vector.empty,
        Vector.empty,
        t.window,
        t.topic.map(_.id).toVector,
        t.institution.map(_.id).toVector,
        Version
      )
  }
}
