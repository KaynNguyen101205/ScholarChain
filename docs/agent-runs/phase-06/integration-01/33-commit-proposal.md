# Record 33: local commit proposal, G1 adapter and DBLP mapping projection (orchestrator)

**Authority:** record 32, the owner's acceptance. That acceptance authorizes **preparing** this proposal only. Nothing is staged or committed until the owner approves this concrete proposal. No push.

## Parent and scope

| Item | Value |
|---|---|
| Parent | `4519e2103c04c09c2bab0478020fadfc0e095679` (HEAD of `phase-06-integration-local`; a merge of `2304221` and `49a5297`) |
| Index at proposal time | Empty |
| Total paths | **122** |
| A. Source | 17 paths: 10 modified, 7 added. The accepted snapshot of record 27. |
| B. Supporting evidence | 105 paths, all added, all under `docs/agent-runs/phase-06/integration-01/`: the 102 files pinned by record 31, record 31 itself, record 32, and this record 33. |
| Excluded | Everything else. In particular: all `target/` output (J09 exports, probe outputs, agent target reports and logs; all git-ignored); `.claude/.last-test-run`; any file outside these two lists. No historical record outside `integration-01/` is modified. |

The proposed commit therefore contains the whole uncommitted G1-plus-projection source delta against the parent; record 27 matches `git status` exactly. It also contains the evidence trail of integration-01 records 00–33. Preserved records stay byte-identical, including record 13, the record-17 tar and record 16.

## Proposed commit message

```
phase-06 spark-engineer: G1 ResolutionMappingSource and DBLP mapping projection (local)

Adds the G1 adapter over the Phase 5 ResolutionReader, bound to the J11
completion's DBLP_EXTRACT upstream, and the owner-ordered reader-first DBLP
projection dblp-source-projection-v0 (SourceRef-typed source, OpenAlex rows
excluded by declared source, nine fail-closed error categories, J11 researcher
IDs kept, null resolution -> UNCOVERED). Records it in the Spark-local DRAFT
manifest collab-graph-run-manifest-v2 (v0/v1 unchanged). Fixes the merge's
Phase 5 F-17 failure (second literal of the accepted policy digest).

Owner acceptance: docs/agent-runs/phase-06/integration-01/32 (LOCAL only).
Source snapshot 27-final-files.sha256 db0dbad2...4b9d; sbt check EXIT 0 (log 28).
Open: P-L1, P-N1/P-N2, CR-6 F1-F7, input-binding limits, no
entity-resolution-engineer review; G3, G4, graph production, R4 and per-edge
evidence verification pending. Manifest v2 is a local draft.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>

## A. Source paths (17; owner and pin from record 27)

| Status vs parent | Path | Owner | SHA-256 (record 27) |
|---|---|---|---|
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala` | spark-engineer | `93d0848f543834bf5999f3795af18f8cb7f39534b222cd363a1982191e32a57b` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala` | spark-engineer | `4c272bc3b461f86912f5fe6dc8fc34050ac8b077ed8cf0009f72ad84ba748366` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala` | spark-engineer | `19dd64c81395d1fb85fecf31704ab6c7b7b5ec1cb7a12c329b42788a00802b57` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala` | spark-engineer | `cbe938040e22a104bad33754f2f7c97dc5a25ce44d6d693e53aa874515851335` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala` | spark-engineer | `5fab9b1708fd07c52b9c8dab4dd0be2a6c35d032fe076846a3dac20d4df12aa1` |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingProjection.scala` | spark-engineer | `311be91081ce72700a02b11c49583ced91a6f07a70b9d9ac727c39a1afe8adce` |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala` | spark-engineer | `1c2040731329a397cea207e3ff1302f0b5710911f6b58eafa9de30026e252a7e` |
| M | `modules/spark/src/test/scala/scholarchain/spark/ResolutionRunFixture.scala` | spark-engineer | `8b52e4a119d6ecb8c08b7f734d462dc701f62ad1b09cc886f9cb343847bc0ccc` |
| M | `modules/spark/src/test/scala/scholarchain/spark/collab/CollabGraphJobSpec.scala` | spark-engineer | `c616b8c6c41f2a47490d99a3557adbe986f6c84dc84635c6b87854277ef88110` |
| M | `modules/spark/src/test/scala/scholarchain/spark/collab/MappingContentSpec.scala` | spark-engineer | `f3b75dad66a056519ed3c090ae0f96f6c481c36584e55f1b95d441f889089904` |
| M | `modules/spark/src/test/scala/scholarchain/spark/collab/RealInputGateSpec.scala` | spark-engineer | `0a5185f211fe65df298b101c28946b3ff0fa0f8a8f69bf673994c20137a041c4` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingCohortProbe.scala` | spark-engineer | `7ad3befee849b74a82d1fd91e285d125347e10a98bd72aba014d67acc38179df` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingProjectionSpec.scala` | spark-engineer | `3a9d17d0014119218e29d9d6fa1616a2b8744b83c28bc43986b673c4e967d397` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingSourceSpec.scala` | spark-engineer | `b81d7e8eb91414ac34a55c53b09c9b0ccdb31aedcc764c363e7fe367f108f219` |
| M | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1MappingContentSpec.scala` | test-engineer | `fd660e9a1eaf83ac6a0e714ec758f164c256ff5ab22e71d3fb002622fc1532b9` |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeG1ResolutionMappingSpec.scala` | test-engineer | `2361a7815b98789da277512af27736c011f2fa190f5a3bd1d605a769377725be` |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeProjResolutionMappingProjectionSpec.scala` | test-engineer | `4204dd513629dcfd3fdb7ab3a84de63a7f984ebf6e15c1386e7c6e89abf59ef5` |

