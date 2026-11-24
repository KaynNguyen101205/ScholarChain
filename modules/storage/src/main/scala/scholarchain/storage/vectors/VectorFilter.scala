package scholarchain.storage.vectors

import scholarchain.domain.*

/** A validated metadata filter. */
enum VectorFilter {
  case And(filters: Vector[VectorFilter])
  case Or(filters: Vector[VectorFilter])

  /** `$eq $ne $gt $gte $lt $lte $startsWith` on one field. */
  case Compare(field: String, op: String, value: MetaValue)

  /** `$in $nin` on one field, with a non-empty list of primitives. */
  case Members(field: String, op: String, values: Vector[MetaValue])

  case Exists(field: String, exists: Boolean)
}

/** Parses and validates filters against one index.
  *
  * Accepted, from record 003: `$eq $ne` on string, number or boolean; `$gt $gte $lt $lte` on
  * number; `$startsWith` on string, only when the index is DECLARED ENHANCED; `$in $nin` with a
  * non-empty array of primitives; `$exists` with a boolean; `$and $or` with a non-empty array of
  * filters; an implicit value meaning `$eq`. At most 100 constraints (the ENHANCED limit; applied
  * to CLASSIC declarations too as a storage-local bound).
  *
  * Storage-local restrictions, stricter than the service: each filter object has exactly one key
  * (combine with `$and`); an operator object has exactly one operator; the field must be a
  * filterable key of the metadata contract with a matching type; a list-typed field accepts only
  * `$exists`; nesting depth at most 8; no null.
  */
object VectorFilters {

  val MaxDepth = 8

  private val Equality = Set("$eq", "$ne")
  private val OrderOps = Set("$gt", "$gte", "$lt", "$lte")
  private val Membership = Set("$in", "$nin")

  private def primitive(v: WireValue): Option[MetaValue] = v match {
    case WireValue.WString(s) => Some(MetaValue.Str(s))
    case WireValue.WNumber(t) => scala.util.Try(BigDecimal(t)).toOption.map(MetaValue.Num(_))
    case WireValue.WBool(b)   => Some(MetaValue.Bool(b))
    case _                    => None
  }

  def parseText(text: String, spec: VectorIndexSpec): Either[Vector[String], VectorFilter] =
    WireJson.parse(text).left.map(_.map(_.toString)).flatMap(parse(_, spec))

  def parse(json: WireValue, spec: VectorIndexSpec): Either[Vector[String], VectorFilter] =
    node(json, spec, 1, "$").flatMap { f =>
      val n = constraintCount(f)
      if (n > VectorLimits.MaxFilterConstraintsEnhanced)
        Left(
          Vector(
            "filter has " + n + " constraints; at most " + VectorLimits.MaxFilterConstraintsEnhanced
          )
        )
      else Right(f)
    }

  def constraintCount(f: VectorFilter): Int = f match {
    case VectorFilter.And(fs) => fs.map(constraintCount).sum
    case VectorFilter.Or(fs)  => fs.map(constraintCount).sum
    case _                    => 1
  }

  private def node(
      json: WireValue,
      spec: VectorIndexSpec,
      depth: Int,
      path: String
  ): Either[Vector[String], VectorFilter] =
    if (depth > MaxDepth) Left(Vector(path + ": filter nesting deeper than " + MaxDepth))
    else
      json match {
        case WireValue.WObject(Vector((key, value))) =>
          key match {
            case "$and" | "$or" =>
              value match {
                case WireValue.WArray(items) if items.nonEmpty =>
                  val parts = items.zipWithIndex.map { case (v, i) =>
                    node(v, spec, depth + 1, path + "." + key + "[" + i + "]")
                  }
                  val errors = parts.collect { case Left(e) => e }.flatten
                  if (errors.nonEmpty) Left(errors)
                  else {
                    val fs = parts.collect { case Right(f) => f }
                    Right(if (key == "$and") VectorFilter.And(fs) else VectorFilter.Or(fs))
                  }
                case _ => Left(Vector(path + "." + key + ": needs a non-empty array of filters"))
              }
            case op if op.startsWith("$") =>
              Left(Vector(path + ": unsupported top-level operator " + op))
            case field => condition(field, value, spec, path + "." + field)
          }
        case WireValue.WObject(fields) if fields.isEmpty =>
          Left(Vector(path + ": an empty filter object"))
        case WireValue.WObject(_) =>
          Left(Vector(path + ": a filter object must have exactly one key; combine with $and"))
        case other =>
          Left(Vector(path + ": a filter must be an object, got " + WireJson.describe(other)))
      }

