# Record 176: entity-resolution-engineer 5A-ER-P2-A13 — final bounded clarification pass (human order 168 §2)

Stored by the orchestrator. Order `170`. **DRAFT. Not effective.** The owner wrote only the policy file (no scratch files); the orchestrator produced the diff from its own pre-edit snapshot.

**Orchestrator verification (observed):** snapshot `541988099851…7054` (= required pre-edit hash); after `bc2e9504d294e74014c6e3020a138aba831c6a29e541b4a7127b00e36d3826ee`, 628 lines (was 565); diff `176-researcher-resolution-a13.diff`, sha256 `8f6d1e2754cfa0755896158b0ec8d7b08ca4ea03aaebc295df1956c16c9a9e9a`, 313 lines, 20 hunks; "DRAFT. Not effective." once; `git status -- modules tests`: only the policy and the two unchanged test-engineer files (tool `c5192714…`). No sbt; no gold, packet or return file read.

## Rule changes (owner's numbering; RC-54 unused)

- **RC-45 (Q1/H6):** §13 [628]: every `researcher-count-v1` report states that C-8 is dormant on current J01 output (by-check `C-8` = 0 means the check could not fire).
- **RC-46 (Q2): T-11** [421] recomputes `componentsWithSingleAssertedOrcid` and `orcidsSplitAcrossResearchers` from the bound runs (never from written values or membership rows); mismatch → X-10. Mirrors: §2.2 T-11 row [180]; "T-1 to T-10" → "T-1 to T-12" at [190], [201], [399], [431], [563], [582], [591].
- **RC-47 (Q3):** review-item kind `ORCID_SPLIT_ACROSS_RESEARCHERS` [253]: one item per ORCID value counted by `orcidsSplitAcrossResearchers`, keyed by (kind, sorted researcher IDs), citing the sorted J03 `orcid` observation IDs; copies no ORCID value, name or author ID; changes no class, count or ID. Mirrors [251], [254], [258], [283], [198], [619]; X10 gains one item [536].
- **RC-48 (Q5/H5): X-14** [567]: refused when any decision record is ACCEPTED with `matchPath` `LLM_ADJUDICATED` (any kind, per record); evaluated in S4 only; read set DR `outcome`, `matchPath` [194], [143]; listing order ends at X-14 [569]; §9 #6 `matchPath` required [474]; §12 E2-c (E2-a needs a successor label changing X-14) [617].
- **RC-49 (authorship-year invariant): T-12** [422] recomputes each `authorship-v1` line's `year` from the one decoding works line of the mention's run of origin (null included); mismatch, or a `mentionId` not in B-3 → X-10. Mirrors [181], [56], [349].
- **RC-50 (FIFO):** segment attributes read before opening; open only a directory; step (i) for every present Dc [86].
- **RC-51 (supported inputs)** [109]: local file system via `java.nio.file`; no change to the tree or to any link at or above the run directory during the run; only directories and regular files below it. Outside it the policy fails closed where it detects a problem; a concurrent swap can still block. A scope statement, not a refusal.
- **RC-52 (empty completion):** step (i) unconditional; DL(e) [142], B-2 item 1 [40], fail-closed clause [134].
- **RC-53 (failed open/read)** [88-105], one table: run directory not opening / no SecureDirectoryStream → not strict; segment or file first read `NoSuchFileException` or symlink → absent; segment first read a directory → open; any other first-read result → not strict; any failed open, failed or disagreeing second read, null or unequal fileKey, failed channel read → not strict; both reads agree and channel read to end → present. "No failed open makes a file absent."
- **RC-55 (hash forms)** [72]: only `sha256:` + 64 lowercase hex as a JSON string (cited `JOBS.md:330`, `:335`, `:596`; `Validation.scala:94-98`; `PublicationGate.scala:361-362`; `CandidatePublication.scala:450`; `IdentifierPublication.scala:225`); no bare, upper- or mixed-case form; other forms are not equal (Dc not strict / `openCandidate` refuses → X-2, or S1 when X-1 holds). The "whatever their written form" sentence removed.
- **RC-56 (numeric forms)** [203]: `maxClusterMembers` must be the JSON integer token `1024` (`1024.0`, `1.024e3`, `1024e0`, `-1024`, `"1024"` → X-9 in every state); T-3/T-4 counters and `rejectedRecords` digits-only (`rejectedRecords` read strictly, `IdentifierPublication.scala:272` → X-2; a counter in another form → X-2 if the gate refuses it, else treated like `NOT_RECORDED` → X-10); codec-decoded values (`position`, `year`) compared as decoded.

## Wording

W-1 run-directory re-pointing residual (2) with its SHA-256 bound (3) [111]; W-2 "with the same call as the first read" [86]; W-3 probe 2 printed only equality, non-null fileKey shown by `output.txt:2`, `output3.txt:7` [121]; W-4 platform evidence PE-1..PE-14 VERIFIED with probe-line citations and PA-1..PA-4 ASSUMPTION (case-insensitive fileKey claim marked PA-4) [113-132]; W-5 OC-5 implementation routed to domain-engineer [615]; W-6 Status [7] and §12 [609], [621]: every revision R1-R6, A1-A13 is DRAFT and produced no accepted run; after acceptance any behavioural change requires a successor label; W-7 "Local file system only" paragraph [107]. Confirmed unchanged: Q1/H6 :64, Q4/H1 [372], Q8 [283], [431], Q9/H2 [611], H3 [288], [292].

## Sweep (new §11 "Failure inputs closed (record 170)" [603])

| Input | State | While DRAFT | Once accepted |
|---|---|---|---|
| (h) ACCEPTED record, `matchPath` `LLM_ADJUDICATED` | S4 | [X-9, X-14] | [X-14] |
| (h′) same record UNRESOLVED or REJECTED | S4 | [X-9] | not refused |
| (i) bad `maxClusterMembers` token | S4 | [X-9] | [X-9] |
| (j) bad hash form in Dc | S2 | [X-2, X-9] | [X-2] |
| (k) non-directory segment | S2 | [X-2, X-9] | [X-2] |
| (l) failed open, second read or channel read | S2 | [X-2, X-9] | [X-2] |
| (m) empty completion, run directory does not open | S2 | [X-2, X-9] | [X-2] |
| (n) T-11 or T-12 mismatch | S4 | [X-9] | [X-10] |

All earlier §11 inputs, T-9 (A)-(E), §4.4 (A)/(B), §2/§2.1 examples, §10 X1-X10 and the combined table keep their results; X10 gains the ORCID-split review item (no listing change).

**Expected reference changes (owner, for test-engineer):** abstract "segment open fails"/"file open fails" states move from absent to not strict (with a present P2 file: S1 [X-1] → S2 [X-2]); upper-case hex (reference A-19) now not equal (not strict); records need `matchPath`; X10 outputs gain the review item; T-11/T-12 need output-failure vectors; F-1 unchanged (already the unconditional reading).

**Assumptions:** Dc and run configuration read as JSON with number tokens kept as written (codec requirement); Dc read before step (i). **Risks:** new domain-engineer work (`matchPath` required in `match-decision-v2`; second review-item kind); candidate-gate strictness on outcome counters unverified (both branches stated); header-only counters in other forms not addressed (no rule compares them); supported-input rule untestable, concurrent-swap hang remains; probes cover JDK 17 on Ubuntu only.

NEXT: code-reviewer review of the A13 delta (order `177`) and test-engineer refresh against this diff (order `178`), in parallel; then code-reviewer review of the two reference files (order `179`).
