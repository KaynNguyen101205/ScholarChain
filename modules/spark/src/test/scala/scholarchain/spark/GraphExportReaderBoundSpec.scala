package scholarchain.spark

import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.file.{Files, Path => JPath}
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

import org.apache.hadoop.fs.{FSDataInputStream, FSInputStream, Path => HPath, RawLocalFileSystem}
import org.apache.spark.{SparkContext, SparkException}
import org.apache.spark.rdd.RDD
import org.apache.spark.sql.SparkSession
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.spark.GraphExportReader.{Element, FileDigest, RefusalCode, Row}

/** Test-only measurement (4K-0, K-N1): the bytes the reader obtains from the `InputStream` that
  * `FileSystem.open` returns. `CountingLocalFileSystem` is the local file system under the test
  * scheme `countfs`; its `open` wraps the stream it would return and counts every byte delivered
  * through it, across all reads and all opens. Hadoop's buffering below that stream is not counted
  * (02 section 2.2). Nothing in production can reach this class: it lives in test sources and is
  * registered only through this spec's Spark configuration.
  */
object CountingFs {
  val Scheme: String = "countfs"
  val Uri: URI = URI.create(Scheme + ":///")

  private val delivered = new ConcurrentHashMap[String, AtomicLong]()
  private val opened = new ConcurrentHashMap[String, AtomicLong]()

  private def counter(map: ConcurrentHashMap[String, AtomicLong], key: String): AtomicLong = {
    val fresh = new AtomicLong(0L)
    val previous = map.putIfAbsent(key, fresh)
    if (previous == null) fresh else previous
  }

  def reset(): Unit = {
    delivered.clear()
    opened.clear()
  }

  private[spark] def recordOpen(path: String): AtomicLong = {
    counter(opened, path).incrementAndGet()
    counter(delivered, path)
  }

  /** Bytes delivered to the reader from every stream opened on `path` (an absolute local path). */
  def deliveredTo(path: String): Long = Option(delivered.get(path)).fold(0L)(_.get)

  def opensOf(path: String): Long = Option(opened.get(path)).fold(0L)(_.get)

  def path(p: JPath): HPath = new HPath(new URI(Scheme, null, p.toAbsolutePath.toString, null))

  /** Wraps the stream `open` would return; counts every byte it hands to the caller. */
  final class Counting(in: FSDataInputStream, count: AtomicLong) extends FSInputStream {
    override def read(): Int = {
      val b = in.read()
      if (b >= 0) count.incrementAndGet()
      b
    }

    override def read(buffer: Array[Byte], offset: Int, length: Int): Int = {
      val n = in.read(buffer, offset, length)
      if (n > 0) count.addAndGet(n.toLong)
      n
    }

    override def seek(pos: Long): Unit = in.seek(pos)
    override def getPos: Long = in.getPos
    override def seekToNewSource(targetPos: Long): Boolean = false
    override def available(): Int = in.available()
    override def close(): Unit = in.close()
  }
}

/** The local file system under the test scheme `countfs`; `open` returns a counted stream. */
final class CountingLocalFileSystem extends RawLocalFileSystem {
  override def getUri: URI = CountingFs.Uri
  override def getScheme: String = CountingFs.Scheme

  override def open(f: HPath, bufferSize: Int): FSDataInputStream = {
    val inner = super.open(f, bufferSize)
    new FSDataInputStream(new CountingFs.Counting(inner, CountingFs.recordOpen(f.toUri.getPath)))
  }
}

object GraphExportReaderBoundSpec {
  import GraphExportReaderSpec._

  /** At least 1 MiB more than the listed bytes (02 section 2.3 item 1). */
  val Oversize: Int = 2 * 1024 * 1024

  def abs(root: JPath, rel: String): String = root.resolve(rel).toAbsolutePath.toString

