package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.util.Arrays

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{UnsignedUtf8, WireJson, WireValue, WorkRecord}

import J01SynthSupport.*

// J01 preparation over the synthetic P3 fixture. Everything here is pure and in process: the real
// planner, range readers, extractor and reducer buffer, but no Hadoop job. Expected values are the
// fixture's literal expectations (J01SynthSupport), never a production output. The one test that
// starts Hadoop is J01SynthHadoopSpec.
class J01PreparationSpec extends AnyFunSuite {

  private lazy val done: PrepCompleted = completed(J01Preparation.prepare(request()))
  private lazy val result: PrepResult = done.result

  private def occurrence(ordinal: Int): SourceOccurrence = result.occurrences(ordinal - 1)

  private def accepted(ordinal: Int): OccurrenceAccepted =
    occurrence(ordinal).outcome match {
      case a: OccurrenceAccepted => a
      case other                 => fail("ordinal " + ordinal + " is not accepted: " + other)
    }

  private def count(name: CounterName): Long = result.counters(name)

  private def work(ordinal: Int): WorkRecord =
    WorkRecord.read(accepted(ordinal).workLine) match {
      case Right(value) => value
      case Left(errors) => fail(errors.mkString("; "))
    }

  private def rejectReason(literal: String): RejectReason =
    literal match {
      case "MissingTitle"    => RejectReason.MissingTitle
      case "UnsupportedType" => RejectReason.UnsupportedRecordType
      case other             => fail("unknown literal rejection " + other)
    }

  // ---- occurrence outcomes --------------------------------------------------------------------

  test("ordinals, offsets, lengths and frame hashes are the fixture's, and 2 and 11 reject") {
    assertResult(12)(result.occurrences.size)
    assertResult((1 to 12).toVector)(result.occurrences.map(_.ordinal))
    frames.foreach { f =>
      val o = occurrence(f.ordinal)
      assertResult(f.offset, "offset " + f.ordinal)(o.offset)
      assertResult(f.length, "length " + f.ordinal)(o.byteLength)
      assertResult("sha256:" + f.sha, "sha " + f.ordinal)(o.frameSha256)
      (f.rejection, o.outcome) match {
        case (Some(literal), rejected: OccurrenceRejected) =>
          assertResult(rejectReason(literal), "reason " + f.ordinal)(rejected.reason)
        case (None, _: OccurrenceAccepted) => ()
        case (_, other) => fail("ordinal " + f.ordinal + " has the wrong outcome kind: " + other)
      }
    }
    val rejectedOrdinals = result.occurrences.collect {
      case o if o.outcome.isInstanceOf[OccurrenceRejected] => o.ordinal
    }
    assertResult(Vector(2, 11))(rejectedOrdinals)
  }

  test("the equality value is the exact WorkRecord.write bytes: 4=7, 5=9, 1=12, 1!=10") {
    val ordinals = frames.filter(_.rejection.isEmpty).map(_.ordinal)
    ordinals.foreach { n =>
      val value = accepted(n)
      assertResult(frame(n).workId)(value.workId)
      assertResult(frame(n).authorCount, "authors " + n)(value.authorCount)
      assertResult(frame(n).title.get, "title " + n)(work(n).title)
      assertResult(value.workLine)(WorkRecord.write(work(n)))
      assert(
        Arrays.equals(value.wireBytes, WorkRecord.write(work(n)).getBytes(StandardCharsets.UTF_8))
      )
      assertResult("W|" + frame(n).workId)(value.workKey)
    }
    def equal(a: Int, b: Int): Boolean = Arrays.equals(accepted(a).wireBytes, accepted(b).wireBytes)
    assert(equal(4, 7))
    assert(equal(5, 9))
    assert(equal(1, 12))
    assert(!equal(1, 10))
    // The literal classes decide every pair.
    for (a <- ordinals; b <- ordinals if a < b)
      assertResult(frame(a).equivalenceClass == frame(b).equivalenceClass, a + " vs " + b)(
        equal(a, b)
      )
  }

  test("the frame offset, length and hash are a sidecar, outside the equality value") {
    assert(accepted(4).workLine == accepted(7).workLine)
    assert(occurrence(4).offset != occurrence(7).offset)
    assert(occurrence(4).frameSha256 != occurrence(7).frameSha256)
    assert(occurrence(4).byteLength != occurrence(7).byteLength)
    // Ordinal 4 holds the literal e acute and 7 the entity: both decode to the same author.
    assertResult("Mira Synthé")(work(4).authors.head.rawName)
    assertResult("Mira Synthé")(work(7).authors.head.rawName)
  }

