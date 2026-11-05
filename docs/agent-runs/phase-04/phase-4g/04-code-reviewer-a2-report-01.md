# 4G-A2: code-reviewer review 01 (REQUEST_CHANGES) and dispositions (recorded by the orchestrator)

**Order:** `03`. **Verdict: REQUEST_CHANGES** (2 MEDIUM, 3 LOW, 2 INFO).

## Confirmed against `08` by reading the code

**Requests:**
- the 17-name select, the URL template and the "not requested" list, with no superseded figure;
- the public pool: the only headers are Accept, `Accept-Encoding: identity` and a generic User-Agent. There is no mailto, and no `@` in the URL, the logs or the records.

**Transport:**
- only `api.crossref.org:443`, one fixed URL shape, GET;
- no redirects, no environment proxy, certificates verified;
- built only after the marker exists.

**Cohort:** re-derived from hash-checked inputs, and it must equal the fixed list and its SHA-256.

**Run limits:**
- at most 33 GETs, 0 retries, sequential;
- at least 5 s spacing on the injected clock;
- timeouts 15 s connect and 30 s read.

**Byte caps:**
- the read size is the minimum of the allowances and 65,536, computed before every read;
- partial bytes are counted;
- the cumulative pre-check runs before every request;
- the exact-cap and cap+1 handling is correct.

**Outcomes and tracked output:**
- the continue and stop sets match `08` and clarification (a);
- DOI_MISMATCH is recorded and not kept;
- exclusive mkdir plus the O_EXCL marker before any socket; the marker is never removed; a second run is refused;
- the tracked-output rule, the provenance line, the null body fields and the identity of 33.

**Validator:** the H-CR-9 ceilings are coded, the existing ceilings are pinned by preservation tests, and readiness is byte-equal.

**The two assumptions** flagged in `02` (BODY_OVER_CAP for an exact-cap body without Content-Length, and the 120 s deadline) only ever stop the run earlier.

## Findings and dispositions

| # | Sev | Finding | Disposition |
|---|---|---|---|
| F1 | MED | A failure or interruption after a body is read but before it is stored leaves a body-less outcome that still carries a hash and length, so `--finalize` fails. An interrupt in `response.close()` can skip an outcome line, and an empty batch record is also possible. Any of these makes a consumed batch impossible to finalize | **Repair** by dataset-engineer (order `05`) |
| F2 | LOW | The 120 s deadline is checked only between reads. One buffered read can block across many 30 s recvs | **Repair** (`05`): set the socket timeout to min(30, the remaining deadline) before each read |
| F3 | LOW | The spacing clock is read before the start-event fsync, so the real gap can be under 5 s | **Repair** (`05`): read the clock immediately before `transport.request` |
| F4 | LOW | 404 bodies are stored without the forbidden-key check | **Repair** (`05`): inspect 404 bodies that parse as JSON. A forbidden key stops the run, and the body is not stored |
| F5 | LOW | No test drives `HttpsTransport.request` against a mocked connection | **Repair** (`05`): add that test |
| F6 | MED (operational) | A tool timeout could kill the single execution part way through | **Orchestrator, at A3:** a background launch with no timeout shorter than the run, output captured to the gate directory, then a wait for the exit. No interruption |
| F7 | INFO | Byte accounting is at the application level only: socket and TLS read-ahead and the response headers are not counted | Stated in the A5 evidence report |
| F8 | INFO | Until A4, the consumed state lives only in the ignored cache | **Orchestrator:** no cache cleanup of any kind, and A4 follows A3 at once |
