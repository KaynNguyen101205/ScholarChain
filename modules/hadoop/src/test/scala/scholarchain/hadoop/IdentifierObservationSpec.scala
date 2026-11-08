package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  AuthorMention,
  ExactObservationOrigin,
  IdentifierNamespace,
  Provenance,
  RunIdAllocator,
  SourceIdentifierAssertion,
  SourceType,
  WorkRecord
}

import DblpTestSupport.{runId as dblpRunId, snapshot}
import IdentifierTestSupport.{dblpWork, openAlexWork, orcid}

// J03's per-line rules, without Hadoop (08 §2, §4; 10 N3, N4). Every input is SYNTHETIC, built
// here through the accepted J01 and J02 assembly, except the tracked DBLP fixture, which is also
// synthetic. Nothing here decides an identity: an observation is a normalized value at a location.
class IdentifierObservationSpec extends AnyFunSuite {

  private val identifierRun = new RunIdAllocator().allocate()

  private def dblpContext(max: Int = 25000, policy: String = "dblp-slice-v2") =
    UpstreamContext(
      UpstreamRole.DblpExtract,
      SourceType.Dblp,
      snapshot,
      dblpRunId,
      identifierRun,
      max,
      policy
    )

  private val sourceRunId = DblpTestSupport.runId

  private def sourceContext(max: Int = 25000) =
    UpstreamContext(
      UpstreamRole.SourceNormalize,
      SourceType.OpenAlex,
      snapshot,
      sourceRunId,
      identifierRun,
      max,
      OpenAlexWorkAssembly.PolicyVersion
    )

  private def work(xml: String): WorkRecord = DblpTestSupport.accepted(xml).work

  private def observed(o: ObservationOutcome): Observed =
    o match {
      case value: Observed => value
      case other           => throw new AssertionError("expected observations, got " + other)
    }

  private def reason(o: ObservationOutcome): IntegrityReason =
    o match {
      case IntegrityFailed(f) => f.reason
      case other => throw new AssertionError("expected an integrity failure, got " + other)
    }

  private val o1 = orcid("000000021825009")

  private def provenance(
      p: Provenance,
      policy: String = null,
      run: scholarchain.domain.RunId = null
  ) =
    Provenance
      .create(
        p.producer,
        p.sources,
        p.sourcesPointer,
        Option(run).getOrElse(p.runId),
        Option(policy).map(Some(_)).getOrElse(p.policyVersion),
        p.modelVersion,
        p.promptVersion,
        p.textHash
      )
      .fold(e => throw new AssertionError(e.mkString), identity)

  /** A work-v1 record rebuilt with another `doi` or provenance, as a hash-consistent tamper would.
    */
  private def rebuild(
      w: WorkRecord,
      doi: Option[String] = null,
      policy: String = null,
      mentionPolicy: String = null,
      run: scholarchain.domain.RunId = null
  ): WorkRecord = {
    val mentions = w.authors.map(m =>
      AuthorMention
        .create(
          m.mentionId,
          m.workId,
          m.position,
          m.rawName,
          m.normalizedName,
          m.homonymSuffix,
          m.sourceAuthorIds,
          m.affiliationsRaw,
          provenance(m.provenance, Option(mentionPolicy).getOrElse(policy), run)
        )
        .fold(e => throw new AssertionError(e.mkString), identity)
    )
    WorkRecord
      .create(
        w.workId,
        w.source,
        w.sourceRecordId,
        w.title,
        w.normalizedTitle,
        w.year,
        w.venueId,
        Option(doi).getOrElse(w.doi),
        w.arxivId,
        w.recordType,
        w.sourceUrls,
        mentions,
        w.abstractTextRef,
        provenance(w.provenance, policy, run)
      )
      .fold(e => throw new AssertionError(e.mkString), identity)
  }

  private def line(w: WorkRecord): String = WorkRecord.write(w)

