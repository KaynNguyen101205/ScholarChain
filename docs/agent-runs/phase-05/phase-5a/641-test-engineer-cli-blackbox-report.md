# Record 641: test-engineer 5A-TE-CLI: black-box test of the packaged evaluation CLI, route (c) (order 623)

Stored by the orchestrator.

**Artifact and environment:**
- jar 0521d566… (record 621), JDK 17.0.21;
- new file `tests/evaluation/test_cli_blackbox.py` (84890339…, 1,350 lines);
- input access instrumented with Linux inotify (open, read, close, create) through ctypes.

## Results (owner-observed)

- **Overall:** `tests/evaluation`: Ran 74, FAILED (failures = 7, errors = 0). The CLI module ran 38 tests: 31 passed, 7 failed. The record 607 and L1 modules: 36 of 36 pass.
- **Happy path:** exit 0; "attempt 1 COMPLETED"; reports byte-identical across runs.
  - Independent JSON recomputation from the raw synthetic inputs: 2,474 comparisons, 0 mismatches.
  - md through the record 607 checker: 474 comparisons, 0 mismatches.
  - No IDs, card numbers or note text in reports or happy-path console output.
- **Input-access order (L2):**
  - the return file is opened exactly once, after all label-free inputs;
  - decision-side defects (2) and freeze or authorization mismatches (3) are refused with the return file never opened;
  - changed return bytes are refused by hash only, with at most one open and no labels read;
  - retry: attempt 1 REFUSED_BEFORE_LABELS, then attempt 2 COMPLETED, with append-only logs.
- **Mode guard:** `evaluate` on the SYN tree exits 1, writes nothing and never opens the return file.
- **Field-scoped ASCII:** Vietnamese notes (NFC and NFD) are accepted. Non-ASCII in label (6 variants) or id_conflict (3) is refused.
- **Path refusals:** all refused before the open.

## Seven deliberate failing tests (production defects; owner entity-resolution-engineer)

| Finding | Observed |
|---|---|
| 629 N1 | The report shows only `"attempt": 2`, with no attempt list |
| 629 N2(a) | An early refusal writes 0 log lines. Under EV R4 (record 637) this is a stated exception, so this test is retired by orchestrator decision once the EV R4 review confirms the exception. |
| 629 N2(b) | A hash mismatch is logged with no observed sha256 |
| 629 N2(c) | The log holds `problems: 1` with no refusal code |
| 629 N5 | Card numbers on stderr (`card 004`, `card 001`, `card 020`) |
| 629 N12 | A foreign return file is opened and parsed in synthetic mode (REFUSED_AFTER_LABELS) |
| New, LOW | The JSON gives F1 a "Wilson" interval, Wilson(2TP, 2TP+FP+FN), which is not a binomial proportion. The md has none, so md and JSON disagree. |

## Observations and decisions

- **Symlinks.** A symlink outside the repository that points to a valid return file is resolved and accepted, per EV §5 ("compared after resolving symbolic links"). Recorded as is. The human may ask that symlinks be refused outright.
- **Jar predates EV R3/R4.** It shows the numeric-rule gaps (N6, N7): 115 Wilson bounds agree only to 1e-12, and the rounding rule is not named.
- **Usage exit code.** `synthetic-files` with no flags exits 1, not 2. Recorded, not asserted.
- **Leftover directories.** 113 `te623-*` fixture directories (about 0.5 MB each) are left under `modules/entity-resolution/target/` (git-ignored); nothing was deleted.
- **sbt.** Not run, as ordered.
