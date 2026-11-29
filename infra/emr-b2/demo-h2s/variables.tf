variable "demo_run_id" {
  description = "Fresh identifier of this ONE apply. Never reuse a value: it names the output, checkpoint and log prefixes (so outputs of two applies never collide), the cluster name, the scholarchain:demo-run-id tag and the seed of the deterministic graph run id. Lower case letters, digits and hyphens only, 8 to 40 characters."
  type        = string
  nullable    = false
  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{6,38}[a-z0-9]$", var.demo_run_id))
    error_message = "demo_run_id must match ^[a-z0-9-]{8,40}$ and must not start or end with a hyphen."
  }
}

variable "account_id" {
  description = "Expected AWS account. The provider refuses any other account."
  type        = string
  default     = "123456789012"
  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "account_id must be exactly 12 digits."
  }
}

variable "region" {
  description = "Ohio only. The pinned bucket and subnets live here."
  type        = string
  default     = "us-east-2"
  validation {
    condition     = var.region == "us-east-2"
    error_message = "This root is fixed to us-east-2."
  }
}

variable "bucket_name" {
  description = "Existing B2 bucket (not created or modified by this root)."
  type        = string
  default     = "scholarchain-b2-123456789012-us-east-2"
}

variable "vpc_id" {
  description = "Existing B2 VPC (scholarchain-b2). Referenced read-only; this root adds only an endpoint security group and interface endpoints to it."
  type        = string
  validation {
    condition     = can(regex("^vpc-[0-9a-f]{8,17}$", var.vpc_id))
    error_message = "vpc_id must look like vpc-0123456789abcdef0."
  }
}

variable "private_subnet_id" {
  description = "Existing private EMR subnet (private-a, us-east-2a). Referenced read-only."
  type        = string
  validation {
    condition     = can(regex("^subnet-[0-9a-f]{8,17}$", var.private_subnet_id))
    error_message = "private_subnet_id must look like subnet-0123456789abcdef0."
  }
}

variable "primary_security_group_id" {
  description = "Existing EMR-managed primary security group."
  type        = string
  validation {
    condition     = can(regex("^sg-[0-9a-f]{8,17}$", var.primary_security_group_id))
    error_message = "Must look like sg-0123456789abcdef0."
  }
}

variable "core_security_group_id" {
  description = "Existing EMR-managed core security group."
  type        = string
  validation {
    condition     = can(regex("^sg-[0-9a-f]{8,17}$", var.core_security_group_id))
    error_message = "Must look like sg-0123456789abcdef0."
  }
}

variable "service_access_security_group_id" {
  description = "Existing EMR service-access security group (private subnet)."
  type        = string
  validation {
    condition     = can(regex("^sg-[0-9a-f]{8,17}$", var.service_access_security_group_id))
    error_message = "Must look like sg-0123456789abcdef0."
  }
}

variable "interface_endpoint_services" {
  description = "Interface VPC endpoints (private DNS on) created in the private subnet's AZ. Keys are the short service names (com.amazonaws.<region>.<key>). Confidence per key is in PLAN-REVIEW-BRIEF.md: elasticmapreduce, sts and ec2 are the likely ones, monitoring and logs are precautionary. Removing a key only saves about 0.01 USD/h but may make a node call hang, so trim only after a run proved it unnecessary."
  type        = set(string)
  default     = ["elasticmapreduce", "sts", "ec2", "monitoring", "logs"]
  nullable    = false
  validation {
    condition     = alltrue([for s in var.interface_endpoint_services : contains(["elasticmapreduce", "sts", "ec2", "monitoring", "logs"], s)])
    error_message = "interface_endpoint_services may only contain elasticmapreduce, sts, ec2, monitoring, logs. Any other service needs a reviewed change."
  }
}

variable "emr_service_role_name" {
  description = "Existing EMR service role (reused, not modified)."
  type        = string
  default     = "scholarchain-b2-emr-service"
}

variable "emr_ec2_role_name" {
  description = "Existing EC2 instance role and instance profile of the same name. This root only adds, and later removes, ONE inline policy on it."
  type        = string
  default     = "scholarchain-b2-emr-ec2"
}

variable "idle_timeout_seconds" {
  description = "EMR auto-termination idle timeout, bounded to 60..3600 so it cannot be set to a long-lived value."
  type        = number
  default     = 300
  validation {
    condition     = var.idle_timeout_seconds >= 60 && var.idle_timeout_seconds <= 3600
    error_message = "idle_timeout_seconds must be 60..3600."
  }
}

