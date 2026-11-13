# Record 747: SD-14 development selection (EV §10) and L3 content scan (EV §13), orchestrator runs under human order 728

Authority: human order 728, SD-14 (record 609 §2; docs/agents.md `3b04942a…`), resume plan record 743 steps 2 and 3. Everything below is label-free. No return file, gold-directory file or package ZIP was opened. The tools and their outputs live in `docs/agent-runs/phase-05/phase-5a/pool/`, which is never staged. This record holds counts, digests and paths only.

## Start state (record 743 step 1)

- `git log --oneline -6`: HEAD `32b660f` (C4), then `c2ee023` (C3), `9f63bc9` (C2), `b72fb18` (C1), `6b9f5c9`, `4aec975`.
- `git status --porcelain -- modules/core modules/hadoop modules/entity-resolution prompts tests`: empty.
- `sha256sum docs/agents.md`: `3b04942a865ecefe14a80d2c0aa8328b39446ec6de23ef45d0d6f4ab831dbec9`.
- EV `514c0e01…`, MS `447f264a…`, LA `a7f31b03…`, RR `d537eacd…`: all recomputed and equal.

## Tools (pool/, SHA-256)

| File | SHA-256 | Role |
|---|---|---|
| `select_development_set.py` | `66c1c4ce1e8a2a3dc785d2c9111aa7c4d9d3191e33878890f10c7d5318513176` | EV §10 items 1 to 5 |
| `select_development_controls.py` | `c6b6a8ff84b5cd98ffab6869df1df49f231113e2d57eeb876ae82beb47b1ab48` (rev 2; rev 1 `0ca89a4c…`) | EV §10 item 6 (6a, 6b), synthetic only; rev 2 records its own and the tool's SHA-256 (review 746 F2) |
| `l3_content_scan.py` | `33d84e5a4aad5f2dd1413ff79e74c0c358e8df404dab17e3d089cb64178b1fda` (rev 2; rev 1 `9788d39a…` in `pool/superseded/`) | EV §13 L3 |
| `l3_controls.py` | `6c587f68e8b18ca00a4a429aa922d3864b607d18c2a875c20c2549a83f7cab8f` (rev 2; rev 1 `d90e2336…`) | L3 controls C1 to C5, in memory and scratch only |
| `build_blind_package_b2.py` (imported, unchanged) | `1a4780621621030a2636dcbb6fb3f07c1ce8af144466aebca49f197961332e8b` | the reviewed loaders of records 545/550 |

**Deviation, stated for review (record 745 item 1).** EV §10 item 1 says the 176's K and P come "from the package manifests and the base run". The package manifest sits inside the ZIP in the gold directory, so the tool does not open it. Instead it recomputes the 176's K from base run B and requires that the key-line digest equals EV §1.1 `0a29a47b…`, which is the manifest's `keyMembershipSha256`.

## Run log

| # | UTC | Command (python3 -I -B) | Exit | Result |
|---|---|---|---|---|
| 1 | 2026-11-12 | `select_development_controls.py <scratch>/devsel-controls-r1` | 1 | 6a held. 6b failed on the `a-vs176` case only. The cause is a harness defect: the synthetic base held the planted pair and the real vs176[0] row under one candidate ID, so a flag map keyed by ID was overwritten. No tool change. Only the scratch directory was written. |
| 2 | 2026-11-12 | `select_development_controls.py <scratch>/devsel-controls-r2`, after leaving vs176[0] out of the synthetic base | 0 | all controls hold (below) |
| 3 | 2026-11-12T23:50:54Z | `select_development_set.py pool/blind-package-b2-01.config.json` | 0 | WRITTEN (below). Run once. |
| 4 | 2026-11-12 | `l3_content_scan.py 32b660f… pool/l3-scan-c4-32b660f.json` | 0 | PASS on the C4 tree (below) |
| 5 | 2026-11-12 | `l3_controls.py` (rev 1) | 0 | all controls hold; superseded after review 746 |
| 6 | 2026-11-12 | `l3_controls.py` (rev 2) `<scratch>/l3-controls-r2` | 0 | all controls hold (below) |
| 7 | 2026-11-12 | `select_development_controls.py` (rev 2) `<scratch>/devsel-controls-r3` | 0 | all controls hold; records tool `66c1c4ce…` and harness `c6b6a8ff…` |
| 8 | 2026-11-12 | `l3_content_scan.py` (rev 2) `32b660f… pool/l3-scan-r2-c4-32b660f.json` | 0 | PASS; counts and every hit path identical to run 4 |

