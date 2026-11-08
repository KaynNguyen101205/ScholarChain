# 4K: the ORCID anchor batch is ISSUED. Handoff for the human's single run (orchestrator; human order `11`)

**Status.** The batch is **issued and reviewed**, and the offline pre-check is clear. **The work stops here, before the first cohort request.**
- No live API call was made.
- Nothing was read, written or traversed under `datasets/cache`.
- No staging, commit, push or cleanup took place.
- HEAD is `27ec5676484d3271131636e5fd6297ff1f773872`, with 0 staged.
- The 644 excluded files are preserved.

## 1. The approved batch

- **Batch ID:** `orcid-works-anchor-2026-11-06-b1`
- **Order:** `orcid-works-anchor-2026-11-06`, kind `orcid-works-anchor`
- **Status:** ISSUED by the human under order `11`. The ruling is in record `12`, which is also the documentation items' resolution.
- **Cohort:** 12 iDs. SHA-256 `bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35`. The two 4I pilot slots are excluded, and the pilot pair `bf0020a7…` MATCHes.
- **Bounds:**
  - at most 12 GETs, one per iD, with 0 retries and no redirects;
  - at least 5 s between request starts;
  - timeouts of 15 s to connect, 30 s to read and 60 s per request;
  - 1 MiB per body, 12 MiB in total.
- **Retention.** Raw bodies, `requests.jsonl`, the marker and the batch record stay private in the ignored cache until **2026-11-30 23:59 America/Chicago**. The notice trigger applies. The scoped deletion step is brought to the human by that cutoff.

## 2. Issued package hashes (`gates/precheck-issued/issued-package.sha256`)

| File | sha256 |
|---|---|
| `datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml` (ISSUED) | `8bf5dcda14a059c30cbd2904f8a05b5185cca9fee8393c3581f5f0cdcbb45e6b` |
| `datasets/dataset-manifest.yaml` | `d9f0e8b67a5c782e1660a85be57c94e9ff6df951e3fdb0a1974429534a026f1b` |
| `datasets/scripts/capture_orcid_anchor_batch.py` | `7cab3fa3d4a80b7cb7efa914ce86c44dfb43dabbc1a3896e7a6699a97980f851` |
| `datasets/scripts/validate_manifest.py` | `1498ee552e5cd344d794da36f913fc4bced3acd0546e4c4417d5221665938308` |
| `datasets/scripts/capture_orcid_works_pilot.py` | `7d7bcd3c0dce60e91f56d9603d3c931407f806c521f05f64736e1356e87c39d7` |
| `datasets/scripts/orcid_works_transport.py` | `ae647640868f0594e9e1af5d02989538aacb2b73b54e389e759441f2719ea0f6` |
| `datasets/scripts/orcid_works_body.py` | `178aa6ffd7be0eb7606bafc6208c0ae74be5a9bfd7c75650aed5dc463d659511` |
| `datasets/scripts/select_orcid_anchor_cohort.py` | `963bede05da8b53a57cbede45d33ef41ad04655b12d160ad724a4cef4606feed` |
| Issuing order `phase-4k/11-order-rulings-and-issuance.txt` | `ebeb56b565f28452b2f1a3be112005d56411034112252407273b6cfe41881dfc` |
| Ruling record `phase-4k/12-human-ruling-d1-d6-and-issuance.md` | `664eedfac7983d25e4ad031b4721732a4c5252acd5c6046c3c2fd35df73e798f` |

**Pins** (r5, the issued tree):
- `gates/delta-4k-package-r5.sha256`: 27 paths.
- `gates/delta-4k-cumulative-r5.sha256`: 29 paths, including the 4K-0 Spark files.
- `gates/tree.4k-package-r5.sha256`: the whole tree.

The sha256 values of these pin files are in `gates/issued-handoff.sha256`.

## 3. Gates and reviews

| Step | Result |
|---|---|
| 3(i) capture repair (record `13`) | code-reviewer APPROVE |
| Issuance delta (4K-ISSUE-DSE-7, Parts A to C) | code-reviewer **APPROVE**. Adversarial check: no injected instruction, and no loosened gate, cap, retention, stop rule, cohort or human-only execution. No HUMAN-STOP |
| Security flag | The harness flagged one dataset-engineer run for possible instruction poisoning. The orchestrator's on-disk check and the reviewer's adversarial review found **no** injected content: no control file changed, nothing was written outside the repository, and the guard test's `--execute` samples are only parsed with `ast.parse` |
| r5 gate (`gates/check-package-r5/`) | Dataset suite **1444 OK**. Validator: STRUCTURAL PASS. Cohort: MATCH. `--plan`: clear. All pins OK. No path outside `datasets/` changed since r1, so the r1 `sbt check` stands: exit 0, 0 FAILED, 1 known canceled permission test |
| **Orchestrator offline pre-check** (`gates/precheck-issued/`, 2026-11-07T14:36:31Z) | See the three verdicts below |

**The three verdicts, reported separately:**
- **Structural verdict:** `STRUCTURAL VALIDITY: PASS`.
- **Batch verdict:** `orcid-works-anchor-2026-11-06-b1: NO_VALIDATOR_BLOCKER (0 blockers; batch_state=ISSUED)`.
- **Global validator exit code:** **3**. This comes only from source readiness (dblp, openalex, crossref and orcid stay BLOCKED). It is not a capture gate.

**Other pre-check results:**
- Cohort: MATCH, exit 0.
- `--plan`: exit 0, with an empty stderr. It shows `Order sha256 8bf5dcda…` and ends: "Offline gates are clear. --execute also checks that the batch directory does not exist. Live execution is the human's."
- Tree r5 and delta r5: 0 not OK.

