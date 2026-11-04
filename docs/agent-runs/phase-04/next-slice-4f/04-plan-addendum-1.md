# 4F plan addendum 1 (orchestrator)

**Status: PROPOSAL.** This addendum answers the planning review `03` (code-reviewer, REQUEST_CHANGES: 2 HIGH, 6 MEDIUM, 5 LOW). It amends `01` and `02`, and **where they differ, this addendum wins**. `01`, `02` and `03` are kept unchanged.

Every new fact below was read from tracked files only. Nothing under `datasets/cache/**` was read.

## B-1. The entity declarations source (finding 1, HIGH)

- **New prerequisite in step 1:** dataset-engineer derives one tracked declarations file from the cached DTD `dblp-2023-06-28.dtd`, after checking it against the manifest SHA-256 `03ec35cb…897d`.
  - It holds **general character entities only**: no parameter entity, no external entity, no markup in a value. So it passes J01's EntityTable rules (JOBS.md:149, 180-183).
  - It records the DTD's SHA-256, the DROPS DOI `10.4230/dblp.xml.dtd.2023-06-28`, and a license note.
  - It must be no larger than 64 KiB. The DTD itself is 13,134 bytes.
- **Users of that file:**
  - J01 receives it through `--declarations` (JOBS.md:339) in the module specs and the evidence runs.
  - test-engineer's independent script reads the same tracked file.
  - No component reads the cache DTD at test time.
- **H1 lifts the 4B2 ruling** "Use no cache DTD and fetch nothing" (`phase-4b2/00:64`) **for this derivation only**. The DTD is read from the cache, its SHA is verified, and nothing is fetched. The synthetic DTD stays test-only evidence (`phase-4b2/00:67`).

## B-2. Where real evidence comes from: one bounded full-stream pass instead of a prefix (findings 2 and 3, HIGH and MEDIUM)

**Tracked fact** (`phase-03/phase-3g-attempt2/05-measurement-record.json:2-6, 197-214`):
- The first 97,434 records of the dump (51,188,629 decompressed bytes) are: `incollection` 44,798, `data` 27,810, `inproceedings` 19,997, `book` 4,718, `proceedings` 99, `mastersthesis` 6, `article` 3 and `phdthesis` 3.
- There is no `www` or `person` record in that span.
- All 3 `article` records have no authors.

So a source-order prefix holds essentially **no authored journal article**, and `01` §4.1's prefix extract is withdrawn.

**Replacement: one bounded full-stream pass of the held dump** (dataset-engineer, policy `dblp-raw-shape-pass-v1`):
- **Reading:**
  - stream only;
  - the expat safety pattern of v2, with the B-1 declarations;
  - the dump SHA-256 verified first;
  - one execution.
- **Bounds:**
  - compressed: the whole file (1,107,081,001 bytes);
  - decompressed: at most 12 GiB;
  - wall clock: 1,800 s;
  - address space: 512 MiB.

  Hitting a bound is a recorded bounded stop, not a failure. A rate estimate of about 3 minutes rests on v2's 51 MB in 1.9 s. **That is an estimate, not a measurement.**
- **Outputs, all from the same single pass:**
  1. **Corpus counts** for every top-level tag, and the counts of authored and editor-only records per type, over the bytes actually read. If EOF is reached, the gzip CRC and length check of the whole stream is recorded as performed. `phase-03/human-gate.md:47` records both as unperformed today.
  2. **The raw-shape sample.** Up to 5 records per type, the first ones encountered in stream order, plus targeted shapes (`01` §4.1), retained **verbatim**.
  3. **A type-quota extract.** The first K complete records of each H2-accepted type, in stream order, copied byte for byte. They are wrapped in the dump's XML declaration, a DOCTYPE whose internal subset is the B-1 declarations, and a `<dblp>` root.
     - Its **plain size is at most 30 MiB**, below R4's `maxInputBytes` of 32 MiB, so R4 stays unchanged.
     - K is a policy parameter. The step 2 consult predicts J01, J07 and J08 work-directory bytes and runtime for the chosen K against `maxWorkDirBytes` (256 MiB) and the 180 s deadline, and lowers K until the prediction fits. Nothing is amended.
     - The extract is written untracked under `datasets/cache/derived/`, with its SHA-256 recorded.
