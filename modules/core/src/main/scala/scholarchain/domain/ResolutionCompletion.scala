package scholarchain.domain

/** Common read-only fields of separately validated completion versions. This interface itself
  * validates nothing and grants no policy acceptance.
  */
trait ResolutionCompletion {
  def schemaVersion: String
  def runId: RunId
  def snapshot: String
  def policyVersion: String
  def policySha256: String
  def evidenceClass: String
  def producer: String
  def decisionGateByteBound: Option[Long]
  def jobs: Vector[DcJob]
  def upstreams: Vector[RrcUpstream]
  def artifacts: Vector[RrcArtifact]
}

/** Version dispatch for readers that explicitly support both completion contracts. The strict JSON
  * document is parsed once; exactly one version codec is selected, with no fallback.
  */
object ResolutionRunCompletions {
  def readBytes(bytes: Array[Byte]): Either[Vector[ValidationError], ResolutionCompletion] =
    StrictUtf8.decode(bytes).flatMap(WireJson.parse).flatMap(decode)

  def decode(value: WireValue): Either[Vector[ValidationError], ResolutionCompletion] =
    value match {
      case WireValue.WObject(fields) =>
        fields.collect { case ("schemaVersion", v) => v } match {
          case Vector(WireValue.WString("resolution-run-completion-v1")) =>
            ResolutionRunCompletion.decode(value)
          case Vector(WireValue.WString("resolution-run-completion-v2")) =>
            ResolutionRunCompletionV2.decode(value)
          case _ =>
            Left(
              Vector(ValidationError("schemaVersion", "unsupported or missing completion schema"))
            )
        }
      case _ => Left(Vector(ValidationError("$", "expected a resolution completion object")))
    }
}

/** Additive registry: the historical ResolutionContracts registry remains unchanged. */
object ResolutionV2Contracts {
  val documents: Vector[WireCodec[_]] = Vector(ResolutionRunCompletionV2)
  val schemaVersions: Vector[String] = documents.map(_.schemaVersion)
}
