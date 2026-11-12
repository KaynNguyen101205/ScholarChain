# Record 521: human order — confirm the ACM/IEEE DAC source, execute Stage F, and produce new review pairs

Stored verbatim by the orchestrator on receipt, 2026-11-11 UTC. The order was pasted by the human as the whole message.

---

# Human order — confirm the ACM/IEEE DAC source, execute Stage F, and produce new review pairs

Prioritize this data lane. Obligation-4 policy acceptance and unrelated commit work are independent.

## 1. Human source-pin confirmation

For batch `openalex-venue-year-2026-11-11-b2`, I confirm exactly:
`pinned_source_ids = ["S4210231368"]`

This is ACM/IEEE Design Automation Conference (DAC), the intended venue of the DBLP DAC sample. Exclude the two European DAC sources and the ASME DAC source from this acquisition.

Bind the confirmation to:
- Stage R report SHA-256: `b17cc6b1ea4d4650b5c05b216e2351bef6bd71eca380d6b85a1574f0b4f94bf5`
- Stage F plan SHA-256: `c4ccc603fe37309e4fd9378a3509f632c4edf2880716805976d7d1ad0be0a50a`

Independently recompute the plan with the reviewed `stage_f_plan` function and canonical encoder before applying the confirmation. Expected result: 30 strata, 67 list requests, 67 planned list credits, 5,382 expected records. Sample years remain 2005, 2007, 2023, 2024 and 2025.

Both Stage R searches completed, so no incomplete-search acknowledgement is required. Store the confirmation using the actual schema and record it as CONFIRMED through the reviewed dataset-owner change.

## 2. Stage F authorization

I authorize the orchestrator to execute Stage F exactly once for this existing b2 batch after:
- confirmation and its manifest binding are verified;
- the relevant issuance/source-pin delta passes review;
- the three retired-state tests and stale documentation line are corrected to reflect the observed batch lifecycle;
- applicable tests, execution pins and credit checks pass.

Use the reviewed capture command with this batch ID and confirmation file. Preserve the reviewed policy and limits:
- corpus=core, the approved 30 years;
- per_page=100 and sample=300 with the fixed policy seed where required;
- at most 90 list GETs and 10 permitted single GETs;
- at most 9,000 records, 4 MiB per body and 56 MiB cumulative;
- existing pacing, timeouts, field restrictions and all stop conditions;
- batch credit ceiling 112, including the 22 already used by Stage R;
- retention until 2026-11-26.

Report the actual UTC-day credit accounting and observed headroom. Preserve the existing batch identity even if Stage F occurs on a later UTC day.

No retry, resume, cap increase, extra source or replacement batch is authorized. If Stage F stops, preserve evidence and report the measured outcome.

## 3. Finalization and local pipeline authorization

If Stage F completes, I authorize the reviewed offline finalizer for this exact b2 batch. Verify record and provenance-sidecar hashes and publication conditions. A stopped or incomplete Stage F must not publish.

Then route the following bounded local work through the existing owners:
- register the authorized private outputs and provenance;
- use the already authorized private 100-record REAL_RESERIALIZED DBLP export;
- run J01 and the OpenAlex J02–J06 chain under the compatible accepted policies;
- use explicit OpenAlex v1 for the v1 candidate chain; preserve the reviewed v2 binding if also exercised;
- write fresh run directories and preserve existing evidence.

Keep current bounds. If a gate or bound refuses the run, report the exact reason and measured counts before proposing a change. No AWS execution is authorized.

## 4. Build the next blind-review package

From successfully published J06 output:
- verify completion, file hashes, upstreams and both source records;
- deduplicate semantic pairs across runs and against the existing 24 held-out pairs;
- preserve the prior work-pair exclusions and document cohort overlap;
- count eligible WORK and MENTION pairs and report the actual remaining shortfall.

Issue up to 176 new eligible pairs for human review, if available, using a reproducible selection rule independent of labels and system predictions. Preserve the existing 24 selections and labels separately.

Create one ZIP containing the new blind cards, blank CSV return template, membership/provenance manifest and concise instructions. Include no predicted labels, scores, match paths or suggested answers. Report the exact pair count if fewer than 176 qualify.

Return the Stage F/finalizer results, local pipeline results and the review ZIP. Continue to the ZIP without another routine permission request when the stated checks pass.
