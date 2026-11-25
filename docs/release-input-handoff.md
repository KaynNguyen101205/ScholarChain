# P17 -> HQ -> P2/P11: README v3 and release-input deltas

Local documentation preparation only. P17 owns this existing candidate in the phase chat; no second writer or native execution order is requested. HQ routes this handoff to the existing P2/P11 owners. Delivery is not independently confirmed by this file.

## Exact candidate and review scope

- Candidate: `hq-coordination/p17-agentic-workflow-readme-candidate-v3.md`, 17,818 bytes, SHA-256 `903fb4103ee4a4546f46d7540810ff347beb3162cd4974545db251a86ce892a5`.
- P1 explicitly APPROVED the P1-R4 documentation repair, according to HQ's relay. P1 reports `bash -n` exit 0. This is syntax/source review, not a clone, build, test replay, whole-catalog approval or release acceptance.
- P1 previously found R1-R3 addressed. Preserve v1/v2 and their findings; v3 itself remains unchanged by this handoff. Its historical statement that recheck was pending is superseded by this external review disposition, not silently rewritten.
- Catalog companion: `hq-coordination/P1-r2-factory-catalog-remediation-v1.md`, SHA-256 `0831ece56108d222c157cc8ee0f956e2cacb0eda15ae583e6bc8b4f1e7d8c471` (53,516 bytes; updated for the 2026-11-25 history rewrite; superseded pins kept as history: `3f48155340997ba876208b9d3e77801bf81c221abf89b117d33c4e233020861b` at 53,347 bytes, and first candidate bytes `7df260f0b3f0cdf3...`). Catalog integration/independent disposition is separate from R4 approval.
- P2 receiving task: use the existing explicit `-java-home`, same-JDK java/javap and `checkJdk`/`checkVersionMirrors` recipe as release input. No new build requested.
- P11 receiving task: retain v3 as the proposed fresh-clone verification recipe. Actual selected revision, public access, run receipts and output comparison remain missing; existing execution hold is unchanged.

## Authentic CSV inputs read and hash-checked for this handoff

| File under `outputs/autograder-bonus/` | SHA-256 | Scope |
|---|---|---|
| selfcheck-nnguy102.csv | d28dfaf2835e81910229461d34becc6409a43104dac6d4fc0b9513b2260959e7 | V1, isolated no-history Snapshot G, 40 rows |
| v2-nnguy102-20261120-115007.csv | 7afa6b8c8edc8d6f539b5467694a11eb931c31218592d7b7ec8f462f765e0db5 | V2, r2 commit 987949fc7e7ef386b731359d0007ed3d64398bfe, 24 rows |
| v3-nnguy102-20261120-115706.csv | 8e027b79a3484677ad9ab1a2616019c15e8fbaa35bcf2bac9169ec0038d58a74 | V3, same r2 revision, 14 rows |

V2/V3 report claude-sonnet-5-5 and detected Phase 5; V2 does not assess Spark here. These are diagnostic scopes, not whole-project scores. No CSV is changed. Owner reports all three sent to the TA; no resubmission requested.

## Ranked release-input deltas

| Priority / finding | Existing evidence | Missing artifact or concrete next input | Owner |
|---|---|---|---|
| 1. G01 FAIL; release identity | r2 is genuine committed history, unlike G. Its candidate recipe is pinned above. | Selected whole-release commit/composition manifest; approved distribution/read boundary and public-access evidence. r2 is not a substitute history for G. | HQ/release owner, P11 |
| 2. W02 LATER; FACTORY-01 partial, 09/10 missing; REPLAY deduction partial | v3 supplies 11 steps and a bounded proposed exercise; R4 now approved. P1 supplies the catalog. | Integrate reviewed documentation/catalog in the selected root README; retain actual agent orders, identities, independent reports, replay command/log/rc and scoped owner disposition. A syntax check does not supply these receipts or a repair-loop replay. | P17 documentation, P1 catalog/history; P2/P11 future authorized verification |
| 3. W01 LATER | G CSV explicitly lists seven missing paths; final-report existence is not proof of completeness. | `docs/architecture.md`, `docs/data-lineage.md`, `docs/threat-model.md`, `docs/service-limits.md`, `docs/runbook.md`, `docs/evaluation.md`, `docs/demo-script.md`: release-bound content and locators. Reconcile `reports/final-report.md` and README content with the chosen release. Missing here means the G diagnostic's stated paths, not a claim that no later draft exists. | P17 with P3-P16 producer evidence |
| 4. K01 FAIL | Prior lineage checks and limited dispositions retained. | Exact selected-release audit receipt from authorized phase/security owners. Unresolved exact hits remain UNKNOWN; no match values, credential testing or protected reads in this handoff. | HQ coordinates existing audit owners |
| 5. P01 FAIL; FACTORY-07 partial; FACTORY-05 met with human flag | Nested P02/P09/P10 evidence membership already reconciled; P3 accepted commit is external corroboration. | Release-facing crosswalk to actual historical orders/reports/acceptance/commits. P00 complete original evidence/exception remains unavailable. Do not synthesize old approvals or manufacture commit.txt history. | P17 index, P1/phase producers source |
| 6. M01/M02 FAIL; DATA-02/03/04 partial | G manifest exceeds the V1 200 KB read bound; four sources manually evidenced. P3 packet dc715ee658b647429a34c6c73c7d622d9a50f7bf37b69c06d8c6f9e293f41222 supplies an unapplied documentation patch (producer-attributed). | Review/integrate P3 evidence index, reuse/validation documentation and exact release registrations; preserve canonical manifest. DATA-01/06/08 human flags still need scoped evidence interpretation, not automatic regrading. | P3, P17 |
| 7. HADOOP-04 partial, HADOOP-10 cannot_tell, HADOOP-12 missing | r2 local runner smoke is retained; later J01/Full-U tests are separate revisions. | P4 bounded-block behavior and exact assertion crosswalk; bounded EMR entrypoint plus actual approved run/teardown receipts for HADOOP-12. Local smoke cannot replace AWS execution. | P4/P13/P15, P12 for cloud prerequisites |
| 8. A01 WARN; R05 WARN; U01 LATER | P6 operating-bound consult and P13 revision-pinned 17-entry script closure retained. | Bind accepted bounds and compatible script/dependency closure to the selected release. G contains scripts/.gitkeep only; no operator execution receipt. | P6, P13, release owner |
| 9. R03 FAIL; O01 WARN | P1 source crosswalk documents generic guard/settings coverage and prose writer assignments missed by static parsing. | Carry that manual crosswalk and limits into release documentation; no new runtime PASS and no silent CSV change. | P1/P17 |

Fresh-clone verification remains NOT RUN. Authorized access to a private r2 checkout is separate from the final course requirement for a publicly accessible release. Final configuration, external inputs, dependency acquisition, application run and result reproduction must be documented and verified for the selected release. No final revision was selected here.

No grader, clone, build, test, publication, email, implementation edit or second writer was started for this handoff. The only new artifact is this local release-input note; the pinned README and CSVs remain intact.
