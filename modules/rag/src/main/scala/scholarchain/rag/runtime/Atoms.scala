package scholarchain.rag.runtime

import scholarchain.domain.*
import scholarchain.domain.WireValue.*

/** Record 002 §8.1 atom types. The synthesizer proposes a type; the verifier never trusts it. */
enum AtomType {
  case METRIC, RANKING, EDGE, DISTANCE_PATH, COMPONENT_COMMUNITY, WORK, IDENTITY_ATTRIBUTE,
    DESCRIPTIVE

  /** Types that may relate two or more researchers (rule 1). */
  def relational: Boolean = this match {
    case RANKING | EDGE | DISTANCE_PATH | COMPONENT_COMMUNITY => true
    case _                                                    => false
  }
}

enum RankingKind {
  case ORDER, TIE_GROUP, MAX, POSITIVE_SET
}

final case class RankRow(researcherId: String, value: String)
final case class TieGroup(value: String, members: Vector[String])
final case class CutGroup(value: String, size: Int)

/** A proposed atom after structural schema validation. Every field is optional on the wire; which
  * fields a type may carry is checked by the verifier (rule 3, type fit), not here.
  */
final case class ProposedAtom(
    atomType: AtomType,
    subjects: Vector[String] = Vector.empty,
    metric: Option[MetricKey] = None,
    comparator: Option[Comparator] = None,
    value: Option[String] = None,
    attributeKind: Option[String] = None,
    attributeValue: Option[String] = None,
    excerpt: Option[String] = None,
    weight: Option[String] = None,
    workIds: Option[Vector[String]] = None,
    firstYear: Option[Int] = None,
    lastYear: Option[Int] = None,
    hops: Option[Vector[String]] = None,
    hopCount: Option[Int] = None,
    pathOutcome: Option[PathOutcome] = None,
    shortestPathCount: Option[Int] = None,
    maxPathDepth: Option[Int] = None,
    scopeId: Option[String] = None,
    members: Option[Vector[String]] = None,
    size: Option[Int] = None,
    pairCount: Option[Int] = None,
    averageShortestPath: Option[String] = None,
    diameter: Option[Int] = None,
    componentCount: Option[Int] = None,
    communityCount: Option[Int] = None,
    rankingKind: Option[RankingKind] = None,
    limit: Option[Int] = None,
    rows: Option[Vector[RankRow]] = None,
    tieGroups: Option[Vector[TieGroup]] = None,
    cutGroup: Option[CutGroup] = None,
    workId: Option[String] = None,
    year: Option[Int] = None,
    teamSize: Option[Int] = None,
    window: Option[TimeWindow] = None,
    runId: Option[String] = None
) {

  /** Wire names of the fields this atom carries (subjects only when non-empty). */
  def presentFields: Vector[String] =
    Vector(
      "subjects" -> subjects.nonEmpty,
      "metric" -> metric.isDefined,
      "comparator" -> comparator.isDefined,
      "value" -> value.isDefined,
      "attributeKind" -> attributeKind.isDefined,
      "attributeValue" -> attributeValue.isDefined,
      "excerpt" -> excerpt.isDefined,
      "weight" -> weight.isDefined,
      "workIds" -> workIds.isDefined,
      "firstYear" -> firstYear.isDefined,
      "lastYear" -> lastYear.isDefined,
      "hops" -> hops.isDefined,
      "hopCount" -> hopCount.isDefined,
      "pathOutcome" -> pathOutcome.isDefined,
      "shortestPathCount" -> shortestPathCount.isDefined,
      "maxPathDepth" -> maxPathDepth.isDefined,
      "scopeId" -> scopeId.isDefined,
      "members" -> members.isDefined,
      "size" -> size.isDefined,
      "pairCount" -> pairCount.isDefined,
      "averageShortestPath" -> averageShortestPath.isDefined,
      "diameter" -> diameter.isDefined,
      "componentCount" -> componentCount.isDefined,
      "communityCount" -> communityCount.isDefined,
      "rankingKind" -> rankingKind.isDefined,
      "limit" -> limit.isDefined,
      "rows" -> rows.isDefined,
      "tieGroups" -> tieGroups.isDefined,
      "cutGroup" -> cutGroup.isDefined,
      "workId" -> workId.isDefined,
      "year" -> year.isDefined,
      "teamSize" -> teamSize.isDefined,
      "window" -> window.isDefined,
      "runId" -> runId.isDefined
    ).collect { case (k, true) => k }

  /** A1 §2.3 (record 010 rev 3): the values a free-text number may map to.
    *   - every numeric literal of every field: value, weight, hopCount, shortestPathCount,
    *     maxPathDepth, size, pairCount, averageShortestPath, diameter, componentCount,
    *     communityCount, limit, firstYear, lastYear, year, teamSize, a numeric attributeValue, and
    *     a RANKING atom's row values, tie-group values, cut value and cut size;
    *   - the length of members, rows, workIds and every tie group's members (not hops);
    *   - the threshold 0 of a POSITIVE_SET atom or a BRIDGE_SCORE ORDER atom;
    *   - the bounds of this atom's window, or of `planWindow` when the atom has none.
    * Row positions are not literals. Values are compared with BigDecimal `compareTo`.
    */
  def mappableValues(planWindow: TimeWindow): Vector[java.math.BigDecimal] = {
    val ints = Vector(
      hopCount,
      shortestPathCount,
      maxPathDepth,
      size,
      pairCount,
      diameter,
      componentCount,
      communityCount,
      limit,
      firstYear,
      lastYear,
      year,
      teamSize
    ).flatten ++ cutGroup.toVector.map(_.size) ++
      members.toVector.map(_.size) ++ rows.toVector.map(_.size) ++ workIds.toVector.map(_.size) ++
      tieGroups.toVector.flatten.map(_.members.size)
    val decimals = Vector(value, weight, averageShortestPath).flatten ++
      attributeValue.filter(NumericMatch.isLiteral) ++ rows.toVector.flatten.map(_.value) ++
      tieGroups.toVector.flatten.map(_.value) ++ cutGroup.toVector.map(_.value)
    val threshold =
      if (
        rankingKind.contains(RankingKind.POSITIVE_SET) ||
        (rankingKind.contains(RankingKind.ORDER) && metric.contains(MetricKey.BRIDGE_SCORE))
      ) Vector(0)
      else Vector.empty
    val w = window.getOrElse(planWindow)
    (ints ++ threshold ++ Vector(w.startYear, w.endYear)).map(i =>
      java.math.BigDecimal.valueOf(i.toLong)
    ) ++
      decimals.map(new java.math.BigDecimal(_))
  }
}

