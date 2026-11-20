# ScholarChain

CS 441 course project.

## Packaged DBLP local runner r2: J01, J07, J08

scholarchain.hadoop.DblpLocalMain delegates to the existing production DblpPipeline API and runs the Hadoop parsing chain on the registered public DBLP sample. This demonstration ends after J08. It does not produce a J09 graph export, J11 resolution, Spark graph, or R4 output.

**Tested composition:** base commit 230422145a660b03444128554724a0e8b9c8239e plus the following two candidate files. They were untracked during the retained run; the base commit alone does not contain the runner. The proposed integration must include both. No submission commit has been selected and no clean-clone verification is claimed.

| Added file | SHA-256 |
|---|---|
| modules/hadoop/src/main/scala/scholarchain/hadoop/DblpLocalMain.scala | 37273729d8adb7cd8eee4b8a0a8125117801422fcc80181b74e9c1402fabe199 |
| modules/hadoop/src/test/scala/scholarchain/hadoop/DblpLocalMainSpec.scala | 534071b23026a661f2bd2d23e5192d61413fcd394a15077e59f0367934a15b18 |

## Source and environment prerequisites

Use a Bash shell on a Linux or Unix-like system. Start at the repository root and keep the same shell for the commands below. Install Git, JDK 17 (java and javap on PATH), an sbt launcher using the repository-pinned build configuration, curl, sha256sum, od and tr. The retained JDK was OpenJDK 17.0.21.0.3, Ubuntu build 17.0.21.0.3+1-1-24.04.1. Windows users need a compatible Linux environment; native Windows execution is unverified.

The checkout must contain the two pinned files above, the base build and DblpPipeline implementation, and the tracked sample. No private evaluation data, sibling checkout, AWS credentials or historical receipt directory is needed for this local sample recipe. Downloading public build dependencies requires network access.

**The commands below are portable reproduction recipes, not the historical command transcript. They have not been executed from a fresh clone.** First inspect the tree and verify the input/source bytes:

~~~bash
set -euo pipefail
git rev-parse --show-toplevel
git rev-parse HEAD
git status --short
java -version
javap -version
sha256sum -c <<'PINS'
37273729d8adb7cd8eee4b8a0a8125117801422fcc80181b74e9c1402fabe199  modules/hadoop/src/main/scala/scholarchain/hadoop/DblpLocalMain.scala
534071b23026a661f2bd2d23e5192d61413fcd394a15077e59f0367934a15b18  modules/hadoop/src/test/scala/scholarchain/hadoop/DblpLocalMainSpec.scala
93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4  datasets/samples/dblp-real/dblp-real-sample.xml
PINS
sbt -batch "hadoop/Test/testOnly scholarchain.hadoop.DblpLocalMainSpec"
sbt -batch "hadoop/assembly"
~~~

The direct sbt commands may resolve dependencies online. The retained test/build instead used docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh with those same task strings. That historical wrapper requires Linux unshare/ip, a populated offline coursier cache, and a fixed Ubuntu JDK path. It is not a fresh-install bootstrap procedure.

## Acquire the six Provided runtime jars

The assembly excludes these six dependencies. The retained run resolved them from the coursier cache. The following recipe uses their recorded Maven paths and exact SHA-256 pins without depending on a particular user's cache location. It is a proposed acquisition recipe; no new download is claimed.

~~~bash
DEPS=modules/hadoop/target/readme-provided-r2
mkdir -p "$DEPS"
while IFS= read -r artifact; do
  curl --fail --location --retry 2 \
    "https://repo1.maven.org/maven2/$artifact" \
    --output "$DEPS/${artifact##*/}"
done <<'ARTIFACTS'
org/apache/hadoop/hadoop-client-api/3.4.2/hadoop-client-api-3.4.2.jar
org/apache/hadoop/hadoop-client-runtime/3.4.2/hadoop-client-runtime-3.4.2.jar
org/xerial/snappy/snappy-java/1.1.10.4/snappy-java-1.1.10.4.jar
org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar
commons-logging/commons-logging/1.3.0/commons-logging-1.3.0.jar
com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.jar
ARTIFACTS
(
  cd "$DEPS"
  sha256sum -c <<'PINS'
607c0299f4df33013bd0a0f37c8cf255c635bbaddd247b8fec68c210cc17d19f  hadoop-client-api-3.4.2.jar
18d071c7f72f8a946677b398a57af9c7afa2dd41a81023c310f99373fec200b3  hadoop-client-runtime-3.4.2.jar
55b30c94e5c4cc2d4b6976916098d0678a8a6cc7427fa8c875621bd94e731ac8  snappy-java-1.1.10.4.jar
d3ef575e3e4979678dc01bf1dcce51021493b4d11fb7f1be8ad982877c16a1c0  slf4j-api-1.7.36.jar
66d3c980470b99b0c511dad3dfc0ae7b265ec1fb144e96bc0253a8a175fd34d9  commons-logging-1.3.0.jar
766ad2a0783f2687962c8ad74ceecc38a28b9f72a2d085ee438b7813e928d0c7  jsr305-3.0.2.jar
PINS
)
JAR=modules/hadoop/target/scala-3.3.9/hadoop-assembly-0.1.0-SNAPSHOT.jar
PROVIDED="$DEPS/hadoop-client-api-3.4.2.jar:$DEPS/hadoop-client-runtime-3.4.2.jar:$DEPS/snappy-java-1.1.10.4.jar:$DEPS/slf4j-api-1.7.36.jar:$DEPS/commons-logging-1.3.0.jar:$DEPS/jsr305-3.0.2.jar"
test -f "$JAR"
sha256sum "$JAR"
javap -classpath "$JAR:$PROVIDED" scholarchain.hadoop.DblpLocalMain
~~~

