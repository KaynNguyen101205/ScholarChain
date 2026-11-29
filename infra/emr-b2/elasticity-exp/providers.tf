# Credentials and profile come from the operator environment (AWS_PROFILE=scholarchain-ohio).
# allowed_account_ids makes a plan against any other account fail.
provider "aws" {
  region              = var.region
  allowed_account_ids = [var.account_id]

  default_tags {
    tags = {
      "scholarchain:project"     = "scholarchain"
      "scholarchain:managed-by"  = "terraform"
      "scholarchain:b2-root"     = "infra/emr-b2/elasticity-exp"
      "scholarchain:demo-run-id" = var.demo_run_id
    }
  }
}
