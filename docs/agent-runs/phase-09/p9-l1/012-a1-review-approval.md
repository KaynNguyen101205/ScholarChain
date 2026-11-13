# Record 012: independent review of oracle amendment A1 (P9-CR1b, CR1c, CR1d)

Author: orchestrator, 2026-11-13. This record summarizes the code-reviewer's hand-back reports. The
reviewer is read-only and wrote no file. It has no Bash: it did not recompute any SHA-256 and did not
execute anything. Not a human acceptance.

| Round | Reviewed | Verdict | Findings | Disposition |
|---|---|---|---|---|
| CR1b | record 010 rev 1 | REQUEST_CHANGES | CR1b-1 blocking: §2.3 omitted atom fields, which would have flipped R2-1 and ID-5 and removed template path, weight, component and threshold claims. CR1b-2: row positions weakened §8.3. CR1b-3: §1.5 could not be satisfied. CR1b-4: §1.6 residuals incomplete. CR1b-5..10 minor | Fixed in rev 2. Record 009 got the CR1b-10 sentence |
| CR1c | record 010 rev 2 and record 009 | **APPROVE** | All 10 fixed. Re-derived R2-1, ID-5, W-1, R1-*, R3-*, T1-T8, INJ-10 and Q-1..Q-6: no §8.6 status or disposition changes. The list-length clause does not reopen CR1b-2. CR1c-1 minor (`hops` length = hopCount + 1 hides a false hop count); CR1c-2 minor (value-not-meaning residual) | Applied in rev 3 |
| CR1d | record 010 rev 3 | **APPROVE** | None. Only the CR1c-1 edit, the CR1c-2 line and the revision log/status changed | — |

**Record 010 revision 3 is in effect for P9-L1 from this record.** SHA-256
`c9121edddaef57ebac68a5bea8bebf2640a90156ae6ea7e99d2e92c8ecf719dd`, recomputed by the orchestrator
after CR1d. It supplements record 002 rev 7, which is unchanged (`0629dbf0…47ec9`). No record 002
value, §7 outcome or §8.6 status or disposition is replaced. A1 adds:
- the semantic-item quarantine with marker list `p9-injection-markers-v1`;
- the normative number tokens and non-propagation and byte-identity checks;
- default `vectorLimit` 30;
- the accepted derived values;
- cases Q-1..Q-6;
- the explicit B-G depth-2 expectation.

The reviewer noted that its own CR-0 approval of record 002 missed the §8.2/§8.6 conflict
(ORACLE-DEFECT-1).
