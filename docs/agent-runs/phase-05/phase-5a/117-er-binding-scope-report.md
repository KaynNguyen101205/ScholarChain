# Record 117: entity-resolution-engineer 5A-ER-P2-A4 — binding defined, complete evaluation-scope table (record 115)

Stored by the orchestrator. Order `116`. **DRAFT. Not effective.**

**Orchestrator verification:** pre-edit `52ad72e1…c050`; after `b4e35b405d1a349d676377d0114c431e092d7fad29acdf3c832909fadbd225c4`, 455 lines; regenerated `diff -u` equals the owner's (`117-researcher-resolution-a4.diff`, sha256 `38980ea1b65c5a060bf85de47f47d8275e7ce3505ed147aba674e2b2b10b67c6`; 6 hunks at old -4, -17, -31, -44, -272, -397). Changed sites (new file): :7 status; :20 new term "Bound"; :36 B-1; :37-45 B-2 rewritten as the definition; :53 §2 J01/J02 row; :57 identifier binding; :281 §7.5 `source`; :412-438 §11 (X-1..X-13 rows, listing rule, evaluation-scope table, closed failure inputs, per-record rules). No sbt.

## Rule changes for the human

- **RC-9 "bound" (B-2):** five slots (decision, candidate, identifier, J01, J02); each slot entry is one presented run. Decision run bound iff exactly one entry, X-1 false, completion reads strictly. Candidate run bound iff the decision run is bound, one entry, `openCandidate` opens it, and it matches the decision completion's candidate entry field by field. Identifier, J01, J02 bound iff the candidate run is bound, one entry, the candidate run's gate for that role opens it, and it matches both the candidate completion's and the decision completion's entry for that role field by field. "Field by field" = RunId, snapshot, policy version, evidence class, completion SHA-256; an absent entry does not match. A run missing, presented twice, refused by its gate or not matching is **unbound**, and so is every run bound only through it — never "bound but not matching". X-2, :57, B-2 and the old :414 now agree (narrowest option).
- **RC-10 (new check):** the decision run is bound only if the records read are exactly the files its completion lists, each with its listed SHA-256.
- **RC-11 evaluation-scope table:** S1 X-1 holds → exactly X-1, X-6, X-9 (as RC-1). S2 binding part of X-2 holds → exactly X-1, X-2, X-6, X-9. S3 only the rejected-records part of X-2 → as S2 (unreachable through the gates: `openCandidate` refuses it, JOBS.md:1316; defensive). S4 all five bound → X-1..X-9 and X-11..X-13 against named targets; X-10 only when none of those holds. **Deviation from the orchestrator's recommendation (decision needed):** X-2 is not added to S1 (with two decision entries no decision run can be bound, so X-2 would hold on every S1 input and add nothing; keeps the record-105 results verified in record 115); the alternative adds X-2 to S1, making S1 [X-1, X-2, X-9].
- **RC-12:** X-1 counts slot entries, not distinct runs; policy versions taken from the completions plus the records that decode.
- **RC-13:** a record "cites" the published candidate of the same kind and pair in PairOrder canonical order; X-3 holds if it cites none or its `candidateId` names another; X-4 holds if no record cites a candidate; a record stored out of order raises X-11 only.
- **RC-14:** X-5 checks each endpoint against its record's declared kind (MENTION against B-3 `mentionId`s; WORK against the J01/J02 `works` lines' `workId`s — a new §2 read of the `workId` field only, used only by X-5; any other kind → X-5); the J03 part limited to `orcid` and `openalex-author` observations of the bound J03 run.
- **RC-15 (X-6 an allow-list):** any input presented outside the five slots → X-6; a run in a slot is judged only by binding (a Crossref J02 run in the J02 slot gives X-2, not X-6).
- **RC-16 (X-7 widened):** an undecodable line → X-7 and is not a record for any other rule (a candidate whose only decision lines fail to decode also → X-4); NIT 3: a line whose single `sourceType` is not its run of origin → X-7; the duplicate-slot check runs over J01 and J02 together.
- **RC-17:** X-8 when at least one bound run is `SYNTHETIC` and at least one has any other class (every other class counts as REAL).
- **RC-18:** X-9 requires exactly the four options, each named once, and `maxClusterMembers` the integer 1024; DRAFT read from the hashed bytes of this file.
- **RC-19:** X-13 not raised by an endpoint whose ID is in both J01 and J02 (no single run of origin; X-7 holds).
- **RC-20:** X-11 applies by the record's declared kind.
- **Wording only:** NIT 4 (RC-8: "not refused by X-13; X-3, X-4, X-5 and X-11 still apply"); NIT 2 (:281 `source` = run of origin as `DBLP`/`OPENALEX`; no change on non-refused input since RC-16 refuses mismatches); NIT 5 (:53 bound J02 is always OpenAlex, JOBS.md:360, :1152); X-10 scope sentence; :7 provenance.

## Failure inputs, written into §11

Record 105 (A), (B), (C): S1 → [X-1, X-9] DRAFT, [X-1] accepted. Record 115 (E): C2 presented, R records C1 → C2 unbound, and so identifier, J01, J02 → S2 → [X-2, X-9] DRAFT, [X-2] accepted. (E′) variants (zero decision runs plus J01 SYNTHETIC with J02 REAL, or two J01 mention lines in one (workId, position), or two entries in the J01 slot): all five unbound → S2 → [X-2, X-9] DRAFT, [X-2] accepted.

**Assumptions (owner):** the decision-run completion records the candidate run and all three upstream roles (B-2 already required it); that completion contract is unnamed and proposed (domain-engineer).
**Risks (owner):** test-engineer's re-pin needed (e.g. `assumption-a13-x2-mismatch-with-x13` [X-2, X-13] → [X-2] under S2); new cases for RC-12..RC-20; the reference's X-5 work universe also includes `workId`s from mention lines (differs from RC-14 only when a mention names a work with no works line); RC-10 and RC-15 are new refusals (refuse only; no merge).

NEXT: code-reviewer confirmation of the 6 hunks (order `118`); test-engineer re-pin to `b4e35b40…` after its order-113 run completes (order `119`); then the human decides RC-1..RC-20 and the earlier open items, and accepts.