  def listedBytes(root: JPath, rel: String): Long =
    readManifest(root).run.files
      .find(_.path == rel)
      .map(_.bytes)
      .getOrElse(throw new IllegalStateException("not listed: " + rel))

  /** (table, partition label) of a listed path `<table>/year=<label>/part-r-NNNNN`. */
  def tableAndPartition(rel: String): (String, String) = {
    val s = rel.split("/", -1)
    (s(0), s(1).stripPrefix(GraphExportPartitions.Column + "="))
  }

  /** Replaces a listed file by its own bytes repeated until at least `extra` bytes longer. The
    * manifest is not touched, so it stays valid and lists the original size.
    */
  def oversize(root: JPath, rel: String, extra: Int): Long = {
    val p = root.resolve(rel)
    val original = Files.readAllBytes(p)
    require(original.nonEmpty && original.last == '\n'.toByte)
    val out = new ByteArrayOutputStream()
    out.write(original)
    while (out.size() < original.length + extra) out.write(original)
    Files.write(p, out.toByteArray)
    out.size().toLong
  }

  def writeBytes(root: JPath, rel: String, bytes: Array[Byte]): Unit = {
    Files.write(root.resolve(rel), bytes)
    ()
  }

  /** The rows of one table partition among the elements of a read. */
  def rowsOf(decoded: RDD[Element], table: String, partition: String): Long =
    decoded
      .filter {
        case r: Row => r.table == table && r.partition == partition
        case _      => false
      }
      .count()

  /** The digests of one relative path among the elements of a read (a handful of small values). */
  def digestsOf(decoded: RDD[Element], rel: String): Vector[FileDigest] =
    decoded
      .flatMap {
        case d: FileDigest if d.path == rel => Iterator.single(d)
        case _                              => Iterator.empty
      }
      .collect()
      .toVector

  /** `decodeFile` on one file through `binaryFiles`, with a caller-chosen `expected` map. */
  def decodeOne(
      sc: SparkContext,
      rootText: String,
      expected: Map[String, (Long, String)],
      file: HPath
  ): RDD[Element] =
    sc.binaryFiles(file.toString, 1).flatMap { case (key, stream) =>
      GraphExportReader.decodeFile(rootText, expected, key, stream)
    }

  def expectedOf(m: GraphExportManifest): Map[String, (Long, String)] =
    m.run.files.map(f => f.path -> ((f.bytes, f.sha256))).toMap

  /** An in-memory stream that records every request made of it, for the wrapper tests (h). */
  final class Recording(data: Array[Byte]) extends java.io.InputStream {
    private var pos = 0
    var asks: Vector[Int] = Vector.empty
    var singleReads: Int = 0
    var delivered: Int = 0
    var markCalls: Int = 0
    var resetCalls: Int = 0

    override def read(): Int = {
      singleReads += 1
      if (pos >= data.length) -1
      else {
        val b = data(pos) & 0xff
        pos += 1
        delivered += 1
        b
      }
    }

    override def read(buffer: Array[Byte], offset: Int, length: Int): Int = {
      asks = asks :+ length
      if (length == 0) 0
      else if (pos >= data.length) -1
      else {
        val n = math.min(length, data.length - pos)
        System.arraycopy(data, pos, buffer, offset, n)
        pos += n
        delivered += n
        n
      }
    }

    override def markSupported(): Boolean = true
    override def mark(readLimit: Int): Unit = markCalls += 1
    override def reset(): Unit = resetCalls += 1
  }
}

class GraphExportReaderBoundSpec extends AnyFunSuite with BeforeAndAfterAll {
  import GraphExportReaderSpec._
  import GraphExportReaderBoundSpec._

  private var spark: SparkSession = _
  private def sc: SparkContext = spark.sparkContext

  private lazy val copiesBase: JPath =
    sparkTarget(fixtureRoot(S2)).resolve("graph-export-reader-bound-spec")

