VERDICT: REQUEST_CHANGES

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: R01-REVIEW. Read-only re-review of Phase 2B Repair 01. HEAD 28e1c19. Targets: `core` (Scala 3.3.9), `core212` and `sparkAnalytics` (Scala 2.12.18). Requirement checked: nothing but sparkAnalytics depends on core212, and no Scala 3 artifact reaches the Spark branch.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. Read, Grep and Glob only.

The code repairs hold. F1, F2, F9 and the packageJobs preflight are fixed. The harness is real and non-vacuous, the marker evidence holds, and the digest and both Critical triages are supported.

Changes are required for one Medium and one must-fix evidence error:
- N1: .gitignore does not cover the repository's own definition of a secret file, or the most common Terraform plan name.
- N2: the evidence index states 39 tests, and the log shows 37.

Fix N2 before SHA256SUMS is finalized. There are no Critical or High findings. The Scala boundary requirement holds for every name form Scala publishes.

## PER-FINDING STATUS

| # | Status | Evidence |
|---|---|---|
| F1 | FIXED, with disclosed name-only limits | Details below |
| F2 | FIXED | Details below. Lows N4 and N5 are new |
| F3 | STILL OPEN (N1) | Rules added are correct, coverage incomplete, secret-named paths unobserved |
| F4 | FIXED for Phase 2B; pending for repair-01 | Phase 2B has SHA256SUMS, `05-packaging-proof.txt` and staged-docker. The build-engineer order is explained at phase-2b/evidence-index.md:14,18. Repair-01 SHA256SUMS is pending by your statement. See N6 for raw gaps |
| F5 | FIXED as a record; ownership stays a human decision | Six agents holds. No retroactive authorization is claimed (process-corrections.md:3-4). Count caveats in N7 |
| F6 | ACCEPTED, no repeat | The harness names the marker as a literal relative constant, as R01-TEST allowed, and never takes it as a parameter. The build tools and R01 logs show no argument passing |
| F7 | FIXED for the block count | `06-guard-blocks.txt` shows seven for that agent. Its pairs #2/#3, #4/#5, #6/#7 suggest retries or double entries (see N7). The unread spec lines past 744 were not revisited. Accepted |
| F8 | ACCEPTED DEFERRED | `docs/incidents/` absent. Human decision |
| F9 | FIXED for both core variants | Details below |
| F10 | FIXED; my "cannot fail alone" claim is DISPROVED for the fragment tests | Details below |
| F11 | FIXED | Details below |
| F12 | Preflight FIXED; rest ACCEPTED DEFERRED | Alias at build.sbt:341-344. P1 and z-mut-package show exit 1 and no jars. z-pkg-mirror shows exit 1. The JDK failure path was not exercised. Direct `hadoop/assembly` and direct `markTestRun` stay as known limits |

### F1 detail
- Classification reads `module.name` from the resolved `moduleID` attribute (build.sbt:247, ScalaBoundary.scala:165). Resolved names carry the cross suffix, so every `CrossVersion` form reduces to one name.
- The gap was really reproduced. `f1-pre.log:30,40,50,60` shows `clean` on pre-repair source for all four names, with the jars on the exported classpath. Control `foo_3` was rejected at lines 69-73.
- Rejection is by the boundary task, not masked. c-N1.log has four `[success]` lines, then `(checkScalaBoundary)`. The harness asserts that the failed task set is exactly `{checkScalaBoundary}`.
- `z-f1-summary.txt`: 49 cases, 0 mismatches. It covers binary, full, qualifier, platform, plugin, transitive, Test, Provided, `CrossVersion.constant`, and unmanaged fail-closed.
- False rejection: only literal `x_3` or `x_2.12.5` Java names, disclosed at ScalaBoundary.scala:59-62. The current classpaths pass.
- `foo_3.1` accepted: correct. Scala 3 binary is always `_3` and full is `3.x.y`, so no Scala tool emits `_3.1`. Rejecting it would be the broad rule the human forbade.
- `foo_3_2.12` accepted on Spark: correct. It is a 2.12 artifact of a project named `foo_3`, and it is rejected on hadoop.
- `foo_sbt2_3`: acceptable to defer. It is rejected on Spark as `_3` (BinaryName, by reading). It passes only on Scala 3 projects, so it does not touch the Spark branch.
- Remaining Spark-branch bypasses, by reading, none executed:
  - An unsuffixed Scala 3 jar with no POM dependency on `scala3-library_3`, or one marked `intransitive`.
  - A `classifier`, or `artifacts(Artifact("foo_3"))`, or `from "<url>"` on a plain module name. The check reads module name only, not the artifact attribute or the file name.
  - Mid-name forms such as `foo_3_x`, which must pass because the order required `lib_3_core` to pass.
  - Dotty's old `_0.27` binary form.
  - Configurations outside Compile, Runtime and Test, such as compiler plugins. A plugin does not enter the jar.
  - An `assembly / fullClasspath` override.
  - N3 below.
  - All except N3 need an unusual dependency line visible in review. A `.tasty` scan of the Spark assembly inside packageJobs would be a cheap backstop if the human wants one.