Stored outputs in pool/ (rev-1 outputs moved to `pool/superseded/`): `select-development-controls-run3.out.json`, `l3-controls-run2.out.json`, `l3-scan-r2-c4-32b660f.json`, `select-development-real-run1.out.json`, `development-b2-01-selection-report.json` (`1261ba3fa4c42335b9898480b509890f8a3a518589c18ee81d0c68ac2421b5db`), `development-b2-01.membership.txt`, `development-b2-01.membership.sha256`.

## Development selection (run 3)

Inputs verified:
- membership digests 24 `3f1e11fa…49a4` and 176 `6f5902db…0c93` (EV §1.1);
- the 176's recomputed key-line digest `0a29a47b…fd00` (EV §1.1);
- base run B `run-5ab2…3d0a`, completion `8fed90fe…`;
- the 4e run `run-4e…0d0a`, completion `ba8f3767…`;
- builder `1a478062…`.

The 24's K, P and records equal the builder's `heldout_set`. Record 550's builder exclusion counts were reproduced before any write: HELD_OUT_DUPLICATE was WORK 2 and MENTION 8, and HELD_OUT_RECORD_OVERLAP was WORK 2 and MENTION 315.

| | WORK | MENTION |
|---|---|---|
| Base published | 140 | 2,207 |
| (a) meets | 44 | 132 |
| (b) meets | 55 | 258 |
| (c) meets | 127 | 2,117 |
| (d) meets | 4 | 323 |
| First match a / b / c / d | 44 / 11 / 72 / 0 | 132 / 126 / 1,859 / 0 |
| Excluded | 127 | 2,117 |
| Remaining after (a)–(d) | 13 | 90 |
| **Selected (N rule, cap 150)** | **13** | **90** |

The first-match counts equal record 570's measurement. (d) is a subset of (b) ∪ (c), as record 570 said.

**Ten zero-intersection counts** (candidateId, K, P, DBLP key, OpenAlex work ID; each against the 24 and the 176): **all 0**.

**Development membership:** 103 IDs, SHA-256 `463b2fbc941ca5d00bce9a7b96d4553dac7090c40517b880161f859343e2db12`.

## Negative controls (runs 2 and 7; run 7 repeats run 2's results with the hash binding)

- **6a.** `control_step3_step4` on a planted list with all ten overlaps gives every count = 1 and REFUSED. Each overlap planted alone refuses, with exactly its own count non-zero. A clean list gives WOULD_WRITE. The pool/ listing was unchanged.
- **6b.** `run_selection` on a synthetic base with ten planted pairs. Each pair is flagged by exactly its expected reasons: a-vs24 {a}, a-vs176 {a}, b-K-vs24 {b, d}, b-K-vs176 {b}, b-P-vs24 {b}, b-P-vs176 {b}, c-dblp-vs24 {c, d}, c-dblp-vs176 {c}, c-oa-vs24 {c, d}, c-oa-vs176 {c}.
  - All ten counts are 0.
  - No planted or protected ID is in the written membership.
  - The cap held: 160 clean WORK gave 150.
  - Outputs were written to the scratch directory only, and the pool/ listing was unchanged.

## L3 content scan of the C4 tree (runs 4 and 8)

