package scholarchain.storage.fixture

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

/** TEST-ONLY provisioning of release targets (WO-7C-4, E2).
  *
  * In production P12 provisions the physical index, P13 packages the binding and P14 publishes it;
  * storage only reads both. Tests stand in for those owners here, through the raw ports, so that a
  * consume-only loader and the strict guard have a provisioned target to read. Nothing in main
  * source provisions.
  *
  * The fingerprints are opaque fixture values with the `efp1-<64 hex>` syntax. They are NOT
  * computed by the Phase 8 fingerprint algorithm; storage never recomputes a fingerprint.
  */
object Provisioning {

  val ReleaseId = "fixture-release-1"

  def fingerprint(seed: String): String =
    IndexBinding.FingerprintPrefix + IdHash.hex(IdHash.sha256(Utf8.encode(seed)))

  val ModelFingerprint: String = fingerprint("synthetic/phase7c/model-fingerprint-1")

  def declaration(
      spec: VectorIndexSpec,
      modelFingerprint: String = ModelFingerprint
  ): BindingDeclaration =
    BindingDeclaration(GenerationRef(spec.kind.logicalName, modelFingerprint), modelFingerprint)

  def declarations(specs: Vector[VectorIndexSpec]): Map[String, BindingDeclaration] =
    specs.map(s => s.indexName -> declaration(s)).toMap

  def binding(
      spec: VectorIndexSpec,
      bucket: String = GraphAndVectorFixture.VectorBucket,
      releaseId: String = ReleaseId,
      decl: Option[BindingDeclaration] = None
  ): IndexBindingV2 =
    IndexBinding.expected(spec, bucket, releaseId, decl.getOrElse(declaration(spec)))

  /** Creates the physical index (or confirms an identical one) and publishes its binding v2
    * create-only (or confirms identical bytes). Idempotent.
    */
  def provision(
      vectors: VectorStorePort,
      objects: ObjectStorePort,
      zones: ZoneMap,
      spec: VectorIndexSpec,
      bucket: String = GraphAndVectorFixture.VectorBucket,
      releaseId: String = ReleaseId,
      decl: Option[BindingDeclaration] = None
  ): Unit = {
    createIndex(vectors, spec.definition, bucket)
    publishBinding(objects, zones, binding(spec, bucket, releaseId, decl))
  }

  /** Reads first, so a repeat makes no mutating call: an existing identical index is accepted. */
  def createIndex(vectors: VectorStorePort, definition: IndexDefinition, bucket: String): Unit =
    vectors.getIndex(bucket, definition.indexName) match {
      case Right(Some(d)) if d == definition => ()
      case Right(Some(d))                    =>
        sys.error("provisioning: " + definition.indexName + " exists as " + d)
      case Right(None) =>
        vectors.createIndex(bucket, definition) match {
          case Right(CreateIndexOutcome.Created) => ()
          case other => sys.error("provisioning: createIndex returned " + other)
        }
      case Left(f) => sys.error("provisioning: getIndex failed: " + f)
    }

  def publishBinding(objects: ObjectStorePort, zones: ZoneMap, b: IndexBindingV2): Unit =
    publishBytes(objects, IndexBinding.ref(zones, b.bucket, b.indexName), b.bytes)

  /** Publishes bytes at a binding location (also for malformed-binding tests). Reads first, so a
    * repeat with identical bytes makes no mutating call; different bytes are an error.
    */
  def publishBytes(objects: ObjectStorePort, ref: ObjectRef, bytes: ByteContent): Unit =
    objects.get(ref) match {
      case Right(Some(o)) if o.content == bytes => ()
      case Right(Some(_)) => sys.error("provisioning: another binding already exists at " + ref)
      case Right(None)    =>
        objects.putIfAbsent(ref, bytes) match {
          case Right(PutOutcome.Written(_)) => ()
          case other => sys.error("provisioning: binding put returned " + other)
        }
      case Left(f) => sys.error("provisioning: binding read failed: " + f)
    }
}
