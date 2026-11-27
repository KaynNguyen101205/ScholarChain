variable "demo_run_id" {
  description = "Run identifier that names the store resources (the same id as the EMR run whose graph output is loaded, for example ohio-demo-20261127-06). Lower case letters, digits and hyphens, 8 to 39 characters (the resource name scholarchain-demo-store-<id> must stay within 63 characters)."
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
