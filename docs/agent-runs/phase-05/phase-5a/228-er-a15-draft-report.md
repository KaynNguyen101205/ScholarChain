# Record 228: entity-resolution-engineer 5A-ER-P2-A15 draft (step 1 of the reconciliation exercise; human order 223 §3)

Stored by the orchestrator. Order `226`. **DRAFT. Not effective.** No sbt; no gold, packet or return file read; only the policy written.

**Orchestrator verification (observed):** snapshot `6c2b4d99…0530` (= required pre-edit hash); after `6ddbf32d907c2ec26bfc784ad379932b860581d9d5f5e97bdbe98cfaac3af31d`, 896 lines (was 646); diff `228-researcher-resolution-a15-draft.diff` (orchestrator, from its own snapshot), sha256 `d30af514…`, 621 lines, 23 hunks; "DRAFT. Not effective." once; `git status -- modules tests`: only the policy and the two unchanged reference files.

**Where:** §2.1 byte bound (:116) and codec/gate split with bounded FIFO subprocess tests (:118); §3.1 per-kind structure (:239); §4.4 review-item ID (:296); §7.4 T-10 rewritten (:468), T-14 new (:472); §7.6 published artifacts and `resolution-run-completion-v1` (:483); §9.1 scoring-policy dependencies (:569); X-15 (:658, §2.2 :216); §11 inputs (v)-(ab) (:698); **Appendix A contract matrix (:725-896)**, A.1-A.11 (pair records, emitted MENTION_RESEARCHER records, decision-run completion, membership, count table, authorship-v1, review items, researcher-v1 rows, resolution-run completion, output provenance, other input contracts), columns field / producer / type / null rule / bytes / validation owner / completion binding / independent test.

## Rule changes RC-68 .. RC-86 (owner; exact before/after in the owner's report and the diff)

- **RC-68 (item 1; 216 F-1; 221 #1):** `matchPath` required on pair records (four values); **null on every MENTION_RESEARCHER record** (derived; cites accepted decisions in `citedDecisionIds`); a non-null value there → X-7; X-14 applies to pair kinds only; §6.3 MAPPED row and OC-5 bullet updated.
- **RC-69 (item 2; 216 F-2):** new §3.1 per-kind structure; structural failure → X-7 only, semantic refusals after decoding; D-2, X-5, per-record paragraph updated. **Listings that change:** (w) researcher-first line [X-3, X-5] → [X-7]; (w′) WorkId endpoint on a MENTION_MENTION line [X-3, X-5] → [X-7]; (w″) null candidateId on the only citing line [X-3] → [X-4, X-7]; (w‴) grammatical non-formula md2 → [X-4, X-7].
- **RC-70 (216 F-3, F-4):** md2 = `IdHash.id("md2", tag, "v1", [kind token, leftId, rightId (stored order), dblpSnapshot, openalexSnapshot, decisionPolicyVersion, inputDigest])`, codec requires equality (X-7); emitted snapshots = bound J01/J02 own snapshots; input snapshots not compared.
- **RC-71 (216 F-5):** §9 #13 withdrawn (provenance structure-only).
- **RC-72 (item 7; 215 O2; 216 F-6):** readers classify IDs by the field's declared type; **neither `md2:` nor `rqi1:` added to Spark `NonMentionIdPrefixes`**; dedicated `ReviewQueueItemId`.
- **RC-73 (item 6; 216 F-7; 219 F-6):** review-item ID `rqi1:` + `IdHash.id("rqi1", "scholarchain.review-queue-item", "v1", fields)` with exact preimage bytes for both kinds (COMPONENT_BLOCKED: kind, componentDigest; ORCID_SPLIT: kind, n, sorted researcher IDs); T-13 bound to it and to the §7.6 provenance.
- **RC-74 (item 3; 216 F-8):** new §7.6: six artifacts (AUTHORSHIPS, COUNTS, DERIVED_DECISIONS, MEMBERSHIP, RESEARCHERS, REVIEW_ITEMS) bound by `resolution-run-completion-v1` (schemaVersion, runId, snapshot, policyVersion, policySha256, evidenceClass, producer, decisionGateByteBound; five upstreams with runDir, completionSha256, labels; six artifacts with schemaVersion, records, files {path, bytes, sha256} reusing job-completion-v1 entries); publication protocol of candidate-run-completion-v1.
- **RC-75 (item 5; 216 F-11):** the run emits `researcher-v1` rows (members pinned); **new X-15 `RESEARCHER_ROW_UNREPRESENTABLE`** (S4, after computation, only when none of X-1..X-9, X-11..X-14 holds; X-10 requires X-15 not to hold); input (y) [X-9] / [X-15].
- **RC-76 (item 4; 215 O1; 216 F-12):** `authorship-v1` `confidence` null on every line; output provenance defined (§7.6); T-12 checks both.
- **RC-77:** T-10 becomes a full recomputation of the derived-decision set; **new T-14** (membership, researcher-v1, count table, every member and value); X-10 = T-1..T-14; "Closed" paragraph: every member of every emitted record is checked except schemaVersion and byte encoding (codec).
- **RC-78 (item 8; 215 O5):** lexical codec checks separated from gate file-system checks; real gate requires bounded subprocess tests with actual `mkfifo` FIFOs at the completion name, a directory segment and a listed file (plus link/directory/regular controls); no in-process test may open a FIFO.
- **RC-79 (216 F-9):** Dc file `decision-run-completion.json`, `schemaVersion` member; strict reading not byte-canonical; extra members unread; listed-path rule adds no NUL in a segment and no path equal to the completion's own name.
- **RC-80 (216 F-10):** byte bound on channel reads (declared by the gate, recorded as `decisionGateByteBound`).
- **RC-81 (216 F-13):** escaped matchPath spelling → non-canonical line → X-7.
- **RC-82 (item 9; 216 F-14):** §9.1 scoring-policy dependencies (pair inputDigest, outcome/matchPath assignment, scoring members, producer obligations), OC-5 kept separate.
- **RC-83:** every file hash, including this policy's header hash, in `sha256:` form; componentDigest and inputDigest stay bare hex.
- **RC-84 (215 O3, O4, O6):** wording.
- **RC-85:** §11 inputs (v)-(ab) with listings; sweep confirms every earlier input keeps its listing.
- **RC-86:** housekeeping.

**Owner assumptions:** the run emits researcher-v1 rows (S-5 exists for them); provenance producer token left to hadoop-engineer; md2 tag and kind tokens are proposals for domain-engineer; count-table provenance depends on domain's layout. **Risks:** large delta (+250 lines); reference refresh needed; T-14 is broad; four input classes change listings (RC-69); A-B-A/PA-5/PA-6 residuals unchanged.

**Open questions for the checkers (owner):** domain D-1..D-7; hadoop H-1..H-8; spark S-1..S-4; test-engineer T-1..T-7 (full text in orders 229-232).

NEXT: step 2 — domain-engineer (229), hadoop-engineer (230), spark-engineer (231), test-engineer (232) check in parallel; step 3 — one consolidated ER pass; then code-reviewer on the combined delta, reference refresh, human acceptance.
