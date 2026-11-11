package scholarchain.hadoop

/** The run-specific `maxWorkDirBytes` override of a candidate run (J05/J06), from human order 543
  * (work order 5A-HE-B2-WORKDIR). It follows the [[InputBoundOverride]] pattern.
  *
  * Contract:
  *   - Without the flag a candidate run keeps the design default of [[CandidateBounds.design]] (256
  *     MiB, 268,435,456 bytes), and its child command is unchanged.
  *   - With the flag, the value replaces `maxWorkDirBytes` and nothing else. No other bound (pairs,
  *     blocks, input, deadline, kill grace) is reachable through it. Only the candidate runner
  *     takes it: the identifier run (J03/J04) has no such override.
  *   - The value is a plain decimal byte count, ASCII digits only (no sign, unit, exponent, space
  *     or radix prefix), from 1 to [[CeilingBytes]] (1 GiB, 1,073,741,824 bytes) inclusive. Zero, a
  *     negative value, a value above the ceiling, a malformed value and a repeated flag are refused
  *     with [[usage]] before any child process, run directory or write.
  *   - The value is the EFFECTIVE bound: the driver's unchanged work-directory checks (the polled
  *     watchdog, the sample after each job, the J06 projection, the final sample plus outcome
  *     bytes, and the last sample) all read `bounds.maxWorkDirBytes`, so they apply exactly it. It
  *     is recorded where the frozen v1 records already carry it: `parameters.maxWorkDirBytes` of
  *     the run manifest, `maxWorkDirBytes` (and `overshootBytes`) of the run outcome, and the
  *     detail of a watchdog breach ("passed maxWorkDirBytes <n>"). The runner child also prints it.
  *   - It combines with `--max-input-bytes`: each flag is validated on its own, and when both are
  *     given both are applied, each to its own bound.
  *
  * The ceiling is the value human order 543 authorizes. It is a run-parameter ceiling for local
  * runs, not an evaluated corpus or cloud value. This object defines no policy and no other bound.
  */
object WorkDirBoundOverride {

  /** The runner flag. */
  val Flag: String = "--max-work-dir-bytes"

  /** The ceiling an override may reach: 1 GiB (human order 543). */
  val CeilingBytes: Long = 1024L * 1024L * 1024L

  /** The one-line usage the refusals carry. */
  val usage: String =
    s"$Flag takes a plain decimal byte count from 1 to $CeilingBytes (1 GiB); without it the " +
      "candidate run keeps its 256 MiB design default"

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

  /** A candidate run's bounds with the override applied to `maxWorkDirBytes` only. */
  def candidate(bounds: CandidateBounds, value: Option[Long]): CandidateBounds =
    value.fold(bounds)(v => bounds.copy(maxWorkDirBytes = v))
}
