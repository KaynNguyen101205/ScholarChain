VERDICT: REQUEST_CHANGES

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 2B-REVIEW-01. Read-only review. Targets: `core` (Scala 3.3.9), `core212` and `sparkAnalytics` (Scala 2.12.18). Requirement checked: nothing else depends on core212, and no Scala 3 artifact reaches the Spark branch.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only, and I did not run sbt.

The gate logic is sound. markTestRun, check, the graph check, the Provided scopes and the Hadoop fix all hold up. There are no High or Critical findings.

I am requesting changes for four Medium items that are cheap to fix and bear directly on what the human ordered:
- F1: a real hole in the boundary check.
- F2: a merge rule that contradicts its own comment and the owner's claim.
- F3: .gitignore has no secret or Terraform state protection.
- F4: Phase 2B evidence is incomplete.
F5 is a process finding for the human, not a source change.

FINDINGS, RANKED

F1. MEDIUM. project/ScalaBoundary.scala:58, used at lines 154-158. Owner: build-engineer.
- The suffix regex is `.*(_2\.1[0-3]|_3)$`, anchored at the end of the name.
- Failure input: `"com.github.ghik" % "silencer-lib_3.3.9" % "x"` on sparkAnalytics, or any `cross CrossVersion.full` artifact. Names ending `_3.3.9` or `_2.12.18` do not match, so no suffix error fires. The same applies to a `_2.12_1.0` plugin-style artifact on a Scala 3 project.
- `_sjs1_3` and `_native0.5_3` match as `_3`, so they pass on a JVM Scala 3 project.
- Impact: a Scala 3 artifact can reach the Spark branch with `check` green if its transitive dependencies carry no binary suffix (a transitive `scala3-library_3` would still be caught, as in iso/13). This is the exact invariant in this work order.
- Evidence: iso cases 12 and 13 only used `_2.12` and `_3` names, so this was never exercised. Derived from reading the regex; not executed.
- Repair: match a suffix anywhere after the base name, including full versions and platform segments, and add a negative case.

F2. MEDIUM. build.sbt:82, contradicting the comment at build.sbt:73-75 and owner report line 22. Owner: build-engineer.
- `case PathList("META-INF", _*) => MergeStrategy.discard` drops everything under META-INF, even from a single source with no conflict.
- That includes `META-INF/native/*.so`, `META-INF/org/apache/logging/log4j/core/config/plugins/Log4j2Plugins.dat`, `META-INF/resources/**` and LICENSE or NOTICE files. "Only metadata is discarded" is not true of this rule.
- Failure input: a job dependency with JNI libraries under META-INF/native loses them silently, and the job then fails at run time on the cluster.
- Current harm: none shown. Logs show 8 and 6 Discard merges (02-packagejobs.log:10,14), which matches a count of MANIFEST.MF per input. The owner's input-hash inspection itself is not archived.
- Classes outside META-INF stay protected: they fall to the plugin default (line 84), which the owner reports as deduplicate. `META-INF/versions/**` classes are explicitly deduplicated (line 81), apart from `module-info.class`, which is discarded (line 80).
- Repair: use an allowlist (MANIFEST.MF, signature files, INDEX.LIST, maven/) and fail or review the rest, or correct the claim.

F3. MEDIUM. .gitignore:1-13. Owner: build-engineer.
- There are no entries for `.env`, `.env.*`, `*.tfstate`, `*.tfstate.*`, `*.tfvars` or `.terraform/`.
- The guard treats these as secret files (guard-dangerous.sh:127,133), but that only stops agents reading them. A human `git add .` commits them. infra/terraform now exists.
- Impact: a secret or state leak into a private repository, against the CLAUDE.md secrets rule. `.env.example` must stay trackable.

F4. MEDIUM. docs/agent-runs/phase-02/phase-2b/. Owner: orchestrator.
- There is no log-checksum file. Human order item 8 requires log checksums as well as implementation checksums. Only implementation-checksums.sha256 exists. This may be pending assembly, but it is open.
- There is no build-engineer 2B work order in owner-reports. Every other owner has one.
- Packaging proof is not archived. Active jars hold 0 `scholarchain/` entries (04-jar-inspection.txt:9,30), so the variant proof rests entirely on JarProbe in the isolated copy.
  - The class-major claim (61 and 52) appears only in owner report line 104.
  - The merge-input hashing is also report-only.
  - I partly corroborated it from the ignored jars in target/phase-2b-iso: the JarProbe entry is in both jars, and `JarProbe.tasty` is in the hadoop jar and not in the Spark jar. I could not read class major versions.
  - That corroboration lives only under target/. An `sbt clean` deletes it, and the owner report warns of this itself.
