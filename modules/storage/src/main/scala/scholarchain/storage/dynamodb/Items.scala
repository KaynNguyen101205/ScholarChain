package scholarchain.storage.dynamodb

import scholarchain.domain.*
import scholarchain.domain.WireValue.*
import scholarchain.storage.common.*

/** A typed attribute value. `N` holds the exact decimal text of a number. */
enum AttrValue {
  case S(value: String)
  case N(value: String)
  case Bool(value: Boolean)
  case Null
  case L(values: Vector[AttrValue])
  case M(values: Map[String, AttrValue])
}

object AttrValue {

  def n(value: Long): AttrValue = N(value.toString)

  def opt(value: Option[String]): AttrValue = value.fold(Null)(S(_))

  private val NumberText = "-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?".r

  def numberProblem(text: String): Option[String] =
    if (text != null && NumberText.matches(text)) None
    else Some("number attribute must be decimal text, got " + text)

  /** `{"S": "..."}`, `{"N": "..."}`, `{"BOOL": true}`, `{"NULL": true}`, `{"L": [...]}`,
    * `{"M": {...}}`: the familiar attribute-value JSON shape, used here for golden examples and
    * hashing. It is not verified against any SDK.
    */
  def toWire(value: AttrValue): WireValue =
    value match {
      case S(s)    => WObject(Vector("S" -> WString(s)))
      case N(t)    => WObject(Vector("N" -> WString(t)))
      case Bool(b) => WObject(Vector("BOOL" -> WBool(b)))
      case Null    => WObject(Vector("NULL" -> WBool(true)))
      case L(vs)   => WObject(Vector("L" -> WArray(vs.map(toWire))))
      case M(m)    => WObject(Vector("M" -> Enc.sortedMap(m)(toWire)))
    }

  def fromWire(value: WireValue, path: String): Either[String, AttrValue] =
    value match {
      case WObject(Vector(("S", WString(s))))  => Right(S(s))
      case WObject(Vector(("N", WString(t))))  => numberProblem(t).map(path + ": " + _).toLeft(N(t))
      case WObject(Vector(("BOOL", WBool(b)))) => Right(Bool(b))
      case WObject(Vector(("NULL", WBool(true)))) => Right(Null)
      case WObject(Vector(("L", WArray(items))))  =>
        items.zipWithIndex
          .foldLeft[Either[String, Vector[AttrValue]]](Right(Vector.empty)) { case (acc, (v, i)) =>
            acc.flatMap(vs => fromWire(v, path + "[" + i + "]").map(vs :+ _))
          }
          .map(L(_))
      case WObject(Vector(("M", WObject(fields)))) =>
        fields
          .foldLeft[Either[String, Map[String, AttrValue]]](Right(Map.empty)) {
            case (acc, (k, v)) =>
              acc.flatMap(m => fromWire(v, path + "." + k).map(a => m + (k -> a)))
          }
          .map(M(_))
      case _ => Left(path + ": not a typed attribute value")
    }
}

/** The primary key of an item: partition key `pk` and sort key `sk`, both strings. */
final case class ItemKey(pk: String, sk: String) {
  override def toString: String = pk + " | " + sk
}

object KeySchema {
  val PartitionKey = "pk"
  val SortKey = "sk"
}

/** One item: attribute name to typed value. */
final case class Item(attributes: Map[String, AttrValue]) {

  def get(name: String): Option[AttrValue] = attributes.get(name)

  def string(name: String): Option[String] =
    attributes.get(name).collect { case AttrValue.S(s) => s }

  def long(name: String): Option[Long] =
    attributes.get(name).collect { case AttrValue.N(t) => t }.flatMap(_.toLongOption)

  def key: Option[ItemKey] =
    for {
      pk <- string(KeySchema.PartitionKey)
      sk <- string(KeySchema.SortKey)
    } yield ItemKey(pk, sk)

  def keyText: String = key.fold("<no key>")(_.toString)

  def updated(name: String, value: AttrValue): Item = Item(attributes + (name -> value))

  def toWire: WireValue = Enc.sortedMap(attributes)(AttrValue.toWire)

  /** Pretty canonical JSON, as golden files hold it. */
  def pretty: String = CanonicalJson.pretty(toWire)
}

object Item {

  def of(fields: (String, AttrValue)*): Item = Item(fields.toMap)

