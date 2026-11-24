# Record 162: entity-resolution-engineer 5A-ER-P2-A12 — run-directory open, read-before-open (record 160)

Stored by the orchestrator. Order `161`. **DRAFT. Not effective.**

**Orchestrator verification (observed):** pre-edit copy `88df01c2…0568` (equals the required hash); after `541988099851c878e49080aa63abb44be58cedffddb988ffcc81c87969617054`, 565 lines; regenerated `diff -u` body equals the owner's; diff stored as `162-researcher-resolution-a12.diff`, sha256 `c26d33ede621a613ac7b4019887bf175be91c7d5b80ca3a1a142840b885be8ad`, 41 lines, 4 hunks (old -4, -37, -81, -91); five lines changed (:7, :40, :84, :86, :94); lines 95-565 byte-identical to the pre-edit copy (`cmp`), so §11 including :524 is unchanged. "DRAFT. Not effective." once. `git status -- modules tests`: only the policy and the two unchanged test-engineer files. No sbt; no gold or packet file read.

## RC-44 (revised) changes in this pass (owner's account)

1. **Run directory (record 160 finding 1), :84 (i):** opened with `Files.newDirectoryStream(runDir)` (no LinkOption; a link at or above the run directory is followed, consistent with :86); each segment below with `newDirectoryStream(segment, NOFOLLOW_LINKS)`. A run directory that does not open → as the no-SecureDirectoryStream rule (nothing opened, every listed file undeterminable, Dc not strict). Reviewer's input (`/runs/R` → valid `R-real`) now binds: S4, exactly [X-9] while DRAFT.
2. **Read before open (O2), :84 (ii)-(iv):** (ii) first attribute read relative to the parent handle, `NOFOLLOW_LINKS`, before any open — `NoSuchFileException` or a symbolic link → absent, not opened; any other failure, or anything other than a regular file with a non-null fileKey (directory, FIFO) → not opened, Dc not strict; (iii) only then open with `READ` + `NOFOLLOW_LINKS` (failed open → absent), then the second read; (iv) determined only if both reads succeed, both regular, one equal non-null fileKey. A-B-A residual and SHA-256 bound unchanged.
3. **O3 (:40):** B-2 item 1 parenthetical gains the run-directory-does-not-open / no-SecureDirectoryStream clause and the read-before-open order.
4. **O4 (:84):** "local file system only" stated as this label's own rule; JOBS.md:1469 citation dropped.
5. **Evidence (:84):** probe 2 (`155-jdk-probe/Check2.java`, `output2.txt` lines 1-5) cited; probe 1's `isSymbolicLink` noted; FIFO and the missing-name exception stated as not probed; any failure other than `NoSuchFileException` fails closed.
6. Mirrors: :7 (A12 recorded, A11 history kept), :86 (absent / present / not strict sorting and fail-closed clause), :94 (DL(e)).

**Record 160 combined input** (P1 Dc listing directory `d` and regular `f2` with a P2 record): `d`'s first read reports a directory → not opened → Dc not strict → S2, exactly [X-2, X-9] / [X-2]; now independent of whether a JDK opens a directory for READ. A FIFO is never opened, so the gate cannot hang on one. **§11 listings:** none changes ((e) hard link → not strict, S2; (e) symlink alias → absent, S2; (f) file link → absent under (ii), segment link → absent under (i), S2; 129 (a), (b) not strict before any read; baseline item (2) determined).

## Departure from the order's literal wording — orchestrator ruling

The owner did not apply order item 2 literally ("any first read that does not report a regular file with a non-null fileKey → not strict"), which would have reclassified a missing name and a symbolic link from "absent" to "not strict", contradicting :86 and the §11 (e) prose that the order said not to change. The owner kept A11's sorting (missing name or symlink → absent; anything else not regular with a non-null fileKey → not strict). **Orchestrator ruling (author of order 161):** the owner's reading is the intended one — record 160 O2 proposed the pre-open check expressly as keeping the owner's classification. Accepted; no human decision needed beyond RC-44 (revised) itself. The reviewer confirms it under order `163`.

**Risks (owner):** missing-name exception and FIFO behaviour not probed (unknown cases fail closed); a run directory reached through a link binds (refusing instead remains a human choice); probes cover JDK 17 on Linux only; re-pin must target `54198809…7054`.

NEXT: code-reviewer confirmation of the 4 hunks (order `163`); then the test-engineer re-pin (order `120`).
