WO-P12-EMR-B2-HCL-02 — Focused repair after independent review
Recommended model: Opus. Effort: High.
AUTHORITY: local authoring and offline checks only, candidate unstaged.
You are a NEW Claude orchestrator session. Delegate once through Agent to the actual infra-engineer. One writer, no recursive delegation. Prior author session f2f57582-0966-4658-9223-9d5393333bf6 has exited. Do not resume it. The ratified five-file scope grant is already effective. Do not modify those five files or request ratification again.

READ FIRST
- CLAUDE.md, docs/agents.md, .claude/agents/infra-engineer.md.
- This work order and review-0/FILE-MANIFEST.sha256.
- Current root source and README; exact cached provider docs at provider-docs-v6.44.0/. Use direct Read, no Grep/Glob (prior timeouts). Avoid unrelated phase memory searches. Do not write automatic memory.
- Initial candidate is preserved under review-0/snapshot/infra/emr-b2; manifest SHA256 de68b20cf4ba0032f1c707a25918f6dfac2900c6087b58c6ecc53fecba26772b9. Independent reviewer read-hashed16/16 and REQUEST_CHANGES for F1-F4 below. Checker14/14 and75/75 mutation checks passed but missed these real behaviors. No Terraform was executed. FREEZE-CORRECTION.json corrects only parent path resolution in original vector checks: actual vector root16/16 unchanged.

