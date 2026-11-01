import java.io.File

import sbt.ModuleID

/** The ratified module graph and Scala boundary from CLAUDE.md, as an executable check. */
object ScalaBoundary {

  /** A dependency between projects, with its sbt configuration mapping. */
  final case class Edge(to: String, configuration: Option[String]) {
    def testOnly: Boolean = configuration.exists(!_.contains("compile->"))
  }

  /** One classpath entry. Internal entries are found by path, external ones by module. */
  final case class Entry(path: File, module: Option[ModuleID])

  final case class ProjectScala(id: String, version: String, crossVersions: Seq[String])

  final case class ProjectClasspaths(
      id: String,
      target: File,
      classpaths: Map[String, Seq[Entry]]
  )

  private sealed abstract class ScalaLine(val ledgerKey: String, val suffix: String)
  private case object Scala3 extends ScalaLine("scala3", "_3")
  private case object Scala212 extends ScalaLine("scala212", "_2.12")

  private final case class Ratified(line: ScalaLine, edges: Set[Edge])

  private val sparkEdge = Some("compile->compile;test->test")
  private val contractEdge = Some("test->compile;test->test")

  private def compileEdges(projects: String*): Set[Edge] =
    projects.map(Edge(_, None)).toSet

  // The table in CLAUDE.md. Changing it is a constitutional change first.
  private val ratified: Map[String, Ratified] = Map(
    "root" -> Ratified(Scala3, Set.empty),
    "core" -> Ratified(Scala3, Set.empty),
    "core212" -> Ratified(Scala212, Set.empty),
    "hadoop" -> Ratified(Scala3, compileEdges("core")),
    "entityResolution" -> Ratified(Scala3, compileEdges("core")),
    "sparkAnalytics" -> Ratified(Scala212, Set(Edge("core212", sparkEdge))),
    "storage" -> Ratified(Scala3, compileEdges("core")),
    "rag" -> Ratified(Scala3, compileEdges("core", "storage")),
    "services" -> Ratified(Scala3, compileEdges("core", "storage", "rag")),
    "contractTests" -> Ratified(Scala3, Set(Edge("core", contractEdge)))
  )

  // Runtime-supplied organizations, and the projects that may compile against them.
  private val providedOrganizations: Map[String, Set[String]] = Map(
    "org.apache.hadoop" -> Set("hadoop", "sparkAnalytics"),
    "org.apache.spark" -> Set("sparkAnalytics")
  )

  private val testOrganizations = Set("org.scalatest", "org.scalactic")
  private val scalaOrganization = "org.scala-lang"

  // Scala publishes its version at the end of a module name, so every pattern below must match to
  // the end of the name. An end-anchored name is all the evidence there is: resolved metadata does
  // not say whether a module holds Scala. A Java artifact literally named x_3 or x_2.12.5 therefore
  // counts as a Scala artifact. The boundary fails it on any project of another Scala version.
  private val binary = """(?:3|2\.1[0-3])"""
  private val full = """(?:3\.\d+\.\d+|2\.1[0-3]\.\d+)(?:-[0-9A-Za-z.+-]+)?"""
  private val SbtPluginName = (""".+(_""" + binary + """_(?:0\.13|1\.\d+))""").r
  private val PlatformName =
    (""".+(_(?:sjs|native)\d+(?:\.\d+)*_(?:""" + full + "|" + binary + "))").r
  private val FullName = (""".+_(""" + full + ")").r
  private val BinaryName = (""".+(_""" + binary + ")").r

  /** Stops the task with every problem listed. An empty list does nothing. */
  def report(problems: Seq[String]): Unit =
    if (problems.nonEmpty)
      sys.error(problems.sorted.mkString("Scala boundary check failed:\n", "\n", ""))

  /** Compares the sbt project graph and Scala versions with the ratified table. */
  def graphProblems(
      graph: Map[String, Set[Edge]],
      scala: Seq[ProjectScala],
      ledger: Ledger
  ): Seq[String] = {
    val unknown = graph.keySet.diff(ratified.keySet).toSeq.map { project =>
      s"$project: project is not in the ratified module table"
    }
    val absent = ratified.keySet.diff(graph.keySet).toSeq.map { project =>
      s"$project: ratified project is missing from the build"
    }
    val edges = graph.toSeq.flatMap { case (project, actual) =>
      ratified.get(project).toSeq.flatMap { expected =>
        val extra = actual.diff(expected.edges).toSeq.map { edge =>
          s"$project: dependency on ${edge.to} (${describe(edge)}) is not ratified"
        }
        val missing = expected.edges.diff(actual).toSeq.map { edge =>
          s"$project: ratified dependency on ${edge.to} (${describe(edge)}) is missing"
        }
        extra ++ missing
      }
    }
    val versions = scala.flatMap { project =>
      ratified.get(project.id).toSeq.flatMap { expected =>
        val version = ledger(expected.line.ledgerKey)
        val wrong =
          if (project.version == version) None
          else Some(s"${project.id}: scalaVersion ${project.version}, expected $version")
        val cross =
          if (project.crossVersions == Seq(version)) None
          else
            Some(
              s"${project.id}: crossScalaVersions ${project.crossVersions.mkString(", ")}, " +
                s"expected only $version"
            )
        wrong.toSeq ++ cross
      }
    }
    unknown ++ absent ++ edges ++ versions
  }

