package scholarchain.hadoop

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, InputStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.util.zip.GZIPOutputStream

import scholarchain.domain.{RunId, RunIdAllocator}

// Shared helpers for the DBLP framing, entity and assembly specs. Every test input is built in
// memory or read from the repository. Nothing here writes a file.
object DblpTestSupport {

  val runId: RunId = RunId.parse("run-" + "0123456789abcdef" * 2) match {
    case Right(id)    => id
    case Left(errors) => throw new IllegalStateException(errors.mkString("; "))
  }

  val otherRunId: RunId = new RunIdAllocator().allocate()

  val snapshot = "fixture-synthetic"

  // Small on purpose, so that an input larger than a limit stays cheap.
  val limits: FramingLimits = FramingLimits(
    maxDecompressedBytes = 1L << 24,
    maxRecordBytes = 1024,
    maxResyncBytes = 4096L,
    maxPrologBytes = 4096,
    maxXmlDepth = 8
  )

  val entityLimits: EntityLimits = IngestBounds.entities
  val recordLimits: RecordLimits = IngestBounds.records

  def utf8(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  def doc(body: String): String = "<dblp>\n" + body + "\n</dblp>\n"

  /** The smallest record of a type, with a title so that it can be accepted. */
  def record(tag: String, key: String, body: String): String =
    s"""<$tag key="$key">$body</$tag>"""

  def inproceedings(key: String, body: String = "<title>T</title>"): String =
    record("inproceedings", key, body)

  /** A stream that returns one byte per read, so a chunk boundary falls everywhere. */
  final class OneByteAtATime(bytes: Array[Byte]) extends InputStream {
    private val inner = new ByteArrayInputStream(bytes)
    override def read(): Int = inner.read()
    override def read(b: Array[Byte], off: Int, len: Int): Int =
      inner.read(b, off, Math.min(len, 1))
  }

  /** A generated stream: `head`, then `fillerBytes` copies of `filler`, then `tail`. It holds no
    * body bytes, so a test can exceed a limit without an input of that size existing anywhere.
    */
  final class GeneratedStream(head: Array[Byte], filler: Byte, fillerBytes: Long, tail: Array[Byte])
      extends InputStream {
    private val total = head.length.toLong + fillerBytes + tail.length.toLong
    private var position = 0L

    /** How many bytes a reader pulled. */
    def bytesRead: Long = position

    private def byteAt(at: Long): Byte =
      if (at < head.length) head(at.toInt)
      else if (at < head.length + fillerBytes) filler
      else tail((at - head.length - fillerBytes).toInt)

    override def read(): Int =
      if (position >= total) -1
      else {
        val b = byteAt(position) & 0xff
        position += 1L
        b
      }

    override def read(b: Array[Byte], off: Int, len: Int): Int =
      if (position >= total) -1
      else {
        val n = Math.min(len.toLong, total - position).toInt
        var i = 0
        while (i < n) {
          b(off + i) = byteAt(position)
          position += 1L
          i += 1
        }
        n
      }
  }

  def gzip(bytes: Array[Byte]): Array[Byte] = {
    val out = new ByteArrayOutputStream
    val gz = new GZIPOutputStream(out)
    gz.write(bytes)
    gz.close()
    out.toByteArray
  }

  def plainInput(stream: InputStream): DblpInput =
    DblpInput.open("input.xml", stream).fold(r => throw new AssertionError(r.toString), identity)

  def gzipInput(stream: InputStream): DblpInput =
    DblpInput.open("input.xml.gz", stream).fold(r => throw new AssertionError(r.toString), identity)

  def planOf(
      bytes: Array[Byte],
      framing: FramingLimits = limits,
      splitBytes: Long = 1L << 30,
      entities: EntityLimits = entityLimits,
      declarations: Option[DeclarationInput] = None
  ): Either[RunRefusal, FramingPlan] =
    FramingPlanner.plan(
      plainInput(new ByteArrayInputStream(bytes)),
      framing,
      entities,
      splitBytes,
      declarations
    )

  def planned(
      bytes: Array[Byte],
      framing: FramingLimits = limits,
      splitBytes: Long = 1L << 30,
      declarations: Option[DeclarationInput] = None
  ): FramingPlan =
    planOf(bytes, framing, splitBytes, entityLimits, declarations) match {
      case Right(plan)   => plan
      case Left(refusal) => throw new AssertionError("refused: " + refusal)
    }

  def refusalOf(bytes: Array[Byte], framing: FramingLimits = limits): RunRefusal =
    planOf(bytes, framing) match {
      case Left(refusal) => refusal
      case Right(plan)   => throw new AssertionError("planned: " + plan)
    }

  def readRange(
      bytes: Array[Byte],
      plan: FramingPlan,
      range: RecordRange,
      framing: FramingLimits = limits
  ): Vector[FramedRecord] = {
    val reader = new FramedRecordReader(
      new ByteArrayInputStream(bytes),
      0L,
      plan.header,
      range,
      framing,
      -1L
    )
    readAll(reader)
  }

  def readAll(reader: FramedRecordReader): Vector[FramedRecord] = {
    val out = Vector.newBuilder[FramedRecord]
    var more = true
    while (more)
      reader.next() match {
        case Right(Some(record)) => out += record
        case Right(None)         => more = false
        case Left(refusal)       => throw new AssertionError("refused: " + refusal)
      }
    out.result()
  }

  def framed(
      bytes: Array[Byte],
      framing: FramingLimits = limits,
      splitBytes: Long = 1L << 30
  ): Vector[FramedRecord] = {
    val plan = planned(bytes, framing, splitBytes)
    plan.ranges.flatMap(range => readRange(bytes, plan, range, framing))
  }

  def framedText(record: FramedRecord): String = new String(record.retained, StandardCharsets.UTF_8)

  def contextFor(
      plan: FramingPlan,
      run: RunId = runId,
      records: RecordLimits = recordLimits
  ): ExtractionContext =
    ExtractionContext
      .create(
        ExtractionContext.ExtractJob,
        snapshot,
        run,
        plan.offsetBasis,
        plan.header.encoding,
        plan.entityTable,
        records
      )
      .fold(message => throw new AssertionError(message), identity)

  /** Every outcome of a document, through the whole pure pipeline, at design bounds by default. */
  def outcomes(
      bytes: Array[Byte],
      framing: FramingLimits = IngestBounds.framing,
      declarations: Option[DeclarationInput] = None,
      records: RecordLimits = recordLimits,
      run: RunId = runId
  ): Vector[RecordOutcome] = {
    val plan = planned(bytes, framing, declarations = declarations)
    val extractor = new DblpRecordExtractor(contextFor(plan, run, records))
    plan.ranges.flatMap(range => readRange(bytes, plan, range, framing)).map(extractor.extract)
  }

  def outcome(xml: String): RecordOutcome =
    outcomes(utf8(doc(xml))) match {
      case Vector(one) => one
      case other       => throw new AssertionError("expected one record, got " + other)
    }

  def accepted(xml: String): AcceptedRecord =
    outcome(xml) match {
      case value: AcceptedRecord => value
      case other                 => throw new AssertionError("expected acceptance, got " + other)
    }

  def rejected(xml: String): RejectRecord =
    outcome(xml) match {
      case RejectedRecord(reject, _) => reject
      case other                     => throw new AssertionError("expected a reject, got " + other)
    }

  def totals(all: Vector[RecordOutcome]): CounterTally =
    all.foldLeft(CounterTally.empty)((tally, one) => tally.merge(one.tally))

  /** The repository root, from where this class was loaded. It reads nothing else. */
  lazy val repositoryRoot: Path = {
    val location = Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI)
    Iterator
      .iterate(location)(_.getParent)
      .takeWhile(_ != null)
      .find(directory => Files.isRegularFile(directory.resolve("build.sbt")))
      .getOrElse(throw new IllegalStateException("no build.sbt above " + location))
  }

  def repositoryBytes(relative: String): Array[Byte] =
    Files.readAllBytes(repositoryRoot.resolve(relative))

  def resourceStream(name: String): InputStream =
    getClass.getResourceAsStream("/scholarchain/hadoop/" + name)
}
