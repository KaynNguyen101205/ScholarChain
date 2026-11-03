# Phase 4B2 review archive receipt

This file was written after the archive was built, so the archive does not contain it.

| Item | Value |
|---|---|
| Path | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/review-package/ScholarChain-phase4b2-review-20261103T125740Z-875d6e16.tar.gz` |
| Bytes | 1,170,020 |
| Members | 543: 536 allowlisted repository files under `repo/`, and 7 generated files at the root |
| SHA-256 | `947743688de5e4777481fa5a07c60ccfacc29dbb7c6aa8a31c251784178e0be7` |
| Builder | `handoff4b2_package.py` in the session scratchpad. It is not in the archive |

**Allowlist:**
- The 190 paths of `gates/t2/t2-check.post.sha256`, each re-hashed against it before packing, with no drift. This includes the 54-path 4B2 delta, the accepted 4B1 implementation, `modules/core`, `tests/contracts`, `build.sbt`, `project/*`, `.scalafmt.conf` and the two input samples.
- 14 context files: `CLAUDE.md`, `docs/agents.md`, five role files (hadoop-engineer, test-engineer, code-reviewer, domain-engineer, build-engineer), and from 4B1 the files `21`, `22`, `23`, `24`, `25`, inventory `08` and the offline wrapper.
- The 332 files then in `docs/agent-runs/phase-04/phase-4b2/`, including `handoff/` up to `01`.

The run outputs needed for review are the byte-identical copies already in `raw/final-runs-2/`. Nothing was taken from `target/`.

**Generated files at the archive root:** `STATE.txt`, `CHANGED-PATHS.txt`, `tracked-changes-against-base.diff` (from `git diff --no-ext-diff --no-textconv --no-color`; only the two tracked 4B1 changes), `untracked-implementation-files.txt` (69 entries), `ALLOWLIST.txt`, `HANDOFF-REPORT.md` and `SHA256SUMS`.

**Verification after reopening:**
- All members are regular files under one root, with no absolute path, no `..` and no duplicates.
- The member set equals `SHA256SUMS`.
- 542 of 542 hashes verify inside the archive.
- 536 of 536 repository members equal the live files.
- The full 4B2 delta is present.
- Pattern exclusion checks found nothing for `.git`, `datasets/cache`, `target`, `.pyc` or `__pycache__`, compiled or archive files, credential file names, agent settings, hooks, the marker, or unrelated user files.

**Secret-pattern scan: 5 hits, reviewed by the orchestrator and kept.** The builder therefore exited 1. The files:
- `modules/core/src/test/resources/config/secret-looking-v1.example.conf`
- `modules/core/src/test/scala/scholarchain/config/ConfigComponentSpec.scala`
- `modules/core/src/test/scala/scholarchain/config/ConfigDottedKeySpec.scala`
- `modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala`
- `modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala`

They match the AWS documentation's example access key ID `AKIAIOSFODNN7EXAMPLE`, and a bare `-----BEGIN PRIVATE KEY-----` header with no key body. They are deliberate fixtures for the configuration loader's secret-detection tests. They are tracked in HEAD `fcdd3cf` since Phase 3, and the `.conf` file states that they are fake examples. No real credential was found.
