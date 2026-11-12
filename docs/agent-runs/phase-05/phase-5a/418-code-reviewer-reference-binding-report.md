# Record 418: code-reviewer 5A-CR-59 — A16b reference re-pin and Scala 3 binding (record 412): REQUEST_CHANGES

Stored by the orchestrator. Order `413`. Read-only (Read, Grep, Glob); vectors read by named line ranges only; one disclosed deviation (grepped the reviewer's own persisted tool-result files derived from the vectors file, under the session's tool-results directory); no gold, packet, label or return file read.

**Orchestrator verification (observed, after the review):** tool 7e64ae13…, binding spec ae98227f… unchanged.

**Verdict: REQUEST_CHANGES** — Part A (re-pin, 15 new vectors, r115 repair) approvable; Part B accounting overstates coverage: M-1 (gate-only vectors counted fully bound), M-2 (125 `outputFailureInputs` neither bound nor counted), M-3 (10 of 12 "not bindable" vectors bindable; inconsistent refused-line treatment). Low: L-1 (FINDING-2's X-5 half rests on a "decoding mention line" reading — ER to confirm; reference's STATED X-7 entry over-reads a citation), L-2 (some INDEPENDENT checks are not core-vs-reference), L-3 (array order ignored), L-4 (control and evidence gaps; orchestrator to observe selftest and 21 controls), L-5 (two R7 outcome cases contradict the reference's own claims), NIT. No defect found in core, the policy or the 15 new expectations.

**Routing:** L-1 → ER reading (order 419); then one test-engineer order covering FINDING-1 (record 415), FINDING-2, FINDING-3, M-1..M-3, L-1..L-5, NIT; then re-review; the orchestrator observes selftest and all controls on the final reference.

## Reviewer report (verbatim)

VERDICT: REQUEST_CHANGES

Part A (the re-pin) is approvable as it stands. The verdict is held by Part B. The binding spec works and its pins are sound, but its accounting claims more coverage than the binding delivers in three places (M-1 to M-3). Those claims will go to the human as acceptance evidence, so they need correcting or recording first. I found no defect in core, the policy or the 15 new expectations.

STATUS: COMPLETE (review delivered)
OWNER: code-reviewer
WORK ORDER: 5A-CR-59, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/413-code-reviewer-reference-binding-order.txt. Build variant `contractTests` on `core` (Scala 3). The 2.12 binding was not built (D11).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: Read, Grep and Glob only. No Bash, nothing run. I read the vectors file by named line ranges only. One deviation: I grepped two of my own persisted grep-output files under /home/namkhanh/.claude/projects/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/tool-results/ (derived from the vectors file). That is outside the paths the order named. I read no gold, packet, label or return file.
TEST RESULTS: none run by me. I relied on the orchestrator's rerun (1094/1094, exit 0) and its hashes (tool 7e64ae13, vectors 60f9874b, spec ae98227f, ReferenceJson 6ff62ef9, policy 7c7b8abd). By reading the code, 1094 = 527 INDEPENDENT + 529 SELF + 28 outcome + ACCOUNTING + FINDING-1 + FINDING-2 + 7 negative-control tests, which matches.

VALIDATION RESULTS, by check in the order:

(1) Part A is derived from the policy text: PASS.
- The tool diff (412-reference-tool-a16b.diff) implements B-2 "Run paths", CFG items (1) and (3)–(6) with the A16b nesting count, and the D3 `not-directory` row (i). It also adds the D7 cases.
- I checked all 15 new vectors against the 364/369 text and policy :7, :18, :28, :541. Each is right, including §11 examples 1 and 2 and the 64/65 nesting boundary.
- The r115-e-prime-two-j01 repair is required by CFG item (5), and its expected [X-2] still holds (two J01 entries).
- The diff has no path that could move a pre-A16 expectation. New DEFAULT_RULES are all False, `cfg.get` is a no-op for existing vectors, and selftest asserts that no pre-A16 vector stops before the gate pass. So I agree that only pin-derived leaves changed. I could not replay the owner's leaf diff.

(2) INDEPENDENT/SELF-CONSISTENCY separation and the adapters: mostly PASS, see M-1 and L-2.
- The FINDING-3 mappings only change inputs. None of them writes a core value into an expectation. These are frozenProvenance (spec :145-175), the Dc `jobs` stand-in (:235-271), tableAsReference (:765-784) and completionJson/expectedCompletion (:696-741).

(3) Pins: PASS.
- FINDING-1 (spec :798-820, :1260-1279): the rewrite fires only when the reference cell is `"N/A"` AND core's cell is exactly the three-entry `N/A` split. If either side changes, finding1Vectors drops to 0 and the test fails (it asserts nonEmpty and ==93). Caveat: if core changed only one source row to the reference form, the count would stay 93 and nothing would fail.
  - Core's codec requires the three entries in every row (ResearcherCount.scala:142-143, :197-214, :290-296). Policy :473 says "each breakdown a list of entries ... one column has one type". The semantic ruling stays with order 414.
- FINDING-2 (spec :1240-1258): the two vectors' INDEPENDENT tests are replaced. The pin needs exactly two failures with the stated texts. If the reference adds X-5, or core drops it, the pin fails.
  - The claim's input is verified: vectors :97340-97365 show d11 with two identical DBLP sources and `sourcesPointer` null. The frozen Provenance validator refuses empty sources with no pointer, and repeated sources (SourceRecords.scala:66-73). X-7's decode clause (policy :684) therefore holds.
  - For the X-5 half, see L-1.

(4) Classification honesty: each stated reason is literally true. Checked against SourceRecords.scala:319-328 (position == index), Validation.scala:117-123 (blank optText refused) and the two inputSha256-only vectors at :68484 and :69112. Classification is still overstated or avoidable, see M-1 and M-3. The 43 partly bound vectors are right: 36 COPY_PASS_* or COPY_* stops, 1 COMPLETION_ENCODER_REFUSED and 6 UNSAFE_RUN_PATH, matching the operationalStop values in the vectors.

(5) Negative controls: the 6 perturbation tests discriminate (spec :1315-1373). Gaps are in L-4.

FINDINGS:

M-1 — Medium. Vectors decided only by the gate are counted "fully bound". Owner: test-engineer.
- Where: ResolutionReferenceBindingSpec.scala:279 and :276-328, :1310; report claim "486 fully bound".
- Failure input: r364-d3-rundir-link-to-fifo (`runDir: "not-directory"`). `entryRead` maps every runDir other than "secure" to NotStrict, the same as "no-open" and "not-secure". So no implemented code for the D3 pre-read runs; that belongs to hadoop's DecisionRunGate. The same holds for the rc44-rundir-*, r133-* symlink/segment and completion/outcome-state vectors (the Scala outcomeProblem is a copy of the reference's).
- Impact: these vectors check only that core maps NotStrict to S2 [X-2]. Yet they are counted Bound, and the D3 vector is used as an "unperturbed control". UNSAFE_RUN_PATH vectors with the same hadoop-only character are counted Partial, so the two are treated inconsistently, and the human sees an inflated 486.
- Fix: count these as Partial with a gap such as "gate classification is the reference model, transcribed (hadoop DecisionRunGate)", or publish a separate count.

