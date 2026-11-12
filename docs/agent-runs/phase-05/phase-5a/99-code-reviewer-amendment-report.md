# Record 99: code-reviewer 5A-CR-6 on the amended `researcher-resolution-v1` DRAFT — APPROVE

Stored by the orchestrator. Order `97`. Read-only (no hashing; the reviewer relied on the orchestrator's `c05b556f…43d8` and confirmed 431 = 429 + 114 − 112; the file matches the post-image of `96-researcher-resolution-a1.diff` in every hunk compared).

**Verdict: APPROVE.** No defect that makes an implementation wrong or non-reproducible, and none that lets an exact-ID conflict merge silently. 6 NITs; 6 human questions (H1–H6), which coincide with the owner's questions in record 96.

## Confirmations

- **Order 90 applied:** E5-A (:121, :134), E6.1-A (:122, :135), E6.2-A (:91, :109, :136), E7-B (:123, :137, :143); header writes them as four values (:218, :224); X-9 refuses any other (:408). OC-1 1024 (:92, :417, :408). OC-2 (:125). OC-3 C-8 abstain-only with every dependent text (:27, :47, :55, :94, :93, :102-103, :176, :238, :275, :341, :375-378). OC-4 column removed; `PARTNERS_WITH_WITHHELD` header with meaning (:220); only the removal note remains (:420). OC-5 pinned (:202-209), fields as record 82 proposed plus count fields and a tag. E1-a, E2-c, E4-a recorded (:6, :422-424, :278). F1 `NOT_RECORDED` never 0 (:221, :224, :256), 12 bytes. F2 (:248). F3 (:109). Record 42 NIT-1 and NIT-2 applied (:103); NIT-3 stays with domain-engineer; NIT-4 moot.
- **No silent exact-ID merge:** only `orcid` and `openalex-author` are indexable mention namespaces (ExactIdentifiers.scala:103-107); two ORCIDs → C-4; two OpenAlex IDs → C-5; shared OpenAlex ID across M0 → C-7; an ORCID split across minted researchers is reported by `orcidsSplitAcrossResearchers`. Removed terms remain only where meant (not-adopted note :139, history note :143, §5.4 :147, :151, T-9 failure inputs :268, §9 :332, :334, OC-4 note :420). M0, Fires, S-3, S-4, T-7, T-9 coherent.
- **Byte forms:** `NOT_RECORDED` (:224); C-8 fact (:103); `orcidsSplitAcrossResearchers` (:248, derivable from membership plus J03 `orcid`, :273); `inputDigest` via `IdHash.preimage` (IdHash.scala:35-44), unambiguous (count fields fix list boundaries; `rulesFired` always two tokens; null group = zero-length field `0:,`, IdHash.scala:12); all fields from §2 inputs.
- **Examples recomputed independently, all match:** (a)–(f); (g) 23 mentions (12/11), 12 decisions (10/1/1), DBLP 3/5/2/1/1, OpenAlex 3/5/2/1/0, unresolved 7/11, 7/11, 14/22, not-mapped 9/12, 8/11, 17/23, by check C-5 3, C-7 4, C-8 3, components 3 minted / 4 blocked / 1 unanchored of 8, diagnostics 3 and 1, histogram {2:3}, 4 review items, all groups null, **3 distinct researchers**, T-1..T-10 hold; §10 combined table and X8–X10 and failure inputs (A), (B) recompute as stated.
- **Citations accurate:** DblpFieldAssembly.scala:100-101; SourceRecords.scala:138; JOBS.md:1248, :1291; IdHash.scala:7-16; tracked …0d03 run-outcome records only `NOT_NORMALIZED_MAG` 4 and `NOT_NORMALIZED_ROR` 20; …0d0a records `PARTNERS_WITH_WITHHELD` 0, `SIDES_MENTION` 44, reason counters 6/0/0; record 82 is committed; `scr1:` already in `NonMentionIdPrefixes` (GraphExportReader.scala:101).

## NITs

1. :206 calls the tag "proposed" (`scholarchain.researcher-mapping-input`); state it is fixed by this label (ER wording; domain-engineer codec).
2. :207-209 D-6 closure claim depends on `match-decision-v2` fields not yet defined for the emitted AuthorMention→Researcher kind (snapshots, `candidateId`, labels, `matchPath`, `exactGroupIds`); domain-engineer when `match-decision-v2` is ordered (overlaps owner question 6).
3. :317 (§9 #2 "PairOrder endpoints required") vs :204 (emitted kind exempt): no practical effect (`mnt1:` sorts before `scr1:` and `orcid:`, Utf8Order.scala:147-155); scope §9 #2 to pair decisions (ER).
4. :103 input (B) does not state `o4`, `o5` are on distinct works (else C-3 also fires on K4); add "on distinct works" (ER).
5. :7 Pending omits the independent test-engineer derivation required by order 90 (ER).
6. :55 zero-length suffix is unreachable (`author-mention-v1` rejects blank suffixes, SourceRecords.scala:180 → Validation.scala:117-123); harmless, optional (ER).

## Human questions (changes the order did not direct; none breaks anything)

- **H1 F1 scope (:221):** `NOT_RECORDED` in an invariant-read counter (T-3, T-4) makes the run refuse via X-10, so only the three header-only counters can carry it (owner question 4).
- **H2 OC-1 (:417, :408):** owner added "A changed value needs a new label"; X-9 refuses any `maxClusterMembers` ≠ 1024 (owner question 9).
- **H3 §5.3 (:143):** the `scc1` formula and a1/a2 byte forms were deleted; alternative tables reduced to a pointer to record 82 (:139).
- **H4 label kept** as `researcher-resolution-v1` despite the change rule (:11) (owner question 7); low risk (no run possible under DRAFT via X-9; header carries the file hash).
- **H5 E2-c stated, not enforced (:423):** nothing refuses an ACCEPTED `LLM_ADJUDICATED` decision (owner question 5).
- **H6 C-8 dormant on current J01 output** (owner question 1); related: because …0d03 does not record `NOT_NORMALIZED_OPENALEX_AUTHOR`, a table bound to it cannot show whether a non-normalizing OpenAlex author value was excluded from C-5/C-7 — it shows `NOT_RECORDED`, so visible, not silent.

**Disposition (orchestrator):** NITs 1, 3, 4, 5 and (optionally) 6 are batched into one ER wording pass together with any findings from the independent test-engineer derivation (order 98), so test-engineer's reference is not invalidated mid-run; NIT 2 goes to domain-engineer with the future `match-decision-v2` order. H1–H6 go to the human with record 96's questions.
