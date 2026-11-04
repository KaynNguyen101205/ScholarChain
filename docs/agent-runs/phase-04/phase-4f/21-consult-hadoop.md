# 4F step 2 consult C-H: hadoop-engineer (summary, recorded by the orchestrator; the full text is in the agent's hand-back)

**Read-only.** No sbt, tests, jobs or network, no repository write, and no `datasets/cache/**` read. The byte arithmetic was one stdin `python3 -I` run that wrote no file. Every code claim cites file:line in the current tree.

## H1. J01 rules for the seven H2 types

- **Record types.** `DblpRecordTypes` (DblpFieldAssembly.scala:327-344): Accepted becomes the seven H2 types, and Unsupported becomes {www, person, data}. Listed is unchanged (10 tags), so `RECORD_TYPE_<tag>` is unchanged. The extractor match is at DblpRecordExtractor.scala:170-175.
- **recordType** = `Some(parsed.tag)` (:291). inproceedings bytes are unchanged.
- **Venue source:**
  - article: `journal`;
  - inproceedings, incollection, proceedings: `booktitle`;
  - book, phdthesis, mastersthesis: none.

  The parser gains `journals` (DblpRecordParser.scala:183-190).
- **MULTIPLE_VENUES** applies to the type's source element only, and compares raw exact text (:171). A blank source value is SCHEMA_FAILURE, as today.
- **Editors** are never authors: only a direct `author` becomes one (DblpRecordParser.scala:186).
- **Zero-author works** are already legal (`checkAuthors`, :160-167).
- **No new reject reason.** The JOBS.md wording of row 5 and row 17 changes.

## H2. The observed-label prescan

- **Producer:** `PolicyVersion = "dblp-slice-v2"`, plus `PolicyVersionV1` and `AcceptedPolicyVersions`. PipelineDriver:988 and DblpJobs:282 and :446 need no edit; they follow the constant or copy the label.
- **J03:**
  - `acceptedPolicies(role): Set` (IdentifierObservations.scala:56-64);
  - `UpstreamContext.policy`, the observed label (:25-32);
  - the record check at :128-134 becomes set membership AND equality with the observed label;
  - a job key `policyKey(role)` (IdentifierJobs.scala:30-62).
- **Identifier driver:**
  - a line-visiting DBLP `works` scan, inside the single hash-checked read, that decodes `WorkRecord` and collects distinct labels (at most 2, plus an overflow flag);
  - the prescan decides the label after the existing refusals and before `writeManifest`:
    - a decode failure is FAILED INTEGRITY UPSTREAM_DECODE_FAILED;
    - a missing label, more than one label, or a label outside the set is FAILED INTEGRITY UNSUPPORTED_UPSTREAM_POLICY;
    - **zero DBLP works lines is REFUSED UPSTREAM_SET_INVALID;**
  - `Bound.record` takes the observed label (:237, :801, :902-913);
  - `newJob` sets the key.
- **Identifier gate:** IdentifierPublication.scala:200 checks set membership.
- **Candidate:**
  - CandidatePublication.scala:176-181 is a set, and :403 is set membership;
  - `identifierRecord(…, policy)` (:299-311);
  - gate rule 5 (:811-830) passes the recorded labels.
- **Candidate driver** `bindUpstreams` (:814-855), in order:
  1. gates;
  2. P4;
  3. UPSTREAM_SET_INCONSISTENT on every field except the policy, at today's position;
  4. bind;
  5. prescan, with the same label derivation, before any write;
  6. a second UPSTREAM_SET_INCONSISTENT check against `identifierRecord(…, own observed label)`.

  `record` at :593 and the job key at :1109-1112 follow. J05s (CandidateSubjectJobs.scala:680, :704) checks set membership plus equality with the key.
- **Coupled pairs:**
  - IdentifierPipeline:237 ↔ CandidatePublication:299-311 ↔ CandidatePipeline:837-851 ↔ CandidatePublication:811-830;
  - CandidatePipeline:593 ↔ CandidatePublication:403;
  - IdentifierPipeline:801 and :913 ↔ IdentifierPublication:200;
  - UpstreamContext ↔ IdentifierJobs.context ↔ IdentifierPipeline.newJob;
  - CandidateJobKeys.policyKey ↔ CandidatePipeline:1111 ↔ CandidateSubjectJobs:680/704;
  - DblpFieldAssembly:110 ↔ ExactIdentifiers.scala:531 (domain, comment).

