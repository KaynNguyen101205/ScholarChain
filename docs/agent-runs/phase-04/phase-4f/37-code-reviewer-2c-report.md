# 4F step 2c and T2: code-reviewer report (summary, recorded by the orchestrator)

**Order:** `34`. **Verdict: APPROVE.** This is the `24` A-2 gate, so step 3 may start.

## Confirmed

- **Scope.** Exactly the 5 closed-list core files and 3 new core files are touched. T2 is 3 new contract files.
  - Every existing contract and core vector and golden keeps its base hash: `id-vectors.independent.json`, `exact-identifier-vectors.independent.json`, both generators, `id-vectors.synthetic.json`, the venue and work goldens, and the 4C/4D/4E vectors.
- **Hashes.** The hashes in `32` and `33` match the gate post snapshots and `gates/t2-record`.
- **The function** (StableIds.scala:352-356):
  - it is exactly `namedEntity("scv1", "scholarchain.venue-journal", source, normalizedName).flatMap(VenueId.parse)`;
  - its preimage matches the frozen text;
  - `Errors.text` gives a Left at `normalizedName` for null, an unpaired surrogate or blank input;
  - the input is hashed as given;
  - `venueIdFromName` is unchanged;
  - the code is plain Scala 2.12, and core212 compiled and passed.
- **Comments** match `19` D1.6, D1.1 and D2 word for word. ExactIdentifiers.scala is the only `dblp-slice` literal in core. The README section is append-only.
- **T2 independence:**
  - its inputs are disjoint from the values in `19` and `22`, and every ID is computed with hashlib;
  - the hashes were recorded at 18:20:53Z, before the s2c-check run started (18:22:44Z);
  - the assertions are sound, and the padded-name Right is consistent with "hashed as given".

## Findings

1. **LOW, owner orchestrator.** The s2c-check bracket was identical=NO because of the 6 concurrent T1 additions. The run is acceptable evidence for this review, but it does not certify the tree that includes T1.
   - Required: cite s2c-check-2 (identical=yes, exit 0) as the full-check record, and archive both runs.
   - Status: s2c-check-2 is running at the time of writing. Its result is recorded in `38`.
2. **INFO, owner test-engineer (optional).** `gen_journal_venue_vectors.py:194` writes in mode "w" when run without `--check`, while the core generator uses "x". This is not a defect for this gate; the recorded hash would catch an overwrite.
3. **INFO, owner domain-engineer (future).** The header Scaladoc of StableIds.scala had been reflowed into prose before 4F. The new line follows that existing style.

## Carried LOW risks

- A null source throws an NPE.
- core212 coverage rests on the shared-source spec.
- The shared `scv1` prefix.
- The booktitle namespace is shared across types.
