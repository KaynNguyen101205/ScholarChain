# shellcheck shell=bash
# scripts/lib/common.sh: shared helpers for the ScholarChain automation scripts.
# Sourced, never executed. Every script sets `set -Eeuo pipefail` before sourcing this file.
#
# Contract (all scripts):
# - Noninteractive. Nothing reads from a terminal.
# - Step markers on stdout: "::step:: <script> <step> START|OK|FAIL|PENDING|SKIP-NOT-ALLOWED [detail]".
# - Exit codes: 0 ok, 1 gate failure, 2 usage, 3 missing prerequisite or pending dependency,
#   4 refused by safety or approval, 124 timeout.
# - Evidence labels: DRY_RUN (validated only, nothing executed), LOCAL_FIXTURE (executed locally or
#   against loopback fixtures, no cloud resource), REAL_INTEGRATED (against real deployed or cloud
#   resources). Every evidence file this library creates starts with an evidence-label header.
# - Evidence lives outside tracked source: --evidence-dir DIR (a new run directory) or
#   ${SCHOLARCHAIN_EVIDENCE_ROOT}/<script>/<run-id>. An existing run directory is never reused.
# - Every external tool call is bounded by `timeout`. Only the reads listed in SC_RETRYABLE are
#   retried.
# - Decisions live in the pure validators under scripts/lib/*.py, run as `python3 -I -B`.
#   No configuration or manifest value is ever executed as a command.

SC_EX_OK=0
SC_EX_GATE=1
SC_EX_USAGE=2
SC_EX_PENDING=3
SC_EX_REFUSED=4
SC_EX_TIMEOUT=124

# Idempotent reads that may be retried. Nothing else is retried.
SC_RETRYABLE=" git-rev-parse git-status git-ls-files git-ls-tree git-cat-file http-get-health http-get-metrics aws-sts-identity tf-show tf-output-read ecs-describe "

# Directory of this library, fixed when it is sourced (helpers below need it even before sc_init).
SC__COMMON_LIB=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)

sc_init() { # sc_init <script name>
  SC_SCRIPT=$1
  SC_LIB=$SC__COMMON_LIB
  SC_ROOT=$(cd "$SC_LIB/../.." && pwd -P)
  SC_PY=(python3 -I -B)
  SC_STEP=init
  SC_RUN_DIR=
  SC_LABEL=${SC_LABEL:-DRY_RUN}
  umask 077
  # S-2: HEAD, dirty and ancestry facts must describe THIS repository. Variables that point Git
  # at another repository, index, object store or alternates, that inject configuration
  # (GIT_CONFIG_GLOBAL and GIT_CONFIG_SYSTEM included), that turn pathspec magic off or on, or
  # that substitute objects are removed; replace refs are ignored; status takes no index lock.
  unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_ALTERNATE_OBJECT_DIRECTORIES \
    GIT_COMMON_DIR GIT_NAMESPACE GIT_CEILING_DIRECTORIES GIT_DISCOVERY_ACROSS_FILESYSTEM \
    GIT_CONFIG GIT_CONFIG_PARAMETERS GIT_CONFIG_COUNT GIT_CONFIG_GLOBAL GIT_CONFIG_SYSTEM \
    GIT_REPLACE_REF_BASE GIT_GRAFT_FILE GIT_SHALLOW_FILE GIT_EXTERNAL_DIFF GIT_DIFF_OPTS GIT_PREFIX \
    GIT_LITERAL_PATHSPECS GIT_GLOB_PATHSPECS GIT_NOGLOB_PATHSPECS GIT_ICASE_PATHSPECS
  export GIT_NO_REPLACE_OBJECTS=1 GIT_OPTIONAL_LOCKS=0
  # PLN-24/25/28: every Git read of this library runs through SC_GIT, with NO system or global
  # configuration (GIT_CONFIG_NOSYSTEM, GIT_CONFIG_GLOBAL=/dev/null, which also skips
  # $XDG_CONFIG_HOME/git/config), no system attributes, and command-line overrides that win over
  # any remaining (repository-local) value: no excludes file (this also disables the per-user
  # default $XDG_CONFIG_HOME/git/ignore or $HOME/.config/git/ignore), no attributes file, no
  # file-system monitor, no untracked cache, and case-sensitive path matching (a repository
  # core.ignoreCase=true would let an untracked Build.sbt hide behind a tracked build.sbt).
  # Repository-local configuration ($GIT_DIR/config, config.worktree, its includes) and
  # $GIT_DIR/info/attributes still apply to these reads; sc_git_dirty therefore decides
  # tracked content without Git (scripts/lib/tree_state.py), see below.
  # safe.directory=$SC_ROOT: dropping the global configuration also drops the operator's
  # safe.directory entries, so a repository owned by another uid would fail every read. Git's
  # ownership check protects nothing extra here: these scripts run the repository's own build
  # code (sbt, terraform) anyway. Child tools (terraform, aws, sbt) keep the operator's own Git
  # configuration; only these reads are pinned.
  SC_GIT=(env GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null GIT_ATTR_NOSYSTEM=1
    git -c core.excludesFile=/dev/null -c core.attributesFile=/dev/null -c core.fsmonitor=false
    -c core.untrackedCache=false -c core.ignoreCase=false -c "safe.directory=$SC_ROOT" -C "$SC_ROOT")
  trap 'sc__on_err $? $LINENO' ERR
  command -v python3 >/dev/null 2>&1 || {
    printf '::step:: %s preflight PENDING python3-missing\n' "$SC_SCRIPT"
    exit "$SC_EX_PENDING"
  }
  command -v timeout >/dev/null 2>&1 || {
    printf '::step:: %s preflight PENDING timeout-missing\n' "$SC_SCRIPT"
    exit "$SC_EX_PENDING"
  }
}

