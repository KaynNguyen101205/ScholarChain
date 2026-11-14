# Owner's refined SP-7 order, and the pre-SP-7 source archive (orchestrator)

## Refined order

The owner sent a refined SP-7 order (2026-11-13, about 16:29 CST) while spark-engineer was already running SP-7 under record 35.

- **Authorized:** implementation and local verification of the mapping-TSV content binding.
- **Not authorized:** acceptance, staging, commit and push.

The refinement adds to record 35:
- **Recoverability:** preserve the pre-SP-7 source before mutation.
- **Original bytes:** the digest covers the original TSV bytes, never normalized rows.
- **v0 compatibility:** previously valid v0 stays valid; previously invalid v0 stays refused; no invented historical digests.
- **Verification boundary:** stated explicitly.
- **More tests:** header and newline byte variants; replacement of the backing file after ingestion, reported as a mismatch distinct from an unavailable file; invalid v0 still refused.
- **Successor inventory:** recorded with full hashes. Record 32 stays byte-for-byte as the pre-SP-7 inventory.
- **Excluded:** N-h, filters, serving, storage, shared core, resolution changes and unrelated campaigns.

These additions were sent to spark-engineer at about 16:31 as an SP-7 addendum, folded into the running work. No duplicate implementation was dispatched.

## Checkpoint at receipt

- cwd and Git root: `/home/namkhanh/ScholarChain-phase06`.
- Branch `phase-06-local-prep`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.
- Index: no staged change.
- Worktree: modified `build.sbt` and `.scalafmt.conf`; everything else is untracked as before.
- **The source tree was still byte-identical to record 32 at 16:29:45.** spark-engineer had not yet edited anything, and no JVM was running in the worktree.

## Pre-SP-7 source archive (recoverability)

| Item | Value |
|---|---|
| File | `36-pre-sp7-source-record32.tar` (POSIX tar, members sorted by name, fixed mtime and owner, no compression) |
| SHA-256 | `ae6624107c184cc8f531d19ea1bd3730e3dbb08ab9f2969822246728f3167afa` |
| Members | 139: exactly the path list of `32-frozen-tree.sha256` |
| Verification | Extracted into a fresh scratchpad directory; `sha256sum -c` against `32-frozen-tree.sha256` passed for all 139 files. The worktree also still equalled record 32 after archiving. |

**Mechanism.** The archive is orchestrator-assembled evidence under `docs/agent-runs/**`, which is human-owned evidence the orchestrator may assemble. It involves no Git operation: no stash, commit, index or ref change. The archive lets any pre-SP-7 file be restored byte for byte, by a human or an owner, if SP-7 is not accepted.

**Guard event.** The first attempt was blocked by `guard-dangerous` because the command also contained `rm -rf` on a scratchpad extract directory. Nothing in that command ran. It was rerun without any deletion, extracting into a new directory instead. The guard was not bypassed.

`32-frozen-tree.sha256` is unchanged (`6f676bc324dae0e997d7a1b7c4d2832667805dff527828e02771b4a9e706e7d3`). It stays the historical pre-SP-7 inventory.
