# Record 491: test-engineer 5A-TE-23 — reference aligned with A17d, record 486 F-3, re-pin: COMPLETE

Stored by the orchestrator. Order `489`. tests/** only; D11 2.12 gap unchanged.

**Orchestrator verification (observed):** tool 4859f957… (was 40d211b1…; cumulative tool diff since P2 stored as `491-reference-tool-te23-cumulative.diff`), vectors 5b1e47cb…, binding spec d85b6b17…, ReferenceJson 6ff62ef9… unchanged; policy cf75487f… unchanged; marker 2026-11-10 18:53:16 local (owner's `sbt check` exit 0: contractTests 2206, core 2526, core212 2526, hadoop 2212, sparkAnalytics 178 per owner). Orchestrator observation on tool 4859f957 with policy cf75487f (`491-orchestrator-controls-observed.txt`, `491-orchestrator-selftest-full.txt`): binding rerun "Tests: succeeded 1274, failed 0" exit 0; `--check` "vectors file matches"; all 32 controls "vectors file DIFFERS" exit 1; selftest "TOTAL 3842 checks: 3842 passed, 0 failed; 0 findings" exit 0 (run twice, both identical).

**Result:** groups counted by distinct group ID; new (ao′) vector; F-3 closed by storing only the stated listing for (ao) (no derived failedInvariants), producer selects no group; no core-vs-reference disagreement; leaf diff 918 changed (pin-derived and 2 descriptive), 8 removed ((ao) derived values), 808 added ((ao′)).

## Owner report (verbatim)

STATUS: COMPLETE

`sbt check` exited 0. The reference now follows A17d: groups are counted by distinct group ID. The new (ao′) vector is added, record 486 F-3 is fixed, and the reference is re-pinned to cf75487f…. Core and the reference agree on (ao′) and (ao), so there are no core-vs-reference findings. I made no production edits.

OWNER: test-engineer

WORK ORDER: 5A-TE-23, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/489-test-engineer-a17d-order.txt
- Build variant: `contractTests` on `core` (Scala 3).
- D11 is still recorded: there is no Scala 2.12 independent binding.
- Inputs, checked unchanged at the end:
  - policy cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627
  - ResolutionRules 4c16c542…
  - ResolutionInvariants 2839f600…
  - ReferenceJson 6ff62ef9…

FILES CREATED: none

FILES MODIFIED (sha256 before → after):
- /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py: 40d211b1… → 4859f957f919e1521bac7b7516fc13947c0b14e336b2d44f16acf159b31d0322
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/researcher-resolution-v1-vectors.synthetic.independent.json: f8044232… → 5b1e47cb0e971fda0f4b9de24ca30d79c03056a593a1abe2530618e0ddbb8d2c (10,691,826 bytes)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ResolutionReferenceBindingSpec.scala: 539fd130… → d85b6b1722409a8f3b8a6aef400f6a39976d53e9eb6cd8c2533cca94f5237026

## 1. F-1: groups counted by distinct group ID (policy §2.2 GRP :179, §7.4 T-9 :486)
- **`group_counts(run, R)`** now counts the distinct group IDs among the decoding family-G lines for each (namespace, value). It used to count lines.
  - Every use is aligned: the producer in `compute_core`, `recompute_all` (T-10/T-14) and `check_invariants` (T-9).
  - The `groups` dicts already keyed by group ID, so byte-identical lines give the same ID.
- **New vector `a17-ao-prime-repeated-group-line`** is X8 with `groups[0]` appended byte for byte. I derived it from §11 (ao′) :739: "one group … the outputs are computed as in X8, and T-1 to T-14 hold … exactly [`X-9`] while DRAFT, and once accepted no rule holds and the run is not refused".
  - Reference result: state S4, refusals [], X8's outputs exactly, [X-9] while DRAFT.
- **STATED item for (ao′):** the quote above, with listing [] / [X-9], state S4, `group:o81` and `group:d81` = group(openalex-author, A1801), and researchers 1.
  - `LISTING_MODE_COUNTS` goes from (179, 3, 164, 23) to (180, 3, 164, 24): one more draft item and one more accepted-empty item.
- **New control `grp_counts_lines`** (the "groups counted as lines" reading):
  - (ao′) becomes [X-10].
  - `--check --control grp_counts_lines` prints DIFFERS and exits 1.
  - A selftest wrong-reading check covers it.
- **Five A17d policy-text-present checks** cover lines 179, 486 and 739.

## 2. F-3: I chose to drop the stored failing set, and the producer also selects no group
- **Producer:** when the anchor value has two or more distinct group IDs, it now removes that key and writes null. It no longer writes the last line's group.
- **`derive()`:** when the T-14 recomputation marks a minted component NO_GROUP (`no_group_selected`), it returns only `{refused, state, refusals: [X-10]}`, with no `failedInvariants` and no `failureMessages`.
  - It does this after X-15 and the encoder rules, as before.
  - The `t9_group_winner` control keeps the old winner reading.
- **Why I did not choose "write no row":** the policy states no producer output for (ao). §7.4 T-9 says X-10's condition holds whatever a producer writes: through T-9 when a written row carries the ID, and otherwise through T-1, T-10, T-14 and T-7. It also "pins no exact set of failing invariants" (:486, :739).
  - A reference producer that wrote no row would still have to invent a class and rows for the component's mentions. Any failing set derived from that would again be a value the text does not state, which is what F-3 objected to.
  - So the reference stores only the stated listing, and nothing derived from a producer output.
- **Selftest:**
  - The producer's written `anchorGroupId` is neither of the two group IDs.
  - The stored (ao) result has exactly the keys refusals, refused and state.
  - The existing check still holds: written g1, g2 or null makes T-9 fail, and no row makes T-1, T-10 and T-14 fail.
- **Binding:**
  - `expFailed` is now lazy.
  - The (ao) branch adds a REFERENCE-CONSISTENCY check that no failedInvariants or failureMessages are stored.

## 3. Leaf diff: f8044232 → 5b1e47cb
- Leaves go from 188,483 to 189,283: 918 changed, 8 removed, 808 added.
- No existing expected listing, state, refusal flag, outputs, failure-input verdict or outcome-case expectation changed, except the 8 removed (ao) leaves below.
- **793 leaves are the pin literal e59ddbe5… replaced by cf75487f…** (X-9/§2.2 ACC; the header and completion record P's SHA-256; hash form :72):
  - 541 vector input `acc` values;
  - 2 vector `spec.config.acc` values (r240-acc-bare-hex, r240-acc-two-values);
  - 101 completion `policySha256` values and 101 table-header `policySha256` values;
  - 20 + 12 failure-input completion and table-header values;
  - 15 outcome-case records;
  - 1 `policy.sha256`.
- **123 more leaves follow from the pin:**
  - 121 COUNTS artifact file sha256 values (101 vectors, 20 failure inputs). All of them are `artifacts/1`, the COUNTS file, whose bytes carry the header pin.
  - 2 `inputSha256` values (adv-oversize-1024 and adv-oversize-1025), whose input `acc` carries the pin.
- **2 descriptive leaves:** `workOrder`, and the description of `a17-ao-two-groups`.
- **8 removed (F-3):** in `a17-ao-two-groups.expected`, `failedInvariants` [T-9, T-10, T-14] and the 5 `failureMessages`. The text states neither.
- **808 added:** the (ao′) vector. There are now 551 vectors; failure inputs stay at 129 and outcome cases at 15.

## Binding accounting (asserted)
- Vectors: 551 = 391 Bound + 158 Partial (gate gap 115) + 2 not bindable.
- Failure inputs: 129. Outcome cases: 15.
- New tests:
  - (ao′) is Bound and binds cleanly, with outputs equal to x8's.
  - Negative control: (ao′) expected changed to [X-10] (the groups-as-lines reading) is caught as INDEPENDENT.
  - Negative control: (ao) with `failedInvariants` re-added is caught as REFERENCE-CONSISTENCY ("record 486 F-3").

COMMANDS RUN:
- Reference tool, always `python3 -I -B`:
  - selftest twice: once before regeneration, then on the final bytes;
  - generate once, inside a `python3 -I -B -` process that held the old bytes in memory and computed the leaf diff;
  - `--check`;
  - `--check --control` for each of the 32 controls.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`:
  - `contractTests/Test/scalafmt` plus `testOnly …ResolutionReferenceBindingSpec`, 4 runs; one hit a compile error, which I fixed;
  - `check` once, with no timeout wrapper.
- Also: `sha256sum`, `grep`, `sed`, `git diff --stat`, `git status`, `pgrep`, `kill`, and `tail --pid` waits.

TEST RESULTS:
- **`sbt check`: exit 0**, 720 s, marker `.claude/.last-test-run` written 2026-11-10 18:53:16.

| Project | Tests | Result |
|---|---|---|
| contractTests | 2206 | Passed |
| core | 2526 | Passed |
| core212 | 2526 | Passed |
| hadoop | 2212 | Passed |
| sparkAnalytics | 178 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |

- **Binding spec:** "Tests: succeeded 1274, failed 0" (was 1270).
  - INDEPENDENT vector checks 3225 (was 3211), 0 mismatching vectors.
  - Outcome cases: 0 mismatching.
- No test file changed after the marker (checked).

VALIDATION RESULTS:
- selftest on tool 4859f957 with vectors 5b1e47cb: "TOTAL 3842 checks: 3842 passed, 0 failed; 0 findings", exit 0.
  - Before regeneration, the only failures were "committed vectors file equals regeneration" and "vectors file policy sha256".
- `--check`: "vectors file matches", exit 0.
- All 32 controls printed "vectors file DIFFERS" and exited 1, including the new `grp_counts_lines`.
- Core-vs-reference disagreements: none.

ASSUMPTIONS:
- F-3 is closed by storing the listing only. The producer's null for (ao) is internal and is never stored or judged. entity-resolution-engineer may confirm this reading in its consult.
- The (ao′) group-row items (`group:o81`, `group:d81`) read "as in X8" (:739) together with X8's STATED group of A1801 (:370-371).

RISKS:
- **Unchanged from before:**
  - D11;
  - (am) is bound only through the transcribed J10 rule;
  - the 36 stand-in (e) inputs;
  - the stale STATED line references.
- The hadoop `DraftSha256` and spark pin literals are stale against cf75487f…, and those owners must re-pin them.
- **Process deviations:**
  - The harness moved my long selftest, control and sbt runs to the background automatically.
  - My first control loop captured exit codes wrongly. I stopped it with `kill` on my own processes and ran all 32 again with correct capture.
  - I waited with `tail --pid`.
  - Nothing is left running (checked).

MANUAL ACTION REQUIRED: the orchestrator observes the selftest, `--check`, the 32 controls and the binding run on tool 4859f957, vectors 5b1e47cb and spec d85b6b17.

BLOCKED-ON OWNER: none

BLOCKED-ON EVIDENCE: none

NEXT GATE:
1. entity-resolution-engineer consult on the (ao′) vector and the F-3 choice.
2. A narrow code-reviewer re-review of the A17d delta.
3. The hadoop and spark pin re-pins against cf75487f….
4. Human acceptance of the re-based bytes, d537eacd….