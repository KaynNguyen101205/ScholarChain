# 4G-C1: code-reviewer review, APPROVE (recorded by the orchestrator)

**Order:** 4G-C1-REVIEW (`24`). **Verdict: APPROVE.** C1 is complete, and C3 (order `25`) is issued.

## Confirmed

- **D-C1:** the steps run in the frozen order, and every Left is at `$` with a constant message. The binding invariant holds by construction. `crossrefWorkId` adds no hash and no new prefix.
- **D-C2:** presence, blank-as-absent, the part Lefts, the four cases and the Left at `$`. Nothing is trimmed or reordered. The basis is a sealed class, not an enum.
- **D-C9:** shape-only, consistent with ruling `23`.
- **Scala 2.12:** compatible; the main source is warning-free in both variants.
- **`CrossrefObservedSampleSpec`:** follows `17` §6 and `18` §5. It is hash-first, uses the code-source root walk, fails rather than skips, and recomputes `mnt1` with its own framing.
- **The synthetic vector file holds no real record,** so the README claim holds.
- **C1-T:** it binds statically only the four frozen names. It uses its own registrant, schema and rule implementations. Its pin matches `gates/c1t-record`.
- **Scope:** the closed list exactly. Every existing golden is unchanged.

## INFO findings and dispositions

| # | Finding | Disposition |
|---|---|---|
| 1 | The domain README says "two documented examples", while the vectors also carry a check-character-altered and an `http://` variant (both synthetic) | Carried. Optional wording fix by domain-engineer |
| 2 | The domain generator's "vectors before Scala" ordering has no orchestrator-held timestamp. This is not the independence-critical set; C1-T's set was recorded at 04:31:10Z | **Accepted as a process limit.** Future slices record such hashes in a gate at the time |
| 3 | The c1-core gate stored no `git diff --quiet` output | **Closed:** `gates/c1-core/git-evidence.txt` holds the diff stat, the untracked list and the clean `--quiet` results |
| 4 | scalafmt reflowed the StableIds scaladoc tail | No action |
| 5 | Public helpers beyond the frozen names (`Prefix`, `isValid`, `Basis.values`) | No action. C3 uses `problem` as the contract |
| 6 | The C1-T basis match ignores underscores; the domain spec pins the labels exactly | Combined coverage is adequate. No action |
| 7 | The C3 order was drafted before this APPROVE | **Issued now, after the APPROVE** |
