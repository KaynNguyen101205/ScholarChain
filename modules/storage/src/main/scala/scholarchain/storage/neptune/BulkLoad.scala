package scholarchain.storage.neptune

import scala.collection.mutable

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*

/** A node as the graph holds it. */
final case class StoredNode(id: String, label: String, properties: Map[String, PropertyValue])

/** A relationship as the graph holds it. */
final case class StoredRelationship(
    id: String,
    relType: String,
    start: String,
    end: String,
    properties: Map[String, PropertyValue]
)

/** How one file fared in one load job. */
enum FileLoadResult {
  case Loaded
  case SkippedAlreadyLoaded
  case Errored(failure: StoreFailure)
  case NotAttempted
}

/** The TERMINAL state of one load job. These are fake-local names, not the service's status
  * strings, which record 003 does not list. There is deliberately no in-progress state: see the
  * [[NeptuneLoaderPort]] contract.
  */
enum JobState {
  case Completed
  case Failed(failure: StoreFailure)
}

final case class LoadJobStatus(
    jobId: String,
    source: ObjectRef,
    parameters: LoaderParameters,
    state: JobState,
    files: Vector[(String, FileLoadResult)],
    inserted: Int,
    identical: Int
)

/** The bulk-loader port: start a job over every load file under a source prefix, read its status.
  * The real endpoint would be called by the loader identity (`neptune-db:StartLoaderJob`,
  * `GetLoaderJobStatus`); no such call exists in this module.
  *
  * PORT CONTRACT on `jobStatus`: it returns a job only in a TERMINAL state ([[JobState]]), and
  * `None` only when no such job exists. An adapter for the real loader, whose jobs run
  * asynchronously, must poll the service itself, under a bounded number of polls and an injected
  * [[Clock]] and [[Sleeper]], until the job is terminal, and must report an unfinished job at its
  * bound as a failure that is NOT retryable (`PERMANENT_VALIDATION` naming the job ID), never as
  * `None` or a retryable failure. Reason: [[NeptuneGraphLoader]] resubmits a RESUME job after a
  * missing job or a terminal retryable failure; after a retryable failure of `jobStatus` itself it
  * re-reads the same job ID within its one retry budget, and when that budget ends it reports the
  * load Failed (retryable), so a later load call would submit a new RESUME job. A resubmission
  * while the first job still runs is not modelled (record 003 documents queueing only with
  * `queueRequest`). The in-memory fake runs each job to completion inside `startLoad`, so it
  * satisfies the contract trivially.
  */
trait NeptuneLoaderPort {
  def startLoad(source: ObjectRef, parameters: LoaderParameters): Either[StoreFailure, String]
  def jobStatus(jobId: String): Either[StoreFailure, Option[LoadJobStatus]]
}

/** Read-only element lookup by ID, as the parameterized templates `node-by-id` and
  * `relationship-by-id` would answer it. Used for verification and evidence resolution.
  */
trait GraphReadPort {
  def node(id: String): Either[StoreFailure, Option[StoredNode]]
  def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]]
}

/** A deterministic in-memory fake of the Neptune Database bulk loader and graph, with retained
  * state and fault injection.
  *
  * Modelled, from record 003: `format: opencypher`; RESUME skips files that a previous job loaded
  * successfully and processes the others; `failOnError` TRUE stops the job at the first error and
  * keeps the data loaded up to that point; with `updateSingleCardinalityProperties` FALSE an
  * existing node or relationship is never updated, and a different value is an error; explicit
  * relationship IDs.
  *
  * ASSUMPTIONS, not in record 003, stated so a future AWS suite can check them: a row identical to
  * the stored element is a no-op, not an error; a label or endpoint difference on an existing ID is
  * an error; a relationship whose endpoint node does not exist is an error; files under the source
  * prefix load in key order, which puts node files before relationship files; RESUME with no
  * earlier job loads every file.
  *
  * Not modelled: NEW versus RESUME differences beyond skipping, AUTO, `failOnError` FALSE,
  * `updateSingleCardinalityProperties` TRUE, queueing, `dependencies`, `parallelism` and
  * LOAD_DATA_DEADLOCK, duplicate rows within one load, Region checks, IAM, and every service limit.
  * Requests for unmodelled options are rejected rather than imitated.
  */
