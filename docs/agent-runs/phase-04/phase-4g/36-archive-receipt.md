# Phase 4G review archive receipt

This receipt was written after the archive was built, so the archive does not contain it.

| Item | Value |
|---|---|
| **Durable copy** | `/home/namkhanh/scholarchain-review-archives/ScholarChain-phase4g-review-20261105T080032Z-f529c2be.tar.gz` |
| **SHA-256** | `31f5bfd32cd2196da5737adf3b46a9d31d16ea624d1183c1524eb7570e8ac418`, printed by the builder and recomputed with `sha256sum` |
| Bytes | 5,630,319 |
| Members | 1,700: 1,694 allowlisted repository files under `repo/`, plus 6 generated files (`STATE.txt`, `CHANGED-PATHS.txt`, `tracked-changes-against-base.diff`, `ALLOWLIST.txt`, `HANDOFF-REPORT.md` identical to `35`, `SHA256SUMS`) |
| Builder | `phase-4g/tools/package_4g.py`, derived from the 4F builder. Base `f529c2b`, snapshot `gates/c6-2/c6-2.post.sha256` |

## Allowlist

- **Snapshot (520):** the C6-2 final-check paths. The builder re-hashed every one and found no drift. All 64 delta paths (`raw-4g-delta-paths.txt`, 27 tracked and 37 untracked) are among them.
- **Context (8):** `CLAUDE.md`, `docs/agents.md`, and six role files.
- **Evidence (1,166):** every file in `phase-4g/` up to `35`, including the gates, tools and delta lists, and the planning package `next-slice-4g/`.
- **Excluded:** `target/`, `datasets/cache/`, `__pycache__`, credentials, settings, hooks and the test marker. The excluded-pattern scan found nothing.

## Verification after reopening

**Builder:**
- 1,699 of 1,699 `SHA256SUMS` entries verify, and 1,694 of 1,694 repository members equal the live files.
- The delta is present, and there are no failures.

**Durable copy, reopened separately:**
- 1,700 members, 0 duplicates, 0 unsafe paths, and the member set equals `SHA256SUMS`.
- 1,699 of 1,699 hashes verify.
- It contains `STATE.txt`, `HANDOFF-REPORT.md`, `35`, `raw-4g-delta.sha256` and the C6-2 snapshot.

## Secret-pattern hits

The scan had 6 hits, all reviewed and kept, so the builder exited 1, as in 4D, 4E and 4F:
- **Five core configuration test fixtures, unchanged from `f529c2b`:** `secret-looking-v1.example.conf`, `ConfigComponentSpec.scala`, `ConfigDottedKeySpec.scala`, `ConfigLoaderSpec.scala` and `ConfigSecretsSpec.scala`. Each match is the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` or a bare `-----BEGIN PRIVATE KEY` header.
- **`phase-4g/tools/package_4g.py` itself,** whose scan pattern contains the literal text `github_pat_`.

No credential is present.
