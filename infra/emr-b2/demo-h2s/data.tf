# Read-only lookups of the assets that already exist in the account. A lookup that finds nothing fails
# the plan, which is the intended behavior: this root never creates a VPC, subnet, route table, role or
# the EMR-managed security groups.
data "aws_caller_identity" "current" {}

data "aws_vpc" "b2" {
  id = var.vpc_id
}

data "aws_subnet" "private" {
  id = var.private_subnet_id
}

# The route table associated with the private subnet. Read only: this root adds NO route to it.
data "aws_route_table" "private" {
  subnet_id = var.private_subnet_id
}

# The pre-existing S3 gateway endpoint. Read only, never modified. The plan fails if there is none or if
# more than one available endpoint matches the service name.
data "aws_vpc_endpoint" "s3" {
  vpc_id       = var.vpc_id
  service_name = "com.amazonaws.${var.region}.s3"
  state        = "available"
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

# The cluster security groups' own rules, read so the plan can show whether HTTPS to the endpoint network
# interfaces is allowed (the pre-existing groups are owned elsewhere and are not edited here).
data "aws_vpc_security_group_rules" "cluster" {
  for_each = {
    primary = var.primary_security_group_id
    core    = var.core_security_group_id
  }

  filter {
    name   = "group-id"
    values = [each.value]
  }
}

data "aws_vpc_security_group_rule" "cluster" {
  for_each = toset(flatten([for g in data.aws_vpc_security_group_rules.cluster : g.ids]))

  security_group_rule_id = each.value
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

locals {
  # Per group: true when some egress rule allows tcp 443 (or all protocols) to 0.0.0.0/0, which covers the
  # endpoint network interfaces. Rules that only reference another security group do not.
  cluster_egress_https_to_vpc = {
    for name, g in data.aws_vpc_security_group_rules.cluster : name => anytrue([
      for id in g.ids : (
        data.aws_vpc_security_group_rule.cluster[id].is_egress &&
        data.aws_vpc_security_group_rule.cluster[id].cidr_ipv4 == "0.0.0.0/0" &&
        (data.aws_vpc_security_group_rule.cluster[id].ip_protocol == "-1" ||
          (data.aws_vpc_security_group_rule.cluster[id].ip_protocol == "tcp" &&
            data.aws_vpc_security_group_rule.cluster[id].from_port <= 443 &&
        data.aws_vpc_security_group_rule.cluster[id].to_port >= 443))
      )
    ])
  }
}

# Warning only (a failed check does not stop the plan): the egress side of the cluster groups decides
# whether the endpoint ingress rule can ever be reached.
check "cluster_security_groups_allow_https_egress" {
  assert {
    condition     = alltrue(values(local.cluster_egress_https_to_vpc))
    error_message = "A cluster security group has no egress rule allowing tcp 443 to 0.0.0.0/0, so traffic to the endpoint ENIs would be blocked. The pre-existing groups are not edited here: stop and ask their owner."
  }
}
