# Record 011: fixture Runs A-D and query checks, expected versus observed

Executed by the orchestrator (record 002 section 4.5) on 2026-11-13 08:07:43Z-08:11:29Z.
Category: **synthetic fixture evidence only**. Real-data local results: NOT RUN. Real AWS
integrated results: NOT RUN. Fake vectors carry no semantic meaning.

## Setup

- Tree: branch `phase-08-embedding-local`, HEAD `234cc8c` plus the uncommitted P8-B1, P8-S1 and
  P8-R1 changes (records 006, 008, 010). Not committed.
- Fixture `p8-l1-fixture-v1`: `modules/rag/src/main/resources/embedding/fixtures/p8-l1-fixture-v1.json`,
  SHA-256 `9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2` (observed with
  `sha256sum`; equals the value rag pins).
- State directory: `target/p8l1-runs/state-20261113` (fresh, git-ignored, refused if it existed).
- Runner: `runs/abcd-20261113/run-abcd.sh` (copy of the scratch script). One `sbt` process per step,
  strictly sequential. Exact command lines in `runs/abcd-20261113/<step>.cmd.txt`, e.g.
  `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.embedding.LocalEmbeddingMain ingest --state-dir target/p8l1-runs/state-20261113 --run-id run-0000000000000000000000000000000a --config A --fixture p8-l1-fixture-v1"`.
- Raw output `<step>.out.txt`, exit status `<step>.exit`, extracted summaries `run-<X>.summary.json`,
  full state inventories (SHA-256 of every state file except `.lock`) `state-after-run-<X>.sha256.txt`,
  timeline with `uptime` per step `timeline.txt`. Hash list: `runs/abcd-20261113.SHA256SUMS`.

## Counts: expected (record 002, frozen before implementation) versus observed

Observed values are from each run's `report.overall` in the summary JSON.

| Count | A exp | A obs | B exp | B obs | C exp | C obs | D exp | D obs |
|---|---|---|---|---|---|---|---|---|
| input units | 6 | 6 | 6 | 6 | 6 | 6 | 6 | 6 |
| unique units | 5 | 5 | 5 | 5 | 5 | 5 | 5 | 5 |
| duplicate inputs | 1 | 1 | 1 | 1 | 1 | 1 | 1 | 1 |
| already current | 0 | 0 | 5 | 5 | 1 | 1 | 4 | 4 |
| embedding calls (units sent) | 5 | 5 | 0 | 0 | 4 | 4 | 1 | 1 |
| vectors written | 5 | 5 | 0 | 0 | 4 | 4 | 0 | 0 |
| rejected | 0 | 0 | 0 | 0 | 0 | 0 | 1 | 1 |
| generations created | 5 | 5 | 0 | 0 | 4 | 4 | 1 | 1 |
| selected generation changed | 5 | 5 | 0 | 0 | 4 | 4 | 0 | 0 |
| process exit | 0 | 0 | 0 | 0 | 0 | 0 | non-zero | 2 |

Supplementary counts (`reusedVectors`, `revisionsRetired`, `absentFromInput`) were 0 in every run.
Run D rejection (verbatim): `researcher-profile-v1`, key `chk1:9ba6c95d1d05343487b7d0603f550b04`,
code `dimension-mismatch`, detail `expected dimension 8, got 16`, classification `permanent`,
attempts `1`. Matches the expectation (dimension mismatch, permanent, 1 attempt).

## Invariants

| Invariant (record 002) | Observed | Result |
|---|---|---|
| Run B: keys, text hashes, selections, per-index counts equal Run A | Every one of Run A's 34 state files is byte-identical after Run B; Run B added only its event log and `runs/<B>/`. Unit keys and revisions identical. | holds |
| Text hashes identical in every run | The five (index, key, revision) triples are identical in A, B, C and D summaries | holds |
| Run C: topic index keeps Run A generation and count | `topic-institution-summary-v1/selected.json` unchanged (fake-hash-a, `selectedByRunId` run ...0a); only the four other `selected.json` files changed | holds |
| Run C: four Run A generations of changed indexes kept for inspection; 9 generations | All Run A files byte-identical after C; `generation.json` count 9 | holds |
| Run D: researcher-profile stays on Run C generation | `researcher-profile-v1/selected.json` byte-identical after D (fake-hash-b, run ...0c) | holds |
| Run D: failed fake-hash-c generation retained, not selectable; 10 generations | fake-hash-c `selectable=false`, `lastValidation.passed=false`; count 10; no pre-D file changed | holds |
| Query after C with A refused (fingerprint mismatch) | exit 3, `fingerprint-mismatch` (A `efp1-17dabe15...` vs selected `efp1-c646434a...`) | holds |
| Query after C with C returns unit 1's key top-1 | exit 0, hit `chk1:9ba6c95d1d05343487b7d0603f550b04`, score 1.0 (only one live unit in the index, so 1 hit for top-k 3) | holds |

Additional checks beyond the frozen list: after D, a C query still returns unit 1 top-1 (exit 0);
a D query is refused (`fingerprint-mismatch`, exit 3), so the failed generation is never served.

Generation files on disk: 5 after A, 5 after B, 9 after C, 10 after D. State file counts: 34, 42,
62, 71. Every step's wall time was 25-30 s, including sbt start-up.

## Fingerprints observed

| Model | Fingerprint ID |
|---|---|
| fake-hash-a | `efp1-17dabe1524521ee3ccf820793bde324d439ba047d74ae7966d4e3f0cba526384` |
| fake-hash-b | `efp1-c646434a7880aa71234f7eb636e83a59163974065730e2eb55cf9a5c697ecaa0` |
| fake-hash-c | `efp1-dc798d2d1992c4eacde824d094405446369a7b5f1db078004a9afee0ad190be3` |

All at dimension 8: the same-dimension model change is caught by the full fingerprint, not by
dimension.

## Conclusion

Every expected count and every invariant matched on the first execution. No expectation was edited.
This is fake-contract evidence for the local seam, not semantic quality and not AWS evidence.

## Annotation (added after P8-S2 / P8-R2; review P8-CR3 finding F-C)

The raw outputs in `runs/abcd-20261113/` were produced by the pre-repair code (before P8-S2 and
P8-R2). Their bytes differ from the final code in known, non-count ways: the report JSON had no
`outcomeCode`, the ingest summary carried `providerSelection`, and the semantic-context documents
in the query outputs used the earlier long policy strings and a `queryFingerprint` that repeated the
render/chunk policy versions, under the same `semantic-context-v1` label. The counts and invariants
above remain the pre-repair observation. The final-code re-execution is recorded separately in
record 026, in `runs/abcd-final/`; these files are kept unchanged as historical evidence.
