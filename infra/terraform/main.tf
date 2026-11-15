# Resources for WO-P12-HCL-01. Every value is taken from locals.tf; nothing is computed here.
#
# Allowed resource types in this root: aws_s3vectors_vector_bucket, aws_s3vectors_index,
# aws_s3_bucket, aws_s3_bucket_policy, aws_s3_bucket_public_access_block,
# aws_s3_bucket_server_side_encryption_configuration, aws_s3_bucket_versioning, aws_iam_role_policy.
# No data sources, no count. Index addresses are keyed releaseId/logicalIndex and never by the
# active release.
#
# prevent_destroy is a Terraform plan-time guard only. It does not stop deletion by removing the
# resource block, by a plan or apply with the block gone, by state surgery, or by any caller that
# bypasses Terraform (console, CLI, SDK). IAM and human approval are the real controls.
#
# Not created here: IAM roles or trust, KMS keys, remote-state infrastructure, SCPs, lease tables,
# and the ordinary-S3 binding objects (the P13 artifact is published by P14 through the publisher
# role).

# -------------------------------------------------------------------------------------------------
# S3 Vectors
# -------------------------------------------------------------------------------------------------

resource "aws_s3vectors_vector_bucket" "this" {
  vector_bucket_name = local.vector_bucket_name
  force_destroy      = false
  tags               = local.tags

  # Explicit AES256 encryption, documented by hashicorp/aws v6.44.0.
  encryption_configuration {
    sse_type = "AES256"
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_s3vectors_index" "this" {
  for_each = local.index_targets

  vector_bucket_name = aws_s3vectors_vector_bucket.this.vector_bucket_name
  index_name         = each.value.index_name
  data_type          = local.vector_data_type
  dimension          = each.value.dimension
  distance_metric    = each.value.distance_metric
  tags               = local.tags

  metadata_configuration {
    non_filterable_metadata_keys = local.non_filterable_metadata_keys
  }

  # Explicit AES256 encryption, documented by hashicorp/aws v6.44.0.
  encryption_configuration {
    sse_type = "AES256"
  }

  lifecycle {
    prevent_destroy = true
  }
}

# -------------------------------------------------------------------------------------------------
# Ordinary S3 semantic-context bucket
# -------------------------------------------------------------------------------------------------

resource "aws_s3_bucket" "semantic_context" {
  bucket        = local.ordinary_bucket_name
  force_destroy = false
  tags          = local.tags

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_s3_bucket_public_access_block" "semantic_context" {
  bucket = aws_s3_bucket.semantic_context.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "semantic_context" {
  bucket = aws_s3_bucket.semantic_context.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# Versioning is enabled with no lifecycle expiry. This slice makes no claim that P7 reads or
# records versionId.
resource "aws_s3_bucket_versioning" "semantic_context" {
  bucket = aws_s3_bucket.semantic_context.id

  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_policy" "semantic_context" {
  bucket = aws_s3_bucket.semantic_context.id
  policy = local.policy_documents.bucket_policy.json

  depends_on = [aws_s3_bucket_public_access_block.semantic_context]
}

# -------------------------------------------------------------------------------------------------
# Optional inline policies on the four EXISTING roles (var.attach_role_policies, default false).
# The applying principal needs iam:PutRolePolicy (and read-back) on those roles. That bootstrap
# authority is a separate prerequisite and is NOT granted to the provisioner role by this root.
# -------------------------------------------------------------------------------------------------

resource "aws_iam_role_policy" "this" {
  for_each = { for role, attachment in local.role_policy_attachments : role => attachment if var.attach_role_policies }

  name   = each.value.policy_name
  role   = each.value.role_name
  policy = each.value.policy_json
}
