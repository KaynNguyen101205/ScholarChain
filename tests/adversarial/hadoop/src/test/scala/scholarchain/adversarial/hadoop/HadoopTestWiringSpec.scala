package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop.spike.{LocalJobSpike, SpikeTokenMapper}

import AdversarialHadoopSupport._

// Proves that this tree reaches the hadoop project's Test configuration. A run of this suite is
// itself the discovery evidence; sbt's own listing is reported beside it.
class HadoopTestWiringSpec extends AnyFunSuite {

  private val treeRelative = "tests/adversarial/hadoop/src/test/scala"
  private val packagePath = "scholarchain/adversarial/hadoop"
  private val sourceTree: Path = repositoryRoot.resolve(treeRelative).resolve(packagePath)
  private val thisSource: Path = sourceTree.resolve("HadoopTestWiringSpec.scala")

  private def locationOf(c: Class[?]): Path =
    Paths.get(c.getProtectionDomain.getCodeSource.getLocation.toURI)

  private lazy val testClasses: Path = locationOf(getClass)

  private def regularFiles(directory: Path): Vector[Path] = {
    val walk = Files.walk(directory)
    try walk.iterator.asScala.filter(Files.isRegularFile(_)).toVector
    finally walk.close()
  }

  test("this source file exists in tests/adversarial/hadoop and declares this class") {
    assert(Files.isRegularFile(thisSource), thisSource)
    assert(fileText(thisSource).contains("class HadoopTestWiringSpec extends AnyFunSuite"))
  }

  test("this class was loaded from the hadoop project's Test output") {
    assertResult("test-classes")(testClasses.getFileName.toString)
    assert(testClasses.startsWith(hadoopTarget), testClasses)
    assert(Files.isRegularFile(testClasses.resolve(s"$packagePath/HadoopTestWiringSpec.class")))
  }

  test("this class shares its Test output with the module's own spike classes") {
    assertResult(locationOf(classOf[SpikeTokenMapper]))(testClasses)
  }

  test("the compiled TASTy of every class here names a source under tests/adversarial/hadoop") {
    val tastyFiles =
      regularFiles(testClasses.resolve(packagePath)).filter(_.toString.endsWith(".tasty"))
    assert(tastyFiles.exists(_.getFileName.toString == "HadoopTestWiringSpec.tasty"))
    val marker = s"$treeRelative/$packagePath/".getBytes(StandardCharsets.ISO_8859_1)
    val markerText = new String(marker, StandardCharsets.ISO_8859_1)
    val elsewhere = tastyFiles.filterNot { file =>
      new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(markerText)
    }
    assertResult(Vector.empty)(elsewhere)
  }

