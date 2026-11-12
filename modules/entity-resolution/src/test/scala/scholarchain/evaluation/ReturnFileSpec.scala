package scholarchain.evaluation

import org.scalatest.funsuite.AnyFunSuite

import TestSupport.*

class ReturnFileSpec extends AnyFunSuite {

  private val ids = Vector("SYN-RF-1", "SYN-RF-2", "SYN-RF-3")
  private val membership = PackageMembership(ids, PackageMembership.digestOf(ids))
  private val cards = Map("SYN-RF-1" -> 1, "SYN-RF-2" -> 2, "SYN-RF-3" -> 3)
  private val header = "candidate_id,label,id_conflict,evidence_note"

  private def file(rows: String*): Array[Byte] = utf8((header +: rows).mkString("", "\n", "\n"))

  private def ok(bytes: Array[Byte]): ValidatedReturn =
    ReturnFile
      .validate(bytes, membership, cards)
      .fold(p => fail(p.map(_.render).mkString("; ")), identity)

  private def rules(bytes: Array[Byte]): Vector[String] =
    ReturnFile.validate(bytes, membership, cards).fold(_.map(_.rule), _ => Vector.empty)

  private val good = Vector("SYN-RF-1,SAME,N,", "SYN-RF-2,DIFFERENT,Y,note", "SYN-RF-3,UNCERTAIN,,")

  test("a well-formed file validates, keeps no note, and records counts") {
    val v = ok(file(good*))
    assert(
      v.rows.map(r => (r.candidateId, r.label, r.idConflict)) == Vector(
        ("SYN-RF-1", Label.Same, IdConflict.No),
        ("SYN-RF-2", Label.Different, IdConflict.Yes),
        ("SYN-RF-3", Label.Uncertain, IdConflict.Unstated)
      )
    )
    assert(v.idConflictUnstated == 1 && v.nonBlankNotes == 1 && !v.bomRemoved)
    assert(v.sha256 == Digests.sha256Hex(file(good*)))
  }

  test("one BOM, CRLF, RFC 4180 quoting and a quoted line break are accepted") {
    val text = "﻿" + header + "\r\n" +
      "SYN-RF-1,SAME,N,\"a, \"\"quoted\"\"\r\nnote\"\r\n" +
      "SYN-RF-2,DIFFERENT,N,\r\n" +
      "\"SYN-RF-3\",UNCERTAIN,N,x"
    val v = ok(utf8(text))
    assert(v.bomRemoved && v.rows.size == 3 && v.nonBlankNotes == 2)
  }

  test("trimming is U+0020 and U+0009 only, and ASCII case folding is counted") {
    val v = ok(file("SYN-RF-1, same\t,n,", "SYN-RF-2,Different,  y ,", "SYN-RF-3,UNCERTAIN,N,"))
    assert(v.rows.map(_.label) == Vector(Label.Same, Label.Different, Label.Uncertain))
    assert(v.labelsTrimmed == 1 && v.labelsFolded == 2)
    assert(v.idConflictsTrimmed == 1 && v.idConflictsFolded == 2)
  }

  test("refusal: header not exact, or an extra column") {
    assert(rules(utf8("candidate_id,label,id_conflict\nSYN-RF-1,SAME,N\n")) == Vector("HEADER"))
    assert(rules(utf8("Candidate_id,label,id_conflict,evidence_note\n")) == Vector("HEADER"))
    assert(rules(utf8(header + ",extra\n")) == Vector("HEADER"))
  }

  test("refusal: bytes that are not UTF-8, and an empty file") {
    assert(rules(Array[Byte]('a'.toByte, 0xff.toByte, '\n'.toByte)) == Vector("BYTES_NOT_UTF8"))
    assert(rules(Array.emptyByteArray) == Vector("FILE_EMPTY"))
  }

  test("refusal: CSV structure (unterminated quote, stray quote, bare CR)") {
    assert(rules(file("SYN-RF-1,SAME,N,\"open")) == Vector("CSV_QUOTE"))
    assert(rules(file("SYN-RF-1,SA\"ME,N,")) == Vector("CSV_QUOTE"))
    assert(rules(file("SYN-RF-1,\"SAME\"x,N,")) == Vector("CSV_QUOTE"))
    assert(rules(utf8(header + "\rSYN-RF-1,SAME,N,\n")) == Vector("CSV_BARE_CR"))
  }

  test("refusal: a blank row, other than one trailing line ending") {
    assert(rules(utf8((header +: good).mkString("\n") + "\n\n")) == Vector("BLANK_ROW"))
    assert(
      rules(utf8((Vector(header, good(0), "") ++ good.tail).mkString("", "\n", "\n"))) == Vector(
        "BLANK_ROW"
      )
    )
    assert(rules(utf8((header +: good).mkString("\n"))).isEmpty)
  }

  test("refusal: a row with other than 4 fields") {
    assert(rules(file(good(0), good(1), "SYN-RF-3,UNCERTAIN,N")).contains("FIELD_COUNT"))
    assert(rules(file(good(0), good(1), "SYN-RF-3,UNCERTAIN,N,,")).contains("FIELD_COUNT"))
  }

