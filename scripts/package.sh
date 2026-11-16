#!/usr/bin/env bash
# scripts/package.sh: builds the job jars with the real packageJobs alias and records a package
# manifest. Owner: infra-engineer. See --help.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/package.sh [--evidence-dir DIR] [--sbt-timeout-seconds N]
       scripts/package.sh --help

Steps:
  1. source      records HEAD (full 40-hex SHA) and the dirty flag: true for tracked
                 content, mode or type that differs from HEAD (compared without Git
                 filters), a staged change, an assume-unchanged or skip-worktree entry, or
                 ANY untracked file, ignored or not, outside the generated-output allowlist
                 (target/ directories, .bsp/, terraform .terraform/, the test marker; see
                 sc_git_dirty in scripts/lib/common.sh).
  2. packageJobs sbt -java-home $SCHOLARCHAIN_JAVA_HOME -batch -no-colors packageJobs
                 (the build's alias: checkJdk, checkVersionMirrors, checkScalaBoundary,
                 hadoop/assembly [Scala 3, core], sparkAnalytics/assembly [Scala 2.12, core212]).
                 Output is teed to a log; the gate uses sbt's exit status.
  3. paths       one read-only sbt query, teed to a log:
                   show hadoop/assembly/assemblyOutputPath
                   show sparkAnalytics/assembly/assemblyOutputPath
                   show services/Compile/mainClass
                 No jar path is guessed. build.sbt sets no assemblyOutputPath, so only sbt
                 can answer; the validator accepts exactly one path per project under its
                 build.sbt base directory (modules/hadoop, modules/spark).
  4. image       only when services has a single Compile/mainClass: sbt dockerLocal, then
                 `show services/Docker/dockerAlias`, `docker image inspect` for the
                 LOCAL_IMAGE_ID and `docker tag <alias> <name>:git-<40-hex SHA>`. Otherwise
                 SERVICE_IMAGE=PENDING(D-12) and no image is built. A local image ID is never a
                 registry digest; nothing is pushed (D-13).
  5. manifest    package-manifest.json (scholarchain-package-manifest-v1): commit, dirty flag,
                 jar paths, sizes, SHA-256, image status; validated before the script ends.

Options:
  --evidence-dir DIR         new run directory (default under SCHOLARCHAIN_EVIDENCE_ROOT)
  --sbt-timeout-seconds N    bound for each sbt invocation (default 3600, 60..14400)
  --help                     this text

Exit codes: 0 jars and image recorded, 1 gate failure, 2 usage, 3 pending (SERVICE_IMAGE or a
missing tool), 4 refused, 124 timeout. With SERVICE_IMAGE=PENDING the jars are still recorded and
the script exits 3.
Evidence label: LOCAL_FIXTURE (local build; no registry, no cloud).
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT, SCHOLARCHAIN_JAVA_HOME
  (default /usr/lib/jvm/java-17-openjdk-amd64). Every sbt call (packageJobs, the path query,
  dockerLocal, the alias query) runs with NO SCHOLARCHAIN_* variable in its environment: each
  such name, the script's own and any other, is removed and logged by name only (N-5). docker
  is not scrubbed: it reads no SCHOLARCHAIN_ variable and runs no repository code.
Working directory (N-6): every sbt call runs with this repository's root as its working
  directory, wherever package.sh is called from; each sbt log records it as `# cwd: <root>`.
  package.sh does not change the caller's directory otherwise; git, docker and the validators
  address the repository by absolute path.
Passed through to sbt unchanged (CR3 S-3): everything else in the environment, including the sbt
  launcher's JAVA_OPTS, SBT_OPTS and JAVA_TOOL_OPTIONS (read by the launcher or the JVM), and the
  repository's own .jvmopts and .sbtopts in the root, which the launcher reads from its working
  directory. They can change the JVM, its memory and sbt's behaviour, and so the jars;
  package.sh neither sets, inspects nor removes them.
Validators: scripts/lib/package_manifest.py (sbt-query, docker-alias, build, validate),
  scripts/lib/repo_gates.py (evidence-dir).
