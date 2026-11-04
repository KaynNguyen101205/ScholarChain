package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.apache.hadoop.io.Text
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.UnsignedUtf8

// The J03/J04 key encoding (08 §3 L4): U+0000 separators, scope prefixes and the partitioner.
class IdentifierKeySpec extends AnyFunSuite {
  import IdentifierKeys.*

  test("a key round-trips its fields, and its scope is the family letter and scope fields") {
    val k = key(Observation, Vector("doi", "10.5555/a|b", "eio1:00"))
    assertResult(Vector("doi", "10.5555/a|b", "eio1:00"))(fields(k))
    assertResult(Observation)(family(k))
    assertResult(key(Observation, Vector("doi", "10.5555/a|b")))(scope(k))
    val s =
      key(SubjectValues, Vector("orcid", "DBLP", "snap", "conf/x/1", "mnt1:ab", "A", "v", "eio1:1"))
    assertResult(key(SubjectValues, Vector("orcid", "DBLP", "snap", "conf/x/1", "mnt1:ab")))(
      scope(s)
    )
  }

  test("the byte scope length equals the UTF-8 length of the scope, for non-ASCII values too") {
    val k = key(Group, Vector("doi", "10.5555/café", "B", "eio1:ff"))
    val bytes = k.getBytes(StandardCharsets.UTF_8)
    assertResult(scope(k).getBytes(StandardCharsets.UTF_8).length)(
      scopeLength(bytes, bytes.length)
    )
  }

  test(
    "U+0000 is the smallest byte, so keys sort as their field tuples and scopes stay contiguous"
  ) {
    val keys = Vector(
      key(Observation, Vector("doi", "10.5555/a", "eio1:2")),
      key(Observation, Vector("doi", "10.5555/a|eio1:1", "eio1:0")),
      key(Observation, Vector("doi", "10.5555/a", "eio1:1")),
      key(Observation, Vector("doi", "10.5555/a/b", "eio1:0"))
    )
    val sorted = UnsignedUtf8.sorted(keys)
    val scopes = sorted.map(scope)
    // Each scope appears as one run: no key of another value falls between two keys of a scope.
    assertResult(scopes.distinct.size)(
      scopes
        .foldLeft(Vector.empty[String]) { (runs, s) =>
          if (runs.lastOption.contains(s)) runs else runs :+ s
        }
        .size
    )
    assertResult(Vector("eio1:1", "eio1:2"))(
      sorted
        .filter(k => scope(k) == key(Observation, Vector("doi", "10.5555/a")))
        .map(fields(_).last)
    )
  }

  test("pass A sorts before pass B within one scope") {
    val a = key(Group, Vector("doi", "v", CountPass, "DBLP", "dblp:x", "eio1:z"))
    val b = key(Group, Vector("doi", "v", MemberPass, "eio1:a"))
    assert(UnsignedUtf8.compare(a, b) < 0)
    assertResult(scope(a))(scope(b))
  }

  test("a field holding U+0000 is refused") {
    intercept[IllegalStateException](key(Observation, Vector("doi", "a\u0000b", "eio1:1")))
  }

  test("every key of one scope reaches one partition, for any reducer count") {
    val partitioner = new IdentifierScopePartitioner
    val one = (1 to 50).map(i =>
      key(Group, Vector("orcid", "0000-0002-1825-0097", MemberPass, "eio1:" + i))
    )
    Vector(1, 2, 3, 4, 7).foreach { n =>
      val parts = one.map(k => partitioner.getPartition(new Text(k), new Text(""), n)).distinct
      assertResult(1, n)(parts.size)
    }
  }
}
