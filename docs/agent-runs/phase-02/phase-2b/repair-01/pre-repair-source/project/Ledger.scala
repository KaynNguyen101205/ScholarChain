import java.io.{File, FileInputStream}

import scala.collection.JavaConverters._

/** The parsed version ledger, project/versions.properties. */
final class Ledger(source: File, values: Map[String, String]) {

  /** The value of a key. A missing key stops the build at load with the key and the file named. */
  def apply(key: String): String =
    get(key).getOrElse(sys.error(s"key '$key' is missing from $source"))

  def get(key: String): Option[String] = values.get(key)
}

object Ledger {

  def load(file: File): Ledger = new Ledger(file, readProperties(file))

  /** Reads a Java properties file into a map with trimmed values, dropping empty values. */
  def readProperties(file: File): Map[String, String] = {
    val properties = new java.util.Properties
    val in = new FileInputStream(file)
    try properties.load(in)
    finally in.close()
    properties.asScala.toMap.map { case (key, value) => key -> value.trim }.filter(_._2.nonEmpty)
  }
}
