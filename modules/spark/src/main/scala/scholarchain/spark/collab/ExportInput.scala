package scholarchain.spark.collab

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

import org.apache.hadoop.fs.Path
import org.apache.spark.sql.SparkSession

import scholarchain.domain.{GraphExportManifest, IdHash}
import scholarchain.spark.GraphExportReader
import scholarchain.spark.GraphExportReader.ValidatedExport

/** Projects one validated J09 export into the flat graph input. `GraphExportReader.open` is reused
  * unchanged; this adapter only maps each validated core record to a flat Spark-local row in a
  * narrow `map`, so no core record is shuffled (SP-0 R3).
  *
  * Reuse boundary: the export is mention level. It carries no researcher, so researchers arrive
  * through a separate `MentionMapping` joined on mentionId. The work universe is the DBLP works of
  * this one export (human decision 2, record 07).
  */
object ExportInput {

  val WorkUniverse: String =
    "DBLP works of one J09 export; canonical work = J09 workId (identity-v0); non-DBLP works are " +
      "not added"

  /** Opens and validates the export, then projects it. A reader refusal is INPUT_REFUSED. */
  def open(spark: SparkSession, exportRoot: Path): Either[CollabRefusal, CollabInput] =
    GraphExportReader.open(spark, exportRoot) match {
      case Left(r) =>
        Left(CollabRefusal(CollabRefusal.InputRefused, r.code.wire + ": " + r.detail))
      case Right(v) => Right(project(spark, v, Some(manifestSha256(spark, v.exportRoot))))
    }

  /** The SHA-256 of the manifest bytes, read on the driver (metadata, as the reader does). */
  def manifestSha256(spark: SparkSession, root: Path): String = {
    val path = new Path(root, GraphExportManifest.FileName)
    val fs = path.getFileSystem(spark.sparkContext.hadoopConfiguration)
    val in = fs.open(path)
    try {
      val out = new ByteArrayOutputStream()
      val buffer = new Array[Byte](1 << 16)
      var n = in.read(buffer)
      while (n >= 0) {
        out.write(buffer, 0, n)
        n = in.read(buffer)
      }
      "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(out.toByteArray))
    } finally in.close()
  }

  def project(
      spark: SparkSession,
      v: ValidatedExport,
      manifestSha: Option[String]
  ): CollabInput = {
    import spark.implicits._
    val m = v.manifest
    val works = v.works.map { w =>
      WorkIn(
        w.workId.value,
        w.year,
        w.source.wire,
        w.sourceRecordId,
        w.provenance.runId.value,
        w.provenance.policyVersion.getOrElse("")
      )
    }
    val mentions = v.authorships.map { a =>
      MentionIn(
        a.workId.value,
        a.mentionId.value,
        a.position,
        a.year,
        a.provenance.sources.headOption.map(_.recordId).getOrElse(""),
        a.provenance.runId.value
      )
    }
    val pairs = v.pairs.map(p =>
      MentionPairIn(p.workId.value, p.mentionIdA.value, p.mentionIdB.value, p.year)
    )
    CollabInput(
      spark.createDataset(works),
      spark.createDataset(mentions),
      Some(spark.createDataset(pairs)),
      InputProvenance(
        kind = InputProvenance.KindJ09Export,
        root = Some(v.exportRoot.toString),
        manifestSha256 = manifestSha,
        exportRunId = Some(m.run.exportRunId.value),
        upstreamRunId = m.run.upstream.runId.value,
        snapshot = m.run.upstream.snapshot,
        source = m.content.source.wire,
        evidenceClass = m.content.evidenceClass.wire,
        exportPolicyVersion = Some(m.content.exportPolicyVersion),
        upstreamPolicyVersion = m.content.upstreamPolicyVersion,
        workUniverse = WorkUniverse
      )
    )
  }
}
