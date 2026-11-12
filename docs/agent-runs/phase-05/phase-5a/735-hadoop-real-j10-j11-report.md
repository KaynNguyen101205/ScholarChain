# Record 735: hadoop-engineer 5A-HE-REAL (order 733): COMPLETE. Real local J10 → queue → J11, both cohorts SUCCEEDED

Stored by the orchestrator. Authority: human order 728.

Runs were local only, in an empty network namespace, with no AWS, acquisition or external LLM. No source change. Outputs are under `modules/hadoop/target/5a/real-728/` (git-ignored).

## What the orchestrator checked independently

- **Hashes (sha256 prefix):**

  | Run | File | sha256 |
  |---|---|---|
  | b2 J10 `run-5a72800000000000000000000000b2a0` | Dc | 40dffd58 |
  | | run-outcome | 44e52753 |
  | | part-r-00000 | 9ca0c00e |
  | | part-r-00001 | 4a5b4e6c |
  | 4e J10 `run-5a728000000000000000000000004ea0` | Dc | 3083354e |
  | | run-outcome | 0159c215 |
  | | part-r-00000 | 48375f18 |
  | | part-r-00001 | 0b4623c1 |
  | b2 queue `…b2b0` | completion | 46ef86ad |
  | 4e queue `…4eb0` | completion | 77ca99cc |
  | b2 J11 `…b2c0` | completion | b59349f3 |
  | 4e J11 `…4ec0` | completion | 3a1c6fee |

- **Recount by kind and outcome**, read directly from the decision part files:

  | Cohort | Kind | ACCEPTED | REJECTED | UNRESOLVED | CONFLICT |
  |---|---|---|---|---|---|
  | b2 (2,347 lines) | MENTION_MENTION | 330 | 1286 | 579 | 12 |
  | b2 | WORK_WORK | 62 | 67 | 3 | 8 |
  | 4e (24 lines) | MENTION_MENTION | 15 | 0 | 4 | 0 |
  | 4e | WORK_WORK | 4 | 0 | 0 | 1 |

  These match the owner's totals.
- **Tracked tree:** `git status` for modules, prompts, tests, build.sbt and project is clean.

## Results (owner-reported; gates observed by the owner)

| | b2 | 4e |
|---|---|---|
| Candidates / decisions | 2,347 / 2,347 | 24 / 24 |
| J10 outcomes A / R / U / C | 392 / 1,353 / 582 / 20 | 19 / 0 / 4 / 1 |
| matchPath EXACT_ID / DET_BIB / PROB / LLM | 469 / 118 / 1,230 / 530 | 6 / 14 / 0 / 4 |
| LLM band (offline stub, all UNRESOLVED) | 530 | 4 |
| DECISION_NOT_PRODUCED | 0 | 0 |
| J10 invariants | 14 / 14 ok | 14 / 14 ok |
| Queue items (EVIDENCE_INSUFFICIENT / IDENTIFIER_CONFLICT / NAME_NOT_COMPARABLE) | 602 (582 / 20 / 0) | 5 (4 / 1 / 0) |
| **(a) J11 researchers** | **113** | **12** |
| J11 memberships / authorships | 20,475 / 20,475 | 44 / 44 |
| Researcher cluster sizes | 84×2, 17×3, 5×4, 1 each of 5, 8, 9, 10, 13, 25, 27 | 12×2 |
| **(b) mention-pair edges (ACCEPTED MENTION_MENTION)** | **330** | **15** |
| **(c) unresolved / conflicting mentions (MENTION_MENTION)** | **579 / 12** | **4 / 0** |
| (c′) the same at **mention** level: J11 mention classes, from the Spark reader in record 744 | 605 unresolved / 102 conflict | 14 / 0 |
| evidenceClass | REAL_SAMPLE_DERIVED | REAL_SAMPLE_DERIVED |

**Gates:**
- input gates ACCEPTED;
- `openDecisionRun` binds 3 of 3;
- `openQueue` 2 of 2;
- `openResolution` 2 of 2.

**Determinism:** a b2 J10 replay, `…b2a1` with reducers 1, has an equal normalized line multiset (f5cd2bcf…), with 0 differing lines.

**Pins:**
- MS 447f264a in J10 Production;
- RR d537eacd in J11 Production;
- LA a7f31b03;
- the offline stub.

**Unit note (record 744):** row (c) counts J10 *pair decisions* (MENTION_MENTION pairs that are UNRESOLVED or CONFLICT). Row (c′) counts *mentions*, using J11's mention classes.

## Disclosed deviation

- **Base commit.** HEAD had moved to `c2ee0230` (the SD-14 docs-only commit). The owner asserted no change from 9f63bc91 under modules, build.sbt, project, prompts, tests and .scalafmt.conf. The runs record baseCommit `c2ee0230`.
- **J10 configuration.** J10 read its configuration from the test resource `decision/decision-local-profile-v1.conf` (the reviewed local profile). The freeze manifest must record this.

## Risks (owner)

- **4e binding** relies on the git-ignored upstream copies under `modules/hadoop/target/4e/demo` staying in place.
- **b2 cluster size:** the largest cluster has 27 members, against the OC-1 limit of 1024. OC-1 asks for this limit to be re-justified from this histogram.
- **Retention:** about 600 MB of b2 record content now sits in real-728 (git-ignored). Retention is the human's decision.
- **Run time:** the owner's freshness scan over the 120 GB target tree took about 37 minutes.