  def parse(text: String): Either[String, Item] =
    WireJson.parse(text).left.map(_.mkString("; ")).flatMap {
      case WObject(fields) =>
        fields
          .foldLeft[Either[String, Map[String, AttrValue]]](Right(Map.empty)) {
            case (acc, (k, v)) =>
              acc.flatMap(m => AttrValue.fromWire(v, k).map(a => m + (k -> a)))
          }
          .map(Item(_))
      case other => Left("an item must be a JSON object, got " + WireJson.describe(other))
    }
}

/** Documented limits from record 003, and the storage-local size accounting.
  *
  * Record 003 states: items up to 400 KB, partition key up to 2048 bytes, sort key up to 1024
  * bytes, and BatchWriteItem up to 25 put or delete requests. ASSUMPTION (not verified): an item's
  * size is estimated as the UTF-8 bytes of every attribute name plus the UTF-8 bytes of every
  * string or number text, plus 1 byte per boolean or null, recursively; "KB" is taken as 1024
  * bytes. The service's own size formula may differ, so this check is a conservative local guard
  * only.
  */
object ItemLimits {

  val MaxItemBytes: Long = 400L * 1024L
  val MaxPartitionKeyBytes = 2048
  val MaxSortKeyBytes = 1024
  val MaxBatchRequests = 25

  private def bytes(s: String): Long = Utf8.encode(s).length.toLong

  def estimatedSize(value: AttrValue): Long =
    value match {
      case AttrValue.S(s)                     => bytes(s)
      case AttrValue.N(t)                     => bytes(t)
      case AttrValue.Bool(_) | AttrValue.Null => 1L
      case AttrValue.L(vs)                    => vs.map(estimatedSize).sum
      case AttrValue.M(m) => m.map { case (k, v) => bytes(k) + estimatedSize(v) }.sum
    }

  def estimatedSize(item: Item): Long =
    item.attributes.map { case (k, v) => bytes(k) + estimatedSize(v) }.sum

  private def numbers(value: AttrValue, path: String): Vector[String] =
    value match {
      case AttrValue.N(t)  => AttrValue.numberProblem(t).map(path + ": " + _).toVector
      case AttrValue.L(vs) =>
        vs.zipWithIndex.flatMap { case (v, i) => numbers(v, path + "[" + i + "]") }
      case AttrValue.M(m) => m.toVector.flatMap { case (k, v) => numbers(v, path + "." + k) }
      case _              => Vector.empty
    }

  /** Every reason the item cannot be written. */
  def problems(item: Item): Vector[String] = {
    val keyProblems = item.key match {
      case None                  => Vector("item needs string attributes pk and sk")
      case Some(ItemKey(pk, sk)) =>
        Vector(
          Option.when(pk.isEmpty)("pk must not be empty"),
          Option.when(sk.isEmpty)("sk must not be empty"),
          Option.when(!Text.isWellFormed(pk) || !Text.isWellFormed(sk))(
            "keys must be well-formed Unicode"
          ),
          Option.when(Text.isWellFormed(pk) && bytes(pk) > MaxPartitionKeyBytes)(
            "pk is longer than " + MaxPartitionKeyBytes + " bytes"
          ),
          Option.when(Text.isWellFormed(sk) && bytes(sk) > MaxSortKeyBytes)(
            "sk is longer than " + MaxSortKeyBytes + " bytes"
          )
        ).flatten
    }
    val wellFormed = item.attributes.forall { case (k, _) => Text.isWellFormed(k) }
    val numberProblems = item.attributes.toVector.flatMap { case (k, v) => numbers(v, k) }
    val sizeProblem =
      if (!wellFormed) Vector("attribute names must be well-formed Unicode")
      else if (keyProblems.isEmpty && estimatedSize(item) > MaxItemBytes)
        Vector("item is larger than " + MaxItemBytes + " bytes under the local size estimate")
      else Vector.empty
    keyProblems ++ numberProblems ++ sizeProblem
  }
}

/** A write condition, evaluated against the single item the write names (by both key values). */
enum Condition {
  case Always

  /** `attribute_not_exists(name)`: on the key attribute, makes a put create-only. */
  case AttributeNotExists(name: String)

  /** The attribute exists and equals the value: compare-and-set. */
  case AttributeEquals(name: String, value: AttrValue)

  case All(conditions: Vector[Condition])

  def holds(existing: Option[Item]): Boolean =
    this match {
      case Always                   => true
      case AttributeNotExists(name) => existing.forall(_.get(name).isEmpty)
      case AttributeEquals(name, v) => existing.exists(_.get(name).contains(v))
      case All(cs)                  => cs.forall(_.holds(existing))
    }
}
