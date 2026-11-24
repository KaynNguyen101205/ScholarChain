#!/usr/bin/env bash
# scripts/package-binding.sh: P13 local packaging of ONE P7 vector-index binding v2 (WO-P13-B1).
# Owner: infra-engineer. See --help.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage:
  scripts/package-binding.sh --p7-checkout DIR --p7-revision SHA
      --input RENDER_INPUT.json --locator-bucket B --locator-key K --label LOCAL_FIXTURE
      [common options]
  scripts/package-binding.sh --p7-checkout DIR --p7-revision SHA
      --binding BINDING.json --locator-bucket B --locator-key K --label LOCAL_FIXTURE
      [common options]
  scripts/package-binding.sh --p7-checkout DIR --p7-revision SHA
      --p12-preview PREVIEW.json --p12-revision SHA --target RELEASE_ID/LOGICAL_INDEX
      [--label LOCAL_PREVIEW] [common options]
  scripts/package-binding.sh --help

Scope: P13 LOCAL PACKAGING ONLY. This script renders (optionally), verifies, packages and reads
back ONE binding file with the P7 IndexBindingTool, and writes a package plus a handoff receipt
under a NEW evidence directory outside tracked source. It contacts no AWS or other provider, runs
no Terraform, publishes nothing and creates no index. P14 publishes create-only under a separate
human authorization; the package records no versionId and needs none. Provenance stays in the
package manifest and never enters binding.json.

Modes (exactly one of --input, --binding, --p12-preview):
  --input F        a P7 render input. P7 `render` writes a NEW binding file in the evidence
                   directory (never an existing path). Fixture locator options are required.
  --binding F      an already-rendered binding, packaged byte-for-byte as is (never
                   re-rendered, normalized or repaired). Fixture locator options are required.
  --p12-preview F  the P12 output preview. Needs --p12-revision (40 hex) and --target
                   RELEASE_ID/LOGICAL_INDEX. F's bytes must equal the Git blob of
                   infra/terraform/examples/v0-serving-v1-preparing.output.preview.json at that
                   revision, read only (git rev-parse / git cat-file) from THIS repository's object
                   store; the blob ID is recorded. Exactly that key is selected: there is no default
                   and no "first" selection, and a missing key is refused (exit 4). The entry's
                   binding_input object alone becomes the render input, re-serialized as
                   json.dumps(obj, ensure_ascii=False, indent=2, separators=(",", ": "),
                   sort_keys=False) in UTF-8 plus one LF, after a strict parse (duplicate keys,
                   NaN, Infinity and non-integer numbers refused); it must parse back equal to the
                   selected object. No field is invented or overridden. The locator is the entry's
                   binding.bucket and binding.key. Checks: binding_input.releaseId and logicalIndex
                   equal the selected key; relative_key ==
                   "vector-index-bindings/v2/bucket=<binding_input.bucket>/index=<binding_input.indexName>/binding.json";
                   key == zone_prefix + "/" + relative_key (key == relative_key when zone_prefix is
                   empty, which the P12 README allows); namespace_prefix, index_name,
                   vector_bucket and expected_definition agree with binding_input.

Fixture locator (with --input or --binding):
  --locator-bucket B --locator-key K --label LOCAL_FIXTURE
                   The same relative-key rule is applied to the VERIFIED binding's bucket and
                   indexName: K must be [<zone_prefix>/]vector-index-bindings/v2/bucket=<bucket>/index=<indexName>/binding.json.

Required in every mode:
  --p7-checkout DIR   a P7 checkout. Its HEAD must equal --p7-revision and its tree must be clean
                      under the same rule as sc_git_dirty (scripts/lib/common.sh, tree_state.py):
                      any tracked difference, staged change, index flag, or untracked file outside
                      the generated-output allowlist (target/ directories, .bsp/) is dirty. Checked
                      before sbt and again after it.
  --p7-revision SHA   the 40-hex P7 revision (pinned producer: 5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131).

Common options:
  --evidence-dir DIR          new run directory (default under SCHOLARCHAIN_EVIDENCE_ROOT)
  --sbt-timeout-seconds N     bound for the sbt classpath query (default 1800, 60..14400)
  --java-timeout-seconds N    bound for each java process (default 120, 10..1800)

Steps (markers `::step:: package-binding <step> START|OK|FAIL|PENDING`):
  source       P13 identity: HEAD (40 hex), dirty flag (sc_git_dirty) and the SHA-256 of this
               script and of every library it uses.
  p7-checkout  HEAD == --p7-revision, clean tree (exit 4 otherwise).
  inputs       copies the input into the run directory; P12 blob check and target selection.
  classpath    sbt -java-home <JDK17> -batch -no-colors --error "export storage/Runtime/fullClasspath",
               run with the P7 checkout as its verified working directory (pwd -P must equal the
               checkout) and with every SCHOLARCHAIN_* variable removed (sc_sbt_env). stdout and
               stderr go to SEPARATE files. sbt's OWN exit status is checked first: non-zero stops
               the run (1, or 124 on timeout) and java is never started. Only then is stdout
               checked against the CLASSPATH RULE; any violation stops before java. The archived
               P7 classpath.txt is never read. The classpath file's SHA-256 is recorded.
  p7-recheck   HEAD and clean tree again after sbt.
  java         <JDK17>/bin/java -version must report version "17...".
  render       (--input and --p12-preview only) java -cp <classpath>
               scholarchain.storage.vectors.IndexBindingTool render <input copy> <new file>.
  verify       IndexBindingTool verify on the exact candidate bytes; the CLI's bytes= and
               sha256: must equal an independent Python length and SHA-256.
  locator      locator rule and target checks on the verified binding.
  package      NEW package directory: binding.json (standalone copy, cmp-identical),
               binding-package.tar (archive rule) and binding-package-manifest.json
               (scholarchain-binding-package-v1).
  readback     extracts the member from the archive just written into a NEW file (refusing
               links, other member types and any name but binding.json), runs P7 verify on it,
               cmp against the standalone copy, and requires the Python length and SHA-256, the
               CLI report and the manifest to agree.
  receipt      only after every check passed: package/handoff-receipt.txt, first line
               HANDOFF_READY. A package directory without that file is NOT a handoff.
