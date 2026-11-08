# Record 12: code-reviewer report 5A-CR-2 on `blocking-key-v2` and `candidate-features-v2` DRAFTS

Stored by the orchestrator. The reviewer had no hashing tool. **The orchestrator re-ran `sha256sum` after the review, and all four match:** BK2 `7ddd6ad2…e490`, CF2 `ec3d0571…fbe6`, BK1 `3699513d…24ad`, CF1 `6069a14b…00ca`. The review applies.

**Verdict: REQUEST_CHANGES.** 2 MEDIUM, 4 LOW. Fixes are owned by entity-resolution-engineer (repair order `13`); Finding 4 implementation note for hadoop-engineer; Finding 3 with domain-engineer input.

## Findings (verbatim in substance)

**1. MEDIUM. BK2 and CF2 disagree on MISSING versus PRESENT 0 when a venue name has no significant token.** `blocking-key-v2.md:130`: "A work with no `VN`, no `VS` or no year gets `NO_KEY`… The features read the absence as `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`… never as 0". CF2 says the opposite: `candidate-features-v2.md:44`, `:113` (empty `VT` from a present `VN` is PRESENT 0) and `:171` example F6 (`proceedings` vs `proceedings` gives PRESENT 1, 0, 0). Failure input: VN = `proceedings` both sides (BK2 V5, CF2 F6): BK2 gives MISSING_BOTH for `venue.nameToken*`, CF2 gives PRESENT 0. Also a year-null work: BK2 :130 could make `venue.*` MISSING, but in CF2 year affects only `year.distance`. Fix: in BK2 §5.5, MISSING applies only when VN is absent; "no VS" and "no year" are NO_KEY for WV only; features follow CF2 §4.

**2. MEDIUM. Review point 1 of the OpenAlex pin answer rests on a false premise.** `blocking-key-v2.md:254` says `openalex-slice-v1` and `-v2` "differ only in the venue fields, the `venues` file, the venue counters and the provenance label". But v2 adds reject paths: `JOBS.md:481-482` (non-object `primary_location` or `.source` rejected MALFORMED_FIELD), `:487` (wrong JSON type rejected), `:512`; under v1 the key is only an `UNMAPPED_TOP_LEVEL_FIELD` tally (`:481`). Input `"primary_location":"x"` or `{"source":5}`: v1 publishes the work, v2 rejects the line, so v1-family pairs involving it disappear in the v2 chain. Key-text equality "for the same works" still holds; "differ only" does not, and subject sets may differ. §11 exit evidence ("pairs they add beyond the v1 families", `:274`) would be wrong if measured by diffing against candidate-a. Fix: qualify :254 to "for every record both labels accept" and name the v2-only rejects; require H5/H6 to compute added pairs inside the v2 run as candidates whose citing blocks are all WV or RA; report the J02 v2 reject count beside v1's.

**3. LOW. "Codecs do not change" contradicts D1.** `blocking-key-v2.md:55` says v1 "code paths, constants, codecs… do not change"; `:368` (D1) requires every v1 record codec to accept WV and RA under v2 and reject them under v1. Published records keep v1 schema names and check labels against allowlists (`MatchCandidates.scala` :386 `candidate-block-v1`, :848 `candidate-coverage-v1`, :1171 `match-candidate-v1`, allowlist checks :125-143), so validation must change. Fix: state that v1-labelled records encode and decode byte-identically, and say whether schema versions stay `-v1`.

**4. LOW. Counter budget statement incomplete; v1 counters must stay label-scoped.** BK2 :209 gives 29 = 9 + 9 + 8 + 2 + 1 (6 more than v1's 23). `LevelCatalog` also builds `KEYS_<family>` from `BlockingFamily.values` (`CandidateCounters.scala:266-267`, `:298-301`). Today 9 + 7 + 23 + 4 + 3 = 46 (`JOBS.md:1283`); under v2 9 + 9 + 29 + 4 + 3 = 54 ≤ 64. H4 (`:379`) and consult point 7 (`:398`) omit `KEYS_WV` and `KEYS_RA`. Risk: if WV and RA are appended to global `values`, the v1 catalog grows to 54 and `touch` (`:386-389`) changes v1 run-outcome counters, breaking BK2 §3. Fix: v2 catalog is 54, v1 catalog stays exactly 46.

**5. LOW.** `blocking-key-v2.md:90` and PC-24 `:356` cite `JOBS.md:482` for "OpenAlex gives no venue type"; the line says J02 reads only `id` and `display_name` and `type` is `UNMAPPED_NESTED_FIELD`. Fix: "J02 records no venue type (`venueType` None)".

**6. LOW.** `candidate-features-v2.md:39` takes v1 §2 unchanged, but v1 §2.8 (`candidate-features-v1.md:92`) defines "seen" via `candidate-side-v1`; under v2 the side is `candidate-side-v2`. Fix: adapt §2.8 in one line.

## Checks passed

1. Citations accurate at HEAD (StableIds :21-22, :339-357, :418-422, :612-645, :653-700; BlockingPolicy :129, :132-136; SourceAssertions :289-291; ExactIdentifiers :98-108; DblpFieldAssembly :252; JOBS.md :37, :46, :52-54, :85, :368, :473, :482-484, :490, :534, :738, :1107, :1163, :1563; BK1:34; CF1:125/170/191; closure 01:26-33, 03:78; krun venueGroups max 2001, above1024 2; CandidateOpenAlexPinSpec exists).
2. v1 preservation: no v1 rule changed; 18 tags distinct; WV, WVA, WVAT, RA collide with no v1 tag; `WIDV` renaming changes no byte; v1 producible by label.
3. Determinism, recomputed by hand, all match: BK2 V1, V2, V2', V3', V4, V5, V8, V9, §14.2 RA keys, all §14.3 rootKeyText cases; CF2 F2 (0/3), F3 (0/7), F4 (3/3), F5 (1/5), F6, A1-A6; stoplist sorted under UnsignedUtf8.
4. Build variants: no version-specific root; no variant difference. Advisory: all-`Nd` and ordinal checks must iterate code points (supplementary `Nd` such as U+1D7CE); Scala 2.12 `StringOps.forall(_.isDigit)` iterates UTF-16 chars and would be wrong (BK1 §2:54 already forbids `char` overloads).
5. R15 F10: folded-name `venueId` is a join key within one run only; S-id never read or emitted; collisions surface as `VENUE_VARIANT` (JOBS.md:534); all seven record-02 item-5 points answered (point 1 needs Finding 2).
6. Vocabulary: no banned word; no implication that a candidate is a match.
7. BK2 §11 real-data claims verified against tracked demo runs: d01 10 `inproceedings`, 10/10 venueId, 2 venues (`dac`, `igarss`), no null year; d02 `openalex-slice-v1`, 0/5 venues, 19 mentions; 20 `MENTION_INSTITUTION` of 40 association lines over 18 distinct mentions, 6 distinct `openalex:I` IDs.
9. PC-23 to PC-34 explicit; PC-34 characterised correctly (no union, no per-side count, no institution ratio; no real-data effect under P1).

Commands: none (Read, Grep, Glob only). Files written: none.
