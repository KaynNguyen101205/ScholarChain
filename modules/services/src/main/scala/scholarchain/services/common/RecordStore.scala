package scholarchain.services.common

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.{FileAlreadyExistsException, Files, Path, StandardOpenOption}
import java.util.concurrent.{
  ArrayBlockingQueue,
  Callable,
  ExecutionException,
  RejectedExecutionException,
  ThreadFactory,
  ThreadPoolExecutor,
  TimeUnit,
  TimeoutException
}
import java.util.concurrent.atomic.{AtomicInteger, AtomicReference}

import scala.jdk.CollectionConverters.*
import scala.util.Using

import scholarchain.domain.QueryId

/** Outcome of one write-once put. */
enum PutResult {
  case Committed, Conflict, Aborted, Failed
}

/** I-m (record 016): the per-write commit guard. A writer may link the record only if it moves the
  * guard from OPEN to COMMITTING immediately before `createLink`. A caller whose store timeout
  * fired moves it from OPEN to TIMED_OUT first, and then the writer never links, so a write
  * reported to the client as STORE_TIMEOUT can never make a record appear later.
  */
final class CommitGuard {
  private val state = new AtomicReference[String]("OPEN")
  def tryCommit(): Boolean = state.compareAndSet("OPEN", "COMMITTING")
  def tryTimeOut(): Boolean = state.compareAndSet("OPEN", "TIMED_OUT")
  def current: String = state.get
}

/** Provisional service-local record port (record 002 §1). Replaced by the Phase 7 conditional-write
  * store (D-P7). Every call receives the trace and request IDs.
  */
trait QueryRecordStore {
  def put(
      queryId: String,
      record: Array[Byte],
      evidenceIds: Vector[String],
      guard: CommitGuard,
      ctx: CallContext
  ): PutResult

  /** The stored record bytes, or None. Throws IOException when the store cannot be read. */
  def get(queryId: String, ctx: CallContext): Option[Array[Byte]]

  /** Query IDs whose bundle holds the evidence item (sorted). */
  def queriesCiting(evidenceId: String, ctx: CallContext): Vector[String]

  /** F2: query IDs owned by `principal` whose bundle holds the item (sorted). A store with a
    * per-principal index overrides this; the default has no index, returns every citing query, and
    * leaves the ownership filter to the caller (see SERVICES-LOCAL.md, provisional limits).
    */
  def queriesCitingOwnedBy(
      evidenceId: String,
      principal: String,
      ctx: CallContext
  ): Vector[String] =
    queriesCiting(evidenceId, ctx)

  /** Readiness: readable (and writable when `write`). */
  def ready(write: Boolean): Boolean
}

/** `LocalDirectoryRecordStore` (R4, S10): JSON files under a directory inside `target/`. A record
  * is written to a temporary file in the same directory, forced, then linked to its final name with
  * `Files.createLink`, which fails if the name exists. `Files.move` is never used. The evidence
  * index holds one empty file per (evidence ID, query ID) pair, created exclusively, never
  * rewritten. Index entries are written before the record is linked; readers count an entry only
  * when its query record exists.
  */
final class LocalDirectoryRecordStore(root: Path) extends QueryRecordStore {
  val queriesDir: Path = root.resolve("queries")
  val indexDir: Path = root.resolve("evidence-index")

  private def evKey(evidenceId: String): String = evidenceId.replace(':', '-')
  private def recordPath(queryId: String): Path = queriesDir.resolve(queryId + ".json")

  /** Creates the layout and checks that hard links work (S10). Throws StartupRefusal otherwise. */
  def initForWrite(): Unit = {
    try {
      Files.createDirectories(queriesDir)
      Files.createDirectories(indexDir)
    } catch {
      case _: IOException =>
        throw new StartupRefusal("SCHOLARCHAIN_RECORD_DIR is not writable")
    }
    val a = Files.createTempFile(queriesDir, ".selfcheck-", ".a")
    val b = queriesDir.resolve(a.getFileName.toString + ".link")
    try Files.createLink(b, a)
    catch {
      case _: UnsupportedOperationException =>
        throw new StartupRefusal(
          "SCHOLARCHAIN_RECORD_DIR is on a file system without hard links; write-once records need them"
        )
      case _: IOException =>
        throw new StartupRefusal(
          "SCHOLARCHAIN_RECORD_DIR does not support the write-once link check"
        )
    } finally {
      Files.deleteIfExists(b)
      Files.deleteIfExists(a)
    }
  }