  private def describe(edge: Edge): String = edge.configuration.getOrElse("compile")

  /** Checks every application classpath. Call this only after graphProblems returns nothing. */
  def classpathProblems(projects: Seq[ProjectClasspaths], ledger: Ledger): Seq[String] =
    projects.flatMap { project =>
      project.classpaths.toSeq.flatMap { case (config, entries) =>
        val (internal, external) = entries.partition(entry => ownerOf(entry, projects).isDefined)
        val owners = internal.flatMap(ownerOf(_, projects)).toSet
        internalProblems(project.id, config, owners) ++
          external.flatMap(externalProblems(project.id, config, _, ledger)) ++
          requiredLibraryProblems(project.id, config, external)
      }
    }

  private def ownerOf(entry: Entry, projects: Seq[ProjectClasspaths]): Option[String] =
    projects.find(project => entry.path.toPath.startsWith(project.target.toPath)).map(_.id)

  /** The projects whose output belongs on a classpath of this project in this configuration. */
  private def expectedOwners(project: String, config: String): Set[String] = {
    def closure(from: String): Set[String] =
      ratified(from).edges.filterNot(_.testOnly).flatMap(edge => closure(edge.to) + edge.to)
    val direct = ratified(project).edges.filter(edge => config == "Test" || !edge.testOnly)
    direct.flatMap(edge => closure(edge.to) + edge.to) + project
  }

  private def internalProblems(
      project: String,
      config: String,
      owners: Set[String]
  ): Seq[String] = {
    val expected = expectedOwners(project, config)
    owners.diff(expected).toSeq.map(owner => s"$project / $config: unexpected output of $owner") ++
      expected.diff(owners).toSeq.map(owner => s"$project / $config: missing output of $owner")
  }

  private def externalProblems(
      project: String,
      config: String,
      entry: Entry,
      ledger: Ledger
  ): Seq[String] =
    entry.module match {
      case None         => Seq(s"$project / $config: entry ${entry.path} has no resolved module")
      case Some(module) =>
        val id = s"${module.organization}:${module.name}:${module.revision}"
        def problem(reason: String) = s"$project / $config: artifact $id: $reason"
        val line = ratified(project).line
        val suffix = crossProblem(module.name, line, ledger(line.ledgerKey)).map(problem)
        val scalaLibrary =
          if (module.organization != scalaOrganization || !module.name.startsWith("scala-")) None
          else if (line == Scala212 && module.revision != ledger("scala212"))
            Some(problem(s"expected Scala ${ledger("scala212")}"))
          // Scala 3 uses the Scala 2.13 standard library at run time, by design.
          else if (line == Scala3 && !module.revision.startsWith("2.13."))
            Some(problem("expected the Scala 2.13 standard library used by Scala 3"))
          else None
        val scala3Library =
          if (module.name != "scala3-library_3" || module.revision == ledger("scala3")) None
          else Some(problem(s"expected Scala ${ledger("scala3")}"))
        val provided = providedOrganizations.get(module.organization).flatMap { allowed =>
          if (!allowed(project)) Some(problem("runtime-provided artifact in a project without it"))
          else if (config == "Runtime") Some(problem("Provided artifact on the Runtime classpath"))
          else None
        }
        val testLibrary =
          if (config == "Test" || !testOrganizations(module.organization)) None
          else Some(problem("test library outside the Test classpath"))
        suffix.toSeq ++ scalaLibrary ++ scala3Library ++ provided ++ testLibrary
    }

  /** Why a module name does not fit a JVM project on this Scala line and exact version, if so. */
  private def crossProblem(name: String, line: ScalaLine, version: String): Option[String] =
    name match {
      case SbtPluginName(found) => Some(s"sbt plugin suffix $found on an application classpath")
      case PlatformName(found)  => Some(s"non-JVM platform suffix $found on a JVM project")
      case FullName(found)      =>
        // A full-cross artifact is compiled against one compiler, so only that compiler may use it.
        val parts = if (found.startsWith("3.")) 1 else 2
        if (found == version) None
        else if ("_" + found.split('.').take(parts).mkString(".") == line.suffix)
          Some(s"full-cross suffix _$found does not match this project's Scala $version")
        else Some(s"full-cross suffix _$found on a ${line.suffix} project")
      case BinaryName(found) if found != line.suffix =>
        Some(s"cross-version suffix $found on a ${line.suffix} project")
      case _ => None
    }

  private def requiredLibraryProblems(
      project: String,
      config: String,
      external: Seq[Entry]
  ): Seq[String] = {
    val names = external.flatMap(_.module).map(_.name).toSet
    val required =
      if (ratified(project).line == Scala3) Set("scala3-library_3", "scala-library")
      else Set("scala-library")
    required.diff(names).toSeq.map(name => s"$project / $config: required $name is missing")
  }
}
