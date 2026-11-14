# Record 32: owner acceptance of the LOCAL G1 adapter and DBLP mapping projection (orchestrator transcription)

**Authority:** the human owner's order received 2026-11-14 after the read-only package check that followed record 31. It is transcribed verbatim below. The orchestrator records the decision as written and adds no scope, signature or commit hash.

## Decision recorded, in the owner's own terms

**Accepted:** the LOCAL G1 adapter and DBLP mapping projection, on the complete 17-file source snapshot:

| Item | Path | SHA-256 |
|---|---|---|
| Source snapshot | `docs/agent-runs/phase-06/integration-01/27-final-files.sha256` | `db0dbad29632b3675965f8e46a7fa5eb84a4bd9870ac07a24a6efceca3374b9d` |
| Acceptance package (record 30) | `30-successor-acceptance-package.md` | `583f19a4a84bdc43f746cd34e913b14baef690e66e75316d67b383a6ebcddf29` |
| Evidence inventory (record 31) | `31-evidence-inventory.sha256` | `8bc7e53492959ec14a7aadbaa5e60662328ac5fb14fe750ee602b576caf03cb8` |

**Acknowledged:**
- The record 31 entries were verified (102/102) in the read-only check that followed it.
- The final check exited 0, with three documented historical-artifact test cancellations.
- The final independent review approved.

**Retained:**
- P-L1, P-N1 and P-N2;
- CR-6 F1–F7;
- the input-binding limitations;
- the absence of an entity-resolution-engineer review.

Manifest v2 remains a local draft.

**Not established:** the cohort probes establish input validation and projection counts only. These remain pending:
- G4;
- graph production;
- R4;
- per-edge evidence verification;
- real end-to-end integration.

**Authorized:** preparation of a local commit proposal against parent `4519e2103c04c09c2bab0478020fadfc0e095679`.

**Not authorized:**
- staging or committing until the owner approves the concrete proposal;
- push;
- cloud or provider execution;
- spending.

## Not recorded here, because the owner did not decide it

- Acceptance of Phase 6 as a whole, or of any shared contract (manifest v2 included).
- Acceptance of G3, G4, R4 or real integration.
- Any commit or push.

## Pin check at transcription (read-only)

- `27-final-files.sha256` hashed to the owner's pin. All 17 entries verified OK against the working tree.
- Records 30 and 31 hashed to the owner's pins. All 102 entries of record 31 verified OK.
- The index is empty and HEAD is `4519e2103c04c09c2bab0478020fadfc0e095679`.

## Owner order (verbatim)

```
I accept the LOCAL G1 adapter and DBLP mapping projection on the complete 17-file source snapshot:

docs/agent-runs/phase-06/integration-01/27-final-files.sha256
SHA-256:
db0dbad29632b3675965f8e46a7fa5eb84a4bd9870ac07a24a6efceca3374b9d

Acceptance package record 30:
583f19a4a84bdc43f746cd34e913b14baef690e66e75316d67b383a6ebcddf29

Supporting evidence inventory record 31:
8bc7e53492959ec14a7aadbaa5e60662328ac5fb14fe750ee602b576caf03cb8
Its 102 entries were verified in the subsequent read-only check.

I acknowledge the final check exited 0 with three explicitly documented historical-artifact test cancellations, and the final independent review approved.

Retain P-L1, P-N1/P-N2, CR-6 F1–F7, the input-binding limitations and the absence of entity-resolution-engineer review. Manifest v2 remains a local draft.

Cohort probes establish input validation and projection counts only. G4, graph production, R4, per-edge evidence verification and real end-to-end integration remain pending.

Prepare a local commit proposal against parent:
4519e2103c04c09c2bab0478020fadfc0e095679

List the exact proposed paths, distinguish the 17 source files from supporting evidence, and explain their hash verification. Preserve historical records.

Do not stage or commit until I approve that concrete proposal. No additional build is needed solely to prepare it. No push, cloud/provider execution or spending.
```
