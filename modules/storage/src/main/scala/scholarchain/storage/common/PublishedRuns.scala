package scholarchain.storage.common

import scholarchain.domain.RunId

/** Whether a run is published, that is, consumable by runtime readers. Neptune elements and vectors
  * become visible in their stores as soon as they are loaded, before the cross-store publication
  * pointer exists, so a runtime reader must gate every result by its `runId` through this check.
  */
trait PublishedRuns {
  def isPublished(runId: RunId): Either[String, Boolean]
}