Every java and sbt call is an external process; stdout, stderr and the exit status of each are
kept under classpath/ and cli/. sbt runMain is never used.

CLASSPATH RULE (scripts/lib/binding_package.py classpath): stdout is non-empty, at most 1 MiB,
UTF-8, exactly ONE line ending in a single LF, with no CR, whitespace or control character. Split
on ':', every entry is non-empty, absolute, normalized, unique, not a symbolic link, and an
existing directory or regular *.jar file. Entries inside the P7 checkout are exactly
<checkout>/modules/storage/target/scala-3.X.Y/classes and <checkout>/modules/core/target/scala-3.X.Y/classes.
No entry lies under <checkout>/.variants/ and no jar name holds `_2.12` (Scala boundary: storage
is Scala 3 on core; core212 and Scala 2.12 artifacts are refused).

ARCHIVE RULE: uncompressed ustar (Python tarfile USTAR_FORMAT), one member binding.json, regular
file, mode 0644, mtime 0, uid/gid 0, empty uname/gname, bytes exactly the verified binding.

Failure behaviour: any non-zero sbt, render or verify exit (P7: 2 usage, 3 invalid binding, 4 I/O,
5 output conflict, or any other) stops the run with exit 1 (124 on timeout); the P7 exit code is
in the step marker (p7-exit=N) and in cli/<call>.exit. A failing binding is never normalized,
repaired or re-rendered. A failure before the package step leaves no package directory; a failure
at or after it leaves no handoff-receipt.txt. The receipt is the last file written.

Exit codes: 0 HANDOFF_READY, 1 gate failure, 2 usage, 3 missing prerequisite (tool or JDK 17),
4 refused (approval flag, wrong P7 revision, dirty P7 tree, P12 preview not the pinned blob,
missing target key, locator or target inconsistency), 124 timeout.
--yes, -y, --force, -f, --approve and --auto-approve are refused with exit 4.

Evidence labels: LOCAL_FIXTURE (P7 fixture input or binding, local only) and LOCAL_PREVIEW (a
binding rendered from P12 declaration-preview values, which are NOT applied Terraform outputs).
LOCAL_PREVIEW is defined for this script only.
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT, SCHOLARCHAIN_JAVA_HOME (default
  /usr/lib/jvm/java-17-openjdk-amd64). sbt and java run with no SCHOLARCHAIN_* variable; java
  additionally runs without JAVA_TOOL_OPTIONS, _JAVA_OPTIONS and JDK_JAVA_OPTIONS. sbt keeps
  JAVA_OPTS, SBT_OPTS, JAVA_TOOL_OPTIONS and the checkout's .jvmopts/.sbtopts (as package.sh).
Validators: scripts/lib/binding_package.py, scripts/lib/repo_gates.py (evidence-dir),
  scripts/lib/tree_state.py (dirty rule); creation through scripts/lib/new_file.py.
EOF
}

for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init package-binding
sc_refuse_approval_flags "$@"

