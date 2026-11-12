# Record 233: dataset-engineer 5A-DSE-11 — transport/capture diagnostics, local TLS tests, two repairs (human order 223 §2)

Stored by the orchestrator. Order `225`. No external network (loopback test servers only); no AWS, key or acquisition; b1 preserved.

**Orchestrator verification (observed):** diff against the orchestrator's pre-order snapshot `233-dataset-transport-diagnostics.diff` (sha256 `46a068c2…`; 5 files): transport `c2fbdcb3778edd50c7664b53b4bdfb10254d98957256a1883f02734dc41d690c` (was `ce080e84…`), capture `8ed8647e985a4e4bd285bd1ca3da73cc739677cb872edfc36f6d542daca7c922` (was `72bdedad…`), `test_openalex_venue_year.py` `66c3fc336dc2932ebedab6a92506b97c9c24becc867c06752b61f20d93068a92` (was `53f24bff…`), new `test_openalex_venue_year_tls.py` `ea90448c5786d19d7352286491f4d5789ee12bf368f2d7d46c0f58fca54b7158`, `api-capture.md` `30c7d9206ba28860e55cd913a4698f6e943c119edf30d8e5181c42d946d6ce34` (was `9812c193…`). b1 order `3ab7b949…`, manifest `2fe85759…`, LICENSES `a4c9dbac…` unchanged; b1 cache files unchanged (`62f96710…`, `bff0f5c5…`, `8007143d…`). Venue-year modules rerun: `Ran 120 tests … OK`; validator: structural PASS, b1 line unchanged (ISSUED; Stage R consumed by its stage directory). Owner's full suite (read): `Ran 1622 tests in 595.881s`, `OK`, exit 0. **b1 signature reproduction (read, `b1-signature.out.txt`):** `b1 transport headers_then_body status 200 -> OSError errno 9 after 0 body bytes`; `b1 transport headers_then_body_keepalive … -> complete 149 bytes`; current transport → complete in both. Evidence copied to `233-evidence/` (`SHA256SUMS`).

## Changes (owner)

1. **Diagnostics (additive; no field changes meaning):** request lines with headers gain `framing_headers` (Content-Length, Transfer-Encoding, Content-Encoding, Content-Type; non-token or > 128 chars → "unrecognized") and `credits_header_observed`; PROTOCOL_ERROR/TIMEOUT lines gain `failure_class` (class name only; wrapped class via new `original_class`) and `failure_phase` (connect, tls, send, headers, body); stage report/summary gain `credits_header_observed_total` and `stop_diagnostics`; `credits_used`/`credits_used_total` unchanged (counted after a completed body read). Spent deadline raised as `RequestDeadline` (TimeoutError subclass). api-capture.md documents it.
2. **Repair A — socket lifetime (the b1 defect):** `DeadlineSocket.close()` closed the real socket immediately; when an answer closes the connection (e.g. `Connection: close`), `http.client.getresponse()` calls `connection.close()` and hands the socket to the response reader, so any body byte not already buffered with the headers failed with `OSError` EBADF → PROTOCOL_ERROR with 0 bytes. Readers now hold a reference (as `socket.makefile`), `HttpsResponse.close()` closes response then connection, failures inside `request()` call `abort()`. Also a body-read timeout was mis-recorded as PROTOCOL_ERROR (fixed).
3. **Repair B:** a Content-Length body that ends early (previously returned short by `http.client`, failing later as MALFORMED_JSON) now raises `IncompleteBody`.

## Tests (owner; loopback TLS on 127.0.0.1, ephemeral port; fixed timeouts server 5 s, connect 5 s, read 5 s or 0.5 s, deadline 10 s)

