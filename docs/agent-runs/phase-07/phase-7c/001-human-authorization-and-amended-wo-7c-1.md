# Record 001: human authorization of WO-7C-1 and the amended work order

- Section 1 is the human's authorization, verbatim. The orchestrator authored none of it.
- Sections 2-5 are the orchestrator's amended work order and its pinned-source findings.
- Baseline: worktree `~/ScholarChain-phase07-storage`, branch `phase-07-storage-local`, HEAD
  `9dd4f11ae5c3eaf6f1abf4079a59b4717c205114`. The tree was clean when this record was written.
- The draft WO-7C-1 existed only in chat. It was not archived. This record supersedes it. The
  differences are listed in §3.

## 1. The human's authorization (verbatim, received 2026-11-13)

> I authorize local implementation and verification of WO-7C-1 only, with the amendments below. Use the existing Phase 7 worktree on phase-07-storage-local at the accepted baseline 9dd4f11. Record this authorization and the amended work order before dispatch. Respond in English.
>
> 1. Settle partial acquisition before coding.
>
> The earlier decision package releases locks acquired during an unsuccessful pre-write attempt. The draft WO instead retains them and suggests PLANNED → ABANDONED. Use the earlier rollback rule only where ownership and ordering make it safe. Distinguish a lock newly acquired by this attempt from one already held by this run on entry. A retry must never release another attempt's active protection.
>
> Check the actual ledger transitions and same-run concurrency assumptions in the pinned source. A PLANNED state read alone is insufficient grounds for a general release exception. If the current primitives cannot safely distinguish the attempts, retain uncertain locks, report the resources and the supported recovery path, and flag the exact remaining design decision. Do not change RunLedger transitions. FAILED retains its locks until PUBLISHED or ABANDONED.
>
> 2. Test observable outcomes independently.
>
> Use storage-engineer for the module and test-engineer for the independent suite. Give test-engineer the amended work order and expected behavior. Include graph-only overlap, index-only overlap, disjoint resources, partial acquisition, same-run retry, terminal release, and an ambiguous write outcome. For the lost-ack case, simulate a CAS that actually changes the holder before its reply is lost. The first attempt must not claim confirmed success from an unknown outcome. A subsequent same-run retry must recover safely. Also verify that distinct bucket/index pairs cannot alias the same lock key.
>
> 3. Keep the slice bounded.
>
> Use the three S1 paths and the one T1 path listed in WO-7C-1, plus the Phase 7C evidence records and logs. Preserve existing suites, goldens, build definitions and other worktrees. Run focused tests first, obtain independent read-only review, then run the final Java 17 sbt check on the settled snapshot. Report actual failures and review findings. Keep the serial-loading operating rule until a later work order wires these locks into the loader.
>
> Return the exact changed paths, hashes, test and review results, observed recovery behavior, and remaining limitations for my acceptance. This authorizes no commit, merge, rebase, loader wiring, WO-7C-2 or later work, destructive cleanup, AWS/provider calls or spending.

## 2. Pinned-source findings (orchestrator, read at `9dd4f11`)

- **F1. Ledger transitions.** `RunState.transitions` (`RunLedger.scala:31-38`):
  - PLANNED→{LOADING, ABANDONED}; LOADING→{VALIDATING, FAILED}; VALIDATING→{PUBLISHED, FAILED};
    FAILED→{LOADING, ABANDONED}.
  - PUBLISHED and ABANDONED have no successor.
  - This order does not change them.
- **F2. Same-run concurrency.** `RunLedgerStore.transition`/`advance` (`RunLedger.scala:226-262`)
  is a compare-and-set on `state` and `version`. If the item is already in the target state, it
  returns `Unchanged`.
  - Two processes driving the same run can therefore both observe success for PLANNED→LOADING.
  - The ledger gives no mutual exclusion between attempts of one run.
  - A PLANNED read therefore proves neither that no other attempt of this run is active nor that
    nothing has been written. It is not used as grounds for release.