sc__on_err() {
  local rc=$1 line=$2
  trap - ERR
  printf '::step:: %s %s FAIL unexpected-error rc=%s line=%s\n' "$SC_SCRIPT" "$SC_STEP" "$rc" "$line"
  [ -n "${SC_RUN_DIR:-}" ] && [ -d "$SC_RUN_DIR" ] &&
    printf '::step:: %s %s FAIL unexpected-error rc=%s line=%s\n' "$SC_SCRIPT" "$SC_STEP" "$rc" "$line" >>"$SC_RUN_DIR/steps.log"
  exit "$SC_EX_GATE"
}

sc_step() { # sc_step <step> <STATUS> [detail...]
  local step=$1 status=$2
  shift 2
  case "$status" in START | OK | FAIL | PENDING | SKIP-NOT-ALLOWED) ;; *) status=FAIL ;; esac
  SC_STEP=$step
  local line="::step:: $SC_SCRIPT $step $status${*:+ $*}"
  printf '%s\n' "$line"
  if [ -n "${SC_RUN_DIR:-}" ] && [ -d "$SC_RUN_DIR" ]; then printf '%s\n' "$line" >>"$SC_RUN_DIR/steps.log"; fi
}

sc_die() { # sc_die <exit code> <message>
  printf '%s: %s\n' "${SC_SCRIPT:-script}" "$2" >&2
  exit "$1"
}

# A yes or force flag is never approval. Scripts call this on their raw arguments first.
sc_refuse_approval_flags() {
  local a
  for a in "$@"; do
    case "$a" in
      -y | -f | --yes | --yes=* | --force | --force=* | --approve | --approve=* | --approved | --approved=* | --auto-approve | --auto-approve=* | --assume-yes)
        printf '::step:: %s arguments FAIL approval-flag-refused\n' "${SC_SCRIPT:-script}"
        sc_die "$SC_EX_REFUSED" "$a is not approval. Approval is a scholarchain-approval-v1 record passed with --approval."
        ;;
    esac
  done
}

sc_need_tool() { # sc_need_tool <tool> <pending reason>
  command -v "$1" >/dev/null 2>&1 && return 0
  sc_step preflight PENDING "$1-missing $2"
  exit "$SC_EX_PENDING"
}

sc_timeout() { # sc_timeout <seconds> <command...>; maps a kill after the grace period to 124
  local secs=$1 rc=0
  shift
  timeout --kill-after=10 "$secs" "$@" || rc=$?
  [ "$rc" -eq 137 ] && rc=$SC_EX_TIMEOUT
  return "$rc"
}

# sc_in_root <command...>: runs a command (a function such as sc_timeout, or a program) in a
# subshell whose working directory is SC_ROOT, and returns its exit status (N-6). sc_init does
# NOT change directory, so every other step keeps the caller's working directory and the
# meaning of any relative path the caller passed. Only tools that resolve something against
# their working directory need this, and every such call in scripts/** goes through it:
#   sbt         reads build.sbt, project/, .jvmopts, .sbtopts and .sbt-version from its working
#               directory and writes the markTestRun marker there; run elsewhere it builds and
#               tests ANOTHER tree (check.sh sbt-check, every sbt call of package.sh);
#   shellcheck  resolves the relative `# shellcheck source=scripts/lib/common.sh` directives
#               against its working directory (check.sh shellcheck gate).
# The others need no directory: Git runs through SC_GIT (-C SC_ROOT), terraform through
# -chdir=<absolute root>, the validators and hooks get absolute paths (python3 -I puts no
# working directory on sys.path), and aws, curl, docker and gitleaks (--source SC_ROOT) read no
# file relative to it.
# The directory is checked (pwd -P must equal SC_ROOT, a physical path) before the command runs;
# a failed cd or a mismatch exits 1 and the command never runs. Callers record SC_ROOT in their
# log as `# cwd: <SC_ROOT>`.
sc_in_root() {
  (
    cd -- "$SC_ROOT" 2>/dev/null || {
      printf '%s: cannot change directory to %s\n' "${SC_SCRIPT:-script}" "$SC_ROOT" >&2
      exit "$SC_EX_GATE"
    }
    [ "$(pwd -P)" = "$SC_ROOT" ] || {
      printf '%s: the working directory is not %s\n' "${SC_SCRIPT:-script}" "$SC_ROOT" >&2
      exit "$SC_EX_GATE"
    }
    "$@"
  )
}

