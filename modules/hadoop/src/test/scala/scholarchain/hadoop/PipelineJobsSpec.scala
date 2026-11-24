package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.util.Locale

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{
  AuthorMention,
  AuthorshipRecord,
  CoauthorPairCandidate,
  PairOrder,
  PublicationTeam,
  RunIdAllocator,
  Venue,
  WorkRecord
}

import DblpTestSupport.*
import PipelineTestSupport.*

// J01, J07 and J08 as real MapReduce jobs in local mode, through the driver.
class PipelineJobsSpec extends AnyFunSuite {

  private def team(key: String, authors: Int): String = {
    val names = (0 until authors).map(i => s"<author>Author $key $i</author>").mkString
    inproceedings(key, names + s"<title>Title $key</title><year>2001</year>")
  }

  private def assertSucceeded(result: PipelineResult): Unit =
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)

  private def counter(result: PipelineResult, job: String, name: CounterName): Long =
    report(result, job).counter(name)

  test("the real sample runs to the design's expected values") {
    val root = freshRoot("real")
    val result = DblpPipeline.run(
      params(
        root,
        repositoryRoot.resolve(realSample),
        evidence = EvidenceClass.RealReserialized,
        label = "2026-10-03"
      )
    )
    assertSucceeded(result)
    assertResult(10L)(counter(result, JobNames.Extract, DblpCounters.Input))
    assertResult(10L)(counter(result, JobNames.Extract, DblpCounters.Accepted))
    assertResult(0L)(counter(result, JobNames.Extract, DblpCounters.Rejected))
    assertResult(25L)(counter(result, JobNames.Extract, DblpCounters.Mentions))
    assertResult(5L)(counter(result, JobNames.Extract, DblpCounters.DoiPopulated))
    assertResult(10L)(counter(result, JobNames.Team, DblpCounters.Teams))
    assertResult(38L)(counter(result, JobNames.Pairs, DblpCounters.EmittedPair))
    assertResult(Some(38L))(result.teamFacts.flatMap(_.pairBudget))
    assertResult(10)(lines(result, JobNames.Extract, "works").size)
    assertResult(25)(lines(result, JobNames.Extract, "mentions").size)
    assertResult(25)(lines(result, JobNames.Team, "authorships").size)
    assertResult(38)(lines(result, JobNames.Pairs, "pairs").size)
    assert(result.pairsPublished)
  }

  test("the fixture runs to the design's expected values") {
    val root = freshRoot("fixture")
    val result = DblpPipeline.run(params(root, repositoryRoot.resolve(fixture)))
    assertSucceeded(result)
    // dblp-slice-v2: the two articles are accepted, so no record is rejected.
    assertResult(6L)(counter(result, JobNames.Extract, DblpCounters.Input))
    assertResult(6L)(counter(result, JobNames.Extract, DblpCounters.Accepted))
    assertResult(0L)(counter(result, JobNames.Extract, DblpCounters.Rejected))
    assertResult(0L)(
      counter(result, JobNames.Extract, DblpCounters.reject(RejectReason.UnsupportedRecordType))
    )
    assertResult(2L)(counter(result, JobNames.Extract, DblpCounters.recordType("article")))
    assertResult(12L)(counter(result, JobNames.Extract, DblpCounters.Mentions))
    assertResult(0L)(counter(result, JobNames.Extract, DblpCounters.DoiPopulated))
    assertResult(7L)(counter(result, JobNames.Pairs, DblpCounters.EmittedPair))
    assertResult(0)(lines(result, JobNames.Extract, "rejects").size)
  }

  test("every output line reads back through its contract, and holds no path") {
    val root = freshRoot("contracts")
    val result = DblpPipeline.run(params(root, repositoryRoot.resolve(fixture)))
    assertSucceeded(result)
    lines(result, JobNames.Extract, "works").foreach(l => assert(WorkRecord.read(l).isRight, l))
    lines(result, JobNames.Extract, "mentions").foreach(l =>
      assert(AuthorMention.read(l).isRight, l)
    )
    lines(result, JobNames.Extract, "venues").foreach(l => assert(Venue.read(l).isRight, l))
    lines(result, JobNames.Extract, "rejects").foreach(l => assert(RejectRecord.read(l).isRight, l))
    lines(result, JobNames.Team, "teams").foreach(l => assert(PublicationTeam.read(l).isRight, l))
    lines(result, JobNames.Team, "authorships").foreach { l =>
      val record = AuthorshipRecord.read(l).toOption.get
      assertResult(None)(record.researcherId)
      assertResult(None)(record.resolution)
      assertResult(None)(record.confidence)
    }
    lines(result, JobNames.Pairs, "pairs").foreach(l =>
      assert(CoauthorPairCandidate.read(l).isRight, l)
    )
    lineMultisets(result).values.flatten.foreach { line =>
      assert(!line.contains(repositoryRoot.toString), line)
      assert(!line.contains("file:"), line)
    }
  }

  test("provenance names each job, its run and the policy") {
    val root = freshRoot("provenance")
    val run = new RunIdAllocator().allocate()
    val result = DblpPipeline.run(params(root, repositoryRoot.resolve(fixture), run = run))
    val team = PublicationTeam.read(lines(result, JobNames.Team, "teams").head).toOption.get
    assertResult(JobNames.Team)(team.provenance.producer)
    assertResult(run)(team.provenance.runId)
    assertResult(Some("dblp-slice-v2"))(team.provenance.policyVersion)
    assertResult(1)(team.provenance.sources.size)
    val pair =
      CoauthorPairCandidate.read(lines(result, JobNames.Pairs, "pairs").head).toOption.get
    assertResult(JobNames.Pairs)(pair.provenance.producer)
    assertResult(team.provenance.sources.size)(pair.provenance.sources.size)
  }

  test("a venue has one line per distinct name, and a pointer in place of sources") {
    val records = Vector(
      inproceedings("v/1", "<title>T</title><booktitle>DAC</booktitle>"),
      inproceedings("v/2", "<title>T</title><booktitle>dac</booktitle>"),
      inproceedings("v/3", "<title>T</title><booktitle>DAC</booktitle>"),
      inproceedings("v/4", "<title>T</title><booktitle>Other</booktitle>")
    )
    val result = runDocument("venues", doc(records.mkString("\n")))
    assertSucceeded(result)
    val venues = lines(result, JobNames.Extract, "venues").map(Venue.read(_).toOption.get)
    assertResult(Vector("DAC", "Other", "dac"))(venues.map(_.name).sorted)
    venues.foreach { venue =>
      assertResult(Vector.empty)(venue.provenance.sources)
      assertResult(Some("works-by-venueId:" + venue.venueId.value))(
        venue.provenance.sourcesPointer
      )
    }
    assertResult(1L)(counter(result, JobNames.Extract, DblpCounters.VenueNameVariant))
  }

  test("a venue used by many works buffers one value, far below maxGroupValues") {
    val records = (0 until 30).map { i =>
      inproceedings(s"v/$i", "<title>T</title><booktitle>Same</booktitle>")
    }
    val bounds = testBounds.copy(maxGroupValues = 2)
    val result = runDocument("venue-group", doc(records.mkString("\n")), bounds)
    assertSucceeded(result)
    assertResult(1)(lines(result, JobNames.Extract, "venues").size)
    assertResult(1L)(result.maxGroupDistinctValues)
  }

  test("attributes are counted, except key on the record and orcid on an author") {
    val body =
      """<author orcid="o" extra="1">A</author><title bibtex="b">T</title><ee type="oa">e</ee>"""
    val xml =
      doc(s"""<inproceedings key="a/1" mdate="2001-01-01" publtype="p">$body</inproceedings>""")
    val result = runDocument("attributes", xml)
    assertSucceeded(result)
    assertResult(5L)(counter(result, JobNames.Extract, DblpCounters.UnmappedAttribute))
  }

  test("a split-size matrix reads every record exactly once on real jobs") {
    val records = (0 until 40).map(i => team(s"s/$i", (i % 4) + 1))
    val xml = "<!-- head -->\n" + doc(records.mkString("\n"))
    val bytes = utf8(xml)
    val baseline = {
      val root = freshRoot("split-base")
      val input = writeInput(root, "input.xml", bytes)
      DblpPipeline.run(params(root, input))
    }
    assertSucceeded(baseline)
    assertResult(40L)(counter(baseline, JobNames.Extract, DblpCounters.Input))
    val expected = lines(baseline, JobNames.Extract, "works").sorted
    assertResult(40)(expected.size)
    Vector(64L, 257L, 1024L, 4096L).foreach { size =>
      val root = freshRoot("split")
      val input = writeInput(root, "input.xml", bytes)
      val result =
        DblpPipeline.run(params(root, input, splitBytes = size, run = baseline.runId))
      assertSucceeded(result)
      assertResult(40L, size)(counter(result, JobNames.Extract, DblpCounters.Input))
      assertResult(expected, size)(lines(result, JobNames.Extract, "works").sorted)
      val manifest = new String(
        Files.readAllBytes(result.runDir.resolve(DblpPipeline.RunManifestFile)),
        StandardCharsets.UTF_8
      )
      assert(!manifest.contains("\"splits\":1,"), manifest)
    }
  }

  test("a record that straddles a split target is read once, by the split with its first byte") {
    val long = inproceedings("s/long", "<title>" + ("x" * 500) + "</title>")
    val xml = doc(team("s/1", 2) + long + team("s/2", 2))
    val root = freshRoot("straddle")
    val input = writeInput(root, "input.xml", utf8(xml))
    val result = DblpPipeline.run(params(root, input, splitBytes = 100L))
    assertSucceeded(result)
    assertResult(3L)(counter(result, JobNames.Extract, DblpCounters.Input))
    assertResult(3)(lines(result, JobNames.Extract, "works").size)
  }

  test("a .gz input is one split and gives the plain input's works") {
    val bytes = repositoryBytes(fixture)
    val plain = {
      val root = freshRoot("gz-plain")
      DblpPipeline.run(params(root, writeInput(root, "input.xml", bytes), label = "same"))
    }
    val root = freshRoot("gz")
    val input = writeInput(root, "input.xml.gz", gzip(bytes))
    val result =
      DblpPipeline.run(params(root, input, splitBytes = 64L, run = plain.runId, label = "same"))
    assertSucceeded(result)
    assertResult(lines(plain, JobNames.Extract, "works"))(lines(result, JobNames.Extract, "works"))
    val rejects = lines(result, JobNames.Extract, "rejects").map(RejectRecord.read(_).toOption.get)
    assert(rejects.forall(_.offsetBasis == OffsetBasis.DecompressedStream), rejects)
    val plainRejects =
      lines(plain, JobNames.Extract, "rejects").map(RejectRecord.read(_).toOption.get)
    assertResult(plainRejects.map(_.offset))(rejects.map(_.offset))
  }

  test("rejects reach the rejects output, sorted by their key, and count once") {
    val records = Vector(
      """<www key="r/1"><title>T</title></www>""",
      "<mystery/>",
      inproceedings("r/2", "<title>a &nope;</title>"),
      "<inproceedings><title>T</title></inproceedings>",
      inproceedings("r/3", "<title>T</wrong>"),
      inproceedings("ok/1")
    )
    val result = runDocument("rejects", doc(records.mkString("\n")))
    assertSucceeded(result)
    val rejects = lines(result, JobNames.Extract, "rejects").map(RejectRecord.read(_).toOption.get)
    assertResult(5)(rejects.size)
    assertResult(
      Set(
        RejectReason.UnsupportedRecordType,
        RejectReason.UnknownTopLevelElement,
        RejectReason.UnresolvedEntity,
        RejectReason.MissingKey,
        RejectReason.MalformedXml
      )
    )(rejects.map(_.reason).toSet)
    assertResult(5L)(counter(result, JobNames.Extract, DblpCounters.Rejected))
    assertResult(1L)(counter(result, JobNames.Extract, DblpCounters.MissingKey))
    assertResult(1L)(counter(result, JobNames.Extract, DblpCounters.Accepted))
  }

  test("a duplicate key with equal content keeps one work and counts the repeats") {
    val same = team("d/1", 2)
    val result = runDocument("equal", doc(Vector(same, same, same, team("d/2", 1)).mkString("\n")))
    assertSucceeded(result)
    assertResult(4L)(counter(result, JobNames.Extract, DblpCounters.Input))
    assertResult(4L)(counter(result, JobNames.Extract, DblpCounters.Accepted))
    assertResult(2L)(counter(result, JobNames.Extract, DblpCounters.Duplicate))
    assertResult(0L)(counter(result, JobNames.Extract, DblpCounters.Conflict))
    assertResult(2)(lines(result, JobNames.Extract, "works").size)
    assertResult(Vector.empty)(lines(result, JobNames.Extract, "conflicts"))
    assertResult(2L)(counter(result, JobNames.Extract, DblpCounters.PublishedWorks))
    assertResult(3L)(counter(result, JobNames.Extract, DblpCounters.PublishedMentions))
    assertResult(2L)(counter(result, JobNames.Team, DblpCounters.Teams))
  }

  test("a duplicate key with differing content goes to conflicts only, with no winner") {
    val first = inproceedings("d/1", "<title>One</title>")
    val second = inproceedings("d/1", "<title>Two</title>")
    val result = runDocument("differ", doc(first + second + team("d/2", 2)))
    assertSucceeded(result)
    assertResult(1L)(counter(result, JobNames.Extract, DblpCounters.Conflict))
    assertResult(0L)(counter(result, JobNames.Extract, DblpCounters.Duplicate))
    val works = lines(result, JobNames.Extract, "works").map(WorkRecord.read(_).toOption.get)
    assertResult(Vector("dblp:d/2"))(works.map(_.workId.value))
    val conflicts =
      lines(result, JobNames.Extract, "conflicts").map(WorkRecord.read(_).toOption.get)
    assertResult(Vector("One", "Two"))(conflicts.map(_.title))
    assertResult(1L)(counter(result, JobNames.Team, DblpCounters.Teams))
    assertResult(1L)(counter(result, JobNames.Pairs, DblpCounters.EmittedPair))
  }

  test("pair counts are 0, 1, 3 and 10 for teams of 1, 2, 3 and 5, and 0 for no authors") {
    Vector(0 -> 0L, 1 -> 0L, 2 -> 1L, 3 -> 3L, 5 -> 10L).foreach { case (authors, pairs) =>
      val result = runDocument(s"team-$authors", doc(team("t/1", authors)))
      assertSucceeded(result)
      assertResult(pairs, authors)(counter(result, JobNames.Pairs, DblpCounters.EmittedPair))
      assertResult(pairs.toInt, authors)(lines(result, JobNames.Pairs, "pairs").size)
      assertResult(Some(pairs), authors)(result.teamFacts.flatMap(_.pairBudget))
      assertResult(1L, authors)(counter(result, JobNames.Team, DblpCounters.Teams))
    }
  }

  test("zero-author and solo teams are counted, and all sizes sum to the budget") {
    val xml = doc(Vector(team("t/0", 0), team("t/1", 1), team("t/2", 2), team("t/5", 5)).mkString)
    val result = runDocument("sizes", xml)
    assertSucceeded(result)
    assertResult(4L)(counter(result, JobNames.Team, DblpCounters.Teams))
    assertResult(1L)(counter(result, JobNames.Team, DblpCounters.TeamsZeroAuthor))
    assertResult(1L)(counter(result, JobNames.Team, DblpCounters.TeamsSolo))
    assertResult(11L)(counter(result, JobNames.Pairs, DblpCounters.EmittedPair))
    val facts = result.teamFacts.get
    assertResult(5L)(facts.maxTeamSize)
    assertResult(10L)(facts.largestPairExpansion)
    assertResult(Some(11L))(facts.pairBudget)
  }

  test("a pair holds canonical IDs, with positions following their mentions") {
    val result = runDocument("positions", doc(team("t/1", 5)))
    assertSucceeded(result)
    val works = lines(result, JobNames.Extract, "works").map(WorkRecord.read(_).toOption.get)
    val mentions = works.head.authors.map(m => m.mentionId -> m.position).toMap
    val pairs =
      lines(result, JobNames.Pairs, "pairs").map(CoauthorPairCandidate.read(_).toOption.get)
    assertResult(10)(pairs.map(p => (p.mentionIdA, p.mentionIdB)).distinct.size)
    pairs.foreach { pair =>
      assertResult(mentions(pair.mentionIdA))(pair.positionA)
      assertResult(mentions(pair.mentionIdB))(pair.positionB)
      assertResult(5)(pair.teamSize)
      assertResult(Some(2001))(pair.year)
    }
  }

  test("teams of 1, 2, 3, 4 and 6 give each unordered pair once: no self, canonical") {
    Vector(1 -> 0, 2 -> 1, 3 -> 3, 4 -> 6, 6 -> 15).foreach { case (authors, expected) =>
      val result = runDocument(s"pairset-$authors", doc(team("t/1", authors)))
      assertSucceeded(result)
      val works = lines(result, JobNames.Extract, "works").map(WorkRecord.read(_).toOption.get)
      val ids = works.head.authors.map(_.mentionId.value).toSet
      val pairs =
        lines(result, JobNames.Pairs, "pairs").map(CoauthorPairCandidate.read(_).toOption.get)
      val endpoints = pairs.map(p => (p.mentionIdA.value, p.mentionIdB.value))
      assertResult(expected, authors)(pairs.size)
      assertResult(authors * (authors - 1) / 2, authors)(pairs.size)
      assertResult(pairs.size, authors)(endpoints.distinct.size)
      endpoints.foreach { case (a, b) =>
        assert(a != b, s"self pair $a")
        assert(PairOrder.isCanonical(a, b), s"not canonical: $a $b")
        assert(ids(a) && ids(b), s"endpoint outside the team: $a $b")
      }
      assertResult(
        ids.toVector.sorted.combinations(2).map(c => (c(0), c(1))).toSet.size,
        authors
      )(endpoints.toSet.size)
    }
  }

  test("a work repeated three times with equal content gives its pairs once") {
    val same = team("d/1", 3)
    val result = runDocument("dup-pairs", doc(Vector(same, same, same).mkString("\n")))
    assertSucceeded(result)
    assertResult(2L)(counter(result, JobNames.Extract, DblpCounters.Duplicate))
    assertResult(3)(lines(result, JobNames.Pairs, "pairs").size)
    assertResult(3L)(counter(result, JobNames.Pairs, DblpCounters.EmittedPair))
    assertResult(0L)(counter(result, JobNames.Pairs, DblpCounters.Duplicate))
  }

  test("a team above the report threshold is reported, and never truncated") {
    val bounds = testBounds.copy(teamReportThreshold = 2)
    val result = runDocument("oversize", doc(team("t/3", 3) + team("t/2", 2)), bounds)
    assertSucceeded(result)
    assertResult(1L)(counter(result, JobNames.Team, DblpCounters.OversizeAuthorTeam))
    assertResult(1)(lines(result, JobNames.Team, "oversize-teams").size)
    assertResult(2)(lines(result, JobNames.Team, "teams").size)
    assertResult(4L)(counter(result, JobNames.Pairs, DblpCounters.EmittedPair))
  }

  test("a document with no works publishes empty outputs through every job") {
    val result = runDocument("no-works", doc("<mystery/>"))
    assertSucceeded(result)
    assertResult(0L)(counter(result, JobNames.Team, DblpCounters.Teams))
    assertResult(Some(0L))(result.teamFacts.flatMap(_.pairBudget))
    assert(result.pairsPublished)
  }

  test("a document with no records at all succeeds with nothing published but markers") {
    val result = runDocument("no-records", "<dblp/>")
    assertSucceeded(result)
    assertResult(0L)(counter(result, JobNames.Extract, DblpCounters.Input))
  }

  test("map output compression with DefaultCodec is active, shown by its counters") {
    val root = freshRoot("compression")
    val result = DblpPipeline.run(params(root, repositoryRoot.resolve(realSample)))
    val group = "org.apache.hadoop.mapreduce.TaskCounter"
    val counters = report(result, JobNames.Extract).counters(group)
    assert(counters("MAP_OUTPUT_MATERIALIZED_BYTES") < counters("MAP_OUTPUT_BYTES"), counters)
    val files = regularFiles(outputDir(result, JobNames.Extract)).map(_.getFileName.toString)
    assert(!files.exists(_.endsWith(".deflate")), files)
  }

  // ---- repeatability -----------------------------------------------------------------------------

  private val repeatInput = "datasets/samples/dblp-real/dblp-real-sample.xml"

  private def repeatRun(
      label: String,
      run: scholarchain.domain.RunId,
      splitBytes: Long = 1L << 30,
      reducers: Int = 2
  ): PipelineResult = {
    val root = freshRoot(label)
    val result = DblpPipeline.run(
      params(
        root,
        repositoryRoot.resolve(repeatInput),
        run = run,
        splitBytes = splitBytes,
        reducers = reducers,
        label = "repeat"
      )
    )
    assertSucceeded(result)
    result
  }

  private lazy val fixedRun = new RunIdAllocator().allocate()
  private lazy val reference = repeatRun("repeat-reference", fixedRun)

  test("repeatability: the same run ID in a new directory gives byte-identical part files") {
    val again = repeatRun("repeat-same", fixedRun)
    Vector(JobNames.Extract, JobNames.Team, JobNames.Pairs).foreach { job =>
      assertResult(partFiles(reference, job), job)(partFiles(again, job))
    }
  }

  test("repeatability: a different split size gives an equal line multiset") {
    Vector(64L, 1024L).foreach { size =>
      val other = repeatRun("repeat-split", fixedRun, splitBytes = size)
      assertResult(lineMultisets(reference), size)(lineMultisets(other))
    }
  }

  test("repeatability: reducer counts 1, 2 and 4 give an equal line multiset") {
    Vector(1, 4).foreach { reducers =>
      val other = repeatRun("repeat-reducers", fixedRun, reducers = reducers)
      assertResult(lineMultisets(reference), reducers)(lineMultisets(other))
    }
  }

  test("repeatability: a new run ID changes only the run ID fields") {
    val otherId = new RunIdAllocator().allocate()
    val other = repeatRun("repeat-run-id", otherId)
    def masked(result: PipelineResult, id: String) =
      lineMultisets(result).view.mapValues(_.map(_.replace(id, "RUN")).sorted).toMap
    assertResult(masked(reference, fixedRun.value))(masked(other, otherId.value))
  }

  // ---- scratch and manifests ---------------------------------------------------------------------

  // A tolerant walk (4J-0, E4): an entry that vanishes below the run's scratch, or below
  // /tmp/hadoop when that is the root, is counted and skipped; any other failure is rethrown.
  // The re-stat (4J-0-HE-3) follows links, as `Files.isDirectory` did, and counts a walked entry
  // that vanished before it under the same rule, as one `op=restat` line; else it rethrows.
  private def directories(root: Path): Set[String] =
    if (!Files.exists(root)) Set.empty
    else {
      val (live, vanished) = liveDirectories(root, walkTolerant(root))
      reportVanished("restat", vanished)
      live.iterator.map(_.toString).toSet
    }

  test("the real jobs keep their scratch in the run directory, and add nothing to /tmp/hadoop") {
    val shared = Paths.get("/tmp/hadoop")
    val before = directories(shared)
    val root = freshRoot("scratch")
    val result = DblpPipeline.run(params(root, repositoryRoot.resolve(fixture)))
    assertSucceeded(result)
    val scratch = result.runDir.resolve(LocalJobConfig.ScratchDirName)
    val attempts = directories(scratch.resolve("local")).filter(_.contains("attempt_local"))
    assert(attempts.nonEmpty)
    assert(directories(scratch.resolve("staging")).exists(_.endsWith(".staging")))
    assertResult(before)(directories(shared))
  }

  test("the run manifest holds what the design lists, and the outcome file its result") {
    val root = freshRoot("manifest")
    val input = repositoryRoot.resolve(fixture)
    val result = DblpPipeline.run(params(root, input))
    val manifest = new String(
      Files.readAllBytes(result.runDir.resolve(DblpPipeline.RunManifestFile)),
      StandardCharsets.UTF_8
    )
    Vector(
      result.runId.value,
      snapshot,
      "\"evidenceClass\":\"SYNTHETIC\"",
      input.toString,
      "inputSha256",
      "\"offsetBasis\":\"FILE_BYTE\"",
      "\"encoding\":\"UTF-8\"",
      "\"rootElement\":\"dblp\"",
      "entityTableDigest",
      "\"maxPairsTotal\":1000000",
      "text-normalization-v1",
      "dblp-slice-v2",
      baseCommit,
      treeStatement
    ).foreach(expected => assert(manifest.contains(expected), expected))
    val outcome = outcomeFile(result)
    assert(outcome.contains("\"outcome\":\"SUCCEEDED\""), outcome)
    assert(outcome.contains("\"pairsPublished\":true"), outcome)
    assert(outcome.toLowerCase(Locale.ROOT).contains("peakworkdirbytes"), outcome)
  }

  test("job-completion and run-completion exist only after a good run, and name their files") {
    val root = freshRoot("completion")
    val result = DblpPipeline.run(params(root, repositoryRoot.resolve(fixture)))
    assert(Files.isRegularFile(result.runDir.resolve(PublicationLayout.RunCompletionFile)))
    Vector(JobNames.Extract, JobNames.Team, JobNames.Pairs).foreach { job =>
      val text = new String(
        Files.readAllBytes(outputDir(result, job).resolve(PublicationLayout.JobCompletionFile)),
        StandardCharsets.UTF_8
      )
      val completion = JobCompletionCodec.parse(text).get
      assertResult(job)(completion.job)
      assertResult(result.runId.value)(completion.runId)
      assert(completion.inputs.nonEmpty, job)
      assert(completion.files.nonEmpty, job)
    }
  }
}
