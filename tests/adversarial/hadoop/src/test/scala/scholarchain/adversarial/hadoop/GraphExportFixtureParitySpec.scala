package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{GraphExportCanonical, GraphExportManifest, WireJson, WireValue}
import scholarchain.domain.WireValue._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport.measure
import GraphExportAdversarialSupport._

// Fixture parity, criteria 13, 14 and 15.4 (phase-4j 12 section 7.4, 14 B-7 (c), 16 C-1), and F5
// (phase-4j 23 section 5): work order 4J-E-TE-1.
//
// For S2 and S1 the DBLP pipeline runs over the tracked sample with the pinned upstream RunId and
// snapshot of 22 (S1 with its declarations), then the current J09 runs with its pinned RunId. Its
// output is read only through PublicationGate.openGraphExport. The tracked Spark fixtures, produced
// by the pre-repair 4J-C code, are read as files from the repository root (14 B-15) and never
// written.
//
// F5 compares each table's masked digest by three named paths:
//   P1  core GraphExportCanonical.digest over the lines the gate accepted;
//   P2  GraphExportIndependentOracle.digest: this tree's own tree-walk mask, unsigned sort and SHA-256,
//       which calls no core masking, sorting or rendering;
//   P3  the frozen expected file's value (22, SHA-256 9a3ddcf6...6090d4).
// All three must equal the fixture manifest's maskedDigest, and the run's own. The synthetic input
// (NFD, CJK, U+1D504 and U+FF21 names) has no Spark fixture, so its P1, P2 and P3 are compared with
// each other and with its run's manifest.
//
// Owner of any production failure here: hadoop-engineer (J09, the gate) or domain-engineer (core).
class GraphExportFixtureParitySpec extends AnyFunSuite {

  private val O = GraphExportIndependentOracle

  // ---- the frozen oracle ------------------------------------------------------------------------

  private val ExpectedPath =
    "tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json"
  private val ExpectedSha =
    "sha256:9a3ddcf66d6abe01e8986222c608a4a6144aebe4e7805a0d026642a69e6090d4"

  private lazy val expectedBytes: Array[Byte] =
    Files.readAllBytes(repositoryRoot.resolve(ExpectedPath))
  private lazy val expected: ujson.Value =
    ujson.read(new String(expectedBytes, StandardCharsets.UTF_8))

  private def expectedInput(name: String): ujson.Value =
    expected("inputs").arr.find(_("name").str == name).get

  private def expectedTable(name: String, table: String): ujson.Value =
    expectedInput(name)("tables").arr.find(_("name").str == table).get

  private def expectedLines(name: String): Map[(String, String), Vector[String]] =
    expectedInput(name)("tables").arr.toVector.flatMap { t =>
      t("partitions").arr.toVector.map(p =>
        (t("name").str, p("value").str) -> p("lines").arr.toVector.map(_.str)
      )
    }.toMap

  // ---- the tracked fixtures (29; gates/4j-d/fixture-copy.sha256) ---------------------------------

  final case class Fixture(
      input: Input,
      dir: String,
      manifestSha: String,
      provenanceSha: String,
      partFiles: Int,
      sampleId: String,
      sourceBytes: Long,
      sourceSha: String,
      declarations: Option[(String, Long, String)],
      orcidAssertions: Int,
      exportRunRoot: String
  ) {
    def root: Path = repositoryRoot.resolve(dir)
  }

  private val S2Fixture = Fixture(
    S2,
    "modules/spark/src/test/resources/graph-export",
    "sha256:ea14826e85a056282dadd978170b7314d429bc7c3c65c8dfb17bb25b132d67c5",
    "sha256:35ea2d2dfca7497e72d31b5d075a8d85658eba890ae887a707d634162917d9bd",
    35,
    "dblp-real-prefix-subset-v2",
    3513L,
    "sha256:93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4",
    None,
    1,
    "modules/hadoop/target/4j/fixture-runs/s2/export/snapshot=2026-10-03/" +
      "run=run-0000000000000000000000004a020e01/GraphCandidateExportJob/output"
  )