# sc_sbt_env: sets SC_SBT_ENV to the command prefix `env -u NAME ... --` that removes EVERY
# variable whose name starts with SCHOLARCHAIN_ from a child's environment, and SC_SBT_ENV_REMOVED
# to those names (names only, never values). N-5: the repository's own code reads SCHOLARCHAIN_*
# configuration (modules/core EnvironmentTable, owner domain-engineer); a script variable such
# as SCHOLARCHAIN_EVIDENCE_ROOT or SCHOLARCHAIN_JAVA_HOME that reaches sbt fails the hadoop
# supervised-run test (CONFIG_REFUSED) and silently CANCELS ConfigLoaderSpec's isolation test in
# core and core212. Every sbt call in scripts/** runs behind this prefix. Operator variables the
# scripts do not own are removed too: whatever they are, the build and its tests must not see
# them. Names come from `env -0`, not from bash, because bash passes an environment entry
# whose name is not a shell identifier (SCHOLARCHAIN_A-B) to children without listing it.
# Fails closed: the prefixed environment is re-read and must hold no such name.
# terraform, aws and docker are NOT wrapped: they read only their own prefixes (TF_*, TF_VAR_*,
# AWS_*, DOCKER_*), and none of them loads repository code that consults SCHOLARCHAIN_*.
sc_sbt_env() {
  local kv seen=()
  SC_SBT_ENV=(env)
  SC_SBT_ENV_REMOVED=()
  mapfile -t -d '' seen < <(env -0)
  [ "${#seen[@]}" -gt 0 ] || sc_die "$SC_EX_GATE" "internal: the environment could not be read"
  for kv in "${seen[@]}"; do
    case "$kv" in SCHOLARCHAIN_*=*)
      SC_SBT_ENV+=(-u "${kv%%=*}")
      SC_SBT_ENV_REMOVED+=("${kv%%=*}")
      ;;
    esac
  done
  SC_SBT_ENV+=(--)
  seen=()
  mapfile -t -d '' seen < <("${SC_SBT_ENV[@]}" env -0)
  [ "${#seen[@]}" -gt 0 ] || sc_die "$SC_EX_GATE" "internal: the scrubbed environment could not be read"
  for kv in "${seen[@]}"; do
    case "$kv" in SCHOLARCHAIN_*) sc_die "$SC_EX_GATE" "internal: a SCHOLARCHAIN_ variable survived the scrub for sbt" ;; esac
  done
}

sc_retry_read() { # sc_retry_read <read name> <attempts> <delay seconds> <timeout seconds> <command...>
  local name=$1 attempts=$2 delay=$3 secs=$4 i=1 rc=0
  shift 4
  [[ $SC_RETRYABLE == *" $name "* ]] || sc_die "$SC_EX_GATE" "internal: $name is not a listed idempotent read"
  while :; do
    rc=0
    sc_timeout "$secs" "$@" || rc=$?
    [ "$rc" -eq 0 ] && return 0
    [ "$i" -ge "$attempts" ] && return "$rc"
    i=$((i + 1))
    sleep "$delay"
  done
}

# sc_retry_read_to <output file> <read name> <attempts> <delay seconds> <timeout seconds> <command...>
# Like sc_retry_read, but stdout goes to a file and never accumulates across attempts (F-5).
# Each attempt writes a NEW file <output>.attempt-<n>: the command's stdout is piped into
# sc__new_file, whose single O_CREAT|O_EXCL|O_NOFOLLOW open fails on ANY existing path (regular
# file, link to anything, FIFO, device), so nothing pre-existing is ever written (CPY-09).
# A failed attempt's file is deleted; only the successful attempt's file becomes <output>, by a
# hard link (ln -T: <output> is never treated as a directory to link into) that fails if
# <output> exists, so <output> is never partial and never overwritten.
# N-4: this function removes an attempt file only after sc__new_file exited 0 for it, which
# means that call created it (O_EXCL). After a helper failure, timeout or kill it removes
# nothing: the helper removes what it created itself (see scripts/lib/new_file.py), except a
# file that remains after 124 or SIGKILL (see sc__new_file): it stays at <output>.attempt-<n>
# and is never linked to <output> (every caller keeps <output> in a private mktemp directory).
sc_retry_read_to() {
  local out=$1 name=$2 attempts=$3 delay=$4 secs=$5 i=1 rc wrc part st
  shift 5
  [[ $SC_RETRYABLE == *" $name "* ]] || sc_die "$SC_EX_GATE" "internal: $name is not a listed idempotent read"
  if [ -e "$out" ] || [ -L "$out" ]; then return 1; fi
  while :; do
    part=$out.attempt-$i
    if sc_timeout "$secs" "$@" | sc__new_file "$((secs + 30))" "$part"; then st=("${PIPESTATUS[@]}"); else st=("${PIPESTATUS[@]}"); fi
    rc=${st[0]} wrc=${st[1]}
    # The helper removes what it created on its own failure or on SIGTERM/SIGINT/SIGHUP, and
    # creates nothing when the path existed, so after a helper failure nothing is removed here
    # (a file left after 124 or SIGKILL is not known to be this call's; see sc__new_file).
    [ "$wrc" -eq 0 ] || return 1
    if [ "$rc" -eq 0 ]; then
      ln -T -- "$part" "$out" || { rm -f -- "$part"; return 1; }
      rm -f -- "$part"
      return 0
    fi
    rm -f -- "$part"
    [ "$i" -ge "$attempts" ] && return "$rc"
    i=$((i + 1))
    sleep "$delay"
  done
}

