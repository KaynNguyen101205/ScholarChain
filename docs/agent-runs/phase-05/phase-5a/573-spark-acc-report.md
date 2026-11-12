# Record 573: spark-engineer 5A-SE-ACC: Scala 2.12 reader accepted set = {d537eacd…} (order 569)

Stored by the orchestrator. sparkAnalytics (Scala 2.12, core212); modules/core untouched.

## Orchestrator verification (observed)

| File | sha256 |
|---|---|
| `ResolutionAcceptance.scala` | b0954506… |
| `ResolutionReader.scala` (scaladoc) | 75904230… |
| DRAFT fixture `src/test/resources/resolution/researcher-resolution-v1.draft-cf75487f.md` | cf75487f… |
| `DraftPolicyFixture.scala` | 43301318… |
| `ResolutionRunFixture.scala` | 19f08fef… |
| `ResolutionAcceptanceSpec.scala` | d246a23d… |
| `ResolutionReaderSpec.scala` | 2952c246… |
| `SyntheticResolutionAcceptance.scala` (scaladoc) | c0a83ba1… |

- **Order diff:** `573-spark-acc.diff` (da729dc2…, 8 files, against a pre-order snapshot, so the A17 hunks are excluded).
- **Final gate log** (`569-gate2.log`):
  - changed specs 69/69;
  - `sparkAnalytics/test` "Tests: succeeded 181, failed 0", "All tests passed";
  - `checkScalaBoundary: 9 projects, 27 classpaths, clean`.

## Owner's report (summary)

- `Production.Accepted` = {sha256:d537eacd…}, in the reader's comparison form (`ResolutionReader.scala:350-357`).
- New biting tests:
  - the fixture is pinned on the classpath and in the source tree;
  - Production refuses the DRAFT, A16, all DRAFT hashes, the stand-in, null and 15 near-miss forms;
  - the live file is accepted;
  - DRAFT runs are refused POLICY_NOT_ACCEPTED through `open` and the seam;
  - the test-only set stays disjoint and test-only;
  - an accepted run is READ through `open`.
- Two negative controls, each restored to b0954506… afterwards: an empty set gave 5 failures; adding the DRAFT hash gave 5 failures.

## Process deviation (owner-disclosed), and orchestrator assessment

- The owner ran one recursive `grep -rhoE "7c7b8abd[0-9a-f]{56}" docs modules` to find a full hash, then killed it; its output was empty.
- **Assessment:** `docs/` contains no symlink (pruned scan of `docs` and `modules`, excluding `target/` and `.variants/`, found none). The held-out gold directory is outside the repository, so it was not reachable. The search could have traversed `docs/agent-runs/phase-05/phase-5a/pool/`, which holds IDs and digests and no labels. It printed nothing. No process remains.

## Finding for the human and ER (no change made)

The public Spark `ResolutionReader.open` now READs any run naming d537eacd…, whatever its `evidenceClass`; a SYNTHETIC fixture run is READ. Unlike hadoop step 8a, the reader has no evidence-class check. This is the same open decision as record 568, and it is routed to ER's decision sheet (order 572 item 4).
