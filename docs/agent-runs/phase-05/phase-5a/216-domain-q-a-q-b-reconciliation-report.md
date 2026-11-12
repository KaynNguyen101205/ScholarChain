# Record 216: domain-engineer 5A-DE-P2 — Q-A/Q-B reconciliation with the contract plan (planning only)

Stored by the orchestrator. Order `212`. No file written (owner's `git status` check; no sbt). Planned against policy `6c2b4d99…0530`.

**Process deviation (owner-reported):** a slow read-only `find` over `modules/` was moved to the background; the owner stopped it with `pkill` and confirmed with `ps`/`pgrep` that no `find` remained. It wrote nothing. Note for the human: `pkill` matches by process name and could in principle affect same-named processes of other agents; future orders forbid process-kill commands and recursive `find` over `modules/` (use `git ls-files`).

## Revised plan (owner)

- **D1 IDs and digests (additive only):** `MatchDecisionV2Id` (`md2:`) and `ReviewQueueItemId` (`rqi1:`) in Ids.scala; `StableIds.matchDecisionV2Id` (IdHash v1, stored-order endpoints, no runId/timestamp, Left for a self-pair), `componentDigest` (SHA-256 hex over sorted distinct `mnt1` + LF, ≥ 2 members), `mappingInputDigest` (OC-5, §6.3), `reviewQueueItemId` for COMPONENT_BLOCKED (`[kind, componentDigest]`) and ORCID_SPLIT_ACROSS_RESEARCHERS (`[kind, n, r1..rn]`, n ≥ 2, sorted distinct). Can start after the A14 review (done, record 215).
- **D2 `match-decision-v2`** (blocked on F-1, F-2), **D3** decision-line helpers, **D4** decision-run completion lexical codec (parallel with D1), **D5** membership, **D6** review-item record (waits on F-7), **D7** count table, **D8** resolution-run completion (waits on F-8). Recommendation: implement and gate D1-D4 locally but commit only after policy acceptance (a committed label is frozen).
- **Q-A:** `ReservedPrefixes` keeps its 14 entries; neither `md2` nor `rqi1` added; `ExternalId`/`VenueId`/`InstitutionId`/`TopicId` keep accepting `md2:`/`rqi1:` namespaces (pinned by D1 tests); v1 `MatchDecisionId` md1-only; the v2 codec validates endpoints by declared kind, never via `anyNodeIdProblem`; v1 goldens unchanged; **no contract break**; new records in a separate `ResolutionContracts` registry.
- **Q-B:** `MatchDecisionV2.create` (only public factory) refuses non-canonical order and self-pairs; decoder (`private[domain]` structural validator) keeps a reversed pair in stored order and rejects a self-pair (`left == right`); `pairOrderProblem` serves X-11; no other path builds a reversed record; the domain-engineer role law ("validation rejects invalid pair ordering") now applies at the producer boundary with the order-198 exception (factory-engineer may note it in the role file — a constitutional change, not made). Reversed fixtures must be written as JSON text.
- **matchPath:** WireEnum of exactly the four values; missing, non-string or any other string → the line does not decode (X-7); ACCEPTED + LLM_ADJUDICATED decodes (X-14 is the gate's).
- **Completion read split:** codec (D4) lexical only — file name `decision-run-completion.json` (one segment), strict UTF-8 and JSON, members, `isTextHash` hashes, lexical path rule; IDENTIFIER `policyVersion` absent; hadoop gate does the whole file-system mechanism, the classification table and the actual-FIFO subprocess test required by order 198 §1.
- **Spark:** adding `md2:` to `NonMentionIdPrefixes` now would make works with an `md2` venue namespace NOT_MENTION_LEVEL; recommend adding it only when a reader-read output can carry an md2 ID, and recording the venue-namespace consequence.

## Findings for entity-resolution-engineer (policy text vs plan)

- **F-1 (blocks D2):** §9 #6 requires one of the four `matchPath` values on every record, but §6.3 sets none for an emitted AuthorMention→Researcher decision — pin a value or a per-kind exception.
- **F-2 (blocks D2):** per-kind structural requirements in the codec turn several inputs the policy lists as X-3/X-5 into X-7 (required anchor fields, null `candidateId` on a pair kind, a researcher-first AuthorMention→Researcher record) — state the per-kind structure (proposal: no outcome restriction by kind; anchor fields structural only; `candidateId` required on pair kinds).
- F-3: confirm that a grammatical but wrong md2 ID (≠ formula) does not decode (X-7), and add it to (u) or §9 #3.
- F-4: confirm md2 snapshot fields = the bound J01/J02 snapshots (§2.1 own values; Dc entries for input decisions).
- F-5: §9 #13 "sources = {left, right}" is uncheckable by a codec for `mnt1`/`scw1` — withdraw or reword.
- F-6: :375 ("must list `md2:`") vs :503 ("no later than …") inconsistent; neither states the venue-namespace narrowing (also record 215 O2).
- F-7: does T-13 compare a review item's provenance and schema version? :214 does not list it as unchecked.
- F-8: `resolution-run-completion-v1` lists only the table and membership; the `authorship-v1` lines, emitted decisions and review items (read by T-10/T-12/T-13) are not hash-bound by any completion.
- F-9: Dc strictness beyond the policy: (a) reject NUL in listed paths only (other control characters are legal names); (b) a listed path equal to the completion's own name; (c) "reads strictly" is not byte-canonical — confirm.
- F-10: no size bound on Dc or decision files; any gate bound is an outcome missing from the classification table.
- F-11 (record 175 D-6, open): a rawName that squashes to `a<digits>` makes the `researcher-v1` row unwritable (SourceRecords.scala:538-544, :472-473) with no refusal; and §6.3/§7.5 do not say whether the run emits `researcher-v1` rows.
- F-12: `authorship-v1` `confidence`/provenance unset and unchecked (same as record 215 O1); proposal `confidence` null.
- F-13 (low): an escaped `matchPath` spelling decodes then fails the canonical-line rule (same result X-7); wording.
- F-14 (low): a pair decision's `inputDigest` undefined until a scoring policy pins it.
- F-15: settled (no componentDigest on decision records; consistent with :214).

**Orchestrator disposition:** order 198 requires ER and domain-engineer to reconcile Q-A/Q-B before implementation. F-1..F-15 (with record 215 O1/O2) are policy-text questions; resolving them changes the policy hash and therefore re-triggers review and the reference refresh now in progress (order 211). They are returned to the human with the acceptance request, with the recommendation of one ER reconciliation pass (A15) before any D1-D8 implementation order.
