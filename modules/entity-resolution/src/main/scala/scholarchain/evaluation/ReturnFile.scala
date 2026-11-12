package scholarchain.evaluation

import java.nio.charset.StandardCharsets

import scholarchain.domain.{StrictUtf8, UnsignedUtf8}

/** A package membership: the candidate IDs of one evaluation set and their digest (EV §1.1).
  *
  * The digest is the SHA-256 of the membership file bytes: the IDs sorted under unsigned UTF-8 byte
  * order, each followed by one LF (record 550: the membership file's SHA-256 is the membership
  * digest).
  */
final case class PackageMembership(ids: Vector[String], digest: String)

object PackageMembership {

  def fileBytes(ids: Vector[String]): Array[Byte] =
    UnsignedUtf8.sorted(ids).map(_ + "\n").mkString.getBytes(StandardCharsets.UTF_8)

  def digestOf(ids: Vector[String]): String = Digests.sha256Hex(fileBytes(ids))

  /** Problems with the membership itself; never names an ID. */
  def problems(m: PackageMembership): Vector[String] = {
    val out = Vector.newBuilder[String]
    if (!Digests.isHex64(m.digest)) out += "the membership digest is not 64 lowercase hex"
    if (m.ids.isEmpty) out += "the membership is empty"
    if (m.ids.exists(id => id == null || id.isEmpty)) out += "the membership holds an empty ID"
    else {
      if (m.ids.distinct.size != m.ids.size) out += "the membership lists an ID twice"
      if (Digests.isHex64(m.digest) && digestOf(m.ids) != m.digest)
        out += "the membership IDs do not hash to the stated digest"
    }
    out.result()
  }

  /** Reads a membership file (sorted IDs, one per line). Its SHA-256 must equal `digest`. */
  def parseFile(bytes: Array[Byte], digest: String): Either[Vector[String], PackageMembership] =
    if (Digests.sha256Hex(bytes) != digest)
      Left(Vector("the membership file does not hash to the stated digest"))
    else
      StrictUtf8.decode(bytes) match {
        case Left(_)     => Left(Vector("the membership file is not UTF-8"))
        case Right(text) =>
          if (!text.endsWith("\n")) Left(Vector("the membership file does not end with LF"))
          else {
            val ids = text.substring(0, text.length - 1).split("\n", -1).toVector
            val m = PackageMembership(ids, digest)
            val p = problems(m)
            if (p.nonEmpty) Left(p) else Right(m)
          }
      }
}

/** One validated return row. The note is never kept. */
final case class LabelRow(row: Int, candidateId: String, label: Label, idConflict: IdConflict)

/** One refusal reason. It names a rule and a location (physical line, data row and card number
  * where known) and never a field value, label or candidate ID (EV §1.2).
  */
final case class ReturnProblem(line: Int, row: Int, card: Option[Int], rule: String) {
  def render: String = {
    val where = card match {
      case Some(c) => f"card $c%03d"
      case None    => if (row > 0) "row " + row else if (line > 0) "line " + line else "file"
    }
    rule + " at " + where
  }
}

/** A return file that passed every rule of EV §1.2. */
final case class ValidatedReturn(
    sha256: String,
    byteLength: Long,
    bomRemoved: Boolean,
    rows: Vector[LabelRow],
    labelsTrimmed: Int,
    labelsFolded: Int,
    idConflictsTrimmed: Int,
    idConflictsFolded: Int,
    idConflictUnstated: Int,
    nonBlankNotes: Int
)

/** The return-file reader and validator of EV §1.2. */
object ReturnFile {

  val Header: Vector[String] = Vector("candidate_id", "label", "id_conflict", "evidence_note")

  object Rules {
    val MembershipInvalid = "MEMBERSHIP_INVALID"
    val NotUtf8 = "BYTES_NOT_UTF8"
    val Empty = "FILE_EMPTY"
    val HeaderMismatch = "HEADER"
    val Quote = "CSV_QUOTE"
    val BareCr = "CSV_BARE_CR"
    val BlankRow = "BLANK_ROW"
    val FieldCount = "FIELD_COUNT"
    val Unknown = "CANDIDATE_UNKNOWN"
    val Duplicate = "CANDIDATE_DUPLICATE"
    val Missing = "CANDIDATE_MISSING"
    val Digest = "MEMBERSHIP_DIGEST"
    val LabelBlank = "LABEL_BLANK"
    val LabelNonAscii = "LABEL_NON_ASCII"
    val LabelInvalid = "LABEL_INVALID"
    val IdConflictNonAscii = "ID_CONFLICT_NON_ASCII"
    val IdConflictInvalid = "ID_CONFLICT_INVALID"
  }

