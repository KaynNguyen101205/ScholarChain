package scholarchain.config

import java.io.{ByteArrayOutputStream, File, InputStream}
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Path

import com.typesafe.config.{
  ConfigException,
  ConfigFactory,
  ConfigIncludeContext,
  ConfigIncluder,
  ConfigIncluderClasspath,
  ConfigIncluderFile,
  ConfigIncluderURL,
  ConfigObject,
  ConfigParseOptions,
  ConfigResolveOptions,
  ConfigSyntax,
  ConfigUtil,
  ConfigValue,
  ConfigValueType
}

import scholarchain.domain.Text

// The configuration loader. Precedence, highest first:
//
//   1. environment overrides, from an INJECTED map, through the table in EnvironmentTable
//   2. the selected versioned file (HOCON)
//   3. the documented safe defaults resource of that version
//
// Blank values. UNSET means absent, at every layer. A variable of an interpreted field that is set
// to an empty or whitespace-only value is an error naming the variable, and so is a blank string
// written for an interpreted field in the file. A HOCON `null` in the file means unset. An empty
// value of a variable that the selected component does not interpret is ignored.
//
// The loader reads no real environment, no system property, no reference.conf and no
// application.conf, and never calls ConfigFactory.load, defaultReference or systemEnvironment. It
// uses ConfigFactory.parseString / parseFile only, with explicit options: syntax fixed to HOCON,
// no system environment in substitutions, and every include directive rejected.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** Shared HOCON plumbing: explicit parse options, one resource read, error translation. */
private[config] object Hocon {
  val includeMarker: String = "scholarchain-include-rejected"

  /** Rejects every form of include: plain, file(), url() and classpath(). An include could read an
    * arbitrary file or fetch a URL, and configuration must come from exactly the selected file.
    */
  object RejectingIncluder
      extends ConfigIncluder
      with ConfigIncluderFile
      with ConfigIncluderURL
      with ConfigIncluderClasspath {
    override def withFallback(fallback: ConfigIncluder): ConfigIncluder = this
    override def include(context: ConfigIncludeContext, what: String): ConfigObject =
      throw new ConfigException.Generic(includeMarker)
    override def includeFile(context: ConfigIncludeContext, what: File): ConfigObject =
      throw new ConfigException.Generic(includeMarker)
    override def includeURL(context: ConfigIncludeContext, what: URL): ConfigObject =
      throw new ConfigException.Generic(includeMarker)
    override def includeResources(context: ConfigIncludeContext, what: String): ConfigObject =
      throw new ConfigException.Generic(includeMarker)
  }

  def options(origin: Option[String]): ConfigParseOptions = {
    val base = ConfigParseOptions
      .defaults()
      .setSyntax(ConfigSyntax.CONF)
      .setAllowMissing(false)
      .setIncluder(RejectingIncluder)
    origin match {
      case Some(o) => base.setOriginDescription(o)
      case None    => base
    }
  }

  /** The resolved root of parsed HOCON. Substitutions resolve against the document itself only. */
  def resolved(
      what: String,
      parse: => com.typesafe.config.Config
  ): Either[Vector[ConfigProblem], ConfigObject] =
    try Right(parse.resolve(ConfigResolveOptions.noSystem()).root())
    catch {
      case e: ConfigException => Left(Vector(syntaxProblem(e, what)))
    }

  /** A problem that never echoes the exception message, which can quote the input. */
  def syntaxProblem(e: ConfigException, what: String): ConfigProblem = {
    val origin = e.origin()
    val line = if (origin != null && origin.lineNumber() >= 0) Some(origin.lineNumber()) else None
    val at = line.fold("")(n => " at line " + n)
    val message = e.getMessage
    val text =
      if (message != null && message.contains(includeMarker))
        what + " uses an include directive, which is not allowed"
      else
        e match {
          case _: ConfigException.IO                     => what + " could not be read"
          case _: ConfigException.UnresolvedSubstitution =>
            what + " has an unresolved substitution" + at +
              "; the environment reaches configuration only through the documented table"
          case _: ConfigException.Parse => what + " is not valid HOCON" + at
          case _                        => what + " could not be loaded" + at
        }
    ConfigProblem(ProblemKind.Syntax, "$", Vector.empty, text)
  }

  def readAll(in: InputStream): String =
    try {
      val out = new ByteArrayOutputStream()
      val buffer = new Array[Byte](8192)
      var n = in.read(buffer)
      while (n >= 0) {
        out.write(buffer, 0, n)
        n = in.read(buffer)
      }
      new String(out.toByteArray, StandardCharsets.UTF_8)
    } finally in.close()

  def lookup(root: ConfigObject, path: String): Option[ConfigValue] =
    Option(path.split("\\.").foldLeft[ConfigValue](root) {
      case (o: ConfigObject, key) => o.get(key)
      case (_, _)                 => null
    })
}

