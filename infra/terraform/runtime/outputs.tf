output "dynamodb_table_names" {
  description = "Created DynamoDB table names by suffix."
  value       = { for k, t in aws_dynamodb_table.this : k => t.name }
}

output "sqs_queue_urls" {
  description = "Work queue URLs by suffix."
  value       = { for k, q in aws_sqs_queue.main : k => q.url }
}

output "sqs_dlq_arns" {
  description = "Dead-letter queue ARNs by suffix."
  value       = { for k, q in aws_sqs_queue.dlq : k => q.arn }
}

output "neptune_endpoint" {
  description = "Neptune cluster endpoint, or null when enable_neptune is false."
  value       = local.neptune_on ? aws_neptune_cluster.this[0].endpoint : null
}

output "ecs_cluster_name" {
  description = "ECS cluster name, or null when enable_ecs is false."
  value       = local.ecs_on ? aws_ecs_cluster.this[0].name : null
}

output "ecs_service_name" {
  description = "ECS service name, or null when no service image is set."
  value       = local.service_on ? aws_ecs_service.service[0].name : null
}

output "ecr_repository_url" {
  description = "ECR repository URL, or null when enable_ecs is false."
  value       = local.ecs_on ? aws_ecr_repository.service[0].repository_url : null
}

output "alarm_topic_arn" {
  description = "SNS topic that receives the alarms."
  value       = aws_sns_topic.alarms.arn
}

output "high_cost_enabled" {
  description = "Which opt-in cost-bearing components this configuration turns on."
  value = {
    neptune          = local.neptune_on
    ecs_cluster      = local.ecs_on
    ecs_service_runs = local.service_on && var.service_desired_count > 0
  }
}
