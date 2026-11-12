# Record 402: entity-resolution-engineer 5A-ER-C7 — consult on the computation-precondition guard and T-7 change (record 399): COMPLETE

Stored by the orchestrator. Order `400`. Check-only; no file written; no sbt; nothing under the held-out gold directory read or enumerated (searches limited to modules/core and modules/hadoop main sources).

**Orchestrator verification (observed):** policy 7c7b8abd…, ResolutionModel 6bb34c45…, ResolutionInvariants 4dfedc4b…, ResolutionRules ec3fbd01… unchanged after the consult.

**Summary:** the guard is an implementation choice that contradicts nothing reachable (X-7 precedes computation on any shared slot; only a 128-bit digest collision diverges — guard stops operationally where the literal text would refuse with X-10); T-7 change semantics-preserving against the policy statement (old code not diffable — untracked). Non-blocking: domain's guard message wording inaccurate in the collision case. W-a/W-b (recommend (i)) to the next ER policy pass. Next gate: code-reviewer order 401.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-C7, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/400-er-consult-mention-guard-order.txt. This was a check-only consult on domain order 392 (record 399). Policy pin 7c7b8abd... (DRAFT).

## Verdict
The guard and the T-7 change are both consistent with the policy, and neither one blocks code review. Each item is classified below.

**(1) The `compute` duplicate-mentionId guard is an IMPLEMENTATION CHOICE. It contradicts nothing reachable under the policy.**

The policy has no rule for "two decoding mention lines share a mentionId". It does assume that such a line pair cannot reach computation, and domain's "X-7 always precedes it" argument is correct against the policy text:
- **The ID formula.** For a decoding `author-mention-v1` line, `mentionId` = `mnt1:H(workId, position, rawName)`. This is a decode condition of the contract, not a rule in this policy. `AuthorMention` is sealed and can only be built through `create`, which runs `validate`. Sources: SourceRecords.scala:130 and :186, and StableIds.scala:79-95.
- **The rule that refuses it.** X-7 (§11, and the X-7 row of the §2.2 read sets) refuses "two mention lines of the bound J01 and J02 runs together share one (workId, position)". "Together" covers pairs inside one run and pairs across the two runs.
- **The policy already relies on this deduction.** The X-13 row in §11 says: "An endpoint whose `mentionId` is carried by lines of both the bound J01 and J02 runs ... those lines share one (workId, position), so X-7 holds."
- **Computation comes after X-7.** X-7 is evaluated in S4 (§11, S4 row). The §11 "Per record" paragraph says "a run refused by any rule other than these two [X-15, X-10] is not computed".
- **The code matches.** `x7` and the guard read the same set, `ResolutionRules.origins(runs)` (ResolutionRules.scala:656-682 and ResolutionModel.scala:290-298). So any repeated mentionId that comes from a shared slot raises X-7 before `compute` runs.

There is one residual gap, which the policy itself treats as impossible. Two different (workId, position, rawName) triples could collide under the 128-bit `digest128` behind `IdHash.id`. That gives an equal mentionId without a shared slot. In that case X-7 does not hold, and the policy text as written would let the run compute. B-3 and §6.3 key everything by mentionId, so T-7 ("each mention has exactly one membership row") and T-12 (§11 (o)) would fail, and the run would be refused with X-10. The guard turns that into an operational stop instead. This difference exists only on a collision input. No vector or reachable input is affected, and failing closed before an order-dependent result is acceptable to ER.

There is one non-blocking wording note for domain-engineer: the exception text says "(X-7 holds; the run must not compute)", which is not true in the collision case. Something like "a repeated mentionId (a shared slot, which X-7 refuses, or an ID collision)" would be accurate. This is domain's text, so I have not proposed an edit.

**(2) The T-7 change is SEMANTICS-PRESERVING under the policy's T-7 statement.**

