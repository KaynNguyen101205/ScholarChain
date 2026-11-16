package scholarchain.spark.collab

import java.security.MessageDigest

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.Path

import scholarchain.domain.IdHash
import scholarchain.domain.WireValue
import scholarchain.domain.WireValue._

/** The binding of a graph run to the exact bytes of its mapping (SP-7, record 35).
  *
  * Two fields of `MappingProvenance`, published under `inputs.mapping` of the run manifest from
  * revision `collab-graph-run-manifest-v1` on:
  *   - `contentOrigin`: where the mapping rows came from. `TSV_FILE` (a fixture TSV read from a
  *     file), `IN_MEMORY` (rows built in memory, no backing bytes) or `RESOLUTION_RUN` (a
  *     researcher-resolution run, `ResolutionMappingSource`, gate G1: its listed files are pinned
  *     by `ResolutionReader` against the run's completion, and no digest is recorded here).
  *   - `contentSha256`: `sha256:<64 lowercase hex>` over the exact bytes that were parsed, for
  *     `TSV_FILE`; null for the other origins.
  *
  * Both are distinct from `mappingRunId` (a label the mapping declares about itself) and from
  * `policySha256` (the accepted resolution policy's bytes; null for FIXTURE mappings).
  *
  * VERIFICATION BOUNDARY:
  *   - the producer records the SHA-256 of the bytes it consumed: one byte snapshot is read, hashed
  *     and parsed, and nothing else;
  *   - a consumer or a replay can hash an available TSV (`verifyFile`) and compare it with the
  *     recorded digest;
  *   - output verification (`CollabOutputs.readVerified`) checks the run's own output files only:
  *     it does NOT prove that any external input, the mapping TSV included, still matches;
  *   - no signature is introduced (the manifest is unsigned, so a consistent rewrite of manifest
  *     and outputs is not detected), and no shared input location or completion contract is
  *     introduced: the manifest records a digest, not where the bytes live.
  */
object MappingContent {

  val OriginTsvFile: String = "TSV_FILE"
  val OriginInMemory: String = "IN_MEMORY"
  val OriginResolutionRun: String = "RESOLUTION_RUN"
  val Origins: Vector[String] = Vector(OriginTsvFile, OriginInMemory, OriginResolutionRun)

  private val DigestPattern = "sha256:[0-9a-f]{64}".r.pattern

  /** `sha256:<64 lowercase hex>`, nothing else. */
  def isWellFormedDigest(s: String): Boolean = s != null && DigestPattern.matcher(s).matches()

