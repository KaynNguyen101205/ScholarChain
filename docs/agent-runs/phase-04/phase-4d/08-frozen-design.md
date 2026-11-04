# Phase 4D frozen design (orchestrator)

**Sources.** Built from `03` (C5), `04` (J03 and J04), `05` (provisional rulings R1 to R6) and `07` (design review, REQUEST_CHANGES).

**Precedence.** **This file wins** over `03`, `04` and `05` wherever they differ. Every ruling here stays inside the human's order `00`.

**Decisions left for the human.** The three conflict kinds are **proposals**. They are implemented and labelled as proposals, and they are listed for the human to confirm at acceptance, as `07` asks. The schema name `exact-identifier-conflict-v1` is a routine naming choice.

## 1. C5 contracts (domain-engineer; `core` and `core212`)

`03` §0 to §2 and §5 to §7 apply, with these changes.

**Observation `exact-identifier-observation-v1`.**
- Add the required field **`originPolicyVersion: String`** (M2). It is the upstream record's own `provenance.policyVersion`: `dblp-slice-v1` for J01 and `openalex-slice-v1` for J02. It shows why a value was read as it was.
- The rest is as in `03` §1: the `originKind` values `SOURCE_ASSERTION` and `WORK_FIELD`, the WORK_FIELD paths `sourceUrls[j]` (doi) and `authors[i].sourceAuthorIds[k]` (orcid), `originRunId`, eligibility for normalized values only, and the stable ID `eio1`.

**Group `exact-identifier-group-v1`** (H1, M6, L1):
- **A group exists if and only if it has 2 or more distinct subjects**, oversize or not.
- Add **`subjectCount: Long`**, at least 2. When the group is inline, it must equal the number of distinct `members.subjectId` values.
- `memberCount` counts observations. **`memberLimit` and `oversize` count observations**: `oversize == memberCount > memberLimit`.
- `ExactGroupMember` gains **`sourcePath`** (M6). The full member is (observationId, source, subjectId, sourcePath).
- When oversize: `members = []` and `sourcesPointer = observations-by-group:<eig1>`. This pointer **resolves** to every J03 `observations` line with the same (namespace, normalizedValue) (L1).
- The digest is streamed in observationId order. The ID is `eig1:H(namespace, normalizedValue, memberCount, memberDigest)`, as in `03`.

**Conflict `exact-identifier-conflict-v1`** (H2, L1, L7). There are three **proposed** kinds:

| Kind | Scope fields | Namespaces | Meaning |
|---|---|---|---|
| `MULTIPLE_VALUES_ON_SUBJECT` | `recordId`, `subjectId` | all 4 | One subject carries 2 or more distinct normalized values |
| `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` | `normalizedValue` | doi, openalex-work | A work identifier appears on 2 or more records of one snapshot. A work identifier is expected **once per snapshot** |
| `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` | `recordId`, `normalizedValue` | orcid, openalex-author | One record has the key on 2 or more subjects |

All conflicts lie within one (sourceType, snapshot).

**Fields:**
- **Scope scalars that are never emptied:** `sourceType`, `snapshot`, and the optional `recordId`, `subjectId` and `normalizedValue`, each set exactly as its kind requires.
- **Counts:** `observationCount` (at least 2), **`subjectCount`**, **`recordCount`** and **`valueCount`**.
- **Limits:** `memberLimit`, with **`oversize == observationCount > memberLimit`**.

**When oversize:** `observationIds = []`, `subjectIds = []`, `normalizedValues = []`, and `sourcesPointer = observations-by-conflict:<exc1>`. The pointer resolves to every J03 observation that matches the scope scalars and the kind.

**When not oversize:** each list is complete, sorted and distinct, and its length equals its count.

**Wording rules:** no kind may be described as evidence of duplicate records, identity or a match. JOBS.md says that an entity-resolution-engineer consult review is needed before any Phase 5 consumer uses these records (D1-adjacent).

**Semantics.** Every C5 record states identifier agreement or a structural inconsistency only. The vocabulary rules of `03` §5 apply, plus a test of the field set.

## 2. Inputs and gates (hadoop-engineer)

`04` §1 applies, with these changes.

**`openDblpExtract` (L3).**
- Require that the run completion `jobs` names exactly J01, J07 and J08.
- Read `run-outcome.json` strictly: schema version, runId, snapshot, `outcome=SUCCEEDED` and `runCompletion=COMMITTED`.
- Document that it does not re-verify the J08 pair files, so it may accept a run whose pair files would fail `openPairs`.

**`openSource` plus the outcome rule.** The source `run-outcome.json` is read the same way.