sc_py() { # sc_py <validator> <args...>: runs scripts/lib/<validator>.py, bounded
  sc_timeout 300 "${SC_PY[@]}" "$SC_LIB/$1.py" "${@:2}"
}

# sc_facts <file> <KEY...>: loads KEY=VALUE lines written by a validator into SC_F_<KEY>.
# Only the named keys are accepted, and each value must be printable without line breaks.
sc_facts() {
  local file=$1 k v want
  shift
  for want in "$@"; do printf -v "SC_F_$want" '%s' ''; done
  while IFS='=' read -r k v; do
    for want in "$@"; do
      if [ "$k" = "$want" ]; then
        case "$v" in *[$'\001'-$'\037']*) sc_die "$SC_EX_GATE" "validator value for $k has a control character" ;; esac
        printf -v "SC_F_$k" '%s' "$v"
      fi
    done
  done <"$file"
}

sc_now() { date -u +%Y-%m-%dT%H:%M:%SZ; }
sc_stamp() { date -u +%Y%m%dT%H%M%SZ; }
sc_rand_hex() { od -An -tx1 -N"$1" /dev/urandom | tr -d ' \n'; }
sc_sha256() { sha256sum -- "$1" | cut -d' ' -f1; }

sc_git_head() {
  local top
  # S-2: the repository Git finds from SC_ROOT must be SC_ROOT itself, not an enclosing one.
  top=$(sc_retry_read git-rev-parse 3 1 30 "${SC_GIT[@]}" rev-parse --show-toplevel </dev/null) || return 1
  top=$(cd "$top" 2>/dev/null && pwd -P) || return 1
  if [ "$top" != "$SC_ROOT" ]; then
    printf '%s: the Git work tree is %s, not this repository %s\n' "$SC_SCRIPT" "$top" "$SC_ROOT" >&2
    return 1
  fi
  sc_retry_read git-rev-parse 3 1 30 "${SC_GIT[@]}" rev-parse --verify HEAD </dev/null
}

# Generated build outputs that may exist, untracked, in a clean tree (N-1). This is the ONLY
# exception to "every untracked file is dirty"; no ignore rule of any kind is consulted. The
# list is exact and was derived from this repository:
#   target/                           the root project (build.sbt: root .in(file(".")))
#   <base>/target/                    every sbt project base in build.sbt: modules/core,
#                                     .variants/core212, modules/hadoop,
#                                     modules/entity-resolution, modules/spark, modules/storage,
#                                     modules/rag, modules/services, tests/contracts
#   .variants/*/target/               generated variant bases (one directory level)
#   project/target/                   the compiled sbt build definition
#   project/project/target/           the compiled meta-build
#   .bsp/                             sbt's build-server connection file
#   infra/terraform/**/.terraform/    terraform init (providers and module copies)
#   SC_GIT_MARKER                     the sbt markTestRun marker under .claude/, as a regular
#                                     file only (checked in sc_git_dirty, not by a pathspec,
#                                     which would also exclude a directory of that name and
#                                     everything below it)
# Each entry is an exclude pathspec with glob magic: "*" stays inside one directory level, and
# "<dir>/**" excludes only paths below <dir>/, so a file or symbolic link NAMED target is still
# dirty; Git lists a symbolic-link directory as one untracked path, so that is dirty too.
# Not allowlisted, so dirty when present: IDE directories (.idea/, .metals/, .bloop/, .vscode/:
# sbt does not need them, and .bloop/ holds build definitions an IDE build can run),
# __pycache__/ and *.pyc (python3 -B still READS bytecode next to scripts/lib), every *.sbt or
# resource file in any directory (sbt reads them, and .gitignore can ignore them: .variants/
# entirely, credential-named resources), src/universal/ (Docker stage input), Terraform
# variable, state and lock files, and any new project base until it is added here. A project
# base added to build.sbt without an entry here makes every built tree dirty: that fails
# closed and needs an infra-engineer change to this list.
# RESIDUAL RISK: allowlisted directories are generated caches that a later run reads back, so
# they are poisonable without making the tree dirty. project/target/ and
# project/project/target/ hold the compiled build definition sbt may reuse; <base>/target/
# holds classes an incremental compile may reuse and the jars package.sh records;
# infra/terraform/**/.terraform/ holds provider binaries and copies of module source that
# terraform plan and apply load. The dirty flag does not cover their content. Mitigation lies
# outside this rule: a fresh checkout (or sbt clean and a removed .terraform/) before an
# approved package or plan, provider checksums pinned in the committed .terraform.lock.hcl,
# and the reviewed plan checksum that deploy.sh binds.
SC_GIT_GENERATED=(
  ':(exclude,glob)target/**'
  ':(exclude,glob)modules/core/target/**'
  ':(exclude,glob).variants/core212/target/**'
  ':(exclude,glob)modules/hadoop/target/**'
  ':(exclude,glob)modules/entity-resolution/target/**'
  ':(exclude,glob)modules/spark/target/**'
  ':(exclude,glob)modules/storage/target/**'
  ':(exclude,glob)modules/rag/target/**'
  ':(exclude,glob)modules/services/target/**'
  ':(exclude,glob)tests/contracts/target/**'
  ':(exclude,glob).variants/*/target/**'
  ':(exclude,glob)project/target/**'
  ':(exclude,glob)project/project/target/**'
  ':(exclude,glob).bsp/**'
  ':(exclude,glob)infra/terraform/**/.terraform/**'
)
SC_GIT_MARKER=.claude/.last-test-run

