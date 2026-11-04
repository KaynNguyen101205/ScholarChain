package scholarchain.adversarial.hadoop

import java.nio.file.Files

import scala.concurrent.duration._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// Every J02 bound of 08 §2 and 11 H1, at its limit and one past it, with small explicit run
// parameters. Pre-count precedence (08 §3 group 2 before the field visit). Synthetic lines only.
// Owner of any failure: hadoop-engineer.
class SourceBoundsAdversarialSpec extends AnyFunSuite {

  /** Runs `lines` with `bounds` and returns, per line, the reject reason or None. */
  private def outcomes(
      label: String,
      lines: Seq[String],
      bounds: SourceBounds
  ): Vector[Option[String]] = {
    val bytes = lines.map(utf8)
    val r = runBytes(label, joinBytes(bytes), bounds = bounds)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val byOffset = rejectsByOffset(published(r, SourceOutputs.Rejects))
    offsets(bytes).map(at => byOffset.get(at).map(_._1))
  }

  private def authorships(n: Int): String =
    arr((0 until n).map(i => authorship(name = "Adv Author " + i))*)

  test(
    "maxJsonDepth: depth at the limit is accepted, one past is JSON_TOO_DEEP; strings do not count"
  ) {
    // The work object is depth 1; each nested array adds one.
    def nested(arrays: Int) =
      work(7300000001L + arrays, fields = Seq("x" -> ("[" * arrays + "]" * arrays)))
    val got = outcomes(
      "j02-depth",
      Seq(nested(5), nested(6), work(7300000100L, fields = Seq("title" -> s("[" * 40)))),
      withRecords(_.copy(maxJsonDepth = 6))
    )
    assertResult(Vector(None, Some("JSON_TOO_DEEP"), None))(got)
  }

  test("maxAuthorsPerWork: at the limit accepted, one past TOO_MANY_AUTHORS") {
    val got = outcomes(
      "j02-authors",
      Seq(
        work(7300000201L, fields = Seq("authorships" -> authorships(3))),
        work(7300000202L, fields = Seq("authorships" -> authorships(4)))
      ),
      withRecords(_.copy(maxAuthorsPerWork = 3))
    )
    assertResult(Vector(None, Some("TOO_MANY_AUTHORS")))(got)
  }

  test("maxArrayMembers: each counted array at the limit is accepted, one past is rejected") {
    val orcids2 = arr(s("0000-0002-1825-0097"), s("0000-0002-1694-233X"))
    val orcids3 = arr(s("0000-0002-1825-0097"), s("0000-0002-1694-233X"), s("x"))
    def withAuthor(extraAuthor: Seq[(String, String)], extraAuthorship: Seq[(String, String)]) =
      arr(authorship(author = author(extra = extraAuthor), extra = extraAuthorship))
    val inst = institution("https://openalex.org/I7300000001", "Adv Inst")
    val top = topic("https://openalex.org/T7300000001", "Adv Topic")
    val lines = Seq(
      work(
        7300000301L,
        fields = Seq("authorships" -> withAuthor(Seq("observed_orcids" -> orcids2), Nil))
      ),
      work(
        7300000302L,
        fields = Seq("authorships" -> withAuthor(Seq("observed_orcids" -> orcids3), Nil))
      ),
      work(
        7300000303L,
        fields = Seq(
          "authorships" -> withAuthor(Nil, Seq("raw_affiliation_strings" -> arr(s("a"), s("b"))))
        )
      ),
      work(
        7300000304L,
        fields = Seq(
          "authorships" -> withAuthor(
            Nil,
            Seq("raw_affiliation_strings" -> arr(s("a"), s("b"), s("c")))
          )
        )
      ),
      work(
        7300000305L,
        fields = Seq("authorships" -> withAuthor(Nil, Seq("institutions" -> arr(inst, inst))))
      ),
      work(
        7300000306L,
        fields = Seq("authorships" -> withAuthor(Nil, Seq("institutions" -> arr(inst, inst, inst))))
      ),
      work(7300000307L, fields = Seq("topics" -> arr(top, top))),
      work(7300000308L, fields = Seq("topics" -> arr(top, top, top))),
      work(
        7300000309L,
        fields = Seq("ids" -> obj("openalex" -> s(workUrl(7300000309L)), "mag" -> s("1")))
      ),
      work(
        7300000310L,
        fields = Seq(
          "ids" -> obj("openalex" -> s(workUrl(7300000310L)), "mag" -> s("1"), "pmid" -> s("2"))
        )
      )
    )
    val got = outcomes(
      "j02-array-members",
      lines,
      withRecords(
        _.copy(maxArrayMembers = 2, maxAssociationsPerWork = 100, maxAssertionsPerWork = 100)
      )
    )
    assertResult(
      Vector.tabulate(10)(i => if (i % 2 == 0) None else Some("TOO_MANY_ARRAY_MEMBERS"))
    )(got)
  }

