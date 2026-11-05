# Phase 4H plan: measure what Crossref adds to DBLP on the existing cohort (orchestrator; proposal)

**Authority:** `00`. **Inputs:** `01` (baseline, trace, refusal sites), `02` (orders), `03` (consults and reconciliation), `phase-4g/38` §3.3.

Nothing here is implemented, and nothing is authorized until the human decides §9.

**Build variants:**
- `modules/hadoop` and `tests/**` are Scala 3 against `core`.
- **No `modules/core` change is proposed.** Both `core` (Scala 3) and `core212` (Scala 2.12) must stay byte-unchanged, and `sbt check` exercises both.

## 1. The slice

**Measure, offline, on the existing 28 DOI-joined pairs**, what Crossref adds to the stored DBLP J01 records:
- per field and per distinct DBLP work;
- using the linkage path the assignment prescribes, exact DOI through J03 and J04 (README:520, :2216-2228).

**The slice is:**
1. **Join enablement:** J03 and J04 accept one CROSSREF source upstream.
2. **Two identifier runs:** IR-S2 (the S2 J01 run with the Crossref J02 run) and IR-S1 (the S1 J01 run with the Crossref J02 run).
3. **A measurement report** over the two committed identifier runs, under a frozen, ER-ratified field-comparison rule.

**Not in 4H:**
- new acquisition, ORCID acquisition (H-OR) or cache reads;
- J05 and J06 (the candidate run);
- J09 or Spark;
- any merge of Crossref values into DBLP records;
- author alignment;
- any change to J01, J02 or core.

**What "new" means:** new relative to the **stored J01 work-v1 record**, not to the DBLP source.

**What J1 is not:** J1 = 28 holds by construction, because the cohort DOIs were drawn from these DBLP works. It is not a match rate or a linkage yield, and the cohort is not representative.

## 2. Join enablement (the narrowest change; hadoop-engineer)

Identifier-only additions. **No shared set or candidate file is widened** (`03` C-H).

| File | Change |
|---|---|
| `IdentifierObservations.scala` | add `acceptedSources(role)`: SN gives {OPENALEX, CROSSREF}. Add `policiesFor(role, source)`, which pairs OPENALEX↔`openalex-slice-v1` and CROSSREF↔`crossref-slice-v1`. `checkOrigin` checks `context.sourceType` and its paired policy. `acceptedPolicies` and `expectedSource` stay as they are; they remain the candidate's OpenAlex pin |
| `IdentifierJobs.scala` | a source job key; the task fails if it is missing or not accepted |
| `IdentifierPipeline.scala` | `IdentifierRunParams.sourceType` (default OPENALEX); `checkUpstreamSet` refuses a source that is not accepted with UPSTREAM_SET_INVALID before any write; the bound source, the paired policy and the job key |
| `PublicationGate.scala` | new `openSourceEvidenceOf(…, source)` and `openIdentifierUpstream(…, source, …)`, used by the identifier driver, the in-run check and `openIdentifier`. **`openUpstream` and `openSourceEvidence` are unchanged** |
| `IdentifierPublication.scala` | `RunOutcomeReader.source(…, source = OpenAlex)`. The codec checks `acceptedSources(role)` and `policiesFor(role, source)`. **If H-2 is approved:** a new `UpstreamRoles.identifierEvidenceClasses(DBLP)` = {REAL_RESERIALIZED, SYNTHETIC, REAL_RAW_EXTRACT}, used only by the identifier codec and opener. `evidenceClasses` at :89-97 is unchanged, because the candidate run delegates to it |
| `LocalIdentifierRunner.scala` (test classpath) | `--source-type`, default OPENALEX; existing commands are unchanged |
| `PipelineDriver.scala` | doc text only, if H-2 |
| `JOBS.md` | the J03/J04 section: the source and policy pairing, R4 if approved, J1 by construction, and the separation rules |

**Unchanged:**
- labels `exact-identifier-v1` and `identifier-run-completion-v1` (H-1);
- J04 rules;
- R5, at most one upstream per role;
- the identifier evidence-class derivation (H-3).

## 3. The field-comparison rule

