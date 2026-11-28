output "cluster_id" {
  description = "EMR cluster id. The owner's hard stop and the evidence script use it."
  value       = aws_emr_cluster.demo.id
}

output "demo_run_id" {
  value = var.demo_run_id
}

output "cluster_name" {
  description = "Also known before apply (scholarchain-demo-<demo_run_id>): the fallback stop recipe in the README finds the cluster by this name when apply never returned outputs."
  value       = local.cluster_name
}

output "graph_run_id" {
  value = local.graph_run_id
}

output "graph_output_uri" {
  value = local.graph_out
}

output "r4_output_uri" {
  value = local.r4_out
}

output "checkpoint_uri" {
  value = local.graph_ckpt
}

output "emr_log_uri" {
  value = local.log_uri
}

output "endpoint_ids" {
  description = "Interface endpoints of this run. Each bills per hour (about 0.011 USD) until the root is destroyed, even after the cluster has ended."
  value       = { for k, e in aws_vpc_endpoint.interface : k => e.id }
}

output "endpoint_security_group_id" {
  value = aws_security_group.endpoints.id
}

output "cluster_egress_https_to_vpc" {
  description = "Observed at plan time: does each cluster group allow tcp 443 egress to 0.0.0.0/0 (needed to reach the endpoint ENIs)."
  value       = local.cluster_egress_https_to_vpc
}

output "s3_gateway_endpoint_policy" {
  description = "Observed policy JSON of the pre-existing S3 gateway endpoint (read only)."
  value       = data.aws_vpc_endpoint.s3.policy
}

output "owner_destroy_command" {
  description = "The owner types this after the evidence is collected. It ends the endpoints and their billing. Nothing here runs it."
  value       = "terraform -chdir=infra/emr-b2/demo-h2s destroy"
}

output "owner_hard_stop_command" {
  description = "The owner types this at the hard deadline if the cluster is still alive. Nothing here runs it."
  value       = "aws emr terminate-clusters --cluster-ids ${aws_emr_cluster.demo.id} --region ${var.region} --profile scholarchain-ohio"
}

output "evidence_command" {
  value = "scripts/emr-demo-evidence.sh --cluster-id ${aws_emr_cluster.demo.id} --demo-run-id ${var.demo_run_id}"
}

output "fallback_owner_stop_command" {
  description = "Same stop by cluster NAME, for the case where apply never returned a cluster id. Run the first command, then terminate the id it prints."
  value       = "aws emr list-clusters --active --region ${var.region} --profile scholarchain-ohio --query \"Clusters[?Name=='${local.cluster_name}'].[Id,Status.State]\" --output text"
}

output "hadoop_step_command" {
  description = "Null unless enable_hadoop_step. The exact command string of step demo-hadoop-chain; `terraform output -raw hadoop_step_command > FILE` feeds scripts/emr-demo-evidence.sh --expect-hadoop --hadoop-command-file FILE."
  value       = var.enable_hadoop_step ? local.hadoop_step_command : null
}

output "localize_step_command" {
  description = "Exact command of the demo-localize-resolution step; scripts/emr-demo-evidence.sh --spark-from-hadoop compares the recorded step with it."
  value       = local.localize_step_command
}

output "yarn_step_command" {
  description = "Null unless enable_yarn_step. The exact command string of step demo-yarn-j01; `terraform output -raw yarn_step_command > FILE` feeds scripts/emr-demo-evidence.sh --yarn-j01 --yarn-command-file FILE."
  value       = var.enable_yarn_step ? local.yarn_step_command : null
}

output "scale_hadoop_step_command" {
  description = "Null unless enable_scale_hadoop_step. The exact command string of step demo-scale-hadoop; `terraform output -raw scale_hadoop_step_command > FILE` feeds scripts/emr-demo-evidence.sh --scale-hadoop-command-file FILE."
  value       = var.enable_scale_hadoop_step ? local.scale_hadoop_step_command : null
}
