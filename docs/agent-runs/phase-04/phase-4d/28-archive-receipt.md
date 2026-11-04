# Phase 4D review archive receipt

This receipt is written after the archive was built, so the archive does not contain it.

| Item | Value |
|---|---|
| **Durable copy** (outside `/tmp`) | `/home/namkhanh/scholarchain-review-archives/ScholarChain-phase4d-review-20261104T031104Z-fc58b475.tar.gz` |
| Session copy | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/review-package/ScholarChain-phase4d-review-20261104T031104Z-fc58b475.tar.gz` |
| **SHA-256, both copies** | `0d7bb30a47bc953d96e64fb1bb563f521756ccc644e62833a97fb3899162792a`, from the builder and recomputed with `sha256sum` on each copy |
| Bytes | 2,009,997 |
| Members | 857: 851 allowlisted repository files under `repo/`, and 6 generated files at the root: `STATE.txt`, `CHANGED-PATHS.txt`, `tracked-changes-against-base.diff`, `ALLOWLIST.txt`, `HANDOFF-REPORT.md` (identical to `27`) and `SHA256SUMS` |
| Builder | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/package_4d.py`, derived from the 4C builder |

## Allowlist

- **Snapshot:** the 294 paths of `gates/j2-check/hashes/j2-check.post.sha256`, the final integrated check. The builder re-hashed every path and found no drift. The full 56-path 4D delta is among them.
- **Context files (6):** `CLAUDE.md`, `docs/agents.md`, and the role files of the domain, hadoop, test and code-reviewer agents.
- **Evidence (551 files):** every file in `docs/agent-runs/phase-04/phase-4d/` up to `27`. This includes:
  - the order;
  - the design records, rulings and reports;
  - the unique gate directories, including the exposing gates `t1` and `a1`;
  - `raw/baseline`, `raw/after`, `raw/demo` and `raw/replay`;
  - the tools.

**Excluded:** `__pycache__` and `.pyc` (none were present), `target/`, Hadoop `.crc` sidecars (never copied into `raw/`), caches, credentials, settings, hooks and the marker.

## Verification after reopening

- Every member is a regular file under one root, with no absolute path, no `..` and no duplicates.
- The member set equals `SHA256SUMS`, and 856 of 856 hashes verify.
- 851 of 851 repository members equal the live files.
- The delta is present in full.
- The excluded-pattern scan found nothing.
- Spot checks found the order, the handoff, the replay commands, both comparison results, the exit files of `j2-check`, `t1` and `a1`, and the v2 demonstration tool.

## Secret-pattern hits

There were 5 hits, all reviewed and kept, and the builder therefore exited 1. They are in the core configuration test fixtures, which have been tracked since Phase 3, are labelled fake, and are unchanged against HEAD. Each match is either the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` or a bare `-----BEGIN PRIVATE KEY` header. No credential is present.
