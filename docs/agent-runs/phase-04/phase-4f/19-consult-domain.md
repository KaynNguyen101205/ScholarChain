# 4F step 2 consult C-D: domain-engineer (stored verbatim by the orchestrator)

The text below is copied from the agent's hand-back report, with the harness's indentation removed.

````text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: Phase 4F step 2 consult C-D (D1 to D4), read only. Source: /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4f/16-step2-consult-orders.md. Governing text: next-slice-4f/06 C-4 and 08 §3 condition 2. Build variants: shared modules/core source, compiled as `core` (Scala 3) and `core212` (Scala 2.12).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- Read-only sed, grep, ls and cat over CLAUDE.md, docs/agents.md, the role file, the 4F records, modules/core, and the hadoop venue site.
- `git status --porcelain modules/core tests/contracts`: clean.
- One throwaway stdlib Python script, run as `python3 -I -B` from the scratchpad (/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/v.py). It computes the provisional vectors below. It is not a repository artifact.
- No sbt, no tests, no network, no datasets/cache read.
TEST RESULTS: none run, because this is a read-only consult.
VALIDATION RESULTS: The scratch script reproduces the existing `venue-name` vector exactly (`scv1:e44070efb082d4f3a20e88da3f49ce46`). So the framing I used matches IdHash and id-vectors.synthetic.json.
ASSUMPTIONS:
- J01 still passes TextNormalization.folded output, as it does for booktitle at DblpFieldAssembly.scala:174.
- `SourceType.Dblp.wire` is `DBLP`, confirmed by the existing vector.
RISKS:
- (LOW) Journal and booktitle venue IDs share the `scv1:` prefix. Only the tag in the preimage keeps them apart, and a separate prefix would change grammar (see D1). The ID shape therefore cannot tell a journal venue from a booktitle venue. Only `Venue.venueType` can, if hadoop fills it (D3).
- (LOW) `namedEntity` throws an NPE on a null `source`, as `venueIdFromName` already does. This design keeps that behavior and does not change it.
- (LOW, recorded in 06 C-4) The booktitle namespace stays shared between inproceedings, incollection and proceedings.
MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator freezes the design. Then comes the step 2c domain-engineer implementation order with the D4 gate. test-engineer adds the independent T2 vector. Full `sbt check` runs, including contractTests, then code-reviewer, before step 3.

STABLE ID FORMULAS:
- New: `scv1:H(source.wire, normalizedName)` with tag `scholarchain.venue-journal` and scheme version `v1`.
- Unchanged: `scv1:H(source.wire, normalizedName)` with tag `scholarchain.venue`.
SCHEMA VERSIONS: no change. venue-v1, work-v1, author-mention-v1 and provenance-v1 stay the same.
CONTRACT BREAK: none. It is additive only. The only consumer is hadoop J01, which calls it for `journal` venues only, i.e. `article` records. Under v1 those records were rejected, so no ID that exists today changes.

DESIGN ANSWERS

D1. Journal venue identity (both variants, shared source only, no scala-3 or scala-2.12 root)

1. **Function.** Add it to StableIds.scala right after `venueIdFromName` (:337-341). It reuses the private `namedEntity` and `hashed` helpers, so it uses no construct beyond Scala 2.12:
```scala
  def venueIdFromJournalName(
      source: SourceType,
      normalizedName: String
  ): Either[Vector[ValidationError], VenueId] =
    namedEntity("scv1", "scholarchain.venue-journal", source, normalizedName).flatMap(VenueId.parse)
```
   - The last line is exactly 100 columns. Run `sbt fmt` before the gate.
   - Its Scaladoc says: the ID of a venue named by a DBLP `journal` element, distinct from `venueIdFromName` by tag only; the caller passes the `TextNormalization.folded` (text-normalization-v1) form; the function does not fold again.