EVID= P7_IN= P7_REV= INPUT= BINDING= P12_PREVIEW= P12_REV= TARGET= LOC_BUCKET= LOC_KEY= LABEL=
SBT_TIMEOUT=1800 JAVA_TIMEOUT=120
SEEN=" "
pb_set() { # pb_set <option> <variable> <value>: each option at most once
  case "$SEEN" in *" $1 "*) usage >&2; sc_die "$SC_EX_USAGE" "$1 given twice" ;; esac
  SEEN="$SEEN$1 "
  printf -v "$2" '%s' "$3"
}
while [ $# -gt 0 ]; do
  opt=${1%%=*}
  case "$opt" in
    --evidence-dir) var=EVID ;;
    --p7-checkout) var=P7_IN ;;
    --p7-revision) var=P7_REV ;;
    --input) var=INPUT ;;
    --binding) var=BINDING ;;
    --p12-preview) var=P12_PREVIEW ;;
    --p12-revision) var=P12_REV ;;
    --target) var=TARGET ;;
    --locator-bucket) var=LOC_BUCKET ;;
    --locator-key) var=LOC_KEY ;;
    --label) var=LABEL ;;
    --sbt-timeout-seconds) var=SBT_TIMEOUT ;;
    --java-timeout-seconds) var=JAVA_TIMEOUT ;;
    *) usage >&2; printf 'package-binding.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
  if [[ $1 == *=* ]]; then
    val=${1#*=}
    [ -n "$val" ] || sc_die "$SC_EX_USAGE" "$opt needs a value"
    shift
  else
    val=$(sc_arg "$opt" "${2:-}")
    shift 2
  fi
  pb_set "$opt" "$var" "$val"
done

# ---------------------------------------------------------------- argument rules
usage_die() { usage >&2; sc_die "$SC_EX_USAGE" "$1"; }
n=0
for v in "$INPUT" "$BINDING" "$P12_PREVIEW"; do [ -z "$v" ] || n=$((n + 1)); done
[ "$n" -eq 1 ] || usage_die "exactly one of --input, --binding, --p12-preview is required"
[ -n "$P7_IN" ] && [ -n "$P7_REV" ] || usage_die "--p7-checkout and --p7-revision are required"
[[ $P7_REV =~ ^[0-9a-f]{40}$ ]] || usage_die "--p7-revision must be a 40-hex lowercase SHA"
[[ $SBT_TIMEOUT =~ ^[0-9]{1,5}$ ]] && [ "$SBT_TIMEOUT" -ge 60 ] && [ "$SBT_TIMEOUT" -le 14400 ] ||
  usage_die "--sbt-timeout-seconds must be 60..14400"
[[ $JAVA_TIMEOUT =~ ^[0-9]{1,4}$ ]] && [ "$JAVA_TIMEOUT" -ge 10 ] && [ "$JAVA_TIMEOUT" -le 1800 ] ||
  usage_die "--java-timeout-seconds must be 10..1800"
if [ -n "$P12_PREVIEW" ]; then
  MODE=p12-preview
  [ -n "$P12_REV" ] && [ -n "$TARGET" ] || usage_die "--p12-preview needs --p12-revision and --target"
  [[ $P12_REV =~ ^[0-9a-f]{40}$ ]] || usage_die "--p12-revision must be a 40-hex lowercase SHA"
  [ -z "$LOC_BUCKET" ] && [ -z "$LOC_KEY" ] || usage_die "the locator comes from the P12 preview; --locator-bucket/--locator-key are not allowed"
  [ -z "$LABEL" ] || [ "$LABEL" = LOCAL_PREVIEW ] || usage_die "--p12-preview is labelled LOCAL_PREVIEW only"
  LABEL=LOCAL_PREVIEW
else
  if [ -n "$INPUT" ]; then MODE=render-input; else MODE=rendered-binding; fi
  [ -z "$P12_REV" ] && [ -z "$TARGET" ] || usage_die "--p12-revision and --target belong to --p12-preview"
  [ -n "$LOC_BUCKET" ] && [ -n "$LOC_KEY" ] || usage_die "--input and --binding need --locator-bucket and --locator-key"
  [ "$LABEL" = LOCAL_FIXTURE ] || usage_die "--input and --binding need --label LOCAL_FIXTURE"
fi
SC_LABEL=$LABEL
JAVA17=${SCHOLARCHAIN_JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}
P12_PATH=infra/terraform/examples/v0-serving-v1-preparing.output.preview.json
TOOL=scholarchain.storage.vectors.IndexBindingTool

sc_step preflight START
sc_need_tool git "git is required"
sc_need_tool sbt "sbt is required"
sc_need_tool sha256sum "coreutils sha256sum is required"
sc_need_tool cmp "diffutils cmp is required"
[ -x "$JAVA17/bin/java" ] || { sc_step preflight PENDING "JDK-17-missing-at-SCHOLARCHAIN_JAVA_HOME"; exit 3; }
JAVA_HOME_P=$(cd -- "$JAVA17" && pwd -P) || { sc_step preflight PENDING "JDK-17-home-unreadable"; exit 3; }
J=$JAVA_HOME_P/bin/java
sc_step preflight OK "mode=$MODE label=$LABEL"

sc_evidence_init false "$EVID"
printf 'mode: %s\nlabel: %s\n' "$MODE" "$LABEL" >>"$SC_RUN_DIR/EVIDENCE.txt"

# fin <exit> <step> <marker detail> <verdict>: FAIL marker and finish (never a receipt).
fin() { sc_step "$2" FAIL "$3"; sc_finish "$1" "$4"; }

# pb_emit_new <dest> <command...>: the command's stdout becomes a NEW file through new_file.py
# (O_EXCL|O_NOFOLLOW). The destination is removed again only when this call created it (helper
# exit 0) and the command failed. PB_EMIT_RC holds the command's own exit status.
pb_emit_new() {
  local dst=$1 st
  shift
  PB_EMIT_RC=1
  if [ -e "$dst" ] || [ -L "$dst" ]; then return 1; fi
  if "$@" | sc__new_file 360 "$dst"; then st=("${PIPESTATUS[@]}"); else st=("${PIPESTATUS[@]}"); fi
  PB_EMIT_RC=${st[0]}
  [ "${st[1]}" -eq 0 ] || return 1
  [ "${st[0]}" -eq 0 ] && return 0
  rm -f -- "$dst"
  return 1
}

# pb_facts <name> <validator args...>: runs binding_package.py, keeps its stdout in a NEW facts
# file, prints it, and returns the validator's exit status.
pb_facts() {
  local name=$1 rc=0
  shift
  (set -o noclobber; sc_py binding_package "$@" >"$SC_RUN_DIR/facts/$name.facts") || rc=$?
  cat -- "$SC_RUN_DIR/facts/$name.facts" 2>/dev/null || true
  return "$rc"
}
mkdir -m 700 -- "$SC_RUN_DIR/facts" "$SC_RUN_DIR/inputs" "$SC_RUN_DIR/classpath" "$SC_RUN_DIR/cli"

# ---------------------------------------------------------------- source identity (P13)
sc_step source START
HEAD=$(sc_git_head) || fin 1 source git-rev-parse "git rev-parse failed"
[[ $HEAD =~ ^[0-9a-f]{40}$ ]] || fin 1 source head-not-40-hex "HEAD is not a 40-hex SHA"
DIRTY=$(sc_git_dirty)
SRC_FILES=(scripts/package-binding.sh scripts/lib/common.sh scripts/lib/binding_package.py scripts/lib/_sclib.py
  scripts/lib/new_file.py scripts/lib/tree_state.py scripts/lib/repo_gates.py)
SRC_ARGS=()
for f in "${SRC_FILES[@]}"; do
  h=$(sc_sha256 "$SC_ROOT/$f")
  SRC_ARGS+=(--source-file "$f=$h")
  printf 'source-file-sha256: %s %s\n' "$h" "$f" >>"$SC_RUN_DIR/EVIDENCE.txt"
done
printf 'source-commit: %s\nsource-dirty: %s\n' "$HEAD" "$DIRTY" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step source OK "commit=$HEAD dirty=$DIRTY"

# ---------------------------------------------------------------- P7 checkout identity
sc_step p7-checkout START
P7_ROOT=$(cd -- "$P7_IN" 2>/dev/null && pwd -P) || fin 2 p7-checkout not-a-directory "--p7-checkout is not a readable directory"
PB_GIT=(env GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null GIT_ATTR_NOSYSTEM=1
  git -c core.excludesFile=/dev/null -c core.attributesFile=/dev/null -c core.fsmonitor=false
  -c core.untrackedCache=false -c core.ignoreCase=false -c "safe.directory=$P7_ROOT" -C "$P7_ROOT")
# pb_p7_state <phase>: HEAD must be P7_REV and the tree clean, by the sc_git_dirty rule applied
# to the P7 checkout (SC_ROOT and SC_GIT rebound in a subshell only).
pb_p7_state() {
  local top head dirty
  top=$(sc_retry_read git-rev-parse 3 1 30 "${PB_GIT[@]}" rev-parse --show-toplevel </dev/null) ||
    fin 4 "$1" not-a-git-checkout "the P7 checkout is not a Git work tree"
  top=$(cd -- "$top" 2>/dev/null && pwd -P) || fin 4 "$1" toplevel-unreadable "the P7 work tree root is unreadable"
  [ "$top" = "$P7_ROOT" ] || fin 4 "$1" not-toplevel "--p7-checkout must be the work tree root ($top)"
  head=$(sc_retry_read git-rev-parse 3 1 30 "${PB_GIT[@]}" rev-parse --verify HEAD </dev/null) ||
    fin 4 "$1" head-unreadable "the P7 HEAD is unreadable"
  [ "$head" = "$P7_REV" ] || fin 4 "$1" "wrong-revision head=$head" "the P7 checkout HEAD $head is not --p7-revision $P7_REV"
  dirty=$(SC_ROOT=$P7_ROOT; SC_GIT=("${PB_GIT[@]}"); sc_git_dirty) || fin 1 "$1" dirty-check-failed "the P7 dirty check failed"
  case "$dirty" in
    false) ;;
    true) fin 4 "$1" p7-tree-dirty "the P7 checkout is not clean" ;;
    *) fin 1 "$1" dirty-check-failed "the P7 dirty check printed an unexpected value" ;;
  esac
  printf '%s: checkout=%s head=%s dirty=false\n' "$1" "$P7_ROOT" "$head" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$SC_RUN_DIR/EVIDENCE.txt"
}
pb_p7_state p7-checkout
sc_step p7-checkout OK "head=$P7_REV clean"

