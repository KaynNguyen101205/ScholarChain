#!/usr/bin/env bash
# Phase 2B Repair 02 human verification matrix.
#
# Run this in your own terminal from the repository root, not through an agent:
#   bash docs/agent-runs/phase-02/phase-2b/repair-02/human-verification-matrix.sh
#
# It reads .gitignore rules only. It creates no file and reads no secret, because
# git check-ignore --no-index works on path names that do not exist.
# Non-verbose mode is used on purpose. With -v, a path matched by a ! rule also exits 0.
# Exit 0 from this script means every row matched. Exit 1 means at least one did not.
set -u

pass=0
fail=0

row() {
  expected=$1
  path=$2
  git check-ignore -q --no-index -- "$path"
  rc=$?
  case "$rc" in
    0) actual=IGNORED ;;
    1) actual=TRACKABLE ;;
    *) actual="ERROR($rc)" ;;
  esac
  rule=$(git check-ignore -v --no-index -- "$path" | cut -f1)
  if [ "$actual" = "$expected" ]; then
    pass=$((pass + 1))
    verdict=PASS
  else
    fail=$((fail + 1))
    verdict=FAIL
  fi
  printf '%-5s expected=%-9s actual=%-9s %-52s %s\n' "$verdict" "$expected" "$actual" "$path" "${rule:-no rule}"
}

echo "== Expected IGNORED: local secrets, keys, and credential stores"
row IGNORED .env
row IGNORED .env.local
row IGNORED infra/terraform/.env
row IGNORED prod.env
row IGNORED x.pem
row IGNORED infra/terraform/deploy.pem
row IGNORED x.secret
row IGNORED x.secrets
row IGNORED id_rsa
row IGNORED id_rsa.bak
row IGNORED id_ed25519_sk
row IGNORED .aws/credentials
row IGNORED .ssh/config
row IGNORED .gnupg/x
row IGNORED .netrc
row IGNORED _netrc
row IGNORED .pgpass
row IGNORED .git-credentials
row IGNORED .credentials
row IGNORED infra/.docker/config.json
row IGNORED infra/.kube/config
row IGNORED credentials.json
row IGNORED modules/storage/credentials
row IGNORED secrets.yaml
row IGNORED secrets.properties

echo "== Expected IGNORED: Terraform state, plans, and variables"
row IGNORED terraform.tfstate
row IGNORED infra/terraform/terraform.tfstate
row IGNORED infra/terraform/terraform.tfstate.backup
row IGNORED infra/terraform/.terraform/terraform.tfstate.lock.info
row IGNORED tfplan
row IGNORED infra/terraform/tfplan
row IGNORED infra/terraform/tfplan.json
row IGNORED infra/terraform/prod.tfplan.json
row IGNORED infra/terraform/terraform.tfvars

echo "== Expected TRACKABLE: safe examples and legitimate source"
row TRACKABLE .env.example
row TRACKABLE infra/terraform/.env.example
row TRACKABLE prod.env.example
row TRACKABLE infra/terraform/dev.tfvars.example
row TRACKABLE infra/terraform/.terraform.lock.hcl
row TRACKABLE infra/terraform/modules/secrets/main.tf
row TRACKABLE credentials.example.json
row TRACKABLE secrets.example.yaml
row TRACKABLE id_rsa.pub
row TRACKABLE docs/agents.md
row TRACKABLE docs/id_rsa.md
row TRACKABLE docs/tfplan.md
row TRACKABLE scripts/tfplan.sh
row TRACKABLE infra/terraform/tfplan.tf
row TRACKABLE modules/storage/src/main/scala/Credentials.scala
row TRACKABLE modules/storage/src/main/scala/SecretsReader.scala
row TRACKABLE modules/storage/src/main/scala/credentials/Loader.scala

echo
echo "RESULT pass=$pass fail=$fail"
[ "$fail" -eq 0 ]
