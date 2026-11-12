# Record 644: code-reviewer 5A-CR-EV-R4: REQUEST_CHANGES (order 638)

Stored by the orchestrator. EV bytes: d3a2ac84… (record 637).

## Correct

- **N4:** path checks, then atomic reservation, then freeze verification, then any file open (EV:161, 164, 280).
- **N9:** the cell reconciliation holds by construction, and the marginals come from return rows, decision records and manifest counts, not from the joined rows (EV:131-132).
- **Acceptance row:** unchanged per the change logs; order LA → MS → EV; no sentence becomes false after acceptance.
- **N2(a) exception** stated, with E8 pointing to it.
- **"Labels read"** defined precisely (EV:166).

## Findings (owner entity-resolution-engineer, policy text)

1. **MEDIUM.** Only `reserved` carries the authorization and freeze sha256 (EV:164); `opened` and `end` do not (EV:165, 167), and none carries the attempt number. The directory rule (EV:159) requires every line to carry both hashes, so any retry under the same authorization is refused, which contradicts record 609 §4. Fix: every event carries the attempt number and both hashes.
2. **LOW.** A torn final line followed by the next append produces an unparseable complete line, and all later retries are refused. State how a torn tail is ended and recorded.
3. **LOW.** The orphan `attempt-NNN` tolerance is not tied to the authorization, so a leftover from another authorization passes. Tolerate only empty orphans (a listing, not a read), or state the residual.
4. **LOW.** The refusal on a return-file hash mismatch, made before any field is parsed, is assumed but never stated. Add it to §1.2/E4, keeping labels-read false.
5. **LOW.** E8 stores all console output, but console content is limited only for refusals. Technical failures could print IDs or fields. Require codes and counts only on every path, with exceptions mapped to error codes, and say that console means stdout and stderr.
6. **LOW.** E3 ("report files absent or empty") conflicts with E8 retries and §9.1 immutability after a partial report. A text decision is needed: for example, write reports into the attempt folder and publish them in one final step, or tolerate report files tied to an earlier failed attempt, or name a remover.
7. **LOW.** The current attempt's own entry in its report is undefined, because its `end` event is written after the report. State the order and the source.
8. **INFO.** N9 wording: "computed from the validated return rows and the manifest, not from the joined rows".
9. **INFO.** For an interrupted attempt, treat labels as read if an `opened` event exists.

**Next:** an ER EV text fix R5 (order 645), then a narrow re-check. The runner code revision (order 643) follows the corrected text.
