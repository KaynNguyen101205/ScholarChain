package scholarchain.rag.embedding

// LOCAL PREPARATION P8-L1: not an accepted integration contract.
//
// The local entry point. It renders the frozen synthetic fixture, embeds it with the fake provider
// of a named model configuration and drives storage's local ingestion, or runs one fake-contract
// query. It makes no AWS, network, LLM or provider call. Usage and the exit mapping are documented
// in modules/rag/EMBEDDING-RAG-LOCAL.md.

import java.io.PrintStream
import java.nio.file.{Path, Paths}

import scala.util.control.NonFatal

import scholarchain.domain.RunId
import scholarchain.storage.embedding.{
  EmbeddingIngestion,
  ExitCodes,
  IngestionReport,
  LocalGenerationStore,
  LocalVectorQuery,
  LogicalIndex,
  QueryHit
}

object LocalEmbeddingMain {

  val SummarySchema: String = "p8l1-rag-entry-summary-v1"
  val BeginMarker: String = "P8L1-SUMMARY-BEGIN"
  val EndMarker: String = "P8L1-SUMMARY-END"

  /** Query exit code for a provider failure while embedding the query text. */
  val QueryProviderFailure: Int = ExitCodes.CompletedWithRejections

  /** Query exit code when hits were printed but the semantic context is incomplete: at least one
    * hit was dropped by integrity verification, or no context could be built within its bounds.
    */
  val QueryContextIncomplete: Int = ExitCodes.CompletedWithRejections

  /** Uncaught exception: storage reserves 1 for it. */
  val UncaughtException: Int = 1

  val Usage: String =
    """usage:
      |  LocalEmbeddingMain ingest --state-dir <dir> --run-id <run-id> --config <A|C|D> --fixture p8-l1-fixture-v1 [--provider fake]
      |  LocalEmbeddingMain query --state-dir <dir> --index <logical index> --config <A|C|D> --fixture-unit <1..6> --top-k <1..100> [--fixture p8-l1-fixture-v1] [--provider fake]""".stripMargin

  /** Runs the command, prints the summary and `exitCode=<n>`, and exits the JVM with `n` when it is
    * not 0. Tests call [[run]] instead, which never exits.
    */
  def main(args: Array[String]): Unit = {
    val code =
      try run(args.toVector, System.out)
      catch {
        case NonFatal(e) =>
          System.out.println("error=uncaught " + e.getClass.getName)
          System.out.println("exitCode=" + UncaughtException)
          UncaughtException
      }
    System.out.flush()
    if (code != 0) System.exit(code)
  }

  /** Runs one command and returns its exit code. Never exits the JVM. */
  def run(args: Vector[String], out: PrintStream): Int =
    args match {
      case "ingest" +: rest => withFlags("ingest", rest, out)(ingest(_, out))
      case "query" +: rest  => withFlags("query", rest, out)(query(_, out))
      case _                => usage(out, "none", "the first argument must be ingest or query")
    }

  // ---- arguments --------------------------------------------------------------------------------

  private def usage(out: PrintStream, command: String, problem: String): Int = {
    out.println(Usage)
    refusedSummary(command, Refused("usage", problem), out)
  }

  private def withFlags(command: String, rest: Vector[String], out: PrintStream)(
      body: Map[String, String] => Int
  ): Int = {
    def loop(xs: Vector[String], acc: Map[String, String]): Either[String, Map[String, String]] =
      xs match {
        case k +: v +: tail if k.startsWith("--") && !v.startsWith("--") =>
          if (acc.contains(k)) Left(k + " is given twice") else loop(tail, acc + (k -> v))
        case k +: _ => Left("unexpected argument " + k)
        case _      => Right(acc)
      }
    loop(rest, Map.empty) match {
      case Left(p)      => usage(out, command, p)
      case Right(flags) => body(flags)
    }
  }

  private final case class Refused(code: String, detail: String)

  private def need(flags: Map[String, String], allowed: Set[String], required: Vector[String]) = {
    val unknown = flags.keys.toVector.filterNot(allowed.contains).sorted
    val missing = required.filterNot(flags.contains)
    if (unknown.nonEmpty) Left(Refused("usage", "unknown flag " + unknown.head))
    else if (missing.nonEmpty) Left(Refused("usage", "missing flag " + missing.head))
    else Right(())
  }

