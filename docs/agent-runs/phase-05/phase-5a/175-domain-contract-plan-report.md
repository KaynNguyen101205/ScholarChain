# Record 175: domain-engineer 5A-DE-P1 — obligation 4 contract plan (planning only)

Stored by the orchestrator. Order `173`. No file written by the owner (orchestrator check: `git status -- modules/core modules/hadoop modules/spark` empty); no sbt. Planned against policy `54198809…7054` (A13 running in parallel). The owner's stray read-only background grep (task `b6wz5jr2w`) was stopped by the orchestrator.

## A. Build-variant strategy

All new source in shared roots (`modules/core/src/main/scala/scholarchain/domain/`: proposed `MatchDecisionsV2.scala`, `DecisionRunCompletion.scala`, `ResolutionRecords.scala`, `ResolutionDigests.scala`; tests and goldens in the shared test roots); no `scala-3`/`scala-2.12` root. Follows GraphExport.scala:31-34 cross-build rules (WireEnum sealed classes, no Scala 3 enums/givens/extensions/top-level defs, no 2.13-only APIs, `Math.addExact`, `UnsignedUtf8`, strict UTF-8 via `CharsetDecoder` REPORT). Golden bytes checked in both variants (shared upickle 4.4.1). New records in a separate `ResolutionContracts` registry; `DomainContracts` (20 records) unchanged.

## B. Per contract (summary)

- **B1 `match-decision-v2`:** `MatchDecisionV2Id` `md2:<32 hex>` = first 128 bits of SHA-256(`IdHash.preimage("scholarchain.match-decision-v2","v1",[subjectKind, leftId, rightId (stored order), dblpSnapshot, openAlexSnapshot, decisionPolicyVersion, inputDigest])`); fields listed in the owner's report (drops `decidedAt`); `DecisionSubjectKind` MENTION | WORK | MENTION_RESEARCHER with per-kind validation; pair endpoint order NOT validated at decode (out-of-order decodes and re-encodes in stored order; `pairOrderProblem` serves X-11; separate producer factory `createOrdered` refuses non-canonical pairs); one canonical encoder; `DecisionLines.split` and `decisionRecord` (strict UTF-8 → decode → validate → byte-equal re-encode); OC-5 `mappingInputDigest` and `componentDigest` byte contracts (inputs rejected, not repaired); md1 and v1 unchanged. Adding `md2` to `IdGrammar.ReservedPrefixes` is a contract narrowing for ExternalId and Venue/Institution/Topic ID parsing (no `md2` namespace found in source or golden data); spark `NonMentionIdPrefixes` (GraphExportReader.scala:101) must add `md2:` first. Tests listed (goldens, non-canonical negatives: reorder, whitespace, CR, BOM, `-0`, `1.0`, escapes, duplicate/unknown keys, invalid UTF-8; md2/OC-5 frozen vectors cross-checked against the test-engineer reference).
- **B2 `decision-run-completion-v1`:** fields runId, snapshot, decisionPolicyVersion, evidenceClass, files [{path, sha256}], candidate {…}, upstreams (exactly three roles; IDENTIFIER `policyVersion` null), provenance; codec does strict reading and the LEXICAL listed-path rule only (plus proposed no-NUL/control-character rule); `files: []` structurally valid; additive only.
- **B3 `researcher-membership-v1`:** fields and `MembershipClass`; reason tokens; row-local validation per class (cross-row checks stay T-1..T-10); file framing sorted by mentionId; `researcher-v1` and `authorship-v1` unchanged (E7-B, no researcher-v2).
- **B4 `review-queue-item-v1`:** `rqi1:` ID from (kind, componentDigest), not reserved (Ids.scala:332-390 convention); `COMPONENT_BLOCKED` with per-check facts; no names, identifier values or scores; the Q3 kind waits for A13 (its key is not a componentDigest).
- **B5 `researcher-count-v1`:** one canonical JSON document + LF; header fields; rows DBLP, OPENALEX, ALL; every cell a JSON string in the policy's pinned byte forms; the codec enforces table-internal identities only (T-1 per row, T-2, DBLP + OPENALEX = ALL, ratio parts, uncovered split, component accounting); cross-artifact invariants stay X-10.
- **B6 `resolution-run-completion-v1`:** later, once ER fixes its members.

