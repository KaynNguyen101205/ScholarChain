# Record 135: entity-resolution-engineer 5A-ER-P2-A7 — authorship year, no-symlink rule, file identity (record 133)

Stored by the orchestrator. Order `134`. **DRAFT. Not effective.**

**Orchestrator verification (observed):** pre-edit copy `10855bc1…ee27` (equals the required hash); after `e4582ccdc4ab7857808d7c65831e8676bdabc02630c32cd492f70a7ef62d1ea7`, 550 lines; regenerated `diff -u` body equals the owner's; diff stored as `135-researcher-resolution-a7.diff`, sha256 `53e0d9dcd97038df31e718650a72e28a28c3b0df9e816059634c060472548388`, 101 lines, 10 hunks (old -4, -35, -51, -79, -89, -132, -141, -290, -496, -523). "DRAFT. Not effective." once; the false sentence "No artifact above supplies …" is gone (0 occurrences). `git status -- modules tests`: only the policy and the two unchanged test-engineer files, all untracked. No sbt; no gold or packet file read.

## Rule changes for the human

- **RC-39 (record 133 finding 1; default set by the orchestrator, human confirms or orders a separate contract), §6.3 new paragraph:** each `authorship-v1` line carries the `year` of the one decoding `works` line in the mention's run of origin whose `workId` equals the mention's `workId`, copied as decoded (null exactly when the work has none). Matches DblpJobs.scala:318-323 and JOBS.md:1463; never inferred, never read from another run. Read sets updated: WL lists `year` and run of origin (:97); §6.3 row (:144) corrected; the §2 input row (:54, outside the order's cited lines, edited to avoid self-contradiction) now names X-7 and the year lookup as WL `workId` readers.
- **RC-40 (zero-or-many case):** X-7 also holds when a mention line's `workId` is carried by no decoding `works` line of its run of origin, or by more than one (checked, not trusted; JOBS.md:37, :532 make it unreachable through the gates). X-7 is evaluated only in S4, so no S1/S2 listing changes.
- **RC-41 (finding 3; replaces RC-38's canonical-path wording), :84, :92:** a listed file is present only if no location below the entry's run directory, from the first segment through the file, is a symbolic link (checked without following, as `NOFOLLOW_LINKS`), and the final location is a regular file (same check); otherwise absent. No rule follows a link.
- **RC-42 (finding 2), :38, :84, :92:** no two present listed paths may name one file (file identity as `Files.isSameFile`: hard links, case-insensitive spellings); otherwise Dc does not read strictly. "No file is read twice" now follows from "listed once" plus this rule.
- **RC-25 proposal amended (finding 5; codec/gate requirement, not a rule):** each listed file's SHA-256 and its decision lines come from one read (as gate step G8, JOBS.md:1552).
- **Wording:** Status row records A7.

## Listings (owner; written into §11)

| Input | State | While DRAFT | Once accepted |
|---|---|---|---|
| (d) J01 work dW1 year 2023, mention d1 MAPPED | S4 | [X-9], nothing written | not refused; line written with year 2023 |
| (d′) dW1 year null | S4 | [X-9] | not refused; line year null |
| (d″) two decoding J01 `works` lines carry dW1, or none | S4 | [X-7, X-9] | [X-7] |
| (e) `decisions/alias` hard link to `part-0`, both listed | S2 | [X-2, X-9] | [X-2] |
| (e′) alias is a symbolic link | S2 | [X-2, X-9] | [X-2] |
| (f) in-tree link (`part-0` → `../store/part-0`, or `decisions` → `store`); was S4 under RC-38 | S2 | [X-2, X-9] | [X-2] |

Unchanged: record 131 (a)-(c); record 105 (A)-(C); record 115 (E), (E′); record 121 F1a, F1b, F1c (f1 is a regular in-tree file reached through no link), F2, F3, F3′.

**Assumptions (owner):** the run directory itself and its ancestors are not link-checked; identity checked only among present files; a duplicate `works` line counts under RC-40 whether or not byte-equal. **Risks (owner):** no T-invariant recomputes the authorship `year` (T-10 checks `researcherId` only) — adding one is a further rule change; RC-42 makes strict reading file-system-dependent (restate in Hadoop `FileSystem` terms if runs move to S3); test-engineer re-pin must target `e4582ccd…` with vectors (d)-(f).

NEXT: code-reviewer confirmation of the 10 hunks (order `136`); then the test-engineer re-pin (order `120`).