  private val S1Fixture = Fixture(
    S1,
    "modules/spark/src/test/resources/graph-export-s1",
    "sha256:9a6660bee3e8fdb7d02221e42639a8526ede69074f19fb5bd25b451e60e760a4",
    "sha256:77ee72ed30155c08caff916252e48f73e50705792ee808bb510596d63a09e5f6",
    59,
    "dblp-raw-verbatim-subset-v1",
    18792L,
    "sha256:5a13aa9d6f497bae89e678d176ca6e90cec5072a7c149c6b3701de76731ef34d",
    Some(
      (
        "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd",
        2704L,
        "sha256:07a01ab6dda1135d2d0f9bfb12ea80e878b8e0d858e018a992b4d5d70bb07ba7"
      )
    ),
    13,
    "modules/hadoop/target/4j/fixture-runs/s1/export/snapshot=2026-10-03-raw-s1/" +
      "run=run-0000000000000000000000004a010e01/GraphCandidateExportJob/output"
  )

  private val Fixtures = Vector(S2Fixture, S1Fixture)

  private def sha(bytes: Array[Byte]): String = O.sha256(bytes)
  private def shaOf(path: Path): String = sha(Files.readAllBytes(path))

  private def fixtureManifestText(f: Fixture): String =
    text(f.root.resolve(GraphExportManifest.FileName))

  private def fixtureManifest(f: Fixture): GraphExportManifest =
    GraphExportManifest
      .read(fixtureManifestText(f))
      .fold(e => throw new AssertionError(e.mkString), identity)

  /** The fixture's lines per table and partition, read as files by the paths its manifest lists. */
  private def fixtureLines(f: Fixture): Map[(String, String), Vector[String]] =
    fixtureManifest(f).run.files
      .groupBy(x => (x.table.wire, x.partitionValue))
      .map { case (k, fs) => k -> fs.flatMap(x => strictLines(f.root.resolve(x.path))) }

  private def multiset(lines: Vector[String]): Vector[String] = lines.sorted

  private def published(p: Pinned): GraphExportPublished = p.j09.published

  /** The manifest text the gate accepted, checked against the SHA-256 the gate read at G3. */
  private def gateManifestText(p: GraphExportPublished): String = {
    val file = java.nio.file.Paths.get(p.exportRoot.toUri).resolve(GraphExportManifest.FileName)
    val bytes = Files.readAllBytes(file)
    assertResult(p.manifestSha256)(sha(bytes))
    new String(bytes, StandardCharsets.UTF_8)
  }

  private def nonAscii(lines: Vector[String]): Int =
    lines.count(l => l.exists(_ > 0x7f))

  // ---- pins -------------------------------------------------------------------------------------

  test("the frozen oracle is the pinned file, read only (22: SHA-256 9a3ddcf6...6090d4)") {
    assertResult(ExpectedSha)(sha(expectedBytes))
    assertResult(Vector("S2", "S1", "SYNTHETIC", "SEED"))(
      expected("inputs").arr.toVector.map(_("name").str)
    )
    for (i <- Vector(S2, S1, Synthetic, Seed)) {
      val pins = expectedInput(i.name)("pinnedRunIds")
      assertResult(i.upstreamRunId.value)(pins("upstreamRunId").str)
      assertResult(i.exportRunId.value)(pins("exportRunId").str)
      assertResult(i.altUpstreamRunId.value)(pins("alternateUpstreamRunId").str)
      assertResult(i.altExportRunId.value)(pins("alternateExportRunId").str)
      assertResult(i.snapshot)(expectedInput(i.name)("snapshot").str)
      assertResult(i.evidence.wire)(expectedInput(i.name)("evidenceClass").str)
      assertResult(i.path)(expectedInput(i.name)("input")("path").str)
    }
  }

  // ---- fixture-provenance.json, read strictly ----------------------------------------------------

  private val ProvenanceKeys = Vector(
    "kind",
    "fixture",
    "fixtureRoot",
    "writtenBy",
    "workOrder",
    "authority",
    "source",
    "declarations",
    "evidenceClass",
    "snapshot",
    "level",
    "upstreamRunId",
    "exportRunId",
    "upstreamPolicyVersion",
    "exportPolicyVersion",
    "producingCommit",
    "producingTree",
    "sourceExportRoot",
    "graphExportManifestSha256",
    "fixtureRuns",
    "handoff",
    "copied",
    "excluded",
    "retention",
    "orcidAttribution",
    "graphSemantics"
  )

