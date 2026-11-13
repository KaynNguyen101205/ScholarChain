package scholarchain.evaluation

import java.nio.charset.StandardCharsets

import scholarchain.domain.StrictUtf8

/** The inputs of one set, as the human's authorization names them (EV §11 E1). Every path is
  * explicit; the tool never searches.
  */
final case class SetInputs(
    set: String,
    returnFile: String,
    returnFileSha256: String,
    packageEntries: String,
    packageEntriesSha256: String,
    decisionRunDir: String,
    j11RunDir: Option[String]
)

/** `er-evaluation-authorization-v1`: the record the orchestrator writes at E1. It cites the freeze
  * manifest's SHA-256, the return files and their SHA-256s, the gold-directory root, the private
  * output directory and the report location (EV R7 §5 "Where private outputs go", §11 E1).
  *
  * Two members record what the orchestrator knows at E1 about earlier reports on these 200 pairs
  * (order 681 item 1; EV R7 §9 items 1 and 3). Both are required in evaluate mode, and either is
  * absent only when both are:
  *   - `heldOutResultFreezeSha256`: `Some(None)` for a JSON null (no report has been published on
  *     these 200 pairs), `Some(Some(sha))` for the freeze-manifest SHA-256 of the first published
  *     report, `None` when the member is absent;
  *   - `labelsSeenDuringTuning`: a JSON boolean, `None` when absent.
  */
final case class Authorization(
    freezeManifestSha256: String,
    privateOutputDir: String,
    goldRoot: String,
    recordRef: String,
    sets: Vector[SetInputs],
    reportLocation: String,
    heldOutResultFreezeSha256: Option[Option[String]] = None,
    labelsSeenDuringTuning: Option[Boolean] = None
)

/** The report label of EV R7 §9, chosen at E2 from the authorization, before any return file is
  * opened (order 681 item 1). `ownFreezeSha256` is the verified freeze manifest of this report.
  */
final case class HeldOutStatus(
    firstPublishedFreezeSha256: Option[String],
    labelsSeenDuringTuning: Boolean,
    ownFreezeSha256: String
) {

  /** True only when no report was published on these 200 pairs and no label was seen in tuning. */
  def heldOutCandidate: Boolean = firstPublishedFreezeSha256.isEmpty && !labelsSeenDuringTuning

  /** The "not held-out" labels of EV §9 items 1 and 3, in that order; empty for a candidate. */
  def labels: Vector[String] =
    firstPublishedFreezeSha256.toVector.map(HeldOutStatus.laterReport(ownFreezeSha256, _)) ++
      (if (labelsSeenDuringTuning) Vector(HeldOutStatus.LabelsSeenDuringTuning) else Vector.empty)
}

object HeldOutStatus {

  /** EV R7 §9 item 1, a later report under a new freeze manifest. */
  def laterReport(own: String, first: String): String =
    "not held-out (report under freeze manifest " + own +
      ", published after the held-out result under freeze manifest " + first + ")"

  /** EV R7 §9 item 3. */
  val LabelsSeenDuringTuning = "not held-out (labels seen during tuning)"
}

/** The held-out result already published on the 200 evaluation pairs (review 780 P1-1, work order
  * 783 item 4): the first report under any freeze manifest on the EV §1.1 sets `b2` and `4e` was
  * published under freeze `er-evaluation-freeze-v1` 2ccedbb5 (record 766). So no report from this
  * tool revision on those sets is held-out (EV §9 item 1), and an evaluate authorization that says
  * otherwise is refused.
  *
  * The sets are recognized by the fixed EV §1.1 membership digests, never by injected test
  * constants: `b2` by its full digest and `4e` by the published prefix and suffix that the freeze
  * check uses (`FreezeManifest.Real`). With the fixed constants every evaluate-mode freeze manifest
  * pins `b2`, so in production this revision never writes the HELD-OUT banner.
  */
object PublishedHeldOut {
  val FreezeSha256Short = "2ccedbb5"
  val Record = "record 766"

  def pinsEvaluationSets(m: FreezeManifest): Boolean =
    m.sets.exists { s =>
      s.membershipSha256 == FreezeManifest.Real.B2Membership || (
        s.membershipSha256.startsWith(FreezeManifest.Real.FourEMembershipPrefix) &&
          s.membershipSha256.endsWith(FreezeManifest.Real.FourEMembershipSuffix)
      )
    }
}

