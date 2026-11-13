package scholarchain.evaluation

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import TestSupport.*

/** Work order 5A-ER-EVAL-R8 (record 771): the issued-manifest digest members (A) and the tool
  * revision marker (C). Part B, the ablations, was BLOCKED-ON domain-engineer here; it is wired and
  * tested in `Order783Spec` (work order 783 item 3). SYN fixtures only; no label file and no real
  * run is read.
  */
class Order771Spec extends AnyFunSuite {

  // ---- A: the issued manifest's 17 top-level members ---------------------------------------------

  private lazy val issued: ujson.Obj = {
    val t = SyntheticTree
      .writeWith(
        freshDir("o771-"),
        EvidenceClasses.Synthetic,
        SyntheticTree.Options(issuedForm = true)
      )
      .fold(m => fail(m), identity)
      ._1
    ujson.read(Files.readAllBytes(t.packageEntries)).asInstanceOf[ujson.Obj]
  }

  private def parse(f: ujson.Obj => Unit): Either[Vector[String], PackageEntries] = {
    val v = ujson.read(ujson.write(issued)).asInstanceOf[ujson.Obj]
    f(v)
    PackageEntries.parse(utf8(ujson.write(v)), SyntheticFixtures.Set)
  }

  private def refused(f: ujson.Obj => Unit, text: String): Vector[String] = {
    val p = parse(f).left.toOption.getOrElse(fail("accepted, expected: " + text))
    assert(p.exists(_.contains(text)), p.mkString("; "))
    p
  }

  private val Us = "\u001f"

  test("A: the b2 builder's 17-member shape is accepted, and TopKeys names exactly 17 members") {
    assert(IssuedPackageManifest.TopKeys.size == 17)
    assert(IssuedPackageManifest.TopKeys.distinct.size == 17)
    assert(issued.value.keySet.toSet == IssuedPackageManifest.TopKeys.toSet)
    assert(
      IssuedPackageManifest.DigestKeys.toSet ==
        Set("toolSha256", "membershipSha256", "keyMembershipSha256")
    )
    val e = parse(_ => ()).fold(p => fail(p.mkString("; ")), identity)
    assert(e.form == IssuedPackageManifest.Form)
    assert(e.membershipSha256 == SyntheticFixtures.build().entries.membershipSha256)
  }

  test("A: each digest member may be sha256:-prefixed, and card order does not matter") {
    IssuedPackageManifest.DigestKeys.foreach { k =>
      assert(parse(v => v(k) = "sha256:" + v(k).str).isRight, k)
    }
    assert(parse(v => v("cards") = ujson.Arr.from(v("cards").arr.reverse)).isRight)
  }

  test("A: a K position written as a canonical decimal string gives the same key-line digest") {
    val stringified = parse { v =>
      v("cards").arr.foreach { c =>
        c("K") = ujson.Arr.from(c("K").arr.map {
          case ujson.Num(n) => ujson.Str(n.toLong.toString)
          case x            => x
        })
      }
    }
    assert(stringified.isRight, stringified)
    assert(issued("cards").arr.exists(_("K").arr.exists(_.isInstanceOf[ujson.Num])))
  }

  test("A: a wrong membershipSha256 or keyMembershipSha256 refuses without echoing a value") {
    val other = Digests.sha256Hex("SYN-other")
    val m = refused(
      _("membershipSha256") = other,
      "membershipSha256 differs from the membership digest recomputed from the cards"
    )
    val k = refused(
      _("keyMembershipSha256") = "sha256:" + other,
      "keyMembershipSha256 differs from the key-line digest recomputed from the cards"
    )
    assert(!(m ++ k).exists(_.contains(other)))
    // The two digests are not interchangeable.
    refused(v => v("membershipSha256") = v("keyMembershipSha256").str, "membershipSha256 differs")
    // A card's K changed consistently in K but not in the stated key-line digest.
    refused(
      v => {
        val c = v("cards").arr.find(_("kind").str == Kind.Work.token).get
        c("K") = ujson.Arr(Kind.Work.token, c("K").arr(1).str, c("K").arr(2).str + "x")
      },
      "keyMembershipSha256 differs"
    )
  }

