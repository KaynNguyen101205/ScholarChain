variable "demo_run_id" {
  description = "Run identifier that names the graph (the same id as the EMR run whose graph output is loaded, for example ohio-demo-20261127-06). Lower case letters, digits and hyphens, 8 to 39 characters (the graph name scholarchain-demo-graph-<id> must stay within 63 characters)."
  type        = string
  nullable    = false
  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$", var.demo_run_id))
    error_message = "demo_run_id must match ^[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$ (8 to 39 characters, not starting or ending with a hyphen)."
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
  description = "Ohio only."
  type        = string
  default     = "us-east-2"
  validation {
    condition     = var.region == "us-east-2"
    error_message = "This root is fixed to us-east-2."
  }
}

variable "provisioned_memory" {
  description = "Memory-optimized Neptune Capacity Units (m-NCU). 16 is the smallest size (0.48 USD per hour in us-east-2, AWS Price List API) and is enough for this 12-node graph. Larger sizes cost proportionally more (32: 0.96 USD per hour)."
  type        = number
  default     = 16
  validation {
    condition     = var.provisioned_memory == 16
    error_message = "This demo root only allows 16 m-NCU, the smallest size (about 0.48 USD per hour). Change the validation deliberately if a larger graph is ever needed."
  }
}