Labelled `dblp-crossref-field-comparison-v1`. Owned and written by entity-resolution-engineer under `modules/entity-resolution/policy/`, and ratified by the human (**H-6**). It is **measurement-only**: J05, J06 and Phase 5 never consume it, and no name reuses a `candidate-features-v1` feature name.

### 3.1 Classes per (DBLP work, field)

| Class | DBLP value | Crossref value |
|---|---|---|
| `NEW` | absent | present |
| `REPEATED` | present | present, equal under the field rule |
| `CONFLICTING` | present | present, different under the field rule |
| `DBLP_ONLY` | present | absent |
| `BOTH_ABSENT` | absent | absent |
| `NOT_COMPARABLE` | present | present, and the rule declares the pair not comparable |

- **Scalar fields** (year, title, venue, recordType, authorCount): exactly one class per work, so the classes sum to J1 per field.
- **The ORCID set** is a set comparison, so one work can be in several classes (§3.3). Its counts do not sum to J1.

### 3.2 Field rules and missing values (work level; no author alignment)

| Field | DBLP source | Crossref source | Present when | Rule |
|---|---|---|---|---|
| `year` | J01 `year` | J02 `year` (from `issued` only, `phase-4g/16`) | non-null integer | integer equality |
| `title` | J01 `normalizedTitle` | J02 `normalizedTitle` | always on both sides (a required field). A missing title is DEFENSIVE and fails closed | Remove **at most one** final U+002E, then trailing whitespace (`TextNormalization.isWhitespace`), on **both** sides, then exact code-point equality. No other folding. REPEATED splits into `REPEATED_EXACT` and `REPEATED_AFTER_FOLD` |
| `venue` | J01 `venueId` | J02 `venueId` | non-null | **Presence only.** Both present is `NOT_COMPARABLE`, never REPEATED or CONFLICTING. IDs hash different source strings |
| `recordType` | J01 `recordType` | J02 `recordType` | non-null | the closed table in §3.4; any unlisted pair or type is `NOT_COMPARABLE` |
| `authorCount` | J01 `authors` length | J02 `authors` length | length > 0 (**zero is absent**, H-6b) | integer equality |
| `orcidSet` | the distinct normalized ORCIDs of the work's J03 `orcid` observations (DBLP mentions) | the distinct normalized ORCIDs of J03 `orcid` observations on the Crossref work's mentions. J02 assertions are the source; J02 `sourceAuthorIds` are always empty | a non-empty set; values that do not normalize are absent | per value: in both sets is REPEATED; Crossref only is NEW; DBLP only is DBLP_ONLY. Both sets empty is BOTH_ABSENT. **No CONFLICTING at work level** |

### 3.3 Work level against author alignment

**Measured in 4H, at work level:**
- `year`, `title`, `venue` presence, `recordType`, `authorCount`;
- the work-level `orcidSet`, which carries no identity claim.

**Not measured; needs author alignment, deferred** (`03` C-ER §5; UNALIGNED would be an abstention, not a conflict):
- per-author ORCID agreement or conflict;
- attributing a NEW ORCID to a particular author;
- author-name agreement, including homonym suffixes, initials and inverted order;
- author order.

**Why the set comparison is limited:** it cannot detect per-author conflicts. Two different ORCIDs at one position appear as one NEW plus one DBLP_ONLY.

### 3.4 `recordType` table (measurement-only; H-6c)

R = REPEATED, C = CONFLICTING, NC = NOT_COMPARABLE. Rows are DBLP, columns Crossref.

| DBLP ↓ / Crossref → | journal-article | proceedings-article | book-chapter | book | reference-book |
|---|---|---|---|---|---|
| article | R | NC | NC | C | C |
| inproceedings | NC | R | NC | C | C |
| incollection | NC | NC | R | C | C |
| book | C | C | NC | R | R |
| proceedings | C | C | NC | NC | NC |
| phdthesis | C | C | NC | NC | NC |

**Unlisted** DBLP types (mastersthesis) and Crossref types (for example `posted-content`) are NC.

## 4. J1 to J5

