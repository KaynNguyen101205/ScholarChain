package scholarchain.evaluation

import java.nio.charset.StandardCharsets

import scholarchain.domain.{SourceRef, SourceType, StrictUtf8, UnsignedUtf8}

/** One package-manifest entry as the join reads it (record 535 §2; EV §2).
  *
  * Two input forms give entries (`PackageEntries.parse`): this tool's own
  * `er-evaluation-package-entries-v1`, and the issued blind-package `manifest.json`
  * (`IssuedPackageManifest`). The tool never guesses a column or member mapping (EV §1.1, A-2).
  * `ids` is the card's (leftId, rightId), present in the issued form only.
  */
final case class PackageEntry(
    candidateId: String,
    card: Int,
    kind: Kind,
    left: SourceRef,
    right: SourceRef,
    leftPosition: Option[Long],
    rightPosition: Option[Long],
    k: Vector[String],
    p: Vector[String],
    ids: Option[(String, String)] = None
)

/** The entries of one set. `baseRunId` and `baseCompletionSha256` are present in the own form; the
  * issued form's `baseRun` member is not interpreted (its inner members are not specified to this
  * lane), so for it the base run is bound by the Dc `candidate` check against the freeze manifest
  * alone. `membershipSha256` is stated by the own form and recomputed from the cards for the issued
  * form.
  */
final case class PackageEntries(
    set: String,
    baseRunId: Option[String],
    baseCompletionSha256: Option[String],
    membershipSha256: String,
    entries: Vector[PackageEntry],
    form: String = PackageEntries.SchemaVersion
) {
  def membership: PackageMembership =
    PackageMembership(entries.map(_.candidateId), membershipSha256)
  def cards: Map[String, Int] = entries.map(e => e.candidateId -> e.card).toMap
}

object PackageEntries {

  val SchemaVersion = "er-evaluation-package-entries-v1"

  /** Record 535 §2: K oriented by source, free of snapshots and names, and the parent pair P. */
  def keys(
      kind: Kind,
      left: SourceRef,
      right: SourceRef,
      leftPosition: Option[Long],
      rightPosition: Option[Long]
  ): Either[String, (Vector[String], Vector[String])] = {
    val oriented =
      if (left.sourceType == SourceType.Dblp && right.sourceType == SourceType.OpenAlex)
        Some((left, leftPosition, right, rightPosition))
      else if (left.sourceType == SourceType.OpenAlex && right.sourceType == SourceType.Dblp)
        Some((right, rightPosition, left, leftPosition))
      else None
    oriented match {
      case None                             => Left("not a DBLP x OpenAlex pair")
      case Some((dblp, dblpPos, oa, oaPos)) =>
        val p = Vector(dblp.recordId, oa.recordId)
        kind match {
          case Kind.Work =>
            if (dblpPos.isDefined || oaPos.isDefined) Left("a WORK entry carries no position")
            else Right((Vector("WORK", dblp.recordId, oa.recordId), p))
          case Kind.Mention =>
            (dblpPos, oaPos) match {
              case (Some(dp), Some(op)) if dp >= 0 && op >= 0 =>
                Right(
                  (Vector("MENTION", dblp.recordId, dp.toString, oa.recordId, op.toString), p)
                )
              case _ => Left("a MENTION entry needs both slot positions")
            }
        }
    }
  }

  private def sourceJson(s: SourceRef): ujson.Value = ujson.read(SourceRef.write(s))

  /** The own form. Only own-form entries (with a stated base run) can be written. */
  def write(pe: PackageEntries): String = {
    val entries = pe.entries.map { e =>
      ujson.Obj(
        "candidateId" -> e.candidateId,
        "card" -> e.card,
        "kind" -> e.kind.token,
        "left" -> sourceJson(e.left),
        "right" -> sourceJson(e.right),
        "leftPosition" -> e.leftPosition.fold[ujson.Value](ujson.Null)(x => ujson.Num(x.toDouble)),
        "rightPosition" -> e.rightPosition.fold[ujson.Value](ujson.Null)(x =>
          ujson.Num(x.toDouble)
        ),
        "K" -> ujson.Arr.from(e.k.map(ujson.Str(_))),
        "P" -> ujson.Arr.from(e.p.map(ujson.Str(_)))
      )
    }
    ujson.write(
      ujson.Obj(
        "schemaVersion" -> SchemaVersion,
        "set" -> pe.set,
        "baseRunId" -> pe.baseRunId.getOrElse(""),
        "baseCompletionSha256" -> pe.baseCompletionSha256.getOrElse(""),
        "membershipSha256" -> pe.membershipSha256,
        "entries" -> ujson.Arr.from(entries)
      )
    )
  }

