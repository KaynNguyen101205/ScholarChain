# Record 579: order 578 (ER revision R2) stopped by a guard false positive; human decision requested

Stored by the orchestrator.

## What happened (owner report, verified)

- entity-resolution-engineer ran a read-only Bash `grep -n` over the ACCEPTED input `modules/entity-resolution/policy/candidate-features-v1.md`. The pattern contained the feature names `authors.keyInter` / `authors.keyUnion`.
- `guard-dangerous.sh` refused it: "a shell command that references authors.key … secret, credential, key, and .env material must never reach an agent". The feature name matches the guard's key-file text pattern.
- The owner stopped as the order requires. It did not reword the command or switch tools.
- **Nothing was written.** The four DRAFT files still hash to the record 575 values (80029ab8…, fc8ef6fe…, 40156f2b…, 238f0fa6…; orchestrator re-checked).
- **Not started:** N1–N10 of review 577.
- **Owner's prepared plan (not in any file, not derived, not reviewed):**
  - N1: support = the group fired a named agreement row AND its sum is ≥ G_S = 10. AUTHORS is the only group whose result changes. The reviewer's W = 50 example becomes UNRESOLVED.
  - N10: file-SHA-256 pins for six core contract files. Each is identical at 4aec975 and in the working tree: MatchDecisionV2 78f57310…, MatchCandidates ea71c15d…, SourceRecords 933b6338…, Values 2f8191cc…, IdHash ed6843d7…, ResolutionIds 0a1c6ef2…

## Assessment

- This is the text-matching limit that `docs/agents.md` documents ("blocks harmless text that mentions a forbidden command"). No secret or key material is involved: `candidate-features-v1.md` is an accepted policy file.
- Every way of continuing would put the same feature names through another route: reading the file with Read instead of Bash grep, or putting the names only inside script files. Standing human rules forbid switching tools or rewording to get past a denial, and record 501 §4 escalated an analogous case. **The orchestrator therefore does not authorize a workaround and asks the human.**

## Options for the human

- **(a) One-order authorization (recommended).** A sentence the human could send:

  > "Human authorization for order 578: entity-resolution-engineer may read the policy and core files it needs with the Read tool, edit its four DRAFT files with Edit or Write, and run analysis scripts written to the session scratchpad whose command lines do not contain the feature names. This covers order 578 only. It does not authorize access to any secret-pattern path, renaming or encoding names to pass the guard, or any edit outside the four DRAFT files."

- **(b) Guard fix.** factory-engineer prepares a constitutional diff that narrows the key-file text pattern (for example to path-like tokens ending in `.key`), with fixture rows, for human ratification. This is a false-positive correction, not hardening.
- **(c) Both:** (a) now, and (b) as a standing fix.

## Effect on schedule

- The scoring drafts already wait on the human decisions SD-1 to SD-14.
- Work not touching these feature names continues meanwhile: the RR acceptance re-pins, the integrated gate, P5, the dataset-b2 proposal and evaluation tooling that needs no scoring semantics.
