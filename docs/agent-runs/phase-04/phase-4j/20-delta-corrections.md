# 4J-B design delta: corrections E1-E3 (code-reviewer follow-up, pinned verbatim by the orchestrator)

**Source:** the code-reviewer's follow-up to 4J-B-DELTA-REVIEW, verdict REQUEST_CHANGES.

**The reviewer confirmed:**
- `19` §B matches its §B **word for word** (lines 29-123), and `19`'s header is accurate.
- One citation note: the rule that a bound breach is FAILED with nothing published comes from `12` §6.1 (`12:259-263`). `12` §5 only lists the bounds.

**This record supersedes `19:90`, `19:104` and `19:121`** with the reviewer's replacement text, reproduced verbatim below. **The reviewer found no escalation:** E1-E3 are wording corrections within the approved design.

**E1. Replaces `19:104`** (the S-6 overflow vector; 2 × 2^53 = 2^54 does not overflow a `Long`):

- an overflow vector: the gate's listed-bytes sum applied to 1,024 values of 2^53 (2^63, above `Long.MaxValue`), as a unit test of the summation step or through a synthetic manifest that keeps every validator rule: `EXPORT_LIMIT_EXCEEDED` from the `ArithmeticException` path, not the comparison path. Two values of 2^53 stay as a plain above-bound case.

**E2. Replaces `19:121`** ("step 5" was ambiguous between B-8 step 5 and S-7 items 5 and 6):

C2 and C5 fail on a null value or any value that is not a count. An absent value never reaches them: the unchanged outcome rule of 16 C-3 (a) item 6 refuses it, before S-7 item 1, as REFUSED / `UPSTREAM_REFUSED` / `OUTCOME_NOT_SUCCEEDED` (B-8 step 5; L3).

**E3. Replaces `19:90`** ("FAILED `BOUND_EXCEEDED`" named two possible outer outcomes; `BOUND_EXCEEDED` is itself a `RunOutcome` with exit 4, `PipelineDriver.scala:49`):

- A sum above `maxExportBytes` ends the run with outcome `BOUND_EXCEEDED` (the `RunOutcome`, exit 4, as in the precedent) and the typed bound `MAX_EXPORT_BYTES`. Nothing is published. The same reading applies to every J09 bound breach in `12` §6.1 and `14` B-2.3 (Giant team), where "FAILED" means not SUCCEEDED, with nothing published.