object Authorization {
  val SchemaVersion = "er-evaluation-authorization-v1"
  val HeldOutMember = "heldOutResultFreezeSha256"
  val TuningMember = "labelsSeenDuringTuning"

  def write(a: Authorization): String =
    ujson.write(
      ujson.Obj.from(
        Vector[(String, ujson.Value)](
          "schemaVersion" -> SchemaVersion,
          "freezeManifestSha256" -> a.freezeManifestSha256,
          "privateOutputDir" -> a.privateOutputDir,
          "goldRoot" -> a.goldRoot,
          "recordRef" -> a.recordRef,
          "reportLocation" -> a.reportLocation,
          "sets" -> ujson.Arr.from(a.sets.map { s =>
            ujson.Obj(
              "set" -> s.set,
              "returnFile" -> s.returnFile,
              "returnFileSha256" -> s.returnFileSha256,
              "packageEntries" -> s.packageEntries,
              "packageEntriesSha256" -> s.packageEntriesSha256,
              "decisionRunDir" -> s.decisionRunDir,
              "j11RunDir" -> s.j11RunDir.fold[ujson.Value](ujson.Null)(ujson.Str(_))
            )
          })
        ) ++
          a.heldOutResultFreezeSha256.toVector.map(h =>
            HeldOutMember -> h.fold[ujson.Value](ujson.Null)(ujson.Str(_))
          ) ++
          a.labelsSeenDuringTuning.toVector.map(b => TuningMember -> ujson.Bool(b))
      ),
      indent = 2
    )

  def parse(bytes: Array[Byte]): Either[Vector[String], Authorization] =
    StrictUtf8
      .decode(bytes)
      .left
      .map(_ => Vector("the authorization is not UTF-8"))
      .flatMap { text =>
        scala.util
          .Try {
            val v = ujson.read(text)
            require(v("schemaVersion").str == SchemaVersion)
            val members = v.obj
            // A member of the wrong JSON type (a string for the boolean, a number for the
            // SHA-256) throws here, so the record does not follow the schema.
            val heldOut = members
              .get(HeldOutMember)
              .map(h => if (h.isNull) None else Some(h.str))
            val tuning = members.get(TuningMember).map(_.bool)
            Authorization(
              v("freezeManifestSha256").str,
              v("privateOutputDir").str,
              v("goldRoot").str,
              v("recordRef").str,
              v("sets").arr.toVector.map { s =>
                SetInputs(
                  s("set").str,
                  s("returnFile").str,
                  s("returnFileSha256").str,
                  s("packageEntries").str,
                  s("packageEntriesSha256").str,
                  s("decisionRunDir").str,
                  if (s("j11RunDir").isNull) None else Some(s("j11RunDir").str)
                )
              },
              v("reportLocation").str,
              heldOut,
              tuning
            )
          }
          .toEither
          .left
          .map(_ => Vector("the authorization does not follow " + SchemaVersion))
      }
      .flatMap { a =>
        val p = problems(a)
        if (p.nonEmpty) Left(p) else Right(a)
      }

  def problems(a: Authorization): Vector[String] = {
    val out = Vector.newBuilder[String]
    if (!Digests.isHex64(a.freezeManifestSha256))
      out += "the cited freeze-manifest SHA-256 is malformed"
    if (a.recordRef.trim.isEmpty) out += "the authorization names no record"
    if (a.reportLocation.trim.isEmpty) out += "the authorization names no report location"
    if (a.sets.isEmpty) out += "the authorization names no set"
    if (a.sets.exists(_.set.trim.isEmpty)) out += "the authorization names a set with no name"
    // Review 605 finding 6: a set named twice would be read and counted twice.
    val names = a.sets.map(_.set)
    if (names.distinct.size != names.size) out += "the authorization names a set more than once"
    a.sets.foreach { s =>
      if (!Digests.isHex64(s.returnFileSha256) || !Digests.isHex64(s.packageEntriesSha256))
        out += "set " + s.set + ": a cited SHA-256 is malformed"
    }
    // Order 681 item 1: both members or neither; a named first freeze is 64 lowercase hex.
    if (a.heldOutResultFreezeSha256.isDefined != a.labelsSeenDuringTuning.isDefined)
      out += "the authorization names one of " + HeldOutMember + " and " + TuningMember +
        " without the other"
    if (a.heldOutResultFreezeSha256.exists(_.exists(h => !Digests.isHex64(h))))
      out += "the held-out result's freeze-manifest SHA-256 is malformed"
    out.result()
  }

