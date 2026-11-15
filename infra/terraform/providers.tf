# Provider configuration. Region and the allowed account come only from explicit input variables.
# No credentials, profiles, keys or secret values are configured here.

provider "aws" {
  region              = var.region
  allowed_account_ids = [var.account_id]
}
