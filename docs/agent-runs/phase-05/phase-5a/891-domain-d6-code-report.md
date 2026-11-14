# Record 891: domain-engineer 5A-DOM-876 (order 885), COMPLETE: unwired DRAFT code updated to EI D6 and CF3 D6/D7

Stored by the orchestrator in condensed form. The orchestrator checked the hashes and the file set. Nothing was committed and nothing was wired.

## Files

Only the files of orders 826 and 838 were changed, plus two new files. They are the only changes under `modules/core`.

| File | Status | SHA-256 |
|---|---|---|
| `main/…/blocking/IdentifierBindingV3Draft.scala` | new | `2e934ad9150cf0c1bf03f104f81e24f1afcb81d61a28fed6831c256eebaa8188` |
| `test/…/blocking/CandidateFeaturesV3DraftIdentifierSpec.scala` (26 tests) | new | `2d17b989c2958e5a18e65a67dea4a6d685f1791402f44b67e85806a695168b91` |
| `main/…/domain/SourceIdentifierNormalizationV2Draft.scala` | modified | `4f62c251544b66f17dc2b9babb12904512bb88a6980eb36c4636d8291a464ad9` |
| `main/…/domain/IdentifierRouterV2Draft.scala` | modified | `a80af9c379e1a72e64370e3862434993ee1fbc6eeec27eec5f0cb46c8c82f93d` |
| `main/…/blocking/CandidateFeaturesV3Draft.scala` | modified | `473dde1e6f1d5433d45ec85963aea4d6add0a2e2538e0906e3ef48fac9b394c1` |
| `test/…/blocking/SideBuildersV3.scala` | modified | `72301cf974c4bd34535995dd32d9c2834c0e1c1c161adaad9c487b7c76b598f8` |
| `test/…/blocking/CandidateFeaturesV3DraftCatalogSpec.scala` | modified | `12c4c4008a5026e3b6106016cee100e97bfdefea4ed784876dabe42290fc69d2` |
| `test/…/blocking/CandidateFeaturesV3DraftVectorsSpec.scala` | modified | `c2263c46942de0a8f5d07c4e2e587c8639c20aeeb0de3d2afb1fa98ca42ff4d9` |
| `test/…/domain/SourceIdentifierNormalizationV2DraftSpec.scala` | modified | `3d8de3fb36dda01c3d1bef7fb2686edfd3953226f11675cbf5cfa56773d1e113` |
| `test/…/domain/IdentifierRouterV2DraftSpec.scala` | modified | `086eccb99c3581d45509c7a7a798ec7ff569f8fb5717135253dbf6c294857a12` |

## What changed

- **GitLab reserved names.** The documented lists are in: 39 top-level names and 21 project names. A project name is refused when it is the last segment.
- **EI-PC-10.** `routeOpenAlexWork` reads `primary_location` and `best_oa_location` along with `locations`, de-duplicated by raw text. Duplicates are counted under `LOCATION_URL_DUPLICATE`.
- **EI-PC-12.** No input kind is a relation field, so the identifier path abstains.
- **CF3.** The five new WORK identifier entries are in, and the WORK catalog grows from 32 to 37 entries. CF3 §2.7–§2.9 are implemented as the binding, the value sets and the conflict scopes. PC-48 to PC-50 are implemented.
- **Tests.** New tests cover R26–R32, G40–G44, IX1–IX17, IX18 and IX19, and the renumbering.

## Gate (owner's run)

Command: `offline-sbt.sh -batch "core/test" "core212/test" "core/scalafmtCheckAll"`, exit 0.

| Step | Result |
|---|---|
| `core/test` | 2799 of 2799 passed, 67 suites |
| `core212/test` | 2799 of 2799 passed, 67 suites |
| `core/scalafmtCheckAll` | passed |
| Warnings | 0 |
| Freeze-pinned files | 18 of 18 match |

That is 40 more tests than record 844.

## Implementer choices (none semantic)

1. The binding is carried on `SideExtrasV3` until adoption.
2. Offer order is per location.
3. "Byte-equal" is implemented as String equality.
4. `LOCATION_URL_DUPLICATE` is in the partition, but only `routeOpenAlexWork` returns it.
5. The IX tests use stand-in conflict IDs, and read only their count.
6. The k1, s1 and k2 conflicts are built by hand as §9.7 states.
7. Two edge-case fixtures changed `s` to `g`, because `s` is now a reserved GitLab name.

**Next gate:** entity-resolution-engineer consult (order 892), then code-reviewer, then the final full `sbt check` on the sanitized branch.

## Addendum: advisories V1–V3 from record 893 fixed (follow-up under order 885)

The owner's follow-up report was refused by the harness's one-report rule, so the orchestrator extracted it from the transcript and checked the four changed hashes itself.

**Changes**

- **V1.** The pin now names CF3 D7 `a0479ed8…`. The owner first confirmed that D6 → D7 is text-only, apart from IX18 and IX19.
- **V2.** The test uses `ok(...)`.
- **V3.** `conflictProblem` refuses a conflict that lacks its kind's scope scalars, and also refuses null members. It never throws. Four tests cover this.

**Changed files**

| File | SHA-256 |
|---|---|
| `IdentifierBindingV3Draft.scala` | `762b1b88984ae20340d6b6d3242fdf073ec33211038974a6f211c349bf65d02f` |
| `CandidateFeaturesV3DraftIdentifierSpec.scala` (30 tests) | `297fb240f5f19a321110e608fda482b2bf7df95122300a37a6c2bf00b87c2877` |
| `CandidateFeaturesV3Draft.scala` | `6709fdd70b4adf7bc16de49d7bdfed71c12512f7590a0baa513bddb487abc6d3` |
| `CandidateFeaturesV3DraftCatalogSpec.scala` | `ffc18ff17f11e4f9a8f51ac324987c6af85c1eda13e897fd3385655cddca21f8` |

The other six files are unchanged from the table above.

**Gate (owner's run), exit 0**

| Check | Result |
|---|---|
| `core/test` | 2803 of 2803 passed |
| `core212/test` | 2803 of 2803 passed |
| `scalafmtCheckAll` | passed |
| Warnings | 0 |
| Freeze-pinned files | 18 of 18 match |

## Addendum 2: review 895 F1, F2 and O1 fixed (second follow-up under order 885)

The owner's final message states that the gate passed (exit 0) on the final content. Its detailed report was again refused by the one-report rule. The orchestrator recomputed the hashes below itself.

**Gate results**

| Command | Result |
|---|---|
| `core/test` | 2808 of 2808 passed (67 suites) |
| `core212/test` | 2808 of 2808 passed (67 suites) |
| `core/scalafmtCheckAll` | success |
| Freeze pins | 18 of 18 OK |

**Files changed by this follow-up**

| File | SHA-256 |
|---|---|
| `IdentifierBindingV3Draft.scala` | `0737db87b2d943acc919ecdea88da6faea92ca5d60fa37a3714f2740f1a431f2` |
| `CandidateFeaturesV3Draft.scala` | `c204f7ef3ac1bd0136aec53db0a83cde86563cac927c9530965025248f601020` |
| `CandidateFeaturesV3DraftIdentifierSpec.scala` | `8899afaf2106883cd52391a0690c7027ea42ed5edb3ee28d8da048c0f219f7ce` |
| `CandidateFeaturesV3DraftCatalogSpec.scala` | `389d0719496707366666d0d5c75ffb0971eab420890c46164332b0387bb9baa9` |

The other six files are unchanged from addendum 1. The re-review (order 897) verifies the content of F1, F2 and O1.