  private def condition(
      field: String,
      value: WireValue,
      spec: VectorIndexSpec,
      path: String
  ): Either[Vector[String], VectorFilter] =
    MetadataSchema.field(field) match {
      case None => Left(Vector(path + ": unknown metadata key"))
      case Some(f) if !f.filterable || spec.definition.nonFilterableMetadataKeys.contains(field) =>
        Left(Vector(path + ": " + field + " is non-filterable in " + spec.indexName))
      case Some(f) =>
        def typed(v: MetaValue): Either[Vector[String], MetaValue] =
          if (v.metaType == f.metaType) Right(v)
          else Left(Vector(path + ": expected " + f.metaType.wire + ", got " + v.metaType.wire))
        value match {
          case WireValue.WObject(Vector((op, arg))) if op.startsWith("$") =>
            if (f.metaType == MetaType.StringListType && op != "$exists")
              Left(Vector(path + ": a list field accepts only $exists"))
            else if (Equality.contains(op))
              primitive(arg)
                .toRight(Vector(path + "." + op + ": needs a string, number or boolean"))
                .flatMap(typed)
                .map(VectorFilter.Compare(field, op, _))
            else if (OrderOps.contains(op))
              arg match {
                case WireValue.WNumber(_) if f.metaType == MetaType.NumberType =>
                  primitive(arg)
                    .toRight(Vector(path + "." + op + ": not a number"))
                    .map(VectorFilter.Compare(field, op, _))
                case _ => Left(Vector(path + "." + op + ": needs a number on a number field"))
              }
            else if (op == "$startsWith")
              if (spec.mode != IndexMode.Enhanced)
                Left(
                  Vector(
                    path + ": $startsWith needs an index declared ENHANCED; " + spec.indexName +
                      " is declared " + spec.mode.wire
                  )
                )
              else
                arg match {
                  case WireValue.WString(s) if f.metaType == MetaType.StringType =>
                    Right(VectorFilter.Compare(field, op, MetaValue.Str(s)))
                  case _ => Left(Vector(path + ".$startsWith: needs a string on a string field"))
                }
            else if (Membership.contains(op))
              arg match {
                case WireValue.WArray(items) if items.nonEmpty =>
                  val vs = items.map(primitive)
                  if (vs.exists(_.isEmpty))
                    Left(Vector(path + "." + op + ": every element must be a primitive"))
                  else {
                    val checked = vs.flatten.map(typed)
                    val errors = checked.collect { case Left(e) => e }.flatten
                    if (errors.nonEmpty) Left(errors)
                    else
                      Right(VectorFilter.Members(field, op, checked.collect { case Right(v) => v }))
                  }
                case _ => Left(Vector(path + "." + op + ": needs a non-empty array"))
              }
            else if (op == "$exists")
              arg match {
                case WireValue.WBool(b) => Right(VectorFilter.Exists(field, b))
                case _                  => Left(Vector(path + ".$exists: needs a boolean"))
              }
            else Left(Vector(path + ": unsupported operator " + op))
          case WireValue.WObject(_) =>
            Left(Vector(path + ": an operator object must hold exactly one operator"))
          case other =>
            if (f.metaType == MetaType.StringListType)
              Left(Vector(path + ": a list field accepts only $exists"))
            else
              primitive(other)
                .toRight(Vector(path + ": an implicit value must be a string, number or boolean"))
                .flatMap(typed)
                .map(VectorFilter.Compare(field, "$eq", _))
        }
    }

  /** Evaluation used by the local fake only. ASSUMPTION: `$ne` and `$nin` match a record without
    * the key; the service's treatment of absent keys is not in record 003.
    */
  def matches(f: VectorFilter, metadata: Map[String, MetaValue]): Boolean = f match {
    case VectorFilter.And(fs)            => fs.forall(matches(_, metadata))
    case VectorFilter.Or(fs)             => fs.exists(matches(_, metadata))
    case VectorFilter.Exists(k, e)       => metadata.contains(k) == e
    case VectorFilter.Members(k, op, vs) =>
      val in = metadata.get(k).exists(vs.contains)
      if (op == "$in") in else !in
    case VectorFilter.Compare(k, op, v) =>
      (op, metadata.get(k), v) match {
        case ("$eq", got, _)                                           => got.contains(v)
        case ("$ne", got, _)                                           => !got.contains(v)
        case ("$startsWith", Some(MetaValue.Str(s)), MetaValue.Str(p)) => s.startsWith(p)
        case (o, Some(MetaValue.Num(a)), MetaValue.Num(b))             =>
          o match {
            case "$gt"  => a > b
            case "$gte" => a >= b
            case "$lt"  => a < b
            case "$lte" => a <= b
            case _      => false
          }
        case _ => false
      }
  }
}