  /** Reads either form. A JSON object with a `schemaVersion` member is read as the own form; any
    * other object is read as the issued manifest, which refuses unknown or missing members. `set`
    * is the authorized set name: the own form must name it, and the issued form takes it.
    */
  def parse(bytes: Array[Byte], set: String): Either[Vector[String], PackageEntries] =
    StrictUtf8.decode(bytes) match {
      case Left(_)     => Left(Vector("package entries are not UTF-8"))
      case Right(text) =>
        scala.util.Try(ujson.read(text)).toOption match {
          case None => Left(Vector("package entries are not JSON"))
          case Some(v: ujson.Obj) if v.value.contains("schemaVersion") => fromJson(v)
          case Some(v: ujson.Obj) => IssuedPackageManifest.fromJson(v, set)
          case Some(_)            => Left(Vector("package entries are not a JSON object"))
        }
    }

  val TopKeys: Set[String] =
    Set("schemaVersion", "set", "baseRunId", "baseCompletionSha256", "membershipSha256", "entries")
  val EntryKeys: Set[String] =
    Set("candidateId", "card", "kind", "left", "right", "leftPosition", "rightPosition", "K", "P")

  /** A JSON integer (no fraction, no string form) within `lo` to `hi`, else a throw. */
  private[evaluation] def strictInt(v: ujson.Value, lo: Long, hi: Long): Long = v match {
    case ujson.Num(n) if n == math.rint(n) && n >= lo.toDouble && n <= hi.toDouble => n.toLong
    case _ => throw new IllegalArgumentException("not an integer in range")
  }

  private def position(v: ujson.Value): Option[Long] =
    if (v.isNull) None else Some(strictInt(v, 0L, 1000000000000000L))

  /** Review 629 N13: card numbers exactly 1 to N, and no two entries share a K. */
  private[evaluation] def numberingProblems(es: Vector[PackageEntry]): Vector[String] =
    (if (es.map(_.card).sorted != (1 to es.size).toVector)
       Vector("the card numbers are not exactly 1 to " + es.size)
     else Vector()) ++
      (if (es.map(_.k).distinct.size != es.size) Vector("a K is listed on two cards")
       else Vector())

  private def fromJson(v: ujson.Value): Either[Vector[String], PackageEntries] =
    scala.util
      .Try {
        require(v.obj.keySet.toSet == TopKeys)
        require(v("schemaVersion").str == SchemaVersion)
        val entries = v("entries").arr.toVector.map { e =>
          require(e.obj.keySet.toSet == EntryKeys)
          val left = SourceRef.read(ujson.write(e("left"))).toOption.get
          val right = SourceRef.read(ujson.write(e("right"))).toOption.get
          PackageEntry(
            e("candidateId").str,
            strictInt(e("card"), 1L, 999999L).toInt,
            Kind.ofToken(e("kind").str).get,
            left,
            right,
            position(e("leftPosition")),
            position(e("rightPosition")),
            e("K").arr.toVector.map(_.str),
            e("P").arr.toVector.map(_.str)
          )
        }
        PackageEntries(
          v("set").str,
          Some(v("baseRunId").str),
          Some(v("baseCompletionSha256").str),
          v("membershipSha256").str,
          entries
        )
      }
      .toEither
      .left
      .map(_ => Vector("package entries do not follow " + SchemaVersion))
      .flatMap { pe =>
        val problems =
          PackageMembership.problems(pe.membership) ++ numberingProblems(pe.entries)
        if (problems.nonEmpty) Left(problems) else Right(pe)
      }

  def bytes(pe: PackageEntries): Array[Byte] = write(pe).getBytes(StandardCharsets.UTF_8)
}

