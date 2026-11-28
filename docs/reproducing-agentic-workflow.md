## Reproducing the agentic workflow

**Portable successor of documentation candidate v3; linked from the candidate README, not integrated into a selected release.** This recipe distinguishes a new, bounded local replay from ScholarChain's retained development history. Fresh-clone execution of the full recipe has not been transcribed step by step; the bounded exercise (the agent-file validation and the guard fixture replay) was replayed on a fresh clone and observed on 2026-11-26 (see "Fresh-clone replay note (2026-11-26)" at the end of this file and the README section "Fresh-clone replay"). No full-project submission revision has been selected.

The concrete source reference is `hadoop-runner-r2-local` at `987949fc7e7ef386b731359d0007ed3d64398bfe`, parent `230422145a660b03444128554724a0e8b9c8239e`. This is a genuine published branch, not Snapshot G. Later J01 and Full-U work is outside this reference.

### Prerequisites and tools

Use Linux/WSL with Bash, Git, Python 3, realpath, mktemp, date, find, sort, xargs, grep, sha256sum, JDK 17 (matching java and javap from JAVA_HOME), an sbt launcher, and sufficient disk space for build dependencies. Public dependency resolution needs network access; the exercise itself needs no AWS or external model invocation. The retained r2 JDK was OpenJDK 17.0.21.0.3 (Ubuntu build 17.0.21.0.3+1-1-24.04.1). Previously inspected project version declarations specify sbt 1.13.1, Scala 3.3.9 / 2.12.18 and scalafmt 3.11.5; verify those declarations in the selected checkout and record actual tool versions before running. These are retained declarations, not a new fresh-clone observation.

To replay agent collaboration, separately install and record the actual Claude Code version and use an authorized account and data scope. No Claude version is certified by the r2 smoke evidence. The grader's CLI version requirements are not a project replay requirement. Do not copy another person's credentials or expose private ER, P16, gold, or unrelated work to an agent. Human-only execution of the commands below can verify the test recipe but does not establish a multi-agent replay.

P1's existing [18-role catalog](P1-r2-factory-catalog-remediation-v1.md) is pinned at SHA-256 `0831ece56108d222c157cc8ee0f956e2cacb0eda15ae583e6bc8b4f1e7d8c471` (53,516 bytes; hashes in the catalog updated for the 2026-11-25 history rewrite; superseded pins kept as history: `3f48155340997ba876208b9d3e77801bf81c221abf89b117d33c4e233020861b` at 53,347 bytes, and the first candidate `7df260f0b3f0cdf3...` at 53,164 bytes), based on r2 and role tree `605c717be7547a7861d6a58c95f305fab716d0a5`. The 18-row catalog is inlined in the release root [README.md](../README.md) (section "Agent catalog (18 submitted subagents)", README.md lines 62-92), with post-review corrections C1-C9 applied. Independent re-review of the corrected bytes and ratification of any constitutional wording remain pending. Consult the selected revision's `docs/agents.md`, `.claude/agents/`, `CLAUDE.md` and configured hooks; report missing or conflicting instructions rather than bypassing them.

### Eleven project-specific steps