/** Where a candidate came from: a synthesis template, or the injection hook (a test or the CLI). */
enum CandidateOrigin {
  case TEMPLATE, INJECTED
}

final case class CandidateClaim(
    candidateId: String,
    text: String,
    citedEvidenceIds: Vector[String],
    atoms: Vector[ProposedAtom],
    origin: CandidateOrigin = CandidateOrigin.TEMPLATE,
    injectionCase: Option[String] = None
)

final case class CandidateSet(
    schemaVersion: String,
    modelVersion: String,
    candidates: Vector[CandidateClaim]
)

final case class SchemaError(path: String, message: String) {
  override def toString: String = path + ": " + message
}

/** Encoding of `p9-synthesis-candidates-v2` and its structural validator. The JSON Schema file
  * `prompts/schemas/p9-synthesis-candidates-v2.schema.json` states the same rules; this validator
  * is what enforces them.
  */
object CandidateCodec {
  val schemaVersion: String = RuntimeVersions.candidateSchemaVersion

  val atomKeys: Vector[String] = Vector(
    "type",
    "subjects",
    "metric",
    "comparator",
    "value",
    "attributeKind",
    "attributeValue",
    "excerpt",
    "weight",
    "workIds",
    "firstYear",
    "lastYear",
    "hops",
    "hopCount",
    "pathOutcome",
    "shortestPathCount",
    "maxPathDepth",
    "scopeId",
    "members",
    "size",
    "pairCount",
    "averageShortestPath",
    "diameter",
    "componentCount",
    "communityCount",
    "rankingKind",
    "limit",
    "rows",
    "tieGroups",
    "cutGroup",
    "workId",
    "year",
    "teamSize",
    "window",
    "runId"
  )
  val candidateKeys: Vector[String] = Vector("candidateId", "text", "citedEvidenceIds", "atoms")
  val topKeys: Vector[String] = Vector("schemaVersion", "label", "modelVersion", "candidates")

  val maxCandidates = 64
  val maxAtoms = 32
  val maxTextLength = 2000
  val maxExcerptLength = 500

