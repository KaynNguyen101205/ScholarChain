# Record 629: code-reviewer 5A-CR-EVAL-2: REQUEST_CHANGES (order 622)

Stored by the orchestrator. The orchestrator confirmed that the 23 reviewed files still match `612-evaluation-runner-r1-files.sha256`. The EV text read was the R3 bytes 5b599216… (record 624), the final text for this review.

## Review 605 findings

- 1, 2, 4 (code), 5, 6, 7, 9 and 10: **CLOSED**.
- 3: **PARTIAL** (card numbers in console text).
- 8: **PARTIAL** (OpenAlex author IDs).

Specifically:
- the preflight runs before any label read;
- the RealConstants seam is unreachable from any public entry, flag or input;
- the field-scoped ASCII rule is correct (Vietnamese note tested);
- the issued manifest is strict on names, 1..N numbering, unique K and the recomputed digest;
- the JSON counts are enough to recompute every metric.

## New findings (owner entity-resolution-engineer; code unless marked "policy text")

- **N1, MEDIUM.** The tracked report does not list all attempts, as EV requires (lines 16, 106, 180); it shows only the current attempt number. Include all `attempts.jsonl` entries (counts and codes only) in both the md and json reports.
- **N2, MEDIUM.** The attempt log is incomplete:
  - (a) refusals before the private directory is verified are never logged;
  - (b) on a return-hash mismatch the file was read in full but is logged REFUSED_BEFORE_LABELS with no observed sha256;
  - (c) only a problem count is logged, with no refusal codes.
  Fix: log an "opened" event with the observed sha256, log refusal codes, and either log early refusals or state that exception in EV text.
- **N3, MEDIUM.** On the FAILED path:
  - outputs are untracked after a partial write;
  - a partial tracked report blocks every later retry, which contradicts the retry rule of record 609 §4;
  - `AttemptLog.append` sits outside the `try`.
  No test covers this path.
- **N4, LOW.** Concurrent attempts can share `attempt-001`. Reserve the folder atomically (`createDirectory`) before labels.
- **N5, LOW.** Card numbers reach stderr. EV §1.2 forbids them in console text, which the orchestrator may store.
- **N6, LOW.** The conflict-rate interval is labelled "extra", but EV §4.1 (O1) makes it required.
- **N7, LOW.** The numeric rules differ from EV §4.1 R3 (percent from the binary64 value; the Wilson operand order; the exact ends at k = 0 and k = N; the rounding-rule name and round-trip check in the JSON). Align with the final EV.
- **N8, LOW (policy text).** EV §5 (line 156) and E3 (line 268) still require an empty private directory. They must allow the tool's own `attempts.jsonl` and `attempt-NNN` entries (record 609 §4).
- **N9, LOW (policy text).** EV §4.4 (line 131) wrongly says the path reconciliation is "not true by construction".
- **N10, LOW.** The freeze ID scan omits OpenAlex author IDs (EV §8 item 6).
- **N11, LOW.** The report lacks:
  - pooled UNCERTAIN bounds;
  - the SD-6 README-threshold statement and the weights;
  - the SD-8 "can learn the label class" wording;
  - SYN- marking of synthetic run IDs and digests.
- **N12, LOW.** Synthetic mode can open and parse a real return file under a self-made authorization. Bind synthetic-mode return files to the synthetic tree, or refuse any non-member before parsing fields.
- **N13, LOW.** Package-entry strictness:
  - issued form: the `schema` value is never compared; `cardNo` and `kind` are lenient;
  - own form: non-integers are truncated, unknown members are ignored, and K uniqueness and 1..N are unchecked, though 4e requires 24 distinct K.
- **N14, INFO.** A stale scaladoc reference; the public `acceptFreeze(bytes, bindings)` lets a library caller skip the bindings.

**Next:**
- an ER code revision (N1–N7, N10–N14), dispatched after domain-engineer's build releases sbt;
- an ER EV text fix (N8, N9, and the N2(a) exception, if chosen) folded into the next ER text order;
- the N5 note forwarded to test-engineer (order 623).
