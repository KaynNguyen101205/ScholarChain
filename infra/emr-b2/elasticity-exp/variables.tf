variable "demo_run_id" {
  description = "Fresh identifier of this ONE apply. Never reuse a value: it names the cluster, the dashboard, the endpoint security group and the endpoints."
  type        = string
  nullable    = false
  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{6,38}[a-z0-9]$", var.demo_run_id))
    error_message = "demo_run_id must match ^[a-z0-9-]{8,40}$ and must not start or end with a hyphen."
  }
}

variable "account_id" {
  description = "Expected AWS account. The provider refuses any other account."
  type        = string
  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "account_id must be exactly 12 digits."
  }
}

variable "region" {
  description = "Ohio only. The pinned subnets live here."
  type        = string
  default     = "us-east-2"
  validation {
    condition     = var.region == "us-east-2"
    error_message = "This root is fixed to us-east-2."
  }
}

variable "vpc_id" {
  description = "Existing B2 VPC (scholarchain-b2). Referenced read-only; this root adds only an endpoint security group and interface endpoints to it."
  type        = string
  validation {
    condition     = can(regex("^vpc-[0-9a-f]{8,17}$", var.vpc_id))
    error_message = "vpc_id must look like vpc-0123456789abcdef0."
  }
}

variable "private_subnet_id" {
  description = "Existing private EMR subnet (private-a, us-east-2a). Referenced read-only."
  type        = string
  validation {
    condition     = can(regex("^subnet-[0-9a-f]{8,17}$", var.private_subnet_id))
    error_message = "private_subnet_id must look like subnet-0123456789abcdef0."
  }
}

variable "primary_security_group_id" {
  description = "Existing EMR-managed primary security group."
  type        = string
  validation {
    condition     = can(regex("^sg-[0-9a-f]{8,17}$", var.primary_security_group_id))
    error_message = "Must look like sg-0123456789abcdef0."
  }
}

variable "core_security_group_id" {
  description = "Existing EMR-managed core security group."
  type        = string
  validation {
    condition     = can(regex("^sg-[0-9a-f]{8,17}$", var.core_security_group_id))
    error_message = "Must look like sg-0123456789abcdef0."
  }
}

variable "service_access_security_group_id" {
  description = "Existing EMR service-access security group (private subnet)."
  type        = string
  validation {
    condition     = can(regex("^sg-[0-9a-f]{8,17}$", var.service_access_security_group_id))
    error_message = "Must look like sg-0123456789abcdef0."
  }
}

variable "interface_endpoint_services" {
  description = "Interface VPC endpoints (private DNS on) created in the private subnet's AZ. Keys are the short service names (com.amazonaws.<region>.<key>). Copied from demo-h2s; the keys are precautionary for a cluster with no internet route."
  type        = set(string)
  default     = ["elasticmapreduce", "sts", "ec2", "monitoring", "logs"]
  nullable    = false
  validation {
    condition     = alltrue([for s in var.interface_endpoint_services : contains(["elasticmapreduce", "sts", "ec2", "monitoring", "logs"], s)])
    error_message = "interface_endpoint_services may only contain elasticmapreduce, sts, ec2, monitoring, logs. Any other service needs a reviewed change."
  }
}

variable "emr_service_role_name" {
  description = "Existing EMR service role (reused, not modified)."
  type        = string
  default     = "scholarchain-b2-emr-service"
}

variable "emr_ec2_role_name" {
  description = "Existing EC2 instance role and instance profile of the same name. Reused as it is: this root adds no policy to it."
  type        = string
  default     = "scholarchain-b2-emr-ec2"
}

variable "node_instance_type" {
  description = "Instance type of every node of the experiment (small on purpose)."
  type        = string
  default     = "m5.xlarge"
  validation {
    condition     = contains(["m5.xlarge", "m5.2xlarge"], var.node_instance_type)
    error_message = "node_instance_type may only be m5.xlarge or m5.2xlarge."
  }
}

variable "task_initial_count" {
  description = "Task nodes at cluster start. The owner resizes the task group during the experiment (README), between 1 and 3."
  type        = number
  default     = 1
  validation {
    condition     = var.task_initial_count >= 1 && var.task_initial_count <= 2
    error_message = "task_initial_count must be 1 or 2."
  }
}

variable "idle_timeout_seconds" {
  description = "EMR auto-termination idle timeout, bounded to 60..3600 so it cannot be set to a long-lived value."
  type        = number
  default     = 1800
  validation {
    condition     = var.idle_timeout_seconds >= 60 && var.idle_timeout_seconds <= 3600
    error_message = "idle_timeout_seconds must be 60..3600."
  }
}

