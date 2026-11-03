# Human cleanup proposal

**Proposal only. No agent ran it, and nothing was deleted.** It replaces the recursive commands in the orchestrator's 4B1 final report, which are withdrawn.

Script: `03a-proposed-human-cleanup.sh`, 140 `rmdir` lines and 1 single-file `rm`. An allowlist check found no other command form. Only `sh -n` was run on it.

## What it does

1. Removes the 139 attributed directories one at a time, deepest first: 68 `.staging`, 68 `namkhanh<id>`, then `staging`, `mapred`, `hadoop`.
2. Confirms the `.pyc` is a regular file with the recorded SHA-256, removes that one file, then removes the empty `__pycache__`.

## Safety properties

- `rmdir` refuses a nonempty directory and refuses a symbolic link.
- `set -eu` stops at the first failure. A file that appeared since this inventory stops the script and leaves it in place.
- There is no recursive form and no glob. Every path is literal.
- `/tmp/hadoop` is removed only if it has become empty, so any content that this inventory did not attribute survives.

## Before running

1. Read `02-incident-inventory.md`.
2. Compare the current state with `02a-tmp-hadoop-current-listing.txt`.
3. Stop if anything differs, and review the difference first.

Run it from your own terminal, not through an agent. A partial run is safe to inspect, but rerunning it will stop at the first path already removed.

## Not included

`~/.java/.userPrefs` and the mutation scratch copy.

## After running

This cleanup changes residue only. It does not change any test, prove containment, or justify rerunning a gate on its own. See the limitation in `02-incident-inventory.md`.
