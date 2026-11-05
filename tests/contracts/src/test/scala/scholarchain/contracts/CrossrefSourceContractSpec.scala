package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Independent Crossref source contract vectors (Phase 4G-C, work order C1-T). Build variant:
// contractTests, Scala 3, against `core` only. core212 is not reachable from contractTests; the
// domain-engineer's shared-source CrossrefObservedSampleSpec covers it at property level only.
//
// Expected values come from contracts/crossref-source-vectors.independent.json, written by
// tests/contracts/tools/gen_crossref_source_vectors.py (python3 -I -B, standard library only) from
// the frozen design phase-4g/16 sections 1 and 7, as amended by 17 sections 1 and 6 and 18 section
// 1, and from the tracked sample part-01 (SHA-256 checked by the script). The script shares no code
// with modules/core and was written without reading it or the domain-engineer's vectors.
//
// OBSERVED vectors come from the 28 sample records. DEFENSIVE vectors are synthetic, spec-built
// inputs; they are never evidence about the acquired sample. Every test goes through the public
// core API. A failing test here marks a defect in core, owned by domain-engineer, and is left in
// place.
//
// Only the names fixed by the frozen text are bound statically: CrossrefDoi.recordId,
// StableIds.crossrefWorkId, CrossrefAuthorName.derive and CrossrefSnapshot.problem. The shape of
// derive's Right value (the frozen four components rawName, normalizedName, basis, nameIgnored)
// and the name of its version constant are read reflectively, so that a naming choice the frozen
// text leaves open cannot fail the build.
class CrossrefSourceContractSpec extends AnyFunSuite {

  private val resource = "contracts/crossref-source-vectors.independent.json"

  /** SHA-256 of the vector file, recorded before the vectors are compared with the C1 code. */
  private val PinnedSha256 = "f498b1ec0d1f021d2631c6a974ad706f746e6ca22a35486428634f75a8225426"

  private val SampleSha256 = "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea"

  private lazy val bytes: Array[Byte] = {
    val stream = getClass.getClassLoader.getResourceAsStream(resource)
    if (stream == null) throw new IllegalStateException(s"missing resource $resource")
    try stream.readAllBytes()
    finally stream.close()
  }
  private lazy val doc: ujson.Value = ujson.read(new String(bytes, StandardCharsets.UTF_8))
  private lazy val constants: ujson.Value = doc("constants")

  private def section(n: String): Vector[ujson.Value] = doc(n).arr.toVector
  private def name(v: ujson.Value): String = v("name").str
  private def observed(v: ujson.Value): Boolean = v("evidence").str == "OBSERVED"

  /** Space-separated UTF-16 code units in hex; a JSON null is a null string. */
  private def units(v: ujson.Value): String =
    if (v.isNull) null
    else if (v.str.isEmpty) ""
    else {
      val sb = new java.lang.StringBuilder
      v.str.split(" ").foreach(h => sb.append(Integer.parseInt(h, 16).toChar))
      sb.toString
    }

  private def optUnits(v: ujson.Value): Option[String] = if (v.isNull) None else Some(units(v))

