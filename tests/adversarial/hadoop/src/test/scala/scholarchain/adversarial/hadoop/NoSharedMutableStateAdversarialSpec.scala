package scholarchain.adversarial.hadoop

import java.nio.file.Path

import org.scalatest.funsuite.AnyFunSuite

import AdversarialHadoopSupport._
import NoSharedStateFixtures._
import SharedStateChecker._

// Regression check for the property in docs/phase-04-hadoop-report.md section 2: no mutable
// state is shared across map or reduce tasks through global (JVM-wide) state, and mappers and
// reducers keep task state in instance fields. Work order 4C-TE-1 (test-engineer). An owner of a
// production finding: hadoop-engineer for scholarchain.hadoop, domain-engineer for modules/core.
//
// WHAT IT CHECKS. It walks every compiled class file of the hadoop project's main output
// (package scholarchain.hadoop) and of the core project's main output (scholarchain.domain,
// scholarchain.blocking, scholarchain.config), as loaded on the hadoop Test classpath, and
// inspects each class by reflection, initializing a class only when it must read a value:
//  1. Every static field of every class must be final. In Scala 3 this catches a `var` in an
//     `object` (companion or standalone, nested in an object or not) and a `@static var`.
//  2. Every instance field of a global object (a module class with `static final MODULE$` of its
//     own type), including fields inherited from superclasses, must be final.
//  3. No such static or object field may have a mutable declared type or hold a value whose runtime
//     class is mutable. Mutable means: an array of any type; a class in or extending
//     scala.collection.mutable or java.util.concurrent.atomic; a java.util Collection, Map,
//     Dictionary, Iterator, Enumeration, BitSet or Random; StringBuilder or StringBuffer;
//     ThreadLocal; MessageDigest; java.util.zip.Checksum; java.nio.Buffer; a java.io stream,
//     reader or writer; scala.collection.Iterator; or, one level deep, a scholarchain class (not
//     itself a global object) that declares or inherits from a scholarchain superclass a
//     non-final instance field.
//  4. Every subclass in scholarchain.hadoop of the Hadoop task types (mapreduce Mapper, Reducer,
//     Partitioner, InputFormat, RecordReader, OutputFormat, RecordWriter; mapred Mapper, Reducer)
//     declares no static field, in itself or a scholarchain superclass, other than a lazy-val
//     offset, and has a public no-argument constructor when concrete, which is how Hadoop creates
//     one instance per task.
// Exemptions, each recognized by its exact compiled form, not by name alone: the object's own
// MODULE$ reference; a Scala 3 enum companion's private `$values` array of its own enum, which
// values() copies; a Scala 3.3 lazy-val holder, which is then judged by its accessor's declared type
// and its stored value. There is no allow-list of classes or fields.
//
// WHAT IT DOES NOT CHECK. Mutable state reachable through immutable references deeper than one
// level, or inside library classes (a final val holding an immutable case class whose field is a
// library object with internal state). Mutable state in library code (Hadoop, Scala, uPickle,
// Typesafe Config) and in test-classpath code. Where in a task class a field is assigned (setup or
// map or reduce): that mapper and reducer fields are set in `setup` stays a code-inspection claim.
// Instance state of a task class shared through a static elsewhere is caught only where that static
// is in the scanned packages. External resources (files, signal files, counters, the job
// configuration, side inputs, environment, system properties). Runtime behaviour such as sharing an
// instance between threads by passing it. Lazy vals in the legacy bitmap encoding are not exempted,
// so they fail. Opaque types erase: an IArray compiles to an array and is flagged as one. Spark
// (modules/spark, Scala 2.12, project sparkAnalytics on core212) is not scanned, and core is scanned
// only in its Scala 3 build (project core).
class NoSharedMutableStateAdversarialSpec extends AnyFunSuite {

  private val hadoopAnchor = "scholarchain.hadoop.CapReducer"
  private val coreAnchor = "scholarchain.domain.WireEnumCompanion"

  private lazy val hadoopMain: Path = locationOf(load(hadoopAnchor))
  private lazy val coreMain: Path = locationOf(load(coreAnchor))

  private lazy val hadoopClasses: Vector[Class[?]] =
    classNamesIn(hadoopMain, "scholarchain/hadoop/").map(load)
  private lazy val coreClasses: Vector[Class[?]] =
    Vector("scholarchain/domain/", "scholarchain/blocking/", "scholarchain/config/")
      .flatMap(classNamesIn(coreMain, _))
      .map(load)