  private def configOf(flags: Map[String, String]) =
    ModelConfigurations
      .named(flags("--config"))
      .toRight(Refused("usage", "--config must be one of A, C, D"))

  private def fixtureOf(flags: Map[String, String]) = {
    val id = flags.getOrElse("--fixture", FixtureV1.FixtureId)
    if (!FixtureV1.known.contains(id)) Left(Refused("usage", "unknown fixture " + id))
    else FixtureV1.load().left.map(p => Refused("fixture-invalid", p.mkString("; ")))
  }

  /** Loads the provider configuration example and selects the requested provider (default `fake`).
    * Anything other than fake is refused without any network access.
    */
  private def providerOf(flags: Map[String, String]) =
    ProviderConfig
      .loadExample()
      .left
      .map(p => Refused("provider-config-invalid", p.mkString("; ")))
      .flatMap(set =>
        ProviderConfig
          .select(set, flags.get("--provider"))
          .left
          .map(r => Refused(r.code, r.toString))
      )

  private def stateDirOf(flags: Map[String, String]): Either[Refused, Path] =
    try Right(Paths.get(flags("--state-dir")))
    catch { case NonFatal(_) => Left(Refused("usage", "--state-dir is not a valid path")) }

  private def refusedSummary(command: String, r: Refused, out: PrintStream): Int = {
    val o = header(command)
    o("refusal") = ujson.Obj("code" -> r.code, "detail" -> r.detail)
    o("exitCode") = ExitCodes.Refused
    print(o, out, ExitCodes.Refused)
  }

  private def header(command: String): ujson.Obj = ujson.Obj(
    "summarySchema" -> SummarySchema,
    "label" -> RagLocalPreparation.Statement,
    "evidenceLabel" -> RagLocalPreparation.FakeEvidenceLabel,
    "command" -> command
  )

  private def print(o: ujson.Obj, out: PrintStream, code: Int): Int = {
    out.println(BeginMarker)
    out.println(ujson.write(o, indent = 2))
    out.println(EndMarker)
    out.println("exitCode=" + code)
    code
  }

  // ---- ingest -----------------------------------------------------------------------------------

  private def ingest(flags: Map[String, String], out: PrintStream): Int = {
    val prepared = for {
      _ <- need(
        flags,
        Set("--state-dir", "--run-id", "--config", "--fixture", "--provider"),
        Vector("--state-dir", "--run-id", "--config", "--fixture")
      )
      stateDir <- stateDirOf(flags)
      runId <- RunId
        .parse(flags("--run-id"))
        .left
        .map(_ => Refused("usage", "--run-id must be run- followed by 32 lowercase hex"))
      config <- configOf(flags)
      _ <- providerOf(flags)
      fixture <- fixtureOf(flags)
      units <- FixtureV1
        .workUnits(fixture, runId)
        .left
        .map(p => Refused("fixture-invalid", p.mkString("; ")))
      providers = config.providers()
      _ <- policyCheck(units, providers)
    } yield (stateDir, runId, config, fixture, units, providers)

    prepared match {
      case Left(r) => refusedSummary("ingest", r, out)
      case Right((stateDir, runId, config, fixture, units, providers)) =>
        val result = new EmbeddingIngestion(stateDir).run(
          runId,
          units.map(_.workUnit),
          providers.map { case (i, p) => i -> p }
        )
        val o = header("ingest")
        o("runId") = runId.value
        o("config") = config.name
        // Derived from the configuration that drives this ingestion, never from the example's
        // `fake` entry (which lists configuration A only).
        o("provider") = providersOf(config)
        o("fixture") = ujson.Obj("id" -> fixture.fixtureId, "sha256" -> fixture.sha256)
        o("stateDir") = stateDir.toString
        o("fingerprints") = fingerprintsJson(config)
        o("units") = ujson.Arr.from(units.map { u =>
          ujson.Obj(
            "unit" -> u.unitNumber,
            "logicalIndex" -> u.workUnit.logicalIndex.name,
            "documentType" -> u.workUnit.documentType,
            "logicalDocumentId" -> u.workUnit.logicalDocumentId,
            "chunkOrdinal" -> u.workUnit.chunkOrdinal,
            "contentRevision" -> u.workUnit.contentRevision,
            "vectorKey" -> u.workUnit.vectorKey.fold(_ => ujson.Null, ujson.Str(_))
          )
        })
        o("providerCalls") = ujson.Arr.from(LogicalIndex.all.map { i =>
          ujson.Obj(
            "logicalIndex" -> i.name,
            "embedCalls" -> providers(i).callCount,
            "textsSent" -> providers(i).textCount
          )
        })
        val code = result match {
          case Left(refusal) =>
            o("refusal") = ujson.Obj("code" -> refusal.code, "detail" -> refusal.detail)
            refusal.exitCode
          case Right(report) =>
            o("report") = report.toJson
            report.exitCode
        }
        o("state") = stateJson(stateDir)
        o("exitCode") = code
        result.foreach(r => out.println("overall: " + countsLine(r)))
        print(o, out, code)
    }
  }

