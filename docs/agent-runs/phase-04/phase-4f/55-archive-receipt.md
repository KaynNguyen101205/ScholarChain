# Phase 4F review archive receipt

This receipt was written after the archive was built, so the archive does not contain it.

| Item | Value |
|---|---|
| **Durable copy** (outside `/tmp`) | `/home/namkhanh/scholarchain-review-archives/ScholarChain-phase4f-review-20261104T225502Z-0bd448ce.tar.gz` |
| Session copy | `/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/review-package-4f/ScholarChain-phase4f-review-20261104T225502Z-0bd448ce.tar.gz` |
| **SHA-256, both copies** | `235f255af64010b38f6004a854f89937a3e9996a021c22e2aea9305b9467f654`, printed by the builder and recomputed with `sha256sum` on each copy |
| Bytes | 5,880,251 (both copies) |
| Members | 2,195: 2,189 allowlisted repository files under `repo/`, plus 6 generated files (`STATE.txt`, `CHANGED-PATHS.txt`, `tracked-changes-against-base.diff`, `ALLOWLIST.txt`, `HANDOFF-REPORT.md` identical to `54`, `SHA256SUMS`) |
| Builder | `…/scratchpad/package_4f.py`, derived from the 4E builder. Base `0bd448c`, snapshot `gates/s6-2/hashes/s6-2.post.sha256` |

## Allowlist

- **Snapshot (483):** the paths of `gates/s6-2/hashes/s6-2.post.sha256`, the final integrated check. The builder re-hashed every one and found no drift. All 86 delta paths are among them.
- **Context (8):** `CLAUDE.md`, `docs/agents.md`, and the role files of dataset-engineer, entity-resolution-engineer, domain-engineer, hadoop-engineer, test-engineer and code-reviewer.
- **Evidence (1,698):** every file in `docs/agent-runs/phase-04/phase-4f/` up to `54`, and the planning package `docs/agent-runs/phase-04/next-slice-4f/`. The evidence includes:
  - orders, reports, rulings and the reviews;
  - the gate copies, including failed and superseded gates;
  - `raw/baseline`, `raw/after`, `raw/after-2`, `raw/demo-baseline`, `raw/demo-after`, `raw/demo-after-2` and `raw/d1b`;
  - the tools and the delta lists.
- **Excluded:**
  - `target/` and the full k-run output trees; their reports and gate files are included;
  - Hadoop `.crc` sidecars;
  - `datasets/cache/` (the dump, the extract, the re-cuts);
  - `__pycache__` and `.pyc` files;
  - credentials, settings, hooks and the test marker.

## Verification after reopening

- **Builder:** every member is a regular file under one root, with no absolute path, no `..` and no duplicates.
  - The member set equals `SHA256SUMS`, and **2,194 of 2,194** hashes verify.
  - **2,189 of 2,189** repository members equal the live files.
  - The delta is present.
  - The excluded-pattern scan found nothing.
- **Durable copy, reopened separately:** 2,195 members, 0 duplicates, 0 unsafe, the member set equal to `SHA256SUMS`, 2,194 of 2,194 hashes verified. It contains `STATE.txt`, `HANDOFF-REPORT.md`, `53` and the final `raw-4f-delta.sha256`.

## Secret-pattern hits

There were 5 hits, all reviewed and kept, so the builder exited 1, as in 4D and 4E. They are the core configuration test fixtures:
- `secret-looking-v1.example.conf`;
- `ConfigComponentSpec.scala`, `ConfigDottedKeySpec.scala`, `ConfigLoaderSpec.scala` and `ConfigSecretsSpec.scala`.

Each match is the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` or a bare `-----BEGIN PRIVATE KEY` header. All 5 files are unchanged from HEAD `0bd448c` (`git diff --quiet`). No credential is present.