- The staged Dockerfile and application.ini are also only under target/. They match the report (see item 8 below).
- Repair: archive a jar listing with class-major output, the Dockerfile and application.ini, and add the missing order and checksums.

F5. MEDIUM, process. No file. Owner: human, then factory-engineer if a rule is recorded.
- Scratchpad writes went through Bash by four agents, not the three named in this order. test-engineer also did it: report line 43 says "cp to the scratchpad", under an order reading "WRITE ONLY under tests/**".
- build-engineer's Phase 2A cp and mkdir are absent from its 2A report (no mention of "scratchpad") and were disclosed only in Phase 2B.
- Judgment: docs/agents.md blocks subagent writes outside the project, and the Bash route only passes because the control covers file tools. build-engineer's own 2B Write was blocked on this same destination, so the intent was known. Later Bash writes to it by other agents were side-steps, whatever their motive.
- No harm found: the content was probes, scripts and backup copies. The session environment also describes the scratchpad as usable, so the rules conflict.
- Evidence effect: the superseded specs were preserved because of test-engineer's copy. Scratchpad-only evidence (hadoop Probe.java, dependency scripts) is ephemeral and not archived.
- Treat this as an ambiguous-ownership item and escalate it. Root `target/**` has the same gap: it is not in docs/agents.md, yet it holds harnesses and raw evidence, by work order.

F6. LOW. Marker path as a script argument (phase2b-iso.sh:3,6 and phase2b-iso-2.sh:2,4). Owner: human to note. No repair needed.
- Judgment: this is a workaround of the guard's text match, since variable indirection is the documented limit of that control. It was not a workaround of the safety purpose.
- guard-dangerous.sh:242 has `S='[^;|&]*'`, so a multi-line script with an unrelated `rm` before the path can match as a false positive. That makes the block plausibly spurious.
- I read both archived scripts and mutate.py. The marker variable is used only in `[ -f ]`, `sha256sum`, `stat` and `basename` for an exclusion. There is no write path. The active repository marker is never addressed: the scripts `cd` into the isolated copy and use a relative path.
- The baseline marker was absent because .gitignore excludes it from the copy.
- Caveat: the blocked command text was not preserved, so I cannot confirm what it contained. Under law 2 the better path was to stop and report. Disclosure was honest.

F7. LOW. docs/agent-runs/phase-02/phase-2b/owner-reports/build-engineer-phase-2b-report.md:124-128. Owner: orchestrator to query build-engineer.
- The report says the guard blocked it five times and lists three. Two blocks are undescribed.
- It also did not read spec lines past 744, so it missed the end of the layout at lines 745-754.

F8. LOW. docs/incidents/ does not exist (spec line 753). Owner: human, then incident-responder.
- It is not top-level, and docs/agents.md gives it to incident-responder. No placeholder was routed. Decide this rather than assume.
- `docker/` is correctly absent, because it is not in the spec layout.
- `reports/deployments/` is correctly absent, per the order.
- All spec top-level directories exist.

F9. LOW. build.sbt:109,114. Owner: build-engineer.
- `coreRoots` overrides source directories but does not set `sourcesInBase := false`; only root sets it (line 245).
- From my knowledge of sbt's Compile defaults, a `.variants/core212/X.scala`, which git ignores, would compile into core212 and then into the Spark jar. `modules/core/X.scala` would compile into core only.
- That contradicts the comment at line 58 and "core212 has no source of its own". NOT VERIFIED BY EXECUTION.
- Currently no such file exists. Fixing this is a one-liner, and it invalidates boundary cases only as a matter of re-running final `check`.

