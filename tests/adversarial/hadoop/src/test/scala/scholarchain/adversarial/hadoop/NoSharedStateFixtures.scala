package scholarchain.adversarial.hadoop

import java.util.concurrent.atomic.AtomicLong

import scala.annotation.static
import scala.collection.mutable

import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.{Mapper, Reducer}

// Test-only fixtures for NoSharedMutableStateAdversarialSpec. Each negative fixture holds one
// realistic kind of global mutable state; the clean fixtures hold the shapes production code uses
// legitimately. None of this is production code, and the main-class walk never reaches it.
object NoSharedStateFixtures {

  // A counter kept in an object, as a careless mapper helper might keep it.
  object VarHolder {
    var count: Int = 0
  }

  object MutableMapHolder {
    val cache: mutable.Map[String, Int] = mutable.Map.empty
  }

  object AtomicHolder {
    val counter: AtomicLong = new AtomicLong
  }

  object ArrayHolder {
    val table: Array[Int] = Array(1, 2, 3)
  }

  object JavaMapHolder {
    val index: java.util.HashMap[String, String] = new java.util.HashMap
  }

  // The declared types look immutable; only the stored values are mutable.
  object HiddenBufferHolder {
    val items: Iterable[Int] = mutable.ArrayBuffer(1, 2)
    val anything: AnyRef = new java.lang.StringBuilder
  }

  object LazyMutableHolder {
    lazy val seen: mutable.Set[String] = mutable.Set.empty
  }

  // A project class with a var, held by a val in an object.
  final class FixtureBox {
    var n: Int = 0
  }

  object BoxHolder {
    val box: FixtureBox = new FixtureBox
  }

  // State inherited by an object from its superclass.
  abstract class FixtureMutableBase {
    var total: Long = 0L
  }

  object InheritingHolder extends FixtureMutableBase

  // A name that imitates the lazy-val holder, without the rest of the encoding.
  object FakeLazyHolder {
    var fake$lzy1: AnyRef = null
  }

  // A name that imitates the enum `$values` array in an object that is not an enum companion.
  object FakeValuesHolder {
    val `$values`: Array[String] = Array("a")
  }

  // Clean control: immutable vals, a constant, a regex, a lazy val of an immutable type, a lazy val
  // already forced, an enum (whose companion has the compiler's `$values` array) and a reference
  // to another object.
  object CleanHolder {
    val name: String = "fixture"
    val numbers: Vector[Int] = Vector(1, 2, 3)
    val lookup: Map[String, Int] = Map("a" -> 1)
    val pattern: java.util.regex.Pattern = java.util.regex.Pattern.compile("a+")
    val regex: scala.util.matching.Regex = "b+".r
    final val Limit = 3
    lazy val label: String = "lazy"
    lazy val forced: Vector[String] = Vector("x")
    val other: VarHolder.type = VarHolder
  }

  enum FixtureColour {
    case Red, Green
  }
}

// A Java-style static non-final field, which Scala 3 emits for `@static var` on the companion
// class. Top level, because `@static` needs a companion class.
class StaticVarFixture
object StaticVarFixture {
  @static var hits: Int = 0
}

// A mapper that keeps state across tasks in its companion object.
class CompanionStateFixtureMapper extends Mapper[LongWritable, Text, Text, NullWritable] {
  override def map(
      key: LongWritable,
      value: Text,
      context: Mapper[LongWritable, Text, Text, NullWritable]#Context
  ): Unit = CompanionStateFixtureMapper.seen += 1
}
object CompanionStateFixtureMapper {
  var seen: Long = 0L
}

// A reducer whose own class carries a static field.
class StaticFieldFixtureReducer extends Reducer[Text, NullWritable, Text, NullWritable]
object StaticFieldFixtureReducer {
  @static var groups: Long = 0L
}

// A reducer Hadoop cannot instantiate per task.
class NoDefaultConstructorFixtureReducer(val limit: Int)
    extends Reducer[Text, NullWritable, Text, NullWritable]

// Clean control: per-task instance state set in setup, and an immutable companion constant.
class CleanFixtureMapper extends Mapper[LongWritable, Text, Text, NullWritable] {
  private var emitted: Long = 0L
  private var limit: Long = 0L
  private lazy val prefix: String = CleanFixtureMapper.Prefix

  override def setup(context: Mapper[LongWritable, Text, Text, NullWritable]#Context): Unit =
    limit = context.getConfiguration.getLong("fixture.limit", 1L)

  override def map(
      key: LongWritable,
      value: Text,
      context: Mapper[LongWritable, Text, Text, NullWritable]#Context
  ): Unit =
    if (emitted < limit) {
      emitted += 1
      context.write(new Text(prefix + value.toString), NullWritable.get)
    }
}
object CleanFixtureMapper {
  val Prefix: String = "p:"
}
