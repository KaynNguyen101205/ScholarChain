package scholarchain.rag.embedding

// LOCAL PREPARATION P8-L1: not an accepted integration contract.
//
// The frozen synthetic fixture `p8-l1-fixture-v1` (record 002 section 2), shipped as the main
// resource embedding/fixtures/p8-l1-fixture-v1.json. The loader verifies the resource bytes against
// the pinned SHA-256 before parsing, so the fixture cannot drift silently.

import java.nio.charset.StandardCharsets

import scala.util.control.NonFatal

import scholarchain.domain.{
  IdHash,
  InstitutionId,
  Provenance,
  ResearcherId,
  RunId,
  SourceRef,
  SourceType,
  TimeWindow,
  TopicId,
  WorkId
}
import scholarchain.storage.embedding.{ContentRevision, EmbeddingWorkUnit, LogicalIndex}

/** One fixture unit: its 1-based number, its source record ID and its typed render input. */
final case class FixtureUnit(number: Int, sourceRecordId: String, input: RenderInput)

/** A loaded fixture and the SHA-256 of its exact resource bytes. */
final case class LoadedFixture(fixtureId: String, sha256: String, units: Vector[FixtureUnit])

/** One work unit built from a fixture unit, with the unit number it came from. */
final case class FixtureWorkUnit(unitNumber: Int, workUnit: EmbeddingWorkUnit)

object FixtureV1 {

  val FixtureId: String = "p8-l1-fixture-v1"
  val SchemaVersion: String = "p8l1-render-fixture-v1"
  val ResourcePath: String = "/embedding/fixtures/p8-l1-fixture-v1.json"

  /** SHA-256 of the frozen resource bytes. */
  val ExpectedSha256: String = "9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2"

  /** The provenance producer of every rendered fixture unit. */
  val Producer: String = "rag-embedding-render"

  /** The fixtures the entry point accepts, by ID. */
  val known: Vector[String] = Vector(FixtureId)

  /** Bytes of the bundled resource. */
  def resourceBytes(): Either[String, Array[Byte]] =
    Option(getClass.getResourceAsStream(ResourcePath)) match {
      case None     => Left("fixture resource " + ResourcePath + " is missing")
      case Some(in) =>
        try Right(in.readAllBytes())
        finally in.close()
    }

  def sha256Hex(bytes: Array[Byte]): String = IdHash.hex(IdHash.sha256(bytes))

  /** Loads the bundled fixture after checking its SHA-256 against [[ExpectedSha256]]. */
  def load(): Either[Vector[String], LoadedFixture] =
    resourceBytes().left.map(Vector(_)).flatMap(loadBytes)

  /** Checks `bytes` against [[ExpectedSha256]] first, then parses them. */
  def loadBytes(bytes: Array[Byte]): Either[Vector[String], LoadedFixture] = {
    val actual = sha256Hex(bytes)
    if (actual != ExpectedSha256)
      Left(
        Vector("fixture " + FixtureId + " SHA-256 " + actual + " differs from " + ExpectedSha256)
      )
    else parse(bytes).map(units => LoadedFixture(FixtureId, actual, units))
  }

  /** Parses fixture bytes strictly: unknown keys, missing keys and invalid IDs are refused. */
  def parse(bytes: Array[Byte]): Either[Vector[String], Vector[FixtureUnit]] =
    try {
      val root = ujson.read(new String(bytes, StandardCharsets.UTF_8))
      val r = new Reader(root, "$")
      r.only(
        "schemaVersion",
        "fixtureId",
        "label",
        "renderPolicyVersion",
        "chunkPolicyVersion",
        "units"
      )
      r.expect("schemaVersion", SchemaVersion)
      r.expect("fixtureId", FixtureId)
      r.str("label")
      r.expect("renderPolicyVersion", RenderV1.Version)
      r.expect("chunkPolicyVersion", ChunkV1.Version)
      val units = r.arr("units").zipWithIndex.map { case (v, i) =>
        unit(new Reader(v, "$.units(" + i + ")"))
      }
      if (units.map(_.number) != (1 to units.size).toVector)
        r.fatal("units", "unit numbers must be 1.." + units.size + " in order")
      Right(units)
    } catch {
      case e: FixtureError => Left(Vector(e.getMessage))
      case NonFatal(e)     => Left(Vector("fixture is not valid JSON: " + e.getMessage))
    }