  def put(
      queryId: String,
      record: Array[Byte],
      evidenceIds: Vector[String],
      guard: CommitGuard,
      ctx: CallContext
  ): PutResult = {
    if (!QueryId.isValid(queryId)) return PutResult.Failed
    // F2: the index is per owning principal, read from the record itself (p10-query-record-v1), so
    // it also works through wrappers that only forward this method.
    J.decodeUtf8(record)
      .flatMap(J.parse)
      .flatMap(J.strAt(_, "principal"))
      .filter(LocalDirectoryRecordStore.PrincipalRe.matches) match {
      case None        => PutResult.Failed
      case Some(owner) => putOwned(queryId, owner, record, evidenceIds, guard)
    }
  }

  private def putOwned(
      queryId: String,
      owner: String,
      record: Array[Byte],
      evidenceIds: Vector[String],
      guard: CommitGuard
  ): PutResult = {
    val target = recordPath(queryId)
    var tmp: Path = null
    try {
      evidenceIds.distinct.foreach { ev =>
        val d = indexDir.resolve(evKey(ev)).resolve(owner)
        Files.createDirectories(d)
        try Files.createFile(d.resolve(queryId))
        catch { case _: FileAlreadyExistsException => () }
      }
      tmp = Files.createTempFile(queriesDir, ".tmp-", ".part")
      Using.resource(FileChannel.open(tmp, StandardOpenOption.WRITE)) { ch =>
        val buf = ByteBuffer.wrap(record)
        while (buf.hasRemaining) ch.write(buf)
        ch.force(true)
      }
      if (!guard.tryCommit()) PutResult.Aborted
      else
        try {
          Files.createLink(target, tmp)
          PutResult.Committed
        } catch {
          case _: FileAlreadyExistsException => PutResult.Conflict
          case _: IOException                =>
            if (Files.exists(target)) PutResult.Conflict else PutResult.Failed
        }
    } catch { case _: IOException => PutResult.Failed }
    finally if (tmp != null) Files.deleteIfExists(tmp)
  }

  def get(queryId: String, ctx: CallContext): Option[Array[Byte]] = {
    if (!QueryId.isValid(queryId)) None
    else {
      val p = recordPath(queryId)
      if (Files.isRegularFile(p)) Some(Files.readAllBytes(p)) else None
    }
  }

  private def listDir(d: Path): Vector[Path] =
    if (!Files.isDirectory(d)) Vector.empty
    else Using.resource(Files.list(d))(_.iterator().asScala.toVector)

  private def committed(d: Path): Vector[String] =
    listDir(d)
      .map(_.getFileName.toString)
      .filter(QueryId.isValid)
      .filter(q => Files.isRegularFile(recordPath(q)))

  /** Every principal's citing queries (used for `audit:all`). */
  def queriesCiting(evidenceId: String, ctx: CallContext): Vector[String] =
    listDir(indexDir.resolve(evKey(evidenceId)))
      .filter(p => LocalDirectoryRecordStore.PrincipalRe.matches(p.getFileName.toString))
      .flatMap(committed)
      .distinct
      .sorted

  override def queriesCitingOwnedBy(
      evidenceId: String,
      principal: String,
      ctx: CallContext
  ): Vector[String] =
    if (!LocalDirectoryRecordStore.PrincipalRe.matches(principal)) Vector.empty
    else committed(indexDir.resolve(evKey(evidenceId)).resolve(principal)).sorted

  def ready(write: Boolean): Boolean =
    Files.isDirectory(root) && Files.isReadable(root) &&
      (!write || (Files.isWritable(root) && Files.isDirectory(queriesDir) &&
        Files.isWritable(queriesDir)))
}

object LocalDirectoryRecordStore {
  val PrincipalRe: scala.util.matching.Regex = "[a-z0-9][a-z0-9-]{0,63}".r
}

/** Result of a guarded store call. */
enum StoreOutcome[+A] {
  case Ok(value: A)
  case Timeout
  case Unavailable(retryAfterSeconds: Int)
  case Failed
}

