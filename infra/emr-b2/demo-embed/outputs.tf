output "vector_bucket_name" {
  value = local.vector_bucket_name
}

output "embedding_index_names" {
  value = sort([for i in aws_s3vectors_index.embedding : i.index_name])
}
