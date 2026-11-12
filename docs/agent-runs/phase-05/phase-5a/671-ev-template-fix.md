# Record 671: code-reviewer 5A-CR-EV-TEMPLATE (order 669): REQUEST_CHANGES, one LOW finding; fix routed

Stored by the orchestrator.

## Verified correct

- ACCEPTED, the path is cited, and no hash of its own is stated.
- Statements kept and dropped correctly.
- Other restatements accurate: the leakage rule, "committed", the authorization citing the freeze sha256, no pinning by LA or MS, "not the evaluation authorization".
- No rule reads the row.
- No other EV sentence becomes false.
- Consistent with the LA and MS precedent.

## Finding 1 (LOW)

"and the human's return files (§1.1) are opened only at §11 E4, under that authorization" names no actor, so it also binds the human. That contradicts EV:16, under which the human corrects a return file between attempts and names its new sha256 at E1.

- **Fix:** "and the evaluation tool opens the human's return files (§1.1) only at §11 E4, under that authorization", backed by EV:180, 311 and 313.
- **Action:** entity-resolution-engineer edits the template (one phrase); the orchestrator recomputes EV_accepted and re-checks.

## INFO

- **I1:** the runner's EV-acceptance check (order 643 item 15) must use the acceptance record and the freeze-manifest hash, never the Status-row text. Forwarded to the order-643 agent.
- **I2:** EV:25 and EV:27 are time-bound phrases that stay true.
- **I3:** the row is cited by prefix.
- **I4:** hashes rest on the orchestrator's computation.
