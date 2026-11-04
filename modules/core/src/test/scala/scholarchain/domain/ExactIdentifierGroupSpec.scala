package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import Fixtures._
import ExactSamples._
import scholarchain.domain.WireValue._

/** exact-identifier-group-v1 (C5, J04 output): golden bytes, inline and oversize forms, the member
  * order, the digest, the stable ID and every validation rule. A group states identifier agreement
  * among two or more distinct subjects only: never one work, one person or a match. Every value is
  * synthetic. Shared test source for core and core212.
  */
class ExactIdentifierGroupSpec extends ExactGoldenSuite {

  private val codec = ExactIdentifierGroup

  private val fields = Vector(
    "schemaVersion",
    "groupId",
    "namespace",
    "normalizedValue",
    "subjectKind",
    "memberCount",
    "subjectCount",
    "memberLimit",
    "oversize",
    "memberDigest",
    "members",
    "provenance"
  )

  private val inlineFile = "exact-identifier-group"
  private val oversizeFile = "exact-identifier-group-oversize"

  goldenChecks(codec, inlineFile, doiGroup, fields)
  goldenChecks(codec, oversizeFile, doiGroupOversize, fields)

  private def errs(file: String)(change: WObject => WObject) = decodeErrors(codec, file)(change)

  private def members(o: WObject): Vector[WireValue] =
    field(o, "members").asInstanceOf[WArray].items

  // ---- the two forms -------------------------------------------------------------------------------

  test("an inline group lists every observation, ascending by observationId, with its path") {
    val g = doiGroup
    assertResult(3L)(g.memberCount)
    assertResult(2L)(g.subjectCount)
    assert(!g.oversize)
    assertResult(doiObservations.map(_.observationId.value).sorted)(
      g.members.map(_.observationId.value)
    )
    assertResult(Vector("sourceUrls[0]", "doi", "ids.doi"))(g.members.map(_.sourcePath))
    assertResult(Vector(srcA, oaSource))(g.provenance.sources)
    assertResult(None)(g.provenance.sourcesPointer)
    assertResult(Some(exactPolicy))(g.provenance.policyVersion)
    assertResult(SourceSubjectKind.Work)(g.subjectKind)
  }

  test("an oversize group lists no member, keeps its counts and points at the observations") {
    val g = doiGroupOversize
    assert(g.oversize)
    assertResult(Vector())(g.members)
    assertResult(3L)(g.memberCount)
    assertResult(2L)(g.subjectCount)
    assertResult(2)(g.memberLimit)
    assertResult(Vector())(g.provenance.sources)
    assertResult(Some("observations-by-group:" + g.groupId.value))(g.provenance.sourcesPointer)
  }

  test("the group ID is content-addressed: inline and oversize forms of one member set agree") {
    assertResult(doiGroup.groupId)(doiGroupOversize.groupId)
    assertResult(doiGroup.memberDigest)(doiGroupOversize.memberDigest)
    val fewer = ok(group(Vector(obsDblpADoi, obsOaDoi), 4))
    assert(fewer.groupId != doiGroup.groupId)
    assertResult(
      ok(
        StableIds.exactIdentifierGroupId(
          IdentifierNamespace.Doi,
          doi,
          3L,
          doiGroup.memberDigest
        )
      )
    )(doiGroup.groupId)
  }

  test(
    "the streamed digest equals the listed digest, and the oversize factory equals the derived one"
  ) {
    val b = ExactMemberDigest.groupBuilder()
    UnsignedUtf8
      .sorted(doiObservations.map(_.observationId.value))
      .foreach(v => ok(b.add(ok(ExactObservationId.parse(v)))))
    assertResult(doiGroup.memberDigest)(b.result)
    assertResult(Right(doiGroupOversize))(
      ExactIdentifierGroup.oversize(
        IdentifierNamespace.Doi,
        doi,
        3L,
        2L,
        b.result,
        2,
        producer,
        exactRun,
        exactPolicy
      )
    )
  }

  test("a key on one subject is not a group, however many observations it has") {
    val e = group(Vector(obsOaDoi, obsOaIdsDoi), 4).errs
    assert(hasError(e, "subjectCount"))
    assert(
      ExactIdentifierGroup
        .oversize(
          IdentifierNamespace.Doi,
          doi,
          9L,
          1L,
          doiGroup.memberDigest,
          2,
          producer,
          exactRun,
          exactPolicy
        )
        .errs
        .exists(_.path == "subjectCount")
    )
  }

