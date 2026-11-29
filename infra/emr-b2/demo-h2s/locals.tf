# Pins. Every value below was read from the O-line artifacts, not invented:
#   - jar, export, J11 run: /home/namkhanh/work/o33-prep/workload/run_real_pipeline.sh
#   - bootstrap keys, sizes, shas, args: templates/CFN-S3-BOOTSTRAP.UNSELECTED.json of build b31s0908ag-o33
#   - J11 artifact and inventory object versions, java and aws paths: the CloudFormation parameters recorded
#     in the O32 prior state (egress/PRIOR_STATE.stdout of the O32 retirement mirror).
# The pins are source-controlled constants on purpose: a changed pin is a reviewed diff, not a variable.
locals {
  bucket_arn = "arn:aws:s3:::${var.bucket_name}"

  # The ONE data namespace the pinned bootstrap args, the existing J11 receipts and the bucket policy's
  # delete allow-list (DenyEveryOtherDeleteByB2Roles NotResource: o1, o2, o3 working/ and checkpoints/)
  # all agree on. A constant, not a variable: a different value needs a bucket-policy change.
  data_namespace = "ohio-o3-20261123-01"
  cluster_name   = "scholarchain-demo-${var.demo_run_id}"

  # ---- Spark job pins -------------------------------------------------------------------------------
  # Default: the pinned Spark jar. var.spark_jar_sha256 selects another (the v2-capable jar of the 10K/50K runs).
  jar_sha256     = var.spark_jar_sha256 != "" ? var.spark_jar_sha256 : "04f1824430daba2a8ca71f7800f41a12c777e590a96054b96c706a54bbfa82f3"
  jar_key        = "artifacts/${local.jar_sha256}/sparkAnalytics-assembly-0.1.0-SNAPSHOT.jar"
  jar_uri        = "s3://${var.bucket_name}/${local.jar_key}"
  export_run_id  = "run-3eb2dddd506debf1009dd2bdc2d3250b"
  export_root    = "s3://${var.bucket_name}/runs/ohio-o1-20261121-01/inputs/j09/producer/${local.export_run_id}"
  inputs_prefix  = "runs/ohio-o1-20261121-01/inputs/"
  j11_run_id     = "run-5c8846c077e72153036a3368fc34847d"
  j11_snapshot   = "ohio10-dec-v1"
  j11_local_path = "/mnt/var/tmp/scholarchain-b2/${local.data_namespace}/j11"
  windows        = var.scale_label == "" ? "1973-2022" : "1000-9999" # the local 10K/50K runs used the full year range
  policy         = "G4-RESOLVED-PAIRS-v0"

  # ---- Bootstrap pins (same objects the O32 cluster used) ---------------------------------------------
  clock_bootstrap_sha256 = "08e5e4e1857c00d496cc1a2f183c5e4a7a785152f6dd2b2bbcd663cd6c7d699a"
  clock_bootstrap_key    = "artifacts/${local.clock_bootstrap_sha256}/ohio-j11-clock-bootstrap.py"
  j11_artifact_sha256    = "2475da4bc590667f9ad50fa2577a699578db7a9b5cd388e7d473908b0b885dc2"
  j11_artifact_size      = "331140"
  j11_artifact_key       = "artifacts/${local.j11_artifact_sha256}/j11-localization-bootstrap.sh"
  j11_artifact_version   = "sVdbmC5Kzkh5QAXsUrEboJhusH2Y8D_S"
  j11_inventory_key      = "runs/ohio-o1-20261121-01/inputs/j11/producer-inventory.json"
  j11_inventory_version  = "DwQCG_wLgU0GR3P..b4FvoZAnAb_boPr"
  j11_inventory_sha256   = "a00f4c1926fec0783d2a6d21fc3edb01ca4d62d7b727ffb902de53984f398026"
  on_node_java           = "/usr/lib/jvm/jre-17/bin/java"
  on_node_aws            = "/usr/bin/aws"
  j11_receipts_prefix    = "runs/${local.data_namespace}/receipts/j11-localization/"

  # ---- Output layout: only these prefixes are writable ------------------------------------------------
  # Every mutable prefix carries the per-apply demo run id, so two applies never share a key.
  working_prefix     = "runs/${local.data_namespace}/working/"
  checkpoints_prefix = "runs/${local.data_namespace}/checkpoints/"
  outputs_run_prefix = "${local.working_prefix}outputs/${var.demo_run_id}/"
  ckpt_run_prefix    = "${local.checkpoints_prefix}${var.demo_run_id}/"
  logs_run_prefix    = "${local.working_prefix}emr-logs/${var.demo_run_id}/"
  graph_out          = "s3://${var.bucket_name}/${local.outputs_run_prefix}graph"
  r4_out             = "s3://${var.bucket_name}/${local.outputs_run_prefix}r4"
  graph_ckpt         = "s3://${var.bucket_name}/${local.ckpt_run_prefix}graph"
  log_uri            = "s3://${var.bucket_name}/${local.logs_run_prefix}"

  # Deterministic, no random provider: run-<32 hex>, the same shape the O-line runner generated.
  graph_run_id = "run-${md5("scholarchain-demo-graph:${var.demo_run_id}")}"

  # ---- Hadoop -> Spark (this root only) ---------------------------------------------------------------
  # The chain (scripts/emr-hadoop-chain.sh, step "ids") derives its run ids from the demo run id:
  #   TAG = first two hex digits of md5(demo run id);  run id of stage N = "run-" + TAG + 30-digit zero-padded N
  # with stage 7 = export and stage 6 = resolution. Snapshot labels are fixed strings of the script. If the chain
  # script changes any of this, the Spark step fails closed (manifest or resolution run not found).
  h2s_tag                 = substr(md5(var.demo_run_id), 0, 2)
  h2s_export_run_id       = local.scale_on ? local.scale_cfg.export_run_id : format("run-%s%030d", local.h2s_tag, 7)
  h2s_export_snapshot     = local.scale_on ? local.scale_cfg.export_snapshot : "2026-10-03"
  h2s_resolution_run_id   = local.scale_on ? local.scale_cfg.resolution_run_id : format("run-%s%030d", local.h2s_tag, 6)
  h2s_resolution_snapshot = local.scale_on ? local.scale_cfg.resolution_snap : "2026-10-03__api-pilot-2026-11-02"
  hadoop_stages_uri       = "s3://${var.bucket_name}/${local.outputs_run_prefix}hadoop/stages"
  scale_inputs_uri        = var.scale_chain_spark_from_hadoop ? local.scale_chain_uri : "s3://${var.bucket_name}/${local.scale_prefix}" # both end with a slash
  h2s_export_root         = local.scale_on ? "${local.scale_inputs_uri}export/snapshot=${local.h2s_export_snapshot}/run=${local.h2s_export_run_id}/GraphCandidateExportJob/output" : "${local.hadoop_stages_uri}/export/runs/snapshot=${local.h2s_export_snapshot}/run=${local.h2s_export_run_id}/GraphCandidateExportJob/output"
  h2s_resolution_s3       = local.scale_on ? "${local.scale_inputs_uri}resolution/snapshot=${local.h2s_resolution_snapshot}/run=${local.h2s_resolution_run_id}" : "${local.hadoop_stages_uri}/resolution/runs/snapshot=${local.h2s_resolution_snapshot}/run=${local.h2s_resolution_run_id}"
  # Spark reads the resolution run from a LOCAL path on whichever node runs the driver and the executors,
  # so the cluster has ONE node (the primary) and this step copies the run there before Spark starts.
  # Under /mnt/var/tmp directly (the hadoop user can create it; the J11 bootstrap parents are root-owned 0755).
  h2s_resolution_local = "/mnt/var/tmp/h2s-resolution-${var.demo_run_id}"

  # SPARK-ONLY scale mode (var.scale_label = c10k or c50k): the inputs are the local 10K/50K J09 export and J11 resolution run,
  # uploaded by scripts/scale-upload.sh with their original snapshot=.../run=... layout. Everything below the two overrides
  # (localize step, Spark steps, evidence) works unchanged.
  scale_inputs = {
    c10k = {
      export_run_id     = "run-480189ae851e0dcc1552f551dfb7eca8"
      export_snapshot   = "dblp-20261003-authored-c10k"
      resolution_run_id = "run-2b88cebfc12455849c504f4a259c4def"
      resolution_snap   = "scale-c10k-b2-20261122"
    }
    c50k = {
      export_run_id     = "run-96ba0d0a885df5671da7740f4e6714ea"
      export_snapshot   = "dblp-20261003-authored-c50k"
      resolution_run_id = "run-0b4f601a51b842ea9096390f5ee7c0e2"
      resolution_snap   = "scale-c50k-b2-20261122"
    }
  }
  scale_on              = var.scale_label != ""
  scale_cfg             = local.scale_on ? local.scale_inputs[var.scale_label] : null
  scale_prefix          = "runs/${local.data_namespace}/working/scale-inputs/${var.scale_label}/"
  localize_script       = "set -euo pipefail; export AWS_DEFAULT_REGION=${var.region}; mkdir -p ${local.h2s_resolution_local}; aws s3 cp --recursive --only-show-errors ${local.h2s_resolution_s3} ${local.h2s_resolution_local}; test -f ${local.h2s_resolution_local}/resolution-run-completion.json"
  localize_step_command = "timeout -k 30 300 bash -c '${local.localize_script}'"

  # ---- Step command lines ---------------------------------------------------------------------------
  # EMR steps have no native timeout. Each step is `bash -c 'timeout ... spark-submit ...'`.
  # On timeout the wrapper exits 124, the step FAILS, ActionOnFailure=TERMINATE_CLUSTER ends the whole
  # cluster, and with it any YARN application a cluster-mode spark-submit left behind.
  # Hadoop -> Spark: the Spark steps read the Hadoop chain's OWN outputs of this run, not the pinned J09/J11.
  common_job_args = [
    "--export", local.h2s_export_root,
    "--resolution-run", local.h2s_resolution_local,
    "--resolution-run-id", local.h2s_resolution_run_id,
    "--resolution-snapshot", local.h2s_resolution_snapshot,
  ]

  graph_job_args = concat(
    ["--class", "scholarchain.spark.collab.CollabGraphJob", local.jar_uri],
    local.common_job_args,
    [
      "--mapping-kind", "resolution",
      "--windows", local.windows,
      "--incomplete-work-policy", local.policy,
      "--graph-run-id", local.graph_run_id,
      "--lpa-seed", "0",
      "--checkpoint-dir", local.graph_ckpt,
      "--out", local.graph_out,
    ],
  )

  r4_job_args = concat(
    ["--class", "scholarchain.spark.collab.CollabEdgeEvidenceVerifier", local.jar_uri,
    "--graph-run", "${local.graph_out}/run=${local.graph_run_id}"],
    local.common_job_args,
    ["--out", local.r4_out],
  )

  # Run 1 fix: the job refuses unless sun.jnu.encoding is UTF-8, and sun.jnu.encoding comes from the
  # locale env at JVM start. The AM/driver and executors launched by YARN had no LANG/LC_ALL (POSIX,
  # ANSI_X3.4-1968), so the locale is passed to the client (env), the AM and the executors (--conf).
  locale_env = "LC_ALL=C.UTF-8 LANG=C.UTF-8"
  locale_confs = [
    "--conf", "spark.yarn.appMasterEnv.LC_ALL=C.UTF-8",
    "--conf", "spark.yarn.appMasterEnv.LANG=C.UTF-8",
    "--conf", "spark.executorEnv.LC_ALL=C.UTF-8",
    "--conf", "spark.executorEnv.LANG=C.UTF-8",
  ]
  submit_prefix = "env ${local.locale_env} spark-submit --deploy-mode cluster --master yarn ${join(" ", local.locale_confs)}"

  graph_step_command = "timeout -k 30 ${var.graph_timeout_seconds} ${local.submit_prefix} ${join(" ", local.graph_job_args)}"
  r4_step_command    = "timeout -k 30 ${var.r4_timeout_seconds} ${local.submit_prefix} ${join(" ", local.r4_job_args)}"

  # ---- Cluster software configuration (same as the O-line template, event log removed) ---------------
  # spark.eventLog.* is dropped: Spark refuses to start when spark.eventLog.dir does not exist, and an
  # empty S3 prefix does not exist. Nothing in the evidence contract needs the event log.
  # Task environment of the optional YARN step: UTF-8 locale and the AWS Region for the SDK inside YARN containers.
  yarn_task_env = "LC_ALL=C.UTF-8,LANG=C.UTF-8,AWS_REGION=${var.region},AWS_DEFAULT_REGION=${var.region}"
  yarn_mapred_configuration = var.enable_yarn_step ? [{
    Classification = "mapred-site"
    Properties = {
      "mapreduce.map.env"         = local.yarn_task_env
      "mapreduce.reduce.env"      = local.yarn_task_env
      "yarn.app.mapreduce.am.env" = local.yarn_task_env
    }
  }] : []

  emr_configurations = concat(local.yarn_mapred_configuration, [
    {
      Classification = "spark"
      Properties     = { "maximizeResourceAllocation" = "false" }
    },
    {
      Classification = "spark-defaults"
      Properties = {
        "spark.master"                                                                              = "yarn"
        "spark.submit.deployMode"                                                                   = "cluster"
        "spark.executor.instances"                                                                  = "2"
        "spark.executor.cores"                                                                      = "2"
        "spark.executor.memory"                                                                     = "6g"
        "spark.executor.memoryOverhead"                                                             = "1024m"
        "spark.driver.memory"                                                                       = "2g"
        "spark.driver.memoryOverhead"                                                               = "512m"
        "spark.driver.cores"                                                                        = "1"
        "spark.dynamicAllocation.enabled"                                                           = "false"
        "spark.sql.adaptive.enabled"                                                                = "false"
        "spark.memory.offHeap.enabled"                                                              = "false"
        "spark.sql.shuffle.partitions"                                                              = "8"
        "spark.default.parallelism"                                                                 = "8"
        "spark.eventLog.enabled"                                                                    = "false"
        "spark.sql.execution.datasources.SQLEmrOptimizedCommitProtocol.leverageMagicCommitProtocol" = "true"
        "spark.hadoop.mapreduce.fileoutputcommitter.marksuccessfuljobs"                             = "true"
        # NAT-less ONLY: region for the AWS SDK in the YARN AM and executors, as cluster configuration
        # (spark-defaults), so the pinned step command text is unchanged.
        "spark.yarn.appMasterEnv.AWS_REGION"         = var.region
        "spark.yarn.appMasterEnv.AWS_DEFAULT_REGION" = var.region
        "spark.executorEnv.AWS_REGION"               = var.region
        "spark.executorEnv.AWS_DEFAULT_REGION"       = var.region
      }
    },
    {
      Classification = "yarn-site"
      Properties = {
        "yarn.nodemanager.resource.memory-mb"    = "26624"
        "yarn.nodemanager.resource.cpu-vcores"   = "8"
        "yarn.scheduler.minimum-allocation-mb"   = "256"
        "yarn.scheduler.increment-allocation-mb" = "256"
        "yarn.scheduler.maximum-allocation-mb"   = "26624"
      }
    },
    {
      Classification = "core-site"
      Properties = {
        "mapreduce.outputcommitter.factory.scheme.s3a" = "org.apache.hadoop.fs.s3a.commit.S3ACommitterFactory"
        "fs.s3a.committer.magic.enabled"               = "true"
        "fs.s3a.committer.name"                        = "magicv2"
        # NAT-less ONLY (not in demo-single): pin the S3A client to the regional endpoint so it never
        # asks the global s3.amazonaws.com name for the bucket region (no route to it here). Cluster
        # configuration is not pinned by scripts/emr-demo-evidence.sh, only the step command lines are.
        "fs.s3a.endpoint.region"                                 = var.region
        "fs.s3a.committer.magic.track.commits.in.memory.enabled" = "true"
      }
    },
  ])
}
