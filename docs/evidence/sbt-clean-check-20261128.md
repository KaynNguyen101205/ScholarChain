# Full build check on the merged final tree (2026-11-28)

| Item | Value |
|---|---|
| Tree checked | file 1 (77 commits, masked account) + file 2 (1 commit) + file 3 (3 commits) applied with `git am --3way --keep-cr` on GitHub `main` `82cb150e` = 81 commits |
| Commit / git tree | `d98aa1f7067a178d917ccd26483c58ff4378e5d5` / `540a7f752449aa1e3fea49ed3398a25d8c028519` (hashes of the checked scratch clone; the owner's push gets different commit ids if `git am` re-creates commits, the tree object is what matters) |
| Command | `sbt -J-Xmx6g -J-Xss4M clean check` (JDK 17.0.21.1), machine otherwise idle |
| Started / total | 2026-11-28 07:03:55Z / 3233 s (53:53) |
| Exit | **0** (`CHECK-EXIT=0` written by the wrapper after sbt returned) |
| Log | `docs/evidence/sbt-clean-check-20261128.log.gz` (gzip of the full 1,559,517-byte log; sha256 of the uncompressed log `469ff65f8d6dde52d57a18a345b72e920c73b954be795eff7c82651b917fa1cc`) |

`markTestRun` lines of that log: contractTests 2222, core 2813, core212 2813, entityResolution 160, hadoop 2439, rag 879, services 160, sparkAnalytics 574, storage 735 tests, all Passed.

Limits. The check covers commits up to that tree. Later commits that only change documents, evidence or the release manifest were not re-checked (a documentation change does not change what `sbt` compiles or tests; the tree hash above is the checked one and the final tree differs from it only by files named in the final patch notes). A change to any `*.scala`, `*.sbt` or `project/` file after this point needs a new run. An earlier run of this same tree family had failed once on a timing-sensitive hadoop test under machine load (see `docs/d01-d20-status.md`); this run passed with the machine idle, and the earlier failure is not hidden.
