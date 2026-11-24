# Roles for the ECS service. Scoped to the resources created in this root. No wildcard resources
# except ecr:GetAuthorizationToken, which AWS does not allow to be resource-scoped.

data "aws_iam_policy_document" "ecs_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [var.account_id]
    }
  }
}

resource "aws_iam_role" "execution" {
  count = local.ecs_on ? 1 : 0

  name               = "${local.prefix}-ecs-execution"
  assume_role_policy = data.aws_iam_policy_document.ecs_assume.json
}

data "aws_iam_policy_document" "execution" {
  count = local.ecs_on ? 1 : 0

  statement {
    sid       = "EcrAuth"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid       = "EcrPull"
    actions   = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:BatchCheckLayerAvailability"]
    resources = [aws_ecr_repository.service[0].arn]
  }

  statement {
    sid       = "Logs"
    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["${aws_cloudwatch_log_group.service[0].arn}:*"]
  }

  dynamic "statement" {
    for_each = length(var.container_secret_arns) == 0 ? [] : [1]
    content {
      sid       = "ReadNamedSecrets"
      actions   = ["secretsmanager:GetSecretValue"]
      resources = values(var.container_secret_arns)
    }
  }
}

resource "aws_iam_role_policy" "execution" {
  count = local.ecs_on ? 1 : 0

  name   = "execution"
  role   = aws_iam_role.execution[0].id
  policy = data.aws_iam_policy_document.execution[0].json
}

resource "aws_iam_role" "task" {
  count = local.ecs_on ? 1 : 0

  name               = "${local.prefix}-ecs-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_assume.json
}

data "aws_iam_policy_document" "task" {
  count = local.ecs_on ? 1 : 0

  statement {
    sid = "DynamoDbTables"
    actions = [
      "dynamodb:GetItem", "dynamodb:BatchGetItem", "dynamodb:Query",
      "dynamodb:PutItem", "dynamodb:UpdateItem", "dynamodb:BatchWriteItem",
    ]
    resources = local.table_arns
  }

  statement {
    sid = "SqsQueues"
    actions = [
      "sqs:SendMessage", "sqs:ReceiveMessage", "sqs:DeleteMessage",
      "sqs:GetQueueAttributes", "sqs:GetQueueUrl",
    ]
    resources = local.queue_arns
  }

  dynamic "statement" {
    for_each = local.neptune_on ? [1] : []
    content {
      sid     = "NeptuneDataAccess"
      actions = ["neptune-db:ReadDataViaQuery", "neptune-db:WriteDataViaQuery", "neptune-db:GetQueryStatus"]
      resources = [
        "arn:${local.partition}:neptune-db:${var.region}:${var.account_id}:${aws_neptune_cluster.this[0].cluster_resource_id}/*",
      ]
    }
  }
}

resource "aws_iam_role_policy" "task" {
  count = local.ecs_on ? 1 : 0

  name   = "task"
  role   = aws_iam_role.task[0].id
  policy = data.aws_iam_policy_document.task[0].json
}
