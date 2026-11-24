# Separate root for the ScholarChain runtime tier: Neptune, DynamoDB, SQS, ECS, budgets, alarms.
# It is its own Terraform root (own state). It is NOT wired to infra/emr-b2 or to the parent
# infra/terraform root; VPC and subnet IDs arrive as plain input variables.
# AUTHORED ONLY. No init, validate, plan or apply has been run against a provider (see README.md).

terraform {
  required_version = "~> 1.11.1"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.44.0"
    }
  }
}

provider "aws" {
  region              = var.region
  allowed_account_ids = [var.account_id]

  default_tags {
    tags = local.tags
  }
}
