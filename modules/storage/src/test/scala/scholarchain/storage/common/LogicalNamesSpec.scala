package scholarchain.storage.common

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.config.DynamoDbConfig
import scholarchain.config.StorageConfig

class LogicalNamesSpec extends AnyFunSuite {

  private def loc(bucket: String, prefix: String) = ZoneLocation.create(bucket, prefix).toOption.get

  private val distinctPrefixes: Map[LogicalZone, ZoneLocation] =
    LogicalZone.values.map(z => z -> loc("local-bucket", "zone-" + z.wire)).toMap

  test("the six logical zones have fixed wire names") {
    assert(
      LogicalZone.values.toVector.map(_.wire) ==
        Vector("raw", "curated", "graph", "semantic-context", "reports", "logs")
    )
    assert(LogicalZone.parse("semantic-context").contains(LogicalZone.SemanticContext))
    assert(LogicalZone.parse("rag").isEmpty)
  }

  test("a zone map needs every zone") {
    val missing = ZoneMap.create(distinctPrefixes - LogicalZone.Logs)
    assert(missing.left.toOption.get.exists(_.contains("logs")))
    assert(ZoneMap.create(distinctPrefixes).isRight)
  }

  test("two zones cannot share or nest a location in one bucket") {
    val same = distinctPrefixes + (LogicalZone.Logs -> loc("local-bucket", "zone-reports"))
    assert(ZoneMap.create(same).isLeft)
    val nested = distinctPrefixes + (LogicalZone.Logs -> loc("local-bucket", "zone-reports/logs"))
    assert(ZoneMap.create(nested).isLeft)
    val root = distinctPrefixes + (LogicalZone.Logs -> loc("local-bucket", ""))
    assert(ZoneMap.create(root).isLeft)
    val otherBucket = distinctPrefixes + (LogicalZone.Logs -> loc("other-local-bucket", ""))
    assert(ZoneMap.create(otherBucket).isRight)
  }

  test("zone locations reject schemes, slashes, traversal and whitespace") {
    assert(ZoneLocation.create("s3://x", "").isLeft)
    assert(ZoneLocation.create("Upper", "").isLeft)
    assert(ZoneLocation.create("", "").isLeft)
    assert(ZoneLocation.create("ok-bucket", "/abs").isLeft)
    assert(ZoneLocation.create("ok-bucket", "a/../b").isLeft)
    assert(ZoneLocation.create("ok-bucket", "a b").isLeft)
    assert(ZoneLocation.create("ok-bucket", "a/").isLeft)
    assert(loc("ok-bucket", "a/b").keyFor("c") == "a/b/c")
    assert(loc("ok-bucket", "").keyFor("c") == "c")
  }

  test(
    "zones map onto the published core StorageConfig, with reports and logs supplied by the caller"
  ) {
    val core = StorageConfig(
      "local-raw",
      "local-curated",
      "local-graph",
      "local-rag",
      DynamoDbConfig("t1", "t2", "t3")
    )
    val zones = ZoneMap
      .fromCoreStorageConfig(
        core,
        Map(LogicalZone.SemanticContext -> "semantic"),
        loc("local-ops", "reports"),
        loc("local-ops", "logs")
      )
      .toOption
      .get
    assert(zones(LogicalZone.Raw) == loc("local-raw", ""))
    assert(zones(LogicalZone.Graph) == loc("local-graph", ""))
    assert(zones(LogicalZone.SemanticContext) == loc("local-rag", "semantic"))
    assert(zones(LogicalZone.Reports) == loc("local-ops", "reports"))
    assert(zones.all.map(_._1) == LogicalZone.values.toVector)
  }

  test("table names: all five logical tables, distinct physical names, storage-local name rule") {
    val names = LogicalTable.values.map(t => t -> ("local-" + t.wire)).toMap
    assert(
      LogicalTable.values.toVector.map(_.wire) ==
        Vector(
          "run-ledger",
          "entity-link-cache",
          "query-session",
          "evidence-bundle",
          "artifact-registry"
        )
    )
    assert(TableNames.create(names).isRight)
    assert(TableNames.create(names - LogicalTable.QuerySession).isLeft)
    assert(TableNames.create(names + (LogicalTable.QuerySession -> "local-run-ledger")).isLeft)
    assert(TableNames.create(names + (LogicalTable.QuerySession -> "bad name")).isLeft)
    assert(
      TableNames.create(names).toOption.get(LogicalTable.EvidenceBundle) == "local-evidence-bundle"
    )
  }
}