  private def sha256Hex(data: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(data).map(b => f"${b & 0xff}%02x").mkString

  private def noFindings(findings: Iterable[String]): Unit =
    assert(
      findings.isEmpty,
      findings.take(40).mkString(s"${findings.size} findings:\n", "\n", "\n")
    )

  private lazy val crossref: SourceType = rightE(SourceType.parse(constants("sourceType").str))
  private lazy val snapshot: String = constants("snapshot").str
  private lazy val doiNs: IdentifierNamespace = rightE(IdentifierNamespace.parse("doi"))
  private def ns(wire: String): IdentifierNamespace = rightE(IdentifierNamespace.parse(wire))

  // ---- derive, read without binding names the frozen text leaves open ----------------------------

  private final case class Derived(
      rawName: String,
      normalizedName: String,
      basis: String,
      nameIgnored: Boolean,
      basisValue: Any
  )

  /** The basis compared by its name with underscores removed, so GIVEN_FAMILY and GivenFamily
    * match.
    */
  private def basisKey(s: String): String = s.replace("_", "").toUpperCase(Locale.ROOT)

  private def text(x: Any, what: String): String =
    x match {
      case s: String        => s
      case Some(s: String)  => s
      case Right(s: String) => s
      case other            => fail(s"$what is not text: $other")
    }

  private def components(x: Any): Derived =
    x match {
      case p: Product =>
        val labels = p.productElementNames.toVector
        val wanted = Vector("rawName", "normalizedName", "basis", "nameIgnored")
        val at: Vector[Int] =
          if (wanted.forall(labels.contains)) wanted.map(labels.indexOf(_))
          else if (p.productArity == 4) Vector(0, 1, 2, 3)
          else fail(s"derive returned $p, not the four frozen components")
        val ignored = p.productElement(at(3)) match {
          case b: Boolean => b
          case other      => fail(s"nameIgnored is not a Boolean: $other")
        }
        val basis = p.productElement(at(2))
        Derived(
          text(p.productElement(at(0)), "rawName"),
          text(p.productElement(at(1)), "normalizedName"),
          basisKey(String.valueOf(basis)),
          ignored,
          basis
        )
      case other => fail(s"derive returned $other, not a product of the four frozen components")
    }

  private def errorsOf(x: Any): Vector[ValidationError] =
    x match {
      case v: Vector[?] =>
        v.map {
          case e: ValidationError => e
          case other              => fail(s"a Left element is not a ValidationError: $other")
        }
      case e: ValidationError => Vector(e)
      case other              => fail(s"a Left is not a ValidationError vector: $other")
    }

  private def part(v: ujson.Value): Option[String] =
    if (v.isNull) None
    else if (v.objOpt.isDefined) {
      assert(v("someNull").bool)
      Some(null)
    } else Some(units(v))

  private def derive(v: ujson.Value): Either[Vector[ValidationError], Derived] =
    CrossrefAuthorName.derive(part(v("given")), part(v("family")), part(v("nameField"))) match {
      case Right(x)   => Right(components(x))
      case Left(errs) => Left(errorsOf(errs))
    }

  private def tryOrFinding[A](label: String)(f: => A): Either[String, A] =
    try Right(f)
    catch { case e: Throwable => Left(s"$label threw ${e.getClass.getName}: ${e.getMessage}") }

  // ---- the vector file ----------------------------------------------------------------------------

  test("the vector file is present once, pinned by SHA-256, and holds every group at its size") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assertResult(PinnedSha256)(sha256Hex(bytes))
    assertResult("4G-C C1-T")(doc("workOrder").str)
    assertResult(SampleSha256)(doc("sample")("sha256").str)
    assertResult(28)(doc("sample")("records").num.toInt)
    assertResult("CROSSREF")(constants("sourceType").str)
    assertResult("crossref-doi-cohort-2026-11-04")(snapshot)
    assertResult("crossref-doi-cohort-2026-11-04-b1")(constants("batchId").str)
    val sizes = Map(
      "recordId" -> (79, 28),
      "workId" -> (36, 28),
      "workIdCollisions" -> (4, 0),
      "authorName" -> (77, 47),
      "mentions" -> (47, 47),
      "assertions" -> (30, 30),
      "snapshot" -> (27, 0)
    )
    sizes.foreach { case (k, (all, obs)) =>
      assertResult(all, k)(section(k).size)
      assertResult(obs, k)(
        section(k).count(v => v.objOpt.exists(_.contains("evidence")) && observed(v))
      )
      assertResult(section(k).size, k + " names")(section(k).map(name).distinct.size)
    }
  }

  // ---- (a) CrossrefDoi.recordId ---------------------------------------------------------------------

