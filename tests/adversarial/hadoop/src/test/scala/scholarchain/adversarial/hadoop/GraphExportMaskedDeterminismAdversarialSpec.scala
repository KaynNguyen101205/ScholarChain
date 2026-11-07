package scholarchain.adversarial.hadoop

import java.nio.file.Paths

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.GraphExportCanonical

import DblpAdversarialSupport.measure
import GraphExportAdversarialSupport._

// Determinism variant (a), phase-4j 12 section 6.3 with the mask set M of 12 section 4.2 and 14 B-4:
// work order 4J-E-TE-1, item 2.
//
// For S2, S1 and the synthetic input, the DBLP pipeline and J09 run twice: once with the pinned
// RunIds of 22 (attempt 01) and once with the alternate RunIds (attempt 02: upstream ...0d02, J09
// ...0e02), with the same snapshot label and the same reducer count (2) for both the upstream and
// J09. Both exports are read only through openGraphExport. Compared:
//   - masked equality per table: the canonical masked content (core and this tree's oracle), the
//     masked digests P1 and P2, and the manifest maskedDigest;
//   - the manifest content, byte for byte;
//   - the unmasked rows: they must differ, and only at the five mask sites, with the count per site
//     equal to the hand counts of 22 (the S1 zero-author works match authors[*] vacuously);
//   - run.files: the same table, path and byte count, and a different SHA-256 for every file.
// A negative control changes one works title in a copy: the masked digest must then differ.
//
// This is masked equality, not byte identity. Variant (b) of 4J-C (26 section 3.4) held the RunIds
// fixed and varied the reducer count, and compared unmasked multisets; it never masked anything.
class GraphExportMaskedDeterminismAdversarialSpec extends AnyFunSuite {

  private val O = GraphExportIndependentOracle

  /** Hand counts of 22: works, mentions, pairs. */
  private val Hand: Map[String, (Int, Int, Int)] =
    Map("S2" -> (10, 25, 38), "S1" -> (32, 43, 239), "SYNTHETIC" -> (8, 21, 71))

  private def expectedSiteCounts(name: String): Map[String, Int] = {
    val (works, mentions, pairs) = Hand(name)
    Map(
      "authorships:provenance.runId" -> mentions,
      "pairs:provenance.runId" -> pairs,
      "teams:provenance.runId" -> works,
      "works:provenance.runId" -> works,
      "works:authors[*].provenance.runId" -> mentions
    )
  }

  /** Works with `authors: []` per input: S1 15 (22) and synthetic 2, as 4J-E measured; S2 has none.
    */
  private val ZeroAuthorWorks: Map[String, Int] = Map("S2" -> 0, "S1" -> 15, "SYNTHETIC" -> 2)

  private val Cases: Vector[(Input, () => Pinned, () => Pinned)] = Vector(
    (S2, () => s2Pinned, () => s2Alternate),
    (S1, () => s1Pinned, () => s1Alternate),
    (Synthetic, () => syntheticPinned, () => syntheticAlternate)
  )

