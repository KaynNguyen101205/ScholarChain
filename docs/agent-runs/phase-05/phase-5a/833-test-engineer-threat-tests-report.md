# Record 833: test-engineer 5A-TE-RX3 (order 812): COMPLETE. R-X3 adversarial threat tests (25 new, all pass)

Stored by the orchestrator. The report is condensed here. The orchestrator checked the three file hashes itself. No production file was edited, nothing was committed, and every fixture is synthetic: `SYN-*` text, and invented OpenAlex and ORCID ranges with valid grammar. No forbidden path was opened.

## Files

| File | Status | SHA-256 |
|---|---|---|
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/ThreatPoisonedRecordAdversarialSpec.scala` (10 tests) | new | `97de25f9aca1ad779da9dc39e493e9f71730f7eaf2e5bf11f871bed47e0290a7` |
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/ThreatFabricationAdversarialSpec.scala` (15 tests) | new | `d7acfd13c311b2fbedfef9727b928a0ee241002bf090399c4c60e6546450374b` |
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | modified, +4/−1 (registers the two suites) | `5780f5045728b7000e2df368b4f5a33cf29e697cb712c08d7b949f68e029feaa` |

The existing `build.sbt` wiring adds this folder to the `hadoop` Test configuration (Scala 3). `core212` and Spark are not touched.

## Controls pinned (R-X3 items)

**Poisoned record.** The test runs the real chain J01 → J02 → J03/J04 → J05–J07 on synthetic data, then calls `MatchScoringV1.decide` under the offline stub.

| Control | Result |
|---|---|
| J03: fabricated ORCID, DOI and OpenAlex IDs | Counted as `NOT_NORMALIZED_*`, never observed. |
| J04: a same-snapshot DOI duplicate | Gives `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`. |
| J04: two ORCIDs on one mention | Gives `MULTIPLE_VALUES_ON_SUBJECT`. |
| A poisoned DOI-only copy | `X-W-DOI-SHARED-UNCORROBORATED` CONFLICT. |
| A side conflict | `X-W-DOI-SHARED-SIDE-CONFLICT` CONFLICT. None is routed to the LLM. |

**Fabrication.** These tests call the core APIs directly.

| Control | Result |
|---|---|
| Bad ORCID check character, DOIs without DOI shape, OpenAlex IDs of the wrong kind | Never normalize. |
| Forged J03 observations and J04 conflicts | Refused. |
| An LLM output with an extra identifier member | `MEMBER_SET`. |
| An LLM output with a changed echo (left, right, candidate, swap, case, whitespace) | `ID_ECHO_MISMATCH`. |
| An LLM output with an identifier in `reasons` | `REASONS`. |
| A graph edge that is a self pair, a reversed undirected pair, or carries a non-recomputing edge ID | Refused. |

## Residuals pinned as current behaviour (human decision: accept, or route)

| ID | Residual | Route if not accepted |
|---|---|---|
| R1 | A cross-source poisoned record that copies the DOI and the bibliography is ACCEPTED (`X-W-DOI-SHARED`, `EXACT_ID`), and J04 cannot flag it, because no J04 conflict spans two sources (D07 §9). | entity-resolution-engineer, domain-engineer |
| R2 | Bylines of a poisoned or conflicted work still merge at mention level by `D-M-SAME-WORK-SLOT-NAME`, because mention features do not see work-level conflicts (match-scoring-v1 §10 item 6). | entity-resolution-engineer, domain-engineer |
| R3 | Denial of service: one same-snapshot duplicate DOI turns every work pair of the legitimate record into CONFLICT. | entity-resolution-engineer |
| R4 | `GraphEdge` does not tie its evidence to its endpoints or window. Nonexistent or unrelated evidence IDs, and an all-zero `sev1` digest, pass shape checks. An existence check would belong in the graph export or Spark jobs. | spark-engineer or hadoop-engineer |

Not tested:
- a live-LLM ACCEPT held as UNRESOLVED, because that path is package-private;
- real-data poisoning;
- Spark-built edges.

## Gate (owner's runs; offline wrapper, JDK 17)

| Run | Result |
|---|---|
| `hadoop/Test/scalafmtCheck` plus the two new specs and `HadoopTestWiringSpec` | 33 of 33 passed, exit 0 |
| Full `hadoop/test` | exit 1: 2400 run, 2396 passed, **4 failed**, 2 canceled, 3579 s |

The 4 failures were in pre-existing, untouched suites and were timing or load related. Each passed when re-run on its own: 36 of 36, exit 0.

| Suite and test | Failure |
|---|---|
| `IdentifierDeterminismSpec`, test C2 | empty output |
| `ResolutionGateFifoSpec`, control test | SIGTERM exit 143 |
| `IdentifierDeterminismAdversarialSpec`, test C2 | 120 s deadline exceeded |
| `DblpOutcomeAdversarialSpec`, deadline test | `TimedOutKillUnconfirmed` |

About six other java/sbt processes were running on the host at the time, from other worktrees. These are the same J03 timing tests that failed under load in order 768. The orchestrator's full `sbt check`, run alone, is the gate of record.

**Next gate:** the orchestrator's full `sbt check`, then code-reviewer.
