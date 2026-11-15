# Terraform and provider pins for the single root in infra/terraform (WO-P12-HCL-01).
#
# This file is NOT part of the offline-evaluation pair (variables.tf + locals.tf), which must stay
# free of any terraform, provider, resource or data block.

terraform {
  # Local Terraform is 1.11.1. "~> 1.11.1" allows >= 1.11.1 and < 1.12.0.
  # Cross-variable references inside variable validation blocks need Terraform >= 1.9.
  required_version = "~> 1.11.1"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.44.0"
    }
  }
}
