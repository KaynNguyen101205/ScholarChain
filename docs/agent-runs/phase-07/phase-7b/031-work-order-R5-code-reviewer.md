# Record 031: work order R5 to code-reviewer (record 028 revision 6; S6 doc edit)

Issued by the orchestrator after S6 (record 030). Stored verbatim.

```text
WORK ORDER R5 — Phase 7B, code-reviewer (read-only; you write nothing and run nothing)

Same project and base as R2-R4. Scope:
 1. Phase-7b record 028 (decision proposals revision 6), self-contained, replacing 007, 019 and 023.
    Its header lists the passages changed from record 023 in answer to your R7-1..R7-5 (record 027).
    Check those changes against the code (in particular: the vector pre-check through
    VectorStorePort.getVectors and the metadata runId; the proposed RunLedger lock item and whether the
    existing RunLedger table/conditional-write path can hold it; the lineage-zone restriction; the
    LoadProvenanceSpec citation; the D-2 timing note), and confirm the rest is unchanged from record 023
    (which you reviewed in R4). Verdict on proposal text only.
 2. modules/storage/UPSTREAM-VALIDATION.md after S6 (record 030): status-paragraph pointer and the §5
    Phase 8 revision statement; nothing else changed (compare with record 025's after-hash 791ccf48…).
 If remaining findings are Low only, say whether they block presenting the proposal set to the human
 with those findings listed; the human decides D-1..D-6 either way.

REPORT: docs/agents.md contract; `VERDICT` for the delta (now including S6) and a separate verdict line
for record 028; findings as R8-n. COMMANDS RUN: none.
```
