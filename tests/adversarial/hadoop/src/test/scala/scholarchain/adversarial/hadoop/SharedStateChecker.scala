package scholarchain.adversarial.hadoop

import java.lang.reflect.{Field, Method, Modifier}
import java.nio.file.{Files, Path, Paths}
import java.util.jar.JarFile

import scala.jdk.CollectionConverters._
import scala.util.{Failure, Success, Try}

// A bytecode and reflection check for global mutable state in compiled Scala 3 classes. It reads
// the class files that scalac wrote, so it sees what the JVM shares, not what the source text
// looks like. NoSharedMutableStateAdversarialSpec states its scope; this object only implements it.
//
// How Scala 3.3 compiles an `object Foo`: a class `Foo$` with `public static final Foo$ MODULE$`.
// Its `val`s and `var`s become static fields of `Foo$`: a `val` is `static final`, a `var` is
// `static` and not final. A `lazy val` becomes a volatile `Object` field `<name>$lzy<N>` beside a
// `static final long OFFSET$...` field. An object nested in an object is a module class with its own
// MODULE$; an object nested in a class is per instance and has no MODULE$.
object SharedStateChecker {

  final case class Finding(owner: String, field: String, rule: String, detail: String) {
    override def toString: String = s"$owner.$field: $rule ($detail)"
  }

  // Rules. Each finding names exactly one.
  val StaticNotFinal = "static-not-final"
  val ObjectFieldNotFinal = "object-field-not-final"
  val MutableDeclaredType = "mutable-declared-type"
  val MutableRuntimeType = "mutable-runtime-type"
  val Unreadable = "unreadable"
  val TaskClassStaticField = "task-class-static-field"
  val TaskClassConstructor = "task-class-no-public-no-arg-constructor"

  private val LazyHolderName = """(.+)\$lzy\d+""".r
  private val LazyOffsetName = """OFFSET\$(?:_m_)?\d+""".r

  private def isStatic(f: Field): Boolean = Modifier.isStatic(f.getModifiers)
  private def isFinal(f: Field): Boolean = Modifier.isFinal(f.getModifiers)

  /** A global singleton: a module class with `public static final <itself> MODULE$`. */
  def isGlobalObject(c: Class[?]): Boolean =
    c.getDeclaredFields.exists(f => isModuleReference(c, f))

  // Exemption 1: the singleton reference itself. Its object's own fields are checked directly.
  private def isModuleReference(owner: Class[?], f: Field): Boolean =
    f.getName == "MODULE$" && isStatic(f) && isFinal(f) && f.getType == owner

  // Exemption 2: the Scala 3 enum companion's `private static final E[] $values`, where E is the
  // enum class whose companion `owner` is. It is private, and `values()` returns a clone of it.
  private def isEnumValuesArray(owner: Class[?], f: Field): Boolean = {
    val m = f.getModifiers
    f.getName == "$values" && Modifier.isPrivate(m) && Modifier.isStatic(m) &&
    Modifier.isFinal(m) && f.getType.isArray && {
      val e = f.getType.getComponentType
      owner.getName == e.getName + "$" && classOf[scala.reflect.Enum].isAssignableFrom(e)
    }
  }

  /** Exemption 3: a Scala 3.3 lazy-val holder. It is recognized only in its exact compiled form: a
    * volatile, non-final `Object` field `<name>$lzy<N>`, a `static final long` `OFFSET$<k>` or
    * `OFFSET$_m_<k>` field in the same class, and a zero-argument, non-void accessor `<name>` with
    * the same staticness. The holder is then judged by the accessor's declared type and by its
    * stored value, not waved through. Any other shape, including the legacy bitmap encoding, is
    * judged as an ordinary field and so fails when it is not final.
    */
  def lazyAccessor(f: Field): Option[Method] = f.getName match {
    case LazyHolderName(name)
        if Modifier.isVolatile(f.getModifiers) && !isFinal(f) && f.getType == classOf[Object] =>
      val owner = f.getDeclaringClass
      val hasOffset = owner.getDeclaredFields.exists { o =>
        isStatic(o) && isFinal(o) && o.getType == java.lang.Long.TYPE &&
        LazyOffsetName.matches(o.getName)
      }
      val accessor = owner.getDeclaredMethods.find { m =>
        m.getName == name && m.getParameterCount == 0 && m.getReturnType != Void.TYPE &&
        Modifier.isStatic(m.getModifiers) == isStatic(f)
      }
      if (hasOffset) accessor else None
    case _ => None
  }

