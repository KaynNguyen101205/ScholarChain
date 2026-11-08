package scholarchain.hadoop

import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.{Job, Mapper}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{ExternalId, SourceType, StableIds, TextNormalization, Venue}

import SourceTestSupport.*
import SourceRejectReason.*

// Test class, top-level for Hadoop's reflection: counts one VENUE_POPULATED too many per line, so
// the driver invariant ACCEPTED = VENUE_POPULATED + VENUE_ABSENT must fail the run.
class VenueOvercountingMapper extends SourceNormalizeMapper {
  override protected def map(
      offset: LongWritable,
      line: FramedLine,
      context: Mapper[LongWritable, FramedLine, Text, Text]#Context
  ): Unit = {
    super.map(offset, line, context)
    val name = SourceCounters.VenuePopulated
    context.getCounter(name.group, name.name).increment(1L)
  }
}

// The OpenAlex venue of `openalex-slice-v2` (work order 4C-HE-1), field by field, without Hadoop,
// then through the real job for the reducer rules, the counters and the driver invariant. Every
// input is SYNTHETIC: source IDs are invented `S<digits>` tokens and names are invented text.
class OpenAlexVenueSpec extends AnyFunSuite {

  private val v1 = OpenAlexWorkAssembly.PolicyVersionV1

  // A JSON escape written as `~u0000`, so that no Scala literal can turn it into a raw character.
  private def j(text: String): String = text.replace("~", "\\")

  private def located(id: String, location: String): String =
    work(id, s""""title":"T","primary_location":$location""")

  private def withSource(id: String, source: String): String =
    located(id, s"""{"is_oa":false,"source":$source}""")

  private def venueOf(a: AcceptedWork): Venue =
    a.venue match {
      case Some((key, line)) =>
        val venue = Venue.read(line).fold(e => fail(e.mkString), identity)
        assertResult("V|" + venue.venueId.value)(key)
        venue
      case None => fail("no venue")
    }

  private def expectedId(name: String) =
    StableIds
      .venueIdFromName(SourceType.OpenAlex, TextNormalization.folded(name).toOption.get)
      .toOption
      .get

  test("a usable source gives the venue, its ID on the work, and one openalex external ID") {
    val a = accepted(
      withSource("W1", """{"id":"https://openalex.org/S123","display_name":"Conf A","type":"x"}""")
    )
    val venue = venueOf(a)
    assertResult(expectedId("Conf A"))(venue.venueId)
    assertResult("Conf A")(venue.name)
    assertResult(TextNormalization.folded("Conf A").toOption.get)(venue.normalizedName)
    assertResult(None, "source.type is never mapped")(venue.venueType)
    assertResult(Vector(ExternalId.create("openalex", "S123").toOption.get))(venue.externalIds)
    assertResult(Vector.empty)(venue.provenance.sources)
    assertResult(Some("works-by-venueId:" + venue.venueId.value))(venue.provenance.sourcesPointer)
    assertResult(Some(OpenAlexWorkAssembly.PolicyVersion))(venue.provenance.policyVersion)
    val work = bundleOf(a).work
    assertResult(Some(venue.venueId))(work.venueId)
    assertResult(Some("openalex-slice-v2"))(work.provenance.policyVersion)
    assertResult(1L)(a.counters(SourceCounters.VenuePopulated))
    assertResult(0L)(a.counters(SourceCounters.VenueAbsent))
  }

  test("the bare S form is accepted; any other spelling gives no external ID, with a tally") {
    assertResult(Vector("S9"))(
      venueOf(accepted(withSource("W1", """{"id":"S9","display_name":"N"}"""))).externalIds
        .map(_.value)
    )
    Vector(
      "http://openalex.org/S9",
      "https://openalex.org/S9/",
      "https://openalex.org/s9",
      "https://openalex.org/W9",
      "https://example.org/S9",
      "openalex:S9",
      "S",
      "S9x"
    ).foreach { bad =>
      val line = withSource("W1", s"""{"id":"$bad","display_name":"N"}""")
      val (outcome, tallies) = assemble(line)
      val venue = venueOf(outcome.asInstanceOf[AcceptedWork])
      assertResult(Vector.empty, bad)(venue.externalIds)
      assertResult(1L, bad)(tallies(FieldTally.SourceIdMissingOrMalformed))
    }
  }