  test("every work carries its provenance: source record, run ID and policy version") {
    frames.filter(_.rejection.isEmpty).foreach { f =>
      val provenance = work(f.ordinal).provenance
      assertResult(JobNames.Extract)(provenance.producer)
      assertResult(DblpTestSupport.runId)(provenance.runId)
      assertResult(Some(DblpFieldAssembly.PolicyVersion))(provenance.policyVersion)
      assertResult(1)(provenance.sources.size)
      assert(provenance.sources.head.toString.contains(f.key), "source record " + f.ordinal)
    }
    assertResult(DblpTestSupport.runId)(result.runId)
    assertResult(DblpTestSupport.snapshot)(result.snapshot)
  }

  // ---- groups and counters --------------------------------------------------------------------

  test("all six groups match expected.json") {
    assertResult(groups.size)(result.groups.size)
    assertResult(6)(result.groups.size)
    groups.zip(result.groups).foreach { case (want, got) =>
      assertResult(want.workId)(got.workId)
      assertResult(want.occurrences, want.workId)(got.occurrences)
      assertResult(want.variants, want.workId)(got.variants)
      assertResult(want.duplicates, want.workId)(got.duplicateOccurrences)
      assertResult(want.published, want.workId)(got.published)
      assertResult(want.eligible, want.workId)(got.eligible)
      assertResult(want.representative, want.workId)(got.representative)
    }
  }

  test("every counter equals the fixture's literal count, and the accounting reconciles") {
    assertResult(expectedCount("input_records"))(count(DblpCounters.Input))
    assertResult(12L)(count(DblpCounters.Input))
    assertResult(expectedCount("accepted_occurrences"))(count(DblpCounters.Accepted))
    assertResult(10L)(count(DblpCounters.Accepted))
    assertResult(expectedCount("rejected_occurrences"))(count(DblpCounters.Rejected))
    assertResult(2L)(count(DblpCounters.Rejected))
    assertResult(expectedCount("duplicate_work_occurrences"))(count(DblpCounters.Duplicate))
    assertResult(3L)(count(DblpCounters.Duplicate))
    assertResult(expectedCount("conflict_groups"))(count(DblpCounters.Conflict))
    assertResult(1L)(count(DblpCounters.Conflict))
    assertResult(expectedCount("published_works"))(count(DblpCounters.PublishedWorks))
    assertResult(5L)(count(DblpCounters.PublishedWorks))
    assertResult(expectedCount("published_mentions"))(count(DblpCounters.PublishedMentions))
    assertResult(4L)(count(DblpCounters.PublishedMentions))
    assertResult(1L)(count(DblpCounters.reject(RejectReason.MissingTitle)))
    assertResult(1L)(count(DblpCounters.reject(RejectReason.UnsupportedRecordType)))
    assertResult(expectedCount("work_groups"))(result.groups.size.toLong)
    assertResult(expectedCount("distinct_work_variants"))(result.groups.map(_.variants.size).sum)
    assertResult(expectedCount("conflict_distinct_variants"))(
      result.groups.filter(_.conflicted).map(_.variants.size).sum
    )
    assertResult(expectedCount("authored_eligible_works"))(result.eligibleIds.size.toLong)
    assertResult(expectedCount("zero_author_published_works"))(
      result.groups.count(g => g.published && !g.eligible).toLong
    )
    // 12 = 10 + 2, and 10 = 5 + 2 + 3.
    assertResult(count(DblpCounters.Input))(
      count(DblpCounters.Accepted) + count(DblpCounters.Rejected)
    )
    assertResult(count(DblpCounters.Accepted))(
      count(DblpCounters.PublishedWorks) + 2L + count(DblpCounters.Duplicate)
    )
  }

  // ---- membership -----------------------------------------------------------------------------