  // The states the Scala 3 lazy-val protocol stores before or instead of a value.
  private def isLazyMarker(value: Any): Boolean =
    value.getClass.getName.startsWith("scala.runtime.LazyVals$")

  private val mutablePackages = Vector("scala.collection.mutable.", "java.util.concurrent.atomic.")

  // Types whose instances hold changeable state. java.util collections are listed whole, so an
  // unmodifiable JDK wrapper is flagged too; Scala immutable collections do not implement them.
  private val mutableJdkTypes: Vector[Class[?]] = Vector(
    classOf[java.util.Collection[?]],
    classOf[java.util.Map[?, ?]],
    classOf[java.util.Dictionary[?, ?]],
    classOf[java.util.Iterator[?]],
    classOf[java.util.Enumeration[?]],
    classOf[java.util.BitSet],
    classOf[java.util.Random],
    classOf[java.lang.StringBuilder],
    classOf[java.lang.StringBuffer],
    classOf[java.lang.ThreadLocal[?]],
    classOf[java.security.MessageDigest],
    classOf[java.util.zip.Checksum],
    classOf[java.nio.Buffer],
    classOf[java.io.InputStream],
    classOf[java.io.OutputStream],
    classOf[java.io.Reader],
    classOf[java.io.Writer],
    classOf[scala.collection.Iterator[?]]
  )

  private def supertypes(t: Class[?]): Vector[Class[?]] = {
    val seen = scala.collection.mutable.LinkedHashSet.empty[Class[?]]
    def visit(c: Class[?]): Unit =
      if (c != null && seen.add(c)) {
        visit(c.getSuperclass)
        c.getInterfaces.foreach(visit)
      }
    visit(t)
    seen.toVector
  }

  private def isProjectClass(c: Class[?]): Boolean = c.getName.startsWith("scholarchain.")

  // One level into project classes: a scholarchain class, not itself a global object, that
  // declares or inherits from a scholarchain superclass a non-final instance field.
  private def projectFieldReason(t: Class[?]): Option[String] =
    if (!isProjectClass(t) || t.isInterface || isGlobalObject(t)) None
    else
      Iterator
        .iterate[Class[?]](t)(_.getSuperclass)
        .takeWhile(c => c != null && isProjectClass(c))
        .flatMap(_.getDeclaredFields)
        .find(f => !isStatic(f) && !isFinal(f) && lazyAccessor(f).isEmpty)
        .map(f => s"${t.getName} has non-final field ${f.getDeclaringClass.getName}.${f.getName}")

  /** Why instances of `t` are mutable, if they are under the rules above. */
  def mutableReason(t: Class[?]): Option[String] =
    if (t.isArray) Some(s"array ${t.getTypeName}")
    else if (t.isPrimitive) None
    else
      supertypes(t)
        .collectFirst {
          case s if mutablePackages.exists(s.getName.startsWith) =>
            s"${t.getName} is or extends ${s.getName}"
        }
        .orElse(
          mutableJdkTypes.find(_.isAssignableFrom(t)).map(j => s"${t.getName} is a ${j.getName}")
        )
        .orElse(projectFieldReason(t))

  private def fieldName(owner: Class[?], f: Field): String =
    if (f.getDeclaringClass == owner) f.getName
    else s"${f.getDeclaringClass.getName}.${f.getName}"

  private def read(f: Field, instance: Option[AnyRef]): Try[Option[Any]] = Try {
    f.setAccessible(true)
    Option(f.get(instance.orNull))
  }

  private def checkField(owner: Class[?], f: Field, instance: Option[AnyRef]): Vector[Finding] = {
    def finding(rule: String, detail: String) =
      Finding(owner.getName, fieldName(owner, f), rule, detail)
    def typeFindings(declared: Class[?], value: Try[Option[Any]]): Vector[Finding] =
      mutableReason(declared) match {
        case Some(reason) => Vector(finding(MutableDeclaredType, reason))
        case None         =>
          value match {
            case Failure(e)            => Vector(finding(Unreadable, e.toString))
            case Success(None)         => Vector.empty
            case Success(Some(stored)) =>
              mutableReason(stored.getClass).toVector.map(finding(MutableRuntimeType, _))
          }
      }
    lazyAccessor(f) match {
      case Some(accessor) =>
        typeFindings(accessor.getReturnType, read(f, instance).map(_.filterNot(isLazyMarker)))
      case None =>
        val notFinal =
          if (isFinal(f)) Vector.empty
          else if (isStatic(f)) Vector(finding(StaticNotFinal, f.getType.getTypeName))
          else Vector(finding(ObjectFieldNotFinal, f.getType.getTypeName))
        notFinal ++ typeFindings(f.getType, read(f, instance))
    }
  }

