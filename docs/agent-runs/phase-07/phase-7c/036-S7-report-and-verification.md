# Record 036: S7 compatibility repair (storage-engineer) and orchestrator verification

## 1. S7 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE for the owned scope.
- Files changed: `GuardedRun.scala`, `GuardedRunSpec.scala`, and the "Guarded run" section of
  `STORAGE.md`.
- All edits used Edit. Nothing was denied. `tests/**` was not touched.

**Code changes:**
- **`proceedWith(declared, set, state)`** at `:498` holds the existing path: acquire, then guard,
  then dispatch.
- **PLANNED** (`:577-605`) writes the TARGETS item create-only (`:581`):

  | Result of the create-only write | Next step |
  |---|---|
  | Rejected (hash conflict) | TargetsRefused |
  | Failed | TargetsRefused |
  | Created | `proceedWith` |
  | Unchanged | Read the item back. Proceed only on an exact decoded-set match (`:594-597`); otherwise TargetsRefused. This tightens the exact-match rule. |

- **LOADING/FAILED** (`:607-635`) reads the TARGETS item first:
  - Left: TargetsRefused (`:616`).
  - None: TargetsRefused("existing <STATE> run has no recorded target set; … cannot be verified")
    (`:622`).
  - Mismatch: TargetsRefused.
  - Match: `proceedWith` (`:635`).
  - Nothing is written before a refusal: no TARGETS item, lock, guard run, dispatch or pointer.
- **VALIDATING, PUBLISHED, ABANDONED:** unchanged.

**Documentation:**
- Per-state rules, with separate PLANNED and LOADING/FAILED rows.
- The interrupted-PLANNED case is distinguished from runs whose targets cannot be verified.
- Only routes the ledger supports are named: LOADING→FAILED→ABANDONED, FAILED→ABANDONED and
  VALIDATING→FAILED→ABANDONED.
- No operator state change and no cleanup is authorized.

**Tests:** `GuardedRunSpec` passes 20/20. The 8 new S7 tests seed the ledger directly on the raw
port:

| Test | Asserted result |
|---|---|
| PLANNED without TARGETS | Initializes the item and publishes. TARGETS Created. Dispatches 2, pointer 1. |
| PLANNED with a different recorded set | Refused before any lock. 0 `updateItem` calls. |
| LOADING and FAILED without TARGETS | A control run shows the caller's set would pass the guard if adopted. Each state gives TargetsRefused with state unchanged, `readTargets = None`, no lock item, `WriteTally(3,0,0)` (3 ledger create re-attempts), 0 `updateItem`, 0 data and 0 pointer writes. |
| An unreadable TARGETS item on LOADING | Refused. `WriteTally(3,0,0)`. |
| LOADING with matching recorded TARGETS | Publishes, with no TARGETS write. This is a positive test. |
| VALIDATING without TARGETS | Refused. `WriteTally(3,0,0)`. |
| PUBLISHED without TARGETS | Pointer Created. `WriteTally(3,0,1)`: 1 pointer write, counted separately, and 0 lock writes. No release. |
| ABANDONED without TARGETS | No pointer and no lock write. |

**Gates:**
- Format checks: exit 0.
- Focused run, exit 1: 51 tests, 48 passed and 3 failed.
- `storage/test`, exit 1: 551 tests, 548 passed and 3 failed.

The 3 failures are all in `GuardedRunAdversarialSpec` (test-engineer). Each asserts the pre-repair
behavior, which record 035 §1 now forbids: a TARGETS write attempt on a FAILED resume.
- `T3(i)` at `:986`: `a2.targets == Some(Unchanged)`; it is now `None`.
- `T3(ii)` at `:986`: same.
- The resume with a different target set, at `:1263`: it expects `CoordSplit(5,0,1,0)`; the result is
  now `(5,0,0,0)`.

Everything else in those tests is unchanged:
- the matching resume still publishes, with Adopted locks and the guard rerun;
- the mismatched resume is still refused, with no lock and no data write.

## 2. Orchestrator verification

**Hashes.** `gates/S7/s7-files.sha256` confirms that only these three files changed since S6; every
other WO-7C-3 path is byte-identical.
- `GuardedRun.scala`: `98502b68…c075`
- `GuardedRunSpec.scala`: `da293adb…de54`
- `STORAGE.md`: `591e8f9e…b3cd`

**Disposition of the 3 failures.**
- They are expected consequences of the authorized repair, not production defects. Each asserts a
  TARGETS write attempt on a FAILED resume, which the human has now forbidden.
- They are routed to test-engineer as **T5**, together with the six seeded-state cases.
- The snapshot is **not** yet passing.