  /** Evaluate mode (order 681 item 1): both held-out members are required. */
  def evaluateProblems(a: Authorization): Vector[String] =
    if (a.heldOutResultFreezeSha256.isEmpty || a.labelsSeenDuringTuning.isEmpty)
      Vector(
        "evaluate mode needs " + HeldOutMember + " and " + TuningMember + " (EV §9 item 1, §11 E1)"
      )
    else Vector.empty
}

/** The event-order guard (EV §13 L2). A session reads labels only after it has verified a freeze
  * manifest and an authorization that cites that manifest's SHA-256, and it never accepts a freeze
  * manifest after a label was read. A return file's bytes are hashed, and the hash compared with
  * the authorization, before any field of them is parsed (EV R7 §1.2 "First, the file's SHA-256").
  *
  * The public constructor binds the fixed EV §1.1 constants (`RealConstants.Fixed`). The
  * package-private one is the test seam of review 605 finding 2. Accepting a freeze manifest is
  * package-private and always applies its on-disk bindings (review 629 N14).
  */
final class EvaluationSession private[evaluation] (val mode: Mode, constants: RealConstants) {

  def this(mode: Mode) = this(mode, RealConstants.Fixed)

  private val log = scala.collection.mutable.ArrayBuffer.empty[String]
  private var freeze: Option[(FreezeManifest, String)] = None
  private var auth: Option[Authorization] = None
  private var labelsRead = false
  private val hashed = scala.collection.mutable.Map.empty[String, String]

  def events: Vector[String] = log.toVector
  def freezeManifest: Option[FreezeManifest] = freeze.map(_._1)
  def freezeSha256: Option[String] = freeze.map(_._2)
  def authorization: Option[Authorization] = auth
  private[evaluation] def realConstants: RealConstants = constants

  /** Verifies the freeze manifest bytes: structure for this mode (`FREEZE_INVALID`), then
    * `bindings` (`FREEZE_BINDING_MISMATCH`). Package-private: the runner passes the on-disk
    * bindings of EV §8, and only tests of this package pass others.
    */
  private[evaluation] def acceptFreeze(
      bytes: Array[Byte],
      bindings: FreezeManifest => Vector[String]
  ): Either[Vector[Refusal], FreezeManifest] =
    if (labelsRead)
      Left(
        Vector(
          Refusal(
            Codes.FreezeInvalid,
            "a freeze manifest cannot be accepted after labels were read (L2)"
          )
        )
      )
    else if (freeze.isDefined)
      Left(Vector(Refusal(Codes.FreezeInvalid, "a freeze manifest was already accepted")))
    else
      FreezeManifest
        .parseWith(bytes, mode, constants)
        .left
        .map(Refusal.tag(Codes.FreezeInvalid, _))
        .flatMap { m =>
          val b = bindings(m)
          if (b.nonEmpty) Left(Refusal.tag(Codes.FreezeBindingMismatch, b))
          else {
            val sha = Digests.sha256Hex(bytes)
            freeze = Some((m, sha))
            log += "FREEZE_VERIFIED " + sha
            Right(m)
          }
        }

  def acceptAuthorization(a: Authorization): Either[Vector[Refusal], Authorization] =
    freeze match {
      case None =>
        Left(
          Vector(
            Refusal(
              Codes.AuthorizationFreezeMismatch,
              "an authorization is checked only against a verified freeze manifest"
            )
          )
        )
      case Some((manifest, sha)) =>
        val p = Authorization.problems(a) ++
          (if (mode == Mode.Evaluate) Authorization.evaluateProblems(a) else Vector.empty)
        if (p.nonEmpty) Left(Refusal.tag(Codes.AuthorizationInvalid, p))
        else if (a.freezeManifestSha256 != sha)
          Left(
            Vector(
              Refusal(
                Codes.AuthorizationFreezeMismatch,
                "the authorization does not cite the verified freeze-manifest SHA-256 (EV §8)"
              )
            )
          )
        else if (mode == Mode.Evaluate && a.heldOutResultFreezeSha256.flatten.contains(sha))
          // Order 681 item 1: stricter than EV §9 item 1's breach label. E1 makes such an
          // authorization reuse the published location, so E3 would refuse anyway.
          Left(
            Vector(
              Refusal(
                Codes.HeldOutSameFreeze,
                "the held-out result was published under this freeze manifest (EV §9 item 1)"
              )
            )
          )
        else if (
          mode == Mode.Evaluate && a.heldOutResultFreezeSha256.contains(None) &&
          PublishedHeldOut.pinsEvaluationSets(manifest)
        )
          // Review 780 P1-1 (work order 783 item 4): refuse rather than relabel, so the wrong
          // statement in the authorization stays visible and no HELD-OUT banner can be written.
          Left(
            Vector(
              Refusal(
                Codes.HeldOutAlreadyPublished,
                "the authorization records no published report (heldOutResultFreezeSha256 null), " +
                  "but the freeze manifest pins an EV §1.1 set (b2 or 4e), whose held-out report " +
                  "was published under freeze " + PublishedHeldOut.FreezeSha256Short + " (" +
                  PublishedHeldOut.Record + "); name that freeze manifest (EV §9 item 1)"
              )
            )
          )
        else {
          auth = Some(a)
          log += "AUTHORIZATION_VERIFIED " + a.recordRef
          Right(a)
        }
    }

