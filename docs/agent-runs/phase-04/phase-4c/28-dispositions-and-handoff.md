# Phase 4C: dispositions and handoff (orchestrator)

**Status.** **No human acceptance of 4C exists.** Nothing is staged, committed or pushed. J02 covers OpenAlex only (B3); Crossref, ORCID, J03 to J06 and J09 were not started. **Phase 4 is not complete.** G1 and G2 stay open, and D1 and D4 stay unresolved for their later consumers (B1).

**Authorization.** `00` (B1 to B3). Base `main` at `71ed4a3`.

## 1. What changed: 56 paths

The paths are listed in `raw-4c-delta-paths.txt`, with hashes in `raw-4c-delta.sha256`. All match the final snapshot.

| Owner | Paths |
|---|---|
| domain-engineer (`modules/core`, 18) | New: `SourceAssertions.scala`, `OpenAlexEntityId.scala`, 3 specs, 5 synthetic golden and vector files, `tools/gen_source_assertion_goldens.py`. Additive only (0 lines removed): `Ids.scala`, `StableIds.scala`, `Fixtures.scala`, `StableIdsSpec.scala`, `EnumSpec.scala`, `WireStrictSpec.scala`, `domain/README.md` |
| test-engineer (`tests/contracts`, 3) | New: `SourceAssertionContractSpec.scala`, `source-assertion-vectors.independent.json`, `tools/gen_source_assertion_vectors.py` |
| hadoop-engineer (`modules/hadoop`, 24) | New main files (8): `JsonLinesInputFormat`, `OpenAlexWorkAssembly`, `SourceBundle`, `SourceCounters`, `SourceNormalizeJob`, `SourcePipeline`, `SourcePublication`, `SourceRejectRecord`. New test files: 14. `PublicationGate.scala`: +86/−1, which is `openSource`, two refusals, and the `open()` guard. `JOBS.md`: +305/−0, the J02 section |
| test-engineer (`tests/adversarial/hadoop`, 11) | New: 8 specs and support files, `tools/expected_openalex_demo.py`, `expected/openalex-demo.expected.json`. `HadoopTestWiringSpec.scala`: list entries only |

**Unchanged by byte hash** (P1):
- `PipelineDriver`, `RejectRecord`, `DblpJobs`, `JobSupport` and `LocalPipelineRunner`;
- `DomainContracts` and `RecordContractSpec`, together with `PublicApiContractSpec` (ruling N1);
- every existing golden file;
- the build files.

No dependency and no configuration key was added.

## 2. How C2, C3 and C4 map to the contracts

The design is frozen in `08` §1 and `11`.

| Gap | Record, field | API |
|---|---|---|
| C2 | `source-identifier-assertion-v1`, subject WORK. Namespaces `openalex-work`, `doi`, `mag`, `pmid`, `pmcid`, `openalex-ids-other`. Paths `id`, `ids.<key>`, `doi` | `SourceIdentifierAssertion.create` and `derive`; `StableIds.sourceIdentifierAssertionId` (`sia1`); `SourceIdentifierNormalization` |
| C3 | `source-association-v1`. `MENTION_INSTITUTION`, `WORK_TOPIC`, `WORK_PRIMARY_TOPIC`. Exact `ScoreText` as a string. `sourceIndex` comes from the element path | `SourceAssociation.create` and `derive`; `StableIds.sourceAssociationId` (`sas1`); `openAlexInstitutionId` and `openAlexTopicId` (never derived from names) |
| C3, entities | `openalex-institution`, `ror` and `openalex-topic` assertions, on subject INSTITUTION or TOPIC, with a fallback subject only when the ID does not normalize | `OpenAlexEntityId` |
| C4 | `source-identifier-assertion-v1`, subject MENTION. Namespaces `openalex-author` and `orcid`, one assertion per source path | As C2 |

**Semantics:**
- Assertions are provider-asserted only, and `normalizedValue` is lexical.
- No ORCID or DOI becomes an identity, an anchor or a match, and no winner is chosen.
- Fixture IDs never become anchors, entities or associations.

## 3. Measured results

All gates ran through the offline wrapper on Java 17, hash-bracketed, with exit files.