**Inputs:** two committed identifier runs.
- **IR-S2:**
  - the S2 J01/J07/J08 run, REAL_RESERIALIZED, snapshot `2026-10-03`;
  - the Crossref J02 run, REAL_API_SAMPLE, snapshot `crossref-doi-cohort-2026-11-04`.
- **IR-S1:**
  - the S1 J01/J07/J08 run, REAL_RAW_EXTRACT with the declarations DTD, snapshot label per H-4;
  - **the same** Crossref J02 run.
- **Read through the gates:** J04 `groups` and `conflicts`, J03 `observations`, J01 `works`, and J02 `works` and `assertions`. Every file is read via its hash-bound completion (§8).

**Base set B:** the distinct DBLP workIds, across both runs, with **at least one J03 `doi` observation**. Planning read: 29, that is 24 + 5.

| # | Definition | Unit | Denominator |
|---|---|---|---|
| **J5** | **DOI join conflicts.** The distinct DOIs, and the DBLP workIds excluded, where any of these holds: (a) a J04 DOI group has 2 or more DBLP subjects; (b) a group has 2 or more CROSSREF subjects; (c) a DBLP work has 2 or more DOI keys and any of them is in a Crossref-bearing group (H-6d: excluded, never classified); (d) one CROSSREF subject is grouped with DBLP works in both runs; (e) any J04 `conflicts` line on a `doi` key of a bound subject. **A DBLP workId bound in both runs refuses the whole measurement** (fail closed; H-6e). An oversize group (`members=[]`) also refuses | DOI, and DBLP workId | reported as lists and counts. Planning read: 0, which is an input property (`phase-4g/38` D12), not a join result |
| **J1** | The distinct DBLP workIds in B that are members of exactly one J04 `doi` group, that group having exactly one DBLP and exactly one CROSSREF subject, after J5 exclusion (H-6f) | DBLP workId | **|B|**. The B works with no Crossref group are listed (planning read: 1, the pilot-DOI work) |
| **J2(f)** | the J1 works whose class for field f is (or, for `orcidSet`, includes) `NEW` | DBLP workId | J1 |
| **J3(f)** | as J2, for `REPEATED`; title also reports `REPEATED_EXACT` and `REPEATED_AFTER_FOLD` separately | DBLP workId | J1 |
| **J4(f)** | as J2, for `CONFLICTING` | DBLP workId | J1 |
| **J2, J3, J4 totals** | **set unions**, never sums: `|⋃_f J2(f)|` and so on, over F_total = {year, title, recordType, authorCount, orcidSet}. **`venue` is reported but excluded from F_total** (H-6a). A variant total with venue is also reported, labelled | DBLP workId | J1 |
| **Profile** (no double count) | each J1 work goes to exactly one bucket, first match wins: has a CONFLICTING value; else has a NEW value; else has a REPEATED value; else none. The buckets sum to J1 | DBLP workId | J1 |

**Also reported, always:**
- per field, every class count (`NOT_COMPARABLE`, `DBLP_ONLY` and `BOTH_ABSENT` are never dropped);
- the J04 ORCID groups between DBLP and Crossref mentions, as **provider-asserted agreement only**.

**Planning observations, not expected values** (C-ER and C-T reads agree; the rules are not tuned to them):

| Field | Classes |
|---|---|
| year | R 22, C 5, DBLP_ONLY 1 |
| title | R 21 (7 exact + 14 after fold), C 7 |
| venue | NEW 4, NC 18, BA 6 |
| recordType | R 17, NC 11 |
| authorCount | R 16, BA 12 |
| orcidSet | R 1, DBLP_ONLY 7, BA 21 |

The J2 total excluding venue is 0 (including venue, 4). The J4 total is 12.

## 5. Independent expected-value checks (test-engineer)

**The generator, `tests/adversarial/hadoop/tools/expected_crossref_enrichment.py`:**
- standard library only, run as `python3 -I -B`, with `--check`;
- fail-closed on any undetermined path;
- a hash-bound allowed-input list.

**Allowed inputs:**
- `dblp-types-raw.expected.json` (`e16d1eb1…`);
- the S2 XML;
- Crossref `part-01` (`0835aa50…`), cross-checked against `crossref-demo.expected.json` (`ffab569c…`);
- the frozen §3 policy file (by hash);
- `git show cd53f45:modules/hadoop/JOBS.md`.

