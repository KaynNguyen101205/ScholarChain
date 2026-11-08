# Record 10: code-reviewer report 5A-CR-1 on `researcher-resolution-v1` DRAFT

Stored by the orchestrator. Reviewed file sha256 `723c4e99989014bd165ed7840559e442cfedca52a47266151ec765c529cbbdb8`, 357 lines. The reviewer had no hashing tool. **The orchestrator re-ran `sha256sum` after the review: match**, so the review applies to this file.

**Verdict: REQUEST_CHANGES.** 3 MEDIUM, 9 LOW, 1 INFO. All fixes belong to entity-resolution-engineer (repair order `11`).

## Findings (verbatim in substance)

**F1. MEDIUM. Option E5-C cannot run as written, and it allows a merge through a shared anchor.** Policy :117 (E5-C), :53 (D-2), :56 (D-5), :73 (§4.3 checks only components of two or more), :83 (C-7), :151, :220 (T-2), :221 (T-3), :223 (T-5), :339 (X-3). An E5-C AuthorMention→Researcher decision cites no published candidate (candidates are only mention–mention or work–work), so X-3 refuses it and T-5 fails; T-2 ("a minted singleton needs its decision, hence a candidate") is false for the non-candidate path E5-C points to (record 04 E9). Failure input: DBLP mentions d1 and d2 on different works, no edges, each carrying ORCID X; each gets an E5-C ACCEPTED decision to `orcid:X`; C-4 and C-7 run only on components of two or more (:73), so neither fires; both become MAPPED to one researcher. A shared anchor joins two mentions, which :64 forbids, and S-3 (:100) breaks. Also unspecified: an E5-C decision on a mention that already has edges. Fix: list the D-5, X-3, T-2, T-3, T-5 changes and extend C-4 and C-7 to minted singletons in the E5-C row, or say E5-C needs a separate label.

**F2. MEDIUM. C-7 is ambiguous about singletons; one reading makes a real-data run fail its own invariants.** :69, :83, :90, :152, :220 (T-2), :221 (T-3), :346 (X-10). Under E6.1-A: OpenAlex mentions o1 (work W1) and o2 (work W2) both carry author A9; (d1, o1) ACCEPTED; o2 has no cross-source partner and is counted by `RECORDS_WITHOUT_CANDIDATE_NO_CROSS_SOURCE_PARTNER_MENTION`. Literal C-7 blocks both {d1, o1} and {o2}; o2 becomes CONFLICT; T-3 fails (UNCOVERED one less than the counter), T-2 fails, and X-10 refuses any run where an OpenAlex author has more than one work in the slice. Fix: limit C-7 to components that would otherwise be minted (two or more members and unblocked, or an E5-C minted singleton).

**F3. MEDIUM. Option E6.2-B allows an exact-ID merge that nothing reports.** :81 (C-5), :126 (E6.2-B), :193-213, :225 (T-7 only under E6.2-A). (d1, o1) ACC and (d1, o2) ACC with o1 carrying A1 and o2 carrying A2; under E6.2-B and E7-A the component is minted as `scc1` with no column, reason code or membership field recording the merge of two provider author IDs. Against the course gate "exact ID conflicts do not silently merge"; OpenAlex author IDs are J04 exact-identifier namespaces (record 02). Fix: under E6.2-B require a counted column (e.g. `componentsMergingOpenAlexAuthorIds`) and a membership marker or a review item, and state the gate tension in the option row.

**F4. LOW. Duplicate decisions conflict with T-5 and with the proposed md2 contract.** :52 (D-1), :223 (T-5), :311-314 (X5), :273-274. T-5 counts raw decisions, so X5's two records for one pair fail T-5 and X-10 refuses the run. X5 stores (o51, d51) reversed, but §9 #2 requires `PairOrder` in md2. md2 has no runId, so two records for one pair under one policy get the same md2 ID; say whether that is CONFLICT or a refusal. Fix: write T-5 over effective decisions and specify duplicate-md2 handling.

**F5. LOW. `NOT_IN_CANDIDATE_SCOPE` can never appear.** :31 (B-1), :338 (X-2), :155, :221, :254-258. Under X-2 no table without a candidate run is produced, so the §8.2 k=2000 table and the T-3 clause describe refused output. Fix: label §8.2 a scope statement X-2 would refuse, or define a scope-only mode.

