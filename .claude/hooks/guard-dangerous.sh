#!/usr/bin/env bash
# guard-dangerous.sh: PreToolUse policy for Bash, file tools, and project MCP tools.
# Exit 0 allows. Exit 2 blocks and shows stderr to the agent.
# Content matching is best effort, not a sandbox. See "Enforcement limits" in docs/agents.md.
set -uo pipefail
set -f

block() {
  printf 'BLOCKED by guard-dangerous: %s\nWhy: %s\nWho may do it: %s\n' "$1" "$2" "$3" >&2
  exit 2
}

on_exit() {
  local rc=$?
  if [ "$rc" -ne 0 ] && [ "$rc" -ne 2 ]; then
    printf 'BLOCKED by guard-dangerous: this tool call\nWhy: the guard failed unexpectedly (exit %s)\nWho may do it: a human must repair .claude/hooks/guard-dangerous.sh through factory-engineer\n' "$rc" >&2
    exit 2
  fi
}
trap on_exit EXIT

command -v python3 >/dev/null 2>&1 ||
  block "this tool call" "python3 is required to parse hook input and is not on PATH" "a human must restore python3, then retry"
command -v realpath >/dev/null 2>&1 ||
  block "this tool call" "realpath is required to resolve file paths and is not on PATH" "a human must restore coreutils, then retry"

INPUT=$(cat)
PARSER='
import json, sys
d = json.load(sys.stdin)
t = d["tool_input"]
name = d["tool_name"]
if not (isinstance(t, dict) and isinstance(name, str) and name):
    raise ValueError("bad shape")
agent = d.get("agent_type")
agent_id = d.get("agent_id")
if not all(v is None or isinstance(v, str) for v in (agent, agent_id)):
    sys.stdout.buffer.write(b"malformed-identity\0")
    sys.exit()
agent = agent or ""
agent_id = agent_id or ""
path = t.get("file_path") or t.get("notebook_path") or t.get("path") or ""
glob = t.get("glob") or (t.get("pattern") if name == "Glob" else "") or ""
cmd = t.get("command") or ""
cwd = d.get("cwd")
cwd = cwd if isinstance(cwd, str) else ""
fields = [name, agent, cmd, path, glob, json.dumps(t), cwd, agent_id]
if not all(isinstance(f, str) and "\0" not in f for f in fields):
    raise ValueError("bad field")
sys.stdout.buffer.write(b"".join(f.encode("utf-8") + b"\0" for f in fields))
'
mapfile -d '' -t F < <(python3 -I -c "$PARSER" <<<"$INPUT" 2>/dev/null)
[ "${#F[@]}" -ne 1 ] || [ "${F[0]}" != malformed-identity ] ||
  block "this tool call" "hook input has a non-string agent_id or agent_type, so the caller identity is malformed" "the orchestrator should retry; a human must inspect the payload if this repeats"
[ "${#F[@]}" -eq 8 ] ||
  block "this tool call" "hook input is not valid JSON of the expected shape, so the call cannot be checked" "the orchestrator should retry; a human must inspect the payload if this repeats"
TOOL=${F[0]} AGENT=${F[1]} CMD=${F[2]} FILE=${F[3]} GLOB=${F[4]} FLAT=${F[5]} CWD=${F[6]} AGENT_ID=${F[7]}

# Neither identity field is the main session. Both are a subagent whose role is agent_type.
# Exactly one blocks here, so past this point AGENT is non-empty only for a subagent.
# These fields come from the hook payload and are not an authenticated identity. See docs/agents.md.
[ -z "$AGENT" ] || [ -n "$AGENT_ID" ] ||
  block "this tool call by $AGENT" "hook input has agent_type without agent_id, so the caller identity is ambiguous: a main session started with --agent or the agent setting looks like this and must not pass as a subagent" "a human must start the main session without --agent or the agent setting; roles run as subagents through the orchestrator"
[ -n "$AGENT" ] || [ -z "$AGENT_ID" ] ||
  block "this tool call" "hook input has agent_id without agent_type, so the caller identity has no role" "a human must check the Claude Code version against the caller identity row in docs/agents.md"