**Forbidden:** `modules/**` source, `experiments/**`, any 4H diff, any run tree.

**Outputs:**
- `…/expected/crossref-enrichment.expected.json`:
  - per identifier run, the J03 observations and counters, the J04 groups and conflicts with counters, and the evidence classes;
  - then the J1 to J5 measurement, the per-field class counts and the profile;
  - **Content rule (H-7):** IDs, classes and non-text scalars (year, recordType, counts) only. Title keys and ORCIDs appear as SHA-256 of the compared key, so no Crossref text is repeated in Git.
- `crossref-enrichment-vectors.independent.json`, with the 20 hand-checkable vectors V1 to V20 (`03` C-T), including V17 (no double count) and V11 to V16 (J5 and refusals).
- A `tests/contracts` characterization vector for a CROSSREF exact-identifier observation. It passes **before and after**, which supports "no core change".

**Recording, as in 4G `23`:**
1. After the §3 policy is ratified and hashed;
2. **before any 4H implementation exists**, with `git status --porcelain modules/hadoop modules/core` empty;
3. record the hashes under `next-slice-4h` → `phase-4h/gates/t-record/`;
4. `--check` exits 0; a regeneration is byte-identical; a negative `--check` exits 1.

## 6. Separation rules (stated in JOBS.md and in the policy file)

- **S1:** DOI equality from J04 groups is the only pairing rule. No field class confirms, vetoes or ranks a pair, and J5 is never resolved by field agreement.
- **S2:** the measurement output holds IDs and classes only. No match-candidate records, `md1` IDs, scores, thresholds, confidences or clusters. Phase 5 does not read it without an ER consult.
- **S3: J05 and J06 are unchanged and keep refusing Crossref**, with tests that the refusal happens before any write:
  - a Crossref source run;
  - a Crossref-bound identifier run;
  - a REAL_RAW_EXTRACT-derived identifier run.
- **S4:** `blocking-key-v1` and `candidate-features-v1` are unchanged.
- **S5:** ORCID acquisition stays separate. 4H uses only ORCIDs already present in J01 and J02 outputs, and the 4H output is not an H-OR selection list.
- **S6:** wording is "DOI-joined pair", "provider-asserted" and "agreement". Never "same author", "matched", "match rate" or "linkage yield".
- **S7:** abstentions (NOT_COMPARABLE, J5) stay visible.

## 7. Preservation tests

**Strict comparator, `phase-4g/tools/compare-strict.py` (`16c61714…`), reused unchanged:**
- 4H copies of the run tools: BASE `cd53f45`, paths under `target/4h`, RunId prefix `run-4a…` (valid hex).
- **Baseline at `cd53f45`, before any edit:**
  - the regression set (DBLP real and fixture, OpenAlex, OpenAlex identifier; each at R=1 and R=2);
  - the 6-run candidate demo;
  - Crossref J02 at R=1, R=2 and a rerun;
  - S1 J01 at R=1 and R=2.
- **After:** the same tools, with problems=0. Byte-identical runs: OpenAlex J02, Crossref J02, and the OpenAlex identifier runs, including manifest, completion and outcome.
- **The self-test** is re-run on the 4H baseline, plus a new case **n7**: one Crossref J02 line edited and re-sealed must exit 1.

**Byte-unchanged against `cd53f45`, with each generator's `--check` at exit 0:**
- every existing expected file and generator: identifier-demo, openalex-demo, crossref-demo, the dblp-types trio, the candidate expected files, the `tests/contracts` generators;
- all of `modules/core`, J01, J02, and the candidate sources.

**Identifier runs (new; no baseline):**
- IR-S2 and IR-S1 at R=1 and R=2, plus a same-RunId rerun, are compared with the expected file;
- the before-change REFUSED outcome is recorded as evidence.

**Module and adversarial tests:**
- **CrossrefDownstreamRefusalSpec:**
  - T-R1 keeps its `openUpstream` WRONG_SOURCE assertion; the J03 half flips to success;
  - T-R2 and T-R5 are kept;
  - T-R3's J03 half flips;
  - T-R4 is kept, and its mirror plus a policy-forgery case are added.