- **Labels:**
  - The sample and the extract are "first-K-in-stream-order, NOT representative".
  - Corpus counts hold only up to the stop point, unless EOF was reached.
- **New acceptance line.** The step 1b report gives the number of **authored `article` records with a `journal`** in the sample and in the extract.
  - If it is 0, the slice stops as BLOCKED-ON, with the human as owner, before any J01 change.
  - The G1 closure may cover only the types that were actually evidenced.

## B-3. The policy label: exact sites and rules (finding 4, MEDIUM)

**Decision proposed for the consult.** One run-level label, `dblp-slice-v2`, for every v2 J01 output record. The mixed-label alternative in `01` §4.4 is **ruled out**: J01 writes one run-level `policyVersion` (PipelineDriver.scala:988).

**Known sites**, a single-valued check or constant becoming an accepted set {`dblp-slice-v1`, `dblp-slice-v2`}. The step 2 consult freezes the complete list:

| Site | Role |
|---|---|
| `IdentifierObservations.scala:57-64`, `:128-133` | J03 per-record upstream policy check |
| `IdentifierPublication.scala:200` | identifier gate |
| `IdentifierPipeline.scala:237` | records the expected upstream label. Must record the **observed** label |
| `CandidatePublication.scala:176-181`, `:309`, `:403` | candidate role→policy map, completion |
| `CandidatePipeline.scala:593` | candidate upstream check |
| `CandidateSubjectJobs.scala:680`, `:704` | J05s per-record check |
| `DblpFieldAssembly.scala:110`, `PipelineDriver.scala:988`, `DblpJobs.scala:282` (J07 copies the label into teams) | the producer side |
| `ExactIdentifiers.scala:531` (core, comment only) | domain-engineer: a Scaladoc-only update in shared core source, compiled and tested in both variants |

**Rules:**
- Completions record the **observed** upstream label, never a constant.
- **Counter correction to `01` §4.2.** `RECORD_TYPE_<tag>` already counts every R1-listed tag (JOBS.md:46, 115). It keeps counting each tag whether the record is accepted or rejected. No counter is "replaced".

## B-4. The P3 comparator for a label change (finding 5, MEDIUM)

Step 0 adds `docs/agent-runs/phase-04/phase-4f/tools/compare-regression-runs-v2.py`. It is derived from the 4E tool, and is written and self-tested before the baseline runs. For runs whose DBLP upstream changes label, in each tree separately, it does the following:
1. It substitutes `dblp-slice-v1` with `dblp-slice-v2` in the baseline tree's output lines and JSON before comparing. It compares every other byte of the output parts exactly.
2. It verifies the hash chain **in each tree on its own**: every listed file SHA-256 in `job-completion.json`, every `jobCompletionSha256` and `runCompletionSha256` binding, and the `runOutcomeSha256` checks, which 4E already does. Equality of these hashes is **not** required across trees.
3. It allows exactly one class of outcome and counter difference: the counter-catalog additions frozen at step 2. Every other counter must be equal.

The J02 runs remain byte-for-byte, with the 4E masking only. `.crc` sidecars are checked in each tree for consistency with their file, not compared across trees.

## B-5. Expectation files that change, and the Unicode LOW (finding 6, MEDIUM)

- **Closed-list candidates for test-engineer:**
  - `tests/adversarial/hadoop/src/test/resources/expected/identifier-demo.expected.json`, regenerated **only** through `expected_identifier_demo.py`;
  - the module and adversarial specs that hold the literal `dblp-slice-v1` (frozen at step 2 by grep).
