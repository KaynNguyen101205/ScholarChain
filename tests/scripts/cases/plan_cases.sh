# shellcheck shell=bash
# plan.sh cases (WO-P13-T1 item 3). Stub terraform and stub aws only; run in the disposable clone.
# The first case runs before any Terraform root exists; then a stub root module is committed in
# the clone at infra/terraform/environments/dev (never applied; terraform is a stub).

ACCT=111122223333
REG=us-east-1

plan_stub() { # plan_stub <plan exit> <plan json file> [observed account]
  h_env TF_STUB_MODE plan
  h_env TF_PLAN_EXIT "$1"
  h_env TF_PLAN_JSON "$2"
  h_env AWS_STUB_MODE identity
  h_env AWS_STUB_ACCOUNT "${3:-$ACCT}"
}

plan_json() { # plan_json <name> <resource changes JSON> <marker>: writes a synthetic show -json plan
  local f=$CASE/$1
  printf '{"format_version":"1.2","terraform_version":"1.9.8","variables":{"db_password":{"value":"VAR-%s"}},"resource_changes":%s,"output_changes":{}}\n' "$3" "$2" >"$f"
  printf '%s' "$f"
}

plan_common_checks() { # after a successful plan run
  h_expect "aws sts identity read once" calls_count '^aws sts get-caller-identity --query Account --output text$' 1
  h_expect "terraform init once" calls_count '^terraform -chdir=[^ ]+/infra/terraform/environments/dev init ' 1
  h_expect "terraform plan once with -detailed-exitcode" calls_count '^terraform -chdir=[^ ]+ plan -detailed-exitcode ' 1
  h_expect "no apply, destroy, import or state call" calls_lack '^terraform .* (apply|destroy|import|state|taint|force-unlock)( |$)'
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_expect "plan-meta planSha256 = SHA-256 of the plan file" json_is "$EV/plan-meta.json" planSha256 "\"$(sha_of "$EV/tfplan")\""
  h_expect "plan-meta summarySha256 = SHA-256 of plan-summary.json" json_is "$EV/plan-meta.json" summarySha256 "\"$(sha_of "$EV/plan-summary.json")\""
  h_expect "plan-meta sourceCommit = clone HEAD" json_is "$EV/plan-meta.json" sourceCommit "\"$CLONE_HEAD\""
  h_expect "plan-meta dirty=false" json_is "$EV/plan-meta.json" dirty false
  h_expect "binary plan mode 600" test "$(stat -c %a "$EV/tfplan")" = 600
  h_expect "the unredacted show -json copy is gone" no_file_named "$EV" 'plan.raw.json'
  h_expect "no unredacted copy left in TMPDIR" no_file_named "$CASE/tmp" 'plan.raw.json'
}

