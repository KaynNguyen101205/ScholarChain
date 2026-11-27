# Per-run Amazon Neptune ANALYTICS graph (service neptune-graph, openCypher over HTTPS with SigV4).
# This is NOT an Amazon Neptune database cluster (aws_neptune_cluster): see README for why.
#
# Cost: provisioned memory is billed per hour for as long as the graph exists (16 m-NCU = 0.48 USD
# per hour in us-east-2). Destroy the graph when the demo is done.
#
# Security: public_connectivity = true makes the graph endpoint reachable from the internet, but
# every request must still be signed with IAM credentials (SigV4); there is no anonymous access.
# It is needed because the demo VPC has only private subnets with no NAT or internet route, so a
# private (VPC-only) graph could not be queried from the owner's laptop. Nothing is created in the VPC.

locals {
  graph_name = "scholarchain-demo-graph-${var.demo_run_id}"
}

resource "aws_neptunegraph_graph" "graph" {
  graph_name         = local.graph_name
  provisioned_memory = var.provisioned_memory

  # The provider default for replica_count is 1, which would double the hourly cost.
  replica_count = 0

  # Demo graph: deletion allowed so the owner's teardown works. The provider deletes without a
  # final snapshot (SkipSnapshot is hard-coded true in provider 6.44.0).
  deletion_protection = false

  public_connectivity = true

  tags = {
    Name = local.graph_name
  }

  timeouts {
    create = "30m"
    update = "30m"
    delete = "30m"
  }
}