1. **Select and identify the source.** Clone the repository using authorized read access into a fresh, separate directory and check out the exact r2 commit below. Record HEAD, initial status and relevant history. Do not use an archive as proof of Git history or mix later branch changes into r2.
2. **Check the read boundary.** Confirm the checkout contains only the authorized material; account for untracked/ignored paths, symlinks and the history the chosen tools can read. Keep P16, private ER/gold and unrelated work outside that boundary. An unresolved sensitive match remains UNKNOWN; do not open or reproduce its value.
3. **Load project instructions and roles.** Read the revision-bound factory instructions, hook configuration and ownership map. Use the pinned P1 catalog as a source-review candidate, not as approved constitutional changes. Capture the installed agent/tool versions and effective permissions without recording secrets.
4. **Write the bounded work order.** For the r2 replay, ask for verification of the existing r2 Runtime runner argument contract, using `DblpLocalMainSpec` only (that class exists at r2 `987949f` only). For the submission-tree replay (second replay, below), use `DblpRecordParserSpec` only. State no production edits, private inputs, cloud, grader invocation or publication; define expected test counts and evidence output. Give the order a new identity and preserve its actual text.
5. **Separate responsibilities.** The orchestrator records scope and routes work. The hadoop-engineer explains the implementation and retains module-local test authorship. The test-engineer independently assesses assertions read-only through the orchestrator. The code-reviewer checks exact bytes and supplied receipts without executing commands or writing files. Apply the selected ownership rules, and do not present one actor's self-review as independent review.
6. **Pin inputs before execution.** Record the source and spec SHA-256 values shown below, the Git commit, and any authorized delta. This exercise has no intended source delta. Stop on an unexplained pin mismatch instead of importing a later implementation.
7. **Prepare the local environment.** Select JDK 17, inspect the declared build versions and record dependency-resolution behavior. The retained offline wrapper needed a populated cache and Linux namespace tools; do not advertise it as a fresh-install bootstrap. The direct sbt recipe below is still unverified from a fresh clone.
8. **Execute the single bounded exercise.** After `checkJdk` and `checkVersionMirrors` preflight, have the human run only the one named spec (`DblpLocalMainSpec` for the r2 replay, `DblpRecordParserSpec` for the submission-tree replay), recording command, working directory, timestamps, stdout/stderr and exit. Do not automatically retry failures, run a full gate, or broaden into Hadoop/Spark/cloud execution.
9. **Compare observations with expectations.** The retained matching r2 composition passed 11 tests with zero failures and cancellations. Check the actual suite summary, source pins and tree status; report differences, skipped/canceled tests and dependency failures explicitly. A test replay is not the packaged positive smoke run or an EMR run.
10. **Review, repair only if separately scoped, and obtain disposition.** Preserve failed evidence. Have the independent reviewer assess the actual receipt and any delta. If project hooks require a full-gate marker that the focused exercise cannot provide, record that unmet gate without fabricating a marker. Owner acceptance must identify its exact scope; review APPROVE alone is not acceptance.
11. **Package the replay and hand off honestly.** Keep the order, role/tool configuration, source pins, commands, results, independent review and owner disposition together. Record any actual commit separately from acceptance and publication. Do not manufacture a historical commit or approval. A later release may link this package after review; this candidate neither commits nor publishes it.


### Scoped tools, access and agent invocation (proposed; NOT RUN)

| Tool or access | Declared / retained evidence | New replay |
|---|---|---|
| Java | r2 declares 17; historical r2 run observed OpenJDK 17.0.21.0.3 | Verify major 17, matching java/javap; pass explicit -java-home |
| sbt / Scala / scalafmt | r2 declarations: 1.13.1 / 3.3.9 and 2.12.18 / 3.11.5 | Verify ledger and mirrors with checkJdk/checkVersionMirrors; retain output |
| Claude Code / model | Historical disposable SubagentStop probe: 2.1.316 / claude-haiku-5-5; not a current project lock | Record actual authorized version/model; NOT CHECKED here |
| Claude Code, JDK, sbt (observed 2026-11-25) | `claude --version`: `2.1.332 (Claude Code)`. `java -version` default: OpenJDK 21.0.13.1 (the build needs JDK 17 via `-java-home`). `sbt --version` prints only the launcher notice; declared `sbt.version=1.13.1` in `project/build.properties`. | Not a version lock; record your own |
| Bash, Git, Python 3, realpath, shell utilities | Required for recipe/hooks; actual versions not established by this candidate | Record non-secret availability/version receipts |
| Standalone scalafmt | Optional hook executable with warning; distinct from sbt-scalafmt | NOT CHECKED |
| Docker, uvx, project MCP servers | Conditional per-role requirements in P1 catalog | Not needed here; keep all project MCP servers disabled |
| Terraform / AWS CLI | The r2 packet recorded no versions. Observed on the author's machine on 2026-11-25: `aws --version` gives `aws-cli/2.39.2 Python/3.14.8 Linux/6.18.33.2-microsoft-standard-WSL2 exe/x86_64.ubuntu.24`. Terraform was not rechecked here. | Not required for this exercise |