  for ((input, pinnedRun, alternateRun) <- Cases)
    test(s"(a) ${input.name}: other RunIds, same snapshot and reducers: masked equal, sites only") {
      val a = pinnedRun()
      val b = alternateRun()
      // The variation: RunIds only.
      assertResult((input.upstreamRunId, input.exportRunId))((a.upstream.runId, a.j09.runId))
      assertResult((input.altUpstreamRunId, input.altExportRunId))((b.upstream.runId, b.j09.runId))
      assertResult(a.upstream.snapshot)(b.upstream.snapshot)
      assertResult(a.j09.snapshot)(b.j09.snapshot)
      assertResult(input.snapshot)(a.j09.snapshot)
      assertResult(a.upstream.params.reducers)(b.upstream.params.reducers)
      assertResult(a.j09.params.reducers)(b.j09.params.reducers)
      assertResult(Reducers)(a.j09.params.reducers)

      val pa = a.j09.published
      val pb = b.j09.published
      val la = gateLines(pa)
      val lb = gateLines(pb)

      // The manifest content, byte for byte; the partition sets.
      val textA = text(Paths.get(pa.exportRoot.toUri).resolve("graph-export-manifest.json"))
      val textB = text(Paths.get(pb.exportRoot.toUri).resolve("graph-export-manifest.json"))
      assertResult(pa.manifestSha256)(O.sha256(O.utf8(textA)))
      assertResult(pb.manifestSha256)(O.sha256(O.utf8(textB)))
      val contentA = O.memberText(textA, "content")
      val contentB = O.memberText(textB, "content")
      assert(java.util.Arrays.equals(O.utf8(contentA), O.utf8(contentB)), "content differs")
      assertResult(la.keySet)(lb.keySet)

      val siteCounts = scala.collection.mutable.Map.empty[String, Int].withDefaultValue(0)
      var rowsCompared = 0
      var rowsDiffering = 0
      var zeroAuthorRows = 0
      for (t <- Tables) {
        val ta = tableLines(la, t)
        val tb = tableLines(lb, t)
        val table = exportTable(t)
        // Masked equality, three ways.
        val coreA =
          GraphExportCanonical.canonicalLines(table, ta).fold(e => fail(e.mkString), identity)
        val coreB =
          GraphExportCanonical.canonicalLines(table, tb).fold(e => fail(e.mkString), identity)
        assertResult(coreA, t)(coreB)
        assert(java.util.Arrays.equals(O.canonicalContent(t, ta), O.canonicalContent(t, tb)), t)
        val p1a = GraphExportCanonical.digest(table, ta).toOption.get
        val p1b = GraphExportCanonical.digest(table, tb).toOption.get
        assertResult(p1a, t)(p1b)
        assertResult(O.digest(t, ta), t)(O.digest(t, tb))
        assertResult(p1a, t)(O.digest(t, ta))
        assertResult(pa.manifest.content.table(table).maskedDigest, t)(
          pb.manifest.content.table(table).maskedDigest
        )
        assertResult(p1a, t)(pa.manifest.content.table(table).maskedDigest)
        // Unmasked: per partition the multisets differ; every row differs only at mask sites.
        for (k <- la.keySet.filter(_._1 == t)) assert(la(k).sorted != lb(k).sorted, k)
        val byMaskA = ta.map(l => O.maskLine(t, l) -> l).sortBy(_._1)
        val byMaskB = tb.map(l => O.maskLine(t, l) -> l).sortBy(_._1)
        assertResult(byMaskA.map(_._1))(byMaskB.map(_._1))
        for (((_, rowA), (_, rowB)) <- byMaskA.zip(byMaskB)) {
          rowsCompared += 1
          val diffs = O.differences(O.parse(rowA), O.parse(rowB)).map { case (path, va, vb) =>
            (t + ":" + path, va, vb)
          }
          if (diffs.nonEmpty) rowsDiffering += 1
          if (t == "works" && rowA.contains("\"authors\":[]")) {
            zeroAuthorRows += 1
            assertResult(Vector("works:provenance.runId"))(diffs.map(_._1))
          }
          for ((site, va, vb) <- diffs) {
            assert(O.Sites.contains(site), s"a difference outside M: $site in $rowA")
            assertResult(input.upstreamRunId.value, site)(va)
            assertResult(input.altUpstreamRunId.value, site)(vb)
            siteCounts(site) += 1
          }
        }
      }
      assertResult(expectedSiteCounts(input.name))(siteCounts.toMap)
      assertResult(rowsCompared)(rowsDiffering)
      if (input == S1) assertResult(15)(zeroAuthorRows)
      // 4J-F F-2 (iv): the zero-author count of every input is asserted, not only measured.
      assertResult(ZeroAuthorWorks(input.name), "F-2 (iv) zero-author works")(zeroAuthorRows)
      if (input == Synthetic)
        assertResult(2, "F-2 (iv) synthetic zero-author works")(zeroAuthorRows)

      // run.files: the same table, path and byte count; a different SHA-256 for every file.
      val fa = pa.manifest.run.files
      val fb = pb.manifest.run.files
      assertResult(fa.map(f => (f.table.wire, f.path, f.bytes)))(
        fb.map(f => (f.table.wire, f.path, f.bytes))
      )
      assert(
        fa.zip(fb).forall { case (x, y) => x.sha256 != y.sha256 },
        "every file SHA-256 differs"
      )
      // run: the RunIds differ where the run names them.
      assertResult((input.exportRunId, input.altExportRunId))(
        (pa.manifest.run.exportRunId, pb.manifest.run.exportRunId)
      )
      assertResult(input.upstreamRunId.value)(pa.manifest.run.upstream.runId.value)
      assertResult(input.altUpstreamRunId.value)(pb.manifest.run.upstream.runId.value)
      assert(pa.manifestSha256 != pb.manifestSha256, "the manifests are not byte-identical")
      val runDiffs =
        O.differences(O.parse(O.memberText(textA, "run")), O.parse(O.memberText(textB, "run")))
      assertResult(Vector.empty[String])(runDiffs.map(_._1).filter(_.endsWith("!shape")))
      measure(
        s"4J-E variant-a input=${input.name} tablesMaskedEqual=4 contentByteEqual=true " +
          s"rowsCompared=$rowsCompared rowsDiffering=$rowsDiffering " +
          s"sites=${O.Sites.map(s => s + "=" + siteCounts(s)).mkString("[", ",", "]")} " +
          s"zeroAuthorWorksVacuous=$zeroAuthorRows filesCompared=${fa.size} filePathsEqual=true " +
          s"fileBytesEqual=true fileShaDiffer=${fa.size} " +
          s"runLeafDiffs=${runDiffs.map(_._1).distinct.mkString("[", ",", "]")}"
      )
    }

