# Record 218: A2 Stage R executed once — stopped at R1 with PROTOCOL_ERROR (human order 198 §4; issuance record 206)

Orchestrator record (executor: orchestrator). This is the tracked report of item (7). No response text or display name is in Git. **Stage R is consumed; no retry, resume, cap increase or second batch is authorized, and none was made.** Stage F, the finalizer, AWS and Hadoop were not run.

## Pre-execution (observed)

Issuance change reviewed APPROVE (record 217). Orchestrator pin check immediately before the run: record 206 (P) = H `f9ce9903…`; all 12 item (1)(c) execution pins OK (order O `3ab7b949…`, manifest M `2fe85759…`, LICENSES `a4c9dbac…`, transport `ce080e84…`, capture `72bdedad…`, policy `1c010d5c…`, finalizer `f2393731…`, validator `003af3b6…`, tests `53f24bff…`, `500c940f…`, api-capture.md `9812c193…`, documentation-read `6597432b…`); HEAD `4255f3b2…` with only the three issuance files modified; validator structural PASS, `NOT_EXECUTABLE (1 blockers; batch_state=ISSUED; stage_r=NO_VALIDATOR_BLOCKER; stage_f=NOT_EXECUTABLE)`; `datasets/cache/openalex` absent; Python 3.12.3. The obligation-3 replay (record 207) was completed before the issuance change.

## Execution (observed)

Command, from the repository root: `python3 -I -B datasets/scripts/capture_openalex_venue_year.py --stage-r --execute`, started 2026-11-09T06:38:56Z, ended 06:38:57Z. Output:

```
{"cumulative_body_bytes": 0, "get_attempts": 1, "stage": "R", "stopped_by": {"outcome": "PROTOCOL_ERROR", "seq": 1}}
EXIT 1
```

- **Exit code:** 1 (stopped).
- **`stage-r-report.json`** (git-ignored batch directory) sha256 `8007143d5b7e9cca1331fdd29a1d132290b813db8b74c8ebe8ed030d151b1ceb`: `get_attempts` 1, `cumulative_body_bytes` 0, `credits_used_total` 0, `stopped_by` {PROTOCOL_ERROR, seq 1}, policy `openalex-venue-year-v1`, stratum list `d777ed72…2374`.
- **Candidates by source ID and matched pattern:** none (R1 was the first request; no response body was read; R2-R4 were not sent).
- **Counts by source/year:** none.
- **Credits:** `credits_used_total` 0 by the capture's rule (credits are counted only from an answer read to the end); **the R1 response headers stated `X-RateLimit-Credits-Used: 10` and `X-RateLimit-Remaining: 990`**, so the request reached OpenAlex and was billed 10 credits (planned 10) — the "one request of item (5)" case that order item (6) describes. Batch worst case unchanged.
- **Sanitized request log** (`218-stage-r-evidence/requests.sanitized.jsonl`): seq 1, R1, `GET https://api.openalex.org/sources?search=design%20automation%20conference&per_page=50`, HTTP 200, outcome PROTOCOL_ERROR, raw body 0 bytes (sha256 of empty), planned credits 10, credits header "10", remaining header "990", credits_spent_total 0, retrieved 2026-11-09T06:38:57Z, no body file.
- **Batch directory** (`datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/stage-r/`, git-ignored, preserved, nothing deleted): `attempt-started.json` (`62f96710…`), `requests.jsonl` (`bff0f5c5…`), `stage-r-report.json` (`8007143d…`). Copies of the report, marker, run log and the sanitized log are in `218-stage-r-evidence/` (`SHA256SUMS`).

## What the stop means

PROTOCOL_ERROR after an HTTP 200 status and headers means an OSError was raised while reading the body (`capture_openalex_venue_year.py:465-471`: any non-timeout OSError from `response.read` → PROTOCOL_ERROR), before any body byte arrived. **The exception type is not recorded**: the capture keeps `Stop.detail` only for INTERNAL_ERROR — the provenance gap code review flagged as non-blocking record 157 NIT 1. So the cause cannot be determined from the preserved evidence.

**Offline check (no network):** the transport's body-read path (`DeadlineSocket` → `http.client.HTTPResponse.read1`) read both a Content-Length and a chunked HTTP/1.1 response correctly over a local socket pair (`218-stage-r-evidence/offline-chunked-diag.py`: `content-length -> OK 33 bytes`, `chunked -> OK 33 bytes`), so plain chunked framing is not the cause. Untested candidates: a TLS-layer error during the first body receive (e.g. an `ssl.SSLError` subclass) or a connection reset after the headers; `OversizedRead` and `IncompleteBody` are also OSError subclasses mapped to PROTOCOL_ERROR.

## Consequences and what would be needed next (none authorized)

- Stage R for batch `openalex-venue-year-2026-11-08-b1` is consumed (its stage directory holds files; the capture refuses a second run). The batch ends without Stage F. Nothing was published.
- Any further OpenAlex request needs a new human order (a second batch or a retry is explicitly not authorized). Before one, a reviewed dataset-engineer change could (a) record the exception type for PROTOCOL_ERROR and TIMEOUT (record 157 NITs 1-3) and the response headers relevant to body framing (Content-Length, Transfer-Encoding, Content-Encoding), and (b) reproduce the failure offline against a local TLS server.
- Keyless budget: the headers report 990 credits remaining for the day after this request.
