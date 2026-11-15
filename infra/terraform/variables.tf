# Input variables for WO-P12-HCL-01.
#
# OFFLINE-EVALUATION CONTRACT: this file and locals.tf must stay pure. No terraform, provider,
# resource, data or module block and no resource reference may appear in either, so the pair can be
# copied to an empty directory and evaluated with `terraform console` without init or providers.
# Cross-variable references in validation blocks need Terraform >= 1.9 (root pins ~> 1.11.1).
#
# Nothing here is a secret. Role inputs are ARNs of EXISTING roles; this root never creates roles
# or trust policies.

variable "account_id" {
  description = "AWS account ID, 12 digits. Feeds the provider allowed_account_ids and every composed ARN."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "account_id must be exactly 12 digits."
  }
}

variable "partition" {
  description = "AWS partition used to compose ARNs. S3 Vectors availability outside the aws partition is unverified."
  type        = string
  default     = "aws"
  nullable    = false

  validation {
    condition     = contains(["aws", "aws-cn", "aws-us-gov"], var.partition)
    error_message = "partition must be one of aws, aws-cn or aws-us-gov."
  }
}

variable "region" {
  description = "AWS Region for the provider and for composed S3 Vectors ARNs."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[a-z]{2}(-[a-z]+)+-[0-9]{1,2}$", var.region))
    error_message = "region must look like us-east-1."
  }

  validation {
    condition = (
      can(regex("^[a-z]{2}(-[a-z]+)+-[0-9]{1,2}$", var.region)) &&
      ((var.partition == "aws-cn") == startswith(var.region, "cn-")) &&
      ((var.partition == "aws-us-gov") == startswith(var.region, "us-gov-"))
    )
    error_message = "region must belong to the chosen partition (cn- for aws-cn, us-gov- for aws-us-gov, neither for aws)."
  }
}

variable "vector_bucket_name" {
  description = "Name of the S3 Vectors vector bucket this root creates. Assumed grammar: 3 to 63 characters of lowercase letters, digits and hyphens, starting and ending with a letter or digit."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$", var.vector_bucket_name))
    error_message = "vector_bucket_name must be 3 to 63 characters of lowercase letters, digits and hyphens, starting and ending with a letter or digit."
  }
}

variable "semantic_context_bucket_name" {
  description = "Name of the ordinary S3 bucket for the semantic-context zone (bindings and semantic text). Stricter than S3 general-purpose naming: no dots."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$", var.semantic_context_bucket_name))
    error_message = "semantic_context_bucket_name must be 3 to 63 characters of lowercase letters, digits and hyphens, starting and ending with a letter or digit."
  }

  validation {
    condition = (
      !startswith(var.semantic_context_bucket_name, "xn--") &&
      !startswith(var.semantic_context_bucket_name, "sthree-") &&
      !endswith(var.semantic_context_bucket_name, "-s3alias") &&
      !endswith(var.semantic_context_bucket_name, "--ol-s3") &&
      !endswith(var.semantic_context_bucket_name, "--x-s3") &&
      !endswith(var.semantic_context_bucket_name, "--table-s3")
    )
    error_message = "semantic_context_bucket_name must not use a prefix or suffix that S3 reserves (xn--, sthree-, -s3alias, --ol-s3, --x-s3, --table-s3)."
  }
}

variable "semantic_context_prefix" {
  description = "Key prefix of the semantic-context zone inside the ordinary bucket, without leading or trailing slash. Empty means the zone is the whole bucket. Mirrors the P7 PathRules segment grammar; wildcards and path traversal are rejected."
  type        = string
  default     = ""
  nullable    = false

  validation {
    condition = (
      var.semantic_context_prefix == "" ||
      (
        can(regex("^[A-Za-z0-9][A-Za-z0-9._=-]*(/[A-Za-z0-9][A-Za-z0-9._=-]*)*$", var.semantic_context_prefix)) &&
        length(var.semantic_context_prefix) <= 256 &&
        !strcontains(var.semantic_context_prefix, "..")
      )
    )
    error_message = "semantic_context_prefix must be empty or slash-separated segments that start with a letter or digit and use only letters, digits, '.', '_', '=' or '-', with no '..', no wildcard characters, no leading or trailing slash and at most 256 characters."
  }
}