# The project root comes only from CLAUDE_PROJECT_DIR. settings.json launches this script
# through that variable, so a real hook call always has it, and a guess from the script
# location could misclassify controlled files as outside the project.
anchor_fix="a human must run the guard through Claude Code, or set CLAUDE_PROJECT_DIR to the project root"
[[ ${CLAUDE_PROJECT_DIR:-} == /* ]] ||
  block "this tool call" "CLAUDE_PROJECT_DIR is unset or not absolute, so ownership cannot be anchored" "$anchor_fix"
PROJECT=$(realpath -m -- "$CLAUDE_PROJECT_DIR" 2>/dev/null) || PROJECT=
{ [ -n "$PROJECT" ] && [ "$PROJECT" != / ] && [ -d "$PROJECT" ]; } ||
  block "this tool call" "CLAUDE_PROJECT_DIR is not a usable project directory, so ownership cannot be anchored" "$anchor_fix"
WHO=${AGENT:-the main session}
ABS=

# Ownership table. Proposed path refinements come from docs/agents.md.
AGENTS="factory-engineer build-engineer domain-engineer dataset-engineer hadoop-engineer
entity-resolution-engineer spark-engineer storage-engineer rag-engineer service-engineer
test-engineer code-reviewer infra-engineer deploy-engineer experiment-engineer
documentation-engineer incident-responder dependency-updater"

owns() {
  case "$1" in
    factory-engineer) case "$2" in CLAUDE.md | docs/agents.md | .claude/agents/* | .claude/hooks/* | .claude/commands/* | .claude/settings.json | .mcp.json) return 0 ;; esac ;;
    build-engineer) case "$2" in build.sbt | project/* | .scalafmt.conf | .gitignore | compose*.y*ml | docker-compose*.y*ml | docker/*) return 0 ;; esac ;;
    domain-engineer) case "$2" in modules/core/*) return 0 ;; esac ;;
    dataset-engineer) case "$2" in datasets/*) return 0 ;; esac ;;
    hadoop-engineer) case "$2" in modules/hadoop/*) return 0 ;; esac ;;
    entity-resolution-engineer) case "$2" in modules/entity-resolution/*) return 0 ;; esac ;;
    spark-engineer) case "$2" in modules/spark/*) return 0 ;; esac ;;
    storage-engineer) case "$2" in modules/storage/*) return 0 ;; esac ;;
    rag-engineer) case "$2" in modules/rag/* | prompts/*) return 0 ;; esac ;;
    service-engineer) case "$2" in modules/services/*) return 0 ;; esac ;;
    test-engineer) case "$2" in tests/*) return 0 ;; esac ;;
    infra-engineer) case "$2" in infra/terraform/* | infra/emr-b2/* | scripts/* | .github/workflows/*) return 0 ;; esac ;;
    deploy-engineer) case "$2" in reports/deployments/*) return 0 ;; esac ;;
    experiment-engineer) case "$2" in experiments/* | load-tests/* | reports/experiments/*) return 0 ;; esac ;;
    documentation-engineer) case "$2" in
      docs/agents.md | docs/agent-runs/* | docs/incidents/*) return 1 ;;
      README.md | docs/* | reports/final-report.md) return 0 ;;
    esac ;;
    incident-responder) case "$2" in docs/incidents/*) return 0 ;; esac ;;
    dependency-updater) case "$2" in reports/dependencies/* | project/versions.properties) return 0 ;; esac ;;
  esac
  return 1
}

owner_of() {
  local a
  for a in $AGENTS; do
    if owns "$a" "$1"; then
      printf '%s' "$a"
      return
    fi
  done
  printf 'nobody yet; the orchestrator must escalate this ownership gap to the human'
}

is_secret_path() {
  local p=${1,,} base
  base=${p##*/}
  case "$base" in
    .env.example | *.pub | sys.env | process.env | os.env) return 1 ;;
    .env | .env.* | .envrc | *.env) return 0 ;;
    *.pem | *.key | *.p12 | *.pfx | *.jks | *.keystore | *.ppk | *.secret | *.secrets) return 0 ;;
    id_rsa* | id_dsa* | id_ecdsa* | id_ed25519*) return 0 ;;
    .aws | .ssh | .gnupg | .netrc | .pgpass | .git-credentials) return 0 ;;
    credentials.json | credentials.csv | credentials.y*ml | credentials.toml) return 0 ;;
    secrets.json | secrets.y*ml | secrets.toml | secrets.properties | secrets.tfvars | *.secrets.tfvars) return 0 ;;
    *.tfstate | *.tfstate.*) return 0 ;;
  esac
  case "$p" in
    .aws/* | */.aws/* | .ssh/* | */.ssh/* | .gnupg/* | */.gnupg/*) return 0 ;;
    secrets/* | */secrets/* | .secrets/* | */.secrets/*) return 0 ;;
    */credentials | */.docker/config.json | */.kube/config) return 0 ;;
  esac
  return 1
}