  /** The report label of EV R7 §9 (order 681 item 1), fixed once the authorization is verified and
    * before any return file is opened. None in synthetic-label test mode, whose reports keep their
    * SYNTHETIC heading.
    */
  def heldOutStatus: Option[HeldOutStatus] =
    if (mode != Mode.Evaluate) None
    else
      for {
        (_, sha) <- freeze
        a <- auth
        first <- a.heldOutResultFreezeSha256
        tuning <- a.labelsSeenDuringTuning
      } yield HeldOutStatus(first, tuning, sha)

  private def guard(set: String): Either[Vector[Refusal], SetInputs] =
    (freeze, auth) match {
      case (None, _) =>
        Left(
          Vector(
            Refusal(
              Codes.FreezeInvalid,
              "labels cannot be read before a freeze manifest is verified (L2)"
            )
          )
        )
      case (_, None) =>
        Left(
          Vector(
            Refusal(
              Codes.AuthorizationFreezeMismatch,
              "labels cannot be read before an authorization is verified (L2)"
            )
          )
        )
      case (Some(_), Some(a)) =>
        a.sets
          .find(_.set == set)
          .toRight(Vector(Refusal(Codes.SetNotInFreeze, "set " + set + " is not authorized")))
    }

  /** EV R7 §1.2 first step: hashes the bytes and compares the SHA-256 with the one the
    * authorization names for the set. Parses nothing. Right is the observed SHA-256.
    */
  def checkReturnHash(set: String, bytes: Array[Byte]): Either[Vector[Refusal], String] =
    guard(set).flatMap { inputs =>
      val sha = Digests.sha256Hex(bytes)
      log += "RETURN_FILE_HASHED " + set + " " + sha
      if (sha != inputs.returnFileSha256)
        Left(
          Vector(
            Refusal(
              Codes.ReturnHashMismatch,
              "set " + set + ": the return file is not the one the authorization cites"
            )
          )
        )
      else {
        hashed(set) = sha
        Right(sha)
      }
    }

  /** Parses and validates bytes whose SHA-256 already matched (`checkReturnHash`). From here on
    * labels count as read (EV R7 §5 "The attempt log" item 3). In synthetic-label test mode the
    * candidate IDs are checked against the membership before any label field (review 629 N12).
    */
  def parseLabels(
      set: String,
      bytes: Array[Byte],
      membership: PackageMembership,
      cards: Map[String, Int]
  ): Either[Vector[Refusal], ValidatedReturn] =
    guard(set).flatMap { _ =>
      if (!hashed.get(set).contains(Digests.sha256Hex(bytes)))
        Left(
          Vector(
            Refusal(
              Codes.ReturnHashMismatch,
              "set " + set + ": the bytes were not hashed against the authorization first"
            )
          )
        )
      else {
        labelsRead = true
        log += "LABELS_READ " + set
        ReturnFile
          .validate(bytes, membership, cards, idsFirst = mode == Mode.Synthetic)
          .left
          .map(_.map(p => Refusal(p.rule, "set " + set + ": " + p.render)))
      }
    }

  /** Both steps on bytes in memory (the in-memory synthetic run and tests). */
  def readLabels(
      set: String,
      bytes: Array[Byte],
      membership: PackageMembership,
      cards: Map[String, Int]
  ): Either[Vector[Refusal], ValidatedReturn] =
    checkReturnHash(set, bytes).flatMap(_ => parseLabels(set, bytes, membership, cards))

  /** True once a label was read in this session. */
  def labelsWereRead: Boolean = labelsRead
}

object SessionText {
  def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)
}
