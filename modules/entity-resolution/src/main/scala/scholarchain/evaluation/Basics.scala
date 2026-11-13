package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import scholarchain.domain.{DecisionSubjectKind, IdHash, MatchOutcome}

// Evaluation tooling of policy `er-evaluation-v1` (EV R7 text eb29e689, the final DRAFT bytes;
// evaluate mode refuses unless the freeze manifest records EV as ACCEPTED with an acceptance record,
// work order 643 item 15). Scala 3, project `entityResolution`, depending on `core` only. Nothing in
// this package is read by any production job: it is the one place where the return-file columns
// and the label tokens are named (EV §13, L1).

/** One refusal (EV §5 "Console output"). `code` is from the closed vocabulary of `Codes` and is the
  * only part that may reach the console, the attempt log or a tracked report, as a count per code.
  * `detail` may name a card number, a set or a repository-relative path, and goes only to the
  * attempt's private refusal list.
  */
final case class Refusal(code: String, detail: String)

object Refusal {
  def tag(code: String, details: Vector[String]): Vector[Refusal] = details.map(Refusal(code, _))

  /** Counts per code, in first-seen order. */
  def counts(rs: Vector[Refusal]): Vector[(String, Int)] =
    rs.map(_.code).distinct.map(c => c -> rs.count(_.code == c))
}

/** The closed vocabulary of console codes (EV §5). No code carries an input value. */
object Codes {
  // Before reservation: the arguments, the authorization and the path checks (EV §5 item 5).
  val Usage = "USAGE"
  val ArgumentPathNotAbsolute = "ARGUMENT_PATH_NOT_ABSOLUTE"
  val AuthorizationUnreadable = "AUTHORIZATION_UNREADABLE"
  val AuthorizationInvalid = "AUTHORIZATION_INVALID"
  val ReportLocationFlagMismatch = "REPORT_LOCATION_FLAG_MISMATCH"
  val GoldRootNotAbsolute = "GOLD_ROOT_NOT_ABSOLUTE"
  val ReturnPathNotAbsolute = "RETURN_PATH_NOT_ABSOLUTE"
  val ReturnInRepository = "RETURN_FILE_IN_REPOSITORY"
  val ReturnNotRegular = "RETURN_FILE_NOT_REGULAR"
  val ReturnOutsideSyntheticTree = "RETURN_FILE_OUTSIDE_SYNTHETIC_TREE"
  val PrivateNotAbsolute = "PRIVATE_DIR_NOT_ABSOLUTE"
  val PrivateInRepository = "PRIVATE_DIR_IN_REPOSITORY"
  val PrivateNearReturn = "PRIVATE_DIR_RELATED_TO_RETURN_DIR"
  val PrivateNearGold = "PRIVATE_DIR_RELATED_TO_GOLD_ROOT"
  val PrivateNotDirectory = "PRIVATE_DIR_NOT_DIRECTORY"
  val ReportNotAbsolute = "REPORT_LOCATION_NOT_ABSOLUTE"
  val ReportNearPrivate = "REPORT_LOCATION_RELATED_TO_PRIVATE_DIR"
  val ReportNearReturn = "REPORT_LOCATION_RELATED_TO_RETURN_DIR"
  val ReportNearGold = "REPORT_LOCATION_RELATED_TO_GOLD_ROOT"
  val ReportParentMissing = "REPORT_LOCATION_PARENT_MISSING"
  val PrivateCreatedConcurrently = "PRIVATE_DIR_NAME_EXISTS_AT_CREATE"
  val PrivateCreateFailed = "PRIVATE_DIR_CREATE_FAILED"
  val LogNotRegular = "ATTEMPT_LOG_NOT_REGULAR_FILE"
  val LogOpenFailed = "ATTEMPT_LOG_OPEN_FAILED"
  val LockNotGranted = "ATTEMPT_LOCK_NOT_GRANTED"
  val PrivateForeignEntry = "PRIVATE_DIR_FOREIGN_ENTRY"
  val LogForeignLine = "ATTEMPT_LOG_OTHER_AUTHORIZATION_OR_FREEZE"
  val LogUnrecordedTornLine = "ATTEMPT_LOG_UNRECORDED_UNPARSEABLE_LINE"
  val LogUnreadable = "ATTEMPT_LOG_UNREADABLE"
  val OrphanNotEmpty = "ATTEMPT_ORPHAN_NOT_EMPTY"
  val AttemptLimit = "ATTEMPT_NUMBER_ABOVE_999"
  val AttemptDirCreateFailed = "ATTEMPT_DIR_CREATE_FAILED"

