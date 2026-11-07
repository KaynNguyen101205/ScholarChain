# 4J-A design addendum 1: dispositions of review 01 (orchestrator)

**How this addendum works:**
- It **supersedes** the passages of `12` named below. `12` is not rewritten.
- Where they differ, this addendum governs.
- **All 15 findings of `13` are accepted.** F3, F5 and F7 were re-verified against the tracked S2 run and the seed fixture.

**References:** in `12` and here, "`11`" means `phase-4j/11-4j-a-consults.md`, **except** `12` §4.2's heading "`11` §2 items I1 and I2", which means `next-slice-4j/11` §2. Every table that `12` incorporated "as in `11`" is now written out in this record (B-2).

## B-1. Fixture ownership (F1; replaces the fixture part of `12` §7.3 and §9 4J-C)

**4J-C, hadoop-engineer:** produce the **pinned S2 and S1 J09 runs** under `modules/hadoop/target/4j/fixture-runs/`, each with pinned upstream and J09 RunIds. Record the SHA-256 of every file in the closed fixture file set (B-7 (c)) in a 4J-C gate record. **hadoop-engineer writes nothing under `modules/spark/**`.**

**4J-D, spark-engineer** (owner of `modules/spark/src/test/**`):
- copies exactly the closed file set from those runs into `modules/spark/src/test/resources/graph-export/**` (S2) and `graph-export-s1/**` (S1);
- writes `fixture-provenance.json`;
- verifies every copied file against the 4J-C record.

This restores the approved plan: the S2 fixture is spark-engineer's in 4J-D (`next-slice-4j/04:56, :72`), and so is criterion 15.3 (`next-slice-4j/10` C-2).

## B-2. Frozen tables (F2)

### B-2.1 S1 per year (works / authorships / pairs)

**Source:** test consult; reviewer's independent derivation from `dblp-types-raw.expected.json`.

| Year | Works | Authorships | Pairs |
|---|---|---|---|
| 1993 | 1 | 2 | 1 |
| 1997 | 1 | 1 | 0 |
| 2005 | 2 | 1 | 0 |
| 2006 | 1 | 1 | 0 |
| 2007 | 1 | 1 | 0 |
| 2009 | 1 | 1 | 0 |
| 2011 | 7 | 7 | 1 |
| 2013 | 1 | 0 | 0 |
| 2014 | 6 | 1 | 0 |
| 2015 | 2 | 1 | 0 |
| 2016 | 1 | 0 | 0 |
| 2017 | 1 | 0 | 0 |
| 2018 | 1 | 22 | 231 |
| 2020 | 1 | 1 | 0 |
| 2023 | 1 | 0 | 0 |
| 2024 | 1 | 4 | 6 |
| null | 3 | 0 | 0 |

**Partition counts:** `works` and `teams` 17 each, `authorships` 12, `pairs` 4 (1993, 2011, 2018, 2024). Totals: 32 / 43 / 239.

### B-2.2 Spark reader refusal codes

They are Spark-local (SP-7). Each stage runs only if the previous one passed.

| Stage | Code | Condition |
|---|---|---|
| 1 | `MANIFEST_MISSING` | no `graph-export-manifest.json` at the root |
| 1 | `MANIFEST_MALFORMED` | strict `core212` decode fails |
| 1 | `UNSUPPORTED_MANIFEST_SCHEMA` | unknown `schemaVersion` |
| 1 | `NOT_PUBLISHED` | final name absent; only `_graph-export-manifest.json.tmp` or `.revoked` present |
| 1 | `AMBIGUOUS_COMPLETION` | final name present **and** a `_*.tmp` or `_*.revoked` sibling |
| 1 | `TABLE_SET_MISMATCH` / `UNSUPPORTED_TABLE_SCHEMA` | table set or a record schema not as pinned |
| 1 | `REFUSED_EVIDENCE_CLASS` / `NOT_MENTION_LEVEL` | class outside the pinned 3; `level` ≠ MENTION |
| 2 | `MISSING_PARTITION` / `EXTRA_PARTITION` | partition directories ≠ manifest |
| 2 | `MISSING_FILE` / `UNLISTED_FILE` | files ≠ manifest, or a name outside the B-7 allow-list |
| 3 | `FILE_DIGEST_MISMATCH` | a listed file's bytes or SHA-256 differ |
| 4 | `ROW_DECODE_FAILED` | unknown row schema, or any decode failure |
| 4 | `ROW_PARTITION_MISMATCH` | the decoded `year` differs from the directory |
| 4 | `NOT_MENTION_LEVEL` | B-12 |
| 5 | `COUNT_MISMATCH` | a total or per-partition count differs |
| 6 | `CROSS_TABLE_MISMATCH` | any B-14 check fails |