final class InMemoryNeptune(objects: ObjectStorePort, val faults: FaultInjector = new FaultInjector)
    extends NeptuneLoaderPort
    with GraphReadPort {

  private val nodes = mutable.TreeMap.empty[String, StoredNode](UnsignedUtf8.ordering)
  private val rels = mutable.TreeMap.empty[String, StoredRelationship](UnsignedUtf8.ordering)
  private val loadedFiles = mutable.Set.empty[String]
  private val jobs = mutable.ArrayBuffer.empty[LoadJobStatus]

  private def unmodelled(p: LoaderParameters): Option[String] =
    if (p.format != "opencypher") Some("format " + p.format + " is not modelled")
    else if (p.mode == LoadMode.Auto) Some("mode AUTO is not modelled")
    else if (!p.failOnError) Some("failOnError FALSE is not modelled")
    else if (p.updateSingleCardinalityProperties)
      Some("updateSingleCardinalityProperties TRUE is not modelled")
    else if (!p.userProvidedEdgeIds) Some("userProvidedEdgeIds false is not modelled")
    else None

  def startLoad(source: ObjectRef, parameters: LoaderParameters): Either[StoreFailure, String] =
    synchronized {
      unmodelled(parameters) match {
        case Some(m) => Left(StoreFailure.permanent(m))
        case None    =>
          faults.before("neptune.start", source.toString, isWrite = false) match {
            case Some(Fault.Crash) => throw new SimulatedCrash("simulated crash before load start")
            case Some(Fault.FailBefore(c)) =>
              Left(StoreFailure(c, "injected failure before load start " + source))
            case Some(Fault.LoseAcknowledgement) =>
              runJob(source, parameters)
              Left(StoreFailure.unknownOutcome("acknowledgement lost for load start " + source))
            case None => Right(runJob(source, parameters))
          }
      }
    }

  def jobStatus(jobId: String): Either[StoreFailure, Option[LoadJobStatus]] = synchronized {
    faults.before("neptune.status", jobId, isWrite = false) match {
      case Some(Fault.Crash)         => throw new SimulatedCrash("simulated crash before status")
      case Some(Fault.FailBefore(c)) => Left(StoreFailure(c, "injected failure before status"))
      case Some(Fault.LoseAcknowledgement) =>
        Left(StoreFailure.unknownOutcome("response lost for status"))
      case None => Right(jobs.find(_.jobId == jobId))
    }
  }

  private def applyNode(row: NodeRow): Either[StoreFailure, Boolean] =
    nodes.get(row.id) match {
      case Some(existing) =>
        if (existing.label == row.label && existing.properties == row.properties) Right(false)
        else
          Left(
            StoreFailure.permanent(
              "node " + row.id + " exists with different content; it is not updated"
            )
          )
      case None =>
        nodes(row.id) = StoredNode(row.id, row.label, row.properties)
        Right(true)
    }

  private def applyRelationship(row: RelationshipRow): Either[StoreFailure, Boolean] =
    rels.get(row.id) match {
      case Some(existing) =>
        val same = existing.relType == row.relType && existing.start == row.start &&
          existing.end == row.end && existing.properties == row.properties
        if (same) Right(false)
        else
          Left(
            StoreFailure.permanent(
              "relationship " + row.id + " exists with different content; it is not updated"
            )
          )
      case None =>
        if (!nodes.contains(row.start) || !nodes.contains(row.end))
          Left(StoreFailure.permanent("relationship " + row.id + " has a missing endpoint"))
        else {
          rels(row.id) = StoredRelationship(row.id, row.relType, row.start, row.end, row.properties)
          Right(true)
        }
    }

  private def runJob(source: ObjectRef, parameters: LoaderParameters): String = {
    val jobId = "fake-load-job-" + (jobs.size + 1)
    val results = mutable.ArrayBuffer.empty[(String, FileLoadResult)]
    var inserted = 0
    var identical = 0
    var failure: Option[StoreFailure] = None

    def record(state: JobState): Unit =
      jobs += LoadJobStatus(
        jobId,
        source,
        parameters,
        state,
        results.toVector,
        inserted,
        identical
      )

    val keys = objects.list(source.bucket, source.key + "/", ObjectStorePort.MaxListKeys) match {
      case Left(f)   => failure = Some(f); Vector.empty
      case Right(ks) => ks.filter(_.endsWith(".csv"))
    }
    keys.foreach { key =>
      val fileRef = ObjectRef(source.bucket, key).toString
      val name = key.substring(key.lastIndexOf('/') + 1)
      if (failure.isDefined) results += (name -> FileLoadResult.NotAttempted)
      else if (parameters.mode == LoadMode.Resume && loadedFiles.contains(fileRef))
        results += (name -> FileLoadResult.SkippedAlreadyLoaded)
      else {
        val outcome: Either[StoreFailure, Unit] =
          faults.before("neptune.file", fileRef, isWrite = false) match {
            case Some(Fault.FailBefore(c)) => Left(StoreFailure(c, "injected failure on " + name))
            case Some(Fault.Crash)         =>
              record(JobState.Failed(StoreFailure.transient("interrupted")))
              throw new SimulatedCrash("simulated crash on load file " + name)
            case _ =>
              objects.get(ObjectRef(source.bucket, key)).flatMap {
                case None    => Left(StoreFailure.permanent("load file missing: " + name))
                case Some(o) =>
                  LoadFileParser
                    .parse(name, o.content)
                    .left
                    .map(e => StoreFailure.permanent(e.mkString("; ")))
                    .flatMap { parsed =>
                      val applied: Vector[() => Either[StoreFailure, Boolean]] = parsed match {
                        case ParsedFile.NodeFile(_, _, rows) => rows.map(r => () => applyNode(r))
                        case ParsedFile.RelationshipFile(_, _, rows) =>
                          rows.map(r => () => applyRelationship(r))
                      }
                      applied.foldLeft[Either[StoreFailure, Unit]](Right(())) { (acc, step) =>
                        acc.flatMap { _ =>
                          faults.before("neptune.row", name, isWrite = true) match {
                            case Some(Fault.Crash) =>
                              record(JobState.Failed(StoreFailure.transient("interrupted")))
                              throw new SimulatedCrash("simulated crash inside load file " + name)
                            case Some(Fault.FailBefore(c)) =>
                              Left(StoreFailure(c, "injected failure inside " + name))
                            case _ =>
                              step().map { wrote =>
                                if (wrote) {
                                  inserted += 1
                                  faults.recordPersist()
                                } else identical += 1
                              }
                          }
                        }
                      }
                    }
              }
          }
        outcome match {
          case Right(_) =>
            loadedFiles += fileRef
            results += (name -> FileLoadResult.Loaded)
          case Left(f) =>
            failure = Some(f)
            results += (name -> FileLoadResult.Errored(f))
        }
      }
    }
    record(failure.fold(JobState.Completed)(JobState.Failed(_)))
    jobId
  }

  def node(id: String): Either[StoreFailure, Option[StoredNode]] = synchronized {
    faults.before("neptune.read", id, isWrite = false) match {
      case Some(Fault.FailBefore(c)) => Left(StoreFailure(c, "injected read failure"))
      case _                         => Right(nodes.get(id))
    }
  }

  def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]] = synchronized {
    faults.before("neptune.read", id, isWrite = false) match {
      case Some(Fault.FailBefore(c)) => Left(StoreFailure(c, "injected read failure"))
      case _                         => Right(rels.get(id))
    }
  }

  // ---- inspection for tests ----------------------------------------------------------------

  def allNodes: Vector[StoredNode] = synchronized(nodes.values.toVector)
  def allRelationships: Vector[StoredRelationship] = synchronized(rels.values.toVector)
  def jobHistory: Vector[LoadJobStatus] = synchronized(jobs.toVector)
  def loadedFileRefs: Vector[String] = synchronized(loadedFiles.toVector.sorted)
}

