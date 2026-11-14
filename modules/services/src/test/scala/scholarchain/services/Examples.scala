package scholarchain.services

import java.nio.charset.StandardCharsets

import scala.util.matching.Regex

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*
import scholarchain.services.common.J
import scholarchain.services.evidence.ExplainView

/** The live requests behind the R17 example files, and the structural compare (R17, S12, T7, T8,
  * U3, V2).
  */
object Examples {
  val files: Vector[String] = Vector(
    "query-request.json",
    "query-response-sync.json",
    "job-accepted.json",
    "job-status.json",
    "error.json",
    "evidence.json",
    "explain.json",
    "graph-node.json",
    "graph-neighbors.json",
    "ready.json"
  )

  def resource(name: String): String = {
    val in = getClass.getClassLoader.getResourceAsStream("p10-examples/" + name)
    require(in != null, "missing example " + name)
    try new String(in.readAllBytes(), StandardCharsets.UTF_8)
    finally in.close()
  }

  /** The request the query-request example holds; the sync response example answers it. */
  val request: String = J.render(
    J.obj(
      "question" -> J.str(TestData.Rq1f),
      "constraints" -> J.obj(
        "yearFrom" -> J.int(2015),
        "yearTo" -> J.int(2024),
        "topics" -> J.strs(Vector.empty),
        "institutions" -> J.strs(Vector.empty),
        "venues" -> J.strs(Vector.empty)
      ),
      "analysis" -> J.obj(
        "operations" -> J.strs(Vector("RESEARCHER_RANKING", "MAXIMUM_TEAM_SIZE"))
      ),
      "retrieval" -> J.obj(
        "graphLimit" -> J.int(3),
        "vectorLimit" -> J.int(30),
        "maxPathDepth" -> J.int(6),
        "templateIds" -> J.strs(Vector.empty)
      ),
      "output" -> J.obj(
        "includeEvidence" -> J.bool(false),
        "includeScores" -> J.bool(true),
        "includeUncertainty" -> J.bool(true)
      ),
      "execution" -> J.obj("mode" -> J.str("SYNCHRONOUS"))
    )
  )
  val asyncBody: String =
    TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS")))
  val weather: String = TestData.body("What is the weather today?")
  val evidenceId = "ev1:db945b605d872cdb661e66347b42fb64"
  val nodePath = "/v1/graph/nodes/scr1:00000000000000000000000000000001"
  val neighborsPath =
    "/v1/graph/nodes/scr1:00000000000000000000000000000001/neighbors?depth=2&limit=3"

  // ------------------------------------------------------------------------- structural compare

  val Timestamp: Regex = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z".r
  val QueryIdRe: Regex = "qry-[0-9A-Z]{26}".r
  val JobIdRe: Regex = "job-[0-9A-Z]{26}".r
  val Hex32: Regex = "[0-9a-f]{32}".r
  val RequestIdRe: Regex = "[A-Za-z0-9._-]{1,64}".r
  val BundleIdRe: Regex = "evb1:[0-9a-f]{32}".r
  val AnswerHashRe: Regex = "sha256:[0-9a-f]{64}".r
  val StatusUrlRe: Regex = "/v1/jobs/job-[0-9A-Z]{26}".r
  val ResultUrlRe: Regex = "/v1/jobs/job-[0-9A-Z]{26}/result".r
  val ExplainLinkRe: Regex = "/v1/explain/qry-[0-9A-Z]{26}".r

  /** T8/U3 dynamic leaves by key name: the value must match the pattern; it is not compared. */
  private val dynamicLeaf: Map[String, WireValue => Boolean] = {
    def s(r: Regex): WireValue => Boolean = {
      case WString(v) => r.matches(v)
      case _          => false
    }
    val ts = s(Timestamp)
    val nonNegative: WireValue => Boolean = {
      case WNumber(t) => t.matches("[0-9]{1,18}")
      case _          => false
    }
    Map(
      "createdAt" -> ts,
      "updatedAt" -> ts,
      "startedAt" -> ts,
      "completedAt" -> ts,
      "latencyMillis" -> nonNegative,
      "attempts" -> nonNegative,
      "jobId" -> s(JobIdRe),
      "traceId" -> s(Hex32),
      "originTraceId" -> s(Hex32),
      "requestId" -> s(RequestIdRe),
      "bundleId" -> s(BundleIdRe),
      "answerHash" -> s(AnswerHashRe),
      "statusUrl" -> s(StatusUrlRe),
      "resultUrl" -> {
        case WNull      => true
        case WString(v) => ResultUrlRe.matches(v)
        case _          => false
      },
      "explain" -> s(ExplainLinkRe)
    )
  }