# ---------------------------------------------------------------- inputs
sc_step inputs START
P12_BLOB= PREVIEW_COPY=
case "$MODE" in
  render-input) INPUT_COPY=$(sc_copy_in "$INPUT" render-input.json) ;;
  rendered-binding) INPUT_COPY=$(sc_copy_in "$BINDING" binding.json) ;;
  p12-preview)
    PREVIEW_COPY=$(sc_copy_in "$P12_PREVIEW" p12-preview.json)
    c=$(sc_retry_read git-rev-parse 3 1 30 "${SC_GIT[@]}" rev-parse --verify --quiet "$P12_REV^{commit}" </dev/null) ||
      fin 4 inputs p12-revision-unknown "the P12 revision is not a commit in this repository's object store"
    [ "$c" = "$P12_REV" ] || fin 4 inputs p12-revision-mismatch "the P12 revision did not resolve to itself"
    P12_BLOB=$(sc_retry_read git-rev-parse 3 1 30 "${SC_GIT[@]}" rev-parse --verify --quiet "$P12_REV:$P12_PATH" </dev/null) ||
      fin 4 inputs p12-path-missing "$P12_PATH does not exist at the P12 revision"
    [[ $P12_BLOB =~ ^([0-9a-f]{40}|[0-9a-f]{64})$ ]] || fin 1 inputs p12-blob-unreadable "the P12 blob ID is malformed"
    otype=$(sc_retry_read git-cat-file 3 1 30 "${SC_GIT[@]}" cat-file -t "$P12_BLOB" </dev/null) ||
      fin 1 inputs p12-type-unreadable "git cat-file -t of the P12 object failed"
    [ "$otype" = blob ] || fin 4 inputs p12-not-blob "the P12 path is not a blob"
    sc_retry_read_to "$SC_RUN_DIR/inputs/p12-preview.git-blob" git-cat-file 3 1 60 "${SC_GIT[@]}" cat-file blob "$P12_BLOB" </dev/null ||
      fin 1 inputs p12-blob-read-failed "git cat-file of the P12 blob failed"
    cmp -s -- "$PREVIEW_COPY" "$SC_RUN_DIR/inputs/p12-preview.git-blob" ||
      fin 4 inputs p12-preview-not-pinned "the --p12-preview bytes differ from $P12_PATH at $P12_REV (blob $P12_BLOB)"
    printf 'p12-revision: %s\np12-path: %s\np12-blob: %s\np12-target: %s\n' "$P12_REV" "$P12_PATH" "$P12_BLOB" "$TARGET" |
      LC_ALL=C tr -c '[:print:]\n' '?' >>"$SC_RUN_DIR/EVIDENCE.txt"
    rc=0
    pb_facts p12-select p12-select --preview "$PREVIEW_COPY" --target "$TARGET" || rc=$?
    [ "$rc" -eq 0 ] || fin "$rc" inputs p12-target-refused "the P12 target was refused"
    sc_facts "$SC_RUN_DIR/facts/p12-select.facts" RELEASE_ID LOGICAL_INDEX LOCATOR_BUCKET LOCATOR_KEY ZONE_PREFIX RELATIVE_KEY
    [ "$SC_F_RELEASE_ID/$SC_F_LOGICAL_INDEX" = "$TARGET" ] || fin 1 inputs target-facts "the selected target facts differ from --target"
    LOC_BUCKET=$SC_F_LOCATOR_BUCKET LOC_KEY=$SC_F_LOCATOR_KEY P12_ZONE=$SC_F_ZONE_PREFIX P12_REL=$SC_F_RELATIVE_KEY
    INPUT_COPY=$SC_RUN_DIR/inputs/render-input.json
    pb_emit_new "$INPUT_COPY" sc_py binding_package p12-input --preview "$PREVIEW_COPY" --target "$TARGET" ||
      fin "$([ "$PB_EMIT_RC" -eq 0 ] && echo 1 || echo "$PB_EMIT_RC")" inputs render-input-not-written "the render input could not be derived from binding_input"
    ;;
