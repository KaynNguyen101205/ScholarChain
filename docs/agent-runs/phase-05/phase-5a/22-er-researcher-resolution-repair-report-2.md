# Record 22: entity-resolution-engineer second repair report 5A-ER-P2-R2 (`researcher-resolution-v1`)

Stored by the orchestrator. Order `20`; review being repaired: record `19`.

**Orchestrator verification (`sha256sum`):** before `9381261843768632685cf29215e8297ce9fb138552580c44f217c62804b9ed22` (403 lines); after `898da67ab0979470d980730f4b4e9590ad42e95177d972a03a535bdac993201c` (410 lines). Header still DRAFT.

## Owner's dispositions (summary of the verbatim report; lines in the new file)

- **N1 CLOSED.** "Fires" means "blocks": §0 :26 (a check fires exactly when it blocks; only C-5 under E6.2-B can hold without firing); :27 M0 = "none of C-1 to C-6 blocks"; :80; C-5 :88 (fires under E6.2-A; under E6.2-B never fires, recorded only through §4.5, not listed among fired checks or `blockingChecks`); matching wording :104, :110, :146; `blockingChecks` :270.
- **N2 CLOSED.** C-4, C-5, C-7 compare normalized J03 values only. :50 no longer claims completeness; `rejectedRecords = 0` means no record rejected, the only reject is `TOO_MANY_OBSERVATIONS` (JOBS.md:906, :923, :965). New "Normalized values only" paragraph :52 (`isEligible`, ExactIdentifiers.scala:122-124; JOBS.md :915, :918, :975); non-normalizing values excluded and counted at run level; the reviewer's d1/o1 case stated. :80, C-4 :87, C-5 :88, C-7 :90 say "normalized". :218 adds `NOT_NORMALIZED_ORCID` and `NOT_NORMALIZED_OPENALEX_AUTHOR` to the table header as run-level counts outside rows and ratios (names confirmed in the committed demo expected JSON). §2 :47 permits reading them.
- **N3 CLOSED.** Per-researcher anchor provenance. :54 quotes record 02 :89 and states the deviation (single-subject keys form no J04 group, JOBS.md:943, so J03 observation IDs are the required provenance; group ID cited only where one exists). Membership fields :271, repeated on each MAPPED member row: `rulesFired` (S-4 rung and basis), `anchorObservationIds` (sorted J03 observation IDs on members carrying the anchor value; empty for rung 3), `anchorGroupId` (J04 `G` group `eig1` where one exists, cited, never identity). Same fields on each ACCEPTED AuthorMention→Researcher decision (§6.3 :202) and, under E7-A, the `researcher-v2` row. §9 row 9 (:319) adds `anchorObservationIds` to `match-decision-v2`. §2 :47 allows the group-ID read as citation only. T-9 (:264) now checkable from this provenance (only invariant change beyond N4). Examples: X1 :339 (one observation, null group), X8 :366 (group exists and includes non-member `o82`).
- **N4 CLOSED.** T-7 (:262): membership rows with non-null `openAlexAuthorIdsMerged` = `mentionsInComponentsMergingOpenAlexAuthorIds` in every row (0 under E6.2-A).
- **N5 CLOSED.** :246 optional diagnostic `openAlexAuthorIdsSplitAcrossResearchers`, E6.1-B only (ALL row), feeds no rule; omitted under E6.1-A (0 by C-7). X8 contrast :368 notes it would be 1 under E6.1-B with E7-A.

**Validation (owner):** §10 combined example unchanged (DBLP 6/5/1/2/1/1/1 rate 3/5; OpenAlex 6/6/1/2/1/2/0 rate 3/6; ALL 12/11/2/4/2/3/1, 1 researcher, rate 6/11; variant 8/11); X8 unchanged (3/2, MAPPED 2, UNCOVERED 1, rate 0/2; contrast CONFLICT 4, 4/4). Metrics N/A.

**Assumptions:** J03 counter names `NOT_NORMALIZED_<ns wire name>` (IdentifierCounters.scala:182-183); `openIdentifier` exposes J04 groups as well as J03 (JOBS.md:1013); reviewer's JOBS.md :905/:983 content found at :906, :923, :965 at HEAD.
**Risks:** `NOT_NORMALIZED_*` counts cover the whole identifier run, not split by mention or component. T-9 binds the new provenance fields, so domain-engineer's `researcher-membership-v1` and `match-decision-v2` must carry them. New column name needs reviewer confirmation.

**Commands (owner):** sha256sum, wc -l, git status --short modules/; read-only grep/sed on JOBS.md, ExactIdentifiers.scala, IdentifierCounters.scala, GraphRecords.scala, record 02, phase-4f base.identifier-demo.expected.json. No sbt; no evaluation.

STATUS: COMPLETE. NEXT GATE: code-reviewer confirmation re-review, then human acceptance of E5, E6, E7 and OC items.