  test("(a) OBSERVED: recordId returns each of the 28 sample DOIs unchanged") {
    val obs = section("recordId").filter(observed)
    assertResult((1 to 28).toVector)(obs.map(_("line").num.toInt))
    noFindings(obs.flatMap { v =>
      val raw = units(v("raw"))
      assertResult(raw, name(v))(units(v("expected")))
      tryOrFinding(name(v))(CrossrefDoi.recordId(raw)) match {
        case Left(thrown)                => Some(thrown)
        case Right(Right(r)) if r == raw => None
        case Right(other)                => Some(s"${name(v)} [$raw]: $other")
      }
    })
    assertResult(28)(obs.map(v => units(v("raw"))).distinct.size)
  }

  test("(a) recordId equals every vector; every Left is non-empty, at path $, and never throws") {
    noFindings(section("recordId").flatMap { v =>
      val raw = units(v("raw"))
      val want = optUnits(v("expected"))
      tryOrFinding(name(v))(CrossrefDoi.recordId(raw)) match {
        case Left(thrown)    => Some(thrown)
        case Right(Right(r)) =>
          if (want.contains(r)) None else Some(s"${name(v)}: Right(${hexOf(r)}), want $want")
        case Right(Left(errs)) =>
          if (want.isDefined) Some(s"${name(v)}: Left(${messages(errs)}), want $want")
          else if (errs.isEmpty) Some(s"${name(v)}: empty Left")
          else if (!errs.forall(_.path == "$")) Some(s"${name(v)}: paths ${errs.map(_.path)}")
          else None
      }
    })
  }

  test("(a) DEFENSIVE: no recordId Left echoes the input") {
    val marker = constants("echoProbe").str.toLowerCase(Locale.ROOT)
    val probes = section("recordId").filter(v => v.obj.get("echoProbe").exists(_.bool))
    assert(probes.size >= 8, probes.size)
    noFindings(probes.flatMap { v =>
      val errs = left(CrossrefDoi.recordId(units(v("raw"))), name(v))
      val rendered = errs.map(e => e.toString + " " + e.path).mkString(" ").toLowerCase(Locale.ROOT)
      Option.when(rendered.contains(marker))(s"${name(v)} echoes the input: $rendered")
    })
  }

  test("(a) binding invariant: normalize(doi, raw) == Some(recordId(raw)) whenever Right") {
    val rights = section("recordId").filterNot(v => v("expected").isNull)
    assert(rights.size > 28)
    noFindings(rights.flatMap { v =>
      val raw = units(v("raw"))
      val rid = right(CrossrefDoi.recordId(raw), name(v))
      val norm = SourceIdentifierNormalization.normalize(doiNs, raw)
      Option.when(norm != Some(rid))(s"${name(v)}: normalize gave $norm, recordId ${hexOf(rid)}")
    })
  }

  test("(a) recordId is deterministic") {
    section("recordId").foreach { v =>
      val raw = units(v("raw"))
      assertResult(CrossrefDoi.recordId(raw).isRight, name(v))(CrossrefDoi.recordId(raw).isRight)
      assertResult(CrossrefDoi.recordId(raw).toOption, name(v))(
        CrossrefDoi.recordId(raw).toOption
      )
    }
  }

  // ---- (b) StableIds.crossrefWorkId -----------------------------------------------------------------

  test("(b) crossrefWorkId equals every vector, and is workId(CROSSREF, recordId) with no hash") {
    noFindings(section("workId").flatMap { v =>
      val raw = units(v("raw"))
      val want = optUnits(v("expected"))
      tryOrFinding(name(v))(StableIds.crossrefWorkId(raw)) match {
        case Left(thrown)     => Some(thrown)
        case Right(Right(id)) =>
          val rid = right(CrossrefDoi.recordId(raw), name(v))
          val viaWorkId = right(StableIds.workId(crossref, rid), name(v)).value
          if (!want.contains(id.value)) Some(s"${name(v)}: ${id.value}, want $want")
          else if (id.value != "crossref:" + rid) Some(s"${name(v)}: not crossref:<recordId>")
          else if (viaWorkId != id.value) Some(s"${name(v)}: workId(CROSSREF) gave $viaWorkId")
          else None
        case Right(Left(errs)) =>
          if (want.isDefined) Some(s"${name(v)}: Left(${messages(errs)}), want $want")
          else if (errs.isEmpty) Some(s"${name(v)}: empty Left")
          else None
      }
    })
  }