**Tests for a non-null `researcherId`:**
- with `resolution` ACCEPTED, the row decodes, and the reader refuses `NOT_MENTION_LEVEL`;
- without a resolution, the row fails the codec: `ROW_DECODE_FAILED`.

### B-2.3 Criterion 9: the adversarial cases (4J-E, test-engineer; codes per B-8 and §6.2 of `12`)

Each expected result is written outer outcome / code / inner reason. **Tests assert typed fields, never detail text.**

| Case | Construction | Expected |
|---|---|---|
| Giant team | the 101-author work of `adversarial-types.synthetic.xml`; and n = 300 synthetic | SUCCEEDED; pairs = n(n−1)/2; the team row is whole; nothing truncated. A J09 bound breach gives FAILED `BOUND_EXCEEDED` with the bound named |
| Unicode names | the synthetic input | SUCCEEDED; raw names byte for byte (NFC, NFD, supplementary characters); `mentionId` equals the tool's value |
| Missing year | `w12`, `w01n`, `w00n`; and the seed fixture's work 4 | SUCCEEDED; every row of the work, in every table, in `year=__HIVE_DEFAULT_PARTITION__` with `"year":null` |
| Duplicate, layer 1 | a line appended to the upstream `pairs` file only | REFUSED / `UPSTREAM_REFUSED` / `WRONG_SIZE`. A same-length byte flip gives `WRONG_HASH` |
| Duplicate, layer 2 | `pairs` plus the J08 `job-completion.json` rewritten | REFUSED / `UPSTREAM_REFUSED` / `COMPLETION_MISMATCH` |
| Duplicate, layer 3 | a consistent chain via `IdentifierAdversarialSupport.tamper(…)(ls => ls :+ ls.head)`; outcome untouched | REFUSED / `UPSTREAM_COUNT_MISMATCH` at B-8 step 10 (`pairs` lines ≠ `emittedPairs`) |
| Duplicate, layer 4 | layer 3, plus the completion's `emittedPairs`/`pairBudget` and the outcome's `EMITTED_PAIR` raised consistently | REFUSED / `UPSTREAM_COUNT_MISMATCH` at step 10: the re-derived Σ n(n−1)/2 from `teams` ≠ `pairs` lines |
| Duplicate, layer 5 | the outcome's J08 `DUPLICATE` set to 1 | REFUSED / `UPSTREAM_DUPLICATE_PAIRS` |
| Tampered upstream counts | the outcome's J01 `PUBLISHED_WORKS` + 1 | REFUSED / `UPSTREAM_COUNT_MISMATCH` at step 7 |
| Tampered export manifest | a consistent rewrite of the J09 manifest's counts or a masked digest | `openGraphExport` refuses `EXPORT_MANIFEST_MISMATCH` (hash ≠ the outcome's `exportManifestSha256`). With the outcome rewritten too, `EXPORT_COUNT_MISMATCH` or `EXPORT_FILE_MISMATCH` from recounting. Spark: `COUNT_MISMATCH` or `FILE_DIGEST_MISMATCH` |
| Mixed snapshots (a) | J09 snapshot ≠ the upstream's | REFUSED / `UPSTREAM_REFUSED` / `WRONG_SNAPSHOT` |
| Mixed snapshots (b) | J07's `job-completion.json` snapshot edited, chain consistent | REFUSED / `UPSTREAM_REFUSED` / `WRONG_SNAPSHOT` (J07 `openJob`) |
| Mixed snapshots (c) | a row's `provenance.sources[].snapshot` or `runId` rewritten, chain consistent | REFUSED / `UPSTREAM_SOURCE_MISMATCH` at step 9 |
| Mixed evidence classes | the outcome class `REAL_API_SAMPLE`, unknown or absent; the run manifest's class ≠ the outcome's | REFUSED / `UPSTREAM_REFUSED` / `OUTCOME_NOT_SUCCEEDED`; and `EVIDENCE_CLASS_MISMATCH` |
| Unsafe path | an upstream or J09 root with a space, comma or "ü"; a relative path | REFUSED / `UNSAFE_RUN_PATH`, naming the character and its index, or "not an absolute path". No run directory created |
| Nested directories | the J09 root inside the upstream run, or the reverse | REFUSED / `UPSTREAM_SET_INVALID` |
| Occupied | the J09 run directory exists | REFUSED (occupied) |
| Incomplete upstream | J08 failed; staged but not committed; a listed file missing | `UPSTREAM_REFUSED` / `MISSING_RUN_COMPLETION`, and `MISSING_FILE` |
| Revoked upstream | revoked; `REVOCATION_FAILED`; changed during J09 | `MISSING_RUN_COMPLETION`; `OUTCOME_NOT_SUCCEEDED`; FAILED / `UPSTREAM_CHANGED` with nothing committed |
| Foreign upstream | a completion naming another run; a non-DBLP run directory | `WRONG_RUN_ID`; `MISSING_RUN_COMPLETION` or `COMPLETION_MISMATCH` |
| Consumer before publication | a seam paused before the commit; `openGraphExport` and the Spark reader called | `openGraphExport` refuses `NOT_PUBLISHED`; Spark `NOT_PUBLISHED`. A post-commit failure is withdrawn, and both then refuse |
| Controls | an upstream with zero pairs; an upstream with zero works | SUCCEEDED; empty tables; empty-content digest. **Absent counters read as 0 (B-3)** |

