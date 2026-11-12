package scholarchain.matching

import java.io.{ByteArrayInputStream, DataInputStream, File}
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{LlmAdjudicationOutput, MatchingContracts, ResolutionWire}

/** Record 674 finding 4 (work order 5A-DE-MATCH-2): the public `LlmAdjudicationOutput.read` is
  * inherited from `ValueCodec`, where it is final, so its visibility cannot be narrowed without
  * changing the `llm-adjudication-output-v1` codec and the `MatchingContracts.modelOutputs`
  * registry. This spec proves instead that no compiled production class of modules/core decodes
  * with it: the constant pool of every main class is read, and none but the codec's own classes
  * references the codec's decoding members or the `modelOutputs` registry. The stub's use of the
  * codec (`create`, `write`) is kept. A positive control shows that the scan finds such a reference
  * where one exists (this module's tests). Shared test source: core and core212.
  *
  * Limits (record 695 R2, work order 5A-DE-MATCH-4):
  *   - Only the main classes of modules/core are scanned: the class directory of this build
  *     variant. Other modules, test classes and jars are not.
  *   - The first scan sees direct member references only. A generic decode entry point that takes
  *     the codec as an argument, for example `ResolutionWire.decodeLine(LlmAdjudicationOutput, …)`,
  *     `ResolutionWire.decodeStrict`, `ObjReader.record`, `optRecord` or `recordVector`, or `read`,
  *     `decode` or `fromWire` called through a `ValueCodec` or `WireCodec` reference, is not
  *     traced: the generic member does not name the codec.
  *   - The second scan narrows that gap with a heuristic only. It flags a non-codec class whose
  *     constant pool references both a member of `LlmAdjudicationOutput$` (its `MODULE$` included)
  *     and one of those generic entry points. It works per class file, so it misses a codec value
  *     handed to another class that decodes generically, a codec reached through a supertype value
  *     or a registry other than `modelOutputs`, and reflection. It can also flag a class that holds
  *     both references for unrelated reasons; such a class needs review, not an allowance.
  */
class ModelOutputReadersSpec extends AnyFunSuite {

  /** The member references (owner internal name, member name) in one class file's constant pool:
    * every Fieldref, Methodref and InterfaceMethodref, which also covers method handles.
    */
  private def memberRefs(bytes: Array[Byte]): Set[(String, String)] = {
    val in = new DataInputStream(new ByteArrayInputStream(bytes))
    assert(in.readInt() == 0xcafebabe, "not a class file")
    in.readUnsignedShort()
    in.readUnsignedShort()
    val count = in.readUnsignedShort()
    val utf8 = new Array[String](count)
    val className = new Array[Int](count)
    val natName = new Array[Int](count)
    val refs = Vector.newBuilder[(Int, Int)]
    var i = 1
    while (i < count) {
      val tag = in.readUnsignedByte()
      if (tag == 1) utf8(i) = in.readUTF()
      else if (tag == 7) className(i) = in.readUnsignedShort()
      else if (tag == 9 || tag == 10 || tag == 11) {
        val owner = in.readUnsignedShort()
        refs += ((owner, in.readUnsignedShort()))
      } else if (tag == 12) {
        natName(i) = in.readUnsignedShort()
        in.readUnsignedShort()
      } else if (tag == 3 || tag == 4 || tag == 17 || tag == 18) in.readInt()
      else if (tag == 5 || tag == 6) {
        in.readLong()
        i += 1
      } else if (tag == 8 || tag == 16 || tag == 19 || tag == 20) in.readUnsignedShort()
      else if (tag == 15) {
        in.readUnsignedByte()
        in.readUnsignedShort()
      } else fail("unknown constant pool tag " + tag)
      i += 1
    }
    refs.result().map { case (c, n) => (utf8(className(c)), utf8(natName(n))) }.toSet
  }

  private def classFiles(dir: File): Vector[File] = {
    val children = Option(dir.listFiles()).map(_.toVector).getOrElse(Vector.empty)
    children.filter(f => f.isFile && f.getName.endsWith(".class")) ++
      children.filter(_.isDirectory).flatMap(classFiles)
  }

  private def outputRoot(c: Class[_]): File =
    new File(c.getProtectionDomain.getCodeSource.getLocation.toURI)

  /** The codec's own classes and the registry, which the scans skip. */
  private val CodecClasses = Set(
    "scholarchain/domain/LlmAdjudicationOutput.class",
    "scholarchain/domain/LlmAdjudicationOutput$.class",
    "scholarchain/domain/MatchingContracts.class",
    "scholarchain/domain/MatchingContracts$.class"
  )

  private val Codec = "scholarchain/domain/LlmAdjudicationOutput$"
  private val Registry = "scholarchain/domain/MatchingContracts$"

  /** The codec members that turn text or a wire value into an output. */
  private val Decoding = Set("read", "decode", "fromWire", "decodeFields")