  test("a DBLP DOI link and ORCID attribute become WORK_FIELD observations at work-v1 paths") {
    val w = work(
      dblpWork(
        "conf/x/1",
        Vector("Ann A" -> Some(o1), "Bob B" -> None),
        Vector("https://doi.org/10.5555/ABC", "http://example.org/landing")
      )
    )
    val out = observed(IdentifierObservations.dblpWork(line(w), dblpContext()))
    assertResult(Vector("sourceUrls[0]", "authors[0].sourceAuthorIds[0]"))(
      out.observations.map(_.sourcePath)
    )
    assert(out.observations.forall(_.originKind == ExactObservationOrigin.WorkField))
    assertResult(Vector("10.5555/abc", o1))(out.observations.map(_.normalizedValue))
    assertResult(w.workId.value)(out.observations.head.subjectId)
    assertResult(w.authors.head.mentionId.value)(out.observations(1).subjectId)
    assert(out.observations.forall(_.originRunId == dblpRunId))
    assert(out.observations.forall(_.originPolicyVersion == "dblp-slice-v2"))
    assert(out.observations.forall(_.provenance.runId == identifierRun))
    assert(out.observations.forall(_.provenance.policyVersion.contains("exact-identifier-v1")))
    val t = out.tally
    assertResult(1L)(t(IdentifierCounters.observations(IdentifierNamespace.Doi)))
    assertResult(1L)(t(IdentifierCounters.observations(IdentifierNamespace.Orcid)))
    assertResult(2L)(t(IdentifierCounters.DblpLinksInspected))
    assertResult(1L)(t(IdentifierCounters.DblpLinksNotDoi))
    assertResult(2L)(t(IdentifierCounters.DblpMentionsSeen))
    assertResult(1L)(t(IdentifierCounters.MentionsWithoutIdentifier))
    assertResult(0L)(t(IdentifierCounters.MissingKey))
    assertResult(1L)(t(IdentifierCounters.Accepted))
  }

  test("10 N3: MISSING_KEY counts a DBLP work with no eligible WORK observation") {
    val w = work(dblpWork("conf/x/2", Vector("Ann A" -> None), Vector("http://example.org/x")))
    val t = observed(IdentifierObservations.dblpWork(line(w), dblpContext())).tally
    assertResult(1L)(t(IdentifierCounters.MissingKey))
    assertResult(1L)(t(IdentifierCounters.MentionsWithoutIdentifier))
  }

  test("an ORCID with a bad check character is counted NOT_NORMALIZED_ORCID, never observed") {
    val w = work(dblpWork("conf/x/3", Vector("Ann A" -> Some("0000-0002-1825-0098")), Vector()))
    val out = observed(IdentifierObservations.dblpWork(line(w), dblpContext()))
    assert(out.observations.isEmpty)
    assertResult(1L)(out.tally(IdentifierCounters.notNormalized(IdentifierNamespace.Orcid)))
  }

  test(
    "10 N4: a DOI-shaped value that does not normalize is NOT_NORMALIZED_DOI; others are not DOI"
  ) {
    // Lower-casing U+0130 doubles its length, so the normalized value passes 512 units.
    val long = "10.5555/" + "İ" * 504
    assertResult(IdentifierCounters.notNormalized(IdentifierNamespace.Doi))(
      IdentifierObservations.ineligibleCounter(IdentifierNamespace.Doi, long)
    )
    assertResult(IdentifierCounters.DblpLinksNotDoi)(
      IdentifierObservations.ineligibleCounter(IdentifierNamespace.Doi, "http://example.org/x")
    )
    assertResult(IdentifierCounters.DblpLinksNotDoi)(
      IdentifierObservations.ineligibleCounter(
        IdentifierNamespace.Doi,
        "https://fixture.invalid/doi/10.0000/sc-fixture.w0001"
      )
    )
  }

  test("the tracked DBLP fixture gives no observation: its DOIs are not DOI-shaped, its iDs fail") {
    val outcomes =
      DblpTestSupport.outcomes(DblpTestSupport.repositoryBytes(PipelineTestSupport.fixture))
    val works = outcomes.collect { case AcceptedRecord(w, _, _) => w }
    assert(works.nonEmpty)
    val all = works.map(w => observed(IdentifierObservations.dblpWork(line(w), dblpContext())))
    assert(all.forall(_.observations.isEmpty))
    val t = all.foldLeft(CounterTally.empty)(_ merge _.tally)
    // dblp-slice-v2 accepts the fixture's articles: work-0002 adds two more orcid attributes.
    assertResult(5L)(t(IdentifierCounters.notNormalized(IdentifierNamespace.Orcid)))
    assertResult(works.size.toLong)(t(IdentifierCounters.MissingKey))
  }

  test("M1: doi = Some(d) with other keys, or with none, is FAILED DBLP_DOI_INCONSISTENT") {
    val w = work(dblpWork("conf/x/4", Vector("A A" -> None), Vector("https://doi.org/10.5555/a")))
    assertResult(Some("10.5555/a"))(w.doi)
    val other = rebuild(w, doi = Some("10.5555/b"))
    assertResult(IntegrityReason.DblpDoiInconsistent)(
      reason(IdentifierObservations.dblpWork(line(other), dblpContext()))
    )
    val none = work(dblpWork("conf/x/5", Vector("A A" -> None), Vector("http://example.org/a")))
    assertResult(IntegrityReason.DblpDoiInconsistent)(
      reason(
        IdentifierObservations.dblpWork(line(rebuild(none, doi = Some("10.5555/a"))), dblpContext())
      )
    )
  }

