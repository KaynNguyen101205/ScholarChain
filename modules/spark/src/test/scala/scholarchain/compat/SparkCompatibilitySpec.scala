package scholarchain.compat

import java.nio.file.{Files, Path, Paths}
import java.util.Properties

import org.apache.spark.{HashPartitioner, ShuffleDependency, SparkContext, TaskContext}
import org.apache.spark.rdd.{RDD, ShuffledRDD}
import org.apache.spark.serializer.{JavaSerializer, KryoSerializer, Serializer}
import org.apache.spark.sql.SparkSession
import org.apache.spark.sql.functions.{count, sum}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite
import upickle.default.{read, write}

// Task code lives here, not in the spec class, so that a closure never captures the spec, which is
// not serializable. Closures that name CompatFixture.rw reach it through the object on the task
// side, so the codec itself is not shipped. Only the fixture value is.
object SparkCompatibilitySpec {

  final case class TaskView(partition: Int, wire: String, decoded: CompatFixture, isCopy: Boolean)

  final case class ShuffleView(
      key: Int,
      partition: Int,
      wire: String,
      decoded: CompatFixture,
      isCopy: Boolean
  )

  final case class RuntimeProbe(
      partition: Int,
      thread: String,
      scalaVersion: String,
      variantRoot: String,
      scala3RuntimeLoads: Boolean,
      scala2RuntimeLoads: Boolean,
      sparkVersion: String,
      javaVersion: String,
      javaSpecification: String
  )

  val taskPartitions: Int = 4
  val shuffleInputPartitions: Int = 3
  val shuffleOutputPartitions: Int = 2
  val shuffleRows: Int = 6

  def goldenWire(): String = CompatFixture.goldenText().stripSuffix("\n")

  // `shipped` is captured, so it travels in the task binary through the closure serializer. Local
  // mode shares one JVM, so isCopy is what shows the task did not see the driver's instance.
  def closureViews(context: SparkContext): Seq[TaskView] = {
    val shipped = CompatFixture.sample
    context
      .parallelize(0 until taskPartitions, taskPartitions)
      .mapPartitions { _ =>
        val view = TaskView(
          TaskContext.getPartitionId(),
          write(shipped),
          read[CompatFixture](goldenWire()),
          shipped ne CompatFixture.sample
        )
        Iterator.single(view)
      }
      .collect()
      .toSeq
  }

  // Every row holds the JVM-wide sample instance, so a copy after the shuffle can only have come
  // from the shuffle serializer.
  def sampleRows(context: SparkContext): RDD[(Int, CompatFixture)] =
    context
      .parallelize(0 until shuffleRows, shuffleInputPartitions)
      .mapPartitions(_.map(row => (row % shuffleOutputPartitions, CompatFixture.sample)))

  def viewsAfterShuffle(rows: RDD[(Int, CompatFixture)]): Seq[ShuffleView] =
    rows
      .mapPartitions { entries =>
        val partition = TaskContext.getPartitionId()
        entries.map { case (key, fixture) =>
          ShuffleView(key, partition, write(fixture), fixture, fixture ne CompatFixture.sample)
        }
      }
      .collect()
      .toSeq

  def groupedRows(context: SparkContext): RDD[(Int, Iterable[CompatFixture])] =
    sampleRows(context).groupByKey(new HashPartitioner(shuffleOutputPartitions))

  // The per-RDD serializer keeps this check inside the one session. No class is registered, because
  // spark.kryo.registrationRequired stays at its default of false.
  def kryoShuffledRows(context: SparkContext): ShuffledRDD[Int, CompatFixture, CompatFixture] =
    new ShuffledRDD[Int, CompatFixture, CompatFixture](
      sampleRows(context),
      new HashPartitioner(shuffleOutputPartitions)
    ).setSerializer(new KryoSerializer(context.getConf))

  def shuffleSerializers(rows: RDD[_]): Seq[Serializer] =
    rows.dependencies.collect { case dependency: ShuffleDependency[_, _, _] =>
      dependency.serializer
    }

  // Does not initialize the class, and uses the task's loader, as Spark would for user code.
  def classLoads(name: String): Boolean =
    try {
      Class.forName(name, false, Thread.currentThread().getContextClassLoader)
      true
    } catch {
      case _: ClassNotFoundException => false
    }

  def runtimeProbes(context: SparkContext): Seq[RuntimeProbe] =
    context
      .parallelize(0 until taskPartitions, taskPartitions)
      .mapPartitions { _ =>
        val probe = RuntimeProbe(
          TaskContext.getPartitionId(),
          Thread.currentThread().getName,
          scala.util.Properties.versionNumberString,
          VariantMarker.root,
          classLoads("scala.runtime.Scala3RunTime$"),
          classLoads("scala.runtime.ScalaRunTime$"),
          org.apache.spark.SPARK_VERSION,
          System.getProperty("java.version"),
          System.getProperty("java.specification.version")
        )
        Iterator.single(probe)
      }
      .collect()
      .toSeq

  // The forked test JVM's working directory is an sbt setting, not a contract, so this walks up to
  // the repository root instead of assuming one directory. Missing ledger is a test failure.
  def ledgerPath(): Option[Path] =
    Iterator
      .iterate(Paths.get(System.getProperty("user.dir")).toAbsolutePath)(_.getParent)
      .takeWhile(_ != null)
      .map(_.resolve("project/versions.properties"))
      .find(path => Files.isRegularFile(path))

