# Record 15: code-reviewer re-review CR-G1-2 (stored by the orchestrator)

**Verdict: APPROVE.** There are no blocking findings: 2 NIT and 4 INFO. The reviewer is read-only and ran no commands. It did not read reports 05, 10 or 12, any phase-05 pool/ directory, gold labels or evaluation sheets.

**Pin check by the orchestrator, after the review.** `sha256sum -c 13-g1-final-files.sha256` gave 13 of 13 OK. The reviewed bytes are the pinned final delta.

## Scope (a): repairs SP-G1-2 of CR-G1-1 findings 1-4, all fixed

1. **Cache release.**
   - CollabGraphJob.scala:342 wraps only `CollabGraph.build` in `releasingMapping`. Lines 362-368 are `try`/`finally`, with a narrow match on `ResolutionMappingSource` that calls `release()`.
   - Codes and exit codes are unchanged (345-349).
   - Releasing is safe because `build` checkpoints the mapping eagerly (CollabGraph.scala:529-532, 303).
   - Tests show MEMORY_AND_DISK before the release and NONE after it, on the G4 refusal and on MAPPING_LABEL_INVALID (ResolutionMappingSourceSpec.scala:508-594).
2. **Empty accepted set.**
   - `NoAcceptedPolicySha256` is declared before the values that use it. `leastAccepted` uses `headOption`, and `renderAccepted` sorts.
   - labelProblem membership semantics are unchanged. With one accepted value, the message is byte-identical to the earlier text.
   - F-17 holds: the full hex appears only in ResolutionAcceptance. There is no initialization cycle.
3. **Probe guard.**
   - It anchors on the probe's own code source and requires a resolved path strictly under `<realRepo>/modules/spark/target/phase06-int/g1`. A dangling link fails.
   - `main` writes to the checked path.
   - Tests cover look-alike trees, `..`, the root itself, the sibling `g1x`, outward links, dangling links, and an accepted inward link.
4. **Stale test name.** MappingContentSpec.scala:507-540 is renamed and asserts both the missing-argument and the absent-run behaviour.

All 17 pre-repair ResolutionMappingSourceSpec tests are still present. CollabGraph.scala, including the G4 gate at 257-271, is not in the diff.

## Scope (b): test-engineer additions

- **No real artifacts read.** Runs come from fixtures under `modules/spark/target/collab-spec`. The only export read is the tracked S2 fixture.
- **Authorization only on SYNTHETIC input.** G1-15, G1-16 and G1-18 pass the authorization only on SYNTHETIC-class input. G1-14, G1-17 and (6c) never pass it.
- **Package placement.** The package `scholarchain.spark.adversarial.g1` exists only to reach the private[spark] seam in G1-03.
- **Claims match the code**, including the expected rows and the controls that fail loudly instead of passing silently.

## Findings (none blocking; left open, not routed)

1. **NIT: inaccurate comment** (CollabGraphJob.scala:357-360). The `releasingMapping` doc says `build` "reads the mapping rows once". `mapRaw` is evaluated at least twice before the checkpoint. The conclusion that nothing re-reads after release still holds. Owner: spark-engineer.
2. **NIT: incomplete header** (TeG1ResolutionMappingSpec.scala:31-34). It names `openWith` but omits `ReaderBounds` and `fromReader`. Owner: test-engineer.
3. **INFO: success path tested at unit level only.** Release after a successful build is tested only on `releasingMapping`. A successful CLI run end to end is blocked by G4 and by the S2 row mismatch.
4. **INFO: empty-set initializer not exercised directly.** The pure functions it calls are tested, which is sufficient by construction.
5. **INFO: production-labelled synthetic fixtures under authorization.** This follows existing practice. The run class is SYNTHETIC, and G4 is not bypassed on real input.
6. **INFO: a `release()` exception could mask a `build` exception.** This is very unlikely, and no action is needed.

**Orchestrator disposition.** The two NITs are documentation only. Routing them would change the delta after the reviewed and checked bytes were fixed, so they stay open in the ledger for the next authorized change to these files.