  private def unit(r: Reader): FixtureUnit = {
    val documentType = r.str("documentType")
    val index = r.str("logicalIndex")
    val common = Vector("unit", "sourceRecordId", "logicalIndex", "documentType")
    val input: RenderInput = documentType match {
      case "researcher-profile" =>
        r.only(
          common ++ Vector(
            "researcher",
            "window",
            "topics",
            "institutions",
            "coauthors",
            "representativeWorks",
            "description"
          )*
        )
        RenderInput.ResearcherProfile(
          researcher(r.obj("researcher")),
          r.optWindow("window"),
          r.arr("topics").map(v => topic(r.child(v, "topics"))),
          r.arr("institutions").map(v => institution(r.child(v, "institutions"))),
          r.arr("coauthors").map(v => researcher(r.child(v, "coauthors"))),
          r.arr("representativeWorks").map(v => work(r.child(v, "representativeWorks"))),
          r.str("description")
        )
      case "collaboration-community" =>
        r.only(
          common ++ Vector(
            "communityId",
            "label",
            "window",
            "members",
            "topics",
            "institutions",
            "description"
          )*
        )
        RenderInput.CollaborationCommunity(
          r.str("communityId"),
          r.str("label"),
          r.optWindow("window"),
          r.arr("members").map(v => researcher(r.child(v, "members"))),
          r.arr("topics").map(v => topic(r.child(v, "topics"))),
          r.arr("institutions").map(v => institution(r.child(v, "institutions"))),
          r.str("description")
        )
      case "representative-paper" =>
        r.only(common ++ Vector("work", "year", "authors", "topics", "syntheticSummary")*)
        RenderInput.RepresentativePaper(
          work(r.obj("work")),
          r.optInt("year"),
          r.arr("authors").map(v => researcher(r.child(v, "authors"))),
          r.arr("topics").map(v => topic(r.child(v, "topics"))),
          r.str("syntheticSummary")
        )
      case "collaboration-path" =>
        r.only(common ++ Vector("researchers", "hopWorks", "window", "description")*)
        RenderInput.CollaborationPath(
          r.arr("researchers").map(v => researcher(r.child(v, "researchers"))),
          r.arr("hopWorks").map { hop =>
            val h = r.child(hop, "hopWorks")
            h.asArr.map(v => work(h.child(v, "hop")))
          },
          r.optWindow("window"),
          r.str("description")
        )
      case "topic-institution-summary" =>
        r.only(
          common ++ Vector("topic", "institution", "window", "researchers", "description")*
        )
        RenderInput.TopicInstitutionSummary(
          r.optObj("topic").map(topic),
          r.optObj("institution").map(institution),
          r.optWindow("window"),
          r.arr("researchers").map(v => researcher(r.child(v, "researchers"))),
          r.str("description")
        )
      case other => r.fatal("documentType", "unknown document type " + other)
    }
    if (input.logicalIndex.name != index)
      r.fatal("logicalIndex", index + " does not match document type " + documentType)
    FixtureUnit(r.int("unit"), r.str("sourceRecordId"), input)
  }

  private def researcher(r: Reader): LabeledResearcher = {
    r.only("id", "label")
    LabeledResearcher(r.parsed("id")(ResearcherId.parse), r.str("label"))
  }
  private def topic(r: Reader): LabeledTopic = {
    r.only("id", "label")
    LabeledTopic(r.parsed("id")(TopicId.parse), r.str("label"))
  }
  private def institution(r: Reader): LabeledInstitution = {
    r.only("id", "label")
    LabeledInstitution(r.parsed("id")(InstitutionId.parse), r.str("label"))
  }
  private def work(r: Reader): LabeledWork = {
    r.only("id", "label")
    LabeledWork(r.parsed("id")(WorkId.parse), r.str("label"))
  }

  // ---- work units -------------------------------------------------------------------------------

  /** The source pointer of a fixture unit. LOCAL ONLY: it names the bundled synthetic fixture. */
  def sourcePointer(fixtureId: String, sourceRecordId: String): String =
    "local-fixture:" + fixtureId + "/" + sourceRecordId

  /** Renders, chunks and wraps every fixture unit, in fixture order. `runId` is the run that
    * renders and embeds (provenance only: it never enters the text, the logical document ID, the
    * content revision or the vector key).
    */
  def workUnits(
      fixture: LoadedFixture,
      runId: RunId
  ): Either[Vector[String], Vector[FixtureWorkUnit]] = {
    val built = fixture.units.map { u =>
      RenderV1
        .render(u.input)
        .left
        .map(_.map("unit " + u.number + ": " + _))
        .flatMap(doc => EmbeddingUnits.build(doc, fixture.fixtureId, u.sourceRecordId, runId))
        .map(_.map(FixtureWorkUnit(u.number, _)))
        .left
        .map(_.map(p => if (p.startsWith("unit ")) p else "unit " + u.number + ": " + p))
    }
    val problems = built.collect { case Left(p) => p }.flatten
    if (problems.nonEmpty) Left(problems) else Right(built.collect { case Right(v) => v }.flatten)
  }