Pending dependencies: D-12 (services single main class; P10-L1 632801a is local-only and has
  several main classes plus its own D-PKG gap), D-13 (registry digest).
EOF
}

EVID=
SBT_TIMEOUT=3600
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init package
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    --sbt-timeout-seconds) SBT_TIMEOUT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --sbt-timeout-seconds=*) SBT_TIMEOUT=${1#*=}; shift ;;
    *) usage >&2; printf 'package.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[[ $SBT_TIMEOUT =~ ^[0-9]{1,5}$ ]] && [ "$SBT_TIMEOUT" -ge 60 ] && [ "$SBT_TIMEOUT" -le 14400 ] ||
  { printf 'package.sh: --sbt-timeout-seconds must be 60..14400\n' >&2; exit 2; }

SC_LABEL=LOCAL_FIXTURE
JAVA17=${SCHOLARCHAIN_JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}

sc_step preflight START
sc_need_tool git "git is required"
sc_need_tool sbt "sbt is required"
sc_need_tool sha256sum "coreutils sha256sum is required"
[ -x "$JAVA17/bin/java" ] || { sc_step preflight PENDING "JDK-17-missing-at-SCHOLARCHAIN_JAVA_HOME"; exit 3; }
sc_step preflight OK

sc_evidence_init false "$EVID"

sc_step source START
HEAD=$(sc_git_head) || { sc_step source FAIL git-rev-parse; sc_finish 1 "git rev-parse failed"; }
[[ $HEAD =~ ^[0-9a-f]{40}$ ]] || { sc_step source FAIL head-not-40-hex; sc_finish 1 "HEAD is not a 40-hex SHA"; }
DIRTY=$(sc_git_dirty)
CREATED=$(sc_now)
printf 'source-commit: %s\nsource-dirty: %s\n' "$HEAD" "$DIRTY" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step source OK "commit=$HEAD dirty=$DIRTY"

sbt_logged() { # sbt_logged <log name> <sbt arguments...>
  local log=$SC_RUN_DIR/$1 rc=0
  shift
  sc_evidence_file "$log"
  sc_sbt_env
  printf '# command: sbt -java-home %s -batch -no-colors %s\n' "$JAVA17" "$*" >>"$log"
  printf '# cwd: %s\n' "$SC_ROOT" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$log"
  printf '# environment: SCHOLARCHAIN_* removed for sbt (N-5): %s\n' "${SC_SBT_ENV_REMOVED[*]:-none}" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$log"
  # N-6: sbt builds the tree in its working directory: always SC_ROOT, never the caller's.
  sc_tee "$log" sc_in_root sc_timeout "$SBT_TIMEOUT" "${SC_SBT_ENV[@]}" sbt -java-home "$JAVA17" -batch -no-colors "$@" </dev/null || rc=$?
  return "$rc"
}

sc_step packageJobs START
rc=0
sbt_logged packageJobs.log packageJobs || rc=$?
if [ "$rc" -ne 0 ]; then
  sc_step packageJobs FAIL "exit=$rc"
  sc_finish "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" "packageJobs failed (exit $rc)"
fi
sc_step packageJobs OK exit=0

sc_step paths START
rc=0
sbt_logged sbt-query.log "show hadoop/assembly/assemblyOutputPath" "show sparkAnalytics/assembly/assemblyOutputPath" "show services/Compile/mainClass" || rc=$?
if [ "$rc" -ne 0 ]; then
  sc_step paths FAIL "sbt-query-exit=$rc"
  sc_finish "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" "the read-only sbt path query failed (exit $rc)"
fi
FACTS=$SC_RUN_DIR/paths.facts
rc=0
sc_py package_manifest sbt-query --log "$SC_RUN_DIR/sbt-query.log" --root "$SC_ROOT" >"$FACTS" || rc=$?
cat "$FACTS"
if [ "$rc" -ne 0 ]; then sc_step paths FAIL "validator-exit=$rc"; sc_finish "$rc" "jar paths could not be resolved from sbt"; fi
sc_facts "$FACTS" HADOOP_JAR SPARK_JAR SERVICES_MAIN_CLASS
sc_step paths OK "hadoop=$SC_F_HADOOP_JAR spark=$SC_F_SPARK_JAR services-main=$SC_F_SERVICES_MAIN_CLASS"

