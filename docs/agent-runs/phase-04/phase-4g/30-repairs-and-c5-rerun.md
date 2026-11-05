# 4G-C: repairs C3-R1 and C4-R1, and the C5 re-run (orchestrator, observed)

## C3-R1 (hadoop-engineer, rulings in `29`)

**Changed:**
- `CrossrefWorkAssembly.scala` (`21060ae2…1931`);
- the JOBS.md Crossref subsection only (`767ee4dc…98d0`; lines :686, :700, :702, :713);
- the agent's own module spec `CrossrefFieldRulesSpec.scala:591` (its U+0001 ROR expectation now conforms to R-C4-1);
- new `CrossrefTextRepairSpec.scala` (7 DEFENSIVE tests).

**Fixes:**
- **R-C4-1:** an over-length ORCID or ROR id is SCHEMA_FAILURE.
- **R-C4-2:** U+0000 or an unpaired surrogate in any visited string is INVALID_TEXT, read-only fields included.
- **R-C4-3:** the JOBS.md sentence.

**Orchestrator confirmation of the agent's open point:**
- An **ORCID** with any control character is INVALID_TEXT, because `17` §10 says so explicitly for ORCID.
- A **ROR id** is INVALID_TEXT only for U+0000 or an unpaired surrogate (`16` §2). Any other value the contract refuses is SCHEMA_FAILURE.

**Gate c3r1-focused** (`gates/c3-r1/`): **exit 0**, 846 succeeded (839 + 7), bracket identical.

## C4-R1 (test-engineer)

**Added:** 10 DEFENSIVE tests to `CrossrefFieldAdversarialSpec` (`a0b64295…e732`), and 1 to `CrossrefRunAdversarialSpec` (`b9850913…d1be6`):
- R-C4-2 across every listed field, each with U+0000, a lone high surrogate and a lone low surrogate;
- the control-character split;
- R-C4-3: the venue is published once, its pointer reaches only `conflicts`, and no work line names it.

No existing assertion was changed. The C2 files are unchanged.

**The Crossref adversarial specs now total 119 tests: 31 OBSERVED and 88 DEFENSIVE.**

**Gates** (`gates/c4-2/`):

| Gate | Result |
|---|---|
| **c4-focused-2** | **exit 0**, 594 tests |
| **c4-check-2** | **exit 0**, 0 `*** FAILED`; contractTests 733, core 1486, core212 1486, hadoop 1443, sparkAnalytics 5, all Passed; the marker was written |

Both brackets are identical (`032f32cf…f029`). The recorded C1-T and C2 hashes were re-verified (all OK). The failing first C4 gates are kept in `gates/c4/`.

## C5 re-run on the repaired tree (`gates/c5-2/`; snapshot `032f32cf…f029`)

| Check | Result |
|---|---|
| `crossref-runs.sh c5-crossref-2` | crossref-r1, crossref-r2 and crossref-r1-again all exit 0; bracket identical |
| `compare-crossref-expected.py` against `crossref-demo.expected.json` (`ffab569c…`) | **0 differences for R=1 and R=2**, exit 0 |
| `--same` rerun | 0 problems: the output parts are byte-equal |
| `regression-runs.sh c5-after-2`, then strict against `c0-baseline` | 8 runs exit 0; **problems=0**, 258 files, 48 bindings, OpenAlex byte-identical |
| `candidate-demo.sh c5-demo-after-2`, then strict against `c0-demo-baseline` | 6 runs exit 0; **problems=0**, 290 files, 144 bindings |

All three brackets are identical. The first C5 runs (`gates/c5/`, on the pre-repair tree) are kept.
