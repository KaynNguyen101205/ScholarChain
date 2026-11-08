package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.apache.hadoop.io.{NullWritable, Text}
import org.apache.hadoop.mapreduce.Reducer
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{OrcidWorkClaim, RunIdAllocator, SourceType}

import OrcidTestSupport.*

// The J02 ORCID source run through the normal entry point, SourcePipeline.run, with the same
// publication, completion and gate protocol as OPENALEX and CROSSREF. EVERY INPUT HERE IS
// SYNTHETIC. Assertions are boolean with fixed messages, or on counts only.
class OrcidRunSpec extends AnyFunSuite {
  import SourceTestSupport.{counter, lines, outputDir, partFiles, rejects}

  private val O = OrcidCounters

  private def mixedLines: Vector[String] = Vector(
    // A: three summaries in two groups.
    line(
      body(
        Vector(
          group(Vector(summary(11, Vector(selfDoi("10.5555/a1"))), summary(12))),
          group(Vector(summary(13, Vector(selfDoi("10.5555/x"), selfDoi("10.5555/y")))))
        )
      )
    ),
    // B: an empty works list.
    line(body(Vector.empty, id = otherHolder), id = otherHolder),
    // C: an iD echo that is not the holder.
    line(body(Vector(group(Vector(summary(1)))), id = otherHolder)),
    // D: not JSON.
    "{not json"
  )

  private lazy val mixed: SourceRunResult = runLines("orcid-run-mixed", mixedLines)

  test("SYNTHETIC: an ORCID run SUCCEEDS through SourcePipeline and counts every record") {
    val r = mixed
    assert(r.outcome == RunOutcome.Succeeded, "the run must succeed")
    val counts = Vector(
      O.Input -> 4L,
      O.Accepted -> 2L,
      O.Rejected -> 2L,
      O.Claims -> 3L,
      O.EmptyWorksList -> 1L,
      O.DoiStatusOne -> 1L,
      O.DoiStatusNone -> 1L,
      O.DoiStatusConflict -> 1L,
      O.PublishedRecords -> 2L,
      O.PublishedClaims -> 3L,
      O.RefusedIdMismatch -> 1L,
      O.reject(SourceRejectReason.InvalidAnchor) -> 1L,
      O.reject(SourceRejectReason.MalformedJson) -> 1L
    )
    counts.foreach { case (name, expected) => assertResult(expected, name.name)(counter(r, name)) }
    val groups = SourceTestSupport.report(r).counters.keySet.filter(_.startsWith("ScholarChain"))
    assert(groups.subsetOf(Set(O.Group, "ScholarChainIngest")), "only the ORCID and ingest groups")
    val catalog = SourceTestSupport
      .report(r)
      .counters
      .get(O.Group)
      .forall(_.keySet.subsetOf(O.Catalog.map(_.name).toSet))
    assert(catalog, "every ORCID counter is in the catalog")
  }

  test("SYNTHETIC: the claims output holds one decodable orcid-work-claim-v1 line per claim") {
    val claimLines = OrcidTestSupport.claimLines(mixed)
    assertResult(3)(claimLines.size)
    val decoded = claimLines.map(OrcidWorkClaim.read)
    assert(decoded.forall(_.isRight), "every claim line decodes as orcid-work-claim-v1")
    val claims = decoded.flatMap(_.toOption)
    val ok = claims.forall(c => c.orcid == holder && c.provenance.runId == mixed.runId) &&
      claims.map(_.putCodeOrdinal).sorted == Vector(1, 2, 3) &&
      claimLines.forall(l => OrcidWorkClaim.read(l).map(OrcidWorkClaim.write).contains(l))
    assert(ok, "the claims are the holder's, of this run, canonical, with ordinals 1 to 3")
  }

  test("SYNTHETIC: refused records are counted rejects with no excerpt, and gate rule 7 holds") {
    val rs = rejects(mixed)
    assertResult(2)(rs.size)
    val ok = rs.forall(r => r.excerpt == "" && r.source == SourceType.Orcid) &&
      rs.map(_.reason).toSet ==
      Set(SourceRejectReason.InvalidAnchor, SourceRejectReason.MalformedJson)
    assert(ok, "the rejects are ORCID, without excerpt, with the two reasons")
    assert(openOrcid(mixed).isRight, "openSource accepts the ORCID run as ORCID")
    val asOpenAlex = openOrcid(mixed, SourceType.OpenAlex).left.toOption.map(_.reason)
    assert(asOpenAlex.contains(PublicationRefusal.WrongSource), "an ORCID run is not OPENALEX")
    val asCrossref = openOrcid(mixed, SourceType.Crossref).left.toOption.map(_.reason)
    assert(asCrossref.contains(PublicationRefusal.WrongSource), "an ORCID run is not CROSSREF")
  }

  test("SYNTHETIC: the run writes the ORCID outputs, manifest and completion, and no tallies") {
    val out = outputDir(mixed)
    val ok = Files.isDirectory(out.resolve("claims")) &&
      !Files.exists(out.resolve("works")) && !Files.exists(out.resolve("field-tallies")) &&
      !Files.exists(out.resolve("venues"))
    assert(ok, "claims exist; works, field-tallies and venues do not")
    val manifest = new String(
      Files.readAllBytes(mixed.runDir.resolve(SourcePipeline.RunManifestFile)),
      StandardCharsets.UTF_8
    )
    val m = manifest.contains("\"policyVersion\":\"orcid-works-slice-v1\"") &&
      manifest.contains("\"source\":\"ORCID\"") && manifest.contains("\"framedRecords\":4")
    assert(m, "the manifest names ORCID, its policy and 4 framed records")
    val completion = new String(
      Files.readAllBytes(mixed.runDir.resolve(SourcePublicationLayout.CompletionFile)),
      StandardCharsets.UTF_8
    )
    val parsed = SourceRunCompletionCodec.parse(completion)
    val c = parsed.exists(p =>
      p.source == "ORCID" && p.inputRecords == 4L && p.acceptedRecords == 2L &&
        p.rejectedRecords == 2L
    )
    assert(c, "the completion names ORCID and 4 = 2 + 2 records")
    val stats = lines(mixed, SourceOutputs.Stats.directory)
    assert(stats.size == 2 && stats.forall(_.contains("\"kind\":\"record\"")), "two record stats")
  }

