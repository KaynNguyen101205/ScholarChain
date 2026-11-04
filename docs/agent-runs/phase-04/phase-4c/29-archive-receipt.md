# Phase 4C review archive receipt

This file was written after the archive was built, so the archive does not contain it.

| Item | Value |
|---|---|
| **Authoritative archive** | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/review-package/ScholarChain-phase4c-review-20261103T233817Z-dff668e6.tar.gz` |
| **SHA-256** | `3bba39db4c78b34b46de08d72d64533ea46cb3a752394312a15fe61c68b51b6e`, from the builder and recomputed with `sha256sum` |
| Bytes | 1,578,254 |
| Members | 675: 669 allowlisted repository files under `repo/`, plus 6 generated files at the root (`STATE.txt`, `CHANGED-PATHS.txt`, `tracked-changes-against-base.diff`, `ALLOWLIST.txt`, `HANDOFF-REPORT.md` = `28`, `SHA256SUMS`) |
| Builder | `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/package_4c.py`, written new for 4C because the earlier builders were lost at the reboot |
| Superseded | None for 4C. The 4B archives were lost at the reboot (`18`); their SHA-256 values remain in their receipts |

**Volatile location.** The archive sits in the session scratchpad under `/tmp`, which the 16:56 reboot cleared once already (`18`). Copy it to durable storage before relying on it.

## Allowlist

- The 244 paths of `gates/a2/final-check-2.post.sha256`, each re-hashed against it with no drift. This set contains the full 4C delta of 56 paths, plus the unchanged files of the inventory path set.
- 6 context files: `CLAUDE.md`, `docs/agents.md`, and the role files of domain-engineer, hadoop-engineer, test-engineer and code-reviewer.
- 419 evidence files: the 7 planning files in `next-slice-4c/`, and every file in `phase-4c/` up to `28`. That includes the decision record `00`, the gates and raw outputs, and the tools.

**Excluded:** `__pycache__`, `.pyc`, `target/`, Hadoop `.crc` sidecars (never copied into `raw/`), caches, credentials, settings, hooks and the marker.

## Verification after reopening

- All members are regular files under one root, with no absolute path, no `..` and no duplicates.
- The member set equals `SHA256SUMS`, and 674 of 674 hashes verify.
- 669 of 669 repository members equal the live files.
- The full delta is present.
- The excluded-pattern scan found no hits.

**Secret-pattern hits: 5, all reviewed and kept.** The builder therefore exited 1.
- Every hit is the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` or a bare `-----BEGIN PRIVATE KEY` header.
- The hits are in the core configuration test fixtures, which are tracked since Phase 3, labelled fake, and unchanged against HEAD.
- No credential is present.
