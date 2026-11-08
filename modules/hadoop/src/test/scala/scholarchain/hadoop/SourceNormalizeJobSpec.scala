package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  AuthorMention,
  Institution,
  SourceAssociation,
  SourceIdentifierAssertion,
  Topic,
  WireJson,
  WireValue,
  WorkRecord
}

import DblpTestSupport.utf8
import SourceTestSupport.*

// J02 through the real local job: keys, duplicate and conflict bundles, entity variants, every
// reachable reject reason with its counter, the field tallies, the driver invariants and the
// counter budget. All inputs are SYNTHETIC.
class SourceNormalizeJobSpec extends AnyFunSuite {

  private def full(
      id: String,
      title: String,
      institution: (String, String),
      topic: (String, String)
  ): String =
    work(
      id,
      s""""title":"$title","display_name":"$title","type":"article","publication_year":2020,""" +
        s""""doi":"https://doi.org/10.1/$id","ids":{"openalex":"https://openalex.org/$id","doi":"https://doi.org/10.1/$id","mag":"1"},""" +
        s""""authorships":[{"raw_author_name":"Ann","author":{"id":"https://openalex.org/A1","orcid":"https://orcid.org/0000-0002-1825-0097","observed_orcids":[]},"institutions":[{"id":"https://openalex.org/${institution._1}","ror":"https://ror.org/r","display_name":"${institution._2}"}]},""" +
        s"""{"raw_author_name":"Bob","author":{"id":"https://openalex.org/A2"}}],""" +
        s""""primary_topic":{"id":"https://openalex.org/${topic._1}","display_name":"${topic._2}","score":0.9},""" +
        s""""topics":[{"id":"https://openalex.org/${topic._1}","display_name":"${topic._2}","score":0.9}]"""
    )

  private val bounds: SourceBounds = testBounds.copy(
    lines = testBounds.lines.copy(maxRecordBytes = 8192),
    records = testBounds.records.copy(
      maxJsonDepth = 16,
      maxAuthorsPerWork = 3,
      maxArrayMembers = 3,
      maxAssertionsPerWork = 16,
      maxAssociationsPerWork = 4,
      maxBundleBytes = 13000
    )
  )

  private val accepted: Vector[String] = Vector(
    full("W1", "One", "I1" -> "Uni A", "T1" -> "Topic One"),
    full("W1", "One", "I1" -> "Uni A", "T1" -> "Topic One"),
    full("W2", "Two", "I1" -> "Uni A", "T1" -> "Topic One"),
    full("W3", "Three A", "I3" -> "Only in a conflict", "T1" -> "Topic One"),
    full("W3", "Three B", "I3" -> "Only in a conflict", "T1" -> "Topic One"),
    full("W4", "Four", "I1" -> "Uni A prime", "T2" -> "Topic Two"),
    full("W5", "Five", "I1" -> "Uni A", "T2" -> "Topic Two prime")
  )

  private val long = "n" * 1800