## H3. Journal venue

`StableIds.venueIdFromJournalName(SourceType.Dblp, folded)` is called only for the `journal` source, building `Venue.create(id, raw name, folded, Some("journal"), …)`. Booktitle venues are unchanged: `venueIdFromName`, venueType None, bytes identical apart from the label.

## H4. F7, F8 and the comment

- **F7:** in `settle` (PipelineDriver.scala:1183-1191), when not committed, call a new `foreign(fs, failure)`, a port of SourcePipeline.scala:819-837.
  - It checks `run-completion.json` and asks `openPairs`.
  - It reports "the pair gate accepts it" or "refuses it", and sets `pairsPublished` from that answer.
  - A new seam, `beforeFinalSample`, is defaulted, so the 4 positional constructors still compile.
  - Two new tests: a valid foreign completion and an invalid one.
- **F8:** JOBS.md:261 takes the J02 peak wording (JOBS.md:597).
- **Comment:** PipelineDriver.scala:1110-1112 is reworded.

## H5. Closed edit list (modules/hadoop)

- **Main:**
  - DblpRecordParser, DblpFieldAssembly, DblpCounters, DblpRecordExtractor, PipelineDriver;
  - IdentifierObservations, IdentifierJobs, IdentifierPipeline, IdentifierPublication (:200);
  - CandidatePublication, CandidatePipeline, CandidateSubjectJobs (:675-710), CandidateCounters (:520-522);
  - JOBS.md (named lines plus prescan text).
  - DblpJobs.scala is **not** edited.
- **Module specs with the literal `dblp-slice-v1`:** DblpFieldAssemblySpec:582, :595; PipelineJobsSpec:113, :453; IdentifierObservationSpec:145, :241, :244-245; IdentifierFinalizationSpec:139; CandidateUpstreamSpec:160.
- **New specs:** DblpTypeRulesSpec, DblpCounterBudgetSpec, the identifier and candidate label-prescan specs, and the F7 tests.

## H6. Preservation

- **real-r1/r2, identifier-r1/r2 and the candidate demo:** label-only differences, at the comparator's enumerated fields. The demo needs its own comparator invocation.
- **fixture-r1/r2:** work-0002 and work-0005 become accepted.
  - J01: ACCEPTED 4→6, REJECTED 2→0, REJECT_UNSUPPORTED_RECORD_TYPE 2→absent, MENTIONS and PUBLISHED_MENTIONS 8→12, PUBLISHED_WORKS 4→6, AUTHOR_ORCID_ASSERTIONS +2, DOI_NOT_SHAPED +2, LINK_VALUES_INSPECTED +3. The `rejects` part disappears.
  - J07 and J08: TEAMS 4→6, EMITTED_PAIR 5→7.
  - Comparator v2 needs a fixture rule.
- **New counters for `--allowed-new-counters`** (ScholarChainDblp): EDITOR_NAMES, EDITOR_ONLY_WORKS, SCHOOL_ELEMENTS, PUBLISHER_ELEMENTS, SERIES_ELEMENTS, CROSSREF_ELEMENTS, REL_ELEMENTS, VENUE_ELEMENT_NOT_SOURCE. None is expected to appear in a P3 run, because a counter is touched only when non-zero.
- **J02:** byte-identical.

## H7. Choosing k

- **maxGroupValues counts distinct values, not records** (JobSupport.scala:200-233). V-lines depend only on the venue fields, so the bound is unaffected at any k.
- **Byte model,** calibrated on baseline real-r1 only:
  - final run-directory total: 72, 108, 144, 175 and 334 MiB for k = 2000, 3000, 4000, 5000 and 10000;
  - conservative J08 peak: 122, 182, 244, 293 and 551 MiB.
- **Recommendation: k = 3000.**
  - 18,027 records, 32,074 mentions, 48,322 pairs, 8.50 MiB.
  - Conservative peak 182 MiB, or 219 MiB with a +20% margin. **Fallback k = 2000.**
  - Every R4 bound holds: input 8.5/32 MiB; record 1,958 B/1 MiB; pairs 48,322/1,000,000; no team above the oversize threshold of 100; 65 entities/4,096.