## B. Supporting evidence paths (105, all added; orchestrator-assembled human-owned evidence under docs/agent-runs)

Pinned by record 31 (102 entries; listed by `find | sort`):

```
docs/agent-runs/phase-06/integration-01/00-order.txt
docs/agent-runs/phase-06/integration-01/01-checkpoint.md
docs/agent-runs/phase-06/integration-01/02-he-j09-order.txt
docs/agent-runs/phase-06/integration-01/03-sp-g1-order.txt
docs/agent-runs/phase-06/integration-01/04-he-j09-report.md
docs/agent-runs/phase-06/integration-01/05-sp-g1-report.md
docs/agent-runs/phase-06/integration-01/06-te-g1-order.txt
docs/agent-runs/phase-06/integration-01/07-g1-delta-files.sha256
docs/agent-runs/phase-06/integration-01/07-g1-delta.diff
docs/agent-runs/phase-06/integration-01/08-cr-g1-order.md
docs/agent-runs/phase-06/integration-01/09-cr-g1-report.md
docs/agent-runs/phase-06/integration-01/10-te-g1-report.md
docs/agent-runs/phase-06/integration-01/11-sp-g1-repair-order.txt
docs/agent-runs/phase-06/integration-01/12-sp-g1-repair-report.md
docs/agent-runs/phase-06/integration-01/13-g1-final-files.sha256
docs/agent-runs/phase-06/integration-01/13-g1-final.diff
docs/agent-runs/phase-06/integration-01/15-cr-g1-rereview-report.md
docs/agent-runs/phase-06/integration-01/16-final-gate-and-handoffs.md
docs/agent-runs/phase-06/integration-01/17-order-projection.txt
docs/agent-runs/phase-06/integration-01/17-predecessor-r13-sources.tar
docs/agent-runs/phase-06/integration-01/18-checkpoint-projection.md
docs/agent-runs/phase-06/integration-01/19-sp-proj-order.txt
docs/agent-runs/phase-06/integration-01/20-sp-proj-files.sha256
docs/agent-runs/phase-06/integration-01/20-sp-proj-report.md
docs/agent-runs/phase-06/integration-01/21-te-proj-order.txt
docs/agent-runs/phase-06/integration-01/22-proj-delta-vs-r13.diff
docs/agent-runs/phase-06/integration-01/23-cr-proj-report.md
docs/agent-runs/phase-06/integration-01/24-te-proj-report.md
docs/agent-runs/phase-06/integration-01/25-sp-proj-repair-order.txt
docs/agent-runs/phase-06/integration-01/26-sp-proj-repair-report.md
docs/agent-runs/phase-06/integration-01/27-final-delta-vs-head.diff
docs/agent-runs/phase-06/integration-01/27-final-files.sha256
docs/agent-runs/phase-06/integration-01/29-cr-proj-final-report.md
docs/agent-runs/phase-06/integration-01/30-successor-acceptance-package.md
docs/agent-runs/phase-06/integration-01/logs/00-cocompile-4519e21.log
docs/agent-runs/phase-06/integration-01/logs/14-sbt-check.log
docs/agent-runs/phase-06/integration-01/logs/28-sbt-check.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/01-compile-main.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/02-fmt-own-and-test-compile.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/03-focused-own-specs.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/04-fmt-spec.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/05-gate.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/05-gate.log.start
docs/agent-runs/phase-06/integration-01/logs/g1-proj/06-inputs-before.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/07-post-gate-changed-suites.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/08-mutation.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/09-probe.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/10-guard-fix-tests.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/11-probe.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/12-inputs-after.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/13-pins-before.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/14-fmt-compile.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/15-fmt-compile.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/16-iter-proj-specs.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/17-inputs-before.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/18-mutation-attempt1-compile-error.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/19-mutation.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/20-gate.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/20-gate.log.start
docs/agent-runs/phase-06/integration-01/logs/g1-proj/21-probe.log
docs/agent-runs/phase-06/integration-01/logs/g1-proj/22-inputs-after.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/probe-4e-sp-proj-2.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/probe-4e.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/probe-b2-sp-proj-2.txt
docs/agent-runs/phase-06/integration-01/logs/g1-proj/probe-b2.txt
docs/agent-runs/phase-06/integration-01/logs/g1/01-compile.log
docs/agent-runs/phase-06/integration-01/logs/g1/02-newspec-iter1.log
docs/agent-runs/phase-06/integration-01/logs/g1/03-gate.log
docs/agent-runs/phase-06/integration-01/logs/g1/04-fix-focused.log
docs/agent-runs/phase-06/integration-01/logs/g1/05-fmt.log
docs/agent-runs/phase-06/integration-01/logs/g1/06-mutation.log
docs/agent-runs/phase-06/integration-01/logs/g1/07-gate2.log
docs/agent-runs/phase-06/integration-01/logs/g1/08-pre-probe-hashes.txt
docs/agent-runs/phase-06/integration-01/logs/g1/09-probe.log
docs/agent-runs/phase-06/integration-01/logs/g1/10-probe.log
docs/agent-runs/phase-06/integration-01/logs/g1/11-fmt2.log
docs/agent-runs/phase-06/integration-01/logs/g1/12-probe.log
docs/agent-runs/phase-06/integration-01/logs/g1/13-post-probe-hashes.txt
docs/agent-runs/phase-06/integration-01/logs/g1/14-fmt-own-and-compile.log
docs/agent-runs/phase-06/integration-01/logs/g1/15-repair-gate.log
docs/agent-runs/phase-06/integration-01/logs/g1/probe-4e.txt
docs/agent-runs/phase-06/integration-01/logs/g1/probe-b2.txt
docs/agent-runs/phase-06/integration-01/logs/j09/01-j11-bindings.log
docs/agent-runs/phase-06/integration-01/logs/j09/02-dblp-upstream.log
docs/agent-runs/phase-06/integration-01/logs/j09/03-locate.log
docs/agent-runs/phase-06/integration-01/logs/j09/04-tree-state.log
docs/agent-runs/phase-06/integration-01/logs/j09/05-b2-run.log
docs/agent-runs/phase-06/integration-01/logs/j09/06-4e-run.log
docs/agent-runs/phase-06/integration-01/logs/j09/07-b2-xcheck.log
docs/agent-runs/phase-06/integration-01/logs/j09/08-4e-xcheck.log
docs/agent-runs/phase-06/integration-01/logs/j09/09-dblp-upstream-after.log
docs/agent-runs/phase-06/integration-01/logs/j09/10-j11-after.log
docs/agent-runs/phase-06/integration-01/logs/j09/11-tree-after.log
docs/agent-runs/phase-06/integration-01/logs/j09/bind.py
docs/agent-runs/phase-06/integration-01/logs/j09/xcheck.py
docs/agent-runs/phase-06/integration-01/logs/te-g1/01-test-compile.log
docs/agent-runs/phase-06/integration-01/logs/te-g1/02-teg1-first.log
docs/agent-runs/phase-06/integration-01/logs/te-g1/03-gate.log
docs/agent-runs/phase-06/integration-01/logs/te-proj/01-test-compile.log
docs/agent-runs/phase-06/integration-01/logs/te-proj/02-iter-g1.log
docs/agent-runs/phase-06/integration-01/logs/te-proj/10-gate.log
docs/agent-runs/phase-06/integration-01/logs/te-proj/11-scalafmtCheckAll.log
```