/** The record store behind its timeout (`SCHOLARCHAIN_STORE_TIMEOUT_MS`) and its breaker. Calls run
  * on a small bounded pool and are never interrupted.
  */
final class GuardedRecordStore(
    val store: QueryRecordStore,
    timeoutMs: Long,
    val breaker: Breaker,
    metrics: Metrics,
    unit: String
) {
  private val counter = new AtomicInteger(0)
  private val pool = new ThreadPoolExecutor(
    4,
    4,
    60L,
    TimeUnit.SECONDS,
    new ArrayBlockingQueue[Runnable](64),
    new ThreadFactory {
      def newThread(r: Runnable): Thread = {
        val t = new Thread(r, unit + "-store-" + counter.incrementAndGet())
        t.setDaemon(true)
        t
      }
    }
  )

  def shutdown(): Unit = pool.shutdown()

  private def call[A](guard: Option[CommitGuard])(body: => A): StoreOutcome[A] =
    breaker.acquire() match {
      case Some(wait) => StoreOutcome.Unavailable(Breaker.retryAfterSeconds(wait))
      case None       =>
        val fut =
          try pool.submit(new Callable[A] { def call(): A = body })
          catch {
            case _: RejectedExecutionException =>
              breaker.neutral()
              return StoreOutcome.Unavailable(1)
          }
        def timedOut(): StoreOutcome[A] = {
          breaker.failure()
          metrics.inc("p10_timeouts_total", "kind" -> "store")
          StoreOutcome.Timeout
        }
        def failed(): StoreOutcome[A] = {
          breaker.failure()
          metrics.inc("p10_store_errors_total", "kind" -> "io")
          StoreOutcome.Failed
        }
        try {
          val a = fut.get(timeoutMs, TimeUnit.MILLISECONDS)
          StoreOutcome.Ok(a)
        } catch {
          case _: TimeoutException =>
            guard match {
              case Some(g) if !g.tryTimeOut() =>
                // The writer already passed its commit point; the link result is imminent.
                try StoreOutcome.Ok(fut.get(timeoutMs, TimeUnit.MILLISECONDS))
                catch {
                  case _: TimeoutException   => timedOut()
                  case _: ExecutionException => failed()
                }
              case _ => timedOut()
            }
          case _: ExecutionException => failed()
        }
    }

  def put(
      queryId: String,
      record: Array[Byte],
      evidenceIds: Vector[String],
      ctx: CallContext
  ): StoreOutcome[PutResult] = {
    val guard = new CommitGuard
    call(Some(guard))(store.put(queryId, record, evidenceIds, guard, ctx)) match {
      case StoreOutcome.Ok(PutResult.Failed) =>
        breaker.failure()
        metrics.inc("p10_store_errors_total", "kind" -> "io")
        StoreOutcome.Failed
      case StoreOutcome.Ok(r) =>
        breaker.success()
        if (r == PutResult.Conflict) metrics.inc("p10_store_errors_total", "kind" -> "conflict")
        StoreOutcome.Ok(r)
      case other => other
    }
  }

  def get(queryId: String, ctx: CallContext): StoreOutcome[Option[Array[Byte]]] =
    call(None)(store.get(queryId, ctx)) match {
      case ok @ StoreOutcome.Ok(_) => breaker.success(); ok
      case other                   => other
    }

  def citing(evidenceId: String, ctx: CallContext): StoreOutcome[Vector[String]] =
    call(None)(store.queriesCiting(evidenceId, ctx)) match {
      case ok @ StoreOutcome.Ok(_) => breaker.success(); ok
      case other                   => other
    }

  def citingOwnedBy(
      evidenceId: String,
      principal: String,
      ctx: CallContext
  ): StoreOutcome[Vector[String]] =
    call(None)(store.queriesCitingOwnedBy(evidenceId, principal, ctx)) match {
      case ok @ StoreOutcome.Ok(_) => breaker.success(); ok
      case other                   => other
    }

  /** The §4 error for a non-Ok outcome. */
  def errorFor(o: StoreOutcome[?]): ApiError = o match {
    case StoreOutcome.Timeout        => ApiError.storeTimeout
    case StoreOutcome.Unavailable(s) => ApiError.dependencyUnavailable(s)
    case StoreOutcome.Failed         => ApiError.dependencyUnavailable(1)
    case StoreOutcome.Ok(_)          => ApiError.internal
  }
}