  private def keysOf(v: WireValue): Vector[String] = v match {
    case WObject(fields) => fields.map(_._1)
    case other           => fail("not an object: " + other)
  }

  for (f <- Fixtures)
    test(s"${f.input.name}: fixture-provenance.json read strictly; its digests are the samples'") {
      val path = f.root.resolve("fixture-provenance.json")
      assertResult(f.provenanceSha)(shaOf(path))
      // WireJson refuses duplicate keys and trailing text: a strict parse.
      val tree = WireJson.parse(text(path)).fold(e => fail(e.mkString), identity)
      assertResult(ProvenanceKeys)(keysOf(tree))
      val p = ujson.read(text(path))
      assertResult("graph-export-fixture-provenance")(p("kind").str)
      assertResult(f.input.name)(p("fixture").str)
      assertResult(f.dir)(p("fixtureRoot").str)
      assertResult("spark-engineer")(p("writtenBy").str)
      assertResult("4J-D-SE-1")(p("workOrder").str)
      assertResult(Vector("path", "sha256"))(keysOf(getAt(tree, List("authority"))))
      assertResult("docs/agent-runs/phase-04/phase-4j/27-order-4j-d.txt")(
        p("authority")("path").str
      )
      assertResult(Vector("sampleId", "path", "bytes", "sha256"))(
        keysOf(getAt(tree, List("source")))
      )
      assertResult(f.sampleId)(p("source")("sampleId").str)
      assertResult(f.input.path)(p("source")("path").str)
      assertResult(f.sourceBytes)(p("source")("bytes").num.toLong)
      assertResult(f.sourceSha)(p("source")("sha256").str)
      f.declarations match {
        case None                        => assert(p("declarations").isNull)
        case Some((dPath, dBytes, dSha)) =>
          assertResult(Vector("path", "bytes", "sha256"))(keysOf(getAt(tree, List("declarations"))))
          assertResult(dPath)(p("declarations")("path").str)
          assertResult(dBytes)(p("declarations")("bytes").num.toLong)
          assertResult(dSha)(p("declarations")("sha256").str)
      }
      assertResult(f.input.evidence.wire)(p("evidenceClass").str)
      assertResult(f.input.snapshot)(p("snapshot").str)
      assertResult("MENTION")(p("level").str)
      assertResult(f.input.upstreamRunId.value)(p("upstreamRunId").str)
      assertResult(f.input.exportRunId.value)(p("exportRunId").str)
      assertResult("dblp-slice-v2")(p("upstreamPolicyVersion").str)
      assertResult("graph-export-v1")(p("exportPolicyVersion").str)
      assertResult(ProducingCommit)(p("producingCommit").str)
      assert(p("producingTree").str.contains("pre-repair 4J-C J09 code"))
      assertResult(f.exportRunRoot)(p("sourceExportRoot").str)
      assertResult(f.manifestSha)(p("graphExportManifestSha256").str)
      assertResult("docs/agent-runs/phase-04/phase-4j/gates/4j-c/fixture-runs.sha256")(
        p("fixtureRuns")("path").str
      )
      assertResult("sha256:aac6e022f516fec0e41aeb2d8fc6deb36e35e25441729e687fab7327cfba2358")(
        p("fixtureRuns")("sha256").str
      )
      assertResult(96L)(p("fixtureRuns")("entries").num.toLong)
      assertResult(f.partFiles.toLong)(p("copied")("partFiles").num.toLong)
      assertResult(
        Vector(
          "run-manifest.json",
          "run-outcome.json",
          "job-completion.json",
          "_SUCCESS",
          ".crc sidecars",
          "_*.tmp",
          "_*.revoked",
          "the upstream dblp run tree",
          "hadoop-tmp"
        )
      )(p("excluded").arr.toVector.map(_.str))
      assert(p("orcidAttribution").str.endsWith(s"in this fixture: ${f.orcidAssertions}."))
      for (k <- Vector("retention", "graphSemantics")) assert(p(k).str.nonEmpty, k)
      // The input digests equal the tracked samples.
      val sample = Files.readAllBytes(f.input.file)
      assertResult((f.sourceBytes, f.sourceSha))((sample.length.toLong, sha(sample)))
      f.declarations.foreach { case (dPath, dBytes, dSha) =>
        val d = Files.readAllBytes(repositoryRoot.resolve(dPath))
        assertResult((dBytes, dSha))((d.length.toLong, sha(d)))
      }
      // And they are the frozen expected file's input digests.
      val e = expectedInput(f.input.name)
      assertResult(f.sourceSha)(e("input")("sha256").str)
      assertResult(f.sourceBytes)(e("input")("bytes").num.toLong)
    }