# sc_git_dirty: prints true or false. The tree is dirty when ANY of these holds (S-2, N-1, N-3):
#  1. tracked state differs from HEAD, decided WITHOUT Git's comparison machinery by
#     scripts/lib/tree_state.py from two listings, `git ls-tree -r -z --full-tree HEAD` and
#     `git ls-files -s -v -z`, and from the work tree itself:
#       - an index entry differs from HEAD (mode, blob ID, path; missing or extra), so a staged
#         change counts, is unmerged, or carries the assume-unchanged or skip-worktree bit (any
#         tag other than H);
#       - a HEAD path is missing, has another type (regular file, symbolic link, submodule
#         directory), or reaches the work tree only through a symbolic-link directory;
#       - a regular file's execute bit differs from its HEAD mode (100755 or 100644);
#       - a file's or symbolic link's blob ID, computed over the raw bytes as
#         `git hash-object --no-filters` defines it, differs from HEAD's;
#     The object format comes from `git rev-parse --show-object-format` and is passed to
#     tree_state.py, which fails (exit 2, so this function fails) on any format other than sha1
#     or sha256 and on any object ID whose length disagrees with it (CR3 S-1);
#  2. `git status --porcelain=v1 --untracked-files=no --ignore-submodules=none` reports
#     anything; it runs with core.checkStat=default and core.trustctime=true. After rule 1 its
#     only unique coverage is the commit checked out inside a submodule, so it runs ONLY when
#     HEAD has at least one 160000 (gitlink) entry: tree_state.py prints GITLINKS=<n>, and the
#     rule is skipped only on an explicit GITLINKS=0 (CR3 S-2; this repository has none). A
#     submodule that is in the index but not in HEAD, or the reverse, is already dirty under
#     rule 1, and a nested repository that is not a submodule is an untracked path under
#     rule 3. WHEN RULE 2 RUNS it can execute repository-local filter commands: Git runs the
#     clean filter (filter.<driver>.clean from $GIT_DIR/config, selected by .gitattributes or
#     $GIT_DIR/info/attributes) on files whose stat data changed, and status recurses into each
#     submodule with that submodule's own configuration. SC_GIT pins only the system, global
#     and user sources, not these;
#  3. any untracked file exists, ignored or not, outside SC_GIT_GENERATED, or SC_GIT_MARKER
#     exists as anything but a regular file. `git ls-files --others` runs with NO exclude
#     source: no .gitignore (root or nested, committed or not), no .git/info/exclude and no
#     core.excludesFile. The committed .gitignore is no longer read at all.
# What is and is not independent of configuration (N-3): every listing is read through SC_GIT
# (no system, global or user configuration, plus the pinned overrides; see sc_init).
# Repository-local configuration ($GIT_DIR/config, config.worktree, includes) and
# $GIT_DIR/info/attributes still apply to Git's OWN comparisons (clean filters, core.checkStat,
# core.trustctime, core.fileMode, core.symlinks); rule 1 therefore does not use them, so a clean
# filter that prints the HEAD blob, or stat settings that skip a refresh, cannot hide a change.
# Such configuration can only make rule 2 report more, and can still affect rule 2's view of a
# submodule; with no gitlink in HEAD rule 2 does not run at all. Rule 1 trusts the index file
# and the object database for the two listings, and the listings themselves are not affected by
# filters or stat settings.
# Fails closed: a work tree on a file system without execute bits or symbolic links
# (core.fileMode=false or core.symlinks=false checkouts) reads as dirty. Any read failure ends
# the script (exit 1).
sc_git_dirty() {
  local out tmp p fmt gitlinks= rc=0 dirty=false made=()
  # Listings go to NEW files in a private directory; only files sc_retry_read_to created (exit
  # 0) are removed afterwards.
  tmp=$(mktemp -d) || sc_die "$SC_EX_GATE" "no private temporary directory for the tree listings"
  # CR3 S-1: the value is passed as printed; tree_state.py alone decides whether it is supported.
  fmt=$(sc_retry_read git-rev-parse 3 1 30 "${SC_GIT[@]}" rev-parse --show-object-format </dev/null) || rc=$?
  if [ "$rc" -eq 0 ]; then
    sc_retry_read_to "$tmp/head.lst" git-ls-tree 3 1 60 "${SC_GIT[@]}" ls-tree -r -z --full-tree HEAD </dev/null || rc=$?
    [ "$rc" -ne 0 ] || made+=("$tmp/head.lst")
  fi
  if [ "$rc" -eq 0 ]; then
    sc_retry_read_to "$tmp/index.lst" git-ls-files 3 1 60 "${SC_GIT[@]}" ls-files -s -v -z </dev/null || rc=$?
    [ "$rc" -ne 0 ] || made+=("$tmp/index.lst")
  fi
  if [ "$rc" -eq 0 ]; then
    out=$(sc_py tree_state --root "$SC_ROOT" --head-list "$tmp/head.lst" --index-list "$tmp/index.lst" \
      --object-format "$fmt") || rc=$?
    if [ "$rc" -eq 0 ]; then
      case "$out" in
        TRACKED=clean$'\n'*) ;;
        TRACKED=dirty$'\n'*) dirty=true ;;
        *) rc=1 ;;
      esac
      gitlinks=$(printf '%s\n' "$out" | sed -n 's/^GITLINKS=//p')
    fi
  fi
  # CR3 S-2: rule 2 is skipped only on an explicit GITLINKS=0; a missing or other value runs it.
  if [ "$rc" -eq 0 ] && [ "$dirty" = false ] && [ "$gitlinks" != 0 ]; then
    out=$(sc_retry_read git-status 3 1 60 "${SC_GIT[@]}" -c core.checkStat=default -c core.trustctime=true \
      status --porcelain=v1 --untracked-files=no --ignore-submodules=none </dev/null) || rc=$?
    if [ "$rc" -eq 0 ] && [ -n "$out" ]; then dirty=true; fi
  fi
  if [ "$rc" -eq 0 ] && [ "$dirty" = false ]; then
    sc_retry_read_to "$tmp/others.lst" git-ls-files 3 1 60 "${SC_GIT[@]}" ls-files -z --others -- \
      "${SC_GIT_GENERATED[@]}" </dev/null || rc=$?
    if [ "$rc" -eq 0 ]; then
      made+=("$tmp/others.lst")
      while IFS= read -r -d '' p; do
        if [ "$p" = "$SC_GIT_MARKER" ] && [ -f "$SC_ROOT/$p" ] && [ ! -L "$SC_ROOT/$p" ]; then continue; fi
        dirty=true
        break
      done <"$tmp/others.lst"
    fi
  fi
  [ "${#made[@]}" -eq 0 ] || rm -f -- "${made[@]}"
  rmdir -- "$tmp" 2>/dev/null || true
  [ "$rc" -eq 0 ] || sc_die "$SC_EX_GATE" "a Git or work-tree read for the dirty check failed (exit $rc)"
  echo "$dirty"
}

