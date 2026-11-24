# Record 605: code-reviewer 5A-CR-EVAL: REQUEST_CHANGES (order 602)

Stored by the orchestrator. Read-only review; the reviewer has no Bash.

## Verified correct

- **Event order:** labels need a verified freeze manifest and then an authorization citing its sha256; the return bytes are hashed before parsing; the freeze is refused after labels within a session.
- **Mode refusals:** synthetic mode refuses REAL, and evaluate mode refuses SYNTHETIC, at every point. These tests bite.
- **Return-file validator:**
  - every EV §1.2 rule has a code and a test;
  - field-scoped ASCII checks run before trimming;
  - A–Z-only folding, tested with U+017F, U+0131, U+00A0 and full-width forms;
  - no value is echoed in errors;
  - the path rules hold, including symlinks.
- **Metrics:** re-derived from the synthetic output, including Wilson 3/4 = [30.06, 95.44] and 3/6 = [18.76, 81.24], the UNCERTAIN bounds and the cluster mapping.
- **Outputs and sensitivity:** tracked outputs hold no IDs (except finding 3); sensitivity is POST-HOC and feeds no configuration.
- **Field-scoped ASCII reading (owner item 1):** correct. A file-wide reading would contradict the allowed BOM and the free-text `evidence_note`. Recommendation: the human records "any non-ASCII byte in label or id_conflict refuses the file".

## Findings (owner entity-resolution-engineer)

1. **MEDIUM.** Label-free checks run only after labels are read: the Join source and K/P checks, the sensitivity self-check, rule coverage and J11 class coverage (`Runner.scala:204-210`, `Evaluation.scala:105-108`, `Sensitivity.scala`). A sensitivity failure refuses the headline. A decision-side defect would therefore consume the single label read and force a new freeze after labels, which is the L2 violation. Fix: run all label-free checks before reading labels, and make sensitivity failure degrade to "not computed".
2. **MEDIUM.** Evaluate mode cannot be run end to end on synthetic data: the real digest pins make it unreachable. `readLabelsFromPath`, `DecisionRuns.openDirectory`, the run-outcome binding, `Runner.j11` and the evaluate-mode writes are never exercised. Fix: a test seam injecting the `Real` constants so that a REAL-classed SYN fixture runs the whole sequence, plus path-refusal tests on the session reader.
3. **LOW.** Card numbers can reach the tracked report through the `ClusterLevel` refusal text (`ClusterLevel.scala:58` → `Report.scala:203, 354`). Use counts in tracked text and card numbers in the private refusal list, and add a test.
4. **LOW.** Path-table reconciliation is true by construction (`Metrics.scala:135-155`), so its tests are tautologies. Reconcile against an independent total, or state the property.
5. **LOW.** The public `ReturnFile.read` bypasses the session guard. Remove it or make it `private[evaluation]`, and move the path tests to the session.
6. **LOW.** Duplicate set names in an authorization are not refused, which can double-count.
7. **LOW.** An existing report file aborts the run after labels are read and private files are written. Pre-check report absence before reading labels.
8. **LOW.** The freeze-manifest ID scan covers only `mc1:`/`mnt1:`. Widen it to DBLP keys, OpenAlex W IDs and `dblp:`/`openalex:` work IDs in free-text members, or constrain those members.
9. **LOW (residual statement and procedure).** `code.commit` = HEAD, clean trees and the committed freeze are not checked by the tool, which cannot run Git. Owners: ER states the residual; the orchestrator adds an explicit check at E2.
10. **INFO.** A misleading synthetic CLI error; the unused `PrivateOutputs.RefusalFile` (EV §5 lists a per-card refusal list).

**Unverified by the reviewer** (files not named): `Sensitivity.recompute` rule semantics; the D-3/D-4 effective-outcome rule against RR; whether `researcher-membership-v1` gives every mention, including UNCOVERED ones, a class. The last affects how often finding 3 occurs.

**Next:** ER revision (order 606), then re-review.