  // ---- 4J-F F-2: the 12 section 6.3 / 11 Q5 checks, each tested directly -----------------------
  //
  // In 4J-E these held only by implication: the oracle's maskLine throws when an M path does not
  // resolve (so (iii) followed from the masked comparison running at all), the masked lines were
  // compared with each other but never searched for a RunId (i), and content was compared between
  // the two runs but never searched for a RunId, digest, path or timestamp (ii). Each is now a
  // direct assertion, on BOTH the pinned and the alternate export of every input, with a positive
  // control showing each detector fires on text that has what it looks for.

  private val RunIdAnywhere = "run-[0-9a-f]{32}".r
  private val TimestampAnywhere = """\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}""".r

  import GraphExportIndependentOracle.{J, JArr, JObj, JStr}

  /** Every string value in a tree, and every key, with its path. */
  private def strings(node: J, at: String = "$"): Vector[(String, String)] = node match {
    case JObj(fields) =>
      fields.flatMap { case (k, _, v) => (at + ".<key>", k) +: strings(v, at + "." + k) }
    case JArr(items) => items.zipWithIndex.flatMap { case (v, n) => strings(v, s"$at[$n]") }
    case JStr(v, _)  => Vector(at -> v)
    case _           => Vector.empty
  }

  /** The terminals of one M path in a parsed row, written independently of the oracle's mask walk:
    * None when a step does not resolve, or a `[*]` step is not an array; one terminal per element
    * for `[*]` (none for an empty array).
    */
  private def terminals(node: J, steps: List[String]): Option[Vector[J]] = steps match {
    case Nil          => Some(Vector(node))
    case step :: rest =>
      val each = step.endsWith("[*]")
      val key = if (each) step.dropRight(3) else step
      node match {
        case JObj(fields) =>
          fields.find(_._1 == key).map(_._3).flatMap { v =>
            if (!each) terminals(v, rest)
            else
              v match {
                case JArr(items) =>
                  val parts = items.map(terminals(_, rest))
                  if (parts.forall(_.isDefined)) Some(parts.flatMap(_.get)) else None
                case _ => None
              }
          }
        case _ => None
      }
  }

  private def bothRuns(
      pinnedRun: () => Pinned,
      alternateRun: () => Pinned
  ): Vector[(String, Pinned)] =
    Vector("pinned" -> pinnedRun(), "alternate" -> alternateRun())

