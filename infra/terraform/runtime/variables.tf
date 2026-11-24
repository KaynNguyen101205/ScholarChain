# Inputs. Nothing here is a secret. Secrets are referenced by Secrets Manager ARN only.
# Cost posture: every costly component is opt-in (default false) and sized at the smallest setting.

variable "account_id" {
  description = "AWS account ID (12 digits). Feeds provider allowed_account_ids and composed ARNs."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "account_id must be exactly 12 digits."
  }
}

variable "region" {
  description = "AWS Region, for example us-east-2."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[a-z]{2}(-[a-z]+)+-[0-9]{1,2}$", var.region))
    error_message = "region must look like us-east-2."
  }
}

variable "project" {
  description = "Name prefix and Project tag."
  type        = string
  default     = "scholarchain"

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{1,20}$", var.project))
    error_message = "project must be 2 to 21 lowercase letters, digits or hyphens, starting with a letter."
  }
}

variable "environment" {
  description = "Environment label, used in names and the Environment tag."
  type        = string
  default     = "dev"

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{1,10}$", var.environment))
    error_message = "environment must be 2 to 11 lowercase letters, digits or hyphens, starting with a letter."
  }
}

variable "extra_tags" {
  description = "Additional tags merged over the mandatory ones (Project, Environment, ManagedBy, CostCenter, Owner)."
  type        = map(string)
  default     = {}
}

variable "owner_tag" {
  description = "Owner tag value. Use a team alias, not a personal address."
  type        = string
  default     = "scholarchain-team"
}

variable "cost_center_tag" {
  description = "CostCenter tag value (course project)."
  type        = string
  default     = "cs441-scholarchain"
}

# ---- network (inputs only; this root creates no VPC) ----

variable "vpc_id" {
  description = "Existing VPC for Neptune and ECS. Required when enable_neptune or enable_ecs is true."
  type        = string
  default     = null
}

variable "private_subnet_ids" {
  description = "Private subnet IDs in at least two AZs. Required when enable_neptune or enable_ecs is true."
  type        = list(string)
  default     = []

  validation {
    condition     = alltrue([for s in var.private_subnet_ids : can(regex("^subnet-[0-9a-f]+$", s))])
    error_message = "private_subnet_ids entries must look like subnet-0123abcd."
  }
}

variable "service_egress_https_cidr" {
  description = "CIDR the ECS tasks may reach on 443 (ECR, CloudWatch Logs, AWS APIs). Narrow it to VPC endpoint or NAT ranges where known."
  type        = string
  default     = "0.0.0.0/0"
}

# ---- DynamoDB (on by default: pay per request, no idle cost) ----

variable "dynamodb_tables" {
  description = "Tables to create, keyed by suffix. PAY_PER_REQUEST only. Key schema is an ASSUMPTION until the storage module contract is confirmed."
  type = map(object({
    hash_key  = string
    range_key = optional(string)
    ttl_attr  = optional(string)
  }))
  default = {
    evidence    = { hash_key = "pk", range_key = "sk", ttl_attr = "expires_at" }
    query-cache = { hash_key = "pk", range_key = "sk", ttl_attr = "expires_at" }
  }
}

variable "dynamodb_deletion_protection" {
  description = "Deletion protection on tables. Set false only for an approved teardown."
  type        = bool
  default     = true
}

# ---- SQS ----

variable "sqs_queues" {
  description = "Work queues keyed by suffix. Each gets a dead-letter queue."
  type        = set(string)
  default     = ["ingest", "graph-load"]
}

variable "sqs_max_receive_count" {
  description = "Receives before a message moves to the dead-letter queue."
  type        = number
  default     = 5

  validation {
    condition     = var.sqs_max_receive_count >= 1 && var.sqs_max_receive_count <= 20
    error_message = "sqs_max_receive_count must be 1 to 20."
  }
}

# ---- Neptune (opt-in; serverless, smallest capacity) ----

variable "enable_neptune" {
  description = "Create the Neptune Serverless cluster and one instance. Costs money while it exists."
  type        = bool
  default     = false
}