  private val rejectedLines: Vector[(String, SourceRejectReason)] = Vector(
    "   " -> SourceRejectReason.BlankLine,
    ("﻿" + work("W90")) -> SourceRejectReason.InvalidEncoding,
    ("[" * 20 + "]" * 20) -> SourceRejectReason.JsonTooDeep,
    "not json" -> SourceRejectReason.MalformedJson,
    "[1]" -> SourceRejectReason.NotAJsonObject,
    """{"title":"T","authorships":[{},{},{},{}]}""" -> SourceRejectReason.TooManyAuthors,
    """{"title":"T","topics":[{},{},{},{}]}""" -> SourceRejectReason.TooManyArrayMembers,
    work(
      "W91",
      """"title":"T","doi":"d","ids":{"a":"1","b":"2","c":"3"},"authorships":[{"raw_orcid":"x","author":{"id":"1","orcid":"2","observed_orcids":["3","4","5"]}},{"raw_orcid":"x","author":{"id":"1","orcid":"2","observed_orcids":["3","4","5"]}}]"""
    ) ->
      SourceRejectReason.TooManyAssertions,
    work("W92", """"title":"T","topics":[{},{},{}],"authorships":[{"institutions":[{},{}]}]""") ->
      SourceRejectReason.TooManyAssociations,
    work("W93", """"title":"T","authorships":"x"""") -> SourceRejectReason.MalformedField,
    work("W94", "\"title\":\"a" + "\\" + "u0000\"") -> SourceRejectReason.InvalidText,
    """{"title":"T"}""" -> SourceRejectReason.MissingId,
    """{"id":"fixture-openalex:W9000000001","title":"T"}""" -> SourceRejectReason.InvalidAnchor,
    work("W95", """"title":null""") -> SourceRejectReason.MissingTitle,
    work("W96", """"title":"T","publication_year":2005.5""") -> SourceRejectReason.InvalidYear,
    work("W97", """"title":"T","authorships":[{"raw_author_name":" "}]""") ->
      SourceRejectReason.BlankAuthor,
    work(
      "W98",
      s""""title":"$long",""" + s""""authorships":[{"raw_author_name":"$long"},{"raw_author_name":"$long"},{"raw_author_name":"$long"}]"""
    ) ->
      SourceRejectReason.BundleTooLarge,
    work("W99", s""""title":"${"x" * 9000}"""") -> SourceRejectReason.RecordTooLarge
  )

  // The final line has no LF on purpose.
  private val input: Array[Byte] =
    utf8((accepted ++ rejectedLines.map(_._1)).mkString("\n") + "\n" + work("W100"))

  private lazy val result: SourceRunResult = runBytes("j02-broad", input, bounds)

  test("the broad run succeeds, publishes, and passes openSource") {
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    assert(result.sourcePublished)
    assertResult(SourcePipeline.CommittedState)(result.sourceRunCompletion)
    assert(openSource(result).isRight, openSource(result))
  }

  test("INPUT = ACCEPTED + REJECTED = the planned lines, and every other invariant holds") {
    val lines = accepted.size + rejectedLines.size + 1
    assertResult(lines.toLong)(counter(result, SourceCounters.Input))
    assertResult((accepted.size + 1).toLong)(counter(result, SourceCounters.Accepted))
    assertResult(rejectedLines.size.toLong)(counter(result, SourceCounters.Rejected))
    assertResult(counter(result, SourceCounters.Accepted))(
      SourceCounters.DoiOutcomes.map(counter(result, _)).sum
    )
    assertResult(counter(result, SourceCounters.Accepted))(
      counter(result, SourceCounters.PublishedWorks) +
        counter(result, SourceCounters.ConflictBundles) + counter(result, SourceCounters.Duplicate)
    )
    assertResult(1L)(counter(result, SourceCounters.NoFinalNewline))
  }

  test("every reachable reject reason is written once and counted, with its counter") {
    val written = rejects(result)
    assertResult(rejectedLines.map(_._2.wire).sorted)(written.map(_.reason.wire).sorted)
    rejectedLines.foreach { case (_, reason) =>
      assertResult(1L, reason.wire)(counter(result, SourceCounters.reject(reason)))
    }
    assertResult(1L)(counter(result, SourceCounters.MissingKey))
    assert(written.forall(_.job == SourceJobNames.Normalize))
    // SCHEMA_FAILURE is defensive: every value is checked before its contract create.
    assertResult(0L)(counter(result, SourceCounters.reject(SourceRejectReason.SchemaFailure)))
  }

  test(
    "byte-equal bundles are one work and a DUPLICATE; differing ones are a CONFLICT, no winner"
  ) {
    val works = lines(result, "works").map(l => WorkRecord.read(l).toOption.get.workId.value)
    assertResult(
      Vector("openalex:W1", "openalex:W100", "openalex:W2", "openalex:W4", "openalex:W5")
    )(
      works.sorted
    )
    assertResult(1L)(counter(result, SourceCounters.Duplicate))
    assertResult(1L)(counter(result, SourceCounters.Conflict))
    assertResult(2L)(counter(result, SourceCounters.ConflictBundles))
    val conflicts = lines(result, "conflicts").map(l => SourceBundle.read(l).toOption.get)
    assertResult(Vector("Three A", "Three B"))(conflicts.map(_.work.title).sorted)
    val subjects = lines(result, "assertions").map(l =>
      SourceIdentifierAssertion.read(l).toOption.get.provenance.sources.head.recordId
    )
    assert(!subjects.contains("W3"), "a conflicted work's assertions are not published")
    val froms = lines(result, "associations").map(l =>
      SourceAssociation.read(l).toOption.get.provenance.sources.head.recordId
    )
    assert(!froms.contains("W3"))
  }

  test("mentions, assertions and associations of published works are written once each") {
    assertResult(counter(result, SourceCounters.PublishedMentions))(
      lines(result, "mentions").size.toLong
    )
    assertResult(counter(result, SourceCounters.PublishedAssertions))(
      lines(result, "assertions").size.toLong
    )
    assertResult(counter(result, SourceCounters.PublishedAssociations))(
      lines(result, "associations").size.toLong
    )
    lines(result, "mentions").foreach(l => assert(AuthorMention.read(l).isRight, l))
    val ids = lines(result, "assertions").map(l =>
      SourceIdentifierAssertion.read(l).toOption.get.assertionId
    )
    assertResult(ids.size)(ids.distinct.size)
  }

  test("entities collapse across works, and every distinct variant is published, none chosen") {
    val institutions = lines(result, "institutions").map(l => Institution.read(l).toOption.get)
    assertResult(Vector("Only in a conflict", "Uni A", "Uni A prime"))(
      institutions.map(_.name).sorted
    )
    assertResult(1L)(counter(result, SourceCounters.InstitutionVariant))
    val topics = lines(result, "topics").map(l => Topic.read(l).toOption.get)
    assertResult(Vector("Topic One", "Topic Two", "Topic Two prime"))(topics.map(_.name).sorted)
    assertResult(1L)(counter(result, SourceCounters.TopicVariant))
    assertResult(3L)(counter(result, SourceCounters.PublishedInstitutions))
  }

  test("RR6: an entity seen only in a conflicted work is published, and points into conflicts") {
    val only = lines(result, "institutions")
      .map(l => Institution.read(l).toOption.get)
      .find(_.name == "Only in a conflict")
      .get
    val target = only.institutionId.value
    assert(lines(result, "associations").forall(l => !l.contains("\"toId\":\"" + target + "\"")))
    assert(lines(result, "conflicts").exists(_.contains("\"toId\":\"" + target + "\"")))
  }

  test("stats has one line per W, I and T group, and none for R or F") {
    val kinds = lines(result, "stats").map { l =>
      WireJson.parse(l) match {
        case Right(WireValue.WObject(fs)) =>
          fs.collectFirst { case ("kind", WireValue.WString(k)) => k }.get
        case other => fail(other.toString)
      }
    }
    assertResult(6)(kinds.count(_ == "work"))
    assertResult(2)(kinds.count(_ == "institution"))
    assertResult(2)(kinds.count(_ == "topic"))
  }

  test("field tallies are a closed, nonzero catalog, summed across tasks") {
    val t = tallies(result)
    assert(t.nonEmpty)
    assert(t.keySet.forall(FieldTally.isKnown), t.keySet)
    assert(t.values.forall(_ > 0L))
    assert(t(FieldTally.missing("IDS")) >= 1L)
  }

  test("user counters stay within the budget of 64; the total is recorded as measured") {
    val groups = report(result).counters
    val user = Vector(DblpCounters.IngestGroup, SourceCounters.OpenAlexGroup)
      .map(g => groups.getOrElse(g, Map.empty).size)
      .sum
    val total = groups.values.map(_.size).sum
    info(s"user counters: $user; all counters, framework included: $total")
    assert(user <= SourceCounters.MaxUserCounters, user)
    groups.getOrElse(SourceCounters.OpenAlexGroup, Map.empty).keys.foreach { name =>
      assert(SourceCounters.Catalog.exists(_.name == name), name)
    }
  }

  test("the run outcome and manifest are source schemas, not the DBLP ones") {
    val outcome = outcomeText(result)
    assert(outcome.startsWith("{\"schemaVersion\":\"source-run-outcome-v1\""), outcome)
    assert(outcome.contains("\"sourcePublished\":true"))
    val manifest = new String(
      java.nio.file.Files.readAllBytes(result.runDir.resolve(SourcePipeline.RunManifestFile)),
      "UTF-8"
    )
    assert(manifest.contains("\"schemaVersion\":\"source-run-manifest-v1\""))
    assert(manifest.contains("\"policyVersion\":\"openalex-slice-v2\""))
    assert(manifest.contains("\"maxAssertionsPerWork\":16"))
  }
}