  for ((input, pinnedRun, alternateRun) <- Cases) {
    test(s"F-2 (iii) ${input.name}: before masking, every M path exists in every row") {
      // Positive control: the resolver refuses a missing step and a non-array [*] step.
      assertResult(None)(terminals(O.parse("""{"provenance":{}}"""), List("provenance", "runId")))
      assertResult(None)(terminals(O.parse("""{"authors":{}}"""), List("authors[*]", "x")))
      assertResult(Some(Vector.empty[J]))(
        terminals(O.parse("""{"authors":[]}"""), List("authors[*]", "x"))
      )
      for ((which, run) <- bothRuns(pinnedRun, alternateRun)) {
        val expectedRunId =
          if (which == "pinned") input.upstreamRunId.value else input.altUpstreamRunId.value
        val lines = gateLines(run.j09.published)
        val perSite = scala.collection.mutable.Map.empty[String, Int].withDefaultValue(0)
        var vacuous = 0
        var rows = 0
        for (t <- Tables; line <- tableLines(lines, t)) {
          rows += 1
          val row = O.parse(line)
          for (path <- O.MaskSet(t)) {
            val steps = path.split('.').toList
            val found = terminals(row, steps)
            assert(found.isDefined, s"$which $t: $path does not resolve in $line")
            val ts = found.get
            if (!path.contains("[*]")) assertResult(1, s"$which $t: $path")(ts.size)
            else {
              val authors = terminals(row, List("authors")).get match {
                case Vector(JArr(items)) => items.size
                case other               => fail(s"$which $t: authors is not an array: $other")
              }
              assertResult(authors, s"$which $t: one $path per author")(ts.size)
              if (authors == 0) vacuous += 1
            }
            for (term <- ts) term match {
              case JStr(v, _) =>
                assert(O.isRunId(v), s"$which $t: $path is not a RunId: $v")
                assertResult(expectedRunId, s"$which $t: $path")(v)
              case other => fail(s"$which $t: $path is not a string: $other")
            }
            perSite(t + ":" + path) += ts.size
          }
        }
        assertResult(expectedSiteCounts(input.name), s"$which: terminals per site")(perSite.toMap)
        assertResult(ZeroAuthorWorks(input.name), s"$which: works with authors: []")(vacuous)
        measure(
          s"4J-F F-2 (iii) input=${input.name} run=$which rows=$rows " +
            s"terminals=${O.Sites.map(s => s + "=" + perSite(s)).mkString("[", ",", "]")} " +
            s"vacuousAuthors=$vacuous"
        )
      }
    }

    test(s"F-2 (i) ${input.name}: after masking, no run-[0-9a-f]{32} remains in any masked line") {
      // Positive control: the detector finds a RunId inside a longer string.
      assert(RunIdAnywhere.findFirstIn("x\"" + input.upstreamRunId.value + "\"y").isDefined)
      for ((which, run) <- bothRuns(pinnedRun, alternateRun)) {
        val lines = gateLines(run.j09.published)
        var masked = 0
        for (t <- Tables) {
          val table = exportTable(t)
          val rows = tableLines(lines, t)
          assert(rows.nonEmpty, s"$which $t has rows")
          for (line <- rows) {
            // Before masking the row carries the RunId (so the search below is not vacuous).
            assert(RunIdAnywhere.findFirstIn(line).isDefined, s"$which $t: no RunId before: $line")
            val oracle = O.maskLine(t, line)
            val core =
              GraphExportCanonical.maskLine(table, line).fold(e => fail(e.mkString), identity)
            for ((how, m) <- Seq("oracle" -> oracle, "core" -> core)) {
              assertResult(None, s"$which $t $how: a RunId after masking in $m")(
                RunIdAnywhere.findFirstIn(m)
              )
              assert(m.contains("\"" + O.Token + "\""), s"$which $t $how: no mask token")
            }
            masked += 1
          }
          // And in the canonical content as a whole.
          val content = new String(O.canonicalContent(t, rows), "UTF-8")
          assertResult(None, s"$which $t canonical content")(RunIdAnywhere.findFirstIn(content))
        }
        measure(
          s"4J-F F-2 (i) input=${input.name} run=$which maskedLinesSearched=$masked " +
            s"runIdAfterMask=0 (oracle and core)"
        )
      }
    }

    test(
      s"F-2 (ii) ${input.name}: content holds no RunId, completion digest, /-leading value or timestamp"
    ) {
      // Positive controls for the detectors.
      assert(TimestampAnywhere.findFirstIn("\"at\":\"2026-11-06T23:47:36Z\"").isDefined)
      assert(TimestampAnywhere.findFirstIn("\"at\":\"2026-11-06 23:47\"").isDefined)
      assertResult(None)(TimestampAnywhere.findFirstIn("\"snapshot\":\"" + input.snapshot + "\""))
      assertResult(Vector("/x"))(
        strings(O.parse("""{"a":{"b":["/x","y"]}}""")).map(_._2).filter(_.startsWith("/"))
      )
      for ((which, run) <- bothRuns(pinnedRun, alternateRun)) {
        val p = run.j09.published
        val manifestText = text(Paths.get(p.exportRoot.toUri).resolve("graph-export-manifest.json"))
        val content = O.memberText(manifestText, "content")
        val runText = O.memberText(manifestText, "run")
        // RunIds: none by pattern, and none of this run's four by value.
        assert(RunIdAnywhere.findFirstIn(runText).isDefined, "control: run names RunIds")
        assertResult(None, s"$which: a RunId in content")(RunIdAnywhere.findFirstIn(content))
        for (
          id <- Seq(run.upstream.runId, run.j09.runId, input.upstreamRunId, input.altUpstreamRunId)
        )
          assert(!content.contains(id.value), s"$which: content names $id")
        // Completion digests: every sha256: value of run, and the SHA-256 of every completion,
        // outcome and run-manifest file of both runs, hashed here from disk.
        val runDigests = strings(O.parse(runText)).map(_._2).filter(_.startsWith("sha256:")).toSet
        assert(runDigests.size >= p.manifest.run.files.size + 6, s"run digests: ${runDigests.size}")
        val Named =
          Set("run-completion.json", "job-completion.json", "run-outcome.json", "run-manifest.json")
        val onDisk = Seq(run.upstream.runDir, run.j09.runDir).flatMap { dir =>
          listing(dir).get
            .filter(l => l.kind == "file" && !l.path.contains("hadoop-tmp"))
            .filter(l => Named(l.path.substring(l.path.lastIndexOf('/') + 1)))
            .map(_.sha256)
        }.toSet
        assert(onDisk.size >= 5, s"completion files hashed: ${onDisk.size}")
        val contentDigests = strings(O.parse(content)).map(_._2).filter(_.startsWith("sha256:"))
        assertResult(4, s"$which: content digests are the four maskedDigests")(contentDigests.size)
        for (d <- runDigests ++ onDisk)
          assert(!content.contains(d.stripPrefix("sha256:")), s"$which: content holds $d")
        // No string value (or key) begins with '/'.
        assertResult(Vector.empty[(String, String)], s"$which: a /-leading string in content")(
          strings(O.parse(content)).filter(_._2.startsWith("/"))
        )
        // No timestamp.
        assertResult(None, s"$which: a timestamp in content")(
          TimestampAnywhere.findFirstIn(content)
        )
        measure(
          s"4J-F F-2 (ii) input=${input.name} run=$which contentBytes=${O.utf8(content).length} " +
            s"runIdInContent=0 runDigestsChecked=${runDigests.size} completionFileDigestsChecked=${onDisk.size} " +
            s"slashLeading=0 timestamps=0"
        )
      }
    }
  }

