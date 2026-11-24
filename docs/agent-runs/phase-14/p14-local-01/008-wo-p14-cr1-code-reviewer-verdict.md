# Record 008 — WO-P14-CR1 (code-reviewer) verdict, archived by the orchestrator

- **Routed:** 2026-11-14 to code-reviewer (read-only: Read, Grep and Glob; no Bash).
- **Reviewed bytes:** the four WO-P14-D1 files at the record 006 hashes, plus the source pack including `CanonicalJson.scala.txt` (record 007 §3).
- **Independence:** T1 findings were deliberately withheld from the reviewer.
- **Reviewer actions:** it wrote no file and ran no command.

## Verdict: REQUEST_CHANGES

The reviewer judged the work mostly sound:
- labels are consistent, nothing is claimed as executed, and TABLETOP and NOT RUN are used throughout;
- no approval is prefilled; deployment is PENDING and completion is not claimed;
- nothing is fabricated and no secrets appear;
- P7 citations are accurate: the 15-field set, key pattern, etag exclusion, putIfAbsent, E3 per stage, "Storage cannot enforce it", the API boundary and the X-1 offsets.

### Major

| ID | Location | Finding | Owner |
|---|---|---|---|
| M1 | template L174; design L115 (R4); report L41 (DP-17), L50 (X-3), L95 | **The digest format is still called unverified.** The pack settles it: `ByteContent.checksum = ContentHash.ofBytes` = `sha256:` + 64 lowercase hex (CanonicalJson.scala.txt L105-110, L131), and pins are validated by `ContentHash.isValid` (GuardedRun L452; PreWriteGuard L346). The template should require bare `sha256sum` output to be compared as `sha256:<hex>`. | deploy-engineer |
| M2 | design L50 (step d); report L64-66 (Q-P13-2) | **Byte-identical reuse needs no human decision.** On `PreconditionFailed`, or on an unknown outcome followed by an identical read-back, the binding "may be treated as already published (record as reuse)" with no human decision. This contradicts the design's own L76 and addendum §4 ("no reuse of a partially completed attempt"). Identical bytes do not attribute the writer, the authorization or the incarnation. | deploy-engineer |
| M3 | design L50-51, L70; report L32 (DP-08), L42 (DP-18); no DP for `execute` | **Operator entry points need a constitutional change that is not recorded.** The operator is meant to publish, read back and invoke `GuardedRunCoordinator.execute` "via a reviewed entry point". deploy-engineer may run only the five listed scripts plus read-only Git, and the guard enforces that. A new script requires a role-file and guard change, prepared by factory-engineer and ratified by the human, or the function must be folded into a listed script. **Missing DP rows:** the `execute` entry point (storage-engineer code plus an infra-engineer script) and the approved-script-list question (factory-engineer plus human). Ask; do not design. | deploy-engineer (record) |

### Minor

| ID | Location | Finding |
|---|---|---|
| m1 | template L183 vs design L49 | The continuity row blocks only when the owner is unnamed. It should require a declaration of owner, scope and window, human acceptance of that declaration, and an explicit "not enforced" record. |
| m2 | design L51, L122 (R11) | Serialization and a fresh attempt token are P7 operating rules (GuardedRun L308-310; PreWriteGuard L173-174) but are labeled PROPOSED. |
| m3 | design L127-134; R1 L112 | Calibration A omits a gap: `VectorLoader.load(..., expected = None)` is public, and `checkBinding` without `expected` never compares releaseId, generation or modelFingerprint (VectorLoader L254-270, L374-377). The release check holds only through `execute`. |
| m4 | design L69 | "None from P7 is reused by P13 at the pin" rests on P13 artifacts deploy-engineer did not read. Mark it unknown or orchestrator-relayed. |
| m5 | design L83 (case 4) | Omits that a failed or guard-stopped run keeps its locks (GuardedRun L742, L894-896; STORAGE excerpt L135-139). A new run gets `LocksNotAcquired` until the old run is ABANDONED. Abandonment needs its own approval, and its mechanism belongs to storage-engineer. |
| m6 | rehearsal L69 | The c-team-size check confirms the c-ranking researchers instead of the c-team-size authors: Alice Nguyen, Bao Tran, Chen Wei and Dana Lopez (response L105). The note that 3, 4 and 2022 are unverified is correct. |
| m7 | template L78-79, L143-146 | "Confirmed live by the operator" has no permitted path. Confirmation must come from the reviewed deploy script's output (DEPENDENCY DP-05). |

### Non-blocking observations

| # | Observation |
|---|---|
| 1 | Cite the full canonical-rendering rule (CanonicalJson L16-31, L76-102). |
| 2 | P10@632801a allows fixture mode only (027 L227). The success record should capture `dataMode` and `realIntegrationReady`. |
| 3 | The invalidation triggers omit changes to incurred spend and to the cost estimate. |
| 4 | Template L94 cites deploy.md "gates 1-3"; gate 3 is the reviewer APPROVE, not part of the human statement. |
| 5 | Orchestrator to reconcile record 006's "before and after writing" against the single run in the rehearsal. See T1 O-1 and record 007 §3. The agent's own report states a second, post-write run, which the rehearsal, written before it, does not contain. Routed for amendment. |
| 6 | DP-13 attributes P8 to rag-engineer by path, but lifecycle routing assigns phase 8 to storage-engineer. Human to confirm. |
| 7 | The IAM suggestion in step c should stay phrased as a question to P12. |
| 8 | Case 3 cites 051 I1, but that loss occurred before any vector write. There is no evidence of loss during `putVectors`. |
| 9 | The Vietnamese HQ handoff and the Phase 5 comparison remain orchestrator work. |
| 10 | No ownership violations, secrets or personal data beyond local paths and synthetic names. |

## Orchestrator verification of the majors

- **M2 confirmed:** design L50 contains "identical ⇒ may be treated as already published (record as reuse)", and L76 contains "no reuse of a partially completed attempt".
- **M3 confirmed:** the report's DP-08 and DP-18 rows name only infra-engineer and storage-engineer. No row covers `execute` or the approved-script allowlist. The deploy-engineer law lists five scripts (`.claude/agents/deploy-engineer.md`, read in this session).
- **M1 confirmed** independently in record 007 §3.

## Next

One combined repair, WO-P14-D1R1, goes to deploy-engineer. It covers:
- CR1 M1-M3 and m1-m7;
- T1 F-1, F-2 and O-1/O-2/O-5/O-6/O-7/O-8;
- CR1 observations 1-4, 6 and 8.

After the repair: T1 rerun of the affected checks, then CR1 re-review of the new hashes.
