# Record 672: EV acceptance package, corrected (supersedes the hash in record 665)

Assembled by the orchestrator. Nothing is accepted.

Record 671's finding 1 was fixed by entity-resolution-engineer, using exactly the reviewer's suggested wording.

**Orchestrator check:** a character diff against the line stored verbatim in record 665 shows the only change is "the human's return files (§1.1) are opened only at" → "the evaluation tool opens the human's return files (§1.1) only at". No other byte changed. That is exactly the reviewer's fix, so no further review round is needed.

- **Template:** `modules/entity-resolution/policy/acceptance-templates/er-evaluation-v1.status-accepted.txt`, sha256 6da07a13a23e1c37ef453a2bdbf7f1d0f8daa984392514bfef30ec77ff04a02d. One line, 1,146 bytes, single LF, no CR, no BOM.
- **EV input:** final DRAFT eb29e689b9a6eac9a6b2c0ae9cbaf7f6b49fc7176a0771e67f51b641c9fd8ab4.
- **Acceptance edit:** only line 7 changes.
- **EV_accepted = 514c0e019028ec9aaa01edb2f83ac962ef8059a28cc1e86df989b4759d9038f4.** This supersedes 0ce4274c… in record 665.

## The accepted Status line (verbatim)

```
| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-er-evaluation-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). Nothing here is a result: a label-derived number may appear only in an evaluation report (leakage rule). The human's decisions SD-7 to SD-10, SD-12 and SD-14 that this file implements are DECIDED (`scoring-decision-sheet.md`, record `609` §2), and so are the evaluation-tooling decisions of record `609` §4. This acceptance reads no label and is not the evaluation authorization: labels are read only by the evaluation step of §11, only after the freeze manifest of §8 is committed, and only under an explicit human evaluation authorization that cites that manifest's SHA-256 (§11 E1), and the evaluation tool opens the human's return files (§1.1) only at §11 E4, under that authorization. Neither `llm-adjudication-v1` nor `match-scoring-v1` pins this file: its accepted SHA-256 enters the freeze manifest (§8 item 1, row "Acceptance procedure"), and no rule reads this row. |
```
