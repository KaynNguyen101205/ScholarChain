# Record 89: Phase 5A commit proposal (human order 68) — FOR HUMAN REVIEW; nothing staged, committed or pushed

**Baseline.** `main` at `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (parent `6a4182d9…`), equal to `origin/main`. Index empty. The 669 pre-existing untracked `docs/agent-runs/phase-04/**` files are untouched and excluded.

**Gate of record.** Record 88: `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` → exit 0; contractTests 932, core 1783, core212 1783, hadoop 2030, sparkAnalytics 97 (others 0), all Passed; `checkScalaBoundary` clean; marker `2026-11-08T19:57:02Z`. JDK 17 is required (the default JDK 21 fails two Unicode pins even at HEAD).

**Reviews.** Policies: code-reviewer APPROVE (records 25, 87; all 18 pre-freeze edits wording-only, none returned to the human). Core: ER CONSULT-APPROVE (43), code-reviewer APPROVE (46). Vectors: ER CONFIRMED (50). Hadoop: ER CONSULT-APPROVE (56), code-reviewer APPROVE (66). Pre-freeze delta: code-reviewer APPROVE (87).

## 1. Final policy hashes

| Policy | sha256 | Status |
|---|---|---|
| `modules/entity-resolution/policy/blocking-key-v2.md` | `a742dfcbe525f81a7f90dcecd13b2262e987849feb2362618e4bba383260428a` | ACCEPTED (order 68), frozen — **in the commit** |
| `modules/entity-resolution/policy/candidate-features-v2.md` | `38ff0bb993788d711de74dacdb0df11c7bacd529782263c33f6f2fdf10497fd8` | ACCEPTED (order 68), frozen — **in the commit** |
| `modules/entity-resolution/policy/blocking-key-v1.md` | `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad` | frozen v1, unchanged (already in HEAD) |
| `modules/entity-resolution/policy/candidate-features-v1.md` | `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca` | frozen v1, unchanged (already in HEAD) |
| `modules/entity-resolution/policy/researcher-resolution-v1.md` | `b1199d4aa193a15abd95193f66522da0f2700bccd0f4023cebd31fbab758629d` | DRAFT — **excluded** |

## 2. Allowlist (134 paths: 20 modified, 114 added, 0 deleted)

Full list: `commit/allowlist.txt`. sha256 of every allowlisted path except `inventory.sha256` and `package.sha256`: `commit/inventory.sha256`. Pins of the package files: `commit/package.sha256`.

| Group | Paths | Owner |
|---|---|---|
| ER policies | 2 (`blocking-key-v2.md`, `candidate-features-v2.md`) | entity-resolution-engineer |
| `modules/core` | 10 (4 main M; 2 test M; 4 test A) | domain-engineer |
| `modules/hadoop` | 17 (JOBS.md and 8 main M incl. 2 comment-only; 1 main A `CandidateLabels.scala`; 4 test M; 3 test A) | hadoop-engineer |
| `tests/contracts` | 4 (1 M `CandidateRecordContractSpec.scala`; 3 A: v2 spec, tool, SYNTHETIC vectors) | test-engineer |
| `docs/agent-runs/phase-05/phase-5a/**` | 101 (records 00–04, 06–33, 35–40, 42–89, the evidence diffs 61, 65, 72, `commit/**`) | human-owned evidence, orchestrator-assembled |

## 3. Exclusions (kept in place, not deleted)

| Path(s) | Reason |
|---|---|
| `modules/entity-resolution/policy/researcher-resolution-v1.md` | DRAFT; order 68: "Keep `researcher-resolution-v1` in draft" and "keep unrelated drafts … outside the proposal" |
| `phase-5a/34-researcher-resolution-r5.diff`, `phase-5a/41-researcher-resolution-r6.diff` | contain full draft policy text (unified diffs of the draft) |
| `phase-5a/05-pool-reconciliation-and-blind-packet-01.md`, `phase-5a/pool/blind-packet-01.membership.txt`, `phase-5a/pool/pool-summary.json`, `phase-5a/pool/verify_pool_and_build_packet.py` | **default exclusion (decision D1 below):** the only files that list the held-out packet-01 candidate IDs, or regenerate them; the membership digest `e6ae6df5…8c11` is committed through records 60 and 68 |
| 669 untracked `docs/agent-runs/phase-04/**` files | pre-existing prior exclusions; untouched |
| `modules/hadoop/target/**` (H5 run trees, replays he1–he3, tools) | gitignored build output; the replay tooling is committed as copies under `commit/tools/` |
| `.claude/.last-test-run` | gitignored generated marker |
| `/home/namkhanh/scholarchain-er-gold/**`, session scratchpad | outside the repository (packet card bodies; held-out labels stay with the human, U2) |

The literal exclusion list is `commit/exclusions.txt`.

## 4. Content checks (orchestrator, over the 134 paths)

| Check | Result |
|---|---|
| CR bytes | 0 files |
| Empty files | 0 |
| Files > 1 MiB | 0 (largest: the vectors JSON, 932,187 B) |
| Secret-shaped values (AWS keys, private keys, GitHub/API tokens) | 0 |
| ORCID-shaped values | 3 distinct, all already present in HEAD; 0 new |
| Whitespace (`git diff --check` / `--no-index --check`) | **62 findings, all "trailing whitespace", all in the three evidence diffs**: `61-hadoop-repair.diff` 29, `65-hadoop-repair-2.diff` 14, `72-policy-prefreeze.diff` 19 — unified-diff context lines for blank source lines (`" "`). 0 findings in code, tests, policies or records. **Exception requested (D3).** |

## 5. Decisions for the human

- **D1 (held-out membership).** Default: exclude the 4 files carrying or regenerating packet-01 candidate IDs (no labels anywhere in the repository either way). Alternative: include them (consult record 02 allowed IDs, card hashes, rule and digest to be tracked).
- **D2 (obligation-4 evidence records).** Default: include the obligation-4 process records (07–42 series, 70, 82) as evidence; they summarise and quote the draft (record 82 quotes the option texts verbatim) but the draft file and the two full-text diffs are excluded. Alternative: also exclude these 22 obligation-4 files (the allowlist then has 112 paths): `07-er-researcher-resolution-order.txt`, `08-er-researcher-resolution-report.md`, `10-code-reviewer-researcher-resolution-report-01.md`, `11-er-researcher-resolution-repair-order.txt`, `15-er-researcher-resolution-repair-report.md`, `19-code-reviewer-researcher-resolution-report-02.md`, `20-er-researcher-resolution-repair-order-2.txt`, `22-er-researcher-resolution-repair-report-2.md`, `23-code-reviewer-researcher-resolution-report-03.md`, `24-er-researcher-resolution-repair-order-3.txt`, `27-er-researcher-resolution-repair-report-3.md`, `28-code-reviewer-researcher-resolution-report-04.md`, `29-er-researcher-resolution-repair-order-4.txt`, `30-er-researcher-resolution-repair-report-4.md`, `31-code-reviewer-researcher-resolution-report-05.md`, `32-er-researcher-resolution-repair-order-5.txt`, `34-er-researcher-resolution-repair-report-5.md`, `37-er-researcher-resolution-repair-order-6.txt`, `41-er-researcher-resolution-repair-report-6.md`, `42-code-reviewer-researcher-resolution-report-07.md`, `70-er-obligation-4-decision-sheet-order.txt`, `82-obligation-4-decision-sheet.md` (record 36, which also holds the obligation-3 gate, stays). Choosing this alternative regenerates the package.
- **D3 (whitespace exception).** Commit the three evidence diffs byte-for-byte with their 62 trailing-whitespace findings (they are hash-pinned evidence; the Phase 4 closure commit used the same exception).
- **D4 (commit message).** `commit/commit-message.txt`.

## 6. Proposed staging and commit procedure (NOT executed; needs your authorization)

1. Verify `git rev-parse HEAD` = `234cc8cc…`, `git diff --cached --quiet` (empty index), `sha256sum -c commit/package.sha256` and `sha256sum -c commit/inventory.sha256` all OK.
2. `git add --pathspec-from-file=docs/agent-runs/phase-05/phase-5a/commit/allowlist.txt`.
3. Verify the staged set equals the allowlist exactly: 20 M, 114 A, 0 D; every staged blob matches `inventory.sha256` (and the package pins).
4. `git diff --cached --check`: findings must equal exactly the 62 approved ones (path, line, type); report the actual exit code.
5. `git commit -F docs/agent-runs/phase-05/phase-5a/commit/commit-message.txt` (normal commit, no hook bypass).
6. Verify sole parent `234cc8cc…`, path set, committed blob hashes, message, empty index; report the full commit SHA and the remaining untracked counts. **Stop before push.**

## 7. Post-commit replay (needs separate authorization after the commit)

From the repository root, with `HEAD` = the new commit SHA and no tracked file modified (the script refuses otherwise). Upstreams are the 4E demo run directories under `modules/hadoop/target/4e/demo` (verified identical to the tracked copies; the identifier run records those paths). Writes only under `modules/hadoop/target/5a/<label>`; refuses an existing directory; deletes nothing; JDK 17; empty network namespace.

```text
SHA=$(git rev-parse HEAD)
sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 "export hadoop/Test/fullClasspath" | tail -1 > /tmp/claude-1000/cp-post.txt
bash docs/agent-runs/phase-05/phase-5a/commit/tools/h5-post-commit.sh "$SHA" post-${SHA:0:12} /tmp/claude-1000/cp-post.txt
python3 -I -B docs/agent-runs/phase-05/phase-5a/commit/tools/compare-v1.py "$PWD" post-${SHA:0:12}
python3 -I -B docs/agent-runs/phase-05/phase-5a/commit/tools/analyze.py "$PWD" post-${SHA:0:12}
```

Runs (same RunIds and inputs as the reviewed H5, record 54): H5(a) v1 rerun `run-5a…a0a` (fresh RunId; compared masked) and replay `run-4e…d0a` (candidate-a's RunId in the new root, record 56 conditions); H5(b) J02 `openalex-slice-v2` `run-5a…b02`, identifier `run-5a…b03`, candidate `blocking-key-v2` `run-5a…b0a`.

**Expected exit evidence for obligation 3:** H5(a) replay: 6/6 published parts and 7/7 job-completions byte-identical to committed candidate-a (35/38 files; run-level files differ only in `baseCommit`, timestamps, tree statement, framework counters); H5(b): all runs SUCCEEDED, candidate completion labels `blocking-key-v2`/`candidate-features-v2`, 24 candidates, and the H6 real-data lines (expected, as in the pilot: 0 cross-source WV, 0 cross-source RA, 0 added pairs), now as accepted evidence from the committed tree. Obligation 3 stays OPEN until that result is recorded.

Package tools (`commit/tools/`): `h5-post-commit.sh` (post-commit wrapper; SHA and clean-tree preconditions), `h5-he1.sh` (the reviewed pilot script, verbatim copy), `analyze.py` (H5/H6 tables, verbatim copy), `compare-v1.py` (per-file v1 comparison, label-parameterised copy of the he3 tool).

## 8. Carried items (not in this commit; tracked)

- Record 87 NITs: (1) four frozen v1Regression entries for `maxKeysPerSubject = 0` list undefined v2 verdicts (test-engineer); (2) `RUN_PARAMETERS` labelling in the tool (test-engineer); (3) MatchCandidates.scala:21-23 comment (domain-engineer). Record 87 INFO 4 (future label).
- Record 72: **question for the human — PC-11 (a v1 policy choice) still reads "awaits human confirmation"**.
- Record 65: Hadoop null-branch kept as defensive (order 68); record 66 residual R-14 (link family/level vs blockId) documented.
- Obligation 4: decision sheet record 82 awaits your decisions; record 80 U4 options await yours (acquisition deferred).
