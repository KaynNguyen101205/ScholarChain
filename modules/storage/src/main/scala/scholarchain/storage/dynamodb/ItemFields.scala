package scholarchain.storage.dynamodb

import scholarchain.domain.*
import scholarchain.storage.common.*

/** Typed reads of item attributes with precise messages. */
private[dynamodb] final class ItemFields(item: Item) {

  private def at(name: String): Either[String, AttrValue] =
    item.get(name).toRight("attribute " + name + " is missing")

  def s(name: String): Either[String, String] =
    at(name).flatMap {
      case AttrValue.S(v) => Right(v)
      case other          => Left("attribute " + name + " must be S, got " + other)
    }

  def optS(name: String): Either[String, Option[String]] =
    at(name).flatMap {
      case AttrValue.S(v) => Right(Some(v))
      case AttrValue.Null => Right(None)
      case other          => Left("attribute " + name + " must be S or NULL, got " + other)
    }

  def n(name: String): Either[String, Long] =
    at(name).flatMap {
      case AttrValue.N(t) =>
        t.toLongOption.toRight("attribute " + name + " must be an integer, got " + t)
      case other => Left("attribute " + name + " must be N, got " + other)
    }

  def optDouble(name: String): Either[String, Option[Double]] =
    at(name).flatMap {
      case AttrValue.N(t) =>
        t.toDoubleOption.map(Some(_)).toRight("attribute " + name + " is not a number")
      case AttrValue.Null => Right(None)
      case other          => Left("attribute " + name + " must be N or NULL, got " + other)
    }

  def strings(name: String): Either[String, Vector[String]] =
    at(name).flatMap {
      case AttrValue.L(vs) =>
        vs.foldLeft[Either[String, Vector[String]]](Right(Vector.empty)) {
          case (acc, AttrValue.S(v)) => acc.map(_ :+ v)
          case (_, other) => Left("attribute " + name + " must list S values, got " + other)
        }
      case other => Left("attribute " + name + " must be L, got " + other)
    }

  def recordType(expected: String): Either[String, Unit] =
    s(CommonAttributes.RecordType).flatMap(t =>
      Either.cond(t == expected, (), "unsupported recordType " + t + "; expected " + expected)
    )

  /** The stored contentHash must equal the hash recomputed from the decoded payload. */
  def contentHash(expected: String): Either[String, Unit] =
    s(CommonAttributes.ContentHash).flatMap(h =>
      Either.cond(
        h == expected,
        (),
        "contentHash " + h + " does not match the payload hash " + expected
      )
    )

  def key(expected: ItemKey): Either[String, Unit] =
    Either.cond(item.key.contains(expected), (), "item key " + item.keyText + " is not " + expected)
}

private[dynamodb] object ItemFields {
  def id[A](c: IdCompanion[A], raw: String): Either[String, A] =
    c.parse(raw).left.map(_.mkString("; "))
  def wireEnum[T <: WireEnum](c: WireEnumCompanion[T], raw: String): Either[String, T] =
    c.parse(raw)
  def errors(es: Vector[ValidationError]): String = es.mkString("; ")
}
