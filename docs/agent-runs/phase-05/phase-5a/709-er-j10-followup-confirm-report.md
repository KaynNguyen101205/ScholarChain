# Record 709: entity-resolution-engineer 5A-ER-J10-CONSULT-2 (order 707): CONSULT-APPROVE

Stored by the orchestrator. Read-only. The 4 input hashes match order 707.

## Confirmed

- **R1.** JOBS.md lists exactly DECISION_NOT_PRODUCED and DUPLICATE_UPSTREAM_RECORD. UPSTREAM_DECODE_FAILED appears only as an innerReason. This agrees with `DecisionOutputs.IntegrityReasons` (DecisionPipeline.scala:282) and with choice 2.
- **R2.** The built-run test has the requested shape:
  - 6 core decisions, with distinct IDs;
  - 2 part files, listed in descending order;
  - all required cases.

  It asserts the sort order, the three reasons, the 7 counters in both places, the no-lean check on non-empty bytes, and the band item's null versions and its producer.
- **A1.** A mismatch is refused before any write. The class comes from Dc. Both mismatch directions and the agreeing REAL case are tested.
- **A2.** It fails closed, with FAILED and exit 3 and nothing written. Both codes are reachable. The item-ID-first precedence is endorsed: it names the identifier that would repeat in the output, and it keeps both codes testable.
- **No MS §8 or §9 semantic change.** The new stops reject only inputs that a valid J10 run cannot produce. The output bytes of a valid run are unchanged.

## Optional notes

- **N1.** No test covers one decisionId that appears once queued and once not queued. It is fail-closed by construction.
- **N2.** Record 701 A3 (split the stub counter under a live label) and A4 (a J10 control for REAL input under Production once an accepted MS hash exists) stay open, for later work orders.

## Next

code-reviewer reviews J10 as a whole (order 710).
