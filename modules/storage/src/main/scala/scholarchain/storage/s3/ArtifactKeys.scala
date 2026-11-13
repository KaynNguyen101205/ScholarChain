package scholarchain.storage.s3

import scholarchain.domain.RunId
import scholarchain.domain.Text
import scholarchain.storage.common.*

/** The STABLE logical identity of an artifact: a zone and a name such as
  * `coauthor-supporting-works/window=2020-2022`. It does not change between runs. Its pointer form
  * `scholarchain-artifact://<zone>/<name>` is what records such as
  * `CoauthorEdge.supportingWorksPointer` carry; a reader resolves it through one published run.
  */
final case class ArtifactId private (zone: LogicalZone, name: String) {
  def pointer: String = ArtifactId.PointerScheme + zone.wire + "/" + name
  override def toString: String = zone.wire + "/" + name
}

object ArtifactId {

  val PointerScheme = "scholarchain-artifact://"

  def create(zone: LogicalZone, name: String): Either[Vector[String], ArtifactId] =
    PathRules.relativePathProblem(name) match {
      case Some(p) => Left(Vector("artifact name: " + p))
      case None    => Right(new ArtifactId(zone, name))
    }

  def fromPointer(pointer: String): Either[Vector[String], ArtifactId] =
    if (pointer == null || !pointer.startsWith(PointerScheme))
      Left(Vector("an artifact pointer must start with " + PointerScheme))
    else {
      val rest = pointer.substring(PointerScheme.length)
      val slash = rest.indexOf('/')
      if (slash <= 0) Left(Vector("an artifact pointer needs <zone>/<name>"))
      else
        LogicalZone.parse(rest.substring(0, slash)) match {
          case None => Left(Vector("unknown zone in artifact pointer: " + rest.substring(0, slash)))
          case Some(zone) => create(zone, rest.substring(slash + 1))
        }
    }
}

/** Key layout, relative to a zone's prefix.
  *
  *   - Artifact version: `<name>/schema=<schemaRevision>/run=<runId>/<fileName>`. The stable name
  *     comes first, so all versions of one artifact list together; schema and run make the key
  *     run-specific and immutable.
  *   - Run manifest (reports zone): `runs/run=<runId>/manifest.json`.
  *   - Completion pointer (reports zone): `runs/run=<runId>/_COMPLETE.json`, written last.
  */
object ArtifactKeys {

  def versionProblem(schemaRevision: String): Option[String] =
    if (schemaRevision == null || !Text.isVersionLabel(schemaRevision))
      Some("schema revision must be a version label")
    else None

  def artifactRelativeKey(
      id: ArtifactId,
      schemaRevision: String,
      runId: RunId,
      fileName: String
  ): String = id.name + "/schema=" + schemaRevision + "/run=" + runId.value + "/" + fileName

  def manifestRelativeKey(runId: RunId): String = "runs/run=" + runId.value + "/manifest.json"

  def completionRelativeKey(runId: RunId): String = "runs/run=" + runId.value + "/_COMPLETE.json"

  def ref(zones: ZoneMap, zone: LogicalZone, relativeKey: String): ObjectRef = {
    val location = zones(zone)
    ObjectRef(location.bucket, location.keyFor(relativeKey))
  }
}
