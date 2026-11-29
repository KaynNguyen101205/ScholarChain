# NAT-less variant of demo-single: same cluster, steps, pins and stop design, and no internet route at all.
# One bounded EMR run, declared directly (aws_emr_cluster), not through CloudFormation, so the root's
# destroy terminates it (no DeletionPolicy Retain). Nothing here uses EventBridge Scheduler, Lambda or any
# service that recreates a scheduler; the stop design is four in-policy layers:
#   1. auto_termination_policy.idle_timeout   EMR ends an idle cluster (default 300 s)
#   2. keep_job_flow_alive_when_no_steps=false the cluster ends after the last step
#   3. every step: ActionOnFailure=TERMINATE_CLUSTER and a `timeout` wrapper in the step command
#   4. the owner-typed stop at the hard deadline (README), the control of last resort
resource "aws_emr_cluster" "demo" {
  name          = local.cluster_name
  release_label = "emr-7.14.0"
  applications  = ["Hadoop", "Spark"]

  service_role         = data.aws_iam_role.emr_service.arn
  log_uri              = local.log_uri
  ebs_root_volume_size = 32

  step_concurrency_level            = 1
  keep_job_flow_alive_when_no_steps = false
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
    name           = "demo-primary"
    instance_type  = "m5.2xlarge"
    instance_count = 1

    ebs_config {
      type                 = "gp3"
      size                 = 64
      iops                 = 3000
      throughput           = 125
      volumes_per_instance = 1
    }
  }

  # No core group: Spark reads the Hadoop resolution run from a local path, so everything runs on this one
  # node (m5.2xlarge, 32 GiB; YARN is given 26 GiB in locals.tf).

  configurations_json = jsonencode(local.emr_configurations)

  # Same bootstrap the O32 cluster ran on every node: a hash-checked clock probe that then runs the pinned
  # J11 launcher, which localizes the J11 run to local.j11_local_path and writes one receipt per node.
  bootstrap_action {
    name = "demo-version-bound-j11-clock"
    path = "s3://${var.bucket_name}/${local.clock_bootstrap_key}"
    args = [
      local.clock_bootstrap_sha256,
      "--bucket", var.bucket_name,
      "--key", local.j11_artifact_key,
      "--version-id", local.j11_artifact_version,
      "--sha256", local.j11_artifact_sha256,
      "--size", local.j11_artifact_size,
      "--account-id", var.account_id,
      "--region", var.region,
      "--aws", local.on_node_aws,
      "--",
      "--attempt-id", local.data_namespace,
      "--account-id", var.account_id,
      "--region", var.region,
      "--input-inventory-bucket", var.bucket_name,
      "--input-inventory-key", local.j11_inventory_key,
      "--input-inventory-version-id", local.j11_inventory_version,
      "--input-inventory-sha256", local.j11_inventory_sha256,
      "--destination", local.j11_local_path,
      "--receipts-bucket", var.bucket_name,
      "--receipts-prefix", local.j11_receipts_prefix,
      "--java", local.on_node_java,
      "--aws", local.on_node_aws,
      "--create-parents",
    ]
  }

  # ONE Hadoop step, FIRST in the list (the variable defaults to true in this root). Then the localize step, then
  # the two Spark steps, which READ the Hadoop chain's own outputs of this run. Local-mode MapReduce on the
  # primary node, not YARN (README).
  dynamic "step" {
    for_each = var.enable_hadoop_step ? [1] : []
    content {
      name              = "demo-hadoop-chain"
      action_on_failure = "TERMINATE_CLUSTER"

      hadoop_jar_step {
        jar  = "command-runner.jar"
        args = ["bash", "-c", local.hadoop_step_command]
      }
    }
  }

  # Optional (var.enable_yarn_step): the J01 job on YARN, after the Hadoop chain. CONTINUE: a failed YARN job
  # must not stop the Hadoop to Spark run; scripts/emr-demo-evidence.sh reports it separately.
  dynamic "step" {
    for_each = var.enable_yarn_step ? [1] : []
    content {
      name              = "demo-yarn-j01"
      action_on_failure = "CONTINUE"

      hadoop_jar_step {
        jar  = "command-runner.jar"
        args = ["bash", "-c", local.yarn_step_command]
      }
    }
  }

  # Optional (var.enable_scale_hadoop_step): the four c10k scale stages as plain JVMs on the node (LocalJobRunner, not YARN).
  dynamic "step" {
    for_each = var.enable_scale_hadoop_step ? [1] : []
    content {
      name              = "demo-scale-hadoop"
      action_on_failure = var.scale_chain_spark_from_hadoop ? "TERMINATE_CLUSTER" : "CONTINUE"

      hadoop_jar_step {
        jar  = "command-runner.jar"
        args = ["bash", "-c", local.scale_hadoop_step_command]
      }
    }
  }

  step {
    name              = "demo-localize-resolution"
    action_on_failure = "TERMINATE_CLUSTER"

    hadoop_jar_step {
      jar  = "command-runner.jar"
      args = ["bash", "-c", local.localize_step_command]
    }
  }

  step {
    name              = "demo-collab-graph"
    action_on_failure = "TERMINATE_CLUSTER"

    hadoop_jar_step {
      jar  = "command-runner.jar"
      args = ["bash", "-c", local.graph_step_command]
    }
  }

  step {
    name              = "demo-r4-verifier"
    action_on_failure = "TERMINATE_CLUSTER"

    hadoop_jar_step {
      jar  = "command-runner.jar"
      args = ["bash", "-c", local.r4_step_command]
    }
  }

  tags = {
    Name                                       = local.cluster_name
    "scholarchain:demo-run-id"                 = var.demo_run_id
    "for-use-with-amazon-emr-managed-policies" = "true"
  }

  # The endpoints (private DNS on), their security group rules and the inline policy must exist before any
  # node boots: with no internet route, a node that boots first hangs on its first service call.
  depends_on = [
    aws_vpc_endpoint.interface,
    aws_vpc_security_group_ingress_rule.endpoints_from_primary,
    aws_vpc_security_group_ingress_rule.endpoints_from_core,
    aws_iam_role_policy.ec2_demo,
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
    # No internet-style route on the private table: IPv4 or IPv6 default, or the two halves (/1) that
    # together equal a default. Any other destination (VPC local, the S3 prefix list) is fine.
    precondition {
      condition = length([
        for r in data.aws_route_table.private.routes : r
        if contains(["0.0.0.0/0", "0.0.0.0/1", "128.0.0.0/1"], r.cidr_block) || contains(["::/0", "::/1", "8000::/1"], r.ipv6_cidr_block)
      ]) == 0
      error_message = "The private route table has a default-style route (0.0.0.0/0, ::/0, 0.0.0.0/1, 128.0.0.0/1, ::/1 or 8000::/1). This root is only for a subnet with no internet path; nothing is created or removed here. Stop and ask the owner."
    }
    precondition {
      condition     = data.aws_vpc_endpoint.s3.vpc_endpoint_type == "Gateway" && contains(data.aws_vpc_endpoint.s3.route_table_ids, data.aws_route_table.private.id)
      error_message = "No S3 gateway endpoint is attached to the private subnet's route table. Without it the nodes cannot reach S3, the Amazon Linux repository or the EMR repository bucket."
    }
  }
}