  override def beforeAll(): Unit = {
    super.beforeAll()
    spark = SparkSession
      .builder()
      .appName("scholarchain-graph-export-reader-bound-spec")
      .master("local[2]")
      .config("spark.ui.enabled", "false")
      .config("spark.sql.shuffle.partitions", "3")
      .config("spark.default.parallelism", "3")
      .config("spark.driver.host", "127.0.0.1")
      .config("spark.driver.bindAddress", "127.0.0.1")
      .config(
        "spark.hadoop.fs." + CountingFs.Scheme + ".impl",
        classOf[CountingLocalFileSystem].getName
      )
      .config("spark.hadoop.fs." + CountingFs.Scheme + ".impl.disable.cache", "true")
      .getOrCreate()
  }

  override def afterAll(): Unit =
    try if (spark != null) spark.stop()
    finally super.afterAll()

  private def freshCopy(f: Fixture): JPath = {
    Files.createDirectories(copiesBase)
    val dir = Files.createTempDirectory(copiesBase, f.name.toLowerCase + "-")
    val root = dir.resolve("export")
    copyTree(fixtureRoot(f), root)
    root
  }

  /** `open` through the counting file system, with the counters reset first. */
  private def openCounted(root: JPath) = {
    CountingFs.reset()
    GraphExportReader.open(spark, CountingFs.path(root))
  }

  /** The reader's own single read of every listed file, persisted, through the counting file
    * system. Used to show which elements a file contributes.
    */
  private def readCounted(root: JPath): RDD[Element] = {
    CountingFs.reset()
    val qualified = CountingFs.path(root)
    GraphExportReader.readFiles(sc, qualified, readManifest(root))
  }

  private def refusedWith(code: RefusalCode, root: JPath): GraphExportReader.Refusal =
    openCounted(root) match {
      case Left(r) =>
        assertResult(code, r.detail)(r.code)
        r
      case Right(e) =>
        e.unpersist()
        fail("accepted; expected " + code.wire)
    }

  private val target2017: JPath => String = root => fileOf(root, ExportTable.Works, "2017")

  /** The tampered file is the only listed file of its table partition, so rows of that table
    * partition are exactly rows of that file.
    */
  private def assertOnlyFileOfPartition(root: JPath, rel: String): Unit = {
    val (t, p) = tableAndPartition(rel)
    assertResult(1)(
      readManifest(root).run.files.count(f => f.table.wire == t && f.partitionValue == p)
    )
  }

  /** After a refusal by stage 3: the file's elements in a persisted single read are its digest
    * alone, with no row; returns that digest.
    */
  private def assertDigestOnly(root: JPath, rel: String): FileDigest = {
    assertOnlyFileOfPartition(root, rel)
    val decoded = readCounted(root)
    decoded.persist()
    try {
      val (t, p) = tableAndPartition(rel)
      val rows = rowsOf(decoded, t, p)
      val digests = digestsOf(decoded, rel)
      info("elements of " + rel + " in the persisted read: rows=" + rows + ", digests=" + digests)
      assertResult(1)(digests.size)
      assert(!digests.head.matches)
      assertResult(0L, "rows of the refused file were decoded, emitted and cached")(rows)
      digests.head
    } finally {
      decoded.unpersist(blocking = true)
      ()
    }
  }

  // ----- (a) the oversized file -----

