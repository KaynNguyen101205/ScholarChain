# Plan review brief for `code-reviewer` (revision 2, after the REQUEST_CHANGES review)

Scope: `infra/emr-b2/demo-single/*.tf`, `variables.tfvars.example`, `README.md`, `scripts/emr-demo-evidence.sh`, `scripts/emr-demo-preflight.sh`. Read-only review. Do not apply, and do not run anything that mutates AWS.

## Intent in one paragraph

One bounded EMR run in Ohio without any EventBridge Scheduler resource (the organization SCP denies `scheduler:CreateSchedule`; nothing here evades it). The stop is in-policy: EMR idle auto-termination, `KeepJobFlowAliveWhenNoSteps=false`, `TERMINATE_CLUSTER` plus a `timeout` wrapper on each step, and an owner-typed stop at a 60 minute hard deadline, by cluster id or, if apply returned no outputs, by cluster name.

## What changed against revision 1 (findings 1 to 7)

1. **IAM least privilege (MEDIUM).** Mutate (`Get/Put/Delete`, multipart) is now only `working/outputs/<demo_run_id>/*` and `checkpoints/<demo_run_id>/*`. `working/emr-logs/<demo_run_id>/*` (the cluster `log_uri`) is `PutObject` and multipart only, as in the O-line `AppendThisAttemptEmrLogsNoDelete`. New explicit `Deny s3:*` on `runs/*/working/watchdog/*`, which covers the exclusive `sweep-owner.json` claims of every O-line namespace (O-line statement `DenyClusterAccessToExclusiveWatchdogClaim`, `locals.tf.json` 876-912; that statement denies only those claim keys, this one is the whole `working/watchdog/` prefix and also future namespaces). The create-only receipt `PutObject` keeps the `Null s3:if-none-match = false` condition.
2. **Stop layer 4 reachability (MEDIUM).** README: by-name recipe (`aws emr list-clusters --active ... Name=='scholarchain-demo-<id>'`, then terminate), statement that apply blocks until the cluster is up and may error without outputs while destroy still works from state, and a numbered step list with T0 and the T0 + 60 min deadline. New outputs `cluster_name` and `fallback_owner_stop_command`.
3. **Namespace and run id (LOW).** `data_namespace` is now a constant local `ohio-o3-20261123-01` (the namespace the bucket policy delete allow-list, the pinned bootstrap args and the existing receipts agree on). New variable `demo_run_id`, regex `^[a-z0-9-]{8,40}$` (no leading or trailing hyphen), replaces `demo_attempt_id`; tag key is now `scholarchain:demo-run-id`. All three mutable prefixes and the cluster name carry it.
4. **Fresh run id and preflight (LOW).** README requires a fresh run id each apply. New `scripts/emr-demo-preflight.sh` (read only): account and Region, three output prefixes empty (a list error fails closed), cluster name not present in any state EMR lists, login lifetime at least 120 minutes (from `AWS_CREDENTIAL_EXPIRATION` or `--login-expires-utc`; no credential value is read; with neither it fails).
5. **Tag claims (LOW).** README lists `aws_route` (both), `aws_route_table_association` and the inline policy as untaggable, with read-only discovery commands for each in "State loss".
6. **Evidence script (LOW).** Run directory is created first and an EXIT trap writes `EVIDENCE.json` with status `FAILED` on any error (AWS call, parse, download, identity); verdict statuses `PROVEN` or `NOT_PROVEN`. Default evidence root `infra/emr-b2/demo-single/evidence/` (git-ignored), no `/tmp`. `DEMO PROVEN` now also requires cluster state exactly `TERMINATED`, cluster name and tag, exactly the two named steps, `TERMINATE_CLUSTER` on both, step command lines equal to the pinned expectation token for token (jar sha, export, J11 run, window, policy, seed, graph run id, prefixes, timeout 60..1800 and 60..1200), `run=<expected id>` the only graph run directory, and the expected id present in the manifest. Downloads that fail now fail the run instead of being ignored.
7. **Not-yet-existing keys and ListBucket (OWNER ACCEPTANCE ITEM).** `s3:ListBucket` is conditioned on `s3:prefix`; a HEAD/exists call on ANY missing key (ancestors, and `--out` / `--checkpoint-dir` paths probed before writing) has no prefix context and S3 may return 403 instead of 404. Same shape as the O-line policy, never exercised. Consequence: the first graph step may fail at its first output check, `TERMINATE_CLUSTER` ends the run, cost about 0.5 USD plus NAT time. Optional mitigation, a human security decision NOT applied: `StringLike` to `StringLikeIfExists` on the ListBucket condition (also permits prefix-less list calls). See README "IAM".

