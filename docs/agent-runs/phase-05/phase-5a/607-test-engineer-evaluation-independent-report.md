# Record 607: test-engineer 5A-TE-EVAL: independent L1 leakage guard and metric recomputation (order 603)

Stored by the orchestrator.

## Orchestrator verification (observed)

- **New files:** `tests/evaluation/test_l1_leakage_guard.py` 8f2e9a4f…, `tests/evaluation/test_synthetic_metrics_independent.py` dad9fb57….
- **Command:** `python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation` gives Ran 36, OK. No `__pycache__`.
- **L1 output:**
  - 774 text files scanned; 0 violations;
  - 3 listed, non-failing hits in the policy document `er-evaluation-v1.md` (it names the return format).
- **Recomputation output:** set SYN-b2; 474 comparisons; 0 mismatches; 0 rounding ties.

## Owner's report (summary)

**L1 guard (16 tests).**
- Scope: `modules/**` excluding ER's evaluation package; `prompts/**`; `tests/**`. Targets and `__pycache__` are skipped, `.csv`/`.zip` files are checked by name only, and symlinks are not followed.
- Rules:
  - the gold-directory name;
  - the human return-file name;
  - the return header;
  - use of `scholarchain.evaluation` outside its package;
  - EV §13's tokens over core, hadoop, spark and prompts.
- 14 in-memory bites name the offending path, and known-harmless text stays quiet.

**Recomputation (20 tests).** Derived from printed counts:
- totals; P/R/F1, coverage, unresolved and conflict rates, with Wilson z = 1.96;
- UNCERTAIN bounds; per-path metrics, with path tables summing to the kind tables;
- id_conflict and R-G1; error-analysis counts; cluster level; pooled = sum;
- every grid and sweep row invariant, with the frozen cell equal to the headline.

13 mutations are detected.

## Observations for entity-resolution-engineer (LOW)

- **O1:** a Wilson interval is printed for the conflict rate, which EV §4.1 does not list. Align the policy and the output.
- **O2:** the rounding mode is not stated (Java `%.2f`).
- **O3:** there is no UNCERTAIN bounds line at cluster level.
- **O4:** the synthetic "Code commit" line is a placeholder (not a real commit) and is not marked SYN.
- **Request:** a JSON report path with grid per-cell counts and the rounding mode, so the tests can bind to counts.

## Open decisions

- **A1:** the policy file `er-evaluation-v1.md` is allowed to name the return format. The orchestrator accepts this as reasonable, pending review.
- **L2 (independent event-order adversarial test):** it cannot be done from `tests/**`, because no test project may depend on `entityResolution` (`build.sbt`; `CLAUDE.md` boundary table). Routes:
  - (a) a test-only `contractTests` → `entityResolution` dependency;
  - (b) a new test-only project under `tests/**`;
  - (c) a black-box test against a packaged CLI.

  (a) and (b) need a constitutional change (factory-engineer plus human ratification) and build-engineer work. Meanwhile, ER's own tests cover L2 internally (records 601 and 605).
