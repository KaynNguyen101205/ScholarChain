# Phase 4E review archive receipt

This receipt was written after the archive was built, so the archive does not contain it.

| Item | Value |
|---|---|
| **Durable copy** (outside `/tmp`) | `/home/namkhanh/scholarchain-review-archives/ScholarChain-phase4e-review-20261104T100646Z-b3af3905.tar.gz` |
| Session copy | `/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/review-package/ScholarChain-phase4e-review-20261104T100646Z-b3af3905.tar.gz` |
| **SHA-256, both copies** | `de8ec9333fec0988ca70bda0d679367ffbf87a4040ac7444aef04d59e5a30a9a`, printed by the builder and recomputed with `sha256sum` on each copy |
| Bytes | 3,317,233 (both copies) |
| Members | 1,179. That is 1,173 allowlisted repository files under `repo/`, plus 6 generated files at the root: `STATE.txt`, `CHANGED-PATHS.txt`, `tracked-changes-against-base.diff`, `ALLOWLIST.txt`, `HANDOFF-REPORT.md` (identical to `36`) and `SHA256SUMS` |
| Builder | `/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/package_4e.py`, derived from the 4D builder |

## Allowlist

- **Snapshot:** the 383 paths of `gates/a2/hashes/a2-check.post.sha256`, the final integrated check. The builder re-hashed every path and found no drift. All 112 delta paths are among them.
- **Context (7):** `CLAUDE.md`, `docs/agents.md`, and the role files of entity-resolution-engineer, domain-engineer, hadoop-engineer, test-engineer and code-reviewer.
- **Evidence (784):**
  - every file in `docs/agent-runs/phase-04/phase-4e/` up to `36`: orders, reports, rulings, the unique gate copies (including the exposing `t1`), `raw/baseline`, `raw/after`, `raw/demo`, `raw/recompare`, `raw/replay`, the tools and the superseded draft;
  - the 20 planning files of `docs/agent-runs/phase-04/next-slice-4e/`.
- **Excluded:** `__pycache__` and `.pyc` (none in the archive; the stray repository `.pyc` is not allowlisted), `target/`, Hadoop `.crc` sidecars (never copied into `raw/`), caches, credentials, settings, hooks and the marker.

## Verification after reopening

- Every member is a regular file under one root, with no absolute path, no `..` and no duplicates.
- The member set equals `SHA256SUMS`, and 1,178 of 1,178 hashes verify.
- 1,173 of 1,173 repository members equal the live files.
- The delta is present in full.
- The excluded-pattern scan found nothing.
- The durable copy was reopened separately with the same result (1,178 of 1,178), and it contains `HANDOFF-REPORT.md` and record `36`.

## Secret-pattern hits

There were 5 hits, all reviewed and kept, and the builder therefore exited 1, as in 4D. They are in the core configuration test fixtures and specs:
- `secret-looking-v1.example.conf`;
- `ConfigComponentSpec.scala`, `ConfigDottedKeySpec.scala`, `ConfigLoaderSpec.scala` and `ConfigSecretsSpec.scala`.

Each match is the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` or a bare `-----BEGIN PRIVATE KEY` header. Every file has the same match counts as at HEAD `b3af390`, and no line that 4E added matches the pattern. No credential is present.