2. **Preimage.** In order:
   - `field("scholarchain.venue-journal")`;
   - `field("v1")`;
   - `field(source.wire)`;
   - `field(normalizedName)`.

   The framing is the IdHash one, `<utf8 byte length>:<utf8 bytes>,`. The ID is `scv1:` plus the first 32 lowercase hex characters of SHA-256 over the preimage.

3. **Normalization and validation.**
   - Validation is the same as `venueIdFromName`: `Errors.text("normalizedName")`. Null, an unpaired surrogate or a blank value gives a Left at path `normalizedName`. The function never throws for a non-null source.
   - The input is hashed as given. Folding stays in the caller, for parity with the booktitle path, so J01 handles both venue sources the same way.
   - I rejected an "input must already be folded" check. It would add a new J01 reject path with no counter.

4. **Why the prefix stays `scv1`.**
   - `VenueId.parse` (Ids.scala:217-228), `IdGrammar.ReservedPrefixes` and every codec stay unchanged.
   - A new prefix would either be accepted silently as a source namespace or, if reserved, narrow the accepted input of other codecs. Phases 4C, 4D and 4E deliberately avoided that (Ids.scala:335, :359).
   - The tag keeps the two formulas apart, at a collision bound of 2^-128.

5. **Nothing existing changes.**
   - Unchanged: `venueIdFromName`, `institutionIdFromName`, `topicIdFromName`, `namedEntity`, `SchemeVersion`, IdHash, Ids.scala and every codec.
   - These files stay byte-identical: id-vectors.synthetic.json, venue.synthetic.golden.json, work.synthetic.golden.json, every other golden, and the existing 4C, 4D and 4E vector files.
   - tests/contracts/tools/gen_id_vectors.py (test-engineer) keeps its `venue-name` vector.
   - The new vectors go in a NEW file, as in 4C, 4D and 4E.

6. **Comment-only edits** in the same step:
   - the StableIds header Scaladoc gains a formula line: journal venue, `scv1:H(source, normalizedName)`, tag `scholarchain.venue-journal`;
   - the Venue Scaladoc at GraphRecords.scala:405 becomes "... or `scv1:H(source, normalizedName)` under the tag `scholarchain.venue` or, for a journal, `scholarchain.venue-journal`".

7. **ID vector file.** `modules/core/src/test/resources/domain/venue-journal-id-vectors.synthetic.json`, with the same entry shape as id-vectors: name, tag, schemaVersion, fields, preimage, preimageHex, sha256, id. Each entry also has `booktitleId`, the `scholarchain.venue` ID of the same fields. The retained program `modules/core/tools/gen_venue_journal_vectors.py` writes it, run as `python3 -I -B`, stdlib only, sharing no code with Scala. Non-ASCII characters are written as `\u` escapes. These are provisional values from my scratch computation; the generator is authoritative:

| Entry | Fields | Preimage | Journal ID | Booktitle ID |
|---|---|---|---|---|
| `venue-journal-name` | DBLP, "journal of synthetic examples" | `26:scholarchain.venue-journal,2:v1,4:DBLP,29:journal of synthetic examples,` | `scv1:eb99fb34a937fbf8cc7669815d3ccf45` | `scv1:e44070efb082d4f3a20e88da3f49ce46` (the existing `venue-name`, unchanged) |
| `venue-journal-shared-folded-name` | DBLP, "synthetic systems" | (same framing) | `scv1:73f0c4875955fbc604af0cd3877631e1` | `scv1:288bab456d25725c7318548864b4cf73` |
| `venue-journal-multibyte` | DBLP, "revue de synthèse" (18 UTF-8 bytes) | (same framing) | `scv1:40ea38f6f2bd8035e69c2eca61ed6bcc` | none |