  test("a missing, null or blank source ID keeps the venue with no external ID, with tallies") {
    Vector(
      ("""{"display_name":"N"}""", FieldTally.missing("SOURCE_ID")),
      ("""{"id":null,"display_name":"N"}""", FieldTally.nul("SOURCE_ID")),
      ("""{"id":" ","display_name":"N"}""", FieldTally.blank("SOURCE_ID"))
    ).foreach { case (source, state) =>
      val (outcome, tallies) = assemble(withSource("W1", source))
      assertResult(Vector.empty, source)(venueOf(outcome.asInstanceOf[AcceptedWork]).externalIds)
      assertResult(1L, source)(tallies(state))
      assertResult(1L, source)(tallies(FieldTally.SourceIdMissingOrMalformed))
    }
  }

  test("no usable display name, source or location: no venue, VENUE_ABSENT and the tally") {
    Vector(
      (work("W1"), FieldTally.missing("PRIMARY_LOCATION")),
      (located("W1", "null"), FieldTally.nul("PRIMARY_LOCATION")),
      (located("W1", "{}"), FieldTally.missing("PRIMARY_LOCATION_SOURCE")),
      (located("W1", """{"source":null}"""), FieldTally.nul("PRIMARY_LOCATION_SOURCE")),
      (withSource("W1", """{"id":"S1"}"""), FieldTally.missing("SOURCE_DISPLAY_NAME")),
      (
        withSource("W1", """{"id":"S1","display_name":null}"""),
        FieldTally.nul("SOURCE_DISPLAY_NAME")
      ),
      (
        withSource("W1", """{"id":"S1","display_name":" "}"""),
        FieldTally.blank("SOURCE_DISPLAY_NAME")
      )
    ).foreach { case (line, state) =>
      val (outcome, tallies) = assemble(line)
      val a = outcome.asInstanceOf[AcceptedWork]
      assertResult(None, line)(a.venue)
      assertResult(None, line)(bundleOf(a).work.venueId)
      assertResult(1L, line)(tallies(state))
      assertResult(0L, line)(tallies(FieldTally.SourceIdMissingOrMalformed))
      assertResult(1L, line)(a.counters(SourceCounters.VenueAbsent))
      assertResult(0L, line)(a.counters(SourceCounters.VenuePopulated))
    }
  }

  test("wrong types are MALFORMED_FIELD at the exact path; bad text is INVALID_TEXT") {
    def at(line: String): (SourceRejectReason, Option[String]) = {
      val r = rejected(line)
      (r.reason, r.fieldPath)
    }
    assertResult((MalformedField, Some("primary_location")))(at(located("W1", "[]")))
    assertResult((MalformedField, Some("primary_location.source")))(
      at(located("W1", """{"source":"S1"}"""))
    )
    assertResult((MalformedField, Some("primary_location.source.id")))(
      at(withSource("W1", """{"id":1,"display_name":"N"}"""))
    )
    assertResult((MalformedField, Some("primary_location.source.display_name")))(
      at(withSource("W1", """{"id":"S1","display_name":["N"]}"""))
    )
    assertResult((InvalidText, Some("primary_location.source.display_name")))(
      at(j(withSource("W1", """{"id":"S1","display_name":"N~u0000"}""")))
    )
    assertResult((InvalidText, Some("primary_location.source.id")))(
      at(j(withSource("W1", """{"id":"S1~u0001","display_name":"N"}""")))
    )
  }

  test("primary_location is visited after topics, so every earlier reject keeps its precedence") {
    val line = work(
      "W1",
      """"title":"T","topics":[{"id":1}],"primary_location":[]"""
    )
    val r = rejected(line)
    assertResult(MalformedField)(r.reason)
    assertResult(Some("topics[0].id"))(r.fieldPath)
  }

  test("unread keys count as nested; under v2 primary_location is not a top-level unmapped key") {
    val line = withSource("W1", """{"id":"S1","display_name":"N","type":"conference","x":1}""")
    val (_, v2) = assemble(line)
    assertResult(0L)(v2(FieldTally.UnmappedTopLevelField))
    // is_oa in primary_location; type and x in the source.
    assertResult(3L)(v2(FieldTally.UnmappedNestedField))
    val (outcome, old) = assemble(line, policy = v1)
    assertResult(1L)(old(FieldTally.UnmappedTopLevelField))
    assertResult(0L)(old(FieldTally.UnmappedNestedField))
    val a = outcome.asInstanceOf[AcceptedWork]
    assertResult(None, "v1 maps no venue")(a.venue)
    assertResult(None)(bundleOf(a).work.venueId)
    assertResult(Some(v1))(bundleOf(a).work.provenance.policyVersion)
    assertResult(0L)(a.counters(SourceCounters.VenuePopulated))
    assertResult(0L)(a.counters(SourceCounters.VenueAbsent))
  }

