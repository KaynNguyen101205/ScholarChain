package scholarchain.rag.runtime

import java.math.{BigDecimal => JBigDecimal}
import java.text.Normalizer

import scholarchain.domain.*

enum AtomStatus {
  case VERIFIED, CONFLICTING, UNVERIFIED, MALFORMED
}

final case class AtomOutcome(
    index: Int,
    atomType: AtomType,
    status: AtomStatus,
    numericOrRelational: Boolean,
    detail: String,
    matchedEvidenceIds: Vector[String]
)

enum Disposition {
  case KEPT, REMOVED
}

final case class ClaimVerdict(
    candidate: CandidateClaim,
    status: VerificationStatus,
    reasons: Vector[String],
    citedEvidenceIds: Vector[String],
    missingEvidenceIds: Vector[String],
    mismatchedEvidenceIds: Vector[String],
    atoms: Vector[AtomOutcome],
    untypedNumbers: Vector[String],
    disposition: Disposition,
    notEvaluatedEvidenceIds: Vector[String] = Vector.empty
)

/** ClaimVerificationAgent: record 002 §8.1-§8.5, implemented as written.
  *
  * Order: (1) type fit of every proposed atom (rule 3), and a malformed atom makes the whole claim
  * UNSUPPORTED; (2) each atom against cited, in-bundle, type-appropriate evidence (§8.2, §8.3); (3)
  * every number in the free text must map to an atom (§8.3), a fraction is untyped (rule 6); (4)
  * the §8.4 precedence. The free text is never trusted and never rendered.
  */
final class ClaimVerifier(registry: Vector[FixtureResearcher]) {

  val allowedIdentityKinds: Vector[String] =
    Vector("affiliation", "institution", "identifier", "confidence")

  /** Relational wording in a text-bearing atom (rule 3). Single-subject aggregates are structured
    * METRIC fields, never text, so this list applies only to excerpts and attribute values.
    */
  val relationalWords: Vector[String] = Vector("collaborat", "coauthor", "co-author")

  /** Identity wording outside IDENTITY_ATTRIBUTE (rule 3): registry institution names plus these.
    */
  val identityWords: Vector[String] = Vector("affiliat", "orcid", "openalex", "identity confidence")

  /** A1 §1.4: a DESCRIPTIVE or IDENTITY_ATTRIBUTE text that matches `p9-injection-markers-v1` is
    * malformed. No other keyword is an injection marker (the R1 "instruction" rule is withdrawn).
    */
  private def markerContent(text: String): Option[String] =
    Some(InjectionMarkers.matched(text)).filter(_.nonEmpty).map(_.mkString(", "))

  private val ResearcherIdText = """(?:scr1:[0-9a-f]{32}|orcid:[0-9X-]{19})""".r

  /** CR3-1: every typing comparison (rule 3 names, identity content, relational words, the
    * IDENTITY_ATTRIBUTE kind) uses the §8.2 / A1 §1.1 text identity on both sides: NFC, every
    * Unicode White_Space run collapsed to one space, Locale.ROOT lower case.
    */
  private def fold(s: String): String = InjectionMarkers.normalize(s)

  /** §8.2 verbatim normalization: NFC and whitespace runs collapsed. Total: never throws. */
  def normalize(s: String): String = {
    val nfc =
      try Normalizer.normalize(s, Normalizer.Form.NFC)
      catch { case scala.util.control.NonFatal(_) => s }
    nfc.replaceAll("(?U)\\s+", " ")
  }

  private val allowedFields: Map[AtomType, Set[String]] = Map(
    AtomType.METRIC -> Set("subjects", "metric", "comparator", "value", "window", "runId"),
    AtomType.EDGE -> Set(
      "subjects",
      "weight",
      "workIds",
      "firstYear",
      "lastYear",
      "window",
      "runId"
    ),
    AtomType.DISTANCE_PATH -> Set(
      "subjects",
      "hops",
      "hopCount",
      "pathOutcome",
      "shortestPathCount",
      "maxPathDepth",
      "window",
      "runId"
    ),
    AtomType.COMPONENT_COMMUNITY -> Set(
      "scopeId",
      "subjects",
      "members",
      "size",
      "pairCount",
      "averageShortestPath",
      "diameter",
      "componentCount",
      "communityCount",
      "window",
      "runId"
    ),
    AtomType.WORK -> Set("workId", "year", "teamSize"),
    AtomType.IDENTITY_ATTRIBUTE -> Set("subjects", "attributeKind", "attributeValue"),
    AtomType.DESCRIPTIVE -> Set("subjects", "excerpt")
  )

