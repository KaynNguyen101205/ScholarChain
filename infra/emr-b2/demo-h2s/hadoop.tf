# Optional Hadoop step: locals only. Every value is derived from variables that default to "off", and none
# of it is referenced unless var.enable_hadoop_step is true (cluster.tf, iam.tf, outputs.tf).
#
# The step fetches by sha256 at run time (aws s3 cp with the node role) these nine objects, each at
# s3://<bucket>/artifacts/<sha256>/<fixed name>. The fixed names are the table in scripts/emr-hadoop-chain.sh
# and scripts/emr-hadoop-upload.sh. The inner command holds no single quote and no `$`, so the nesting
#   bash -c "timeout ... env ... bash -c '<inner>'"
# is quote-safe; the demo run id is regex-limited to [a-z0-9-].
locals {
  hadoop_objects = {
    "script"            = { sha = var.hadoop_script_sha256, file = "emr-hadoop-chain.sh" }
    "assembly-jar"      = { sha = var.hadoop_jar_sha256, file = "hadoop-assembly-0.1.0-SNAPSHOT.jar" }
    "tests-jar"         = { sha = var.hadoop_tests_jar_sha256, file = "hadoop-tests-0.1.0-SNAPSHOT.jar" }
    "dblp-xml"          = { sha = lookup(var.hadoop_inputs_sha256, "dblp_xml", ""), file = "dblp-real-sample.xml" }
    "openalex-jsonl"    = { sha = lookup(var.hadoop_inputs_sha256, "openalex_jsonl", ""), file = "openalex-works.minimized.jsonl" }
    "candidate-conf"    = { sha = lookup(var.hadoop_inputs_sha256, "candidate_conf", ""), file = "demo-a.conf" }
    "decision-conf"     = { sha = lookup(var.hadoop_inputs_sha256, "decision_conf", ""), file = "decision-local-profile-v1.conf" }
    "scoring-policy"    = { sha = lookup(var.hadoop_inputs_sha256, "scoring_policy", ""), file = "match-scoring-v1.md" }
    "resolution-policy" = { sha = lookup(var.hadoop_inputs_sha256, "resolution_policy", ""), file = "researcher-resolution-v1.md" }
  }

  # Exact object keys (empty list when the step is off, so the IAM additions are empty too).
  hadoop_object_keys   = var.enable_hadoop_step ? [for k in sort(keys(local.hadoop_objects)) : "artifacts/${local.hadoop_objects[k].sha}/${local.hadoop_objects[k].file}"] : []
  hadoop_list_prefixes = var.enable_hadoop_step ? [for k in sort(keys(local.hadoop_objects)) : "artifacts/${local.hadoop_objects[k].sha}/*"] : []

  hadoop_output_prefix = "${local.outputs_run_prefix}hadoop"
  hadoop_output_uri    = "s3://${var.bucket_name}/${local.hadoop_output_prefix}"
  hadoop_script_local  = "/tmp/emr-hadoop-chain-${var.demo_run_id}.sh"
  hadoop_script_uri    = "s3://${var.bucket_name}/artifacts/${var.hadoop_script_sha256}/emr-hadoop-chain.sh"

  # The seven --sha NAME=HEX pairs the script verifies (everything except the script itself).
  hadoop_sha_args = join(" ", [for k in sort(keys(local.hadoop_objects)) : "--sha ${k}=${local.hadoop_objects[k].sha}" if k != "script"])

  hadoop_inner_command = join("; ", [
    "set -euo pipefail",
    "export AWS_DEFAULT_REGION=${var.region}",
    "aws --region ${var.region} s3 cp --only-show-errors ${local.hadoop_script_uri} ${local.hadoop_script_local}",
    "sha256sum ${local.hadoop_script_local} | grep -q ^${var.hadoop_script_sha256}",
    join(" ", [
      "exec bash ${local.hadoop_script_local}",
      "--demo-run-id ${var.demo_run_id}",
      "--base-commit ${var.hadoop_base_commit}",
      "--fetch-from s3://${var.bucket_name}/artifacts",
      local.hadoop_sha_args,
      "--output-uri ${local.hadoop_output_uri}",
      var.hadoop_yarn_stages == "" ? "" : "--yarn-stages ${var.hadoop_yarn_stages} --stage-timeout-seconds 600",
    ]),
  ])

  # Same shape as the Spark steps: bash -c 'timeout -s TERM -k 30 N env LC_ALL=... <command>'. The script traps
  # TERM, so the failed/ log upload runs inside the 30 s kill grace.
  hadoop_step_command = "timeout -s TERM -k 30 ${var.hadoop_step_timeout_seconds} env ${local.locale_env} bash -c '${local.hadoop_inner_command}'"
}
