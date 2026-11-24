package scholarchain.services.query

import scholarchain.rag.runtime.{
  FaultInjector,
  PlanRequest,
  ReadLog,
  RuntimeConfig,
  RuntimeFixture,
  RuntimePipeline,
  RuntimeResult
}

/** One P9 run. The service calls it once per attempt and never re-renders its answer. */
trait RuntimeRun {
  def run(request: PlanRequest): RuntimeResult
}

/** The internal seam through which query-api obtains a P9 runtime (record 002 §10, R5). It is a
  * constructor parameter of the application service, never an HTTP input. Production uses
  * [[FixtureRuntimeFactory]]; fault-injecting or lowered-bound implementations live in src/test
  * only.
  */
trait RuntimeFactory {
  def adapter: String
  def newRun(): RuntimeRun
}

/** R5/S14: every run builds a fresh SYNTHETIC_FIXTURE pipeline with its own `FaultInjector` and
  * `ReadLog` over one `RuntimeFixture` loaded at startup, and calls `run(request, Vector.empty,
  * None)`: no injections and no fixture question ID. The default `RuntimeConfig` is used unchanged.
  */
final class FixtureRuntimeFactory(sharedFixture: RuntimeFixture) extends RuntimeFactory {
  val adapter: String = "P9_SYNTHETIC_FIXTURE"

  def newRun(): RuntimeRun = {
    val pipeline =
      RuntimePipeline.fixture(RuntimeConfig.default, new FaultInjector, new ReadLog, sharedFixture)
    (request: PlanRequest) => pipeline.run(request, Vector.empty, None)
  }
}

/** Internal observation points for tests (never reachable over HTTP). Production uses
  * [[QueryHooks.none]]. `afterRunningCas` runs on the worker right after its QUEUED -> RUNNING
  * transition and before the job record is updated, so a test can interleave the deadline there
  * (F1).
  */
trait QueryHooks {
  def afterRunningCas(queryId: String): Unit
}

object QueryHooks {
  val none: QueryHooks = _ => ()
}
