# 4F step 2: frozen design, addendum 1 (orchestrator; answers `23`)

**Precedence: this addendum, then `22`.** `22` is unchanged. Each A-item answers the finding with the same number in `23`.

## A-1. PublicationGateSpec (F1)

Add `modules/hadoop/src/test/scala/scholarchain/hadoop/PublicationGateSpec.scala` to `22` §7 row 3, for the assertion at :74 only. Under v2 the fixture run has no `rejects` part, so the assertion changes to expect none. Its intent, that the gate exposes the run's outputs, is kept.

## A-2. Code-reviewer gate after 2c (F2)

`22` §5 and §10 gain one gate. **After s2c-check, code-reviewer reviews step 2c (domain-engineer) and T2 (test-engineer). APPROVE is required before step 3.** That is the order `06` C-7 and `19` D4 require.

## A-3. A candidate label problem before any write is REFUSED (F3, option a)

This replaces `22` §4's "FAILED before any write".
- **Candidate driver.** A label problem found in the candidate prescan is **REFUSED `UPSTREAM_REFUSED`**, with the INTEGRITY reason in the detail: `UNSUPPORTED_UPSTREAM_POLICY` or `UPSTREAM_DECODE_FAILED`, and the offending file. It creates no run directory and writes nothing.
  - This follows the driver's existing mapping of pre-write problems to REFUSED. For example, UpstreamChangedDuringScan becomes REFUSED UPSTREAM_REFUSED (CandidatePipeline.scala:2053-2069).
  - A test asserts the refusal and that no run directory exists.
- **Identifier driver.** It keeps FAILED INTEGRITY. Its prescan runs after the run directory is created (IdentifierPipeline.scala:874, :1065-1069), so run-outcome.json is written, as for its other prescan failures.
- **JOBS.md** documents both behaviours and the asymmetry (J03 FAILED with an outcome; J05 REFUSED with nothing written), within the A-4 ranges.

## A-4. The JOBS.md edit scope (F4)

This replaces `22` §7's JOBS.md cell. hadoop-engineer may edit **only** these places in `modules/hadoop/JOBS.md`; all other text stays byte-identical:

| Place | Why |
|---|---|
| The J01 sections (:29-73, including R1 :44-46 and rows 5 and 17) | Types, venue source, editors |
| The common Counters table :100-129 (including :127 "on every parsed `inproceedings`") | 8 new counters; the LINK scope |
| :261 | F8 peak wording |
| :287-293 | F7 foreign completion |
| :665 | the `dblp-slice-v1` / `openalex-slice-v1` sentence becomes the accepted set |
| :692 | "under (DBLP, `dblp-slice-v1`)" |
| :783 | identifier completion "its role's … policy" is now the observed label |
| :814 | "implied by `dblp-slice-v1`" |
| :859 | the UPSTREAM_SET_INVALID and UPSTREAM_SET_INCONSISTENT definitions (A-3, A-7) |
| :913 | the J05s mapper policy check |
| :1016 | gate rule 5 |
| New prescan paragraphs inside the J03 and J05 sections | A-6 |

If any other line of JOBS.md must change, it is BLOCKED-ON with that line named.

## A-5. The fixture rule, made precise (F5)

The comparator option `--fixture-runs fixture-r1,fixture-r2 --fixture-expected <dblp-types-fixture.expected.json>` applies, after label normalization at the enumerated fields:

