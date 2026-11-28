# `scale/`: the scale source set, its lock and a rebuild script

This directory lets someone else rebuild a later build of the jar family that the private 10K and 50K scale runs of the project
used (`scholarchain-scale.jar`, capacity build 05, sha256 `db5018d24b283e74d3446da40c23043d5eec82c082f87466b37d14297443fca4`), and shows exactly
how its sources differ from the code in `modules/`. It holds no dataset, no credential and no run output.

**Which jar produced the 10K outputs.** Not this one. The 10K stages that completed in Phase 5 ran on two earlier capacity builds:
`j03-j04` on build 01 (jar sha256 `794bd8f546e714a633f5d805edfaf115f5db39b91b05faadc3cb405c532c12af`, build record `7f8be455...`) and
`j05-j06` (second attempt), `j10` and `j11` on build 02 (jar sha256 `46ac2a7d72a3fc4d76e4545e1452af70b75877c0544f47bbff3e3bcd56647693`,
build record `16a201ab...`). Build 05 differs from build 02 in the capacity entry: it adds `--deadline-seconds` and raises the pair and
work-directory ceilings (15,604 pairs and 2 GiB, then 288,983 pairs and 13.2 GB). The 05 archive and entry are what this directory packages.
No jar of the three has been shown to give the same outputs as another. The two earlier jars are not rebuilt here.

## What this is and is not

- It is a **supplementary Scala source set**. It is **not** the tree under `modules/`, it is not compiled by `sbt`, and the
  `sbt check` gate does not cover it. Its tests are the ones listed below (Python unit tests of the rebuild script only).
- The jar is **not** committed (13 MB). It is rebuilt from `sources/production-sources.zip`, the pinned dependencies and the
  capacity entry, and the rebuild is compared with the recorded jar (see "Result of the rebuild").
- A successful local build says nothing about running on EMR or YARN. The scale runs were local `LocalJobRunner` runs on the
  author's machine (Phase 4 and Phase 5). Nothing in this directory was run on AWS. The EMR runs in the report (runs 21 and 23, 10K and
  50K Spark runs) used the jars built from `modules/`, not this jar.