  // ---- strict JSON reading ----------------------------------------------------------------------

  private final class FixtureError(message: String) extends RuntimeException(message)

  private final class Reader(val value: ujson.Value, val path: String) {
    def fatal(key: String, message: String): Nothing =
      throw new FixtureError(path + "." + key + ": " + message)

    private def fields: collection.Map[String, ujson.Value] = value match {
      case o: ujson.Obj => o.value
      case _            => throw new FixtureError(path + ": must be an object")
    }

    def only(keys: String*): Unit = {
      val unknown = fields.keys.toVector.filterNot(keys.contains).sorted
      if (unknown.nonEmpty) fatal(unknown.head, "unknown key")
    }

    private def get(key: String): ujson.Value =
      fields.getOrElse(key, fatal(key, "missing key"))

    def str(key: String): String = get(key) match {
      case ujson.Str(s) => s
      case _            => fatal(key, "must be a string")
    }

    def expect(key: String, expected: String): Unit =
      if (str(key) != expected) fatal(key, "must be " + expected)

    def int(key: String): Int = get(key) match {
      case ujson.Num(n) if n.isWhole && n >= Int.MinValue && n <= Int.MaxValue => n.toInt
      case _ => fatal(key, "must be an integer")
    }

    def optInt(key: String): Option[Int] =
      if (fields.contains(key)) Some(int(key)) else None

    def arr(key: String): Vector[ujson.Value] = get(key) match {
      case ujson.Arr(items) => items.toVector
      case _                => fatal(key, "must be an array")
    }

    def asArr: Vector[ujson.Value] = value match {
      case ujson.Arr(items) => items.toVector
      case _                => throw new FixtureError(path + ": must be an array")
    }

    def obj(key: String): Reader = new Reader(get(key), path + "." + key)

    def optObj(key: String): Option[Reader] =
      if (fields.contains(key)) Some(obj(key)) else None

    def child(v: ujson.Value, key: String): Reader = new Reader(v, path + "." + key + "[]")

    def optWindow(key: String): Option[TimeWindow] = optObj(key).map { w =>
      w.only("startYear", "endYear")
      TimeWindow.create(w.int("startYear"), w.int("endYear")) match {
        case Right(t) => t
        case Left(e)  => fatal(key, e.map(_.toString).mkString("; "))
      }
    }

    def parsed[A](
        key: String
    )(f: String => Either[Vector[scholarchain.domain.ValidationError], A]): A =
      f(str(key)) match {
        case Right(a) => a
        case Left(e)  => fatal(key, e.map(_.toString).mkString("; "))
      }
  }
}

/** Builds storage work units from a rendered document. */
object EmbeddingUnits {

  /** One work unit per `chunk-v1` chunk of `doc`. Every unit carries `render-v1` and `chunk-v1`,
    * provenance from the synthetic source record with the content revision as its text hash, and a
    * LOCAL source pointer.
    */
  def build(
      doc: RenderedDocument,
      fixtureId: String,
      sourceRecordId: String,
      runId: RunId
  ): Either[Vector[String], Vector[EmbeddingWorkUnit]] =
    ChunkV1.split(doc.text).left.map(Vector(_)).flatMap { chunks =>
      SourceRef
        .create(SourceType.ScholarchainDerived, fixtureId, sourceRecordId)
        .left
        .map(_.map(_.toString))
        .flatMap { source =>
          val units = chunks.map { c =>
            val revision = ContentRevision.of(c.text)
            Provenance
              .create(
                FixtureV1.Producer,
                Vector(source),
                None,
                runId,
                Some(doc.renderPolicyVersion),
                None,
                None,
                Some(revision)
              )
              .left
              .map(_.map(_.toString))
              .map { provenance =>
                EmbeddingWorkUnit(
                  logicalIndex = doc.logicalIndex,
                  logicalDocumentId = doc.logicalDocumentId,
                  chunkOrdinal = c.ordinal,
                  documentType = doc.documentType,
                  researcherIds = doc.researcherIds,
                  communityIds = doc.communityIds,
                  workIds = doc.workIds,
                  timeWindow = doc.timeWindow,
                  topicIds = doc.topicIds,
                  institutionIds = doc.institutionIds,
                  provenance = provenance,
                  sourcePointer = FixtureV1.sourcePointer(fixtureId, sourceRecordId),
                  renderPolicyVersion = doc.renderPolicyVersion,
                  chunkPolicyVersion = ChunkV1.Version,
                  text = c.text,
                  contentRevision = revision
                )
              }
          }
          val problems = units.collect { case Left(p) => p }.flatten ++
            units.collect { case Right(u) => u.problems }.flatten
          if (problems.nonEmpty) Left(problems) else Right(units.collect { case Right(u) => u })
        }
    }
}