  // ---- criterion 14: the exact file set and no absolute path ------------------------------------

  private def relative(root: Path, p: Path): String = root.relativize(p).toString

  for (f <- Fixtures)
    test(s"${f.input.name}: criterion 14, the exact fixture file set of 14 B-7 (c)") {
      val walk = VanishTolerance.walkTolerant(f.root, VanishTolerance.vanishableRootOf(f.root))
      assert(walk.entries.forall(_.kind != VanishTolerance.Kind.Other), "no link or special file")
      val files = walk.files.map(relative(f.root, _)).toSet
      val dirs = walk.directories.filter(_ != f.root).map(relative(f.root, _)).toSet
      assertResult(f.manifestSha)(shaOf(f.root.resolve(GraphExportManifest.FileName)))
      val m = fixtureManifest(f)
      val listed = m.run.files.map(_.path).toSet
      assertResult(f.partFiles)(listed.size)
      assertResult(listed ++ Set(GraphExportManifest.FileName, "fixture-provenance.json"))(files)
      assertResult(f.partFiles + 2)(files.size)
      val wantDirs = listed.flatMap { p =>
        val s = p.split("/")
        Set(s(0), s(0) + "/" + s(1))
      }
      assertResult(wantDirs)(dirs)
      // Nothing hidden or underscore-named at any level: no .crc, _SUCCESS, _*.tmp, _*.revoked.
      val names = (files ++ dirs).flatMap(_.split("/"))
      assertResult(Set.empty[String])(names.filter(n => n.startsWith(".") || n.startsWith("_")))
      for (absent <- Vector("run-manifest.json", "run-outcome.json", "job-completion.json"))
        assert(!names.contains(absent), absent)
      // Every listed part file is byte for byte what the manifest names.
      for (x <- m.run.files) {
        val bytes = Files.readAllBytes(f.root.resolve(x.path))
        assertResult((x.bytes, x.sha256), x.path)((bytes.length.toLong, sha(bytes)))
      }
    }

  private val AbsoluteText = Vector(
    "\"/".r, // a JSON string that starts with '/'
    "file:/".r,
    "[A-Za-z]:\\\\".r,
    "/home/".r,
    "/tmp/".r,
    "/Users/".r,
    "/mnt/".r
  )

  private def strings(v: WireValue): Vector[String] = v match {
    case WString(s)      => Vector(s)
    case WArray(items)   => items.flatMap(strings)
    case WObject(fields) => fields.flatMap { case (k, x) => k +: strings(x) }
    case _               => Vector.empty
  }

  private def absoluteLike(s: String): Boolean =
    s.startsWith("/") || s.startsWith("file:") || s.matches("^[A-Za-z]:[\\\\/].*") ||
      s.contains(repositoryRoot.toString)

  for (f <- Fixtures)
    test(s"${f.input.name}: criterion 14, no absolute path at the text and the JSON level") {
      val walk = VanishTolerance.walkTolerant(f.root, VanishTolerance.vanishableRootOf(f.root))
      var jsonValues = 0L
      for (file <- walk.files) {
        val t = text(file)
        assert(!t.contains(repositoryRoot.toString), file)
        for (r <- AbsoluteText) assertResult(None, s"$file: $r")(r.findFirstIn(t))
        val docs =
          if (file.getFileName.toString.endsWith(".json")) Vector(t) else strictLines(file)
        for (d <- docs) {
          val values =
            strings(WireJson.parse(d).fold(e => fail(file.toString + ": " + e.mkString), identity))
          jsonValues += values.size
          assertResult(Vector.empty[String], file)(values.filter(absoluteLike))
        }
      }
      measure(
        s"4J-E criterion14 fixture=${f.input.name} files=${walk.files.size} " +
          s"jsonStringsChecked=$jsonValues absolute=0"
      )
    }

