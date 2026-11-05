# 4G-A1: dataset-engineer report (summary, recorded by the orchestrator)

**Order:** `01`. **Status:** COMPLETE. There was no network, no `--execute` and no sbt.

## Gates (`modules/hadoop/target/4g/a1`, copied to `gates/a1/`; the orchestrator re-read them)

| Gate | Result |
|---|---|
| Dataset suite | **exit 0**, "Ran 1167 tests … OK" (1069 + 98 new), "inventory matches" |
| `validate_manifest.py` | **exit 3**, structural PASS. The output is **byte-identical** to `gates/g0-start`, so readiness is unchanged |
| `capture_crossref_cohort.py --plan` | **exit 0**: "No socket is opened, no name is resolved, and datasets/cache/ is not read". Cohort 33, SHA-256 `98fda0e0…e673` |
| Hash bracket | 490 paths, identical=yes, snapshot `12ce1114…30e5`, empty diff. The pin report is unchanged |

Scope: `git status` shows changes under `datasets/**` only, plus untracked `docs/agent-runs/phase-04/**`. `datasets/cache/crossref/` does not exist yet.

## Files

**New:**

| File | SHA-256 |
|---|---|
| `datasets/sampling-policy/crossref-doi-cohort-v1.json` | `6a82d9c8…2b5` |
| `datasets/acquisition-orders/crossref-doi-cohort-2026-11-04.yaml` (ISSUED) | `503e24a5…624` |
| `datasets/scripts/capture_crossref_cohort.py` | `84ec8c8a…b14` |
| `datasets/scripts/crossref_cohort_transport.py` (host `api.crossref.org` only) | `82812547…ed6` |
| `datasets/tests/crossref_cohort_fixtures.py` | — |
| `datasets/tests/test_crossref_cohort.py` (72 tests) | — |
| `datasets/tests/test_crossref_cohort_validator.py` (26 tests) | — |

**Modified:**

| File | Change | SHA-256 |
|---|---|---|
| `validate_manifest.py` | `crossref-doi-cohort` batch kind by `batch_kind`. The api-pilot path and readiness code are unchanged | `ac435458…ded` |
| `dataset-manifest.yaml` | One ISSUED batch entry. No readiness flag changed | `3bf1c9a3…883` |
| `schemas/manifest-schema.md` | — | — |
| `datasets/README.md` | 3 rows | — |
| 3 test support files | Fixture adjustments, with no assertion changed | — |

`api_pilot_transport.py` is unchanged and pinned by a test.

## The commands for A3 and A4 (not run in A1)

- **Execute, once, after the A2 APPROVE:** `python3 -B datasets/scripts/capture_crossref_cohort.py --execute --confirm-batch crossref-doi-cohort-2026-11-04-b1`
- **Finalize, offline:** `python3 -B datasets/scripts/capture_crossref_cohort.py --finalize --confirm-batch crossref-doi-cohort-2026-11-04-b1`
- **Cache:** `datasets/cache/crossref/crossref-doi-cohort-2026-11-04-b1/`, holding `attempt-started.json` (O_EXCL, before any socket or DNS), `requests.jsonl`, `NN.body` and `batch-record.json`.
- **Tracked output:** `datasets/samples/crossref-doi-cohort/…part-NN.jsonl`, `.meta.json` and `.provenance.jsonl`.

## Test coverage the agent reports

- **The 08 cases:** the cohort, the policy and request, the 17 names, "not requested", a generic User-Agent, no mailto, and drift refusals.
- **The stop cases at positions 1, 17 and 33:** every other status, timeouts, a body over the cap, forbidden keys, 2 items, and DOI_MISMATCH.
- **Clarification (a):**
  - malformed, duplicate-key, NaN, invalid-UTF-8 and lone-surrogate JSON;
  - 5 invalid envelopes;
  - a missing, integer or null DOI;
  - connection refused, TLS and reset errors;
  - protocol errors, compression, a bad Content-Length, truncation;
  - the accounting identity at all 33 stop positions.
- **Clarification (b):**
  - the read-size minimum rule;
  - exact cap and cap+1, with and without Content-Length;
  - a lying Content-Length;
  - partial bytes counted;
  - the cumulative pre-check: 16 sent, the 17th not sent.
- **Clarification (c):**
  - the O_EXCL marker exists before the transport factory runs;
  - an existing marker refuses the run;
  - consumed on failure or interruption;
  - no resume;
  - offline finalize after a kill or a torn log.
- **Finalization:** the 08 tracked-output rule, the worst-case sidecar of 49,152 B or less, null body fields, fail-closed on tampering, and determinism.
- **Validator:** 52 coded-rule cases, including the superseded 1 MiB and 96 KiB values refused. 16 preservation mutations on the api-pilot, orcid-csv and dblp-raw entries behave identically.

## Assumptions the agent flagged

- **An exact-cap body without Content-Length counts as BODY_OVER_CAP,** because its end cannot be known without reading past the cap. This is conservative.
- **A 120 s per-request deadline was added.** It can only stop the run earlier, and it is labelled as not an 08 value.
- **The D-C9 order label** `crossref-doi-cohort-2026-11-04` is not stored under a `snapshot` key, because the validator rejects such keys.
- **Byte accounting is at the application level.** Socket and TLS buffering inside `http.client` is not counted, as the docstring states.

## Deviations the agent disclosed

- It listed the top-level directory names of `datasets/cache` twice. No content was read.
- It wrote two scratch files to the session scratchpad.
- It created an empty `modules/hadoop/target/4g/a1-dev/`, and created and removed a stray empty file under `modules/hadoop/target/`.
- The guard blocked one Write, and the agent did not work around it.