| Case | Outcome | Class | Phase | Body bytes |
|---|---|---|---|---|
| Complete Content-Length | HTTP_200 | – | – | full |
| Complete chunked | HTTP_200 | – | – | full |
| Body after headers (Repair A regression) | HTTP_200 | – | – | full |
| ~300 KB chunked, many receives | HTTP_200 | – | – | full |
| Truncated Content-Length with close_notify | PROTOCOL_ERROR | IncompleteBody | body | 20 |
| Chunked headers, TLS end without close_notify | PROTOCOL_ERROR | IncompleteRead | body | 0 |
| Reset after headers | PROTOCOL_ERROR | IncompleteBody | body | 0 |
| Invalid TLS record after headers | PROTOCOL_ERROR | SSLError | body | 0 |
| Body-read stall | TIMEOUT | TimeoutError | body | 10 |
| Reset before the status line | PROTOCOL_ERROR | RemoteDisconnected | headers | 0 |

Header credits 10 observed / 0 used on every post-header failure; a seam test pins that `build_real_transport()` takes no argument and the CLI keeps its 4 options; reset cases 25/25 repeatable; 24 new tests (1598 → 1622); mutants 5/5 killed. **These tests demonstrate handling of representative failures; they do not reproduce the OpenAlex cause.**

## Diagnosis of b1 R1 (owner)

Logged: HTTP 200, headers stating 10 credits and 990 remaining, then PROTOCOL_ERROR with 0 body bytes (failure in the body read). Local finding: with b1's exact transport (`ce080e84…`), an answer with `Connection: close` whose body arrives after the receive that carried the headers fails as `OSError` errno 9 after 0 body bytes; without `Connection: close` it reads completely; the repaired transport reads both. **Strong hypothesis, not proven:** matches b1's signature (b1 sent `Connection: close`; servers commonly echo it; headers often arrive in their own TLS record). The new diagnostics would have shown class `OSError`, phase `body`, the framing headers, and `credits_header_observed_total` 10 vs `credits_used_total` 0. **Unknown:** whether OpenAlex's answer carried `Connection: close` (the Connection header is not in the ordered allowlist), whether headers arrived separately, and the errno (class names only). Platform limit: on CPython 3.12.3 / OpenSSL 3.0.13 a TCP reset and a TLS end without close_notify read as end of stream.

## New-batch proposal (owner; text only, not applied)

"HUMAN ORDER U4-A2-B2 (draft)": batch `openalex-venue-year-<date>-b2` with its own order file, manifest entry and cache directory; b1 stays consumed and unpublished, never reset/resumed/overwritten; code = the reviewed order-225 transport and capture pinned by sha256; same policy and strata digest unless a reviewed policy change; Stage R ≤ 6 GETs (4 planned), 8 MiB, 22 credits; Stage F only by separate order and pin confirmation (≤ 90 list GETs, 10 single GETs, 9,000 records, 4 MiB/body, 56 MiB, 1.0 s spacing, 15/30/60 s timeouts, no retry/resume); ≤ 112 credits for b2 (b1 used 10 header-stated credits of the 1,000 keyless daily budget: run b2 on a later UTC day or count them); **prerequisite reviewed change:** the capture and validator hard-code b1's batch ID and order path (`BATCH_ID`/`CACHE_DIR`; `OVY_BATCH_ID`/`OVY_ORDER_PATH`) and must accept b2 without weakening b1's consumed checks; optional (each needs an order): add `connection` to the framing allowlist, record an errno name and an ssl reason token, decide on `suppress_ragged_eofs`; not authorized: AWS, an API key, a contact address, retrying b1, a cap increase.

**Owner risks:** the TLS tests open real loopback sockets without importing network modules (meets NetworkInspection's import rule, not record 157's "no socket opened" reading — a narrow explicit exemption may be preferred); test certificate generated with the openssl CLI into a TemporaryDirectory (skipped without openssl); reset/EOF classes tied to this CPython/OpenSSL; record 206's pins for transport/capture/tests/api-capture no longer match HEAD (expected; b1's marker records the hashes it ran with); the guard blocked two owner commands naming a key file and the guard's key pattern — not retried or renamed around, the generated key was not read; api-capture.md section title still says "DRAFT, not issued".

NEXT: independent tests by test-engineer (order `234`) and code-reviewer review of the 5 files (order `235`), in parallel.
