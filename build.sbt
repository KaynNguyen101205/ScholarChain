// ScholarChain build definition.
//
// Build environment inputs:
// - sbt must run on the Java release named by the `java` ledger key. Select it on the sbt command
//   line, for example `sbt -java-home <JDK home> check`. `checkJdk` fails on any other release.
// - The build reads no environment variables and no system properties other than the JVM's own
//   java.specification.version. Nothing in the build depends on the working directory.
// - The sbt runner has its own inputs, such as JAVA_HOME and SBT_OPTS. They select the JVM that
//   runs sbt and are not read by this build.
//
// Every version comes from project/versions.properties. The only copies are the two mirrors that
// checkVersionMirrors verifies: sbt.version in project/build.properties and version in
// .scalafmt.conf.

lazy val ledger = settingKey[Ledger]("The parsed version ledger, project/versions.properties.")
lazy val checkJdk = taskKey[Unit]("Fails unless sbt runs on the ledger's Java release.")
lazy val checkVersionMirrors = taskKey[Unit]("Fails when a version mirror differs from the ledger.")
lazy val checkScalaBoundary =
  taskKey[Unit]("Fails when the module graph or an application classpath breaks the boundary.")
lazy val markTestRun =
  taskKey[Unit]("Runs all tests, then writes .claude/.last-test-run on success.")
lazy val dockerPreflight =
  taskKey[Unit]("Fails unless the services image would have an entrypoint.")

ThisBuild / ledger := Ledger.load((ThisBuild / baseDirectory).value / "project/versions.properties")

// Each project sets exactly one Scala version, so `+` has nothing to cross over.
lazy val scala3Project = Seq(
  scalaVersion := ledger.value("scala3"),
  crossScalaVersions := Seq(scalaVersion.value),
  scalacOptions ++= Seq("-release", ledger.value("java"))
)

// No -release here. Scala 2.12 emits Java 8 class files whatever is requested, and that bytecode
// runs on the required Java release.
lazy val scala212Project = Seq(
  scalaVersion := ledger.value("scala212"),
  crossScalaVersions := Seq(scalaVersion.value)
)

lazy val commonSettings = Seq(
  organization := "scholarchain",
  version := ledger.value("scholarchain"),
  scalacOptions ++= Seq("-deprecation", "-feature", "-encoding", "UTF-8"),
  publish / skip := true
)

lazy val testedProject = commonSettings ++ Seq(
  libraryDependencies += "org.scalatest" %% "scalatest" % ledger.value("scalatest") % Test
)

// modules/core is one logical module with two build variants. Both use this dependency list, and
// only the Scala suffix differs.
lazy val coreDependencies = Seq(
  libraryDependencies += "com.lihaoyi" %% "upickle" % ledger.value("upickle"),
  // A Java artifact with no Scala suffix, so both variants resolve the same jar.
  libraryDependencies += "com.typesafe" % "config" % ledger.value("typesafeConfig")
)

// Both variants read the shared roots plus their own version-specific root, and nothing else. A
// base directory is not a source root here: core212's is ignored by Git, so a stray file there
// would compile into the Spark job jar without appearing in any review.
def coreRoots(versionRoot: String): Seq[Setting[_]] = {
  def wire(config: Configuration, tree: String): Seq[Setting[_]] = Seq(
    config / unmanagedSourceDirectories := {
      val src = (ThisBuild / baseDirectory).value / "modules/core/src" / tree
      Seq(src / "scala", src / versionRoot)
    },
    config / unmanagedResourceDirectories := {
      val src = (ThisBuild / baseDirectory).value / "modules/core/src" / tree
      Seq(src / "resources")
    }
  )
  Seq(sourcesInBase := false) ++ wire(Compile, "main") ++ wire(Test, "test")
}

// Files that describe one input jar and are false or harmful in the assembled jar. Names match
// without case, as the JAR format does, and only directly under META-INF.
// - MANIFEST.MF: the assembly writes its own.
// - INDEX.LIST: lists the input jar's own contents, so it would misdirect class loading.
// - Signature files: they sign the input's bytes, and a stale signature stops the jar from loading.
lazy val jarSignature = """(?i)[^/]+\.(SF|DSA|RSA|EC)|SIG-[^/]+""".r.pattern
def describesInputJar(name: String): Boolean =
  name.equalsIgnoreCase("MANIFEST.MF") || name.equalsIgnoreCase("INDEX.LIST") ||
    jarSignature.matcher(name).matches

