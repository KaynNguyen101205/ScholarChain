# Record 593: test-engineer 5A-TE-B2-RETARGET: independent tests of the issued and executed b2 (order 587)

Stored by the orchestrator.

## Orchestrator verification (observed)

- `tests/datasets/test_venue_year_b2_package_independent.py` 93202e39… → **44b07cef…**. The other four `tests/datasets` files are unchanged.
- `python3 -B -m unittest discover -s tests/datasets`: Ran 134, FAILED (failures=34), 0 skipped, 0 errors.
- The sorted FAIL list hash 9d7ebe47… is identical before and after, so these are the 34 documented record 330 probes. No `__pycache__`.
- Owner-reported, not re-run by the orchestrator in this record: `datasets/tests` Ran 1,735, OK, "inventory matches". The orchestrator's earlier run in record 563 also passed, and this order changed nothing under `datasets/`.

## Owner's report (summary)

**The 6 DRAFT-state self-skips are replaced (b2 module: 27 tests, OK) by:**
- the tracked order O' 89c29d24… ISSUED with pin CONFIRMED;
- the manifest 4d93daff…, with the b2 entry EXECUTED/CONSUMED checked field by field: credits, GET counts, plan, summary, batch record, minimized, provenance and membership digests, and records 520, 522 and 528 by sha256;
- the validator: STRUCTURAL PASS, exit 3, b2 NOT_EXECUTABLE (CONSUMED);
- recovery of O = 0036c648… three independent ways, plus a byte-exact replay of the full manifest chain. Hunks apply only on an exact match.
- "b2 never runs again":
  - `gate()` and `main()` refuse both stages before any network use;
  - five single-edit rollbacks are each refused before transport;
  - a live-seam control on a synthetic issued b2 does reach the transport.

**Bite tests:** in-memory mutations of the order, the entry (16 single-value edits plus line counts), the validator state and the recovery inputs.

**Historical DRAFT checks** are kept, read from `git show a57de70e…`. One obsolete assertion was deleted, with its reason.

**Residual risks (owner):**
- The b2 cache bytes are not re-checked by these tests; record 554 covers them.
- A reviewed rollback to M' would leave the Stage F refusal resting on the ignored stage-f files (untested).
- The whole-file pins will fail on legitimate later changes, by design.

**Process:** no denial, no sbt, no network. Nothing under the gold directory, `pool/` or `datasets/cache` was read. The one temporary directory was created and removed under `tests/datasets/` by the same script.

**Next:** code-reviewer review of the retargeted file (order 594). Record 563's inventory is refreshed for the new hash.