  test("refusal: unknown, duplicate and missing IDs, reported by card number") {
    val unknown = ReturnFile
      .validate(file(good(0), good(1), "SYN-RF-9,SAME,N,"), membership, cards)
      .left
      .toOption
      .get
    assert(unknown.map(_.rule).toSet == Set("CANDIDATE_UNKNOWN", "CANDIDATE_MISSING"))
    assert(unknown.find(_.rule == "CANDIDATE_MISSING").get.card.contains(3))
    val dup =
      ReturnFile.validate(file(good(0), good(1), good(0)), membership, cards).left.toOption.get
    assert(dup.map(_.rule).toSet == Set("CANDIDATE_DUPLICATE", "CANDIDATE_MISSING"))
    assert(dup.find(_.rule == "CANDIDATE_DUPLICATE").get.card.contains(1))
    // An ID must be the exact bytes: case and surrounding spaces are not folded for IDs.
    assert(rules(file("syn-rf-1,SAME,N,", good(1), good(2))).contains("CANDIDATE_UNKNOWN"))
    assert(rules(file(" SYN-RF-1,SAME,N,", good(1), good(2))).contains("CANDIDATE_UNKNOWN"))
  }

  test("refusal: a membership whose IDs do not hash to its digest") {
    val bad = PackageMembership(ids, Digests.sha256Hex("SYN-other"))
    assert(
      ReturnFile.validate(file(good*), bad, cards).left.toOption.get.map(_.rule) == Vector(
        "MEMBERSHIP_INVALID"
      )
    )
  }

  test("refusal: blank and invalid labels; an incomplete review is never partial") {
    assert(rules(file(good(0), "SYN-RF-2,,N,", good(2))) == Vector("LABEL_BLANK"))
    assert(rules(file(good(0), "SYN-RF-2, \t ,N,", good(2))) == Vector("LABEL_BLANK"))
    assert(rules(file(good(0), "SYN-RF-2,MAYBE,N,", good(2))) == Vector("LABEL_INVALID"))
    assert(rules(file(good(0), "SYN-RF-2,SAMEX,N,", good(2))) == Vector("LABEL_INVALID"))
    // A vertical tab is not trimmed.
    assert(rules(file(good(0), "SYN-RF-2,\u000bSAME,N,", good(2))) == Vector("LABEL_INVALID"))
  }

  test("refusal: non-ASCII label values never match (U+017F, U+0131, U+00A0, full-width)") {
    // Java's equalsIgnoreCase would accept U+017F for 's'; ASCII-only folding must not.
    assert("ſame".equalsIgnoreCase("SAME"))
    Vector("ſAME", "UNCERTAıN", " SAME", "ＳAME", "SAMÉ").foreach { v =>
      assert(rules(file(good(0), "SYN-RF-2," + v + ",N,", good(2))) == Vector("LABEL_NON_ASCII"), v)
    }
  }

  test("refusal: id_conflict outside Y, N and blank") {
    assert(rules(file(good(0), "SYN-RF-2,SAME,YES,", good(2))) == Vector("ID_CONFLICT_INVALID"))
    assert(rules(file(good(0), "SYN-RF-2,SAME,Ÿ,", good(2))) == Vector("ID_CONFLICT_NON_ASCII"))
  }

  test("every problem is reported, by location, and never by value") {
    val bytes = file("SYN-RF-1,SſME,maybe,secret-note", "SYN-RF-2,WRONG,N,", "SYN-RF-3,,N,")
    val problems = ReturnFile.validate(bytes, membership, cards).left.toOption.get
    assert(
      problems.map(_.rule) == Vector(
        "LABEL_NON_ASCII",
        "ID_CONFLICT_INVALID",
        "LABEL_INVALID",
        "LABEL_BLANK"
      )
    )
    val text = problems.map(_.render).mkString("\n")
    Vector("SYN-RF", "maybe", "WRONG", "secret", "ſ").foreach(v => assert(!text.contains(v), v))
    assert(text.contains("card 001") && text.contains("card 003"))
  }

  test("evidence_note may hold any valid UTF-8, such as Vietnamese text (human order 609 §4)") {
    val v = ok(
      file(
        "SYN-RF-1,SAME,N,Tác giả Nguyễn Văn Ánh; đã đối chiếu DOI",
        "SYN-RF-2,DIFFERENT,Y,\"ghi chú, có dấu phẩy\"",
        "SYN-RF-3,UNCERTAIN,,ſ ı Ｓ"
      )
    )
    assert(v.nonBlankNotes == 3 && v.rows.size == 3)
    // The same characters in label or id_conflict refuse the file: the rule is field-scoped.
    assert(
      rules(file(good(0), "SYN-RF-2,DIFFERENT,Ý,", good(2))) == Vector("ID_CONFLICT_NON_ASCII")
    )
    assert(rules(file(good(0), "SYN-RF-2,KHÁC,N,", good(2))) == Vector("LABEL_NON_ASCII"))
  }

  test("membership file: sorted IDs, one per line, hashing to the digest") {
    val bytes = PackageMembership.fileBytes(Vector("SYN-b", "SYN-a"))
    assert(new String(bytes, "UTF-8") == "SYN-a\nSYN-b\n")
    assert(
      PackageMembership.parseFile(bytes, Digests.sha256Hex(bytes)).map(_.ids) == Right(
        Vector("SYN-a", "SYN-b")
      )
    )
    assert(PackageMembership.parseFile(bytes, Digests.sha256Hex("x")).isLeft)
  }
}