esac
INPUT_SHA=$(sc_sha256 "$INPUT_COPY")
printf 'input-copy: %s\ninput-sha256: %s\n' "$INPUT_COPY" "$INPUT_SHA" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step inputs OK "input-sha256=$INPUT_SHA${P12_BLOB:+ p12-blob=$P12_BLOB target=$TARGET}"

# ---------------------------------------------------------------- classpath (sbt, P7 checkout)
sc_step classpath START
# pb_in_p7 <command...>: sc_in_root for the P7 checkout: a subshell whose verified physical
# working directory is P7_ROOT; a failed cd or a mismatch exits 1 and the command never runs.
pb_in_p7() {
  (
    cd -- "$P7_ROOT" 2>/dev/null || { printf 'package-binding: cannot change directory to %s\n' "$P7_ROOT" >&2; exit 1; }
    [ "$(pwd -P)" = "$P7_ROOT" ] || { printf 'package-binding: the working directory is not %s\n' "$P7_ROOT" >&2; exit 1; }
    "$@"
  )
}
CPD=$SC_RUN_DIR/classpath
sc_sbt_env
{
  printf 'sbt-command: sbt -java-home %s -batch -no-colors --error "export storage/Runtime/fullClasspath"\n' "$JAVA_HOME_P"
  printf 'sbt-cwd: %s\n' "$P7_ROOT"
  printf 'sbt-environment: SCHOLARCHAIN_* removed (names only): %s\n' "${SC_SBT_ENV_REMOVED[*]:-none}"
} | LC_ALL=C tr -c '[:print:]\n' '?' >>"$SC_RUN_DIR/EVIDENCE.txt"
rc=0
(set -o noclobber; pb_in_p7 sc_timeout "$SBT_TIMEOUT" "${SC_SBT_ENV[@]}" sbt -java-home "$JAVA_HOME_P" -batch -no-colors --error \
  "export storage/Runtime/fullClasspath" </dev/null >"$CPD/sbt.stdout" 2>"$CPD/sbt.stderr") || rc=$?
(set -o noclobber; printf '%s\n' "$rc" >"$CPD/sbt.exit")
printf 'sbt-exit: %s\n' "$rc" >>"$SC_RUN_DIR/EVIDENCE.txt"
# sbt's OWN status first: java is never started after a failed or timed-out sbt.
if [ "$rc" -ne 0 ]; then
  fin "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" classpath "sbt-exit=$rc java-not-invoked" "the sbt classpath query failed (exit $rc); java was not started"
fi
rc=0
pb_facts classpath classpath --stdout "$CPD/sbt.stdout" --p7-root "$P7_ROOT" || rc=$?
[ "$rc" -eq 0 ] || fin "$rc" classpath "classpath-rule-violated java-not-invoked" "the sbt output violates the classpath rule; java was not started"
sc_facts "$SC_RUN_DIR/facts/classpath.facts" ENTRIES SHA256
CP_SHA=$(sc_sha256 "$CPD/sbt.stdout")
[ "$CP_SHA" = "$SC_F_SHA256" ] || fin 1 classpath "classpath-file-changed java-not-invoked" "the classpath file changed after validation"
CP=$(<"$CPD/sbt.stdout")
[ -n "${CP//[[:space:]]/}" ] || fin 1 classpath "classpath-empty java-not-invoked" "empty classpath"
[ "$(printf '%s\n' "$CP" | sha256sum | cut -d' ' -f1)" = "$CP_SHA" ] || fin 1 classpath "classpath-read-mismatch java-not-invoked" "the classpath read back differs from the validated file"
CP_ENTRIES=$SC_F_ENTRIES
printf 'classpath-file: %s\nclasspath-sha256: %s\nclasspath-entries: %s\n' "$CPD/sbt.stdout" "$CP_SHA" "$CP_ENTRIES" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step classpath OK "entries=$CP_ENTRIES sha256=$CP_SHA"

sc_step p7-recheck START
pb_p7_state p7-recheck
sc_step p7-recheck OK "head=$P7_REV clean"

