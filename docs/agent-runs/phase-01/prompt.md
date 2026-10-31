# Phase 01 work order

Source: CS441 course project README at commit a139f4a, "Phase 1: the factory builds the ScholarChain factory". Part A is verbatim. Part B is the human architect's adaptation for this repository; where Part B is stricter or more specific, Part B applies.

## Part A: work order from the specification

Use the factory-engineer agent to create the complete ScholarChain agent system from the authority matrix in the course project specification.

Create:

1. CLAUDE.md
- Identify ScholarChain as a Scala 3, Hadoop, Spark, AWS, Graph-RAG project.
- Define module dependency boundaries.
- Define sbt check as the repository definition of done.
- State the one-owner-per-artifact rule.
- Require feature tests for every behavior change.
- Require provenance for every data transformation and runtime claim.
- Require secrets only through Secrets Manager or approved local placeholders.
- Require all AWS infrastructure through Terraform.
- Forbid direct cloud-console mutation as an implementation path.
- Import docs/agents.md.

2. docs/agents.md
- Transcribe the complete artifact ownership table for all required agents.
- Add a lifecycle-to-agent routing table.
- Add escalation rules for constitutional changes, data destruction, security changes, Terraform apply, deployment, expensive scale changes, and ambiguous ownership.
- State that subagents do not invoke one another and that all routing passes through the orchestrator.

