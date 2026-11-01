# False stale-marker block after the `.gitignore` edit

Observed in the main session during Repair 02. The Stop hook reported:
`1 changed path(s) are newer than .claude/.last-test-run: build.sbt`.

This meets the human condition for investigation: a stale block on unchanged source
after a successful check.

| Item | mtime | Newer than marker |
|---|---|---|
| `.claude/.last-test-run` | 2026-11-01 00:17:06.201496465 -0500 | n/a |
| `build.sbt` | 2026-10-31 23:52:47.817986437 -0500 | No, `-nt` exit 1 |
| Repository root directory | 2026-11-01 01:27:25.614029725 -0600 | Yes, `-nt` exit 0 |
| `.gitignore` | 2026-11-01 01:27:25.610242124 -0600 | Yes, but not a hook-relevant path |

`build.sbt` SHA-256 is `6056f0f6678427fc...`, equal to Repair 01.

Cause, now verified: `.claude/hooks/verify-tests-ran.sh:67` also tests the changed
file's parent directory. Editing `.gitignore` updated the root directory mtime, and
`build.sbt` is an untracked hook-relevant file in that directory. The hook is designed
this way so that deletions and moves are caught, and its documented limits describe it
as best effort.

No action taken. The hook is unchanged, the marker was not touched, and `check` was not
run, because the human order rules out sbt for an ignore-rule-only change. The block
persists until a real `check` runs. The hook's loop guard lets a second stop through.

Any change to this behavior belongs to `factory-engineer` and needs human ratification.