  private def countsLine(r: IngestionReport): String =
    r.overall.asPairs.map { case (k, v) => k + "=" + v }.mkString(" ")

  /** Every unit's render and chunk policy versions must equal its provider's fingerprint's. */
  private def policyCheck(
      units: Vector[FixtureWorkUnit],
      providers: Map[LogicalIndex, FakeEmbeddingProvider]
  ): Either[Refused, Unit] = {
    val bad = units.filter { u =>
      val fp = providers(u.workUnit.logicalIndex).fingerprint
      fp.renderPolicyVersion != u.workUnit.renderPolicyVersion ||
      fp.chunkPolicyVersion != u.workUnit.chunkPolicyVersion
    }
    if (bad.isEmpty) Right(())
    else Left(Refused("policy-mismatch", "unit " + bad.head.unitNumber + " policy differs"))
  }

  /** The distinct providers of the configuration's fingerprints, in index order, joined by commas.
    */
  private[embedding] def providersOf(config: ModelConfiguration): String =
    LogicalIndex.all.map(i => config.fingerprint(i).provider).distinct.mkString(",")

  private def fingerprintsJson(config: ModelConfiguration): ujson.Arr =
    ujson.Arr.from(LogicalIndex.all.map { i =>
      val fp = config.fingerprint(i)
      ujson.Obj(
        "logicalIndex" -> i.name,
        "fingerprintId" -> fp.id,
        "provider" -> fp.provider,
        "modelId" -> fp.modelId,
        "modelVersion" -> fp.modelVersion,
        "dimension" -> fp.dimension,
        "distanceMetric" -> fp.distanceMetric.wire,
        "normalization" -> fp.normalization,
        "inputType" -> fp.inputType,
        "renderPolicyVersion" -> fp.renderPolicyVersion,
        "chunkPolicyVersion" -> fp.chunkPolicyVersion,
        "fault" -> config.models(i).fault.wire
      )
    })

  /** Selected generation, generations on disk and the live set of every index. */
  private[embedding] def stateJson(stateDir: Path): ujson.Obj = {
    val store = new LocalGenerationStore(stateDir)
    val indexes = LogicalIndex.all.map { i =>
      val selected = store.selected(i)
      val generations = store.generations(i).sortBy(_.id.fingerprintId)
      val live =
        selected.map(s => store.live(s.generationId)).map(_.entries).getOrElse(Vector.empty)
      ujson.Obj(
        "logicalIndex" -> i.name,
        "selectedGeneration" -> selected.fold[ujson.Value](ujson.Null)(s =>
          ujson.Str(s.generationId.value)
        ),
        "selectedByRunId" -> selected.fold[ujson.Value](ujson.Null)(s =>
          ujson.Str(s.selectedByRunId)
        ),
        "generations" -> ujson.Arr.from(generations.map { g =>
          ujson.Obj(
            "generationId" -> g.id.value,
            "modelId" -> g.fingerprint.modelId,
            "createdByRunId" -> g.createdByRunId,
            "selectable" -> g.selectable
          )
        }),
        "live" -> ujson.Arr.from(live.sortBy(_.vectorKey).map { e =>
          ujson.Obj(
            "vectorKey" -> e.vectorKey,
            "logicalDocumentId" -> e.chunk.logicalDocumentId,
            "chunkOrdinal" -> e.chunk.ordinal,
            "contentRevision" -> e.contentRevision
          )
        })
      )
    }
    val total = LogicalIndex.all.map(i => store.generations(i).size).sum
    ujson.Obj("generationsOnDisk" -> total, "indexes" -> ujson.Arr.from(indexes))
  }

  // ---- query ------------------------------------------------------------------------------------

