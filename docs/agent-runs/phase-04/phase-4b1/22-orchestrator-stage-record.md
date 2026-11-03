# Phase 4B1 orchestrator stage record

Reviewer verdicts are not human acceptance. No human acceptance exists for 4B1. Nothing was staged or committed. Phase 4 is not complete. G1 and G2 stay open.

## Sequence

| Step | File | Outcome |
|---|---|---|
| Order and frozen plan | `00`, `01` | Base verified before any edit |
| Domain | `02`, `03` | Complete |
| Build | `04`, `05` | Complete; no fork or JVM option |
| Hadoop spike | `06`, `07`, `raw/hadoop-spike/` | Complete |
| Independent tests | `08`, `09`, `raw/test-engineer/` | One exposing failure, left in place |
| Repair R2 | `10`, `11`, `raw/repair/` | Closed the exposed defect |
| Review 1 | `12`, `13` | REQUEST_CHANGES, F1 |
| Repair F1 | `14`, `15`, `raw/review-repair/` | Closed F1; caused the `/tmp/hadoop` incident |
| Review 2 | `16`, `17` | REQUEST_CHANGES, N1 |
| Repair N1 | `18`, `19`, `raw/review-repair-2/` | Closed N1 |
| Review 3 | `20`, `21` | APPROVE |

Integrated check of the final tree: `raw/review-repair-2/gate3-check.out.txt`, exit 0. It was run by test-engineer as the last gate on the final source. The orchestrator verified its raw log, the marker and the hash inventory, and did not repeat it, because the order forbids a rerun without a change. The final inventory is `raw/integrated/08-changed-files-final-2.sha256`, 19 files, excluding this evidence tree and the stray `.pyc`.

## Corrections made by the orchestrator

- `10`: R1 was drafted, then withdrawn before issue. See that file.
- `12`: the file count was corrected from 20 to 18 after issue, before the reviewer's report arrived. The reviewer saw the wrong number, and its F3 records that.
- The orchestrator said the mutation runs had no effect on the repository. That is true, but they did write outside it. See below.
- `15`: the owner said two listings were byte-identical. They differ by one leading timestamp line; the 139 entries are identical.

## Incident

The test-engineer's mutation runs in a scratchpad copy deleted the staging setting, so runs m1 and m3 wrote to the real `/tmp/hadoop`: 139 directories, 0 files, 0 links, 556K. The order's boundary was aimed at the spike, but this was still an unplanned write outside the approved locations. Listing: `raw/integrated/06-tmp-hadoop-incident-listing.txt`. Delivered code neither caused nor depends on it. It stays for the human.

## Claims that remain owner statements (finding F2)

These have no raw output in this evidence tree:
- The eight mutant kills in `03`.
- The first jar intersection counts and the 532-file positive control in `05`.
- The `/tmp` statements in `07` and `11`. Later listings exist at `raw/integrated/05-` and `06-`, and `raw/review-repair-2/tmp-hadoop-*.txt`.
- The golden file's independent computation (finding F4); its generator was not retained.

## Carried

F4 (domain-engineer, Low). L1 (test-engineer, Low, at the next edit of that file). The reviewer's carried risks in `21`.
