# Additional S3 Vectors indexes for provider-specific embeddings, in the EXISTING per-run vector
# bucket of infra/emr-b2/demo-store. This root creates nothing else: no bucket, no table. Its state
# holds only the indexes, so its teardown removes only them; the bucket, the table and the original
# deterministic indexes (researcher-profile-v1, collaboration-community-v1) are not in this state.
#
# Creation fails with a clear error if the bucket does not exist. Indexes cost nothing while empty.

locals {
  vector_bucket_name = "scholarchain-demo-store-${var.demo_run_id}"

  # The same non-filterable keys as demo-store, plus embeddingProvider (seven keys; the limit is ten).
  non_filterable_metadata_keys = [
    "chunkId",
    "embeddingConfigRevision",
    "embeddingModel",
    "embeddingProvider",
    "metadataSchema",
    "runId",
    "textHash",
  ]

  indexes = merge([
    for tag, dim in var.embedding_dimensions : {
      "researcher-${tag}" = { name = "researcher-profile-${tag}-v1", dimension = dim }
      "community-${tag}"  = { name = "collaboration-community-${tag}-v1", dimension = dim }
    }
  ]...)
}

resource "aws_s3vectors_index" "embedding" {
  for_each = local.indexes

  vector_bucket_name = local.vector_bucket_name
  index_name         = each.value.name
  data_type          = "float32"
  dimension          = each.value.dimension
  distance_metric    = "cosine"

  metadata_configuration {
    non_filterable_metadata_keys = local.non_filterable_metadata_keys
  }
}
