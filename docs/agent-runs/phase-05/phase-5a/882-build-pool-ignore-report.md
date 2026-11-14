# Record 882: build-engineer 5A-BUILD-876 (order 880), COMPLETE: narrow `pool/` ignore rule

This record was stored by the orchestrator, which re-ran `git diff --stat -- .gitignore` itself.

**Change.** `.gitignore` gains one anchored rule and a comment citing records 751 N-5 and 876:

```
/docs/agent-runs/phase-05/phase-5a/pool/
```

The rule is placed before the final `!docs/**/*.md` un-ignore. That un-ignore cannot re-include anything inside an ignored directory, as the checks on `pool/z.md` and `pool/sub/y.md` confirm.

**Checks run by the owner.** `git check-ignore -v --no-index` gave these results:

| Paths checked | Result |
|---|---|
| Paths inside pool/ | Ignored |
| `876-…md`, `05-pool-…md` | Not ignored |
| `pool-summary.json`, `pool.json`, `pool2/`, `phase-05/pool/`, `phase-5b/pool/`, `x/docs/…/pool/` | Not ignored |

`git status` now lists nothing under pool/: 158 entries that were untracked are now ignored. pool/ had no tracked files before the change, and no file under pool/ was opened.

No sbt was run; the final gate covers this change. Nothing was committed.
