# Record 601: entity-resolution-engineer 5A-ER-EVAL: evaluation runner on synthetic labels (order 590)

Stored by the orchestrator. Package `scholarchain.evaluation` in `modules/entity-resolution` (Scala 3, on core only): 15 main and 5 test files, all new; per-file sha256 in `601-evaluation-runner-files.sha256`. No policy, build or other module was touched.

## Orchestrator verification (observed)

- **`sbt check`** (`601-sbt-check.summary.txt`; the full scratchpad log `check2.log` is untracked, its hash is in the summary):
  - `[success] Total time: 646 s`; 0 `[error]`; boundary clean;
  - markTestRun all Passed: contractTests 2,210, core 2,526, core212 2,526, **entityResolution 60**, hadoop 2,249, sparkAnalytics 181;
  - marker 2026-11-11T21:25:29Z.
- **Synthetic CLI output** (`modules/entity-resolution/target/er-eval-synthetic-output.txt`, git-ignored):
  - freeze manifest ee3ccbef… (SYNTHETIC);
  - the LLM row is labelled "offline stub (SYNTHETIC/OFFLINE): always abstains; zero real adjudication coverage";
  - 0 `mc1:` IDs.
  - These numbers are synthetic fixtures, not results.

## Owner's report (summary)

**Return file (`ReturnFile`, `PathGuard`):**
- exact header; RFC 4180 over LF or CRLF; one BOM allowed and its removal recorded;
- ASCII-only label and id_conflict folding, trimming U+0020/U+0009 only; any non-ASCII byte in those fields refuses the file (U+017F tested);
- problems are reported by position, never by value; notes are not kept;
- an absolute path is required and no search is made; repository paths are refused (including through a symlink), as are gold-root and return-directory overlaps;
- the membership digest is checked.

**Decisions:**
- Dc is opened through the core codec, with hash, label, evidence-class, size and count checks;
- md2 lines are read and keyed by candidateId, and W comes from `POINTS=`;
- `Join` re-derives K and P (record 535 §2) and checks sources member by member.

**Metrics:**
- P/R/F1, coverage, unresolved and conflict rates, with Wilson 95% intervals;
- a 3×4 table with totals; UNCERTAIN excluded, with bounds;
- per-path tables that must reconcile cell by cell, or the run fails;
- an id_conflict cross-tab and an R-G1 count;
- cluster level: the ordered five-row mapping over `researcher-membership-v1`.

**Error analysis:** salted order, at most 10 FP and 10 FN, plus all R-G1 pairs. The tracked output holds no IDs; the private file holds the details.

**Sensitivity:** a 25-cell grid and a T_L sweep, labelled POST-HOC, with a frozen-cell self-check. Cells that need scorer guard status are marked INCOMPLETE until core `MatchScoring` exists.

**Freeze manifest (`er-evaluation-freeze-v1`):**
- structural check of EV §8 items 1–10; ID-shaped strings refused; zero intersections required;
- the LA pin is read only from the "Inputs, pinned" row (N9);
- contract pins by commit or file sha256 (N10);
- event-order guard: no labels before a verified freeze and an authorization citing its sha256; the return bytes must match the authorized hash; no freeze after labels.

**Report:** markdown and JSON naming the freeze sha256, "Evaluation findings" kept separate from "Tuning proposals: none", and no IDs (tested).

**CLI:** `synthetic` (run); `evaluate`, which requires an authorization record, a freeze manifest, a repository root and a report directory (not run); `check-freeze`, which validates without reading labels.

**Tests:** 60. The metric expectations are hand-computed and agree with the offline reference evaluator's `EXPECTED*.md` (only the `.md` and `.py` files were read).

## Owner-raised items

1. **Human question.** "Any non-ASCII byte refuses the file" is applied to the label and id_conflict fields only. File-wide, it would contradict the allowed BOM and refuse accented free-text notes.
2. **Package manifest format.** The runner uses its own `er-evaluation-package-entries-v1` form until the issued `manifest.json` field names are supplied. Orchestrator note: the builder's manifest keys are `schema`, `package`, `salt`, `rule`, `displayProfile`, `keyLineFormat`, `baseRun`, `upstreams`, `inputs`, `heldOut`, `exclusionsByReasonAndKind`, `eligible`, `issued`, `cards`. Each card has `cardNo`, `candidateId`, `kind`, `K`, `leftId`, `rightId`, `left`, `right`, `cardSha256`. Keys only; these go to ER in its next order.
3. **Partial sensitivity.** Ablations that need core `MatchScoring` are marked INCOMPLETE.
4. **Gate memory.** `check` chained after other commands in one sbt JVM ran out of heap in hadoop specs; it passed alone.
5. **Process slip.** The owner's sbt logs (`gate.log`, `check2.log`) were written to the session scratchpad by Bash redirect, outside the project. Assessed as harmless test output.

**Next:** code-reviewer review (order 602) and independent test-engineer checks (order 603).