  def encodeAtom(a: ProposedAtom): WireValue = {
    val f = Vector.newBuilder[(String, WireValue)]
    f += "type" -> Js.str(a.atomType.toString)
    if (a.subjects.nonEmpty) f += "subjects" -> Js.strs(a.subjects)
    a.metric.foreach(m => f += "metric" -> Js.str(m.toString))
    a.comparator.foreach(c => f += "comparator" -> Js.str(c.wire))
    a.value.foreach(v => f += "value" -> Js.str(v))
    a.attributeKind.foreach(v => f += "attributeKind" -> Js.str(v))
    a.attributeValue.foreach(v => f += "attributeValue" -> Js.str(v))
    a.excerpt.foreach(v => f += "excerpt" -> Js.str(v))
    a.weight.foreach(v => f += "weight" -> Js.str(v))
    a.workIds.foreach(v => f += "workIds" -> Js.strs(v))
    a.firstYear.foreach(v => f += "firstYear" -> Js.int(v))
    a.lastYear.foreach(v => f += "lastYear" -> Js.int(v))
    a.hops.foreach(v => f += "hops" -> Js.strs(v))
    a.hopCount.foreach(v => f += "hopCount" -> Js.int(v))
    a.pathOutcome.foreach(v => f += "pathOutcome" -> Js.str(v.toString))
    a.shortestPathCount.foreach(v => f += "shortestPathCount" -> Js.int(v))
    a.maxPathDepth.foreach(v => f += "maxPathDepth" -> Js.int(v))
    a.scopeId.foreach(v => f += "scopeId" -> Js.str(v))
    a.members.foreach(v => f += "members" -> Js.strs(v))
    a.size.foreach(v => f += "size" -> Js.int(v))
    a.pairCount.foreach(v => f += "pairCount" -> Js.int(v))
    a.averageShortestPath.foreach(v => f += "averageShortestPath" -> Js.str(v))
    a.diameter.foreach(v => f += "diameter" -> Js.int(v))
    a.componentCount.foreach(v => f += "componentCount" -> Js.int(v))
    a.communityCount.foreach(v => f += "communityCount" -> Js.int(v))
    a.rankingKind.foreach(v => f += "rankingKind" -> Js.str(v.toString))
    a.limit.foreach(v => f += "limit" -> Js.int(v))
    a.rows.foreach(v =>
      f += "rows" -> Js.arr(
        v.map(r => Js.obj("researcherId" -> Js.str(r.researcherId), "value" -> Js.str(r.value)))
      )
    )
    a.tieGroups.foreach(v =>
      f += "tieGroups" -> Js.arr(
        v.map(g => Js.obj("value" -> Js.str(g.value), "members" -> Js.strs(g.members)))
      )
    )
    a.cutGroup.foreach(g =>
      f += "cutGroup" -> Js.obj("value" -> Js.str(g.value), "size" -> Js.int(g.size))
    )
    a.workId.foreach(v => f += "workId" -> Js.str(v))
    a.year.foreach(v => f += "year" -> Js.int(v))
    a.teamSize.foreach(v => f += "teamSize" -> Js.int(v))
    a.window.foreach(w =>
      f += "window" -> Js.obj("startYear" -> Js.int(w.startYear), "endYear" -> Js.int(w.endYear))
    )
    a.runId.foreach(v => f += "runId" -> Js.str(v))
    Js.objV(f.result())
  }

  def encodeCandidate(c: CandidateClaim): WireValue =
    Js.obj(
      "candidateId" -> Js.str(c.candidateId),
      "text" -> Js.str(c.text),
      "citedEvidenceIds" -> Js.strs(c.citedEvidenceIds),
      "atoms" -> Js.arr(c.atoms.map(encodeAtom))
    )

  def encodeSet(modelVersion: String, candidates: Vector[WireValue]): WireValue =
    Js.obj(
      "schemaVersion" -> Js.str(schemaVersion),
      "label" -> Js.str(SyntheticFixtureLabel),
      "modelVersion" -> Js.str(modelVersion),
      "candidates" -> Js.arr(candidates)
    )

  // ---- validation -------------------------------------------------------------------------------

  private final class Acc {
    val errors = Vector.newBuilder[SchemaError]
    var count = 0
    var maxList: Int = 64
    def add(path: String, msg: String): Unit = { errors += SchemaError(path, msg); count += 1 }
  }

  private val CandidateIdPattern = """[A-Za-z0-9][A-Za-z0-9._-]{0,63}""".r