  test("N-1 (a): an oversized listed file is refused after at most listed + 1 delivered bytes") {
    val root = freshCopy(S2)
    val rel = target2017(root)
    val listed = listedBytes(root, rel)
    val actual = oversize(root, rel, Oversize)
    assert(actual >= listed + 1024L * 1024L)
    val recorder = new JobRecorder
    sc.addSparkListener(recorder)
    try {
      refusedWith(RefusalCode.FileDigestMismatch, root)
      val delivered = CountingFs.deliveredTo(abs(root, rel))
      val opens = CountingFs.opensOf(abs(root, rel))
      info(
        "listed=" + listed + " actual=" + actual + " delivered through open()=" + delivered +
          " opens=" + opens
      )
      assertResult(1L)(opens)
      assert(delivered <= listed + 1L, "delivered " + delivered + " > listed + 1 = " + (listed + 1))
      assertResult(listed + 1L)(delivered)
      // Stage order: stages 1 and 2 run on the driver without a Spark job, and only stage 3's count
      // ran before the refusal; nothing before stage 3 consumed rows.
      sc.setJobGroup(ControlGroup, "marker", interruptOnCancel = false)
      try sc.parallelize(1 to 1, 1).count()
      finally sc.clearJobGroup()
      val deadline = System.nanoTime() + 30L * 1000L * 1000L * 1000L
      while (recorder.inGroup(ControlGroup).isEmpty && System.nanoTime() < deadline)
        Thread.sleep(20L)
      val reader = recorder.inGroup(GraphExportReader.JobGroupId)
      info("reader jobs: " + reader.mkString("; "))
      assertResult(1)(reader.size)
    } finally sc.removeSparkListener(recorder)
    val digest = assertDigestOnly(root, rel)
    assertResult(listed + 1L)(digest.bytes)
    assertResult(listed + 1L)(CountingFs.deliveredTo(abs(root, rel)))
  }

  // ----- (b) to (e): the boundaries and the same-size tamper -----

  test("N-1 (b): a file of exactly the listed size is accepted, every file read exactly once") {
    val root = freshCopy(S2)
    val e = openCounted(root) match {
      case Right(v) => v
      case Left(r)  => fail("refused " + r.code.wire + ": " + r.detail)
    }
    try {
      val m = readManifest(root)
      m.run.files.foreach { f =>
        assertResult(1L, f.path)(CountingFs.opensOf(abs(root, f.path)))
        assertResult(f.bytes, f.path)(CountingFs.deliveredTo(abs(root, f.path)))
      }
      val rel = target2017(root)
      info(
        "exact-size " + rel + ": listed=" + listedBytes(root, rel) + " delivered=" +
          CountingFs.deliveredTo(abs(root, rel)) + "; all " + m.run.files.size +
          " files delivered exactly their listed bytes, total " + m.run.files.map(_.bytes).sum
      )
      assertResult(S2.works)(e.works.count())
      assertResult(S2.pairs)(e.pairs.count())
    } finally e.unpersist()
  }

  test("N-1 (c): a file one byte longer is refused with exactly listed + 1 delivered") {
    val root = freshCopy(S2)
    val rel = target2017(root)
    val listed = listedBytes(root, rel)
    writeBytes(root, rel, Files.readAllBytes(root.resolve(rel)) :+ '\n'.toByte)
    refusedWith(RefusalCode.FileDigestMismatch, root)
    val delivered = CountingFs.deliveredTo(abs(root, rel))
    info("listed=" + listed + " actual=" + (listed + 1) + " delivered=" + delivered)
    assertResult(listed + 1L)(delivered)
    assertDigestOnly(root, rel)
  }

  test("N-1 (d): a file one byte shorter is refused as before") {
    val root = freshCopy(S2)
    val rel = target2017(root)
    val listed = listedBytes(root, rel)
    writeBytes(root, rel, Files.readAllBytes(root.resolve(rel)).dropRight(1))
    refusedWith(RefusalCode.FileDigestMismatch, root)
    val delivered = CountingFs.deliveredTo(abs(root, rel))
    info("listed=" + listed + " actual=" + (listed - 1) + " delivered=" + delivered)
    assertResult(listed - 1L)(delivered)
    assertDigestOnly(root, rel)
  }

