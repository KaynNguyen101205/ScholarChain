package scholarchain.hadoop

import java.nio.file.{Files, LinkOption, Path, Paths}
import java.security.MessageDigest
import scala.util.Using
import scala.concurrent.duration.*
import scala.util.control.NonFatal
import scholarchain.domain.{IdHash, RunId, SourceType}

/** One bounded production stage per process. Each invocation uses the supplied actual upstreams
  * and the stage's existing design limits. J01 and J09 have their own public entry points.
  */
object ScaleRawErMain {
  private val b2Sha = "e510bfc4a7a7c2c6205004a31eb308de1f7f0821251ebd78d4a7ae61e1deaf0d"
  private val scoreSha = "447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594"
  private val resolutionSha = "bbf358124370bf629ffae4ecdabb6b20a0a620d2bf2e5b158b16fd555d93f739"
  private val common = Set("run-id", "run-root", "base-commit", "tree-statement", "split-bytes", "reducers")
  private def upstream(prefix: String): Set[String] =
    Set(prefix + "-dir", prefix + "-id", prefix + "-snapshot")
  private val sources = upstream("dblp") ++ upstream("openalex")
  private val config = Set("config", "config-sha256")
  private val options = Map(
    "j02" -> Set("snapshot", "input"),
    "j03-j04" -> (Set("snapshot") ++ sources),
    "j05-j06" -> (Set("snapshot") ++ sources ++ upstream("identifier") ++ config),
    "j10" -> (Set("snapshot", "policy") ++ upstream("candidate") ++ config),
    "j11" -> (Set("policy") ++ config)
  )

  private def absolute(value: String): Path = {
    val path = Paths.get(value)
    require(path.isAbsolute && path.normalize == path, "expected an absolute normalized path")
    path
  }

  private def id(value: String): RunId =
    RunId.parse(value).toOption.getOrElse(throw new IllegalArgumentException("invalid run ID"))

