# code-reviewer repair report (Phase 3D, R1/R2): APPROVE

Archived by the orchestrator. Read-only reviewer output (Read/Grep/Glob; ran no commands, relied on the orchestrator's archived evidence). Not a human acceptance record. The earlier review `02-code-reviewer-report-01-approve.md` stays as issued; it did not catch R1.

```text
STATUS: COMPLETE
OWNER: code-reviewer (read-only)
VERDICT: APPROVE. Two LOW findings, none blocking.

VERIFIED IN CODE
R1 (checks 1-4), acquire_dblp.py:631-667 read_body:
- Before every read: room = min(cap - received, budget.room()), requests min(room, 65536). At room <= 0 no read; breaks only if Content-Length was declared and received == declared, otherwise OBJECT_CAP_REACHED or CUMULATIVE_CAP_REACHED with .part kept. A longer chunk is clamped to the requested size before counting. IncompleteRead.partial and OversizedRead.partial are clamped, counted, written to the sink, raised as TRANSPORT_ERROR_MID_BODY. Received bytes cannot exceed the object or cumulative cap in the entry count, budget count or .part file.
- Drains (607-612, 582, 586) use the same read_body with a 4096 limit and are budget-counted; _length is unset during a drain so they cannot take the framed-end path.
- HEAD: acquire_dblp.py:671 no read; dblp_http_transport.py:62 returns b"" without an underlying read.
- Wrapper dblp_http_transport.py:52-68: positive plain int only (bool/float refused), cap 65536, exact size passed to the underlying read, longer return raises OversizedRead carrying the first size bytes.
- COMPLETE: get() (718-736) checks received vs declared length, vs expected size, MD5 and sidecar MD5 before rename. No Content-Length at exactly the cap is never complete (conservative, documented). Short body -> INCOMPLETE_BODY; an empty read at a short body cannot become COMPLETE.
- Boundary: cap attributed to the object when object_room <= cumulative room, else cumulative; framed end exactly at either cap accepted; sidecars cap-checked through the same path.
Check 5: unchanged (4 HEAD / 4 GET ceilings, host, path regex, HTTPS verification, identity encoding, no redirects/retry/resume, "xb" .part open, preflight .part refusal, final-exists check, partial evidence kept).
R2 (check 6), acquire_dblp.py:754-757, 786-787, 813, stdout 920: one ID per run, "dblp-run-" + 16 random bytes hex, length validated, held in self.run_id, no timestamp component; same ID in record, filename and stdout; exclusive "x" create and suffix loop kept; frozen-clock test test_acquire_dblp.py:921-942.
Check 7: test_transport_reads.py exercises the real HttpsResponse and HttpsTransport with scripted mock responses and patched HTTPSConnection and ssl.create_default_context; NoNetwork patches socket.socket, create_connection, getaddrinfo and SSLContext.wrap_socket to raise, applied in setUp to every class; assertions check recorded read_calls, buffer position and .part contents (not tautological; test at :223 shows surplus bytes never requested even with Content-Length); overshoot-as-success assertions gone; the sys.modules fix (test_acquire_dblp.py:239-249) is sound; static guards in test_cli_and_offline.py (104-123) remain consistent.
Check 8: no authorization or readiness change visible; no test constructs a real transport.

FINDINGS (LOW, non-blocking)
1. test_acquire_dblp.py:934-935 asserts "2031" and "20310101" are absent from a random 32-hex run_id. "2031" occurs by chance with probability ~0.04% per ID, so the test is very slightly flaky. Suggested fix: assert against the "T...Z" timestamp pattern only, as line 942 does. Owner: dataset-engineer.
2. (Out of scope, previously accepted class.) acquire_dblp.py:755-756 raises AcquisitionError from run() outside the try block if an injected random_source returns something other than 16 bytes. Default os.urandom is fine. Owner: dataset-engineer.

ASSUMPTIONS: pass counts and hashes are the orchestrator's observations, not verified by the reviewer; wording-only schema documents not read in depth.
RISKS: a response without Content-Length that arrives at exactly the cap is reported OBJECT_CAP_REACHED, not COMPLETE; with a real server using chunked encoding the gzip fetch would fail safe.
MANUAL ACTION REQUIRED: none
NEXT GATE: orchestrator stores this report; execution authorization unchanged.
```

## Orchestrator disposition

Both findings are low and non-blocking; neither is a verified blocker, so neither was routed under this order. Finding 1 is a rare spurious test failure risk (about 1 in 2,300 runs by the reviewer's estimate); carried forward. Not a human acceptance record.
