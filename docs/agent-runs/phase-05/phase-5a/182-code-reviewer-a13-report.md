# Record 182: code-reviewer 5A-CR-22 — A13 delta review (record 176): APPROVE

Stored by the orchestrator. Order `177`. Read-only (Read, Grep, Glob); relied on the orchestrator's hashes (policy `bc2e9504…26ee`, 628 lines; diff `8f6d1e27…9e9a`, 20 hunks counted). **researcher-resolution-v1 at `bc2e9504d294e74014c6e3020a138aba831c6a29e541b4a7127b00e36d3826ee` is approved by code review (DRAFT; human acceptance pending).** No blocking findings.

## Verified

1. Every order 168 §2 decision written in as decided (Q1/H6 :628, :64; Q2 T-11 :421; Q3 :253 + mirrors; Q4/H1 :372; Q5/H5 X-14 :567, :617; Q6 :615; Q7/H4 :7, :621; Q8 :253, :283, :431; Q9/H2 :611, :621; H3 :288, :292; RC-44 re-pointing residual :111 (2); year invariant T-12 :422). Every behaviour change is within the authorized scope and fails closed (failed open → not strict; bare or upper-case hash refused; non-integer `maxClusterMembers` → X-9; `matchPath` required for X-14).
2. RC-45..RC-56 deterministic, fail closed, no silent merge or loss; placed consistently in read sets, evaluation scope, listing order, per-record paragraph, baseline and example rule.
3. T-11 and T-12 recompute from bound inputs only (never written outputs); reachable in S4; T-12 has exactly one value when X-7 does not hold.
4. X-14: S4 only, per record, no X-4, lists with X-3/X-5 on researcher-endpoint records, X-10 excluded while it holds; (h) [X-9, X-14] / [X-14], (h′) not refused.
5. RC-53 table gives one result per outcome and agrees with :134, :142, :40; record 133 (e), (f) unchanged.
6. RC-55/RC-56 citations checked (JOBS.md:330, :335, :596-597; Validation.scala:94-98; PublicationGate.scala:351-358, :361-362, :1118; CandidatePublication.scala:450; IdentifierPublication.scala:225, :272; Wire.scala:230-231).
7. PE-1..PE-14 match the cited probe lines; PA-1..PA-4 correctly marked ASSUMPTION.
8. Record 176 sweep matches §11 (h)-(n); earlier §11, §10, §4.4, §7.4 results re-derived unchanged; X10 gains exactly one item.

## Non-blocking observations (for the human; owner entity-resolution-engineer for wording)

- **O1:** the completion (Dc) file's own read is unspecified (read by path before step (i)); a FIFO at the Dc path (no writer) hangs the run, outside supported input (c) but not a concurrent change, so residual (4) does not cover it; a symlink at the Dc path is followed. Hang, no silent merge or loss. Fix: name it in residual (4) or state how Dc is read.
- **O2:** the header form of the decision run's own completion SHA-256 (:76, :375, :72) is not pinned — two implementations could write `sha256:<hex>` or bare hex (each reproducible alone). One phrase fixes it.
- **O3:** `CandidatePublication.readOutcome` (:1222-1251) checks no counter value, so for CO counters the "gate opens it, then X-10" branch of :203 (2) applies (other `openCandidate` rules not traced).
- **O4:** :201's claim that T-1..T-12 recompute the §4.4 review items is unsupported — no invariant recomputes them, so a wrong or missing `COMPONENT_BLOCKED` / `ORCID_SPLIT_ACROSS_RESEARCHERS` item would not refuse the run (review signal only). Correct the sentence, or order an invariant.
- **O5:** T-12 is keyed by mentionId only; no invariant checks an `authorship-v1` line's `workId` or `position` against its mention line.
- NIT: supported-input condition (c) (:109) is broader than needed; `output3.txt:1` and `output2.txt:6` are orchestrator-written tree notes (PE-11's "timeout 15" rests on `output3.txt:1`).

**Orchestrator disposition:** order 168 authorized one bounded clarification pass, now done; O1, O2, O4 (and O5) go to the human with the acceptance request rather than starting another pass. NEXT: test-engineer refresh (order `178`, running), then code review of the two reference files (order `179`).