/** The issued blind-package `manifest.json` (record 535 §6 c; record 550; order 606 item 5).
  *
  * Its member names are those the orchestrator transcribed from the builder (record 601 item 2).
  * Every member is required and no other member is accepted, at the top level and in each card.
  * Values are read only from the file given at evaluation time; this lane has never opened an
  * issued manifest. Only the card members are interpreted:
  *   - `schema`: exactly `phase5a-blind-package-manifest-v1` (review 629 N13);
  *   - `cardNo`: a JSON integer from 1, never a string (review 629 N13); the numbers must be
  *     exactly 1 to N;
  *   - `candidateId`, `leftId`, `rightId`: non-empty strings; (leftId, rightId) must equal the
  *     decision's, in order;
  *   - `kind`: `WORK` or `MENTION` (record 535 §2), one vocabulary; it must agree with `K`'s first
  *     field and with the decision;
  *   - `K`: the record-535 §2 fields as a JSON array, `WORK, dblpKey, openalexW` or `MENTION,
  *     dblpKey, dblpPosition, openalexW, openalexPosition`, a position being a non-negative integer
  *     or its canonical decimal string; no two cards may share a K;
  *   - `left`, `right`: `SourceRef`s, read through the core codec;
  *   - `cardSha256`: 64 lowercase hex, optionally prefixed `sha256:`; it is not recomputed, because
  *     the card text is not an input of this tool.
  *
  * The slot positions exist only inside K, so they cannot be recomputed independently: the
  * pre-label check recomputes K's kind, dblpKey and openalexW from the SourceRefs, and P likewise.
  * The top-level digests the b2 builder writes (record 760 B-1; record 764 C4; work order 771 A):
  *   - `membershipSha256`: 64 lowercase hex, optionally prefixed `sha256:`; it must equal the
  *     SHA-256 of the cards' candidate IDs, each followed by LF, the lines sorted by code point
  *     (`membershipLines`);
  *   - `keyMembershipSha256`: the same form; it must equal the SHA-256 of the key lines,
  *     `join(U+001F, K) + LF` per card, sorted by code point (`keyLines`), K being the fields as
  *     read above (a position as its canonical decimal string);
  *   - `toolSha256`: the same form; it is the builder's own SHA-256, which this tool cannot
  *     recompute, so only its form is checked.
  *
  * The other top-level members, besides `schema` and `cards`, are checked for presence only. The
  * membership digest is recomputed from the cards' candidate IDs and must equal the freeze
  * manifest's.
  *
  * The 14-member shape that the frozen revision read (without the three digests) is refused as
  * lacking members: the b2 builder never writes it, and accepting it would admit a manifest whose
  * stated digests cannot be checked (work order 771 A).
  */
object IssuedPackageManifest {

  val Form = "issued blind-package manifest.json"

  /** The `schema` value of an issued manifest (review 629 N13). */
  val Schema = "phase5a-blind-package-manifest-v1"

  val TopKeys: Vector[String] = Vector(
    "schema",
    "package",
    "salt",
    "rule",
    "displayProfile",
    "keyLineFormat",
    "baseRun",
    "upstreams",
    "inputs",
    "heldOut",
    "exclusionsByReasonAndKind",
    "eligible",
    "issued",
    "cards",
    "toolSha256",
    "membershipSha256",
    "keyMembershipSha256"
  )

  /** The three digest members of work order 771 A, in `TopKeys`. */
  val DigestKeys: Vector[String] = Vector("toolSha256", "membershipSha256", "keyMembershipSha256")

  private val Us = "\u001f"

  /** The builder's membership text: each candidate ID + LF, the lines sorted by code point. */
  def membershipLines(ids: Vector[String]): String =
    UnsignedUtf8.sorted(ids.map(_ + "\n")).mkString

  /** The builder's key-line text: `join(U+001F, K) + LF` per card, sorted by code point. */
  def keyLines(ks: Vector[Vector[String]]): String =
    UnsignedUtf8.sorted(ks.map(_.mkString(Us) + "\n")).mkString

  /** A stated digest member: 64 lowercase hex, optionally `sha256:`-prefixed, as the 64 hex. */
  private def statedDigest(v: ujson.Value): Option[String] = v match {
    case ujson.Str(s) => Digests.plain(s)
    case _            => None
  }