variable "role_arns" {
  description = "ARNs of four DISTINCT, EXISTING IAM roles. They are not created here and their trust policies are not managed here. A role ARN may carry an IAM path (arn:<partition>:iam::<account>:role/<path>/<name>); the role name is the last slash-separated segment."
  type = object({
    provisioner    = string
    publisher      = string
    loader         = string
    runtime_reader = string
  })
  nullable = false

  # IAM paths use printable ASCII. Preserve the full ARN and derive only the final name.
  # Literal policy-variable syntax is refused because IAM would interpret it in a condition.
  validation {
    condition = alltrue([
      for arn in values(var.role_arns) :
      can(regex(
        format("^arn:%s:iam::%s:role(/|/[\\x21-\\x7e]{1,510}/)[A-Za-z0-9+=,.@_-]{1,64}$", var.partition, var.account_id),
        arn
      )) && !strcontains(arn, "$${")
    ])
    error_message = "Each role ARN must name an existing role in the configured account and partition, with an optional printable-ASCII IAM path and a 1-to-64-character IAM role name. Policy-variable syntax is unsupported."
  }

  validation {
    condition     = length(distinct([for arn in values(var.role_arns) : lower(arn)])) == 4
    error_message = "The provisioner, publisher, loader and runtime_reader role ARNs must be four distinct roles (compared case-insensitively)."
  }

  # IAM role names are unique per account regardless of path, and aws_iam_role_policy addresses a role
  # by name only, so two ARNs that differ only in path would name the same role.
  validation {
    condition     = length(distinct([for arn in values(var.role_arns) : lower(element(reverse(split("/", arn)), 0))])) == 4
    error_message = "The four role names (the last ARN segment) must be distinct case-insensitively; IAM role names are unique per account whatever their path."
  }
}

