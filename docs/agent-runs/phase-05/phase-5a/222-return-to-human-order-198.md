# Record 222: return to the human for order 198 (independent results per lane)

Assembled by the orchestrator. Nothing pushed. Stage F, the finalizer, AWS and Hadoop downstream processing not run.

## 1. Commits and restart (record 202)

C1 `c31f9bc3a4c0ca750f055056bc73a635d3842f58` (75 paths) and C2 `4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3` (12 paths, incl. the ratified frozen-contract sentence, record 201) on `main`; allowlists, parents and committed blobs verified; session restarted; after restart HEAD = C2, tracked tree clean, validators 18 agents / 0 findings and 653 rows / 2406 pass / 0 fail.

## 2. Obligation 3 replay (record 207)

Replayed at `4255f3b2…` (C1/C2 change no `modules`, `build.sbt`, `project` vs 62fb992; gate check-197 reused). H5(a): 35/38 files byte-identical, 6/6 published parts and 7/7 job completions identical; 3 run-level files differ only in baseCommit, timestamps, tree statement and framework counters. H5(b): source-v2, identifier-v2, candidate-v2 SUCCEEDED, labels `blocking-key-v2`/`candidate-features-v2`, 24 candidates. H6: 0 cross-source WV, 0 cross-source RA, 0 added pairs. Matches record 89 §7 expectations exactly. Closing obligation 3 is the human's decision.

## 3. Obligation 4 — draft readiness

- **Policy:** `researcher-resolution-v1` sha256 `6c2b4d99a83d607d55534ee366e3480b42238885aa190e377c70f2deba060530`, 646 lines, **DRAFT**, untracked. A14 (record 209) closes order 198 §1: T-12 authorship integrity for every class (F-5), T-13 review items (O4), completion read before any blocking read (O1; probe 4, record 205), hash and counter forms (O2/F-1..F-3), out-of-enum matchPath (F-4), Q-A (no global md2 reservation; dedicated `MatchDecisionV2Id`), Q-B (producer/decoder split; self-pairs rejected → X-7).
- **Review:** code-reviewer APPROVE of the A14 delta (record 215) and of the refreshed reference (record 221).
- **Tests:** reference tool `b5a7290c…`, vectors `94edf7e9…`; orchestrator-observed selftest `TOTAL 2778 checks: 2778 passed, 0 failed; 0 findings`, `--check` matches; 371 SYNTHETIC vectors; six negative controls bite (record 219).
- **Remaining limitations / open questions for acceptance:**
  - **Domain reconciliation (record 216) — blocks contract implementation (D2), not the policy text's internal consistency:** F-1 no `matchPath` value for emitted AuthorMention→Researcher decisions (also record 221 finding 1); F-2 per-kind codec structure vs X-3/X-5 listings; F-8 authorship lines, emitted decisions and review items not hash-bound by any completion; F-11 a rawName can make a `researcher-v1` row unwritable with no refusal; F-3..F-7, F-9, F-10, F-12..F-14 smaller.
  - Record 215: O1 `authorship-v1` `confidence` neither pinned nor checked; O2 Spark `md2:` reader classification would refuse works with an `md2` venue namespace; O5 the completion-read check is defined and demonstrated by probe only — the repository codec/gate and its subprocess FIFO test remain to be built; O3, O4, O6 wording.
  - Record 219 F-6: T-13 depends on a `review-queue-item-v1` ID function not yet defined (item IDs and T-13 vectors will change).
  - Platform evidence JDK 17 on WSL2 only; PA-5/PA-6 unprobed; a concurrent swap can still block a run (external timeout only).
- **Recommendation:** one entity-resolution pass (A15) for record 216 F-1, F-2, F-8, F-11 and record 215 O1/O2 (and F-6's ID-function semantics) before acceptance or before any D1-D8 implementation order; the human may instead accept now and carry them to a successor label.
- No real count; no decision or resolution run exists.

## 4. A2 Stage R (records 206, 213, 217, 218)

Issuance record 206 (H `f9ce9903…`); issuance applied (O `3ab7b949…`, M `2fe85759…`) and reviewed APPROVE; all 13 pins verified before execution. **Stage R executed once:** `python3 -I -B datasets/scripts/capture_openalex_venue_year.py --stage-r --execute`, exit 1, stopped at R1 (`/sources?search=design automation conference&per_page=50`) with PROTOCOL_ERROR after HTTP 200 headers and 0 body bytes; `stage-r-report.json` `8007143d…`; no candidates, no counts; capture credits 0, but the response headers stated 10 credits used (990 remaining) — billed. Exception type not recorded (record 157 NIT 1 gap); offline check excludes plain chunked framing. Batch consumed; evidence preserved in the git-ignored batch directory and `218-stage-r-evidence/`. No retry made or authorized.

## 5. Uncommitted (human decision)

Issuance files (order, manifest, LICENSES) with record 206 (must stay unedited and be committed together); records 200, 204-222 and their evidence directories; the obligation-4 package. Proof copies kept in place (record 200).