  test("(b) DEFENSIVE: case-only and normalization-only DOI variants collide on one work ID") {
    val pairs = section("workIdCollisions")
    assertResult(4)(pairs.size)
    pairs.foreach { v =>
      val a = units(v("a"))
      val b = units(v("b"))
      assert(a != b, name(v))
      val wa = right(StableIds.crossrefWorkId(a), name(v)).value
      val wb = right(StableIds.crossrefWorkId(b), name(v)).value
      assertResult(units(v("workId")), name(v))(wa)
      assertResult(wa, name(v))(wb)
    }
  }

  test("(b) OBSERVED: the 28 work IDs are distinct crossref:<DOI> values") {
    val obs = section("workId").filter(observed)
    val ids = obs.map(v => right(StableIds.crossrefWorkId(units(v("raw"))), name(v)).value)
    assertResult(obs.map(v => "crossref:" + units(v("raw"))))(ids)
    assertResult(28)(ids.distinct.size)
  }

  // ---- (c) crossref-author-name-v1 -------------------------------------------------------------------

  test("(c) CrossrefAuthorName.derive equals every vector, OBSERVED and DEFENSIVE") {
    noFindings(section("authorName").flatMap { v =>
      val want = v("expected")
      tryOrFinding(name(v))(derive(v)) match {
        case Left(thrown)    => Some(thrown)
        case Right(Right(d)) =>
          if (want("left").bool) Some(s"${name(v)}: Right($d), want a Left")
          else {
            val diffs = Vector(
              Option.when(d.rawName != units(want("rawName")))(s"rawName [${hexOf(d.rawName)}]"),
              Option.when(d.normalizedName != units(want("normalizedName")))(
                s"normalizedName [${hexOf(d.normalizedName)}]"
              ),
              Option.when(d.basis != basisKey(want("basis").str))(s"basis ${d.basis}"),
              Option.when(d.nameIgnored != want("nameIgnored").bool)(
                s"nameIgnored ${d.nameIgnored}"
              )
            ).flatten
            Option.when(diffs.nonEmpty)(s"${name(v)}: ${diffs.mkString(", ")}")
          }
        case Right(Left(errs)) =>
          if (!want("left").bool) Some(s"${name(v)}: Left(${messages(errs)}), want a Right")
          else {
            val paths = want("paths").arr.map(_.str).toVector
            def matches(path: String, p: String): Boolean =
              if (p == "$") path == "$" else path == p || path.endsWith("." + p) || path.endsWith(p)
            if (errs.isEmpty) Some(s"${name(v)}: empty Left")
            else if (!errs.forall(e => paths.exists(p => matches(e.path, p))))
              Some(s"${name(v)}: paths ${errs.map(_.path)}, want $paths")
            else if (!paths.forall(p => errs.exists(e => matches(e.path, p))))
              Some(s"${name(v)}: paths ${errs.map(_.path)} miss one of $paths")
            else None
          }
      }
    })
  }

  test("(c) OBSERVED: 41 GIVEN_FAMILY and 6 FAMILY_ONLY (L22 positions 0-4, L26 position 0)") {
    val obs = section("authorName").filter(observed)
    assertResult(47)(obs.size)
    val results = obs.map(v => (v("line").num.toInt, v("position").num.toInt) -> right(derive(v)))
    val byBasis = results.groupBy(_._2.basis).map { case (k, xs) => k -> xs.map(_._1) }
    assertResult(Set(basisKey("GIVEN_FAMILY"), basisKey("FAMILY_ONLY")))(byBasis.keySet)
    assertResult(41)(byBasis(basisKey("GIVEN_FAMILY")).size)
    assertResult((0 to 4).map(22 -> _).toVector :+ (26 -> 0))(
      byBasis(basisKey("FAMILY_ONLY")).sorted
    )
    assert(results.forall(!_._2.nameIgnored))
    val l26 = results.find(_._1 == (26 -> 0)).get._2
    assertResult("Vougiouklis Pavlos")(l26.rawName)
  }