  test("membership is the exact unique IDs, by unsigned UTF-8 order, for cutoffs 2 and 4") {
    assertResult(expectedIds("authored_eligible_ids"))(result.eligibleIds)
    assertResult(2)(result.cutoffs.size)
    assertResult(SmallIds)(result.cutoffs(0).ids)
    assertResult(LargeIds)(result.cutoffs(1).ids)
    assertResult(cut("small").ids)(result.cutoffs(0).ids)
    assertResult(cut("large").ids)(result.cutoffs(1).ids)
    result.cutoffs.foreach { projection =>
      assertResult(projection.ids.distinct)(projection.ids)
      assert(UnsignedUtf8.isStrictlyAscending(projection.ids))
      assert(!projection.ids.contains("dblp:p3-synth/a-zero"), "no zero-author work")
      assert(!projection.ids.contains("dblp:p3-synth/a-conflict"), "no late-conflict key")
    }
    assert(LargeIds.take(2) == SmallIds, "the cutoffs are nested")
  }

  test("the representative is the earliest accepted occurrence, never a rejected or later one") {
    val representatives = result.groups.map(g => g.workId -> g.representative).toMap
    assertResult(Some(4))(representatives("dblp:p3-synth/w10"))
    assertResult(Some(5))(representatives("dblp:p3-synth/w2")) // ordinal 2 is a rejected w2
    assertResult(Some(6))(representatives("dblp:p3-synth/w1"))
    assertResult(Some(8))(representatives("dblp:p3-synth/w3"))
    assertResult(None)(representatives("dblp:p3-synth/a-conflict"))
    assertResult(Vector(4, 6))(result.cutoffs(0).frames.map(_.sourceOrdinal))
    assertResult(Vector(4, 5, 6, 8))(result.cutoffs(1).frames.map(_.sourceOrdinal))
  }

  // ---- projection -----------------------------------------------------------------------------

  test("projected bytes, membership bytes, hashes and byte offsets are exactly the fixture's") {
    List("small", "large").zip(result.cutoffs).foreach { case (name, projection) =>
      assertResult(Vector.empty[String], name)(mismatches(name, observe(projection)))
      assertResult(cut(name).xmlSha, name)(projection.xmlSha256)
      assertResult(cut(name).membershipSha, name)(projection.membershipSha256)
      assertResult(cut(name).xmlBytes, name)(projection.xml.length)
    }
    assertResult(Vector(419L, 633L))(result.cutoffs(0).frames.map(_.sourceOffset))
    assertResult(Vector(419L, 522L, 633L, 849L))(result.cutoffs(1).frames.map(_.sourceOffset))
    assertResult(Vector(89L, 192L))(result.cutoffs(0).frames.map(_.projectedOffset))
    assertResult(Vector(89L, 192L, 303L, 407L))(result.cutoffs(1).frames.map(_.projectedOffset))
    result.cutoffs.foreach { projection =>
      projection.frames.foreach { f =>
        val at = f.projectedOffset.toInt
        val bytes = Arrays.copyOfRange(projection.xml, at, at + f.projectedLength.toInt)
        assert(Arrays.equals(bytes, resource(f"frames/${f.sourceOrdinal}%04d.xml")))
        assertResult('\n'.toByte)(projection.xml(at + f.projectedLength.toInt))
      }
      // The literal e acute stays two bytes.
      assert(projection.xml.indices.exists(i =>
        i + 1 < projection.xml.length && (projection.xml(i) & 0xff) == 0xc3 &&
          (projection.xml(i + 1) & 0xff) == 0xa9
      ))
    }
  }

  test("each projection replays through J01 to the same IDs, frames and work lines") {
    List("small", "large").zip(result.cutoffs).foreach { case (name, projection) =>
      // An independent route: the shared pure pipeline of the other specs, under its own run ID.
      val replay = DblpTestSupport.outcomes(projection.xml)
      val replayed = replay.collect { case AcceptedRecord(w, _, _) => w.workId.value }
      assertResult(replay.size, name)(replayed.size)
      assertResult(cut(name).ids, name)(UnsignedUtf8.sorted(replayed.distinct))
      assertResult(cut(name).count, name)(replayed.size)
      val replayMembership = UnsignedUtf8.sorted(replayed.distinct).map(_ + "\n").mkString
      assertResult(cut(name).membershipSha, name)(
        sha256Hex(replayMembership.getBytes(StandardCharsets.UTF_8))
      )
      // The preparation's own replay, same context: every check of this cutoff held.
      val own = result.checks.filter(_.startsWith(name + ":"))
      assert(own.contains(name + ":replay-membership-exact"))
      assert(own.contains(name + ":replay-work-lines-equal-source-representatives"))
      assert(own.contains(name + ":replay-frames-same-order-and-hash"))
    }
    assertResult(result.checks.distinct)(result.checks)
  }

