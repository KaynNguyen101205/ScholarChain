package scholarchain.rag.runtime

import java.util.Locale

import scholarchain.domain.*

/** The planner allowlist of parameterized retrieval templates. A template runs only with typed
  * parameters: a resolved researcher ID, a year, a run ID, a bound, a metric enum, or a key read
  * from a store. User text is never a template parameter.
  */
object PlanTemplates {
  val PopulationMetrics = "tpl-population-metrics-v1"
  val PopulationSummary = "tpl-population-summary-v1"
  val ResearcherMetrics = "tpl-researcher-metrics-v1"
  val WorkById = "tpl-work-by-id-v1"
  val IdentityById = "tpl-identity-by-id-v1"
  val DirectCoauthors = "tpl-direct-coauthors-v1"
  val ShortestPath = "tpl-shortest-path-v1"
  val ComponentSummary = "tpl-component-summary-v1"
  val BridgeProfile = "tpl-bridge-profile-v1"
  val CommunityMembership = "tpl-community-membership-v1"
  val SemanticResearcherProfile = "tpl-semantic-researcher-profile-v1"
  val SemanticCommunitySummary = "tpl-semantic-community-summary-v1"

  val allowlist: Vector[String] = Vector(
    PopulationMetrics,
    PopulationSummary,
    ResearcherMetrics,
    WorkById,
    IdentityById,
    DirectCoauthors,
    ShortestPath,
    ComponentSummary,
    BridgeProfile,
    CommunityMembership,
    SemanticResearcherProfile,
    SemanticCommunitySummary
  )

  def forKind(kind: QuestionKind, includeTeamSize: Boolean): Vector[String] = kind match {
    case QuestionKind.BREADTH_RANKING =>
      Vector(PopulationMetrics, IdentityById) ++ (if (includeTeamSize) Vector(WorkById)
                                                  else Vector.empty) :+ SemanticResearcherProfile
    case QuestionKind.PAIR_CONNECTIVITY =>
      Vector(
        ResearcherMetrics,
        IdentityById,
        DirectCoauthors,
        ShortestPath,
        ComponentSummary,
        SemanticResearcherProfile
      )
    case QuestionKind.POPULATION_CONNECTIVITY => Vector(PopulationSummary, ComponentSummary)
    case QuestionKind.BRIDGE_RANKING          =>
      Vector(
        PopulationMetrics,
        BridgeProfile,
        CommunityMembership,
        IdentityById,
        SemanticResearcherProfile,
        SemanticCommunitySummary
      )
  }
}

/** A typed template parameter. There is deliberately no free-text case. */
enum TemplateParam {
  case Researcher(id: ResearcherId)
  case Year(value: Int)
  case Run(id: RunId)
  case Bound(value: Int)
  case Metric(value: CollaborationMetric)
  case Work(id: WorkId)
  case StoreKey(value: String)

  def render: String = this match {
    case Researcher(id) => "researcher:" + id.value
    case Year(v)        => "year:" + v
    case Run(id)        => "run:" + id.value
    case Bound(v)       => "bound:" + v
    case Metric(m)      => "metric:" + m.wire
    case Work(id)       => "work:" + id.value
    case StoreKey(v)    => "store-key:" + v
  }
}

final case class TemplateCall(templateId: String, params: Vector[(String, TemplateParam)])

enum QuestionKind {
  case BREADTH_RANKING, PAIR_CONNECTIVITY, POPULATION_CONNECTIVITY, BRIDGE_RANKING
}

enum WindowSource {
  case QUESTION, REQUEST, DEFAULT
}

/** A name as a search input, never an identity. The optional qualifier is an institution name used
  * only for disambiguation against the identity registry.
  */
final case class NameQuery(name: String, institutionQualifier: Option[String])

/** A request to plan. The optional fields mirror the REST request's typed fields; Phase 10 maps
  * them. Every value is validated before any retrieval.
  */
final case class PlanRequest(
    queryId: String,
    question: String,
    limit: Option[Int] = None,
    vectorLimit: Option[Int] = None,
    maxPathDepth: Option[Int] = None,
    yearFrom: Option[Int] = None,
    yearTo: Option[Int] = None,
    requestedOperations: Vector[String] = Vector.empty,
    requestedTemplateIds: Vector[String] = Vector.empty
)

enum PlanErrorCode {
  case INVALID_QUERY_ID, UNSUPPORTED_QUESTION, INVALID_PARAMETER, CONFLICTING_PARAMETER,
    BOUND_VIOLATION, UNKNOWN_OPERATION, UNSUPPORTED_OPERATION, UNKNOWN_TEMPLATE,
    TEMPLATE_NOT_APPLICABLE
}