**Added 2026-11-28 (observed, not part of the original candidate).** Terraform on the author's machine: `Terraform v1.11.1 on linux_amd64` (`terraform version`); the demo roots were planned and applied with it. Model configuration: none of the 18 files in `.claude/agents/` sets a `model:` field and `.claude/settings.json` sets no `model`, so a replay uses the model of the Claude Code session that starts it; this repository does not pin one. The AI judges of 2026-11-28 used `claude-sonnet-5-5` through Claude Code 2.1.332 ([ai-judges-20261128.md](evidence/autograder/ai-judges-20261128.md)). This section has not been replayed from a fresh clone.

P1's review observed repository metadata as private. Branch publication does not establish anonymous clone access; the r2 hash does not encode visibility. Use authorized Git read access while private, never embed credentials in URLs or receipts, and stop if access is unavailable. No authentication or anonymous clone test occurred here. Final public-release visibility, selected release commit and fresh anonymous reproduction are separate decisions/checks.

For an authorized agent-assisted replay, start a fresh main orchestrator session for the phase from the repository root with `claude`, without `--agent` or an active `agent` setting. Verify project MCP servers are disabled before starting; do not dump credential-bearing configuration. Fresh-session-per-phase is a proposed replay convention here; P1's constitutional sentence has not been ratified. Route every `BLOCKED-ON` response with evidence and named owner through the orchestrator; do not bypass a guard or silently reassign ownership.

Use these exact bounded work orders (UNEXECUTED). Set A is for the r2 replay (needs the private repository at `987949f`, where `DblpLocalMain` exists). Set B is for the submission-tree replay and names only files that exist there.

Set B, submission tree:

> Use the hadoop-engineer agent to inspect `modules/hadoop/src/main/scala/scholarchain/hadoop/DblpRecordParser.scala` and `modules/hadoop/src/test/scala/scholarchain/hadoop/DblpRecordParserSpec.scala` in the submission tree. Return the parser's field-assembly contract and the existing assertion coverage. Do not edit files, run commands, or read private inputs.

> Use the test-engineer agent to independently assess those existing assertions read-only and report gaps to hadoop-engineer through the orchestrator. Module-local test authorship stays with hadoop-engineer; do not edit the spec or production code and do not run commands in this review stage.

> After the separately authorized human test run, use the code-reviewer agent to review the exact source, returned reports and supplied receipt. Return verified findings and APPROVE or REQUEST_CHANGES; do not execute commands or write files.

Set A, r2 `987949f` only:

> Use the hadoop-engineer agent to inspect the pinned r2 DblpLocalMain.scala and DblpLocalMainSpec.scala. Return their argument/exit contract and existing assertion coverage. Do not edit files, run commands, or read private inputs.

> Use the test-engineer agent to independently assess those existing assertions read-only and report gaps to hadoop-engineer through the orchestrator. Module-local test authorship stays with hadoop-engineer; do not edit the spec or production code and do not run commands in this review stage.

> After the separately authorized human test run, use the code-reviewer agent to review the exact pinned source, returned reports and supplied receipt. Return verified findings and APPROVE or REQUEST_CHANGES; do not execute commands or write files.

The orchestrator stores actual orders, actor identities/tool configuration, reports, receipts and disposition. This is a bounded source/receipt-review replay proposal, not a code-generation, test-hardening or repair-loop replay. Those stronger replay deliverables remain open. The 11-test spec injects a runner function; it does not run the real job/driver.

### One bounded local exercise: existing Runtime CLI tests

**Proposed fresh-clone commands, not a transcript.** Run from a new parent directory. Stop if `scholarchain-r2-replay` already exists. This obtains the selected repository through authorized access and public build dependencies, then runs build preflight and one focused test invocation; it does not invoke Claude or a grader. Create receipts before cloning/checking so failures remain visible. These commands are a proposal only.

