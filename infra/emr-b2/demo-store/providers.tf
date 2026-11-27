provider "aws" {
  region              = var.region
  allowed_account_ids = [var.account_id]

  default_tags {
    tags = {
      "scholarchain:project"     = "scholarchain"
      "scholarchain:managed-by"  = "terraform"
      "scholarchain:b2-root"     = "infra/emr-b2/demo-store"
      "scholarchain:demo-run-id" = var.demo_run_id
    }
  }
}