  // ---- real split and replay behaviour --------------------------------------------------------

  test("the source is split at the start of ordinal 7, and the partitions are the fixture's") {
    assertResult(Vector(89L, 737L))(result.rangeStarts)
    assertResult(frame(7).offset)(result.rangeStarts(1))
    frames.foreach { f =>
      assertResult(if (f.partition == "early") 0 else 1, "ordinal " + f.ordinal)(
        occurrence(f.ordinal).partition
      )
    }
  }

  test("the result does not depend on range order or on the split size") {
    var planned = Vector.empty[RecordRange]
    val reversed = completed(
      J01Preparation.prepare(
        request(),
        PrepSeams(rangeOrder = ranges => { planned = ranges; ranges.reverse })
      )
    )
    assertResult(2)(planned.size)
    assertResult(result.occurrences)(reversed.result.occurrences)
    assertResult(done.receipt)(reversed.receipt)
    val single = completed(J01Preparation.prepare(request(splitBytes = 1L << 30)))
    assertResult(Vector(89L))(single.result.rangeStarts)
    assertResult(result.groups)(single.result.groups)
    assertResult(result.eligibleIds)(single.result.eligibleIds)
    assertResult(result.counters)(single.result.counters)
    single.result.cutoffs.zip(result.cutoffs).foreach { case (a, b) =>
      assert(Arrays.equals(a.xml, b.xml))
      assert(Arrays.equals(a.membership, b.membership))
    }
  }

  test("the output is the same on every run") {
    val again = completed(J01Preparation.prepare(request()))
    assertResult(done.receipt)(again.receipt)
    assertResult(done.receipt.sha256)(sha256Hex(done.receipt.json.getBytes(StandardCharsets.UTF_8)))
  }

  // ---- completion is withheld -----------------------------------------------------------------

  test("traversal is complete before any selection: every occurrence is visited") {
    val calls = ArrayBuffer.empty[Int]
    val outcome = J01Preparation.prepare(
      request(),
      PrepSeams(afterOccurrence = n => { calls += n; None })
    )
    // Four eligible works have appeared by ordinal 8, and the traversal still reads 9 to 12.
    assertResult((1 to 12).toVector)(calls.toVector)
    assertResult(SmallIds)(completed(outcome).result.cutoffs(0).ids)
  }

  test("a shortfall withholds completion and pads nothing") {
    val held = withheld(
      J01Preparation.prepare(
        request(cutoffs = Vector(PrepCutoff("small", 2), PrepCutoff("large", 5)))
      )
    )
    assertResult(PrepWithheldReason.Shortfall)(held.reason)
    assertResult(Some(4))(held.observed.authoredEligible)
    assertResult(12)(held.observed.occurrencesRead)
    assert(held.detail.contains("large") && !held.detail.contains("small"), held.detail)
    // Six work keys exist: a cutoff of 6 would be met only by padding with a-zero and a-conflict.
    val six = withheld(
      J01Preparation.prepare(request(cutoffs = Vector(PrepCutoff("all", 6))))
    )
    assertResult(PrepWithheldReason.Shortfall)(six.reason)
    assertResult(Some(4))(six.observed.authoredEligible)
  }

  test("a withheld outcome carries no receipt") {
    val outcomes = List(
      J01Preparation.prepare(request(bytes = incomplete)),
      J01Preparation.prepare(request(cutoffs = Vector(PrepCutoff("large", 5)))),
      J01Preparation.prepare(
        request(),
        PrepSeams(afterOccurrence = n => if (n == 9) Some(PrepAbort.ResourceAbort) else None)
      )
    )
    outcomes.foreach {
      case _: PrepCompleted => fail("a receipt exists for a withheld case")
      case _: PrepWithheld  => ()
    }
  }

  test("a source with no closing root withholds completion") {
    val held = withheld(J01Preparation.prepare(request(bytes = incomplete)))
    assertResult(PrepWithheldReason.IncompleteTraversal)(held.reason)
    assertResult(None)(held.observed.authoredEligible)
    val sameCutoffs = withheld(
      J01Preparation.prepare(request(bytes = incomplete, cutoffs = DefaultCutoffs))
    )
    assertResult(PrepWithheldReason.IncompleteTraversal)(sameCutoffs.reason)
  }

