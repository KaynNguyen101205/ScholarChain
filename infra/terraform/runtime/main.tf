locals {
  prefix = "${var.project}-${var.environment}"

  tags = merge(var.extra_tags, {
    Project     = var.project
    Environment = var.environment
    ManagedBy   = "terraform"
    CostCenter  = var.cost_center_tag
    Owner       = var.owner_tag
  })

  partition       = "aws"
  neptune_on      = var.enable_neptune
  ecs_on          = var.enable_ecs
  service_on      = var.enable_ecs && var.service_image != null
  network_on      = var.enable_neptune || var.enable_ecs
  queue_names     = var.sqs_queues
  table_arns      = [for t in aws_dynamodb_table.this : t.arn]
  queue_arns      = concat([for q in aws_sqs_queue.main : q.arn], [for q in aws_sqs_queue.dlq : q.arn])
  alarm_topic_arn = aws_sns_topic.alarms.arn
}

# Refuse an enabled network-bound component without network inputs.
check "network_inputs" {
  assert {
    condition     = !local.network_on || (var.vpc_id != null && length(var.private_subnet_ids) >= 2)
    error_message = "enable_neptune/enable_ecs need vpc_id and at least two private_subnet_ids."
  }
}

# ---------------- DynamoDB ----------------

resource "aws_dynamodb_table" "this" {
  for_each = var.dynamodb_tables

  name                        = "${local.prefix}-${each.key}"
  billing_mode                = "PAY_PER_REQUEST"
  hash_key                    = each.value.hash_key
  range_key                   = each.value.range_key
  deletion_protection_enabled = var.dynamodb_deletion_protection

  attribute {
    name = each.value.hash_key
    type = "S"
  }

  dynamic "attribute" {
    for_each = each.value.range_key == null ? [] : [each.value.range_key]
    content {
      name = attribute.value
      type = "S"
    }
  }

  dynamic "ttl" {
    for_each = each.value.ttl_attr == null ? [] : [each.value.ttl_attr]
    content {
      attribute_name = ttl.value
      enabled        = true
    }
  }

  point_in_time_recovery {
    enabled = true
  }

  server_side_encryption {
    enabled = true
  }
}

# ---------------- SQS ----------------

resource "aws_sqs_queue" "dlq" {
  for_each = local.queue_names

  name                      = "${local.prefix}-${each.key}-dlq"
  message_retention_seconds = 1209600
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "main" {
  for_each = local.queue_names

  name                       = "${local.prefix}-${each.key}"
  visibility_timeout_seconds = 300
  message_retention_seconds  = 345600
  receive_wait_time_seconds  = 20
  sqs_managed_sse_enabled    = true

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.dlq[each.key].arn
    maxReceiveCount     = var.sqs_max_receive_count
  })
}

data "aws_iam_policy_document" "sqs_tls" {
  for_each = local.queue_names

  statement {
    sid       = "DenyInsecureTransport"
    effect    = "Deny"
    actions   = ["sqs:*"]
    resources = [aws_sqs_queue.main[each.key].arn]

    principals {
      type        = "*"
      identifiers = ["*"]
    }

    condition {
      test     = "Bool"
      variable = "aws:SecureTransport"
      values   = ["false"]
    }
  }
}

resource "aws_sqs_queue_policy" "main" {
  for_each = local.queue_names

  queue_url = aws_sqs_queue.main[each.key].id
  policy    = data.aws_iam_policy_document.sqs_tls[each.key].json
}

# ---------------- Security groups (only when Neptune or ECS is on) ----------------

resource "aws_security_group" "service" {
  count = local.ecs_on ? 1 : 0

  name        = "${local.prefix}-service"
  description = "ScholarChain ECS tasks: no inbound, HTTPS and Neptune egress only"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_egress_rule" "service_https" {
  count = local.ecs_on ? 1 : 0

  security_group_id = aws_security_group.service[0].id
  description       = "HTTPS to AWS APIs and ECR"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
  cidr_ipv4         = var.service_egress_https_cidr
}