- Tree `e3551abd806f037687a5fc8ae75c3a38b7e0cc35` (commit `32b660f`): 10,362 blobs.
- Protected values: 200 candidate IDs, 242 mention IDs, 237 work IDs, 64 DBLP keys and 173 OpenAlex work IDs.

| Path class | Files with a hit | Refuses the freeze |
|---|---|---|
| prompts | 0 | yes |
| policy | 0 | yes |
| fixtures (development and synthetic) | 0 | yes |
| testResources | 43 | no |
| other | 887 | no |

The development membership holds 0 hits of every type. **Decision: PASS.**

### Hits listed by path, for the human (EV §13: "listed by path, not by value, for the human to decide")

**testResources (43):**
- `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl`, `datasets/samples/dblp-real/dblp-real-sample.meta.json` and `datasets/samples/dblp-real/dblp-real-sample.xml`: the dataset samples the 4e and b2 runs were built from;
- 29 files under `modules/spark/src/test/resources/graph-export/**`, and `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderSpec.scala`;
- `tests/adversarial/hadoop/expected/candidate-demo-a.expected.json` and `candidate-demo-b.expected.json`, five files under `tests/adversarial/hadoop/src/test/resources/expected/`, `tests/adversarial/hadoop/src/test/scala/.../DblpTrackedInputsAdversarialSpec.scala` and `tests/adversarial/hadoop/tools/expected_graph_export.py`;
- `tests/contracts/tools/gen_source_assertion_vectors.py`.

These are Phase 3 and 4 sample fixtures and expected outputs over the same DBLP and OpenAlex samples, predating the 200's selection.

**other (887):**
- 880 under `docs/agent-runs/phase-03..04/**`: archived runs and evidence, mostly the tracked 4e demo runs, which hold the 24's own rows;
- `datasets/sampling-policy/` (3 files) and `datasets/schemas/` (`openalex.md`, `orcid.md`);
- `docs/phase-04-hadoop-report.md`;
- `modules/core/src/main/scala/scholarchain/domain/OpenAlexEntityId.scala`: one OpenAlex work ID, in a doc-comment example URL on line 11. It is production source, but a comment, and it predates the selection (commit `f4771b2`).

None is a prompt, policy, or development or synthetic fixture. The human decides whether any listed path needs action. The scan reruns on the freeze commit's tree (record 751).

## Revision after review 746 (REQUEST_CHANGES: F1, F2 MEDIUM; F3 to F5 LOW)

- F1: `path_class` now classes any blob outside docs/ whose content holds `SYN-` as a synthetic fixture (refusing).
- F2: both harnesses print the SHA-256 of themselves and of the tool they import; reruns 6 and 7.
- F3: the broad `fixture` path word is dropped; earlier-phase fixtures without `SYN-` content fall to testResources or other and are listed for the human.
- F4: `docs/agent-runs/phase-05/phase-5a/pool/**` and any path with a `development` or `synthetic` component, docs/ included, are refusing.
- F5: the scan is factored into `scan(entries, dev_bytes, ids)` and `guard_output`; controls C3 to C5 drive it in memory, and `main` end to end with git and the loaders replaced: exit 4 on a refusing hit, exit 0 on a clean tree, exit 3 with nothing written when a protected value would reach the output through a path; the real pool/ listing unchanged.
- I-1: one compressed tracked blob exists, `docs/agent-runs/phase-02/phase-2b/repair-02/ok-c-provenance/ok-c.jar` (Phase 2 build-provenance test jar, predating every dataset). Lowercase, percent-encoded or escaped forms are residuals for the human.
- I-2: the selection tool is not changed (its real run is bound by `66c1c4ce…`); its written report was checked to hold no identifier.
- I-5: the per-type field is renamed `perFileDistinctValueHitsSummedByClassAndType`.

## Review

code-reviewer: order 745, report 746 (REQUEST_CHANGES); re-review order 750, report 751.