# Sets ABS to the canonical form of a tool path, following symlinks. Hook input documents
# absolute file_path values, so a relative one is off contract: it resolves against the
# payload cwd only, never the process cwd and never the project root.
resolve_path() {
  local p=$1 retry="the orchestrator should retry with an absolute path"
  case "$p" in
    '~'*) block "$TOOL on $p" "an unexpanded ~ path cannot be resolved reliably" "$retry" ;;
    /*) ;;
    *)
      [[ $CWD == /* ]] ||
        block "$TOOL on relative path $p" "the hook input has no absolute cwd to resolve it against" "$retry"
      p=$CWD/$p
      ;;
  esac
  case "$p" in
    *[$'\n\r']*) block "$TOOL on a path with a line break" "the path cannot be checked reliably" "$retry" ;;
  esac
  ABS=$(realpath -m -- "$p" 2>/dev/null) || ABS=
  [ -n "$ABS" ] || block "$TOOL on $p" "the path cannot be resolved, for example because of a symlink loop" "$retry"
}

normalize() {
  local s=${1,,}
  s=${s//\\$'\n'/ }
  s=${s//\$\{ifs\}/ }
  s=${s//\$ifs/ }
  s=${s//[\'\"\\]/}
  s=${s//\`/ }
  s=${s//[$'\t\r\n']/ }
  while [[ $s == *"  "* ]]; do s=${s//  / }; done
  printf '%s' "$s"
}

# Same as normalize, but line breaks and backticks stay as command separators, because
# the rules that care where a script stands in a command would otherwise miss it.
separated() {
  local s=${1//\\$'\n'/ }
  s=${s//[$'\r\n`']/;}
  normalize "$s"
}

# Regex building blocks: B is a word start, S stays inside one simple command, E is a word end.
B='(^|[^a-z0-9_.-])'
S='[^;|&]*'
E='([ ;|&)]|$)'
AWS="${B}aws( ${S})?"
GIT="${B}git( ${S})?"
TF="${B}(terraform|tofu|terragrunt)( ${S})?"
CONTROLLED='(claude\.md|docs/agents\.md|\.claude/|\.mcp\.json)'
SCRIPT='(^|[;&|(] *|bash +|sh +)([^ ]*/)?scripts/'
# Git accepts abbreviated long options. --ou is the shortest form that is not --oneline,
# and the word end keeps --ours and --output-indicator-* out of the match.
GIT_WRITERS='diff|show|log|whatchanged|format-patch|range-diff|diff-tree|diff-files|diff-index|shortlog|archive'
GIT_OUTPUT="--(ou|out|outp|outpu|output|output-d[a-z]*)([ =;|&)]|$)"

rule() { # rule <regex> <what> <why> <who>
  if [[ $N =~ $1 ]]; then block "$2" "$3" "$4"; fi
}

rule_separated() { # Same as rule, against the separated form of the command.
  local N=$L
  rule "$@"
}