Pinned separately, outside record 31, with no self-reference:

```
docs/agent-runs/phase-06/integration-01/31-evidence-inventory.sha256
docs/agent-runs/phase-06/integration-01/32-owner-acceptance-g1-projection.md
docs/agent-runs/phase-06/integration-01/33-commit-proposal.md
```

## Hash verification

**Already verified (read-only, at proposal time):**
- `27-final-files.sha256` = `db0dbad2…4b9d`, the owner's pin. Its 17 entries are 17/17 OK. These are the bytes that passed the final `sbt check` (log 28, EXIT 0) and review CR-PROJ-2.
- `30-successor-acceptance-package.md` = `583f19a4…df29` and `31-evidence-inventory.sha256` = `8bc7e534…3cb8`, both the owner's pins. Record 31's 102 entries are 102/102 OK.
- `32-owner-acceptance-g1-projection.md` = `9f785dc50af6754d306078b4c091ed5c8ebef833931641f4118decba03a2198f`.
- `33-commit-proposal.md`: its SHA-256 is reported with this proposal, not inside it, to avoid self-reference. The owner pins it when approving.

**Planned steps for an approved staging and commit.** No step is taken before approval.
1. Confirm HEAD = `4519e2103c04c09c2bab0478020fadfc0e095679` and that the index is empty.
2. Re-run `sha256sum -c 27-final-files.sha256`, expecting 17/17 OK, and `sha256sum -c 31-evidence-inventory.sha256` in `integration-01/`, expecting 102/102 OK. Re-hash records 27, 30, 31, 32 and 33 against the owner's pins. Stop on any difference.
3. Stage exactly the 122 literal paths above with `git add -- <path>`, one literal path each, with no globs and no directories.
4. Confirm the staged set:
   - `git diff --cached --name-status` lists exactly 122 entries: 10 `M` and 112 `A`, equal to the A and B lists.
   - For each path, the staged blob (`git ls-files -s`) equals `git hash-object` of the working file.
   - No other path is staged.
