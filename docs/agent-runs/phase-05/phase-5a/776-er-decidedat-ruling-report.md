# Record 776: entity-resolution-engineer 5A-ER-DECIDEDAT (order 772): COMPLETE. DRAFT spec for match-decision-v3

Stored by the orchestrator. The report is condensed here.

**Spec:** `modules/entity-resolution/policy/match-decision-v3-decided-at.md`, SHA-256 `c9a6bac09867186e101f705e034f247005712c3453afef179f1705a416e94c7a`, **DRAFT**.

## Ruling

1. **R-B10 needs an additive successor at the record level.** A v2 record's time is reachable only through its run's `run-outcome.json`, which is not part of the decision contract and not hash-listed by Dc. v2 cannot gain a member: RR §9.1 freezes it and freeze 2ccedbb5 pins it. SD-5's run-level reading stays valid for all v2 runs, including the frozen evaluation.
2. **`match-decision-v3`** has v2's 24 members unchanged, plus `decidedAt`, placed just before `provenance`.
   - `decidedAt` is declared by the operator for the run before it starts, and every line of the run carries the same value. No clock is read for it, so lines stay byte-identical across rebuilt chains.
   - It is exactly 20 bytes, `YYYY-MM-DDTHH:MM:SSZ`, and must round-trip through `Instant.parse`. The run invariant is `decidedAt ≤ startedAt`.
   - It enters no ID or digest: `decisionId` is still the md2 formula.
   - The spec defines a v2 projection and a v3 lift that convert between versions without loss.
3. **Readers.**
   - A v2 reader is unchanged and refuses v3.
   - A v3 reader accepts v3 only.
   - A reader that accepts both dispatches on `schemaVersion` and never invents a `decidedAt`.
   - A run that mixes versions, or carries more than one `decidedAt`, is refused.
   - RR D-6 compares v2 projections.
4. **Adopting v3 in J10 needs all of these, none done:**
   - human acceptance of the spec;
   - a domain codec in new files only, for both variants;
   - an RR successor;
   - a successor scoring label (recommended): it gives new decision IDs, so its decisions are new decisions;
   - hadoop work for a required time parameter;
   - a new Production configuration with its acceptances.
5. **The evaluator.** The frozen evaluator stays v2-only. Evaluating a v3 run is a new evaluation, post-hoc under EV §9, and forbidden on the 200 pairs under order 768.

**Open for the human (spec §8):**
- O-1: adopt v3, or keep the SD-5 run-level reading.
- O-2: a successor scoring label (recommended), or allow match-scoring-v1 to write v3.
- O-3: whether the RR successor cross-checks a derived record's `decidedAt`.

`MatchDecisionV2.scala` is unchanged (`78f57310…`, equal to its freeze pin).
