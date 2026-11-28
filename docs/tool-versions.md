# Tool and version record

Standalone record for deliverable D02 (the same facts as the README section "Tool and version record", plus the ledger). Values are
what was read on the author's machine on 2026-11-28 by running the commands, or what the files declare. A value read at a later time does
not prove what an earlier phase used; phases 0 to 14 were run over several weeks and only one Claude Code probe (2.1.316) was recorded at the time.

## Declared by the repository

| Item | Where | Value |
|---|---|---|
| Java | `project/versions.properties` | 17 (sbt must be started with a JDK 17 home; the shell default is 21) |
| sbt | `project/versions.properties`, mirrored in `project/build.properties` | 1.13.1 |
| Scala | `project/versions.properties` | 3.3.9 (application modules); 2.12.18 (`sparkAnalytics`, `core212`) |
| scalafmt | `project/versions.properties`, mirrored in `.scalafmt.conf` | 3.11.5 |
| Hadoop / Spark | `project/versions.properties` | 3.4.2 / 3.5.8 |
| scalatest, upickle, typesafe config | `project/versions.properties` | 3.2.20, 4.4.1, 1.4.9 |
| sbt plugins | `project/versions.properties` | assembly 2.5.0, native-packager 1.13.0, scalafmt 2.6.2 |
| Container base image | `project/versions.properties` | `eclipse-temurin:17.0.20.1_1-jre@sha256:d5626b69...` |
| MCP servers | `.mcp.json` and `docs/agents.md` | four, digest or version pinned, all disabled in `.claude/settings.json` |
| EMR release used in the demos | `infra/emr-b2/demo-h2s` | 7.14.0 (Hadoop 3.4.2, Spark 3.5.8) |

## Observed on the author's machine (2026-11-28)

| Tool | Command | Output |
|---|---|---|
| Claude Code | `claude --version` | `2.1.332 (Claude Code)` |
| Orchestrator model | session header | `claude-sonnet-5-5`; no agent file pins a model, so subagents used the session's model |
| AWS CLI | `aws --version` | `aws-cli/2.39.2 Python/3.14.8 Linux/6.18.33.2-microsoft-standard-WSL2` |
| Terraform | `terraform version` | `Terraform v1.11.1 on linux_amd64` (AWS provider pinned by each root's `.terraform.lock.hcl`) |
| Default JDK | `java -version` | `openjdk version "21.0.13.1"` (the build uses JDK 17.0.21.1, as the `sbt check` log shows) |
| Python | `python3 --version` | `Python 3.12.3` |

## Invoking an agent

Each of the 18 files in `.claude/agents/` is invoked from a Claude Code session started in the repository root with its name, for example
`Use the build-engineer agent to ...`. The README "Agent catalog" gives one example request, the tool fence and the verification command for
each. The catalog is a proposal that was never ratified as a separate document; the ratified files are `CLAUDE.md`, `docs/agents.md` and the agent files.