  test("a source cut inside a record withholds completion") {
    val cut9 = Arrays.copyOfRange(source, 0, (frame(9).offset + 20L).toInt)
    assertResult(PrepWithheldReason.IncompleteTraversal)(
      withheld(J01Preparation.prepare(request(bytes = cut9))).reason
    )
  }

  test("a resource abort, at ordinal 9 or after the last record, withholds completion") {
    List(9, 12).foreach { at =>
      val held = withheld(
        J01Preparation.prepare(
          request(),
          PrepSeams(afterOccurrence = n => if (n == at) Some(PrepAbort.ResourceAbort) else None)
        )
      )
      assertResult(PrepWithheldReason.ResourceAbort, "at " + at)(held.reason)
      assertResult(at, "at " + at)(held.observed.occurrencesRead)
      assertResult(None, "no membership is chosen on abort")(held.observed.authoredEligible)
    }
  }

  test("a kill with no confirmed exit withholds completion") {
    val held = withheld(
      J01Preparation.prepare(
        request(),
        PrepSeams(afterOccurrence = n => if (n == 9) Some(PrepAbort.KillUnconfirmed) else None)
      )
    )
    assertResult(PrepWithheldReason.KillUnconfirmed)(held.reason)
  }

  test("a group above maxGroupValues withholds completion") {
    val held = withheld(J01Preparation.prepare(request().copy(maxGroupValues = 1)))
    assertResult(PrepWithheldReason.ResourceBound)(held.reason)
  }

  test("an unapproved evidence class and a bad request are refused before any byte is read") {
    List(EvidenceClass.RealReserialized, EvidenceClass.RealRawExtract).foreach { evidence =>
      assertResult(PrepWithheldReason.EvidenceClassNotApproved)(
        withheld(J01Preparation.prepare(request(evidence = evidence))).reason
      )
    }
    val bad = List(
      request(cutoffs = Vector.empty),
      request(cutoffs = Vector(PrepCutoff("a", 4), PrepCutoff("b", 2))),
      request(cutoffs = Vector(PrepCutoff("a", 2), PrepCutoff("b", 2))),
      request(cutoffs = Vector(PrepCutoff("a", 0))),
      request(cutoffs = Vector(PrepCutoff("a", 1), PrepCutoff("a", 2))),
      request(cutoffs = Vector(PrepCutoff("Small", 1))),
      request(splitBytes = 0L),
      request(name = "input.xml.gz")
    )
    bad.foreach(r =>
      assertResult(PrepWithheldReason.InvalidRequest)(withheld(J01Preparation.prepare(r)).reason)
    )
  }

  // ---- the receipt ----------------------------------------------------------------------------

  test("the receipt is a separate, versioned, provenance-carrying record") {
    val parsed = WireJson.parse(done.receipt.json) match {
      case Right(value) => value
      case Left(errors) => fail(errors.mkString("; "))
    }
    assertResult(J01Preparation.CompletionSchema)(str(field(parsed, "schema")))
    assertResult("j01-prep-completion-v1")(str(field(parsed, "schema")))
    assertResult(J01Preparation.Version)(str(field(parsed, "preparationVersion")))
    assertResult("COMPLETE")(str(field(parsed, "status")))
    assertResult("SYNTHETIC")(str(field(parsed, "evidenceClass")))
    assertResult(DblpTestSupport.runId.value)(str(field(parsed, "runId")))
    assertResult(DblpTestSupport.snapshot)(str(field(parsed, "snapshot")))
    assertResult(DblpFieldAssembly.PolicyVersion)(str(field(parsed, "policyVersion")))
    assertResult(sha256Hex(source))(str(field(field(parsed, "source"), "sha256")))
    assertResult(1412L)(long(field(field(parsed, "source"), "bytes")))
    val traversal = field(parsed, "traversal")
    assertResult(WireValue.WBool(true))(field(traversal, "complete"))
    assertResult(12L)(long(field(traversal, "readRecords")))
    assertResult(12L)(long(field(traversal, "plannedRecords")))
    val counters = field(parsed, "counters")
    assertResult(12L)(long(field(counters, "INPUT")))
    assertResult(10L)(long(field(counters, "ACCEPTED")))
    assertResult(2L)(long(field(counters, "REJECTED")))
    assertResult(3L)(long(field(counters, "DUPLICATE")))
    assertResult(1L)(long(field(counters, "CONFLICT")))
    assertResult(5L)(long(field(counters, "PUBLISHED_WORKS")))
    assertResult(4L)(long(field(counters, "PUBLISHED_MENTIONS")))
    val cutoffs = items(field(parsed, "cutoffs"))
    assertResult(Vector("small", "large"))(cutoffs.map(c => str(field(c, "name"))))
    assertResult(SmallIds)(items(field(cutoffs(0), "ids")).map(str))
    assertResult(LargeIds)(items(field(cutoffs(1), "ids")).map(str))
    assertResult(cut("small").xmlSha)(str(field(cutoffs(0), "xmlSha256")))
    assertResult(cut("large").membershipSha)(str(field(cutoffs(1), "membershipSha256")))
    assertResult(Vector(4L, 6L))(
      items(field(cutoffs(0), "frames")).map(f => long(field(f, "sourceOrdinal")))
    )
    assert(items(field(parsed, "checks")).nonEmpty)
  }

