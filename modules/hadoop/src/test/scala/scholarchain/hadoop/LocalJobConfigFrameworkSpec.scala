package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

// The MapReduce framework switch of LocalJobConfig. The default stays the local runner; `yarn` is selected only by the
// exact value "yarn" of the system property, reads the cluster's yarn-site.xml and mapred-site.xml from a directory
// (core-site.xml only for the HDFS staging path), keeps the local default file system, and every job ships the assembly jar through
// applyCommon. SYNTHETIC configuration files under a temporary directory; no cluster is contacted.
class LocalJobConfigFrameworkSpec extends AnyFunSuite {
  private val Prop = LocalJobConfig.FrameworkProperty
  private val DirProp = LocalJobConfig.ClusterConfDirProperty

  private def withProps[A](kv: (String, Option[String])*)(body: => A): A = {
    val old = kv.map((k, _) => k -> Option(System.getProperty(k)))
    kv.foreach { case (k, v) => v.fold(System.clearProperty(k))(System.setProperty(k, _)); () }
    try body
    finally
      old.foreach { case (k, v) => v.fold(System.clearProperty(k))(System.setProperty(k, _)); () }
  }

  private def tmp(): Path = Files.createTempDirectory("fwspec")

  test("no property: local runner, local file system, unchanged defaults") {
    withProps(Prop -> None) {
      val conf = LocalJobConfig.forRun(tmp())
      assert(conf.get("mapreduce.framework.name") == "local")
      assert(conf.get("fs.defaultFS") == "file:///")
      assert(!LocalJobConfig.yarnRequested)
    }
  }

  test("only the exact value yarn selects yarn") {
    for (v <- Seq("YARN", "yarn ", "true", "local", "")) {
      withProps(Prop -> Some(v)) {
        assert(!LocalJobConfig.yarnRequested, s"value '$v'")
        assert(LocalJobConfig.forRun(tmp()).get("mapreduce.framework.name") == "local")
      }
    }
  }

  test(
    "yarn: framework, staging and default file system on the cluster HDFS, cluster files read, no retries"
  ) {
    val cluster = tmp()
    Files.write(
      cluster.resolve("yarn-site.xml"),
      "<configuration><property><name>yarn.resourcemanager.address</name><value>rm.example:8032</value></property></configuration>"
        .getBytes(StandardCharsets.UTF_8)
    )
    Files.write(
      cluster.resolve("core-site.xml"),
      "<configuration><property><name>fs.defaultFS</name><value>hdfs://nn.example:8020</value></property></configuration>"
        .getBytes(StandardCharsets.UTF_8)
    )
    val run = tmp()
    withProps(Prop -> Some("yarn"), DirProp -> Some(cluster.toString)) {
      val conf = LocalJobConfig.forRun(run)
      assert(conf.get("mapreduce.framework.name") == "yarn")
      assert(conf.get("yarn.resourcemanager.address") == "rm.example:8032")
      // core-site.xml names HDFS: the staging area and the default file system (the YARN client checks staging paths
      // against it) are the cluster's HDFS; data paths stay fully qualified file: URIs.
      assert(conf.get("fs.defaultFS") == "hdfs://nn.example:8020")
      assert(conf.getInt("mapreduce.map.maxattempts", -1) == 1)
      assert(conf.getInt("mapreduce.reduce.maxattempts", -1) == 1)
      assert(conf.getInt("mapreduce.am.max-attempts", -1) == 1)
      assert(!conf.getBoolean("mapreduce.job.ubertask.enable", true))
      assert(
        conf.get(
          "yarn.app.mapreduce.am.staging-dir"
        ) == "hdfs://nn.example:8020/tmp/hadoop-yarn/staging"
      )
      assert(conf.get("fs.permissions.umask-mode") == "000")
    }
  }

  test("yarn without an HDFS core-site.xml keeps the staging directory under the run directory") {
    val cluster = tmp()
    Files.write(
      cluster.resolve("core-site.xml"),
      "<configuration><property><name>fs.defaultFS</name><value>file:///</value></property></configuration>"
        .getBytes(StandardCharsets.UTF_8)
    )
    for (dirWithCore <- Seq(cluster, tmp())) {
      val run = tmp()
      withProps(Prop -> Some("yarn"), DirProp -> Some(dirWithCore.toString)) {
        val conf = LocalJobConfig.forRun(run)
        assert(conf.get("yarn.app.mapreduce.am.staging-dir").startsWith(run.toString))
        assert(conf.get("fs.defaultFS") == "file:///")
      }
    }
  }

  test("the local runner never gets an HDFS staging path or an opened mode mask") {
    withProps(Prop -> None) {
      val conf = LocalJobConfig.forRun(tmp())
      assert(
        conf.get("yarn.app.mapreduce.am.staging-dir") == null || !conf
          .get("yarn.app.mapreduce.am.staging-dir")
          .startsWith("hdfs://")
      )
      assert(
        conf.get("fs.permissions.umask-mode") == null || conf.get(
          "fs.permissions.umask-mode"
        ) != "000"
      )
    }
  }

  test(
    "the framework variable does not start with SCHOLARCHAIN_ (the configuration loader refuses those)"
  ) {
    assert(!LocalJobConfig.FrameworkEnv.startsWith("SCHOLARCHAIN_"))
  }

  test("yarn with a missing cluster directory still builds a configuration") {
    val missing = tmp().resolve("absent")
    withProps(Prop -> Some("yarn"), DirProp -> Some(missing.toString)) {
      val conf = LocalJobConfig.forRun(tmp())
      assert(conf.get("mapreduce.framework.name") == "yarn")
    }
  }

  test("applyCommon ships the assembly jar: the job jar is the one holding StableKeyPartitioner") {
    val job = Job.getInstance(LocalJobConfig.forRun(tmp()), "fwspec")
    LocalJobConfig.applyCommon(job, 1)
    assert(job.getPartitionerClass == classOf[StableKeyPartitioner])
    // setJarByClass records the jar that holds the class; under sbt the class is in a classes directory, so no jar is recorded.
    val src = classOf[StableKeyPartitioner].getProtectionDomain.getCodeSource.getLocation.getPath
    if (src.endsWith(".jar")) assert(job.getJar == src) else assert(job.getJar == null)
  }
}