  def loadLedger(path: Path): Properties = {
    val properties = new Properties
    val stream = Files.newInputStream(path)
    try properties.load(stream)
    finally stream.close()
    properties
  }
}

class SparkCompatibilitySpec extends AnyFunSuite with BeforeAndAfterAll {
  import SparkCompatibilitySpec._

  private var spark: SparkSession = _

  private def context: SparkContext = spark.sparkContext

  override def beforeAll(): Unit = {
    super.beforeAll()
    spark = SparkSession
      .builder()
      .appName("scholarchain-spark-compatibility")
      .master("local[2]")
      .config("spark.ui.enabled", "false")
      .config("spark.sql.shuffle.partitions", "3")
      .config("spark.driver.host", "127.0.0.1")
      .config("spark.driver.bindAddress", "127.0.0.1")
      .getOrCreate()
  }

  override def afterAll(): Unit =
    try if (spark != null) spark.stop()
    finally super.afterAll()

  private def assertSampleOnEveryRow(views: Seq[ShuffleView]): Unit = {
    val expectedKeys = Seq(0 -> 0, 0 -> 0, 0 -> 0, 1 -> 1, 1 -> 1, 1 -> 1)
    assertResult(expectedKeys)(views.map(view => view.key -> view.partition).sorted)
    assertResult(Set(goldenWire()))(views.map(_.wire).toSet)
    assertResult(Set(CompatFixture.sample))(views.map(_.decoded).toSet)
    assertResult(Set(true))(views.map(_.isCopy).toSet)
  }

  test("a groupBy aggregate across a shuffle returns the exact totals per key") {
    val session = spark
    import session.implicits._

    val rows = Seq(("a", 1L), ("b", 2L), ("a", 3L), ("c", 4L), ("b", 5L), ("a", 6L))
    val aggregated = rows
      .toDF("key", "value")
      .groupBy("key")
      .agg(sum("value").as("total"), count("value").as("rows"))

    val actual = aggregated
      .collect()
      .toSeq
      .map(row => (row.getString(0), row.getLong(1), row.getLong(2)))
      .sortBy(_._1)

    assertResult(Seq(("a", 10L, 3L), ("b", 7L, 2L), ("c", 4L, 1L)))(actual)
    assert(aggregated.queryExecution.executedPlan.toString.contains("Exchange hashpartitioning"))
  }

  test("tasks encode a closure-shipped fixture and decode the golden text exactly") {
    val views = closureViews(context)

    assertResult((0 until taskPartitions).toList)(views.map(_.partition).sorted.toList)
    assertResult(Set(goldenWire()))(views.map(_.wire).toSet)
    assertResult(Set(CompatFixture.sample))(views.map(_.decoded).toSet)
    assertResult(Set(true))(views.map(_.isCopy).toSet)
  }

  test("the fixture object crosses a Java-serialized groupByKey shuffle unchanged") {
    val grouped = groupedRows(context)
    val serializers = shuffleSerializers(grouped)
    assertResult(1)(serializers.size)
    assert(serializers.head.isInstanceOf[JavaSerializer])

    val flattened = grouped.mapPartitions(
      _.flatMap { case (key, fixtures) => fixtures.iterator.map(fixture => (key, fixture)) }
    )

    assertSampleOnEveryRow(viewsAfterShuffle(flattened))
  }

  test("the fixture object crosses a Kryo-serialized shuffle without registration") {
    val shuffled = kryoShuffledRows(context)
    val serializers = shuffleSerializers(shuffled)
    assertResult(1)(serializers.size)
    assert(serializers.head.isInstanceOf[KryoSerializer])

    assertSampleOnEveryRow(viewsAfterShuffle(shuffled))
  }

  test("tasks run on the Scala 2.12 variant with no Scala 3 runtime and the ledger versions") {
    val probes = runtimeProbes(context)
    val path = ledgerPath().getOrElse(fail("project/versions.properties not found from user.dir"))
    val ledger = loadLedger(path)

    assertResult((0 until taskPartitions).toList)(probes.map(_.partition).sorted.toList)
    assert(probes.forall(_.thread.startsWith("Executor task launch worker")))
    assert(probes.forall(_.scalaVersion.startsWith("2.12.")))
    assertResult(Set(ledger.getProperty("scala212")))(probes.map(_.scalaVersion).toSet)
    assertResult(Set("scala-2.12"))(probes.map(_.variantRoot).toSet)
    assertResult(Set(false))(probes.map(_.scala3RuntimeLoads).toSet)
    assertResult(Set(true))(probes.map(_.scala2RuntimeLoads).toSet)
    assertResult(Set(ledger.getProperty("spark")))(probes.map(_.sparkVersion).toSet)
    assertResult(Set(ledger.getProperty("java")))(probes.map(_.javaSpecification).toSet)

    probes
      .map(probe => (probe.scalaVersion, probe.sparkVersion, probe.javaVersion))
      .distinct
      .foreach { case (scalaVersion, sparkVersion, javaVersion) =>
        info(s"task runtime: Scala $scalaVersion, Spark $sparkVersion, Java $javaVersion")
      }
  }
}