- **F3. Attempts cannot be told apart with a run-only holder.**
  - `ConditionalItemWriter.compareAndSet` (`Writers.scala:66-99`) returns `Unchanged` when `isDone`
    holds on a later read.
  - After a lost acknowledgement of its own update, a retry reads the new holder and reports
    `Unchanged`.
  - If the holder were the run ID alone, `Unchanged` could not distinguish this invocation's write
    from a lock held on entry by another attempt of the same run.
  - **Resolution, settled here:** the holder is a caller-supplied attempt token (§4).
- **F4. Conditions.** `Condition` has `Always`, `AttributeNotExists`, `AttributeEquals` and `All`,
  with no OR (`Items.scala:190-206`). `ConditionalTablePort` has no delete (`TablePorts.scala:17-42`).
  A conjunctive compare-and-set on two attributes is therefore available.
- **F5. Lost-acknowledgement fake.** For `ddb.update`, `Fault.LoseAcknowledgement` applies the write
  and then returns `UNKNOWN_OUTCOME` (`TablePorts.scala:83-98`, `Faults.scala:13`). This models a
  compare-and-set that changes the holder before its reply is lost.
- **F6. Exhausted unknown outcome.** `Writers.finalOutcome` (`Writers.scala:101-108`) maps a
  retryable failure past the bound to `Failed`, never to success. `UNKNOWN_OUTCOME` is retryable
  (`Outcomes.scala:18`).

## 3. Amendments relative to the chat draft

- **Partial acquisition:**
  - The chat draft kept every lock and suggested PLANNED→ABANDONED.
  - The amended rule, §4.4: roll back only the locks that **this invocation** moved from FREE, and
    only by a compare-and-set on **this attempt's token**, before `acquire` returns.
  - Locks held on entry, or adopted from another attempt of the same run, are never rolled back.
  - Uncertain locks are retained and reported when their token-conditioned rollback cannot be
    confirmed.
- **PLANNED release exception:** dropped (F2). `release` requires PUBLISHED or ABANDONED.
- **Holder:** a run-only holder is replaced by an attempt token plus `holderRun` (F3).
- **Lock keys:** an injective encoding of the key and a stored-identity check are required (§4.1).
- **Tests:** the authorization's T1 case list is added (§5.2).

## 4. Amended WO-7C-1: per-resource load lock (R8-2)

Build variant: `storage` only (Scala 3). Untouched:
- `modules/core` and `core212`;
- `modules/spark`;
- `build.sbt` and `project/`.

The Scala 2.12 boundary is not crossed.

### 4.1 Resources and lock items

- **Resources.** `LoadResource` has two cases:
  - `GraphTarget(id)`;
  - `VectorIndex(bucket, indexName)`.
- **Component grammar.** Every component is validated against a documented storage-local grammar
  that excludes the key separator. An invalid component is `Rejected` before any store call.
- **Lock key.** One item per resource in the RunLedger table: `pk = "LOCK#" + <kind> + "#" +
  <encoded components>`, `sk = "HOLDER"`.
  - The `LOCK#` prefix is distinct from the ledger's `RUN#`.
  - The encoding must be injective: no two distinct resources map to one key. This covers distinct
    bucket/index pairs that would concatenate to the same text, and a graph target and an index
    with the same text.
- **Item attributes:**
  - `recordType = "load-lock-v1"`;
  - the resource identity fields (`resourceKind`, plus `graphTargetId` or `bucket` and `indexName`);
  - `contentHash` over the identity fields only, never the holder;
  - `holder`: `"FREE"` or an attempt token;
  - `holderRun`: present when the lock is held.
- **Reading an item.** Every read decodes the item and checks that its stored identity equals the
  requested resource.
  - An item that fails decoding or the identity check is never treated as free.
  - The same applies to a held item with no `holderRun`. The resource is reported as refused, with
    the reason.

### 4.2 Attempt tokens