/** A typed plan rejection. Phase 10 maps it to HTTP 422, except an invalid query ID (400). */
final case class PlanError(code: PlanErrorCode, field: String, message: String) {
  def httpStatusHint: Int = if (code == PlanErrorCode.INVALID_QUERY_ID) 400 else 422
}

final case class RuntimePlan(
    core: QueryPlan,
    kind: QuestionKind,
    names: Vector[NameQuery],
    window: TimeWindow,
    windowSource: WindowSource,
    limit: Int,
    vectorLimit: Int,
    maxPathDepth: Int,
    includeTeamSize: Boolean,
    topicRequested: Boolean,
    binding: GraphBinding,
    templateIds: Vector[String]
) {
  def queryId: QueryId = core.queryId
  def operations: Vector[QueryOperation] = core.operations
  def has(op: QueryOperation): Boolean = core.operations.contains(op)
}

/** Deterministic, rule-based planner for the record 002 §7 question forms. It recognizes four
  * question shapes by full-match patterns; anything else is UNSUPPORTED_QUESTION. It never emits a
  * query language string.
  */
final class QueryPlanner(config: RuntimeConfig, fixture: RuntimeFixture) {
  import QueryOperation.*

  private val bounds = config.bounds

  /** Operations this planner can serve. Others are known to core but unsupported here. */
  val supportedOperations: Vector[QueryOperation] = Vector(
    ResearcherRanking,
    MaximumTeamSize,
    DirectCoauthors,
    ShortestPath,
    ComponentLookup,
    CommunityComparison,
    BridgeRanking,
    TopicFilter,
    SemanticExplanation
  )

  private val years = """(?: from (\d{4}) to (\d{4}))?"""
  private val Breadth =
    ("""(?i)which (?:(\S+) )?researchers have the broadest collaboration networks(?: in (.+?))?""" +
      years + """(,? and which researchers publish papers with the largest author teams)?\?""").r
  private val Population =
    ("""(?i)how connected are researchers through their coauthors""" + years + """\?""").r
  private val Pair =
    ("""(?i)how connected are (.+?) and (.+?) through their coauthors""" + years + """\?""").r
  private val Bridge =
    ("""(?i)which (?:(\S+) )?researchers connect otherwise separate collaboration communities""" + years + """\?""").r

  private val NamePattern = """[\p{L}][\p{L}\p{M} .'\-]{0,98}""".r
  private val TopicPattern = """[\p{L}][\p{L}\p{M} \-]{0,63}""".r
  private val Qualified = """(?i)(.+?) of (.+)""".r

  private val numberWords: Map[String, Int] = Map(
    "one" -> 1,
    "two" -> 2,
    "three" -> 3,
    "four" -> 4,
    "five" -> 5,
    "six" -> 6,
    "seven" -> 7,
    "eight" -> 8,
    "nine" -> 9,
    "ten" -> 10
  )

  private def err(code: PlanErrorCode, field: String, msg: String): Left[PlanError, Nothing] =
    Left(PlanError(code, field, msg))

  private def count(word: String): Either[PlanError, Int] = {
    val w = word.toLowerCase(Locale.ROOT)
    numberWords.get(w) match {
      case Some(n)                         => Right(n)
      case None if w.matches("[0-9]{1,4}") => Right(w.toInt)
      case None                            =>
        err(
          PlanErrorCode.INVALID_PARAMETER,
          "question.count",
          "the requested count is not a number"
        )
    }
  }

  private def name(raw: String, field: String): Either[PlanError, NameQuery] = {
    val (n, q) = raw match {
      case Qualified(a, b) => (a.trim, Some(b.trim))
      case other           => (other.trim, None)
    }
    if (!NamePattern.matches(n))
      err(
        PlanErrorCode.INVALID_PARAMETER,
        field,
        "a researcher name may hold letters, spaces, '.', ''' and '-' only"
      )
    else if (q.exists(x => !NamePattern.matches(x)))
      err(
        PlanErrorCode.INVALID_PARAMETER,
        field,
        "an institution qualifier may hold letters, spaces, '.', ''' and '-' only"
      )
    else Right(NameQuery(n, q))
  }

  private def optYears(a: String, b: String): Option[(Int, Int)] =
    if (a == null || b == null) None else Some(a.toInt -> b.toInt)

  private final case class Parsed(
      kind: QuestionKind,
      count: Option[Int],
      topic: Option[String],
      years: Option[(Int, Int)],
      names: Vector[NameQuery],
      team: Boolean
  )