  test("(c) OBSERVED: the 4 non-ASCII names are NFC and kept byte-exact") {
    val obs = section("authorName").filter(observed)
    val nonAscii = obs.filter(v => units(v("expected")("rawName")).exists(_ > '\u007f'))
    assertResult(Vector(9 -> 0, 27 -> 1, 27 -> 3, 27 -> 21))(
      nonAscii.map(v => (v("line").num.toInt, v("position").num.toInt))
    )
    nonAscii.foreach { v =>
      val d = right(derive(v), name(v))
      val want = units(v("expected")("rawName"))
      assert(java.text.Normalizer.isNormalized(want, java.text.Normalizer.Form.NFC), name(v))
      assertResult(want.getBytes(StandardCharsets.UTF_8).toVector, name(v))(
        d.rawName.getBytes(StandardCharsets.UTF_8).toVector
      )
    }
  }

  test("(c) normalizedName is TextNormalization.folded(rawName) for every Right") {
    noFindings(section("authorName").filterNot(_("expected")("left").bool).flatMap { v =>
      val d = right(derive(v), name(v))
      val f = right(TextNormalization.folded(d.rawName), name(v))
      Option.when(f != d.normalizedName)(s"${name(v)}: folded differs")
    })
  }

  test("(c) the basis is a case object of a sealed class, not a Scala 3 enum") {
    val values = section("authorName")
      .filterNot(_("expected")("left").bool)
      .map(v => right(derive(v), name(v)).basisValue)
    val distinct = values.distinct
    assertResult(4)(distinct.map(v => basisKey(String.valueOf(v))).distinct.size)
    distinct.foreach { b =>
      assert(!b.isInstanceOf[scala.reflect.Enum], s"$b is a Scala 3 enum value")
      b match {
        case p: Product => assertResult(0, String.valueOf(b))(p.productArity)
        case other      => fail(s"$other is not a case object")
      }
    }
  }

  test("(c) CrossrefAuthorName exposes its version crossref-author-name-v1") {
    val version = constants("authorNameVersion").str
    assertResult("crossref-author-name-v1")(version)
    val module: AnyRef = CrossrefAuthorName
    val values = module.getClass.getMethods.toVector
      .filter(m => m.getParameterCount == 0 && m.getReturnType == classOf[String])
      .filterNot(_.getName == "toString")
      .flatMap(m => scala.util.Try(m.invoke(module)).toOption)
    assert(values.contains(version), values)
  }

  // ---- (d) mention IDs -------------------------------------------------------------------------------

  test("(d) OBSERVED: the 47 mention preimages and IDs follow the documented mnt1 framing") {
    val tag = constants("mentionTag").str
    assertResult("scholarchain.author-mention")(tag)
    section("mentions").foreach { v =>
      val fields = Vector(units(v("workId")), v("position").num.toInt.toString, units(v("rawName")))
      val pre = IdHash.preimage(tag, "v1", fields)
      assertResult(v("preimageHex").str, name(v))(IdHash.hex(pre))
      assertResult(v("id").str, name(v))("mnt1:" + IdHash.digest128(pre))
    }
  }