- **Runtime is an assumption, not a measurement:** about 19, 10 and 25 s for J01, J07 and J08.
- **Calibration before k=3000:** run the chain at k=500 and k=1000, and fit a + b·k. Proceed only if the predicted whole run at k=3000 is ≤ 90 s, the predicted peak is ≤ 192 MiB, and the measured peak at k=1000 is within 25% of 56.8 MiB. Otherwise drop to k=2000.

## H8. Q1-Q12

| # | Answer |
|---|---|
| Q1 | A `booktitle` on a book gives UNMAPPED_CHILD_ELEMENT +1 and VENUE_ELEMENT_NOT_SOURCE +1. No reject |
| Q2 | EDITOR_NAMES (direct `editor` elements of accepted records). An editor also counts UNMAPPED_CHILD_ELEMENT, and its `orcid` counts UNMAPPED_ATTRIBUTE. Editors are never validated and never reject. EDITOR_ONLY_WORKS = accepted, 0 authors, ≥1 editor |
| Q3 | SCHOOL_, PUBLISHER_, SERIES_, CROSSREF_ and REL_ELEMENTS, kept as "of which" sub-counts of UNMAPPED_CHILD_ELEMENT. `series href`, `ee type`, `mdate`, `publtype` and `cdate` are UNMAPPED_ATTRIBUTE |
| Q4 | An article with a booktitle: UNMAPPED_CHILD_ELEMENT + VENUE_ELEMENT_NOT_SOURCE, never MULTIPLE_VENUES. The same holds the other way round for journals |
| Q5 | Raw exact text. The ID uses the folded text |
| Q6 | LINK_VALUES_* apply to every parsed record of an accepted type |
| Q7 | name = raw `journal` text, normalizedName = folded, venueType = Some("journal") |
| Q8 | VENUE_NAME_VARIANT is per `V|venueId`. The namespaces never merge |
| Q9 | Direct children (depth 2) only. Nested text is concatenated with no separator |
| Q10 | Not counted. UNMAPPED_RECORD_TEXT counts only text directly in the record element |
| Q11 | The first min(len, 256) raw bytes, cut exactly at 256 with no boundary adjustment, decoded with `new String(bytes, 0, n, charset)`. A malformed or truncated tail gives U+FFFD (believed to give one U+FFFD; unverified) |
| Q12 | 59 J01 counters: Ingest 7, REJECT_ 17, RECORD_TYPE_ 10, 9 others, DOI 5, LINK 3, and 8 new. Per-type accepted counts are taken from `works.recordType`, not counters |

## H9. Spec impacts (closed-list input)

- **Adversarial, `article` as the rejected stand-in changes to `www`:** DblpFraming (:250-254, :257-292 split, :372, :392-405), DblpRepeatability:42, DblpPublication:27, DblpGzip (:27-29, :76) and DblpTrackedInputs (:22, :105-126, and label :60).
- **IdentifierIntegrity:114:** v2 → v9, plus a mixed-label case.
- **Label-only:** DblpFieldRules:206, :215 and IdentifierSynthetic:277; plus `identifier-demo.expected.json`, regenerated by its script.
- **Module specs that depend on `article` being rejected:** DblpFieldAssemblySpec (:297-299, :301-323, :345, :551), DblpSampleInputsSpec:75-99, PipelineJobsSpec (:64-78, :223-240), RejectRecordSpec (:103, :128-142) and ExternalReferenceSpec:128 (change it to www for meaning).
- **Unaffected:** BoundedFramingSpec:228, FramingScannerSpec:138, IdentifierGateSpec:160, the core contract vectors, CandidateCorpus.scala:170.

## Risks reported

- `rel` is evidenced only inside rejected `data` records, so G1 must not claim `rel` parsing from the subset.
- `cdate` rests on 1 record, and is only counted.
- dblpnote placeholder articles become accepted zero-author works.
- A label INTEGRITY failure in the candidate driver happens before any write.
- Inside a group, value sort order could theoretically differ by the label digit, and the comparator must report that.
- Runtime is not measured.
