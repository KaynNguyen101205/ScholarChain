package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import CandidateAdversarialFixtures._
import CandidateAdversarialSupport._

// D4 of next-slice-4e/19, verbatim meaning: Component.Hadoop interprets exactly application,
// storage.rawBucket, storage.curatedBucket and the three matching.blocking* fields
// (blockingMaxBlockSize Int 1..1,000,000; blockingMaxCandidatesPerMention Int 1..100,000;
// blockingMaxContextKeysPerMention Int 1..10,000). All three are required with no default in any
// layer. Only the J05/J06 driver loads configuration, once, with an injected environment. A load
// problem refuses the run BEFORE ANY WRITE. The values are recorded in the manifest and in the
// candidate run completion, together with maxKeysPerSubject and maxKeyBytes (which can reduce
// coverage), configVersion, the config file SHA-256 and the base commit (19 D4; 22).
//
// A refused run writes nothing: no run directory and no run root (JOBS.md candidate section). The
// report names configuration paths and variable names only, never a value. SYNTHETIC.
// Owner of any failure: hadoop-engineer (the loader's ranges are domain-engineer's core; a range
// failure is reported to both).
class CandidateConfigAdversarialSpec extends AnyFunSuite {

  private val fields = Vector(
    "blockingMaxBlockSize" -> 1000000,
    "blockingMaxCandidatesPerMention" -> 100000,
    "blockingMaxContextKeysPerMention" -> 10000
  )

  private def text(values: Map[String, Option[String]]): String = {
    val m = values.collect { case (k, Some(v)) => s"  $k = $v" }.mkString("\n")
    s"""configVersion = "scholarchain-config-v1"
       |application { environment = "adv-env", region = "zz-adv-1" }
       |storage {
       |  rawBucket = "adv-bucket-placeholder-raw"
       |  curatedBucket = "adv-bucket-placeholder-curated"
       |}
       |matching {
       |$m
       |}
       |""".stripMargin
  }

  private val valid: Map[String, Option[String]] =
    Map(
      "blockingMaxBlockSize" -> Some("1000"),
      "blockingMaxCandidatesPerMention" -> Some("1000"),
      "blockingMaxContextKeysPerMention" -> Some("100")
    )

  private def refusedBeforeAnyWrite(r: CRun, path: String): Unit = {
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some("CONFIG_REFUSED"), r.describe)(r.result.refusal)
    assert(r.result.detail.contains(path), r.result.detail)
    assert(!Files.exists(r.runDir), "a refused run creates no run directory")
    assert(!Files.exists(r.params.runRoot), "a refused run creates no run root")
    assert(r.result.jobs.isEmpty)
    assert(!r.result.candidatePublished)
  }

  fields.foreach { case (name, max) =>
    val path = "matching." + name

    test(s"D4: $path absent is REFUSED CONFIG_REFUSED before any write") {
      refusedBeforeAnyWrite(runWith("cand-cfg-absent-" + name, p2.runs, text(valid - name)), path)
    }

    test(s"D4: $path = 0 is REFUSED before any write") {
      refusedBeforeAnyWrite(
        runWith("cand-cfg-zero-" + name, p2.runs, text(valid + (name -> Some("0")))),
        path
      )
    }

    test(s"D4: $path one past its range (${max + 1}) is REFUSED, and the value is not echoed") {
      val r =
        runWith("cand-cfg-past-" + name, p2.runs, text(valid + (name -> Some((max + 1).toString))))
      refusedBeforeAnyWrite(r, path)
      assert(!r.result.detail.contains((max + 1).toString), r.result.detail)
    }

    test(s"D4: $path not an integer is REFUSED before any write") {
      refusedBeforeAnyWrite(
        runWith("cand-cfg-text-" + name, p2.runs, text(valid + (name -> Some("\"many\"")))),
        path
      )
    }
  }

  test("D4: a Hadoop file without storage.rawBucket is REFUSED before any write") {
    val t = text(valid).replace("  rawBucket = \"adv-bucket-placeholder-raw\"\n", "")
    refusedBeforeAnyWrite(runWith("cand-cfg-no-bucket", p2.runs, t), "storage.rawBucket")
  }

  test("D4: a missing configuration file is REFUSED before any write") {
    val root = freshWorkDir("cand-cfg-missing")
    val p = params(root, p2.runs, root.resolve("absent.conf"))
    val r = CRun(root, p, CandidatePipeline.run(p))
    assertResult(Some("CONFIG_REFUSED"), r.describe)(r.result.refusal)
    assert(!Files.exists(r.runDir) && !Files.exists(p.runRoot))
  }

  test("D4: every field at the end of its range loads, and the run succeeds") {
    val r = runWith(
      "cand-cfg-max",
      p2.runs,
      text(fields.map { case (n, m) => n -> Some(m.toString) }.toMap)
    )
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val rec = jsonFile(outcomePath(r))("recorded")
    fields.foreach { case (n, m) => assertResult(m.toLong, n)(rec(n).num.toLong) }
  }

  test("D4: the eight values are recorded in the manifest AND the completion, and agree") {
    val bounds = p2Bounds.copy(maxKeysPerSubject = 59, maxKeyBytes = 4091)
    val root = freshWorkDir("cand-cfg-recorded")
    val configText = text(
      Map(
        "blockingMaxBlockSize" -> Some("977"),
        "blockingMaxCandidatesPerMention" -> Some("971"),
        "blockingMaxContextKeysPerMention" -> Some("67")
      )
    )
    val config = writeConfig(root, configText)
    val commit = "2222222222222222222222222222222222222222"
    val p = params(root, p2.runs, config, bounds, baseCommit = commit)
    val r = CRun(root, p, CandidatePipeline.run(p))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val sha = CandidateAdversarialSupport.sha(configText.getBytes(StandardCharsets.UTF_8))
    val want = Map(
      "blockingMaxBlockSize" -> ujson.Num(977),
      "blockingMaxCandidatesPerMention" -> ujson.Num(971),
      "blockingMaxContextKeysPerMention" -> ujson.Num(67),
      "maxKeysPerSubject" -> ujson.Num(59),
      "maxKeyBytes" -> ujson.Num(4091),
      "configVersion" -> ujson.Str("scholarchain-config-v1"),
      "configSha256" -> ujson.Str(sha),
      "baseCommit" -> ujson.Str(commit)
    )
    val manifest = jsonFile(manifestPath(r))("recorded")
    val completion = jsonFile(committed(r))("recorded")
    val outcome = jsonFile(outcomePath(r))("recorded")
    want.foreach { case (k, v) =>
      assertResult(v, "manifest " + k)(manifest(k))
      assertResult(v, "completion " + k)(completion(k))
      assertResult(v, "outcome " + k)(outcome(k))
    }
    assertResult(manifest)(completion)
    // The JVM facts of the guard: specification 17 implies Unicode 13.0 (BK s2).
    assertResult(ujson.Str("17"))(completion("javaSpecificationVersion"))
    assertResult(ujson.Str("13.0"))(completion("unicodeVersion"))
  }
}
