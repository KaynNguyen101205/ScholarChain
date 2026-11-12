# Record 129: code-reviewer 5A-CR-12 — A5 confirmation (record 125): APPROVE

Stored by the orchestrator. Order `126`. Read-only; no commands. Reviewed the 10 hunks of `125-researcher-resolution-a5.diff` against the policy at sha256 `495fc8432e688efa2af8d794ddce563f5964ba2c039de89dfb82c8b20409c5f7` (orchestrator re-hashed after the review: unchanged). Nothing blocks.

## Confirmed

1. Record 121 finding 1 closed (option (a)): DL(e) :88 and X-1 :485 read only a strictly read completion's `decisionPolicyVersion` and the decision records in the files it lists, hash match or not; missing or non-strict completion contributes nothing; an unlisted file neither binds nor unbinds (:38).
2. Finding 2 closed: every §2.1 cell (:66-80) matches a contract member (JOBS.md:1312, :1310, :1007, :1005, :333, :593, :881, :883, :887, :1159); every Dc and decision-run cell is in the RC-25 proposal (:80).
3. Finding 3 closed (preferred option): §3 "Decision lines" (:144) requires canonical encoding, else X-7; citations Wire.scala:88-100, :224-227 and GraphExport.scala:1024, :1049-1057 hold; X-12 (:496) is well defined.
4. NITs 4-7 applied (:486, :42, :39).
5. Every failure input re-derived; each matches record 125: F1a S4 [X-9] / not refused; F1b S2 [X-2, X-9] / [X-2]; F1c S1 [X-1, X-9] / [X-1]; F2 S4 [X-9]; F3 [X-7, X-9] / [X-7]; F3′ [X-4, X-7, X-9] / [X-4, X-7]; record 105 (A)-(C) S1 [X-1, X-9] / [X-1]; record 115 (E), (E′) S2 [X-2, X-9] / [X-2].
6. §2.2 closure (:140) holds against every rule in §1, §3, §4.3, §5.1, §7.4, §11 and the §7.1 header. Only X-1 reads a file no gate accepted (hash-mismatched listed files, on purpose, only to refuse).
7. RC-24 (J02 own label from records): in any chain the gates accept, the records' label, the manifest label and Cc `SOURCE_NORMALIZE` `policyVersion` are equal (JOBS.md:368, :496, :1152, :1155, :1163, :1376); a disagreeing J02 becomes unbound (refusal), never a wrong binding.
8. RC-21..RC-34: no silent-merge risk.

## Findings (all non-blocking)

1. **OBSERVATION (for the human under RC-24):** RC-24 refuses a gate-accepted OpenAlex J02 run with zero `works` lines (policy :78; JOBS.md:400 `EMPTY_INPUT` covers only a 0-byte input; :1155 zero-works refusal is DBLP only). Input: non-empty OpenAlex input with every line rejected → J02 commits with zero works → S2 [X-2, X-9] / [X-2]; under the manifest choice it would bind and produce a table with every DBLP mention UNCOVERED. Deterministic, fails closed. Fix: state the consequence in §2.1, or use the Cc `SOURCE_NORMALIZE` value when there is no `works` line.
2. **NIT:** listed decision-file paths are not restricted (policy :38 "below the entry's run directory" vs :88 with no restriction; :80 RC-25). Inputs: (a) Dc lists `../R2/decisions/part-0` → X-1 reads outside the run tree; whether B-2 unbinds depends on lexical vs canonical reading, and a loose implementation would let R2's ACCEPTED edges into R1's components; (b) a file listed twice → D-3 inflates `duplicateDecisionsCollapsed`. Fix: RC-25 requires each listed path relative, no empty, `.` or `..` segment, listed once (as `job-completion-v1`, JOBS.md:331); a violating completion does not read strictly; DL(e) states the same.
3. **NIT (record wording):** record 125's RC-24 citation JOBS.md:887 is wrong (identifier run's binding); correct sites :1152, :1155, :1376. Corrected in record 125 by the orchestrator.
4. **NIT:** §2.2 has no rows for unnumbered computations (§6.1 class assignment, §6.3 mapping decisions, §4.4 review items, §7.3 columns and diagnostics); closure still holds (T-1, T-9 recompute them). Add an "OUT computation" row or say the closure covers outputs.

**Reviewer assumptions:** orchestrator hashes; `source-run-outcome-v1` carries `evidenceClass` (inferred from JOBS.md:883, :887). **Risks:** finding 1 fails closed on a degenerate run; finding 2 depends on the RC-25 codec; no decision run can exist until domain-engineer defines the decision-run completion and canonical `match-decision-v2`.

**Orchestrator disposition:** finding 2 can, under a loose implementation, mix two decision runs' edges, so it is fixed before the re-pin rather than later; findings 1, 2 and 4 go to entity-resolution-engineer as a narrow A6 pass (order `130`), then the test-engineer re-pin (order `120`, re-targeted) runs once against the A6 text.
