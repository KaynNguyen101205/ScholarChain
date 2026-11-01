# Human decisions recorded in Repair 02

These come from the human order in `00-human-work-order.txt`. This file records them
and adds no authority. No constitutional file or hook was changed.

| Item | Decision |
|---|---|
| N3, unmanaged jar under a project's own output path | Acknowledged and deferred for Phase 2, unless the reviewer establishes a concrete supported-path regression |
| N4, `META-INF/services` catches nested paths | Same |
| N5, notice renames apply at any depth | Same |
| `sparkAnalytics` Hadoop client | Keep the current Spark-provided Hadoop client dependency (upstream 3.3.4 through Spark). The target publishes Hadoop 3.4.2-amzn-2, so this stays a known gap to check at the EMR gate |
| Outside-project writes | Keep the existing restriction. Scratchpad permissions stay as they are |
| Temporary work | Use only owner-permitted locations for authored temporary work |
| `docs/incidents/` placeholder (F8) | Deferred |
| Formatter warning delivery (N8) | Recorded as a limitation. The hook is unchanged |

## Prerequisite before EMR pipeline execution

A runtime jar inventory is required before any future EMR pipeline execution. It
should show which Spark, Hadoop, Netty, and ZooKeeper jars the `emr-7.14.0` runtime
really provides. That answers the unknowns in
`reports/dependencies/phase-2b-repair-01-review.md`.

This is a recorded prerequisite only. No cluster was created or accessed, no AWS
account was used, and this record authorizes neither. Cluster access stays subject to
the human gates in `docs/agents.md`.

## Formatter warning-delivery limitation

When `format-scala.sh` meets a syntax error, it leaves the file unchanged, prints a
warning to stderr, and exits 0. The writing agent did not see that warning in the live
test. The warning and exit status were observed only in a direct replay of the
unmodified hook. `sbt check` remains the enforcement for formatting.