  /** The content digest of exactly these bytes. */
  def sha256Of(bytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  /** The publishing rule of revision v1, checked before any output is written:
    *   - `TSV_FILE`: only a FIXTURE mapping, with a well-formed `contentSha256`;
    *   - `IN_MEMORY`: any kind, with no `contentSha256`;
    *   - `RESOLUTION_RUN`: only a RESOLUTION mapping, with no `contentSha256` (G1);
    *   - any other origin is refused.
    * A failure is the refusal `MAPPING_CONTENT_DIGEST_INVALID`.
    */
  def problem(p: MappingProvenance): Option[String] =
    p.contentOrigin match {
      case OriginTsvFile =>
        if (p.kind != MentionMapping.KindFixture)
          Some("a TSV_FILE mapping must be a FIXTURE mapping, got kind " + p.kind)
        else
          p.contentSha256 match {
            case None =>
              Some(
                "a TSV_FILE mapping must carry contentSha256 (sha256:<64 lowercase hex>) of the " +
                  "bytes it parsed; none given"
              )
            case Some(s) if !isWellFormedDigest(s) =>
              Some(
                "a TSV_FILE mapping's contentSha256 must be sha256:<64 lowercase hex>, got " + s
              )
            case Some(_) => None
          }
      case OriginInMemory | OriginResolutionRun =>
        if (p.contentSha256.isDefined)
          Some(
            "a " + p.contentOrigin + " mapping publishes a null contentSha256, got " +
              p.contentSha256.get
          )
        else if (p.contentOrigin == OriginResolutionRun && p.kind != MentionMapping.KindResolution)
          Some("a RESOLUTION_RUN mapping must be a RESOLUTION mapping, got kind " + p.kind)
        else None
      case other =>
        Some("unknown mapping contentOrigin " + other + " (" + Origins.mkString(", ") + ")")
    }

  /** What a manifest says about the mapping's bytes. */
  sealed abstract class Binding(val status: String) {
    def render: String
  }

  /** v1, TSV_FILE: the run consumed exactly the bytes with this digest. */
  final case class Bound(contentSha256: String) extends Binding("BOUND") {
    def render: String = status + "(" + contentSha256 + ")"
  }

  /** v1, IN_MEMORY or RESOLUTION_RUN: there are no file bytes to bind (RESOLUTION_RUN: G1). */
  final case class NotApplicable(origin: String) extends Binding("NOT_APPLICABLE") {
    def render: String = status + "(" + origin + ")"
  }

  /** The bytes cannot be verified from this manifest: a historical v0 manifest (which never
    * recorded a digest; none is invented), or a v1 TSV_FILE manifest without one (publication
    * refuses that, and `readVerified` refuses such a manifest as malformed).
    */
  final case class UnavailableForByteVerification(reason: String)
      extends Binding("UNAVAILABLE_FOR_BYTE_VERIFICATION") {
    def render: String = status + "(" + reason + ")"
  }

  val ReasonHistoricalV0: String = "HISTORICAL_V0_NO_CONTENT_DIGEST"
  val ReasonV1DigestMissing: String = "V1_TSV_FILE_WITHOUT_CONTENT_DIGEST"

  /** The mapping-content binding of a parsed manifest (its top-level fields); a v2 manifest is read
    * as v1. Left is a manifest this API cannot classify: an unknown or missing schemaVersion, or a
    * malformed v1 mapping block (unknown origin, a digest that is not well formed, a digest on a
    * non-TSV origin).
    */
  def bindingOf(manifest: Map[String, WireValue]): Either[String, Binding] =
    manifest.get("schemaVersion") match {
      case Some(WString(v)) if v == CollabOutputs.ManifestSchemaVersionV0 =>
        Right(UnavailableForByteVerification(ReasonHistoricalV0))
      case Some(WString(v))
          if v == CollabOutputs.ManifestSchemaVersion || v == CollabOutputs.ManifestSchemaVersionV2 ||
            v == CollabOutputs.ManifestSchemaVersionV3G4 =>
        // v2 (SP-PROJ-1) and v3-g4 (SP-G4-1) keep v1's mapping-content block unchanged; the
        // messages say v1.
        val mapping = manifest.get("inputs") match {
          case Some(WObject(in)) =>
            in.toMap.get("mapping") match {
              case Some(WObject(m)) => Right(m.toMap)
              case _                => Left("v1 manifest: inputs.mapping is not an object")
            }
          case _ => Left("v1 manifest: inputs is not an object")
        }
        mapping.flatMap { m =>
          (m.get("contentOrigin"), m.get("contentSha256")) match {
            case (Some(WString(OriginTsvFile)), Some(WString(d))) =>
              if (isWellFormedDigest(d)) Right(Bound(d))
              else Left("v1 manifest: malformed inputs.mapping.contentSha256 " + d)
            case (Some(WString(OriginTsvFile)), Some(WNull) | None) =>
              Right(UnavailableForByteVerification(ReasonV1DigestMissing))
            case (Some(WString(o)), Some(WNull))
                if o == OriginInMemory || o == OriginResolutionRun =>
              Right(NotApplicable(o))
            case (Some(WString(o)), Some(other))
                if o == OriginInMemory || o == OriginResolutionRun =>
              Left("v1 manifest: a " + o + " mapping must have a null contentSha256")
            case (origin, _) =>
              Left(
                "v1 manifest: inputs.mapping.contentOrigin must be one of " +
                  Origins.mkString(", ") + " with a contentSha256 field, got " +
                  origin.map(scholarchain.domain.WireJson.render).getOrElse("nothing")
              )
          }
        }
      case Some(WString(v)) => Left("unsupported manifest schemaVersion " + v)
      case _                => Left("the manifest has no schemaVersion")
    }

  /** The result of re-hashing a candidate mapping file against a manifest binding. */
  sealed abstract class FileCheck(val status: String) {
    def render: String
  }

  /** The file's bytes have exactly the bound digest. */
  final case class Match(contentSha256: String) extends FileCheck("MATCH") {
    def render: String = status + "(" + contentSha256 + ")"
  }

  /** The file exists and its bytes differ from the bound ones. */
  final case class Mismatch(bound: String, actual: String) extends FileCheck("MISMATCH") {
    def render: String = status + "(bound " + bound + ", file " + actual + ")"
  }

  /** The candidate file is not there: nothing could be compared. */
  final case class FileMissing(path: String) extends FileCheck("FILE_MISSING") {
    def render: String = status + "(" + path + ")"
  }

  /** The binding holds no digest (NOT_APPLICABLE or UNAVAILABLE): nothing to compare with. */
  final case class NotBound(binding: Binding) extends FileCheck("NOT_BOUND") {
    def render: String = status + "(" + binding.render + ")"
  }

  /** Consumer helper: re-hashes the candidate mapping file's bytes, read once in full through the
    * Hadoop file system of `file`, and compares them with the binding. Only `Match` means the file
    * is the input the run consumed; `Mismatch`, `FileMissing` and `NotBound` are distinct outcomes.
    */
  def verifyFile(binding: Binding, file: Path, conf: Configuration): FileCheck =
    binding match {
      case Bound(sha) =>
        val fs = file.getFileSystem(conf)
        if (!fs.exists(file) || !fs.getFileStatus(file).isFile) FileMissing(file.toString)
        else {
          val in = fs.open(file)
          val digest = MessageDigest.getInstance("SHA-256")
          try {
            val buffer = new Array[Byte](1 << 16)
            var n = in.read(buffer)
            while (n >= 0) {
              digest.update(buffer, 0, n)
              n = in.read(buffer)
            }
          } finally in.close()
          val actual = "sha256:" + IdHash.hex(digest.digest())
          if (actual == sha) Match(sha) else Mismatch(sha, actual)
        }
      case other => NotBound(other)
    }
}
