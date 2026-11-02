# dataset-engineer repair report (Phase 3D targeted repair: R1 body-read limits, R2 execution identity)

Archived by the orchestrator from the subagent's final report. Subagent output; not a human record. The original report `01-dataset-engineer-report.md` and the APPROVE in `02-...` stay as issued. The raw hash lists and unittest output are in files `07` to `10`; they replace the hash list typed into the report, which the owner noted was partly mangled in transcription (its crossref.md hash was corrected in the report itself).

Work order basis (external inspection, verified by the orchestrator in the pre-repair files):
- R1: `dblp_http_transport.py` read fixed 65536-byte chunks and `acquire_dblp.py` checked the remaining allowance only after the chunk arrived; `test_acquire_dblp.py` asserted received bytes exceeded the cap.
- R2: `run_id` came from a timestamp to the second.

```text
STATUS: COMPLETE
OWNER: dataset-engineer

FILES CREATED: datasets/tests/test_transport_reads.py (18 tests of the real HttpsResponse and HttpsTransport with mocks)
FILES MODIFIED: datasets/scripts/dblp_http_transport.py, datasets/scripts/acquire_dblp.py, datasets/tests/test_acquire_dblp.py, datasets/schemas/manifest-schema.md, datasets/schemas/sampling-and-resource-limits.md
Unchanged by claim: manifest, stage.authorized_limits 0/0, route status, dry-run default, pre-network refusal, planner refusals, test_cli_and_offline.py.

READ-SIZE ALGORITHM
- Interface is response.read(n). Wrapper accepts only a positive int n, caps it at 65536, calls the underlying read(n); HEAD returns b"" with no underlying read; an over-returning read raises OversizedRead carrying the first n bytes as .partial.
- Acquisition.read_body, before every read: room = min(cap - received, cumulative room); room <= 0 -> no read; else request min(room, 65536). Over-returned bytes are clamped away and fail the run.
- head() no longer reads. Redirect and non-200 drains use the same bounded read with a 4096-byte limit.
- Unit: application-level HTTP body bytes returned by read calls; not TCP/TLS wire traffic, headers or chunked framing (stated in code comments, module docstring and both schemas).

BOUNDARY RULE (conservative, no probe read)
- At allowance 0 no read is made. The body is complete only if Content-Length was declared and received equals it exactly; otherwise the run fails OBJECT_CAP_REACHED or CUMULATIVE_CAP_REACHED (renamed from *_EXCEEDED), keeps the .part, never COMPLETE.
- Consequence: a data object with no Content-Length arriving at exactly its cap fails rather than succeeds. The real server is expected to send Content-Length.
- Exception .partial bytes (e.g. http.client.IncompleteRead) are clamped, counted, written to the .part sink, then TRANSPORT_ERROR_MID_BODY. A short body is INCOMPLETE_BODY. Partial evidence kept.
- Unchanged: 4 HEAD / 4 GET ceilings, HTTPS verification, fixed URLs and host, no redirects, no retry or resume, existing .part refusal, MD5 and size validation, rename after verify.

R2 RUN ID
- Drawn once per run: 16 bytes from an injectable random_source (default os.urandom); id = dblp-run-<32 lowercase hex>. Record carries run_id and run_id_scheme random-128bit-hex-v1; started_at and finished_at stay separate. Same ID in record, result filename acquisition-result-<id>.json and stdout line. Exclusive-create kept. Documented as local to the downloader, not a core contract.

TEST CHANGES
- test_acquire_dblp.py: FakeResponse serves only through read(n), never returns more than n, records requested sizes; assert_clamped helper; overshoot-as-success assertions removed (oversize gzip, cumulative cap); HEAD-with-body test replaced by "HEAD is never read"; new tests for declared-length-equals-allowance, no-length body at cap not COMPLETE, .partial counting, partial beyond allowance not accounted, over-returning read clamped and failed, three frozen-clock runs with different IDs and no timestamp, injected random source determinism, same ID in record/filename/stdout; test_the_real_transport_module_is_never_loaded_by_refusals made robust with mock.patch.dict(sys.modules); typing removed from the transport import pin.
- test_transport_reads.py (new): all tests run with a guard patching socket.socket, socket.create_connection, socket.getaddrinfo and ssl.SSLContext.wrap_socket to raise. Wrapper tests (bounded sizes, 65536 cap, invalid sizes, HEAD, end of body, OversizedRead, IncompleteRead.partial, close); transport tests with HTTPSConnection and ssl.create_default_context mocked (one verified connection to host:443; refused methods/hosts/paths open none); end-to-end tests driving Acquisition through the real HttpsResponse over scripted mock responses.
- test_cli_and_offline.py static guards unchanged; the new module imports no network module directly.

COMMANDS RUN (verbatim, from repo root)
1. python3 -B -m unittest discover -s datasets/tests -p test_acquire_dblp.py -> 67 OK
2. ... -p test_transport_reads.py -> 18 OK
3. ... -p test_cli_and_offline.py -> 27 OK
4. DISCLOSED FAILED FIRST FULL RUN (not the final snapshot): python3 -B -m unittest discover -s datasets/tests -> exit 1, 355 tests, 1 failure in test_the_real_transport_module_is_never_loaded_by_refusals (new module imports the transport during discovery). Only that test was fixed.
5. FINAL: hashes taken before and after (find datasets/scripts datasets/tests -type f | sort; datasets/dataset-manifest.yaml; datasets/schemas/*.md; datasets/README.md | xargs sha256sum); python3 -B -m unittest discover -s datasets/tests with stdout and stderr captured separately -> exit 0; before/after hash lists identical; stdout empty; stderr: dots, "Ran 355 tests in 28.383s", "OK".
   Note: the exit status 0 and the empty stdout are the owner's observations; the stdout/stderr files themselves are archived as 09 and 10.

VALIDATION: datasets/cache and datasets/acquisition-orders absent; no __pycache__ (-B used).
ASSUMPTIONS: fakes/mocks follow the http.client contract. http.client read(amt) with a known Content-Length can end a truncated body with an empty read instead of raising; the downloader catches that by comparing received with declared and expected length (INCOMPLETE_BODY).
RISKS: no-probe rule fails a no-Content-Length body at exactly its cap (by design); stdout-ID test uses the default random source (consistency, not a fixed value); real http.client behaviour verified only via mocks, never live.
REMAINING ACQUISITION PREREQUISITES (unchanged): route BLOCKED/CODE_PRESENT_NOT_AUTHORIZED with all readiness blockers; stage.authorized_limits 0/0 need a human; a human execution work-order record under datasets/acquisition-orders/ with valid authorization evidence; datasets/cache must stay free of any .part file. Nothing executed.
BLOCKED-ON OWNER: none
NEXT GATE: code-reviewer re-review of the R1 and R2 repair.
```
