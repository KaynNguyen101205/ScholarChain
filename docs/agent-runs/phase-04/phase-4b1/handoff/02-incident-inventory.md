# Scoped incident inventory

Read-only metadata inspection. `find -P -xdev`, bounded to `/tmp/hadoop`, plus the mutation scratch copy that the incident concerns. No symbolic link was followed, and no other temporary location was traversed. The archived listing `raw/integrated/06-tmp-hadoop-incident-listing.txt` was read first. Current listing: `02a-tmp-hadoop-current-listing.txt`.

## `/tmp/hadoop`

| Question | Observed |
|---|---|
| Real directory or symlink | Real directory: `lstat` type directory, owner `namkhanh`, mode 755 |
| Entries | 139, all directories, all owned by `namkhanh` |
| Regular files | 0 |
| Symbolic links | 0 |
| Other non-directory entries | 0 |
| Depth | None beyond the bounded depth of 6 |
| Empty directories | 68, the `.staging` leaves |
| Nonempty directories | 71, and each holds only directories in this inventory |
| Change since the incident listing | None: 139 paths, types and mtimes equal `06` and `raw/review-repair-2/tmp-hadoop-after.txt` |

Layout: `/tmp/hadoop`, `/tmp/hadoop/mapred`, `/tmp/hadoop/mapred/staging`, then for each of 68 IDs `namkhanh<id>` and `namkhanh<id>/.staging`. That gives 3 + 68 × 2 = 139.

## Attribution

| Directories | Count | Attribution | Basis |
|---|---|---|---|
| `namkhanh<id>` and its `.staging` | 136 | Mutation runs | **Direct.** Each of the 68 IDs also has a `job_local<id>` directory in the mutation scratch copy |
| The three parents | 3 | Run m1 | **Direct but circumstantial on cause.** Absent at 17:29:42 (`raw/integrated/05-`). The m1 log records `"/tmp" -> HashSet()` before the job and `hadoop` after it. Birth times are 17:34:03.142 and .147, inside m1, and match the first leaf |
| Split between m1 and m3 | 34 and 34 IDs | m1 window 17:34:03-22, m3 window 17:35:10-29 | **Timing only.** It agrees with both run end times and with the m1 and m3 deletion of the staging setting. No ID-level record says which run created which directory |

Runs c0, m2 and m4 kept the staging setting, and no entry falls in their windows.

**Is attribution complete?** Yes, for all 139 directories, as attribution to the mutation runs. There is no kernel-level audit record, so "created by that process" is an inference from unique random IDs, ownership, birth times and the before and after logs. The one assumption is that no other process created these exact directories in those seconds.

**One ID also appears in the real target, and it is not a leak.** `925053961` appears under `modules/hadoop/target/adversarial-hadoop/scratch-control-*`. It is a constant in `SpikeScratchContainmentSpec.scala:132,145`, used by fabricated layouts, and was taken from the incident listing. No job ran under it there. The 68 IDs otherwise have no match among the real target's job directories.

## Stray bytecode

| Item | Value |
|---|---|
| Path | `/home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/gen_text_normalization_vectors.cpython-312.pyc` |
| Type | Regular file |
| Size | 20,068 bytes |
| SHA-256 | `dd09d85d89d062f5aa2a484b647b8601753438dfcabba5dbe539a4cdb1b2fb4b` |
| Modified | 2026-11-02 17:07:32 |
| Other entries in `__pycache__` | None: exactly 1 entry |
| Git | Untracked and not ignored |

## Other side effects

- `~/.java/.userPrefs` still exists, created by `jshell` in report `05`. It is not inspected further and is not in the cleanup proposal. Its removal is optional and a separate human choice.
- The mutation scratch copy stays in the session scratchpad. It is excluded from the archive and from the proposal.

## Test that depends on the state of `/tmp`

`IndependentJobSpec`, "the job left nothing in the shared temporary directories or the working directory", at `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/IndependentJobSpec.scala:108-113,182-185`.

It compares top-level names starting with `hadoop` or `mapred` in `/tmp` and `java.io.tmpdir`, plus working-directory entries, before and after its own job.

Coverage limitation:
- It can only see a **first appearance of a top-level name**. While `/tmp/hadoop` exists, a write into it is invisible. The test still passes, so its pass says nothing about `/tmp/hadoop`.
- Run m3 proves this: it wrote into `/tmp/hadoop`, and the test did not fail. It failed only in m1, when the name first appeared.
- It observes only the window around one job, and only that job is compared. Nothing checks contents below an existing name.
- `SpikeScratchContainmentSpec` is unaffected, but it proves that scratch landed in the work directory, not that nothing was written elsewhere.
- The evidence for the final gates is the before and after listing, which `cmp` found identical.

**Removing `/tmp/hadoop` restores one first-appearance signal and nothing more.** It does not prove that the containment tests are valid, and after the next leak the signal would be blind again.