8. **Spec.** A new file, modules/core/src/test/scala/scholarchain/domain/VenueJournalIdSpec.scala, shared root, tests:
   - every vector: `IdHash.preimage` hex equals preimageHex, and the function result equals the ID;
   - `booktitleId` equals `venueIdFromName` on the same fields;
   - for the same source and name, the journal ID differs from the booktitle ID, both parse as VenueId, and both match `scv1:[0-9a-f]{32}`;
   - DBLP and OPENALEX give different IDs;
   - "Journal X" and "journal x" give different IDs, which freezes that the function does no folding;
   - two calls are equal;
   - null, an unpaired surrogate, and "" or "  " each give a Left at path `normalizedName`, with no throw.

   Also add `venueIdFromJournalName` to the hostile list in TotalityRepairSpec next to :271. That is an additive line.

9. **README note.** Add a new section at the end of modules/core/src/test/resources/domain/README.md, "Phase 4F journal venue ID (added; the files above are unchanged)". It covers:
   - the formula, tag and normalization contract above;
   - the file and the generator;
   - that the inputs are synthetic;
   - that the booktitle formula and id-vectors.synthetic.json are unchanged;
   - the residual booktitle-namespace sharing from 06 C-4.

   The README is already a known pin-4b1 difference (phase-4f/base.pin-4b1.txt), so that difference line stays as it is.

D2. ExactIdentifiers.scala:531 (comment only). Replace lines 531-532 with this text, which is re-wrapped to stay at 100 columns or fewer:
```
    * `sourceAuthorIds` hold ORCID iDs is the producer's policy (for DBLP, `dblp-slice-v1` or
    * `dblp-slice-v2`), not a rule of work-v1.
```
- No code or behavior change, and no ER consult (04 B-3).
- This comment is the only literal `dblp-slice-v1` in modules/core (grep).

D3. No other core change is needed for the H2 types.
- `WorkRecord.recordType` is `Option[String]`, checked only by `optText` (SourceRecords.scala:312). Core has no enumeration of record types.
- `WorkRecord.authors` may be empty, because validate checks only null, workId and position. So zero-author works are valid work-v1.
- `Venue.venueType` is `Option[String]` free text (`optText`, GraphRecords.scala:437), and the venue-v1 wire shape is unchanged.
- `dblp-slice-v2` passes `Text.isVersionLabel`, whose limit is 128 (Validation.scala:34, :88-92).
- No core code in blocking, candidate, exact-identifier or any other area reads `recordType`, `venueId` or the policy label.
- Recommendation for hadoop-engineer (H3), not a core requirement: set `venueType = Some("journal")` on journal venue records. This is additive, because journal venues have no prior bytes. It gives the in-record discriminator that the shared `scv1` prefix cannot. Booktitle venues keep `None`, so their bytes stay unchanged apart from the label.

D4. Gates I require for step 2c:
- **Unique directory.** D=modules/hadoop/target/4f/s2c. It does not exist today. A rerun uses s2c-2, s2c-3, and so on. Nothing is overwritten.
- **Commands,** from the repository root:
  1. `bash docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh $D/hashes s2c-core pre`
  2. `./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "core/scalafmtCheck" "core/Test/scalafmtCheck" "core/test" "core212/test" > $D/s2c-core.out.txt 2>&1; echo "exit=$?" > $D/s2c-core.exit.txt`
  3. `... gate-hash.sh $D/hashes s2c-core post`
- **Pass criteria:**
  - exit=0;
  - both variants report "All tests passed", each with the prior 4E count (1451) plus the new tests;
  - post shows identical=yes;
  - `git diff --stat` touches only StableIds.scala, GraphRecords.scala (comment), ExactIdentifiers.scala (comment), TotalityRepairSpec.scala and domain/README.md;
  - new files are only the vector JSON, the generator and VenueJournalIdSpec.scala;
  - `git diff --quiet -- modules/core/src/test/resources/domain/id-vectors.synthetic.json` and every other existing golden is clean.
- **After the T2 independent test-engineer vector lands under tests/contracts/**,** run a full `sbt check`, including contractTests, before step 3 (08 §3 condition 2), then code-reviewer.
- **T2 should** derive the vector from the documented preimage only, in a new file or new entries. It must not alter the existing `venue-name` vector.
````