# ---------------------------------------------------------------- java 17
sc_step java START
PB_JAVA_ENV=(env)
for v in "${SC_SBT_ENV_REMOVED[@]}"; do PB_JAVA_ENV+=(-u "$v"); done
PB_JAVA_ENV+=(-u JAVA_TOOL_OPTIONS -u _JAVA_OPTIONS -u JDK_JAVA_OPTIONS --)
rc=0
(set -o noclobber; cd -- "$SC_RUN_DIR/cli" && sc_timeout "$JAVA_TIMEOUT" "${PB_JAVA_ENV[@]}" "$J" -version </dev/null \
  >"$SC_RUN_DIR/cli/java-version.stdout" 2>"$SC_RUN_DIR/cli/java-version.stderr") || rc=$?
(set -o noclobber; printf '%s\n' "$rc" >"$SC_RUN_DIR/cli/java-version.exit")
[ "$rc" -eq 0 ] || fin "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" java "java-exit=$rc" "java -version failed (exit $rc)"
rc=0
pb_facts java-version java-version --stderr "$SC_RUN_DIR/cli/java-version.stderr" || rc=$?
[ "$rc" -eq 0 ] || fin "$rc" java not-java-17 "the JVM is not Java 17"
sc_facts "$SC_RUN_DIR/facts/java-version.facts" JAVA_VERSION JAVA_VERSION_LINE
printf 'java-binary: %s\njava-version: %s\n' "$J" "$SC_F_JAVA_VERSION" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$SC_RUN_DIR/EVIDENCE.txt"
JAVA_VERSION=$SC_F_JAVA_VERSION JAVA_VERSION_LINE=$SC_F_JAVA_VERSION_LINE
sc_step java OK "version=$JAVA_VERSION binary=$J"

# pb_cli <name> <IndexBindingTool arguments...>: one external JVM; stdout, stderr and the exit
# status go to cli/<name>.{stdout,stderr,exit}. PB_CLI_RC holds the exit status.
pb_cli() {
  local name=$1 base=$SC_RUN_DIR/cli/$1 rc=0
  shift
  printf 'cli-%s: %s -cp <classpath sha256 %s> %s %s\n' "$name" "$J" "$CP_SHA" "$TOOL" "$*" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$SC_RUN_DIR/EVIDENCE.txt"
  (set -o noclobber; cd -- "$SC_RUN_DIR/cli" && sc_timeout "$JAVA_TIMEOUT" "${PB_JAVA_ENV[@]}" "$J" -cp "$CP" "$TOOL" "$@" </dev/null \
    >"$base.stdout" 2>"$base.stderr") || rc=$?
  (set -o noclobber; printf '%s\n' "$rc" >"$base.exit")
  printf 'cli-%s-exit: %s\n' "$name" "$rc" >>"$SC_RUN_DIR/EVIDENCE.txt"
  PB_CLI_RC=$rc
}
cli_fail_exit() { [ "$1" -eq 124 ] && echo 124 || echo 1; }

# ---------------------------------------------------------------- render (input and P12 modes)
if [ "$MODE" = rendered-binding ]; then
  CANDIDATE=$INPUT_COPY
  sc_step render OK "skipped: --binding is packaged as is"
else
  sc_step render START
  mkdir -m 700 -- "$SC_RUN_DIR/render"
  CANDIDATE=$SC_RUN_DIR/render/binding.json
  pb_cli render render "$INPUT_COPY" "$CANDIDATE"
  [ "$PB_CLI_RC" -eq 0 ] || fin "$(cli_fail_exit "$PB_CLI_RC")" render "p7-exit=$PB_CLI_RC" "P7 render failed (exit $PB_CLI_RC); no package"
  rc=0
  pb_facts render-report cli-report --command render --path "$CANDIDATE" --stdout "$SC_RUN_DIR/cli/render.stdout" --stderr "$SC_RUN_DIR/cli/render.stderr" || rc=$?
  [ "$rc" -eq 0 ] || fin "$rc" render report-refused "the P7 render report was refused; no package"
  sc_facts "$SC_RUN_DIR/facts/render-report.facts" CLI_BYTES CLI_SHA256
  R_BYTES=$SC_F_CLI_BYTES R_SHA=$SC_F_CLI_SHA256
  sc_step render OK "CREATED bytes=$R_BYTES $R_SHA"
fi

# ---------------------------------------------------------------- verify the candidate bytes
sc_step verify START
pb_cli verify verify "$CANDIDATE"
[ "$PB_CLI_RC" -eq 0 ] || fin "$(cli_fail_exit "$PB_CLI_RC")" verify "p7-exit=$PB_CLI_RC" "P7 verify failed (exit $PB_CLI_RC); no package, no receipt"
rc=0
pb_facts verify-report cli-report --command verify --path "$CANDIDATE" --stdout "$SC_RUN_DIR/cli/verify.stdout" --stderr "$SC_RUN_DIR/cli/verify.stderr" || rc=$?
[ "$rc" -eq 0 ] || fin "$rc" verify report-refused "the P7 verify report was refused; no package"
sc_facts "$SC_RUN_DIR/facts/verify-report.facts" CLI_BYTES CLI_SHA256
V_BYTES=$SC_F_CLI_BYTES V_SHA=$SC_F_CLI_SHA256
rc=0
pb_facts candidate-digest digest --file "$CANDIDATE" || rc=$?
[ "$rc" -eq 0 ] || fin "$rc" verify digest-failed "the candidate could not be digested"
sc_facts "$SC_RUN_DIR/facts/candidate-digest.facts" BYTES SHA256
[ "$SC_F_BYTES" = "$V_BYTES" ] && [ "$SC_F_SHA256" = "$V_SHA" ] ||
  fin 1 verify digest-mismatch "the CLI report ($V_BYTES $V_SHA) differs from Python ($SC_F_BYTES $SC_F_SHA256)"
