# Record 016 — WO-P14-D2R1 (deploy-engineer) repair, archived by the orchestrator

## Result

- **Status:** deploy-engineer reported COMPLETE.
- **Findings:** all 9 items in record 015 were applied and none were rebutted.
- **Files changed:** three were modified. The template and the rehearsal were not touched.
- **Additions beyond the suggested wording:**
  - **CR4 O1:** added "with the per-resource outcomes and limits in F28d".
  - **T2 O-3:** the report now credits the 12-main-file count to T2. It notes that `EmbeddingModel.scala` is not among the six files C12 changed.

## Commands the agent reports

The agent ran these from `docs/agent-runs/phase-14/p14-local-01/sources/`.

| ID | Command | Result |
|---|---|---|
| C19 | `ls -la` | Blocked by the guard; not executed. Not an operator form; the agent acknowledges it as its own error. |
| C20 | `git ls-files --others …` | Exit 0; printed only a path warning. |
| C21 | `git ls-files …` with an absolute path | Blocked by the guard; not executed. |
| C22 | `git status --porcelain` | Two `??` lines. |
| C23 | `git -C … status --porcelain` | Blocked by the guard; not executed. Repeats C6. |
| C24 | `git status --porcelain`, after the writes | Same two lines. |

- **Not run:** no script, no test, no AWS call.
- **Record 014 was not opened.** The agent guessed its file name and the path did not exist.
- **Guard behavior:** each command that is not an operator form was blocked before execution. This is the guard working as designed.

## Orchestrator-observed outputs

| File | SHA-256 | Changed by D2R1 |
|---|---|---|
| `deployment-record-template.md` | `0cfd99b86944d04759a24991b817a2fe374b9bcf4008bd894ba96d32e42d4e6a` | no (equal to record 014) |
| `local-rehearsal.md` | `66c0b360186c013f76ff94667a55020aaaa031ca26449562d954299607f266b2` | no (equal to record 014) |
| `p7-binding-tool-delta.md` | `cbf57ebe2ad745b369cf48859aadee2d02b5122754daf17dd61dcd8345b00627` | yes |
| `phase-14-local-report.md` | `bb4a2787e3c92a426999313ef3a40ff4a51c681ed66d0468db65c74d31f4d95a` | yes |
| `vector-binding-publication-design.md` | `9256ce787c1652ef4deab74abe5deaf509c032968a8426bbbc62696d7a220162` | yes |

`git status --porcelain=v1` shows `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`.

## Orchestrator check of the "rag produces fingerprint values" statement (record 015 §3)

deploy-engineer flagged that it had seen only the import lines. The orchestrator therefore checked the producers in the addendum-03 copies:

- `sources/p8-3fba7b0/ModelConfigurations.scala.txt` L33-34: `def fingerprint(index: LogicalIndex): EmbeddingFingerprint = FakeEmbeddingProvider.fingerprintOf(...)`.
- `sources/p8-3fba7b0/FakeEmbedder.scala.txt`:
  - L125 holds `val fingerprint: EmbeddingFingerprint = FakeEmbeddingProvider.fingerprintOf(spec)`.
  - L166-167 hold `def fingerprintOf(spec: FakeModelSpec): EmbeddingFingerprint = EmbeddingFingerprint(`.

The statement is supported for the fixture or fake provider at `3fba7b0`.

## Next

WO-P14-T2R1 and WO-P14-CR5 run in parallel as a focused re-check of the changed lines.
