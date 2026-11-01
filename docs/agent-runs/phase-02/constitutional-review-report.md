VERDICT: APPROVE

This is an approval from source review only. One LOW finding is non-blocking. No regression has run on the proposed state. The patch stays UNAPPLIED and UNRATIFIED, and this verdict ratifies nothing.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Independent read-only review of the proposed constitutional patch phase2-constitutional-v2.patch against base 29475fa
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I have no Bash. I used Read, Grep and Glob only.
TEST RESULTS: none run by me. test-guard.sh, validate-agent-files.sh, bash -n and sbt were not run on the proposed state, so none of them passed.
VALIDATION RESULTS: source review only, detailed below.

## Verified findings

F1. Severity LOW, non-blocking. Contract drift in the routing description.
- File and line: /home/namkhanh/ScholarChain/.claude/agents/build-engineer.md line 3 (frontmatter `description`). The patch does not touch this line. Compare patch line 94 (Refusal boundaries) and patch line 85 (new law).
- Text: the description still says "Do not use for version-only bumps". The patched body now gives build-engineer one kind of version-only work: "This is your only version-only work", and "other than mirror updates" in the refusal line.
- Failure input: a work order to update `sbt.version` in project/build.properties, or `version` in .scalafmt.conf, after dependency-updater returns BLOCKED-ON. The orchestrator or automatic dispatch reads a description that says not to use this agent. The patched role body and docs/agents.md say to use it.
- Expected impact: a misrouted or hesitant dispatch only. There is no data or authority impact, because docs/agents.md is authoritative, and it and the role body agree. The matrix row at docs/agents.md line 14 also says "version-only maintenance", but the new refinement names the exception, so that row is not a defect.
- Owning agent: factory-engineer. It can fold this into this patch or a later one. A human decides.

I found no other defects. Everything under "Remaining limits" is a limit, not a finding.

## Checks performed (source review, not executed)

1. Scala exception and fidelity to the screenshot.
- I read /tmp/claude-1000/-home-namkhanh-ScholarChain/e1576ffc-73c2-49fd-8276-4b514b1134e7/images/10.png directly. The thread title, Castro 10/22 5:28 PM, Grechanik 10/22 6:12 PM, and the quoted reply all match the CLAUDE.md text character for character.
- The scope matches the screenshot: project Scala 3, Spark jobs 2.12, core compiling for both. "The exception extends to no other module" adds no scope.
- The prompt-compatibility rule from the reply becomes the "Scala boundary" bullet.
- The spec text "Scala 3 everywhere" and "scalafmt with the Scala 3 dialect" (README lines 1011 and 1020) is what the exception overrides. The per-root dialect law is a necessary consequence of the exception, not a widening.
- The screenshot does not show a year or the word "Teams". I could not confirm either from the image.

2. Dependency graph. Traced from the patched table:
- core -> none; core212 -> none
- hadoop, entityResolution, storage -> core
- sparkAnalytics -> core212
- rag -> core, storage
- services -> core, storage, rag
- contractTests -> core, test only
The graph has no cycle. core212 has exactly one dependent, and sparkAnalytics is isolated from Scala 3 projects. "No other project depends on core212" agrees with the table.

