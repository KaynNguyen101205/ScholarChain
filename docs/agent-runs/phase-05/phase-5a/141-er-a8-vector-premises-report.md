# Record 141: entity-resolution-engineer 5A-ER-P2-A8 — §11 baseline and premise sweep, X-5 decoding works lines (record 137)

Stored by the orchestrator. Order `138`. **DRAFT. Not effective.**

**Orchestrator verification (observed):** pre-edit copy `e4582ccd…1ea7` (equals the required hash); after `0327c0b093977dd934c65893e043cbdcf2610c0b8d8b6b361533bf325bb41007`, 554 lines; regenerated `diff -u` body equals the owner's; diff stored as `141-researcher-resolution-a8.diff`, sha256 `f302504b4f941cb8eea437ebf385b9f984273bd235d4b0e93550b71276d87ee1`, 68 lines, 5 hunks (old -4, -79, -130, -496, -515). "DRAFT. Not effective." once. `git status -- modules tests`: only the policy and the two unchanged test-engineer files, all untracked. No sbt; no gold or packet file read.

## Rule change for the human

- **RC-43 (record 137 finding 2), X-5 :499, §2.2 X-5 row, S4 row :518, "Per record" paragraph:** a WORK–WORK endpoint's universe is the `workId` of a *decoding* `works` line (matching RC-40, X-7 and the year lookup); a non-decoding works line is not a works line for any rule, and its endpoint's record raises X-5. No earlier listing changes.

## Wording and requirements

- **RC-25 requirement (record 137 observation 3), :82:** the codec/gate opens each listed file without following links at every segment and checks "regular file" on the opened handle (domain-engineer, hadoop-engineer). Not a rule.
- **New §11 "Baseline of every failure input below (record 137)":** every §11 vector is now stated as changes to one baseline that fixes every input the evaluated rules read (§2.2): configuration (one entry per slot, nothing outside, four options, `maxClusterMembers` 1024); strict Dc naming P1 with files present, one per path, hashes matching; other four runs bound, `rejectedRecords` 0 (S4); all classes SYNTHETIC; every decision line canonical under P1, PairOrder, citing its candidate, unique `md2`, every candidate cited once; endpoint and observation universes; every ML, WL, OBS, GRP line decodes; J01, J02 one uniform label each with works lines; no (workId, position) clash; no `mentionId` in both runs; exactly one decoding works line per mention `workId`; T-3/T-4 counters agree. Baseline alone: [X-9] / not refused. Runs that cannot arise through the gates are marked "taken as given".

## §11 vectors changed (premises only unless stated; listings unchanged except new cases)

- 105 (A)-(C): text unchanged; baseline fixes the rest.
- 115 (E): added strict Dc naming P1 and all records under P1 (else S1 [X-1, X-9]); no outside input; baseline configuration. (E′): no outside input, baseline configuration, X-1 does not hold.
- 121 header: now points to the baseline (`rejectedRecords` 0 → S4 not S3 for F1a, F2, F3, F3′; SYNTHETIC; F1c's f1 present).
- 129 (a): R2 presented nowhere (no X-6).
- 133 (d): fully specified (d1 dW1's one mention at position 0; o1 on oW1 carries A1, the only orcid/openalex-author observation of d1 or o1; exactly (d1, o1) published among pairs naming d1, o1, dW1, oW1, with exactly one ACCEPTED record). (d′) labelled "as (d), year null".
- **(d″) rewritten into six cases (record 137 finding 1):**

| Case | Premises | While DRAFT | Once accepted |
|---|---|---|---|
| d″1 | two decoding works lines carry dW1; candidate and decision runs as (d), taken as given | S4 [X-7, X-9] | [X-7] |
| d″2 (i) | no decoding line carries dW1; J01 has no other decoding works line → J01 unbound | S2 [X-2, X-9] | [X-2] |
| d″3 (ii) | J01 has dW2 with d2; no candidate contains d1 or dW1; (d)'s ACCEPTED record on (d1, o1) kept | S4 [X-3, X-7, X-9] | [X-3, X-7] |
| d″4 (iii) | as d″3, no record naming d1 or o1 | S4 [X-7, X-9] | [X-7] |
| d″5 | as d″4 plus canonical WORK–WORK record (dW1, oW1) | S4 [X-3, X-5, X-7, X-9] | [X-3, X-5, X-7] |
| d″6 | as d″3, candidate run (taken as given) still publishes (d1, o1) | S4 [X-7, X-9] | [X-7] |

- (e), (e′), (f): baseline; (e′) part-0's records under P1. Record 133 closing sentence: "exactly one decoding works line".
- **New (record 137 finding 2):** (g) J01 work wY whose only works line parses but fails `work-v1` validation, no mention line, candidate (wY, oW2) taken as given, cited by one canonical record → S4 [X-5, X-7, X-9] / [X-5, X-7]; (g′) no works line for wY at all → S4 [X-5, X-9] / [X-5].

**Assumptions (owner):** "decodes under work-v1" includes validation (SourceRecords.scala:12-13); SYNTHETIC baseline is a premise choice; "taken as given" makes no claim an upstream job could produce the run. **Sweep scope:** §11 failure inputs only, as ordered; §4.4 C-7 (A), (B), §7.4 T-9 (A)-(E) and §5.4 E5C-2 (not in force) were not swept. **Risks (owner):** the record 117 :28 reference divergence remains (test-engineer reference); record 137 observation 4 (FileSystem restatement) open; re-pin must target `0327c0b0…` with (d)-(d″6), (g), (g′); RC-39 and RC-43 need human confirmation.

NEXT: code-reviewer confirmation of the 5 hunks plus the unswept example inputs (order `142`); then the test-engineer re-pin (order `120`).
