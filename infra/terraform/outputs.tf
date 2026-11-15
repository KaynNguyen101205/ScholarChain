# Outputs expose pure locals only (see locals.tf). No secret values.

output "p13_targets" {
  description = "Per releaseId/logicalIndex: vector bucket, physical index name, expected definition, the binding location (bucket, complete key, zone_prefix, namespace_prefix and relative_key; key equals namespace_prefix plus relative_key), and binding_input (exactly the fifteen wire fields, no location metadata), the JSON INPUT for the P7 CLI at 5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131 to render and verify. Terraform jsonencode is not canonical binding bytes and not a source of the final binding SHA-256."
  value       = local.p13_targets
}

output "policy_documents" {
  description = "Identity policy documents for the four existing roles, the bucket policy for the ordinary bucket, and the list of permissions that are pending outside this slice. For static review."
  value       = local.policy_documents
}

output "deterministic_arns" {
  description = "ARNs composed from account, partition and region inputs, plus the serving scope inputs."
  value       = local.deterministic_arns
}