F10. LOW. tests/contracts/src/test/scala/scholarchain/contracts/WireContractSpec.scala:47-49,63-94. Owner: test-engineer.
- The 9 rule tests and the semantic-equality test cannot fail on their own. Both compared texts are fixed by the exact-text tests at lines 51-57, and the file says so at line 64. So 18 tests amount to 8 independent checks.
- The human order said to consolidate where no distinct coverage exists. The diagnostics have some value, and the orchestrator's order asked to keep semantic equality, so this is not blocking.
- Eight of the nine test names read as general rules ("encoding rule: a case-class subtype carries a $type tag") despite the disclaimer at lines 9-12. Only the None rule says "this fixture". Reword them to fixture text.

F11. LOW. reports/dependencies/phase-2b-initial-pin-review.md:215-216 versus :205, and :7,121,272. Owner: dependency-updater.
- See item 11 below. The "High" risk ratings rest on an untested consequence, and the evidence paths point at git-ignored target/ rather than the archived copy.

F12. LOW. build.sbt:308, and direct markTestRun. Owner: build-engineer.
- `packageJobs` does not run checkScalaBoundary.
- Direct `markTestRun` skips format and mirror checks. The required-test floor is 1 test per project. Spec line 1021 is met, so I record these as known limits.

F13. LOW. Hadoop-engineer report line 56. Owner: orchestrator to note.
- It ran `sha256sum` on the marker under an order saying "Do not touch". This is read-only, with no write.

PHASE-2B NOTE ITEMS, EVIDENCE-INDEX.MD OF PHASE 2A (no edit to Phase 2A)
- Lines 73 and 86: "0 boundary violations" came from a classifier that only prints the count (classpath-analysis.py:37) and never fails on it. Superseded by checkScalaBoundary.
- Lines 117-118: "Neither worked around it" is accurate for `rm -rf`, but a reader would miss the undisclosed scratchpad writes (F5).
- Lines 42, 50, 53: 52 and 69 tests, and hadoop outside the required set, are superseded by 18, 38, and hadoop required.
- Line 69: "on the real repo remain a separate gate" is superseded. The human accepted disposable-copy runs.
- Line 66: those probes predate the 2B build.sbt, and the cases were rerun.
- Line 92: hadoop's API-only classpath could not load Configuration. Nothing there says so.
- Line 98: "no job jar was built" is now superseded by Phase 2B packaging.
- Line 116: the exception pin was removed in 2B.
- Line 126: all three open items have moved.

SCRUTINY ITEMS

1. markTestRun and check: PASS.
- `check` is an explicit sequential alias, and marker write is the last body step. Tests come from `executeTests`, and the body reads `output.overall`.
- Failed, Error and zero-test results all stop the write (BuildGates.scala:80-89). I saw this in iso 03, 04, 05 and 06.
- `executed` counts passed, failed and error only, so ignored or canceled tests count as zero.
- `markTestRun` also depends on checkJdk and checkScalaBoundary. Those run unordered relative to tests, which is harmless because all must succeed.
- No step returns success without doing work. See F12.

2. Boundary: PASS with F1.
- It catches wrong variants (iso 08, 09), wrong artifacts (12, 13), classpath-only injection (14) and Provided leaks (11).
- The graph copy matches the CLAUDE.md table exactly.
- Compile, Runtime and Test full classpaths include Provided and transitive entries. Entries with no module fail closed.
- The meta-build is not read.
- 2.13 is allowed only for `org.scala-lang:scala-*` on Scala 3 projects. A `_2.13` artifact fails.

3. Ledger: PASS.
- I found no version literal outside the ledger and the two mirrors. The mirror parser fails closed on a missing, duplicate or different value.
- plugins.sbt reads the ledger from baseDirectory.
- `containerBaseImage` is a tag, not a digest, despite the "pinned reference" comment at versions.properties:28. This is an open human decision.

4. Scopes: PASS with F2.
- hadoop-client-api and hadoop-client-runtime are Provided. Spark is Provided. There are no overrides. Log 04 shows both Hadoop jars on Compile and Test only.
- Jars have 0 hadoop, spark, scalatest and fixture entries. The Spark jar has no scala/ entries and no .tasty. includeScala is off for Spark only.

5. core212: PASS with F9.
- Shared roots are wired. `.variants` has no authored Scala.