- **Also must pass:**
  - a mismatched source and policy is refused;
  - a second source or DBLP upstream gives UPSTREAM_SET_INVALID;
  - P1 to P6 (`03` C-T §4);
  - determinism C1 to C6.
- **If H-2 is approved:**
  - `DblpRawExtractEvidenceSpec.scala:96-114` (hadoop) and `LabelPrescanAdversarialSpec.scala:318-334` (test-engineer) are re-targeted, each with an explicit candidate pin added;
  - the candidate RAW refusal tests are kept byte-unchanged.

## 8. The measurement report (H-5; recommended option C)

**Option C (recommended):**
- **What:** a hadoop-owned report on the **module test classpath**, `LocalEnrichmentReport.scala` with a spec, like `LocalIdentifierRunner`.
- **How it reads:**
  - it opens each identifier run only through the public `openIdentifier`;
  - it reopens the recorded upstreams through their gates with the recorded hashes;
  - it re-hashes every file it parses (J01 `works`, J02 `works` and `assertions`, J03 `observations`, J04 `groups` and `conflicts`) against its hash-bound completion;
  - it requires both runs to name the same Crossref run.
- **Output:** one JSON report under `target/4h/` with the §4 figures and per-work IDs and classes (§5 content rule), plus the §3 policy hash and both identifier RunIds as provenance.
- **Gate:** runs inside `sbt check` through its spec.
- **Not needed:** a production run protocol and a core record.

**Rejected alternatives:**
- **A:** a new production job and core record, about the size of `IdentifierPipeline` plus domain work.
- **B:** an `experiments/**` tool, which would sit outside `sbt check` and would re-implement every gate check (`03` C-T R-1).

## 9. Human decisions

| # | Decision | Recommendation |
|---|---|---|
| H-0 | **Course HQ clarification.** No text exists in the repository or the pinned reference | supply it if it says more than `phase-4g/37`; otherwise confirm `37` and `38` §3.3 stand in for it |
| H-1 | Keep `exact-identifier-v1` and `identifier-run-completion-v1`; only the allowed upstream values widen | keep |
| H-2 | Accept REAL_RAW_EXTRACT J01 runs as DBLP upstreams **for identifier runs only**. This partly reverses `phase-4f/39` R-3c. The candidate run stays refused. Without it, only IR-S2 runs: 4 works | approve, identifier-only |
| H-3 | An identifier run over a raw-extract upstream keeps the derived class REAL_SAMPLE_DERIVED; the DBLP upstream's own class is recorded in the completion | approve |
| H-4 | S1 snapshot label `2026-10-03-raw-s1`; identifier labels `<dblp>__crossref-doi-cohort-2026-11-04` | approve |
| H-5 | Measurement placement | **C**: a test-classpath report inside `sbt check` |
| H-6 | Ratify the §3 policy, written by entity-resolution-engineer **before** the expectations: (a) venue excluded from the totals and reported separately; (b) zero authors is absent; (c) the §3.4 table, including book↔reference-book as REPEATED; (d) a multi-DOI DBLP work is J5, never classified; (e) a workId in both runs refuses; (f) J1 is counted after J5 exclusion | approve as listed |
| H-7 | The expected file and report hold IDs, classes and non-text scalars, with titles and ORCIDs as hashes; no Crossref text is repeated in Git | approve |
| H-8 | Authorization for 4H implementation (`05`), in stages, with its gates | — |

## 10. Limitations carried

- 28 pairs; the cohort is not representative; J1 holds by construction.
- The year comes from Crossref `issued` only, so the 5 year conflicts are source disagreements, not errors.
- Title CONFLICTING includes known rendering differences: subtitles, markup, one verbatim entity.
- "NEW venue" means a series name that DBLP holds but J01 does not store.
- There is no author-level comparison.
- The 2 Crossref ORCIDs are `authenticated-orcid` false.
- The S2 title derivation in the generator is the one J01 field re-implemented without a tracked cross-check (C-T R-3).
- Local runs only; no EMR.
