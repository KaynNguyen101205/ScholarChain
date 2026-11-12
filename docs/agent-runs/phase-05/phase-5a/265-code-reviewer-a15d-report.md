# Record 265: code-reviewer 5A-CR-33 — re-review of the A15d wording pass (0525ade1 → 6b798b6c): APPROVE

Stored by the orchestrator. Order `260`. Read-only (Read, Grep, Glob); nothing run or written; no gold, packet, label or return file read. Relied on the orchestrator's hash `6b798b6cff86490da8dbce0a4f904dba0d66cff7533806ff67dce5bd75779d13` (record 259); 933 lines and "DRAFT. Not effective." once (:7) confirmed; 16 hunks confirmed.

**Verdict: APPROVE.** Every item of order 258 resolved as directed; no A15 listing changed; fail-closed and deterministic; no frozen contract changed; 16/16 hunks in scope.

1. **D-3 resolved** (§7.6 :512, X-10 row :673, §11 :722): invariants decide; encoder refusal with T-1..T-14 holding and X-15 not → operational stop; invariant failure → X-10; X-15 → X-15. "only in files/jobs/runDir" gone (examples only), no ordered-list T-14 needed. "and X-15 does not" matches the evaluation order at :724 and closes record 257 (3) without a new two-outcome input (domain to confirm, order 262).
2. **Gate/copy pass resolved** (:121; :129; §0 :31; :162; §11 :660, :722; A.3 :812): passes named and distinguished; only the gate pass decides binding; copy-pass list and hashes only from the gate pass's Dc; stricter reading stated; missing or uncopied listed file → operational stop. Remaining "first/second read" (:40, :86–113, :134, :146, :152–153, :714, :716) are attribute reads.
3. **C-2 resolved** (:529). 4. **R-1 resolved** (:529). 5. **R-2 resolved** (:529; shared modules/core for core and core212; J11 writes through the core encoder). 6. **R-3 resolved** (A.9 :899). 7. **C-3 resolved** (:162, :237). 8. **Record 256 findings 1 and 4 and record 257 (1) resolved** (:274 annotation only, consistent with (w′) :718; :595; :272 paragraph; `CandidateFeature.value` count checked at `MatchCandidates.scala:1123-1141`, `e.count` :1139; A.1 :776).

(2) No "exactly [...]" listing changed in any §11 hunk (§11 hunks change only :660, :673, :722); agrees with record 259's comparison. (3) Every new path is a gate-pass refusal or an operational stop publishing nothing; the copy pass cannot copy a different file set than the rules decided on. (4) `researcher-v1`, `authorship-v1`, `match-decision-v1`, ReservedPrefixes untouched; ACC empty (X-9 :672); F-17 open (:730). (5) All hunks map to RC-132..RC-142; §12 A15c entry :731 keeps "second gate read" as history (correct).

## Non-blocking

9. **NIT :529 (a)/(g):** the effect of exceeding the reader's byte bound is unstated (fails closed in effect); possible "a read past the bound fails (a)/(g)". "the mechanism of (c)" ambiguity (reader check (c) vs §2.1 completion read (c)); either reading safe (same as record 264 N-1).
10. **NIT :512/:673:** an input breaking the codec design rule in a non-completion record (X-10 by :673) that also has the completion refused could literally read as X-10 or an operational stop; both publish nothing and with hadoop's order only X-10 is reachable; possible "while every invariant holds and no other emitted record's encoder refuses".
11. **Low (reproducibility) :272:** cited grammars freeze "as shared `modules/core` defines them when this file is accepted", but the acceptance note (:733) pins only this file's SHA-256, not a `modules/core` commit; the A.1 :776 frozen-vector obligation covers only scoring members. Recommendation: the human acceptance record cites the `modules/core` commit, or domain's frozen wire vectors cover every cited grammar (owners: orchestrator/human for the acceptance record; domain-engineer for vectors).
12. **Info :88:** table preamble "leaves the decision run unbound" lacks "in the gate pass"; :121 and :660 settle it.

**Risks (reviewer):** fixing 9–10 or acting on 11 in the text changes the bytes again (re-pin and re-review). **Manual action:** human F-17; acceptance cites the exact final bytes (§12 :733) and preferably the `modules/core` commit.

NEXT (orchestrator): await domain confirmation (`262`) and test-engineer re-pin (`263`). Findings 9, 10, 12 and record 264 N-1..N-3 are NITs, held unless a blocking change forces another pass; finding 11 goes to the human as an acceptance-record item.
