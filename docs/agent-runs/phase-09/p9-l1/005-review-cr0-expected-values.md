# Record 005: CR-0, read-only code-reviewer review of record 002 (expected values)

Author: orchestrator, 2026-11-13. This record summarizes the review. The reviewer wrote no file.
Its full reports were returned to the orchestrator session as hand-back messages. They are not
stored verbatim here: the orchestrator transcribed the finding IDs, the verdicts and the
dispositions below. Before any implementation, the orchestrator corrected record 002 in place, as
its preamble allows, and logged every revision in its preamble.

Reviewer: `code-reviewer` (tools Read, Grep, Glob; no Bash, no writes). It worked one continuous
thread across 7 rounds. In round 1 it re-derived every value from §1-§3 alone.

| Round | Revision reviewed | Verdict | Findings (owner: orchestrator) | Disposition |
|---|---|---|---|---|
| 1 | 1 | REQUEST_CHANGES | No numeric errors in §4, §5.1, §5.2, §5.4, §5.5, §6 orders or §7. D1-D4: incomplete tie groups in §6. A1-A12: ambiguities (hop versus weighted distance; participation-coefficient basis; INJ-6 atom type; number versus precedence rule; INJ-9 either/or; rounding tolerance; WALL edges; WALL community fields; RQ1-V default limit; edge tie and orientation; RQ3-V J optional; A12 was outside the reviewer's sources) | Fixed in revision 2 |
| 2 | 2 | REQUEST_CHANGES | N1: the numeric rule contradicted T3/T4 and the §6 tolerance. N2: PARTIALLY_SUPPORTED was vacuously true. N3: identity semantic-only contradicted the precedence. N4: DESCRIPTIVE could launder relationships. L1-L4: minor | Fixed in revision 3 |
| 3 | 3 | REQUEST_CHANGES | R1: §7 values had no carrying evidence (bridge profile, component summaries, aggregates). R2: DESCRIPTIVE malformed versus unverified was undefined. R3: identity laundering through DESCRIPTIVE, and the shared-name problem. R4-R8: numeric confidence, the 0.375 boundary, comparators, verbatim normalization, rule-2 subject | Fixed in revision 4 (evidence catalogue §5.6) |
| 4 | 4 | REQUEST_CHANGES | F1: the §6 heading had been deleted by the orchestrator's edit. F2: AMB coauthors versus abstention rendering. F3/F4: DESC-1 and DESC-3 could each be read two ways. F5: population completeness had no source. F6: CC2 histogram and default `maxPathDepth` literals were missing. C1-C6: cosmetic | Fixed in revision 5 |
| 5 | 5 | REQUEST_CHANGES | M1: the malformed-atom check covered only DESCRIPTIVE, so a relationship proposed as IDENTITY_ATTRIBUTE could leak into `uncertainty`. a1-a7: cosmetic | Fixed in revision 6 (type-fit check for every type; INJ-7c) |
| 6 | 6 | REQUEST_CHANGES | G1: "identifier" and "relational content" were undefined, and a literal reading made required structural IDs and single-subject aggregates malformed. Two cosmetic notes | Fixed in revision 7 (typing definitions; W-1) |
| 7 | 7 | **APPROVE** | None blocking or material. Literal evaluation: all §8.6 cases match their expected status, and every §7 required statement has a well-formed atom and a carrying item | — |

Fixture-derived values (§4-§5) were unchanged from revision 1 through revision 7. The reviewer
confirmed this in rounds 1, 2 and 4. Revisions 2-7 changed definitions, rules, cases and
completeness only.

Final state: record 002 revision 7 is frozen for P9-L1 implementation. Its SHA-256 is in the
orchestrator's return message and in record 006 (session verification), which the next session
writes. Any later change needs a successor record.

Process note: the orchestrator authored record 002 and also corrected it. The reviewer stayed
read-only and never edited it. One orchestrator editing error was caught by review: revision 4
deleted the §6 heading, and revision 5 restored it.
