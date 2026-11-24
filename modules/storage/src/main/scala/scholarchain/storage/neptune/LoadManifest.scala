package scholarchain.storage.neptune

import scholarchain.domain.*
import scholarchain.storage.common.*

/** Loader modes from record 003. Only RESUME is submitted by this module. */
enum LoadMode(val wire: String) {
  case New extends LoadMode("NEW")
  case Resume extends LoadMode("RESUME")
  case Auto extends LoadMode("AUTO")
}

/** The loader parameters a load manifest pins. Values and defaults from record 003: `format:
  * opencypher`; `mode` NEW, RESUME or AUTO; `failOnError` (default TRUE, "data loaded up to that
  * point persists"); `updateSingleCardinalityProperties` (default FALSE: an existing node or
  * relationship is not updated and a new value is an error); `userProvidedEdgeIds` (default true:
  * relationship files need `:ID`, so duplicates are detectable and a corrected file can resume).
  */
final case class LoaderParameters(
    format: String,
    mode: LoadMode,
    failOnError: Boolean,
    updateSingleCardinalityProperties: Boolean,
    userProvidedEdgeIds: Boolean
) {
  def toWire: WireValue =
    Enc.obj(
      "format" -> Enc.str(format),
      "mode" -> Enc.str(mode.wire),
      "failOnError" -> Enc.bool(failOnError),
      "updateSingleCardinalityProperties" -> Enc.bool(updateSingleCardinalityProperties),
      "userProvidedEdgeIds" -> Enc.bool(userProvidedEdgeIds)
    )
}

object LoaderParameters {

  /** RESUME, so a resubmitted job skips files a previous job loaded; fail on the first error; never
    * update an existing element, so conflicting content is detected rather than replaced; explicit
    * relationship IDs.
    */
  val Default: LoaderParameters = LoaderParameters("opencypher", LoadMode.Resume, true, false, true)
}

/** One load file as listed in the load manifest. */
final case class LoadManifestFile(
    fileName: String,
    kind: String,
    classWire: String,
    relativeKey: String,
    contentChecksum: String,
    byteLength: Long,
    rowCount: Long
) {
  def toWire: WireValue =
    Enc.obj(
      "fileName" -> Enc.str(fileName),
      "kind" -> Enc.str(kind),
      "class" -> Enc.str(classWire),
      "relativeKey" -> Enc.str(relativeKey),
      "contentChecksum" -> Enc.str(contentChecksum),
      "byteLength" -> Enc.long(byteLength),
      "rowCount" -> Enc.long(rowCount)
    )
}

/** The manifest of one Neptune load (`storage-neptune-load-manifest-v1`): files with checksums and
  * row counts, the run, snapshot, schema and policy revisions, the window, the loader parameters,
  * the source prefix, and the status of every required edge class. Stored as pretty canonical JSON,
  * create-only, next to the load files.
  */
final case class NeptuneLoadManifest(
    runId: RunId,
    snapshot: String,
    schemaRevision: String,
    policyRevision: String,
    window: TimeWindow,
    parameters: LoaderParameters,
    sourcePrefix: String,
    files: Vector[LoadManifestFile]
) {

  def toWire: WireValue =
    Enc.obj(
      "schemaVersion" -> Enc.str(NeptuneLoadManifest.SchemaVersion),
      "runId" -> Enc.str(runId.value),
      "snapshot" -> Enc.str(snapshot),
      "schemaRevision" -> Enc.str(schemaRevision),
      "policyRevision" -> Enc.str(policyRevision),
      "window" -> TimeWindow.toWire(window),
      "loaderParameters" -> parameters.toWire,
      "sourcePrefix" -> Enc.str(sourcePrefix),
      "files" -> Enc.array(files)(_.toWire),
      "nodeCount" -> Enc.long(files.filter(_.kind == "nodes").map(_.rowCount).sum),
      "relationshipCount" -> Enc.long(files.filter(_.kind == "relationships").map(_.rowCount).sum),
      "edgeClassStatus" -> Enc.array(EdgeClassBindings.all) { b =>
        Enc.obj(
          "edgeClass" -> Enc.str(b.edgeClass.wire),
          "status" -> Enc.str(b.status.wire),
          "rows" -> Enc.long(
            files
              .filter(f => f.kind == "relationships" && f.classWire == b.edgeClass.wire)
              .map(_.rowCount)
              .sum
          )
        )
      }
    )

  def bytes: ByteContent = ByteContent.utf8(CanonicalJson.pretty(toWire))
}

object NeptuneLoadManifest {
  val SchemaVersion = "storage-neptune-load-manifest-v1"
}