**Attributions:**
- The behaviour where a deactivated record returns 200 with an empty list comes from the **source-code read** (ORCID-Source `e6f91072…`; record `08`). It is not a documented guarantee.
- **D7** rests on the human's existing project decision: D-5a, extended by K-3a.

## 4. The human's run: exact commands

Run these from the repository root, in this order, with the same interpreter and flags.

**Step 1. Pre-check, offline (no socket, nothing read under `datasets/cache`):**
```
cd /home/namkhanh/ScholarChain
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --plan
```
**Proceed only if** the output shows `Order sha256 8bf5dcda14a059c30cbd2904f8a05b5185cca9fee8393c3581f5f0cdcbb45e6b` and ends with the line `Offline gates are clear. …`.
- `--plan` always exits 0, so read its text.
- `--plan` does not check whether the batch directory exists.

If any `--execute would be REFUSED` reason appears, **stop** and report it.

**Step 2. The single execution (live; the only network step):**
```
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --execute --confirm-batch orcid-works-anchor-2026-11-06-b1
```
Run it **once**. It sends at most 12 GETs to `https://pub.orcid.org/v3.0/{iD}/works`. Never rerun after any outcome except a confirmed pre-marker refusal.

## 5. Expected exit codes, and what to do

| Exit | Meaning | Consumed? | Action |
|---|---|---|---|
| **0** | All 12 records `OK_RECORDED`. An empty works list also prints `OK_RECORDED`, and its `emptyWorksList` flag is only in the private files | **Yes** | Report the stdout summary. Do not rerun |
| 2 | Usage error; nothing was evaluated or created | No | Fix the command |
| **4**, pre-marker | Refused before anything was created. Stdout is **empty**, and the **first stderr line** is exactly `REFUSED: the execution is not started. No marker was created, no name was resolved, no socket was opened.` followed by `  - <reason>` lines | No | Stop. The reasons need a reviewed fix before any further attempt |
| 4, any other form | For example `REFUSED: [Errno 17] … The batch already exists; nothing was overwritten.` This can follow a post-marker file collision | **Possibly** | **Do not rerun.** Report |
| 5 | Interrupted or failed after the marker, or an accounting problem | **Yes** | Do not rerun. Report |
| 6 | STOPPED by a stop rule (any non-200 status, including **409**, recorded with its status and the account state left unresolved; or a malformed body, ERROR_ENVELOPE, ID_MISMATCH, FORBIDDEN_KEY, WRONG_MEDIA_TYPE, over-cap, timeout and so on) | **Yes** | Do not rerun. Report |
| 7 | STOPPED on an authentication refusal (401 or 403) | **Yes** | Do not rerun. The registered `/read-public` route needs a separate human decision. No agent obtains credentials |
| 8 | Ended by the cumulative-cap pre-check (records SKIPPED) | **Yes** | Do not rerun. Report |
| 1, a traceback, or anything else | An uncaught exception, for example Ctrl-C, a disk error, or a missing `yaml` module in a different interpreter | **Possibly** | **Do not rerun.** Report |

**The rule.** Any exit other than 0, 2, or a pre-marker 4 (identified by its exact first stderr line) means the batch is consumed: do not rerun, and report. Exit 0 also consumes the one execution. Any stdout line `The execution is CONSUMED (…)` means post-marker.

**How to stop.** To abort during the run, press Ctrl-C **once**. That ends the run, and the batch counts as consumed. Do not rerun afterwards. Report the exit code and the console text.

## 6. What the run writes, and which output is safe to share

**Files.** All of these go into the ignored cache, are private, and are never added to Git:
- `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/`, created first, together with `datasets/cache/` and `datasets/cache/orcid/` if they are missing;
- `attempt-started.json`, the marker, written before any name resolution or socket. It holds no iD or outcome;
- `requests.jsonl`, which holds per-record outcomes, statuses, body hashes and lengths, `emptyWorksList` flags and timestamps. It holds no iD or URL;
- `record-01.body` … `record-12.body`, only for `OK_RECORDED` records. These are **raw ORCID JSON**, with the holder iD, titles, names and other people's iDs;
- `batch-record.json`, written last.

Nothing is overwritten or removed.

**Safe to share with the orchestrator:**
- the exit code;
- the stdout summary: the run-state line, the 12 `record NN: <OUTCOME>` lines, the accounting line, the `batch-record.json` sha256 and the CONSUMED line.

Stdout contains **no iD, body, name or URL**. Each record ordinal can, however, be linked to an iD through the public cohort order. Under K-3c (a) that is permitted for this batch (record `12`), so treat stdout as per-record data.

**Review before sharing:** stderr and any traceback. They can contain absolute local paths.

**Do not share or paste:**
- the `record-NN.body` files;
- `requests.jsonl`;
- `batch-record.json`;
- the marker;
- any `datasets/cache` listing.

These stay private until the cutoff.

## 7. After the run (each step needs its own order)

1. A post-run record: the stdout summary and the exit code. The manifest moves to EXECUTED and CONSUMED, as the order's checklist describes.
2. The D-1 private equivalence check.
3. The tracked `orcid-anchor-projection-v1` fixture and the claims, under K-3c (a) and record `12`.
4. J02 to J04 (hadoop-engineer, Scala 3 on `core`).
5. The scoped deletion step, brought to the human **by 2026-11-30 23:59 America/Chicago**.

**Carried, non-blocking** (issuance review findings 2 to 5 and 8):
- stale prose: `manifest-schema.md:507`, DEC-3 `statement` and `effect_on_readiness`, and the capture docstring at lines 4-5. These are to be fixed in the post-run update;
- the real-tree guard should also cover direct `execute`, `BatchFiles` and `Capture` calls;
- the r5 gate-summary labels say r4 where the content is r5. The values are correct.

Also carried:
- the 100k prerequisites (record `04`);
- commit authorization for the 4K deltas.