## Plan facts observed (scratch copy, profile `scholarchain-ohio`, `sts get-caller-identity` = 123456789012 first, read-only plan)

- `terraform fmt -check`: exit 0. `terraform validate` (init `-backend=false`, provider 6.44.0 from the existing cache): "Success! The configuration is valid."
- `terraform plan -var-file=variables.tfvars.example`: exit 0, **Plan: 10 to add, 0 to change, 0 to destroy.**
- Plan file SHA-256 in the scratch copy: `058f1adbcf5b629df674cca416a4a772e5baed00cdf809d2332e9c6b127acba7` (informational only: a plan from the repository directory differs, and that one is the human gate's).
- Adds: `aws_internet_gateway.egress`, `aws_subnet.egress`, `aws_route_table.egress`, `aws_route_table_association.egress`, `aws_route.egress_default_via_igw`, `aws_eip.egress`, `aws_nat_gateway.egress`, `aws_route.private_default_via_nat`, `aws_iam_role_policy.ec2_demo`, `aws_emr_cluster.demo`.
- Stateful replacements: none. Destroys: none.
- IAM change: one inline role policy on the existing role `scholarchain-b2-emr-ec2`: no new role, trust or managed policy.
- High-cost resources: `aws_nat_gateway.egress` (about 0.05 USD/h with the EIP, continues after the cluster ends until destroy) and the 3-node cluster (about 0.75 USD/h).
- No security scanner (tfsec, trivy, checkov) is installed, so none was run. Manual text scan: no secret, no `Principal`, no public ACL; the only resource wildcard outside prefixes is the explicit Deny `runs/*/working/watchdog/*`; the only `0.0.0.0/0` are the two NAT-path default routes.

## Script tests (synthetic `aws` stub only, never AWS)

- `bash -n` on both scripts: clean.
- Evidence: ok -> `DEMO PROVEN` rc 0 (JSON `PROVEN`); manifest FAILED, cluster RUNNING, wrong graph run dir, wrong `--lpa-seed`: `DEMO NOT PROVEN` rc 1 (JSON `NOT_PROVEN`, the matching check FAIL); download failure and describe-cluster failure: rc 1 with JSON `FAILED`.
- Preflight: ok rc 0; login 30 min left, no expiry known, non-empty prefix, list error, cluster name already used, malformed run id: all fail closed (rc 1, or 2 for usage). One live read-only run against the account for an unused id passed identity, prefixes and cluster name, and failed only the login check (no expiry supplied), as designed.

## Please check

1. No scheduler path (no Scheduler, Lambda, EventBridge, SNS, CloudFormation, no `assume_role`).
2. Stop layers in `cluster.tf` and `locals.tf`, and that README states what they do not cover plus the by-name fallback.
3. `iam.tf` against the O-line `policy_emr_ec2_attempt_s3` (`locals.tf.json` 765-860): list condition, no-delete logs, receipt condition. Confirm the Deny cannot block a needed write (the demo writes nothing under `working/watchdog/`).
4. Constant namespace and `demo_run_id` against `DenyEveryOtherDeleteByB2Roles` and `DenyRetainedEvidenceDeleteByB2Roles` (`locals.tf.json` 1344-1495).
5. Reuse of existing assets is read-only except one route and one inline policy; `aws_route.private_default_via_nat` cannot overwrite an existing default route.
6. Destroyability and the post-run rule (destroy path only; expected 9 or 10 destroys).
7. Pins in `locals.tf` against the sources in its header, and the duplicate of those pins inside `scripts/emr-demo-evidence.sh` (drift fails closed).
8. `scripts/emr-demo-evidence.sh` and `scripts/emr-demo-preflight.sh`: read-only calls, strict mode, no prompts, step markers, FAILED evidence on error.

## Verification gaps (stated, not hidden)

- Existence of the pinned S3 objects (jar, J11 artifact and version id, inventory and version id, clock bootstrap, export manifest) was NOT re-read from the bucket; values come from the O32 retirement mirror. A wrong version shows as a bootstrap failure, not a plan error.
- The plan ran under the owner's `AccountFullAccessRole` session, broader than the principal that applies may be. SCP and IAM behavior at apply is untested.
- Provider 6.44.0 behavior for `step` with `TERMINATE_CLUSTER` on a short-lived cluster was not exercised.
- The manifest and summary file names and `status` fields come from the O-line runner; the manifest's own run-id field name is unknown, so the script matches the expected id anywhere in the manifest and by the `run=<id>` directory.
- Whether the narrowed write set suffices for the real Spark and EMRFS behavior is untested; a missed write fails closed with `AccessDenied` and ends the run.

## Run 1 failure and fix
- Run `ohio-demo-20261127-01`, cluster `j-04841821BRF6WHA8LPJU`: step `demo-collab-graph` failed after 60 s. The AM container stderr ends with `refused MAPPING_SOURCE_REFUSED: FILE_NAME_ENCODING_UNSUPPORTED: sun.jnu.encoding is ANSI_X3.4-1968, not UTF-8; nothing was read` (check: `ResolutionNio.fileNameEncoding` reads `System.getProperty("sun.jnu.encoding")`).
- Cause: the AM `launch_container.sh` exports no LANG or LC_*, so the cluster-mode driver started in the POSIX locale.
- Fix: both steps now run `timeout -k 30 N env LC_ALL=C.UTF-8 LANG=C.UTF-8 spark-submit ... --conf spark.yarn.appMasterEnv.{LC_ALL,LANG}=C.UTF-8 --conf spark.executorEnv.{LC_ALL,LANG}=C.UTF-8`. Timeouts, TERMINATE_CLUSTER, pinned job args and the 10-resource shape are unchanged. The evidence script's pinned-args lists include the new prefix.
- UNVERIFIED: no log shows `locale -a` on the EMR 7.14 AL2023 node. C.UTF-8 is expected from glibc 2.34+, but if the JVM still reports ANSI_X3.4-1968, the fallback is `en_US.UTF-8` (may need the langpack installed).
- Run 2 used `ohio-demo-20261127-02`; see the next section.

## Run 2 failure and fix
- Observed: run `ohio-demo-20261127-02` passed the locale fix, then Spark failed with a join-ambiguity `INTERNAL_ERROR` at `GraphAlgorithms.bridges` on EMR 7.14.0.
- Fix: commit `2b6bb2b` in the submission clone. New jar sha256 `04f1824430daba2a8ca71f7800f41a12c777e590a96054b96c706a54bbfa82f3`, 5226936 bytes (the old jar `88bd0e4b...` was 5225645 bytes; its directory name was its own sha256, verified).
- Pins swapped (replace, not add): `locals.tf` `jar_sha256`, hence the IAM read resources, the `s3:prefix` ListBucket condition and both spark-submit URIs, plus `JAR_SHA` in `scripts/emr-demo-evidence.sh`. The old jar is no longer readable by the EC2 role policy.
- UNVERIFIED: the new jar must be uploaded by the owner first; byte-reproducibility of the build was not checked.
- Next run id: `ohio-demo-20261127-03`.

## Optional Hadoop step (`enable_hadoop_step`, default false)
- Scope: the seven Hadoop `Local*Runner` mains as plain JVMs in LocalJobRunner on the EMR primary node, not YARN. `EVIDENCE.json` says `hadoopMode: local-runner-on-emr-master`.
- Files: `variables.tf` (7 new variables, all default off, cross-validated), new `hadoop.tf` (locals only), `cluster.tf` (one `dynamic "step"` before the Spark steps), `iam.tf` (`concat(old five, [])` in the ListBucket condition plus one `dynamic "statement"` of GetObject on nine exact keys), `outputs.tf` (`hadoop_step_command`, null when off); scripts `emr-hadoop-chain.sh`, `emr-hadoop-upload.sh` (prints put-object commands, never runs them), `emr-demo-evidence.sh --expect-hadoop`.
- Please check: with the flag off, the plan is still 10 resources with identical step Args and identical policy JSON (reasoned and `terraform console` on a scratch copy, not planned); no write permission was added (outputs prefix already covered); the inner step command has no single quote and no `$`; the script is fetched by sha256 and verified before it runs.
- Observed: `terraform fmt -check`, `validate` pass, also with all variables set; negative `hadoop_jar_sha256=zz` is refused; the evidence verdict code passes a fixture with all hadoop checks OK and fails on a changed command or a missing stdout.
- Review fixes: explicit region on every node-side aws call; `timeout -s TERM` with a TERM trap (mock-tested) so failed/ logs upload; default timeout 1800; outcome regex boundary in the evidence script. Live bucket policy read via `get-bucket-policy` (not only the repo copy): no Deny matches a new `artifacts/<sha>/` put (statements listed in README); an earlier owner put of the new Spark jar succeeded.
- Unverified: EMR 7.14.0 Hadoop version against 3.4.2; java path in this use; class path order; tests-jar closure; working directory permissions; S3 upload from the node; the chain end to end. The runners are TEST sources, so a second jar (`hadoop/Test/packageBin`) is required and a `build.sbt` marker file is laid out next to it by the script.