  test("N-1 (e): a same-size tamper is FILE_DIGEST_MISMATCH and the file yields no row") {
    val root = freshCopy(S2)
    val rel = target2017(root)
    val listed = listedBytes(root, rel)
    // Same length, different bytes: overwrite a span of the original with an equal-length change.
    val original = Files.readAllBytes(root.resolve(rel))
    val tampered = original.clone()
    val i = new String(original, "UTF-8").indexOf("\"title\":\"") + "\"title\":\"".length
    require(i > 0 && tampered(i) != 'Q'.toByte)
    tampered(i) = 'Q'.toByte
    assertResult(original.length)(tampered.length)
    writeBytes(root, rel, tampered)
    refusedWith(RefusalCode.FileDigestMismatch, root)
    val delivered = CountingFs.deliveredTo(abs(root, rel))
    info("listed=" + listed + " actual=" + tampered.length + " delivered=" + delivered)
    assertResult(listed)(delivered)
    assertDigestOnly(root, rel)
  }

  // ----- (f) a listed Long.MaxValue -----

  test("N-1 (f): a manifest listing Long.MaxValue bytes does not overflow; stage order holds") {
    val root = freshCopy(S2)
    val rel = target2017(root)
    val listed = listedBytes(root, rel)
    val original = Files.readAllBytes(root.resolve(rel))
    val actual = original.length.toLong
    val m = readManifest(root)
    val rootText = CountingFs.path(root).toUri.getPath

    // 1. The core212 contract caps `bytes` at 2^53, so Long.MaxValue cannot be built through it.
    val contract = GraphExportFile.create(ExportTable.Works, rel, Long.MaxValue, sha256(original))
    assert(contract.isLeft, contract.toString)

    // 2. Long.MaxValue written into the manifest text: the existing stage-order result is stage 1,
    //    and no data file is opened.
    val entry = "\"path\":\"" + rel + "\",\"bytes\":"
    editManifestText(root)(replaceOnce(entry + listed + ",", entry + Long.MaxValue + ","))
    val r1 = refusedWith(RefusalCode.ManifestMalformed, root)
    val opensAfterText = CountingFs.opensOf(abs(root, rel))
    info("Long.MaxValue in the manifest text: code=" + r1.code.wire + " opens=" + opensAfterText)
    assertResult(0L)(opensAfterText)
    writeManifest(root, m)

    // 3. The largest value the contract admits, 2^53: accepted by stage 1, refused at stage 3.
    val maxContract = 9007199254740992L
    writeManifest(
      root,
      withFiles(m)(_.map { f =>
        if (f.path == rel) ok(GraphExportFile.create(f.table, f.path, maxContract, f.sha256))
        else f
      })
    )
    val r2 = refusedWith(RefusalCode.FileDigestMismatch, root)
    val delivered2 = CountingFs.deliveredTo(abs(root, rel))
    info("listed=2^53 actual=" + actual + " delivered=" + delivered2 + " code=" + r2.code.wire)
    assertResult(actual)(delivered2)
    assertDigestOnly(root, rel)
    writeManifest(root, m)

    // 4. Long.MaxValue in `expected` itself (below the contract): the allowance saturates, the file
    //    is read to its real end, the digest cannot match, and no row is emitted.
    CountingFs.reset()
    val decoded = decodeOne(
      sc,
      rootText,
      expectedOf(m) + (rel -> ((Long.MaxValue, sha256(original)))),
      CountingFs.path(root.resolve(rel))
    )
    decoded.persist()
    try {
      val (t, p) = tableAndPartition(rel)
      val rows = rowsOf(decoded, t, p)
      val digests = digestsOf(decoded, rel)
      val delivered4 = CountingFs.deliveredTo(abs(root, rel))
      info("expected Long.MaxValue: delivered=" + delivered4 + " rows=" + rows + " " + digests)
      assertResult(actual)(delivered4)
      assertResult(0L)(rows)
      assertResult(Vector(FileDigest(rel, actual, sha256(original), false)))(digests)
    } finally {
      decoded.unpersist(blocking = true)
      ()
    }
  }

  // ----- (g) a path with no expected entry -----

