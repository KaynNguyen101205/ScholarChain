package scholarchain.storage.common

import scala.collection.mutable.ArrayBuffer

/** A failure a local fake can be told to produce. Fakes model only these documented cases; they do
  * not claim to reproduce any service's full behavior.
  */
enum Fault {

  /** The call fails before anything is persisted. */
  case FailBefore(failureClass: FailureClass)

  /** The write is persisted, then the caller receives UNKNOWN_OUTCOME (a lost acknowledgement). */
  case LoseAcknowledgement

  /** The calling process stops: the fake throws [[SimulatedCrash]] and persists nothing. */
  case Crash
}

/** Models the interruption of a loader process. Only fakes throw it; loaders do not catch it, so it
  * ends a load exactly where a real crash would, and a test resumes with a fresh loader instance.
  */
final class SimulatedCrash(message: String) extends RuntimeException(message)

/** A deterministic fault script shared by the local fakes. Rules are consulted in the order they
  * were added; each fires a bounded number of times. Operation names are fixed strings such as
  * `s3.put`, `s3.get`, `ddb.put`, `ddb.update`, `ddb.get`, `ddb.query` and `ddb.batch`.
  */
final class FaultInjector {

  private final class Rule(
      val operation: String,
      val matches: String => Boolean,
      val fault: Fault,
      var remaining: Int
  )

  private val rules = ArrayBuffer.empty[Rule]
  private var persistBudget: Option[Int] = None
  private var persistedCount = 0

  /** Fires `fault` for the next `times` calls of `operation` whose key satisfies `matches`. */
  def inject(operation: String, fault: Fault, times: Int = 1)(
      matches: String => Boolean = _ => true
  ): Unit = synchronized {
    require(times >= 1, "times must be at least 1")
    rules += new Rule(operation, matches, fault, times)
  }

  /** After `n` more successful persists, every further write call crashes until [[clear]]. */
  def crashAfterPersists(n: Int): Unit = synchronized {
    require(n >= 0, "n must not be negative")
    persistBudget = Some(n)
  }

  def clear(): Unit = synchronized {
    rules.clear()
    persistBudget = None
  }

  /** Total persists recorded since this injector was created. */
  def persisted: Int = synchronized(persistedCount)

  /** Called by a fake before a call. A write call past the persist budget crashes. */
  def before(operation: String, key: String, isWrite: Boolean): Option[Fault] = synchronized {
    if (isWrite && persistBudget.contains(0)) Some(Fault.Crash)
    else
      rules.find(r => r.remaining > 0 && r.operation == operation && r.matches(key)) match {
        case Some(rule) =>
          rule.remaining -= 1
          Some(rule.fault)
        case None => None
      }
  }

  /** Called by a fake after it persisted a write. */
  def recordPersist(): Unit = synchronized {
    persistedCount += 1
    persistBudget = persistBudget.map(b => math.max(0, b - 1))
  }
}