  private final case class Rec(line: Int, fields: Vector[String], blank: Boolean)

  private def problem(rule: String, line: Int): ReturnProblem = ReturnProblem(line, 0, None, rule)

  /** RFC 4180 records over LF or CRLF. A quoted field may hold a line break. */
  private def lex(text: String): Either[ReturnProblem, Vector[Rec]] = {
    val out = Vector.newBuilder[Rec]
    val n = text.length
    var i = 0
    var line = 1
    while (i < n) {
      val recLine = line
      val fields = Vector.newBuilder[String]
      var anyQuoted = false
      var endOfRecord = false
      while (!endOfRecord) {
        if (i < n && text.charAt(i) == '"') {
          anyQuoted = true
          i += 1
          val sb = new java.lang.StringBuilder
          var closed = false
          while (!closed) {
            if (i >= n) return Left(problem(Rules.Quote, recLine))
            val c = text.charAt(i)
            if (c == '"') {
              if (i + 1 < n && text.charAt(i + 1) == '"') {
                sb.append('"')
                i += 2
              } else {
                closed = true
                i += 1
              }
            } else {
              if (c == '\n') line += 1
              sb.append(c)
              i += 1
            }
          }
          fields += sb.toString
        } else {
          val start = i
          while (
            i < n && {
              val c = text.charAt(i)
              c != ',' && c != '\n' && c != '\r' && c != '"'
            }
          ) i += 1
          if (i < n && text.charAt(i) == '"') return Left(problem(Rules.Quote, line))
          fields += text.substring(start, i)
        }
        if (i >= n) endOfRecord = true
        else
          text.charAt(i) match {
            case ',' =>
              i += 1
            case '\n' =>
              i += 1
              line += 1
              endOfRecord = true
            case '\r' =>
              if (i + 1 < n && text.charAt(i + 1) == '\n') {
                i += 2
                line += 1
                endOfRecord = true
              } else return Left(problem(Rules.BareCr, line))
            case _ =>
              return Left(problem(Rules.Quote, line))
          }
      }
      val fs = fields.result()
      out += Rec(recLine, fs, fs == Vector("") && !anyQuoted)
    }
    Right(out.result())
  }

  private def isAscii(s: String): Boolean = s.forall(_ < 0x80)

  /** Trims U+0020 and U+0009 only, at both ends. */
  def trimSpaceTab(s: String): String = {
    var a = 0
    var b = s.length
    while (a < b && (s.charAt(a) == ' ' || s.charAt(a) == '\t')) a += 1
    while (b > a && (s.charAt(b - 1) == ' ' || s.charAt(b - 1) == '\t')) b -= 1
    s.substring(a, b)
  }

  /** ASCII-only case folding: only A to Z map to a to z. No Unicode mapping. */
  def foldAscii(s: String): String =
    s.map(c => if (c >= 'A' && c <= 'Z') (c + ('a' - 'A')).toChar else c)

  private final case class Token[A](value: A, trimmed: Boolean, folded: Boolean)

  /** Matches one token field. Left is a rule code. A blank value is Right(None). */
  private def matchToken[A](
      raw: String,
      choices: Vector[(String, A)],
      nonAscii: String,
      invalid: String
  ): Either[String, Option[Token[A]]] =
    if (!isAscii(raw)) Left(nonAscii)
    else {
      val t = trimSpaceTab(raw)
      if (t.isEmpty) Right(None)
      else
        choices.find { case (tok, _) => foldAscii(tok) == foldAscii(t) } match {
          case None             => Left(invalid)
          case Some((tok, out)) => Right(Some(Token(out, t != raw, t != tok)))
        }
    }

  /** Validates the bytes of one return file against one package membership. Every problem found is
    * reported. `cards` maps candidate IDs to card numbers, for locating problems only.
    *
    * With `idsFirst` (synthetic-label test mode, review 629 N12), every data row's `candidate_id`
    * is checked against the membership first, and any non-member refuses the file with
    * `CANDIDATE_UNKNOWN` before any `label`, `id_conflict` or `evidence_note` field is examined.
    */
  def validate(
      bytes: Array[Byte],
      membership: PackageMembership,
      cards: Map[String, Int],
      idsFirst: Boolean = false
  ): Either[Vector[ReturnProblem], ValidatedReturn] = {
    val sha = Digests.sha256Hex(bytes)
    val memberProblems = PackageMembership.problems(membership)
    if (memberProblems.nonEmpty) Left(Vector(problem(Rules.MembershipInvalid, 0)))
    else
      StrictUtf8.decode(bytes) match {
        case Left(_)        => Left(Vector(problem(Rules.NotUtf8, 0)))
        case Right(decoded) =>
          val bom = decoded.startsWith("﻿")
          val text = if (bom) decoded.substring(1) else decoded
          lex(text) match {
            case Left(p)     => Left(Vector(p))
            case Right(recs) =>
              val foreign =
                if (!idsFirst || recs.isEmpty || recs.head.fields != Header) Vector.empty
                else {
                  val ids = membership.ids.toSet
                  recs.tail.zipWithIndex.collect {
                    case (rec, i) if !rec.blank && !ids.contains(rec.fields.head) =>
                      ReturnProblem(rec.line, i + 1, None, Rules.Unknown)
                  }
                }
              if (foreign.nonEmpty) Left(foreign)
              else validateRecords(sha, bytes.length.toLong, bom, recs, membership, cards)
          }
      }
  }

