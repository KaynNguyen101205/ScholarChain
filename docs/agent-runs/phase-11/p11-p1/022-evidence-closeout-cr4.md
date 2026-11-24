# Record 022: P11-P1 focused evidence closeout (CR-4) and successor inventory

Author: orchestrator, 2026-11-14. Order: human "P11-P1 — FOCUSED EVIDENCE CLOSEOUT". Evidence only:
no implementation was reopened, no source changed, and no sbt run was needed. Records 000-021 and
`logs/021-candidate-commit-inventory.sha256` are unchanged. This record does not record human
acceptance.

## 1. Checkpoint (2026-11-14T08:50:03Z; `logs/022-closeout-command-output.txt`)

- Root `/home/namkhanh/ScholarChain-phase11-tests`, branch `phase-11-adversarial-local`, HEAD
  `234cc8ccafaa29a6a35791bcc91c0465b687d8df`; 0 staged paths.
- `sha256sum -c logs/021-candidate-commit-inventory.sha256`: all 64 OK, exit 0. That includes the
  seven test files with the record 021 §1 hashes, so the source and the tested state are unchanged
  since T3 (record 019).
- Marker `.claude/.last-test-run` mtime 2026-11-14 02:10:30.505 -0600, unchanged since T3-32.
- No sbt run: no source changed after the last green `check` (T3-32). `CLAUDE.md` makes `sbt check`
  the definition of done for changes; this closeout changed no source or test file.

Evidence file: `logs/022-closeout-command-output.txt`, SHA-256
`7c08bd0a3e1bcdc1bb80012d4cf8cc784059cd0fd9a8dc73afeba78da6debe78`, 223 lines.

## 2. CR-4 report (code-reviewer, Read/Grep/Glob only; stored verbatim in substance)

```text
VERDICT: APPROVE (scoped: local preparation; not the Phase 11 verdict)
M-1: CLOSED
M-2: CLOSED

1. M-1 closed: every statement flagged in record 018 is backed by
   logs/020-supplementary-dependency-output.txt at the cited lines or explicitly corrected:
   f8dc8b4 ancestry (3-5); pathspec recorded (7); JOBS.md corrected to +783/-12 (9-10; 020:93);
   v1 policies unchanged (11); resolution/matching code (13-49); dirstats (64-115); Phase 6
   "batch k-core peeling, unweighted" (121, 125), "self-pairs dropped" (123, 118-119), "distinct
   works" (124); ACCEPTED status texts (130-135). 020:97 limits Phase 6 claims to code at 49a5297,
   AS-1..AS-8 UNCONFIRMED; 020:98 says the Phase 5 acceptance records were not opened.
   M-2 closed: 020 §3 states the other -java-home sbt processes as the cause and marks the
   self-match possible but unconfirmed; disposition unchanged.
2. Inventory: 64 lines = 7 tests/** paths (58-64) + 57 records-area files (records 000-021 at 1-22,
   35 logs at 23-57); status vs inventory differs only by the inventory itself (022:176-179);
   sha256sum -c all OK (022:78-143); no path outside tests/** and the records area; test hashes equal
   record 019 §4; every hash also published earlier is unchanged (records 000-008 = 009 §2; logs =
   records 010, 011, 013, 014, 019, 020). Nothing ignored: non-verbose check-ignore exit 1 (022:218-219);
   64 untracked-not-ignored = 63 untracked inventory paths + the inventory file, HadoopTestWiringSpec
   tracked " M"; 0 ignored in the records area. The -v output shows only the negation
   .gitignore:111 !docs/**/*.md (not ignored). Exclusions correct (.gitignore lines 1, 2, 13;
   022:180-184). The 022 log is correctly outside the 021 inventory.
3. Fixture labels: g1.synthetic.xml = p11/g1/p1..p4 (G1); g3.synthetic.xml = p11/g3/t1..t4 (G3,
   t4 without year); g1-expected.independent.json = fixtures G1 (p1-p4) and G2 (q1, q2), no G3.
   P11GraphFixtureAdversarialSpec.scala:77 loads the G1 XML, :99 the G3 XML (B01-B04, E06, F05
   mention level); P11GraphFixtureRecordContractSpec.scala:32 loads the JSON (A07, F05 artifact);
   A04/A10 build an in-memory document (P11IdentityAdversarialSpec.scala:86, runBytes with
   document(records*)), not an XML file. Record 021 §1, §3 ("G1/G2 fixture-expectation artifact")
   and record 015 §1 are consistent. No mislabel.

Observations: O-1 record 020:103-107 calls the other -java-home sbt processes "the observed and
sufficient reason"; that would need a matching process at every 15 s poll from about 22:26 on
2026-11-13 to 07:42 on 2026-11-14, which no record shows, and record 011 §3 does not state -java-home
for the Phase 7 sbt. "Observed likely reason" would be exact. O-2 the annotation at 022:144 on the -v
run ("no output + exit 1 = none ignored") contradicts its own output (exit 0); 022:205-219 explains
it correctly; cosmetic. O-3 earlier observations hold (valid at 234cc8c only; AS-1..AS-8
UNCONFIRMED).

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: CR-4, read-only evidence closeout for P11-P1; LOCAL PREPARATION REVIEW.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only)
TEST RESULTS: not applicable; no source change since T3; inventory hashes match.
VALIDATION RESULTS: M-1, M-2 closed; inventory exactly the 7 test paths plus the records area minus
  itself; nothing ignored included; exclusions correct; fixture labels consistent.
ASSUMPTIONS: SHA-256 not recomputed (relied on captured sha256sum -c); no Phase 5 evaluation
  material read.
RISKS: local preparation only; valid at 234cc8c only; AS-1..AS-8 UNCONFIRMED; no integrated snapshot.
MANUAL ACTION REQUIRED: human acceptance decision; successor inventory covering logs/022-* and
  record 022; optionally the O-1 wording.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: human acceptance of P11-P1 as LOCAL PREPARATION ONLY; any commit decision separately.
Reviewed scope: HEAD 234cc8c, nothing staged; the 7 files with the record 021 §1 hashes; records 020,
  021; logs/020-supplementary-dependency-output.txt, logs/021-candidate-commit-inventory.sha256 (64
  lines), logs/022-closeout-command-output.txt; .gitignore lines 1-111.
```

## 3. Wording corrections from the observations (earlier records and logs not edited)

- O-1, correcting record 020 §3: the other `-java-home` sbt processes are the **observed likely
  reason** the polling loop did not end, not a proven continuous one. Processes were seen at
  individual moments (records 011 §3, 018 §2, 019 §3). No record shows a matching process at every
  poll. Record 011 §3 does not record `-java-home` for the Phase 7 process.
- O-2, correcting `logs/022-closeout-command-output.txt` line 144: the annotation on the `git
  check-ignore -v` run is wrong for that run. The verbose run exits 0 because it reports the
  negation rule `!docs/**/*.md`, which means "not ignored". The authoritative check is the
  non-verbose run at lines 218-219 (exit 1: no path ignored).

## 4. Successor inventory

`logs/022-successor-candidate-inventory.sha256` is written after this record. It lists every
candidate path except itself:
- all 64 entries of the 021 inventory, with unchanged hashes;
- `logs/021-candidate-commit-inventory.sha256`;
- `logs/022-closeout-command-output.txt`;
- this record.

It does not overwrite the 021 inventory. Its own hash is reported separately, in the handoff to the
human, so no hash depends on itself.