  test("(d) StableIds.mentionId over crossrefWorkId and derive gives every OBSERVED mention ID") {
    val names = section("authorName").filter(observed).map(v => name(v) -> v).toMap
    noFindings(section("mentions").flatMap { v =>
      val work = right(StableIds.crossrefWorkId(units(v("doi"))), name(v))
      val d = right(derive(names(name(v))), name(v))
      val position = v("position").num.toInt
      val id = right(StableIds.mentionId(work, position, d.rawName), name(v)).value
      Vector(
        Option.when(work.value != units(v("workId")))(s"${name(v)}: workId ${work.value}"),
        Option.when(d.rawName != units(v("rawName")))(s"${name(v)}: rawName differs"),
        Option.when(id != v("id").str)(s"${name(v)}: mention $id, want ${v("id").str}")
      ).flatten
    })
  }

  test("(d) position is the author[] index and sequence is no input (L26: additional at 0)") {
    val ms = section("mentions")
    ms.groupBy(_("line").num.toInt).foreach { case (line, xs) =>
      assertResult((0 until xs.size).toVector, s"L$line")(xs.map(_("position").num.toInt))
    }
    val l26 = ms.filter(_("line").num.toInt == 26)
    assertResult(1)(l26.size)
    assertResult(0)(l26.head("position").num.toInt)
    assertResult("additional")(l26.head("sequence").str)
    assertResult(15)(ms.count(_("sequence").str == "first"))
    assert(ms.filter(_("sequence").str == "first").forall(_("position").num.toInt == 0))
    assertResult(47)(ms.map(_("id").str).distinct.size)
  }

  // ---- (e) sia1 preimages ----------------------------------------------------------------------------

  private val runId: RunId = right(RunId.parse("run-" + "4c" * 16))

  private def provenance(recordId: String): Provenance = {
    val ref = right(SourceRef.create(crossref, snapshot, recordId))
    right(
      Provenance.create(
        "SourceNormalizeJob",
        Vector(ref),
        None,
        runId,
        Some("crossref-slice-v1"),
        None,
        None,
        None
      )
    )
  }

  test("(e) OBSERVED: the sia1 preimages and IDs of the 28 DOIs and 2 ORCIDs") {
    val tag = constants("assertionTag").str
    assertResult("scholarchain.source-identifier-assertion")(tag)
    val as = section("assertions")
    assertResult(28)(as.count(_("namespace").str == "doi"))
    assertResult(Vector("author[0].ORCID", "author[2].ORCID"))(
      as.filter(_("namespace").str == "orcid").map(_("sourcePath").str)
    )
    as.foreach { v =>
      val rid = units(v("recordId"))
      val path = v("sourcePath").str
      val nsWire = v("namespace").str
      val fields = Vector("CROSSREF", snapshot, rid, path, nsWire)
      val pre = IdHash.preimage(tag, "v1", fields)
      assertResult(v("preimageHex").str, name(v))(IdHash.hex(pre))
      assertResult(v("id").str, name(v))("sia1:" + IdHash.digest128(pre))
      val ref = right(SourceRef.create(crossref, snapshot, rid), name(v))
      val id = right(StableIds.sourceIdentifierAssertionId(ref, path, ns(nsWire)), name(v)).value
      assertResult(v("id").str, name(v))(id)
    }
    assertResult(30)(as.map(_("id").str).distinct.size)
  }

  test("(e) OBSERVED: normalizedValue per namespace; the DOI value is recordId of the raw DOI") {
    section("assertions").foreach { v =>
      val raw = units(v("rawValue"))
      val want = optUnits(v("normalizedValue"))
      assertResult(want, name(v))(
        SourceIdentifierNormalization.normalize(ns(v("namespace").str), raw)
      )
      if (v("namespace").str == "doi") {
        assertResult(Some(right(CrossrefDoi.recordId(raw), name(v))), name(v))(want)
        assertResult(units(v("recordId")), name(v))(raw)
      } else assertResult(Some(raw.stripPrefix("https://orcid.org/")), name(v))(want)
    }
  }

