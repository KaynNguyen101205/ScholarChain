# Refreshed review archive receipt (EXT repair)

This file was written after the archive was built, so the archive does not contain it. It is excluded, as is the earlier `../handoff/02-archive-receipt.md` for the previous archive, which remains valid for that file only.

| Item | Value |
|---|---|
| Current archive | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/review-package/ScholarChain-phase4b2-ext-review-20261103T175153Z-37e3d339.tar.gz` |
| Bytes | 1,608,425 |
| Members | 685: 678 allowlisted repository files under `repo/`, and 7 generated files at the root |
| SHA-256 | `c78e2f8c29e731bc57f551acdbd0578aed3356960f91a5a05013531811624246` |
| Superseded, not deleted | `...ScholarChain-phase4b2-ext-review-20261103T175137Z-ae2b7baa.tar.gz`, SHA-256 `e50d4490c31bf439525226faa426b39cf1fb3c4dc95cb4cb10ee93138cfdd3aa`. Its `STATE.txt` named the old delta inventory, and its `CHANGED-PATHS.txt` said "t2" instead of "x3". Its repository members are identical. Do not use it |
| Previous handoff archive | `...ScholarChain-phase4b2-review-20261103T125740Z-875d6e16.tar.gz`, SHA-256 `9477436...0be7`. It represents the pre-EXT tree |

**Allowlist:**
- The 194 paths of `ext/gates/x3/x3-check.post.sha256`, each re-hashed against it before packing, with no drift.
- The 14 context files of the earlier handoff.
- All 470 files then in `docs/agent-runs/phase-04/phase-4b2/`, including `ext/` up to `10`.

The 4B2 delta against the pre-4B2 baseline is 58 paths, listed in `ext/raw-final-4b2-delta-paths-x3.txt` with hashes in `ext/raw-final-4b2-delta-x3.sha256`. `HANDOFF-REPORT.md` at the archive root is `ext/10-dispositions-and-handoff.md`. Run outputs come from the byte-identical copies in `ext/raw/final-runs-3/`. Nothing was taken from `target/`.

**Verification after reopening:**
- All members are regular files under one root, with no absolute path, no `..` and no duplicates.
- The member set equals `SHA256SUMS`, and 684 of 684 hashes verify.
- 678 of 678 repository members equal the live files.
- The full delta is present.
- No `.git`, cache, `target`, `.pyc`, compiled or archive file, credential file name, settings, hook, marker or unrelated file.

**Secret-pattern hits: 6, all reviewed and kept.** The builder therefore exited 1.
- The same 5 core configuration test fixtures as before. They hold the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` and a bare PEM header, are tracked in HEAD since Phase 3, and are labelled fake.
- `../handoff/02-archive-receipt.md`, which quotes that same documented example key and the PEM header text while explaining the earlier hits. It contains no credential.