check_command() {
  local tok
  N=$(normalize "$1")
  L=$(separated "$1")
  local IFS=$' =<>:;|&(),'
  for tok in $N; do
    is_secret_path "$tok" &&
      block "a shell command that references $tok" "secret, credential, key, and .env material must never reach an agent" "a human, outside the agent session; agents use Secrets Manager references and .env.example"
  done
  IFS=$' \t\n'

  local human="a human in a separate terminal, after review"
  rule "${TF} (apply|destroy)${E}" "terraform apply or destroy" "cloud mutation needs a human-approved plan" "a human, or deploy-engineer through the approved script"
  rule "${TF} state (rm|mv|push|replace-provider)${E}|${TF} (force-unlock|taint|untaint|import)${E}|${TF} workspace delete${E}" "a Terraform state mutation" "state changes bypass the reviewed plan" "$human"

  local gitwhy="this can destroy history or uncommitted work"
  rule "${GIT} push${S} (--force|--force-with-lease|--force-if-includes)([ =;|&)]|$)|${GIT} push${S} -[a-z]*f[a-z]*${E}|${GIT} push${S} \+[^ ]" "a git force push" "force pushes rewrite shared history" "$human"
  rule "${GIT} push${S} (--delete|-d|--mirror|--prune)${E}|${GIT} push ${S}[^ ]* :[^ ]" "a destructive git push" "$gitwhy" "$human"
  rule "${GIT} reset${S} --hard|${GIT} clean${S} -[a-z]*f|${GIT} (checkout|switch)${S} (-f|--force)${E}|${GIT} checkout${S} -- |${GIT} restore${E}|${GIT} restore [^;|&]" "a git command that discards work" "$gitwhy" "$human"
  rule "${GIT} branch${S} (-d|--delete)${E}|${GIT} tag${S} (-d|--delete)${E}|${GIT} stash (drop|clear)${E}|${GIT} update-ref${S} -d${E}|${GIT} (filter-branch|filter-repo)${E}|${GIT} reflog (expire|delete)${E}|${GIT} gc${S} --prune|${GIT} worktree remove" "a destructive git command" "$gitwhy" "$human"
  rule "${GIT} (${GIT_WRITERS}) (${S}[^a-z0-9_-])?${GIT_OUTPUT}|${GIT} (format-patch|archive) (${S} )?-o" "a git option that writes output to a file" "it writes to any path without a redirect, including controlled files and the test marker" "read git output on stdout; a human may run this in a separate terminal"

  local awswhy="the write path is reviewed Terraform plus approved scripts"
  rule "${AWS} s3 (rm|rb)${E}|${AWS} s3 sync${S} --delete" "S3 object or bucket deletion" "$awswhy" "$human"
  rule "${AWS} kms ${S}(schedule-key-deletion|disable-key|disable-key-rotation)${E}" "KMS key deletion or disabling" "$awswhy" "$human"
  rule "${AWS} (batch-)?(delete|terminate|destroy|purge|remove|deregister)-[a-z]" "a destructive AWS operation" "$awswhy" "$human"
  rule "${AWS} dynamodb ${S}batch-write-item" "a DynamoDB batch write" "batch writes can delete items outside review" "$human"
  rule "${AWS} neptune(-graph)? ${S}(delete-db-cluster|delete-db-instance|delete-db-cluster-snapshot|delete-graph|delete-graph-snapshot|delete-db-cluster-endpoint)${E}" "a Neptune deletion" "graph data and snapshots are not recoverable once deleted" "$human"
  rule "${AWS} s3vectors ${S}(delete-vector-bucket|delete-index|delete-vectors|delete-vector-bucket-policy)${E}" "an S3 Vectors vector index or bucket deletion" "vector indexes are rebuilt only through reviewed Terraform and approved scripts" "$human"
  rule "${AWS} emr ${S}(create-cluster|run-job-flow|modify-cluster|modify-instance-groups|modify-instance-fleet|add-instance-groups|add-instance-fleet|put-managed-scaling-policy|put-auto-scaling-policy|set-termination-protection)${E}" "an EMR lifecycle or scale-out change" "EMR capacity changes are cost gated" "an approved script, or $human"
  rule "${AWS} (secretsmanager ${S}(batch-)?get-secret-value|ssm ${S}--with-decryption|configure export-credentials)|${B}gh auth token" "reading a secret value" "secret values must never reach an agent" "$human"

  rule "${B}(drop|truncate) (table|database|schema|keyspace|index|collection)${E}|${B}delete from |\.drop\(\)|${B}detach delete |${B}clear (all|graph|default)${E}|${B}drop (all|graph|default)${E}|databasereset" "a destructive database statement" "data destruction needs human escalation" "$human"

  rule "${B}rm( ${S})? (-[a-z]*r[a-z]*|--recursive)${E}|${B}find( ${S})? -delete${E}|${B}shred |${B}mkfs|${B}dd ${S}of=/dev/" "a recursive or raw-disk deletion" "this can remove repository or system data" "$human; use sbt clean for build output"
  rule "(curl|wget)[^;&]*\| *(sudo )?(ba|z|da)?sh${E}|base64 (-d|--decode)[^;&]*\| *(sudo )?(ba|z|da)?sh${E}|${B}eval ${S}base64" "piping downloaded or decoded text into a shell" "the guard cannot inspect what would run" "$human"

  rule "${B}(touch|tee|cp|mv|rm|truncate|ln|install|dd) ${S}\.claude/\.last-test-run|>>? ?[^ ;|&]*\.claude/\.last-test-run" "editing the test marker by hand" "only the sbt markTestRun task may write it" "run sbt check"
  rule_separated "${SCRIPT}cleanup\.sh" "running the cleanup script" "cleanup requires explicit human invocation" "$human"
  if [ "$AGENT" != factory-engineer ]; then
    rule "${B}(tee|cp|mv|rm|chmod|chown|ln|truncate|install|rsync|touch|dd) ${S}${CONTROLLED}|>>? ?[^ ;|&]*${CONTROLLED}|${B}sed ${S}-i${S}${CONTROLLED}" "a shell write to a controlled file by $WHO" "controlled files are constitutional" "factory-engineer, with human ratification"
  fi
  if [ "$AGENT" != deploy-engineer ] && [ "$AGENT" != incident-responder ]; then
    rule_separated "${SCRIPT}rollback\.sh" "running rollback by $WHO" "rollback is an operator action" "deploy-engineer or incident-responder, after human approval"
  fi
  if [ "$AGENT" != deploy-engineer ]; then
    rule_separated "${SCRIPT}(deploy|run-bounded-pipeline)\.sh" "running a live deployment or pipeline script by $WHO" "live execution belongs to the operator role" "deploy-engineer, after human approval"
  fi
}