  // After reservation, E2.
  val FreezeUnreadable = "FREEZE_UNREADABLE"
  val FreezeInvalid = "FREEZE_INVALID"
  val FreezeBindingMismatch = "FREEZE_BINDING_MISMATCH"
  val AuthorizationFreezeMismatch = "AUTHORIZATION_DOES_NOT_CITE_FREEZE"
  // Order 681 item 1 (EV R7 §9 item 1, §11 E1): the authorization names the first published
  // report's freeze manifest, and it is this one. Stricter than EV's breach label: refused at E2.
  val HeldOutSameFreeze = "HELD_OUT_RESULT_UNDER_THIS_FREEZE"
  // Review 780 P1-1 (work order 783 item 4): the authorization says no report was published
  // (heldOutResultFreezeSha256 null) while the freeze manifest pins the EV §1.1 b2 or 4e set, on
  // which the held-out report was published (record 766). Refused at E2, before any return file.
  val HeldOutAlreadyPublished = "HELD_OUT_RESULT_ALREADY_PUBLISHED"
  // Order 681 item 5 (record 682 R7-F1): the run hashes of the freeze manifest are verified at E2
  // under the codes below (SET_NOT_IN_FREEZE, DECISION_RUN_INVALID,
  // DECISION_FILES_DIFFER_FROM_FREEZE, RUN_OUTCOME_INVALID, J11_RUN_INVALID).

  val SetNotInFreeze = "SET_NOT_IN_FREEZE"
  val DecisionRunInvalid = "DECISION_RUN_INVALID"
  val DecisionFilesMismatch = "DECISION_FILES_DIFFER_FROM_FREEZE"
  val RunOutcomeInvalid = "RUN_OUTCOME_INVALID"
  val J11Invalid = "J11_RUN_INVALID"

  // E3, label-free.
  val PackageEntriesInvalid = "PACKAGE_ENTRIES_INVALID"
  val EntryDecisionMismatch = "ENTRY_DECISION_MISMATCH"
  val J11Coverage = "J11_CLASS_COVERAGE"
  val ReportLocationExists = "REPORT_LOCATION_EXISTS"

  // E4: the return file. The validator's own rule codes (`ReturnFile.Rules`) are codes too.
  val ReturnReadFailed = "RETURN_FILE_READ_FAILED"
  val ReturnHashMismatch = "RETURN_FILE_HASH_MISMATCH"

  // E5 to E6.
  val JoinFailed = "JOIN_FAILED"
  val ReconciliationFailed = "RECONCILIATION_FAILED"

  // E7: publication.
  val PublicationStagingExists = "PUBLICATION_STAGING_NAME_EXISTS"
  val PublicationFileSet = "PUBLICATION_FILE_SET_DIFFERS"
  val PublicationReportExists = "PUBLICATION_REPORT_LOCATION_EXISTS"

  // The other commands (order 681 item 2; EV §5 "Console output"): codes, never sentences.
  val SyntheticCompleted = "SYNTHETIC_COMPLETED"
  val ReportDirNotAbsolute = "REPORT_DIR_NOT_ABSOLUTE"
  val ReportDirNearReturn = "REPORT_DIR_RELATED_TO_RETURN_DIR"
  val ReportDirNearGold = "REPORT_DIR_RELATED_TO_GOLD_ROOT"
  val ReportDirNotDirectory = "REPORT_DIR_NOT_DIRECTORY"
  val FixtureDirNotAbsolute = "FIXTURE_DIR_NOT_ABSOLUTE"
  val FixtureDirNotEmpty = "FIXTURE_DIR_NOT_EMPTY"
  val FreezeValid = "FREEZE_VALID"

  // Technical failures: error codes (EV §5 "Console output").
  val ErrorIo = "ERROR_IO"
  val ErrorInternal = "ERROR_INTERNAL"
  val ErrorVirtualMachine = "ERROR_VIRTUAL_MACHINE"
  val ErrorLogAppend = "ERROR_ATTEMPT_LOG_APPEND_FAILED"
  val ErrorPublication = "ERROR_PUBLICATION_FAILED"
  val ErrorStagingRemoval = "ERROR_STAGING_REMOVAL"
  val ErrorUncaught = "ERROR_UNCAUGHT_THROWABLE"

  /** The error code of a caught `Throwable`: its class only, never its message. */
  def ofThrowable(t: Throwable): String = t match {
    case _: java.io.IOException          => ErrorIo
    case _: java.io.UncheckedIOException => ErrorIo
    case _: VirtualMachineError          => ErrorVirtualMachine
    case _                               => ErrorInternal
  }
}

/** UTC time statements, to the millisecond. */
object UtcNow {
  def apply(): String =
    java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString
}

/** SHA-256 helpers. Every digest here is 64 lowercase hex characters. */
object Digests {
  private val Hex64 = "^[0-9a-f]{64}$".r

