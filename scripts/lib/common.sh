# shellcheck shell=bash
# scripts/lib/common.sh: helpers shared by the ScholarChain automation scripts. Sourced, never run.
# Owner: infra-engineer. Callers set `set -Eeuo pipefail` first.
#
# Contract for every script here:
#   - Noninteractive: nothing reads a terminal. Missing input is an error, never a prompt.
#   - Step markers on stdout, greppable:  ::step:: <script> <step> START|OK|FAIL|SKIP [detail]
#   - Exit codes: 0 ok, 1 failure, 2 usage, 4 refused (dirty tree, missing or wrong approval).
#   - Dry run is the default. A mutating step needs --execute AND the approval variable
#     SCHOLARCHAIN_APPROVED_PLAN_SHA256 equal to the checksum of the exact plan file, so a human
#     decision about one plan can never authorize another.
#   - No credentials are read, written or embedded. AWS access comes from the caller's environment
#     (profile NAME via AWS_PROFILE); this library never opens ~/.aws.

SC_EX_USAGE=2
SC_EX_REFUSED=4

sc_init() { # sc_init <script-name>
  SC_SCRIPT=$1
  SC_ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)
  export TF_IN_AUTOMATION=1 TF_INPUT=0 CHECKPOINT_DISABLE=1
  umask 077
}

sc_step() { # sc_step <step> <state> [detail]
  printf '::step:: %s %s %s%s\n' "$SC_SCRIPT" "$1" "$2" "${3:+ $3}"
}

sc_die() { # sc_die <exit-code> <message>
  local code=$1; shift
  printf '::step:: %s fatal FAIL %s\n' "$SC_SCRIPT" "$*" >&2
  exit "$code"
}

sc_arg() { # sc_arg <flag> <value>: value must exist and not look like a flag
  [ -n "${2:-}" ] && [ "${2:0:2}" != "--" ] || sc_die $SC_EX_USAGE "$1 needs a value"
  printf '%s' "$2"
}

sc_need() { command -v "$1" >/dev/null 2>&1 || sc_die 1 "required tool not found: $1"; }

sc_sha256() { sha256sum -- "$1" | cut -d' ' -f1; }

# Refuse unless HEAD's tree equals the working tree: no tracked change, staged change or untracked
# file other than generated Terraform and Python cache output.
sc_require_clean_tree() {
  local dirty
  dirty=$(git -C "$SC_ROOT" status --porcelain --untracked-files=all 2>/dev/null \
    | grep -v -E '^\?\? .*(/\.terraform/|\.terraform\.lock\.hcl$|__pycache__/)' || true)
  if [ -n "$dirty" ]; then
    printf '%s\n' "$dirty" | head -20 >&2
    sc_die $SC_EX_REFUSED "dirty working tree; commit or stash first"
  fi
  SC_COMMIT=$(git -C "$SC_ROOT" rev-parse HEAD)
}

# sc_require_approval <plan-sha256> <execute: true|false>
# Always prints nothing; returns 0 when the approval variable matches. Used only for --execute.
sc_require_approval() {
  [ -n "${SCHOLARCHAIN_APPROVED_PLAN_SHA256:-}" ] \
    || sc_die $SC_EX_REFUSED "SCHOLARCHAIN_APPROVED_PLAN_SHA256 is not set; a human must set it to the reviewed plan checksum"
  [ "$SCHOLARCHAIN_APPROVED_PLAN_SHA256" = "$1" ] \
    || sc_die $SC_EX_REFUSED "approved checksum does not match this plan file ($1)"
}

# sc_verify_identity <expected-account> <expected-region>: read-only STS check, live runs only.
sc_verify_identity() {
  local got
  sc_need aws
  got=$(timeout 30 aws sts get-caller-identity --query Account --output text) \
    || sc_die 1 "sts get-caller-identity failed"
  [ "$got" = "$1" ] || sc_die $SC_EX_REFUSED "credentials belong to account $got, expected $1"
  [ "${AWS_REGION:-${AWS_DEFAULT_REGION:-}}" = "$2" ] \
    || sc_die $SC_EX_REFUSED "AWS_REGION must equal $2 for a live run"
}

# sc_new_run_dir <root> : creates a fresh directory; never reuses one.
sc_new_run_dir() {
  local d
  d="$1/$SC_SCRIPT-$(date -u +%Y%m%dT%H%M%SZ)-$$"
  mkdir -p -- "$1" && mkdir -- "$d" || sc_die 1 "cannot create run directory $d"
  printf '%s' "$d"
}
