package scholarchain.hadoop

/** The run-specific `maxInputBytes` override of an identifier run (J03/J04) and a candidate run
  * (J05/J06), from human order 537 (work order 5A-HE-B2-BOUND).
  *
  * Contract:
  *   - Without the flag a run keeps its design default, [[IdentifierBounds.design]] or
  *     [[CandidateBounds.design]] (64 MiB each), and its child command is unchanged.
  *   - With the flag, the value replaces `maxInputBytes` and nothing else. No other bound (records,
  *     line size, pairs, blocks, groups, work directory, deadline, kill grace) is reachable through
  *     it.
  *   - The value is a plain decimal byte count, ASCII digits only (no sign, unit, exponent, space
  *     or radix prefix), from 1 to [[CeilingBytes]] (128 MiB, 134,217,728 bytes) inclusive. Zero, a
  *     negative value, a value above the ceiling, a malformed value and a repeated flag are refused
  *     with [[usage]] before any child process, run directory or write.
  *   - The value is the EFFECTIVE bound: the driver applies exactly it in its existing input check
  *     (the sum of the listed sizes of the consumed upstream files, REFUSED `INPUT_LIMIT_EXCEEDED`
  *     when above it, accepted at or below it). It is recorded where the frozen v1 records allow:
  *     `parameters.maxInputBytes` of the run manifest, and the refusal `detail` ("above
  *     maxInputBytes <n>") of an input-limit refusal. The runner child also prints it.
  *
  * The ceiling is the value human order 537 authorizes. It is a run-parameter ceiling for local
  * runs, not an evaluated corpus or cloud value. This object defines no policy and no other bound.
  */
object InputBoundOverride {

  /** The runner flag. */
  val Flag: String = "--max-input-bytes"

  /** The ceiling an override may reach: 128 MiB (human order 537). */
  val CeilingBytes: Long = 128L * 1024L * 1024L

  /** The one-line usage the refusals carry. */
  val usage: String =
    s"$Flag takes a plain decimal byte count from 1 to $CeilingBytes (128 MiB); without it the " +
      "run keeps its 64 MiB design default"

  /** A value that is already a number: positive and at most [[CeilingBytes]]. */
  def validate(value: Long): Either[String, Long] =
    if (value <= 0L) Left(s"$Flag must be positive, got $value. $usage")
    else if (value > CeilingBytes) Left(s"$Flag $value is above the ceiling $CeilingBytes. $usage")
    else Right(value)

  /** A value as the runner receives it: ASCII digits only, then [[validate]]. */
  def parse(text: String): Either[String, Long] =
    if (text == null || text.isEmpty || !text.forall(c => c >= '0' && c <= '9'))
      Left(s"$Flag is not a plain decimal byte count: '${String.valueOf(text)}'. $usage")
    else
      text.toLongOption match {
        // Digits only, so the one way to fail is a value past Long.MaxValue, far above the ceiling.
        case None    => Left(s"$Flag $text is above the ceiling $CeilingBytes. $usage")
        case Some(v) => validate(v)
      }

  /** The flag among runner arguments given as name and value pairs: None when absent, the validated
    * value when given once, and a refusal when malformed, out of range or repeated.
    */
  def fromArguments(arguments: Array[String]): Either[String, Option[Long]] =
    arguments
      .grouped(2)
      .collect { case Array(name, value) if name == Flag => value }
      .toVector match {
      case Vector()      => Right(None)
      case Vector(value) => parse(value).map(Some(_))
      case _             => Left(s"$Flag is given more than once. $usage")
    }

  /** The child arguments that carry an override: none without one, so a default command is
    * unchanged.
    */
  def childArguments(value: Option[Long]): Vector[String] =
    value.fold(Vector.empty[String])(v => Vector(Flag, v.toString))

  /** An identifier run's bounds with the override applied to `maxInputBytes` only. */
  def identifier(bounds: IdentifierBounds, value: Option[Long]): IdentifierBounds =
    value.fold(bounds)(v => bounds.copy(maxInputBytes = v))

  /** A candidate run's bounds with the override applied to `maxInputBytes` only. */
  def candidate(bounds: CandidateBounds, value: Option[Long]): CandidateBounds =
    value.fold(bounds)(v => bounds.copy(maxInputBytes = v))
}