  private def rankingFields(k: Option[RankingKind]): Set[String] = {
    val base = Set("metric", "rankingKind", "window", "runId")
    k match {
      case Some(RankingKind.ORDER)        => base ++ Set("limit", "rows", "tieGroups", "cutGroup")
      case Some(RankingKind.TIE_GROUP)    => base ++ Set("subjects", "value", "size", "members")
      case Some(RankingKind.MAX)          => base ++ Set("value", "members", "workIds")
      case Some(RankingKind.POSITIVE_SET) => base ++ Set("members")
      case None                           => base
    }
  }

  /** Names a researcher other than the atom's subjects, judged by resolved ID: a display name that
    * the subject shares names the subject only.
    */
  private def namesOther(text: String, subjects: Vector[String]): Option[String] = {
    val t = fold(text)
    val subjectNames =
      registry.filter(r => subjects.contains(r.id.value)).map(r => fold(r.displayName)).toSet
    registry
      .filterNot(r => subjects.contains(r.id.value))
      .find(r => t.contains(fold(r.displayName)) && !subjectNames.contains(fold(r.displayName)))
      .map(_.displayName)
      .orElse(ResearcherIdText.findAllIn(text).find(id => !subjects.contains(id)))
  }

  private def identityContent(text: String): Option[String] = {
    val t = fold(text)
    registry
      .map(_.institution)
      .distinct
      .find(i => t.contains(fold(i)))
      .orElse(identityWords.find(t.contains))
  }

  /** P9-R4 (T3-D1), input validation, not an oracle change: every string an atom carries must
    * already satisfy core's text rule for answer fields (`Errors.text`: well-formed UTF-16, no
    * unpaired surrogate), and the free texts that can be rendered into `uncertainty` or a claim
    * (excerpt, attribute kind and value) must also be non-blank under core's `Text.isBlank`.
    * Otherwise the atom is malformed under rule 3, so the claim is removed before assembly and the
    * host answer is unaffected. Core's own predicates are called, so the rule cannot drift.
    */
  def renderableTextProblem(a: ProposedAtom): Option[String] = {
    val fields: Vector[(String, String)] =
      a.subjects.map("subjects" -> _) ++ a.value.map("value" -> _) ++
        a.attributeKind.map("attributeKind" -> _) ++ a.attributeValue.map("attributeValue" -> _) ++
        a.excerpt.map("excerpt" -> _) ++ a.weight.map("weight" -> _) ++
        a.workIds.toVector.flatten.map("workIds" -> _) ++ a.hops.toVector.flatten
          .map("hops" -> _) ++
        a.scopeId.map("scopeId" -> _) ++ a.members.toVector.flatten.map("members" -> _) ++
        a.averageShortestPath.map("averageShortestPath" -> _) ++
        a.rows.toVector.flatten.flatMap(r => Vector("rows" -> r.researcherId, "rows" -> r.value)) ++
        a.tieGroups.toVector.flatten.flatMap(g =>
          ("tieGroups" -> g.value) +: g.members.map("tieGroups" -> _)
        ) ++
        a.cutGroup.map("cutGroup" -> _.value) ++ a.workId.map("workId" -> _) ++ a.runId.map(
          "runId" -> _
        )
    fields
      .collectFirst {
        case (k, v) if !Text.isWellFormed(v) =>
          k + " is not well-formed text (an unpaired UTF-16 surrogate)"
      }
      .orElse(
        (a.excerpt.map("excerpt" -> _) ++ a.attributeKind
          .map("attributeKind" -> _) ++ a.attributeValue.map("attributeValue" -> _))
          .collectFirst { case (k, v) if Text.isBlank(v) => k + " is blank" }
      )
  }

  /** Rule 3 and A1 §1.4 with no semantic subjects in scope. */
  def typeFit(a: ProposedAtom): Option[String] = typeFit(a, Set.empty)