  test("(a) negative control: one works title changed in a copy changes the masked digest") {
    val b = s2Alternate
    val pb = b.j09.published
    val works = tableLines(gateLines(pb), "works")
    val digest = pb.manifest.content.table(exportTable("works")).maskedDigest
    // In memory: one row's title changed, the line still a valid canonical work-v1 row.
    val i = works.indexWhere(_.contains("\"title\":\""))
    val changed = works.updated(i, works(i).replaceFirst("\"title\":\"", "\"title\":\"Altered "))
    assert(changed(i) != works(i))
    assert(
      GraphExportCanonical.maskLine(exportTable("works"), changed(i)).isRight,
      "still canonical"
    )
    val p1 = GraphExportCanonical.digest(exportTable("works"), changed).toOption.get
    val p2 = O.digest("works", changed)
    assertResult(p1)(p2)
    assert(p1 != digest, "the masked digest must differ")
    // On disk: a copy of the alternate export with that row rewritten; the gate refuses the copy,
    // and the digest of the copy's files differs.
    val copy = copyRun(b.j09.runDir, "j09e-negative")
    val m = pb.manifest.run.files.filter(_.table.wire == "works")
    val root = copy.resolve("GraphCandidateExportJob").resolve("output")
    val target = m.map(f => root.resolve(f.path)).find(p => strictLines(p).contains(works(i))).get
    writeText(
      target,
      strictLines(target).map(l => if (l == works(i)) changed(i) else l).map(_ + "\n").mkString
    )
    val fromCopy = m.flatMap(f => strictLines(root.resolve(f.path)))
    assert(O.digest("works", fromCopy) != digest)
    assertResult(Some("EXPORT_FILE_MISMATCH"))(
      reason(openGraphExport(copy, b.j09.runId, S2.snapshot))
    )
    measure(
      s"4J-E variant-a negative-control input=S2 table=works field=title before=$digest after=$p1 gateOnCopy=EXPORT_FILE_MISMATCH"
    )
  }
}
