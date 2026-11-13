package scholarchain.rag.runtime

import java.util.concurrent.{ConcurrentHashMap, ConcurrentLinkedQueue, CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.AtomicReference

import scala.jdk.CollectionConverters.*

import scholarchain.domain.*

/** Every read port the runtime owns. A fault is injected per port. */
enum PortName {
  case IDENTITY_REGISTRY, METRICS_STORE, PATH_STORE, COMMUNITY_STORE, SEMANTIC_SOURCE
}

/** A store or source could not answer. The stage maps it to DEPENDENCY_FAILURE. */
final case class StoreError(port: PortName, message: String)

/** One read against a port, for the trap tests (RUN-OLD is never read while RUN-CUR is bound, WALL
  * is never substituted for another window).
  */
final case class StoreRead(
    port: PortName,
    runId: Option[String],
    window: Option[String],
    template: String,
    key: String
)

final class ReadLog {
  private val reads = new ConcurrentLinkedQueue[StoreRead]()
  def add(r: StoreRead): Unit = reads.add(r)
  def all: Vector[StoreRead] = reads.asScala.toVector
  def clear(): Unit = reads.clear()
}

/** Fault modes for the SYNTHETIC_FIXTURE fakes. FAIL returns an error at once; HANG blocks until
  * the stage runner gives up on the stage (STAGE_TIMEOUT) and releases it, so no test sleeps; EMPTY
  * is for the semantic source only and returns zero hits.
  */
enum FaultMode {
  case FAIL, HANG, EMPTY
}

final class FaultInjector {
  private val modes = new ConcurrentHashMap[PortName, FaultMode]()
  private val gate = new AtomicReference(new CountDownLatch(1))

  /** Upper bound on a hang, so a leaked hang cannot hold a thread for long. */
  val maxHangMs: Long = 10000L

  def set(port: PortName, mode: FaultMode): FaultInjector = {
    if (mode == FaultMode.EMPTY && port != PortName.SEMANTIC_SOURCE)
      throw new IllegalArgumentException("EMPTY applies to SEMANTIC_SOURCE only")
    modes.put(port, mode)
    this
  }

  def clear(): Unit = modes.clear()
  def mode(port: PortName): Option[FaultMode] = Option(modes.get(port))
  def snapshot: Vector[(PortName, FaultMode)] =
    PortName.values.toVector.flatMap(p => mode(p).map(p -> _))

  /** Called by the stage runner when a stage times out. */
  def releaseHung(): Unit = gate.getAndSet(new CountDownLatch(1)).countDown()

  def guard[A](port: PortName)(read: => Either[StoreError, A]): Either[StoreError, A] =
    mode(port) match {
      case Some(FaultMode.FAIL) =>
        Left(StoreError(port, "injected dependency failure (" + SyntheticFixtureLabel + " fault)"))
      case Some(FaultMode.HANG) =>
        try gate.get.await(maxHangMs, TimeUnit.MILLISECONDS)
        catch { case _: InterruptedException => Thread.currentThread().interrupt() }
        Left(StoreError(port, "injected hang (" + SyntheticFixtureLabel + " fault) released"))
      case _ => read
    }
}

/** Identity registry read port (stand-in for the Phase 5 resolution outputs, IR-D-3). */
trait IdentityRegistryPort {
  def registryRunId: RunId
  def allEntries(): Either[StoreError, Vector[FixtureResearcher]]
  def byId(id: ResearcherId): Either[StoreError, Option[FixtureResearcher]]
}

/** Metrics read port, pinned to one graph run and one window. */
trait CollaborationMetricsPort {
  def binding: GraphBinding
  def researcherMetrics(id: ResearcherId): Either[StoreError, Option[ResearcherMetrics]]
  def population(): Either[StoreError, Option[PopulationRecord]]
  def populationMetrics(): Either[StoreError, Option[(PopulationRecord, Vector[ResearcherMetrics])]]

  /** True when the bound (run, window) holds any researcher metrics record. */
  def windowHasMetrics(): Either[StoreError, Boolean]
  def work(id: WorkId): Either[StoreError, Option[FixtureWork]]
}

/** Edge and path read port, pinned to one graph run and one window. */
trait GraphPathPort {
  def binding: GraphBinding
  def edgesOf(id: ResearcherId): Either[StoreError, Vector[CoauthorEdge]]
  def edgeBetween(a: ResearcherId, b: ResearcherId): Either[StoreError, Option[CoauthorEdge]]

  /** The unbounded shortest-path record for the pair, oriented `from` to `to`. */
  def shortestPath(from: ResearcherId, to: ResearcherId): Either[StoreError, Option[PathRecord]]
}

/** Community, component and bridge-profile read port, pinned to one graph run and one window. */
trait CommunityPort {
  def binding: GraphBinding
  def bridgeProfiles(): Either[StoreError, Vector[BridgeProfile]]
  def communities(): Either[StoreError, Vector[CommunityRecord]]
  def components(): Either[StoreError, Vector[ComponentSummary]]
}

final case class GraphPorts(
    metrics: CollaborationMetricsPort,
    paths: GraphPathPort,
    communities: CommunityPort
)

/** Binds the graph ports to one (run, window). The pipeline binds once per query. */
trait GraphStoreFactory {
  def bind(binding: GraphBinding): GraphPorts
}

/** SYNTHETIC_FIXTURE in-memory stores. The data holds RUN-CUR, the RUN-OLD trap and the WALL
  * records; a bound view reads exactly its own (run, window) slice and nothing else.
  */
final class FixtureGraphStores(fixture: RuntimeFixture, faults: FaultInjector, log: ReadLog)
    extends GraphStoreFactory {

  def bind(b: GraphBinding): GraphPorts = {
    def note(port: PortName, template: String, key: String): Unit =
      log.add(StoreRead(port, Some(b.runId.value), Some(b.windowText), template, key))

    val metricsPort = new CollaborationMetricsPort {
      val binding: GraphBinding = b
      def researcherMetrics(id: ResearcherId) = faults.guard(PortName.METRICS_STORE) {
        note(PortName.METRICS_STORE, PlanTemplates.ResearcherMetrics, id.value)
        Right(fixture.metrics.getOrElse(b, Vector.empty).find(_.researcherId == id))
      }
      def population() = faults.guard(PortName.METRICS_STORE) {
        note(PortName.METRICS_STORE, PlanTemplates.PopulationSummary, "population")
        Right(fixture.populations.get(b))
      }
      def populationMetrics() = faults.guard(PortName.METRICS_STORE) {
        note(PortName.METRICS_STORE, PlanTemplates.PopulationMetrics, "population")
        Right(fixture.populations.get(b).flatMap { pop =>
          val rows = fixture.metrics.getOrElse(b, Vector.empty)
          val byId = rows.map(m => m.researcherId -> m).toMap
          if (pop.members.forall(byId.contains)) Some(pop -> pop.members.map(byId)) else None
        })
      }
      override def windowHasMetrics() = faults.guard(PortName.METRICS_STORE) {
        note(PortName.METRICS_STORE, PlanTemplates.PopulationMetrics, "window-has-metrics")
        Right(fixture.metrics.getOrElse(b, Vector.empty).nonEmpty)
      }
      def work(id: WorkId) = faults.guard(PortName.METRICS_STORE) {
        note(PortName.METRICS_STORE, PlanTemplates.WorkById, id.value)
        Right(fixture.work(id))
      }
    }

    val pathPort = new GraphPathPort {
      val binding: GraphBinding = b
      private def slice = fixture.edges.getOrElse(b, Vector.empty)
      def edgesOf(id: ResearcherId) = faults.guard(PortName.PATH_STORE) {
        note(PortName.PATH_STORE, PlanTemplates.DirectCoauthors, id.value)
        Right(slice.filter(e => e.researcherA == id || e.researcherB == id))
      }
      def edgeBetween(a: ResearcherId, c: ResearcherId) = faults.guard(PortName.PATH_STORE) {
        note(PortName.PATH_STORE, PlanTemplates.ShortestPath, a.value + "|" + c.value)
        Right(slice.find(e => Set(e.researcherA, e.researcherB) == Set(a, c)))
      }
      def shortestPath(from: ResearcherId, to: ResearcherId) = faults.guard(PortName.PATH_STORE) {
        note(PortName.PATH_STORE, PlanTemplates.ShortestPath, from.value + ">" + to.value)
        val records = fixture.paths.getOrElse(b, Vector.empty)
        Right(
          records
            .find(r => r.from == from && r.to == to)
            .orElse(
              records
                .find(r => r.from == to && r.to == from)
                .map(r => r.copy(from = from, to = to, nodes = r.nodes.reverse))
            )
        )
      }
    }

    val communityPort = new CommunityPort {
      val binding: GraphBinding = b
      def bridgeProfiles() = faults.guard(PortName.COMMUNITY_STORE) {
        note(PortName.COMMUNITY_STORE, PlanTemplates.BridgeProfile, "all")
        Right(fixture.bridgeProfiles.getOrElse(b, Vector.empty))
      }
      def communities() = faults.guard(PortName.COMMUNITY_STORE) {
        note(PortName.COMMUNITY_STORE, PlanTemplates.CommunityMembership, "all")
        Right(fixture.communities.getOrElse(b, Vector.empty))
      }
      def components() = faults.guard(PortName.COMMUNITY_STORE) {
        note(PortName.COMMUNITY_STORE, PlanTemplates.ComponentSummary, "all")
        Right(fixture.components.getOrElse(b, Vector.empty))
      }
    }

    GraphPorts(metricsPort, pathPort, communityPort)
  }
}

/** SYNTHETIC_FIXTURE identity registry (record 002 §1). */
final class FixtureIdentityRegistry(fixture: RuntimeFixture, faults: FaultInjector, log: ReadLog)
    extends IdentityRegistryPort {
  def registryRunId: RunId = fixture.boundRun
  def allEntries() = faults.guard(PortName.IDENTITY_REGISTRY) {
    log.add(StoreRead(PortName.IDENTITY_REGISTRY, None, None, "identity-registry-scan", "all"))
    Right(fixture.researchers)
  }
  def byId(id: ResearcherId) = faults.guard(PortName.IDENTITY_REGISTRY) {
    log.add(StoreRead(PortName.IDENTITY_REGISTRY, None, None, PlanTemplates.IdentityById, id.value))
    Right(fixture.researcher(id))
  }
}