  test("every source file in this tree has a compiled class beside the others") {
    val sourceNames = regularFiles(sourceTree).map(_.getFileName.toString.stripSuffix(".scala"))
    val tastyNames =
      regularFiles(testClasses.resolve(packagePath)).map(_.getFileName.toString).toSet
    val named = Vector(
      "AdversarialHadoopSupport" -> "AdversarialHadoopSupport.tasty",
      "AdversarialMappers" -> "ThrowingMapper.tasty",
      "SpikeResultSpec" -> "SpikeResultSpec.tasty",
      "IndependentJobSpec" -> "IndependentJobSpec.tasty",
      "HadoopTestWiringSpec" -> "HadoopTestWiringSpec.tasty",
      "SpikeFailurePathSpec" -> "SpikeFailurePathSpec.tasty",
      "SpikeRefusalSpec" -> "SpikeRefusalSpec.tasty",
      "SpikeScratchContainmentSpec" -> "SpikeScratchContainmentSpec.tasty",
      "DblpAdversarialSupport" -> "DblpAdversarialSupport.tasty",
      "AdversarialPipelineClasses" -> "DiagnosingDblpInputFormat.tasty",
      "AdversarialPipelineChild" -> "AdversarialPipelineChild.tasty",
      "DblpFramingAdversarialSpec" -> "DblpFramingAdversarialSpec.tasty",
      "DblpEntityAdversarialSpec" -> "DblpEntityAdversarialSpec.tasty",
      "DblpGzipAdversarialSpec" -> "DblpGzipAdversarialSpec.tasty",
      "DblpFieldRulesAdversarialSpec" -> "DblpFieldRulesAdversarialSpec.tasty",
      "DblpPairTeamAdversarialSpec" -> "DblpPairTeamAdversarialSpec.tasty",
      "DblpPublicationAdversarialSpec" -> "DblpPublicationAdversarialSpec.tasty",
      "DblpOutcomeAdversarialSpec" -> "DblpOutcomeAdversarialSpec.tasty",
      "DblpProcessAdversarialSpec" -> "DblpProcessAdversarialSpec.tasty",
      "DblpRepeatabilityAdversarialSpec" -> "DblpRepeatabilityAdversarialSpec.tasty",
      "DblpScratchContainmentAdversarialSpec" -> "DblpScratchContainmentAdversarialSpec.tasty",
      "DblpTrackedInputsAdversarialSpec" -> "DblpTrackedInputsAdversarialSpec.tasty",
      "DblpFinalizationBreachAdversarialSpec" -> "DblpFinalizationBreachAdversarialSpec.tasty",
      "DblpManifestSchemaAdversarialSpec" -> "DblpManifestSchemaAdversarialSpec.tasty",
      "DblpPostCommitFailureAdversarialSpec" -> "DblpPostCommitFailureAdversarialSpec.tasty",
      "SourceAdversarialSupport" -> "SourceAdversarialSupport.tasty",
      "SourceDemoAdversarialSpec" -> "SourceDemoAdversarialSpec.tasty",
      "SourceLineAdversarialSpec" -> "SourceLineAdversarialSpec.tasty",
      "SourceBoundsAdversarialSpec" -> "SourceBoundsAdversarialSpec.tasty",
      "SourceFieldAdversarialSpec" -> "SourceFieldAdversarialSpec.tasty",
      "SourcePublicationAdversarialSpec" -> "SourcePublicationAdversarialSpec.tasty",
      "SourceWithdrawalAdversarialSpec" -> "SourceWithdrawalAdversarialSpec.tasty",
      "SourceTallyAdversarialSpec" -> "SourceTallyAdversarialSpec.tasty",
      "IdentifierAdversarialSupport" -> "IdentifierAdversarialSupport.tasty",
      "IdentifierSyntheticAdversarialSpec" -> "IdentifierSyntheticAdversarialSpec.tasty",
      "IdentifierDemoAdversarialSpec" -> "IdentifierDemoAdversarialSpec.tasty",
      "IdentifierBoundsAdversarialSpec" -> "IdentifierBoundsAdversarialSpec.tasty",
      "IdentifierDeterminismAdversarialSpec" -> "IdentifierDeterminismAdversarialSpec.tasty",
      "IdentifierIntegrityAdversarialSpec" -> "IdentifierIntegrityAdversarialSpec.tasty",
      "IdentifierUpstreamAdversarialSpec" -> "IdentifierUpstreamAdversarialSpec.tasty",
      "IdentifierGateAdversarialSpec" -> "IdentifierGateAdversarialSpec.tasty",
      "CandidateAdversarialSupport" -> "CandidateAdversarialSupport.tasty",
      "CandidateAdversarialFixtures" -> "CandidateAdversarialFixtures.tasty",
      "CandidateExpectationAdversarialSpec" -> "CandidateExpectationAdversarialSpec.tasty",
      "CandidateCapAdversarialSpec" -> "CandidateCapAdversarialSpec.tasty",
      "CandidateLinksAdversarialSpec" -> "CandidateLinksAdversarialSpec.tasty",
      "CandidateConfigAdversarialSpec" -> "CandidateConfigAdversarialSpec.tasty",
      "CandidateUpstreamAdversarialSpec" -> "CandidateUpstreamAdversarialSpec.tasty",
      "CandidateGateAdversarialSpec" -> "CandidateGateAdversarialSpec.tasty",
      "CandidateDeviationAdversarialSpec" -> "CandidateDeviationAdversarialSpec.tasty",
      "CandidateBoundsAdversarialSpec" -> "CandidateBoundsAdversarialSpec.tasty",
      "DblpTypeCoverageAdversarialSpec" -> "DblpTypeCoverageAdversarialSpec.tasty",
      "LabelPrescanAdversarialSpec" -> "LabelPrescanAdversarialSpec.tasty",
      "CrossrefAdversarialSupport" -> "CrossrefAdversarialSupport.tasty",
      "CrossrefDemoAdversarialSpec" -> "CrossrefDemoAdversarialSpec.tasty",
      "CrossrefObservedAdversarialSpec" -> "CrossrefObservedAdversarialSpec.tasty",
      "CrossrefFieldAdversarialSpec" -> "CrossrefFieldAdversarialSpec.tasty",
      "CrossrefRunAdversarialSpec" -> "CrossrefRunAdversarialSpec.tasty",
      "CrossrefEnrichmentAdversarialSpec" -> "CrossrefEnrichmentAdversarialSpec.tasty",
      "EnrichmentCandidateRefusalAdversarialSpec" ->
        "EnrichmentCandidateRefusalAdversarialSpec.tasty",
      "VanishingEntryWalkMechanismSpec" -> "VanishingEntryWalkMechanismSpec.tasty",
      "VanishTolerance" -> "VanishTolerance.tasty",
      "VanishToleranceSpec" -> "VanishToleranceSpec.tasty",
      "GraphExportIndependentOracle" -> "GraphExportIndependentOracle.tasty",
      "GraphExportAdversarialSupport" -> "GraphExportAdversarialSupport.tasty",
      "GraphExportFixtureParitySpec" -> "GraphExportFixtureParitySpec.tasty",
      "GraphExportMaskedDeterminismAdversarialSpec" ->
        "GraphExportMaskedDeterminismAdversarialSpec.tasty",
      "GraphCandidateExportAdversarialSpec" -> "GraphCandidateExportAdversarialSpec.tasty",
      "OrcidClaimExpectationAdversarialSpec" -> "OrcidClaimExpectationAdversarialSpec.tasty",
      // 4K-J34-TE-2: ORCID in J03/J04 and the coverage table.
      "OrcidIdentifierAdversarialSupport" -> "OrcidIdentifierAdversarialSupport.tasty",
      "OrcidIdentifierRealAdversarialSpec" -> "OrcidRealUpstreams.tasty",
      "OrcidIdentifierSyntheticAdversarialSpec" -> "OrcidIdentifierSyntheticAdversarialSpec.tasty",
      "OrcidIdentifierGateAdversarialSpec" -> "OrcidIdentifierGateAdversarialSpec.tasty",
      "OrcidDownstreamBoundaryAdversarialSpec" -> "OrcidDownstreamBoundaryAdversarialSpec.tasty",
      "OrcidCoverageAdversarialSpec" -> "OrcidCoverageAdversarialSpec.tasty",
      // 4C-TE-1: no global mutable state in hadoop and core main classes.
      "SharedStateChecker" -> "SharedStateChecker.tasty",
      "NoSharedStateFixtures" -> "NoSharedStateFixtures.tasty",
      "NoSharedMutableStateAdversarialSpec" -> "NoSharedMutableStateAdversarialSpec.tasty",
      // 5A-TE-RX3 (record 812): threat model R-X3, poisoned records and fabrications.
      "ThreatPoisonedRecordAdversarialSpec" -> "ThreatPoisonedRecordAdversarialSpec.tasty",
      "ThreatFabricationAdversarialSpec" -> "ThreatFabricationAdversarialSpec.tasty",
      // P11-P1-T1: Phase 11 local preparation slice.
      "P11GraphFixtureAdversarialSpec" -> "P11GraphFixtureAdversarialSpec.tasty",
      "P11IdentityAdversarialSpec" -> "P11IdentityAdversarialSpec.tasty"
    )
    assertResult(named.map(_._1).toSet)(sourceNames.toSet)
    assertResult(Vector.empty)(named.filterNot { case (_, tasty) => tastyNames(tasty) })
  }

  test("the sources are discovered once: this package has no copy under modules/hadoop/src") {
    val moduleSources = repositoryRoot.resolve("modules/hadoop/src")
    assertResult(Vector.empty)(
      regularFiles(moduleSources).filter(_.toString.contains("scholarchain/adversarial"))
    )
  }

  test("no adversarial class reaches the hadoop project's main output") {
    val mainClasses = testClasses.resolveSibling("classes")
    assert(!Files.exists(mainClasses.resolve("scholarchain/adversarial")))
  }

  test("the target derived here equals the one the spike derives") {
    assertResult(hadoopTarget)(LocalJobSpike.targetRoot)
  }
}
