# Read-only lookups of the assets that already exist in the account. A lookup that finds nothing fails
# the plan, which is the intended behavior: this root never creates a VPC, subnet, security group or role.
data "aws_caller_identity" "current" {}

data "aws_vpc" "b2" {
  id = var.vpc_id
}

data "aws_subnet" "private" {
  id = var.private_subnet_id
}

# The route table associated with the private subnet. It receives ONE default route to the NAT.
data "aws_route_table" "private" {
  subnet_id = var.private_subnet_id
}

data "aws_security_group" "primary" {
  id = var.primary_security_group_id
}

data "aws_security_group" "core" {
  id = var.core_security_group_id
}

data "aws_security_group" "service_access" {
  id = var.service_access_security_group_id
}

data "aws_iam_role" "emr_service" {
  name = var.emr_service_role_name
}

data "aws_iam_role" "emr_ec2" {
  name = var.emr_ec2_role_name
}

data "aws_iam_instance_profile" "emr_ec2" {
  name = var.emr_ec2_role_name
}