variable "graph_timeout_seconds" {
  description = "Wall-clock cap for the graph step (the timeout wrapper)."
  type        = number
  default     = 900
  validation {
    condition     = var.graph_timeout_seconds >= 60 && var.graph_timeout_seconds <= 1800
    error_message = "graph_timeout_seconds must be 60..1800."
  }
}

variable "r4_timeout_seconds" {
  description = "Wall-clock cap for the R4 verifier step (the timeout wrapper)."
  type        = number
  default     = 600
  validation {
    condition     = var.r4_timeout_seconds >= 60 && var.r4_timeout_seconds <= 1200
    error_message = "r4_timeout_seconds must be 60..1200."
  }
}

# ---- Optional Hadoop MapReduce step (OFF by default) ---------------------------------------------------
# Local-mode MapReduce on the EMR PRIMARY node (the seven Local*Runner mains as plain JVMs), not
# YARN-distributed. With enable_hadoop_step = false (default) none of the variables below is read, the
# plan is the one without them, and the two Spark steps and the IAM policy are unchanged. See README,
# "Optional Hadoop MapReduce step".
variable "enable_hadoop_step" {
  description = "Adds ONE step demo-hadoop-chain BEFORE the Spark steps, plus read-only IAM for its nine pinned objects. Needs the object hashes below."
  type        = bool
  default     = true
  nullable    = false
}

variable "hadoop_base_commit" {
  description = "40-hex git commit the Hadoop jars and the six input objects were built from. The Hadoop drivers refuse anything but 40 lower-case hex. Required when enable_hadoop_step."
  type        = string
  default     = ""
  nullable    = false
  validation {
    condition     = !var.enable_hadoop_step || can(regex("^[0-9a-f]{40}$", var.hadoop_base_commit))
    error_message = "hadoop_base_commit must be 40 lower-case hex when enable_hadoop_step is true."
  }
}

variable "hadoop_jar_sha256" {
  description = "sha256 of hadoop-assembly-0.1.0-SNAPSHOT.jar (sbt hadoop/assembly), uploaded to artifacts/<sha256>/. No default: required when enable_hadoop_step."
  type        = string
  default     = ""
  nullable    = false
  validation {
    condition     = !var.enable_hadoop_step || can(regex("^[0-9a-f]{64}$", var.hadoop_jar_sha256))
    error_message = "hadoop_jar_sha256 must be 64 lower-case hex when enable_hadoop_step is true."
  }
}

variable "hadoop_tests_jar_sha256" {
  description = "sha256 of hadoop-tests-0.1.0-SNAPSHOT.jar (sbt hadoop/Test/packageBin). The Local*Runner mains are test sources, so they are not in the assembly. Required when enable_hadoop_step."
  type        = string
  default     = ""
  nullable    = false
  validation {
    condition     = !var.enable_hadoop_step || can(regex("^[0-9a-f]{64}$", var.hadoop_tests_jar_sha256))
    error_message = "hadoop_tests_jar_sha256 must be 64 lower-case hex when enable_hadoop_step is true."
  }
}

variable "hadoop_script_sha256" {
  description = "sha256 of scripts/emr-hadoop-chain.sh as uploaded. The step verifies it before running. Required when enable_hadoop_step."
  type        = string
  default     = ""
  nullable    = false
  validation {
    condition     = !var.enable_hadoop_step || can(regex("^[0-9a-f]{64}$", var.hadoop_script_sha256))
    error_message = "hadoop_script_sha256 must be 64 lower-case hex when enable_hadoop_step is true."
  }
}

variable "hadoop_inputs_sha256" {
  description = "sha256 of the six input objects, keys exactly: dblp_xml, openalex_jsonl, candidate_conf, decision_conf, scoring_policy, resolution_policy (scripts/emr-hadoop-upload.sh prints them). Required when enable_hadoop_step."
  type        = map(string)
  default     = {}
  nullable    = false
  validation {
    condition = !var.enable_hadoop_step || (
      length(var.hadoop_inputs_sha256) == 6 &&
      alltrue([for k in ["dblp_xml", "openalex_jsonl", "candidate_conf", "decision_conf", "scoring_policy", "resolution_policy"] : contains(keys(var.hadoop_inputs_sha256), k)]) &&
      alltrue([for v in values(var.hadoop_inputs_sha256) : can(regex("^[0-9a-f]{64}$", v))])
    )
    error_message = "hadoop_inputs_sha256 must hold exactly dblp_xml, openalex_jsonl, candidate_conf, decision_conf, scoring_policy, resolution_policy, each 64 lower-case hex, when enable_hadoop_step is true."
  }
}

