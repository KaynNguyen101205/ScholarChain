# Pure derived values for WO-P12-HCL-01: input-derived mapping, deterministic ARNs, IAM and bucket
# policy documents, and the values the outputs expose.
#
# OFFLINE-EVALUATION CONTRACT: no resource, data, provider or module reference in this file, and no
# terraform block. Together with variables.tf it evaluates in `terraform console` without init.
# Root resources (main.tf) and outputs (outputs.tf) only attach to these locals.
#
# Nothing here is canonical binding bytes. local.p13_targets[*].binding_input is JSON INPUT for the
# P7 render command; jsonencode is not canonical (P7 renders sorted keys, two-space indent, one
# final LF) and is not a source of any binding SHA-256.

locals {
  # ---------------------------------------------------------------------------------------------
  # Fixed contract constants (P7 at 1581466181be4eac23bd164497bdb3dd8c1800d6)
  # ---------------------------------------------------------------------------------------------

  # Keep identical to the literal list in the releases validation in variables.tf.
  logical_index_names = [
    "researcher-profile-v1",
    "collaboration-community-v1",
    "paper-abstract-v1",
    "collaboration-path-v1",
    "topic-institution-summary-v1",
  ]

  # Fixed order, exactly as MetadataSchema.NonFilterableKeys in P7 (storage-vector-metadata-v1).
  non_filterable_metadata_keys = [
    "chunkId",
    "embeddingConfigRevision",
    "embeddingModel",
    "metadataSchema",
    "runId",
    "textHash",
    "textS3Uri",
  ]

  metadata_schema_version = "storage-vector-metadata-v1"
  binding_schema_version  = "storage-vector-index-binding-v2"
  vector_data_type        = "float32"

  tags = merge(var.tags, { ManagedBy = "terraform" })

  # ---------------------------------------------------------------------------------------------
  # Deterministic names and ARNs (account, partition and region come only from inputs)
  # ---------------------------------------------------------------------------------------------

  vector_bucket_name   = var.vector_bucket_name
  ordinary_bucket_name = var.semantic_context_bucket_name
  zone_key_prefix      = var.semantic_context_prefix == "" ? "" : "${var.semantic_context_prefix}/"

  vector_bucket_arn   = "arn:${var.partition}:s3vectors:${var.region}:${var.account_id}:bucket/${var.vector_bucket_name}"
  ordinary_bucket_arn = "arn:${var.partition}:s3:::${var.semantic_context_bucket_name}"

  binding_namespace_key_prefix = "${local.zone_key_prefix}vector-index-bindings/v2/"
  binding_namespace_objects    = "${local.ordinary_bucket_arn}/${local.binding_namespace_key_prefix}*"
  semantic_text_objects        = "${local.ordinary_bucket_arn}/${local.zone_key_prefix}semantic-text/*"
  zone_objects                 = "${local.ordinary_bucket_arn}/${local.zone_key_prefix}*"

  # ---------------------------------------------------------------------------------------------
  # Index targets: one entry per releaseId/logicalIndex, in a stable order
  # ---------------------------------------------------------------------------------------------

  # Every per-index parameter (dimension, distance metric, declared mode, embedding model and
  # configuration revision, modelFingerprint, generation fingerprintId) is read from the index's own
  # object, t.ix. Nothing is taken from release level and no equality between indexes is assumed.
  index_inputs = flatten([
    for release_id, release in var.releases : [
      for logical_index in local.logical_index_names : {
        release_id    = release_id
        logical_index = logical_index
        ix            = release.indexes[logical_index]
      }
    ]
  ])

  index_target_list = [
    for t in local.index_inputs : {
      key           = "${t.release_id}/${t.logical_index}"
      release_id    = t.release_id
      logical_index = t.logical_index
      index_name    = t.ix.physical_name
      index_arn     = "${local.vector_bucket_arn}/index/${t.ix.physical_name}"

      dimension       = t.ix.dimension
      distance_metric = t.ix.distance_metric

      # The binding key is zone_key_prefix + relative_key. zone_key_prefix carries the
      # semantic-context zone prefix (when one is set) and ends in "/".
      binding_relative_key = "vector-index-bindings/v2/bucket=${var.vector_bucket_name}/index=${t.ix.physical_name}/binding.json"
      binding_key          = "${local.binding_namespace_key_prefix}bucket=${var.vector_bucket_name}/index=${t.ix.physical_name}/binding.json"
      binding_object_arn   = "${local.ordinary_bucket_arn}/${local.binding_namespace_key_prefix}bucket=${var.vector_bucket_name}/index=${t.ix.physical_name}/binding.json"

      # P7 IndexDefinition(indexName, dataType, dimension, distanceMetric, nonFilterableMetadataKeys)
      definition = {
        indexName                 = t.ix.physical_name
        dataType                  = local.vector_data_type
        dimension                 = t.ix.dimension
        distanceMetric            = t.ix.distance_metric
        nonFilterableMetadataKeys = local.non_filterable_metadata_keys
      }

      # EXACTLY the fifteen IndexBindingV2 wire fields of storage-vector-index-binding-v2.
      # JSON input for the P7 CLI (render/verify). Not canonical bytes.
      binding_input = {
        schemaVersion             = local.binding_schema_version
        releaseId                 = t.release_id
        logicalIndex              = t.logical_index
        bucket                    = var.vector_bucket_name
        indexName                 = t.ix.physical_name
        dataType                  = local.vector_data_type
        dimension                 = t.ix.dimension
        distanceMetric            = t.ix.distance_metric
        nonFilterableMetadataKeys = local.non_filterable_metadata_keys
        metadataSchema            = local.metadata_schema_version
        embeddingModel            = t.ix.embedding_model
        embeddingConfigRevision   = t.ix.embedding_config_revision
        generation = {
          logicalIndex  = t.logical_index
          fingerprintId = t.ix.generation_fingerprint_id
        }
        modelFingerprint = t.ix.model_fingerprint
        declaredMode     = t.ix.declared_mode
      }
    }
  ]

  # for_each map. Keys are releaseId/logicalIndex and never depend on load_release_id or
  # reader_release_ids.
  index_targets = { for t in local.index_target_list : t.key => t }

  load_targets   = [for t in local.index_target_list : t if t.release_id == var.load_release_id]
  reader_targets = [for t in local.index_target_list : t if contains(var.reader_release_ids, t.release_id)]

  all_index_arns    = [for t in local.index_target_list : t.index_arn]
  load_index_arns   = [for t in local.load_targets : t.index_arn]
  reader_index_arns = [for t in local.reader_targets : t.index_arn]

  all_binding_object_arns    = [for t in local.index_target_list : t.binding_object_arn]
  load_binding_object_arns   = [for t in local.load_targets : t.binding_object_arn]
  reader_binding_object_arns = [for t in local.reader_targets : t.binding_object_arn]

  # ---------------------------------------------------------------------------------------------
  # Existing roles (never created here)
  # ---------------------------------------------------------------------------------------------

  # Role ARNs are validated as arn:<partition>:iam::<account>:role[/<path>/]<name>. The role NAME is
  # the last segment, which is what aws_iam_role_policy.role takes (name, not ARN, not path).
  role_names = { for role, arn in var.role_arns : role => element(reverse(split("/", arn)), 0) }

  # Compare the full configured IAM role ARN, including its path.
  publisher_principal_arns = [var.role_arns.publisher]

  role_policy_names = {
    provisioner    = "scholarchain-p12-provisioner"
    publisher      = "scholarchain-p12-publisher"
    loader         = "scholarchain-p12-loader"
    runtime_reader = "scholarchain-p12-runtime-reader"
  }

  # ---------------------------------------------------------------------------------------------
  # Action lists (resource types per AWS Service Authorization Reference)
  # ---------------------------------------------------------------------------------------------

  # Actions on the vector bucket resource type (bucket ARN).
  provisioner_vector_bucket_actions = [
    "s3vectors:CreateVectorBucket",
    "s3vectors:GetVectorBucket",
    "s3vectors:ListIndexes",
    "s3vectors:ListTagsForResource",
    "s3vectors:TagResource",
    "s3vectors:UntagResource",
  ]

  # Actions on the index resource type (index ARN).
  provisioner_vector_index_actions = [
    "s3vectors:CreateIndex",
    "s3vectors:GetIndex",
    "s3vectors:ListTagsForResource",
    "s3vectors:TagResource",
    "s3vectors:UntagResource",
  ]

  # Bucket-level S3 actions (bucket ARN) for the resources this root manages. This is a best-effort
  # set for create, read-back and in-place update; it is unverified against a real plan or apply.
  provisioner_ordinary_bucket_actions = [
    "s3:CreateBucket",
    "s3:ListBucket",
    "s3:GetBucketAcl",
    "s3:GetBucketCORS",
    "s3:GetBucketLogging",
    "s3:GetBucketObjectLockConfiguration",
    "s3:GetBucketOwnershipControls",
    "s3:GetBucketPolicy",
    "s3:GetBucketPublicAccessBlock",
    "s3:GetBucketRequestPayment",
    "s3:GetBucketTagging",
    "s3:GetBucketVersioning",
    "s3:GetBucketWebsite",
    "s3:GetAccelerateConfiguration",
    "s3:GetEncryptionConfiguration",
    "s3:GetLifecycleConfiguration",
    "s3:GetReplicationConfiguration",
    "s3:PutBucketPolicy",
    "s3:PutBucketPublicAccessBlock",
    "s3:PutBucketTagging",
    "s3:PutBucketVersioning",
    "s3:PutEncryptionConfiguration",
  ]

  # Provisioning and delete actions the loader is denied on every managed target.
  loader_denied_target_actions = [
    "s3vectors:CreateIndex",
    "s3vectors:CreateVectorBucket",
    "s3vectors:DeleteIndex",
    "s3vectors:DeleteVectorBucket",
    "s3vectors:DeleteVectors",
    "s3vectors:DeleteVectorBucketPolicy",
    "s3vectors:PutVectorBucketPolicy",
    "s3vectors:TagResource",
    "s3vectors:UntagResource",
  ]

  # S3 object-write actions on binding objects that only the publisher role may use (bucket policy).
  binding_write_actions = [
    "s3:AbortMultipartUpload",
    "s3:PutObject",
    "s3:PutObjectAcl",
    "s3:PutObjectLegalHold",
    "s3:PutObjectRetention",
    "s3:PutObjectTagging",
    "s3:PutObjectVersionAcl",
    "s3:PutObjectVersionTagging",
    "s3:RestoreObject",
  ]

  binding_delete_actions = [
    "s3:DeleteObject",
    "s3:DeleteObjectVersion",
  ]

  # ---------------------------------------------------------------------------------------------
  # Identity policies (exported; attached only when var.attach_role_policies is true)
  # ---------------------------------------------------------------------------------------------

  role_policy_docs = {
    # Management of the named targets and buckets plus tags. No vector data writes, no IAM actions,
    # no object access, and no delete actions (removal needs a separate human-approved authority).
    provisioner = {
      Version = "2012-10-17"
      Statement = [
        {
          Sid      = "VectorBucketManagement"
          Effect   = "Allow"
          Action   = local.provisioner_vector_bucket_actions
          Resource = [local.vector_bucket_arn]
        },
        {
          Sid      = "VectorIndexManagement"
          Effect   = "Allow"
          Action   = local.provisioner_vector_index_actions
          Resource = local.all_index_arns
        },
        {
          Sid      = "OrdinaryBucketManagement"
          Effect   = "Allow"
          Action   = local.provisioner_ordinary_bucket_actions
          Resource = [local.ordinary_bucket_arn]
        },
        {
          Sid      = "DenyVectorDataWrites"
          Effect   = "Deny"
          Action   = ["s3vectors:DeleteVectors", "s3vectors:PutVectors"]
          Resource = local.all_index_arns
        },
      ]
    }

    # GetObject and conditional PutObject on the exact binding objects. No deletes, no vector data.
    publisher = {
      Version = "2012-10-17"
      Statement = [
        {
          Sid      = "BindingRead"
          Effect   = "Allow"
          Action   = ["s3:GetObject"]
          Resource = local.all_binding_object_arns
        },
        {
          Sid      = "BindingConditionalWrite"
          Effect   = "Allow"
          Action   = ["s3:PutObject"]
          Resource = local.all_binding_object_arns
          Condition = {
            StringEquals = { "s3:if-none-match" = "*" }
          }
        },
        {
          Sid      = "DenyBindingDeletes"
          Effect   = "Deny"
          Action   = local.binding_delete_actions
          Resource = [local.binding_namespace_objects]
        },
        {
          Sid      = "DenyVectorData"
          Effect   = "Deny"
          Action   = ["s3vectors:DeleteVectors", "s3vectors:GetVectors", "s3vectors:PutVectors", "s3vectors:QueryVectors"]
          Resource = local.all_index_arns
        },
      ]
    }

    # Vector reads and writes limited to the load release. Ledger and Neptune permissions are NOT
    # part of this slice (see pending_outside_slice).
    loader = {
      Version = "2012-10-17"
      Statement = [
        {
          Sid      = "LoadReleaseIndexRead"
          Effect   = "Allow"
          Action   = ["s3vectors:GetIndex", "s3vectors:GetVectors"]
          Resource = local.load_index_arns
        },
        {
          Sid      = "LoadReleaseVectorWrite"
          Effect   = "Allow"
          Action   = ["s3vectors:PutVectors"]
          Resource = local.load_index_arns
        },
        {
          Sid         = "DenyPutVectorsOutsideLoadRelease"
          Effect      = "Deny"
          Action      = ["s3vectors:PutVectors"]
          NotResource = local.load_index_arns
        },
        {
          Sid      = "DenyDeleteAndProvisioningOnManagedTargets"
          Effect   = "Deny"
          Action   = local.loader_denied_target_actions
          Resource = concat([local.vector_bucket_arn], local.all_index_arns)
        },
        {
          Sid      = "LoadReleaseBindingRead"
          Effect   = "Allow"
          Action   = ["s3:GetObject"]
          Resource = local.load_binding_object_arns
        },
        {
          Sid      = "SemanticTextRead"
          Effect   = "Allow"
          Action   = ["s3:GetObject"]
          Resource = [local.semantic_text_objects]
        },
        {
          Sid      = "SemanticTextConditionalWrite"
          Effect   = "Allow"
          Action   = ["s3:PutObject"]
          Resource = [local.semantic_text_objects]
          Condition = {
            StringEquals = { "s3:if-none-match" = "*" }
          }
        },
      ]
    }

    # Read-only. GetVectors is required for metadata and filter use. GetIndex is not granted.
    runtime_reader = {
      Version = "2012-10-17"
      Statement = [
        {
          Sid      = "ReaderReleaseVectorRead"
          Effect   = "Allow"
          Action   = ["s3vectors:GetVectors", "s3vectors:QueryVectors"]
          Resource = local.reader_index_arns
        },
        {
          Sid      = "ReaderReleaseBindingRead"
          Effect   = "Allow"
          Action   = ["s3:GetObject"]
          Resource = local.reader_binding_object_arns
        },
        {
          Sid      = "SemanticTextRead"
          Effect   = "Allow"
          Action   = ["s3:GetObject"]
          Resource = [local.semantic_text_objects]
        },
        {
          Sid      = "DenyAllWrites"
          Effect   = "Deny"
          Action   = ["s3:DeleteObject", "s3:DeleteObjectVersion", "s3:PutObject", "s3vectors:DeleteVectors", "s3vectors:PutVectors"]
          Resource = concat([local.zone_objects], local.all_index_arns)
        },
      ]
    }
  }

  identity_policies = {
    for role, doc in local.role_policy_docs : role => {
      role_arn    = var.role_arns[role]
      role_name   = local.role_names[role]
      policy_name = local.role_policy_names[role]
      document    = doc
      json        = jsonencode(doc)
    }
  }

  # Input to the optional aws_iam_role_policy resources.
  role_policy_attachments = {
    for role, p in local.identity_policies : role => {
      role_name   = p.role_name
      policy_name = p.policy_name
      policy_json = p.json
    }
  }

  # ---------------------------------------------------------------------------------------------
  # Bucket policy on the ordinary semantic-context bucket, scoped to the binding namespace only
  # ---------------------------------------------------------------------------------------------

  bucket_policy_doc = {
    Version = "2012-10-17"
    Statement = [
      {
        # A missing s3:if-none-match key makes StringNotEquals true, so a PUT without the header is
        # denied. The value "*" is compared literally by StringNotEquals (no wildcard matching).
        Sid       = "DenyBindingPutWithoutIfNoneMatchStar"
        Effect    = "Deny"
        Principal = { AWS = "*" }
        Action    = ["s3:PutObject"]
        Resource  = [local.binding_namespace_objects]
        Condition = {
          StringNotEquals = { "s3:if-none-match" = "*" }
        }
      },
      {
        Sid       = "DenyBindingWritesByNonPublisher"
        Effect    = "Deny"
        Principal = { AWS = "*" }
        Action    = local.binding_write_actions
        Resource  = [local.binding_namespace_objects]
        Condition = {
          StringNotEquals = { "aws:PrincipalArn" = local.publisher_principal_arns }
        }
      },
      {
        Sid       = "DenyBindingDeletesForEveryone"
        Effect    = "Deny"
        Principal = { AWS = "*" }
        Action    = local.binding_delete_actions
        Resource  = [local.binding_namespace_objects]
      },
    ]
  }

  # ---------------------------------------------------------------------------------------------
  # Values exposed by outputs.tf
  # ---------------------------------------------------------------------------------------------

  p13_targets = {
    for key, t in local.index_targets : key => {
      release_id          = t.release_id
      logical_index       = t.logical_index
      vector_bucket       = local.vector_bucket_name
      index_name          = t.index_name
      index_arn           = t.index_arn
      expected_definition = t.definition
      # bucket is the ordinary S3 bucket. key is the complete object key and equals the normalized
      # zone prefix plus relative_key. zone_prefix is the semantic-context prefix as configured
      # (no leading or trailing slash; "" when the zone is the whole bucket). namespace_prefix is the
      # full key prefix of the binding namespace: "[<zone_prefix>/]vector-index-bindings/v2/".
      # relative_key matches P7 IndexBinding.relativeKey, including vector-index-bindings/v2/.
      binding = {
        bucket           = local.ordinary_bucket_name
        key              = t.binding_key
        zone_prefix      = var.semantic_context_prefix
        namespace_prefix = local.binding_namespace_key_prefix
        relative_key     = t.binding_relative_key
      }
      binding_input = t.binding_input
    }
  }

  policy_documents = {
    identity_policies = local.identity_policies
    bucket_policy = {
      bucket   = local.ordinary_bucket_name
      document = local.bucket_policy_doc
      json     = jsonencode(local.bucket_policy_doc)
    }
    pending_outside_slice = [
      "PENDING: run-ledger and any other DynamoDB permissions for the loader are outside this slice.",
      "PENDING: Neptune (data-plane, bulk-load, IAM role for load) permissions are outside this slice.",
      "PENDING: P14 pointer and ledger access for the publisher and the loader is outside this slice.",
      "UNVERIFIED: other policies, permission boundaries, trust policies and admin paths on the four existing roles.",
    ]
  }

  deterministic_arns = {
    vector_bucket             = local.vector_bucket_arn
    semantic_context_bucket   = local.ordinary_bucket_arn
    indexes                   = { for key, t in local.index_targets : key => t.index_arn }
    binding_object_arns       = { for key, t in local.index_targets : key => t.binding_object_arn }
    binding_namespace_objects = local.binding_namespace_objects
    semantic_text_objects     = local.semantic_text_objects
    load_release_id           = var.load_release_id
    reader_release_ids        = var.reader_release_ids
  }
}
