# Record 273: code-reviewer 5A-CR-34 — A15e delta and refreshed independent reference: APPROVE

Stored by the orchestrator. Order `272`. Read-only (Read, Grep, Glob); nothing run or written; no gold, packet, label or return file read. Relied on the orchestrator's hashes (records 269, 271): policy `aaf3c621…265e`, tool `6e4c72af…60b9`, vectors `c20e1784…32c6`. Text checks by the reviewer: "DRAFT. Not effective." once (:7); "mechanism of (c)" 0; the vectors hold the new pin 718 times and the 6b798b6c pin 0 times (the two `6c2b4d99…` occurrences are the intentional r240-acc-other-revision input, tool :5366-5369).

**Verdict: APPROVE (A and B).** No blocking criterion met.

## (A) A15e delta (8/8 hunks)

R-A/RC-143 (:529) is domain's record 266 text and fits RC-136 (codec decodes, then the one shared outcome-rule function reads) and §2.1 :128. RC-144 (:512, :673, :722): one result per input (X-15; else invariant failure or other-record encoder refusal → X-10; else completion-encoder stop), matching :724; holds for the `researcher-v1` exception (a refused computed row differs from the buildable recomputed row, so T-14 fails); the settled case is unreachable under the design rule, so no pinned outcome moves. RC-145 (:529), RC-146 (:88, agrees with :121 item (1)), RC-147 (:162, agrees with :121 items (2), (3)), RC-148 (:529), RC-149 (:735) resolved. Extra A.9 :900 edit in scope (same ambiguity; no rule change; owner-reported). §11 hunks only :673 and :722, neither containing an "exactly [...]" listing (agrees with record 269's digest comparison); ACC empty; F-17 open; no frozen definition touched.

## (B) Reference (tool 6e4c72af, vectors c20e1784)

**Formulas byte by byte:** md2 (§9 #3 :569) tool :219-223, :338, hand-framed preimage check :8882-8896; rqi1 (§4.4 :311) tool :452-465 — hand counts 128 bytes (COMPONENT_BLOCKED) and 159 bytes (ORCID_SPLIT, n = 2) match the asserted bytes :8902-8918; derived decisions use `researcher-resolution-v1`, J01/J02 snapshots, null matchPath/candidateId (§6.3 :415-421). **Rules:** §3.1 structure (`structure_problem` :764-873; `CandidateFeature` 0..2^53 matching `Validation.scala:162-164`, `MatchCandidates.scala:1123-1149`; unconstrained lists :755-761 vs :272); Dc codec (:86, :128); outcome read (o) (:101-104); T-14 completion members exclude `runDir`, `files`, `jobs` (:488); table evidence class (:436); X-9 ACC machine check (:2166); D-3 order in `derive()` :3674-3718 and `result_with_outputs()` :3721-3743; copy pass `copy_pass_stop` :3610-3650 (gate-pass list and hashes, equal completion bytes, accepted outcome only; stops without X-ID or outputs; matches :121).

**Spot-checked vectors (reviewer, against the policy text):** r259-copy-gate-decides-binding S2 [X-2] / [X-2, X-9]; r259-d3-encoder-refuses S4 stop / [X-9]; r259-d3-x15-and-encoder [X-15] / [X-9] (X-15 not evaluated while X-9 holds, :724); r249-n5-dc-lists-outcome S4 [X-7] / [X-7, X-9]; r257-feature-* [X-4, X-7]; r257-list-* not refused; r257-list-mr-rules-fired-reversed [X-3, X-5]; r240-ad-prime not refused — all agree.

**Assumptions A-29..A-39** (tool :5773-5826) honest; A-36 reads `CandidateFeature` from current modules/core (disclosed; :272 freezes it at acceptance). "Not pinnable" items (record 268; tool :9034-9039) match :274. **Labelling/data/determinism:** 527 `"synthetic": true` (526 vectors + top level); no gold or held-out terms, no real-looking `0000-` ORCIDs, no `/home/` paths; no network, subprocess, random, time or environment use; checked set iterations order-independent (:2366-2370, :2828-2841).

## Findings (non-blocking)

1. **Low (evidence):** the 14 negative controls were owner-reported against tool b5f9ffee (record 268:11) and not re-run on 6e4c72af (record 271:7); by code reading they still bite (`CONTROLS`/`DEFAULT_RULES` :1442-1579 and `derive` unchanged by the A15e re-pin diff; e.g. `encoder_suppresses_x15` turns r259-d3-x15-and-encoder into a stop, :3695-3696). Recommendation: the orchestrator observes all 14 exiting 1 before the human return.
2. **Low (coverage):** no vector combines X-15 with a failing invariant or another record's encoder refusal; pinned by code order (:3699 before :3704), r259-d3-x15-and-encoder and the `x15` control (owner-acknowledged, record 271). Owner test-engineer at the next pass that changes an expected output.
3. **NIT:** stale A15d wording of the encoder stop in the tool (framing text :5652-5658, comment :3710-3711, docstring :3725-3726); accurate for the model; no expected value affected. Optional, test-engineer.
4. **Info:** the :529/:900 pointer sorts a symlink at the completion's name by row (iii) (absent) rather than row (c) (not strict); both fail (a)/(g); "the gate's declared byte bound" in rows :98/:114 overridden by §7.6's reader-declared bound (owner A1/A2, record 269). Nothing to fix.
5. **Info:** reader rules RC-143/RC-145/RC-148 have no executable reference coverage (A-39); coverage belongs to the hadoop/spark reader specs and domain codec tests at A.9 :899-900, when implemented.
6. **Info:** record 265 finding 11 still open (acceptance record should cite the modules/core commit, or frozen wire vectors cover every cited grammar) — human item.

**Risks (reviewer):** controls owner-reported only (finding 1); no X-15-plus-invariant vector (2); reader rules untested until the A.9 specs exist (5); r257-feature vectors depend on current modules/core `CandidateFeature` (A-36). **Manual action:** human acceptance of the exact final bytes (§12 :733, :735), preferably citing the modules/core commit; F-17.

NEXT (orchestrator): observe the 14 negative controls on 6e4c72af (finding 1); then the return to the human.
