# 4G-A1-R1: dataset-engineer repair report (summary, recorded by the orchestrator)

**Order:** `05`. **Status:** COMPLETE. There was no network, no `--execute`, and no `datasets/cache` access: `datasets/cache/crossref/` still does not exist.

## The repairs

**F1:**
- A body-less outcome always has null body hash and length, while the bytes received stay counted (`bodyBytesCounted` and the cumulative total).
- An interrupt in `response.close()` writes the outcome first, then stops the run as INTERRUPTED.
- The finalizer handles a missing, empty or truncated batch record: the run is INTERRUPTED and the log is the authority, with `batch_record_state` and `log_stop_reason` recorded in meta.

**F2:** before every read, the socket timeout is set to min(30 s, the remaining deadline). Reads use `read1`, at most one receive per call.

**F3:** the spacing clock is read after the start-line fsync, immediately before `transport.request`.

**F4:** a JSON 404 body is checked for forbidden keys. A hit is FORBIDDEN_KEY and the body is not stored. `--finalize` re-checks stored 404 bodies.

**F5:** a test pins `HttpsTransport.request` against a mocked connection:
- host `api.crossref.org`, port 443, certificate checks on;
- `settimeout(30.0)`;
- the exact path and the exact five headers;
- a 301 returned and not followed;
- the connection closed on every error.

The policy JSON now states the F2 and F4 rules. Its hash changed, so the order and the manifest entry were updated, and no other policy value changed.

## Files

| File | SHA-256 |
|---|---|
| `capture_crossref_cohort.py` | `28b848f1d02c1d4dc9aca4c833ae4611cc685f6a229bdda741256ce83f19752d` |
| `crossref_cohort_transport.py` | `6feee7b0addc03b945b62851c7172a96031448d29ba2d8b40c39704f767b16ea` |
| `crossref-doi-cohort-v1.json` | `f5d0b0128c28f9554344e504edaed4b22fb876548280f5bd149a5f591f1a5a13` |
| `crossref-doi-cohort-2026-11-04.yaml` | `3b35881cf8ec93a8a98c15f1451b26805c2480bb7e9882769ebc8e983a097f59` |
| `dataset-manifest.yaml` | `67f57b26d81b7ac7e84752c6f4cc15afc1320752df09126e0bc52d36a8fcfa34` |
| `manifest-schema.md` | `fbf6a33b…e30` |
| `test_crossref_cohort.py` | `105a4aac…9c7` |
| New: `test_crossref_cohort_repairs.py` (21 tests) | `bfae4c55…512` |

`validate_manifest.py` (`ac435458…`) and `api_pilot_transport.py` (`8a57d3a8…`) are unchanged.

## Gates (`modules/hadoop/target/4g/a1-2`, copied to `gates/a1-2/`; the orchestrator re-read them)

| Gate | Result |
|---|---|
| Dataset suite | **exit 0**, "Ran 1188 tests … OK" (1167 + 21) |
| Validator | **exit 3**, structural PASS. The output is **byte-identical** to `gates/g0-start` |
| `--plan` | **exit 0**, cohort SHA-256 `98fda0e0…e673` |
| Hash bracket | 491 paths, identical, snapshot `94e1095b…bc36`, empty diff |

## Risks the agent flagged

- With TLS, one `read1` can still wait on more than one underlying receive inside the TLS layer.
- The F1 fsync tests and the F3 spacing test rely on `/proc/self/fd`, so they would be skipped on a system without it.
- No test touches a real socket.