/** The safe-defaults resource of a configuration version. */
object ConfigDefaults {

  private[config] def load(version: String): Either[Vector[ConfigProblem], ConfigObject] =
    ConfigVersions.defaultsResource(version) match {
      case None =>
        Left(
          Vector(
            ConfigProblem(ProblemKind.Internal, "$", Vector.empty, "no defaults for this version")
          )
        )
      case Some(name) =>
        // The first resource of that name only. A second copy on the class path is ignored here
        // and is reported by the tests.
        val in = getClass.getClassLoader.getResourceAsStream(name)
        if (in == null)
          Left(
            Vector(
              ConfigProblem(
                ProblemKind.Internal,
                "$",
                Vector.empty,
                "defaults resource " + name + " is missing"
              )
            )
          )
        else
          Hocon.resolved(
            "defaults resource " + name,
            ConfigFactory.parseString(Hocon.readAll(in), Hocon.options(Some("defaults:" + name)))
          )
    }

  /** The documented defaults of a version as (path, text) pairs, in schema order. */
  def documented(version: String): Either[Vector[ConfigProblem], Vector[(String, String)]] =
    load(version).map { root =>
      ConfigFields.all.flatMap { f =>
        Hocon.lookup(root, f.path).flatMap(Raw.of) match {
          case Some(Raw.Scalar(t)) => Vector(f.path -> t)
          case _                   => Vector.empty[(String, String)]
        }
      }
    }
}

object ConfigLoader {
  type Result = Either[Vector[ConfigProblem], ScholarChainConfig]

  /** The outcome of loading one component: every problem, or that component's typed configuration.
    */
  type ComponentResult[C] = Either[Vector[ConfigProblem], C]

  /** Loads the whole application configuration from HOCON text. `env` is the injected environment:
    * it is copied once and never modified, and no real environment is read.
    */
  def loadText(text: String, origin: String, env: scala.collection.Map[String, String]): Result =
    loadComponentText(Component.Application, text, origin, env)

  /** Loads the whole application configuration from a file. A missing or unreadable file is a
    * problem, not an exception.
    */
  def loadFile(path: Path, env: scala.collection.Map[String, String]): Result =
    loadComponentFile(Component.Application, path, env)

  /** Loads the whole application configuration from the first class-path resource of that name. */
  def loadResource(
      classLoader: ClassLoader,
      name: String,
      env: scala.collection.Map[String, String]
  ): Result = loadComponentResource(Component.Application, classLoader, name, env)

  /** Loads the configuration of ONE component from HOCON text. Only that component's fields are
    * required and validated, and the result carries only those fields. See [[Component]].
    */
  def loadComponentText[C](
      component: Component[C],
      text: String,
      origin: String,
      env: scala.collection.Map[String, String]
  ): ComponentResult[C] =
    if (text == null)
      Left(
        Vector(ConfigProblem(ProblemKind.Syntax, "$", Vector.empty, "configuration text is null"))
      )
    else
      assemble(
        component,
        Hocon.resolved(
          "configuration text",
          ConfigFactory.parseString(text, Hocon.options(Option(origin)))
        ),
        env,
        ConfigDefaults.load
      )

  /** Loads the configuration of ONE component from a file. */
  def loadComponentFile[C](
      component: Component[C],
      path: Path,
      env: scala.collection.Map[String, String]
  ): ComponentResult[C] =
    assemble(
      component,
      Hocon.resolved(
        "configuration file",
        ConfigFactory.parseFile(path.toFile, Hocon.options(None))
      ),
      env,
      ConfigDefaults.load
    )

  /** Loads the configuration of ONE component from the first class-path resource of that name. */
  def loadComponentResource[C](
      component: Component[C],
      classLoader: ClassLoader,
      name: String,
      env: scala.collection.Map[String, String]
  ): ComponentResult[C] = {
    val in = classLoader.getResourceAsStream(name)
    if (in == null)
      Left(
        Vector(
          ConfigProblem(ProblemKind.Syntax, "$", Vector.empty, "configuration resource not found")
        )
      )
    else loadComponentText(component, Hocon.readAll(in), "classpath:" + name, env)
  }