## B-3. Absent counters (F3; amends `12` §3.2)

**The rule.** For every job present in the upstream `run-outcome.json` `jobs[]`, **every counter reads as 0 when absent.** Hadoop registers a counter only when it fires.
- A **missing job entry, or one not SUCCEEDED,** is still refused (`12` §2.2 step 4).
- This applies to `TEAMS`, `TEAMS_SOLO`, `TEAMS_ZERO_AUTHOR`, `EMITTED_PAIR`, `DUPLICATE`, `PUBLISHED_WORKS` and `PUBLISHED_MENTIONS`.

**A pinned vector.** The tracked S2 outcome has J07 counters `{TEAMS:10, TEAMS_SOLO:5}`, so `zeroAuthorWorkCount` must be 0 (re-verified by the orchestrator). J01's `DUPLICATE` is never refused.

## B-4. `[*]` mask semantics (F4; amends `12` §4.2 and §6.3)

**The rule for `a[*].rest`:**
- `a` must exist and be a JSON array.
- **An empty array matches vacuously:** nothing is masked, and there is no error.
- **Every element** must resolve `rest` to a string that parses as a `RunId`.
- The determinism "exists before masking" check applies **per element**.

**Contract vectors in both variants:** a zero-author work (`authors: []`); a work with authors; and an element missing `provenance.runId`, which gives `Left`.

## B-5. H-D withdrawn (F5; amends `12` §7.2 and §11)