**F6. LOW. S-1 is not literally true for `scc1`.** :98 says no rawName enters any researcher ID, but `scc1` (:139) hashes `mnt1` IDs, which hash rawName (StableIds.scala:92). Not name-derived (slots, not name equality), but a source rawName correction changes `scc1`; S-6 (:107) omits this. Fix: reword S-1, add the point to S-6.

**F7. LOW. Rules marked settled in one place and open in another.** S-5 (:106) is "fixed" (:96) while OC-2 (:351) lists displayName as open; §0 and §12 call OC-1 an owner POLICY CHOICE (:25, :350) while record 08 says the human decides it; X-9 (:345) does not refuse while OC-1/OC-2 are open though the header (:7) says pending. Fix: make consistent.

**F8. LOW. Core and reader change list incomplete.** :132 requires `scc1` in `IdGrammar.ReservedPrefixes` and the reader denylist (GraphExportReader.scala:101) but omits `md2` (records 04 and 08 name it). It does not say that widening `ResearcherId` (Ids.scala:161-173) widens accepted input of existing v1 codecs (authorship-v1, match-decision-v1) in both variants (convention at Ids.scala:335-337, :389-390). "In the same change" spans domain-engineer and spark-engineer. No version-specific root needed (WireEnums.scala:269-273 case objects in the shared root). Fix: add `md2`, state the compatibility effect, leave mechanism to domain-engineer.

**F9. LOW. E6.1-A consequence row omits a C-7 effect.** :123. Components joined only through one OpenAlex author with several works are all blocked by C-7; "most cross-source components could be named without scc1" will mislead the human. The E5-B row (:116) mentions C-7.

**F10. LOW. Read path for asserted ORCID and OpenAlex values unspecified.** :44 reads J01/J02 `source-identifier-assertion-v1` lines directly without a gate; record 02 treats asserted ORCIDs as provider-asserted J03 values used only per item 1(a), read "only through the gates". Fix: name the gate and binding or route through J03 with `openIdentifier`, and record the ER consult basis for blocking minting on these values.

**F11. LOW. Gold labels could leak through the review queue.** §4.4 (:91) review items cite accepted decision IDs and fired checks (system outputs); nothing says a human's resolution of a review item can never become a gold label; §13 (:357) only partly covers it. Fix: state review-queue items are not blind cards and their resolutions are excluded from gold.

**F12. LOW. One sentence overstates record 02.** :44 says card bodies are "never copied into tracked files (record 02 item 4.4)"; record 02 says "by default … The human may choose otherwise". Also misplaced: card bodies are not an input.

**F13. INFO.** §8.1 :240 does not cite report.txt:44-45 for 2,779 and 4,469; X2 (:299-301) does not say d21, d22, o21, o22 are on distinct works; `componentDigest` (:233) lacks sort order and framing.

## Checks passed

1. All citations accurate at HEAD (StableIds :79-96, :101-103, :110-116, :305-323; Ids :161-173, :22-38; Values :93-97, :130-144; SourceRecords :494-517, :543, :591-596, :648-656; GraphRecords :586-757, :689, :709-711; Utf8Order :118; GraphExportReader :101; JOBS.md :469, :1013, :1218, :1248, :1320; blocking-key-v1 :313, :322; orcid-doi-listing-join-v1 :191-204; phase-4j/12:128; closure 03:157, :175; krun report lines 10, 11, 18, 21, 23, 24, 48, 50; candidate-a counters SIDES_MENTION 44, NO_CROSS_SOURCE_PARTNER_MENTION 6).
2. C-1 to C-3, C-4 and C-6 sound; IDs reproducible, no runId. §10 arithmetic recomputed independently: 12 mentions (6 DBLP, 6 OpenAlex), 8 decisions; MAPPED 2, CONFLICT 4, UNRESOLVED 2, COVERED_ALL_REJECTED 3, UNCOVERED 1; with candidate 11; unresolved rate DBLP 3/5, OpenAlex 3/6, all 6/11; E6.1-B + E7-B variant 8/11. All match.
3. E5, E6.1, E6.2, E7, OC-3 presented as options; no text treats ORCID listings, J04 groups or J08 pairs as identity.
4. k=2000 units correct; mentions is the only denominator; 4,630 described as an upper bound.
5. No vocabulary treats a J06 candidate as a match; gold labels refused.
6. Header says DRAFT, not effective; X-9 refuses while DRAFT.

Commands: none (Read, Grep, Glob only). Files written: none.