1. **Baseline lines kept, in order.** Every baseline output line is present in the after tree, and the baseline lines keep their relative order within each part file. The new lines may be interleaved, for example W|…0002 falls between …0001 and …0003.
2. **Exactly the expected extra lines.** The extra lines in the after tree are exactly those that the expected file gives for the two newly accepted article keys (work-0002, work-0005): works, mentions, J07 teams and authorships, and J08 pairs. No more and no fewer.
3. **Only the enumerated parts disappear.** The baseline `rejects` part disappears, and no other part may disappear.
4. **Counters:**
   - **Absent equals 0 only for these enumerated disappearing counters:** J01 `REJECTED` and `REJECT_UNSUPPORTED_RECORD_TYPE`. CounterTally skips 0 (DblpCounters.scala:118-119).
   - **Every other counter delta must equal the expected file:**
     - J01 ACCEPTED 4→6, MENTIONS 8→12, PUBLISHED_MENTIONS 8→12, PUBLISHED_WORKS 4→6, AUTHOR_ORCID_ASSERTIONS +2, DOI_NOT_SHAPED +2, LINK_VALUES_INSPECTED +3;
     - J07 INPUT, ACCEPTED and TEAMS 4→6;
     - J08 INPUT and ACCEPTED, and EMITTED_PAIR 5→7.
     - test-engineer's expected file is authoritative for exact values.
5. **Outcome scalars:** `teams` 4→6 and `pairBudget` 5→7, from the expected file. Every other outcome field is compared under the existing masks.
6. **Binding:** the expected file names the runId and snapshot it applies to, and the comparator refuses a mismatch.
7. **Hash chains and `.crc`** are verified per tree, as before.
8. **Self-test before use:** a fixture-tree case passes. Each of these is detected:
   - a changed baseline line;
   - a missing baseline line;
   - a reordered baseline line;
   - a stray extra line;
   - a wrong counter delta;
   - a broken binding (a part changed without its listing).

## A-6. The prescan, specified completely (F6)

**Scope.** The rule applies only to a bound **DBLP_EXTRACT** upstream. An identifier run with only a SOURCE_NORMALIZE upstream stays legal (IdentifierPipeline.scala:330-334). The SOURCE_NORMALIZE `policyKey` value is the constant `openalex-slice-v1`.

**Labels collected.** From every DBLP upstream file the driver reads and hash-checks in the prescan (the J01 `works` **and** `mentions` parts), the prescan collects every `provenance.policyVersion` present on each line:
- the work's own label;
- each embedded `authors[].provenance.policyVersion` label;
- the mention-line label.

The run's observed label is the **single** distinct value. A work-v2 with mention-v1 mix is therefore caught before the manifest is written.

**Decision order** (the first that applies wins):
1. per-file size and hash check (a mismatch wins, as today);
2. the record-limit refusal;
3. the line-size refusal (a line above `maxRecordBytes` is never decoded);
4. zero DBLP `works` lines (A-7);
5. a decode failure;
6. the label: missing, more than one distinct value, or outside {v1, v2}.

Steps 5 and 6 give the outcomes of `22` §4 for the identifier driver, and A-3 for the candidate driver.

## A-7. The zero-works refusal, stated as a behaviour change (F7)

- **New behaviour:** an identifier or candidate run whose bound DBLP_EXTRACT upstream has **zero `works` lines** is REFUSED `UPSTREAM_SET_INVALID` ("no works line, so no DBLP label can be observed").
- **What it removes:** this was previously a legal path. J01 publishes empty outputs (PipelineJobsSpec.scala:330), and an identifier run over them was not refused.
- **Outputs:** J03 writes run-outcome.json, as for its other prescan refusals. J05 writes nothing.
- **Documentation:** the JOBS.md :859 definition of UPSTREAM_SET_INVALID is widened to say so (A-4).
- **Tests:** one per driver.

## A-8. §1 wording (F8)

Replace `22` §1 "the new … entry passes the raw-sample rules: verbatim offsets and SHA-256 …" with this text:
- the new entry passes the validator's raw-sample rules: the part bytes are **consistent with the sidecar's recorded offsets and SHA-256**, and the declarations, sidecar agreement and caps are checked;
- the validator **never reads the dump**, so verbatim origin is **not re-proved offline**. It rests on the step 1b pass record (`11`, `12`).

## A-9. Expected re-cut SHA-256 values (F9; from the C-DS hand-back, `18`)