  /** S12/T7/V2 dynamic array paths: length not compared; each element is checked by shape. */
  private val dynamicArrays: Map[String, WireValue => Boolean] = Map(
    "inBundleOfQueryIds" -> {
      case WString(v) => QueryIdRe.matches(v)
      case _          => false
    },
    "notServed" -> {
      case WString(v) => ExplainView.WithholdablePaths.contains(v)
      case _          => false
    }
  )

  private def typeOf(v: WireValue): String = v match {
    case WObject(_) => "object"
    case WArray(_)  => "array"
    case WString(_) => "string"
    case WNumber(_) => "number"
    case WBool(_)   => "boolean"
    case WNull      => "null"
  }

  /** Differences between an example and a live body. `ownQueryId` is the response's own query ID
    * (V2): every `qry-` string must equal it, except elements of `inBundleOfQueryIds` and
    * `details.queryId`, which only match the pattern.
    */
  def compare(example: WireValue, live: WireValue, ownQueryId: Option[String]): Vector[String] = {
    def qryOk(v: String, path: String, sample: String): Option[String] =
      if (!QueryIdRe.matches(v)) Some(path + ": " + v + " does not match qry-[0-9A-Z]{26}")
      else if (!QueryIdRe.matches(sample)) Some(path + ": example value is not a qry- ID")
      else if (path == "details.queryId") None
      else if (ownQueryId.exists(_ != v))
        Some(path + ": qry- value differs from the response query ID")
      else None

    def go(e: WireValue, l: WireValue, path: String, key: String): Vector[String] =
      (e, l) match {
        case _ if dynamicLeaf.contains(key) =>
          if (typeOf(e) != typeOf(l) && !(key == "resultUrl" && (e == WNull || l == WNull)))
            Vector(path + ": type " + typeOf(e) + " vs " + typeOf(l))
          else
            Vector(
              Option.when(!dynamicLeaf(key)(l))(path + ": live value fails its pattern"),
              Option.when(!dynamicLeaf(key)(e))(path + ": example value fails its pattern")
            ).flatten
        case (WObject(ef), WObject(lf)) =>
          val ek = ef.map(_._1)
          val lk = lf.map(_._1)
          if (ek.toSet != lk.toSet)
            Vector(
              path + ": keys differ: example-only " + (ek.toSet -- lk) + ", live-only " + (lk.toSet -- ek)
            )
          else
            ef.flatMap { case (k, ev) =>
              go(ev, lf.find(_._1 == k).get._2, if (path.isEmpty) k else path + "." + k, k)
            }
        case (WArray(ea), WArray(la)) if dynamicArrays.contains(key) =>
          val ok = dynamicArrays(key)
          (ea.zipWithIndex.collect {
            case (x, i) if !ok(x) => path + "[" + i + "]: example element shape"
          } ++
            la.zipWithIndex.collect {
              case (x, i) if !ok(x) => path + "[" + i + "]: live element shape"
            })
        case (WArray(ea), WArray(la)) =>
          if (ea.size != la.size) Vector(path + ": array length " + ea.size + " vs " + la.size)
          else
            ea.zip(la).zipWithIndex.flatMap { case ((x, y), i) =>
              go(x, y, path + "[" + i + "]", key)
            }
        case (WString(es), WString(ls)) if ls.startsWith("qry-") || es.startsWith("qry-") =>
          qryOk(ls, path, es).toVector
        case (WNumber(en), WNumber(ln)) =>
          if (BigDecimal(en) == BigDecimal(ln)) Vector.empty
          else Vector(path + ": " + en + " vs " + ln)
        case _ if typeOf(e) != typeOf(l) =>
          Vector(path + ": type " + typeOf(e) + " vs " + typeOf(l))
        case _ if e != l => Vector(path + ": value differs")
        case _           => Vector.empty
      }
    go(example, live, "", "")
  }

  /** True when no `...` placeholder appears anywhere in the example. */
  def hasPlaceholder(text: String): Boolean = text.contains("...") || text.contains("…")
}