M-2 — Medium. 125 `outputFailureInputs` are neither bound nor counted. Owner: test-engineer.
- Where: vectors :738-2618 (125 `baseVector` entries: T-1, T-9..T-14 → X-10). The spec reads only `vectors` and `outcomeCodecCases` (:1185-1189). ACCOUNTING (:1210-1238) and the report's gap list leave them out.
- Contradiction: the header (:35-36) says core decides "X-10 over T-1..T-14".
- Impact: core's ResolutionInvariants on corrupted outputs, which is the refusal behaviour D11 names, has no independent binding. Only the ~12 T-3/T-4 counter vectors bind X-10. The entries describe their mutations in prose only (the Python `fn` is not serialized), so binding them needs a transcription.
- Fix: bind them, or account for them as not bindable with that reason.

M-3 — Medium. Ten of the 12 "not bindable" vectors could be bound, and the adapter treats like cases differently. Owner: test-engineer.
- Where: spec :476-492, :404-408, :626-633 (`!e.getMessage.contains("homonymSuffix")`).
- Under Assumption 3, a line the frozen contract refuses is treated as "does not decode", which is how FINDING-2 arises. The adapter excludes the homonymSuffix refusal from that treatment, and checks the shared-slot position itself before WorkRecord.create can refuse.
- Empty-suffix vectors (x9-contrast-empty, r96-e-contrast, adv-c8-same-and-empty): policy :712 (d) says "every DBLP mention's `homonymSuffix` is null unless it states one", so the policy's "empty suffix" can be represented as null. Mapping "" → null would be a stand-in mapping like those in FINDING-3. That would bind the policy's own §10 X9 contrast example (:654).
- Seven shared-slot vectors: their expected listings ([X-7], or the S1 scope [X-1], [X-1, X-6, X-9]) do not depend on whether the works line decodes, so treating it as not decoding would likely bind them, including the S1 evaluation-scope vectors.
- Fix: bind them, or record why not and report that the reference uses "" where the policy means null.

