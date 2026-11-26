# Temporary egress for the private core nodes: the same 8-row NAT shape the O32 cluster proved
# (it reached WAITING with it). NAT does not restrict destinations; the security groups allow only
# 443 egress and the cluster lives for minutes.
#
# Why NAT and not interface endpoints: the S3 gateway endpoint already exists and carries S3. The rest of
# EMR's node-to-service traffic (EMR, STS, CloudWatch and friends) would need several interface endpoints,
# each billed per hour per AZ (comparable to the NAT hour) and none of them proven for EMR 7.14.0 here.
# NAT is the cheaper known-good option; the 8 rows are all destroyed by the root's destroy.

resource "aws_internet_gateway" "egress" {
  vpc_id = data.aws_vpc.b2.id

  tags = {
    Name = "scholarchain-demo-${var.demo_run_id}-egress"
  }
}

resource "aws_subnet" "egress" {
  vpc_id                  = data.aws_vpc.b2.id
  cidr_block              = var.egress_subnet_cidr
  availability_zone       = data.aws_subnet.private.availability_zone
  map_public_ip_on_launch = false

  tags = {
    Name = "scholarchain-demo-${var.demo_run_id}-egress"
  }

  lifecycle {
    precondition {
      condition     = data.aws_subnet.private.vpc_id == data.aws_vpc.b2.id
      error_message = "private_subnet_id does not belong to vpc_id."
    }
  }
}

resource "aws_route_table" "egress" {
  vpc_id = data.aws_vpc.b2.id

  tags = {
    Name = "scholarchain-demo-${var.demo_run_id}-egress"
  }
}

resource "aws_route_table_association" "egress" {
  subnet_id      = aws_subnet.egress.id
  route_table_id = aws_route_table.egress.id
}

resource "aws_route" "egress_default_via_igw" {
  route_table_id         = aws_route_table.egress.id
  destination_cidr_block = "0.0.0.0/0"
  gateway_id             = aws_internet_gateway.egress.id
}

resource "aws_eip" "egress" {
  domain = "vpc"

  tags = {
    Name = "scholarchain-demo-${var.demo_run_id}-egress"
  }

  depends_on = [aws_internet_gateway.egress]
}

resource "aws_nat_gateway" "egress" {
  connectivity_type = "public"
  availability_mode = "zonal"
  allocation_id     = aws_eip.egress.id
  subnet_id         = aws_subnet.egress.id

  tags = {
    Name = "scholarchain-demo-${var.demo_run_id}-egress"
  }

  depends_on = [aws_route.egress_default_via_igw]
}

# The only change to an existing network object: one default route on the private subnet's route table.
# It is removed again by the destroy. If a default route already exists there the apply fails closed
# (RouteAlreadyExists) instead of overwriting it.
resource "aws_route" "private_default_via_nat" {
  route_table_id         = data.aws_route_table.private.id
  destination_cidr_block = "0.0.0.0/0"
  nat_gateway_id         = aws_nat_gateway.egress.id
}
