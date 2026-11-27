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

output "nat_gateway_id" {
  description = "Billed per hour until the root is destroyed, even after the cluster has ended."
  value       = aws_nat_gateway.egress.id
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
