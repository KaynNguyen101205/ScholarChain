# Record 08: code-reviewer order CR-G1-1 (orchestrator)

Issued 2026-11-14, in parallel with TE-G1-1 (record 06). The reviewer is read-only and runs no build.

- **Subject:** the uncommitted SP-G1-1 delta under `modules/spark/**`.
  - Frozen diff: `07-g1-delta.diff`, SHA-256 `ae7a95416dea401ed96ad4aac65ee4047314921f86af213eb8e8a92587ff54e1`.
  - Per-file pins: `07-g1-delta-files.sha256`.
- **Standard:** the owner order, record 00 §3, plus these checks:
  - F-17 and policy-hash semantics;
  - the CLI flag rename and exit codes;
  - Spark discipline;
  - the probe's confinement;
  - that Phase 5's reader tests are not weakened;
  - ownership.
- **Independence:** the reviewer forms its verdict before it reads the implementer's report (record 05).
- **Verdict:** APPROVE or REQUEST_CHANGES, with verified findings.