variable "releases" {
  description = <<-EOT
    Release model, keyed by releaseId. Each release supplies, for each of the five fixed logical
    index names, one object holding everything specific to that index: a separately chosen opaque
    physical index name, the approved P8 generation fingerprintId, dimension, distance metric,
    declared mode, embedding model, embedding configuration revision and modelFingerprint. P7
    supports independent per-index parameters, so nothing is shared at release level and nothing is
    required to agree across the indexes of one release. generation fingerprintId and
    modelFingerprint are separate approved inputs: this root never derives one from the other and
    never assumes they are equal or different.
  EOT
  type = map(object({
    indexes = map(object({
      physical_name             = string
      generation_fingerprint_id = string
      dimension                 = number
      distance_metric           = string
      declared_mode             = string
      embedding_model           = string
      embedding_config_revision = string
      model_fingerprint         = string
    }))
  }))
  nullable = false

  # The five logical names below intentionally repeat local.logical_index_names in locals.tf:
  # validation blocks cannot read locals.
  validation {
    condition = (
      length(var.releases) > 0 &&
      alltrue([for release_id in keys(var.releases) : can(regex("^[a-z0-9][a-z0-9._-]{0,62}$", release_id))])
    )
    error_message = "releases must be non-empty and every releaseId must be 1 to 63 characters of lowercase letters, digits, '.', '_' or '-', starting with a letter or digit."
  }

  validation {
    condition = alltrue([
      for release in values(var.releases) :
      toset(keys(release.indexes)) == toset([
        "researcher-profile-v1",
        "collaboration-community-v1",
        "paper-abstract-v1",
        "collaboration-path-v1",
        "topic-institution-summary-v1",
      ])
    ])
    error_message = "Every release must supply exactly the five logical indexes researcher-profile-v1, collaboration-community-v1, paper-abstract-v1, collaboration-path-v1 and topic-institution-summary-v1."
  }

  validation {
    condition = alltrue(flatten([
      for release in values(var.releases) : [
        for index in values(release.indexes) :
        can(regex("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$", index.physical_name))
      ]
    ]))
    error_message = "Every physical index name must be 3 to 63 characters of lowercase letters, digits, '.' and '-', starting and ending with a letter or digit (assumed S3 Vectors grammar intersected with the P7 storage-local check)."
  }

  validation {
    condition = (
      length(flatten([for release in values(var.releases) : [for index in values(release.indexes) : index.physical_name]])) ==
      length(distinct(flatten([for release in values(var.releases) : [for index in values(release.indexes) : index.physical_name]])))
    )
    error_message = "Physical index names must be unique across all releases and logical indexes (index names are unique within one vector bucket)."
  }

  validation {
    condition = alltrue(flatten([
      for release in values(var.releases) : [
        for index in values(release.indexes) :
        index.dimension == floor(index.dimension) && index.dimension >= 1 && index.dimension <= 4096
      ]
    ]))
    error_message = "Every index dimension must be an integer from 1 to 4096 (the limit recorded in P7 VectorLimits)."
  }

  validation {
    condition = alltrue(flatten([
      for release in values(var.releases) : [
        for index in values(release.indexes) :
        contains(["cosine", "euclidean"], index.distance_metric) && contains(["CLASSIC", "ENHANCED"], index.declared_mode)
      ]
    ]))
    error_message = "Every index distance_metric must be cosine or euclidean, and every declared_mode must be CLASSIC or ENHANCED."
  }

  # PRELIMINARY check of the P7 token domain (Text.isToken, MaxTokenLength = 512 UTF-16 code units).
  # P7 accepts any non-empty, well-formed string of at most 512 UTF-16 code units that has no
  # whitespace or control character: quotes, backslashes, Unicode letters and other non-whitespace
  # symbols are valid. No ASCII allowlist is applied. Rejected here: Unicode separators (\p{Z}, which
  # is Java isSpaceChar: Zs, Zl, Zp) and U+0000 to U+0020 and U+007F to U+009F (controls and space).
  # Two bounds are checked. The RE2 repeat {1,512} counts code points. The regexall sum counts UTF-16
  # code units (one per code point up to U+FFFF, two above); it is the exact P7 bound but has not been
  # evaluated. Terraform strings are UTF-8, so an unpaired surrogate cannot occur here (P7 rejects it
  # too). Go and Java may disagree on code points unassigned in one Unicode version. The P7
  # render/verify CLI remains the FINAL authority on this value.
  validation {
    condition = alltrue(flatten([
      for release in values(var.releases) : [
        for index in values(release.indexes) : (
          can(regex("^[^\\p{Z}\\x00-\\x20\\x7f-\\x9f]{1,512}$", index.embedding_model)) &&
          (
            length(regexall("[\\x{0}-\\x{FFFF}]", index.embedding_model)) +
            2 * length(regexall("[\\x{10000}-\\x{10FFFF}]", index.embedding_model))
          ) <= 512
        )
      ]
    ]))
    error_message = "Every embedding_model must be a non-empty token of at most 512 UTF-16 code units with no Unicode separator (\\p{Z}) and no character in U+0000-U+0020 or U+007F-U+009F. Quotes, backslashes and non-ASCII characters are allowed. This is a preliminary check; the P7 render/verify CLI is the final authority."
  }

  validation {
    condition = alltrue(flatten([
      for release in values(var.releases) : [
        for index in values(release.indexes) :
        can(regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$", index.embedding_config_revision))
      ]
    ]))
    error_message = "Every embedding_config_revision must be a version label of at most 128 characters from letters, digits and ._-, starting with a letter or digit."
  }

  validation {
    condition = alltrue(flatten([
      for release in values(var.releases) : [
        for index in values(release.indexes) :
        can(regex("^efp1-[0-9a-f]{64}$", index.model_fingerprint)) &&
        can(regex("^efp1-[0-9a-f]{64}$", index.generation_fingerprint_id))
      ]
    ]))
    error_message = "Every model_fingerprint and every generation_fingerprint_id must be 'efp1-' followed by 64 lowercase hexadecimal characters."
  }
}

variable "load_release_id" {
  description = "The one release the loader may write vectors into. Must be a key of releases. It scopes IAM only; it does not key any resource."
  type        = string
  nullable    = false

  validation {
    condition     = contains(keys(var.releases), var.load_release_id)
    error_message = "load_release_id must be a key of releases."
  }
}

variable "reader_release_ids" {
  description = "Releases the runtime reader may query. Each must be a key of releases. It scopes IAM only; it does not key any resource."
  type        = list(string)
  nullable    = false

  validation {
    condition     = length(var.reader_release_ids) > 0 && length(var.reader_release_ids) == length(distinct(var.reader_release_ids))
    error_message = "reader_release_ids must be non-empty and free of duplicates."
  }

  validation {
    condition     = alltrue([for release_id in var.reader_release_ids : contains(keys(var.releases), release_id)])
    error_message = "Every reader_release_ids entry must be a key of releases."
  }
}

variable "attach_role_policies" {
  description = "When false (default) the identity policies are only exported through the policy_documents output. When true, aws_iam_role_policy attaches them as inline policies to the four existing roles; that needs a separate bootstrap authority (see README)."
  type        = bool
  default     = false
  nullable    = false
}

variable "tags" {
  description = "Extra tags for taggable resources. Never put secret values here."
  type        = map(string)
  default     = {}
  nullable    = false

  validation {
    condition = alltrue([
      for key, value in var.tags :
      !startswith(lower(key), "aws:") && length(key) >= 1 && length(key) <= 128 && length(value) <= 256
    ])
    error_message = "Tag keys must be 1 to 128 characters and must not start with aws:, and tag values must be at most 256 characters."
  }
}