# sc_evidence_init <operator true|false> <--evidence-dir value or empty>
# Creates a NEW run directory (mode 700) and its EVIDENCE.txt header. Never reuses a directory.
sc_evidence_init() {
  local operator=$1 requested=$2 path out
  if [ -n "$requested" ]; then
    path=$requested
  elif [ -n "${SCHOLARCHAIN_EVIDENCE_ROOT:-}" ]; then
    path=${SCHOLARCHAIN_EVIDENCE_ROOT%/}/$SC_SCRIPT/$(sc_stamp)-$(sc_rand_hex 4)
  else
    sc_step evidence FAIL no-evidence-location
    sc_die "$SC_EX_USAGE" "set SCHOLARCHAIN_EVIDENCE_ROOT or pass --evidence-dir (a new directory outside tracked source)"
  fi
  out=$(sc_py repo_gates evidence-dir --repo-root "$SC_ROOT" --path "$path" --operator "$operator") || {
    local rc=$?
    printf '%s\n' "$out"
    sc_step evidence FAIL evidence-dir-refused
    exit "$rc"
  }
  path=$(printf '%s\n' "$out" | sed -n 's/^EVIDENCE_DIR=//p')
  mkdir -p -- "$(dirname -- "$path")"
  mkdir -m 700 -- "$path" || {
    sc_step evidence FAIL run-dir-exists
    sc_die "$SC_EX_REFUSED" "run directory exists or cannot be created; evidence is never overwritten"
  }
  SC_RUN_DIR=$path
  sc_evidence_file "$SC_RUN_DIR/EVIDENCE.txt"
  {
    printf 'script: %s\n' "$SC_SCRIPT"
    printf 'started-at: %s\n' "$(sc_now)"
    printf 'repository: %s\n' "$SC_ROOT"
  } >>"$SC_RUN_DIR/EVIDENCE.txt"
  sc_step evidence OK "dir=$SC_RUN_DIR"
}

