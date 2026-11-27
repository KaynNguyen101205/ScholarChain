# Independent single-run, NAT-less EMR demo root (variant of demo-single). Same Terraform and provider pins
# as infra/emr-b2. No backend block: local state. The state file is the only handle that lets the
# owner-typed destroy find the endpoint security group and the interface endpoints, so keep it until
# teardown is verified.
terraform {
  required_version = "~> 1.11.1"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.44.0"
    }
  }
}