**The case is already covered.** The reused `datasets/samples/fixtures/dblp-seed-works.synthetic.xml` already carries the same DBLP-asserted ORCID token `9999-9999-9999-0001` on two works (work-0001, :5, and work-0002, :15). Names repeat across works too (Alpha, Beta, Gamma). J01 checks ORCIDs only as tokens, so this **is** the "same ORCID on two works" case.

**So:** the new synthetic XML carries **no ORCID attribute**, and **H-D is withdrawn.** Nothing needs the human's data permission.

## B-6. Criterion 6 met literally (F6; replaces the second paragraph of `12` §6.1)

**Every refusal happens before the J09 run directory is created. Nothing is written** under the J09 run root, which meets "refuses, before any write" as approved (`next-slice-4j/04:95`). There is no criterion amendment.
- The typed refusal result is returned to the caller.
- The local runner may log it under its own `--log-dir`, which is outside the run tree.

**After creation, only a job or finalization failure can occur:** FAILED with nothing published, and a written outcome. That is a failure, not a refusal.

**This reverses `12`'s choice** to follow the identifier-run audit precedent, and returns to the hadoop consult's proposal. Upstream refusals leave no run-tree record. That is the cost of literal compliance.

## B-7. Allow-lists (F7)

**The export root** is `<runDir>/GraphCandidateExportJob/output/`. Hadoop's `LocalFileSystem` may write hidden `.<name>.crc` sidecars, and the existing gate already skips them (`PublicationGate.scala:179`).

- **(a) The Hadoop gate `openGraphExport` on a real export.** The root may hold exactly:
  - the table directories `authorships`, `pairs`, `teams`, `works`. A table with 0 rows has none;
  - `graph-export-manifest.json`;
  - `job-completion.json`;
  - `_SUCCESS`;
  - `.<name>.crc` sidecars of these files.

  Inside a table, only `year=<label>` directories. Inside those, only the manifest-listed `part-r-NNNNN` files and their `.part-r-NNNNN.crc` sidecars.

  **Refuse** when:
  - the final manifest is absent (`NOT_PUBLISHED`);
  - a `_graph-export-manifest.json.tmp` or `.revoked` sits beside the final manifest (`AMBIGUOUS_COMPLETION`);
  - any other name appears (`UNLISTED_FILE`).
- **(b) The Spark reader on a real export:** the same allow-list. `_SUCCESS`, `job-completion.json` and `.crc` sidecars are permitted and **never read as data**; the reader reads only manifest-listed files. `fixture-provenance.json` is also permitted and ignored, so (c) passes. Any other name is `UNLISTED_FILE`.
- **(c) A tracked fixture:** **exactly** the table directories with the listed part files, `graph-export-manifest.json` and `fixture-provenance.json`. No `_SUCCESS`, `job-completion.json`, `.crc`, `_*.tmp` or `_*.revoked`. The parity spec (criterion 14) enforces this exact set.

## B-8. Refusal order (F8; replaces the refusal list of `12` §6.1)