plan_cases() {
  local S=$CLONE/scripts/plan.sh MARK J

  h_case PLN-01 "plan.sh with no Terraform configuration: PENDING(D-14) exit 3, no terraform or aws process, no run directory"
  plan_stub 0 /dev/null
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 3" rc_is 3
  h_expect "PENDING(D-14) marker" out_has 'context PENDING PENDING\(D-14\)'
  h_expect "no stub call" calls_empty
  h_expect "no run directory" is_absent "$EV"
  h_end

  mkdir -p "$CLONE/infra/terraform/environments/dev"
  printf '# Test-only stub root module in a disposable clone (WO-P13-T1). Never planned or applied for real.\nterraform {}\n' \
    >"$CLONE/infra/terraform/environments/dev/main.tf"
  h_clone_commit "test-only: stub Terraform root (disposable clone)" infra/terraform/environments/dev/main.tf

  h_case PLN-02 "plan.sh --dry-run: commands recorded, label DRY_RUN, exit 0, and zero terraform/aws calls (empty call log)"
  plan_stub 0 /dev/null
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --dry-run --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "call log empty" calls_empty
  h_expect "plan-commands.txt lists terraform plan" f_has "$EV/plan-commands.txt" 'terraform -chdir=.* plan -detailed-exitcode'
  h_expect "plan-commands.txt label DRY_RUN" f_has "$EV/plan-commands.txt" '^# evidence-label: DRY_RUN$'
  h_expect "no binary plan" is_absent "$EV/tfplan"
  h_end

  h_case PLN-03 "plan.sh, detailed exit 0: NO_CHANGES recorded, exit 0, plan SHA-256 bound in plan-meta, raw JSON deleted"
  MARK=$(od -An -tx1 -N8 /dev/urandom | tr -d ' \n')
  J=$(plan_json noop.json '[{"address":"aws_s3_bucket.b","mode":"managed","type":"aws_s3_bucket","change":{"actions":["no-op"]}}]' "$MARK")
  plan_stub 0 "$J"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "result=NO_CHANGES" out_has 'plan OK result=NO_CHANGES detailed-exitcode=0'
  h_expect "summary verdict NO_CHANGES" json_is "$EV/plan-summary.json" verdict '"NO_CHANGES"'
  h_expect "show -json called once" calls_count '^terraform -chdir=[^ ]+ show -json ' 1
  plan_common_checks
  h_expect "the variable value is absent from every evidence file" tree_lacks_fixed "$EV" "VAR-$MARK"
  h_end

  h_case PLN-04 "plan.sh, detailed exit 2: CHANGES recorded with counts, IAM, stateful replacement and high-cost lists; sensitive values absent from evidence"
  MARK=$(od -An -tx1 -N8 /dev/urandom | tr -d ' \n')
  J=$(plan_json changes.json '[
    {"address":"aws_iam_role.r","mode":"managed","type":"aws_iam_role","change":{"actions":["create"],"after":{"name":"r","secret_tag":"SENS-'"$MARK"'"},"after_sensitive":{"secret_tag":true}}},
    {"address":"aws_dynamodb_table.t","mode":"managed","type":"aws_dynamodb_table","change":{"actions":["delete","create"]}},
    {"address":"aws_ecs_service.s","mode":"managed","type":"aws_ecs_service","change":{"actions":["update"]}}]' "$MARK")
  plan_stub 2 "$J"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "result=CHANGES" out_has 'plan OK result=CHANGES detailed-exitcode=2'
  h_expect "counts add=2 change=1 destroy=1 replace=1" json_is "$EV/plan-summary.json" counts '{"add":2,"change":1,"destroy":1,"replace":1,"forget":0}'
  h_expect "IAM change listed" json_is "$EV/plan-summary.json" iamChanges.0.address '"aws_iam_role.r"'
  h_expect "stateful replacement listed" json_is "$EV/plan-summary.json" statefulReplacementsOrDeletions.0.address '"aws_dynamodb_table.t"'
  h_expect "high-cost ECS service listed" json_is "$EV/plan-summary.json" highCostResources.0.address '"aws_ecs_service.s"'
  h_expect "humanReviewRequired true" json_is "$EV/plan-summary.json" humanReviewRequired true
  plan_common_checks
  h_expect "the sensitive value is absent from every evidence file" tree_lacks_fixed "$EV" "SENS-$MARK"
  h_expect "the variable value is absent from every evidence file" tree_lacks_fixed "$EV" "VAR-$MARK"
  h_expect "the sensitive value is absent from stdout" out_lacks "SENS-$MARK"
  h_end

  h_case PLN-05 "plan.sh, detailed exit 1: FAIL exit 1, no show, no plan meta"
  plan_stub 1 /dev/null
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "plan FAIL exit=1" out_has 'plan FAIL exit=1'
  h_expect "no show call" calls_lack ' show -json '
  h_expect "no plan-meta" is_absent "$EV/plan-meta.json"
  h_end

  h_case PLN-06 "plan.sh, detailed exit 0 but the plan JSON creates a resource: inconsistent, exit 1, no plan meta"
  J=$(plan_json inconsistent.json '[{"address":"aws_s3_bucket.b","mode":"managed","type":"aws_s3_bucket","change":{"actions":["create"]}}]' x)
  plan_stub 0 "$J"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "no plan-meta" is_absent "$EV/plan-meta.json"
  h_end

  h_case PLN-07 "plan.sh: the credentials' account differs from --account-id: refused exit 4 before any terraform call"
  plan_stub 0 /dev/null 999988887777
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "aws called once" calls_count '^aws ' 1
  h_expect "terraform never called" calls_lack '^terraform'
  h_end

  local bad
  local i=8
  for bad in "../dev" "dev/../dev" "Dev" "d" "dev;id"; do
    h_case "$(printf 'PLN-%02d' "$i")" "plan.sh --env '$bad': refused (exit 4) by the environment-name rule, no tool call, no run directory"
    plan_stub 0 /dev/null
    h_run "$CLONE" bash "$S" --env "$bad" --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
    h_expect "exit 4" rc_is 4
    h_expect "no stub call" calls_empty
    h_expect "no run directory" is_absent "$EV"
    h_end
    i=$((i + 1))
  done

  h_case PLN-13 "plan.sh: a symlinked root escaping infra/terraform/environments is refused (exit 4), no tool call"
  plan_stub 0 /dev/null
  mkdir -p "$CASE/elsewhere"
  printf 'terraform {}\n' >"$CASE/elsewhere/main.tf"
  ln -s "$CASE/elsewhere" "$CLONE/infra/terraform/environments/evil"
  h_run "$CLONE" bash "$S" --env evil --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  rm -f -- "$CLONE/infra/terraform/environments/evil"
  h_expect "exit 4" rc_is 4
  h_expect "root-escapes-environments marker" out_has 'root-escapes-environments'
  h_expect "no stub call" calls_empty
  h_end

  h_case PLN-14 "plan.sh: an 11-digit account ID is refused (exit 4), no tool call"
  plan_stub 0 /dev/null
  h_run "$CLONE" bash "$S" --env dev --account-id 11112222333 --region "$REG" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "no stub call" calls_empty
  h_end

  h_case PLN-15 "plan.sh --auto-approve: refused exit 4, no tool call"
  plan_stub 0 /dev/null
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --auto-approve --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "no stub call" calls_empty
  h_end

  h_case PLN-16 "plan.sh: no AWS_*/TF_* variable reaches the run except the ones the script itself exports"
  J=$(plan_json noop2.json '[]' y)
  plan_stub 0 "$J"
  printf 'env | LC_ALL=C sort | grep -E "^(AWS_|TF_)" > "%s/stub-env.txt" || true\n' "$CASE" >>"$CASE/stub/stub.env"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "the tools saw exactly AWS_DEFAULT_REGION, AWS_REGION, TF_INPUT and TF_IN_AUTOMATION" \
    test "$(sort -u "$CASE/stub-env.txt" | tr '\n' ' ')" = "AWS_DEFAULT_REGION=$REG AWS_REGION=$REG TF_INPUT=0 TF_IN_AUTOMATION=1 "
  h_end

  h_case PLN-17 "plan.sh --label LOCAL_FIXTURE: the plan record carries LOCAL_FIXTURE (which the deploy gate refuses for live, V-OG-13)"
  J=$(plan_json noop3.json '[]' z)
  plan_stub 0 "$J"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --label LOCAL_FIXTURE --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "plan-meta evidenceLabel LOCAL_FIXTURE" json_is "$EV/plan-meta.json" evidenceLabel '"LOCAL_FIXTURE"'
  h_expect "EVIDENCE.txt label LOCAL_FIXTURE" f_has "$EV/EVIDENCE.txt" '^# evidence-label: LOCAL_FIXTURE$'
  h_end

  plan_t1r2_cases
}

