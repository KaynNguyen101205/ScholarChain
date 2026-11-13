package scholarchain.storage.common

import scholarchain.config.StorageConfig

/** The six logical object-storage zones. Code names a zone; the caller decides where it lives. */
enum LogicalZone(val wire: String) {
  case Raw extends LogicalZone("raw")
  case Curated extends LogicalZone("curated")
  case Graph extends LogicalZone("graph")
  case SemanticContext extends LogicalZone("semantic-context")
  case Reports extends LogicalZone("reports")
  case Logs extends LogicalZone("logs")
}

object LogicalZone {
  def parse(wire: String): Option[LogicalZone] = LogicalZone.values.find(_.wire == wire)
}

/** Storage-local path rules shared by zone prefixes, artifact names and object keys. They are a
  * safety check of this module, not a restatement of any service's naming rules.
  *
  * A segment starts with an ASCII letter or digit and continues with letters, digits, `.`, `_`, `=`
  * or `-`; `.` and `..` are never segments. A relative path is one or more segments joined by `/`,
  * with no leading or trailing `/` and at most 512 characters.
  */
object PathRules {

  val MaxPathLength = 512

  def segmentProblem(segment: String): Option[String] = {
    def lead(c: Char) = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
    def rest(c: Char) = lead(c) || c == '.' || c == '_' || c == '=' || c == '-'
    if (segment == null) Some("a path segment must not be null")
    else if (segment.isEmpty) Some("a path segment must not be empty")
    else if (segment == "." || segment == "..") Some("'" + segment + "' is not a path segment")
    else if (!lead(segment.charAt(0)) || !segment.forall(rest))
      Some(
        "path segment '" + segment +
          "' must start with an ASCII letter or digit and use only letters, digits, '.', '_', '=' or '-'"
      )
    else None
  }

  def relativePathProblem(path: String): Option[String] =
    if (path == null) Some("a path must not be null")
    else if (path.isEmpty) Some("a path must not be empty")
    else if (path.length > MaxPathLength)
      Some("a path must be at most " + MaxPathLength + " characters")
    else if (path.startsWith("/") || path.endsWith("/"))
      Some("path '" + path + "' must not start or end with '/'")
    else path.split("/", -1).toVector.flatMap(segmentProblem).headOption

  /** `prefix/relative`, or `relative` for the empty prefix. */
  def join(prefix: String, relative: String): String =
    if (prefix.isEmpty) relative else prefix + "/" + relative
}

/** Where one zone lives: a caller-supplied bucket name and an optional key prefix. Source code
  * never holds a real bucket name; tests use obviously local names.
  */
final case class ZoneLocation private (bucket: String, prefix: String) {
  def keyFor(relative: String): String = PathRules.join(prefix, relative)
}

object ZoneLocation {

