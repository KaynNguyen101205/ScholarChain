#!/usr/bin/env bash
# validate-agent-files.sh: validates the agent-control system.
# Standalone: exit 0 clean, exit 1 findings. With --hook (PostToolUse): reads hook
# input, ignores uncontrolled paths, and exits 2 on findings so the agent sees them.
set -uo pipefail

ROOT=${CLAUDE_PROJECT_DIR:-$(cd "$(dirname "$0")/../.." && pwd)}
FAIL=1

if [ "${1:-}" = "--hook" ]; then
  FAIL=2
  INPUT=$(cat)
  case "$INPUT" in
    *CLAUDE.md* | *docs/agents.md* | *.claude/* | *.mcp.json*) ;;
    *) exit 0 ;;
  esac
fi

command -v python3 >/dev/null 2>&1 || {
  echo "validate-agent-files: python3 is required and is not on PATH; restore it, then rerun" >&2
  exit "$FAIL"
}

VALIDATOR=$(
  cat <<'PY'
import json, os, re, subprocess, sys
root = sys.argv[1]
errors = []
def p(*a): return os.path.join(root, *a)
def read(*a):
    with open(p(*a), encoding="utf-8") as f: return f.read()

BASE = ["Read", "Grep", "Glob"]
AUTHOR = BASE + ["Write", "Edit", "Bash"]
TF = ["search_provider_docs", "get_provider_details", "get_provider_capabilities", "search_modules",
      "get_module_details", "search_policies", "get_policy_details"]
DOCS = ["mcp__aws-docs__search_documentation", "mcp__aws-docs__read_documentation"]
FENCES = {
    "factory-engineer": AUTHOR, "build-engineer": AUTHOR, "domain-engineer": AUTHOR,
    "dataset-engineer": AUTHOR, "hadoop-engineer": AUTHOR, "entity-resolution-engineer": AUTHOR,
    "spark-engineer": AUTHOR, "storage-engineer": AUTHOR + DOCS, "rag-engineer": AUTHOR,
    "service-engineer": AUTHOR, "test-engineer": AUTHOR, "code-reviewer": BASE,
    "infra-engineer": AUTHOR + ["mcp__aws-api__call_aws"] + ["mcp__terraform__" + t for t in TF] + DOCS,
    "deploy-engineer": BASE + ["Write", "Bash"], "experiment-engineer": AUTHOR,
    "documentation-engineer": AUTHOR,
    "incident-responder": BASE + ["Write", "Bash", "mcp__aws-api__call_aws", "mcp__github__list_issues",
                                  "mcp__github__issue_read"],
    "dependency-updater": AUTHOR + ["mcp__github__list_dependabot_alerts", "mcp__github__get_dependabot_alert",
                                    "mcp__github__list_global_security_advisories",
                                    "mcp__github__get_global_security_advisory",
                                    "mcp__github__list_releases", "mcp__github__get_latest_release"],
}
SECTIONS = ["## Laws", "## Procedure", "## Refusal boundaries", "## Report contract"]

names = {}
agents_dir = p(".claude", "agents")
for fn in sorted(os.listdir(agents_dir)):
    if not fn.endswith(".md"):
        errors.append(f"agents: unexpected file {fn}"); continue
    text = read(".claude", "agents", fn)
    m = re.match(r"---\n(.*?)\n---\n", text, re.S)
    if not m:
        errors.append(f"{fn}: missing frontmatter"); continue
    fm = dict(l.split(":", 1) for l in m.group(1).splitlines() if ":" in l)
    fm = {k.strip(): v.strip() for k, v in fm.items()}
    for key in ("name", "description", "tools"):
        if not fm.get(key): errors.append(f"{fn}: missing or empty {key}")
    name = fm.get("name", "")
    if name + ".md" != fn: errors.append(f"{fn}: name '{name}' does not match the file name")
    if name in names: errors.append(f"{fn}: duplicate name {name}")
    names[name] = fn
    if name not in FENCES:
        errors.append(f"{fn}: {name} is not one of the 18 matrix agents"); continue
    tools = [t.strip() for t in fm.get("tools", "").split(",")]
    if sorted(tools) != sorted(FENCES[name]):
        errors.append(f"{fn}: tools differ from the fence: {sorted(set(tools) ^ set(FENCES[name]))}")
    if "*" in fm.get("tools", ""): errors.append(f"{fn}: wildcard in tools")
    if re.search(r":\s", fm.get("description", "")): errors.append(f"{fn}: unquoted colon in description breaks YAML")
    if name != "factory-engineer":
        for s in SECTIONS:
            if s not in text: errors.append(f"{fn}: missing section {s}")
for name in FENCES:
    if name not in names: errors.append(f"agents: required agent {name} is missing")

hooks = ["guard-dangerous.sh", "format-scala.sh", "verify-tests-ran.sh", "validate-agent-files.sh"]
for h in hooks:
    path = p(".claude", "hooks", h)
    if not os.path.exists(path):
        errors.append(f"hooks: {h} is missing"); continue
    if not os.access(path, os.X_OK): errors.append(f"hooks: {h} is not executable")
    if subprocess.run(["bash", "-n", path], capture_output=True).returncode != 0:
        errors.append(f"hooks: {h} fails bash -n")

settings, mcp = {}, {}
try: settings = json.loads(read(".claude", "settings.json"))
except Exception as e: errors.append(f"settings.json: {e}")
try: mcp = json.loads(read(".mcp.json"))
except Exception as e: errors.append(f".mcp.json: {e}")

def commands(event):
    return [h.get("command", "") for b in settings.get("hooks", {}).get(event, []) for h in b.get("hooks", [])]
WIRING = {"PreToolUse": ["guard-dangerous.sh"], "PostToolUse": ["format-scala.sh", "validate-agent-files.sh"],
          "Stop": ["verify-tests-ran.sh"], "SubagentStop": ["verify-tests-ran.sh"]}
for event, scripts in WIRING.items():
    cmds = commands(event)
    for c in cmds:
        if not c.startswith('"$CLAUDE_PROJECT_DIR"/.claude/hooks/'):
            errors.append(f"settings.json: {event} command is not anchored: {c}")
    for s in scripts:
        if not any(s in c for c in cmds): errors.append(f"settings.json: {s} is not wired to {event}")
deny = settings.get("permissions", {}).get("deny", [])
for rule in ["Read(**/.env)", "Bash(terraform apply:*)", "Bash(terraform destroy:*)", "Bash(git push --force:*)",
             "Bash(git push -f:*)", "Bash(aws s3 rb:*)", "Bash(aws kms schedule-key-deletion:*)"]:
    if rule not in deny: errors.append(f"settings.json: missing deny rule {rule}")
