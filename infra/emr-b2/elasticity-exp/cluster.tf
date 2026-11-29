# Elasticity experiment (demonstration items 19 and 20): one small EMR cluster with a primary, one core node and
# a TASK instance group that the owner resizes while a load runs, plus a CloudWatch dashboard.
# Same network as demo-h2s (no NAT, no internet route; endpoints.tf). No bootstrap action, no pinned artifact and no
# step: the load is added by the owner (README). The cluster stops by itself after the idle timeout, and the
# owner-typed teardown of this root removes it. Bounds: the task group starts at 1 or 2 nodes; the README tells the
# owner to stay at 3 or fewer (a convention, not enforced here); all nodes are one small instance type.
resource "aws_emr_cluster" "exp" {
  name          = "scholarchain-elasticity-${var.demo_run_id}"
  release_label = "emr-7.14.0"
  applications  = ["Hadoop"]

  service_role         = data.aws_iam_role.emr_service.arn
  ebs_root_volume_size = 32

  step_concurrency_level            = 2
  keep_job_flow_alive_when_no_steps = true
  termination_protection            = false
  unhealthy_node_replacement        = false

  auto_termination_policy {
    idle_timeout = var.idle_timeout_seconds
  }

  ec2_attributes {
    subnet_id                         = data.aws_subnet.private.id
    instance_profile                  = data.aws_iam_instance_profile.emr_ec2.arn
    emr_managed_master_security_group = data.aws_security_group.primary.id
    emr_managed_slave_security_group  = data.aws_security_group.core.id
    service_access_security_group     = data.aws_security_group.service_access.id
  }

  master_instance_group {
    name           = "exp-primary"
    instance_type  = var.node_instance_type
    instance_count = 1
  }

  core_instance_group {
    name           = "exp-core"
    instance_type  = var.node_instance_type
    instance_count = 1
  }

  tags = {
    Name                                       = "scholarchain-elasticity-${var.demo_run_id}"
    "scholarchain:experiment"                  = "elasticity"
    "scholarchain:demo-run-id"                 = var.demo_run_id
    "for-use-with-amazon-emr-managed-policies" = "true"
  }

  # The endpoints and their security group rules must exist before any node boots: with no internet route, a
  # node that boots first hangs on its first service call.
  depends_on = [
    aws_vpc_endpoint.interface,
    aws_vpc_security_group_ingress_rule.endpoints_from_primary,
    aws_vpc_security_group_ingress_rule.endpoints_from_core,
  ]

  lifecycle {
    precondition {
      condition     = data.aws_caller_identity.current.account_id == var.account_id
      error_message = "The credentials belong to a different account than var.account_id."
    }
    precondition {
      condition     = data.aws_subnet.private.vpc_id == data.aws_vpc.b2.id
      error_message = "private_subnet_id does not belong to vpc_id."
    }
    precondition {
      condition = length([
        for r in data.aws_route_table.private.routes : r
        if contains(["0.0.0.0/0", "0.0.0.0/1", "128.0.0.0/1"], r.cidr_block) || contains(["::/0", "::/1", "8000::/1"], r.ipv6_cidr_block)
      ]) == 0
      error_message = "The private route table has a default-style route; this root is only for a subnet with no internet path."
    }
    precondition {
      condition     = data.aws_vpc_endpoint.s3.vpc_endpoint_type == "Gateway" && contains(data.aws_vpc_endpoint.s3.route_table_ids, data.aws_route_table.private.id)
      error_message = "No S3 gateway endpoint is attached to the private subnet's route table; nodes could not reach S3 or the EMR repositories."
    }
  }
}

resource "aws_emr_instance_group" "task" {
  name           = "exp-task"
  cluster_id     = aws_emr_cluster.exp.id
  instance_type  = var.node_instance_type
  instance_count = var.task_initial_count
}

# One dashboard of the YARN and node metrics that EMR publishes in the AWS/ElasticMapReduce namespace per
# job flow. Names are from the EMR "Metrics reported by Amazon EMR in CloudWatch" page; whether each one has
# data on this cluster is checked by collect-evidence.sh, not assumed.
resource "aws_cloudwatch_dashboard" "exp" {
  dashboard_name = "scholarchain-elasticity-${var.demo_run_id}"
  dashboard_body = jsonencode({
    widgets = [
      {
        type = "metric", x = 0, y = 0, width = 12, height = 6
        properties = {
          title  = "YARN nodes (scale-out and scale-in)"
          region = var.region
          period = 300
          stat   = "Maximum"
          metrics = [
            ["AWS/ElasticMapReduce", "MRTotalNodes", "JobFlowId", aws_emr_cluster.exp.id],
            [".", "MRActiveNodes", ".", "."],
            [".", "CoreNodesRunning", ".", "."],
            [".", "TaskNodesRunning", ".", "."],
          ]
        }
      },
      {
        type = "metric", x = 12, y = 0, width = 12, height = 6
        properties = {
          title  = "YARN memory and containers"
          region = var.region
          period = 300
          stat   = "Average"
          metrics = [
            ["AWS/ElasticMapReduce", "YARNMemoryAvailablePercentage", "JobFlowId", aws_emr_cluster.exp.id],
            [".", "ContainerAllocated", ".", "."],
            [".", "ContainerPending", ".", "."],
          ]
        }
      },
      {
        type = "metric", x = 0, y = 6, width = 12, height = 6
        properties = {
          title  = "Applications and idleness"
          region = var.region
          period = 300
          stat   = "Maximum"
          metrics = [
            ["AWS/ElasticMapReduce", "AppsRunning", "JobFlowId", aws_emr_cluster.exp.id],
            [".", "AppsPending", ".", "."],
            [".", "IsIdle", ".", "."],
          ]
        }
      },
    ]
  })
}
