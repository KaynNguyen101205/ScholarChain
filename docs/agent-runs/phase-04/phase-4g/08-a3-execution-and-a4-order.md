# 4G-A3: the single execution (orchestrator, observed), and the A4 order

## A3 (gates copied to `gates/a3/`)

**Before the run:**
- The script and transport SHA-256 values matched the approved values (`07`): `28b848f1…`, `6feee7b0…`.
- `datasets/cache/crossref/` did not exist.
- A3 bracket pre: 491 paths.

**The command**, run once, in the background with no tool timeout, not interrupted: `python3 -B datasets/scripts/capture_crossref_cohort.py --execute --confirm-batch crossref-doi-cohort-2026-11-04-b1`

**Result:** **exit 0.** It started 2026-11-05T01:30:24Z and ended 2026-11-05T01:33:19Z. stdout:

> batch COMPLETE: 33 GET attempts, 35567 body bytes counted (application level), stop reason NONE
> batch-record.json sha256 89a8d0dd…1ab7f; requests.jsonl sha256 b2a945e8…933ec; attempt marker sha256 602ef23d…554c5
> The execution is CONSUMED (…attempt-started.json exists and is never removed). The order record is not edited.

stderr was empty.

**The batch record:**
- runState COMPLETE, stopReason NONE;
- getAttempts 33, cumulativeBodyBytes 35,567;
- contactAddressSent false, mailtoUsed false.

**The log:** 33 start events and 33 outcome events. **All 33 were HTTP 200:**
- 28 `OK_RECORDED`, that is 200 with 1 matching item;
- 5 `NO_MATCH`, that is 200 with 0 items.

**The cache:** 33 `NN.body` files, plus `attempt-started.json`, `batch-record.json` and `requests.jsonl`, under `datasets/cache/crossref/crossref-doi-cohort-2026-11-04-b1/`.

**A3 bracket post:** identical=yes. The tracked tree is unchanged: snapshot `94e1095b…bc36`, the same as a1-2.

**F8 is in force:** there will be no cache cleanup of any kind before A4 registers the batch as EXECUTED.

## A4 order: WORK ORDER 4G-A4, dataset-engineer. OFFLINE; no network

**Authority:** `00`, then `next-slice-4g/08`, then orders `01` and `05`.

**Read** only this batch's retained artifacts in `datasets/cache/crossref/crossref-doi-cohort-2026-11-04-b1/`. Read no other cache path.

**Steps:**
1. Run `python3 -B datasets/scripts/capture_crossref_cohort.py --finalize --confirm-batch crossref-doi-cohort-2026-11-04-b1`, without changing the script or the transport, whose approved hashes must still match. Record its exit code and output.
2. Register the result in `datasets/dataset-manifest.yaml`:
   - the batch entry becomes EXECUTED, with execution consumed_state CONSUMED and run_state COMPLETE, and the batch-record, requests and marker hashes;
   - a `real_samples` entry for the tracked parts, `meta.json` and `provenance.jsonl`, using the values `--finalize` prints.

   **No readiness flag changes.**
3. Update `datasets/schemas/crossref.md` with an observed section for this batch: field-presence counts for matching responses and for kept records, with the "not requested" fields listed as such. Add the LICENSES.md note for the new tracked records, with H-CR-5 attribution.
4. Run the gates in `D=modules/hadoop/target/4g/a4`:
   - the hash bracket (`a4 pre` and `a4 post` around the gates only, after the edits);
   - the dataset suite;
   - the validator;
   - `--plan`, which must now refuse or report the batch as consumed, as designed.

   **Pass:** suite exit 0; validator exit 3 with structural PASS and the ACQUISITION READINESS section byte-equal to `gates/g0-start`; every tracked file at most 65,536 B; record parts at most 114,688 B; sidecar at most 49,152 B; the accounting identity at 33.

**Report:**
- the report contract;
- every file with its SHA-256;
- the `--finalize` output;
- kept, excluded and skipped counts by reason;
- field-presence counts, over all matching responses and over kept records;
- the "not requested" list;
- gate results.

**Constraints:** no network; no `--execute`; no other cache path; `datasets/**` only; no sbt; no staging, commit, push or cleanup. Do not edit the approved script or transport. If finalization needs a code change, stop and report BLOCKED-ON.