  // ---- parity ------------------------------------------------------------------------------------

  private def pinnedOf(f: Fixture): Pinned = if (f eq S2Fixture) s2Pinned else s1Pinned

  for (f <- Fixtures)
    test(s"${f.input.name}: parity with the fixture per table and partition (criteria 13, 15.4)") {
      val run = pinnedOf(f)
      assertResult(f.input.exportRunId)(run.j09.runId)
      assertResult(f.input.upstreamRunId)(run.upstream.runId)
      val p = published(run)
      val ours = gateLines(p)
      val theirs = fixtureLines(f)
      // The partition sets, then each partition's unmasked sorted line multiset.
      assertResult(theirs.keySet)(ours.keySet)
      for (k <- theirs.keySet.toVector.sorted)
        assertResult(multiset(theirs(k)), k)(multiset(ours(k)))
      // And both equal the frozen predicted lines (22), partition by partition.
      val frozen = expectedLines(f.input.name)
      assertResult(frozen.keySet)(ours.keySet)
      for (k <- frozen.keySet) assertResult(multiset(frozen(k)), k)(multiset(ours(k)))
      // content, byte for byte: the fixture's, ours and the frozen predicted content.
      val ourText = gateManifestText(p)
      val ourContent = O.memberText(ourText, "content")
      val fixtureContent = O.memberText(fixtureManifestText(f), "content")
      assert(
        java.util.Arrays.equals(O.utf8(fixtureContent), O.utf8(ourContent)),
        "content differs"
      )
      assertResult(expectedInput(f.input.name)("manifestContent")("text").str)(ourContent)
      assertResult(expectedInput(f.input.name)("manifestContent")("sha256").str)(
        sha(O.utf8(ourContent))
      )
      // run, for shape: same keys in the same order at every level, same kinds, same list lengths.
      val ourRun = O.parse(O.memberText(ourText, "run"))
      val fixtureRun = O.parse(O.memberText(fixtureManifestText(f), "run"))
      val diffs = O.differences(fixtureRun, ourRun)
      assertResult(Vector.empty[String])(diffs.map(_._1).filter(_.endsWith("!shape")))
      measure(
        s"4J-E parity input=${f.input.name} partitions=${ours.size} " +
          s"lines=${ours.values.map(_.size).sum} contentBytes=${O.utf8(ourContent).length} " +
          s"contentEqual=true runShapeEqual=true runLeafDiffs=${diffs.map(_._1).mkString("[", ",", "]")}"
      )
    }

  for (f <- Fixtures)
    test(s"${f.input.name}: the current J09 writes part files byte-identical to the fixture's") {
      val run = pinnedOf(f)
      val p = published(run)
      val ours = p.manifest.run.files.map(x => (x.table.wire, x.path, x.bytes, x.sha256))
      val theirs = fixtureManifest(f).run.files.map(x => (x.table.wire, x.path, x.bytes, x.sha256))
      assertResult(theirs)(ours)
      val root = java.nio.file.Paths.get(p.exportRoot.toUri)
      for (x <- p.manifest.run.files)
        assert(
          java.util.Arrays.equals(
            Files.readAllBytes(f.root.resolve(x.path)),
            Files.readAllBytes(root.resolve(x.path))
          ),
          x.path
        )
      val ourText = gateManifestText(p)
      measure(
        s"4J-E byte-identity input=${f.input.name} partFiles=${ours.size} " +
          s"allPartFilesByteEqual=true manifestByteEqual=${ourText == fixtureManifestText(f)} " +
          s"ourManifestSha=${p.manifestSha256} fixtureManifestSha=${f.manifestSha}"
      )
    }

  // ---- F5: three named paths ---------------------------------------------------------------------