  test("M1: two DOI keys with doi = None are a visible multi-value subject, not a failure") {
    val w = work(
      dblpWork(
        "conf/x/6",
        Vector("A A" -> None),
        Vector("https://doi.org/10.5555/a", "https://doi.org/10.5555/b")
      )
    )
    assertResult(None)(w.doi)
    val out = observed(IdentifierObservations.dblpWork(line(w), dblpContext()))
    assertResult(2)(out.observations.size)
    assertResult(IntegrityReason.DblpDoiInconsistent)(
      reason(
        IdentifierObservations.dblpWork(line(rebuild(w, doi = Some("10.5555/a"))), dblpContext())
      )
    )
  }

  test("a work or mention under another policy is FAILED UNSUPPORTED_UPSTREAM_POLICY") {
    val w = work(dblpWork("conf/x/7", Vector("A A" -> Some(o1)), Vector()))
    assertResult(IntegrityReason.UnsupportedUpstreamPolicy)(
      reason(
        IdentifierObservations.dblpWork(line(rebuild(w, policy = "dblp-slice-v9")), dblpContext())
      )
    )
    val mentionOnly = rebuild(w, mentionPolicy = "dblp-slice-v9")
    assertResult(Some("dblp-slice-v2"))(mentionOnly.provenance.policyVersion)
    assertResult(IntegrityReason.UnsupportedUpstreamPolicy)(
      reason(IdentifierObservations.dblpWork(line(mentionOnly), dblpContext()))
    )
  }

  test("the record check is set membership AND equality with the run's observed label") {
    val w = work(dblpWork("conf/x/7b", Vector("A A" -> Some(o1)), Vector()))
    val v1 = rebuild(w, policy = "dblp-slice-v1")
    assert(
      observed(
        IdentifierObservations.dblpWork(line(v1), dblpContext(policy = "dblp-slice-v1"))
      ).observations.nonEmpty
    )
    assertResult(
      IntegrityReason.UnsupportedUpstreamPolicy,
      "v1 is accepted, but is not the run's v2"
    )(
      reason(IdentifierObservations.dblpWork(line(v1), dblpContext()))
    )
    assertResult(IntegrityReason.UnsupportedUpstreamPolicy, "v2 is not the run's v1")(
      reason(IdentifierObservations.dblpWork(line(w), dblpContext(policy = "dblp-slice-v1")))
    )
    assertResult(IntegrityReason.UnsupportedUpstreamPolicy, "a label outside the set never passes")(
      reason(
        IdentifierObservations.dblpWork(
          line(rebuild(w, policy = "dblp-slice-v9")),
          dblpContext(policy = "dblp-slice-v9")
        )
      )
    )
  }

  test("another run, snapshot or source is FAILED UPSTREAM_SOURCE_MISMATCH") {
    val w = work(dblpWork("conf/x/8", Vector("A A" -> None), Vector()))
    val other = new RunIdAllocator().allocate()
    assertResult(IntegrityReason.UpstreamSourceMismatch)(
      reason(IdentifierObservations.dblpWork(line(rebuild(w, run = other)), dblpContext()))
    )
    assertResult(IntegrityReason.UpstreamSourceMismatch)(
      reason(
        IdentifierObservations.dblpWork(line(w), dblpContext().copy(snapshot = "another-label"))
      )
    )
  }

  test("a gated line that does not decode is FAILED UPSTREAM_DECODE_FAILED") {
    assertResult(IntegrityReason.UpstreamDecodeFailed)(
      reason(IdentifierObservations.dblpWork("{}", dblpContext()))
    )
    assertResult(IntegrityReason.UpstreamDecodeFailed)(
      reason(IdentifierObservations.assertion("not json", sourceContext()))
    )
  }

  test("a record above maxObservationsPerRecord is one counted reject, with no observation") {
    val w = work(
      dblpWork("conf/x/9", Vector("A A" -> Some(o1)), Vector("https://doi.org/10.5555/z"))
    )
    IdentifierObservations.dblpWork(line(w), dblpContext(max = 1)) match {
      case RejectedObservationRecord(r, t) =>
        assertResult(IdentifierRejectReason.TooManyObservations)(r.reason)
        assertResult(2L)(r.observations)
        assertResult(1)(r.maxObservationsPerRecord)
        assertResult("conf/x/9")(r.recordId)
        assertResult(Right(r))(IdentifierRejectRecord.read(IdentifierRejectRecord.write(r)))
        assertResult(1L)(t(IdentifierCounters.Rejected))
        assertResult(0L)(t(IdentifierCounters.Accepted))
        assertResult(1L)(t(IdentifierCounters.Input))
        assertResult(1L)(t(IdentifierCounters.DblpMentionsSeen))
      case other => throw new AssertionError("expected a reject, got " + other)
    }
  }