  test(
    "N-1 (g): a path with no expected entry reads nothing and yields only a mismatching digest"
  ) {
    val root = freshCopy(S2)
    val rel = target2017(root)
    val m = readManifest(root)
    val qualified = CountingFs.path(root)
    val rootText = qualified.toUri.getPath
    CountingFs.reset()
    val decoded = decodeOne(sc, rootText, expectedOf(m) - rel, CountingFs.path(root.resolve(rel)))
    decoded.persist()
    val (t, p) = tableAndPartition(rel)
    val rows = rowsOf(decoded, t, p)
    val digests = digestsOf(decoded, rel)
    decoded.unpersist(blocking = true)
    val delivered = CountingFs.deliveredTo(abs(root, rel))
    val opens = CountingFs.opensOf(abs(root, rel))
    info(
      "no expected entry: opens=" + opens + " delivered=" + delivered + " rows=" + rows +
        " digests=" + digests
    )
    assertResult(1L)(opens)
    assertResult(0L)(delivered)
    assertResult(0L)(rows)
    assertResult(Vector(FileDigest(rel, 0L, sha256(Array.emptyByteArray), false)))(digests)
    // Through open, an unlisted file is refused by stage 2 before any data file is opened.
    val extra = rel.replaceAll("part-r-\\d{5}$", "part-r-00099")
    Files.copy(root.resolve(rel), root.resolve(extra))
    refusedWith(RefusalCode.UnlistedFile, root)
    assertResult(0L)(CountingFs.deliveredTo(abs(root, extra)))
    assertResult(0L)(CountingFs.opensOf(abs(root, rel)))
  }

  // ----- (j) unchanged behaviour through the counting file system -----

  test("N-1 (j): S2 and S1 are accepted through the counting file system") {
    Seq(S2, S1).foreach { f =>
      val root = freshCopy(f)
      openCounted(root) match {
        case Right(e) =>
          try {
            assertResult(f.works, f.name)(e.works.count())
            assertResult(f.pairs, f.name)(e.pairs.count())
          } finally e.unpersist()
        case Left(r) => fail(f.name + " refused " + r.code.wire + ": " + r.detail)
      }
    }
  }

  test("N-1 (j): an oversized rewrite after open fails the recompute with a bounded read") {
    val root = freshCopy(S2)
    val e = openCounted(root) match {
      case Right(v) => v
      case Left(r)  => fail("refused " + r.code.wire + ": " + r.detail)
    }
    val rel = target2017(root)
    val listed = listedBytes(root, rel)
    oversize(root, rel, Oversize)
    assertResult(S2.works)(e.works.count())
    e.unpersist()
    CountingFs.reset()
    val thrown = intercept[SparkException](e.works.count())
    assert(thrown.getMessage.contains("ListedFileChangedException"), thrown.getMessage)
    assert(thrown.getMessage.contains(rel), thrown.getMessage)
    val delivered = CountingFs.deliveredTo(abs(root, rel))
    val opens = CountingFs.opensOf(abs(root, rel))
    info("recompute: listed=" + listed + " opens=" + opens + " delivered=" + delivered)
    assert(opens >= 1L)
    assert(delivered <= opens * (listed + 1L), "delivered " + delivered)
  }

  // ----- (h) the wrapper itself -----

  test("N-1 (h): readAllowance is listed + 1 and saturates at Long.MaxValue") {
    import GraphExportReader.readAllowance
    assertResult(1L)(readAllowance(0L))
    assertResult(2716L)(readAllowance(2715L))
    assertResult(9007199254740993L)(readAllowance(9007199254740992L))
    assertResult(Long.MaxValue)(readAllowance(Long.MaxValue - 1L))
    assertResult(Long.MaxValue)(readAllowance(Long.MaxValue))
  }

