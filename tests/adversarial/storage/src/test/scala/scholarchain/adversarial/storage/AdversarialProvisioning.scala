package scholarchain.adversarial.storage

import java.nio.charset.StandardCharsets

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

// Work order T6 (Phase 7C, WO-7C-4, E2): the shared TEST-SIDE provisioning helper of the
// independent adversarial suites. Since WO-7C-4 the release loader is consume-only: it never
// creates an index and never writes a binding. Physical provisioning belongs to P12, binding
// packaging to P13 and binding publication to P14; in these local fixtures this helper stands in
// for them by calling the RAW fakes directly (never through a spy), before observation.
//
// Fingerprints here are synthetic `efp1-<64 hex>` values (E5: storage checks syntax only and never
// recomputes them). Nothing here is evidence of any AWS service's behavior.
object AdversarialProvisioning {

  /** The release every adversarial fixture loads unless a test says otherwise. */
  val Release = "adv-release-1"

  /** A syntactically valid synthetic fingerprint `efp1-<sha256 hex of the seed>`. */
  def fingerprint(seed: String): String =
    IndexBinding.FingerprintPrefix +
      IdHash.hex(IdHash.sha256(("adv-fingerprint/" + seed).getBytes(StandardCharsets.UTF_8)))

  /** The binding declaration of one index: its generation and a separate model fingerprint. */
  def declaration(spec: VectorIndexSpec, seed: String = "gen-0"): BindingDeclaration =
    BindingDeclaration(
      GenerationRef(spec.kind.logicalName, fingerprint(seed + "/generation")),
      fingerprint(seed + "/model")
    )

  def declarations(
      parts: Vector[scholarchain.storage.replay.VectorPlanPart],
      seed: String = "gen-0"
  ): Map[String, BindingDeclaration] =
    parts.map(p => p.spec.indexName -> declaration(p.spec, seed)).toMap

  /** The binding v2 a release expects for `spec` in `bucket`. */
  def binding(
      spec: VectorIndexSpec,
      bucket: String,
      release: String = Release,
      decl: Option[BindingDeclaration] = None
  ): IndexBindingV2 =
    IndexBinding.expected(spec, bucket, release, decl.getOrElse(declaration(spec)))

  def bindingRef(zones: ZoneMap, bucket: String, indexName: String): ObjectRef =
    IndexBinding.ref(zones, bucket, indexName)

  /** Creates the physical index and publishes its binding v2 through the RAW fakes. With
    * `createIndex = false` or `writeBinding = false` one half is left out deliberately.
    */
  def provision(
      vectors: VectorStorePort,
      objects: ObjectStorePort,
      zones: ZoneMap,
      bucket: String,
      spec: VectorIndexSpec,
      release: String = Release,
      decl: Option[BindingDeclaration] = None,
      createIndex: Boolean = true,
      writeBinding: Boolean = true
  ): IndexBindingV2 = {
    val b = binding(spec, bucket, release, decl)
    if (createIndex) {
      val created = vectors.createIndex(bucket, spec.definition)
      if (created != Right(CreateIndexOutcome.Created))
        throw new AssertionError(
          "test provisioning: createIndex " + spec.indexName + ": " + created
        )
    }
    if (writeBinding) publishBinding(objects, zones, bucket, spec.indexName, b.bytes)
    b
  }

  /** Writes exact binding bytes (valid or deliberately broken) create-only, raw. */
  def publishBinding(
      objects: ObjectStorePort,
      zones: ZoneMap,
      bucket: String,
      indexName: String,
      bytes: ByteContent
  ): Unit = {
    val put = objects.putIfAbsent(bindingRef(zones, bucket, indexName), bytes)
    if (!put.exists(_.isInstanceOf[PutOutcome.Written]))
      throw new AssertionError("test provisioning: binding " + indexName + ": " + put)
  }
}