  private def fields(found: Vector[Finding]): Set[(String, String)] =
    found.map(f => f.field -> f.rule).toSet

  private def fixture(name: String): Class[?] =
    load(s"scholarchain.adversarial.hadoop.NoSharedStateFixtures$$$name$$")

  private def report(found: Vector[Finding]): String =
    found.map(_.toString).mkString("\n", "\n", "\n")

  // Scope of the walk.

  test("the walk reads the hadoop and core main outputs, not test output") {
    assert(hadoopMain.startsWith(repositoryRoot.resolve("modules/hadoop/target")), hadoopMain)
    assert(coreMain.startsWith(repositoryRoot.resolve("modules/core/target")), coreMain)
    for (location <- Vector(hadoopMain, coreMain)) {
      assert(!location.toString.contains("test-classes"), location)
      assert(location.getFileName.toString == "classes" || location.toString.endsWith(".jar"))
    }
    val all = hadoopClasses ++ coreClasses
    assert(all.forall(_.getName.startsWith("scholarchain.")))
    assert(!all.exists(_.getName.startsWith("scholarchain.adversarial")))
    assert(!all.exists(_.getName.startsWith("scholarchain.hadoop.spike")))
    info(
      s"hadoop classes=${hadoopClasses.size} global objects=${hadoopClasses.count(isGlobalObject)}"
    )
    info(s"core classes=${coreClasses.size} global objects=${coreClasses.count(isGlobalObject)}")
    assert(hadoopClasses.size > 500 && hadoopClasses.count(isGlobalObject) > 200)
    assert(coreClasses.size > 500 && coreClasses.count(isGlobalObject) > 200)
    for (p <- Vector("scholarchain.domain.", "scholarchain.blocking.", "scholarchain.config."))
      assert(coreClasses.exists(_.getName.startsWith(p)), p)
  }

  test("the exemptions are exercised by production classes, so they are not dead code") {
    val enumCompanions =
      hadoopClasses.filter(c => c.getDeclaredFields.exists(_.getName == "$values"))
    info(s"hadoop enum companions with $$values=${enumCompanions.size}")
    assert(enumCompanions.nonEmpty)
    val holder = load(coreAnchor).getDeclaredField("readWriter$lzy1")
    assert(lazyAccessor(holder).map(_.getName).contains("readWriter"))
  }

  // Production findings. A failure here is a production finding, not a checker defect; the
  // message lists each field with its rule.

  test("core main classes hold no global mutable state (owner: domain-engineer)") {
    val found = coreClasses.flatMap(check)
    assert(found.isEmpty, report(found))
  }

  test("hadoop main classes hold no global mutable state (owner: hadoop-engineer)") {
    val found = hadoopClasses.flatMap(check)
    assert(found.isEmpty, report(found))
  }

  test("every hadoop task class keeps state in instance fields only (owner: hadoop-engineer)") {
    val tasks = hadoopClasses.flatMap(c => taskType(c).map(c -> _))
    val byKind = tasks.groupBy(_._2.getName).map { case (k, v) => k -> v.size }.toVector.sorted
    info(s"task classes=${tasks.size} by kind=${byKind.mkString(", ")}")
    val names = tasks.map(_._1.getName).toSet
    val anchors = Vector(
      "CapReducer",
      "BlockKeyMapper",
      "CoauthorPairMapper",
      "DblpExtractMapper",
      "DblpExtractReducer",
      "GraphExportReducer",
      "SourceNormalizeMapper"
    ).map("scholarchain.hadoop." + _)
    assertResult(Vector.empty)(anchors.filterNot(names))
    val found = tasks.flatMap { case (c, _) => checkTaskClass(c) }
    assert(found.isEmpty, report(found))
  }

  // Negative controls: the same checker flags each realistic violation, for the stated reason.

  test("negative: a var in an object") {
    assertResult(Set("count" -> StaticNotFinal))(fields(check(fixture("VarHolder"))))
  }

  test("negative: a mutable.Map held as a val in an object") {
    assertResult(Set("cache" -> MutableDeclaredType))(fields(check(fixture("MutableMapHolder"))))
  }

  test("negative: an atomic held as a val in an object") {
    assertResult(Set("counter" -> MutableDeclaredType))(fields(check(fixture("AtomicHolder"))))
  }

  test("negative: an array held as a val in an object") {
    assertResult(Set("table" -> MutableDeclaredType))(fields(check(fixture("ArrayHolder"))))
  }

  test("negative: a java.util.HashMap held as a val in an object") {
    assertResult(Set("index" -> MutableDeclaredType))(fields(check(fixture("JavaMapHolder"))))
  }