git_operand_ok() { # A revision or repository path: no leading dash, dot, or slash, and no parent traversal.
  local shape='^[A-Za-z0-9_][A-Za-z0-9_./~^@+-]*$'
  [[ $1 =~ $shape ]] && [[ $1 != *../* && $1 != */.. ]]
}

git_args_ok() { # git_args_ok <subcommand> <args>: flags must match exactly, so abbreviations never pass.
  local sub=$1 flags a summaries='' seen='' count='^(-|--max-count=)[0-9]+$'
  shift
  case "$sub" in
    status) flags=' --porcelain --porcelain=v1 --porcelain=v2 --short -s --branch -b ' ;;
    rev-parse) flags=' --short --verify --abbrev-ref --is-inside-work-tree --show-toplevel ' ;;
    ls-files) flags=' --cached --deleted --modified --others --stage --exclude-standard --error-unmatch ' ;;
    log) flags=' --oneline --stat --shortstat --name-only --name-status --decorate --no-decorate ' ;;
    # Patch output can run configured text filters and external drivers, so diff and show must summarize.
    diff)
      summaries=' --stat --shortstat --numstat --name-only --name-status '
      flags="$summaries--cached --staged "
      ;;
    show)
      summaries=' --stat --shortstat --numstat --name-only --name-status --no-patch '
      flags="$summaries--oneline "
      ;;
    *) return 1 ;;
  esac
  for a in "$@"; do
    case "$a" in
      -[0-9]* | --max-count=*) [[ $sub == log && $a =~ $count ]] || return 1 ;;
      -*) [[ $flags == *" $a "* ]] || return 1 ;;
      *) { [ "$sub" != status ] && git_operand_ok "$a"; } || return 1 ;;
    esac
    [[ $summaries == *" $a "* ]] && seen=1
  done
  [ -z "$summaries" ] || [ -n "$seen" ]
}

operator_ok() { # Judges the raw command: a positive shape, so no metacharacter can reach a shell.
  local script="^(\./)?scripts/($1)\.sh$" plain='^[A-Za-z0-9_./:=@+,~^ -]+$' script_arg='^[A-Za-z0-9_./:=@+,-]+$' a
  local -a w
  [[ $CMD =~ $plain ]] || return 1
  IFS=' ' read -r -a w <<<"$CMD"
  if [[ ${w[0]:-} =~ $script ]]; then
    for a in "${w[@]:1}"; do [[ $a =~ $script_arg ]] || return 1; done
    return 0
  fi
  [ "${w[0]:-}" = git ] && git_args_ok "${w[1]:-}" "${w[@]:2}"
}

check_operator() { # Operators may run only approved scripts and the read-only git forms in docs/agents.md.
  local scripts
  case "$AGENT" in
    deploy-engineer) scripts='deploy|smoke-test|rollback|run-bounded-pipeline|archive-evidence' ;;
    incident-responder) scripts='rollback|smoke-test' ;;
    *) return 0 ;;
  esac
  operator_ok "$scripts" ||
    block "$CMD" "$AGENT may run one plain command at a time: approved scripts ($scripts) or the read-only git forms in docs/agents.md, with no shell metacharacters" "infra-engineer authors new automation; the orchestrator routes the need"
}