  test("maxAssertionsPerWork counts string values at ID paths before any derive") {
    // The default work holds two ID strings: id and authorships[0].author.id.
    val got = outcomes(
      "j02-assertions",
      Seq(
        work(7300000401L),
        work(7300000402L, fields = Seq("doi" -> s("10.5555/adv"))),
        // A null ID is not a string value and is not counted.
        work(7300000403L, fields = Seq("doi" -> "null"))
      ),
      withRecords(_.copy(maxAssertionsPerWork = 2))
    )
    assertResult(Vector(None, Some("TOO_MANY_ASSERTIONS"), None))(got)
  }

  test("maxAssociationsPerWork counts institution members, topic members and primary_topic") {
    val top = topic("https://openalex.org/T7300000501", "Adv Topic")
    val got = outcomes(
      "j02-associations",
      Seq(
        work(7300000501L, fields = Seq("topics" -> arr(top, top))),
        work(7300000502L, fields = Seq("topics" -> arr(top, top), "primary_topic" -> top)),
        // An institution member without an ID still counts in the pre-count.
        work(
          7300000503L,
          fields = Seq(
            "topics" -> arr(top),
            "authorships" -> arr(
              authorship(extra = Seq("institutions" -> arr(obj("display_name" -> s("No ID")))))
            )
          )
        ),
        work(
          7300000504L,
          fields = Seq(
            "topics" -> arr(top, top),
            "authorships" -> arr(
              authorship(extra = Seq("institutions" -> arr(obj("display_name" -> s("No ID")))))
            )
          )
        )
      ),
      withRecords(_.copy(maxAssociationsPerWork = 2))
    )
    assertResult(Vector(None, Some("TOO_MANY_ASSOCIATIONS"), None, Some("TOO_MANY_ASSOCIATIONS")))(
      got
    )
  }

  test("pre-count bounds come before the field visit, in their listed order") {
    val got = outcomes(
      "j02-precount-order",
      Seq(
        // Too many authors and no id: TOO_MANY_AUTHORS, not MISSING_ID.
        work(7300000601L, fields = Seq("authorships" -> authorships(3)), drop = Set("id")),
        // Too many authors and too many topic members: TOO_MANY_AUTHORS first.
        work(
          7300000602L,
          fields = Seq("authorships" -> authorships(3), "topics" -> arr("{}", "{}", "{}"))
        ),
        // Too many array members and a malformed title: TOO_MANY_ARRAY_MEMBERS first.
        work(7300000603L, fields = Seq("topics" -> arr("{}", "{}", "{}"), "title" -> "1")),
        // A wrong-type container counts as zero members, then the visit rejects it.
        work(7300000604L, fields = Seq("topics" -> s("not an array")))
      ),
      withRecords(_.copy(maxAuthorsPerWork = 2, maxArrayMembers = 2))
    )
    assertResult(
      Vector(
        Some("TOO_MANY_AUTHORS"),
        Some("TOO_MANY_AUTHORS"),
        Some("TOO_MANY_ARRAY_MEMBERS"),
        Some("MALFORMED_FIELD")
      )
    )(got)
  }

