package scholarchain.contracts

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, CandidateFeatures, FeatureSpec}
import scholarchain.domain._

import CandidateCorpus._
import ContractSupport._

// Build variant: contractTests, Scala 3, against `core` only (never core212).
//
// Work order 5A-TE-PROMOTE-2 (record 716) item F3: the contracts-local MatchCandidate builder of
// MatchScoringIndependentDecisionSpec. It replaces core's module-local MatchingFixtures (owner
// domain-engineer; record 715 F3), so contractTests uses only the public core API here. The base
// pairs are the CF s9 worked example of contracts/candidate-vectors.independent.json (corpus
// "features"), built through CandidateCorpus.side and MatchCandidate.fromSides. The given feature
// values replace the computed ones through CandidateFeature.create and MatchCandidate.create.
// Every catalog entry must be given, and no other name: there is no default and no completion of
// an exact-ID flag pair.
object ScoringCandidates {

  type F = (FeatureStatus, Option[Long])

  private lazy val fc: Corpus = {
    val doc = ujson.read(resourceText("contracts/candidate-vectors.independent.json"))
    corpus(doc("corpora").arr.find(_("name").str == "features").get)
  }

  private def workAt(rec: String): Work = fc.works.find(_.source.recordId == rec).get

  private def mentionAt(w: Work, p: Int): String = w.authors.find(_.position == p).get.mentionId

  private def sideOf(kind: String, id: String): CandidateSide =
    right(CandidateCorpus.side(fc, Vector(), kind, id), s"$kind $id")

  private def pair(
      kind: SourceSubjectKind,
      a: CandidateSide,
      b: CandidateSide,
      family: BlockingFamily,
      key: String
  ): MatchCandidate = {
    val block = right(StableIds.candidateBlockId(BlockingPolicy.Version, kind, family, 0, key))
    right(MatchCandidate.fromSides(a, b, Vector(block), 32, producer, CandidateCorpus.run))
  }

  private lazy val wD = workAt("conf/synthetic/Survey2019")
  private lazy val wO = workAt("W9100000001")

  lazy val workBase: MatchCandidate = pair(
    SourceSubjectKind.Work,
    sideOf("WORK", wD.workId),
    sideOf("WORK", wO.workId),
    BlockingFamily.W1,
    "W1|a survey of graph databases"
  )

  lazy val mentionBase: MatchCandidate = pair(
    SourceSubjectKind.Mention,
    sideOf("MENTION", mentionAt(wD, 0)),
    sideOf("MENTION", mentionAt(wO, 1)),
    BlockingFamily.R1,
    "R1|muller|j"
  )

  /** `base` with exactly the given candidate-features-v1 values, in catalog order. */
  def withFeatures(base: MatchCandidate, values: Map[String, F]): MatchCandidate = {
    val catalog: Vector[FeatureSpec] =
      if (base.subjectKind == SourceSubjectKind.Work) CandidateFeatures.workCatalog
      else CandidateFeatures.mentionCatalog
    val names = catalog.map(_.name)
    if (names.toSet != values.keySet)
      throw new AssertionError(
        base.subjectKind.wire + " features differ from the catalog: missing " +
          names.filterNot(values.contains) + ", unknown " + values.keySet.diff(names.toSet)
      )
    val features = catalog.map { spec =>
      val (s, v) = values(spec.name)
      right(CandidateFeature.create(spec.name, s, v), spec.name)
    }
    right(
      MatchCandidate.create(
        base.candidateId,
        base.subjectKind,
        base.leftId,
        base.rightId,
        base.left,
        base.right,
        base.blockCount,
        base.blockDigest,
        base.blockIds,
        base.exactGroupIds,
        base.exactConflictIds,
        features,
        base.blockingPolicyVersion,
        base.featureSetVersion,
        base.provenance
      )
    )
  }

  def work(values: Map[String, F]): MatchCandidate = withFeatures(workBase, values)

  def mention(values: Map[String, F]): MatchCandidate = withFeatures(mentionBase, values)
}