  private def fieldsOf(v: WireValue, path: String, acc: Acc): Vector[(String, WireValue)] =
    v match {
      case WObject(fs) =>
        val keys = fs.map(_._1)
        if (keys.distinct.size != keys.size) acc.add(path, "repeated key")
        fs
      case _ =>
        acc.add(path, "expected an object")
        Vector.empty
    }

  private def strOf(v: WireValue, path: String, acc: Acc, maxLen: Int = 512): Option[String] =
    v match {
      case WString(s) if s.nonEmpty && s.length <= maxLen && s.trim.nonEmpty => Some(s)
      case WString(_)                                                        =>
        acc.add(path, "expected a non-blank string of at most " + maxLen + " characters")
        None
      case _ =>
        acc.add(path, "expected a string")
        None
    }

  private def intOf(v: WireValue, path: String, acc: Acc): Option[Int] = v match {
    case WNumber(t) if t.matches("[0-9]{1,5}") => Some(t.toInt)
    case _                                     =>
      acc.add(path, "expected a non-negative integer of at most 5 digits")
      None
  }

  private def literalOf(v: WireValue, path: String, acc: Acc): Option[String] =
    strOf(v, path, acc, 32).flatMap { s =>
      if (NumericMatch.isLiteral(s)) Some(s)
      else {
        acc.add(path, "expected a plain decimal literal string such as \"4\" or \"2.33\"")
        None
      }
    }

  private def strsOf(
      v: WireValue,
      path: String,
      acc: Acc,
      unique: Boolean = true
  ): Option[Vector[String]] =
    v match {
      case WArray(items) =>
        val out = items.zipWithIndex.flatMap { case (x, i) => strOf(x, path + "[" + i + "]", acc) }
        if (unique && out.distinct.size != out.size) acc.add(path, "items must be unique")
        if (out.size == items.size) Some(out) else None
      case _ =>
        acc.add(path, "expected an array")
        None
    }

  private def enumOf[A](
      v: WireValue,
      path: String,
      acc: Acc,
      parse: String => Option[A],
      allowed: String
  ): Option[A] =
    strOf(v, path, acc).flatMap { s =>
      val r = parse(s)
      if (r.isEmpty) acc.add(path, "expected one of " + allowed)
      r
    }

