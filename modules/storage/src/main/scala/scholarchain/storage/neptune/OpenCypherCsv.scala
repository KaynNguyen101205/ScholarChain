package scholarchain.storage.neptune

import scholarchain.domain.Text
import scholarchain.storage.common.ByteContent

/** RFC 4180 CSV as the openCypher load files use it (record 003: UTF-8, RFC 4180).
  *
  * Writer: every record ends with CRLF, including the last; a field is quoted when it contains a
  * comma, a double quote, CR or LF, and a double quote inside a quoted field is doubled. The writer
  * never emits an empty field, because how the loader reads an empty field is not in record 003.
  *
  * Parser (strict, for validating the files this module writes): input must be valid UTF-8 with no
  * byte-order mark; a record ends with CRLF and the file ends with CRLF; a bare CR or LF outside
  * quotes, a quote inside an unquoted field, text after a closing quote, and an unterminated quoted
  * field are errors.
  */
object Csv {

  val RecordEnd = "\r\n"

  private def needsQuotes(s: String): Boolean =
    s.exists(c => c == ',' || c == '"' || c == '\r' || c == '\n')

  def field(s: String): String =
    if (needsQuotes(s)) "\"" + s.replace("\"", "\"\"") + "\"" else s

  def record(fields: Vector[String]): String = fields.map(field).mkString(",") + RecordEnd

  def render(rows: Vector[Vector[String]]): String = rows.map(record).mkString

  /** Parses strict RFC 4180 text into records of fields. */
  def parse(text: String): Either[String, Vector[Vector[String]]] =
    if (text.isEmpty) Left("a CSV file must not be empty")
    else if (text.charAt(0) == '﻿') Left("a byte-order mark is not allowed")
    else if (!text.endsWith(RecordEnd)) Left("the last record must end with CRLF")
    else {
      val records = Vector.newBuilder[Vector[String]]
      var fields = Vector.newBuilder[String]
      val sb = new java.lang.StringBuilder
      var i = 0
      var line = 1
      var error: Option[String] = None
      val n = text.length
      while (error.isEmpty && i < n) {
        // At the start of a field.
        if (text.charAt(i) == '"') {
          i += 1
          var closed = false
          while (!closed && i < n) {
            val c = text.charAt(i)
            if (c == '"') {
              if (i + 1 < n && text.charAt(i + 1) == '"') {
                sb.append('"')
                i += 2
              } else {
                closed = true
                i += 1
              }
            } else {
              if (c == '\n') line += 1
              sb.append(c)
              i += 1
            }
          }
          if (!closed) error = Some("line " + line + ": unterminated quoted field")
          else if (i < n && text.charAt(i) != ',' && text.charAt(i) != '\r')
            error = Some("line " + line + ": text after a closing quote")
        } else {
          var stop = false
          while (!stop && i < n) {
            val c = text.charAt(i)
            if (c == ',' || c == '\r') stop = true
            else if (c == '"') {
              error = Some("line " + line + ": a quote inside an unquoted field")
              stop = true
            } else if (c == '\n') {
              error = Some("line " + line + ": a bare LF outside quotes")
              stop = true
            } else {
              sb.append(c)
              i += 1
            }
          }
        }
        if (error.isEmpty) {
          fields += sb.toString
          sb.setLength(0)
          if (i < n && text.charAt(i) == ',') {
            i += 1
            if (i >= n) error = Some("line " + line + ": a record cannot end with a comma")
          } else if (i < n && text.charAt(i) == '\r') {
            if (i + 1 < n && text.charAt(i + 1) == '\n') {
              records += fields.result()
              fields = Vector.newBuilder[String]
              i += 2
              line += 1
            } else error = Some("line " + line + ": a bare CR outside quotes")
          }
        }
      }
      error.toLeft(records.result())
    }

  /** Strict UTF-8 decoding, then [[parse]]. */
  def parseBytes(bytes: ByteContent): Either[String, Vector[Vector[String]]] =
    bytes.decodeUtf8.flatMap { text =>
      if (!Text.isWellFormed(text)) Left("content is not well-formed Unicode") else parse(text)
    }
}