  /** Work order 771 A: the form of the three digest members, and the two recomputable ones equal to
    * the digests recomputed from the cards. Problems name the member only, never a value.
    */
  private[evaluation] def digestProblems(
      v: ujson.Obj,
      es: Vector[PackageEntry]
  ): Vector[String] = {
    val formed = DigestKeys.map(k => k -> statedDigest(v(k))).toMap
    val form = DigestKeys.collect {
      case k if formed(k).isEmpty => "the issued manifest's " + k + " is not a SHA-256"
    }
    def recomputed(text: => String): Option[String] =
      scala.util.Try(Digests.sha256Hex(text)).toOption
    def compare(k: String, what: String, text: => String): Option[String] =
      formed(k).flatMap { stated =>
        recomputed(text) match {
          case None => Some("the " + what + " cannot be recomputed from the cards")
          case Some(d) if d != stated =>
            Some(
              "the issued manifest's " + k + " differs from the " + what + " recomputed from the cards"
            )
          case Some(_) => None
        }
      }
    form ++
      compare("membershipSha256", "membership digest", membershipLines(es.map(_.candidateId))) ++
      compare("keyMembershipSha256", "key-line digest", keyLines(es.map(_.k)))
  }

  val CardKeys: Vector[String] =
    Vector("cardNo", "candidateId", "kind", "K", "leftId", "rightId", "left", "right", "cardSha256")

  private val CanonicalDecimal = "^(0|[1-9][0-9]{0,14})$".r

  private def keyProblems(what: String, present: Set[String], expected: Vector[String]) = {
    val missing = expected.filterNot(present.contains)
    val unknown = present.count(k => !expected.contains(k))
    (if (missing.nonEmpty) Vector(what + " lacks the member(s) " + missing.mkString(", "))
     else Vector()) ++
      (if (unknown > 0) Vector(what + " has " + unknown + " unknown member(s)") else Vector())
  }

  /** Review 629 N13: a JSON integer from 1, never a string form. */
  private def cardNo(v: ujson.Value): Option[Int] = v match {
    case ujson.Num(n) if n == math.rint(n) && n >= 1 && n <= 999999 => Some(n.toInt)
    case _                                                          => None
  }

  private def position(v: ujson.Value): Option[Long] = v match {
    case ujson.Num(n) if n == math.rint(n) && n >= 0 && n <= 1e15 => Some(n.toLong)
    case ujson.Str(s) if CanonicalDecimal.matches(s)              => Some(s.toLong)
    case _                                                        => None
  }

  /** Review 629 N13: one vocabulary, `WORK` or `MENTION` (record 535 §2). */
  private def kindOf(v: ujson.Value): Option[Kind] = v match {
    case ujson.Str(s) => Kind.ofToken(s)
    case _            => None
  }

  private def nonEmptyStr(v: ujson.Value): Option[String] = v match {
    case ujson.Str(s) if s.nonEmpty => Some(s)
    case _                          => None
  }

  /** (K fields as strings, dblp position, openalex position, P taken from K). */
  private def readK(
      kind: Kind,
      v: ujson.Value
  ): Option[(Vector[String], Option[Long], Option[Long], Vector[String])] =
    v match {
      case ujson.Arr(xs) =>
        val k = xs.toVector
        kind match {
          case Kind.Work if k.size == 3 =>
            for {
              t <- nonEmptyStr(k(0)) if t == Kind.Work.token
              d <- nonEmptyStr(k(1))
              o <- nonEmptyStr(k(2))
            } yield (Vector(t, d, o), None, None, Vector(d, o))
          case Kind.Mention if k.size == 5 =>
            for {
              t <- nonEmptyStr(k(0)) if t == Kind.Mention.token
              d <- nonEmptyStr(k(1))
              dp <- position(k(2))
              o <- nonEmptyStr(k(3))
              op <- position(k(4))
            } yield (Vector(t, d, dp.toString, o, op.toString), Some(dp), Some(op), Vector(d, o))
          case _ => None
        }
      case _ => None
    }

