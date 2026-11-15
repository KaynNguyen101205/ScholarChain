# Record 021 — Proposed commit package: evidence-reference resolution and inventory v2 (orchestrator)

## Status

- This record prepares the package for a separate human commit decision.
- **Commit authorization: NOT GRANTED.**
- Nothing was staged, committed, pushed or merged. No script ran and no cloud service was accessed.
- Smoke: TABLETOP. Actual deployment: PENDING. Phase 14: OPEN.
- `sbt` was not run, because this is inventory and documentation work only.

What stays unchanged:
- records 000-020;
- both preserved snapshots;
- the four restored CR3 files;
- `ACCEPTANCE-ALLOWLIST.sha256`;
- `PROPOSED-COMMIT-ALLOWLIST.tsv`, the previous proposal, with SHA-256 `ed81b6ba91b7e4578dad2317f58aa561c68cf2efbaa6df23a464bfc6a2a6cc5c`.

## 1. Reference scan

- **Method:** a script ran with `python3 -I` from the session scratchpad. It is not part of the package.
- **What it scanned:** every file in the previous proposal's A and B sets.
- **What it extracted:** path-like tokens that point into the repository. Each one was resolved against the repository root, this record directory, `sources/` and `preserved/`.
- **How it classified hits:** exact-file hits are kept apart from directory hits. Broad directories such as `sources/` and `preserved/` do not count as a citation of every file inside them.

Result: every file in the previous C set is reachable from included history, through one of four groups.

| Previously excluded group | Concrete anchor in included evidence |
|---|---|
| `reports/deployments/phase-14/p7-binding-tool-delta.md` | Cited by exact path in records 018, 019, 020, in `ACCEPTANCE-ALLOWLIST.sha256` and in the CR3→CR5 diffs |
| `sources/MANIFEST-addendum-02.sha256`, `sources/p7-5a410da/**`, `sources/p7-1581466/LoadLocks.scala.txt` (23 files) | The addendum manifest, `LoadLocks`, `IndexBinding`, `IndexBindingTool`, the STORAGE excerpt and the gate exits are cited by exact path in record 013 (and in 020). The manifest lists all 22 copies, so it needs every one of them to verify. |
| `sources/MANIFEST-addendum-03.sha256`, `sources/p8-3fba7b0/**` (5 files) | Cited by exact path in records 015 and 016 |
| `preserved/cr5-current-snapshot/**` (13 files) | Records 019 and 020 cite its inventory and manifest hashes and the "before" hashes. It is the CR5 side of the diffs in `preserved/cr3-recovered-snapshot/diffs-cr3-to-cr5/`. |

**Decision.** All 42 files move to category `H-POST-CR3-NOT-ACCEPTED`, keeping their paths and bytes. Including them:
- does **not** extend the CR3 acceptance;
- does **not** adopt the CR5 acceptance proposal;
- does **not** authorize publication, loading, recovery or deployment.

**Unresolved scan tokens, all checked and none a real gap:**

| Token | Why it is not a gap |
|---|---|
| `./diffs-…`, `./tooling/…` | Paths relative to the snapshot directory. `sha256sum -c` there gives 9 of 9 OK. |
| `000..003` | Range notation. The records exist. |
| `PROPOSED-COMMIT-ALLOWLIST.tsv` | Now included in category B. |
| `sources/reports/`, `reports/deployments/phase-14/docs/agent-runs/` | Quoted text of `git ls-files` path warnings, recorded as command output. Not references. |
| `p10-632801a/027-…md.txt`, `p7-5a410da/059-…md.txt` | Abbreviated with an ellipsis. Both files exist. |

External provenance references are listed separately in `PACKAGE-STATUS-INDEX.md` and are intentionally not imported: Git commits on other local branches, other worktrees, the course README, and the D1R2 subagent transcript cited by record 019.

## 2. Package-status index

`PACKAGE-STATUS-INDEX.md` (in this directory) separates:
- **A**, the four human-accepted CR3 deliverables;
- **B**, supporting historical evidence;
- **H**, unaccepted POST-CR3 material, including the CR5 snapshot and the P7 CLI supplement;
- excluded material, with the reason for each.

## 3. Inventory v2 and how it is identified

`PROPOSED-COMMIT-ALLOWLIST-v2.tsv` lists every proposed file with its category, path, SHA-256 and byte length. This includes `PACKAGE-STATUS-INDEX.md` and this record.

The inventory does **not** list two files:
- itself;
- its detached checksum `PROPOSED-COMMIT-ALLOWLIST-v2.tsv.sha256`, a one-line `sha256sum` file.

The inventory is identified through that detached checksum. The orchestrator also reports the same SHA-256 in its return. No hash appears inside the file it identifies, so nothing is self-referential.

The proposed commit file set is:
- all rows of the v2 inventory;
- the v2 inventory file;
- its `.sha256` sidecar.

## 4. Proposed commit message (for the later human decision; not used)

```text
phase-14 deploy-engineer: record accepted local deployment preparation
```

Any commit made later adds the session's attribution trailer.
