package scholarchain.services.query

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*
import scholarchain.rag.runtime.PlanRequest
import scholarchain.services.common.{ApiError, Hashes, J}

/** A transport-valid `p10-query-request-v1` (record 002 §5.1, §6.1, R7(d), R8). The transport
  * checks JSON types, sizes and the field allowlist only; P9 judges bounds, operations, templates
  * and question shape.
  */
final case class ValidQuery(
    question: String,
    yearFrom: Option[Int],
    yearTo: Option[Int],
    topics: Vector[String],
    institutions: Vector[String],
    venues: Vector[String],
    operations: Vector[String],
    graphLimit: Option[Int],
    vectorLimit: Option[Int],
    maxPathDepth: Option[Int],
    templateIds: Vector[String],
    includeEvidence: Boolean,
    includeScores: Boolean,
    includeUncertainty: Boolean,
    asynchronous: Boolean,
    unsupportedAnalysis: Vector[(String, WireValue)]
) {

  /** T1 step 4: the first known-but-unsupported field (§6.1), in a fixed order. */
  def firstUnsupported: Option[String] =
    Vector(
      Option.when(topics.nonEmpty)("constraints.topics"),
      Option.when(institutions.nonEmpty)("constraints.institutions"),
      Option.when(venues.nonEmpty)("constraints.venues")
    ).flatten.headOption
      .orElse(
        QueryRequest.unsupportedAnalysisOrder
          .find(k => unsupportedAnalysis.exists(_._1 == k))
          .map("analysis." + _)
      )
      .orElse(Option.when(!includeUncertainty)("output.includeUncertainty"))

  /** R7(d): the canonical validated request. Service-owned defaults are filled in, empty lists are
    * absent, and P9-owned fields appear only when given.
    */
  def canonical: WireValue = {
    def list(k: String, v: Vector[String]) = Option.when(v.nonEmpty)(k -> J.strs(v))
    def opt(k: String, v: Option[Int]) = v.map(i => k -> J.int(i))
    def section(k: String, fs: Vector[Option[(String, WireValue)]]) = {
      val present = fs.flatten
      Option.when(present.nonEmpty)(k -> J.objV(present))
    }
    J.canonical(
      J.objV(
        Vector(
          Some("question" -> J.str(question)),
          section(
            "constraints",
            Vector(
              opt("yearFrom", yearFrom),
              opt("yearTo", yearTo),
              list("topics", topics),
              list("institutions", institutions),
              list("venues", venues)
            )
          ),
          section(
            "analysis",
            list("operations", operations) +: unsupportedAnalysis.map(Some(_))
          ),
          section(
            "retrieval",
            Vector(
              opt("graphLimit", graphLimit),
              opt("vectorLimit", vectorLimit),
              opt("maxPathDepth", maxPathDepth),
              list("templateIds", templateIds)
            )
          ),
          Some(
            "output" -> J.obj(
              "includeEvidence" -> J.bool(includeEvidence),
              "includeScores" -> J.bool(includeScores),
              "includeUncertainty" -> J.bool(includeUncertainty)
            )
          ),
          Some(
            "execution" -> J.obj(
              "mode" -> J.str(if (asynchronous) "ASYNCHRONOUS" else "SYNCHRONOUS")
            )
          )
        ).flatten
      )
    )
  }

  def fingerprint: String = Hashes.sha256Hex(J.render(canonical))

  /** The mechanical mapping onto P9's PlanRequest (§5.1). */
  def planRequest(queryId: String): PlanRequest =
    PlanRequest(
      queryId = queryId,
      question = question,
      limit = graphLimit,
      vectorLimit = vectorLimit,
      maxPathDepth = maxPathDepth,
      yearFrom = yearFrom,
      yearTo = yearTo,
      requestedOperations = operations,
      requestedTemplateIds = templateIds
    )
}

object QueryRequest {
  val MaxDepth = 8
  val MaxArrayItems = 16
  val MaxArrayString = 128

