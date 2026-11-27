package scholarchain.spark

/** Separate v2 holder; the historical v1 registry remains unchanged. Exact bytes accepted for
  * c10k/c50k by owner record P5-SCALE-AUTHOR-RESOLUTION-V2-OWNER-ACCEPTANCE-01.json
  * (34b6d546b09141e41250d76534ba83be86b3330dc6479e9511bb77378499d74c), implemented under
  * P5-SCALE-V2-ADMISSION-WORK-ORDER-01.md
  * (34906a836e4b9678fbfa3d7221e1fc266df0723851562bec28133fa91e75f199). Reader dispatch binds this
  * holder to resolution-run-completion-v2 and researcher-resolution-v2.
  */
object ResolutionAcceptanceV2 {
  object ProductionV2 extends PolicyAcceptance {
    val setName: String = "ResolutionAcceptanceV2.ProductionV2"
    val Accepted: Set[String] = Set(
      "sha256:bbf358124370bf629ffae4ecdabb6b20a0a620d2bf2e5b158b16fd555d93f739"
    )

    def accepts(policySha256: String): Boolean =
      policySha256 != null && Accepted.contains(policySha256)
  }
}