  /** P1, P2 and P3 of every table of one run, all required equal to `reference` and to the run's
    * manifest. Each table's lines are also masked line by line by P1 and P2, which must agree.
    */
  private def threeWay(
      name: String,
      run: Pinned,
      reference: Option[GraphExportManifest]
  ): Unit = {
    val p = published(run)
    val lines = gateLines(p)
    for (t <- Tables) {
      val ls = tableLines(lines, t)
      val table = exportTable(t)
      val p1 = GraphExportCanonical.digest(table, ls).fold(e => fail(e.mkString), identity)
      val p2 = O.digest(t, ls)
      val p3 = expectedTable(name, t)("maskedDigest").str
      val own = p.manifest.content.table(table).maskedDigest
      val fixture = reference.map(_.content.table(table).maskedDigest)
      for (l <- ls)
        assertResult(GraphExportCanonical.maskLine(table, l).fold(e => fail(e.mkString), identity))(
          O.maskLine(t, l)
        )
      val signedDiffers = O.signedDigest(t, ls) != p2
      measure(
        s"4J-E F5 input=$name table=$t rows=${ls.size} nonAsciiRows=${nonAscii(ls)} " +
          s"P1=$p1 P2=$p2 P3=$p3 runManifest=$own fixtureManifest=${fixture.getOrElse("none")} " +
          s"signedSortWouldDiffer=$signedDiffers"
      )
      assertResult(p3, s"$name $t P1")(p1)
      assertResult(p3, s"$name $t P2")(p2)
      assertResult(p3, s"$name $t run manifest")(own)
      fixture.foreach(x => assertResult(x, s"$name $t fixture manifest")(p3))
    }
  }

  test("F5 S2: P1, P2 and P3 equal the fixture manifest's maskedDigest, per table") {
    threeWay("S2", s2Pinned, Some(fixtureManifest(S2Fixture)))
  }

  test("F5 S1 (non-ASCII rows): P1, P2 and P3 equal the fixture manifest's maskedDigest") {
    val lines = gateLines(published(s1Pinned))
    assert(nonAscii(tableLines(lines, "works")) > 0, "S1 has non-ASCII works rows")
    threeWay("S1", s1Pinned, Some(fixtureManifest(S1Fixture)))
  }

  test("F5 synthetic (NFD, CJK, U+1D504, U+FF21): P1, P2 and P3 agree with the run's manifest") {
    val run = syntheticPinned
    assertResult(Synthetic.exportRunId)(run.j09.runId)
    val p = published(run)
    val ours = gateLines(p)
    val frozen = expectedLines("SYNTHETIC")
    assertResult(frozen.keySet)(ours.keySet)
    for (k <- frozen.keySet) assertResult(multiset(frozen(k)), k)(multiset(ours(k)))
    val works = tableLines(ours, "works")
    for (cp <- Vector(0x1d504, 0xff21, 0x674e, 0x0308, 0x030a))
      assert(works.exists(_.codePoints().anyMatch(_ == cp)), f"U+$cp%04X is in a works row")
    assertResult(expectedInput("SYNTHETIC")("manifestContent")("text").str)(
      O.memberText(gateManifestText(p), "content")
    )
    threeWay("SYNTHETIC", run, None)
  }

  test(
    "P2 is not a copy of core: it refuses what M does not resolve, and the signed order differs"
  ) {
    val line = tableLines(gateLines(published(syntheticPinned)), "works")
      .find(_.contains("\"authors\":[{"))
      .get
    // A works row whose first author's provenance.runId is a number: P2 refuses, as core does.
    val at = line.indexOf("\"runId\":\"run-", line.indexOf("\"authors\":[{"))
    val broken = line.substring(0, at) + "\"runId\":7" + line.substring(at + 9 + 36 + 1)
    assert(broken.length < line.length)
    intercept[GraphExportIndependentOracle.OracleFailure](O.maskLine("works", broken))
    assert(GraphExportCanonical.maskLine(exportTable("works"), broken).isLeft)
    // A zero-author works row matches authors[*] vacuously in P2.
    val zero = tableLines(gateLines(published(syntheticPinned)), "works")
      .find(_.contains("\"authors\":[]"))
      .get
    assert(O.maskLine("works", zero).contains("\"MASKED-RUN-ID\""))
    // The orders differ on a byte pair across 0x80, so the comparison is not a no-op.
    assert(O.compareUnsigned(O.utf8("~"), O.utf8("é")) < 0)
    assert(O.compareSigned(O.utf8("~"), O.utf8("é")) > 0)
  }
}