  val topKeys: Vector[String] =
    Vector("question", "constraints", "analysis", "retrieval", "output", "execution")
  val constraintKeys: Vector[String] =
    Vector("yearFrom", "yearTo", "topics", "institutions", "venues")
  val unsupportedAnalysisOrder: Vector[String] = Vector(
    "rankingMetric",
    "includeTeamSize",
    "includeBridgeMetrics",
    "includeCommunities",
    "includePaths"
  )
  val analysisKeys: Vector[String] = "operations" +: unsupportedAnalysisOrder
  val retrievalKeys: Vector[String] =
    Vector("graphLimit", "vectorLimit", "maxPathDepth", "templateIds")
  val outputKeys: Vector[String] = Vector("includeEvidence", "includeScores", "includeUncertainty")
  val executionKeys: Vector[String] = Vector("mode")

  private val SafeKey = "[A-Za-z0-9_-]{1,64}".r

  private final class Invalid(val error: ApiError)
      extends RuntimeException(null, null, false, false)

  private def invalid(field: String): Nothing = throw new Invalid(ApiError.invalidRequest(field))

  private def path(parent: String, key: String): String = {
    val k = if (SafeKey.matches(key)) key else "(unprintable key)"
    if (parent.isEmpty) k else parent + "." + k
  }

  private def objectFields(
      v: WireValue,
      at: String,
      allowed: Vector[String]
  ): Map[String, WireValue] =
    v match {
      case WObject(fs) =>
        fs.find(f => !allowed.contains(f._1)).foreach { case (k, _) =>
          throw new Invalid(ApiError.unknownField(path(at, k)))
        }
        fs.toMap
      case _ => invalid(if (at.isEmpty) "$" else at)
    }

  /** Walks every object below `v` and rejects the first key outside the allowlist. */
  /** F3 / §6.1: unknown keys at any depth. Only the top level and the five sections define keys;
    * every other object (inside any field value, including the known-but-unsupported analysis
    * values, or inside an array) defines none, so any key in it is unknown. Arrays are walked with
    * `[i]` in the path. Runs before every type check and before the 422 of T1 step 4.
    */
  private def checkUnknown(v: WireValue): Unit = {
    def sectionKeys(k: String): Vector[String] = k match {
      case "constraints" => constraintKeys
      case "analysis"    => analysisKeys
      case "retrieval"   => retrievalKeys
      case "output"      => outputKeys
      case "execution"   => executionKeys
      case _             => Vector.empty
    }
    def walk(x: WireValue, at: String, allowed: Vector[String], top: Boolean): Unit = x match {
      case WObject(fs) =>
        fs.find(f => !allowed.contains(f._1)).foreach { case (k, _) =>
          throw new Invalid(ApiError.unknownField(path(at, k)))
        }
        fs.foreach { case (k, c) =>
          walk(c, path(at, k), if (top) sectionKeys(k) else Vector.empty, top = false)
        }
      case WArray(xs) =>
        xs.zipWithIndex.foreach { case (c, i) => walk(c, at + "[" + i + "]", Vector.empty, false) }
      case _ => ()
    }
    walk(v, "", topKeys, top = true)
  }

  /** F3: the transport type of each known-but-unsupported analysis field, checked before the 422:
    * `rankingMetric` is a string of 1-128 characters; the `include*` fields are booleans.
    */
  private def checkUnsupportedTypes(a: Map[String, WireValue]): Unit =
    unsupportedAnalysisOrder.foreach { k =>
      (k, a.get(k)) match {
        case (_, None)                                                            => ()
        case ("rankingMetric", Some(WString(s))) if s.nonEmpty && s.length <= 128 => ()
        case (_, Some(WBool(_))) if k != "rankingMetric"                          => ()
        case _ => invalid("analysis." + k)
      }
    }

  private def int32(v: WireValue, field: String): Int = v match {
    case WNumber(t) if t.matches("-?(0|[1-9][0-9]{0,9})") =>
      val l = t.toLong
      if (l < Int.MinValue || l > Int.MaxValue) invalid(field) else l.toInt
    case _ => invalid(field)
  }