5. Commit with the message above. Confirm the new commit has exactly one parent, `4519e21`, and that `git show --stat` lists the 122 paths.
6. After the commit, re-run the record-27 and record-31 checks against the committed tree (`git show <commit>:<path> | sha256sum`). Leave `main`, `origin/main`, `phase-06-local-prep` and `publication/phase5-sanitized` untouched. No push.

## Exceptions requiring owner awareness

- **Whitespace.** `git diff --check`-style findings:
  - The 17 source files have 0.
  - The evidence has 1,481, all in verbatim captured logs and diffs, where the trailing spaces are part of the captured output and must not be altered. Top files: `logs/28-sbt-check.log` 372, `logs/14-sbt-check.log` 370, `logs/g1/03-gate.log` and `logs/g1/07-gate2.log` 168 each, `logs/g1-proj/20-gate.log` 125, `logs/g1-proj/05-gate.log` 123, `logs/te-proj/10-gate.log` 43, the four `.diff` records 07, 13, 22 and 27 (16, 20, 26 and 26). That makes 17 files in all.
  - This is the same class of exception the owner accepted for the Phase 6 local commit (local-prep-01 record 41).
- **Binary archive.** `17-predecessor-r13-sources.tar`: POSIX tar, 266,240 bytes, SHA-256 `df51f26e2612076855a4d649a2e4b0dad356d492f64af74f42ad04057f4f7e58`. It holds the record-13 source bytes. The precedent is `local-prep-01/36-pre-sp7-source-record32.tar`, committed in `49a5297`. Excluding it would leave recovery to `13-g1-final.diff` applied to the parent.
- **Size.** About 5.1 MB of evidence. The largest files are the two full-check logs (about 1.1 MB each), `logs/j09/03-locate.log` (885 KB) and `27-final-delta-vs-head.diff` (322 KB).
- **Scripts in evidence.** `logs/j09/bind.py` and `logs/j09/xcheck.py` are hadoop-engineer's read-only check scripts. They are kept as evidence and are not executed by the build.
- **Content scan.** No path is git-ignored. A pattern scan found no credential patterns and no personal email address. The logs contain absolute local paths under `/home/namkhanh/…`, as the earlier committed evidence also does.

## Still open after this commit (not closed by it)

- P-L1, P-N1 and P-N2.
- CR-6 F1–F7, with F3 extended.
- The input-binding limits: the completion bytes and the composite snapshot are not in the manifest, the outcome's completion SHA is not compared, upstream runs are not reopened, and reading is POSIX only.
- No entity-resolution-engineer review has occurred.
- Manifest v2 is a local draft, and G5 is open.
- G3, G4, graph production, R4, per-edge evidence verification, and real end-to-end integration.
