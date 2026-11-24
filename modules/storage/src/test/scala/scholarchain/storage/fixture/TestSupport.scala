package scholarchain.storage.fixture

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.InMemoryTables

/** Shared test wiring: module paths, golden files, local names, and deterministic retry. */
object TestSupport {

  /** `modules/storage`, found by walking up from the compiled test classes. */
  lazy val moduleDir: Path = {
    val start = Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI)
    Iterator
      .iterate(start)(_.getParent)
      .takeWhile(_ != null)
      .find(p => Files.isDirectory(p.resolve("src/main/scala/scholarchain/storage")))
      .getOrElse(sys.error("cannot locate modules/storage from " + start))
  }

  def testResource(relative: String): Path =
    moduleDir.resolve("src/test/resources").resolve(relative)

  def readText(path: Path): String = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  /** None when `actual` equals the golden file byte for byte. Otherwise the actual text is written
    * under target/phase7a/golden-actual/ for inspection, and the reason is returned.
    */
  def goldenMismatch(relative: String, actual: String): Option[String] = {
    val golden = testResource(relative)
    val actualBytes = actual.getBytes(StandardCharsets.UTF_8)
    val matches =
      Files.exists(golden) && java.util.Arrays.equals(Files.readAllBytes(golden), actualBytes)
    if (matches) None
    else {
      val out = moduleDir.resolve("target/phase7a/golden-actual").resolve(relative)
      Files.createDirectories(out.getParent)
      Files.write(out, actualBytes)
      Some(
        "golden " + relative + (if (Files.exists(golden)) " differs" else " is missing") +
          "; actual bytes written to " + out
      )
    }
  }

  /** Obviously local names: a test bucket with one prefix per zone. */
  lazy val zones: ZoneMap =
    ZoneMap
      .create(
        LogicalZone.values
          .map(z => z -> ZoneLocation.create("local-fixture-bucket", "zone-" + z.wire).toOption.get)
          .toMap
      )
      .fold(e => sys.error(e.mkString("; ")), identity)

  lazy val tableNames: TableNames =
    TableNames
      .create(LogicalTable.values.map(t => t -> ("local-" + t.wire)).toMap)
      .fold(e => sys.error(e.mkString("; ")), identity)

  def allTables: Set[String] = LogicalTable.values.map(tableNames(_)).toSet

  def freshTables(faults: FaultInjector = new FaultInjector): InMemoryTables =
    new InMemoryTables(allTables, faults)

  /** A fixed instant, 2026-01-01T00:00:00Z, so golden items are deterministic. */
  val FixedStartMillis: Long = 1767225600000L

  final case class Timing(clock: ManualClock, sleeper: RecordingSleeper, retrier: Retrier)

  def timing(
      maxAttempts: Int = 4,
      maxElapsedMillis: Long = 10000L,
      initialBackoffMillis: Long = 100L,
      maxBackoffMillis: Long = 1000L
  ): Timing = {
    val clock = new ManualClock(FixedStartMillis)
    val sleeper = new RecordingSleeper(clock)
    val policy = RetryPolicy
      .create(maxAttempts, maxElapsedMillis, initialBackoffMillis, maxBackoffMillis)
      .fold(e => sys.error(e.mkString("; ")), identity)
    Timing(clock, sleeper, new Retrier(policy, clock, sleeper))
  }
}