  test("repeats collapse, a collision or a mixed key is refused, and the order of input is free") {
    assertResult(Right(doiGroup))(group(doiObservations.reverse ++ doiObservations, 4))
    assert(group(Vector(obsDblpADoi, obsDblpBDoi, obsAda), 4).isLeft)
    val collided = ok(
      ExactIdentifierObservation.fromWorkField(
        workA,
        IdentifierNamespace.Doi,
        "sourceUrls[0]",
        oaRun,
        exactProv(srcA)
      )
    )
    assertResult(obsDblpADoi.observationId)(collided.observationId)
    assert(group(doiObservations :+ collided, 4).errs.exists(_.message.contains("two different")))
    assert(group(Vector(), 4).isLeft)
    assert(group(null, 4).isLeft)
  }

  test("a member count beyond 32 bits is a valid oversize count") {
    val big = ok(
      ExactIdentifierGroup.oversize(
        IdentifierNamespace.OpenAlexAuthor,
        "A5000000001",
        3000000000L,
        2500000000L,
        doiGroup.memberDigest,
        1000,
        producer,
        exactRun,
        exactPolicy
      )
    )
    assertResult(Right(big))(codec.read(codec.write(big)))
    assert(codec.write(big).contains("\"memberCount\":3000000000"))
    assertResult(SourceSubjectKind.Mention)(big.subjectKind)
  }

  // ---- validation rules ----------------------------------------------------------------------------

  test("members must be strictly ascending by observationId, and distinct") {
    val reversed = errs(inlineFile)(o => replacing(o, "members", WArray(members(o).reverse)))
    assert(hasError(reversed, "members"))
    val duplicated = errs(inlineFile) { o =>
      val m = members(o)
      replacing(o, "members", WArray(Vector(m(0), m(0), m(1))))
    }
    assert(hasError(duplicated, "members"))
  }

  test("the counts must match an inline member list") {
    assert(hasError(errs(inlineFile)(replacing(_, "memberCount", WNumber("4"))), "members"))
    assert(hasError(errs(inlineFile)(replacing(_, "subjectCount", WNumber("3"))), "subjectCount"))
    assert(hasError(errs(inlineFile)(replacing(_, "subjectCount", WNumber("1"))), "subjectCount"))
    assert(hasError(errs(inlineFile)(replacing(_, "memberCount", WNumber("1"))), "memberCount"))
    assert(hasError(errs(oversizeFile)(replacing(_, "subjectCount", WNumber("4"))), "subjectCount"))
    assert(errs(inlineFile)(replacing(_, "memberCount", WNumber("-1"))).nonEmpty)
    assert(errs(inlineFile)(replacing(_, "memberCount", WNumber("1.0"))).nonEmpty)
  }

  test("oversize is exactly memberCount above memberLimit, and memberLimit is at least 2") {
    assert(hasError(errs(inlineFile)(replacing(_, "oversize", WBool(true))), "oversize"))
    assert(hasError(errs(inlineFile)(replacing(_, "memberLimit", WNumber("2"))), "oversize"))
    assert(hasError(errs(oversizeFile)(replacing(_, "memberLimit", WNumber("3"))), "oversize"))
    assert(hasError(errs(oversizeFile)(replacing(_, "memberLimit", WNumber("1"))), "memberLimit"))
  }

  test("an oversize group lists nothing and carries exactly its pointer") {
    val listed =
      errs(oversizeFile)(replacing(_, "members", field(goldenObject(inlineFile), "members")))
    assert(hasError(listed, "members"))
    val sourced = errs(oversizeFile)(
      withProvenance(_, "sources", WArray(Vector(SourceRef.toWire(srcA))))
    )
    assert(hasError(sourced, "provenance.sources"))
    assert(
      hasError(
        errs(oversizeFile)(withProvenance(_, "sourcesPointer", WString("observations-by-group:x"))),
        "provenance.sourcesPointer"
      )
    )
  }

  test("C1: an inline group carries no pointer, and its sources are the sorted member sources") {
    assert(
      hasError(
        errs(inlineFile)(
          withProvenance(
            _,
            "sourcesPointer",
            WString("observations-by-group:" + doiGroup.groupId.value)
          )
        ),
        "provenance.sourcesPointer"
      )
    )
    val reversed = WArray(Vector(SourceRef.toWire(oaSource), SourceRef.toWire(srcA)))
    assert(hasError(errs(inlineFile)(withProvenance(_, "sources", reversed)), "provenance.sources"))
    val missing = WArray(Vector(SourceRef.toWire(srcA)))
    assert(hasError(errs(inlineFile)(withProvenance(_, "sources", missing)), "provenance.sources"))
  }