variable "spark_jar_sha256" {
  description = "Empty (default): the pinned Spark assembly jar. Otherwise the sha256 of a sparkAnalytics-assembly-0.1.0-SNAPSHOT.jar already uploaded to s3://<bucket>/artifacts/<sha256>/ (needed to read resolution-run-completion-v2 runs)."
  type        = string
  default     = ""

  validation {
    condition     = var.spark_jar_sha256 == "" || can(regex("^[0-9a-f]{64}$", var.spark_jar_sha256))
    error_message = "spark_jar_sha256 must be empty or 64 lower-case hex."
  }
}

variable "scale_label" {
  description = "Empty (default): the normal demo. c10k or c50k: SPARK-ONLY scale run. No Hadoop chain; the localize step and the two Spark steps read the 10K or 50K J09 export and J11 resolution run that scripts/scale-upload.sh put under s3://<bucket>/runs/<namespace>/working/scale-inputs/<label>/. Needs enable_hadoop_step = false and enable_yarn_step = false."
  type        = string
  default     = ""

  validation {
    condition     = contains(["", "c10k", "c50k"], var.scale_label)
    error_message = "scale_label must be empty, c10k or c50k."
  }

  validation {
    condition     = var.scale_label == "" || (!var.enable_hadoop_step && !var.enable_yarn_step)
    error_message = "scale_label needs enable_hadoop_step = false and enable_yarn_step = false (the scale run is Spark only)."
  }
}

variable "hadoop_yarn_stages" {
  description = "Comma list of Hadoop chain stages (j01,j02,idn,cand,dec,res,exp) whose MapReduce jobs run as YARN applications inside the chain step. Empty (default) keeps every stage a local runner and leaves the step command unchanged."
  type        = string
  default     = ""

  validation {
    condition     = can(regex("^((j01|j02|idn|cand|dec|res|exp)(,(j01|j02|idn|cand|dec|res|exp))*)?$", var.hadoop_yarn_stages))
    error_message = "hadoop_yarn_stages must be empty or a comma list of j01,j02,idn,cand,dec,res,exp."
  }
}

variable "hadoop_step_timeout_seconds" {
  description = "Wall-clock cap for the Hadoop step (the timeout wrapper). Seven stages may each run up to the script's 300 s stage cap, so the default is the 1800 s maximum. The step is a running step, so the idle timeout does not apply, and TERMINATE_CLUSTER still ends the cluster on failure or timeout."
  type        = number
  default     = 1800
  validation {
    condition     = var.hadoop_step_timeout_seconds >= 120 && var.hadoop_step_timeout_seconds <= 1800
    error_message = "hadoop_step_timeout_seconds must be 120..1800."
  }
}

variable "enable_yarn_step" {
  description = "Adds ONE step demo-yarn-j01 right after the Hadoop chain: the J01 job (DblpExtractJob) submitted to YARN on this cluster, reading the DBLP sample from S3 and writing under outputs/<run>/yarn-j01. It writes no completion or gate file, so nothing downstream consumes it. ActionOnFailure is CONTINUE: a failed YARN job does not stop the Hadoop to Spark run. Needs enable_hadoop_step and yarn_tests_jar_sha256."
  type        = bool
  default     = false
  nullable    = false
}

variable "yarn_tests_jar_sha256" {
  description = "sha256 of hadoop-tests-0.1.0-SNAPSHOT.jar rebuilt with `sbt hadoop/Test/packageBin` so that it holds scholarchain.hadoop.YarnDblpExtractRunner, uploaded to s3://<bucket>/artifacts/<sha256>/hadoop-tests-0.1.0-SNAPSHOT.jar by the owner. Separate from hadoop_tests_jar_sha256, which the local-runner chain keeps."
  type        = string
  default     = ""
  nullable    = false
  validation {
    condition     = !var.enable_yarn_step || (var.enable_hadoop_step && can(regex("^[0-9a-f]{64}$", var.yarn_tests_jar_sha256)))
    error_message = "enable_yarn_step needs enable_hadoop_step and yarn_tests_jar_sha256 as 64 lower-case hex."
  }
}

variable "yarn_step_timeout_seconds" {
  description = "Wall-clock cap for the YARN step (the timeout wrapper)."
  type        = number
  default     = 900
  validation {
    condition     = var.yarn_step_timeout_seconds >= 360 && var.yarn_step_timeout_seconds <= 1800
    error_message = "yarn_step_timeout_seconds must be 360..1800 (the job gets this minus 240 s)."
  }
}

variable "enable_scale_hadoop_step" {
  description = "Adds ONE step demo-scale-hadoop before the localize step: the four c10k stages of the private scale entry run as plain JVMs (LocalJobRunner, NOT YARN) on the primary node. Needs scale_label = c10k. CONTINUE on failure, so the Spark steps still run; scripts/emr-demo-evidence.sh reports it separately."
  type        = bool
  default     = false
  nullable    = false

  validation {
    condition     = !var.enable_scale_hadoop_step || var.scale_label == "c10k"
    error_message = "enable_scale_hadoop_step needs scale_label = c10k."
  }
}

