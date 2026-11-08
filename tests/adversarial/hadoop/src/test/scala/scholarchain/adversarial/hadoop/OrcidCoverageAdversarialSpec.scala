package scholarchain.adversarial.hadoop

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import OrcidIdentifierAdversarialSupport._

// The 4K coverage table (test-engineer, work order 4K-J34-TE-2; policy 9.2, 9.3; record 21 R-6, R-9).
// hadoop-engineer's LocalOrcidCoverageReport writes coverage.json from the three real runs; the
// independent checker tests/adversarial/hadoop/tools/check_orcid_coverage.py (python3 -I -B, standard
// library, a second implementation from the policy text) recomputes every row from its evidence
// files and counters, reconciles 29 / 12 / 2 / 1 / 1 / 10, fails closed on any privacy hit, and
// compares the real rows with the frozen Layer A. Its --self-test runs the policy S-4 states and
// classes the real data cannot reach, on SYNTHETIC inputs. The checker's output holds counts,
// MATCH lines and rule names only. Owner of a producer failure: hadoop-engineer; of a checker
// defect: test-engineer.
class OrcidCoverageAdversarialSpec extends AnyFunSuite {

  private val CheckerRel = "tests/adversarial/hadoop/tools/check_orcid_coverage.py"
  private lazy val up = OrcidRealUpstreams

  private def ref(r: up.R) = LocalOrcidCoverageReport.RunRef(r._1, r._2, r._3)

  private lazy val produced: (Path, LocalOrcidCoverageReport.Result) = {
    val out = freshWorkDir("orcid-coverage")
    val request =
      LocalOrcidCoverageReport.Request(
        ref(up.irS1CrO),
        ref(up.irS2CrO),
        ref(up.irS2OaO),
        out,
        repositoryRoot
      )
    val result = LocalOrcidCoverageReport
      .write(DblpAdversarialSupport.localFs, request)
      .fold(m => fail("the coverage report was not written: " + m.take(80)), identity)
    (out.resolve(LocalOrcidCoverageReport.ReportFile), result)
  }

  /** Runs the checker; returns its exit code and stdout (counts and rule names only). */
  private def checker(args: String*): (Int, String) = {
    val cmd = Vector("python3", "-I", "-B", repositoryRoot.resolve(CheckerRel).toString) ++ args
    val p = new ProcessBuilder(cmd*)
      .directory(repositoryRoot.toFile)
      .redirectErrorStream(true)
      .start()
    p.getOutputStream.close()
    val bytes = new ByteArrayOutputStream
    p.getInputStream.transferTo(bytes)
    val code = p.waitFor()
    (code, new String(bytes.toByteArray, StandardCharsets.UTF_8))
  }

  private def runArgs: Vector[String] =
    Vector(
      "--run",
      "IR-S1-CR-O=" + up.irS1CrO._1,
      "--run",
      "IR-S2-CR-O=" + up.irS2CrO._1,
      "--run",
      "IR-S2-OA-O=" + up.irS2OaO._1
    )

  test("OBSERVED: the producer writes a MEASURED coverage.json from the three real runs") {
    val (file, result) = produced
    assertResult("MEASURED", result.refusals.mkString(","))(result.status)
    assert(Files.isRegularFile(file))
    measure("coverage producer status=" + result.status + " bytes=" + Files.size(file))
  }

  test(
    "OBSERVED: the checker recomputes every row from its evidence, reconciles, and matches Layer A"
  ) {
    val (file, _) = produced
    val (code, outText) = checker((Vector("--coverage", file.toString) ++ runArgs)*)
    outText.linesIterator.filter(_.startsWith("CHECK ")).foreach(l => measure("checker " + l))
    assertResult(0, outText.linesIterator.filter(_.startsWith("CHECK ")).mkString(" | "))(code)
    assert(outText.contains("CHECK RECONCILE 29/12/2/1/1/10 MATCH"))
    assert(outText.contains("CHECK LAYER-A MATCH"))
    assert(outText.contains("CHECK KEYS recomputed=1 MATCH"))
    assert(outText.contains("CHECK J5 keys=1 MATCH"))
    assert(outText.contains("CHECK C-J recomputed=0 MATCH"))
    assert(
      outText.linesIterator.exists(l =>
        l.startsWith("CHECK EVIDENCE ") && l.endsWith(" badKind=0 badHash=0 MATCH")
      )
    )
  }