- The 4E `candidate-*.expected.json` files hold no label (grep: 0 matches), so they do not change.
- **The whole-run Unicode-validation LOW is therefore not directly relevant to 4F.** It is carried to test-engineer as a separate item (`phase-4e/39` §4) and is not in 4F's scope.

## B-6. The tracked sample and dataset tests (finding 7, MEDIUM)

- **The tracked raw subset:**
  - at most 40 records, split into files of **64 KiB or less** each, **128 KiB or less** in total;
  - plus the declarations file (B-1).
  - Current sample total: 94,639 bytes. With 128 KiB plus 64 KiB added, the total stays under the 512 KiB validator cap.
- **Validator.** A verbatim raw-XML sample is a new kind. Its validator support is a dataset-engineer change to `validate_manifest.py`, with tests. The validator's hard caps are not relaxed.
- **Tests.** Each new script and the validator change get tests under `datasets/tests/`. The full dataset test suite, as documented in `datasets/README.md`, exits 0 at step 1a and again after step 1b. That is dataset-engineer's gate (docs/agents.md).

## B-7. Venue typing (finding 8, MEDIUM)

`venueIdFromName` hashes only the source and the folded name (StableIds.scala:337-341), and DBLP `venueType` is None (DblpFieldAssembly.scala:302).

The step 2 consult chooses one of:
- **(a)** populate `venueType` per type and keep separate groups, so journal and booktitle venues cannot merge. This needs no ID change if the venue grouping key includes the type;
- **(b)** a type-qualified venue ID. That is a domain-engineer change in both variants, and an ER consult is not needed, because venue is not a v1 blocking key (G-4E-1).

The orchestrator recommends **(a)**, or the narrowest equivalent that the consult confirms keeps `inproceedings` venue bytes unchanged apart from the label.

An adversarial case is added: a `journal` and a `booktitle` that share a folded name.

## B-8. Reconciliation additions (finding 9, LOW)

Additions to `01` §2:
- **README:153** ("Normalize at least three additional datasets with Hadoop MapReduce") is the most direct Phase 4 basis for N2. README:2823-2826 is the corresponding final-evaluation line.
- **N8, required and not implemented.**
  - S3 input and output prefixes for each job's documentation (README:2207). JOBS.md:20 says "Not set".
  - The "S3 curated MapReduce output" (README:1186).
  - Both wait on SP-RAW-BUCKET (infra-engineer, Terraform, human). This is not a 4F item, and it is added to `01` §6.
- **Optional:** the `executeGuarded` comment item (`phase-4b2/21:60-62`) in PipelineDriver. **Include it in 4F**, because F7 touches the same driver.

## B-9. H2 and `data` (finding 10, LOW)

- **Why reject `data`.** DBLP `data` records describe research data and software artifacts, not publications. The assignment's analysis is publication coauthorship (README:154-, 1135-1139, team and pair expansion "for every paper"). Accepting `data` would turn artifact creators into coauthor pairs.
- **Effect.** `data` stays rejected and counted. 27,810 of the first 97,434 records are `data` (`phase-3g-attempt2/05`).
- **Separate reporting.** Editor-only and zero-author works are reported separately in every 4F count. They are **not counted toward** the 100,000-work integrated-run minimum (README:461).

## B-10. H1 consequences, stated (finding 11, LOW)

H1 now explicitly authorizes:
- **(a) Raw records in Git.** Verbatim raw DBLP records, including author names and `orcid` attributes, committed under `datasets/samples/dblp-raw/`: up to 40 records and 128 KiB, in files of 64 KiB or less. This exceeds the earlier human sample cap of 20 records and 64 KiB for DBLP (manifest :176-177; retention under `phase-03/human-gate.md:32`).
- **(b) A decompressed derived extract.** The type-quota extract (B-2), at most 30 MiB, plain XML, untracked under `datasets/cache/derived/`. The `next-slice-4c/05:16` outline had said "No decompressed copy is written".
- **(c) The declarations derivation** (B-1), which lifts the 4B2 "no cache DTD" ruling for that one purpose.
- **(d) The full-stream pass** (B-2), within its stated bounds.

