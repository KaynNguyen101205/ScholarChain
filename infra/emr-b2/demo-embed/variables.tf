variable "demo_run_id" {
  description = "Run identifier of the existing store (for example ohio-demo-20261127-06). Lower case letters, digits and hyphens, 8 to 39 characters."
  type        = string
  nullable    = false
  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$", var.demo_run_id))
    error_message = "demo_run_id must match ^[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$ (8 to 39 characters, not starting or ending with a hyphen)."
  }
}

variable "embedding_dimensions" {
  description = "Map of provider tag to embedding dimension. One researcher index and one community index is created per tag: researcher-profile-<tag>-v1 and collaboration-community-<tag>-v1. Tags are 2 to 20 lower case letters or digits (for example voyage4lite = 512, bgesmall = 384, titanv2 = 512)."
  type        = map(number)
  nullable    = false
  validation {
    condition     = length(var.embedding_dimensions) >= 1 && alltrue([for t in keys(var.embedding_dimensions) : can(regex("^[a-z0-9]{2,20}$", t))])
    error_message = "Use at least one tag, each 2 to 20 lower case letters or digits."
  }
  validation {
    condition     = alltrue([for d in values(var.embedding_dimensions) : d == floor(d) && d >= 2 && d <= 4096])
    error_message = "Each dimension must be an integer from 2 to 4096 (the S3 Vectors range)."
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