  test(
    "maxBundleBytes: a bundle of exactly the limit is accepted, one byte less is BUNDLE_TOO_LARGE"
  ) {
    val line = utf8(work(7300000701L) + "\n")
    val runId = freshRunId()
    def runWith(bounds: SourceBounds, label: String) = {
      val (root, input) = stage(label, line)
      runParams(root, paramsFor(root, input, bounds = bounds, runId = runId))
    }
    val first = runWith(SourceBounds.design, "j02-bundle-measure")
    assertResult(RunOutcome.Succeeded, first.describe)(first.outcome)
    val w = WorkRecord.read(published(first, SourceOutputs.Works).head).toOption.get
    val as = published(first, SourceOutputs.Assertions).map(l =>
      SourceIdentifierAssertion.read(l).toOption.get
    )
    val ss =
      published(first, SourceOutputs.Associations).map(l => SourceAssociation.read(l).toOption.get)
    val size = SourceBundle.render(w, as, ss, Long.MaxValue).get.getBytes("UTF-8").length
    measure(s"j02 bundle bytes $size")
    val at = runWith(withRecords(_.copy(maxBundleBytes = size)), "j02-bundle-at")
    assertResult(1L, at.describe)(at.counter(SourceCounters.Accepted))
    val past = runWith(withRecords(_.copy(maxBundleBytes = size - 1)), "j02-bundle-past")
    assertResult(1L, past.describe)(
      past.counter(SourceCounters.reject(SourceRejectReason.BundleTooLarge))
    )
    assertResult(Vector.empty)(published(past, SourceOutputs.Works))
    assertResult(Vector.empty)(published(past, SourceOutputs.Institutions))
  }

  test("maxGroupValues: a W group at the limit publishes a conflict; one past is BOUND_EXCEEDED") {
    val lines = (1 to 3).map(i => work(7300000801L, fields = Seq("title" -> s("Variant " + i))))
    val at = runLines("j02-group-at", lines, SourceBounds.design.copy(maxGroupValues = 3))
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    assertResult(1L)(at.counter(SourceCounters.Conflict))
    assertResult(3L)(at.counter(SourceCounters.ConflictBundles))
    val past = runLines("j02-group-past", lines, SourceBounds.design.copy(maxGroupValues = 2))
    assertResult(RunOutcome.BoundExceeded, past.describe)(past.outcome)
    assert(past.result.detail.contains("MAX_GROUP_VALUES"), past.describe)
    assertResult(false)(past.result.sourcePublished)
    assert(openSource(past).isLeft)
  }

  test("maxGroupValues also bounds an institution group with variants") {
    val lines = (1 to 3).map { i =>
      work(
        7300000810L + i,
        fields = Seq(
          "authorships" -> arr(
            authorship(extra =
              Seq(
                "institutions" -> arr(institution("https://openalex.org/I7300000810", "Name " + i))
              )
            )
          )
        )
      )
    }
    val past = runLines("j02-group-inst", lines, SourceBounds.design.copy(maxGroupValues = 2))
    assertResult(RunOutcome.BoundExceeded, past.describe)(past.outcome)
  }

  test(
    "maxGroupBytes: distinct bytes at the limit pass; one byte less is BOUND_EXCEEDED MAX_GROUP_BYTES"
  ) {
    val lines = (1 to 2).map(i => utf8(work(7300000901L, fields = Seq("title" -> s("Bytes " + i)))))
    val runId = freshRunId()
    def runWith(bounds: SourceBounds, label: String) = {
      val (root, input) = stage(label, joinBytes(lines))
      runParams(root, paramsFor(root, input, bounds = bounds, runId = runId))
    }
    val first = runWith(SourceBounds.design, "j02-gbytes-measure")
    assertResult(RunOutcome.Succeeded, first.describe)(first.outcome)
    val total = published(first, SourceOutputs.Conflicts).map(_.getBytes("UTF-8").length.toLong).sum
    measure(s"j02 conflict group bytes $total")
    val at = runWith(SourceBounds.design.copy(maxGroupBytes = total), "j02-gbytes-at")
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val past = runWith(SourceBounds.design.copy(maxGroupBytes = total - 1), "j02-gbytes-past")
    assertResult(RunOutcome.BoundExceeded, past.describe)(past.outcome)
    assert(past.result.detail.contains("MAX_GROUP_BYTES"), past.describe)
  }

