# Record 06: code-reviewer order CR-G4-1 (orchestrator)

Issued 2026-11-14, in parallel with TE-G4-1 (record 05). The reviewer is read-only and runs no build.

- **Subject:** the SP-G4-1 implementation delta.
  - Frozen diff: `04-g4-impl.diff`, SHA-256 `f166faf94b8281a49c507cfd234363a610923e9197a77230b9a6669bcdd3a85a`.
  - Per-file pins: `04-g4-impl-files.sha256`, SHA-256 `3b7f8718d012af5abafaf93cf48d335eb682d8b946ac85efd5191d0827692a38`, covering 12 files.
- **Standard:** record 00, sections 2, 3, 5 and 6, plus these specific checks:
  - pair-candidate divergence from J08;
  - whole-work exclusion on an integrity-rejected J08 pair row;
  - the v3-g4 manifest rules and their interaction with CR-6 F3;
  - FX-COMPLETE-WORK-1 and v0–v2 manifests unchanged;
  - the projection and G1 checks unchanged;
  - Spark discipline;
  - ownership.
- **Independence:** the reviewer forms its verdict before it reads record 03.