if [ "$MODE" != rendered-binding ]; then
  [ "$R_BYTES" = "$V_BYTES" ] && [ "$R_SHA" = "$V_SHA" ] || fin 1 verify render-verify-mismatch "render and verify reports differ"
fi
sc_step verify OK "bytes=$V_BYTES $V_SHA"

# ---------------------------------------------------------------- locator and target
sc_step locator START
EXP=()
if [ "$MODE" = p12-preview ]; then EXP=(--expect-release-id "${TARGET%%/*}" --expect-logical-index "${TARGET#*/}"); fi
rc=0
pb_facts locator binding-check --binding "$CANDIDATE" --locator-bucket "$LOC_BUCKET" --locator-key "$LOC_KEY" "${EXP[@]}" || rc=$?
[ "$rc" -eq 0 ] || fin "$rc" locator locator-refused "locator or target inconsistent with the verified binding; no package"
sc_facts "$SC_RUN_DIR/facts/locator.facts" RELEASE_ID LOGICAL_INDEX VECTOR_BUCKET INDEX_NAME ZONE_PREFIX RELATIVE_KEY
if [ "$MODE" = p12-preview ]; then
  [ "$SC_F_ZONE_PREFIX" = "$P12_ZONE" ] && [ "$SC_F_RELATIVE_KEY" = "$P12_REL" ] ||
    fin 4 locator p12-locator-mismatch "the verified binding's locator differs from the P12 entry"
fi
B_RID=$SC_F_RELEASE_ID B_LIDX=$SC_F_LOGICAL_INDEX B_VB=$SC_F_VECTOR_BUCKET B_IX=$SC_F_INDEX_NAME B_ZONE=$SC_F_ZONE_PREFIX B_REL=$SC_F_RELATIVE_KEY
sc_step locator OK "target=$B_RID/$B_LIDX bucket=$LOC_BUCKET key=$LOC_KEY"

# ---------------------------------------------------------------- package
sc_step package START
PKG=$SC_RUN_DIR/package
mkdir -m 700 -- "$PKG" || fin 4 package package-dir-exists "the package directory exists"
STANDALONE=$PKG/binding.json
ARCHIVE=$PKG/binding-package.tar
MANIFEST=$PKG/binding-package-manifest.json
RECEIPT=$PKG/handoff-receipt.txt
sc_copy_new "$CANDIDATE" "$STANDALONE" || fin 1 package standalone-copy "the standalone copy could not be created"
cmp -s -- "$CANDIDATE" "$STANDALONE" || fin 1 package standalone-differs "the standalone copy differs from the verified bytes"
pb_emit_new "$ARCHIVE" sc_py binding_package archive-create --member-file "$STANDALONE" --expect-bytes "$V_BYTES" --expect-sha256 "$V_SHA" ||
  fin 1 package "archive-create-failed rc=$PB_EMIT_RC" "the archive could not be created"
P12_ARGS=()
if [ "$MODE" = p12-preview ]; then
  P12_ARGS=(--p12-revision "$P12_REV" --p12-blob "$P12_BLOB" --p12-target "$TARGET" --p12-preview "$PREVIEW_COPY")
fi
pb_emit_new "$MANIFEST" sc_py binding_package manifest-build --label "$LABEL" --created-at "$(sc_now)" --mode "$MODE" \
  --archive "$ARCHIVE" --standalone "$STANDALONE" --input-file "$INPUT_COPY" --cli-bytes "$V_BYTES" --cli-sha256 "$V_SHA" \
  --locator-bucket "$LOC_BUCKET" --locator-key "$LOC_KEY" "--zone-prefix=$B_ZONE" --relative-key "$B_REL" \
  --release-id "$B_RID" --logical-index "$B_LIDX" --vector-bucket "$B_VB" --index-name "$B_IX" \
  --p7-revision "$P7_REV" --p7-checkout "$P7_ROOT" --classpath-file "$CPD/sbt.stdout" --classpath-sha256 "$CP_SHA" \
  --classpath-entries "$CP_ENTRIES" --java-home "$JAVA_HOME_P" --java-binary "$J" --java-version "$JAVA_VERSION" \
  "--java-version-line=$JAVA_VERSION_LINE" "${P12_ARGS[@]}" --p13-head "$HEAD" --p13-dirty "$DIRTY" "${SRC_ARGS[@]}" ||
  fin 1 package "manifest-build-failed rc=$PB_EMIT_RC" "the package manifest could not be built"
rc=0
pb_facts manifest manifest-check --manifest "$MANIFEST" --archive "$ARCHIVE" --standalone "$STANDALONE" --label "$LABEL" || rc=$?
[ "$rc" -eq 0 ] || fin 1 package manifest-refused "the package manifest does not describe the package"
sc_facts "$SC_RUN_DIR/facts/manifest.facts" ARCHIVE_SHA256 MEMBER_BYTES MEMBER_SHA256
M_ARCHIVE_SHA=$SC_F_ARCHIVE_SHA256
[ "$M_ARCHIVE_SHA" = "$(sc_sha256 "$ARCHIVE")" ] && [ "$SC_F_MEMBER_BYTES" = "$V_BYTES" ] && [ "$SC_F_MEMBER_SHA256" = "$V_SHA" ] ||
  fin 1 package manifest-mismatch "the manifest disagrees with the archive or the verified bytes"