if any(".env.example" in r or r.endswith(".env.*)") for r in deny):
    errors.append("settings.json: a deny rule would block .env.example")

servers = mcp.get("mcpServers", {})
for name in ("github", "aws-api", "aws-docs", "terraform"):
    if name not in servers: errors.append(f".mcp.json: server {name} is missing")
raw = json.dumps(mcp)
if "latest" in raw: errors.append(".mcp.json: floating version")
if servers.get("aws-api", {}).get("env", {}).get("READ_OPERATIONS_ONLY") != "true":
    errors.append(".mcp.json: aws-api is not READ_OPERATIONS_ONLY=true")
if "GITHUB_READ_ONLY=1" not in raw: errors.append(".mcp.json: github is not read-only")
if "--toolsets=registry" not in raw: errors.append(".mcp.json: terraform is not limited to the registry toolset")
for name, s in servers.items():
    for k, v in s.get("env", {}).items():
        if re.search(r"(TOKEN|SECRET|KEY)", k) and not re.fullmatch(r"\$\{[A-Z0-9_]+\}", str(v)):
            errors.append(f".mcp.json: {name}.{k} must be an environment reference")

doc = read("docs", "agents.md") if os.path.exists(p("docs", "agents.md")) else ""
memory = read("CLAUDE.md") if os.path.exists(p("CLAUDE.md")) else ""
for name in FENCES:
    if f"`{name}`" not in doc: errors.append(f"docs/agents.md: {name} is not in the ownership map")
if "@docs/agents.md" not in memory: errors.append("CLAUDE.md: docs/agents.md is not imported")
for cmd in ("deploy", "rollback", "incident", "run-pipeline", "experiment"):
    path = p(".claude", "commands", cmd + ".md")
    if not os.path.exists(path):
        errors.append(f"commands: {cmd}.md is missing"); continue
    text = read(".claude", "commands", cmd + ".md")
    if not any(f"`{n}`" in text for n in FENCES): errors.append(f"commands: {cmd}.md names no agent")
    if "## Gates" not in text: errors.append(f"commands: {cmd}.md states no gates")

for e in errors: print("FAIL:", e)
print(f"validate-agent-files: {len(names)} agents, {len(errors)} finding(s)")
sys.exit(1 if errors else 0)
PY
)

if python3 -I -c "$VALIDATOR" "$ROOT" >&2; then exit 0; fi
exit "$FAIL"
