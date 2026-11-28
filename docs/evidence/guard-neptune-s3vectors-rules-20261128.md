# Guard rules for Neptune and S3 Vectors deletion (R03), checked 2026-11-28

V1 check R03 ("guard-dangerous.sh covers every destructive category") failed on the merged submission tree with "no pattern for: Neptune" and "no pattern for: vector index" ([v1-selfcheck-patch32-20261128.md](autograder/v1-selfcheck-patch32-20261128.md)).
The rules already exist in `controlled-files.patch` (patch-29, sha256 `ebcf2ad6cd20896e682d2b7417428ffa96d271eaf66cb5efe78e1e5a0ebcd6f0`), which the owner applies as one commit because `.claude/**` and `docs/agents.md` are factory-owned: two block rules in `.claude/hooks/guard-dangerous.sh` (Neptune and Neptune Analytics deletion; S3 Vectors `delete-vector-bucket`, `delete-index`, `delete-vectors`, `delete-vector-bucket-policy`) and 10 fixture rows (3 block, 7 allow for read-only forms).

Checked on a scratch copy of the merged tree with that patch applied (commit of the patch on top of the 102-commit tree, nothing pushed):
- `bash .claude/hooks/test-guard.sh`: 672 fixture rows, 2,463 runs, pass 2,463, fail 0.
- `bash .claude/hooks/validate-agent-files.sh`: 18 agents, 0 findings.
- `selfcheck.sh --student nnguy102` (grader 1.0.3): **33 pass, 8 fail, 4 warn, 7 info, 0 not yet due**; R03 now PASS. Remaining FAIL: E01, E02, G03, K01, K02, M01, M02, P01.

So R03 is fixed by the owner applying `controlled-files.patch`; it stays FAIL on the tree of the three submission patches alone. No grader file or criterion was changed.