All steps run before the run directory is created (B-6). Each runs only if the previous one passed.
1. Parameter errors.
2. `UNSAFE_RUN_PATH`, on the J09 root and the upstream.
3. `UPSTREAM_SET_INVALID`: directories contain each other.
4. Occupied J09 run directory.
5. `UPSTREAM_REFUSED`, with the gate's inner reason, in gate order (`12` §2.2): `MISSING_RUN_COMPLETION`, `MALFORMED_RUN_COMPLETION`, `WRONG_RUN_ID`, `WRONG_SNAPSHOT`, `COMPLETION_MISMATCH`, the `openJob` reasons, `CHAIN_MISMATCH`, `OUTCOME_NOT_SUCCEEDED`, `EVIDENCE_CLASS_MISMATCH`, `UNSUPPORTED_UPSTREAM_POLICY`.
6. `UPSTREAM_DUPLICATE_PAIRS`: J08 `DUPLICATE` ≠ 0.
7. `UPSTREAM_COUNT_MISMATCH`: **counter and completion identities only**, with no file contents. Examples: `EMITTED_PAIR` = `emittedPairs` = `pairBudget`; `TEAMS` = `PUBLISHED_WORKS`. Absent counters read as 0 (B-3).
8. `INPUT_LIMIT_EXCEEDED`, judged from the **listed** sizes.
9. **The pre-scan:** one read per file, checked against its listed size and hash. Codes: `UPSTREAM_CHANGED`, `RECORD_LIMIT_EXCEEDED`, `UPSTREAM_LINE_TOO_LARGE`, `UPSTREAM_DECODE_FAILED`, `UPSTREAM_SOURCE_MISMATCH`, `PARTITION_LIMIT_EXCEEDED`.
10. `UPSTREAM_COUNT_MISMATCH`: the **line-count and re-derived identities** computed by the pre-scan. Examples: `works` lines = `PUBLISHED_WORKS`; `authorships` lines = Σ `teamSize` = `PUBLISHED_MENTIONS`; `pairs` lines = `emittedPairs` = Σ n(n−1)/2 from `teams`.

**A combined oversize-and-tampered file** therefore gets exactly one code, from the earliest failing step.

## B-9. Guarantees and residuals (F9; amends `12` §6.2 and H-C)

**Re-proved, in addition to `12`'s list:** **the I-G15 analog.** The chain and the line counts are bound to the run completion and to the pre-scan (`12` §2.2 step 3; B-8 steps 5 and 10).

**Documented only, and added to H-C:**
- **the I-G16 analog.** An upstream withdrawn right after J09's commit is not detected. J09 does not revoke, and does not end `REVOCATION_FAILED`, for that reason;
- **the window between the U3 recheck and the commit rename.**

## B-10. The sort trap (F10; amends `12` §7.2)

The claim that the synthetic XML exercises the UTF-8 against UTF-16 sort trap is **withdrawn**. No compared J09 sequence orders those two code points against each other.

The trap is covered instead by the **contract vectors** of the canonical function: `mask`-kind vectors with lines that differ only at U+FF21 against U+1D504, so the sort order decides the digest (`11` test Q4). The two names stay in the synthetic input for Unicode preservation only.

## B-11. The Spark no-`collect` proof (F11; replaces the proof paragraph of `12` §8)

**The read API is pinned:**
- the reader reads only manifest-listed files, through RDD `textFile` or `binaryFiles` on explicit paths;
- no directory reads, no globs, no partition discovery;
- the test session sets `spark.driver.maxResultSize=1m` as a mechanical backstop.

**The runtime predicate is a deny-list.** No job in the reader's job group has a call site naming a driver-returning action other than `count`. The deny-list:
- `collect`, `collectAsList`, `collectAsMap`, `toLocalIterator`;
- `take`, `takeOrdered`, `takeSample`, `top`, `first`, `head`, `tail`, `show`;
- `countByKey`, `countByValue`, `lookup`;
- `reduce`, `fold`, `aggregate`, `treeReduce`, `treeAggregate`.

A positive control in a separate group must be seen as `collect`.

**The grep backstop:** the same deny-list over `modules/spark/src/main`. Local-collection false positives such as `.head` on a Scala `Seq` are adjudicated by code-reviewer, line by line.

## B-12. `NOT_MENTION_LEVEL` (F12; replaces that clause of `12` §8 step 4)

**It is a whole-value prefix match on ID-typed fields only:**
- `authorships.researcherId`, `resolution` and `confidence` must be null;
- no value of `workId`, `mentionId`, `mentionIdA`, `mentionIdB`, `mentionIds[]` or `venueId` begins with `orcid:`, `scr1:`, `md1:`, `ce1:` or `ge1:`;
- no `works.authors[].sourceAuthorIds` value begins with `orcid:`. These are bare iDs.

**Titles and other text are never checked.**

## B-13. Doc-only updates in 4J-C (F13)

