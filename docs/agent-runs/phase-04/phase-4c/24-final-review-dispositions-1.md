# 4C final review 01: dispositions (orchestrator)

Review `23` returned REQUEST_CHANGES, with no production-code defect. These dispositions answer its two MEDIUM items and four LOW items.

## M1: P3 v2 could not be replayed. Resolved by the orchestrator

- **Recorded invocations.** v1 and v2 were run against `modules/hadoop/target/dblp-baseline-4c` and `modules/hadoop/target/dblp-after-4c`. The exact command lines are now in `raw/p3-replay/commands.txt`.
- **New `tools/compare-dblp-runs-v3.py`.** The run-root labels are explicit arguments (`dblp-baseline-4c` and `dblp-after-4c`). `--key-diff` prints every differing key. v1 and v2 are kept unchanged.
- **Replays on the retained copies** `raw/dblp-baseline` and `raw/dblp-after-4c`, which hold 89 compared files because Hadoop's `.crc` sidecars are not retained:

  | Replay | Result |
  |---|---|
  | v1 (`raw/p3-replay/replay-v1.txt`) | `problems=4`, exit 1. Reproduces the recorded v1 failure |
  | v3 with key diff (`raw/p3-replay/replay-v3-keydiff.txt`) | `problems=0`, exit 0 |
  | v3 on the full target trees (`raw/p3-replay/target-v3.txt`) | 154 files, `problems=0`, exit 0 |

- **What the key diff shows.** 78 differing keys across the manifests and outcomes, all of them environment values:
  - job IDs and timestamps;
  - `peakWorkDirBytes`;
  - the absolute `stagedRunCompletion` path;
  - the framework counters `FILE_BYTES_WRITTEN`, `FILE_BYTES_READ`, `COMMITTED_HEAP_BYTES`, `GC_TIME_MILLIS` and `SPLIT_RAW_BYTES`.

  As `23` derived independently, `SPLIT_RAW_BYTES` differs by exactly the 3-character difference in label length.
- **What stays exact.** No ScholarChain counter differs. Every record count, group count and output-byte counter, every output part, every `job-completion.json` and every `run-completion.json` is equal.

## M2: REPEATED_ASSOCIATION_TARGET. Ruled; a test is routed

**Ruling.** The contract is the narrow reading that the code (`OpenAlexWorkAssembly.scala:718,772,591,827`) and the JOBS.md J02 text (`21`) already implement. A count is taken only when a normalized target repeats inside one array of one work:
- an institution inside one `authorships[i].institutions`;
- a topic inside `topics`.

Equivalently, a (kind, fromId, toId) repeat within one work. `primary_topic` against `topics[k]` is not a repeat, because they are different kinds and `03` §9 keeps both. The same institution under two authorships is not a repeat, because it has a different `fromId` (the mention).

This narrows the wording of `04` §4 ("the same target at two paths"), which `08` §5 carried. The narrowing is ruled here, inside B1 to B3. **No production change.**

**Independence.** test-engineer moved this one expected value onto the job's reading after they disagreed (`19`). It is recorded as **not an independent check**. Every other expected value stays independent.

**Test.** test-engineer adds positive and negative tests (`25`). The tally must fire for a repeat inside an institutions array and inside `topics`. It must not fire for primary against `topics[0]`, or across authorships.

## LOW items: carried, no repair cycle

| ID | Item | Owner |
|---|---|---|
| L1 | JOBS.md:456 omits `TOPIC_SCORE_DROPPED` for a missing or blank topic ID. JOBS.md:460 shows "—" where the code tallies `XPAC_FLAG_UNREADABLE` for a null `is_xpac` | hadoop-engineer (documentation) |
| L2 | The demonstration comparison does not cover provenance, `normalizedName`, `sourceAuthorIds`, or entity names and pointers. Module specs and contract validation cover them structurally | Orchestrator; optionally test-engineer |
| L3 | The G1 and G5 specs busy-poll, for up to 120 s, for Hadoop's asynchronous scratch cleanup, and one assertion message repeats the old peak wording | hadoop-engineer |
| L4 | Hygiene: an untracked `tests/contracts/tools/__pycache__/`; the disclosed `/tmp/x` (lost at reboot); test-engineer's scratchpad copy; and **`docs/agent-runs/phase-04/phase-4c/tools/__pycache__/`, created by the orchestrator's own `python3 -m py_compile` check, which ignores `-B`**. Left in place because deletion is not authorized. It is excluded from the archive | Human |
| F8 (new, DBLP) | JOBS.md:261 (DBLP, accepted in 4B2) says a successful run's reported peak is its real final total. The code uses `max(watchdog.peakBytes, total + length)`, and baseline real-r1 reports 714,166. The same correction as J02 is needed, outside 4C's scope | hadoop-engineer (documentation follow-up) |
