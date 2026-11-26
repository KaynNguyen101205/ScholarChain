# Independent single-run EMR demo root. Same Terraform and provider pins as infra/emr-b2.
# No backend block: local state (see README, "State"). The state file is the only handle that lets
# the owner-typed destroy find the NAT, EIP and routes, so keep it until teardown is verified.
terraform {
  required_version = "~> 1.11.1"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.44.0"
    }
  }
}
