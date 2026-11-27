# Optional YARN step (var.enable_yarn_step). Locals only; nothing here is used when the variable is false.
#
# One real MapReduce job (J01, DblpExtractJob) is submitted to YARN on this cluster through
# scholarchain.hadoop.YarnDblpExtractRunner (mapreduce.framework.name=yarn), reading the DBLP sample from S3 and
# writing s3://<bucket>/<outputs>/yarn-j01. The runner does not use the local-runner chain's publication
# layer and writes no completion file. After the job, the YARN application list is written to
# yarn-j01-evidence/yarn-application-list.txt, whatever the job's outcome. The inner command holds no single
# quote, so the nesting bash -c "timeout ... bash -c '<inner>'" is quote-safe.
locals {
  yarn_dblp_sha = lookup(var.hadoop_inputs_sha256, "dblp_xml", "")

  yarn_objects = {
    "tests-jar" = { sha = var.yarn_tests_jar_sha256, file = "hadoop-tests-0.1.0-SNAPSHOT.jar" }
  }
  # The assembly jar and the DBLP sample are already granted through hadoop_object_keys. Only the new jar is added.
  yarn_object_keys   = var.enable_yarn_step ? ["artifacts/${var.yarn_tests_jar_sha256}/hadoop-tests-0.1.0-SNAPSHOT.jar"] : []
  yarn_list_prefixes = var.enable_yarn_step ? ["artifacts/${var.yarn_tests_jar_sha256}/*"] : []

  yarn_output_uri   = "s3://${var.bucket_name}/${local.outputs_run_prefix}yarn-j01"
  yarn_evidence_uri = "s3://${var.bucket_name}/${local.outputs_run_prefix}yarn-j01-evidence"
  yarn_assembly_loc = "/tmp/yarn-assembly-${var.demo_run_id}.jar"
  yarn_tests_loc    = "/tmp/yarn-tests-${var.demo_run_id}.jar"
  yarn_apps_loc     = "/tmp/yarn-apps-${var.demo_run_id}.txt"
  yarn_failed_flag  = "/tmp/yarn-failed-${var.demo_run_id}"
  yarn_diag_loc     = "/tmp/yarn-diag-${var.demo_run_id}.txt"
  # AWS SDK v2 and EMRFS directories of the EMR image (wildcards are not expanded in an assignment; a missing
  # directory is harmless). Run 10 showed the client class path lacked the SDK classes the s3 filesystem needs.
  yarn_aws_classpath = "/usr/share/aws/aws-java-sdk-v2/*:/usr/share/aws/aws-java-sdk/*:/usr/share/aws/emr/emrfs/conf:/usr/share/aws/emr/emrfs/lib/*:/usr/share/aws/emr/emrfs/auxlib/*:/usr/lib/hadoop/hadoop-aws.jar"
  # The job gets less time than the step wrapper, so the cleanup and the evidence upload always run.
  yarn_job_timeout_seconds = var.yarn_step_timeout_seconds - 240

  yarn_inner_command = join("; ", [
    "set -euo pipefail",
    "export AWS_DEFAULT_REGION=${var.region} AWS_REGION=${var.region}",
    "aws --region ${var.region} s3 cp --only-show-errors s3://${var.bucket_name}/artifacts/${var.hadoop_jar_sha256}/hadoop-assembly-0.1.0-SNAPSHOT.jar ${local.yarn_assembly_loc}",
    "aws --region ${var.region} s3 cp --only-show-errors s3://${var.bucket_name}/artifacts/${var.yarn_tests_jar_sha256}/hadoop-tests-0.1.0-SNAPSHOT.jar ${local.yarn_tests_loc}",
    "sha256sum ${local.yarn_assembly_loc} | grep -q ^${var.hadoop_jar_sha256}",
    "sha256sum ${local.yarn_tests_loc} | grep -q ^${var.yarn_tests_jar_sha256}",
    "export HADOOP_CLASSPATH=${local.yarn_assembly_loc}:${local.yarn_aws_classpath}",
    join(" ", [
      "timeout -s TERM -k 30 ${local.yarn_job_timeout_seconds} hadoop jar ${local.yarn_tests_loc} scholarchain.hadoop.YarnDblpExtractRunner",
      "--framework yarn",
      "--input s3://${var.bucket_name}/artifacts/${local.yarn_dblp_sha}/dblp-real-sample.xml",
      "--output ${local.yarn_output_uri}",
      "--demo-run-id ${var.demo_run_id}",
      "--reducers 2",
      "|| touch ${local.yarn_failed_flag}",
    ]),
    # A client timeout does not stop the YARN application: kill anything still running before Spark starts.
    "yarn application -list -appStates RUNNING,ACCEPTED,SUBMITTED 2>/dev/null | grep -o application_[0-9_]* | xargs -r -n1 yarn application -kill || true",
    "yarn application -list -appStates ALL > ${local.yarn_apps_loc} 2>&1 || true",
    # Diagnostics for the evidence directory: what the client class path and the AWS directories hold.
    "(echo HADOOP_CLASSPATH=$HADOOP_CLASSPATH; hadoop classpath | tr : ,; ls /usr/share/aws /usr/share/aws/aws-java-sdk-v2 /usr/share/aws/emr/emrfs/lib) > ${local.yarn_diag_loc} 2>&1 || true",
    "aws --region ${var.region} s3 cp --only-show-errors ${local.yarn_diag_loc} ${local.yarn_evidence_uri}/classpath-diag.txt || true",
    "aws --region ${var.region} s3 cp --only-show-errors ${local.yarn_apps_loc} ${local.yarn_evidence_uri}/yarn-application-list.txt",
    "test ! -e ${local.yarn_failed_flag}",
  ])

  yarn_step_command = "timeout -s TERM -k 30 ${var.yarn_step_timeout_seconds} env ${local.locale_env} bash -c '${local.yarn_inner_command}'"
}
