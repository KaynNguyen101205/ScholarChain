# Refreshed review archive receipt (F6 repair)

This file was written after the archive was built, so the archive does not contain it. Earlier receipts (`../11-archive-receipt.md`, `../../handoff/02-archive-receipt.md`) remain valid for their own archives only.

| Item | Value |
|---|---|
| **Authoritative archive** | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/review-package/ScholarChain-phase4b2-f6-review-20261103T201047Z-ea859abd.tar.gz` |
| Bytes | 1,902,439 |
| Members | 895: 888 allowlisted repository files under `repo/`, and 7 generated files at the root |
| **SHA-256** | `4d5dc46b1391618d2b93b2b1ad9ecd2ffd8918491fe194d4398f22f6425b651f` (from the builder, and recomputed separately with `sha256sum`) |
| Builder | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/handoff4b2_f6_package.py`, derived from the EXT builder by substituting the snapshot, delta, handoff and state text |
| **Superseded, not deleted** | `...ScholarChain-phase4b2-ext-review-20261103T175153Z-37e3d339.tar.gz`, SHA-256 `c78e2f8c...1624246`. Authoritative for the EXT repair only, before F6 |
| Superseded, not deleted | `...ScholarChain-phase4b2-ext-review-20261103T175137Z-ae2b7baa.tar.gz`, SHA-256 `e50d4490...cfdd3aa`. Already marked do-not-use in `../11` |
| Superseded, not deleted | `...ScholarChain-phase4b2-review-20261103T125740Z-875d6e16.tar.gz`, SHA-256 `9477436...0be7`. The pre-EXT tree |

**Allowlist:**
- The 196 paths of `gates/f3-2/f3-check-2.post.sha256`. Each was re-hashed by the builder; there was no drift.
- The same 14 context files as before.
- All 678 files then in `docs/agent-runs/phase-04/phase-4b2/`, including `ext/f6/` up to `11`. That is 207 F6 files.

**Contents:**
- `HANDOFF-REPORT.md` is `11-dispositions-and-handoff.md`, byte-identical.
- `STATE.txt` names:
  - f3-check-2 as the final check, and final-runs-5 as the cited runs;
  - f3-check and final-runs-4 as superseded and kept;
  - the 60-path delta.
- `CHANGED-PATHS.txt` lists the 60-path 4B2 delta hashed from the f3-check-2 snapshot, plus the 4B1 pin. Neither generated file contains a stale x3 or t2 reference.
- Run outputs come from the byte-identical copies in `raw/final-runs-4/` and `raw/final-runs-5/`. Nothing was taken from `target/`.

**Verification after reopening:**
- All members are regular files under one root, with no absolute path, no `..` and no duplicates.
- The member set equals `SHA256SUMS`, and 894 of 894 hashes verify.
- 888 of 888 repository members equal the live files.
- The full delta is present.
- No `.git`, cache, `target`, `.pyc`, compiled or archive file, credential file name, settings, hook, marker or unrelated file.

**Secret-pattern hits: 7, all reviewed and kept.** The builder therefore exited 1, as for the earlier archives. Every match is the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` or a bare `-----BEGIN PRIVATE KEY` header:
- the 5 core configuration test fixtures, tracked since Phase 3 and labelled fake;
- `../../handoff/02-archive-receipt.md` and `../11-archive-receipt.md`, which quote that example key while explaining the earlier hits.

None of the F6 evidence, `modules/hadoop` or `tests/adversarial` matches. No credential is present.