  private def checkedFile(value: String, expected: String, expectedBytes: Option[Long] = None): Path = {
    require(expected.matches("[0-9a-f]{64}"), "invalid input digest")
    val path = absolute(value)
    require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS), "expected a regular mounted input")
    require(expectedBytes.forall(_ == Files.size(path)), "unexpected mounted input size")
    val digest = MessageDigest.getInstance("SHA-256")
    Using.resource(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) { in =>
      val buf = new Array[Byte](65536)
      var n = in.read(buf)
      while (n >= 0) {
        digest.update(buf, 0, n)
        n = in.read(buf)
      }
    }
    require(IdHash.hex(digest.digest()) == expected, "mounted input digest differs")
    path
  }

  private def execute(args: Array[String]): RunOutcome = {
    require(args.nonEmpty && options.contains(args(0)), "expected j02, j03-j04, j05-j06, j10 or j11")
    val stage = args(0)
    val pairs = args.tail.grouped(2).map {
      case Array(name, value) if name.startsWith("--") && value.nonEmpty => name.drop(2) -> value
      case _ => throw new IllegalArgumentException("expected --name value")
    }.toVector
    val v = pairs.toMap
    val capacityKeys = stage match {
      case "j03-j04" => Set("max-input-bytes", "max-work-dir-bytes")
      case "j10" => Set("max-input-bytes", "max-work-dir-bytes", "deadline-seconds")
      case "j05-j06" => Set("max-input-bytes", "max-work-dir-bytes", "deadline-seconds")
      case "j11" => Set("max-prescan-bytes", "max-work-dir-bytes", "deadline-seconds")
      case _ => Set.empty[String]
    }
    val pairKeys = if (stage == "j05-j06") Set("max-pairs-total", "max-pairs-per-task") else Set.empty[String]
    require(v.size == pairs.size && (common ++ options(stage)).subsetOf(v.keySet) &&
      v.keySet.subsetOf(common ++ options(stage) ++ capacityKeys ++ pairKeys),
      "duplicate, missing or unknown option for " + stage)
    val run = id(v("run-id"))
    val root = absolute(v("run-root"))
    val base = v("base-commit")
    val tree = v("tree-statement")
    val split = v("split-bytes").toLong
    val reducers = v("reducers").toInt
    require(split > 0 && reducers > 0, "split-bytes and reducers must be positive")
    def capacity(name: String, default: Long, ceiling: Long): Long = {
      val chosen = v.get(name).map(_.toLong).getOrElse(default)
      require(chosen > 0L && chosen <= ceiling, "capacity outside bounded local envelope: " + name)
      chosen
    }
    def cfg = checkedFile(v("config"), v("config-sha256"))
    def ref(p: String) = (absolute(v(p + "-dir")), id(v(p + "-id")), v(p + "-snapshot"))
    def identRef(role: UpstreamRole, p: String): UpstreamRun = {
      val (dir, rid, snapshot) = ref(p)
      UpstreamRun(role, dir, rid, snapshot)
    }
    def candRef(role: CandidateRole, p: String): CandidateUpstreamRun = {
      val (dir, rid, snapshot) = ref(p)
      CandidateUpstreamRun(role, dir, rid, snapshot)
    }
    stage match {
      case "j02" =>
        val input = checkedFile(v("input"), b2Sha, Some(32761464L))
        SourcePipeline.run(SourceRunParams(input, SourceType.OpenAlex, SourceEvidenceClass.RealApiSample,
          v("snapshot"), run, root, base, tree, split, reducers, SourceBounds.design, "openalex-slice-v1")).outcome
      case "j03-j04" =>
        val inputs = Vector(identRef(UpstreamRole.DblpExtract, "dblp"), identRef(UpstreamRole.SourceNormalize, "openalex"))
        IdentifierPipeline.run(IdentifierRunParams(inputs, v("snapshot"), run, root, base, tree, split,
          reducers, IdentifierBounds.design.copy(
            maxInputBytes = capacity("max-input-bytes", IdentifierBounds.design.maxInputBytes, 1073741824L),
            maxWorkDirBytes = capacity("max-work-dir-bytes", IdentifierBounds.design.maxWorkDirBytes, 2147483648L)))).outcome
      case "j05-j06" =>
        val inputs = Vector(candRef(CandidateRole.DblpExtract, "dblp"),
          candRef(CandidateRole.SourceNormalize, "openalex"), candRef(CandidateRole.Identifier, "identifier"))
        CandidatePipeline.runRawScale(CandidateRunParams(inputs, v("snapshot"), run, root, cfg,
          Map.empty, base, tree, split, reducers, CandidateBounds.design.copy(
            maxInputBytes = capacity("max-input-bytes", CandidateBounds.design.maxInputBytes, 1073741824L),
            maxWorkDirBytes = capacity("max-work-dir-bytes", CandidateBounds.design.maxWorkDirBytes, 13206814720L),
            maxPairsTotal = capacity("max-pairs-total", CandidateBounds.design.maxPairsTotal, 288983L),
            maxPairsPerTask = capacity("max-pairs-per-task", CandidateBounds.design.maxPairsPerTask, 288983L),
            deadline = capacity("deadline-seconds", CandidateBounds.design.deadline.toSeconds, 900L).seconds), "blocking-key-v1")).outcome
      case "j10" =>
        val (dir, rid, snapshot) = ref("candidate")
        DecisionPipeline.run(DecisionRunParams(DecisionCandidateRun(dir, rid, snapshot), v("snapshot"),
          run, root, checkedFile(v("policy"), scoreSha), cfg, base, tree, split, reducers, DecisionRunBounds.design.copy(
            maxInputBytes = capacity("max-input-bytes", DecisionRunBounds.design.maxInputBytes, 1073741824L),
            maxWorkDirBytes = capacity("max-work-dir-bytes", DecisionRunBounds.design.maxWorkDirBytes, 2147483648L),
            deadline = capacity("deadline-seconds", DecisionRunBounds.design.deadline.toSeconds, 900L).seconds))).outcome
      case "j11" =>
        val policy = checkedFile(v("policy"), resolutionSha)
        require(ResolutionAcceptance.ProductionV2.accepts("sha256:" + resolutionSha),
          "the production source has no acceptance entry for these v2 policy bytes")
        ResolutionPipeline.runRawScale(ResolutionRunParams(cfg, policy, run, root, base, tree,
          split, reducers, ResolutionRunBounds.design.copy(
            maxPrescanBytes = capacity("max-prescan-bytes", ResolutionRunBounds.design.maxPrescanBytes, 2147483648L),
            maxWorkDirBytes = capacity("max-work-dir-bytes", ResolutionRunBounds.design.maxWorkDirBytes, 2147483648L),
            deadline = capacity("deadline-seconds", ResolutionRunBounds.design.deadline.toSeconds, 900L).seconds))).outcome
    }
  }

  def main(args: Array[String]): Unit = {
    val code = try {
      val outcome = execute(args)
      println("outcome=" + outcome.wire)
      outcome.exitCode
    } catch {
      case e: IllegalArgumentException =>
        System.err.println("Scale input refused: " + e.getMessage)
        RunOutcome.Refused.exitCode
      case NonFatal(e) =>
        System.err.println("Scale operation failed: " + e.getClass.getSimpleName)
        RunOutcome.Failed.exitCode
    }
    System.exit(code)
  }
}
