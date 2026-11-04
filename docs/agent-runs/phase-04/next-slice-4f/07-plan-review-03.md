# 4F planning review 03: code-reviewer focused delta check of addendum 2 (APPROVE) (stored verbatim by the orchestrator)

The orchestrator gave the order inline (4F-PLAN-REVIEW-3): a focused read-only delta check of `06` against `05`. The text below is copied from the agent's hand-back report, with the harness's indentation removed.

Disposition: findings 1 and 2 are applied to the decision text in `08` as a recorded diff, and findings 3 and 4 are carried to the step-2 design freeze as conditions (`08` §3).

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4F-PLAN-REVIEW-3. A focused read-only delta check of 06-plan-addendum-2.md against my findings 1 to 8 in 05, taking 01, 02 and 04 into account. I wrote nothing.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only and opened nothing under datasets/cache/**.
TEST RESULTS: not applicable
VALIDATION RESULTS: All eight findings from 05 are resolved in substance. Two small text gaps remain in the decision texts, plus two design conditions for step 2.
ASSUMPTIONS: The record-size estimate below (about 525 bytes per record, from 51,188,629 bytes over 97,434 records, measurement record :2-6 and :207) is an estimate, not a measurement.
RISKS: All residual risks are LOW and listed below.
MANUAL ACTION REQUIRED: Before the human decides, the orchestrator applies findings 1 and 2 to the §6 (C-6) text as a recorded diff.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The human decides H1 and H2 and authorizes 4F. Then the step-2 design freeze, with code-reviewer APPROVE, which takes over findings 3 and 4 as conditions.

VERDICT: APPROVE

## How each finding in 05 was resolved
- **1. Resolved (C-1).** Only byte bounds and EOF are bounded stops. Wall clock and memory are failures that publish no sample or extract, as in sample_dblp_v2.py:15-21. The outputs now depend on the dump bytes and the policy only.
- **2. Resolved (C-2).**
  - `K_max` and the 96 MiB cap are fixed before execution. The fit rule ("the first record that does not fit closes its type") is deterministic for fixed bytes.
  - The re-cut takes the first k per type in extract order, reads only the derived extract and refuses rather than truncates. It is deterministic.
  - A plain J01 input of 30 MiB or less fits R4's `maxInputBytes` of 32 MiB (JOBS.md:174). Declarations of 64 KiB or less fit `maxPrologBytes` and `maxEntityTableBytes` of 1 MiB (JOBS.md:178, 182).
  - k is predicted against 256 MiB and 180 s, so R4 stays unchanged.
- **3. Resolved in principle (C-3).**
  - J01 `works` lines are hash-bound through `job-completion.json` (JOBS.md:243).
  - The coupled pairs are now correct, and DblpJobs.scala:446 has been added.
  - Where the label is derived is still open (finding 3).
- **4. Resolved (C-4).**
  - A journal-only ID with a separate tag, with the booktitle formula unchanged, keeps the inproceedings venue bytes.
  - The change is correctly made a domain-engineer step for both `core` and `core212`.
  - No entity-resolution consult is needed: blocking-key-v1.md:34 does not read `venueId`.
- **5 to 7. Resolved (C-5).**
  - The OpenCitations facts match phase-3a/03:238-239.
  - The Semantic Scholar key and terms match :225-229, :233 and :358.
  - Each contingency amends DEC-1, which is stated.
  - README:522 (tier 3, citation-neighbourhood evidence) supports the role given to OpenCitations.
  - The `data` characterization is marked UNVERIFIED, and README:1152, :156 and :2823 are now cited correctly.
- **8. Resolved (C-6).** H1 and H2 now exist in one place, and the B-11 consequence is stated.

## FINDINGS

### 1. LOW: Revising the provisional `data` rejection would need a second cache read
**Evidence:** The extract takes up to `K_max` records "per H2-accepted type" (06:18, 06:88). `data` is rejected, so no `data` records enter the extract. H2 lets the human revise `data` after step 1b and re-issue H2 before step 2 (06:99). H1 allows one pass (06:89), and the re-cut reads only the extract (06:90).

**Effect:** If the human accepts `data`, J01 has no `data` input without a new H1 execution.

**Fix:** Before the human decides, do one of these:
- add `data` to the extract's type quota as a provisional type. At 10,000 records of about 525 bytes each (estimate), it fits within 96 MiB;
- or state in H2 that revising `data` needs a new cache-read authorization.

### 2. LOW: The shared extract budget can starve types that appear late in the stream, and the raw-shape bundle has no stated cap
**Evidence:**
- The 96 MiB extract budget is shared across types in stream order (06:18-20).
- Types that appear early, such as `incollection` (44,798 in the first 97,434 records), fill first. If the budget runs out, every later type closes, possibly `article`.
- The authored-article stop line (04 B-2) catches that outcome only after the single pass is spent.
- H1 item 2 also gives no size cap for the untracked raw-shape sample bundle (06:87).

**Fix:**
- Give each type a fixed share of the budget in the step-1a policy, for example 96 MiB divided by the number of quota types. That is equally deterministic and does not depend on stream order.
- State a byte cap for the raw-shape bundle in H1 item 2.

### 3. LOW: The observed label must be derived in the driver, before the manifest and before the consistency check
Carried to the step-2 design freeze as a condition.

**Evidence:**
- C-3 places the single-label assertion in "J03" (06:31). But the identifier driver writes the upstream `policyVersion` into run-manifest.json through `upstreamTree` (IdentifierPipeline.scala:902-913) before the jobs run, from its prescan (:405-419). It also writes it into the completion (:801).
- The candidate driver rebuilds the identifier records for `UPSTREAM_SET_INCONSISTENT` (CandidatePipeline.scala:837-851) before its own prescan (:862-866).

**Effect:** If the assertion runs only in tasks, the manifest cannot carry the observed label, and the candidate rebuild has no independent label source. The result would be wrong labels or false refusals. Tests would detect it; it would not be silent.

**Fix:** The frozen design must:
- derive the label in the driver prescan from the bound `works` lines, before the manifest is written;
- reorder or extend the candidate driver so that its rebuild uses its own prescan's label, not the identifier completion's;
- keep the per-record task check as a defence.

### 4. LOW: Step 2c should add independent contract vectors and a full gate
Carried to the step-2 design freeze as a condition.

**Evidence:** C-4 lists a domain spec and an ID vector, gated by `core/test` and `core212/test` (06:52, 06:115). Earlier new IDs also received independent test-engineer contract vectors under tests/contracts, as in 4D and 4E (4d/27:21; 4e/36:113).

**Fix:** Add a test-engineer independent vector for the journal venue ID formula, and run `sbt check` (including contractTests) before step 3.

## Readiness
Read together with 01, 02 and 04, the plan is ready for the human to decide H1 and H2 and to authorize 4F once findings 1 and 2 are folded into C-6. Those are text-only changes, verifiable by diff. The acceptance criteria are measurable. Nothing else needs the human for 4F.

## Files reviewed
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4f/06-plan-addendum-2.md
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/IdentifierPipeline.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/CandidatePipeline.scala
````