/** The property types this contract writes. Record 003 lists more types (Bool, Byte, Short, Float,
  * Double, DateTime and auto-cast types); this contract uses only these three, so a load file with
  * any other type is rejected by the validator.
  */
enum PropertyType(val wire: String) {
  case StringType extends PropertyType("String")
  case IntType extends PropertyType("Int")
  case LongType extends PropertyType("Long")
}

object PropertyType {
  def parse(wire: String): Option[PropertyType] = PropertyType.values.find(_.wire == wire)
}

/** One typed property value in its canonical text form. Integers have no sign for zero, no plus
  * sign and no leading zero, so equal values have equal text.
  */
final case class PropertyValue(propertyType: PropertyType, text: String) {
  override def toString: String = text + ":" + propertyType.wire
}

object PropertyValue {

  private val IntegerText = "-?(0|[1-9][0-9]*)".r

  def string(s: String): PropertyValue = PropertyValue(PropertyType.StringType, s)
  def int(i: Int): PropertyValue = PropertyValue(PropertyType.IntType, i.toString)
  def long(l: Long): PropertyValue = PropertyValue(PropertyType.LongType, l.toString)

  /** Parses a field under a declared type. Empty fields and non-canonical integers are rejected. */
  def parse(propertyType: PropertyType, text: String): Either[String, PropertyValue] =
    if (text.isEmpty) Left("empty value")
    else
      propertyType match {
        case PropertyType.StringType => Right(string(text))
        case PropertyType.IntType    =>
          if (!IntegerText.matches(text) || text == "-0") Left("not a canonical Int: " + text)
          else text.toIntOption.map(int).toRight("Int out of range: " + text)
        case PropertyType.LongType =>
          if (!IntegerText.matches(text) || text == "-0") Left("not a canonical Long: " + text)
          else text.toLongOption.map(long).toRight("Long out of range: " + text)
      }

  def asLong(v: PropertyValue): Option[Long] =
    v.propertyType match {
      case PropertyType.IntType | PropertyType.LongType => v.text.toLongOption
      case PropertyType.StringType                      => None
    }
}

/** One column of a load file header. */
enum Column {
  case Id
  case Label
  case StartId
  case EndId
  case Type
  case Property(name: String, propertyType: PropertyType)

  def header: String = this match {
    case Id             => ":ID"
    case Label          => ":LABEL"
    case StartId        => ":START_ID"
    case EndId          => ":END_ID"
    case Type           => ":TYPE"
    case Property(n, t) => n + ":" + t.wire
  }
}

object Column {

  /** Property names are storage-local identifiers: an ASCII letter, then letters and digits. */
  def propertyNameProblem(name: String): Option[String] =
    if (
      name.nonEmpty && name.charAt(0).isLetter && name.charAt(0) < 128 &&
      name.forall(c => c < 128 && c.isLetterOrDigit)
    ) None
    else Some("property name '" + name + "' must be an ASCII letter followed by letters and digits")

  /** Parses one header cell. `:ID(space)` ID spaces are not used by this contract. */
  def parse(cell: String): Either[String, Column] =
    cell match {
      case ":ID"                          => Right(Id)
      case ":LABEL"                       => Right(Label)
      case ":START_ID"                    => Right(StartId)
      case ":END_ID"                      => Right(EndId)
      case ":TYPE"                        => Right(Type)
      case other if other.startsWith(":") =>
        Left("system column '" + other + "' is not used by this contract")
      case other =>
        val colon = other.lastIndexOf(':')
        if (colon <= 0) Left("property column '" + other + "' needs the form name:Type")
        else {
          val name = other.substring(0, colon)
          val wire = other.substring(colon + 1)
          propertyNameProblem(name) match {
            case Some(p) => Left(p)
            case None    =>
              PropertyType
                .parse(wire)
                .map(t => Property(name, t))
                .toRight("property type '" + wire + "' is not used by this contract")
          }
        }
    }
}