  private def validateRecords(
      sha: String,
      length: Long,
      bom: Boolean,
      recs: Vector[Rec],
      membership: PackageMembership,
      cards: Map[String, Int]
  ): Either[Vector[ReturnProblem], ValidatedReturn] =
    if (recs.isEmpty) Left(Vector(problem(Rules.Empty, 0)))
    else if (recs.head.fields != Header) Left(Vector(problem(Rules.HeaderMismatch, 1)))
    else {
      val idSet = membership.ids.toSet
      val problems = Vector.newBuilder[ReturnProblem]
      val rows = Vector.newBuilder[LabelRow]
      val seen = scala.collection.mutable.LinkedHashSet.empty[String]
      var labelsTrimmed = 0
      var labelsFolded = 0
      var conflictsTrimmed = 0
      var conflictsFolded = 0
      var unstated = 0
      var notes = 0
      val labelChoices = Label.ordered.map(l => l.token -> l)
      val conflictChoices = Vector("Y" -> IdConflict.Yes, "N" -> IdConflict.No)
      recs.tail.zipWithIndex.foreach { case (rec, i) =>
        val row = i + 1
        def at(rule: String, card: Option[Int]) = ReturnProblem(rec.line, row, card, rule)
        if (rec.blank) problems += at(Rules.BlankRow, None)
        else if (rec.fields.size != Header.size) problems += at(Rules.FieldCount, None)
        else {
          val id = rec.fields(0)
          val card = cards.get(id)
          var ok = true
          if (!idSet.contains(id)) {
            problems += at(Rules.Unknown, None)
            ok = false
          } else if (seen.contains(id)) {
            problems += at(Rules.Duplicate, card)
            ok = false
          } else seen += id
          val label =
            matchToken(rec.fields(1), labelChoices, Rules.LabelNonAscii, Rules.LabelInvalid) match {
              case Left(rule) =>
                problems += at(rule, card)
                None
              case Right(None) =>
                problems += at(Rules.LabelBlank, card)
                None
              case Right(Some(t)) =>
                if (t.trimmed) labelsTrimmed += 1
                if (t.folded) labelsFolded += 1
                Some(t.value)
            }
          val conflict = matchToken(
            rec.fields(2),
            conflictChoices,
            Rules.IdConflictNonAscii,
            Rules.IdConflictInvalid
          ) match {
            case Left(rule) =>
              problems += at(rule, card)
              None
            case Right(None) =>
              unstated += 1
              Some(IdConflict.Unstated)
            case Right(Some(t)) =>
              if (t.trimmed) conflictsTrimmed += 1
              if (t.folded) conflictsFolded += 1
              Some(t.value)
          }
          if (trimSpaceTab(rec.fields(3)).nonEmpty) notes += 1
          (label, conflict) match {
            case (Some(l), Some(c)) if ok => rows += LabelRow(row, id, l, c)
            case _                        => ()
          }
        }
      }
      val missing = membership.ids.filterNot(seen.contains)
      missing.map(cards.get).sortBy(_.getOrElse(Int.MaxValue)).foreach { card =>
        problems += ReturnProblem(0, 0, card, Rules.Missing)
      }
      if (missing.isEmpty && PackageMembership.digestOf(seen.toVector) != membership.digest)
        problems += problem(Rules.Digest, 0)
      val all = problems.result()
      if (all.nonEmpty) Left(all)
      else
        Right(
          ValidatedReturn(
            sha,
            length,
            bom,
            rows.result(),
            labelsTrimmed,
            labelsFolded,
            conflictsTrimmed,
            conflictsFolded,
            unstated,
            notes
          )
        )
    }

  // Review 605 finding 5: there is no public path reader here. Return files are read from a path
  // only by the runner at EV §11 E4, after the path checks and the reservation, and their bytes
  // reach this validator only through `EvaluationSession.parseLabels`, behind the hash check.
}
