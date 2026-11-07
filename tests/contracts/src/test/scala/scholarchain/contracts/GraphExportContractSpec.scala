package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Work order 4J-B-TE-2. Build variant: contractTests, Scala 3, against `core` only (core212 is not
// reachable from contractTests). Compatibility: this file is test-only Scala 3 and touches no
// shared core source.
//
// The independent, contract-level consumer of contracts/graph-export-vectors.independent.json,
// written by tests/contracts/tools/gen_graph_export_vectors.py (4J-B-TE-1, python3 -I -B, standard
// library only) and frozen in docs/agent-runs/phase-04/phase-4j/gates/4j-b/expectations.frozen.sha256
// before the core implementation existed. The file's SHA-256 is checked before any vector is read:
// a changed file aborts the suite. Every assertion goes through the public core API
// (GraphExportManifest, GraphExportContent, GraphExportCanonical, GraphExportPartitions,
// GraphExportPartition and the registries); no core logic is copied here. The vector file is never
// regenerated to match core. A failing test marks a disagreement between core (domain-engineer) and
// the frozen vectors (test-engineer), and is left in place for the orchestrator.
class GraphExportContractSpec extends AnyFunSuite {

  private val resource = "contracts/graph-export-vectors.independent.json"

  /** SHA-256 of the vector file, as pinned in expectations.frozen.sha256. */
  private val PinnedSha256 = "a63c0bc99dde3cf9691741016e7297bc02652150e45861fab114fd5b5e1cdaaf"

  private def sha256Hex(data: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(data).map(b => f"${b & 0xff}%02x").mkString

  private val bytes: Array[Byte] = {
    val stream = getClass.getClassLoader.getResourceAsStream(resource)
    if (stream == null) throw new IllegalStateException(s"missing resource $resource")
    try stream.readAllBytes()
    finally stream.close()
  }

  // The pin is checked before the file is parsed, so no unpinned vector is ever used.
  private val observedSha256: String = sha256Hex(bytes)
  if (observedSha256 != PinnedSha256)
    throw new IllegalStateException(
      s"$resource has SHA-256 $observedSha256, not the frozen $PinnedSha256; no vector is used"
    )

  private val doc: ujson.Value = ujson.read(new String(bytes, StandardCharsets.UTF_8))
  private val vectors: Vector[ujson.Value] = doc("vectors").arr.toVector

  private def name(v: ujson.Value): String = v("name").str
  private def ofKind(k: String): Vector[ujson.Value] = vectors.filter(_("kind").str == k)
  private def strs(v: ujson.Value): Vector[String] = v.arr.toVector.map(_.str)
  private def table(v: ujson.Value): ExportTable = rightE(ExportTable.parse(v("table").str))
  private def isRight(v: ujson.Value): Boolean = v("result").str match {
    case "Right" => true
    case "Left"  => false
    case other   => fail(s"${name(v)}: unknown result $other")
  }

  private val MaskToken = "MASKED-RUN-ID"
  private val ManifestVersion = "graph-export-manifest-v1"

  private def occurrences(text: String, fragment: String): Int =
    text.sliding(fragment.length).count(_ == fragment)

  private def utf8Length(s: String): Long = s.getBytes(StandardCharsets.UTF_8).length.toLong

  // ---------------------------------------------------------------------------------------------
  // The file itself

  test("the vector file is present once, pinned, synthetic and from 4J-B-TE-1") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assertResult(PinnedSha256)(observedSha256)
    assert(doc("synthetic").bool)
    assertResult("4J-B-TE-1")(doc("workOrder").str)
    assertResult("tests/contracts/tools/gen_graph_export_vectors.py")(doc("generator").str)
    assertResult(18)(doc("assumptions").arr.size)
  }

  test("the header counts equal the vectors of each kind: 8 + 99 + 28 + 26 = 161, names unique") {
    val counts = doc("counts").obj
    assertResult(Set("manifestValid", "manifestRefused", "mask", "partition"))(counts.keySet.toSet)
    counts.foreach { case (k, n) => assertResult(n.num.toInt, k)(ofKind(k).size) }
    assertResult(8)(ofKind("manifestValid").size)
    assertResult(99)(ofKind("manifestRefused").size)
    assertResult(28)(ofKind("mask").size)
    assertResult(26)(ofKind("partition").size)
    assertResult(161)(vectors.size)
    assertResult(vectors.size)(vectors.map(name).distinct.size)
  }

  test("the header's empty-content digest is core's, and the SHA-256 of zero bytes") {
    assertResult(doc("emptyContentDigest").str)(GraphExportCanonical.EmptyContentDigest)
    assertResult("sha256:" + sha256Hex(Array.emptyByteArray))(doc("emptyContentDigest").str)
    assertResult(MaskToken)(GraphExportCanonical.MaskToken)
  }

  // ---------------------------------------------------------------------------------------------
  // Registries

  test("GraphExportContracts holds only graph-export-manifest-v1") {
    assertResult(Vector(GraphExportManifest))(GraphExportContracts.records)
    assertResult(Vector(ManifestVersion))(GraphExportContracts.schemaVersions)
    assertResult(ManifestVersion)(GraphExportManifest.schemaVersion)
    assertResult(Vector(ManifestVersion))(GraphExportManifest.supportedSchemaVersions)
  }

  test("DomainContracts is unchanged at the same 20 records, and no other registry gained one") {
    assertResult(
      Vector(
        WorkRecord,
        AuthorMention,
        CanonicalResearcher,
        AuthorshipRecord,
        PublicationTeam,
        CoauthorPairCandidate,
        CoauthorEdge,
        ResearcherMetrics,
        Venue,
        Institution,
        Topic,
        Provenance,
        MatchDecision,
        GraphNode,
        GraphEdge,
        EvidenceItem,
        EvidenceBundle,
        QueryPlan,
        AnswerClaim,
        AnswerResponse
      )
    )(DomainContracts.records)
    assertResult(20)(DomainContracts.records.size)
    assertResult(20)(DomainContracts.schemaVersions.distinct.size)
    val others: Vector[WireCodec[_]] =
      DomainContracts.records ++ SourceAssertionContracts.records ++
        ExactIdentifierContracts.records ++ CandidateContracts.records
    assert(!others.contains(GraphExportManifest))
    val otherVersions = DomainContracts.schemaVersions ++ SourceAssertionContracts.schemaVersions ++
      ExactIdentifierContracts.schemaVersions ++ CandidateContracts.schemaVersions
    assert(!otherVersions.contains(ManifestVersion))
    assertResult(2)(SourceAssertionContracts.records.size)
    assertResult(3)(ExactIdentifierContracts.records.size)
    assertResult(5)(CandidateContracts.records.size)
  }

  // ---------------------------------------------------------------------------------------------
  // manifestValid: decode, write back byte for byte, and keep `content` free of run values

  /** The closed key sets of `content` (A-2), a table (A-4), a partition (A-5) and an entry of
    * `nonIdentityFields` (A-9), in wire order.
    */
  private val ContentKeys = Vector(
    "level",
    "source",
    "snapshot",
    "evidenceClass",
    "matchDecisions",
    "upstreamPolicyVersion",
    "exportPolicyVersion",
    "partitionColumn",
    "nullPartitionValue",
    "maskToken",
    "tables",
    "workNodeCount",
    "mentionNodeCount",
    "authoredEdgeCount",
    "mentionPairEdgeCount",
    "isolatedMentionCount",
    "zeroAuthorWorkCount",
    "nonIdentityFields"
  )
  private val TableKeys = Vector(
    "name",
    "recordSchemaVersion",
    "rowUnit",
    "rowCount",
    "maskedPaths",
    "maskedDigest",
    "partitions"
  )
  private val PartitionKeys = Vector("value", "rowCount")
  private val NonIdentityKeys = Vector("paths", "label")

  private val RunIdShape = "run-[0-9a-f]{32}".r
  private val ClockShape = "[0-9]{4}-[0-9]{2}-[0-9]{2}[T ][0-9]{2}:[0-9]{2}".r

  private def stringsIn(v: ujson.Value): Vector[String] = v match {
    case ujson.Str(s) => Vector(s)
    case ujson.Arr(a) => a.toVector.flatMap(stringsIn)
    case ujson.Obj(o) => o.values.toVector.flatMap(stringsIn)
    case _            => Vector.empty
  }

  /** The reasons, if any, that a decoded manifest's `content` carries a path or run value. */
  private def contentLeaks(text: String, m: GraphExportManifest): Vector[String] = {
    val out = Vector.newBuilder[String]
    val c = ujson.read(text)("content")
    if (c.obj.keys.toVector != ContentKeys) out += s"content keys ${c.obj.keys.toVector}"
    c("tables").arr.foreach { t =>
      if (t.obj.keys.toVector != TableKeys) out += s"table keys ${t.obj.keys.toVector}"
      t("partitions").arr.foreach { p =>
        if (p.obj.keys.toVector != PartitionKeys) out += s"partition keys ${p.obj.keys.toVector}"
      }
    }
    c("nonIdentityFields").arr.foreach { f =>
      if (f.obj.keys.toVector != NonIdentityKeys) out += s"nonIdentity keys ${f.obj.keys.toVector}"
    }
    val contentText = GraphExportContent.write(m.content)
    if (!text.contains("\"content\":" + contentText + ",\"run\":"))
      out += "content does not write back to the vector's own content bytes"
    val r = m.run
    val runValues: Vector[String] =
      Vector(
        r.exportRunId.value,
        r.producingCommit,
        r.exportJobCompletionSha256,
        r.upstream.runId.value,
        r.upstream.runCompletionSha256,
        r.upstream.runOutcomeSha256,
        r.upstream.runManifestSha256,
        r.upstream.jobCompletionSha256s.dblpExtractJob,
        r.upstream.jobCompletionSha256s.publicationTeamJob,
        r.upstream.jobCompletionSha256s.coauthorPairExpansionJob
      ) ++ r.files.flatMap(f => Vector(f.path, f.sha256))
    runValues.filter(contentText.contains).foreach(x => out += s"run value in content: $x")
    stringsIn(c).foreach { s =>
      if (RunIdShape.findFirstIn(s).isDefined) out += s"RunId in content: $s"
      if (ClockShape.findFirstIn(s).isDefined) out += s"timestamp in content: $s"
      if (s.startsWith("/") || s.startsWith("./") || s.startsWith("~")) out += s"path: $s"
      if (s.contains("\\") || s.contains("://")) out += s"path or URI: $s"
      if (s.contains("part-r-") || s.contains(GraphExportPartitions.Column + "="))
        out += s"file path fragment: $s"
      if (ExportTable.values.exists(t => s.startsWith(t.wire + "/"))) out += s"table path: $s"
    }
    out.result()
  }

  ofKind("manifestValid").foreach { v =>
    test(
      s"manifestValid ${name(v)}: decodes, writes back byte for byte, content holds no run value"
    ) {
      val text = v("text").str
      assert(v("canonical").bool, name(v))
      assertResult(v("sha256").str, name(v))(
        "sha256:" + sha256Hex(text.getBytes(StandardCharsets.UTF_8))
      )
      val m = right(GraphExportManifest.read(text), name(v))
      assertResult(text, name(v))(GraphExportManifest.write(m))
      assertResult(ManifestVersion)(m.schemaVersion)
      assertResult(ExportTable.values, name(v))(m.content.tables.map(_.name))
      m.content.tables.filter(_.rowCount == 0L).foreach { t =>
        assertResult(GraphExportCanonical.EmptyContentDigest, name(v))(t.maskedDigest)
        assert(t.partitions.isEmpty, name(v))
      }
      assertResult(Vector.empty[String], name(v))(contentLeaks(text, m))
    }
  }

  test("adding a clock or path field to content is refused for every valid manifest") {
    val additions = Vector(
      "\"createdAt\":\"2026-11-06T12:00:00Z\"",
      "\"exportPath\":\"s3://bucket/graph-export\"",
      "\"exportRunId\":\"run-00000000000000000000000000000001\""
    )
    ofKind("manifestValid").foreach { v =>
      additions.foreach { a =>
        val mutated =
          replaceOnce(v("text").str, "\"level\":\"MENTION\"", "\"level\":\"MENTION\"," + a)
        left(GraphExportManifest.read(mutated), s"${name(v)} + $a")
      }
    }
  }

  test("a different export run leaves content byte-identical (content is run-invariant)") {
    ofKind("manifestValid").foreach { v =>
      val text = v("text").str
      val m = right(GraphExportManifest.read(text), name(v))
      val runId = m.run.exportRunId.value
      // exportRunId and provenance.runId change together; nothing else in the text holds it.
      assertResult(2, name(v))(occurrences(text, "\"" + runId + "\""))
      val other = "run-" + "f" * 32
      assert(runId != other)
      val moved = right(GraphExportManifest.read(text.replace(runId, other)), name(v))
      assertResult(other)(moved.run.exportRunId.value)
      assertResult(GraphExportContent.write(m.content), name(v))(
        GraphExportContent.write(moved.content)
      )
    }
  }

  // ---------------------------------------------------------------------------------------------
  // manifestRefused

  ofKind("manifestRefused").foreach { v =>
    test(s"manifestRefused ${name(v)}: Left (${v("rule").str})") {
      val errors = left(GraphExportManifest.read(v("text").str), name(v))
      assert(errors.nonEmpty, name(v))
    }
  }

  // ---------------------------------------------------------------------------------------------
  // mask

  private def mask(op: String): Vector[ujson.Value] =
    ofKind("mask").filter(_("operation").str == op)

  test(
    "the mask vectors are 6 maskLine Right, 6 maskLine Left, 7 digest, 4 digestPair, 5 builder"
  ) {
    assertResult(12)(mask("maskLine").size)
    assertResult(6)(mask("maskLine").count(isRight))
    assertResult(7)(mask("digest").size)
    assertResult(4)(mask("digestPair").size)
    assertResult(5)(mask("builder").size)
    assertResult(Set("maskLine", "digest", "digestPair", "builder"))(
      ofKind("mask").map(_("operation").str).toSet
    )
  }

  mask("maskLine").foreach { v =>
    test(s"mask ${name(v)}: maskLine is ${v("result").str}") {
      val input = v("input").str
      val got = GraphExportCanonical.maskLine(table(v), input)
      if (isRight(v)) {
        val masked = right(got, name(v))
        assertResult(v("masked").str, name(v))(masked)
        assertResult(v("maskedCount").num.toInt, name(v))(
          occurrences(masked, "\"" + MaskToken + "\"") - occurrences(input, "\"" + MaskToken + "\"")
        )
        // MASKED-RUN-ID is not a RunId, so a masked row cannot be masked again.
        left(GraphExportCanonical.maskLine(table(v), masked), name(v) + " re-masked")
      } else left(got, name(v))
    }
  }

  mask("digest").foreach { v =>
    test(s"mask ${name(v)}: canonical content and digest are ${v("result").str} as frozen") {
      val t = table(v)
      val input = strs(v("input"))
      if (isRight(v)) {
        val sorted = strs(v("sortedMasked"))
        assertResult(sorted, name(v))(right(GraphExportCanonical.canonicalLines(t, input), name(v)))
        assertResult(Right(v("digest").str), name(v))(GraphExportCanonical.digest(t, input))
        assertResult(v("contentBytes").num.toLong, name(v))(sorted.map(utf8Length(_) + 1L).sum)
        // Frozen order check, written here with the JDK: non-decreasing unsigned UTF-8.
        sorted.zip(sorted.drop(1)).foreach { case (a, b) =>
          assert(utf8Compare(a, b) <= 0, name(v))
        }
        // The frozen canonical lines streamed through core's builder give the same digest and size.
        val b = GraphExportCanonical.newBuilder()
        sorted.foreach(l => assert(b.add(l).isRight, name(v)))
        assertResult(sorted.size.toLong, name(v))(b.lineCount)
        assertResult(v("contentBytes").num.toLong, name(v))(b.byteCount)
        assertResult(Right(v("digest").str), name(v))(b.result())
        if (v.obj.contains("utf16OrderDigestMustNotEqual"))
          assert(v("utf16OrderDigestMustNotEqual").str != v("digest").str, name(v))
      } else {
        left(GraphExportCanonical.canonicalLines(t, input), name(v))
        left(GraphExportCanonical.digest(t, input), name(v))
      }
    }
  }

  mask("digestPair").foreach { v =>
    test(s"mask ${name(v)}: digests are ${if (v("digestsEqual").bool) "equal" else "different"}") {
      val t = table(v)
      val a = right(GraphExportCanonical.digest(t, strs(v("inputA"))), name(v) + " A")
      val b = right(GraphExportCanonical.digest(t, strs(v("inputB"))), name(v) + " B")
      assertResult(v("digestA").str, name(v))(a)
      assertResult(v("digestB").str, name(v))(b)
      assertResult(v("digestsEqual").bool, name(v))(a == b)
      assert(strs(v("inputA")) != strs(v("inputB")), name(v))
    }
  }

  mask("builder").foreach { v =>
    test(s"mask ${name(v)}: the streaming builder is ${v("result").str}") {
      val input = strs(v("input"))
      val b = GraphExportCanonical.newBuilder()
      val adds = input.map(b.add)
      val result = b.result()
      if (isRight(v)) {
        assert(adds.forall(_.isRight), name(v))
        assertResult(input.size.toLong, name(v))(b.lineCount)
        assertResult(input.map(utf8Length(_) + 1L).sum, name(v))(b.byteCount)
        assertResult(Right(v("digest").str), name(v))(result)
      } else {
        assert(adds.exists(_.isLeft), name(v))
        left(result, name(v))
      }
    }
  }

  // ---------------------------------------------------------------------------------------------
  // partition

  private def partition(op: String): Vector[ujson.Value] =
    ofKind("partition").filter(_("operation").str == op)

  test("the partition vectors are 8 yearToLabel, 17 labelValid and 1 labelOrder") {
    assertResult(8)(partition("yearToLabel").size)
    assertResult(17)(partition("labelValid").size)
    assertResult(1)(partition("labelOrder").size)
  }

  partition("yearToLabel").foreach { v =>
    test(s"partition ${name(v)}: GraphExportPartitions.label is ${v("result").str}") {
      val year = v("year") match {
        case ujson.Null => None
        case n          => Some(n.num.toInt)
      }
      val got = GraphExportPartitions.label(year)
      if (isRight(v)) {
        assertResult(Right(v("label").str), name(v))(got)
        assertResult(Right(v("directory").str), name(v))(
          GraphExportPartitions.directory(v("label").str)
        )
      } else left(got, name(v))
    }
  }

  partition("labelValid").foreach { v =>
    test(s"partition ${name(v)}: label valid is ${v("valid").bool}") {
      val label = v("label").str
      val valid = v("valid").bool
      assertResult(valid, name(v))(GraphExportPartitions.isValidLabel(label))
      assertResult(valid, name(v))(GraphExportPartition.create(label, 1L).isRight)
      assertResult(valid, name(v))(GraphExportPartitions.directory(label).isRight)
    }
  }

  partition("labelOrder").foreach { v =>
    test(s"partition ${name(v)}: labels sort by unsigned UTF-8, null token last") {
      val sorted = strs(v("sorted"))
      assertResult(sorted, name(v))(GraphExportPartitions.sorted(strs(v("input"))))
      assertResult(GraphExportPartitions.NullValue)(sorted.last)
      sorted.zip(sorted.drop(1)).foreach { case (a, b) => assert(utf8Compare(a, b) < 0, name(v)) }
    }
  }
}