  private def assertions(text: String): Vector[SourceIdentifierAssertion] =
    SourceTestSupport.bundleOf(SourceTestSupport.accepted(text)).assertions

  test("J02 assertions: eligible ones are observed with their sia1; the rest are counted") {
    val text = openAlexWork(
      "W7",
      Some("10.5555/Q"),
      Vector(("Ann A", Some("A1"), Some(o1)), ("Fix F", None, None)),
      extra = ""","ids":{"mag":"77"}"""
    )
    val all = assertions(text)
    val outcomes = all.map(a =>
      a -> observed(
        IdentifierObservations.assertion(SourceIdentifierAssertion.write(a), sourceContext())
      )
    )
    val emitted = outcomes.flatMap(_._2.observations)
    assertResult(
      Set(
        IdentifierNamespace.OpenAlexWork,
        IdentifierNamespace.Doi,
        IdentifierNamespace.OpenAlexAuthor,
        IdentifierNamespace.Orcid
      )
    )(emitted.map(_.namespace).toSet)
    assert(emitted.forall(o => o.sourceAssertionId.isDefined))
    assert(emitted.forall(_.originKind == ExactObservationOrigin.SourceAssertion))
    val t = outcomes.map(_._2.tally).foldLeft(CounterTally.empty)(_ merge _)
    assertResult(1L)(t(IdentifierCounters.notNormalized(IdentifierNamespace.Mag)))
    assertResult(all.size.toLong)(t(IdentifierCounters.InputSourceAssertions))
  }

  test("an unnormalized or fixture author ID, and a normalized institution, are counted only") {
    val text = SourceTestSupport.authored(
      "W8",
      """{"author":{"id":"fixture-openalex:A9"},"raw_author_name":"N",""" +
        """"institutions":[{"id":"https://openalex.org/I5","display_name":"X"}]}"""
    )
    val all = assertions(text)
    val outcomes = all.map(a =>
      observed(
        IdentifierObservations.assertion(SourceIdentifierAssertion.write(a), sourceContext())
      )
    )
    val t = outcomes.map(_.tally).foldLeft(CounterTally.empty)(_ merge _)
    assertResult(1L)(t(IdentifierCounters.notNormalized(IdentifierNamespace.OpenAlexAuthor)))
    assertResult(1L)(t(IdentifierCounters.notIndexed(IdentifierNamespace.OpenAlexInstitution)))
    assert(
      !outcomes.flatMap(_.observations).exists(_.namespace == IdentifierNamespace.OpenAlexAuthor)
    )
  }

  test("08 §4: a tampered normalizedValue does not decode, so it is UPSTREAM_DECODE_FAILED") {
    val doi = assertions(openAlexWork("W9", Some("10.5555/drift"), Vector()))
      .find(_.namespace == IdentifierNamespace.Doi)
      .get
    val tampered = SourceIdentifierAssertion
      .write(doi)
      .replace("\"normalizedValue\":\"10.5555/drift\"", "\"normalizedValue\":\"10.5555/other\"")
    assertResult(IntegrityReason.UpstreamDecodeFailed)(
      reason(IdentifierObservations.assertion(tampered, sourceContext()))
    )
  }

  test("an assertion under another policy or run is FAILED; a DBLP line read as one fails decode") {
    val a = assertions(openAlexWork("W10", Some("10.5555/p"), Vector())).head
    val text = SourceIdentifierAssertion.write(a)
    assertResult(IntegrityReason.UnsupportedUpstreamPolicy)(
      reason(
        IdentifierObservations.assertion(
          // 4C-HE-1: v1 is an accepted OpenAlex label, but not this run's observed v2.
          text.replace("\"openalex-slice-v2\"", "\"openalex-slice-v1\""),
          sourceContext()
        )
      )
    )
    val other = new RunIdAllocator().allocate()
    assertResult(IntegrityReason.UpstreamSourceMismatch)(
      reason(IdentifierObservations.assertion(text, sourceContext().copy(originRunId = other)))
    )
    val w = work(dblpWork("conf/x/10", Vector("A A" -> None), Vector()))
    assertResult(IntegrityReason.UpstreamDecodeFailed)(
      reason(IdentifierObservations.assertion(line(w), sourceContext()))
    )
  }
}