  test("(e) OBSERVED: SourceIdentifierAssertion.derive with source CROSSREF gives the same IDs") {
    val works = section("workId").filter(observed).map(v => units(v("raw"))).toSet
    val mentions = section("mentions").map(v => (units(v("doi")), v("position").num.toInt) -> v)
    val mentionOf = mentions.toMap
    noFindings(section("assertions").flatMap { v =>
      val rid = units(v("recordId"))
      assert(works.contains(rid), name(v))
      val subject = rightE(SourceSubjectKind.parse(v("subjectKind").str))
      val subjectId = v("namespace").str match {
        case "doi" => right(StableIds.crossrefWorkId(rid), name(v)).value
        case _     =>
          val position = v("sourcePath").str.stripPrefix("author[").takeWhile(_ != ']').toInt
          mentionOf((rid, position))("id").str
      }
      val raw = units(v("rawValue"))
      tryOrFinding(name(v))(
        SourceIdentifierAssertion.derive(
          subject,
          subjectId,
          ns(v("namespace").str),
          v("sourcePath").str,
          raw,
          provenance(rid)
        )
      ) match {
        case Left(thrown)      => Some(thrown)
        case Right(Left(errs)) => Some(s"${name(v)}: Left(${messages(errs)})")
        case Right(Right(rec)) =>
          Vector(
            Option.when(rec.assertionId.value != v("id").str)(s"${name(v)}: id differs"),
            Option.when(rec.rawValue != raw)(s"${name(v)}: rawValue differs"),
            Option.when(rec.normalizedValue != optUnits(v("normalizedValue")))(
              s"${name(v)}: normalizedValue ${rec.normalizedValue}"
            )
          ).flatten
      }
    })
  }

  test("(e) the snapshot is in the sia1 preimage: the batch ID in its place gives another ID") {
    val c = doc("snapshotContrast")
    val rid = units(c("recordId"))
    val batch = c("snapshot").str
    assertResult(constants("batchId").str)(batch)
    val pre = IdHash.preimage(
      constants("assertionTag").str,
      "v1",
      Vector("CROSSREF", batch, rid, c("sourcePath").str, c("namespace").str)
    )
    assertResult(c("preimageHex").str)(IdHash.hex(pre))
    val ref = right(SourceRef.create(crossref, batch, rid))
    val id = right(StableIds.sourceIdentifierAssertionId(ref, "DOI", doiNs)).value
    assertResult(c("id").str)(id)
    val other = section("assertions").find(name(_) == c("differsFrom").str).get
    assert(id != other("id").str)
    // The work ID takes no snapshot: it is the same whichever label the run carries.
    assertResult("crossref:" + rid)(right(StableIds.crossrefWorkId(rid)).value)
  }

  // ---- (f) CrossrefSnapshot.problem ------------------------------------------------------------------

  test("(f) CrossrefSnapshot.problem equals every vector; a -b<digits> batch ID is named as such") {
    val message = constants("batchMessage").str
    assertResult("is a batch ID, not a snapshot label")(message)
    val vs = section("snapshot")
    assertResult(3)(vs.count(_("batchMessage").bool))
    noFindings(vs.flatMap { v =>
      val label = units(v("label"))
      tryOrFinding(name(v))(CrossrefSnapshot.problem(label)) match {
        case Left(thrown)   => Some(thrown)
        case Right(problem) =>
          if (problem.isDefined != v("problem").bool)
            Some(s"${name(v)} [${hexOf(label)}]: $problem, want problem=${v("problem").bool}")
          else if (v("batchMessage").bool && !problem.exists(_.toString.contains(message)))
            Some(s"${name(v)}: $problem does not say '$message'")
          else None
      }
    })
  }

  test("(f) the observed snapshot label is accepted and the observed batch ID refused") {
    assert(CrossrefSnapshot.problem(snapshot).isEmpty)
    assert(CrossrefSnapshot.problem(constants("batchId").str).isDefined)
  }

  private def hexOf(s: String): String =
    if (s == null) "null" else s.map(c => f"${c.toInt}%04X").mkString(" ")
}