resource "aws_security_group" "neptune" {
  count = local.neptune_on ? 1 : 0

  name        = "${local.prefix}-neptune"
  description = "ScholarChain Neptune: 8182 from the service security group only, no egress"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "neptune_from_service" {
  count = local.neptune_on && local.ecs_on ? 1 : 0

  security_group_id            = aws_security_group.neptune[0].id
  description                  = "Gremlin/openCypher/SPARQL from ECS tasks"
  ip_protocol                  = "tcp"
  from_port                    = 8182
  to_port                      = 8182
  referenced_security_group_id = aws_security_group.service[0].id
}

resource "aws_vpc_security_group_egress_rule" "service_neptune" {
  count = local.neptune_on && local.ecs_on ? 1 : 0

  security_group_id            = aws_security_group.service[0].id
  description                  = "Neptune 8182"
  ip_protocol                  = "tcp"
  from_port                    = 8182
  to_port                      = 8182
  referenced_security_group_id = aws_security_group.neptune[0].id
}

# ---------------- Neptune Serverless (opt-in) ----------------

resource "aws_neptune_subnet_group" "this" {
  count = local.neptune_on ? 1 : 0

  name       = "${local.prefix}-neptune"
  subnet_ids = var.private_subnet_ids
}

resource "aws_neptune_cluster" "this" {
  count = local.neptune_on ? 1 : 0

  cluster_identifier                  = "${local.prefix}-graph"
  engine                              = "neptune"
  engine_version                      = var.neptune_engine_version
  neptune_subnet_group_name           = aws_neptune_subnet_group.this[0].name
  vpc_security_group_ids              = [aws_security_group.neptune[0].id]
  storage_encrypted                   = true
  iam_database_authentication_enabled = true
  backup_retention_period             = 1
  copy_tags_to_snapshot               = true
  deletion_protection                 = var.neptune_deletion_protection
  skip_final_snapshot                 = var.neptune_skip_final_snapshot
  final_snapshot_identifier           = var.neptune_skip_final_snapshot ? null : "${local.prefix}-graph-final"
  enable_cloudwatch_logs_exports      = ["audit"]
  apply_immediately                   = false

  serverless_v2_scaling_configuration {
    min_capacity = var.neptune_min_ncu
    max_capacity = var.neptune_max_ncu
  }
}

resource "aws_neptune_cluster_instance" "this" {
  count = local.neptune_on ? 1 : 0

  identifier         = "${local.prefix}-graph-1"
  cluster_identifier = aws_neptune_cluster.this[0].id
  engine             = "neptune"
  instance_class     = "db.serverless"
}

# ---------------- ECS (opt-in) ----------------

resource "aws_ecr_repository" "service" {
  count = local.ecs_on ? 1 : 0

  name                 = "${local.prefix}-service"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }
}

resource "aws_ecr_lifecycle_policy" "service" {
  count = local.ecs_on ? 1 : 0

  repository = aws_ecr_repository.service[0].name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep the 10 most recent images"
      selection    = { tagStatus = "any", countType = "imageCountMoreThan", countNumber = 10 }
      action       = { type = "expire" }
    }]
  })
}

resource "aws_cloudwatch_log_group" "service" {
  count = local.ecs_on ? 1 : 0

  name              = "/scholarchain/${var.environment}/service"
  retention_in_days = var.log_retention_days
}

resource "aws_ecs_cluster" "this" {
  count = local.ecs_on ? 1 : 0

  name = "${local.prefix}-cluster"

  setting {
    name  = "containerInsights"
    value = "disabled"
  }
}

resource "aws_ecs_task_definition" "service" {
  count = local.service_on ? 1 : 0

  family                   = "${local.prefix}-service"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = var.service_cpu
  memory                   = var.service_memory
  execution_role_arn       = aws_iam_role.execution[0].arn
  task_role_arn            = aws_iam_role.task[0].arn

  container_definitions = jsonencode([{
    name         = "service"
    image        = var.service_image
    essential    = true
    portMappings = [{ containerPort = var.service_container_port, protocol = "tcp" }]
    environment = [
      { name = "AWS_REGION", value = var.region },
      { name = "NEPTUNE_ENDPOINT", value = local.neptune_on ? aws_neptune_cluster.this[0].endpoint : "" },
      { name = "DYNAMODB_TABLE_PREFIX", value = "${local.prefix}-" },
    ]
    secrets = [for k, v in var.container_secret_arns : { name = k, valueFrom = v }]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.service[0].name
        awslogs-region        = var.region
        awslogs-stream-prefix = "service"
      }
    }
    readonlyRootFilesystem = true
  }])
}

resource "aws_ecs_service" "service" {
  count = local.service_on ? 1 : 0

  name            = "${local.prefix}-service"
  cluster         = aws_ecs_cluster.this[0].id
  task_definition = aws_ecs_task_definition.service[0].arn
  desired_count   = var.service_desired_count
  launch_type     = "FARGATE"

  network_configuration {
    subnets          = var.private_subnet_ids
    security_groups  = [aws_security_group.service[0].id]
    assign_public_ip = false
  }

  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }
}