// LICENSE, NOTICE, and README files, as whole names only. The plugin's own test also takes names
// such as notice.json and License.tasty, which would move them and hide a conflict between them.
lazy val noticeFile = """(?i)(README|LICEN[CS]E|NOTICE|COPYING)(\.(txt|md|rst|html?))?""".r.pattern

// Job jars. A Spark or Hadoop class never enters a jar, because both are Provided. The rules below
// are the whole list of what is discarded. Everything else is kept or stops the assembly:
// - Service descriptors merge by distinct lines, so every implementation stays registered.
// - A module descriptor describes one input, and job jars run on the class path, which ignores it.
// - Notice files are renamed per input jar, so each input's license and notice text stays.
// - All other META-INF content, including native libraries, multi-release classes, Maven metadata,
//   and plugin data such as Log4j2Plugins.dat, uses deduplicate. A single source is kept, identical
//   copies collapse, and different bytes stop the assembly and name both jars. The plugin default
//   is not used here because it discards some of this content, even from a single source.
// - Outside META-INF the plugin default applies, so reference.conf files concatenate, but its
//   renames become deduplicate, so a conflict in any class or resource stops the assembly.
// Input manifests are discarded, so the assembled manifest must declare Multi-Release itself, or
// the JVM ignores what is kept under META-INF/versions.
lazy val jobArtifact = Seq(
  assembly / assemblyMergeStrategy ~= { pluginDefault =>
    {
      case PathList("META-INF", "services", _*) => MergeStrategy.filterDistinctLines
      case PathList("META-INF", name) if describesInputJar(name)          => MergeStrategy.discard
      case PathList("META-INF", "versions", _, "module-info.class")       => MergeStrategy.discard
      case "module-info.class"                                            => MergeStrategy.discard
      case PathList(parts @ _*) if noticeFile.matcher(parts.last).matches =>
        MergeStrategy.rename
      case PathList("META-INF", _*) => MergeStrategy.deduplicate
      case path                     =>
        pluginDefault(path) match {
          case MergeStrategy.rename => MergeStrategy.deduplicate
          case strategy             => strategy
        }
    }
  },
  assembly / packageOptions += Package.ManifestAttributes("Multi-Release" -> "true")
)

// The module opens that Spark needs on the required Java release, from Spark's JavaModuleOptions.
lazy val sparkTestJvmOptions = Seq(
  "java.base/java.io",
  "java.base/java.lang",
  "java.base/java.lang.invoke",
  "java.base/java.lang.reflect",
  "java.base/java.net",
  "java.base/java.nio",
  "java.base/java.util",
  "java.base/java.util.concurrent",
  "java.base/java.util.concurrent.atomic",
  "java.base/sun.nio.ch",
  "java.base/sun.nio.cs",
  "java.base/sun.security.action",
  "java.base/sun.util.calendar",
  "java.security.jgss/sun.security.krb5"
).map(module => s"--add-opens=$module=ALL-UNNAMED")

lazy val core = project
  .in(file("modules/core"))
  .settings(scala3Project, testedProject, coreDependencies, coreRoots("scala-3"))

// core212 has no source of its own. Its base directory holds generated output only.
lazy val core212 = project
  .in(file(".variants/core212"))
  .settings(scala212Project, testedProject, coreDependencies, coreRoots("scala-2.12"))

lazy val hadoop = project
  .in(file("modules/hadoop"))
  .dependsOn(core)
  .settings(
    scala3Project,
    testedProject,
    jobArtifact,
    // The API jar relocates its third-party classes into the runtime jar, so it cannot load alone.
    libraryDependencies ++= Seq(
      "org.apache.hadoop" % "hadoop-client-api" % ledger.value("hadoop") % Provided,
      "org.apache.hadoop" % "hadoop-client-runtime" % ledger.value("hadoop") % Provided
    ),
    // Independent Hadoop tests compile here against this project's Test classpath, so they need no
    // sbt project of their own. They stay out of the job jar, which reads the Runtime classpath.
    // sbt skips a root that does not exist.
    Test / unmanagedSourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/hadoop/src/test/scala",
    Test / unmanagedResourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/hadoop/src/test/resources"
  )