  test("negative: mutable values behind immutable-looking declared types") {
    assertResult(Set("items" -> MutableRuntimeType, "anything" -> MutableRuntimeType))(
      fields(check(fixture("HiddenBufferHolder")))
    )
  }

  test("negative: a lazy val of a mutable type, before and after it is forced") {
    val holder = fixture("LazyMutableHolder")
    assertResult(Set("seen$lzy1" -> MutableDeclaredType))(fields(check(holder)))
    assert(LazyMutableHolder.seen.isEmpty)
    assertResult(Set("seen$lzy1" -> MutableDeclaredType))(fields(check(holder)))
  }

  test("negative: a project class with a var, held by a val in an object") {
    assertResult(Set("box" -> MutableDeclaredType))(fields(check(fixture("BoxHolder"))))
  }

  test("negative: an object that inherits a var from its superclass") {
    val base = "scholarchain.adversarial.hadoop.NoSharedStateFixtures$FixtureMutableBase"
    assertResult(Set(s"$base.total" -> ObjectFieldNotFinal))(
      fields(check(fixture("InheritingHolder")))
    )
  }

  test("negative: a field named like a lazy holder is not exempt") {
    val holder = fixture("FakeLazyHolder")
    assert(holder.getDeclaredFields.exists(_.getName == "fake$lzy1"))
    assert(holder.getDeclaredFields.forall(f => lazyAccessor(f).isEmpty))
    assertResult(Set("fake$lzy1" -> StaticNotFinal))(fields(check(holder)))
  }

  test("negative: a field named $values outside an enum companion is not exempt") {
    assertResult(Set("$values" -> MutableDeclaredType))(fields(check(fixture("FakeValuesHolder"))))
  }

  test("negative: a Java-style static non-final field") {
    val c = load("scholarchain.adversarial.hadoop.StaticVarFixture")
    assert(!isGlobalObject(c))
    assertResult(Set("hits" -> StaticNotFinal))(fields(check(c)))
  }

  test("negative: a mapper that keeps state in its companion object across tasks") {
    val mapper = load("scholarchain.adversarial.hadoop.CompanionStateFixtureMapper")
    val companion = load("scholarchain.adversarial.hadoop.CompanionStateFixtureMapper$")
    assert(taskType(mapper).contains(classOf[org.apache.hadoop.mapreduce.Mapper[?, ?, ?, ?]]))
    // The mapper class itself is clean; the global-object rule is what catches this.
    assertResult(Vector.empty)(checkTaskClass(mapper))
    assertResult(Set("seen" -> StaticNotFinal))(fields(check(companion)))
  }

  test("negative: a reducer class with a static field") {
    val reducer = load("scholarchain.adversarial.hadoop.StaticFieldFixtureReducer")
    assertResult(Set("groups" -> TaskClassStaticField))(fields(checkTaskClass(reducer)))
    assertResult(Set("groups" -> StaticNotFinal))(fields(check(reducer)))
  }

  test("negative: a reducer Hadoop cannot instantiate per task") {
    val reducer = load("scholarchain.adversarial.hadoop.NoDefaultConstructorFixtureReducer")
    assertResult(Set("<init>" -> TaskClassConstructor))(fields(checkTaskClass(reducer)))
  }

  // Clean controls: the same checker passes the legitimate shapes.

  test("clean: immutable vals, a constant, regexes, lazy vals and an object reference") {
    val holder = fixture("CleanHolder")
    assert(CleanHolder.forced.nonEmpty)
    val lazies = holder.getDeclaredFields.toVector.filter(f => lazyAccessor(f).nonEmpty)
    assertResult(Set("label$lzy1", "forced$lzy1"))(lazies.map(_.getName).toSet)
    assertResult(Vector.empty)(check(holder))
  }

  test("clean: an enum companion with the compiler's $values array") {
    val companion = fixture("FixtureColour")
    assert(companion.getDeclaredFields.exists(_.getName == "$values"))
    assertResult(Vector.empty)(check(companion))
    assertResult(Vector.empty)(check(load(companion.getName.stripSuffix("$"))))
  }

  test("clean: a mapper with per-task instance fields set in setup and an immutable companion") {
    val mapper = load("scholarchain.adversarial.hadoop.CleanFixtureMapper")
    assert(taskType(mapper).nonEmpty)
    assertResult(Vector.empty)(checkTaskClass(mapper))
    assertResult(Vector.empty)(check(mapper))
    assertResult(Vector.empty)(check(load(mapper.getName + "$")))
  }
}
