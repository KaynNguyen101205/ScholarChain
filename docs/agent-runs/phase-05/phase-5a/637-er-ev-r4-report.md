# Record 637: entity-resolution-engineer 5A-ER-EV-R4: EV text fixes from runner review 629 (order 631)

Stored by the orchestrator.

**Orchestrator verification (observed):** EV `er-evaluation-v1.md` 5b599216… → **d3a2ac842a1fc97782501dd46a930aa1c4afbe813b36f8d9cd1f4a6f0b4de67b** (bom 0). LA, MS and DS are unchanged. The orchestrator now keeps byte snapshots of all four policy files in the session scratchpad, so later reviews can diff bytes.

## Owner's changes (summary)

- **N8, §5 and E3 (private output directory).** It may hold only the tool's own `attempts.jsonl` and real `attempt-NNN` directories from earlier attempts under the same authorization and freeze. A torn final line and an orphan `attempt-NNN` are tolerated and reported. Everything else is refused, so a new authorization needs a new, empty directory. Outputs go into the attempt's own folder.
- **N9, §4.4.** The path partition is total, so the cell reconciliation holds by construction and is still run. The independent check is the marginal reconciliation against:
  - the label counts from the return rows;
  - the outcome counts from the decision records;
  - the manifest entry counts (176 / 24).
- **N2, attempt log.**
  - Logging covers every attempt that passes the path checks, which are now the first step.
  - Events:
    - `reserved`: number, UTC time, mode, authorization and freeze sha256;
    - `opened`: the observed and authorized sha256 and whether they match, written before any field is parsed and even on refusal;
    - `end`: outcome, step, labels-read flag, refusal codes with counts, error code.
  - No card, ID, label, note or content is logged.
  - The tracked md and json reports list every attempt.
- **N2(a), exception stated.** Refusals before an attempt is reserved are not logged to `attempts.jsonl`: a bad authorization or path, a rule-breaking directory, or running past attempt-999. They happen before any file open or label read. The console prints codes only. E8 requires the orchestrator to store the console output of every invocation.
- **N4.** An atomic `Files.createDirectory` reservation of `attempt-NNN` comes after the path checks and before any return file is opened.

## Owner risks

- **629 N3, text side.** E3 still requires the tracked report files to be absent or empty, so a partial tracked report could block a retry unless the code writes reports atomically or removes a partial one. The code revision handles this, or a later text order.
- **Code obligations for the runner revision:** the three events, refusal codes, per-attempt folders, atomic reservation, path checks first, and the attempt list in both reports.

**Next:** a code-reviewer re-check of EV d3a2ac84… (order 638). Then the ER runner code revision (629 N1–N7, N10–N14, plus the new prompt hash from record 632), once sbt is free.