  test("A: a malformed digest member refuses by form") {
    IssuedPackageManifest.DigestKeys.foreach { k =>
      refused(_(k) = "abc", "the issued manifest's " + k + " is not a SHA-256")
      refused(_(k) = "SHA256:" + "a" * 64, "the issued manifest's " + k + " is not a SHA-256")
      refused(_(k) = "A" * 64, "the issued manifest's " + k + " is not a SHA-256")
      refused(_(k) = 1, "the issued manifest's " + k + " is not a SHA-256")
      refused(_(k) = ujson.Null, "the issued manifest's " + k + " is not a SHA-256")
    }
    // toolSha256 is checked for form only: any well-formed digest passes.
    assert(parse(_("toolSha256") = Digests.sha256Hex("SYN-another-builder")).isRight)
  }

  test("A: an 18th unknown member refuses, and so does the earlier 14-member shape") {
    refused(_("surplus") = Digests.sha256Hex("x"), "has 1 unknown member(s)")
    refused(_("membershipDigest") = "x", "has 1 unknown member(s)")
    val p = refused(
      v => IssuedPackageManifest.DigestKeys.foreach(v.value.remove),
      "lacks the member(s) toolSha256, membershipSha256, keyMembershipSha256"
    )
    assert(p.size == 1)
    refused(_.value.remove("keyMembershipSha256"), "lacks the member(s) keyMembershipSha256")
  }

  test(
    "A: the membership and key-line texts follow the builder exactly (Python-computed digests)"
  ) {
    // Expected values from: "".join(sorted(x + "\n" for x in ids)) and
    // "".join(sorted(US.join(K) + "\n" for K in ks)), hashed with hashlib.sha256 (record 771).
    val ids = Vector("mc1:b", "mc1:a", "mc1:ab")
    assert(IssuedPackageManifest.membershipLines(ids) == "mc1:a\nmc1:ab\nmc1:b\n")
    assert(
      Digests.sha256Hex(IssuedPackageManifest.membershipLines(ids)) ==
        "d3e29d9444c68f1388ee6abcc43d2b38dee32036d0c26c928a5eaff0162dde26"
    )
    assert(
      IssuedPackageManifest.membershipLines(ids).getBytes("UTF-8").toVector ==
        PackageMembership.fileBytes(ids).toVector
    )
    val ks = Vector(
      Vector("WORK", "conf/b", "W2"),
      Vector("MENTION", "conf/a", "0", "W1", "1"),
      Vector("WORK", "conf/b", "W10")
    )
    assert(
      IssuedPackageManifest.keyLines(ks) ==
        "MENTION" + Us + "conf/a" + Us + "0" + Us + "W1" + Us + "1\n" +
        "WORK" + Us + "conf/b" + Us + "W10\nWORK" + Us + "conf/b" + Us + "W2\n"
    )
    assert(
      Digests.sha256Hex(IssuedPackageManifest.keyLines(ks)) ==
        "65d3f73d8c9afe75c7139e79d1c1d9372b697162583e9e22c012eaa5bdaf5334"
    )
  }

  test("A: the issued 17-member form still runs the whole synthetic sequence") {
    val (t, _) = SyntheticTree
      .writeWith(
        freshDir("o771-run-"),
        EvidenceClasses.Synthetic,
        SyntheticTree.Options(issuedForm = true)
      )
      .fold(m => fail(m), identity)
    val o = Runner.syntheticFromFiles(t.authorization, t.freeze, t.repoRoot, t.reportDir)
    assert(o.status == 0, o.details.mkString("; ") + " " + o.errorCode)
  }

  // ---- C: the tool revision marker ---------------------------------------------------------------

  test("C: help and both reports carry the successor tool revision marker") {
    assert(EvaluationCli.ToolRevision == "er-evaluation-tool-r8")
    assert(EvaluationCli.Help.startsWith(EvaluationCli.RevisionStatement))
    assert(EvaluationCli.RevisionStatement.contains(EvaluationCli.ToolRevision))
    val (status, out, err) = EvaluationCli.run(Vector("help"))
    assert(status == 0 && out.contains(EvaluationCli.ToolRevision) && err.isEmpty)
    val r = Runner.synthetic().fold(p => fail(p.mkString("; ")), identity)
    assert(Report.markdown(r).contains("- Tool revision: `" + EvaluationCli.ToolRevision + "`"))
    val js = ujson.read(Report.json(r))
    assert(js("toolRevision").str == EvaluationCli.ToolRevision)
    assert(js.obj.keys.toVector.take(3) == Vector("schemaVersion", "toolRevision", "mode"))
  }
}
