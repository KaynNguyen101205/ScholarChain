package scholarchain.hadoop

import org.apache.hadoop.conf.Configuration

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, CandidateFeatures}
import scholarchain.domain.{CandidateContracts, SourceSubjectKind}

// The blocking label of a candidate run (work order 5A-HE-1, `blocking-key-v2` sections 3, 8, 10 and
// 16 H1 to H4). A run carries exactly one blocking label, chosen by the run parameter
// `CandidateRunParams.blockingPolicyVersion`; `blocking-key-v1` is the default, so every committed
// reproduction command keeps its meaning. Everything a run iterates over (families per kind,
// counter catalogs, the level-0 invariant) and everything it binds (the feature label, the side
// codec, the OpenAlex pin) is derived here from that one label, never from a global list.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH. A `blocking-key-v2` key, block or feature
// is never evidence of identity, and its absence is never evidence of non-identity (BK2 section
// 13).

/** One supported blocking label and what it binds. Built only by [[CandidateLabel.parse]], which
  * refuses an unsupported label, so a value of this type never stands for zero families: the
  * per-kind lists come from core `BlockingFamily.forKind(label, kind)`, whose None is a refusal.
  *
  * @param blocking
  *   `blocking-key-v1` or `blocking-key-v2`.
  * @param features
  *   the one feature label paired with it (`candidate-features-v2` section 10).
  * @param openAlexPin
  *   the one OpenAlex upstream label a run under this label accepts (BK2 section 10, PC-23).
  * @param mentionFamilies
  *   the MENTION families of the label, in its order.
  * @param workFamilies
  *   the WORK families of the label, in its order.
  */
final case class CandidateLabel private (
    blocking: String,
    features: String,
    openAlexPin: String,
    mentionFamilies: Vector[BlockingFamily],
    workFamilies: Vector[BlockingFamily]
) {

  /** True for `blocking-key-v2`: the run reads venues and institution associations (H3). */
  def isV2: Boolean = blocking == BlockingPolicy.VersionV2

  /** Every family of the label, in the label's order (`BlockingFamily.forLabel`). */
  def families: Vector[BlockingFamily] = BlockingFamily.forLabel(blocking).get

  /** The families of one subject kind, in the label's order. Empty for a kind with no family. */
  def familiesOf(kind: SourceSubjectKind): Vector[BlockingFamily] =
    if (kind == SourceSubjectKind.Mention) mentionFamilies
    else if (kind == SourceSubjectKind.Work) workFamilies
    else Vector.empty

  /** True when `family` is a family of this label. */
  def has(family: BlockingFamily): Boolean = families.contains(family)

  /** What the blocking label is bound to (core `BlockingPolicy.bindingFor`). */
  def blockingBinding: Vector[(String, String)] = BlockingPolicy.bindingFor(blocking).get

  /** What the feature label is bound to (core `CandidateFeatures.bindingFor`). */
  def featureBinding: Vector[(String, String)] = CandidateFeatures.bindingFor(features).get

  /** The internal side schema versions of the label: `candidate-side-v1` or `candidate-side-v2`. */
  def internalSideSchemas: Vector[String] =
    if (isV2) CandidateContracts.internalV2SchemaVersions
    else CandidateContracts.internalSchemaVersions
}

object CandidateLabel {

  /** `blocking-key-v1`: the default of every candidate run. */
  val V1: CandidateLabel = parse(BlockingPolicy.Version).get

  /** `blocking-key-v2` (ACCEPTED by human order phase-5a/68). */
  val V2: CandidateLabel = parse(BlockingPolicy.VersionV2).get

  /** The supported labels, oldest first. */
  def supported: Vector[CandidateLabel] = Vector(V1, V2)

  /** The label `blocking`, or None when core does not support it: an unknown label, a label with
    * leading or trailing space, another case, empty or null. None is a refusal, never "no
    * families". A label with no OpenAlex pin ([[openAlexPinOf]] None) is refused too.
    */
  def parse(blocking: String): Option[CandidateLabel] =
    for {
      _ <- Option(blocking).filter(BlockingPolicy.supported.contains)
      features <- CandidateFeatures.labelPairs.collectFirst { case (b, f) if b == blocking => f }
      binding <- BlockingPolicy.bindingFor(blocking)
      pin <- openAlexPinOf(blocking, binding)
      mention <- BlockingFamily.forKind(blocking, SourceSubjectKind.Mention)
      work <- BlockingFamily.forKind(blocking, SourceSubjectKind.Work)
      if mention.nonEmpty && work.nonEmpty
    } yield CandidateLabel(blocking, features, pin, mention, work)

  /** The one OpenAlex upstream label a blocking label accepts (BK2 section 10, PC-23):
    * `blocking-key-v1` maps explicitly to `openalex-slice-v1` (4C-HE-1; its binding has no
    * `openalex-slice` entry), and any other label to the `openalex-slice` entry of its binding.
    * None, a refusal, for any other label whose binding lacks that entry: a future label never
    * falls back to `openalex-slice-v1` (consult 5A-ER-C4 NIT 6).
    */
  private[hadoop] def openAlexPinOf(
      blocking: String,
      binding: Vector[(String, String)]
  ): Option[String] =
    if (blocking == BlockingPolicy.Version) Some(OpenAlexWorkAssembly.CandidatePolicyVersion)
    else binding.collectFirst { case ("openalex-slice", pin) => pin }

  /** The label a task of this run reads from its job configuration. A missing or unsupported label
    * is an IllegalStateException: the driver refuses such a run before any job exists, so a task
    * never reaches it.
    */
  def fromConf(conf: Configuration): CandidateLabel = {
    val text = CandidateJobKeys.string(conf, CandidateJobKeys.BlockingPolicyVersion)
    parse(text).getOrElse(
      throw new IllegalStateException("the run's blocking label is not supported: " + text)
    )
  }
}
