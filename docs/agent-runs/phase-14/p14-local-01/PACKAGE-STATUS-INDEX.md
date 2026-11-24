# Phase 14 local preparation — package status index

This is an orchestrator index for the proposed commit package. It is prepared for a separate human commit decision. **Commit authorization: NOT GRANTED.** Nothing has been staged.

| Status | Value |
|---|---|
| Smoke and rehearsal | TABLETOP |
| Actual deployment | PENDING |
| Phase 14 | OPEN |
| Historical P7 comparison | pinned to `1581466181be4eac23bd164497bdb3dd8c1800d6` |
| Stopping before retry after restoration | PROPOSED P14 operating policy |

The literal inventory is `PROPOSED-COMMIT-ALLOWLIST-v2.tsv`, in this directory. Its rows carry the categories below. Record 021 describes how the inventory is identified.

## A. Human-accepted CR3 deliverables (4)

- **Acceptance:** record 018.
- **Restoration:** the files were restored with exact bytes (record 020).
- **Path:** `reports/deployments/phase-14/`.

| File | SHA-256 |
|---|---|
| `deployment-record-template.md` | `f0d002fd267a27eb965680cf014ddac6d00ca06b6ee51ca6e99e367a84f07fae` |
| `local-rehearsal.md` | `edf88abccafca4ce22be137e6c64cd21addc3cafceae433197647a4a6aa9e691` |
| `vector-binding-publication-design.md` | `813ea5d1dc4d6c4b74a4047869d7bf64f645449dc3aa586e4acef54e32b2f893` |
| `phase-14-local-report.md` | `f9a4742a46c653949c269f473b25b4cde37cdc0044e8c945ca1eb76702784842` |

These are the **only** human-accepted deliverables.

## B. Supporting historical evidence (category `B-SUPPORTING-HISTORY`)

| Path (under `docs/agent-runs/phase-14/p14-local-01/` unless shown) | What it is |
|---|---|
| `000`–`021` records | Work orders, agent reports, test and review verdicts, repairs, the human decision (018), recovery (019), restoration (020) and this packaging (021) |
| `sources/MANIFEST.sha256` and its 17 files | Source pack for P7 `1581466` and P10 `632801a`, cited by the CR3 deliverables |
| `sources/MANIFEST-addendum-01.sha256` and `sources/p7-1581466/CanonicalJson.scala.txt` | Digest-format source, cited by the CR3 deliverables |
| `preserved/cr3-recovered-snapshot/**` | The recovered CR3 bytes, the extraction script, the CR3→CR5 diffs and the manifest (record 019) |
| `ACCEPTANCE-ALLOWLIST.sha256` | The CR5-based acceptance proposal from record 017 §7. **The human did not adopt it.** |
| `PROPOSED-COMMIT-ALLOWLIST.tsv` | The previous commit-scope proposal (record 020). Superseded by v2 and preserved unchanged. |
| `PACKAGE-STATUS-INDEX.md` | This index |

## H. Historical POST-CR3 material — NOT HUMAN-ACCEPTED (category `H-POST-CR3-NOT-ACCEPTED`)

**What this category means.** These files are included only so that the citations in the records above resolve and can be verified. They keep their existing paths and bytes.

**What including them does not do:**
- It does not extend the CR3 acceptance.
- It does not adopt the CR5 acceptance proposal.
- It does not authorize publication, loading, recovery, restoration retries or deployment.

| Path (under `docs/agent-runs/phase-14/p14-local-01/` unless shown) | Why it is needed |
|---|---|
| `reports/deployments/phase-14/p7-binding-tool-delta.md` (repository-root path) | The P7 CLI `5a410da` delta note, a POST-CR3 supplement. Cited by exact path in records 018–020, `ACCEPTANCE-ALLOWLIST.sha256` and the CR3→CR5 diffs. It sits beside the accepted deliverables but is **not** one of them. |
| `preserved/cr5-current-snapshot/**` | The reviewed CR5 snapshot (CR5 APPROVE, T2R1 PASS), not human-accepted, with copies of records 014–018. Cited by records 019 and 020 for its inventory and manifest hashes and the "before" hashes. It is the CR5 side of the diffs. |
| `sources/MANIFEST-addendum-02.sha256`, `sources/p7-5a410da/**` and `sources/p7-1581466/LoadLocks.scala.txt` | Evidence for P7 `5a410da` and for the lock clarification. Cited by exact path in records 013 and 020. The addendum manifest needs every file it lists to verify. |
| `sources/MANIFEST-addendum-03.sha256` and `sources/p8-3fba7b0/**` | Fingerprint definition-site evidence for P8 `3fba7b0` (the DP-13 brief). Cited by exact path in records 015 and 016. |

## Excluded, with reasons

| Material | Reason |
|---|---|
| Raw session and subagent transcripts (`~/.claude/projects/-home-namkhanh-ScholarChain-phase14/**`, including `agent-af08074e90733c197.jsonl`) | Raw session logs. Record 019 cites the D1R2 transcript by path, SHA-256 (`89cdee14…51bf`), line numbers and tool-use IDs as **external provenance**. The bytes it yielded are already in `preserved/cr3-recovered-snapshot/`. |
| Private memory (`~/.claude/projects/-home-namkhanh-ScholarChain/memory/**`) | Private session memory |
| Session scratchpad (`/tmp/claude-1000/…`) | Scratch data. The extraction script is preserved in `preserved/cr3-recovered-snapshot/tooling/`. |
| Every other path | Not part of the Phase 14 local preparation |

## External provenance references (intentionally not imported)

The records cite these as provenance. They resolve only on this machine or through local Git objects.

| Reference | How it resolves |
|---|---|
| Git commits `1581466181be4eac23bd164497bdb3dd8c1800d6` (P7 pin), `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` (P7 CLI), `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` (P10), `46f0428f3a94d16a22fbbd1c514ae70c2610c034` (P9), `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` (P8) | These are on other local branches, not on this branch. The verbatim copies needed are in `sources/`. |
| Other worktrees: `/home/namkhanh/ScholarChain` (Phase 5; only its status was compared), `…-phase07-storage`, `…-phase13` and the others listed in record 001 | Local checkouts, read-only; not imported |
| `/home/namkhanh/cs441-reference/course-project/README.md` at `a139f4a`, blob `d90b6665…` | The course specification, in a separate repository |
| The D1R2 subagent transcript (record 019 §3) | See "Excluded" above |