  private def card(c: ujson.Value, index: Int): Either[String, PackageEntry] = {
    val at = "manifest card at index " + index + ": "
    c match {
      case o: ujson.Obj =>
        val kp = keyProblems("it", o.value.keySet.toSet, CardKeys)
        if (kp.nonEmpty) Left(at + kp.mkString("; "))
        else {
          def need[A](name: String, x: Option[A]): Either[String, A] =
            x.toRight(at + "member " + name + " is not of the expected form")
          for {
            no <- need("cardNo", cardNo(o("cardNo")))
            id <- need("candidateId", nonEmptyStr(o("candidateId")))
            kind <- need("kind", kindOf(o("kind")))
            k <- need("K", readK(kind, o("K")))
            leftId <- need("leftId", nonEmptyStr(o("leftId")))
            rightId <- need("rightId", nonEmptyStr(o("rightId")))
            left <- need("left", SourceRef.read(ujson.write(o("left"))).toOption)
            right <- need("right", SourceRef.read(ujson.write(o("right"))).toOption)
            _ <- need("cardSha256", nonEmptyStr(o("cardSha256")).flatMap(Digests.plain))
          } yield {
            val (fields, dblpPos, oaPos, p) = k
            val (lp, rp) =
              if (left.sourceType == SourceType.Dblp) (dblpPos, oaPos)
              else if (left.sourceType == SourceType.OpenAlex) (oaPos, dblpPos)
              else (None, None)
            PackageEntry(id, no, kind, left, right, lp, rp, fields, p, Some((leftId, rightId)))
          }
        }
      case _ => Left(at + "not a JSON object")
    }
  }

  def fromJson(v: ujson.Obj, set: String): Either[Vector[String], PackageEntries] = {
    val top = keyProblems("the issued manifest", v.value.keySet.toSet, TopKeys)
    if (top.nonEmpty) Left(top)
    else if (v("schema") != ujson.Str(Schema))
      Left(Vector("the issued manifest's schema is not " + Schema))
    else
      v("cards") match {
        case ujson.Arr(xs) if xs.nonEmpty =>
          val read = xs.toVector.zipWithIndex.map { case (c, i) => card(c, i) }
          val bad = read.collect { case Left(m) => m }
          if (bad.nonEmpty) Left(bad)
          else {
            val es = read.collect { case Right(e) => e }.sortBy(_.card)
            val ids = es.map(_.candidateId)
            val pe = PackageEntries(
              set,
              None,
              None,
              PackageMembership.digestOf(ids),
              es,
              Form
            )
            val problems =
              PackageMembership.problems(pe.membership) ++
                PackageEntries.numberingProblems(es) ++ digestProblems(v, es)
            if (problems.nonEmpty) Left(problems) else Right(pe)
          }
        case _ => Left(Vector("the issued manifest's cards member is not a non-empty array"))
      }
  }
}

/** One labeled, joined pair (EV §2). Kept in memory and in the private outputs only. */
final case class JoinedPair(
    set: String,
    card: Int,
    candidateId: String,
    kind: Kind,
    label: Label,
    idConflict: IdConflict,
    decision: ScoredDecision,
    effectiveOutcome: Outcome,
    entry: PackageEntry
)

/** The join of EV §2, after labels. Every entry was checked against its decision before any label
  * was read (`PreLabel`), so here a return row only meets its checked entry. A row with no checked
  * entry refuses the evaluation; problems name card or row numbers only.
  */
object Join {
  def join(
      set: String,
      ret: ValidatedReturn,
      checked: Vector[CheckedEntry]
  ): Either[Vector[String], Vector[JoinedPair]] = {
    val byId = checked.map(c => c.entry.candidateId -> c).toMap
    val problems = Vector.newBuilder[String]
    val joined = Vector.newBuilder[JoinedPair]
    ret.rows.foreach { row =>
      byId.get(row.candidateId) match {
        case None => problems += "set " + set + ", row " + row.row + ": no checked manifest entry"
        case Some(c) =>
          joined += JoinedPair(
            set,
            c.entry.card,
            row.candidateId,
            c.decision.kind,
            row.label,
            row.idConflict,
            c.decision,
            c.effective,
            c.entry
          )
      }
    }
    if (ret.rows.size != checked.size)
      problems += "set " + set + ": " + ret.rows.size + " return rows for " + checked.size +
        " checked manifest entries"
    val found = problems.result()
    if (found.nonEmpty) Left(found) else Right(joined.result())
  }
}