  test("maxRecords: at the limit runs; one past is REFUSED RECORD_LIMIT_EXCEEDED before any job") {
    val lines = (1 to 3).map(i => work(7300001000L + i))
    val at = runLines("j02-records-at", lines, withLines(_.copy(maxRecords = 3)))
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val past = runLines("j02-records-past", lines, withLines(_.copy(maxRecords = 2)))
    assertResult(RunOutcome.Refused, past.describe)(past.outcome)
    assertResult(Some("RECORD_LIMIT_EXCEEDED"))(past.result.refusal.map(_.code))
    assertResult(Vector.empty)(past.result.jobs)
    assert(!Files.exists(past.runDir.resolve("_source-run-completion.json.tmp")))
  }

  test("maxSplits: at the limit runs; one past is REFUSED SPLIT_LIMIT_EXCEEDED") {
    val bytes = joinBytes((1 to 3).map(i => utf8(work(7300001100L + i))))
    val at =
      runBytes("j02-splits-at", bytes, bounds = withLines(_.copy(maxSplits = 3)), splitBytes = 1L)
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val past =
      runBytes("j02-splits-past", bytes, bounds = withLines(_.copy(maxSplits = 2)), splitBytes = 1L)
    assertResult(RunOutcome.Refused, past.describe)(past.outcome)
    assertResult(Some("SPLIT_LIMIT_EXCEEDED"))(past.result.refusal.map(_.code))
  }

  test("maxInputBytes: an input of exactly the limit runs; one byte more is REFUSED") {
    val bytes = utf8(work(7300001201L) + "\n")
    val at = runBytes(
      "j02-input-at",
      bytes,
      bounds = SourceBounds.design.copy(maxInputBytes = bytes.length.toLong)
    )
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val past =
      runBytes(
        "j02-input-past",
        bytes,
        bounds = SourceBounds.design.copy(maxInputBytes = bytes.length - 1L)
      )
    assertResult(RunOutcome.Refused, past.describe)(past.outcome)
    assertResult(Vector.empty)(past.result.jobs)
  }

  test("maxDecompressedBytes: a .gz stream of exactly the limit runs; one byte more is REFUSED") {
    val plain = utf8(work(7300001301L) + "\n")
    val gz = DblpAdversarialSupport.gzip(plain)
    val at = runBytes(
      "j02-gz-at",
      gz,
      bounds = withLines(_.copy(maxDecompressedBytes = plain.length.toLong)),
      fileName = "input.jsonl.gz"
    )
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val past = runBytes(
      "j02-gz-past",
      gz,
      bounds = withLines(_.copy(maxDecompressedBytes = plain.length - 1L)),
      fileName = "input.jsonl.gz"
    )
    assertResult(RunOutcome.Refused, past.describe)(past.outcome)
    assertResult(Vector.empty)(past.result.jobs)
  }

  test("deadline: a run past its deadline times out and commits nothing") {
    val r = runLines(
      "j02-deadline",
      Seq(work(7300001401L)),
      SourceBounds.design.copy(deadline = 1.millisecond)
    )
    assert(Set(RunOutcome.TimedOut, RunOutcome.TimedOutKillUnconfirmed)(r.outcome), r.describe)
    assertResult(false)(r.result.sourcePublished)
    assert(!Files.exists(r.runDir.resolve("source-run-completion.json")))
    assert(openSource(r).isLeft)
  }

  test(
    "maxWorkDirBytes: a run whose directory cannot hold its output is BOUND_EXCEEDED, not committed"
  ) {
    val r = runLines(
      "j02-workdir",
      Seq(work(7300001501L)),
      SourceBounds.design.copy(maxWorkDirBytes = 1024L)
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assert(Set("NOT_STAGED", "STAGED_NOT_COMMITTED")(r.result.sourceRunCompletion), r.describe)
    assertResult(false)(r.result.sourcePublished)
    assert(openSource(r).isLeft)
  }
}