**Policy and evidence class (M2).** The deciding check is per record: every J01 work and mention, and every J02 assertion, must carry its expected `provenance.policyVersion`. Any other value makes the run FAILED `UNSUPPORTED_UPSTREAM_POLICY` (§4). The upstream policy and evidence class are recorded in the identifier run completion. The evidence class comes from the upstream outcome, whose hash the identifier run binds. The unbound DBLP `run-manifest.json` decides nothing.

**R3 DOI cross-check (M1).** Only rules that always hold are enforced:
- `doi = Some(d)` implies the work's DOI keys are exactly `{d}`;
- 2 or more DOI keys imply `doi = None`.

A link that fails `normalize`, such as one longer than 512 characters, counts `NOT_NORMALIZED_DOI` or `DBLP_LINKS_NOT_DOI`. A violation of either rule is FAILED `DBLP_DOI_INCONSISTENT`.

**Snapshot label (L8).** The identifier run's `snapshot=` path label is a required run parameter. It must pass `isSafeLabel`, and the recommended form is `<dblpSnapshot>__<sourceSnapshot>`. It labels only the run directory. Every record keeps its upstream snapshot in its own SourceRef.

## 3. Jobs

`04` §2 and §3 apply, with R1 to R3 of `05` and these changes.

**Key encoding (L4).** Hadoop map keys use U+0000 separators, as in `04` §2. The `|` form in `03` §2 only described the key and is not used.

**Outputs:**

| Job | Outputs |
|---|---|
| J03 | `observations`, `rejects` (`identifier-reject-v1`, holding **only** `TOO_MANY_OBSERVATIONS`), `stats` |
| J04 | `groups`, `conflicts`, `stats` |

`observation-conflicts`, `group-members` and `conflict-members` are dropped.

**J04 memory.** The reducer buffers at most `memberLimit` observations, and for conflicts at most `memberLimit` IDs, values and subjects. Past that it streams the digest and counts.

**Counters and duplicates (M5).** The single catalog:
- **`DUPLICATE`** means the same key (namespace, normalizedValue) observed on the same subject more than once, at different paths. Examples are OpenAlex `doi` and `ids.doi`, or `author.orcid` and `observed_orcids[0]`. J04 counts it from the subject key family.
- An identical-bytes repeat of one observation ID is **`IDENTICAL_REPEAT`**, expected 0. A same-ID, different-bytes repeat is FAILED `OBSERVATION_ID_COLLISION`.
- **`MISSING_KEY`** counts upstream work records with no eligible WORK-namespace observation:
  - DBLP works are counted in the mapper;
  - OpenAlex works always carry a normalized `openalex-work` anchor (the J02 rule), so the value is 0 by construction, and that is asserted.
- `MENTIONS_WITHOUT_IDENTIFIER` is an added tally.
- Other names:
  - `DBLP_LINKS_NOT_DOI`;
  - `NOT_NORMALIZED_<NS>` and `NOT_INDEXED_<NS>`;
  - `SINGLE_SUBJECT_KEYS`;
  - **`OVERSIZE_EXACT_GROUP`** and **`OVERSIZE_EXACT_CONFLICT`**;
  - `GROUPS`, `GROUPS_CROSS_SOURCE`;
  - `CONFLICTS_MULTIPLE_VALUES_ON_SUBJECT`, `CONFLICTS_KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`, `CONFLICTS_KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD`;
  - `EMITTED_PAIR`, always 0.
- Counter budget: at most 64 user counters per job, and at most 120 in total.

**Bounds.** As in `04` §4. `maxGroupMembers` is renamed **`maxGroupObservations`** and is the `memberLimit` written into group and conflict records.

## 4. Failure model (M3, R4)

**Mechanism.** A mapper or reducer that detects an upstream integrity failure raises a typed task signal: the existing `TaskSignal` mechanism, with a new kind `INTEGRITY`, and a reason drawn from a closed catalog. The task then throws, so the job fails. The driver maps the signal to **FAILED with that reason**, before any publication. Nothing of the run is published, and the commit point is never reached.

**FAILED reason catalog:**
- `UPSTREAM_DECODE_FAILED`
- `UPSTREAM_SOURCE_MISMATCH`
- `UNSUPPORTED_UPSTREAM_POLICY`
- `DBLP_DOI_INCONSISTENT`
- `OBSERVATION_ID_COLLISION`
- `SCHEMA_FAILURE`, including a subject-kind mismatch rejected by `create`