- `acquire` takes `(runId, attemptToken, resources)`.
- The token is validated against a grammar and must not equal `"FREE"`.
- Each invocation of a new attempt must use a unique token. Uniqueness is a caller obligation; the
  lock cannot prove it (limitation L1).

### 4.3 Acquire

- Resources are processed in a canonical sort order.
- For each resource:
  - `ensure`: `createOnly` with `holder = "FREE"`. An existing item with an equal `contentHash` is
    `Unchanged`.
  - Read the item and classify it on that **first** read of this invocation:
    - **FREE.** Compare-and-set with `holder == "FREE"`, setting `holder = token` and
      `holderRun = run`. Result:
      - **NewlyAcquired** when the compare-and-set is Applied, or when a read after an unknown
        outcome shows `holder == token`.
      - **Uncertain** when the retry bound ends with the outcome still unknown.
      - On a condition failure, re-read and reclassify. If another run took it, the resource is
        refused.
    - **`holder == token` on entry: HeldOnEntry (same attempt).** No write. Never rolled back by
      this invocation.
    - **`holderRun == run` and `holder` is another token: Adopted.**
      - Compare-and-set on `holder == observed` and `holderRun == run` sets `holder = token`.
      - Never rolled back by this invocation.
      - The other attempt's token-conditioned rollback then finds a different holder and changes
        nothing, so a retry never releases another attempt's protection.
      - If the condition fails, re-read and reclassify.
    - **`holderRun` is another run: Refused,** naming that run.
    - **Read or decode failure: Failed or Refused.** Never treated as free.
- **Stop.** Acquisition stops at the first resource that is not NewlyAcquired, HeldOnEntry or
  Adopted.

### 4.4 Rollback inside `acquire`

**Ownership and ordering:**
- It runs only inside `acquire`, after a stop and before `acquire` returns, so the caller has not
  yet written anything under these locks.
- It touches only the resources this invocation classified as NewlyAcquired or Uncertain.

**Mechanism:**
- Resources are processed in reverse order.
- Each uses a compare-and-set on `holder == token` and `holderRun == run`, setting
  `holder = "FREE"` and removing or clearing `holderRun`.
- The token is unique to this attempt (§4.2), so this cannot release another attempt's lock.

**Per-resource result:**
- **RolledBack:** applied, or confirmed `FREE` by read-back.
- **NotHeld:** the item shows another holder. It is left untouched.
- **RetainedUncertain:** the rollback outcome cannot be confirmed. It is reported with the failure.

**Never rolled back:** resources classified HeldOnEntry or Adopted.

**Result shape:** the result lists, per resource, the classification and the rollback result. It
also names the resources this run still holds or may hold.

### 4.5 Release

- `release(runId, resources)` first reads the run through `RunLedgerStore.read`.
- It refuses, with no lock write, unless the run is PUBLISHED or ABANDONED.
- An absent run item is refused. So are FAILED, LOADING, VALIDATING and PLANNED. FAILED keeps its
  locks.
- Per resource:
  - `holderRun == run`: compare-and-set on `holder == observed token` and `holderRun == run`
    → FREE.
  - Already FREE: `Unchanged`.
  - Another run: refused.
- Terminal states have no successor (F1), so the ledger read cannot be invalidated before the lock
  write.

### 4.6 Supported recovery paths for a retained or uncertain lock of run R

1. Run R re-invokes `acquire` with the same token or a new one. Its locks are reclassified as
   HeldOnEntry or Adopted, and it continues.
2. Run R reaches ABANDONED (PLANNED→ABANDONED or FAILED→ABANDONED, both existing transitions), then
   `release`.

There is no lease or expiry.

### 4.7 Remaining design decisions, flagged and not decided here

- **L1.** Attempt-token uniqueness and generation are left to the loader wiring.
- **L2.** Wiring must create the ledger entry before acquiring locks. Otherwise path 2 needs a ledger
  entry to exist before the run can be abandoned.
- **L3.** Adoption allows concurrent attempts of one run to share protection. The alternative,
  refusing a second live attempt of the same run, needs a liveness signal that does not exist.
