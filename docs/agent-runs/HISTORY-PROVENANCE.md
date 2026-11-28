# History provenance: commit hashes quoted in phase records

Some phase records under `docs/agent-runs/` (for example `commit.txt` and `commit-message.txt` files) quote commit hashes, or carry no hash at all.
Those records are historical evidence and are **not edited**. This note explains why a hash quoted there may not resolve in this repository.

## Why they do not resolve

The phase work was done in a private working repository. The submitted repository was composed and sanitized afterwards (README section
"Commit history and evidence path legend"), which gives its commits different hashes. A hash quoted in an old record therefore names a commit of the
unpublished private history. This note does not claim such a commit exists here, and it does not invent any hash.

## Verified correspondence

Only one correspondence was checked and is recorded; it was matched by identical commit subject and by changed-path count, not by hash:

| Hash quoted in the record | Where quoted | Commit in this repository | Basis |
|---|---|---|---|
| `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` | `docs/agent-runs/phase-14/p14-local-01/sources/p7-5a410da/commit.txt` | `5b9febb` | same subject, "phase-07 storage-engineer: add binding render and verify tool"; 39 changed paths in this commit, 39 recorded for the original |

## Not mapped

Every other hash quoted in phase records (for example in `phase-04/phase-4-closure/gates/commit/commit-message.txt`,
`phase-04/phase-4j/gates/4j-accept/commit-proposal-check.txt`, the phase-05 order and commit-message files, and the second hash in the phase-14
`commit.txt`) has no verified counterpart and is left unmapped on purpose. Files that carry no hash at all (for example the
`committed-gate-exits.txt` copies) record gate exit codes only. To find the commit in this repository that carries a given piece of work, use
`git log --oneline` and the phase and subject wording.

The original phase-0 evidence is not part of this repository; that gap is stated in `docs/P1-r2-factory-catalog-remediation-v1.md`.

## Recovery note dated 2026-11-28 (Phase 0)

The statement above that the original Phase 0 evidence is not part of this repository stays as written for the repository at that time. On 2026-11-28 four original Phase 0 messages were located in a Claude Code transcript outside the repository, verified, and added under [phase-00/recovered-20261128](phase-00/recovered-20261128/README-RECOVERY.md). They show the original prompt, the repair request and the agent's responses; they do not show an independent Phase 0 ratification or a test run. The commit reconciliation for the other phases is in [D03-COMMIT-RECONCILIATION.md](D03-COMMIT-RECONCILIATION.md).
