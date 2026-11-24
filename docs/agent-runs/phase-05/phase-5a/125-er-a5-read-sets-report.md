# Record 125: entity-resolution-engineer 5A-ER-P2-A5 — read sets, field sources, line canonicality (record 121)

Stored by the orchestrator. Order `122`. **DRAFT. Not effective.**

**Orchestrator verification (observed):** pre-edit copy `b4e35b40…25c4` (equals the required hash); after `495fc8432e688efa2af8d794ddce563f5964ba2c039de89dfb82c8b20409c5f7`, 536 lines; regenerated `diff -u` body equals the owner's; diff stored as `125-researcher-resolution-a5.diff`, sha256 `d4628940e4f0c8d69bf7c21874e92d9a00adfe906a0642fdfc5c709ef7e0390c`, 229 lines, 10 hunks (old -3, -17, -33, -48, -62, -219, -319, -331, -403, -423). Status line still DRAFT (:7). `git status -- modules tests`: only the policy and the two test-engineer reference files, all untracked; the reference files are unchanged (`8525e78a…`, `c01a1e84…`). No sbt; no gold or packet file read. One temporary-directory cleanup by the owner was blocked by `guard-dangerous.sh`, not retried, and changed nothing.

## Rule changes for the human (RC-21 onward)

- **RC-21 (finding 1, option (a)):** X-1 reads, per decision-slot entry, only its completion and, if it reads strictly, its `decisionPolicyVersion` and the lines of exactly the files it lists (hash match or not), taking each decision record's version. A missing or non-strict completion contributes nothing. No rule reads any other file in a decision run's tree.
- **RC-22 (B-2 item 1, replaces RC-10):** the decision run is bound only if its completion reads strictly, names the slot entry's RunId and snapshot (new), and every listed file is present with its listed SHA-256. An unlisted file is never read and neither binds nor unbinds.
- **RC-23 (finding 2, new §2.1 field-sources table):** per run kind and field, the source of the run's own value and the recorded values compared. Decision run: nothing compared against a recorded value. Candidate: `blockingPolicyVersion` and `featureSetVersion` compared separately. Identifier: policy version not compared (completion and outcome carry none). Evidence class from the outcome the gate accepts; completion SHA-256 over the bytes the gate accepted. No rule reads a run manifest.
- **RC-24 (observed label):** J01's and J02's own policy value is the single label on their works and mentions lines; no works lines, or not exactly one accepted label → unbound (X-2). Difference from the 4F pre-scan: an undecodable line adds no label and is left to X-7. Applying this to J02 is new (the candidate run records J02's label from its manifest, JOBS.md:887 — owner asks the reviewer to confirm the choice).
- **RC-25:** decision-run completion members needed by B-2 and X-1 listed as a domain-engineer proposal; no codec or label fixed.
- **RC-26 (finding 3):** a decision record is a line that is valid UTF-8, decodes, and is byte-for-byte the canonical encoding of its record; any other line → X-7 and is not a record for any rule (including X-1); a candidate whose only lines are not records → X-4. Canonical encoding stated as a requirement on `match-decision-v2`.
- **RC-27:** in D-3, D-6 and X-12 "bytes" = canonical line bytes; X-12 holds exactly when two records with one `md2` ID decode to different records.
- **RC-28:** new §2.2 read-sets table for B-1..B-5, D-1..D-6, C-1..C-8, S-4, S-5, T-1..T-10, X-1..X-13 and the header, with a closure statement (no rule reads anything not named there).
- **RC-29:** X-7 decodes every J03 `observations` and J04 `groups` line; `exact-identifier-group-v1` named.
- **RC-30:** X-8 reads each run's own evidence class from §2.1 (decision run: completion `evidenceClass`).
- **RC-31 (reads narrowed):** `SUBJECTS_WITH_CANDIDATE` and the candidate run's `blocks`, `coverage`, `links`, `overflow` no longer read; a decision record's `exactGroupIds`/`exactConflictIds` never read or resolved; J04 `conflicts` not read.
- **RC-32:** §9 rows #1 and #13 corrected (no rule reads a record's labels, candidate RunId or `provenance.sources`; B-2 binds through completions).
- **RC-33:** §7.1 header values are the §2.1 own values; identifier-run label copied from the candidate run's `IDENTIFIER` entry `policyVersion`.
- **RC-34:** J02 pin is per blocking label (JOBS.md:1152, :1376); the old "openalex-slice-v1 only" wording was stale for blocking-key-v2.
- **Wording only:** NIT 4 ("unbound under B-2, for example …"); NIT 5 (B-2 may read what it needs to decide binding); NIT 6 (title "compared field by field"; gates fail closed, JOBS.md:1015, :1322); NIT 7 (:1316 → :1320); C-6 reads the constant 1024, X-9 alone reads the configuration value.

**Further sweep findings fixed (owner):** X-7 identifier-line scope (RC-29); X-8 decision evidence-class source (RC-25, RC-30); unread §2 entries (RC-31); §9 #1, #13 (RC-32); identifier-run label source (RC-33); decision run's own RunId/snapshot source (RC-22); C-6 ambiguity; J02 pin citation (RC-34); decision-file line framing (RC-26).

## Listings (owner; written into §11)

| Input | While DRAFT | Once accepted |
|---|---|---|
| Record 121 F1a: unlisted f2 with a P2 record | [X-9] | not refused |
| F1b: truncated completion, P1 and P2 tree records | [X-2, X-9] | [X-2] |
| F1c: listed file, hash mismatch, holds a P2 record | [X-1, X-9] | [X-1] |
| F2: J01 manifest v1, lines and recorded entries v2 | [X-9] | not refused |
| F3: one `md2`, L1 canonical, L2 reordered | [X-7, X-9] | [X-7] |
| F3′: neither line canonical | [X-4, X-7, X-9] | [X-4, X-7] |
| Record 105 (A), (B), (C) | [X-1, X-9] | [X-1] |
| Record 115 (E) | [X-2, X-9] | [X-2] |
| Record 115 (E′), every variant | [X-2, X-9] | [X-2] |

**Assumptions (owner):** a slot entry supplies a run directory, RunId and snapshot (the gate arguments); the decision-run completion will carry the RC-25 members; J02 own label from its records, not its manifest. **Risks (owner):** test-engineer re-pin needed (order `120`, against `495fc843…`, plus RC-21..RC-34 vectors); RC-22 and RC-24 add refusals only; a bound J02 may contain an undecodable line (→ X-7); the reference tool was not read; no decision run can exist until domain-engineer defines the decision-run completion and `match-decision-v2` with canonical encoding.

NEXT: code-reviewer confirmation limited to the 10 hunks (order `126`); then test-engineer re-pin (order `120`, re-targeted); then human decisions RC-1..RC-34 and acceptance.

**Orchestrator correction (record 129, NIT 3):** the RC-24 parenthesis above, "the candidate run records J02's label from its manifest, JOBS.md:887", is the owner's citation and is wrong: JOBS.md:887 is the identifier run's binding. The candidate run checks the identifier run's recorded J02 label against its own pin (JOBS.md:1155, :1376) and checks `works` records against the pin (:1152). The policy text does not repeat the error.