IMAGE_ARGS=()
IMAGE_STATUS=PENDING
sc_step image START
if [ "$SC_F_SERVICES_MAIN_CLASS" = NONE ]; then
  sc_step image PENDING "SERVICE_IMAGE=PENDING(D-12) services-has-no-single-main-class"
elif ! command -v docker >/dev/null 2>&1; then
  sc_step image PENDING "SERVICE_IMAGE=PENDING docker-not-installed"
else
  rc=0
  sbt_logged dockerLocal.log dockerLocal || rc=$?
  [ "$rc" -eq 0 ] || { sc_step image FAIL "dockerLocal-exit=$rc"; sc_finish 1 "dockerLocal failed (exit $rc)"; }
  rc=0
  sbt_logged docker-alias.log "show services/Docker/dockerAlias" || rc=$?
  [ "$rc" -eq 0 ] || { sc_step image FAIL "alias-query-exit=$rc"; sc_finish 1 "the dockerAlias query failed"; }
  sc_py package_manifest docker-alias --log "$SC_RUN_DIR/docker-alias.log" >"$SC_RUN_DIR/image.facts" || { sc_step image FAIL alias-unresolved; sc_finish 1 "image reference unresolved"; }
  sc_facts "$SC_RUN_DIR/image.facts" IMAGE_REF
  IMAGE_ID=$(sc_timeout 60 docker image inspect --format '{{.Id}}' "$SC_F_IMAGE_REF") || { sc_step image FAIL inspect; sc_finish 1 "docker image inspect failed"; }
  TAG=${SC_F_IMAGE_REF%%:*}:git-$HEAD
  sc_timeout 60 docker tag "$SC_F_IMAGE_REF" "$TAG" || { sc_step image FAIL tag; sc_finish 1 "docker tag failed"; }
  IMAGE_ARGS=(--local-image-id "$IMAGE_ID" --image-tag "$TAG")
  IMAGE_STATUS=LOCAL_IMAGE
  sc_step image OK "LOCAL_IMAGE_ID=$IMAGE_ID tag=$TAG (local only, not a registry digest)"
fi

sc_step manifest START
MANIFEST=$SC_RUN_DIR/package-manifest.json
rc=0
(set -o noclobber; sc_py package_manifest build --root "$SC_ROOT" --commit "$HEAD" --dirty "$DIRTY" --created-at "$CREATED" \
  --label "$SC_LABEL" --hadoop-jar "$SC_F_HADOOP_JAR" --spark-jar "$SC_F_SPARK_JAR" \
  --services-main "$SC_F_SERVICES_MAIN_CLASS" "${IMAGE_ARGS[@]}" >"$MANIFEST") || rc=$?
[ "$rc" -eq 0 ] || { sc_step manifest FAIL "build-exit=$rc"; sc_finish "$rc" "manifest build failed"; }
rc=0
sc_py package_manifest validate --manifest "$MANIFEST" --head "$HEAD" --require-clean false --root "$SC_ROOT" >"$SC_RUN_DIR/manifest.facts" || rc=$?
cat "$SC_RUN_DIR/manifest.facts"
[ "$rc" -eq 0 ] || { sc_step manifest FAIL "validate-exit=$rc"; sc_finish "$rc" "manifest validation failed"; }
MSHA=$(sc_sha256 "$MANIFEST")
printf 'package-manifest: %s\npackage-manifest-sha256: %s\n' "$MANIFEST" "$MSHA" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step manifest OK "sha256=$MSHA dirty=$DIRTY"

if [ "$IMAGE_STATUS" = PENDING ]; then
  printf 'SERVICE_IMAGE=PENDING(D-12)\n'
  sc_finish 3 "jars recorded; SERVICE_IMAGE=PENDING(D-12)"
fi
sc_finish 0 "jars and LOCAL_IMAGE_ID recorded"
