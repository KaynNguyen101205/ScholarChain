# Independent review — initial frozen candidate
Verdict: REQUEST_CHANGES. Reviewer: Codex collaboration /root/review_emr_hcl, read-only. Orchestrator stores the report; reviewer wrote no files and ran no checks.
Scope: frozen16-file snapshot at FILE-MANIFEST.sha256 SHA256 de68b20cf4ba0032f1c707a25918f6dfac2900c6087b58c6ecc53fecba26772b9. Reviewer independently hashed16/16. Parent observed checker14/14 structural checks plus75/75 mutations PASS, exit0. These do not validate Terraform/provider/AWS behavior.

F1 [P1] network.tf.json:235 — missing primary-to-service-access TCP9443 sender egress; the receiver ingress does not grant sender access. Fixed private EMR7.14 custom SGs cannot satisfy this mandatory path. AWS does not auto-add this egress to custom groups. Owner: infra-engineer.
F2 [P2] cluster.tf.json:60-71 — cluster depends on only one standalone network rule. All toggles can be enabled together, so creation can race other mandatory ingress/egress rules and EMR's own managed-rule additions. Add complete dependency set including F1, avoiding SG/rule cycles. Owner: infra-engineer.
F3 [P2] locals.tf.json:142-143 and465-484 — normal Spark3.5.8 event-log completion renames .inprogress, S3A rename copies/deletes. EC2 explicit retained-prefix DeleteObject deny blocks finalization. Preserve retained protection and use separate mutable working storage plus verified collection. Parquet temporary behavior must not be invented; P6/P13 consult. Owner: infra-engineer.
F4 [P2] locals.tf.json:73 and watchdog.tf.json:137 — non-null-only notification confirmation accepts null recipient plus empty subscription ARN/time/receipt; no subscription is declared, yet arm check passes. Require valid recipient and bound topic/subscription/recipient confirmation metadata; actual delivery verification stays external. Existing nonsensitive presence test is already present; no separate sensitive-count defect established. Owner: infra-engineer.

References used in review:
https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-man-sec-groups.html
https://raw.githubusercontent.com/apache/spark/v3.5.8/core/src/main/scala/org/apache/spark/deploy/history/EventLogFileWriters.scala (216-218)
https://hadoop.apache.org/docs/r3.4.2/hadoop-aws/tools/hadoop-aws/index.html
https://docs.aws.amazon.com/emr/latest/ReleaseGuide/emr-s3a-migrate.html

FREEZE-CORRECTION.json corrects an orchestrator evidence-path error only: initial FREEZE.json resolved .gitignore and README against repo root rather than infra/terraform. The correct vector-root-relative check matches16/16. Neither file changed. Index empty, HEAD e5dfa8458ea9fe54e6eecd14130eadbb9590390b. No Terraform/AWS/deployment/executable watchdog approval is implied by this report.