- **L4.** There is no lease or expiry. A crashed run holds its locks until path 1 or path 2.

### 4.8 Not in this slice

- loader wiring;
- the guards (WO-7C-2);
- release descriptors;
- any RunLedger change;
- any change to existing tests or goldens.

The serial-loading operating rule stays in force.

## 5. Owners, paths, gates

### 5.1 Paths

| Step | Owner | Paths, and nothing else |
|---|---|---|
| S1 | `storage-engineer` | `modules/storage/src/main/scala/scholarchain/storage/dynamodb/LoadLocks.scala` (new), `modules/storage/src/test/scala/scholarchain/storage/dynamodb/LoadLocksSpec.scala` (new), `modules/storage/STORAGE.md` (modified: new "Load locks" section) |
| T1 | `test-engineer` | `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/LoadLockAdversarialSpec.scala` (new) |
| Evidence | orchestrator | `docs/agent-runs/phase-07/phase-7c/**` |
| Review | `code-reviewer` | Read-only |

No agent writes outside the project root by any tool, including Bash redirection, `tee` and copies.
Agents write no log files. They report command output in their reports. Any guard block stops the
agent, which reports it without retrying.

### 5.2 Required observable outcomes

S1 module tests and T1 adversarial tests:

| Case | Expected outcome |
|---|---|
| Graph-only overlap: two runs, same graph target, disjoint indexes | The second run is refused on the graph lock, naming the holder run. Its newly acquired locks are rolled back. |
| Index-only overlap: different graph targets, one shared index | The second run is refused on that index. Its newly acquired locks are rolled back. |
| Disjoint resources | Both runs acquire everything. |
| Partial acquisition | The resource sequence stops at the refused resource. Newly acquired locks are RolledBack. HeldOnEntry and Adopted locks are untouched. The result names each lock. |
| Same-run retry, same token | All resources HeldOnEntry. No write. |
| Same-run retry, new token, other attempt's lock | Adopted. A later token-conditioned rollback by the old attempt changes nothing. |
| Lost acknowledgement | The compare-and-set applies and changes the holder, and then the reply is lost. With retries, a read-back shows `holder == token`, giving NewlyAcquired, confirmed by the read and not by the acknowledgement. With a 1-attempt policy, the first invocation does **not** report the lock acquired: it is Uncertain, then RolledBack if the rollback is confirmed, or RetainedUncertain. A subsequent same-run invocation recovers safely, holding every lock exactly once with `holderRun == run` and no other-run holder. |
| Ambiguous write outcome on rollback | The lock is RetainedUncertain and reported. It is never reported FREE without confirmation. |
| Terminal release | Release is refused, with no lock write, in PLANNED, LOADING, VALIDATING and FAILED, and for an absent run. After PUBLISHED or ABANDONED it frees only that run's locks. Another run can then acquire them. |
| Key aliasing | Distinct `(bucket, indexName)` pairs whose concatenations coincide map to distinct keys or are rejected by the grammar. A graph target and an index with the same text never share a key. A stored item whose identity differs from the request is refused. |
| Store failures | An injected transient, throttled, permanent or unknown-outcome failure never yields "acquired" without a confirming read. A read failure is never treated as FREE. |

### 5.3 Gates

1. S1 focused: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly scholarchain.storage.dynamodb.LoadLocksSpec"`, plus the format check of the new files.
2. T1 focused: the adversarial suite's `testOnly` for `LoadLockAdversarialSpec`.
3. Independent read-only review (`code-reviewer`) of the S1 and T1 delta.
4. The final Java 17 `sbt check` on the settled snapshot, with logs under
   `docs/agent-runs/phase-07/phase-7c/gates/`.
5. Existing suite counts, goldens and build definitions are unchanged. A change to any path outside
   §5.1 is a stop condition.

This record authorizes only WO-7C-1. Not authorized:
- commit, merge or rebase;
- loader wiring, WO-7C-2 or any later work order;
- destructive cleanup;
- AWS or provider calls, or any spending.