  private def instanceFieldsThroughSuperclasses(c: Class[?]): Vector[Field] =
    Iterator
      .iterate[Class[?]](c)(_.getSuperclass)
      .takeWhile(k => k != null && k != classOf[Object])
      .flatMap(_.getDeclaredFields)
      .filterNot(isStatic)
      .toVector

  /** Every finding for one class. Reading a value initializes the class, as first use would. */
  def check(c: Class[?]): Vector[Finding] = {
    val statics = c.getDeclaredFields.toVector
      .filter(isStatic)
      .filterNot(f => isModuleReference(c, f) || isEnumValuesArray(c, f))
    val staticFindings = statics.flatMap(f => checkField(c, f, None))
    val objectFindings =
      if (!isGlobalObject(c)) Vector.empty
      else
        Try(c.getDeclaredField("MODULE$").get(null)) match {
          case Failure(e)        => Vector(Finding(c.getName, "MODULE$", Unreadable, e.toString))
          case Success(instance) =>
            instanceFieldsThroughSuperclasses(c).flatMap(f => checkField(c, f, Some(instance)))
        }
    staticFindings ++ objectFindings
  }

  // Hadoop instantiates these per task through their no-argument constructors.
  val taskTypes: Vector[Class[?]] = Vector(
    classOf[org.apache.hadoop.mapreduce.Mapper[?, ?, ?, ?]],
    classOf[org.apache.hadoop.mapreduce.Reducer[?, ?, ?, ?]],
    classOf[org.apache.hadoop.mapreduce.Partitioner[?, ?]],
    classOf[org.apache.hadoop.mapreduce.InputFormat[?, ?]],
    classOf[org.apache.hadoop.mapreduce.RecordReader[?, ?]],
    classOf[org.apache.hadoop.mapreduce.OutputFormat[?, ?]],
    classOf[org.apache.hadoop.mapreduce.RecordWriter[?, ?]],
    classOf[org.apache.hadoop.mapred.Mapper[?, ?, ?, ?]],
    classOf[org.apache.hadoop.mapred.Reducer[?, ?, ?, ?]]
  )

  def taskType(c: Class[?]): Option[Class[?]] =
    if (taskTypes.contains(c)) None else taskTypes.find(_.isAssignableFrom(c))

  /** A task class keeps state only in instance fields: no static field in it or in a project
    * superclass, other than a lazy-val offset, and a public no-argument constructor if concrete.
    */
  def checkTaskClass(c: Class[?]): Vector[Finding] = {
    val statics = Iterator
      .iterate[Class[?]](c)(_.getSuperclass)
      .takeWhile(k => k != null && isProjectClass(k))
      .flatMap(_.getDeclaredFields)
      .filter(isStatic)
      .filterNot { f =>
        isFinal(f) && f.getType == java.lang.Long.TYPE && LazyOffsetName.matches(f.getName)
      }
      .map(f => Finding(c.getName, fieldName(c, f), TaskClassStaticField, f.getType.getTypeName))
      .toVector
    val concrete = !Modifier.isAbstract(c.getModifiers) && !c.isInterface
    val constructor =
      if (!concrete || Try(c.getConstructor()).isSuccess) Vector.empty
      else Vector(Finding(c.getName, "<init>", TaskClassConstructor, "Hadoop cannot create it"))
    statics ++ constructor
  }

  /** The directory or jar a class was loaded from. */
  def locationOf(c: Class[?]): Path =
    Paths.get(c.getProtectionDomain.getCodeSource.getLocation.toURI)

  /** The binary names of every class file under `packagePrefix` (slash form) in a directory or jar.
    */
  def classNamesIn(location: Path, packagePrefix: String): Vector[String] = {
    val entries: Vector[String] =
      if (Files.isDirectory(location)) {
        val walk = Files.walk(location)
        try
          walk.iterator.asScala
            .filter(Files.isRegularFile(_))
            .map(p => location.relativize(p).toString.replace(java.io.File.separatorChar, '/'))
            .toVector
        finally walk.close()
      } else {
        val jar = new JarFile(location.toFile)
        try jar.entries.asScala.map(_.getName).toVector
        finally jar.close()
      }
    entries
      .filter(e => e.startsWith(packagePrefix) && e.endsWith(".class"))
      .map(_.stripSuffix(".class").replace('/', '.'))
      .sorted
  }

  def load(name: String): Class[?] =
    Class.forName(name, false, getClass.getClassLoader)
}