```bash
set -euo pipefail
RECEIPTS=$(mktemp -d "$PWD/r2-workflow-evidence.XXXXXX")
finish() {
  rc=$?
  trap - EXIT
  set +e
  printf '%s\n' "$rc" > "$RECEIPTS/overall-exit.txt"
  date -u +%FT%TZ > "$RECEIPTS/end.txt"
  (cd "$RECEIPTS" && find . -type f ! -name SHA256SUMS -print0 |
    sort -z | xargs -0 sha256sum) > "$RECEIPTS/SHA256SUMS"
  printf 'Receipts: %s; exit: %s\n' "$RECEIPTS" "$rc"
  exit "$rc"
}
trap finish EXIT
date -u +%FT%TZ > "$RECEIPTS/start.txt"
cat > "$RECEIPTS/expected-source.sha256" <<'PINS'
37273729d8adb7cd8eee4b8a0a8125117801422fcc80181b74e9c1402fabe199  modules/hadoop/src/main/scala/scholarchain/hadoop/DblpLocalMain.scala
534071b23026a661f2bd2d23e5192d61413fcd394a15077e59f0367934a15b18  modules/hadoop/src/test/scala/scholarchain/hadoop/DblpLocalMainSpec.scala
PINS
# Credentials must already be handled by an authorized Git mechanism.
test ! -e scholarchain-r2-replay
git clone --single-branch --branch hadoop-runner-r2-local \
  https://github.com/KaynNguyen101205/ScholarChain.git scholarchain-r2-replay \
  > "$RECEIPTS/clone.log" 2>&1
cd scholarchain-r2-replay
git checkout --detach 987949fc7e7ef386b731359d0007ed3d64398bfe \
  > "$RECEIPTS/checkout.log" 2>&1
preflight() {
  git rev-parse HEAD > "$RECEIPTS/commit.txt"
  test "$(git rev-parse HEAD)" = 987949fc7e7ef386b731359d0007ed3d64398bfe
  git status --porcelain > "$RECEIPTS/status-before.txt"
  test ! -s "$RECEIPTS/status-before.txt"
  : "${JAVA_HOME:?Set JAVA_HOME to an installed JDK 17}"
  JAVA_HOME=$(realpath "$JAVA_HOME")
  export JAVA_HOME
  export PATH="$JAVA_HOME/bin:$PATH"
  printf '%s\n' "$JAVA_HOME" > "$RECEIPTS/jdk-path.txt"
  "$JAVA_HOME/bin/java" -XshowSettings:properties -version 2> "$RECEIPTS/java-version.txt"
  grep -Eq 'java.specification.version = 17[[:space:]]*$' "$RECEIPTS/java-version.txt"
  "$JAVA_HOME/bin/javap" -version > "$RECEIPTS/javap-version.txt" 2>&1
  grep -Eq '^17([.]|[[:space:]]|$)' "$RECEIPTS/javap-version.txt"
  bash --version
  git --version
  python3 --version
  realpath --version
  command -v java javap sbt python3 git
  sha256sum -c "$RECEIPTS/expected-source.sha256"
}
pwd -P > "$RECEIPTS/cwd.txt"
preflight > "$RECEIPTS/preflight.log" 2>&1
printf '0\n' > "$RECEIPTS/preflight-exit.txt"

# Both sbt invocations run from the cloned repository root recorded in cwd.txt.
# The EXIT trap retains overall-exit.txt and logs even if preflight fails.
build_preflight=(sbt -batch -java-home "$JAVA_HOME" checkJdk checkVersionMirrors)
printf '%q ' "${build_preflight[@]}" > "$RECEIPTS/build-preflight.argv.txt"
printf '\n' >> "$RECEIPTS/build-preflight.argv.txt"
date -u +%FT%TZ > "$RECEIPTS/build-preflight-start.txt"
set +e
"${build_preflight[@]}" > "$RECEIPTS/build-preflight.log" 2>&1
build_rc=$?
set -e
printf '%s\n' "$build_rc" > "$RECEIPTS/build-preflight-exit.txt"
date -u +%FT%TZ > "$RECEIPTS/build-preflight-end.txt"
if [ "$build_rc" -ne 0 ]; then
  exit "$build_rc"
fi

focused=(sbt -batch -java-home "$JAVA_HOME" \
  'hadoop/Test/testOnly scholarchain.hadoop.DblpLocalMainSpec')
printf '%q ' "${focused[@]}" > "$RECEIPTS/focused.argv.txt"
printf '\n' >> "$RECEIPTS/focused.argv.txt"
date -u +%FT%TZ > "$RECEIPTS/focused-start.txt"
set +e
"${focused[@]}" > "$RECEIPTS/focused.log" 2>&1
focused_rc=$?
set -e
printf '%s\n' "$focused_rc" > "$RECEIPTS/focused-exit.txt"
date -u +%FT%TZ > "$RECEIPTS/focused-end.txt"
git status --porcelain > "$RECEIPTS/status-after.txt"
sha256sum \
  modules/hadoop/src/main/scala/scholarchain/hadoop/DblpLocalMain.scala \
  modules/hadoop/src/test/scala/scholarchain/hadoop/DblpLocalMainSpec.scala \
  > "$RECEIPTS/source-after.sha256"
set +e
sha256sum -c "$RECEIPTS/expected-source.sha256" > "$RECEIPTS/pins-after.log" 2>&1
pins_rc=$?
set -e
printf '%s\n' "$pins_rc" > "$RECEIPTS/pins-after-exit.txt"
sha256sum "$RECEIPTS/focused.log" > "$RECEIPTS/focused-log.sha256"
if [ "$focused_rc" -ne 0 ]; then
  exit "$focused_rc"
fi
if [ "$pins_rc" -ne 0 ]; then
  exit "$pins_rc"
fi
exit 0
```

