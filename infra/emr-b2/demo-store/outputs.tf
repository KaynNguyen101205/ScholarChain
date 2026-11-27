output "table_name" {
  value = aws_dynamodb_table.store.name
}

output "vector_bucket_name" {
  value = aws_s3vectors_vector_bucket.store.vector_bucket_name
}

output "vector_index_names" {
  value = sort([for i in aws_s3vectors_index.store : i.index_name])
}