check_outside_project() { # ABS is outside the project root.
  [ -z "$AGENT" ] ||
    block "$TOOL on $ABS by $AGENT" "this path is outside the project root" "a human; agents write only their owned project paths"
  # The main session keeps writing outside the project, except for the file names that
  # would be controlled in a linked worktree or that configure Claude Code for this user.
  case "$ABS" in
    */CLAUDE.md | */docs/agents.md | */.mcp.json | */.claude/settings.json | */.claude/settings.local.json | */.claude/agents/* | */.claude/hooks/* | */.claude/commands/* | */.claude/.last-test-run)
      block "$TOOL on $ABS by the main session" "this has a controlled file name outside the project root, such as a linked worktree copy" "factory-engineer in the main checkout, with human ratification"
      ;;
  esac
  return 0
}

check_write() {
  local rel
  [ -n "$FILE" ] || block "$TOOL with no target path" "the target cannot be checked" "the orchestrator should retry with a path"
  is_secret_path "$FILE" &&
    block "$TOOL on $FILE" "secret, credential, key, and .env files are not agent artifacts" "a human, outside the agent session"
  resolve_path "$FILE"
  is_secret_path "$ABS" &&
    block "$TOOL on $FILE, which resolves to $ABS" "secret, credential, key, and .env files are not agent artifacts" "a human, outside the agent session"
  case "$ABS" in
    "$PROJECT") block "$TOOL on the project root" "the target is a directory, not an artifact" "the orchestrator should retry with a file path" ;;
    "$PROJECT"/*) rel=${ABS#"$PROJECT"/} ;;
    *)
      check_outside_project
      return 0
      ;;
  esac
  if [ "$rel" = .claude/.last-test-run ]; then
    block "$TOOL on .claude/.last-test-run" "only the sbt markTestRun task may write the test marker" "run sbt check"
  fi
  case "$rel" in
    CLAUDE.md | docs/agents.md | .mcp.json | .claude/*)
      [ "$AGENT" = factory-engineer ] ||
        block "$TOOL on controlled file $rel by $WHO" "controlled files are constitutional" "factory-engineer, with human ratification"
      ;;
  esac
  [ -n "$AGENT" ] && ! owns "$AGENT" "$rel" &&
    block "$TOOL on $rel by $AGENT" "this path is outside $AGENT's owned artifacts" "$(owner_of "$rel")"
  return 0
}

check_read() {
  local why="secret, credential, key, and .env files must never reach an agent"
  local who="a human, outside the agent session; .env.example stays readable"
  local target=$FILE
  { is_secret_path "$FILE" || is_secret_path "$GLOB"; } &&
    block "$TOOL on ${FILE:-$GLOB}" "$why" "$who"
  # Grep and Glob search the working directory when they have no path.
  if [ -z "$target" ] && [[ $TOOL != Read && $CWD == /* ]]; then target=$CWD; fi
  [ -n "$target" ] || return 0
  resolve_path "$target"
  # The trailing /. tests a search rooted at a secret directory such as secrets/ itself.
  { is_secret_path "$ABS" || { [ "$TOOL" != Read ] && is_secret_path "$ABS/."; }; } &&
    block "$TOOL on $target, which resolves to $ABS" "$why" "$who"
  return 0
}

check_mcp() {
  local allowed
  case "$TOOL" in
    mcp__aws-api__*) allowed=" infra-engineer incident-responder " ;;
    mcp__terraform__*) allowed=" infra-engineer " ;;
    mcp__aws-docs__*) allowed=" infra-engineer storage-engineer " ;;
    mcp__github__*) allowed=" dependency-updater incident-responder " ;;
    *) return 0 ;;
  esac
  [[ $allowed == *" $AGENT "* && -n $AGENT ]] ||
    block "$TOOL by $WHO" "project MCP tools are granted per agent" "one of:$allowed"
  case "$TOOL" in mcp__aws-api__*) check_command "$FLAT" ;; esac
}

case "$TOOL" in
  Bash)
    [ -n "$CMD" ] || block "Bash with no command" "the command cannot be checked" "the orchestrator should retry"
    check_command "$CMD"
    check_operator
    ;;
  Edit | Write | MultiEdit | NotebookEdit) check_write ;;
  Read | Grep | Glob) check_read ;;
  mcp__*) check_mcp ;;
esac
exit 0
