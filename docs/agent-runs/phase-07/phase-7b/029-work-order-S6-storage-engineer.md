# Record 029: work order S6 to storage-engineer (handoff pointer and Phase 8 revision fact; documentation only)

Issued by the orchestrator after R4 (record 027). Stored verbatim.

```text
WORK ORDER S6 — Phase 7B, storage-engineer (documentation only)

Edit only modules/storage/UPSTREAM-VALIDATION.md. Do NOT run sbt.

1. Status paragraph (~lines 9-12): current proposal text is now Phase 7B record 028
   (docs/agent-runs/phase-07/phase-7b/028-decision-proposals-revision-6.md; self-contained; replaces
   records 007, 019 and 023; under code-reviewer review). History: Phase 7A records 022, 026, 029 and
   Phase 7B records 007, 019, 023. D-1..D-6 PENDING and not implemented. Do not restate proposal content.
2. §5 "Required producer owner and revision", vector row: replace the statement that the Phase 8 P8-L1
   local slice "exists only as uncommitted local work at base 234cc8c". Orchestrator fact, observed
   read-only from this repository's shared refs (record 027 §2): branch `phase-08-embedding-local` has
   commit 33ca7b01736c2ced48a98b265d21efca7d48d4d9 ("feat(embedding): add verified local embedding
   preparation", 2026-11-13). State only that fact plus: not merged into this branch; Phase 7B did not
   read or build that checkout; whether it constitutes an accepted producer contract revision for storage
   input is not established here; the required revision remains "an accepted, committed producer
   revision" accepted for this purpose. Keep the Phase 6 row's facts (base 234cc8c, uncommitted) as is.
3. If any later lines shift, rerun gates/S4/verify_refs.py (python3 -I) and fix what it reports.

REPORT: before/after lines, script result if run, new sha256.
```