| Gate or run | Result |
|---|---|
| `c1-check` (domain-engineer) | exit 0. core 1157, core212 1157 (was 1052) |
| `t1-contracts` (test-engineer) | exit 0. contractTests 583, including 42 new tests and 271 independent vectors, which agree with domain-engineer's goldens |
| `j1-focused`, `j1-check` (hadoop-engineer) | exit 0. 184 focused tests; hadoop 708 |
| `a1-adversarial` (test-engineer) | exit 0. 83 tests, no exposing failure |
| `final-check` (hadoop-engineer) | exit 0. hadoop 783. **Superseded** by final-check-2 |
| `a2-tally`, then **`final-check-2`, the final integrated check** (test-engineer) | **exit 0. contractTests 583, core 1157, core212 1157, hadoop 792, sparkAnalytics 5.** Boundary clean. Snapshot `e5def1b2e543ffa3822f6ec7e89c1bad5adc13e0cb9c728ad1ad18387b01e778`, 244 paths. P1 shows exactly the 10 permitted differences |
| OpenAlex demonstration (orchestrator; `tools/openalex-demo.sh`, `tools/compare-openalex-demo.py`) | SUCCEEDED, COMMITTED, published. Clean supervisor exit. **0 problems** against expectations from the retained script, recomputed for snapshot `api-pilot-2026-11-02`: 56 counters, 10 line counts, 9 tallies, and 5 works, 19 mentions, 132 assertions, 40 associations, 6 institutions and 14 topics, field by field. 0 rejects |
| P3, DBLP preservation (`tools/dblp-regression-runs.sh`, baseline taken before any edit) | v1 **FAILED** on environment fields in `run-outcome.json`. v2 passed. v3, with explicit labels, replays on the retained copies with 0 problems over 89 files, and over 154 files on the full trees. The key diff shows only environment fields. Every output part and every job and run completion is byte-identical |

The demonstration and P3 ran on the `final-check` snapshot. The only differences between it and `final-check-2` are two test files.

`/tmp/hadoop` was cleared by the reboot (`18`). No later gate or run recreated it.

## 4. Reviews and dispositions

| Review | Verdict | Disposition |
|---|---|---|
| `07`, design 01 | REQUEST_CHANGES (H1, M1 to M5, L1 to L6) | Resolved in `08` |
| `10`, design 02 | REQUEST_CHANGES (N1) | Ruled option A and resolved in `11` |
| `23`, final 01 | REQUEST_CHANGES (M1 evidence replay, M2 tally semantics). No production defect | Both resolved in `24` and `26` |
| `27`, final 02 | **APPROVE** | — |

Agent verdicts are not human acceptance.

## 5. Carried limitations, with owners

- **Evidence.** Real provider evidence is 5 select-limited OpenAlex API records. Everything else is synthetic. Nothing is claimed about the OpenAlex snapshot shape, abstracts, XPAC, coverage, linkage yield, identity, the full corpus or EMR.
- **The `REPEATED_ASSOCIATION_TARGET` expectation** is not independent (`24` M2). Its tests pin the ruled reading.
- **Residual risks RR1 to RR9** (`08` §8; JOBS.md):
  - a work is rejected for any non-string ID;
  - a foreign final completion is reported but cannot be prevented;
  - the cross-check covers `rejectedRecords` only;
  - mention binding holds at rest only;
  - `sia1` and `sas1` are not reserved prefixes;
  - institution and topic records from conflicted works are still published;
  - DUPLICATE versus CONFLICT spelling;
  - the JDK's Unicode tables;
  - the transport keys.
- **G11:** a crash or fatal error after the commit leaves it committed. The concurrent-reader window is documented.
- **Bounds** maxWorkDirBytes and the deadline are tested only one past the limit. maxRejectExcerptBytes is tested only as an upper bound.
- **LOW items** from `23`, carried without a repair cycle:
  - L1: two JOBS.md cells (hadoop-engineer);
  - L2: coverage of the demonstration comparison;
  - L3: the polling waits in G1 and G5, and a stale assertion message (hadoop-engineer);
  - L4: hygiene.
- **F7** (DBLP, `05`), and **F8** (DBLP JOBS.md:261 peak wording, confirmed by `27`). Both go to hadoop-engineer.
- Carried from 4B2: F5, R1 and R3.
- **Assignment step 2 is still partly open:** abstracts, other sources, and the venue (`primary_location`) are not processed.

## 6. Residues for the human, none deleted

- `tests/contracts/tools/__pycache__/gen_source_assertion_vectors.cpython-312.pyc` (`14`).
- `docs/agent-runs/phase-04/phase-4c/tools/__pycache__/`, from the orchestrator's own `py_compile` (`24` L4). It is excluded from the archive.
- test-engineer's scratchpad copy `HadoopTestWiringSpec.before`.
- The six empty trees at the repository root.
- `modules/hadoop/target`, about 3.8 GB, made up of earlier residue and the G3 and G5 filler files. It is ignored.

Lost at the reboot, not deleted by anyone: `/tmp/hadoop`, `/tmp/x`, and the earlier review archives (`18`).

## 7. Archive

The receipt is `29-archive-receipt.md`. It is written after the archive, so the archive does not contain it.