  private def bool(v: WireValue, field: String): Boolean = v match {
    case WBool(b) => b
    case _        => invalid(field)
  }

  private def stringList(v: WireValue, field: String): Vector[String] = v match {
    case WArray(xs) if xs.size <= MaxArrayItems =>
      xs.map {
        case WString(s) if s.nonEmpty && s.length <= MaxArrayString => s
        case _                                                      => invalid(field)
      }
    case _ => invalid(field)
  }

  /** T1 step 2 (parse and schema). The byte bound and media type are checked by the caller. */
  def validate(text: String): Either[ApiError, ValidQuery] =
    try {
      if (J.nestingDepth(text) > MaxDepth) invalid("$")
      val root = J.parse(text).getOrElse(invalid("$"))
      root match {
        case WObject(_) => ()
        case _          => invalid("$")
      }
      checkUnknown(root)
      val top = objectFields(root, "", topKeys)
      val question = top.get("question") match {
        case Some(WString(s)) => s
        case _                => invalid("question")
      }
      val c = top.get("constraints").map(objectFields(_, "constraints", constraintKeys))
      val a = top.get("analysis").map(objectFields(_, "analysis", analysisKeys))
      a.foreach(checkUnsupportedTypes)
      val r = top.get("retrieval").map(objectFields(_, "retrieval", retrievalKeys))
      val o = top.get("output").map(objectFields(_, "output", outputKeys))
      val e = top.get("execution").map(objectFields(_, "execution", executionKeys))
      def cInt(k: String) = c.flatMap(_.get(k)).map(int32(_, "constraints." + k))
      def cList(k: String) = c
        .flatMap(_.get(k))
        .map(stringList(_, "constraints." + k))
        .getOrElse(
          Vector.empty
        )
      def rInt(k: String) = r.flatMap(_.get(k)).map(int32(_, "retrieval." + k))
      def oBool(k: String, d: Boolean) =
        o.flatMap(_.get(k)).map(bool(_, "output." + k)).getOrElse(d)
      val mode = e.flatMap(_.get("mode")) match {
        case None                          => false
        case Some(WString("SYNCHRONOUS"))  => false
        case Some(WString("ASYNCHRONOUS")) => true
        case Some(_)                       => invalid("execution.mode")
      }
      Right(
        ValidQuery(
          question = question,
          yearFrom = cInt("yearFrom"),
          yearTo = cInt("yearTo"),
          topics = cList("topics"),
          institutions = cList("institutions"),
          venues = cList("venues"),
          operations = a
            .flatMap(_.get("operations"))
            .map(stringList(_, "analysis.operations"))
            .getOrElse(Vector.empty),
          graphLimit = rInt("graphLimit"),
          vectorLimit = rInt("vectorLimit"),
          maxPathDepth = rInt("maxPathDepth"),
          templateIds = r
            .flatMap(_.get("templateIds"))
            .map(stringList(_, "retrieval.templateIds"))
            .getOrElse(Vector.empty),
          includeEvidence = oBool("includeEvidence", false),
          includeScores = oBool("includeScores", true),
          includeUncertainty = oBool("includeUncertainty", true),
          asynchronous = mode,
          unsupportedAnalysis = a.toVector.flatMap(m =>
            unsupportedAnalysisOrder.flatMap(k => m.get(k).map(k -> J.canonical(_)))
          )
        )
      )
    } catch { case i: Invalid => Left(i.error) }

  /** `application/json`, optionally with `charset=utf-8` (any case). */
  def jsonMediaType(contentType: Option[String]): Boolean = contentType.exists { ct =>
    val parts = ct.split(";").map(_.trim.toLowerCase(java.util.Locale.ROOT)).toVector
    parts.headOption.contains("application/json") &&
    parts.drop(1).forall(p => p == "charset=utf-8" || p == "charset=\"utf-8\"")
  }

  val IdempotencyKeyRe: scala.util.matching.Regex = "[A-Za-z0-9._:-]{1,128}".r
}