variable "scale_chain_spark_from_hadoop" {
  description = "Chain mode, default off. With enable_scale_hadoop_step: the scale Hadoop step also runs the J09 export (--with-export) and uploads the export and the J11 resolution run under outputs/<run>/hadoop-scale/chain/; the localize step and the two Spark steps then read THOSE (the Hadoop output of this run) instead of the pinned scale-inputs. The Hadoop step becomes TERMINATE_CLUSTER on failure (Spark has nothing to read without it). LocalJobRunner on one node, NOT YARN."
  type        = bool
  default     = false
  nullable    = false

  validation {
    condition     = !var.scale_chain_spark_from_hadoop || var.enable_scale_hadoop_step
    error_message = "scale_chain_spark_from_hadoop needs enable_scale_hadoop_step = true (and so scale_label = c10k)."
  }
}

variable "scale_hadoop_yarn" {
  description = "Default off. With enable_scale_hadoop_step the stages run their MapReduce jobs as YARN applications (SC_HADOOP_FRAMEWORK=yarn) on the one primary node; needs the YARN variant bundle (scale/build_scale_yarn_variant.py), and the script then checks the cluster's YARN application list. Not a multi-node cluster."
  type        = bool
  default     = false
  nullable    = false

  validation {
    condition     = !var.scale_hadoop_yarn || (var.enable_scale_hadoop_step && var.scale_chain_spark_from_hadoop)
    error_message = "scale_hadoop_yarn needs enable_scale_hadoop_step = true and scale_chain_spark_from_hadoop = true (the tooling's --scale-yarn needs --scale-chain)."
  }
}

variable "scale_hadoop_stage_timeout_seconds" {
  description = "Per-stage cap passed to the scale script. The script's own default is 400 s; YARN stages need at least 600 s."
  type        = number
  default     = 400
  validation {
    condition     = var.scale_hadoop_stage_timeout_seconds >= 400 && var.scale_hadoop_stage_timeout_seconds <= 1200
    error_message = "scale_hadoop_stage_timeout_seconds must be 400..1200."
  }
  validation {
    condition     = !var.scale_hadoop_yarn || var.scale_hadoop_stage_timeout_seconds >= 600
    error_message = "with scale_hadoop_yarn the stage timeout must be at least 600."
  }
}

variable "scale_hadoop_script_sha256" {
  description = "sha256 of scripts/emr-hadoop-scale.sh as uploaded to artifacts/<sha256>/. Required when enable_scale_hadoop_step is true."
  type        = string
  default     = ""

  validation {
    condition     = !var.enable_scale_hadoop_step || can(regex("^[0-9a-f]{64}$", var.scale_hadoop_script_sha256))
    error_message = "scale_hadoop_script_sha256 must be 64 lower-case hex when enable_scale_hadoop_step is true."
  }
}

variable "scale_hadoop_bundle_sha256" {
  description = "sha256 of scale-c10k-bundle.tar (scale/make_c10k_bundle.py) as uploaded to artifacts/<sha256>/. Required when enable_scale_hadoop_step is true."
  type        = string
  default     = ""

  validation {
    condition     = !var.enable_scale_hadoop_step || can(regex("^[0-9a-f]{64}$", var.scale_hadoop_bundle_sha256))
    error_message = "scale_hadoop_bundle_sha256 must be 64 lower-case hex when enable_scale_hadoop_step is true."
  }
}

variable "scale_hadoop_step_timeout_seconds" {
  description = "Wall-clock cap for the scale Hadoop step. Default 1800 s fits four local stages (the rehearsal took about 3 minutes; each stage is capped by scale_hadoop_stage_timeout_seconds). Chain mode adds J09 (five stages); with scale_hadoop_yarn the cap must be at least 5 x the stage cap (up to 3600)"
  type        = number
  default     = 1800
  validation {
    condition     = var.scale_hadoop_step_timeout_seconds >= 300 && var.scale_hadoop_step_timeout_seconds <= 3600
    error_message = "scale_hadoop_step_timeout_seconds must be 300..3600."
  }
  validation {
    condition     = !var.scale_hadoop_yarn || var.scale_hadoop_step_timeout_seconds >= 5 * var.scale_hadoop_stage_timeout_seconds
    error_message = "with scale_hadoop_yarn the step timeout must cover five stages: at least 5 x scale_hadoop_stage_timeout_seconds."
  }
}