### F2 detail
- The discard list is narrow and justified (build.sbt:75-83,105-108).
- z-f2-inspection shows, on both jobs:
  - Service lines merged.
  - Native library, plugin data, and multi-release class kept. Running the multi-release class prints `v17`.
  - Signatures, `INDEX.LIST` and `module-info.class` gone.
  - `META-INF/nested/keep.rsa` kept.
- z-f2-conflict shows `Deduplicate found different file contents` naming both jars, for class, plugin, native and multi-release paths, on both jobs.
- Case order does what the comments say, with two exceptions (N4, N5).
- Notice rename is whole-name and last-segment only. `License.class`, `README.class`, `License.tasty`, `notice.json`, `Notice.scala` and `Readme.tasty` all fail on conflict (z-f2-names). A directory named `LICENSE` is unaffected, because only the file's last segment is tested. By reading, the rename also avoids a file-versus-directory clash at `META-INF/LICENSE`.
- Plugin default renames becoming deduplicate is a real but fail-closed risk. A future pair of inputs with differing root `about.html` or `LICENSE-2.0.txt` stops assembly, naming both jars (my knowledge of the plugin's rule, not observed). The same applies to `META-INF/DEPENDENCIES`. No current input triggers it: z-real-merge shows only `Rename` 2 and `Discard` 8 and 6. Acceptable, and it matches "inspect conflicts".
- `Multi-Release: true`: justified. "Preserve multi-release entries" means nothing without it, because input manifests are discarded. With no `META-INF/versions`, the attribute only changes lookup, by my knowledge of the JDK, and final jars have 0 such entries. Signatures are stripped, so signed-jar verification is not in play.
- Residual, unverified:
  - An input that holds `META-INF/versions` without declaring Multi-Release gets activated.
  - `hadoop jar` unpacks jars, which may load base classes on the client while tasks load versioned ones. This is my recollection of RunJar, not checked, and it has no current effect.

### F9 detail
- `sourcesInBase := false` sits in `coreRoots` (build.sbt:72).
- F9-A shows exit 0, fresh classes, and no Stray output. F9-CTRL proves the case can fail: both Stray.scala files errored with the setting true.
- Deferring `modules/hadoop/X.scala` is acceptable. Those paths are not git-ignored, so a stray shows in review, unlike `.variants/`. The order named core212. `modules/spark/X.scala` compiles as 2.12, so it does not breach the boundary.
- Same reasoning for `tests/contracts/X.scala` in a project meant to be test-only (not run).
- It is a one-line follow-up in `commonSettings` if the human wants it.

### F10 detail
- All nine names are fixture-scoped (WireContractSpec.scala:71-89).
- The merge is acceptable. Both assertions stay, each with a clue. Equal text does imply equal JSON, and R01-TEST allowed it. The human order says not to restore redundant tests, and the owner flagged the CONTRACT-02 departure.
- R1 is valid. In c-R1.log, fixture, golden and contract copy moved together, 16 tests passed, and only the Int fragment failed. The fragments are a third independent pin, so my claim was wrong for them. My semantic-test claim stands, and the spec comment at :47 now says so.
- Only one fragment was executed. The other eight have the same structure by reading.

### F11 detail
- A separate new report was added, and line 215-216 ratings are withdrawn. The original still shows the "High" text at lines 215-216, but no checksum covers that file (see COULD NOT VERIFY).
- It does not infer unreachability from Provided (review lines 21-22, 205-206, 249-251).
- Critical triages checked against raw files:
  - Netty range, the fix versions, the `select(ctx, null)` path and the three mTLS conditions match netty-repo-api. GitHub critical with `AT:P` 9.1, NVD primary 9.1, and repo `high` all match.
  - ZooKeeper `before 3.7.0`, the fixes, `quorum.auth.enableSasl`, "not enabled by default", and critical all match zookeeper-security.html:209-220.
  - The EMR labels match the release text.
- Open item: the review says jars need re-reading (line 166), and its hashes are the old jars (b5738..., a9182...; final are c8109..., 39df2...). `04-jar-inspection.txt` does not rescan the Netty, Jackson and similar prefixes. z-real-merge substantively closes it, because the only inputs are 8 and 6 lihaoyi and Scala jars. No formal re-read exists. Low.

## NEW FINDINGS, RANKED

N1. MEDIUM. /home/namkhanh/ScholarChain/.gitignore:19-46, against .claude/hooks/guard-dangerous.sh:126-138. Owner: build-engineer.
- Failure input (reasoning from pattern text, not observation, since the guard refuses these names): `git add .` would stage all of these:
  - `prod.env` (`.env.*` does not match it)
  - `credentials.json`, `secrets.yaml`, `secrets.properties`
  - `.aws/credentials`, `.netrc`, `.pgpass`, `.git-credentials`
  - `x.secret`, `id_rsa.bak`
  - `infra/terraform/tfplan`
- The guard classes those names as secret, apart from `tfplan`. `.gitignore:35` says plans hold secrets, yet `*.tfplan` misses a plan written with `terraform plan -out=tfplan`, the most common name.
- Impact: secret or state exposure from a human add. That is the F3 harm, narrowed.
- Not a finding: leaving `secrets/` unignored is justified, because a Terraform module could use that name.
- What is correct, by reading: `!.env.example` comes after `.env.*` and applies at any depth, and no parent is ignored. `*.tfvars.example` and `.terraform.lock.hcl` match nothing.
- Observed: `.env.example` at root and under infra, plus the tfvars, terraform and crash rows in `f3-check-ignore.log`.
- `f3-check-ignore.log:15-18` prints no path list for the trackable group, so the claim for `*.tfvars.example` and `.terraform.lock.hcl` rests on the report plus my reading.
- No intended file is ignored: the untracked-ignored list holds build output only, and no key, plan or tfvars file exists.
- `.env`, `*.tfstate`, `*.pem` and `id_rsa` remain unobserved, waiting on the human command in the build report.

N2. LOW, must fix before SHA256SUMS. docs/agent-runs/phase-02/phase-2b/repair-01/evidence-index.md:32. Owner: orchestrator.
- It says "39 tests". Lines 35-36 of the same file and `02-check.log:355-363` give 17+6+6+3+5 = 37.

N3. LOW. project/ScalaBoundary.scala:124,132-133. Owner: build-engineer.
- `ownerOf` partitions by path before any module check. `sparkAnalytics / Compile / unmanagedClasspath += target.value / "x_3.jar"` is therefore treated as sparkAnalytics' own output. It gets no suffix check and no "no resolved module" failure.
- Not executed. It needs a visible build.sbt edit. This logic predates the repair and I missed it in my first review.

N4. LOW. build.sbt:105. Owner: build-engineer.
- `PathList("META-INF", "services", _*)` also catches nested paths, such as `META-INF/services/org/apache/camel/component/x` in two jars with different bytes. They concatenate instead of stopping, against the comment at build.sbt:94-96.
- `PathList("META-INF", "services", _)` would match real descriptors only. Not executed, and no current input is affected.

N5. LOW. build.sbt:109 and comment 98-99. Owner: build-engineer.
- The rename applies at any depth, even with a single source. `z-real-merge.log:44-46` shows a single-source `LICENSE` renamed. So a classpath resource such as `templates/README.md` moves away from its path, and a conflict there does not stop assembly, despite "a conflict in any class or resource stops the assembly". Limiting it to root and `META-INF`, or correcting the comment, resolves it.
- The plugin default did the same, so this is not a regression.

N6. LOW. evidence-index.md:38-44, repair-01/logs/build-tools/. Owner: orchestrator.
- Marker hashes, mtimes, and "active checkout still matched after the final run" exist only as index prose. No raw capture is archived. `implementation-checksums.sha256` does equal the 44-file manifest plus the two harness files, line for line.
- `ok-c.jar` appears in `f2-ok.txt:2`, but `f2_jars.py` builds only a and b. No archived generator explains `notice.json`, `License.tasty`, `META-INF/DEPENDENCIES` and `foo-notice.properties` in z-f2-inspection.

N7. LOW. process-corrections.md:18-25,41-43, and scratchpad-write-census.txt. Owner: orchestrator.
- Every census count is even, and every sampled pair repeats one command, with or without a `cd` prefix (census lines 30-41, 49-75). The table's 20/4/2/6/6/16 may be double counts.
- It also reads as inconsistent. Census lines 70-73 show 2+2 for R01, while line 41 says "Two commands".
- "One background command" (line 42) conflicts with two task files: bdutvi6gl.output and bu7osqjft.output.
- The agent count of six holds either way.

N8. LOW, for the human. .claude/hooks/format-scala.sh:6-9. Owner: factory-engineer, if the human wants a change.
- The warning goes to stderr with exit 0, so the writing agent did not see it live, as the test report says. `sbt check` remains the enforcement.

## ALSO CHECKED

- Digest: 64 hex. Computed hash, the Docker-Content-Digest header and the Hub API agree in the raw lookup.log, for the linux/amd64 manifest. The platform is in the report, not in the ledger line.
- Only that ledger value changed (repair.diff:148-155). `FROM` lines carry the digest (z-docker-from.txt:1-2, exit 0).
- `dockerLocal` is unchanged and still honest. Service image still has no main class, so it fails before any image.
- Harness:
  - Each case compares the copy with the manifest before and after, asserts only the mutated paths differ, and requires the intended text, the failed task set, and the success count.
  - Marker hash and mtime are identical across all 16 rows, against a present baseline marker, so the comparison is not vacuous.
  - All rows show restored. The copy's `.claude` is bare, and sbt runs from the copy.
  - The active marker stayed at 22:54:07 until canonical `check`, which also shows the harness did not reach it.
  - Limits: it is hand-run and not wired into `check`.
- Reuse basis holds. BuildGates, plugins and .scalafmt.conf hashes are equal pre and post. The `check` alias and `markTestRun` body are outside every diff hunk.
- No guard concealment in Repair 01. Three denials are preserved, with the targets dropped rather than hidden.
- Formatter proof is sound. Shared.scala kept its symbol and procedure syntax under scala212. The binary matches ledger 3.11.5. The digest came from the same GitHub origin as the asset, which is standard but not independent.
- emr-7.14.0 is recorded as a target only. It appears nowhere in the build or ledger.
- No controlled file changed, per the session git status snapshot, which shows untracked paths only.

## COULD NOT VERIFY

- Any sha256 value, including the manifest, the implementation checksums against the current files, and the marker hashes. Equality between files is by text only.
- Exit statuses other than as recorded in `.exit` and `00-statuses.txt`.
- That the original pin review is byte-unchanged. No checksum file lists it.
- Census doubling. The transcripts are not archived.
- sbt-assembly internals, including the plugin's `about` rule and nested-service behavior, and all N3, N4 and N5 behavior. None was executed.
- Multi-Release behavior on EMR, and the secret-named ignore outcomes.
- Your install record beyond the log text, and the absence of system changes.

TEST RESULTS: not run by me. Logs show contractTests 17, core 6, core212 6, hadoop 3, sparkAnalytics 5, others 0.
VALIDATION RESULTS: read-only verification only. Every finding was checked against the actual files, and execution limits are labeled.
ASSUMPTIONS: the session git status reflects the final tree. Glob and log text are accurate.
RISKS: a .gitignore-only change has no sbt effect, but it changes the manifest hash, so it needs a stated rebind and a final `check`. Any change to the build.sbt merge rules needs the F2 fixtures rerun.
MANUAL ACTION REQUIRED: the human runs the check-ignore commands in the build report, extended to the N1 names, and decides F5, F8, and dependency proposals 2 and 5.
BLOCKED-ON OWNER: build-engineer (N1; N3, N4 and N5 may be deferred by the human), orchestrator (N2, N6, N7).
BLOCKED-ON EVIDENCE: the findings above.
NEXT GATE: N1 and N2 repaired, final `check` rerun, SHA256SUMS finalized, then re-review limited to those changes.

KEY PATHS
/home/namkhanh/ScholarChain/.gitignore
/home/namkhanh/ScholarChain/.claude/hooks/guard-dangerous.sh
/home/namkhanh/ScholarChain/build.sbt
/home/namkhanh/ScholarChain/project/ScalaBoundary.scala
/home/namkhanh/ScholarChain/docs/agent-runs/phase-02/phase-2b/repair-01/evidence-index.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-02/phase-2b/repair-01/process-corrections.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-02/phase-2b/repair-01/logs/scratchpad-write-census.txt
/home/namkhanh/ScholarChain/reports/dependencies/phase-2b-repair-01-review.md
