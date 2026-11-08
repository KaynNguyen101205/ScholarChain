# Record 77: domain-engineer report 5A-DOM-3 (comment-only re-pin) and residual DRAFT comments

Stored by the orchestrator. Order `73`. Shared `modules/core` (core Scala 3, core212 Scala 2.12); comments only; no sbt.

| File | Comment (before → after) | New sha256 (prefix, orchestrator-verified) |
|---|---|---|
| `BlockingPolicy.scala` :24-29 → :24-30 | "DRAFT at SHA-256 e4a7a63e...929a" → "ACCEPTED by human order phase-5a/68 at SHA-256 a742dfcb...428a" | `6a3c6b78465bff6c` |
| `CandidateFeatures.scala` :26-30 → :26-31 | "DRAFT at SHA-256 910ecd01...3606" → "ACCEPTED by human order phase-5a/68 at SHA-256 38ff0bb9...7fd8" | `667084faeba6ba8e` |
| `BlockingPolicyV2Spec.scala` :10-15 → :10-16 | "(DRAFT, SHA-256 e4a7a63e...929a, …)" → "(ACCEPTED by human order phase-5a/68, SHA-256 a742dfcb...428a, …)" | `646d4eb30c3329d1` |
| `CandidateFeaturesV2Spec.scala` :10-14 → :10-15 | "(DRAFT, SHA-256 910ecd01...3606, …)" → "(ACCEPTED by human order phase-5a/68, SHA-256 38ff0bb9...7fd8, …)" | `74ebeb5670f1a86c` |

Each paragraph rewrapped greedily at 100 columns (one extra line each; later lines in these files shift +1). Owner checks: policy hashes match record 72; `scalafmt 3.11.5 --config .scalafmt.conf --check` on the four files passes; no old hash prefix remains in `modules/core/src`. Not tested by sbt (comments only; the integrated gate will).

**Residual stale "DRAFT" comments (no hash), found by the owner and by orchestrator grep:** `BlockingPolicy.scala:201`, `CandidateFeatures.scala:69`, `MatchCandidates.scala:23-24` (domain-engineer, order `78`); `modules/hadoop/.../CandidateLabels.scala:74`, `CandidateBlockingV2Spec.scala:28` (hadoop-engineer, order `79`). Comment-only follow-ups, routed so the commit carries no stale status text.
