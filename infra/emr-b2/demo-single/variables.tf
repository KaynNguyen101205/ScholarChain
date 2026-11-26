variable "demo_run_id" {
  description = "Fresh identifier of this ONE apply. Never reuse a value: it names the output, checkpoint and log prefixes (so outputs of two applies never collide), the cluster name, the scholarchain:demo-run-id tag and the seed of the deterministic graph run id. Lower case letters, digits and hyphens only, 8 to 40 characters."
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
  default     = "123456789012"
  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "account_id must be exactly 12 digits."
  }
}

variable "region" {
  description = "Ohio only. The pinned bucket and subnets live here."
  type        = string
  default     = "us-east-2"
  validation {
    condition     = var.region == "us-east-2"
    error_message = "This root is fixed to us-east-2."
  }
}

variable "bucket_name" {
  description = "Existing B2 bucket (not created or modified by this root)."
  type        = string
  default     = "scholarchain-b2-123456789012-us-east-2"
}

variable "vpc_id" {
  description = "Existing B2 VPC (scholarchain-b2). Referenced read-only; this root adds an internet gateway to it."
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

variable "egress_subnet_cidr" {
  description = "CIDR of the temporary public subnet that hosts only the NAT gateway (inside the VPC CIDR, unused by the O-line)."
  type        = string
  default     = "10.42.240.0/24"
  validation {
    condition     = can(cidrhost(var.egress_subnet_cidr, 0))
    error_message = "egress_subnet_cidr must be a valid IPv4 CIDR."
  }
}

variable "emr_service_role_name" {
  description = "Existing EMR service role (reused, not modified)."
  type        = string
  default     = "scholarchain-b2-emr-service"
}

variable "emr_ec2_role_name" {
  description = "Existing EC2 instance role and instance profile of the same name. This root only adds, and later removes, ONE inline policy on it."
  type        = string
  default     = "scholarchain-b2-emr-ec2"
}

variable "idle_timeout_seconds" {
  description = "EMR auto-termination idle timeout, bounded to 60..3600 so it cannot be set to a long-lived value."
  type        = number
  default     = 300
  validation {
    condition     = var.idle_timeout_seconds >= 60 && var.idle_timeout_seconds <= 3600
    error_message = "idle_timeout_seconds must be 60..3600."
  }
}

variable "graph_timeout_seconds" {
  description = "Wall-clock cap for the graph step (the timeout wrapper)."
  type        = number
  default     = 900
  validation {
    condition     = var.graph_timeout_seconds >= 60 && var.graph_timeout_seconds <= 1800
    error_message = "graph_timeout_seconds must be 60..1800."
  }
}

variable "r4_timeout_seconds" {
  description = "Wall-clock cap for the R4 verifier step (the timeout wrapper)."
  type        = number
  default     = 600
  validation {
    condition     = var.r4_timeout_seconds >= 60 && var.r4_timeout_seconds <= 1200
    error_message = "r4_timeout_seconds must be 60..1200."
  }
}