lazy val entityResolution = project
  .in(file("modules/entity-resolution"))
  .dependsOn(core)
  .settings(scala3Project, testedProject)

lazy val sparkAnalytics = project
  .in(file("modules/spark"))
  .dependsOn(core212 % "compile->compile;test->test")
  .settings(
    scala212Project,
    testedProject,
    jobArtifact,
    // EMR supplies the Scala library and Spark, so the job jar carries neither.
    assembly / assemblyOption ~= (_.withIncludeScala(false)),
    libraryDependencies += "org.apache.spark" %% "spark-sql" % ledger.value("spark") % Provided,
    Test / fork := true,
    Test / parallelExecution := false,
    Test / javaOptions ++= sparkTestJvmOptions,
    // Independent Spark tests compile here against this project's Test classpath, so they need no
    // sbt project of their own. They stay out of the job jar, which reads the Runtime classpath.
    // sbt skips a root that does not exist.
    Test / unmanagedSourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/spark/src/test/scala",
    Test / unmanagedResourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/spark/src/test/resources"
  )

lazy val storage = project
  .in(file("modules/storage"))
  .dependsOn(core)
  .settings(
    scala3Project,
    testedProject,
    // Independent storage tests compile here against this project's Test classpath, so they need no
    // sbt project of their own. sbt skips a root that does not exist.
    Test / unmanagedSourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/storage/src/test/scala",
    Test / unmanagedResourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/storage/src/test/resources"
  )

lazy val rag = project
  .in(file("modules/rag"))
  .dependsOn(core, storage)
  .settings(
    scala3Project,
    testedProject,
    // Independent embedding tests compile here against this project's Test classpath, which
    // includes storage, so they need no sbt project of their own. sbt skips a root that does not
    // exist.
    Test / unmanagedSourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/embedding/src/test/scala",
    Test / unmanagedResourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/embedding/src/test/resources",
    // Independent RAG runtime tests compile here against this project's Test classpath, so they
    // need no sbt project of their own. sbt skips a root that does not exist.
    Test / unmanagedSourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/rag-runtime/src/test/scala",
    Test / unmanagedResourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/adversarial/rag-runtime/src/test/resources"
  )

lazy val services = project
  .in(file("modules/services"))
  .dependsOn(core, storage, rag)
  .enablePlugins(JavaAppPackaging, DockerPlugin)
  .settings(
    scala3Project,
    testedProject,
    // Independent REST service tests compile here against this project's Test classpath, so they
    // need no sbt project of their own. sbt skips a root that does not exist.
    Test / unmanagedSourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/integration/services/src/test/scala",
    Test / unmanagedResourceDirectories +=
      (ThisBuild / baseDirectory).value / "tests/integration/services/src/test/resources",
    dockerBaseImage := ledger.value("containerBaseImage"),
    dockerRepository := None,
    dockerUpdateLatest := false,
    Docker / daemonUser := "scholarchain",
    Docker / daemonUserUid := Some("1001"),
    Universal / javaOptions ++= Seq(
      "-J-XX:InitialRAMPercentage=50.0",
      "-J-XX:MaxRAMPercentage=75.0"
    ),
    dockerPreflight := {
      if ((Compile / mainClass).value.isEmpty)
        sys.error(
          "dockerLocal: services has no single main class, so an image would have no entrypoint. " +
            "No image was built."
        )
    }
  )

lazy val contractTests = project
  .in(file("tests/contracts"))
  .dependsOn(core % "test->compile;test->test")
  .settings(
    scala3Project,
    testedProject,
    Compile / unmanagedSourceDirectories := Nil,
    Compile / unmanagedResourceDirectories := Nil,
    packageBin / publishArtifact := false,
    packageDoc / publishArtifact := false,
    packageSrc / publishArtifact := false
  )

// The one definition of the projects that must run at least one test.
lazy val requiredTestProjects = Seq(core, core212, hadoop, sparkAnalytics, storage, contractTests)

lazy val projectTestOutcome = Def.task(thisProject.value.id -> (Test / executeTests).value)

// The inputs of checkScalaBoundary. Only the application configurations are read here. The sbt and
// plugin classpaths belong to the meta-build and are not part of this boundary.
lazy val everyProject = ScopeFilter(inAggregates(ThisProject, includeRoot = true))
lazy val applicationProjects = ScopeFilter(inAggregates(ThisProject, includeRoot = false))