T-7 (§7.4) is: "no researcher has two ORCIDs (C-4) or two OpenAlex author IDs (C-5)". Its read set (§2.2) is the membership rows plus OBS in the `orcid` and `openalex-author` namespaces for the members. The current `distinctValues` (ResolutionInvariants.scala:648-667) does this:
- It indexes decoded observations with subjectKind MENTION by `subjectId`, once.
- For a researcher's member set, it gathers those observations, filters by namespace, and counts the distinct `normalizedValue`s.

An observation contributes exactly when it has subjectKind MENTION, its subjectId is a member, and its namespace matches. Only the count of distinct values is compared, so how observations are gathered and in what order cannot change the result. `members` is a Set, so no subject is read twice, and `.distinct` would absorb that anyway.

Limit of this check: the prior version is an untracked file with no git history, so I could not diff old against new. My verdict is against the policy statement directly: the current code computes exactly what T-7 states. The other T-7 parts (one row per mention, row keys equal to B-3, no mention in two researchers) are unchanged in form.

**(3) Wording items for the next policy pass. They are proposals only, and each needs a work order.**
- **W-a, which I classify as wording rather than a rule change.** State the assumption that X-13 and the guard rely on: decoding mention lines with one `mentionId` share one (workId, position), because `mnt1` is a 128-bit digest whose collisions this label treats as unreachable. Cite SourceRecords.scala:186.
- **W-b, which is a rule-scope choice.** The §11 "Operational stops are not refusals" list does not name a computation-precondition stop raised inside the shared computation. It is covered only by the catch-all "any other failure of hadoop-engineer's run protocol", and only if JOBS.md lists it. There are two options:
  - (i) Name it there explicitly ("a repeated `mentionId` among decoding mention lines reaching computation"). The listing does not change.
  - (ii) Add a clause to X-7 ("two decoding mention lines share one `mentionId`"). The collision case would then be refused with a listed rule instead of stopped. That changes the refusal listing for collision inputs only, and no existing vector.

  I recommend (i) as the smaller change. Choosing between them is a decision for the next policy pass, and I am not making it here.

## Other notes
- `ResolutionModel.compute` has no production caller yet: grep of modules/core and modules/hadoop main sources found none. The obligation that the hadoop I3 driver evaluates `evaluate` first and treats the throw as an operational stop stays with hadoop-engineer, as records 391 and 399 already say.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- `sha256sum` of the policy and the three Resolution source files.
- `wc -l`.
- `grep` and `sed -n` over the policy file.
- `grep` and `sed`/`awk` over modules/core/src/main/scala (StableIds, SourceRecords, IdHash, ResolutionModel, ResolutionRules, ResolutionInvariants).
- A recursive grep for `compute` callers over modules/core/src/main/scala and modules/hadoop/src/main/scala, with `--exclude-dir=target`.
- No sbt, no redirection, no background command, and nothing under /home/namkhanh/scholarchain-er-gold/. No gold, packet, label or return file was read.

TEST RESULTS: not run (check-only order; no sbt).
VALIDATION RESULTS:
- All hashes match what the order states:
  - Policy: 7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6
  - ResolutionModel.scala: 6bb34c45198f6c5ce64612228813914196a711085fff68d7c4c1b5ee6000135f
  - ResolutionInvariants.scala: 4dfedc4b0c293e9001f344bc2283f6769b0597ae50a08c3dda7c3ab9b171c510
  - ResolutionRules.scala: ec3fbd016f88619943711b66daa6a9c5534c54be3242adb23fc76002edf79b4b
- Gold-set metrics (precision, recall, F1, coverage, unresolved rate): not applicable. This consult evaluates no match policy or threshold, and no gold set was read.

ASSUMPTIONS:
- `digest128` collisions are treated as unreachable, as the policy's X-13 sentence already assumes.
- The `.decoded` collections contain only values built through `AuthorMention.create` and its validation. This follows from the sealed abstract case class.

RISKS:
- In the collision-only case, the guard (operational stop) and the literal policy text (X-10 refusal) diverge. This is closed by W-a or W-b in the next pass.
- The guard's message wording is inaccurate in that same case.

MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer (order 401). W-a and W-b go into the next ER policy wording pass under a work order.