| k | Expected SHA-256 of `recut_dblp_extract.py --execute-recut --k k` (default types, `data` excluded) |
|---|---|
| 500 | `253fa18051df08c3164d2f06f0c9fd18e50492c0ff90733f67d20b704d5a71bf` |
| 1000 | `4f550c0bc72fb3060b31952fcfcda572bb616e0e1a5637a837f3131ea667f6eb` |
| 2000 | `2b96c739678f4376a6304426716584701322d7f43a9ff94fa4bc1bf13c634ece` |
| 3000 | `7f1d3ae57465362adc128574e690e4bbbb97fddccc8b804b6b1bc811394cef8f` |
| 4000 | `337c2ed8a77d2eb04b307e141605f45764aa0af8c9937fc88c8a835c714fcf3e` |
| 5000 | `2bf30fa85f8de64b0804e42e1fec329d7ebe42b4dbbc525d70dd69542e53ee0e` |
| 10000 | `04a8cf09b1d792115cd473d5c839caa3c3ab0cabe92c6671eae544e18d72b21e` |

A step 5 re-cut whose SHA-256 differs from this table **stops** the step, and is reported.

## A-10. k-run criteria restored, a stop rule, and bounds (F10)

**For the chosen k (3000, or 2000):**
- J01→J08 runs at **R=1 and R=2**, with equal output multisets (C3, candidate run ID masked; `01` §3.4 item 4).
- The report gives:
  - counters per type, from `works.recordType`;
  - reject reasons;
  - the maximum team size;
  - the largest pair expansion;
  - the **`oversize-teams` count**;
  - the **J01 venue group sizes** (records per venueId, maximum and distribution);
  - editor-only and zero-author works, separately (`22` §3).
- **Count check against `18`.** The orchestrator compares the k-run's J01, J07 and J08 counts with the C-DS statistics for that k (records per type, direct authors as mentions, the sum of n(n−1)/2 as pairs, editor-only records), as `20` T1 §6 proposes:
  - exact when J01 rejects no record of an accepted type;
  - otherwise exact after subtracting the authors and pairs of each rejected record, each of which is listed.
- **maxXmlDepth (32, IngestBounds.scala:80)** was not measured by `18`. The calibration runs at k=500 and 1000 exercise it on real records.

**Stop rule.**
- If the calibration predicts a breach at k=3000, use k=2000.
- If k=2000 also breaches any bound, or any run is REFUSED or BOUND_EXCEEDED on an unchanged R4 bound (including maxXmlDepth), **stop and report**. No smaller cut beyond 2000 is taken without a new decision, and no bound is raised.

## A-11. T2 independence and demo regeneration (F11)

**D1 text completed.** The SourceType wire literals are `"DBLP"` for `SourceType.Dblp` and `"OPENALEX"` for `SourceType.OpenAlex`, the values the existing vectors use.

**T2 independence.** test-engineer must **compute** every journal-venue ID from the D1 text, and must not copy the provisional values in `19`/`22`. Its spec compares the computed values with core. The provisional values may be used only after the fact, as a disagreement check, and only after the T2 file's SHA-256 is recorded.

**`22` §7 row 4 gains** the `20` T3 procedure for `identifier-demo.expected.json`:
1. `--check` on base;
2. edit `DBLP_POLICY` and add `--dblp-policy`;
3. a byte-identity proof with `--dblp-policy dblp-slice-v1` against the base file;
4. regenerate with the defaults, `git diff --numstat` = `6 6`;
5. the field-scoped v1 substitution equals the base;
6. `--check`.

## A-12. G1 shapes, mapped or counted-only (F12)

The step 5 closure statement labels each shape:
- **Mapped** into work, mention or venue fields: entity references (in titles and names), title markup (title text), homonym-number names (rawName and normalizedName), author `orcid` (sourceAuthorIds), several `ee` (sourceUrls and DOI), `journal` (venue), an authored article with a journal.
- **Counted only:** `editor` (EDITOR_NAMES), `crossref` (CROSSREF_ELEMENTS), `ee type` (UNMAPPED_ATTRIBUTE), `cdate` (UNMAPPED_ATTRIBUTE, one record in the whole stream), `rel` (REL_ELEMENTS, evidenced only in rejected `data` records, so not eligible; `22` §9).
- **Not found:** `multiline_title`, which stays under G1.