Inspect `focused.log` for **11 succeeded, 0 failed, 0 canceled** (the retained r2 count, not observed by this document), and compare the two source pins before/after. Exit 0 by itself is insufficient if no tests ran. Retain all receipts even on failure. The historical r2 test used `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh` with the same test selector; the direct command above has not been independently exercised from a fresh clone.

The packaged sample demonstration is a separate README recipe requiring assembly and six ordered Provided JARs. Its historical outcome was local J01/J07/J08 success, ending at J08. Neither this focused exercise nor that smoke establishes J09/J11, Graph/R4, real AWS, scale, or a complete agentic replay.

### Second replay: submission tree, no private repository access

This replay runs entirely inside the submission tree at `/home/namkhanh/ScholarChain-submission` (HEAD `97fa36d` (pre-rewrite hash `87010daf4f4325385eded817f7624999021e218e`) when read on 2026-11-24). It needs no clone of the private repository, no AWS, no model and no grader. It was NOT run while writing this section; every expected value below is "to be recorded when run". Do not run it while another session is using sbt in the same tree.

Target spec: `modules/hadoop/src/test/scala/scholarchain/hadoop/DblpRecordParserSpec.scala`, exercising `modules/hadoop/src/main/scala/scholarchain/hadoop/DblpRecordParser.scala`. The SHA-256 values below were computed with `sha256sum` on 2026-11-24 and are file pins, not test results:

```text
e13dc4fe065f2c49ac7a6047a4d5653724e5cc95e5e47ec94c345acdfe620477  modules/hadoop/src/main/scala/scholarchain/hadoop/DblpRecordParser.scala
1ed508d806f449bf3462a04fef2d3905e0e8dd173a922d23c42155e0a4263117  modules/hadoop/src/test/scala/scholarchain/hadoop/DblpRecordParserSpec.scala
```

Commands, from the submission-tree root, with `JAVA_HOME` set to an installed JDK 17:

```bash
cd /home/namkhanh/ScholarChain-submission
bash .claude/hooks/validate-agent-files.sh
sbt -batch -java-home "$JAVA_HOME" checkJdk checkVersionMirrors
sbt -batch -java-home "$JAVA_HOME" 'hadoop/Test/testOnly scholarchain.hadoop.DblpRecordParserSpec'
```

| Step | Expected value | Status |
|---|---|---|
| `validate-agent-files.sh` | Exit 0. The submission README.md line 52 documents `validate-agent-files: 18 agents, 0 finding(s)` from its own replays on 2026-11-23 and 2026-11-24. | To be recorded when run here; documented value is not an observation of this replay. |
| `checkJdk checkVersionMirrors` | Exit 0 and no `sbt.error`. `checkJdk` is defined at build.sbt line 326. | To be recorded when run. |
| `DblpRecordParserSpec` | Exit 0 and a suite summary with the succeeded, failed and canceled counts. | Counts to be recorded when run. Zero tests with exit 0 is not a pass. |

Retained historical counts are not part of this replay: the r2 `DblpLocalMainSpec` composition's 11 succeeded, 0 failed, 0 canceled is a retained r2 record (docs/runbook.md line 26), not an observation from this tree and not an expectation for `DblpRecordParserSpec`. The guard fixture counts (662 rows, 2433 passes) in the submission README line 60 are likewise retained, and `bash .claude/hooks/test-guard.sh` is deliberately not in this replay because it takes longer than two minutes.