  /** Storage-local check of a bucket NAME: 1 to 255 characters of lowercase ASCII letters, digits,
    * `.` and `-`, so no scheme, slash, or whitespace can reach a key. It does not restate the
    * service's own bucket naming rules, which belong to the infrastructure owner.
    */
  def bucketProblem(bucket: String): Option[String] =
    if (bucket == null) Some("bucket must not be null")
    else if (bucket.isEmpty || bucket.length > 255)
      Some("bucket must be 1 to 255 characters")
    else if (
      !bucket.forall(c => (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-')
    )
      Some("bucket '" + bucket + "' must use only lowercase ASCII letters, digits, '.' and '-'")
    else None

  def create(bucket: String, prefix: String): Either[Vector[String], ZoneLocation] = {
    val problems = bucketProblem(bucket).toVector ++
      (if (prefix == null) Vector("prefix must not be null")
       else if (prefix.isEmpty) Vector.empty
       else PathRules.relativePathProblem(prefix).toVector)
    if (problems.nonEmpty) Left(problems) else Right(new ZoneLocation(bucket, prefix))
  }
}

/** All six zone locations, injected by the caller. No two zones may share a location, and no zone
  * may sit inside another zone's prefix in the same bucket, so a key belongs to exactly one zone.
  */
final class ZoneMap private (locations: Map[LogicalZone, ZoneLocation]) {
  def apply(zone: LogicalZone): ZoneLocation = locations(zone)
  def all: Vector[(LogicalZone, ZoneLocation)] =
    LogicalZone.values.toVector.map(z => (z, locations(z)))
}

object ZoneMap {

  private def nests(outer: String, inner: String): Boolean =
    outer.isEmpty || inner == outer || inner.startsWith(outer + "/")

  def create(locations: Map[LogicalZone, ZoneLocation]): Either[Vector[String], ZoneMap] = {
    val missing = LogicalZone.values.toVector.filterNot(locations.contains)
    val zones = LogicalZone.values.toVector.filter(locations.contains)
    val overlaps = for {
      (a, i) <- zones.zipWithIndex
      b <- zones.drop(i + 1)
      la = locations(a)
      lb = locations(b)
      if la.bucket == lb.bucket && (nests(la.prefix, lb.prefix) || nests(lb.prefix, la.prefix))
    } yield "zones " + a.wire + " and " + b.wire + " overlap in bucket " + la.bucket
    val problems = missing.map(z => "zone " + z.wire + " has no location") ++ overlaps
    if (problems.nonEmpty) Left(problems) else Right(new ZoneMap(locations))
  }

  /** Maps the published core contract onto zones: raw, curated and graph use the core buckets,
    * semantic-context uses `ragBucket`, and each takes a caller prefix. Core `StorageConfig` has no
    * reports or logs bucket (record 002, D2), so the caller supplies those two locations directly.
    */
  def fromCoreStorageConfig(
      storage: StorageConfig,
      prefixes: Map[LogicalZone, String],
      reports: ZoneLocation,
      logs: ZoneLocation
  ): Either[Vector[String], ZoneMap] = {
    def at(zone: LogicalZone, bucket: String) =
      ZoneLocation
        .create(bucket, prefixes.getOrElse(zone, ""))
        .left
        .map(_.map(zone.wire + ": " + _))
    val built = Vector(
      LogicalZone.Raw -> at(LogicalZone.Raw, storage.rawBucket),
      LogicalZone.Curated -> at(LogicalZone.Curated, storage.curatedBucket),
      LogicalZone.Graph -> at(LogicalZone.Graph, storage.graphBucket),
      LogicalZone.SemanticContext -> at(LogicalZone.SemanticContext, storage.ragBucket)
    )
    val problems = built.flatMap(_._2.left.toOption.getOrElse(Vector.empty))
    if (problems.nonEmpty) Left(problems)
    else
      create(
        built.collect { case (z, Right(loc)) => z -> loc }.toMap ++
          Map(LogicalZone.Reports -> reports, LogicalZone.Logs -> logs)
      )
  }
}

/** The five logical DynamoDB tables of Phase 7A. */
enum LogicalTable(val wire: String) {
  case RunLedger extends LogicalTable("run-ledger")
  case EntityLinkCache extends LogicalTable("entity-link-cache")
  case QuerySession extends LogicalTable("query-session")
  case EvidenceBundle extends LogicalTable("evidence-bundle")
  case ArtifactRegistry extends LogicalTable("artifact-registry")
}

/** Caller-injected physical names for the five logical tables. The published core `DynamoDbConfig`
  * names three different tables (record 002, D1), so these names are storage-local until
  * domain-engineer extends the shared configuration contract.
  */
final class TableNames private (names: Map[LogicalTable, String]) {
  def apply(table: LogicalTable): String = names(table)
}

object TableNames {

  /** Storage-local check: 1 to 255 ASCII letters, digits, `_`, `.` or `-`. */
  def nameProblem(name: String): Option[String] =
    if (name == null) Some("table name must not be null")
    else if (name.isEmpty || name.length > 255) Some("table name must be 1 to 255 characters")
    else if (
      !name.forall(c =>
        (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' ||
          c == '.' || c == '-'
      )
    ) Some("table name '" + name + "' must use only ASCII letters, digits, '_', '.' and '-'")
    else None

  def create(names: Map[LogicalTable, String]): Either[Vector[String], TableNames] = {
    val missing = LogicalTable.values.toVector
      .filterNot(names.contains)
      .map(t => "table " + t.wire + " has no name")
    val bad = names.toVector.flatMap { case (t, n) => nameProblem(n).map(t.wire + ": " + _) }
    val values = names.values.toVector
    val duplicate =
      if (values.distinct.size != values.size) Vector("two logical tables share one physical name")
      else Vector.empty
    val problems = missing ++ bad ++ duplicate
    if (problems.nonEmpty) Left(problems) else Right(new TableNames(names))
  }
}