3. Ownership. The following agree across docs/agents.md, build-engineer.md and dependency-updater.md:
- Ledger path: project/versions.properties.
- Structure, keys, layout and first values belong to build-engineer, in any phase.
- Existing-key values belong to dependency-updater.
- Missing key, structure change or missing ledger: BLOCKED-ON build-engineer.
- Mirrors: dependency-updater never edits them, build-engineer updates them.
- modules/core, tests/contracts, docker/** and .variants/** match the human direction.
- No text grants an exception for placeholders or for deploy-engineer.
- The old sentence "Until then dependency-updater has no writable ledger path" and the BLOCKED-ON factory-engineer rule are both removed. Grep found no stale copy.
- The two-writer split on one file is explicit and intended, and it extends the existing refinement.

4. Guard. The one-line change adds the literal `project/versions.properties` to the dependency-updater case arm in owns(). It is an exact, case-sensitive match. No other arm changes, and owner_of(), check_write and resolve_path are untouched. Each patched `@@` line range starts at the position its context requires in the current file. The patch has no mode lines, so the executable bit should be unaffected. The case syntax reads as valid. bash -n has not run.

5. Fixtures. Grep confirmed all 13 added rows are tab-separated in the expected column layout. In the eight-column rows, the reason lands in column 8 after `-` in columns 5 to 7. Traced by reading through test-guard.sh and the guard. This is NOT an executed regression.
| Row (agent, target) | Canonical rel | Trace | Expected |
|---|---|---|---|
| dependency-updater, @project/versions.properties | same | new owns arm | allow |
| dependency-updater, @project/sub/../versions.properties | project/versions.properties, from realpath -m | new owns arm | allow |
| dependency-updater, @project/plugins.sbt | same | owner_of gives build-engineer | block, reason matches |
| dependency-updater, @project/build.properties | same | same | block, reason matches |
| dependency-updater, @build.sbt | same | same | block, reason matches |
| dependency-updater, @.scalafmt.conf | same | same | block, reason matches |
| dependency-updater, @project/versions.properties.bak | same | exact match fails, then project/* | block, reason matches |
| dependency-updater, @project/sub/versions.properties | same | same | block, reason matches |
| dependency-updater, @project/Versions.properties | same | case-sensitive match fails | block, reason matches |
| dependency-updater, @project/sub/../plugins.sbt | project/plugins.sbt | owner_of gives build-engineer | block, reason matches |
| build-engineer, @project/versions.properties | same | project/* | allow |
| domain-engineer, spark-engineer, @project/versions.properties | same | owner_of stops at build-engineer | block, reason matches |
| build-engineer, domain-engineer, spark-engineer, @.variants/core212/X.scala | same | no owner; prints "nobody yet; the orchestrator..." | block, substring matches |

Further fixture checks:
- is_secret_path does not match any of these paths, including `.properties` and `.scalafmt.conf`.
- No block text contains "caller identity", so the identity tripwire stays quiet.
- Each row runs from the root, / and /tmp. All paths are absolute, so the decision is the same from each.
- By reading, the two allow rows for dependency-updater should fail on the unpatched guard. The negative rows should catch a guard widened to project/*, a suffix wildcard, or a case-insensitive match.
- No existing row conflicts. Row 179, project/Versions.scala, stays blocked.

6. Enforcement limits. The "Ledger writes" row is accurate. owner_of() does stop at build-engineer, which precedes dependency-updater in AGENTS. The row says path matching cannot separate structure from value edits or Edit from Write, and that the guard does not check mirrors. No patched text claims that path matching controls edit content. "Edit, never Write" is presented as a role law only.

7. No widening.
- Hunks in the role files start below the frontmatter, so `tools` is unchanged.
- Identity handling, operator forms, check_mcp and settings.json are untouched, as are verify-tests-ran.sh and .mcp.json.
- The MCP table is unchanged.

8. No application logic. The patch contains only constitutional text, one guard line and fixtures. Glob found no build.sbt, project/**, modules/** or tests/** in the repository. Grep of the patch found no EMR version, Java version, or concrete Scala patch version. EMR appears only in the unchanged project sentence. The sentence "These sbt commands do not exist until the Phase 2 build is ratified." is outside every hunk and remains.

## Checks remaining after application

- `.claude/hooks/test-guard.sh`: expect 0 mismatches, and confirm the 13 new rows are counted.
- `.claude/hooks/validate-agent-files.sh`.
- `bash -n` and the executable-bit check on guard-dangerous.sh.
- factory-engineer's collision, orphan and one-writer audits, and its diff report.
- Human ratification, then a session restart.
- sbt gates only after the Phase 2 build exists.
- I could not recompute SHA-256. The hash is as the orchestrator supplied it.

ASSUMPTIONS:
- `git apply --check` exit 0 and the numstat are taken from the work order as observed output. I did not reproduce them.
- The pre-patch files I read match base 29475fa, as the work order states.

RISKS / Remaining limits (not defects in this patch):
- dependency-updater can still write mirrors and build files through Bash. The existing "Agent write paths" row states this limit. The fixtures cover Edit only, and Write takes the same branch with no stored row.
- The main session is not fenced on .variants/**, because owner checks apply only to subagents. "No agent edits it by hand" is therefore a rule, not an enforced control, for the orchestrator. Generated output is also unprotected from Bash writes.
- A block on .variants/** prints "nobody yet... ownership gap", although the docs now settle its status. The fixture pins that text. Changing it would exceed the requested guard scope.
- verify-tests-ran.sh treats project/* as relevant but not .scalafmt.conf, so a mirror edit to .scalafmt.conf alone does not trigger the freshness check. This is existing behavior. Stop-hook timing in the mirror hand-off is best effort: dependency-updater may stop at BLOCKED-ON with a stale marker, and the loop guard then lets the second stop through.
- The "same work order" wording spans two agents. In practice the orchestrator must carry it across a BLOCKED-ON return, because subagents do not invoke each other.
- The shared root modules/core/src/{main,test}/scala has no named dialect in the three-dialect law. build-engineer must choose one that does not rewrite 2.12-compatible source into Scala 3 syntax. Check this in Phase 2 review.
- A Java image pin in docker/** is not a listed mirror. Phase 2 review should confirm it lives in the ledger or is raised as a third mirror through a constitutional diff.
- The CLAUDE.md `sparkAnalytics` rule is repeated in spark-engineer.md, despite factory-engineer's "do not duplicate" guidance. The two copies agree today. I did not report this as a finding.

MANUAL ACTION REQUIRED: The human decides whether to fold F1 in, then decides on ratification. After any edit to the patch, the hash changes and this review no longer covers the new text.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: Human decision on F1 and ratification, then the post-application checks above run by the orchestrator or factory-engineer, then session restart before Phase 2.

Files reviewed:
/tmp/claude-1000/-home-namkhanh-ScholarChain/e1576ffc-73c2-49fd-8276-4b514b1134e7/scratchpad/phase2-constitutional-v2.patch
/home/namkhanh/ScholarChain/.claude/agents/build-engineer.md
/home/namkhanh/ScholarChain/.claude/hooks/guard-dangerous.sh
/home/namkhanh/ScholarChain/.claude/hooks/test-guard.sh
/home/namkhanh/ScholarChain/.claude/hooks/fixtures/guard-cases.tsv
