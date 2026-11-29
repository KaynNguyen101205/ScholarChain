# Network for a cluster with NO internet path: no internet gateway, no public subnet, no NAT, no elastic IP,
# no default route, nothing that replaces them. Reachability is exactly:
#   - S3 (data, Amazon Linux 2023 repo, EMR repo, EMR system log bucket): the PRE-EXISTING gateway endpoint
#     on the private route table (data.aws_vpc_endpoint.s3), not created or changed here;
#   - the services below: interface endpoints with private DNS in the private subnet's AZ.
# Why these: the EMR documentation lists the Amazon Linux and EMR repository buckets and the EMR system log
# bucket as S3 needs (all via the S3 endpoint), and says an interface endpoint exists for the EMR API
# (elasticmapreduce). For EMR 7.x the documentation does NOT list which other services a node calls, so sts
# (the bootstrap and localizer verify the account), ec2, monitoring and logs are precautionary and flagged
# as unverified in the review of demo-h2s. The service-access path (9443 and 8443) already works inside the VPC.

resource "aws_security_group" "endpoints" {
  name        = "scholarchain-demo-${var.demo_run_id}-vpce"
  description = "Interface endpoint ENIs of one demo run: HTTPS from the EMR cluster groups only"
  vpc_id      = data.aws_vpc.b2.id

  tags = {
    Name = "scholarchain-demo-${var.demo_run_id}-vpce"
  }

  lifecycle {
    precondition {
      condition     = data.aws_subnet.private.vpc_id == data.aws_vpc.b2.id
      error_message = "private_subnet_id does not belong to vpc_id."
    }
    precondition {
      condition     = data.aws_vpc.b2.enable_dns_support && data.aws_vpc.b2.enable_dns_hostnames
      error_message = "Private DNS for interface endpoints needs enableDnsSupport and enableDnsHostnames on the VPC."
    }
  }
}

# Ingress only: a security group created without inline rules has no egress, and none is needed because the
# endpoint ENIs only answer connections that the nodes open (stateful).
resource "aws_vpc_security_group_ingress_rule" "endpoints_from_primary" {
  security_group_id            = aws_security_group.endpoints.id
  referenced_security_group_id = data.aws_security_group.primary.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443
  description                  = "HTTPS from the EMR primary group"
}

resource "aws_vpc_security_group_ingress_rule" "endpoints_from_core" {
  security_group_id            = aws_security_group.endpoints.id
  referenced_security_group_id = data.aws_security_group.core.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443
  description                  = "HTTPS from the EMR core group"
}

# Endpoint policies: the AWS default (full access) on all five, for the first attempt. A restrictive policy
# could itself be the reason a node call fails, and the first attempt must show only whether the network
# path works. Access is limited by the endpoint security group (443 from the two cluster groups only) and
# by the instance role's IAM policy. Tightening is a later, separate change.
resource "aws_vpc_endpoint" "interface" {
  for_each = var.interface_endpoint_services

  vpc_id              = data.aws_vpc.b2.id
  service_name        = "com.amazonaws.${var.region}.${each.value}"
  vpc_endpoint_type   = "Interface"
  subnet_ids          = [data.aws_subnet.private.id]
  security_group_ids  = [aws_security_group.endpoints.id]
  private_dns_enabled = true
  ip_address_type     = "ipv4"

  tags = {
    Name = "scholarchain-demo-${var.demo_run_id}-${each.value}"
  }
}