lazy val projectScala = Def.task(
  ScalaBoundary.ProjectScala(thisProject.value.id, scalaVersion.value, crossScalaVersions.value)
)

lazy val projectClasspaths = Def.task {
  def entries(classpath: Classpath) =
    classpath.map(entry => ScalaBoundary.Entry(entry.data, entry.get(moduleID.key)))
  ScalaBoundary.ProjectClasspaths(
    thisProject.value.id,
    target.value,
    Map(
      "Compile" -> entries((Compile / fullClasspath).value),
      "Runtime" -> entries((Runtime / fullClasspath).value),
      "Test" -> entries((Test / fullClasspath).value)
    )
  )
}

// Aggregation here only forwards commands to the listed projects. It is not a code dependency:
// root has no dependsOn, and no module's classpath changes because of this list.
lazy val root = project
  .in(file("."))
  .aggregate(
    core,
    core212,
    hadoop,
    entityResolution,
    sparkAnalytics,
    storage,
    rag,
    services,
    contractTests
  )
  .settings(
    scala3Project,
    commonSettings,
    name := "scholarchain",
    sourcesInBase := false,
    checkJdk := {
      val expected = ledger.value("java")
      val actual = sys.props("java.specification.version")
      if (actual != expected)
        sys.error(
          s"sbt is running on Java $actual, and this build requires Java $expected. " +
            "Select the JDK with: sbt -java-home <JDK home> <command>"
        )
    },
    checkVersionMirrors := {
      val problems = VersionMirrors.problems((ThisBuild / baseDirectory).value)
      if (problems.nonEmpty)
        sys.error(problems.mkString("version mirror check failed:\n", "\n", ""))
    },
    // The graph is read from settings first, so a wrong edge is named before any resolution or
    // compile error that it would cause.
    checkScalaBoundary := Def.taskDyn {
      val graph = buildDependencies.value.classpath.map { case (project, dependencies) =>
        project.project -> dependencies
          .map(edge => ScalaBoundary.Edge(edge.project.project, edge.configuration))
          .toSet
      }
      val versions = ledger.value
      val problems =
        ScalaBoundary.graphProblems(graph, projectScala.all(everyProject).value, versions)
      if (problems.nonEmpty) Def.task[Unit](ScalaBoundary.report(problems))
      else
        Def.task[Unit] {
          val log = streams.value.log
          val classpaths = projectClasspaths.all(applicationProjects).value
          ScalaBoundary.report(ScalaBoundary.classpathProblems(classpaths, versions))
          val count = classpaths.map(_.classpaths.size).sum
          log.info(s"checkScalaBoundary: ${classpaths.size} projects, $count classpaths, clean")
        }
    }.value,
    // executeTests is the uncached task under `test`. It is a dependency of this task, so the tests
    // run on every call, and the body below runs only after all of them finish. A compile error or
    // a crashed test task stops this task before the body.
    markTestRun := {
      checkJdk.value
      checkScalaBoundary.value
      val log = streams.value.log
      val outcomes = projectTestOutcome
        .all(ScopeFilter(inAggregates(ThisProject, includeRoot = false)))
        .value
        .toMap
      outcomes.toSeq.sortBy(_._1).foreach { case (project, output) =>
        log.info(s"markTestRun: $project ran ${TestGate.executed(output)} tests: ${output.overall}")
      }
      val problems = TestGate.problems(outcomes, requiredTestProjects.map(_.id))
      if (problems.nonEmpty)
        sys.error(problems.mkString("markTestRun failed, marker not written:\n", "\n", ""))
      TestGate.writeMarker((ThisBuild / baseDirectory).value / ".claude/.last-test-run")
    }
  )

addCommandAlias("fmt", ";scalafmtAll;scalafmtSbt")
addCommandAlias(
  "check",
  ";checkJdk;checkVersionMirrors;scalafmtCheckAll;scalafmtSbtCheck;checkScalaBoundary" +
    ";Test/compile;markTestRun"
)
addCommandAlias(
  "packageJobs",
  ";checkJdk;checkVersionMirrors;checkScalaBoundary;hadoop/assembly;sparkAnalytics/assembly"
)
addCommandAlias("dockerLocal", ";checkJdk;services/dockerPreflight;services/Docker/publishLocal")