/** Whether a load ended with every element verified in the graph. */
enum LoadState {
  case Loaded
  case NotLoaded(reasons: Vector[String])
}

/** What one load call did. `counts` counts LOAD FILES: created = files a job of this call loaded,
  * unchanged = files every job of this call skipped because an earlier job had loaded them (after a
  * lost acknowledgement this includes this call's own first job, so created is a lower bound),
  * rejected = files blocked by a permanent error, failed = files left unloaded when the retry bound
  * stopped, retried = job resubmissions (`jobAttempts - 1`, at least 0). `staged` holds the
  * create-only writes of the files and the manifest to ordinary S3.
  *
  * `jobAttempts` = `startLoad` calls (job submissions) of this call. `statusRereads` = attempts of
  * the job phase that re-read the status of a job ID already held, instead of calling `startLoad`
  * (Phase 7B, N3). Both share one retry budget: `jobAttempts + statusRereads` is the number of
  * attempts the Retrier made, at most `maxAttempts`. Before Phase 7B every attempt called
  * `startLoad`, so `jobAttempts` equalled the attempt count and `statusRereads` did not exist.
  */
final case class NeptuneLoadReport(
    runId: RunId,
    manifest: Option[NeptuneLoadManifest],
    staged: Vector[ItemResult],
    jobs: Vector[LoadJobStatus],
    jobAttempts: Int,
    statusRereads: Int,
    files: Vector[(String, ItemOutcome)],
    counts: WriteCounts,
    state: LoadState
) {
  def loaded: Boolean = state == LoadState.Loaded
}