  /** For tests: loads with the given defaults text in place of the defaults resource, to show that
    * a defaults resource that breaks the rules is reported as a defect.
    */
  private[config] def loadTextWithDefaults(
      text: String,
      defaultsText: String,
      env: scala.collection.Map[String, String]
  ): Result =
    assemble(
      Component.Application,
      Hocon.resolved(
        "configuration text",
        ConfigFactory.parseString(text, Hocon.options(Some("test-config")))
      ),
      env,
      _ =>
        Hocon.resolved(
          "defaults text",
          ConfigFactory.parseString(defaultsText, Hocon.options(Some("test-defaults")))
        )
    )

  // ---- version gate ---------------------------------------------------------------------------

  private def versionProblem(message: String): Vector[ConfigProblem] =
    Vector(ConfigProblem(ProblemKind.Version, ConfigFields.versionKey, Vector.empty, message))

  private def checkVersion(root: ConfigObject): Either[Vector[ConfigProblem], String] = {
    val value = root.get(ConfigFields.versionKey)
    val supported = ConfigVersions.supported.mkString(", ")
    Raw.of(value) match {
      case None => Left(versionProblem("configVersion is required and is missing or blank"))
      case Some(Raw.Scalar(t)) if value.valueType == ConfigValueType.STRING =>
        if (ConfigVersions.supported.contains(t)) Right(t)
        else Left(versionProblem("unsupported configVersion; supported versions: " + supported))
      case Some(_) =>
        Left(versionProblem("configVersion must be a string; supported versions: " + supported))
    }
  }

  // ---- assembly -------------------------------------------------------------------------------

  private def assemble[C](
      component: Component[C],
      parsed: Either[Vector[ConfigProblem], ConfigObject],
      env: scala.collection.Map[String, String],
      defaults: String => Either[Vector[ConfigProblem], ConfigObject]
  ): ComponentResult[C] =
    for {
      fileRoot <- parsed
      // Nothing else of the file is interpreted until this passes.
      version <- checkVersion(fileRoot)
      defaultsRoot <- defaults(version)
      config <- new Resolution(component, version, fileRoot, defaultsRoot, snapshot(env)).run()
    } yield config

  /** The injected environment as an immutable map. A null name or a null value is dropped: a null
    * value is UNSET, the same as a missing name. An empty string is not unset, it is blank.
    */
  private def snapshot(env: scala.collection.Map[String, String]): Map[String, String] =
    if (env == null) Map.empty[String, String]
    else env.toVector.collect { case (k, v) if k != null && v != null => k -> v }.toMap

  /** The path of a key walked segment by segment, for a message: a segment that contains a dot (a
    * quoted literal key) is shown in quotes, so it cannot be mistaken for a nested path.
    */
  private def display(segments: Vector[String]): String =
    segments
      .map(s => if (s.isEmpty || s.contains(".")) ConfigUtil.quoteString(s) else s)
      .mkString(".")