  /** The generic decode entry points (owner internal name, member name): each decodes with a codec
    * it is given, so its reference does not name the codec.
    */
  private val GenericDecoders: Set[(String, String)] =
    Set(
      ("scholarchain/domain/ResolutionWire$", "decodeLine"),
      ("scholarchain/domain/ResolutionWire$", "decodeStrict"),
      ("scholarchain/domain/ObjReader", "record"),
      ("scholarchain/domain/ObjReader", "optRecord"),
      ("scholarchain/domain/ObjReader", "recordVector")
    ) ++ (for {
      owner <- Set("scholarchain/domain/ValueCodec", "scholarchain/domain/WireCodec")
      name <- Set("read", "decode", "fromWire")
    } yield (owner, name))

  /** The heuristic of the second scan: the references of one class file to the codec and to a
    * generic decode entry point, or empty unless it holds both.
    */
  private def genericSuspects(bytes: Array[Byte]): Set[(String, String)] = {
    val refs = memberRefs(bytes)
    val codec = refs.filter(_._1 == Codec)
    val generic = refs.filter(GenericDecoders)
    if (codec.nonEmpty && generic.nonEmpty) codec ++ generic else Set.empty
  }

  /** The offending references of one class file. */
  private def offences(bytes: Array[Byte]): Set[(String, String)] =
    memberRefs(bytes).filter { case (owner, name) =>
      (owner == Codec && Decoding(name)) || (owner == Registry && name == "modelOutputs")
    }

  test("no production class of modules/core decodes raw model bytes with the output codec") {
    val root = outputRoot(classOf[LlmAdjudicationOutput])
    assert(root.isDirectory, "expected the main class directory, got " + root)
    val classes = classFiles(root)
    assert(classes.size > 100, "expected the core main classes in " + root)
    val own = CodecClasses
    val base = root.toURI
    val found = classes.flatMap { f =>
      val rel = base.relativize(f.toURI).getPath
      if (own(rel)) Vector.empty
      else offences(Files.readAllBytes(f.toPath)).toVector.map(r => rel + " -> " + r)
    }
    assertResult(Vector.empty)(found)
    // The validator, the only reader of raw model bytes, is among the scanned classes and uses the
    // codec's construction members only.
    val validator = new File(root, "scholarchain/matching/LlmOutputValidator$.class")
    assert(validator.isFile)
    val validatorRefs = memberRefs(Files.readAllBytes(validator.toPath))
    assert(validatorRefs.exists(_ == ((Codec, "create"))), validatorRefs)
    assert(MatchingContracts.modelOutputs == Vector(LlmAdjudicationOutput))
  }

  test("no non-codec class of modules/core holds the codec and a generic decode entry point") {
    val root = outputRoot(classOf[LlmAdjudicationOutput])
    assert(root.isDirectory, "expected the main class directory, got " + root)
    val classes = classFiles(root)
    assert(classes.size > 100, "expected the core main classes in " + root)
    val base = root.toURI
    val scanned =
      classes.map(f => base.relativize(f.toURI).getPath -> f).filterNot(x => CodecClasses(x._1))
    val found = scanned.flatMap { case (rel, f) =>
      genericSuspects(Files.readAllBytes(f.toPath)).toVector.sorted.map(r => rel + " -> " + r)
    }
    assertResult(Vector.empty)(found)
    // The scan sees the classes that do hold the codec: the validator and the stub.
    val holders = scanned.collect {
      case (rel, f) if memberRefs(Files.readAllBytes(f.toPath)).exists(_._1 == Codec) => rel
    }
    assert(holders.contains("scholarchain/matching/LlmOutputValidator$.class"), holders)
    // ... and the classes that call a generic entry point, such as the resolution line readers.
    val generic = scanned.filter { case (_, f) =>
      memberRefs(Files.readAllBytes(f.toPath)).exists(GenericDecoders)
    }
    assert(generic.nonEmpty, "expected generic decode callers in " + root)
  }

  test("positive control: the second scan flags a generic decode of the codec") {
    // This spec decodes a line through the generic entry point, so its own classes hold both.
    val line = "{}".getBytes("UTF-8")
    assert(ResolutionWire.decodeLine(LlmAdjudicationOutput, line).isLeft)
    val root = outputRoot(classOf[ModelOutputReadersSpec])
    val spec = classFiles(new File(root, "scholarchain/matching"))
      .filter(_.getName.startsWith("ModelOutputReadersSpec"))
    assert(spec.nonEmpty, "expected the ModelOutputReadersSpec classes in " + root)
    val found = spec.flatMap(f => genericSuspects(Files.readAllBytes(f.toPath)))
    assert(found.contains(("scholarchain/domain/ResolutionWire$", "decodeLine")), found)
    assert(found.exists(_._1 == Codec), found)
    // The first scan does not see it: decodeLine does not name the codec (the limit above). This
    // spec's own `modelOutputs` reference is the registry rule, not a codec member.
    assert(spec.forall(f => !offences(Files.readAllBytes(f.toPath)).exists(_._1 == Codec)))
  }

  test("positive control: the scan finds the codec's read where a test calls it") {
    val root = outputRoot(classOf[MatchingContractsSpec])
    val spec = classFiles(new File(root, "scholarchain/matching"))
      .filter(_.getName.startsWith("MatchingContractsSpec"))
    assert(spec.nonEmpty, "expected the MatchingContractsSpec classes in " + root)
    val found = spec.flatMap(f => offences(Files.readAllBytes(f.toPath)))
    assert(found.contains((Codec, "read")), found)
  }
}