  private def parse(question: String): Either[PlanError, Parsed] = question match {
    case Breadth(c, topic, y1, y2, team) =>
      for {
        n <- Option(c).fold[Either[PlanError, Option[Int]]](Right(None))(w => count(w).map(Some(_)))
        t <- Option(topic).map(_.trim) match {
          case Some(t) if !TopicPattern.matches(t) =>
            err(
              PlanErrorCode.INVALID_PARAMETER,
              "question.topic",
              "a topic may hold letters, spaces and '-' only"
            )
          case other => Right(other)
        }
      } yield Parsed(
        QuestionKind.BREADTH_RANKING,
        n,
        t,
        optYears(y1, y2),
        Vector.empty,
        team != null
      )
    case Population(y1, y2) =>
      Right(
        Parsed(
          QuestionKind.POPULATION_CONNECTIVITY,
          None,
          None,
          optYears(y1, y2),
          Vector.empty,
          false
        )
      )
    case Pair(a, b, y1, y2) =>
      for {
        n1 <- name(a, "question.names[0]")
        n2 <- name(b, "question.names[1]")
      } yield Parsed(
        QuestionKind.PAIR_CONNECTIVITY,
        None,
        None,
        optYears(y1, y2),
        Vector(n1, n2),
        false
      )
    case Bridge(c, y1, y2) =>
      Option(c)
        .fold[Either[PlanError, Option[Int]]](Right(None))(w => count(w).map(Some(_)))
        .map(n =>
          Parsed(QuestionKind.BRIDGE_RANKING, n, None, optYears(y1, y2), Vector.empty, false)
        )
    case _ =>
      err(
        PlanErrorCode.UNSUPPORTED_QUESTION,
        "question",
        "the question matches no planner rule; the fixture planner serves ranking, pair connectivity, population connectivity and bridge questions only"
      )
  }

  private def bounded(field: String, v: Int, lo: Int, hi: Int): Either[PlanError, Int] =
    if (v < lo || v > hi)
      err(
        PlanErrorCode.BOUND_VIOLATION,
        field,
        field + " must be between " + lo + " and " + hi + ", got " + v
      )
    else Right(v)

  private def merge(field: String, a: Option[Int], b: Option[Int]): Either[PlanError, Option[Int]] =
    (a, b) match {
      case (Some(x), Some(y)) if x != y =>
        err(
          PlanErrorCode.CONFLICTING_PARAMETER,
          field,
          "the question and the request state different values"
        )
      case _ => Right(a.orElse(b))
    }

  def operationsFor(p: QuestionKind, team: Boolean, topic: Boolean): Vector[QueryOperation] =
    p match {
      case QuestionKind.BREADTH_RANKING =>
        Vector(ResearcherRanking) ++ (if (team) Vector(MaximumTeamSize) else Vector.empty) ++
          (if (topic) Vector(TopicFilter) else Vector.empty) :+ SemanticExplanation
      case QuestionKind.PAIR_CONNECTIVITY =>
        Vector(DirectCoauthors, ShortestPath, ComponentLookup, SemanticExplanation)
      case QuestionKind.POPULATION_CONNECTIVITY => Vector(ComponentLookup)
      case QuestionKind.BRIDGE_RANKING          =>
        Vector(BridgeRanking, CommunityComparison, SemanticExplanation)
    }