  def sha256Hex(bytes: Array[Byte]): String =
    IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  def sha256Hex(text: String): String = sha256Hex(text.getBytes(StandardCharsets.UTF_8))

  def isHex64(s: String): Boolean = s != null && Hex64.matches(s)

  /** `<64 hex>` or `sha256:<64 hex>`, as the 64 hex characters. */
  def plain(s: String): Option[String] =
    if (s == null) None
    else {
      val v = if (s.startsWith("sha256:")) s.substring("sha256:".length) else s
      if (isHex64(v)) Some(v) else None
    }
}

/** The three return-file label values (EV §1.2 item 5). */
enum Label(val token: String) {
  case Same extends Label("SAME")
  case Different extends Label("DIFFERENT")
  case Uncertain extends Label("UNCERTAIN")
}

object Label {
  val ordered: Vector[Label] = Vector(Same, Different, Uncertain)
}

/** The return-file `id_conflict` values (EV §1.2 item 6). A blank is UNSTATED. */
enum IdConflict(val token: String) {
  case Yes extends IdConflict("Y")
  case No extends IdConflict("N")
  case Unstated extends IdConflict("UNSTATED")
}

object IdConflict {
  val ordered: Vector[IdConflict] = Vector(Yes, No, Unstated)
}

/** The four decision columns of EV §3 and the reference evaluator. */
enum Outcome(val token: String) {
  case Accepted extends Outcome("accepted")
  case Rejected extends Outcome("rejected")
  case Unresolved extends Outcome("unresolved")
  case Conflict extends Outcome("conflict")
}

object Outcome {
  val ordered: Vector[Outcome] = Vector(Accepted, Rejected, Unresolved, Conflict)

  def of(m: MatchOutcome): Outcome =
    if (m == MatchOutcome.Accepted) Accepted
    else if (m == MatchOutcome.Rejected) Rejected
    else if (m == MatchOutcome.Unresolved) Unresolved
    else Conflict
}

/** The two evaluated pair kinds. */
enum Kind(val token: String, val wire: DecisionSubjectKind, val letter: String) {
  case Work extends Kind("WORK", DecisionSubjectKind.WorkWork, "W")
  case Mention extends Kind("MENTION", DecisionSubjectKind.MentionMention, "M")
}

object Kind {
  val ordered: Vector[Kind] = Vector(Work, Mention)

  def ofWire(k: DecisionSubjectKind): Option[Kind] =
    ordered.find(_.wire == k)

  def ofToken(s: String): Option[Kind] = ordered.find(_.token == s)
}

/** The two runner modes (EV §1.3 and §11). */
enum Mode(val token: String) {

  /** Synthetic-label test mode (EV §11 step 9): SYNTHETIC runs only. */
  case Synthetic extends Mode("synthetic")

  /** Held-out evaluation (EV §11 E1 to E8): REAL_SAMPLE_DERIVED runs only. Needs a human
    * authorization record and a validated freeze manifest.
    */
  case Evaluate extends Mode("evaluate")
}

object EvidenceClasses {
  val Synthetic = "SYNTHETIC"
  val Real = "REAL_SAMPLE_DERIVED"

  /** EV §1.3: evaluation mode accepts only REAL_SAMPLE_DERIVED; synthetic-label test mode accepts
    * only SYNTHETIC. The evidence-class value itself is never echoed.
    */
  def problem(mode: Mode, what: String, evidenceClass: String): Option[String] =
    mode match {
      case Mode.Evaluate =>
        if (evidenceClass == Real) None
        else if (evidenceClass == Synthetic)
          Some(what + ": a SYNTHETIC run is refused in evaluate mode (EV §1.3)")
        else Some(what + ": the evidence class is not REAL_SAMPLE_DERIVED (EV §1.3)")
      case Mode.Synthetic =>
        if (evidenceClass == Synthetic) None
        else if (evidenceClass == Real)
          Some(
            what + ": a REAL_SAMPLE_DERIVED run is refused in synthetic-label test mode (EV §1.3)"
          )
        else Some(what + ": the evidence class is not SYNTHETIC (EV §1.3)")
    }
}

/** Splits a file into LF-terminated lines. A non-empty file must end with LF. */
object Lines {
  def split(bytes: Array[Byte]): Either[String, Vector[Array[Byte]]] =
    if (bytes.isEmpty) Right(Vector.empty)
    else if (bytes(bytes.length - 1) != '\n'.toByte) Left("the file does not end with LF")
    else {
      val out = Vector.newBuilder[Array[Byte]]
      var start = 0
      var i = 0
      while (i < bytes.length) {
        if (bytes(i) == '\n'.toByte) {
          out += java.util.Arrays.copyOfRange(bytes, start, i)
          start = i + 1
        }
        i += 1
      }
      Right(out.result())
    }
}