/** Builds, validates, stages and loads one run's graph, then verifies it by reading every element
  * back.
  *
  *   1. Build the CSV files from core records and validate the SERIALIZED files (LoadValidation).
  *      An invalid load stages nothing and every file is Rejected.
  *   2. Stage every file and the load manifest create-only in the graph zone
  *      (`neptune-load/csv/...` and `neptune-load/manifest/...`). Identical replay is Unchanged; a
  *      different file under the same run key is Rejected and nothing is loaded.
  *   3. Start a RESUME job over the source prefix under the retry policy. A lost acknowledgement of
  *      `startLoad`, a missing job or a transient job failure is retried by submitting RESUME
  *      again; the resubmitted job skips files already loaded. A retryable failure to read the
  *      status of a job ID already returned is retried by re-reading that job, not by submitting
  *      another. A permanent error (for example conflicting content under an existing ID) stops the
  *      load.
  *   4. Read every node and relationship back by ID and compare it with the parsed file row.
  *
  * Idempotency comes from the backend: immutable staged files, the loader's record of loaded files,
  * explicit element IDs, and no-update-by-default. No in-memory record of earlier calls is used.
  */
final class NeptuneGraphLoader(
    objects: ObjectStorePort,
    zones: ZoneMap,
    loader: NeptuneLoaderPort,
    graph: GraphReadPort,
    retrier: Retrier,
    parameters: LoaderParameters = LoaderParameters.Default
) {

  private val writer = new ImmutableObjectWriter(objects, retrier)

  val csvArtifact: ArtifactId =
    ArtifactId.create(LogicalZone.Graph, "neptune-load/csv").toOption.get
  val manifestArtifact: ArtifactId =
    ArtifactId.create(LogicalZone.Graph, "neptune-load/manifest").toOption.get
  val ManifestFileName = "load-manifest.json"

  def fileRelativeKey(input: NeptuneLoadInput, fileName: String): String =
    ArtifactKeys.artifactRelativeKey(csvArtifact, input.schemaRevision, input.runId, fileName)

  def manifestRelativeKey(input: NeptuneLoadInput): String =
    ArtifactKeys.artifactRelativeKey(
      manifestArtifact,
      input.schemaRevision,
      input.runId,
      ManifestFileName
    )

  def sourcePrefix(input: NeptuneLoadInput): String = {
    val k = fileRelativeKey(input, "x")
    k.substring(0, k.length - 2)
  }

  private def supportingMap(input: NeptuneLoadInput): Map[String, Vector[String]] =
    input.graph.supportingWorks.map(s => s.edgeId.value -> s.workIds.map(_.value)).toMap

  /** The number of data rows of a file, from its PARSED records, so a quoted field holding CR or LF
    * does not inflate it. `prepare` calls it only for files that already parsed and validated.
    */
  private def rowCount(f: LoadFile): Either[Vector[String], Long] =
    LoadFileParser.parse(f.fileName, f.content).map {
      case ParsedFile.NodeFile(_, _, rows)         => rows.size.toLong
      case ParsedFile.RelationshipFile(_, _, rows) => rows.size.toLong
    }

  /** The validated files and manifest of a load, or every reason it cannot be loaded. */
  def prepare(
      input: NeptuneLoadInput
  ): Either[Vector[String], (Vector[LoadFile], NeptuneLoadManifest)] =
    LoadFileBuilder.build(input).flatMap { files =>
      val problems =
        LoadValidation.validate(
          files,
          input.window,
          input.counts,
          supportingMap(input),
          Some(LoadIdentity(input.runId, input.policyRevision))
        )
      val counted = files.map(f => rowCount(f).left.map(_.mkString("; ")))
      if (problems.nonEmpty) Left(problems)
      else if (counted.exists(_.isLeft)) Left(counted.collect { case Left(m) => m })
      else
        Right(
          files -> NeptuneLoadManifest(
            input.runId,
            input.snapshot,
            input.schemaRevision,
            input.policyRevision,
            input.window,
            parameters,
            sourcePrefix(input),
            files.zip(counted.collect { case Right(n) => n }).map { (f, rows) =>
              val (kind, cls) = f.kind match {
                case FileKind.Nodes(l)         => ("nodes", l.wire)
                case FileKind.Relationships(e) => ("relationships", e.wire)
              }
              LoadManifestFile(
                f.fileName,
                kind,
                cls,
                fileRelativeKey(input, f.fileName),
                f.content.checksum,
                f.content.size.toLong,
                rows
              )
            }
          )
        )
    }

  private def verify(files: Vector[LoadFile]): Vector[String] =
    files.flatMap(f => LoadFileParser.parse(f.fileName, f.content).toOption).flatMap {
      case ParsedFile.NodeFile(_, _, rows) =>
        rows.flatMap { r =>
          retrier.run(_ => graph.node(r.id)).result match {
            case Left(f)        => Vector("read node " + r.id + " failed: " + f)
            case Right(None)    => Vector("node " + r.id + " is missing")
            case Right(Some(n)) =>
              if (n.label == r.label && n.properties == r.properties) Vector.empty
              else Vector("node " + r.id + " differs from its load row")
          }
        }
      case ParsedFile.RelationshipFile(_, _, rows) =>
        rows.flatMap { r =>
          retrier.run(_ => graph.relationship(r.id)).result match {
            case Left(f)        => Vector("read relationship " + r.id + " failed: " + f)
            case Right(None)    => Vector("relationship " + r.id + " is missing")
            case Right(Some(s)) =>
              val same = s.relType == r.relType && s.start == r.start && s.end == r.end &&
                s.properties == r.properties
              if (same) Vector.empty
              else Vector("relationship " + r.id + " differs from its load row")
          }
        }
    }

  def load(input: NeptuneLoadInput): NeptuneLoadReport =
    prepare(input) match {
      case Left(problems) =>
        val files = LoadFileBuilder.build(input).toOption.getOrElse(Vector.empty)
        NeptuneLoadReport(
          input.runId,
          None,
          Vector.empty,
          Vector.empty,
          0,
          0,
          files.map(f => f.fileName -> ItemOutcome.Rejected("invalid load")),
          WriteCounts(0, 0, files.size, 0, 0),
          LoadState.NotLoaded(problems)
        )
      case Right((files, manifest)) =>
        val staged = files.map { f =>
          writer.write(
            ArtifactKeys.ref(zones, LogicalZone.Graph, fileRelativeKey(input, f.fileName)),
            f.content
          )
        } :+ writer.write(
          ArtifactKeys.ref(zones, LogicalZone.Graph, manifestRelativeKey(input)),
          manifest.bytes
        )
        val stageProblems = staged.collect {
          case ItemResult(k, ItemOutcome.Rejected(r), _) => "staging rejected " + k + ": " + r
          case ItemResult(k, ItemOutcome.Failed(f), _)   => "staging failed " + k + ": " + f
        }
        if (stageProblems.nonEmpty) {
          val permanent = staged.exists(_.outcome.isInstanceOf[ItemOutcome.Rejected])
          val outcome: ItemOutcome =
            if (permanent) ItemOutcome.Rejected("load blocked: " + stageProblems.head)
            else ItemOutcome.Failed(StoreFailure.transient("load blocked: " + stageProblems.head))
          NeptuneLoadReport(
            input.runId,
            Some(manifest),
            staged,
            Vector.empty,
            0,
            0,
            files.map(_.fileName -> outcome),
            if (permanent) WriteCounts(0, 0, files.size, 0, 0)
            else WriteCounts(0, 0, 0, 0, files.size),
            LoadState.NotLoaded(stageProblems)
          )
        } else {
          val source = ArtifactKeys.ref(zones, LogicalZone.Graph, sourcePrefix(input))
          val seen = mutable.ArrayBuffer.empty[LoadJobStatus]
          // One retry budget for the whole job phase (N3, Phase 7B). `held` is a job ID that
          // `startLoad` returned but whose status read failed retryably: while it is held, an
          // attempt re-reads that job's status instead of submitting another job. A terminal
          // retryable Failed or a `None` (no such job) releases it, so the next attempt submits
          // RESUME. A lost `startLoad` acknowledgement yields no job ID, so it still resubmits.
          var held: Option[String] = None
          var submissions = 0
          var rereads = 0
          val run = retrier.run { _ =>
            val jobId: Either[StoreFailure, String] = held match {
              case Some(id) =>
                rereads += 1
                Right(id)
              case None =>
                submissions += 1
                loader.startLoad(source, parameters)
            }
            jobId.flatMap { id =>
              loader.jobStatus(id) match {
                case Left(f) if f.failureClass.retryable =>
                  held = Some(id)
                  Left(
                    StoreFailure(f.failureClass, "status of job " + id + " unknown: " + f.message)
                  )
                case Left(f) =>
                  held = None
                  Left(f)
                case Right(None) =>
                  held = None
                  Left(StoreFailure.unknownOutcome("job " + id + " not found"))
                case Right(Some(status)) =>
                  held = None
                  seen += status
                  status.state match {
                    case JobState.Completed => Right(status)
                    case JobState.Failed(f) => Left(f)
                  }
              }
            }
          }
          val loadedByThisCall = seen
            .flatMap(_.files.collect { case (n, FileLoadResult.Loaded) =>
              n
            })
            .toSet
          val last = seen.lastOption
          val permanent = run.stopReason.contains(StopReason.Permanent)
          val outcomes = files.map { f =>
            val n = f.fileName
            val inLast = last.flatMap(_.files.find(_._1 == n).map(_._2))
            val outcome: ItemOutcome =
              if (loadedByThisCall.contains(n)) ItemOutcome.Created
              else
                (run.result, inLast) match {
                  case (Right(_), Some(FileLoadResult.SkippedAlreadyLoaded)) =>
                    ItemOutcome.Unchanged
                  case (Left(_), Some(FileLoadResult.SkippedAlreadyLoaded)) => ItemOutcome.Unchanged
                  case (_, Some(FileLoadResult.Errored(e))) if !e.failureClass.retryable =>
                    ItemOutcome.Rejected(e.toString)
                  case (Left(e), _) if permanent => ItemOutcome.Rejected("load stopped: " + e)
                  case (Left(e), _)              => ItemOutcome.Failed(e)
                  case (Right(_), _)             =>
                    ItemOutcome.Failed(StoreFailure.unknownOutcome("no job reported " + n))
                }
            n -> outcome
          }
          val base = WriteCounts.of(outcomes.map { case (n, o) => ItemResult(n, o, 1) })
          val counts = base.copy(retried = math.max(0, submissions - 1))
          val state = run.result match {
            case Left(f)  => LoadState.NotLoaded(Vector("load job failed: " + f))
            case Right(_) =>
              val problems = verify(files)
              if (problems.isEmpty) LoadState.Loaded else LoadState.NotLoaded(problems)
          }
          NeptuneLoadReport(
            input.runId,
            Some(manifest),
            staged,
            seen.toVector,
            submissions,
            rereads,
            outcomes,
            counts,
            state
          )
        }
    }
}
