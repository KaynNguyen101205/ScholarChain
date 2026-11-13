# Record 765: code-reviewer 5A-REVIEW-B1FIX (order 763): APPROVE

Stored by the orchestrator. It condenses the reviewer's report and keeps its findings verbatim in substance. Reviewer limits: no Bash. The reviewer opened no gold-root file, no entries file and no run data.

## Verdict: APPROVE. B-1 (record 760) is resolved.

1. **The own-form b2 file should be accepted at E3 with no label read.**
   - `PackageEntries.parse` sends any object with `schemaVersion` to `fromJson`. Its requirements, which the builder's check 4 guarantees, are:
     - exact `TopKeys` and `EntryKeys`;
     - three-member SourceRefs;
     - integer cards 1..N;
     - `kind` WORK or MENTION;
     - positions null or integers;
     - K and P as string arrays;
     - a membership digest over UTF-8-sorted IDs;
     - distinct K.
   - `Runner.entriesFor` passes: the cited SHA, set `b2`, membership `6f5902db…` equal to the freeze pin, and the base run and completion copied unchanged from the freeze binding. Each decision maps 1:1.
   - The kind check is the same as `Kind.ofWire`. The builder's `keys_of` transcribes `PackageEntries.keys` exactly, so PreLabel's K/P recomputation passes.
   - `form`, `ids` and the issued-only members feed nothing in the report.
2. **The transcription is faithful.**
   - Copied: candidateId, cardNo, kind (with a K[0] check), K and the SourceRefs.
   - P is [K1, K2] for WORK and [K1, K3] for MENTION.
   - Positions are taken from K by source type.
   - The key-line and membership digests equal the freeze pins.
   - The summary's `baseRun` equals the freeze binding.
3. **The (leftId, rightId) check replaces the issued form's PreLabel line 55 check.** It is the same comparison, ordered and matched by candidate ID, and it adds duplicate and kind checks. It reads the decision files only after their freeze pins hold, which are the bytes the evaluator verifies at E2. Nothing else the issued form checked remains unchecked: `cardSha256` was never recomputed, and `schema` is replaced by the stricter own-form base-run and membership comparisons.
4. **4e member-set check:** confirmed on the bytes `53294f19…`.
5. **No other E2 or E3 precondition** visible in the source refuses these inputs:
   - r2 differs from r1 only in b2's entries and `recordRef`;
   - PathGuard ignores `packageEntries`;
   - the private directory and the report location are absent;
   - the freeze pins no pool/ path.

## Findings

- **L-1 (LOW).** The builder does not mirror PreLabel's `d.sources == Vector(e.left, e.right)` check, so a mismatch would first refuse at E3 (`ENTRY_DECISION_MISMATCH`, no label read, attempt consumed). Expected to pass: J10 writes `provenance.sources` from the candidate's left and right, the package builder copied the same rows, and the base run is the same. Suggested fix: a label-free pre-check.
- **L-2 (LOW).** The reviewer recomputed no hashes. The orchestrator should do so.
- **INFO:**
  - I-1: the builder does not check Dc `dcSha256`; the evaluator does at E2.
  - I-2: some malformed inputs would raise a traceback (exit 1) rather than Stop (exit 3), still writing nothing.
  - I-3: J11 coverage and decision-line decoding cannot be confirmed from source alone; both behave the same in either form.
  - I-4: the ER consult (record 764) is required first.

## Orchestrator actions

- **L-2.** Recomputed:

  | File | SHA-256 |
  |---|---|
  | `build_e1_b2_ownform.py` | `1aba7d2b…` |
  | `b2-entries.json` | `2787c76d…` |
  | r2 | `16d698d2…` |
  | r1 | `68dfbc59…` |
  | `b2-manifest.json` | `712016ba…` |
  | `4e-entries.json` | `53294f19…` |
  | freeze copy | `2ccedbb5…` |
  | jar copy | `72ed5638…` |

  All equal the recorded values.
- **L-1, closed label-free.** After each decision part file's SHA-256 was checked against the freeze manifest, every entry's `[left, right]` was compared with its decision's `provenance.sources`, in order: **b2 176 of 176 equal, 4e 24 of 24 equal.** The provenance sources carry exactly the three SourceRef members.