# sc_evidence_file <path>: creates a new text evidence file with the label header (noclobber).
sc_evidence_file() {
  (
    set -o noclobber
    printf '# evidence-label: %s\n# producer: scripts/%s.sh\n' "$SC_LABEL" "$SC_SCRIPT" >"$1"
  ) || sc_die "$SC_EX_REFUSED" "evidence file exists: $1"
}

# sc_tee <log file> <command...>: streams output to stdout and the log, returns the command's
# own exit status from PIPESTATUS, never the status of tee or of any text match.
sc_tee() {
  local log=$1 rc
  shift
  # The ERR trap is global and fires even without errexit, so it is lifted around the pipeline.
  trap - ERR
  set +e
  "$@" 2>&1 | tee -a -- "$log"
  rc=${PIPESTATUS[0]}
  set -e
  trap 'sc__on_err $? $LINENO' ERR
  return "$rc"
}

sc_finish() { # sc_finish <exit code> <verdict text>
  local rc=$1
  sc_step finish "$([ "$rc" -eq 0 ] && echo OK || { [ "$rc" -eq 3 ] && echo PENDING || echo FAIL; })" "exit=$rc $2"
  if [ -n "${SC_RUN_DIR:-}" ] && [ -d "$SC_RUN_DIR" ]; then
    printf 'finished-at: %s\nexit: %s\nverdict: %s\n' "$(sc_now)" "$rc" "$2" >>"$SC_RUN_DIR/EVIDENCE.txt"
  fi
  exit "$rc"
}

# sc_approval_args <approval file copy> <HEAD SHA>: sets SC_APPROVAL_ARGS for operator_gate.py.
# It asks the validator for the record's evidence path and source commit S, then asks Git, read
# only, for that path's blob ID at <HEAD SHA>. A path that is not committed at HEAD is refused here
# (exit 4). When S is not HEAD it also gathers the ancestry facts the validator decides on:
#   git merge-base --is-ancestor S HEAD              (exit 0 true, 1 false, other: failure)
#   git diff-tree -r -z --no-renames --no-abbrev S HEAD   (raw diff bytes, saved under inputs/)
# Only the validator decides whether HEAD is an evidence-only descendant of S.
sc_approval_args() {
  local rec=$1 head=$2 out rel blob src anc diff rc
  SC_APPROVAL_ARGS=()
  [[ $head =~ ^[0-9a-f]{40}$ ]] || sc_die "$SC_EX_GATE" "internal: sc_approval_args needs the 40-hex HEAD SHA"
  out=$(sc_py approval evidence-path --record "$rec") || {
    rc=$?
    printf '%s\n' "$out"
    sc_step approval FAIL approval-record-malformed
    sc_finish "$rc" "approval record refused"
  }
  rel=$(printf '%s\n' "$out" | sed -n 's/^EVIDENCE_PATH=//p')
  src=$(printf '%s\n' "$out" | sed -n 's/^SOURCE_COMMIT=//p')
  [[ $src =~ ^[0-9a-f]{40}$ ]] || { sc_step approval FAIL source-commit-unreadable; sc_finish 1 "the validator did not report the record's source commit"; }
  blob=$(sc_timeout 30 "${SC_GIT[@]}" rev-parse --verify "$head:$rel" </dev/null 2>/dev/null) || {
    sc_step approval FAIL evidence-not-committed-at-HEAD
    sc_finish 4 "the approval evidence $rel is not committed at HEAD"
  }
  SC_APPROVAL_ARGS=(--approval "$rec" --repo-root "$SC_ROOT" --evidence-file "$SC_ROOT/$rel" --evidence-head-blob "$blob")
  if [ "$src" = "$head" ]; then
    printf 'approval-source-commit: %s\nhead-relation-input: same\n' "$src" >>"$SC_RUN_DIR/EVIDENCE.txt"
    return 0
  fi
  rc=0
  sc_timeout 60 "${SC_GIT[@]}" merge-base --is-ancestor "$src" "$head" </dev/null 2>/dev/null || rc=$?
  case "$rc" in
    0) anc=true ;;
    1) anc=false ;;
    *) sc_step approval FAIL ancestry-unreadable; sc_finish 1 "git merge-base could not compare the approval's source commit with HEAD (exit $rc)" ;;
  esac
  diff=$SC_RUN_DIR/inputs/ancestry.diff
  mkdir -p -m 700 -- "$SC_RUN_DIR/inputs"
  if [ "$anc" = true ]; then
    rc=0
    (set -o noclobber; sc_timeout 60 "${SC_GIT[@]}" diff-tree -r -z --no-renames --no-abbrev "$src" "$head" </dev/null >"$diff") || rc=$?
    [ "$rc" -eq 0 ] || { sc_step approval FAIL ancestry-diff-unreadable; sc_finish 1 "git diff-tree failed (exit $rc)"; }
  else
    (set -o noclobber; : >"$diff") || sc_finish 4 "ancestry diff file exists"
  fi
  printf 'approval-source-commit: %s\nhead-is-descendant: %s\nancestry-diff-sha256: %s\n' "$src" "$anc" "$(sc_sha256 "$diff")" >>"$SC_RUN_DIR/EVIDENCE.txt"
  SC_APPROVAL_ARGS+=(--ancestry-source "$src" --ancestry-is-ancestor "$anc" --ancestry-diff "$diff")
}