# ---------------------------------------------------------------- WO-P13-T1R2: S-1, S-2, F-5

plan_other_repo() { # plan_other_repo <dir>: another repository with its own HEAD and an untracked file
  mkdir -p -- "$1" && "${H_GIT[@]}" -C "$1" init -q && printf 'other\n' >"$1/other.txt" &&
    "${H_GIT[@]}" -C "$1" add -A && "${H_GIT[@]}" -C "$1" commit -q -m other && printf 'untracked\n' >"$1/untracked.txt"
}

plan_inject_case() { # plan_inject_case <id> <variable>: an injected Git config file must not hide an untracked file
  h_case "$1" "plan.sh (S-2): $2 injecting core.excludesFile='*' must not hide an untracked file: plan-meta dirty stays true"
  printf '*\n' >"$CASE/ignore-all"
  printf '[core]\n\texcludesFile = %s\n' "$CASE/ignore-all" >"$CASE/injected.gitconfig"
  printf 'untracked (%s)\n' "$1" >"$CLONE/sc-p13-t1r2-untracked.txt"
  J=$(plan_json "t1r2-$1.json" '[]' "$1")
  plan_stub 0 "$J"
  h_run "$CLONE" env "$2=$CASE/injected.gitconfig" bash "$CLONE/scripts/plan.sh" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  rm -f -- "$CLONE/sc-p13-t1r2-untracked.txt"
  h_expect "exit 0" rc_is 0
  h_expect "plan-meta dirty=true despite the injected configuration" json_is "$EV/plan-meta.json" dirty true
  h_expect "EVIDENCE.txt source-dirty: true" f_has "$EV/EVIDENCE.txt" '^source-dirty: true$'
  h_end
}