  test("v1 never rejects on primary_location: the 4C rules are unchanged") {
    accepted(located("W1", "[]"), policy = v1)
    accepted(j(withSource("W1", """{"display_name":"N~u0000"}""")), policy = v1)
  }

  test("an unknown label is refused by the assembler") {
    intercept[IllegalArgumentException](assembler(policy = "openalex-slice-v9"))
  }

  // ---- through the real job -------------------------------------------------------------------

  private val venueLines = Vector(
    withSource("W1", """{"id":"S1","display_name":"Conf A"}"""),
    withSource("W2", """{"id":"https://openalex.org/S1","display_name":"Conf A"}"""),
    withSource("W3", """{"id":"S2","display_name":"conf a"}"""),
    withSource("W4", """{"id":"S3","display_name":"Conf B"}"""),
    work("W5"),
    "[1]"
  )

  test("the job: repeats collapse, spelling variants are VENUE_VARIANT, counters and stats agree") {
    val r = runBytes("venue-job", jsonl(venueLines*))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(5L)(counter(r, SourceCounters.Accepted))
    assertResult(4L)(counter(r, SourceCounters.VenuePopulated))
    assertResult(1L)(counter(r, SourceCounters.VenueAbsent))
    val venues = lines(r, SourceOutputs.Venues.directory).map(l =>
      Venue.read(l).fold(e => fail(e.mkString), identity)
    )
    // "Conf A" (twice, byte-equal), "conf a" (same folded ID, another record), "Conf B".
    assertResult(3)(venues.size)
    assertResult(3L)(counter(r, SourceCounters.PublishedVenues))
    assertResult(1L)(counter(r, SourceCounters.VenueVariant))
    assertResult(2)(venues.map(_.venueId).distinct.size)
    val stats = lines(r, SourceOutputs.Stats.directory).filter(_.contains("\"kind\":\"venue\""))
    assertResult(2)(stats.size)
    val works = lines(r, "works")
    assertResult(4)(works.count(_.contains("\"venueId\":\"scv1:")))
    assert(openSource(r).isRight)
    assert(manifestPolicy(r).contains("openalex-slice-v2"))
  }

  test("the job under v1 has no venues output and no venue counter") {
    val r = runBytes("venue-job-v1", jsonl(venueLines*), openAlexPolicy = v1)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assert(!java.nio.file.Files.exists(outputDir(r).resolve(SourceOutputs.Venues.directory)))
    assertResult(0L)(counter(r, SourceCounters.VenuePopulated))
    assertResult(0L)(counter(r, SourceCounters.VenueAbsent))
    assertResult(0L)(counter(r, SourceCounters.PublishedVenues))
    assert(lines(r, "works").forall(_.contains("\"venueId\":null")))
    assert(manifestPolicy(r).contains(v1))
  }

  test("the job's venue output does not depend on the reducer count or the split size") {
    val one = runBytes("venue-r1", jsonl(venueLines*), reducers = 1, splitBytes = 64L)
    val two = runBytes("venue-r2", jsonl(venueLines*), reducers = 2)
    assertResult(RunOutcome.Succeeded, one.detail)(one.outcome)
    assertResult(RunOutcome.Succeeded, two.detail)(two.outcome)
    def strip(m: Map[String, Vector[String]]) =
      m.view.mapValues(_.map(_.replace(one.runId.value, "R").replace(two.runId.value, "R"))).toMap
    assertResult(strip(multisets(two)))(strip(multisets(one)))
  }

  test("an unknown OpenAlex label, or one on another source, is refused before any write") {
    val root = PipelineTestSupport.freshRoot("venue-refused")
    val input = PipelineTestSupport.writeInput(root, "input.jsonl", jsonl(work("W1")))
    val bad = SourcePipeline.run(params(root, input, openAlexPolicy = "openalex-slice-v9"))
    assertResult(RunOutcome.Refused, bad.detail)(bad.outcome)
    assert(bad.detail.contains("OpenAlex policy"), bad.detail)
    assert(!java.nio.file.Files.exists(bad.runDir))
    val other = SourcePipeline.run(
      params(
        root,
        input,
        source = SourceType.Crossref,
        label = "crossref-doi-cohort-2026-11-04",
        openAlexPolicy = v1
      )
    )
    assertResult(RunOutcome.Refused, other.detail)(other.outcome)
    assert(other.detail.contains("does not read OPENALEX"), other.detail)
  }