L-1 — Low. FINDING-2's "core is right" holds for X-7. The X-5 half rests on a reading the policy states only for works lines. Owners: entity-resolution-engineer to confirm, test-engineer to fix.
- X-5 (policy :682) and failure input (g) (:726) say "decoding" only for `works` lines. The §2.2 read set (:181, :221) and B-3 (:45) say "mention line" with no such qualifier.
- Core's input type (DecodedLines), the harness and the reference model all treat a mention line that does not decode as carrying no mentionId, so this is not a dispute between the two sides.
- The reference's own STATED entries at tool :6912-6915 assert `refusals == ["X-7"]` from "s2 :56". Policy §0 (:32) says a citation like that does not state the listing. This over-reading is why selftest never flagged the error, and it must be corrected together with the FINDING-2 fix, or the corrected vectors will fail selftest.

L-2 — Low. Some INDEPENDENT checks are not comparisons of core against the reference, which inflates the 3844 count. Owner: test-engineer.
- :995 "S4 with no listing has bound runs" compares core with itself.
- :931-936 (the CFG DRAFT check) and :1069-1072 check the reference against itself.
- The "rules after computation" check (:1003-1013) mostly checks that core's invariants hold on core's own outputs.

L-3 — Low. The table and completion comparisons ignore array order. Owner: test-engineer.
- `sameUnordered` (:857-873) sorts every array of objects.
- The reference framing (tool :6009-6013) says breakdown order "is significant", and policy :473 pins the column order and an ascending histogram.
- Today core's own validator enforces these orders (ResearcherCount.scala:204-214, :224-229, :305-312), so nothing is masked now, but an order regression in core would pass INDEPENDENT.

L-4 — Low. Gaps in the negative controls and the evidence. Owners: test-engineer, orchestrator.
- No control for the FINDING-1 rewrite, for the completion, membership, researcher or review-item comparisons, or for a partial-row change.
- The file-perturbation control is described but not stored.
- The selftest and all 21 `--control` runs are owner-reported only; record 273 finding 1 asked the orchestrator to observe them.
- The FINDING-2 pin matches on the `RuleFinding` toString, so a cosmetic change there would make it fail (it fails safe).

L-5 — Low. The R7 outcome cases contradict the reference's own derivation claims. Owner: test-engineer.
- Policy :541 says the codec "adds no rule beyond (1) and (2)".
- oc-q2-revoked-published and oc-q2-revocation-failed-unpublished (tool :5855, :5913, :5919) expect a refusal by JOBS.md R7.
- The comment "every case below meets R1-R8" (:5817), A-40's "expectations are the policy's (1), (2), Q-1 and Q-2 only" (:6221) and the selftest titled "meets JOBS.md R1-R8" (:9644) are false for these two cases. The selftest passes only because it does not check R7.
- Fix: cite R7 as a hadoop rule outside this label, or drop the two cases.

NIT: `DC_TOP =[` lost its space (tool :1763).

ASSUMPTIONS:
- The orchestrator's hashes and rerun are accurate.
- The vectors are pretty-printed with sorted keys, so the line ranges I read are complete for the members I cite.

RISKS:
- M-1 and M-2 mean the binding tests gate classification and X-10 over corrupted outputs much less than "486 fully bound, 0 mismatches" suggests.
- The 2.12 binding is missing (D11).

MANUAL ACTION REQUIRED:
- The orchestrator should route M-1 to M-3 and L-2 to L-5 to test-engineer, and add L-1 to the entity-resolution-engineer reading (order 414 or a follow-up).
- Before the human return, the orchestrator should observe the selftest and the 21 controls exiting as reported.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: a test-engineer order that corrects the accounting (M-1, M-2) and binds or records M-3, then re-review. FINDING-1 waits on the ER ruling (order 414).