## C. Proposed small orders (shared source, both variants; gate `sbt check`, then ER consult, then code-reviewer)

D1 IDs and digests (md2, componentDigest, OC-5; `md2` reservation only if Q-A approved) → D2 `match-decision-v2` record (needs A13 Q5/X-14 for matchPath) → D3 decision-line helpers → D4 `decision-run-completion-v1` (needs A13 F-3) → D5 membership → D6 review item → D7 count table (needs A13 F-4, Q1/Q2) → D8 resolution-run completion. Recommendation: D1-D4 after the A13 delta is reviewed; D5-D7 after policy acceptance. Other owners: spark-engineer (`md2:` prefix), hadoop-engineer (decision-run gate with the file-system mechanism, after D3/D4), test-engineer (binding the reference vectors to core functions).

## D. Policy text a codec cannot implement as stated (for ER / the human)

1. "Reads strictly" for Dc mixes lexical and file-system facts; a pure codec can do only the lexical part; the policy should state the codec/gate split.
2. **Role-law conflict:** domain-engineer's law "validation rejects invalid pair ordering" vs policy §3 :154 / §9 #2 (decode must accept out-of-order pairs); plan: keep the law at the producer boundary (`createOrdered`), admit out-of-order only in decode — needs an explicit decision.
3. Self-pairs (left == right) are "not in PairOrder" literally, so would decode and give X-11; recommend rejecting at decode (X-7); ER to state which.
4. §9 #13 `sources = {left source, right source}` cannot be checked by a codec for MENTION records (mnt1 IDs do not encode source); only a gate with the mention lines can.
5. `md2` in `ReservedPrefixes` (§9 :431) narrows frozen v1 codecs, against "existing frozen contract behaviour is preserved" (Q-A).
6. `researcher-v1` rejects an anchor equal to a squashed name (SourceRecords.scala:540-545): a rawName squashing to the OpenAlex A-ID would make the minted row unwritable; the policy has no refusal for it.
7. Two hash forms (bare 64-hex for componentDigest, inputDigest, policy SHA-256; `sha256:`-prefixed in completions); A13 F-3 should pin each.
8. A pair decision's `inputDigest` is undefined until a scoring policy pins it.
9. The Q3 review item cannot use "ID is a function of (kind, componentDigest)".

## E. ER consult points / F. open questions

Consult: md2 tag/field order/stored-order hashing/self-pairs; v2 field set (drop `decidedAt`, matchPath null for MENTION_RESEARCHER, score range, componentDigest extension, ACCEPTED-only MENTION_RESEARCHER, provenance.sources); canonical-line algorithm; Dc members and evidence-class sets; membership row rules and order; count-table string cells and codec-vs-X-10 split; review-item facts and `rqi1`; the researcher-v1 anchor/name case. **Human: Q-A** reserve `md2` (owner recommends, with explicit acceptance of the narrowing) or not; **Q-B** approve the producer/decoder split as the exception to the pair-ordering law; Q-C confirm the file-system mechanism lives in the hadoop gate (orchestrator: matches the ratified ownership — hadoop-engineer owns the jobs and gate); Q-D timing (as C); Q-E executor owners — settled by the ratified 95a (hadoop-engineer).

**Orchestrator disposition:** D-items 1, 3, 4, 6, 7, 9 go to entity-resolution-engineer as a consult after the A13 delta is reviewed (they are policy questions, not part of the authorized A13 scope); Q-A and Q-B go to the human; no implementation order is issued before the A13 review.