  test("F6: any explicit OpenAlex label on another source is refused, the v2 default included") {
    val root = PipelineTestSupport.freshRoot("venue-f6")
    val crossref = jsonl(CrossrefTestSupport.authored("10.5555/f6", "{\"family\":\"A\"}"))
    val input = PipelineTestSupport.writeInput(root, "input.jsonl", crossref)
    def run(policy: String) =
      SourcePipeline.run(
        params(
          root,
          input,
          source = SourceType.Crossref,
          label = "crossref-doi-cohort-2026-11-04",
          openAlexPolicy = policy
        )
      )
    Vector(OpenAlexWorkAssembly.PolicyVersion, OpenAlexWorkAssembly.PolicyVersionV1).foreach { p =>
      val r = run(p)
      assertResult(RunOutcome.Refused, p + " " + r.detail)(r.outcome)
      assert(r.detail.contains("does not read OPENALEX"), r.detail)
      assert(!java.nio.file.Files.exists(r.runDir), "a refused run writes nothing")
    }
    // Negative control: with no explicit OpenAlex label the Crossref run is unchanged.
    val ok = run(SourceRunParams.UnsetOpenAlexPolicy)
    assertResult(RunOutcome.Succeeded, ok.detail)(ok.outcome)
    assert(manifestPolicy(ok).contains("crossref-slice-v1"))
  }

  test("F6: the OpenAlex default is v2 with no explicit label, and an explicit v2 equals it") {
    val implicitRun = runBytes("venue-f6-default", jsonl(venueLines*))
    val explicitRun = runBytes(
      "venue-f6-explicit",
      jsonl(venueLines*),
      openAlexPolicy = OpenAlexWorkAssembly.PolicyVersion,
      run = implicitRun.runId
    )
    assertResult(RunOutcome.Succeeded, implicitRun.detail)(implicitRun.outcome)
    assertResult(RunOutcome.Succeeded, explicitRun.detail)(explicitRun.outcome)
    assert(manifestPolicy(implicitRun).contains("openalex-slice-v2"))
    assertResult(partFiles(implicitRun))(partFiles(explicitRun))
  }

  test(
    "the driver invariant ACCEPTED = VENUE_POPULATED + VENUE_ABSENT fails the run, unpublished"
  ) {
    val seams = SourceSeams.production.copy(customize = (_: String, job: Job) => {
      job.setMapperClass(classOf[VenueOvercountingMapper])
    })
    val r = runBytes("venue-invariant", jsonl(venueLines*), seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("is not VENUE_POPULATED + VENUE_ABSENT"), r.detail)
    assert(!r.sourcePublished)
    assert(openSource(r).isLeft)
  }

  test("C1: the runner refuses an empty or blank --openalex-policy; a valid value parses") {
    def args(source: String, policy: String): Array[String] =
      Array(
        "--input",
        "/tmp/in.jsonl",
        "--source",
        source,
        "--evidence-class",
        "SYNTHETIC",
        "--snapshot",
        "s",
        "--base-commit",
        "c",
        "--tree-statement",
        "t",
        "--run-root",
        RunnerArguments.targetRoot.resolve("c1").toString,
        "--openalex-policy",
        policy
      )
    Vector(("CROSSREF", ""), ("OPENALEX", ""), ("OPENALEX", " \t"), ("CROSSREF", "  ")).foreach {
      case (source, policy) =>
        val parsed = SourceRunnerArguments.parse(args(source, policy))
        assert(parsed.isLeft, s"$source with ${policy.length} blank characters: $parsed")
        assert(parsed.left.toOption.get.contains("--openalex-policy"), parsed.toString)
    }
    // Controls: a valid value parses and reaches the run parameters; omitting the flag is unset.
    val valid = SourceRunnerArguments.parse(args("OPENALEX", v1)).fold(m => fail(m), identity)
    assertResult(Some(v1))(valid.openAlexPolicy)
    assertResult(v1)(valid.params.openAlexPolicy)
    val omitted = SourceRunnerArguments
      .parse(args("OPENALEX", v1).dropRight(2))
      .fold(m => fail(m), identity)
    assertResult(None)(omitted.openAlexPolicy)
    assert(!omitted.params.openAlexPolicyGiven)
  }

  private def manifestPolicy(r: SourceRunResult): Option[String] = {
    val text = new String(
      java.nio.file.Files.readAllBytes(r.runDir.resolve(SourcePipeline.RunManifestFile)),
      java.nio.charset.StandardCharsets.UTF_8
    )
    "\"policyVersion\":\"([^\"]+)\"".r.findFirstMatchIn(text).map(_.group(1))
  }
}