  test(
    "SYNTHETIC: the checker's self-test covers the policy S-4 states and classes the real data cannot"
  ) {
    val (code, outText) = checker("--self-test")
    outText.linesIterator.filter(_.startsWith("SELFTEST ")).foreach(l => measure("checker " + l))
    assertResult(0, outText.linesIterator.filter(_.startsWith("SELFTEST ")).mkString(" | "))(code)
    val needed = Vector(
      "PAIR_RETRIEVED_NOT_TRACKED",
      "PAIR_OBSERVED_NOT_PUBLISHED",
      "PAIR_LISTING_UNDETERMINED",
      "PAIR_NOT_LISTED_AS_OWN",
      "DIFFERS",
      "ORCID_ONLY",
      "OTHER_ONLY",
      "BOTH_ABSENT",
      "NOT_JOINED",
      "AMBIGUOUS_KEY",
      "SOURCE_NOT_IN_RUN",
      "NEWLY_SUPPLIED",
      "ORCID_INTERNAL_DIFFERS"
    )
    val missing = needed.filterNot(n => outText.contains("SELFTEST CASE " + n + " OK"))
    assertResult(Vector.empty)(missing)
  }

  test(
    "the checker is not vacuous: a changed figure fails, and a planted iD-shaped string fails closed"
  ) {
    val (file, _) = produced
    val text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
    val dir = Files.createDirectories(freshWorkDir("orcid-coverage-mutants"))
    // One figure changed: F-5's numerator 2 becomes 3 (attempted requests).
    val doc = ujson.read(text)
    val f5 = doc("figures").arr.find(_("id").str == "F-5").get
    f5("numerator") = ujson.Num(f5("numerator").num + 1)
    val changed = dir.resolve("changed.json")
    Files.write(changed, ujson.write(doc).getBytes(StandardCharsets.UTF_8))
    val (c1, o1) = checker((Vector("--coverage", changed.toString) ++ runArgs)*)
    assertResult(1, o1.linesIterator.filter(_.startsWith("CHECK ")).mkString(" | "))(c1)
    // A SYNTHETIC iD (checksum-valid, built at run time) planted in a label.
    val planted = dir.resolve("planted.json")
    val doc2 = ujson.read(text)
    doc2("label") = ujson.Str(doc2("label").str + " " + synOrcid(99))
    Files.write(planted, ujson.write(doc2).getBytes(StandardCharsets.UTF_8))
    val (c2, o2) = checker((Vector("--coverage", planted.toString) ++ runArgs)*)
    assertResult(3, o2.linesIterator.filter(_.startsWith("CHECK ")).mkString(" | "))(c2)
    // 4K-J34-TE-4: each new rule is not vacuous either (J5, evidence kind, evidence hash, C-J).
    def mutant(name: String)(edit: ujson.Value => Unit): Int = {
      val d = ujson.read(text)
      edit(d)
      val f = dir.resolve(name + ".json")
      Files.write(f, ujson.write(d).getBytes(StandardCharsets.UTF_8))
      checker((Vector("--coverage", f.toString) ++ runArgs)*)._1
    }
    val j5 = mutant("j5")(d => d("keys")(0)("j5")("a") = ujson.Num(1))
    val kind = mutant("evidence-kind") { d =>
      d("figures").arr.find(_("id").str == "F-23").get("evidence") =
        ujson.Arr(ujson.Str("§8.3 over the counting runs"))
    }
    val hash = mutant("evidence-hash") { d =>
      val f1 = d("figures").arr.find(_("id").str == "F-1").get
      val e = f1("evidence")(0).str
      f1("evidence")(0) = ujson.Str(e.dropRight(1) + (if (e.last == '0') "1" else "0"))
    }
    val cj = mutant("c-j")(d => d("categories")("C-J") = ujson.Num(1))
    assertResult(Vector(1, 1, 1, 1))(Vector(j5, kind, hash, cj))
    measure(
      s"checker mutants changedFigure=exit$c1 plantedId=exit$c2 j5=exit$j5 evidenceKind=exit$kind " +
        s"evidenceHash=exit$hash cJ=exit$cj"
    )
  }
}