  test(
    "SYNTHETIC: a repeated record is DUPLICATE, and differing records under one holder CONFLICT"
  ) {
    val a = line(oneGroup(summary(1, Vector(selfDoi("10.5555/d")))))
    val b = line(oneGroup(summary(1, Vector(selfDoi("10.5555/e")))))
    val dup = runLines("orcid-run-duplicate", Vector(a, a))
    val okDup = dup.outcome == RunOutcome.Succeeded && counter(dup, O.Duplicate) == 1L &&
      counter(dup, O.PublishedRecords) == 1L && claimLines(dup).size == 1 &&
      counter(dup, O.Claims) == 2L && counter(dup, O.PublishedClaims) == 1L
    assert(okDup, "a byte-equal repeat publishes once and counts DUPLICATE")
    val conflict = runLines("orcid-run-conflict", Vector(a, b))
    val okConflict = conflict.outcome == RunOutcome.Succeeded &&
      counter(conflict, O.Conflict) == 1L && counter(conflict, O.ConflictBundles) == 2L &&
      claimLines(conflict).isEmpty &&
      lines(conflict, SourceOutputs.Conflicts.directory).size == 2
    assert(okConflict, "differing bundles under one holder go to conflicts, and none is published")
  }

  test("SYNTHETIC: C1 to C3: same input and run ID give identical bytes, whatever the splits") {
    val run = new RunIdAllocator().allocate()
    val many = mixedLines ++ Vector(
      line(oneGroup(summary(3)), id = syntheticId(12)).replace(holder, syntheticId(12)),
      line(body(Vector.empty, id = syntheticId(13)), id = syntheticId(13))
    )
    val first = runLines("orcid-run-c1-a", many, run = run)
    val again = runLines("orcid-run-c1-b", many, run = run)
    assert(first.outcome == RunOutcome.Succeeded, "the first run succeeds")
    assert(partFiles(first) == partFiles(again), "C1: identical part files")
    val split = runLines("orcid-run-c2", many, run = run, splitBytes = 64L)
    assert(partFiles(first) == partFiles(split), "C2: any split size gives identical part files")
    val one = runLines("orcid-run-c3-1", many, run = run, reducers = 1)
    val three = runLines("orcid-run-c3-3", many, run = run, reducers = 3)
    def multiset(r: SourceRunResult) =
      SourceOutputs.OrcidAll.map(o => o.directory -> lines(r, o.directory).sorted).toMap
    assert(multiset(one) == multiset(first) && multiset(three) == multiset(first), "C3")
    assertResult(4L)(counter(first, O.PublishedRecords))
  }

  test("SYNTHETIC: F5: a reducer that drops a claim fails PUBLISHED_CLAIMS = CLAIMS; no publish") {
    val root = PipelineTestSupport.freshRoot("orcid-run-f5-drop")
    val input = PipelineTestSupport.writeInput(
      root,
      "orcid.jsonl",
      SourceTestSupport.jsonl(line(oneGroup(summary(1), summary(2))))
    )
    val seams = SourceSeams.production.copy(customize =
      (_, job) => job.setReducerClass(classOf[DroppingOrcidClaimReducer])
    )
    val r = SourcePipeline.run(params(root, input), seams)
    val failed = r.outcome == RunOutcome.Failed && r.detail.contains("PUBLISHED_CLAIMS 1") &&
      r.detail.contains("CLAIMS 2")
    assert(failed, "a dropped claim must fail the driver invariant")
    val counts = counter(r, O.Duplicate) == 0L && counter(r, O.Conflict) == 0L &&
      counter(r, O.Claims) == 2L && counter(r, O.PublishedClaims) == 1L
    assert(counts, "the seam dropped exactly one claim, with no duplicate or conflict")
    val unpublished = !r.sourcePublished && openOrcid(r).isLeft &&
      r.sourceRunCompletion == SourcePipeline.NotStagedState
    assert(unpublished, "nothing is published")
    val control = runLines("orcid-run-f5-control", Vector(line(oneGroup(summary(1), summary(2)))))
    val ok = control.outcome == RunOutcome.Succeeded && counter(control, O.PublishedClaims) == 2L
    assert(ok, "control: the real reducer publishes both claims")
  }
}

/** TEST ONLY (follow-up F5): a J02 reducer that removes the last claim of every ORCID bundle, then
  * hands the group to the real reducer. It stands for a reducer that loses a claim. Installed only
  * through the `customize` seam of `OrcidRunSpec`.
  */
class DroppingOrcidClaimReducer extends SourceNormalizeReducer {
  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit =
    if (!key.toString.startsWith("O|")) super.reduce(key, values, context)
    else {
      val dropped = new java.util.ArrayList[Text]()
      values.forEach { value =>
        val parsed = OrcidClaimBundle
          .read(value.toString)
          .fold(m => throw new IllegalStateException(m), identity)
        dropped.add(
          new Text(
            OrcidClaimBundle.render(parsed.orcid, parsed.claims.dropRight(1), Long.MaxValue).get
          )
        )
      }
      super.reduce(key, dropped, context)
    }
}