hadoop-engineer updates the "called only by `openIdentifierUpstream`" comments at:
- `PublicationGate.scala:863-868`;
- `IdentifierPublication.scala:481-483`;
- `JOBS.md:758, :780`.

Each will name J09's opener as the second caller. **No behaviour changes.**

## B-14. Spark cross-table checks (F14; extends `12` §8 step 6)

Each check is `count()` of a `subtract` both ways, and must equal 0:
- the `works` workId set equals the `teams` workId set;
- `works.authors[]` as (workId, position, mentionId) triples equals the `teams.mentionIds` triples (by index);
- per workId, the `year` agrees across `works`, `teams`, `authorships` and `pairs`. The count of mismatching (workId, year) pairs must be 0.

A failure is `CROSS_TABLE_MISMATCH`.

## B-15. Info items (F15)

**`WireEnum`.** `ExportLevel` and `ExportEvidenceClass` use the cross-compilable `WireEnum` pattern (`WireEnums.scala:56-58`): `sealed abstract class` plus `case object`s. **Never** a Scala 3 `enum`, which `core212` cannot compile.

**How the parity spec finds the fixture.** It compiles on the `hadoop` Test classpath. It resolves the repository root the same way existing adversarial specs resolve tracked samples, and reads `modules/spark/src/test/resources/graph-export*/` **as files**, not as classpath resources. It adds no project dependency.

**The core validator** checks only identities internal to the manifest: partition sums, partition subsets, count equalities among manifest counts, the empty-table form, and run/content agreement. Upstream counter identities are J09's (B-8), not the core validator's.

## B-16. Updated decisions for the human (replaces `12` §11)

| ID | Kind | Decision | Recommendation |
|---|---|---|---|
| **H-A** | Retention (D-J4 scope) | Confirm that the tracked S2 and S1 fixtures may hold the **full reviewed `work-v1` fields**: titles, normalized titles, DOIs, source URLs, venue IDs, record types, names and **13 (S1) and 1 (S2)** DBLP-asserted ORCID iDs, all derived from tracked samples. The alternative is a projected works table, which needs a new row contract and loses byte-for-byte parity | Confirm |
| **H-B** | Graph semantics (acknowledge) | The mention-level graph is a disjoint union of per-work cliques. Phase 6 measures on it are work and team measures. A repeated name inside one work yields a mention pair. **No name-key aggregation** | Acknowledge |
| **H-C** | Residuals (accept) | (1) Spark cannot see `REVOCATION_FAILED` (the I-G11 class). (2) No post-success upstream re-check (the I-G13 analog). (3) **An upstream withdrawn right after the commit is not detected (the I-G16 analog)**, nor is the U3-to-commit window. (4) The pre-existing `run-outcome.json` binding gap. (5) The masked digest is computed in driver memory within the 64 MiB bound (R-4J-A-1, before the 100k experiment). (6) Upstream refusals leave no run-tree record (B-6) | Accept |
| ~~H-D~~ | — | **Withdrawn** (B-5) | — |

**Not decisions, recorded:**
- **Criterion 6 is met literally** (B-6).
- **The fixture ownership follows the approved plan** (B-1).
- **J09 is standalone.** An in-pipeline J09 would change the ratified `run-completion-v1`.

## B-17. Changed rows of the criteria map (amends `12` §10)

| # | Criterion | Now met by |
|---|---|---|
| 1 | Count reconciliation | `12` §3.2, with B-3 and B-8 |
| 5, 13, 15.4 | Determinism and parity | with B-4 |
| 6 | Refuse before any write | B-6 and B-8, literally |
| 8 | Spark without `collect` | `12` §8, with B-2.2, B-11, B-12 and B-14 |
| 9 | Adversarial cases | B-2.3 |
| 14 | No absolute paths; exact fixture set | B-7 (c) |
| 15.3 | S1 fixture read by Spark | spark-engineer at 4J-D (B-1) |
