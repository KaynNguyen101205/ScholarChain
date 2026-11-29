output "cluster_id" {
  value       = aws_emr_cluster.exp.id
  description = "EMR job flow id (j-...)."
}

output "task_instance_group_id" {
  value       = aws_emr_instance_group.task.id
  description = "Instance group id that the owner resizes (README)."
}

output "dashboard_name" {
  value = aws_cloudwatch_dashboard.exp.dashboard_name
}