**Drift.** `NORMALIZATION_DRIFT` does **not** exist as its own outcome, because decoding an assertion through `create` already rejects a wrong `normalizedValue`. The expected result of a drift test therefore depends on how the input was tampered:
- a hash-consistent tamper of the upstream (completions recomputed) gives FAILED `UPSTREAM_DECODE_FAILED`;
- any other tamper is refused by the upstream gate (`UPSTREAM_REFUSED` or `UPSTREAM_MISMATCH`).

**Per-record rejects:** only `TOO_MANY_OBSERVATIONS`.

## 5. Publication (H3, M4, L2, L9)

`04` §5 applies, with these changes.

**Two gates (H3).**
- The **in-run check** (private) serves step 13 and is used only before the outcome exists.
- The **public `openIdentifier`** also requires `run-outcome.json` read strictly, as `identifier-run-outcome-v1`: `outcome=SUCCEEDED`, `identifierRunCompletion=COMMITTED`, matching runId and snapshot. So a REVOCATION_FAILED run, or a run killed after its commit with no outcome, is refused downstream.

**`openIdentifier` rules (L2).**
- Rule 6 requires that J03's inputs equal the **consumed subset** listed by the upstream gates: J01 `works` and `mentions`, and J02 `assertions`.
- Rule 7 also checks the LF count of `observations`.

**Added proofs:**
- **I-G16 (M4):** an upstream revoked or tampered at the `afterCommit` seam gives REVOKED. With the revoked name occupied, it gives REVOCATION_FAILED.
- **I-G17 (H3):**
  - a REVOCATION_FAILED identifier run is refused by public `openIdentifier`;
  - a run with its outcome missing after the commit (simulated by a seam that throws a fatal error before the outcome write) is refused by public `openIdentifier`.
- **I-G9 (M4):** also `openDblpExtract` on identifier and source runs.

**Upstream deletion (L9).** An upstream directory that is deleted later, as the reboot did to `/tmp`, makes `openIdentifier` refuse for good. This is fail-closed by design, and JOBS.md documents it.

## 6. Preservation (L5)

**P1 (hash equality) against `base.pre.sha256`.** Every pre-existing file must match except these permitted ones:
- `modules/core`: `Ids.scala`, `StableIds.scala`, `Fixtures.scala`, `StableIdsSpec.scala`, `EnumSpec.scala`, `WireStrictSpec.scala` and `src/test/resources/domain/README.md`, all additive only;
- `modules/hadoop`: `PublicationGate.scala` (additive) and `JOBS.md` (an added section);
- `tests/adversarial/hadoop`: `HadoopTestWiringSpec.scala`, list entries only.

`PipelineDriver`, `SourcePipeline`, `SourcePublication`, `SourceNormalizeJob`, `DblpJobs`, `JobSupport`, `RejectRecord`, `SourceRejectRecord`, `LocalPipelineRunner`, `LocalSourceRunner`, `DomainContracts`, `SourceAssertionContracts`, every golden file and `PublicApiContractSpec` must all be byte-identical.

If `TaskSignal` needs a new kind (§4), the change must be additive in its own file. If `JobSupport.scala` must change, that file **joins the permitted list only with an additive edit**, and the reason is recorded.

**P2.** Every existing suite passes unmodified.

**P3.** DBLP and J02 regression runs are taken before any Hadoop edit and after the last source change. They are compared with the retained **v3 masked comparison** from 4C, extended to the J02 runs.

## 7. Scope statements (L6, D1, D4)

- **Assignment step 2 stays partly open:** only OpenAlex is normalized, and abstracts and venue are not.
- **Step 3 is partly open:** there is no arXiv or S2 data or namespace.
- **D1 and D4 are not resolved and do not block 4D:**
  - no blocking key, feature, threshold, MatchCandidate or pair is introduced;
  - no ConfigComponents or C7 change is made;
  - J05 does not consume J04 output until D1 is ruled.
- **The real-sample demonstration is not linkage yield.** The OpenAlex DOIs were allowlisted from DBLP. Its expectations come from test-engineer's retained independent script, and all other evidence is labelled synthetic.

## 8. Order of work

1. orchestrator: DBLP and J02 baselines for P3, before any Hadoop edit.
2. domain-engineer: the C5 contracts, then gate `c1` (`sbt check`, both variants).
3. test-engineer: independent contract vectors, then gate `t1`.
4. hadoop-engineer: J03, J04, the gates and JOBS.md, then the gates `j1-focused`, `j1-check` and the P1 check.
5. test-engineer: adversarial tests and the real-sample expectation script, then gate `a1`.
6. Repairs.
7. The final check.
8. orchestrator: the real demonstration and P3.
9. code-reviewer final review.

Every gate uses its own directory, `modules/hadoop/target/4d/<gate>/`.