  // ---- negative controls: the comparator must fail --------------------------------------------

  private def good(name: String, index: Int): ObservedCut = observe(result.cutoffs(index))

  test("negative control: the comparator accepts the true cutoffs") {
    assertResult(Vector.empty[String])(mismatches("small", good("small", 0)))
    assertResult(Vector.empty[String])(mismatches("large", good("large", 1)))
  }

  test("negative control: wrong membership with an equal count fails") {
    val wrong = good("small", 0).copy(ids = Vector("dblp:p3-synth/w1", "dblp:p3-synth/w2"))
    assertResult(2)(wrong.ids.size)
    assert(mismatches("small", wrong).contains("ids"))
  }

  test("negative control: a later equivalent representative fails") {
    // Ordinal 7 repeats ordinal 4: a projection that took it differs in offset and bytes.
    val later = good("small", 0).copy(
      ordinals = Vector(6, 7),
      sourceOffsets = Vector(frame(6).offset, frame(7).offset)
    )
    val found = mismatches("small", later)
    assert(found.contains("ordinals"))
    assert(found.contains("source-offsets"))
  }

  test("negative control: an earlier rejected frame as the representative fails") {
    val earlier = good("large", 1).copy(
      ordinals = Vector(2, 4, 6, 8),
      sourceOffsets = Vector(2, 4, 6, 8).map(o => frame(o).offset)
    )
    val found = mismatches("large", earlier)
    assert(found.contains("ordinals"))
    assert(found.contains("source-offsets"))
  }

  test("negative control: padding with a zero-author or a conflicted key fails") {
    val base = good("large", 1)
    List("dblp:p3-synth/a-zero", "dblp:p3-synth/a-conflict").foreach { id =>
      val padded = base.copy(count = 5, ids = base.ids :+ id)
      val found = mismatches("large", padded)
      assert(found.contains("count"), id)
      assert(found.contains("ids"), id)
    }
    // Padding the small cutoff up to the large one keeps the ID set a subset but fails the count.
    assert(mismatches("small", good("small", 0).copy(count = 4, ids = LargeIds)).contains("count"))
  }

  test("negative control: character offsets in place of byte offsets fail") {
    val chars = new String(source, StandardCharsets.UTF_8)
    val lineStarts = chars.split("\n", -1).scanLeft(0)((at, line) => at + line.length + 1)
    val charOffsets = cut("large").ordinals.map(o => lineStarts(4 + o).toLong)
    val observed = good("large", 1).copy(sourceOffsets = charOffsets)
    assert(charOffsets != cut("large").ordinals.map(o => frame(o).offset))
    assert(mismatches("large", observed).contains("source-offsets"))
  }

  test("negative control: wrong ordering, a missing final LF and altered bytes fail") {
    val base = good("small", 0)
    assert(mismatches("small", base.copy(ids = base.ids.reverse)).contains("ids"))
    val noFinalLf = mismatches("small", base.copy(membership = base.membership.dropRight(1)))
    assert(noFinalLf.contains("membership-bytes"))
    assert(mismatches("small", base.copy(xml = base.xml.reverse)).contains("xml-bytes"))
    assert(mismatches("small", base.copy(xml = base.xml.dropRight(1))).contains("xml-bytes"))
  }
}