  test("C2: provenance requires policyVersion, and no model or prompt version") {
    val e = errs(inlineFile) { o =>
      withProvenance(withProvenance(o, "policyVersion", WNull), "promptVersion", WString("p-v0"))
    }
    assert(hasError(e, "provenance.policyVersion"))
    assert(hasError(e, "provenance.promptVersion"))
    assert(
      hasError(
        errs(oversizeFile)(withProvenance(_, "modelVersion", WString("m-v0"))),
        "provenance.modelVersion"
      )
    )
  }

  test("the digest and the group ID are recomputed") {
    val e1 = errs(inlineFile)(replacing(_, "memberDigest", WString("sha256:" + "0" * 64)))
    assert(hasError(e1, "memberDigest"))
    val e2 = errs(inlineFile)(replacing(_, "groupId", WString("eig1:" + "0" * 32)))
    assertResult(Vector("groupId"))(e2.map(_.path))
    assert(e2.head.message.contains(doiGroup.groupId.value))
    assert(
      hasError(
        errs(oversizeFile)(replacing(_, "memberDigest", WString("sha256:x"))),
        "memberDigest"
      )
    )
    assert(
      hasError(errs(oversizeFile)(replacing(_, "normalizedValue", WString("10.1/x"))), "groupId")
    )
  }

  test("the namespace is indexed and fixes the subject kind") {
    assert(hasError(errs(inlineFile)(replacing(_, "namespace", WString("ror"))), "namespace"))
    assert(
      hasError(errs(inlineFile)(replacing(_, "subjectKind", WString("MENTION"))), "subjectKind")
    )
    assert(errs(inlineFile)(replacing(_, "subjectKind", WString("RESEARCHER"))).nonEmpty)
  }

  test("each member subject is checked against its own source, and belongs to one source") {
    val wrongWork = errs(inlineFile) { o =>
      val m = members(o)
      val first = m(0).asInstanceOf[WObject]
      replacing(
        o,
        "members",
        WArray(replacing(first, "subjectId", WString("dblp:" + keyB)) +: m.tail)
      )
    }
    assert(hasError(wrongWork, "members[0].subjectId"))
    val member = errs(inlineFile) { o =>
      val m = members(o)
      val first = m(0).asInstanceOf[WObject]
      replacing(o, "members", WArray(replacing(first, "sourcePath", WString("a..b")) +: m.tail))
    }
    assert(member.exists(_.path.startsWith("members[0]")))
    val user = errs(inlineFile) { o =>
      val m = members(o)
      val first = m(0).asInstanceOf[WObject]
      replacing(
        o,
        "members",
        WArray(
          replacing(
            first,
            "source",
            SourceRef.toWire(ok(SourceRef.create(SourceType.UserQuery, snapshot, keyA)))
          ) +: m.tail
        )
      )
    }
    assert(user.exists(_.path.startsWith("members[0].source")))
  }

  test("a subject listed under two sources is rejected") {
    val split = ok(
      ExactGroupMember.create(
        ok(ExactObservationId.parse("eio1:" + "f" * 32)),
        srcB,
        obsOaDoi.subjectId,
        "doi"
      )
    )
    val g = doiGroup
    val members = g.members :+ split
    val sources = ExactIdentifierRules.sortedSources(members.map(_.source))
    val digest = ok(ExactMemberDigest.group(members.map(_.observationId)))
    val id = ok(StableIds.exactIdentifierGroupId(g.namespace, g.normalizedValue, 4L, digest))
    val result = codec.create(
      id,
      g.namespace,
      g.normalizedValue,
      g.subjectKind,
      4L,
      2L,
      4,
      false,
      digest,
      members,
      ok(Provenance.create(producer, sources, None, exactRun, Some(exactPolicy), None, None, None))
    )
    assert(result.errs.exists(_.path.startsWith("members")))
  }

  test("ExactGroupMember is a nested value with no schema version, and strict") {
    val m = doiGroup.members.head
    assertResult(Right(m))(ExactGroupMember.read(ExactGroupMember.write(m)))
    assert(!ExactGroupMember.write(m).contains("schemaVersion"))
    assertResult(Vector("observationId", "source", "subjectId", "sourcePath"))(
      parse(ExactGroupMember.write(m)).asInstanceOf[WObject].fields.map(_._1)
    )
    assert(ExactGroupMember.read(ExactGroupMember.write(m).replace("}", ",\"x\":1}")).isLeft)
    assert(ExactGroupMember.create(null, null, null, null).isLeft)
    assert(ExactGroupMember.of(null).isLeft)
  }

  test("create never throws on null fields") {
    assert(codec.create(null, null, null, null, 0L, 0L, 0, false, null, null, null).isLeft)
  }
}
