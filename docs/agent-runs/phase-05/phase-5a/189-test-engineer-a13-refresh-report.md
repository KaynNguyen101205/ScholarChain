# Record 189: test-engineer 5A-TE-11 — reference refreshed against the A13 delta

Stored by the orchestrator. Order `178`. Pinned to `bc2e9504d294e74014c6e3020a138aba831c6a29e541b4a7127b00e36d3826ee`. No sbt, no network; no gold, packet or return file read.

**Orchestrator verification (observed):** tool `tests/contracts/tools/researcher_resolution_expected.py` sha256 `8cd1b3bc864a4494e0587e506aa6781aa4e550c30008c782e3ab700eac981be3`, 5,437 lines (was `c5192714…`, 4,587); vectors sha256 `affb9970c93c5d09ac59da8b9a0c58381b3a4eaafdad30659dd7d9f1d3069a35` (was `bce866a8…`); policy unchanged. `selftest`: `TOTAL 2192 checks: 2192 passed, 0 failed; 0 findings`, exit 0. `--check`: `vectors file matches`, exit 0. Tool diff against the orchestrator's pre-refresh snapshot stored as `189-reference-tool-a13.diff` (sha256 `10ce9eb49383ca85a1a9b2aa2bd431a9e6a4b4d86a886eee451b102fcbc7f245`, 1,612 lines). `git status -- tests modules`: only the two tests/** files and the policy, all untracked.

**Path breach (owner-reported):** the owner redirected one selftest output to `scratchpad/x` (169,439 bytes), against the order's no-scratchpad rule, then deleted it. Orchestrator check: no file `x` exists in the scratchpad now; the orchestrator never used that name; the pre-refresh snapshot (`orch-te11/`) is intact (its hashes `c5192714…`, `bce866a8…` were the base of the diff above).

**Vectors:** 302 SYNTHETIC (was 242; 60 added, none removed): 70 producing, 232 refusing (7 X-10); S1 22, S2 126, S3 2, S4 152; 13 `outputFailureInputs` (T-9 (A)-(E); 3 T-11; 5 T-12). New: §11 (h), (h′) ×2, (i) 5 tokens + S1/S2 variants, (j) 5 + 5 further forms + Cc upper-case + P2-beside + S1 two-entry, (k) 3, (l) 5, (m) 2 + control; 22 abstract RC-53 states (4 absent → [X-1] S1 beside a P2 file; 18 not strict → [X-2] S2); X-14 adversarial set; RC-56 counter forms (X-10 via T-3/T-4; `rejectedRecords` forms → [X-2] S2); RC-47 split items.

**Implemented:** T-11 as an independent recomputation (own BFS, checks, M0, C-7, rung 2; equals the written diagnostics on all 70 producing vectors); T-12 (year value and type; mentionId outside B-3 fails); X-14 per record in S4; RC-55 hash form (Dc not strict; Cc → `openCandidate` refuses); RC-56 token forms; RC-52 unconditional run-directory open; `matchPath` required; one ORCID_SPLIT item per counted value (unique keys, no shared researcher, no identifier copied).

**Negative controls (each fails selftest and `--check`, exit 1):** T-11 off 2187/2192; T-12 off 2183/2192; X-14 off 2180/2194; failed open → absent 2185/2192; upper-case hex accepted 2171/2197; 1024.0 accepted 2185/2195.

**Changed expected outputs of record-166 vectors:** `rc23-hash-written-form` [] S4 → [X-2] S2 (RC-55); `rc44-state-open-fails` [X-1] S1 → [X-2] S2 (RC-53); `x10`, `r96-f`, `r96-g` gain one ORCID_SPLIT review item (RC-47); all 65 formerly producing vectors: header `policySha256` → `bc2e95…`, header `runs.*.completionSha256` now `sha256:`+hex (RC-55; A-21 for the decision run's own value); inputs only: every SHA-256 prefixed, every record `matchPath` PROBABILISTIC (A-24), `maxClusterMembers` token "1024", rc44 segment states moved, malformed listed SHA-256 values made well-formed (still unequal); selftest expectations: `x7_works_per_mention` off now [X-10] on two vectors (T-12 catches them), two mutations replaced, record 96 (g) count checked as 4 COMPONENT_BLOCKED items, S1 count 22.

**Assumptions:** pinned (moved): A-19 hex case (→ RC-55; one change), A-17 open-fails (→ RC-53; one change), F-1 (→ RC-52), F-2 (→ RC-50/53), F-4 (→ RC-56), no other change; new A-21 (decision run's own SHA-256 in `sha256:` form), A-22 (token/counter representation; CO counter in another form read with the gate opening it), A-23 (split-item field names and order), A-24 (default `matchPath` PROBABILISTIC); updated A-7, A-16, A-17, A-19.

## Findings (owner entity-resolution-engineer; for the human)

- **F-1:** header form of the decision-run completion SHA-256 not pinned (same as record 182 O2).
- **F-2:** a header-only counter (NOT_NORMALIZED_*, PARTNERS_WITH_WITHHELD) in another form: §7.1 gives two values ("copied verbatim as recorded" vs "decimal integers in the form of §7.3"); no vector depends on it.
- **F-3:** a CO counter in another form: both branches stated; which applies depends on the gate (record 182 O3: `readOutcome` checks no counter value, so the X-10 branch).
- **F-4:** §9 #6 lists `matchPath` values but does not say an out-of-enum value fails to decode (codec territory).
- **F-5 (invariant gap, verified on x7 and x6):** a missing or duplicated `authorship-v1` line for a non-MAPPED mention passes T-1..T-12 (T-12 checks only existing lines; T-10 covers MAPPED only), although §6.3 gives every class an authorship line.
- O-1: the RC-45 §13 limit is a reporting requirement, not testable here.

**Risks:** A-B-A, run-directory re-pointing and blocking-open residuals not modelled; supported-input rule untestable; vectors 4.06 MB; selftest ~60 s; no Scala binding; policy untracked and DRAFT.

NEXT: code-reviewer review of the two reference files (order `179`).