- This directory has no owner in `docs/agents.md`. It was created at the human owner's direction; the ownership entry needs a
  decision (see the project's constitutional change process).

## Layout

| Path | What | Origin |
|---|---|---|
| `sources/production-sources.zip` | 154 members (153 Scala files and one resource) of the scale source set | verbatim, sha256 `2b959a01680091c32003e7fa279d6da44c5029cf184c865feec2cdb729cd87a2` |
| `sources/ScaleRawErMain.capacity-05.scala` | the capacity entry (stages `j02`, `j03-j04`, `j05-j06`, `j10`, `j11`, with `--max-pairs-total` and `--max-pairs-per-task`) | verbatim, sha256 `c4cd65fe3b0f2bc0cf423394b50652234a9730bea7e70a68f73cf6a5b4482beb` |
| `provenance/INPUTS.json` | the dependency and source lock (26 compiler and runtime jars, JDK file hashes, 154 source hashes) | verbatim, sha256 `428f30e805e59d490a15b9eb0766cdc695b6254210fa9f9c3a1722ea72094945` |
| `provenance/BUILD.base-03.json`, `BUILD.capacity-05.json` | records of the two original builds | verbatim |
| `provenance/build_scale.py.orig`, `build_capacity.py.orig`, `MANIFEST.sha256`, `HANDOFF.md` | the original build scripts and notes | verbatim; they contain the original machine's absolute paths |
| `build_scale_bundle.py` | the new rebuild script (explicit paths, no overwrite) | new |
| `tests/test_build_scale_bundle.py` | unit tests of the script (no compiler, no dataset) | new |
| `DIFFERENCES.tsv` | each of the 154 members against the submission tree and against the tree after the v2-port patch | generated |
| `receipts/` | sanitized records and comparison results of the two rebuilds done on 2026-11-28 | generated |

Historical files keep their original hashes; nothing was edited. They contain absolute paths of the machine that produced them
(`/home/namkhanh/...`, and `/mnt/c/Users/PC/...` for the headquarters folder). The rebuild script does not use those paths: it maps the
lock's Maven cache entries onto the cache you give it.

## Rebuild

Needs JDK 17, Python 3 and the 26 pinned jars in a Maven repository cache (Coursier's default is
`~/.cache/coursier/v1/https/repo1.maven.org/maven2`; the script verifies every jar against `provenance/INPUTS.json` and
refuses on any difference). No network access, no dataset.

```
python3 -I -m unittest discover -s scale/tests                       # unit tests of the script
python3 -I scale/build_scale_bundle.py --output /absolute/NEW/dir \
    [--maven-cache DIR] [--java-home DIR] [--reference-jar JAR] [--strict-jdk]
```

Check the machine first: the compiler takes 2.3 GB of heap plus 1.5 GB for the second step; do not run it beside `sbt`. It took 53 s
on 16 cores. The script writes only inside `--output`, which must not exist. It produces `scholarchain-scale.jar`
(`.base.jar` is the first step's result), `BUILD-RECORD.json` (commands, JDK version, exit codes, hashes) and, when you pass
`--reference-jar`, `JAR-COMPARISON.json`.

What the script does differently from the original two scripts, on purpose:
- takes the output directory and the Maven cache as arguments instead of fixed paths;
- compiles the capacity entry from a copy named `ScaleRawErMain.scala` (the packaged copy has a longer name; the file name ends up in the
  class files' `SourceFile` attribute, so the original name is kept);
- gives the three replaced `ScaleRawErMain` members a fixed ZIP timestamp (1980-01-01) and mode. The original capacity script used
  the build time and a different mode for these three members, so no rebuild can reproduce that metadata.

## Result of the rebuild (2026-11-28, JDK `17.0.21.1`, Scala compiler 3.3.9, 16 cores, WSL2)

Two builds were made. The first one (`receipts/rebuild-20261128-build1-superseded.json`) compiled the capacity entry under the packaged long
file name and is kept as history; the script was then changed to use the original name, and the second build is the result.

| Item | Observed |
|---|---|
| Compile of the 153 sources | exit 0, 44 s |
| Compile of the capacity entry | exit 0, 3.4 s |
| All input hashes (lock, archive, 154 members, 26 jars, 2 JDK files) | match |
| Rebuilt jar sha256 | `7eeb1eca722b7acdd62cc75d3f780c0d9b372582dbc69b7a6881ae7b8e09f43e` |
| Recorded jar sha256 | `db5018d24b283e74d3446da40c23043d5eec82c082f87466b37d14297443fca4` |
| **Same hash?** | **No.** |

Comparison of the rebuilt jar with the recorded one, member by member (`receipts/rebuild-20261128-build2.json`):
- member names: 4,754 against 4,754, none only on one side; member order: identical;
- member bytes: 2,228 differ (1,114 `.class` and 1,114 `.tasty`); the other 2,526 are byte-identical;
- ZIP metadata: only the three replaced `ScaleRawErMain` members differ (timestamp and mode), as explained above.

What the byte differences are, from the checks made on these two builds (not a proof for any other build):
- every differing `.tasty` file embeds the absolute path of the source file it was compiled from. The rebuild's files hold the new build
  directory; the original's hold the original build directory. The class files carry a `TASTY` attribute with an identifier derived from
  that content, so the `.class` bytes differ too.
- `javap -c -p -constants` over all classes of the first build's base jar and of the original base jar (`scholarchain-scale.jar` of the
  original base build, sha256 `171f5ada...`, 835,161 lines each) gave **no difference**.
- `javap -v -p` over all classes of the final rebuild and of the recorded jar, once the per-class `SHA-256 checksum` lines are removed,
  differs only in 1,114 hexadecimal attribute lines, which are the `TASTY` attribute payloads.

So the differences found are in the debugging and compiler-metadata parts (source paths, the TASTy identifier, the class checksum) and
not in the instructions, constants or members that `javap` prints. That is the evidence. **It is not a claim that the two jars behave
identically**: the classes were not run, and `javap` output is not a byte comparison. The build is also not path independent as it stands
(Scala 3 has a `-sourceroot` option that makes TASTy paths relative; it was not used because it would change the flags of the
original build, and it was not tested here). A byte-identical rebuild of the recorded jar is therefore **not achieved**.

Reproducing the recorded hash would need the original build directory name and the original capacity-script timestamps; neither is
available. A new scale run should record the hash of the jar it actually uses.

## What a scale run on EMR would still need (nothing of this exists yet)

- the upstream runs: the 10K J01 output (run `run-3a1d5a027152ed8e1f5358516ac487bf`, 48 files, 18 listed output files verified against their recorded
  sha256 on 2026-11-28) and the shared OpenAlex J02 output (run `run-8724b7ee2650543bbc7135f1d00c9322`), both local and private, not in the repository;
- a script that runs the four stages `j03-j04`, `j05-j06`, `j10`, `j11` of the entry with those upstreams and the pinned policies;
- hash pinning, Terraform wiring and a driver step; the jar has no YARN switch, so on a node it would run as `LocalJobRunner` (a plain
  JVM per stage), which is a different thing from MapReduce on YARN (see `docs/ohio-e2e-runbook.md` for the YARN runs of the pilot chain);
- measured time and cost on the cluster (only local timings exist).

## Differences from the submission tree

`DIFFERENCES.tsv` has one row per archive member. Against the submission tree at commit `e6e12b81` (before this directory was added): 98 same, 15
differ, 41 absent. After the v2-port patch (commit `36a87956` of the clone it was prepared in): 100 same, 17 differ, 37 absent (the v2-port files
come from a different snapshot than the archive's, so some of them count as differing). The differing and absent files are the candidate,
resolution, export and publication-gate code of the scale line, `JobSupport` (no YARN switch), the v2 resolution records and 35 `WorkContext`
domain files that the submission tree does not have.
