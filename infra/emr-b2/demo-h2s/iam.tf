# One inline policy on the EXISTING EC2 instance role. Nothing else in IAM is created or changed:
# the service role, the role trust, the instance profile and the platform-read policy are reused as they
# are. The policy name differs from the O-line's "b2-attempt-s3" so the two never collide, and the
# destroy removes exactly this policy.
#
# Scope: read the pinned jar, the pinned inputs and the bootstrap artifacts; mutate ONLY this apply's
# three prefixes (working/outputs/<run>/, checkpoints/<run>/ with get/put/delete; working/emr-logs/<run>/
# append-only, no delete, like the O-line). The one extra write is the create-only J11 localization
# receipt (i-<instance>.json), which the pinned localizer always writes; see README.
# An explicit Deny keeps the O-line watchdog evidence (runs/*/working/watchdog/*, which holds the
# exclusive sweep-owner claims) out of reach even if another policy on the role ever allowed it.
# No Bedrock, Neptune, DynamoDB, Lambda, Scheduler, KMS or wildcard-resource statement.
data "aws_iam_policy_document" "ec2_demo" {
  statement {
    sid       = "ListPinnedArtifactInputAndNamespacePrefixes"
    effect    = "Allow"
    actions   = ["s3:ListBucket"]
    resources = [local.bucket_arn]
    condition {
      test     = "StringLike"
      variable = "s3:prefix"
      # Hadoop step off: exactly the five values above. On: plus one artifacts/<sha256>/* per pinned object.
      values = concat([
        "artifacts/${local.jar_sha256}/*",
        "${trimsuffix(local.inputs_prefix, "/")}",
        "${local.inputs_prefix}*",
        "runs/${local.data_namespace}",
        "runs/${local.data_namespace}/*",
      ], local.hadoop_list_prefixes, local.yarn_list_prefixes)
    }
  }

  # Optional (var.enable_hadoop_step): read-only on the nine exact keys the Hadoop step fetches (script, two
  # jars, six inputs). No prefix wildcard, no version action. The step's WRITES (outputs/<run>/hadoop/...)
  # are already inside MutateThisRunOutputsAndCheckpointsOnly below; nothing new is granted there.
  dynamic "statement" {
    for_each = var.enable_hadoop_step ? [1] : []
    content {
      sid       = "ReadOnlyPinnedHadoopChainObjects"
      effect    = "Allow"
      actions   = ["s3:GetObject"]
      resources = [for k in local.hadoop_object_keys : "${local.bucket_arn}/${k}"]
    }
  }

  # Optional (var.enable_yarn_step): read-only on the one extra jar (the tests jar that holds the YARN runner).
  dynamic "statement" {
    for_each = var.enable_yarn_step ? [1] : []
    content {
      sid       = "ReadOnlyPinnedYarnRunnerJar"
      effect    = "Allow"
      actions   = ["s3:GetObject"]
      resources = [for k in local.yarn_object_keys : "${local.bucket_arn}/${k}"]
    }
  }

  # Optional (var.enable_scale_hadoop_step): read-only on the two exact keys (the runner script and the bundle tar).
  dynamic "statement" {
    for_each = var.enable_scale_hadoop_step ? [1] : []
    content {
      sid       = "ReadOnlyPinnedScaleHadoopObjects"
      effect    = "Allow"
      actions   = ["s3:GetObject"]
      resources = [for k in local.scale_hadoop_object_keys : "${local.bucket_arn}/${k}"]
    }
  }

  # Optional (var.scale_label): read-only on the uploaded 10K or 50K Spark inputs of that one label. Listing is already
  # inside runs/<namespace>/* above.
  dynamic "statement" {
    for_each = local.scale_on ? [1] : []
    content {
      sid       = "ReadOnlyScaleInputsOfOneLabel"
      effect    = "Allow"
      actions   = ["s3:GetObject"]
      resources = ["${local.bucket_arn}/${local.scale_prefix}*"]
    }
  }

  statement {
    sid       = "BucketLocationAndMultipartListing"
    effect    = "Allow"
    actions   = ["s3:GetBucketLocation", "s3:ListBucketMultipartUploads"]
    resources = [local.bucket_arn]
  }

  statement {
    sid     = "ReadOnlyPinnedJarInputsAndBootstrapArtifacts"
    effect  = "Allow"
    actions = ["s3:GetObject", "s3:GetObjectVersion"]
    resources = [
      "${local.bucket_arn}/${local.jar_key}",
      "${local.bucket_arn}/${local.inputs_prefix}*",
      "${local.bucket_arn}/${local.j11_artifact_key}",
      "${local.bucket_arn}/${local.clock_bootstrap_key}",
    ]
  }

  statement {
    sid    = "MutateThisRunOutputsAndCheckpointsOnly"
    effect = "Allow"
    actions = [
      "s3:GetObject",
      "s3:PutObject",
      "s3:DeleteObject",
      "s3:AbortMultipartUpload",
      "s3:ListMultipartUploadParts",
    ]
    resources = [
      "${local.bucket_arn}/${local.outputs_run_prefix}*",
      "${local.bucket_arn}/${local.ckpt_run_prefix}*",
    ]
  }

  statement {
    sid     = "AppendThisRunEmrLogsNoReadNoDelete"
    effect  = "Allow"
    actions = ["s3:PutObject", "s3:AbortMultipartUpload", "s3:ListMultipartUploadParts"]
    resources = [
      "${local.bucket_arn}/${local.logs_run_prefix}*",
    ]
  }

  statement {
    sid       = "DenyOLineWatchdogEvidenceAndSweepClaims"
    effect    = "Deny"
    actions   = ["s3:*"]
    resources = ["${local.bucket_arn}/runs/*/working/watchdog/*"]
  }

  statement {
    sid       = "CreateOnlyJ11LocalizationReceipts"
    effect    = "Allow"
    actions   = ["s3:PutObject"]
    resources = ["${local.bucket_arn}/${local.j11_receipts_prefix}i-*.json"]
    condition {
      test     = "Null"
      variable = "s3:if-none-match"
      values   = ["false"]
    }
  }

  statement {
    sid       = "ReadBackJ11LocalizationReceipts"
    effect    = "Allow"
    actions   = ["s3:GetObject", "s3:GetObjectVersion"]
    resources = ["${local.bucket_arn}/${local.j11_receipts_prefix}i-*.json"]
  }
}

resource "aws_iam_role_policy" "ec2_demo" {
  name   = "b2-demo-h2s-${var.demo_run_id}"
  role   = data.aws_iam_role.emr_ec2.name
  policy = data.aws_iam_policy_document.ec2_demo.json
}