## B-11. Entity-resolution confirmation (finding 12, LOW)

Step 2 adds a **read-only entity-resolution-engineer confirmation**. Widening J05/J06 input to the H2 types, through the candidate gate's label set, changes no key or feature semantics under the D1 refinement.

`candidate-features-v1.md:125` reasons from "DBLP `inproceedings` mentions". ER either confirms the policy holds for the H2 types, or names a needed v2 label. If it names one, the change is out of 4F scope and the candidate-gate widening is dropped. J05/J06 would then keep accepting `dblp-slice-v1` runs only.

## B-12. Recommendations for the decisions that block Phase 4 completion (finding 13, LOW)

N2 is the largest hard requirement left (README:153, 437, 2823, 2846). The human should start it **in parallel with 4F**:

| Decision | Recommendation | Effect |
|---|---|---|
| Crossref acquisition | Issue a dataset-engineer **planning** order now for a bounded Crossref route keyed by DBLP DOIs (the manifest's `selected_subset_rule`, PROPOSED). DBLP DOIs then come from a J01 run over the 4F extract, or later over the dump. Execution needs a separate human order with network caps | A real Crossref sample large enough to specify a J02 Crossref normalizer (slice 4G) |
| ORCID route (DEC-3), then G2 | Decide DEC-3 after dataset-engineer confirms the anonymous public endpoint and its terms from official pages. Keep the existing scoped choice (public works metadata, iDs present in DBLP or OpenAlex) | Unblocks G2 shape evidence, then an ORCID normalizer |
| The third additional dataset | Keep Crossref and ORCID as the plan, which is the README:451 recommended minimum: OpenAlex, ORCID, and Crossref or Semantic Scholar. Name a contingency now, in case DEC-3 stays blocked:<br>• **Semantic Scholar** is in that recommended set, but its datasets API needs an API key, which must come from AWS Secrets Manager or an approved placeholder under CLAUDE.md;<br>• **OpenCitations** (README:443) offers open downloads keyed by DOI, but README:451 calls it an optional enrichment, not core to the coauthorship analysis. Its terms are unconfirmed.<br>The orchestrator recommends Semantic Scholar as the contingency, for analytic value, subject to the key and its terms. The human chooses | Guarantees "at least three additional datasets" without depending on ORCID access |

## B-13. Amendments to `02` (work order)

- **Step 0:** also writes and self-tests `compare-regression-runs-v2.py` (B-4) before the baseline.
- **Step 1a:**
  - policies `dblp-raw-shape-pass-v1` (B-2) and the declarations derivation (B-1);
  - the scripts;
  - the validator change and the dataset tests (B-6).
  - Gate: code-reviewer APPROVE, **and the dataset test suite exits 0**.
- **Step 1b:**
  - the single pass;
  - the declarations file;
  - the tracked subset (B-6);
  - the untracked extract;
  - the manifest registration;
  - the B-2 acceptance line.
  - Gate: `validate_manifest.py` and the dataset suite exit 0, plus manifest review.
- **Step 2:**
  - adds the entity-resolution-engineer confirmation (B-11);
  - freezes the label sites (B-3), venue typing (B-7), K and the run-size prediction (B-2), and the counter additions;
  - freezes the closed list, including `identifier-demo.expected.json` and the literal-label specs (B-5), and the core comment (B-3).
- **Step 3:** adds the `executeGuarded` comment item (B-8).
- **Step 4:** regenerates `identifier-demo.expected.json` by its script. The Unicode LOW is **removed** from 4F (B-5).
- **Step 5:**
  - the type-quota extract run replaces the prefix run;
  - P3 uses the v2 comparator;
  - it reports the authored-article count (B-2) and separate editor-only and zero-author counts (B-9).
- **Owner of the core comment edit:** domain-engineer, as a one-line step, compiled and tested in both variants. It does not need the ER consult, because it is a comment only.