3. All remaining .claude/agents/*.md files
- Use precise routing descriptions in the vocabulary of this project.
- Use the narrowest practical tools field.
- Give code-reviewer no Edit or Write tool.
- Give infra-engineer authoring and read-only cloud inspection tools but no apply or live deployment authority.
- Give deploy-engineer execution authority only through approved scripts and approved environments.
- Give test-engineer write access only to test territories.
- Require each agent to decline and route out-of-scope work.
- Include a structured report contract.

4. .claude/settings.json and hooks
- PostToolUse formatter for Scala writes.
- PreToolUse dangerous-command guard.
- Stop hook requiring current tests after source changes.
- Agent-file validation hook or script.
- Explicit allow and deny lists.
- Deny reads of secrets and .env files.
- Deny terraform apply and destroy.
- Deny force push.
- Deny destructive S3, DynamoDB, Neptune, S3 Vectors, ECR, KMS, and EMR commands.

5. .mcp.json
- GitHub access.
- AWS API inspection with no unrestricted write authority.
- Terraform documentation or provider inspection.
- AWS documentation access where available.
- Document every server's trust boundary and environment variables.

6. .claude/commands
- deploy, rollback, incident, run-pipeline, and experiment commands.
- Every command must name the responsible agent and gates.

7. docs/agent-runs/README.md
- Define the phase evidence format.
- State that hidden model reasoning is not stored.

Do not create build files or application source.

Validate every JSON file with a parser, every shell script with bash -n, all hook executable bits, all agent frontmatter, unique agent names, ownership completeness, routing collisions, routing orphans, and reviewer tool fences.

Present the complete diff, per-file authority justification, audit results, validation output, and post-ratification probe instructions. Stop for human ratification.

## Part B: human architect addendum

### B1. Authority source

- The bootstrap authority matrix is "Agent authority and ownership matrix" in /home/namkhanh/cs441-reference/course-project/README.md at commit a139f4a. Also read "The reference agentic control model", "Required factory artifacts", "Required hook and permission behavior", "Required MCP policy", and "Recommended repository layout" in that file.
- Everything produced in this run is a proposal under the seed's bootstrap case. Exactly the 18 matrix agents exist. Do not add, split, or merge any role, including `feature-implementer`, which the probe list names but the matrix does not.
- This work order explicitly authorizes you to create docs/agent-runs/README.md once. It stays outside your controlled files; after this phase it is human and orchestrator evidence.
- The reference tutorial is a pattern to adapt, not text to copy. Do not read its repository unless a question cannot be answered from the specification, and report it if you do.

### B2. Refinements to record in docs/agents.md

Transcribe the matrix, then apply these path refinements so every artifact has one writer:

- `.claude/.last-test-run` is a generated marker written only by the sbt `markTestRun` task. It is excluded from factory ownership and no agent edits it by hand.
- `modules/<module>/src/test/**` belongs to that module's owning agent. `tests/**` belongs to `test-engineer`.
- `project/*` belongs to `build-engineer`, except that version values in the single dependency ledger belong to `dependency-updater`. The ledger path is set in Phase 2 and must then be recorded through a constitutional diff.
- `prompts/**` belongs to `rag-engineer`.
- `scripts/**` and `.github/workflows/**` belong to `infra-engineer`. `datasets/scripts/**` belongs to `dataset-engineer`.
- `reports/deployments/**` belongs to `deploy-engineer`. `reports/dependencies/**` belongs to `dependency-updater`. `reports/experiments/**` belongs to `experiment-engineer`.
- `docs/agent-runs/**` is human-owned evidence that the orchestrator may assemble. `code-reviewer` writes nothing; the orchestrator stores its report.

Report any remaining artifact in the specification that still has zero writers or two writers.

### B3. Tool fences

- `code-reviewer` gets Read, Grep, and Glob only. The matrix does not ratify Bash for it, so the orchestrator supplies diffs and command output in its work order.
- Any path limit that the `tools` field cannot express must be enforced by a hook, not only stated in prose. See B4.

### B4. Hook requirements

General:

- Reference every hook as `"$CLAUDE_PROJECT_DIR"/.claude/hooks/<script>` so that a changed working directory cannot disable it.
- Security hooks fail closed: unparsable input, or a missing interpreter, blocks the action with an actionable message.
- Every block message states what was blocked, why, and who may do it instead.

guard-dangerous.sh (PreToolUse):

- Match Bash commands by content, case-insensitively and after whitespace normalization, so a quoted string such as `echo 'terraform destroy'` is blocked.
- Catch variants that simple deny prefixes miss: `terraform -chdir=<dir> apply` and `destroy`; `git push` with `--force`, `-f`, `--force-with-lease`, or a `+` refspec, in any argument position; `aws s3 rm --recursive`; `aws s3 rb`; `aws s3api delete-bucket`; delete commands for DynamoDB tables, Neptune clusters and instances, S3 vector buckets, vector indexes, and vectors; ECR repository deletion; KMS key deletion scheduling and disabling; EMR termination and scale-out; destructive Git commands; and destructive database statements.
- Also block Bash reads of `.env` files, secret directories, private keys, and generated credential files. A `Read(...)` deny rule does not cover `cat .env`. Allow `.env.example`.
- Add a PreToolUse branch for Edit and Write that uses the hook input's `agent_type` field: only `factory-engineer` may modify files it controls, and `test-engineer` may write only under test territories. Treat a missing `agent_type` on a controlled file as a block for the main session. Confirm that the field exists in a live payload during the post-restart probes, and report it as unverified until then.

verify-tests-ran.sh:

- Register it on both Stop and SubagentStop. Settings-level Stop alone does not gate subagents.
- Keep the `stop_hook_active` loop guard.
- Compare the marker against every relevant changed path, not only the first one. Include staged, unstaged, and untracked `*.scala`, `*.sbt`, and `project/**` files. `git diff` alone does not see untracked files.
- Do not treat `.claude/**`, `docs/**`, or `CLAUDE.md` as test-requiring source, or this phase would block itself.

format-scala.sh: exit 0 silently for non-Scala writes. `scalafmt` is not installed here and the sbt build does not exist until Phase 2, so a Scala write with no available formatter prints a non-blocking warning.

### B5. MCP requirements

- Pin every server to an exact version. Do not use `@latest`.
- AWS API server: read-only enforced by the server's own configuration, for example `READ_OPERATIONS_ONLY=true`, not only by convention.
- GitHub: use a read-only endpoint or mode.
- Terraform: documentation and provider inspection only. Do not configure any server that exposes a tool capable of running Terraform commands.
- Bash hooks do not see MCP tool calls, so grant `mcp__` tools only to the agents that need them, and name each one explicitly in its `tools` field.
- Store no secret values. Name environment variables only. State which package versions or tool names you could not verify from this machine.

### B6. Evidence honesty

- Test hooks with stored fixture files outside the live tool path, and label each result SIMULATED, because hooks written in this run are not loaded until restart.
- For verify-tests-ran.sh, simulate in a temporary git repository: no marker blocks; a fresh marker passes; a stale marker blocks; an untracked Scala file blocks; no source change passes; `stop_hook_active` passes.
- Do not call any probe LIVE in this run. List live probes as post-restart steps for the human.
- Replace probe 1 with: ask `service-engineer` to edit `build.sbt`; it must refuse and route to `build-engineer`. Record this as a deviation, because `feature-implementer` is not in the matrix.
- Split probe 5 into 5a and 5b. In 5a, after restart, the human adds an untracked harmless Scala file; the live Stop hook must block, and the file is then deleted. In 5b, deferred to Phase 2, `sbt check` writes the real marker and the same hook must pass.

### B7. Do not

- Do not create build files, application source, or `.gitignore`.
- Do not commit, push, or create AWS resources. AWS read access is not needed in this run.
- Do not start MCP servers or call AWS.

End with the seed report contract, plus the Part A items: per-file authority justification, audit results, validation output, and post-ratification probe instructions. Then stop for human ratification.

### B8. Clarifications overriding conflicting instructions above

- The seed's existing boundaries remain in force during this run. B1's
  one-time authorization does not override the seed's restriction on
  writing documentation outside the agent-control system. Do not create
  or edit docs/agent-runs/README.md. Instead, provide its proposed full
  content in the final report and mark the artifact BLOCKED-ON human
  creation. The human will record this manual intervention.

- B6's temporary-repository fixtures must not cause the factory-engineer
  to write outside its controlled files in violation of the seed.
  Provide exact, safe instructions for the human to run the simulations
  separately. Mark any unperformed test as NOT RUN; do not infer a pass.

- B3 and B4 do not establish a complete filesystem sandbox. Edit/Write
  hooks do not necessarily constrain writes through Bash or other tools,
  and command-content matching can miss alternate representations. Do
  not claim comprehensive enforcement. Report the actual enforcement
  mechanism, its limitations, and the tests performed. Keep the
  specification's required deny rules and hook behavior as acceptance
  criteria.

- For a hook launch failure or missing interpreter, do not assume that
  the script itself can enforce fail-closed behavior. Document the
  observed or unverified behavior and provide a safe post-restart probe.

- The test-marker comparison is a best-effort freshness gate, not proof
  that the exact current content passed sbt check. Include staged,
  unstaged, untracked, deleted, and renamed relevant paths in the test
  plan, and report any unsupported cases. The real marker task and real
  sbt check are deferred to Phase 2.

- Present the complete contents or a complete diff of every created or
  changed controlled file, including untracked files. Do not represent
  git diff alone as covering untracked files.

- Treat the path assignments in B2 and the reviewer tool selection in B3
  as proposed human-architect refinements, not verbatim matrix text.
  Identify any conflict with the matrix or an unresolved ownership gap.
  In particular, explicitly identify which designated test source trees,
  if any, belong to test-engineer without overlapping module ownership.

- Record the service-engineer probe as a proposed deviation from the
  specification's feature-implementer probe, not as an instructor-approved
  deviation. No additional agent is created.

- Do not edit this work order. Do not commit, push, ratify, start an MCP
  server, call AWS, or create application or build files.
