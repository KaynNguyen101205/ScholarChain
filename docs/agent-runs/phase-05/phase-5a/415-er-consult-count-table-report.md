# Record 415: entity-resolution-engineer 5A-ER-C9 — policy reading on record 412 FINDING-1: core's form required; reference wrong

Stored by the orchestrator. Order `414`. Check-only; no file written; no sbt; vectors JSON not opened; nothing under the held-out gold directory read or listed.

**Orchestrator verification (observed):** policy 7c7b8abd…, reference tool 7e64ae13… unchanged after the reading.

**Ruling (owner):** the text requires the list form (three {token, value} entries in fixed order, each "N/A") in DBLP/OPENALEX rows (§7.3 L473 "one column has one type" and the record layout; A.5 L864). Core is correct; test-engineer's reference is wrong (tool lines 2896-2898, 3350-3353, T-3 3567-3569). Record 380's match stands. No domain action. Wording W-a..W-c queued for a later policy pass.

**Routing (orchestrator):** test-engineer order to correct the reference, regenerate vectors, convert the FINDING-1 pin to an INDEPENDENT check; batched with FINDING-2 and FINDING-3 — after code-reviewer order 413 returns, so its findings can be included.

## Owner report (verbatim)

STATUS: COMPLETE

Ruling on FINDING-1: the policy text requires core's form, so the question is not open. In the DBLP and OPENALEX rows, `mentionsUncoveredByReason` must be present as a list of three {token, value} entries, `NO_CROSS_SOURCE_PARTNER`, `OVER_CAP`, `ALL_PARTNERS_WITHHELD` in that order, each with the value "N/A". The single string "N/A" is not allowed. Core is correct. The wrong side is test-engineer's reference, `tests/contracts/tools/researcher_resolution_expected.py`. The 93-vector FINDING-1 pin should be resolved toward core.

OWNER: entity-resolution-engineer

WORK ORDER: 5A-ER-C9, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/414-er-consult-count-table-order.txt. This was a check-only policy reading. Policy /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md, sha256 7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6 (DRAFT, matches the order).

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN: only read-only `sed -n`, `grep`, `cut`, `ls`, `sha256sum` and `git status --porcelain`, all inside /home/namkhanh/ScholarChain with no target directories. No sbt, no background command, no redirection. Nothing under the held-out gold directory was read or listed, and I did not open the vectors JSON.

TEST RESULTS: none run (check-only order).

VALIDATION RESULTS (policy reading, with line numbers in the policy file):

1. Text that decides it:
   - **L473, "one column has one type".** This is stated as a general reason for the byte forms. In the ALL row, `mentionsUncoveredByReason` is a list of entries (L458 requires the split there). A scalar string in the DBLP and OPENALEX rows would give that column two JSON types, which the rule rules out.
   - **L473, record layout: "each breakdown a list of entries each with a token and a value in the order of the column above".** The layout fixes a breakdown's structure as a list. It makes no exception for rows that do not state the values.
   - **L864, A.5 rows line.** The types are "breakdowns ({token, value} entries)". Bytes are "strtext, every cell, breakdown value and histogram value". So "N/A" is a permitted form of a breakdown *value*, which is exactly core's output.
   - **L473 and L864, "a value that a row does not state is `N/A`, and that cell is present ... never absent", and "the three rows have one and the same member set".** Both forms meet the presence and member-set rule, so these lines do not decide the question on their own. The values a source row does not state are the three per-reason counts. Under the structural rules above, each of those is "N/A" inside the list.
   - **L458, "The DBLP and OPENALEX rows state no split by reason".** Listing the fixed tokens with "N/A" values states no split *value*, so this sentence is consistent with core's form. It is the only phrase that could suggest the scalar form, and it says nothing about structure.
   - **Consistency check.** Every true scalar column that a row does not state (`mentionsSeen` L452, the ALL-only columns, `maxClusterSize` with no researcher) is a scalar "N/A", keeping its own type. Applying the same rule to a list column gives a list with "N/A" values.

2. Sides compared:
   - **Core:** `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala:403-412` writes `UncoveredByReasonTokens.map(t => CountEntry(t, NA))` for non-ALL rows. The codec in `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResearcherCount.scala:291-296` and `:470` requires that member to be a list of entries in every row and checks each value with `CountText.isCell`, which accepts "N/A". T-14 (`ResolutionInvariants.scala:762-785`) compares the written table byte for byte against the recomputed one, so core enforces the source-row form too.
   - **Reference:** `/home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py` writes the scalar "N/A" for non-ALL rows at lines 2896-2898 (expected generator) and 3350-3353 (second builder). Its T-3 check at lines 3567-3569 tests `!= NA` on the scalar. All three places need the list form. The T-3 check should instead require exactly the three tokens in order, each with value "N/A". Because of how core's codec is built, core's codec would refuse the reference's current bytes.

3. Reconciliation with record 380: 380 recorded "uncovered split `N/A` in source rows" as a match. That was a check of core against the policy, and core writes "N/A" per entry inside the list, so the match stands under this ruling. 380 did not state or compare the structural form (scalar or list), and it did not check the reference, so it neither supports nor contradicts the reference's scalar. Nothing in 380 needs to be withdrawn. Its wording was just less precise than the current question needs.

4. Wording items, separate from the ruling and not applied (check-only order). For a later ER policy pass, batched with other edits because any change moves the policy SHA-256 and forces re-pins:
   - W-a: in the L458 `mentionsUncovered` row, change "state no split by reason" to an explicit statement. For example: "In the DBLP and OPENALEX rows the split is present with its three entries, in that order, each with value `N/A` (no permitted input separates the reasons by source or by mention, §6.1)."
   - W-b: the terms vary. §7.3 says "breakdowns" for conflict (L455) but "split" for unresolved and uncovered (L456, L458), while the L473 layout and the L864 A.5 line say "breakdown". One sentence in L473 should say that "breakdown" in the record layout covers every by-reason or by-check split of §7.3.
   - W-c (optional): in L473, say that "one column has one type" covers list-valued columns as well as JSON string versus number.

ASSUMPTIONS:
- "Column" in L473 means one row member across the three rows, including list-valued members.
- The FINDING-1 pin covers this one cell only, as record 412 describes it. I did not inspect the pin's test code.
- The work order names ResolutionModel and ResolutionRunCompletion. The code that writes and checks this cell is in ResolutionInvariants.scala and ResearcherCount.scala (both untracked and uncommitted in the working tree), so that is what I read.

RISKS:
- Low. Someone could argue L458 alone implies the scalar form. The wording items above remove that argument, but until they land the ruling depends on reading L473 and L864 together.
- Changing the reference rewrites the vectors file (9.5 MB, 93 completing vectors) and needs a re-pin, a `--check` and the 21 controls re-run by test-engineer. When the reference changes, the FINDING-1 pin test should be turned into an ordinary INDEPENDENT check, not deleted without replacement.

MANUAL ACTION REQUIRED:
- Route a test-engineer order to correct the reference (generator lines 2896-2898 and 3350-3353, T-3 at 3567-3569), regenerate the vectors and turn the FINDING-1 pin into an INDEPENDENT check. That fix can be batched with FINDING-2 and FINDING-3.
- No domain-engineer action.
- Optionally queue wording items W-a to W-c for the next ER policy pass, under human acceptance of the DRAFT.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: test-engineer correction of the reference and re-pin, then code-reviewer, alongside order 413's review of the binding spec.