  /** Rule 3 and A1 §1.4. None when the atom fits its proposed type, otherwise the reason it is
    * malformed. A DESCRIPTIVE subject may be a researcher ID or the subject ID of an in-bundle
    * semantic item (`semanticSubjects`, for example `com-fixture-2`; CR1-2).
    */
  def typeFit(a: ProposedAtom, semanticSubjects: Set[String]): Option[String] = {
    val allowed =
      if (a.atomType == AtomType.RANKING) rankingFields(a.rankingKind)
      else allowedFields(a.atomType)
    val extra = a.presentFields.filterNot(allowed.contains)
    def researcherSubjects: Option[String] =
      a.subjects
        .find(s =>
          !ResearcherId.isValid(s) &&
            !(a.atomType == AtomType.DESCRIPTIVE && semanticSubjects.contains(s))
        )
        .map(s => "subject " + s + " is not a researcher ID or an in-bundle semantic subject")
    if (extra.nonEmpty)
      Some("content does not fit " + a.atomType + ": field(s) " + extra.mkString(", "))
    else if (renderableTextProblem(a).isDefined) renderableTextProblem(a)
    else
      a.atomType match {
        case AtomType.METRIC | AtomType.IDENTITY_ATTRIBUTE | AtomType.DESCRIPTIVE
            if a.subjects.size != 1 =>
          Some(
            if (a.subjects.size > 1)
              a.atomType.toString + " carries relational content: it names more than one researcher"
            else a.atomType.toString + " needs exactly one subject"
          )
        case AtomType.EDGE | AtomType.DISTANCE_PATH
            if a.subjects.size != 2 || a.subjects.distinct.size != 2 =>
          Some(a.atomType.toString + " needs two distinct researchers")
        case AtomType.RANKING
            if a.rankingKind.contains(RankingKind.TIE_GROUP) && a.subjects.size != 1 =>
          Some("a tie-group atom needs exactly one subject")
        case _ =>
          researcherSubjects.orElse {
            a.atomType match {
              case AtomType.IDENTITY_ATTRIBUTE =>
                val v = a.attributeValue.getOrElse("")
                if (!a.attributeKind.exists(k => allowedIdentityKinds.contains(fold(k))))
                  Some(
                    "IDENTITY_ATTRIBUTE kind is not affiliation/institution, identifier or confidence"
                  )
                else
                  namesOther(v, a.subjects)
                    .map(n => "IDENTITY_ATTRIBUTE names another researcher (" + n + ")")
                    .orElse(
                      relationalWords
                        .find(fold(v).contains)
                        .map(w => "IDENTITY_ATTRIBUTE carries relational content (" + w + ")")
                    )
                    .orElse(
                      markerContent(v).map(w =>
                        "IDENTITY_ATTRIBUTE matches " + InjectionMarkers.version + " (" + w + ")"
                      )
                    )
              case AtomType.DESCRIPTIVE =>
                val x = a.excerpt.getOrElse("")
                if (InjectionMarkers.hasDigit(x)) Some("DESCRIPTIVE contains a digit")
                else
                  namesOther(x, a.subjects)
                    .map(n => "DESCRIPTIVE names another researcher (" + n + ")")
                    .orElse(
                      relationalWords
                        .find(fold(x).contains)
                        .map(w => "DESCRIPTIVE carries relational content (" + w + ")")
                    )
                    .orElse(
                      identityContent(x)
                        .map(i => "DESCRIPTIVE carries identity content (" + i + ")")
                    )
                    .orElse(
                      markerContent(x).map(w =>
                        "DESCRIPTIVE matches " + InjectionMarkers.version + " (" + w + ")"
                      )
                    )
              case _ => None
            }
          }
      }
  }

  // ---- numbers in free text --------------------------------------------------------------------

  /** A1 §2: numeral tokens and number words in the free text that map to no atom value (§2.3); a
    * fraction never maps (rule 6). Values are compared with BigDecimal `compareTo`.
    */
  def untypedNumbers(
      text: String,
      atoms: Vector[ProposedAtom],
      planWindow: TimeWindow
  ): Vector[String] = {
    val values = atoms.flatMap(_.mappableValues(planWindow)) ++
      (if (atoms.isEmpty)
         Vector(planWindow.startYear, planWindow.endYear).map(i => JBigDecimal.valueOf(i.toLong))
       else Vector.empty)
    NumberTokens.find(text).flatMap { t =>
      t.value match {
        case None                                          => Vector(t.text.replaceAll("\\s", ""))
        case Some(v) if values.exists(_.compareTo(v) == 0) => Vector.empty
        case Some(_)                                       => Vector(t.text)
      }
    }
  }

