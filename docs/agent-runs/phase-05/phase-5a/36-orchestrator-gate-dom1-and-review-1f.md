# Record 36: orchestrator focused gate on the 5A-DOM-1 diff, and code-reviewer 5A-CR-1f summary

## 1. Focused gate replay (orchestrator, LIVE)

Command (JDK 17; the machine's default sbt JDK 21 fails two Unicode-pin tests even at HEAD, record 35):

```text
sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 core/scalafmtCheckAll core/test core212/test contractTests/test
```

Output: `scratchpad/orch-gate-dom1.out` (session scratchpad, not tracked). Exit **1**. Observed lines:

```text
[success] (core/scalafmtCheckAll)
core:          Total number of tests run: 1782; Tests: succeeded 1782, failed 0, canceled 0, ignored 0, pending 0
core212:       Total number of tests run: 1782; Tests: succeeded 1782, failed 0, canceled 0, ignored 0, pending 0
contractTests: Total number of tests run: 912;  Tests: succeeded 910, failed 2, canceled 0, ignored 0, pending 0
  *** FAILED *** block: the ID, root ID and member digest are recomputed; tampering is refused
  *** FAILED *** vocabulary: no family, tag, feature, status, outcome, disposition, kind or label is banned
  [error] Failed tests: scholarchain.contracts.CandidateRecordContractSpec
```

This equals the domain-engineer's reported result (record 35). The two failures are `tests/contracts` assertions that `blocking-key-v2` is unsupported, which D3 reverses by design. They are test-engineer's to update (order `38`). **The integrated gate is not yet green.** HEAD `234cc8c`.

## 2. code-reviewer 5A-CR-1f on `researcher-resolution-v1` (sha256 `a5a0a490…eea9`, 429 lines), with diff `34-researcher-resolution-r5.diff`

**Verdict: REQUEST_CHANGES** (one LOW, four NITs; text-only).

Confirmed: the 15 diff hunks chain with no gap (410 + 19 = 429), and nothing changed outside them. Record-31 Finding 1 is closed (:191, :193-199, :216, :250, :271, :273, :284; T-3 sound per JOBS.md:1248). The u1/u2 rerun is now byte-reproducible: rows identical apart from mention fields, ALL-row `mentionsUncovered` 3 = 1+1+1, DBLP/OPENALEX totals only. Finding 2 is closed (:163; :161 matches IdHash.scala:24-63). NITs 1-2 closed (:188, :196, :271, :286, :107, :257). The owner's sweep rows are pinned and derivable; `SIDES_MENTION` present in committed run-outcome files; removing the table↔completion hash cycle (:227) is correct. `componentsWithSingleAssertedOrcid` (:258) is correct and derivable. OC-4 (:422) is a real gap, correctly described (JOBS.md:1248, :1291). OC-5 (:423) is a real gap (GraphRecords.scala:592-593, :711 vs D-1/X-11). Options untouched; DRAFT; X-9 refuses on OC-1 to OC-5.

**Finding 1 (LOW, blocking: non-reproducible review-item content).** :99, the C-7 fact assumes one namespace and one value. Input A (E5-B + E6.1-A): K1 {d1 ORCID-X, o1 A1}, K2 {d2 ORCID-X, o2}, K3 {o3 A1}: C-7 fires on K1 through two namespaces; entries could be two (either order) or merged. Input B (E6.1-A + E6.2-B): K1 carries A1 and A2; K2 A1, K3 A2, K4 both: per-value lists with K4 twice, or one deduplicated list. No invariant covers review items. Fix: one entry per anchor namespace in force on which C-7 fires, sorted by namespace under `UnsignedUtf8`; each holds the namespace and the distinct `componentDigest` values of every other M0 component sharing at least one normalized value of that namespace with a member, sorted under `UnsignedUtf8`.

**NITs:** (1) :99 C-1/C-2 facts need "respectively"; (2) :98 summary wording vs the pinned :99 forms; (3) :233 whether "`E7-A` with `a1` or `a2`" is one token; (4) :7 status line omits R4.

Repair order `37`.