### Evidence status and release checks

| Finding | What this candidate supplies | Still required |
|---|---|---|
| G W01/W02 (formal LATER unchanged) | Eleven-step workflow, prerequisites and one observable bounded exercise | Reconcile against exact course Phase-17 deliverables; P1 catalog independent review and root-README insertion; selected-release integration and authorized fresh-clone evidence. This text alone does not close either item. |
| G P01 (formal FAIL unchanged) | A prospective evidence package layout | Verified historical phase/category crosswalk. Nested records are not automatically missing; do not reconstruct historical approvals. P00's complete original evidence/exception remains unresolved. |
| G G01 (formal FAIL unchanged) | Genuine r2 commit/history reference | G itself still has no Git history. r2 is a different, limited revision, not a replacement history for G or a selected whole-project release. |
| K01 | A selected-release audit checkpoint without sensitive values | An authorized audit owner must bind a disposition to the chosen revision and exact affected file/version. Existing unresolved hits remain UNKNOWN; no credential validity testing or raw-value publication. |
| V3 factory/replay findings | A concrete documentation candidate for human review | P1's exact FACTORY-09/10 and replay crosswalk; observed replay evidence. Authentic grading outputs remain unchanged. |

The V3 rubric reference supplied by HQ has SHA-256 `ecdc1c29e5bf3a5aee2dc8b6a5147e72d51c05761191e723be64b42d7752a8c1`. It is unrelated to the P7 wire-format draft. This document is not a grader instruction and asks for no alteration of grading behavior or results.

**Revision provenance:** v1 SHA `689c1de539b085b3bcaadc9faee13bd21e1f8e18acd4c8afe3b13b408069547c` and v2 SHA `daba1e1834185d12f50b44bb8796a57662255013a33ecdb202801a88e390c87c` are preserved. P1 review `P1-review-P17-readme-689c1de5.md`, SHA `6bba537d23ae1980d3b3decf18db188578822fd8e691b6cd3bda0f5bb266aeac`, requested changes before promotion. P1's subsequent exact-byte v2 review found R1-R3 addressed but retained R4 REQUEST_CHANGES: the Bash block ended inside its quoted grep expression, omitting the remaining preflight and test receipts. This v3 restores the complete command block and its closing fence, including explicit JDK selection, build preflight, focused invocation, working directory, logs and exit receipts. P1 review is a source-review handoff, not an invoked independent code-reviewer verdict. P1 subsequently APPROVED the exact v3 R4 repair and reported bash -n exit 0, without a build or clone. This relocated successor has not received a new exact-byte review. Catalog review/constitutional ratification remain separately scoped.

FACTORY-07 should use the catalog's phase-0/1/2 records: missing phase-0 originals are not recreated; phase-1 repair/report limits remain; phase-2's base commit is not its accepted implementation commit. R03 FAIL, O01 WARN and the top-level deployment scripts' absence at r2 `987949f` only retain their original scopes (the submission tree now holds those scripts, unexecuted). P11/P13 fresh-clone execution remains pending; no command in this recipe ran while preparing v3.

### Fresh-clone replay note (2026-11-25)

Reported by the orchestrator: the recipe was replayed from a fresh clone of GitHub `main` at `82cb150`. `sbt -J-Xmx6g -J-Xss4M check` passed there in 49m36s (rag 879, services 160, sparkAnalytics 567, storage 735 tests), and the autograder V1 to V4 judges were run on that clone. The sbt log for that run was not located by the documentation engineer, so these figures are not re-observed. The Claude Code agent-collaboration exercise was not replayed from that clone and remains untested.

### Fresh-clone replay note (2026-11-26)

Observed: on a fresh clone whose content is git tree `a77e385d1e760d671c5709f8f7ad215f24f41ae0` (see the README section "Fresh-clone replay"), `bash .claude/hooks/validate-agent-files.sh` printed `validate-agent-files: 18 agents, 0 finding(s)` (exit 0) and `bash .claude/hooks/test-guard.sh` printed `SIMULATED guard cases: 662 fixture rows, runs pass=2433 fail=0` (exit 0). The full eleven-step recipe, a Claude Code session with a live agent run, and any AWS step were not replayed in this note. Details and the other checks are in the README section "Fresh-clone replay".