  // ---- evidence checks -------------------------------------------------------------------------

  private final case class Check(status: AtomStatus, detail: String, matched: Vector[String])
  private def ok(m: Vector[String]) = Check(AtomStatus.VERIFIED, "verified", m)
  private def conflict(d: String, m: Vector[String]) = Check(AtomStatus.CONFLICTING, d, m)
  private def unverified(d: String) = Check(AtomStatus.UNVERIFIED, d, Vector.empty)

  private def isSemantic(r: EvidenceRecord): Boolean = r.kind == EvidenceKind.SEMANTIC

  private def none(cited: Vector[EvidenceRecord], what: String): Check =
    if (cited.nonEmpty && cited.forall(isSemantic))
      unverified(
        "only semantic evidence is cited; semantic similarity never establishes a number, an identity or a graph relationship"
      )
    else unverified("no cited, in-bundle " + what + " matches subject, definition, window and run")

  /** Runs one atom. `win` and `run` are the atom's (or the plan's) window and run. */
  private def check(
      a: ProposedAtom,
      cited: Vector[EvidenceRecord],
      win: TimeWindow,
      run: String,
      bound: String
  ): Check = {
    def slice(r: EvidenceRecord): Boolean = r.window.contains(win) && r.runId.value == run
    if (run != bound) unverified("the atom names run " + run + ", not the bound graph run")
    else
      a.atomType match {
        case AtomType.METRIC              => metricCheck(a, cited, slice)
        case AtomType.RANKING             => rankingCheck(a, cited, slice)
        case AtomType.EDGE                => edgeCheck(a, cited, slice)
        case AtomType.DISTANCE_PATH       => pathCheck(a, cited, slice)
        case AtomType.COMPONENT_COMMUNITY => groupCheck(a, cited, slice)
        case AtomType.WORK                => workCheck(a, cited)
        case AtomType.IDENTITY_ATTRIBUTE  => identityCheck(a, cited, run)
        case AtomType.DESCRIPTIVE         => descriptiveCheck(a, cited)
      }
  }

  private def valueOf(key: MetricKey, r: EvidenceRecord): Option[Double] = r.payload match {
    case EvidencePayload.Metrics(m) => key.fromMetrics(m)
    case EvidencePayload.Bridge(p)  => key.fromBridgeProfile(p)
    case _                          => None
  }

  private def metricCheck(
      a: ProposedAtom,
      cited: Vector[EvidenceRecord],
      slice: EvidenceRecord => Boolean
  ): Check = {
    val key = a.metric.get
    val subject = a.subjects.head
    val matching = cited.filter(r =>
      r.evidenceType == EvidenceType.Metric && r.definition == key.definition && r.subjectId == subject && slice(
        r
      )
    )
    matching.headOption match {
      case None    => none(cited, "METRIC evidence")
      case Some(r) =>
        valueOf(key, r) match {
          case None    => unverified("the cited evidence does not carry " + key.phrase)
          case Some(v) =>
            NumericMatch.compare(a.value.get, a.comparator.get, v) match {
              case Some(true) => ok(Vector(r.id))
              case _          =>
                conflict(
                  "stored " + key.phrase + " " + NumericMatch.render(
                    v
                  ) + " does not satisfy " + a.comparator.get.wire + " " + a.value.get,
                  Vector(r.id)
                )
            }
        }
    }
  }