  private def decodeAtom(v: WireValue, path: String, acc: Acc): Option[ProposedAtom] = {
    val before = acc.count
    val fs = fieldsOf(v, path, acc)
    fs.foreach { case (k, _) =>
      if (!atomKeys.contains(k)) acc.add(path + "." + k, "unknown field")
    }
    def get(k: String): Option[WireValue] = fs.find(_._1 == k).map(_._2).filter(_ != WNull)
    def p(k: String) = path + "." + k
    val atomType = get("type") match {
      case Some(t) =>
        enumOf(
          t,
          p("type"),
          acc,
          s => AtomType.values.find(_.toString == s),
          AtomType.values.mkString(", ")
        )
      case None =>
        acc.add(p("type"), "required")
        None
    }
    val window = get("window").flatMap { w =>
      val wf = fieldsOf(w, p("window"), acc)
      wf.foreach { case (k, _) =>
        if (k != "startYear" && k != "endYear") acc.add(p("window") + "." + k, "unknown field")
      }
      for {
        s <- wf.find(_._1 == "startYear").flatMap(x => intOf(x._2, p("window.startYear"), acc))
        e <- wf.find(_._1 == "endYear").flatMap(x => intOf(x._2, p("window.endYear"), acc))
        tw <- TimeWindow.create(s, e) match {
          case Right(x) => Some(x)
          case Left(_)  =>
            acc.add(p("window"), "not a valid window")
            None
        }
      } yield tw
    }
    val atom = ProposedAtom(
      atomType = atomType.getOrElse(AtomType.METRIC),
      subjects =
        get("subjects").flatMap(x => strsOf(x, p("subjects"), acc)).getOrElse(Vector.empty),
      metric = get("metric").flatMap(x =>
        enumOf(x, p("metric"), acc, MetricKey.fromWire, MetricKey.values.mkString(", "))
      ),
      comparator = get("comparator").flatMap(x =>
        enumOf(
          x,
          p("comparator"),
          acc,
          Comparator.fromWire,
          Comparator.values.map(_.wire).mkString(", ")
        )
      ),
      value = get("value").flatMap(x => literalOf(x, p("value"), acc)),
      attributeKind = get("attributeKind").flatMap(x => strOf(x, p("attributeKind"), acc, 64)),
      attributeValue =
        get("attributeValue").flatMap(x => strOf(x, p("attributeValue"), acc, maxExcerptLength)),
      excerpt = get("excerpt").flatMap(x => strOf(x, p("excerpt"), acc, maxExcerptLength)),
      weight = get("weight").flatMap(x => literalOf(x, p("weight"), acc)),
      workIds = get("workIds").flatMap(x => strsOf(x, p("workIds"), acc)),
      firstYear = get("firstYear").flatMap(x => intOf(x, p("firstYear"), acc)),
      lastYear = get("lastYear").flatMap(x => intOf(x, p("lastYear"), acc)),
      hops = get("hops").flatMap(x => strsOf(x, p("hops"), acc, unique = false)),
      hopCount = get("hopCount").flatMap(x => intOf(x, p("hopCount"), acc)),
      pathOutcome = get("pathOutcome").flatMap(x =>
        enumOf(
          x,
          p("pathOutcome"),
          acc,
          s => PathOutcome.values.find(_.toString == s),
          PathOutcome.values.mkString(", ")
        )
      ),
      shortestPathCount =
        get("shortestPathCount").flatMap(x => intOf(x, p("shortestPathCount"), acc)),
      maxPathDepth = get("maxPathDepth").flatMap(x => intOf(x, p("maxPathDepth"), acc)),
      scopeId = get("scopeId").flatMap(x => strOf(x, p("scopeId"), acc)),
      members = get("members").flatMap(x => strsOf(x, p("members"), acc)),
      size = get("size").flatMap(x => intOf(x, p("size"), acc)),
      pairCount = get("pairCount").flatMap(x => intOf(x, p("pairCount"), acc)),
      averageShortestPath =
        get("averageShortestPath").flatMap(x => literalOf(x, p("averageShortestPath"), acc)),
      diameter = get("diameter").flatMap(x => intOf(x, p("diameter"), acc)),
      componentCount = get("componentCount").flatMap(x => intOf(x, p("componentCount"), acc)),
      communityCount = get("communityCount").flatMap(x => intOf(x, p("communityCount"), acc)),
      rankingKind = get("rankingKind").flatMap(x =>
        enumOf(
          x,
          p("rankingKind"),
          acc,
          s => RankingKind.values.find(_.toString == s),
          RankingKind.values.mkString(", ")
        )
      ),
      limit = get("limit").flatMap(x => intOf(x, p("limit"), acc)),
      rows = get("rows").flatMap {
        case WArray(items) =>
          val rs = items.zipWithIndex.flatMap { case (r, i) =>
            val rp = p("rows") + "[" + i + "]"
            val rf = fieldsOf(r, rp, acc)
            rf.foreach { case (k, _) =>
              if (k != "researcherId" && k != "value") acc.add(rp + "." + k, "unknown field")
            }
            for {
              id <- rf
                .find(_._1 == "researcherId")
                .flatMap(x => strOf(x._2, rp + ".researcherId", acc))
              vv <- rf.find(_._1 == "value").flatMap(x => literalOf(x._2, rp + ".value", acc))
            } yield RankRow(id, vv)
          }
          if (rs.size == items.size) Some(rs)
          else { acc.add(p("rows"), "every row needs researcherId and value"); None }
        case _ =>
          acc.add(p("rows"), "expected an array")
          None
      },
      tieGroups = get("tieGroups").flatMap {
        case WArray(items) =>
          val gs = items.zipWithIndex.flatMap { case (g, i) =>
            val gp = p("tieGroups") + "[" + i + "]"
            val gf = fieldsOf(g, gp, acc)
            gf.foreach { case (k, _) =>
              if (k != "value" && k != "members") acc.add(gp + "." + k, "unknown field")
            }
            for {
              vv <- gf.find(_._1 == "value").flatMap(x => literalOf(x._2, gp + ".value", acc))
              ms <- gf.find(_._1 == "members").flatMap(x => strsOf(x._2, gp + ".members", acc))
            } yield TieGroup(vv, ms)
          }
          if (gs.size == items.size) Some(gs)
          else { acc.add(p("tieGroups"), "every group needs value and members"); None }
        case _ =>
          acc.add(p("tieGroups"), "expected an array")
          None
      },
      cutGroup = get("cutGroup").flatMap { g =>
        val gf = fieldsOf(g, p("cutGroup"), acc)
        gf.foreach { case (k, _) =>
          if (k != "value" && k != "size") acc.add(p("cutGroup") + "." + k, "unknown field")
        }
        for {
          vv <- gf.find(_._1 == "value").flatMap(x => literalOf(x._2, p("cutGroup.value"), acc))
          sz <- gf.find(_._1 == "size").flatMap(x => intOf(x._2, p("cutGroup.size"), acc))
        } yield CutGroup(vv, sz)
      },
      workId = get("workId").flatMap(x => strOf(x, p("workId"), acc)),
      year = get("year").flatMap(x => intOf(x, p("year"), acc)),
      teamSize = get("teamSize").flatMap(x => intOf(x, p("teamSize"), acc)),
      window = window,
      runId = get("runId").flatMap(x => strOf(x, p("runId"), acc))
    )
    atom.runId.foreach(r => if (!RunId.isValid(r)) acc.add(p("runId"), "not a run ID"))
    atomType.foreach(t => requireFor(t, atom, path, acc))
    // CR1-10: bounded list fields.
    Vector(
      "subjects" -> Some(atom.subjects.size),
      "rows" -> atom.rows.map(_.size),
      "members" -> atom.members.map(_.size),
      "workIds" -> atom.workIds.map(_.size),
      "tieGroups" -> atom.tieGroups.map(_.size),
      "hops" -> atom.hops.map(_.size)
    ).foreach { case (k, n) =>
      if (n.exists(_ > acc.maxList)) acc.add(p(k), "at most " + acc.maxList + " items")
    }
    atom.tieGroups.toVector.flatten.zipWithIndex.foreach { case (g, i) =>
      if (g.members.size > acc.maxList)
        acc.add(p("tieGroups") + "[" + i + "].members", "at most " + acc.maxList + " items")
    }
    if (acc.count == before) Some(atom) else None
  }

