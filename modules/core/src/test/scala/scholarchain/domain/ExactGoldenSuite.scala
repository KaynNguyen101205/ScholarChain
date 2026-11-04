package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures._
import scholarchain.domain.WireValue._

/** Golden-file checks shared by the Phase 4D exact-identifier specs: byte equality, round trip,
  * frozen field order, strict decoding and totality. Shared test source for core and core212.
  */
abstract class ExactGoldenSuite extends AnyFunSuite {

  /** Every C5 golden file, with the codec that owns it. */
  protected val exactGoldenFiles: Vector[String] = Vector(
    "exact-identifier-observation-assertion",
    "exact-identifier-observation-work-field",
    "exact-identifier-group",
    "exact-identifier-group-oversize",
    "exact-identifier-conflict-multiple-values",
    "exact-identifier-conflict-records",
    "exact-identifier-conflict-subjects"
  )

  protected def goldenChecks[T](
      codec: WireCodec[T],
      file: String,
      sample: => T,
      fields: Vector[String]
  ): Unit = {
    test(file + ": the golden text equals the written sample, byte for byte") {
      assertResult(goldenText(file))(codec.write(sample))
    }

    test(file + ": the golden text decodes to the sample, and write is stable") {
      assertResult(Right(sample))(codec.read(goldenText(file)))
      assertResult(goldenText(file))(codec.write(ok(codec.read(goldenText(file)))))
    }

    test(file + ": the wire field names and their order are frozen") {
      assertResult(fields)(goldenObject(file).fields.map(_._1))
      assert(goldenText(file).startsWith("{\"schemaVersion\":\"" + codec.schemaVersion + "\""))
    }

    test(file + ": an unknown key is rejected by name") {
      val result = codec.decode(adding(goldenObject(file), "verified", WBool(true)))
      assert(result.errs.exists(e => e.path == "verified" && e.message == "unknown key"))
    }

    test(file + ": every missing key is rejected") {
      fields.filterNot(_ == "schemaVersion").foreach { key =>
        val result = codec.decode(without(goldenObject(file), key))
        assert(result.errs.exists(e => e.path == key && e.message.contains("missing")), key)
      }
    }

    test(file + ": the schema version is checked first and exactly") {
      Vector(codec.schemaVersion.replace("-v1", "-v2"), "source-identifier-assertion-v1", "")
        .foreach { v =>
          val doc = adding(replacing(goldenObject(file), "schemaVersion", WString(v)), "x", WNull)
          val errors = codec.decode(doc).errs
          assertResult(1)(errors.size)
          assertResult("schemaVersion")(errors.head.path)
        }
      assert(codec.decode(without(goldenObject(file), "schemaVersion")).isLeft)
      assertResult(Vector(codec.schemaVersion))(codec.supportedSchemaVersions)
    }

    test(file + ": a repeated key, a non-object and truncated text are failures, not exceptions") {
      val text = goldenText(file)
      val second = fields(1)
      assert(
        codec
          .read(text.replace("{\"schemaVersion\"", "{\"" + second + "\":null,\"schemaVersion\""))
          .isLeft
      )
      assert(codec.read("[]").isLeft)
      assert(codec.read("null").isLeft)
      (0 until text.length).foreach(n => assert(codec.read(text.substring(0, n)).isLeft, n))
    }

    test(file + ": a null where a value is required is rejected, never an exception") {
      fields.filterNot(_ == "schemaVersion").foreach { key =>
        val o = goldenObject(file)
        field(o, key) match {
          case WNull => ()
          case _     => assert(codec.decode(replacing(o, key, WNull)).isLeft, key)
        }
      }
    }
  }

  /** The errors of decoding the golden `file` with `change` applied to its tree. */
  protected def decodeErrors[T](
      codec: WireCodec[T],
      file: String
  )(change: WObject => WObject): Vector[ValidationError] =
    codec.decode(change(goldenObject(file))).errs

  protected def hasError(errors: Vector[ValidationError], path: String): Boolean =
    errors.exists(_.path == path)
}