MANIFEST_SHA=$(sc_sha256 "$MANIFEST")
printf 'package-dir: %s\narchive-sha256: %s\nmanifest-sha256: %s\n' "$PKG" "$M_ARCHIVE_SHA" "$MANIFEST_SHA" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step package OK "archive-sha256=$M_ARCHIVE_SHA manifest-sha256=$MANIFEST_SHA"

# ---------------------------------------------------------------- read back from the package
sc_step readback START
mkdir -m 700 -- "$SC_RUN_DIR/readback"
READBACK=$SC_RUN_DIR/readback/binding.json
pb_emit_new "$READBACK" sc_py binding_package archive-extract --archive "$ARCHIVE" --expect-archive-sha256 "$M_ARCHIVE_SHA" ||
  fin 1 readback "extract-refused rc=$PB_EMIT_RC" "the archive member could not be extracted; no receipt"
pb_cli verify-readback verify "$READBACK"
[ "$PB_CLI_RC" -eq 0 ] || fin "$(cli_fail_exit "$PB_CLI_RC")" readback "p7-exit=$PB_CLI_RC" "P7 verify of the read-back member failed (exit $PB_CLI_RC); no receipt"
rc=0
pb_facts readback-report cli-report --command verify --path "$READBACK" --stdout "$SC_RUN_DIR/cli/verify-readback.stdout" --stderr "$SC_RUN_DIR/cli/verify-readback.stderr" || rc=$?
[ "$rc" -eq 0 ] || fin 1 readback report-refused "the read-back verify report was refused; no receipt"
sc_facts "$SC_RUN_DIR/facts/readback-report.facts" CLI_BYTES CLI_SHA256
RB_BYTES=$SC_F_CLI_BYTES RB_SHA=$SC_F_CLI_SHA256
cmp -- "$STANDALONE" "$READBACK" >>"$SC_RUN_DIR/readback/cmp.log" 2>&1 || fin 1 readback cmp-differs "the read-back member differs from the standalone copy; no receipt"
rc=0
pb_facts readback-digest digest --file "$READBACK" || rc=$?
[ "$rc" -eq 0 ] || fin 1 readback digest-failed "the read-back member could not be digested; no receipt"
sc_facts "$SC_RUN_DIR/facts/readback-digest.facts" BYTES SHA256
[ "$SC_F_BYTES" = "$RB_BYTES" ] && [ "$SC_F_SHA256" = "$RB_SHA" ] && [ "$RB_BYTES" = "$V_BYTES" ] && [ "$RB_SHA" = "$V_SHA" ] ||
  fin 1 readback digest-mismatch "Python ($SC_F_BYTES $SC_F_SHA256), the CLI ($RB_BYTES $RB_SHA) and the package ($V_BYTES $V_SHA) disagree; no receipt"
rc=0
pb_facts manifest-readback manifest-check --manifest "$MANIFEST" --archive "$ARCHIVE" --standalone "$STANDALONE" --label "$LABEL" \
  --readback "$READBACK" --cli-bytes "$RB_BYTES" --cli-sha256 "$RB_SHA" || rc=$?
[ "$rc" -eq 0 ] || fin 1 readback manifest-readback-refused "the manifest does not match the read-back member; no receipt"
[ "$(sc_sha256 "$MANIFEST")" = "$MANIFEST_SHA" ] && [ "$(sc_sha256 "$ARCHIVE")" = "$M_ARCHIVE_SHA" ] ||
  fin 1 readback package-changed "the package changed during read-back; no receipt"
sc_step readback OK "member=binding.json bytes=$RB_BYTES $RB_SHA cmp=identical"

# ---------------------------------------------------------------- receipt (last file written)
sc_step receipt START
pb_receipt() {
  printf 'HANDOFF_READY\n'
  printf 'schema: scholarchain-binding-handoff-receipt-v1\n'
  printf 'evidence-label: %s\n' "$LABEL"
  printf 'scope: P13 local packaging only; not published. P14 publishes create-only under separate authorization; no object version identifier is recorded or required.\n'
  printf 'package-dir: %s\n' "$PKG"
  printf 'manifest: %s\nmanifest-sha256: %s\n' "$MANIFEST" "$MANIFEST_SHA"
  printf 'archive: %s\narchive-sha256: %s\nmember: binding.json\n' "$ARCHIVE" "$M_ARCHIVE_SHA"
  printf 'binding-bytes: %s\nbinding-sha256: %s\n' "$V_BYTES" "$V_SHA"
  printf 'locator-bucket: %s\nlocator-key: %s\n' "$LOC_BUCKET" "$LOC_KEY"
  printf 'release-id: %s\nlogical-index: %s\n' "$B_RID" "$B_LIDX"
  printf 'p7-revision: %s\n' "$P7_REV"
  [ "$MODE" != p12-preview ] || printf 'p12-revision: %s\np12-blob: %s\n' "$P12_REV" "$P12_BLOB"
  printf 'p13-head: %s\np13-dirty: %s\n' "$HEAD" "$DIRTY"
  printf 'created-at: %s\n' "$(sc_now)"
}
pb_emit_new "$RECEIPT" pb_receipt || fin 1 receipt receipt-not-written "the receipt could not be written"
printf 'receipt: %s\nreceipt-sha256: %s\n' "$RECEIPT" "$(sc_sha256 "$RECEIPT")" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step receipt OK "HANDOFF_READY receipt=$RECEIPT"
printf 'HANDOFF_READY package=%s binding-bytes=%s binding-%s target=%s/%s locator=%s/%s\n' "$PKG" "$V_BYTES" "$V_SHA" "$B_RID" "$B_LIDX" "$LOC_BUCKET" "$LOC_KEY"
sc_finish 0 "HANDOFF_READY (P13 local package; not published)"