The application JAR comes first, followed by the six jars in the listed order. Retain the rebuilt JAR digest. HQ supplied the historical JAR SHA-256 b7d85a5bf74d18e476fe66e55639e995a26da6ee437a38e73db6e805f4ab7337; P17 did not independently hash that binary. sbt separately reported Jar hash ab49d5d536d0688fa2a41fc75cd309a156717c61. These are distinct digest records. Byte-identical rebuilds have not been established; record and investigate a differing rebuilt digest rather than describing it as the historical package.

## Run with a fresh ID and output directory

The public sample is datasets/samples/dblp-real/dblp-real-sample.xml, 3,513 bytes. Use evidence class REAL_RESERIALIZED and snapshot 2026-10-03. Read the tree status and supply a truthful statement, including candidate changes if present. The current commit does not alone identify an uncommitted source overlay.

~~~bash
BASE_COMMIT=$(git rev-parse HEAD)
git status --short
read -r -p 'Describe the source tree accurately, including candidate changes: ' TREE_STATEMENT
test -n "$TREE_STATEMENT"
RID=run-$(od -An -tx1 -N16 /dev/urandom | tr -d ' \n')
RUN_ROOT="modules/hadoop/target/readme-r2/$RID/runs"
LOG_ROOT="modules/hadoop/target/readme-r2/$RID/receipts"
test ! -e "modules/hadoop/target/readme-r2/$RID"
mkdir -p "$LOG_ROOT"
printf '%s\n' "$BASE_COMMIT" > "$LOG_ROOT/base-commit.txt"
printf '%s\n' "$TREE_STATEMENT" > "$LOG_ROOT/tree-statement.txt"
printf '%s\n' "$RID" > "$LOG_ROOT/run-id.txt"
git status --porcelain > "$LOG_ROOT/tree-status.txt"
sha256sum "$JAR" > "$LOG_ROOT/jar.sha256"
java -version > "$LOG_ROOT/java-version.txt" 2>&1
set +e
java -cp "$JAR:$PROVIDED" scholarchain.hadoop.DblpLocalMain \
  --input datasets/samples/dblp-real/dblp-real-sample.xml \
  --evidence-class REAL_RESERIALIZED \
  --snapshot 2026-10-03 \
  --base-commit "$BASE_COMMIT" \
  --tree-statement "$TREE_STATEMENT" \
  --run-id "$RID" \
  --run-root "$RUN_ROOT" \
  > "$LOG_ROOT/stdout.txt" 2> "$LOG_ROOT/stderr.txt"
RUN_EXIT=$?
set -e
printf '%s\n' "$RUN_EXIT" > "$LOG_ROOT/exit.txt"
cat "$LOG_ROOT/stdout.txt"
cat "$LOG_ROOT/stderr.txt" >&2
test "$RUN_EXIT" -eq 0
RUN_DIR="$RUN_ROOT/snapshot=2026-10-03/run=$RID"
cat "$RUN_DIR/run-outcome.json"
cat "$RUN_DIR/run-completion.json"
~~~

The run ID is required: run- followed by 32 hexadecimal characters. The retained run used run-bb1bc30db992496958782a84d793a460; do not reuse it. Optional flags are --split-bytes, --reducers and --declarations. This recipe leaves them unspecified, as in the finalized r2 command template. Unlike the historical Test-classpath LocalPipelineRunner, the Runtime CLI has no --log-dir; shell redirection captures its output.

## Retained r2 results and controls

| Check | Observed result |
|---|---|
| Focused DblpLocalMainSpec | exit 0; 11 succeeded, 0 failed, 0 canceled |
| hadoop/assembly | exit 0; public main inspected through javap |
| Positive local Hadoop run | SUCCEEDED, exit 0, runCompletion=COMMITTED |
| Teams / maximum team size | 10 / 7 |
| Largest pair expansion | 21 |
| Pair budget / emitted pairs | 38 / 38 |
| Peak work-directory bytes / limit | 693,533 / 268,435,456 |
| Elapsed for this single run | 3 seconds |