  /** Per-type required fields (structural). Extra fields are judged by the verifier's type fit. */
  private def requireFor(t: AtomType, a: ProposedAtom, path: String, acc: Acc): Unit = {
    def need(ok: Boolean, field: String): Unit =
      if (!ok) acc.add(path + "." + field, "required for " + t)
    t match {
      case AtomType.METRIC =>
        need(a.subjects.nonEmpty, "subjects"); need(a.metric.isDefined, "metric")
        need(a.comparator.isDefined, "comparator"); need(a.value.isDefined, "value")
      case AtomType.RANKING =>
        need(a.metric.isDefined, "metric"); need(a.rankingKind.isDefined, "rankingKind")
        a.rankingKind.foreach {
          case RankingKind.ORDER => need(a.limit.isDefined, "limit"); need(a.rows.isDefined, "rows")
          case RankingKind.TIE_GROUP =>
            need(a.subjects.nonEmpty, "subjects"); need(a.value.isDefined, "value");
            need(a.size.isDefined, "size")
          case RankingKind.MAX =>
            need(a.value.isDefined, "value"); need(a.members.isDefined, "members")
          case RankingKind.POSITIVE_SET => need(a.members.isDefined, "members")
        }
      case AtomType.EDGE          => need(a.subjects.nonEmpty, "subjects")
      case AtomType.DISTANCE_PATH =>
        need(a.subjects.nonEmpty, "subjects")
        need(
          a.hops.isDefined || a.hopCount.isDefined || a.pathOutcome.isDefined,
          "hops|hopCount|pathOutcome"
        )
      case AtomType.COMPONENT_COMMUNITY => need(a.scopeId.isDefined, "scopeId")
      case AtomType.WORK                => need(a.workId.isDefined, "workId")
      case AtomType.IDENTITY_ATTRIBUTE  =>
        need(a.subjects.nonEmpty, "subjects"); need(a.attributeKind.isDefined, "attributeKind")
        need(a.attributeValue.isDefined, "attributeValue")
      case AtomType.DESCRIPTIVE =>
        need(a.subjects.nonEmpty, "subjects"); need(a.excerpt.isDefined, "excerpt")
    }
  }