# sc_copy_in <source> <name>: copies an input into the run directory (no clobber) and prints the
# copy's path. Operator scripts validate and use the copy, never the original, so the bytes that
# were checked are the bytes that are used.
sc_copy_in() {
  local src=$1 dst=$SC_RUN_DIR/inputs/$2
  [ -f "$src" ] && [ ! -L "$src" ] || sc_die "$SC_EX_USAGE" "input is not a regular file: $src"
  mkdir -p -m 700 -- "$SC_RUN_DIR/inputs"
  sc_copy_new "$src" "$dst" || sc_die "$SC_EX_REFUSED" "could not copy input $src (the destination exists or cannot be created)"
  printf '%s' "$dst"
}

# sc__new_file <timeout seconds> <destination> [--times-from <source>]: copies standard input
# into a NEW regular file through scripts/lib/new_file.py, which opens the destination ONCE with
# O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW. Any existing path fails that open, including a link to a
# non-regular file such as /dev/null and a FIFO, which bash noclobber would have opened without
# O_EXCL (CPY-09). The status callers see is `timeout`'s:
#   0     the helper created the destination and it is complete.
#   124   the timer fired. GNU timeout then exits 124 WHATEVER the helper does next (CR3 S-4):
#         - SIGTERM arrived before the copy was complete: the helper had created nothing yet,
#           or removed what it created (same device and inode) and exited 143; nothing of this
#           call remains; or
#         - the copy was already complete: the helper blocks the signals at that point (so a
#           late SIGTERM cannot remove a complete file) and exits 0, or it had exited 0 before
#           the timer fired and before timeout collected it. A COMPLETE destination then
#           remains, although the status is 124.
#         So 124 does not mean that nothing remains, and it never means a partial file.
#   137   SIGKILL, sent 10 seconds after an ignored SIGTERM: a PARTIAL destination can remain.
#   other the helper created nothing (2 usage, 4 the path existed or could not be created), or
#         removed what it created on its own failure (1) or on SIGINT or SIGHUP (128+N).
# N-4: after any non-zero status, callers treat the run as failed, never use the destination
# and never remove it: a file that remains is not known to be this call's.
sc__new_file() {
  local secs=$1
  shift
  timeout --kill-after=10 "$secs" python3 -I -B "$SC__COMMON_LIB/new_file.py" "$@"
}

# sc_copy_new <source> <destination> [--keep-times]: copies a file's bytes into a NEW destination
# and never overwrites. The destination must not exist, not even as a link. S-8 and CPY-09: it
# is opened ONCE, by sc__new_file, with O_CREAT|O_EXCL|O_NOFOLLOW, and the bytes are written
# through that descriptor; the path is never reopened, so a regular file, a directory, a FIFO, a
# device, or a link to anything (or to nothing) that appears at the path in between makes the
# open fail instead of being written or followed. Mode follows the umask (077 gives 600).
# --keep-times copies the source's access and modification times through the same descriptor,
# as cp --preserve=timestamps did. Returns non-zero on any failure. It replaces cp -n /
# --no-clobber, which coreutils 9.4 warns about and which skips an existing destination silently
# with exit 0.
# N-4, what this function removes: ONLY the destination, and only when the helper exited 0 (so
# this call created it, through O_EXCL) while the reader (cat) failed, which means the bytes are
# incomplete. After a helper failure, a timeout (124) or a kill it removes nothing: the helper
# created nothing or removed its own file, and a file that remains (a complete one after 124
# when the copy finished as the timer fired, a partial one after SIGKILL; see sc__new_file) is
# not known to be this call's.
sc_copy_new() {
  local - # restores noclobber on return
  local src=$1 dst=$2 keep=${3:-} targs=() st
  if [ -e "$dst" ] || [ -L "$dst" ]; then return 1; fi
  if [ "$keep" = --keep-times ]; then targs=(--times-from "$src"); fi
  # Defense in depth only: no redirection below writes to a path; the creating open is the
  # helper's O_EXCL|O_NOFOLLOW open, made after the checks above.
  set -o noclobber
  if cat -- "$src" | sc__new_file 1800 "$dst" "${targs[@]}"; then st=("${PIPESTATUS[@]}"); else st=("${PIPESTATUS[@]}"); fi
  [ "${st[1]}" -eq 0 ] || return 1
  [ "${st[0]}" -eq 0 ] && return 0
  rm -f -- "$dst"
  return 1
}

# sc_arg <name> <value>: rejects an option value that is empty or starts with a dash.
sc_arg() {
  if [ -z "$2" ] || [[ $2 == -* ]]; then
    sc_die "$SC_EX_USAGE" "$1 needs a value"
  fi
  printf '%s' "$2"
}