P17's prior receipt inspection supported these outcome/completion/timing figures. P13 additionally reported 10 works from the 10-record input, 25 mentions, 2 venues and 25 authorships, relayed by HQ. Their measurement locators were not identified in the P17 receipt subset; preserve that attribution. Teams, maximum size, largest expansion and pair count also agree with the separate historical Phase 4B2 run. Historical DOI/ORCID/map-output figures are not claimed as newly verified r2 measurements.

The positive run wrote one stdout line with this format:

~~~text
outcome=SUCCEEDED runDir=<run-root>/snapshot=2026-10-03/run=<run-id> runCompletion=COMMITTED detail=
~~~

Its retained length was 211 bytes; the length changes with path and ID. COMMITTED is pipeline output state, not a Git commit. The two candidate source pins matched before and after execution.

The output tree had 48 files, including run-manifest.json, run-outcome.json, run-completion.json and job-completion.json for DblpExtractJob, PublicationTeamJob and CoauthorPairExpansionJob. Inspect the new run's records rather than substituting historical receipts.

Six retained negative controls each exited 2, with empty stdout, usage on stderr, no run root and no files created in the per-case working directory:

| Case | Invalid invocation |
|---|---|
| c1 | No arguments: --input missing |
| c2 | Unknown --bogus flag |
| c3 | Missing --tree-statement |
| c4 | --evidence-class NOT_A_CLASS |
| c5 | --run-id not-a-run-id |
| c6 | --reducers two |

For a minimal reader check after the build, run the no-argument case separately and preserve its exit code:

~~~bash
set +e
java -cp "$JAR:$PROVIDED" scholarchain.hadoop.DblpLocalMain
CONTROL_EXIT=$?
set -e
printf 'No-argument control exit: %s (expected 2)\n' "$CONTROL_EXIT"
test "$CONTROL_EXIT" -eq 2
~~~

This is a proposed reproduction command, not evidence that another control has been executed.

## Evidence limits and remaining stages

- One positive packaged run on one 3,513-byte sample is retained. This does not establish scale, AWS deployment or whole-project completion.
- The smoke used plain java without network isolation. Tests and assembly used the offline wrapper.
- Stderr contained three SLF4J notices: no logging binder was installed, so the no-operation logger discarded Hadoop log messages. Successful output records do not establish complete operational logging.
- An earlier reviewed candidate failed compilation with E040/E007 because parse lacked a closing brace. Its log SHA-256 is bc85862bf7711ddcba77c67fd4935d1b83485cd69d6dc68a1bf54cc12b68445d. The corrected source was reviewed before the successful r2 run; the failure remains part of the history.
- The runner ends after J08. Graph/R4 require a manifest-bound J09 export and a completed, locally accessible J11 resolution matched to the same extract; R4 additionally needs the freshly completed graph. Raw XML alone does not meet those inputs. Retained b22/4e2 receipts must not be transplanted into a new run.
- The tested runner base is 2304221 plus the pinned overlay. P13's automation baseline 578b50651421f7f1f6d80a0aca6d7179a39f995c is a separate revision; this work does not prove their release integration.
- Dependency acquisition and the portable recipes above have not been verified from a fresh public clone. No clean-clone, release-selection or publication claim is made.

## Provenance and proposed clean-checkout verification

The separate historical Test runner is documented at the base revision in modules/hadoop/JOBS.md lines 346-358, docs/agent-runs/phase-04/phase-4b2/19-acceptance-package.md section 2, and docs/agent-runs/phase-04/phase-4b2/21-human-gate.md section 3. Those records establish the historical slice, not the new Runtime CLI.

The r2 evidence package is named 2026-11-19-hadoop-runner-r2. HQ verified its SHA256SUMS digest 43fe9113c5a7a32f7f0ccd9bb45f9d929c862230152ae8cf08a2f184c2625b4f and all inventory members. The P17 copied subset contained 55 receipts and the original 57-line inventory. Evidence includes Java version, focused-test and assembly logs/exits, source pins, ordered Provided classpath and hashes, javap output, per-case argv/stdout/stderr/exits, positive timing and a 48-line output inventory. These retained receipts live outside this proposed three-file integration; no machine-specific receipt path is required by the reader instructions.

This document incorporates the finalized P17 r2 handoff with SHA-256 dcae6f9b5d8d4f6fdd9152aca6a77159223ecdb052a23da0f8a71751365dadd5. That digest identifies the prior handoff, not this README.

After an integration commit is actually selected, a separate authorized clean-checkout check must verify that commit's source/input pins, toolchain, dependency acquisition, focused tests, assembly/class membership, positive invocation and negative controls. Retain initial/final tree state, commands, working directory, timestamps, exit statuses, output counts and hashes; record canceled/skipped tests separately. The proposed README recipes are not a substitute for that execution receipt.