  test("N-1 (h): read() delivers at most the allowance and stops asking the stream") {
    val in = new Recording(Array.tabulate[Byte](100)(_.toByte))
    val bounded = new GraphExportReader.BoundedStream(in, 7L)
    val got = Iterator.continually(bounded.read()).takeWhile(_ >= 0).toVector
    assertResult((0 until 7).toVector)(got)
    assertResult(-1)(bounded.read())
    assertResult(7)(in.singleReads)
    assertResult(7)(in.delivered)
    assertResult(Vector.empty[Int])(in.asks)
  }

  test("N-1 (h): read(byte[]) never asks for more than the remaining allowance") {
    val in = new Recording(Array.fill[Byte](100)(1))
    val bounded = new GraphExportReader.BoundedStream(in, 10L)
    val buffer = new Array[Byte](64)
    assertResult(10)(bounded.read(buffer))
    assertResult(-1)(bounded.read(buffer))
    assertResult(Vector(10))(in.asks)
    assertResult(10)(in.delivered)
  }

  test("N-1 (h): read(byte[], off, len) is bounded, honours offsets, and checks its arguments") {
    val in = new Recording(Array.tabulate[Byte](100)(_.toByte))
    val bounded = new GraphExportReader.BoundedStream(in, 12L)
    val buffer = new Array[Byte](32)
    assertResult(5)(bounded.read(buffer, 3, 5))
    assertResult((0 until 5).map(_.toByte).toVector)(buffer.slice(3, 8).toVector)
    assertResult(0)(bounded.read(buffer, 0, 0))
    assertResult(7)(bounded.read(buffer, 10, 20))
    assertResult(-1)(bounded.read(buffer, 0, 20))
    assertResult(Vector(5, 7))(in.asks)
    assertResult(12)(in.delivered)
    intercept[IndexOutOfBoundsException](bounded.read(buffer, -1, 1))
    intercept[IndexOutOfBoundsException](bounded.read(buffer, 30, 3))
    intercept[IndexOutOfBoundsException](bounded.read(buffer, 0, -1))
  }

  test("N-1 (h): a shorter stream reads to its own end; allowance 0 reads nothing") {
    val short = new Recording(Array.fill[Byte](4)(1))
    val b1 = new GraphExportReader.BoundedStream(short, 10L)
    assertResult(4)(b1.read(new Array[Byte](64)))
    assertResult(-1)(b1.read(new Array[Byte](64)))
    assertResult(4)(short.delivered)

    val none = new Recording(Array.fill[Byte](4)(1))
    val b0 = new GraphExportReader.BoundedStream(none, 0L)
    assertResult(-1)(b0.read())
    assertResult(-1)(b0.read(new Array[Byte](8)))
    assertResult(-1)(b0.read(new Array[Byte](8), 1, 4))
    assertResult(0)(none.delivered)
    assertResult(0)(none.singleReads)
    assertResult(Vector.empty[Int])(none.asks)
    intercept[IllegalArgumentException](new GraphExportReader.BoundedStream(none, -1L))
  }

  test("N-1 (h): skip throws, markSupported is false, mark does nothing, reset throws") {
    val in = new Recording(Array.fill[Byte](16)(1))
    val bounded = new GraphExportReader.BoundedStream(in, 8L)
    intercept[UnsupportedOperationException](bounded.skip(3L))
    assert(!bounded.markSupported())
    bounded.mark(1024)
    assertResult(0)(in.markCalls)
    intercept[java.io.IOException](bounded.reset())
    assertResult(0)(in.resetCalls)
    assertResult(0)(in.delivered)
    // Through the reader's own stack, mark and reset of DigestingStream now reach the wrapper.
    val stacked = new GraphExportReader.DigestingStream(new GraphExportReader.BoundedStream(in, 8L))
    stacked.mark(1024)
    assertResult(0)(in.markCalls)
    intercept[java.io.IOException](stacked.reset())
    intercept[UnsupportedOperationException](stacked.skip(1L))
    assert(!stacked.markSupported())
  }
}
