// SP-G4-3 content comparison of two fixture-run output trees (read-only). Fixture data only.
import java.io.File
import org.apache.spark.sql.functions.col
val base = "/home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/sp-g4-3"
val spark = scholarchain.spark.collab.LocalSpark.session("sp-g4-3-compare")
val uuid = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
def files(root: File): Vector[File] =
  if (root.isDirectory) root.listFiles.toVector.sortBy(_.getName).flatMap(files) else Vector(root)
def norm(root: File, f: File): String = root.toPath.relativize(f.toPath).toString.replaceAll(uuid, "UUID")
val out = new StringBuilder
for ((label, x, y) <- Seq(("pre-vs-post", "pre", "post"), ("post-vs-post2", "post", "post2")); d <- Seq("core", "w7", "s2")) {
  val rx = new File(base + "/" + x + "/" + d); val ry = new File(base + "/" + y + "/" + d)
  if (rx.isDirectory && ry.isDirectory) {
    val px = files(rx).filter(_.getName.endsWith(".parquet")).map(f => norm(rx, f) -> f).toMap
    val py = files(ry).filter(_.getName.endsWith(".parquet")).map(f => norm(ry, f) -> f).toMap
    var same = 0; var orderOnly = 0; var differ = 0; val missing = (px.keySet ++ py.keySet) -- (px.keySet intersect py.keySet)
    for (k <- (px.keySet intersect py.keySet).toVector.sorted) {
      val a = spark.read.parquet(px(k).getPath).collect().toVector.map(_.toString)
      val b = spark.read.parquet(py(k).getPath).collect().toVector.map(_.toString)
      if (a == b) same += 1
      else if (a.sorted == b.sorted) { orderOnly += 1; out ++= s"  ORDER-ONLY $label $d $k rows ${a.size}\n" }
      else { differ += 1; out ++= s"  CONTENT-DIFFERS $label $d $k\n" }
    }
    out ++= s"SUMMARY $label $d parquetFiles ${px.size}/${py.size} identicalRowsInOrder $same sameRowsOtherOrder $orderOnly contentDiffers $differ unmatchedPaths ${missing.size}\n"
  } else out ++= s"SKIP $label $d (missing tree)\n"
}
print(out.toString)
java.nio.file.Files.write(java.nio.file.Paths.get(base + "/content-compare.txt"), out.toString.getBytes("UTF-8"))
spark.stop()