  def plan(request: PlanRequest): Either[PlanError, RuntimePlan] = {
    val question = request.question.trim.replaceAll("\\s+", " ")
    for {
      queryId <- QueryId
        .parse(request.queryId)
        .left
        .map(e =>
          PlanError(PlanErrorCode.INVALID_QUERY_ID, "queryId", e.map(_.message).mkString("; "))
        )
      _ <-
        if (question.isEmpty || question.length > 500)
          err(
            PlanErrorCode.INVALID_PARAMETER,
            "question",
            "the question must hold 1 to 500 characters"
          )
        else Right(())
      parsed <- parse(question)
      limitOpt <- merge("limit", parsed.count, request.limit)
      limit <- bounded(
        "limit",
        limitOpt.getOrElse(bounds.limitDefault),
        bounds.limitMin,
        bounds.limitMax
      )
      vectorLimit <- bounded(
        "vectorLimit",
        request.vectorLimit.getOrElse(bounds.vectorLimitDefault),
        bounds.vectorLimitMin,
        bounds.vectorLimitMax
      )
      depth <- bounded(
        "maxPathDepth",
        request.maxPathDepth.getOrElse(bounds.maxPathDepthDefault),
        bounds.maxPathDepthMin,
        bounds.maxPathDepthMax
      )
      requestYears <- (request.yearFrom, request.yearTo) match {
        case (Some(a), Some(b)) => Right(Some(a -> b))
        case (None, None)       => Right(None)
        case _                  =>
          err(PlanErrorCode.INVALID_PARAMETER, "yearFrom", "yearFrom and yearTo go together")
      }
      _ <- (parsed.years, requestYears) match {
        case (Some(x), Some(y)) if x != y =>
          err(
            PlanErrorCode.CONFLICTING_PARAMETER,
            "window",
            "the question and the request state different windows"
          )
        case _ => Right(())
      }
      windowAndSource <- parsed.years
        .map(_ -> WindowSource.QUESTION)
        .orElse(requestYears.map(_ -> WindowSource.REQUEST)) match {
        case Some(((a, b), src)) =>
          TimeWindow
            .create(a, b)
            .left
            .map(e =>
              PlanError(PlanErrorCode.INVALID_PARAMETER, "window", e.map(_.message).mkString("; "))
            )
            .map(_ -> src)
        case None => Right(fixture.defaultWindow -> WindowSource.DEFAULT)
      }
      ops = operationsFor(parsed.kind, parsed.team, parsed.topic.isDefined)
      _ <- checkOperations(request.requestedOperations, ops)
      templates = PlanTemplates.forKind(parsed.kind, parsed.team)
      _ <- checkTemplates(request.requestedTemplateIds, templates)
      metric = parsed.kind match {
        case QuestionKind.BREADTH_RANKING => Some(CollaborationMetric.DistinctCoauthorCount)
        case QuestionKind.BRIDGE_RANKING  => Some(CollaborationMetric.BridgeScore)
        case _                            => None
      }
      provenance <- SourceRef
        .create(SourceType.UserQuery, FixtureName, queryId.value)
        .flatMap(src =>
          Provenance.create(
            FixtureName + "." + SyntheticFixtureLabel + ".query-planner",
            Vector(src),
            None,
            fixture.boundRun,
            Some(RuntimeVersions.plannerVersion),
            None,
            None,
            None
          )
        )
        .left
        .map(e => PlanError(PlanErrorCode.INVALID_PARAMETER, "provenance", e.mkString("; ")))
      core <- QueryPlan
        .create(
          queryId,
          ops,
          templates,
          parsed.names.map(_.name),
          Some(windowAndSource._1),
          parsed.topic.toVector,
          Vector.empty,
          Vector.empty,
          metric,
          Some(limit),
          provenance
        )
        .left
        .map(e => PlanError(PlanErrorCode.INVALID_PARAMETER, "plan", e.mkString("; ")))
    } yield RuntimePlan(
      core = core,
      kind = parsed.kind,
      names = parsed.names,
      window = windowAndSource._1,
      windowSource = windowAndSource._2,
      limit = limit,
      vectorLimit = vectorLimit,
      maxPathDepth = depth,
      includeTeamSize = parsed.team,
      topicRequested = parsed.topic.isDefined,
      binding = GraphBinding(fixture.boundRun, windowAndSource._1),
      templateIds = templates
    )
  }

  private def checkOperations(
      requested: Vector[String],
      ops: Vector[QueryOperation]
  ): Either[PlanError, Unit] =
    requested.foldLeft[Either[PlanError, Unit]](Right(())) { (acc, raw) =>
      acc.flatMap { _ =>
        QueryOperation.fromWire(raw) match {
          case None =>
            err(
              PlanErrorCode.UNKNOWN_OPERATION,
              "operations",
              "unknown operation; expected a QueryOperation wire value"
            )
          case Some(op) if !supportedOperations.contains(op) =>
            err(
              PlanErrorCode.UNSUPPORTED_OPERATION,
              "operations",
              op.wire + " is not supported by the fixture planner"
            )
          case Some(op) if !ops.contains(op) =>
            err(
              PlanErrorCode.UNSUPPORTED_OPERATION,
              "operations",
              op.wire + " does not apply to this question"
            )
          case Some(_) => Right(())
        }
      }
    }

  private def checkTemplates(
      requested: Vector[String],
      templates: Vector[String]
  ): Either[PlanError, Unit] =
    requested.foldLeft[Either[PlanError, Unit]](Right(())) { (acc, raw) =>
      acc.flatMap { _ =>
        if (!PlanTemplates.allowlist.contains(raw))
          err(
            PlanErrorCode.UNKNOWN_TEMPLATE,
            "templateIds",
            "template is not in the planner allowlist"
          )
        else if (!templates.contains(raw))
          err(
            PlanErrorCode.TEMPLATE_NOT_APPLICABLE,
            "templateIds",
            raw + " does not apply to this question"
          )
        else Right(())
      }
    }
}
