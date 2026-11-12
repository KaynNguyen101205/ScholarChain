# Record 166: test-engineer 5A-TE-10 — researcher-resolution reference re-pinned to A12

Stored by the orchestrator. Order `120` with addendum `165`. Pinned to `541988099851c878e49080aa63abb44be58cedffddb988ffcc81c87969617054` (DRAFT, 565 lines), from A3 `52ad72e1…` (record 119); diff chain 117 … 162 read. No sbt; no network; no gold or packet file read.

**Orchestrator verification (observed):** tool `tests/contracts/tools/researcher_resolution_expected.py` 4,587 lines, sha256 `c5192714b3f473784d6681bc780473069930ec0203ef38159a3361c8e641edc7`; vectors `…/researcher-resolution-v1-vectors.synthetic.independent.json` sha256 `bce866a81a52a2bb31cbfd0229244b14c0de1d764f6a1af14dbf5d327bdd3cd6`; policy hash unchanged. `selftest`: `TOTAL 1793 checks: 1793 passed, 0 failed; 0 findings`, exit 0 (1 m 0 s). `--check`: `vectors file matches`, exit 0. 242 vectors, 177 with refusals. `git status -- tests modules`: only the two tests/** files and the policy, all untracked.

**Groups (owner):** pin 1, DRAFT 1, constants 8, framing 8, field() 1, transcriptions 157, stated values 579, adversarial 259, per-vector refuse/hold 242, byte forms 65, rule mutations 24, refusal mutations 151, same-source scan 243, output mutations 18, OC-5 11, vectors file 4, single checks 21 (12 new: DRAFT listing = accepted listing − X-10 + X-9 in the same state; listing fits state; four states covered; T-9 transcription; T-9 (A)-(E) [X-10] / [X-9]; authorship year recomputed independently (2,280 lines); five closure checks; line framing; path rule).

**Vectors:** 242 SYNTHETIC (was 112; 130 new, none removed): 65 producing, 177 refusing (4 X-10); by state S1 20, S2 87, S3 2, S4 133; every vector carries `expected` (accepted) and `expectedDraft`; `outputFailureInputs` for T-9 (A)-(E). New: record 105 (A)-(C); 115 (E), (E′) ×3; 121 F1a-F3′; 129 (a), (b), (c); 133 (d), (d′), d″1-d″6, (e), (f); 137 (g), (g′); X7 empty candidate slot; §8.2 two decision entries [X-1]; every §2, §4.4, §7.4, §10 example transcribed; adversarial RC-9 (39), RC-12, RC-13, RC-15, RC-16, RC-17, RC-18, RC-19, RC-22, RC-23, RC-24, RC-26, RC-29, RC-30, RC-31, RC-36, RC-42, RC-44 (12 abstract file states beside a present P2 file: 5 absent → [X-1] S1; 7 not strict → [X-2] S2; run directory no-open / not secure [X-2]; reached through a link []).

**Changed expected outputs of the 112 A3 vectors:** listings — `assumption-a13-x2-mismatch-with-x13` [X-2, X-13] → [X-2] (RC-11 S2); `rc3-provenance-decoy-x1` [] → [X-7], `-same-source` [X-13] → [X-7, X-13], `-cross-source` [] → [X-7] (RC-16); outputs — X4 family gains d43/o43 (A9: mentions 4→6, UNCOVERED 0→2, coverage /4→/6); `s2-consequence` now carries A1 (A9: UNRESOLVED 2 → MAPPED 2, 1 researcher), A3 form kept as `s2-consequence-unanchored`; every producing vector's header gains `runs`/`snapshots`, class read from runs, new `policySha256`, every authorship line gains `year` (RC-39); new `state` field; input format now five slots + decision trees + works lines (legacy keys translated, no listing changed); mutation expectations: `x1_scope_all` on 105 (A), (B) also lists X-2; RC-3 controls need `x7_source_type` off; `x34_when_unbound` → `s2_evaluate_records`.

**Negative controls (each fails the gate, exit 1):** `s2_evaluate_records` 1773/1793; `x7_source_type` off 1782/1795; `path_rule_off` 1770/1798; `nonregular_absent` 1779/1793; `x5_work_universe_from_mentions` 1782/1793; `label_from_cc` 1784/1795; `year_null` 1789/1793. Every behavioural RC-9..RC-44 has at least one biting mutation.

**Assumptions:** kept A-1, A-6, A-7, A-8, A-14; new A-16 (modelled decision-run completion members), A-17 (abstract file states; A-B-A not modelled), A-18 (default year 2020; authorless works line where a run has none), A-19 (gateOpens boolean; hex case-insensitive), A-20 (record-level `provenance.runId` for record 105 inputs); moved to pinnedFormerAssumptions A-12 (no listing change), A-13 (one listing change, above), A-15 (form only).

## Findings (for the human)

- **F-1 (two readings):** run directory does not open / no SecureDirectoryStream while Dc lists zero files — B-2 item 1, §2.1 (i) and the fail-closed clause say not strict (S2 [X-2]); §2.2 DL(e) "lists any file …" leaves it strict (S4). Tool takes the unconditional reading; no vector depends on it. Same as record 164 O2.
- **F-2:** a FIFO or other non-directory at a directory segment (record 164 O1): may hang; no value stated; not modelled.
- **F-3:** "hashes compared as the digests they denote, whatever their written form" — the set of written forms is unstated; pinned as hex case only.
- **F-4:** whether JSON `1024.0` qualifies as `maxClusterMembers` "the integer 1024" is unpinned (configuration codec unspecified); tool refuses it; no vector uses it.
- O-1: the B-2 "bound only through it" chain is unobservable in any listing. O-2: RC-25, RC-27, RC-32, RC-34, RC-37 have no separable behaviour to mutate.
- No production defect.

**Risks:** no T-invariant checks the authorship year (only this reference does); no Scala binding; policy untracked and DRAFT; vectors file 3.35 MB; selftest ~60-90 s; negative-control copies in the scratchpad `te10/neg/`.

NEXT: human decisions (record 167) and policy acceptance; a code-reviewer review of the two tests/** files can follow the human's decisions (the reference will need a refresh if the human orders a wording pass).