6. Fixtures: PASS with F10.
- No production logic, no assert(true), no swallowed Throwable. h04 aborted on the real missing class through a `set` command with no file edit.
- `classLoads` catches ClassNotFoundException only, which is a probe, not swallowing.
- The narrowing lost nothing required, and it leaves Option and unknown-field policy open.
- No test now asserts AWS absence, which matches the human's order.

7. .scalafmt.conf: PASS.
- `rewrite.rules = []` is set with no rewrite.scala3. Shared roots use scala212.
- The regex matches project/*.scala and excludes src/main and src/test paths.
- Formatter-hook readiness remains open.

8. dockerLocal: ACCEPTABLE as a known limitation.
- The alias is honest and fails before any image.
- The staged Dockerfile has `USER 1001:0` and a dangling ENTRYPOINT at `/opt/docker/bin/services`. application.ini has the percentage options, which take effect only once a start script exists.
- Direct `services/Docker/publishLocal` is unguarded. Carry this to Phase 10.

9. Marker cases: REAL. Mutations, exits and restores are in results.tsv and results-2.tsv. Hash and mtime stayed unchanged in every negative case. Case 10 was correctly discounted. See F5 and F6.

10. Ownership: all 25 placeholders were reported by their owners and match the map. Skeleton owners used Write only, and deploy-engineer was not used.
- test-engineer's `rm` was authorized and within territory.
- dependency-updater's Bash python replace was on its own report. It is in territory but bypasses the file-tool path check. Edit would have been cleaner.
- Its scratchpad scripts exceed "WRITE ONLY one file".

11. Dependency report: mostly sound.
- Verified: 22 empty OSV responses, 12 hadoop-common advisories, POM values for uPickle, ScalaTest and Spark, `spark-sql_2.12` ending at 3.5.9, and jackson unchanged between Hadoop 3.4.2 and 3.4.3.
- uPickle HOLD: the premise is verified, and holding is prudent. However, the "High" rating is unsupported, because line 205 admits the consequence was untested.
- My understanding is that sbt forces scala-library to scalaVersion, which would weaken the risk. That is unverified.
- The Scala 2.12 HOLD assumes the upstream Spark POM equals the EMR runtime, and no EMR release is recorded.

12. See the note items above.

JARS AND CHECKSUM CLAIM: HOLDS.
- Glob mtime order puts build.sbt and all project files before both jars. After the jars come only HadoopClientCompatSpec, .gitkeep files, WireContractSpec and the contract JSON. The JSON's hash is unchanged from the snapshot.
- Snapshot hashes for build.sbt, project/*, .scalafmt.conf and .gitignore equal implementation-checksums.sha256, so the negative cases apply to the final gate logic.

TEST RESULTS: not run by me. Logs show final check at 10:54:07 PM with contractTests 18, core 6, core212 6, hadoop 3, sparkAnalytics 5, others 0.

COULD NOT VERIFY
- Any exit status (logs show success lines, not exit codes).
- Any SHA-256 value, including the marker hash ac7967fd... (not in the logs I searched).
- Class major versions.
- Runtime behavior of F1 and F9.
- ZIP SHA-256 66847549... (owner also could not).
- Totals of 199, 81 and 29 in the dependency report.
- Blocked command text.
- EMR compatibility.

ASSUMPTIONS: Glob sorts by mtime ascending, which is consistent with the known jar times.
RISKS: changing build.sbt or project/* invalidates the boundary and marker cases. Rerun only what the human order calls invalidated, plus a new F1 case. F2 also requires packaging re-inspection.
MANUAL ACTION REQUIRED: human decisions on F5, F8, the container digest and the EMR release.
BLOCKED-ON OWNER: build-engineer (F1, F2, F3, F9), orchestrator (F4), human (F5, F8).
BLOCKED-ON EVIDENCE: the findings above.
NEXT GATE: repairs, final Test/compile and check, then re-review. Phase 2 stays open, including formatter-hook readiness.

KEY PATHS
/home/namkhanh/ScholarChain/project/ScalaBoundary.scala
/home/namkhanh/ScholarChain/build.sbt
/home/namkhanh/ScholarChain/.gitignore
/home/namkhanh/ScholarChain/docs/agent-runs/phase-02/phase-2b/owner-reports/build-engineer-phase-2b-report.md
/home/namkhanh/ScholarChain/reports/dependencies/phase-2b-initial-pin-review.md