plan_t1r2_cases() {
  local S=$CLONE/scripts/plan.sh J D OTHER

  h_case PLN-18 "plan.sh (S-1): --evidence-dir under docs/agent-runs/ is refused (exit 4) before any tool call; nothing is created there"
  D=$CLONE/docs/agent-runs/phase-13/p13-t1r2-plan-run
  plan_stub 0 /dev/null
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$D"
  h_expect "exit 4" rc_is 4
  h_expect "evidence-dir-refused marker" out_has 'evidence FAIL evidence-dir-refused'
  h_expect "REASON=EVIDENCE_IN_TRACKED_SOURCE" out_has '^REASON=EVIDENCE_IN_TRACKED_SOURCE$'
  h_expect "no stub call" calls_empty
  h_expect "no run directory" is_absent "$D"
  h_expect "clone still clean" h_clone_clean
  h_end

  h_case PLN-19 "plan.sh (S-1): SCHOLARCHAIN_EVIDENCE_ROOT under docs/agent-runs/ (no --evidence-dir) is refused (exit 4), no tool call"
  plan_stub 0 /dev/null
  h_run "$CLONE" env SCHOLARCHAIN_EVIDENCE_ROOT="$CLONE/docs/agent-runs" bash "$S" --env dev --account-id "$ACCT" --region "$REG"
  h_expect "exit 4" rc_is 4
  h_expect "evidence-dir-refused marker" out_has 'evidence FAIL evidence-dir-refused'
  h_expect "no stub call" calls_empty
  h_expect "no plan run directory under docs/agent-runs" is_absent "$CLONE/docs/agent-runs/plan"
  h_expect "clone still clean" h_clone_clean
  h_end

  h_case PLN-20 "plan.sh (S-1): --evidence-dir under docs/agent-runs/phase-05 is refused (exit 4), no tool call"
  D=$CLONE/docs/agent-runs/phase-05/p13-t1r2-plan-run
  plan_stub 0 /dev/null
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$D"
  h_expect "exit 4" rc_is 4
  h_expect "no stub call" calls_empty
  h_expect "no run directory" is_absent "$D"
  h_end

  h_case PLN-21 "plan.sh (S-1 control): --evidence-dir under the ignored target/ is accepted and the plan is recorded there (exit 0)"
  D=$CLONE/target/p13-t1r2-plan-run-$(od -An -tx1 -N6 /dev/urandom | tr -d ' \n')
  J=$(plan_json t1r2-noop.json '[]' s1)
  plan_stub 0 "$J"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$D"
  h_expect "exit 0" rc_is 0
  h_expect "plan-meta written under target/" test -f "$D/plan-meta.json"
  h_expect "run directory mode 700" test "$(stat -c %a "$D")" = 700
  h_expect "clone still clean (target/ is ignored)" h_clone_clean
  h_end

  h_case PLN-22 "plan.sh (S-2): GIT_DIR, GIT_WORK_TREE and GIT_INDEX_FILE naming another repository do not change the recorded commit or dirty flag"
  OTHER=$CASE/other
  plan_other_repo "$OTHER" || h_expect "test setup: other repository" false
  J=$(plan_json t1r2-git.json '[]' s2)
  plan_stub 0 "$J"
  h_run "$CLONE" env GIT_DIR="$OTHER/.git" GIT_WORK_TREE="$OTHER" GIT_INDEX_FILE="$CASE/no-such-index" \
    bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "the other repository has another HEAD (setup)" test "$("${H_GIT[@]}" -C "$OTHER" rev-parse HEAD)" != "$CLONE_HEAD"
  h_expect "plan-meta sourceCommit = clone HEAD" json_is "$EV/plan-meta.json" sourceCommit "\"$CLONE_HEAD\""
  h_expect "plan-meta dirty=false (the clone is clean)" json_is "$EV/plan-meta.json" dirty false
  h_expect "EVIDENCE.txt source-commit = clone HEAD" f_has "$EV/EVIDENCE.txt" "^source-commit: $CLONE_HEAD\$"
  h_end

  h_case PLN-23 "plan.sh (S-2 control): an untracked file in the repository is recorded as dirty=true"
  printf 'untracked (PLN-23)\n' >"$CLONE/sc-p13-t1r2-untracked.txt"
  J=$(plan_json t1r2-dirty.json '[]' s2b)
  plan_stub 0 "$J"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  rm -f -- "$CLONE/sc-p13-t1r2-untracked.txt"
  h_expect "exit 0" rc_is 0
  h_expect "plan-meta dirty=true" json_is "$EV/plan-meta.json" dirty true
  h_end

  plan_inject_case PLN-24 GIT_CONFIG_GLOBAL
  plan_inject_case PLN-25 GIT_CONFIG_SYSTEM

  h_case PLN-26 "plan.sh (F-5): terraform show prints partial JSON and fails once, then succeeds: retried into a fresh file, exit 0, summary from the full JSON only"
  J=$(plan_json t1r2-retry.json '[{"address":"aws_iam_role.r","mode":"managed","type":"aws_iam_role","change":{"actions":["create"]}}]' f5)
  plan_stub 2 "$J"
  h_env TF_SHOW_FAILS 1
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "show -json called twice" calls_count '^terraform -chdir=[^ ]+ show -json ' 2
  h_expect "show OK" out_has 'show OK raw-json-deleted'
  h_expect "summary counts from the full plan (add=1)" json_is "$EV/plan-summary.json" counts.add 1
  h_expect "plan.redacted.json is one JSON document" jget "$EV/plan.redacted.json" format_version
  h_expect "no attempt file left in TMPDIR" test -z "$(find "$CASE/tmp" -name '*.attempt-*' -print)"
  h_expect "no attempt file in the run directory" no_file_named "$EV" '*.attempt-*'
  plan_common_checks
  h_end

  h_case PLN-27 "plan.sh (F-5): terraform show fails after partial output on both attempts: FAIL exit 1, no plan meta, no partial file left"
  J=$(plan_json t1r2-retry2.json '[]' f5b)
  plan_stub 0 "$J"
  h_env TF_SHOW_FAILS 2
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "show -json called twice (bounded)" calls_count '^terraform -chdir=[^ ]+ show -json ' 2
  h_expect "show FAIL" out_has 'show FAIL exit=1'
  h_expect "no plan-meta" is_absent "$EV/plan-meta.json"
  h_expect "no plan summary" is_absent "$EV/plan-summary.json"
  h_expect "no attempt or raw file left in TMPDIR" test -z "$(find "$CASE/tmp" \( -name '*.attempt-*' -o -name 'plan.raw.json' \) -print)"
  h_end

  h_case PLN-28 "plan.sh (S-2, common.sh sc_git_dirty contract 'untracked files count as dirty'): the per-user default ignore file \$HOME/.config/git/ignore must not hide an untracked file"
  mkdir -p "$CASE/home/.config/git"
  printf 'sc-p13-t1r2-untracked.txt\n' >"$CASE/home/.config/git/ignore"
  printf 'untracked (PLN-28)\n' >"$CLONE/sc-p13-t1r2-untracked.txt"
  J=$(plan_json t1r2-homeignore.json '[]' s2e)
  plan_stub 0 "$J"
  h_run "$CLONE" bash "$S" --env dev --account-id "$ACCT" --region "$REG" --evidence-dir "$EV"
  rm -f -- "$CLONE/sc-p13-t1r2-untracked.txt"
  h_expect "exit 0" rc_is 0
  h_expect "plan-meta dirty=true despite the per-user ignore file" json_is "$EV/plan-meta.json" dirty true
  h_end
}