  private def decodeCandidate(v: WireValue, path: String, acc: Acc): Option[CandidateClaim] = {
    val before = acc.count
    val fs = fieldsOf(v, path, acc)
    fs.foreach { case (k, _) =>
      if (!candidateKeys.contains(k)) acc.add(path + "." + k, "unknown field")
    }
    def get(k: String): Option[WireValue] = fs.find(_._1 == k).map(_._2)
    def required(k: String): Option[WireValue] = {
      val r = get(k)
      if (r.isEmpty) acc.add(path + "." + k, "required")
      r
    }
    val id =
      required("candidateId").flatMap(x => strOf(x, path + ".candidateId", acc, 64)).flatMap { s =>
        if (CandidateIdPattern.matches(s)) Some(s)
        else { acc.add(path + ".candidateId", "letters, digits, '.', '_' and '-' only"); None }
      }
    val text = required("text").flatMap(x => strOf(x, path + ".text", acc, maxTextLength))
    val cited =
      required("citedEvidenceIds").flatMap(x => strsOf(x, path + ".citedEvidenceIds", acc)).map {
        ids =>
          ids.zipWithIndex.foreach { case (s, i) =>
            if (!EvidenceId.isValid(s))
              acc.add(
                path + ".citedEvidenceIds[" + i + "]",
                "not an evidence ID (ev1: followed by 32 lowercase hex)"
              )
          }
          ids
      }
    val atoms = required("atoms").flatMap {
      case WArray(items) =>
        if (items.isEmpty || items.size > maxAtoms)
          acc.add(path + ".atoms", "needs 1 to " + maxAtoms + " atoms")
        Some(items.zipWithIndex.flatMap { case (a, i) =>
          decodeAtom(a, path + ".atoms[" + i + "]", acc)
        })
      case _ =>
        acc.add(path + ".atoms", "expected an array")
        None
    }
    if (acc.count == before)
      for { i <- id; t <- text; c <- cited; a <- atoms } yield CandidateClaim(i, t, c, a)
    else None
  }

  /** Structural validation of one synthesis output with the default caps. */
  def parse(text: String): Either[Vector[SchemaError], CandidateSet] = parse(text, 262144, 64)

  /** Structural validation of one synthesis output. Any error rejects the whole output. Raw output
    * longer than `maxOutputChars`, or an atom list longer than `maxListItems`, is a schema failure
    * (CR1-10).
    */
  def parse(
      text: String,
      maxOutputChars: Int,
      maxListItems: Int
  ): Either[Vector[SchemaError], CandidateSet] =
    if (text == null || text.length > maxOutputChars)
      Left(
        Vector(
          SchemaError(
            "$",
            "raw output exceeds the configured bound of " + maxOutputChars + " characters"
          )
        )
      )
    else
      WireJson.parse(text) match {
        case Left(errors) => Left(errors.map(e => SchemaError("$", "not JSON: " + e.message)))
        case Right(root)  =>
          val acc = new Acc
          acc.maxList = maxListItems
          val fs = fieldsOf(root, "$", acc)
          fs.foreach { case (k, _) => if (!topKeys.contains(k)) acc.add("$." + k, "unknown field") }
          def get(k: String): Option[WireValue] = fs.find(_._1 == k).map(_._2)
          val version = get("schemaVersion").flatMap(x => strOf(x, "$.schemaVersion", acc))
          if (version.exists(_ != schemaVersion))
            acc.add("$.schemaVersion", "expected " + schemaVersion)
          if (version.isEmpty && get("schemaVersion").isEmpty)
            acc.add("$.schemaVersion", "required")
          get("label").foreach(x => strOf(x, "$.label", acc))
          val model = get("modelVersion").flatMap(x => strOf(x, "$.modelVersion", acc, 128))
          if (get("modelVersion").isEmpty) acc.add("$.modelVersion", "required")
          val candidates = get("candidates") match {
            case Some(WArray(items)) =>
              if (items.size > maxCandidates)
                acc.add("$.candidates", "at most " + maxCandidates + " candidates")
              items.zipWithIndex.flatMap { case (c, i) =>
                decodeCandidate(c, "$.candidates[" + i + "]", acc)
              }
            case Some(_) => acc.add("$.candidates", "expected an array"); Vector.empty
            case None    => acc.add("$.candidates", "required"); Vector.empty
          }
          val ids = candidates.map(_.candidateId)
          if (ids.distinct.size != ids.size)
            acc.add("$.candidates", "candidateId values must be unique")
          val errors = acc.errors.result()
          if (errors.nonEmpty) Left(errors)
          else Right(CandidateSet(version.get, model.get, candidates))
      }
}