variable "neptune_engine_version" {
  description = "Neptune engine version. null lets the provider choose its default. Verify Serverless support before pinning."
  type        = string
  default     = null
}

variable "neptune_min_ncu" {
  description = "Serverless minimum capacity in NCU. Neptune's floor is 1."
  type        = number
  default     = 1

  validation {
    condition     = var.neptune_min_ncu >= 1 && var.neptune_min_ncu <= 4
    error_message = "neptune_min_ncu must be 1 to 4 (cost bound)."
  }
}

variable "neptune_max_ncu" {
  description = "Serverless maximum capacity in NCU (cost bound; raising it needs human approval)."
  type        = number
  default     = 2.5

  validation {
    condition     = var.neptune_max_ncu >= 2.5 && var.neptune_max_ncu <= 8
    error_message = "neptune_max_ncu must be 2.5 to 8 (cost bound)."
  }
}

variable "neptune_deletion_protection" {
  description = "Deletion protection on the Neptune cluster."
  type        = bool
  default     = true
}

variable "neptune_skip_final_snapshot" {
  description = "Skip the final snapshot at destroy. Default false keeps a snapshot."
  type        = bool
  default     = false
}

# ---- ECS ----

variable "enable_ecs" {
  description = "Create the ECR repository, ECS cluster, log group, roles and security group."
  type        = bool
  default     = false
}

variable "service_image" {
  description = "Container image pinned by digest, repo@sha256:<64 hex>. null creates no task definition or service."
  type        = string
  default     = null

  validation {
    condition     = var.service_image == null ? true : can(regex("@sha256:[0-9a-f]{64}$", var.service_image))
    error_message = "service_image must be pinned by digest (…@sha256:<64 hex>)."
  }
}

variable "service_container_port" {
  description = "Container port of the service."
  type        = number
  default     = 8080
}

variable "service_cpu" {
  description = "Fargate task CPU units (256 is the smallest)."
  type        = number
  default     = 256

  validation {
    condition     = contains([256, 512, 1024], var.service_cpu)
    error_message = "service_cpu must be 256, 512 or 1024 (cost bound)."
  }
}

variable "service_memory" {
  description = "Fargate task memory in MiB (512 is the smallest)."
  type        = number
  default     = 512

  validation {
    condition     = contains([512, 1024, 2048], var.service_memory)
    error_message = "service_memory must be 512, 1024 or 2048 (cost bound)."
  }
}

variable "service_desired_count" {
  description = "Running tasks. Default 0: the service exists but runs nothing until a human raises it."
  type        = number
  default     = 0

  validation {
    condition     = var.service_desired_count >= 0 && var.service_desired_count <= 2
    error_message = "service_desired_count must be 0 to 2 (cost bound; more needs human approval)."
  }
}

variable "log_retention_days" {
  description = "CloudWatch Logs retention."
  type        = number
  default     = 7

  validation {
    condition     = contains([1, 3, 5, 7, 14, 30, 60, 90], var.log_retention_days)
    error_message = "log_retention_days must be one of 1, 3, 5, 7, 14, 30, 60, 90."
  }
}

variable "container_secret_arns" {
  description = "Environment variable name to Secrets Manager secret ARN. ARNs only, never values."
  type        = map(string)
  default     = {}

  validation {
    condition     = alltrue([for a in values(var.container_secret_arns) : can(regex("^arn:aws[a-z-]*:secretsmanager:", a))])
    error_message = "container_secret_arns values must be Secrets Manager ARNs."
  }
}

# ---- budgets and alarms ----

variable "budget_monthly_usd" {
  description = "Monthly cost budget in USD for the account/tag scope."
  type        = number
  default     = 50

  validation {
    condition     = var.budget_monthly_usd > 0
    error_message = "budget_monthly_usd must be positive."
  }
}

variable "budget_notification_emails" {
  description = "Recipients for budget and alarm notifications. Empty list: budget has no subscribers and the alarm topic has no email subscription."
  type        = list(string)
  default     = []
}