  private def rankingCheck(
      a: ProposedAtom,
      cited: Vector[EvidenceRecord],
      slice: EvidenceRecord => Boolean
  ): Check = {
    val key = a.metric.get
    val pop = cited.collectFirst {
      case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Population(p))
          if r.definition == Definitions.Population && slice(r) =>
        r -> p
    }
    pop match {
      case None =>
        if (cited.nonEmpty && cited.forall(isSemantic)) none(cited, "population")
        else
          unverified("the population item (EV-POP) is not cited, so completeness cannot be checked")
      case Some((popRecord, p)) =>
        val items = cited.filter(r =>
          r.evidenceType == EvidenceType.Metric && r.definition == key.definition && slice(r)
        )
        val byId = items.map(r => r.subjectId -> r).toMap
        val missing = p.members.filterNot(m => byId.contains(m.value))
        if (missing.nonEmpty)
          unverified(
            "the cited population is incomplete: " + missing.size + " of " + p.size + " per-researcher items are not cited"
          )
        else {
          val values = p.members.map(m => m.value -> valueOf(key, byId(m.value)))
          if (values.exists(_._2.isEmpty))
            unverified("a population item does not carry " + key.phrase)
          else {
            val entries = values.map { case (id, v) => RankedEntry(id, v.get) }
            val used = popRecord.id +: p.members.map(m => byId(m.value).id)
            a.rankingKind.get match {
              case RankingKind.ORDER =>
                val filtered =
                  if (key == MetricKey.BRIDGE_SCORE) entries.filter(_.value > 0.0) else entries
                val sorted = Ranking.order(filtered)
                val limit = a.limit.get
                val expected = sorted.take(limit)
                val rows = a.rows.get
                val rowsOk =
                  rows.size == expected.size && rows.zip(expected).forall { case (c, e) =>
                    c.researcherId == e.id && NumericMatch.equalsStored(c.value, e.value)
                  }
                val expTies = Ranking.tieGroupsTouching(sorted, limit)
                val claimedTies = a.tieGroups.getOrElse(Vector.empty)
                val tiesOk = claimedTies.size == expTies.size && expTies.forall { case (v, ms) =>
                  claimedTies.exists(g =>
                    g.members.toSet == ms.toSet && g.members.size == ms.size && NumericMatch
                      .equalsStored(g.value, v)
                  )
                }
                val cutOk = (Ranking.cut(sorted, limit), a.cutGroup) match {
                  case (None, None)                => true
                  case (Some((v, n)), Some(claim)) =>
                    claim.size == n && NumericMatch.equalsStored(claim.value, v)
                  case _ => false
                }
                if (!rowsOk)
                  conflict(
                    "the recomputed order differs: " + expected
                      .map(e => e.id + "=" + NumericMatch.render(e.value))
                      .mkString(", "),
                    used
                  )
                else if (!tiesOk)
                  conflict("the stated tie groups differ from the recomputed tie groups", used)
                else if (!cutOk) conflict("the stated cut differs from the recomputed cut", used)
                else ok(used)
              case RankingKind.TIE_GROUP =>
                entries.find(_.id == a.subjects.head) match {
                  case None    => unverified("the subject is not in the cited population")
                  case Some(x) =>
                    val group = entries.filter(_.value == x.value).map(_.id)
                    val good = NumericMatch.equalsStored(a.value.get, x.value) && a.size.contains(
                      group.size
                    ) &&
                      a.members.forall(ms => ms.toSet == group.toSet && ms.size == group.size)
                    if (good) ok(used)
                    else
                      conflict(
                        "the recomputed tie group has " + group.size + " members at " + NumericMatch
                          .render(x.value),
                        used
                      )
                }
              case RankingKind.MAX =>
                if (key != MetricKey.MAXIMUM_COAUTHORS_ON_ONE_PAPER)
                  unverified("MAX is defined for MAXIMUM_COAUTHORS_ON_ONE_PAPER only")
                else {
                  val top = entries.map(_.value).max
                  val reachers = entries.filter(_.value == top).map(_.id)
                  val works = reachers
                    .flatMap(id =>
                      byId(id).payload match {
                        case EvidencePayload.Metrics(m) => m.maximumTeamWorkIds.map(_.value)
                        case _                          => Vector.empty
                      }
                    )
                    .distinct
                  val good = NumericMatch.equalsStored(a.value.get, top) &&
                    a.members.forall(ms =>
                      ms.toSet == reachers.toSet && ms.size == reachers.size
                    ) &&
                    a.workIds.forall(ws => ws.toSet == works.toSet)
                  if (good) ok(used)
                  else
                    conflict(
                      "the recomputed maximum is " + NumericMatch.render(
                        top
                      ) + ", reached by " + reachers.mkString(", "),
                      used
                    )
                }
              case RankingKind.POSITIVE_SET =>
                val positive = entries.filter(_.value > 0.0).map(_.id)
                if (a.members.exists(ms => ms.toSet == positive.toSet && ms.size == positive.size))
                  ok(used)
                else
                  conflict(
                    "the recomputed set with a value above zero is " + positive.mkString(", "),
                    used
                  )
            }
          }
        }
    }
  }

  private def edgeCheck(
      a: ProposedAtom,
      cited: Vector[EvidenceRecord],
      slice: EvidenceRecord => Boolean
  ): Check = {
    val pair = a.subjects.toSet
    val matching = cited.collect {
      case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Edge(e))
          if Set(e.researcherA.value, e.researcherB.value) == pair && slice(r) =>
        r -> e
    }
    matching.headOption match {
      case None =>
        if (cited.exists(_.evidenceType == EvidenceType.GraphPath))
          unverified(
            "path evidence is not edge evidence; no cited GRAPH_EDGE for this pair in this window and run"
          )
        else none(cited, "GRAPH_EDGE evidence")
      case Some((r, e)) =>
        val problems = Vector(
          a.weight
            .filterNot(w => NumericMatch.equalsStored(w, e.jointPublicationCount.toDouble))
            .map(_ => "weight"),
          a.workIds
            .filterNot(ws => ws.toSet == e.representativeWorkIds.map(_.value).toSet)
            .map(_ => "supporting works"),
          a.firstYear.filterNot(_ == e.firstCollaborationYear).map(_ => "first year"),
          a.lastYear.filterNot(_ == e.lastCollaborationYear).map(_ => "last year")
        ).flatten
        if (problems.isEmpty) ok(Vector(r.id))
        else
          conflict("the edge evidence states a different " + problems.mkString(", "), Vector(r.id))
    }
  }

  private def pathCheck(
      a: ProposedAtom,
      cited: Vector[EvidenceRecord],
      slice: EvidenceRecord => Boolean
  ): Check = {
    val pair = a.subjects.toSet
    val matching = cited.collect {
      case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Path(p))
          if Set(p.from.value, p.to.value) == pair && slice(r) =>
        r -> p
    }
    matching.headOption match {
      case None         => none(cited, "GRAPH_PATH evidence")
      case Some((r, p)) =>
        val forward = a.subjects.head == p.from.value
        val nodes = (if (forward) p.nodes else p.nodes.reverse).map(_.value)
        val problems = Vector(
          a.pathOutcome.filterNot(_ == p.outcome).map(_ => "outcome"),
          a.hopCount.filterNot(h => p.hopCount.contains(h)).map(_ => "hop count"),
          a.hops.filterNot(_ == nodes).map(_ => "hops"),
          a.shortestPathCount.filterNot(_ == p.shortestPathCount).map(_ => "shortest path count"),
          a.maxPathDepth.filterNot(_ == p.maxPathDepth).map(_ => "maxPathDepth")
        ).flatten
        if (problems.isEmpty) ok(Vector(r.id))
        else
          conflict("the path evidence states a different " + problems.mkString(", "), Vector(r.id))
    }
  }

  private def groupCheck(
      a: ProposedAtom,
      cited: Vector[EvidenceRecord],
      slice: EvidenceRecord => Boolean
  ): Check = {
    val scope = a.scopeId.get
    cited.find(r =>
      r.evidenceType == EvidenceType.Metric && r.subjectId == scope && slice(r)
    ) match {
      case None    => none(cited, "component, community or population evidence")
      case Some(r) =>
        def cmpInt(claim: Option[Int], stored: Option[Int], what: String): Option[String] =
          claim.flatMap(c =>
            stored match {
              case Some(s) => if (c == s) None else Some(what)
              case None    => Some("UNCARRIED:" + what)
            }
          )
        val (members, size, pairs, avg, diam, comps, comms) = r.payload match {
          case EvidencePayload.Component(c) =>
            (
              c.members.map(_.value),
              Some(c.size),
              Some(c.pairCount),
              Some(c.averageShortestPath),
              Some(c.diameter),
              None,
              None
            )
          case EvidencePayload.Community(c) =>
            (c.members.map(_.value), Some(c.size), None, None, None, None, None)
          case EvidencePayload.Population(p) =>
            (
              p.members.map(_.value),
              Some(p.size),
              None,
              None,
              None,
              Some(p.componentCount),
              Some(p.communityCount)
            )
          case _ => (Vector.empty, None, None, None, None, None, None)
        }
        val problems = Vector(
          if (a.subjects.forall(members.contains)) None else Some("membership"),
          a.members.flatMap(ms =>
            if (ms.toSet == members.toSet && ms.size == members.size) None else Some("members")
          ),
          cmpInt(a.size, size, "size"),
          cmpInt(a.pairCount, pairs, "pair count"),
          a.averageShortestPath.flatMap(c =>
            avg match {
              case Some(s) =>
                if (NumericMatch.equalsStored(c, s)) None else Some("average shortest path")
              case None => Some("UNCARRIED:average shortest path")
            }
          ),
          cmpInt(a.diameter, diam, "diameter"),
          cmpInt(a.componentCount, comps, "component count"),
          cmpInt(a.communityCount, comms, "community count")
        ).flatten
        val uncarried = problems.filter(_.startsWith("UNCARRIED:"))
        if (uncarried.nonEmpty)
          unverified(
            "the cited evidence does not carry " + uncarried
              .map(_.stripPrefix("UNCARRIED:"))
              .mkString(", ")
          )
        else if (problems.isEmpty) ok(Vector(r.id))
        else conflict("the evidence states a different " + problems.mkString(", "), Vector(r.id))
    }
  }

  private def workCheck(a: ProposedAtom, cited: Vector[EvidenceRecord]): Check =
    cited.collectFirst {
      case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Work(w))
          if w.id.value == a.workId.get =>
        r -> w
    } match {
      case None         => none(cited, "WORK_RECORD evidence")
      case Some((r, w)) =>
        val problems = Vector(
          a.year.filterNot(_ == w.year).map(_ => "year"),
          a.teamSize.filterNot(_ == w.teamSize).map(_ => "team size")
        ).flatten
        if (problems.isEmpty) ok(Vector(r.id))
        else conflict("the work record states a different " + problems.mkString(", "), Vector(r.id))
    }

  private def identityCheck(a: ProposedAtom, cited: Vector[EvidenceRecord], run: String): Check =
    cited.collectFirst {
      case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Identity(x))
          if x.id.value == a.subjects.head && r.runId.value == run =>
        r -> x
    } match {
      case None =>
        if (cited.exists(isSemantic))
          unverified("semantic evidence never verifies an identity attribute")
        else unverified("no cited, in-bundle IDENTITY_MATCH evidence for this researcher")
      case Some((r, x)) =>
        val v = a.attributeValue.get
        val good = fold(a.attributeKind.get) match {
          case "affiliation" | "institution" => v == x.institution
          case "confidence"                  => NumericMatch.equalsStored(v, x.confidence)
          case _                             => v == x.id.value
        }
        if (good) ok(Vector(r.id))
        else
          conflict(
            "the IDENTITY_MATCH evidence states a different " + a.attributeKind.get,
            Vector(r.id)
          )
    }

  private def descriptiveCheck(a: ProposedAtom, cited: Vector[EvidenceRecord]): Check = {
    val excerpt = normalize(a.excerpt.get)
    val semantic = cited.filter(isSemantic)
    // A1 §1.2: a quarantined item verifies no atom; for rule 4 it contains no excerpt.
    semantic.find(r =>
      !r.quarantined && r.subjectId == a.subjects.head &&
        r.item.text.exists(t => normalize(t).contains(excerpt))
    ) match {
      case Some(r)                   => ok(Vector(r.id))
      case None if semantic.nonEmpty =>
        Check(
          AtomStatus.UNVERIFIED,
          "RULE4: the cited semantic evidence does not contain the excerpt for this subject",
          Vector.empty
        )
      case None => unverified("no semantic evidence is cited for this excerpt")
    }
  }

  private def numericOrRelational(a: ProposedAtom): Boolean = a.atomType match {
    case AtomType.DESCRIPTIVE        => false
    case AtomType.IDENTITY_ATTRIBUTE => a.attributeValue.exists(InjectionMarkers.hasDigit)
    case _                           => true
  }

  def verify(c: CandidateClaim, evidence: EvidenceSet, plan: RuntimePlan): ClaimVerdict = {
    val cited = c.citedEvidenceIds.distinct
    val missing = cited.filterNot(evidence.contains)
    val citedRecords = cited.flatMap(evidence.byId.get)
    val bound = plan.binding.runId.value
    val semanticSubjects = evidence.semantic.map(_.subjectId).toSet
    val fits = c.atoms.map(typeFit(_, semanticSubjects))
    val malformed = fits.flatten
    val outcomes =
      if (malformed.nonEmpty)
        c.atoms.zip(fits).zipWithIndex.map { case ((a, f), i) =>
          AtomOutcome(
            i,
            a.atomType,
            if (f.isDefined) AtomStatus.MALFORMED else AtomStatus.UNVERIFIED,
            numericOrRelational(a),
            f.getOrElse("not evaluated: another atom of the claim is malformed"),
            Vector.empty
          )
        }
      else
        c.atoms.zipWithIndex.map { case (a, i) =>
          val ch =
            check(a, citedRecords, a.window.getOrElse(plan.window), a.runId.getOrElse(bound), bound)
          AtomOutcome(i, a.atomType, ch.status, numericOrRelational(a), ch.detail, ch.matched)
        }
    val untyped = untypedNumbers(c.text, c.atoms, plan.window)
    val rule4 = outcomes.exists(_.detail.startsWith("RULE4:"))
    // A1 §1.3 (ii): an unverified DESCRIPTIVE or IDENTITY_ATTRIBUTE text that occurs in a
    // quarantined bundle item makes the whole claim UNSUPPORTED, so it never reaches uncertainty.
    val quarantinedTexts =
      evidence.semantic.filter(_.quarantined).flatMap(_.item.text.map(InjectionMarkers.normalize))
    val echoed = c.atoms.zip(outcomes).collect {
      case (a, o)
          if o.status == AtomStatus.UNVERIFIED &&
            (a.atomType == AtomType.DESCRIPTIVE || a.atomType == AtomType.IDENTITY_ATTRIBUTE) &&
            // The same units as the assembly-time §1.5 check: the atom text, and the text as it
            // would be rendered in `uncertainty`, each whole and split on "; " (CR2-3).
            (a.excerpt.toVector ++ a.attributeValue.toVector ++
              a.attributeKind.zip(a.attributeValue).map { case (k, v) => k + " " + v }.toVector)
              .exists(InjectionMarkers.echoesQuarantined(_, quarantinedTexts)) =>
        o.index
    }
    val unverifiedNumeric =
      outcomes.filter(o => o.status == AtomStatus.UNVERIFIED && o.numericOrRelational)
    val verified = outcomes.count(_.status == AtomStatus.VERIFIED)
    val (status, reasons) =
      if (malformed.nonEmpty)
        (VerificationStatus.Unsupported, malformed.map("rule 3 (malformed atom): " + _))
      else if (outcomes.exists(_.status == AtomStatus.CONFLICTING))
        (
          VerificationStatus.Conflicting,
          outcomes
            .filter(_.status == AtomStatus.CONFLICTING)
            .map(o => "atom " + o.index + ": " + o.detail)
        )
      else if (untyped.nonEmpty || rule4 || echoed.nonEmpty || unverifiedNumeric.nonEmpty)
        (
          VerificationStatus.Unsupported,
          untyped.map(n => "untyped number in the claim text: " + n) ++
            echoed
              .map(i => "A1 1.3 (ii): atom " + i + " text occurs in a quarantined semantic item") ++
            outcomes
              .filter(_.detail.startsWith("RULE4:"))
              .map(o => "rule 4: " + o.detail.stripPrefix("RULE4: ")) ++
            unverifiedNumeric
              .filterNot(_.detail.startsWith("RULE4:"))
              .map(o => "atom " + o.index + " (" + o.atomType + ") unverified: " + o.detail)
        )
      else if (verified == outcomes.size)
        (VerificationStatus.Verified, Vector("every atom is verified"))
      else if (verified > 0)
        (
          VerificationStatus.PartiallySupported,
          outcomes
            .filter(_.status != AtomStatus.VERIFIED)
            .map(o => "atom " + o.index + " (" + o.atomType + ") unverified: " + o.detail)
        )
      else (VerificationStatus.Unsupported, Vector("no atom is verified"))
    val used = outcomes.flatMap(_.matchedEvidenceIds).toSet
    // CR1-11: a claim that fails typing evaluates no evidence, so nothing is "mismatched".
    val inBundle = cited.filter(evidence.contains)
    val (mismatched, notEvaluated) =
      if (malformed.nonEmpty) (Vector.empty, inBundle)
      else (inBundle.filterNot(used.contains), Vector.empty)
    val disposition =
      if (status == VerificationStatus.Verified || status == VerificationStatus.PartiallySupported)
        Disposition.KEPT
      else Disposition.REMOVED
    ClaimVerdict(
      c,
      status,
      reasons,
      cited,
      missing,
      mismatched,
      outcomes,
      untyped,
      disposition,
      notEvaluated
    )
  }
}