  private final class Resolution[C](
      component: Component[C],
      version: String,
      fileRoot: ConfigObject,
      defaultsRoot: ConfigObject,
      env: Map[String, String]
  ) {
    private val problems = scala.collection.mutable.ArrayBuffer.empty[ConfigProblem]
    private val flaggedPaths = scala.collection.mutable.Set.empty[String]
    private val flaggedVars = scala.collection.mutable.Set.empty[String]
    private val values = scala.collection.mutable.Map.empty[String, Any]
    private val relevantVars: Set[String] = component.envVars.toSet

    private def add(
        kind: ProblemKind,
        path: String,
        vars: Vector[String],
        message: String
    ): Unit = problems += ConfigProblem(kind, path, vars, message)

    private def shapeMessage(category: String): String =
      "value looks like " + category + "; configuration holds secret names only"

    def run(): ComponentResult[C] = {
      checkEnvironment()
      checkTree(fileRoot, internal = false)
      checkTree(defaultsRoot, internal = true)
      checkDefaultsConformance()
      component.selected.foreach(resolveField(_))
      crossFieldChecks()
      if (problems.nonEmpty) Left(problems.toVector)
      else {
        val flat = component.selected.map(f => f.path -> f.renderValue(values(f.path)))
        Right(component.build(new Resolved(version, values.toMap, flat)))
      }
    }

    // -- environment: unknown names and secret shapes ------------------------------------------

    private def checkEnvironment(): Unit = {
      val rowPath = EnvironmentTable.rows.map(r => r.envVar -> r.path).toMap
      val considered = env.keys.toVector
        .filter(n => n.startsWith(EnvironmentTable.prefix) || EnvironmentTable.names.contains(n))
        .sorted
      considered.foreach { name =>
        val known = EnvironmentTable.names.contains(name)
        if (!known)
          add(
            ProblemKind.Unknown,
            "$env",
            Vector(name),
            "is not a documented " + EnvironmentTable.prefix +
              " variable; see EnvironmentTable.rows for the recognized names"
          )
        // A variable of another component is known and ignored: it is not interpreted here.
        if (!known || relevantVars.contains(name))
          SecretHeuristics.valueShape(env(name)).foreach { category =>
            flaggedVars += name
            add(
              ProblemKind.Secret,
              rowPath.getOrElse(name, "$env"),
              Vector(name),
              shapeMessage(category)
            )
          }
      }
    }

    // -- one layer's tree: unknown keys, secret keys and values --------------------------------

    private def checkTree(root: ConfigObject, internal: Boolean): Unit = {
      def kind(k: ProblemKind): ProblemKind = if (internal) ProblemKind.Internal else k

      def keyRule(full: String, key: String, v: ConfigValue): Unit =
        if (Raw.of(v).isDefined && SecretHeuristics.keyLooksSecret(full, key)) {
          flaggedPaths += full
          add(
            kind(ProblemKind.Secret),
            full,
            Vector.empty,
            "key name suggests it holds a secret value; configuration holds secret names only"
          )
        }

      def scanValue(path: String, v: ConfigValue): Unit =
        v.valueType match {
          case ConfigValueType.STRING =>
            SecretHeuristics.valueShape(v.unwrapped().asInstanceOf[String]).foreach { category =>
              flaggedPaths += path
              add(kind(ProblemKind.Secret), path, Vector.empty, shapeMessage(category))
            }
          case ConfigValueType.OBJECT =>
            Raw.entriesOf(v.asInstanceOf[ConfigObject]).foreach { case (key, child) =>
              val childPath = path + "." + key
              keyRule(childPath, key, child)
              scanValue(childPath, child)
            }
          case ConfigValueType.LIST =>
            Raw.of(v) match {
              case Some(Raw.Items(vs)) =>
                vs.zipWithIndex.foreach { case (child, i) =>
                  scanValue(path + "[" + i + "]", child)
                }
              case _ => ()
            }
          case _ => ()
        }

      // A key that contains a dot can only be a QUOTED literal key: HOCON splits an unquoted dotted
      // key into nested objects before this walk sees it. A literal dotted key is never a schema
      // key, whatever the text around the dot, so it is rejected even when it spells a schema
      // path. Nothing below it is walked, and its value is still scanned for secrets.
      def literalDotted(prefix: Vector[String], key: String, v: ConfigValue): Unit = {
        val shown = display(prefix :+ key)
        // The one schema path that holds a sensitive word is exempt from the key-name heuristic,
        // and a literal key spelling it is still just a literal dotted key.
        if (!SecretHeuristics.exemptPaths.contains((prefix :+ key).mkString("."))) {
          keyRule(shown, key, v)
        }
        add(
          kind(ProblemKind.Unknown),
          shown,
          Vector.empty,
          "is a literal dotted key (a quoted key that contains '.'), not a nested path, and no " +
            "schema key is one; write nested sections, or an unquoted dotted key such as a.b, " +
            "which HOCON reads as nested"
        )
        scanValue(shown, v)
      }

      // The walk keeps the path as a vector of segments. A segment holds no dot here (a literal
      // dotted key is handled above), so joining segments with '.' cannot be confused with a
      // literal key, and the schema's dotted paths are matched against that unambiguous join.
      def visit(prefix: Vector[String], o: ConfigObject): Unit =
        Raw.entriesOf(o).foreach { case (key, v) =>
          if (key.contains(".")) literalDotted(prefix, key, v)
          else {
            val segments = prefix :+ key
            val full = segments.mkString(".")
            keyRule(full, key, v)
            if (ConfigFields.knownLeafPaths.contains(full)) scanValue(full, v)
            else if (ConfigFields.intermediatePaths.contains(full)) {
              v match {
                case child: ConfigObject => visit(segments, child)
                case _                   =>
                  if (Raw.of(v).isDefined) {
                    // Another component's section is known but not interpreted: its shape is not
                    // judged, but it is still scanned for secrets.
                    if (internal || component.interpretsBelow(full))
                      add(kind(ProblemKind.Invalid), full, Vector.empty, "must be an object")
                    else scanValue(full, v)
                  }
              }
            } else {
              if (!flaggedPaths.contains(full))
                add(kind(ProblemKind.Unknown), full, Vector.empty, "is not a key of " + version)
              scanValue(full, v)
            }
          }
        }

      visit(Vector.empty, root)
    }

    private def checkDefaultsConformance(): Unit =
      ConfigFields.all.foreach { f =>
        val defined = Hocon.lookup(defaultsRoot, f.path).flatMap(Raw.of).isDefined
        if (f.presence != Presence.Defaulted && defined)
          add(
            ProblemKind.Internal,
            f.path,
            Vector.empty,
            "the defaults resource must not define a " + f.presence.label + " value"
          )
      }

    // -- one field: environment, then file, then defaults --------------------------------------

    private def flagged(path: String): Boolean =
      flaggedPaths.exists(f => f == path || f.startsWith(path + ".") || f.startsWith(path + "["))

    private def resolveField[A](spec: FieldSpec[A]): Unit = {
      // An unset variable is absent. A variable that is set is either blank, an error, or a value.
      val set = spec.envVars.flatMap(n => env.get(n).map(n -> _).toVector)
      val blank = set.filter { case (_, v) => Text.isBlank(v) }
      val candidates = set.filterNot { case (_, v) => Text.isBlank(v) }
      if (blank.nonEmpty)
        blank.foreach { case (n, _) =>
          add(
            ProblemKind.Invalid,
            spec.path,
            Vector(n),
            "is set but empty or whitespace-only; unset the variable, or give it a value"
          )
        }
      else if (candidates.map(_._2).distinct.size > 1)
        add(
          ProblemKind.Conflict,
          spec.path,
          candidates.map(_._1),
          "these variables carry different values; set only one"
        )
      else {
        val fromEnv: Option[(Raw, Option[String])] =
          candidates.headOption.map { case (n, v) => (Raw.Scalar(v): Raw, Some(n)) }
        def fromDefaults: Option[(Raw, Option[String])] =
          Hocon.lookup(defaultsRoot, spec.path).flatMap(Raw.of).map(r => (r, None))
        // Left: the file value is blank, already reported. Right(None): no layer has a value.
        val chosen: Either[Unit, Option[(Raw, Option[String])]] =
          fromEnv match {
            case Some(_) => Right(fromEnv)
            case None    =>
              ConfigFields.layerValue(fileRoot, spec.path) match {
                case LayerValue.Present(raw) => Right(Some((raw, None)))
                case LayerValue.Blank        =>
                  add(
                    ProblemKind.Invalid,
                    spec.path,
                    Vector.empty,
                    "is an empty or whitespace-only string in the file; remove the key, write " +
                      "null to leave it unset, or give it a value"
                  )
                  Left(())
                case LayerValue.Absent => Right(fromDefaults)
              }
          }
        chosen match {
          case Left(_)     => ()
          case Right(None) =>
            spec.absentValue match {
              case Some(a) => values(spec.path) = a
              case None    =>
                if (spec.presence == Presence.Defaulted)
                  add(
                    ProblemKind.Internal,
                    spec.path,
                    Vector.empty,
                    "the defaults resource does not define this value"
                  )
                else
                  add(
                    ProblemKind.Missing,
                    spec.path,
                    spec.envVars,
                    "required value is missing, and no default exists; set it in the " +
                      "configuration file or through the environment variable"
                  )
            }
          case Right(Some((raw, envVar))) =>
            val skip = envVar.exists(flaggedVars.contains) || flagged(spec.path)
            if (!skip)
              spec.parser(raw) match {
                case Right(a)     => values(spec.path) = a
                case Left(errors) =>
                  errors.foreach { case (suffix, message) =>
                    add(ProblemKind.Invalid, spec.path + suffix, envVar.toVector, message)
                  }
              }
        }
      }
    }

    // -- rules across fields -------------------------------------------------------------------

    private def got[A](spec: FieldSpec[A]): Option[A] =
      values.get(spec.path).map(_.asInstanceOf[A])

    private def crossFieldChecks(): Unit = {
      (got(ConfigFields.rejectThreshold), got(ConfigFields.acceptThreshold)) match {
        case (Some(reject), Some(accept)) if reject > accept =>
          add(
            ProblemKind.Invalid,
            ConfigFields.rejectThreshold.path,
            ConfigFields.rejectThreshold.envVars,
            "must not exceed matching.acceptThreshold"
          )
        case _ => ()
      }
      (got(ConfigFields.llmBandMin), got(ConfigFields.llmBandMax)) match {
        case (Some(min), Some(max)) if min > max =>
          add(
            ProblemKind.Invalid,
            ConfigFields.llmBandMin.path,
            ConfigFields.llmBandMin.envVars,
            "must not exceed matching.llmBandMax"
          )
        case _ => ()
      }
    }
  }
}