WRITE ONLY infra/emr-b2/**. Do not touch infra/terraform, application/phase source, scripts, tracked control files, backend infrastructure, lock files or Git index. No Terraform command of any kind (including fmt/version/console), AWS/account/network/provider calls, installs, builds, cloud resources, commit, merge, push or spending. Parent runs stdlib checks after your exit. Keep all toggles false by default and the LOCAL_PREVIEW disabled. Avoid generic abstractions, broad audit and LOW cleanup.

REPAIR F1 [P1] MISSING PRIVATE EMR CONTROL EGRESS
network.tf.json lacks primary -> service-access TCP9443 egress. Receiver ingress alone does not grant sender access. Add one narrow standalone egress rule to referenced service-access SG, no public CIDR. AWS expressly requires it for EMR5.30-7.x custom managed groups and does not auto-add it:
https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-man-sec-groups.html
Add corresponding phase count/reference expectations and a removal-negative control in existing checker.

REPAIR F2 [P2] CLUSTER RACES SG RULES
cluster.tf.json depends_on currently includes only service_access_from_primary_9443. Depend on ALL required standalone ingress/egress rules for the EMR primary/core/service-access groups, including F1. Do not add cycles or make SGs depend on their rules. One-plan phase enabling is not forbidden. Add a negative control removing an actual required dependency, not a test that merely repeats a string constant.

REPAIR F3 [P2] MUTABLE WORKING STORAGE VS RETAINED EVIDENCE
Spark3.5.8 single event-log stop uses rename (.inprogress); Hadoop3.4.2 S3A rename is copy+delete; EMR7.14 defaults S3A for S3 schemes. Existing bucket explicit deny on retained spark-events defeats finalization. Public primary sources:
https://raw.githubusercontent.com/apache/spark/v3.5.8/core/src/main/scala/org/apache/spark/deploy/history/EventLogFileWriters.scala (stop lines216-218)
https://hadoop.apache.org/docs/r3.4.2/hadoop-aws/tools/hadoop-aws/index.html
https://docs.aws.amazon.com/emr/latest/ReleaseGuide/emr-s3a-migrate.html

Use attempt-scoped mutable working storage distinct from retained evidence (P13 recommended this; user now directs explicit IO/collection contract). Keep existing retained outputsPrefix and sparkEventsPrefix, add workingOutputsPrefix and workingSparkEventsPrefix under runs/<attemptId>/working/{outputs,spark-events}/. Spark eventLog.dir points to workingSparkEventsPrefix; set eventLog.rolling.enabled=false explicitly. Checkpoints remain separate. EC2 role may create/read/overwrite/delete only mutable working and checkpoint objects for THIS attempt, including MPU operations; no DeleteObjectVersion. Remove EC2 write permission to retained outputs and retained spark-events. Preserve bucket deny of deletes on retained artifacts/inputs/outputs/spark-events/emr-logs/control/receipts and version-purge denial. Do not grant blanket bucket writes/deletes or select unverified temporary key patterns. Input/artifact immutable means EC2 read only; staging publisher immutability is still a separate operational/policy gate, not proven by a read-only EC2 role.

Expose the working/retained distinction in output/schema/example and README. Include minimal collection contract (proposed P13 executable consumer) with locator for collection/publication receipts OUTSIDE graph/R4 directories, e.g. receipts prefix; never place sidecars or receipts into closed-world run trees. Do not implement collector logic or change P13. If exporting collector policy, keep it a separate UNATTACHED proposed policy (not widened runtime rights): source reads, conditional PutObject only to attempt retained outputs/events/receipt destinations, no delete or DeleteObjectVersion, no policy/retention mutation. Do not invent a principal. Existing operator staging policy must not be represented as a working collector if it cannot publish. No need to create new IAM role without owner decision.

LATEST USER INPUT PINS (declaration inputs, not verified artifact receipt)
JAR SHA256: 88bd0e4b6e9f80fd016222dc980af6a5f180004e9a78a6db3d6ee95defab1fa2.
P6 source: 5146619fcde560ecb019e084b67965331248c9fe, Scala2.12.18 Spark3.5.8 Hadoop3.4.2 Java17 (do not change application/build).
P6 CollabOutputs.scala:261-262 derives FS from output URI, :301-302 uses errorifexists Parquet, :307-347 two closed-world listings+readback/digests, :332-335 REQUIRES <table>/_SUCCESS present at producer write completion (including empty tables); :357-360 writes manifest last. Reader also requires markers and rejects unlisted files/directories. It does not require marker length0. Never fabricate _SUCCESS after job failure or filter leftover files just to pass. b22/window1973-2025 is reference only; new attempt needs new producer/R4/publication receipts. J11 belongs to input inventory.

EXPECTED FILESYSTEM/COMMITTER (documented/configured, NOT execution evidence)
EMR7.14 s3a:// uses S3A. EMR Spark MagicCommitProtocol is documented default for S3A (since6.15), internally MagicV2, NOT generic rename-based FileOutputCommitter and NOT EMRFS optimized committer. AWS supports these core-site settings:
mapreduce.outputcommitter.factory.scheme.s3a=org.apache.hadoop.fs.s3a.commit.S3ACommitterFactory
fs.s3a.committer.magic.enabled=true
fs.s3a.committer.name=magicv2
fs.s3a.committer.magic.track.commits.in.memory.enabled=true
Documented Spark flag spark.sql.execution.datasources.SQLEmrOptimizedCommitProtocol.leverageMagicCommitProtocol=true. Pin these intended settings in emr_configurations and expected IO config/contract. Keep mapreduce.fileoutputcommitter.marksuccessfuljobs=true as producer requirement (Spark Hadoop config/core-site as appropriate). Runtime output/checkpoint/event paths should use explicit s3a://. Do not enable overwrite-and-commit; P6 errorifexists needs a fresh attempt/run. Do not switch to generic committer as a workaround.
https://docs.aws.amazon.com/emr/latest/ReleaseGuide/emr-spark-magic-commit-protocol.html
https://docs.aws.amazon.com/emr/latest/ReleaseGuide/s3a-magicv2-committer.html
MagicV2 uses multipart commit; task-committed files can remain on job failure and unfinished MPUs can bill. MPU completion maps to s3:PutObject, abort to s3:AbortMultipartUpload, list-parts to s3:ListMultipartUploadParts, list uploads bucket-level s3:ListBucketMultipartUploads (do not invent prefix support if unverified). S3 copy uses source GetObject and destination PutObject. Regular object deletion on mutable prefix is needed for event-log rename and cleanup; exact Parquet temporary patterns/selected runtime class remain UNVERIFIED until later actual EMR proof.

Add explicit external gates P6_IO_RUNTIME_VERIFICATION_PENDING and P13_COLLECTION_PUBLICATION_IMPLEMENTATION_PENDING, not a claim that configured committer is deployed/observed. P6 R4 summary pins graph manifest, NOT every R4 part: collection inventory must enumerate and hash R4 summary and every R4 Parquet part as well as graph files, preserving exact bytes, relative paths and graph manifest. Keep separate producer COMPLETE, R4 PASS and P13 publication COMPLETE. Receipt mapping carries source/destination locator,sizeBytes,SHA256,attempt/run/window/package/input pins. Destination readback/hash/closed-world verification precedes publication COMPLETE. Do not rewrite manifest/digest or mix receipts from b22. Preserve partial/crash logs explicitly instead of requiring successful log finalization to save failure evidence.

Cost delta: working and retained copies plus noncurrent object versions and unfinished MPU storage/requests may coexist. No new paid service is needed for this fix. Keep baseline estimate distinguished from actual; add formula for extra S3 bytes*time + GET/PUT/copy/MPU requests, no deletion authority from seven-day estimate. No claim remaining budget or credits.

REPAIR F4 [P2] EMPTY NOTIFICATION CONFIRMATION BYPASSES ARM
Current non-null-only check accepts notification_email=null + empty subscription ARN/time/receipt. Require nonempty recipient, validate subscription ARN/topic/account/Region and bind record to declared recipient (e.g. SHA256 recipient fingerprint) and actual declared subscription ARN. Require valid RFC3339 confirmed timestamp and nonempty confirmation_receipt_id. Preserve nonsensitive() around only non-secret presence/equality booleans, never expose email in contract/checker output. Keep live confirmation verification external pending; declarations cannot prove delivery. Update arm precondition to binding-valid, output schema/example/readiness blockers. Add targeted negative cases for absent recipient, empty record, wrong topic/subscription/recipient. No generic IAM expansion.

Update existing offline checker minimally for changed contract and new safeguards, retaining useful negative tests. Do not grow a generic HCL evaluator. No tests/builds from other phases. Update README/DOCS references accurately and local-only status. Report changed paths, checks parent must run, and unresolved runtime/account/P13 gates. Do not generate final inventory; parent freezes after you exit and requests independent rereview. Do not update automatic memory. Stop when this focused repair is written.
