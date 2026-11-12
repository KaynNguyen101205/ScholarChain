# Human acceptance record: `llm-adjudication-v1`

This is the fixed acceptance-record path cited by the accepted Status row. The orchestrator assembled it from human order 728 (record 728, stored verbatim). It is human-owned evidence.

## Accepted bytes

- **Policy:** `modules/entity-resolution/policy/llm-adjudication-v1.md`.
- **Accepted SHA-256:** **`a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662`**.
- **Exact bytes:** the final DRAFT `8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50` (committed in `b72fb18c740606c88f1418c5ac3e791ac2f6757e`), with only line 7 (the Status row) replaced by the template `acceptance-templates/llm-adjudication-v1.status-accepted.txt` (3403cc62…).
- **Package and review:** record 640; template review 648 APPROVE.
- **Applied by:** entity-resolution-engineer (order 729).
- **Orchestrator verification on 2026-11-12:**
  - `sha256sum` gives a7f31b03…3662;
  - `git diff HEAD` changes line 7 only;
  - the line count stays 251.

## Human decision (record 728)

"I accept LA, then MS, then EV at the exact full SHA-256 values in record 726 §3, using packages 640 and 672."

LA is the first of the three.

## Scope

- Only the offline abstaining stub (§5) is authorized, as decided under SD-4.
- This acceptance authorizes no external LLM call and no AWS execution.
- A live adjudication needs a successor label. That label must:
  - fix the U+2028/U+2029/U+0085 delimiter gap (records 651 and 639 A2);
  - qualify A1;
  - split the stub counter (record 701 A3);
  - have a separate human authorization.
- The human directed that the LA clarifications (record 639 A1 and A2) go into the successor revision.

## Consequences

- **match-scoring-v1:** the line 9 LA pin = a7f31b03…3662 (accepted MS bytes 447f264a…).
- **rag-engineer:** `prompt-pin.json` policySha256 and the schema `$comment` hashes (order 731).
- **test-engineer:** the independent tests' policy pins (order 732).
