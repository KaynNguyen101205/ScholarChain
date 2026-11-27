# Per-run store for the Ohio store-and-query demo: ONE DynamoDB table and ONE S3 Vectors bucket with
# two indexes. Names carry the prefix scholarchain-demo-store- so the load and query scripts accept
# only these resources and never the O1 line's table or vector bucket.
#
# Cheap first failure: the DynamoDB table (no standing cost) and the vector bucket are independent;
# a deny on either service fails the run early, leaving at most an empty table or bucket that the
# owner's teardown removes.

locals {
  store_name = "scholarchain-demo-store-${var.demo_run_id}"

  # The same set as MetadataSchema.NonFilterableKeys in modules/storage.
  non_filterable_metadata_keys = [
    "chunkId",
    "embeddingConfigRevision",
    "embeddingModel",
    "metadataSchema",
    "runId",
    "textHash",
    "textS3Uri",
  ]

  vector_indexes = {
    researcher = { name = "researcher-profile-v1" }
    community  = { name = "collaboration-community-v1" }
  }
}

resource "aws_dynamodb_table" "store" {
  name         = local.store_name
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "pk"
  range_key    = "sk"

  attribute {
    name = "pk"
    type = "S"
  }

  attribute {
    name = "sk"
    type = "S"
  }

  # A demo table: no point-in-time recovery, deletion allowed so the owner's teardown works.
  deletion_protection_enabled = false

  tags = {
    Name = local.store_name
  }
}

resource "aws_s3vectors_vector_bucket" "store" {
  vector_bucket_name = local.store_name
  force_destroy      = true

  tags = {
    Name = local.store_name
  }
}

resource "aws_s3vectors_index" "store" {
  for_each = local.vector_indexes

  vector_bucket_name = aws_s3vectors_vector_bucket.store.vector_bucket_name
  index_name         = each.value.name
  data_type          = "float32"
  dimension          = 512
  distance_metric    = "cosine"

  metadata_configuration {
    non_filterable_metadata_keys = local.non_filterable_metadata_keys
  }
}