  private def query(flags: Map[String, String], out: PrintStream): Int = {
    val prepared = for {
      _ <- need(
        flags,
        Set(
          "--state-dir",
          "--index",
          "--config",
          "--fixture-unit",
          "--top-k",
          "--fixture",
          "--provider"
        ),
        Vector("--state-dir", "--index", "--config", "--fixture-unit", "--top-k")
      )
      stateDir <- stateDirOf(flags)
      index <- LogicalIndex
        .fromName(flags("--index"))
        .toRight(Refused("usage", "--index must be a logical index name"))
      config <- configOf(flags)
      _ <- providerOf(flags)
      unitNumber <- flags("--fixture-unit").toIntOption.toRight(
        Refused("usage", "--fixture-unit must be an integer")
      )
      topK <- flags("--top-k").toIntOption.toRight(Refused("usage", "--top-k must be an integer"))
      fixture <- fixtureOf(flags)
      fixtureUnit <- fixture.units
        .find(_.number == unitNumber)
        .toRight(Refused("usage", "--fixture-unit must be 1.." + fixture.units.size))
      doc <- RenderV1
        .render(fixtureUnit.input)
        .left
        .map(p => Refused("fixture-invalid", p.mkString("; ")))
      chunks <- ChunkV1.split(doc.text).left.map(p => Refused("fixture-invalid", p))
    } yield (stateDir, index, config, fixture, fixtureUnit, doc, chunks.head, topK)

    prepared match {
      case Left(r) => refusedSummary("query", r, out)
      case Right((stateDir, index, config, fixture, fixtureUnit, doc, chunk, topK)) =>
        val provider = config.provider(index)
        val o = header("query")
        o("config") = config.name
        o("fixture") = ujson.Obj("id" -> fixture.fixtureId, "sha256" -> fixture.sha256)
        o("fixtureUnit") = fixtureUnit.number
        o("queryText") = ujson.Obj(
          "unitLogicalIndex" -> doc.logicalIndex.name,
          "logicalDocumentId" -> doc.logicalDocumentId,
          "chunkOrdinal" -> chunk.ordinal,
          "contentRevision" -> scholarchain.storage.embedding.ContentRevision.of(chunk.text)
        )
        o("logicalIndex") = index.name
        o("topK") = topK
        o("queryFingerprint") = ujson.Obj(
          "fingerprintId" -> provider.fingerprint.id,
          "modelId" -> provider.fingerprint.modelId,
          "modelVersion" -> provider.fingerprint.modelVersion,
          "dimension" -> provider.fingerprint.dimension,
          "fault" -> config.models(index).fault.wire
        )
        val code = provider.embed(Vector(chunk.text)) match {
          case Left(failure) =>
            o("providerFailure") = ujson.Obj(
              "classification" -> (if (failure.retryable) "transient" else "permanent"),
              "reason" -> failure.reason
            )
            QueryProviderFailure
          case Right(vectors) =>
            val vector = vectors.headOption.getOrElse(Vector.empty)
            o("queryVectorDimension") = vector.size
            LocalVectorQuery.query(stateDir, index, vector, provider.fingerprint, topK) match {
              case Left(err) =>
                o("refusal") = ujson.Obj("code" -> err.code, "detail" -> err.detail)
                ExitCodes.Refused
              case Right(hits) =>
                o("hits") = hitsJson(hits)
                SemanticContextV1.build(stateDir, index, provider.fingerprint, hits) match {
                  case Right(ctx) =>
                    o("semanticContext") = ctx.toJson
                    if (ctx.dropped.isEmpty) ExitCodes.Success else QueryContextIncomplete
                  case Left(p) =>
                    o("semanticContextProblems") = ujson.Arr.from(p.map(ujson.Str(_)))
                    QueryContextIncomplete
                }
            }
        }
        o("exitCode") = code
        print(o, out, code)
    }
  }

  private def hitsJson(hits: Vector[QueryHit]): ujson.Arr =
    ujson.Arr.from(hits.map { h =>
      ujson.Obj(
        "rank" -> h.rank,
        "vectorKey" -> h.vectorKey,
        "score" -> h.score,
        "logicalDocumentId" -> h.chunk.logicalDocumentId,
        "chunkOrdinal" -> h.chunk.ordinal,
        "contentRevision" -> h.contentRevision,
        "textPointer" -> h.textPointer
      )
    })
}
