# Optional scale Hadoop step (var.enable_scale_hadoop_step). Locals only; nothing here is used when the variable is false.
#
# One extra step demo-scale-hadoop, right before the localize step: the four c10k stages of the private scale entry
# (j03-j04, j05-j06, j10, j11) run as plain JVMs on the primary node by scripts/emr-hadoop-scale.sh. LocalJobRunner on
# ONE node, not MapReduce on YARN. Without scale_chain_spark_from_hadoop the Spark steps keep reading the uploaded scale-inputs of the label and this step's
# output (outputs/<run>/hadoop-scale) is evidence only. With it (default off) the step also runs J09, uploads the export and the
# resolution run under hadoop-scale/chain/, Spark reads those, and the step is TERMINATE_CLUSTER and decides demoProven.
# The inner command holds no single quote and no `$` (same quoting rule as hadoop.tf).
locals {
  scale_hadoop_script_uri   = "s3://${var.bucket_name}/artifacts/${var.scale_hadoop_script_sha256}/emr-hadoop-scale.sh"
  scale_hadoop_bundle_uri   = "s3://${var.bucket_name}/artifacts/${var.scale_hadoop_bundle_sha256}/scale-c10k-bundle.tar"
  scale_hadoop_script_local = "/tmp/emr-hadoop-scale-${var.demo_run_id}.sh"
  scale_hadoop_dir          = "/mnt/var/tmp/scale-${var.demo_run_id}"
  scale_hadoop_output_uri   = "s3://${var.bucket_name}/${local.outputs_run_prefix}hadoop-scale"
  scale_chain_uri           = "${local.scale_hadoop_output_uri}/chain/" # (trailing slash like scale_prefix) where the script puts the export and the resolution run in chain mode

  scale_hadoop_object_keys = var.enable_scale_hadoop_step ? [
    "artifacts/${var.scale_hadoop_script_sha256}/emr-hadoop-scale.sh",
    "artifacts/${var.scale_hadoop_bundle_sha256}/scale-c10k-bundle.tar",
  ] : []

  scale_hadoop_inner_command = join("; ", [
    "set -euo pipefail",
    "export AWS_DEFAULT_REGION=${var.region}",
    "mkdir -p ${local.scale_hadoop_dir}",
    "aws --region ${var.region} s3 cp --only-show-errors ${local.scale_hadoop_script_uri} ${local.scale_hadoop_script_local}",
    "sha256sum ${local.scale_hadoop_script_local} | grep -q ^${var.scale_hadoop_script_sha256}",
    "aws --region ${var.region} s3 cp --only-show-errors ${local.scale_hadoop_bundle_uri} ${local.scale_hadoop_dir}/bundle.tar",
    join(" ", compact([
      "exec bash ${local.scale_hadoop_script_local}",
      "--bundle ${local.scale_hadoop_dir}/bundle.tar",
      "--bundle-sha256 ${var.scale_hadoop_bundle_sha256}",
      "--work-dir ${local.scale_hadoop_dir}/work",
      "--java /usr/lib/jvm/jre-17/bin/java",
      "--stage-timeout-seconds ${var.scale_hadoop_stage_timeout_seconds}",
      "--output-uri ${local.scale_hadoop_output_uri}",
      var.scale_chain_spark_from_hadoop ? "--with-export" : "",
      var.scale_hadoop_yarn ? "--yarn" : "",
    ])),
  ])

  scale_hadoop_step_command = "timeout -s TERM -k 30 ${var.scale_hadoop_step_timeout_seconds} env ${local.locale_env} bash -c '${local.scale_hadoop_inner_command}'"
}
