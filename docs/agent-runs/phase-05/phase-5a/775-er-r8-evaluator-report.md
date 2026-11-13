# Record 775: entity-resolution-engineer 5A-ER-EVAL-R8 (order 771): parts A and C COMPLETE; part B BLOCKED-ON domain-engineer

Stored by the orchestrator. The report is condensed here; the diff is `775-er-r8-evaluator.diff`. Synthetic inputs only, no label read, nothing committed.

## Part A: the issued-manifest reader

- **What changed.** `IssuedPackageManifest.TopKeys` now has 17 members, adding `toolSha256`, `membershipSha256` and `keyMembershipSha256`. A new `digestProblems` check runs in `fromJson`.
- **Membership digest.** `membershipSha256` must equal the SHA-256 of the sorted candidate IDs, each followed by LF.
- **Key-line digest.** `keyMembershipSha256` must equal the SHA-256 of the sorted `join(U+001F, K)` + LF lines, with positions written as canonical decimals.
- **Tool digest.** `toolSha256` is checked for form only. Each digest may be plain hex or `sha256:`-prefixed.
- **Still refused:** an 18th unknown member, a wrong digest, and a malformed digest.
- **The old 14-member shape is now refused.** Its digests cannot be checked, and the b2 builder never wrote it. This is an owner choice, listed for the human.
- **Synthetic regression tests:** `Order771Spec.scala`, 10 tests. Their expected digests were computed independently with Python `hashlib`. `SyntheticTree` now writes the 17-member shape.

## Part C: revision marker and the post-hoc proposal

- `EvaluationCli.ToolRevision = "er-evaluation-tool-r8"`. It appears in `help`, in the markdown Provenance section and as JSON `toolRevision`.
- The proposed post-hoc supplement is given in the return record of order 768.

## Part B: ablations, blocked

- **Root cause.** `Sensitivity` predates the core scorer and never called it.
- **The blocker.** In the core scorer:
  - `T_A`, `T_L`, `T_R` and `G_S` are fixed constants;
  - `GroupResult.supports` hard-codes `named && sum >= G_S`;
  - `tier3`, `evaluate` and `sameWork` are `private[matching]`;
  - the public `decide` applies the frozen guards only.

  So an ablation would require reimplementing scoring in this module, which the order forbids.
- **API requested from domain-engineer:**
  - `GuardVariant` and `VariantEvaluation`;
  - `MatchScoringV1.evaluateUnderVariant(kind, features, variant)`, additive, for both variants.

  With `GuardVariant.Frozen` it must reproduce `decide`'s tier, rule and pre-band outcome. No configuration reads it, and J10 never calls it.
- **Until then.** The report states "not computed" with the accurate reason (`Sensitivity.AblationNotComputed`).

## Gates (owner)

- `entityResolution/test`: **145 tests passed**, 0 failed, after `scalafmtAll`.
- `entityResolution/assembly`: exit 0. New target jar `ee549121e1189bb069f0cd88c177f35e4ba0999064de8527b837533ea81c2d57`.
- The frozen jar copy in `scholarchain-er-inputs-e1-2ccedbb5/` is untouched: its stat (size, mtime, inode) is unchanged.
- The main tree no longer binds freeze 2ccedbb5 for Join, Report, Runner, Sensitivity and SyntheticTree, as expected. Reproduction uses the C4 worktree and the jar copy.

## Orchestrator hashes

| File | SHA-256 |
|---|---|
| Join | `ba8168f4…` |
| Report | `86927f53…` |
| Runner | `3288f0d7…` |
| Sensitivity | `97039500…` |
| SyntheticTree | `6ce54480…` |
| Order771Spec | `20c39c4d…` |
