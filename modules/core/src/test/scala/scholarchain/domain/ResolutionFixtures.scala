package scholarchain.domain

import scholarchain.domain.WireValue._

// Test-only helpers for the Phase 5A resolution vectors under src/test/resources/resolution. The
// vectors were written by modules/core/tools/gen_resolution_vectors.py, which shares no code with
// the Scala implementation. Shared test source: it compiles for core and core212.
object ResolutionFixtures {

  def text(name: String): String = Fixtures.resource("resolution/" + name)

  /** A golden line, its final LF removed. */
  def golden(name: String): String = {
    val t = text(name + ".synthetic.golden.json")
    assert(t.endsWith("\n") && t.indexOf('\n') == t.length - 1, name + " is one LF-terminated line")
    t.stripSuffix("\n")
  }

  def goldenBytes(name: String): Array[Byte] = Utf8.encode(golden(name))

  def goldenObject(name: String): WObject =
    Fixtures.parse(golden(name)) match {
      case o: WObject => o
      case other      => throw new AssertionError("not an object: " + other)
    }

  def vectors(name: String): WireValue = Fixtures.parse(text(name + ".synthetic.json"))

  def member(v: WireValue, key: String): WireValue =
    v match {
      case WObject(fields) =>
        fields.find(_._1 == key).map(_._2).getOrElse(throw new AssertionError("no " + key))
      case other => throw new AssertionError("not an object: " + other)
    }

  def items(v: WireValue): Vector[WireValue] =
    v match {
      case WArray(xs) => xs
      case other      => throw new AssertionError("not an array: " + other)
    }

  def str(v: WireValue): String =
    v match {
      case WString(s) => s
      case other      => throw new AssertionError("not a string: " + other)
    }

  def bool(v: WireValue): Boolean =
    v match {
      case WBool(b) => b
      case other    => throw new AssertionError("not a boolean: " + other)
    }

  def strings(v: WireValue): Vector[String] = items(v).map(str)

  def unhex(h: String): Array[Byte] =
    h.grouped(2).map(b => Integer.parseInt(b, 16).toByte).toArray

  def ok[A](result: Either[Vector[ValidationError], A]): A = Fixtures.ok(result)

  // ---- the synthetic inputs of the vectors, rebuilt in Scala ------------------------------------

  val SnapDblp = "synthetic-dblp-snapshot-1"
  val SnapOa = "synthetic-openalex-snapshot-1"
  val DecisionPolicy = "synthetic-decision-policy-v0"

  def runId(tag: String): RunId = ok(RunId.parse("run-" + ("0" * (32 - tag.length)) + tag))

  val Rid: RunId = runId("5a0e11")
  val DecisionRun: RunId = runId("5a0d10")

  private val ids = vectors("resolution-id-vectors")
  private val inputs = member(ids, "inputs")

  def mention(name: String): MentionId =
    ok(MentionId.parse(str(member(member(inputs, "mentions"), name))))

  val Researcher: ResearcherId = ok(ResearcherId.parse(str(member(inputs, "researcher"))))
  val Author: String = str(member(inputs, "anchor"))

  def dblpSource(record: String = "conf/synthetic/Resolve2024"): SourceRef =
    ok(SourceRef.create(SourceType.Dblp, SnapDblp, record))

  def oaSource: SourceRef = ok(SourceRef.create(SourceType.OpenAlex, SnapOa, "W9000000101"))

  /** Every field of a golden object, by name, as its decoded tree. */
  def field(name: String, key: String): WireValue = member(goldenObject(name), key)

  def idField[A](name: String, key: String, c: IdCompanion[A]): A =
    ok(c.parse(str(field(name, key))))

  def idList[A](name: String, key: String, c: IdCompanion[A]): Vector[A] =
    strings(field(name, key)).map(s => ok(c.parse(s)))
}
