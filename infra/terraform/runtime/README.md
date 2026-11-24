# infra/terraform/runtime: runtime tier (DynamoDB, SQS, Neptune, ECS, alarms, budget)

Owner: `infra-engineer`. Status: AUTHORED ONLY. `terraform fmt -check` passed. `init`, `validate`, `plan`, a security scan and any apply have NOT been run (provider download was out of scope).

Separate Terraform root with its own state. Not wired to `infra/emr-b2` or to the parent `infra/terraform` root. The VPC and subnets are inputs. No credentials or secret values: container secrets are Secrets Manager ARNs in `container_secret_arns`.

| Component | Default | Smallest configuration |
|---|---|---|
| DynamoDB tables (`evidence`, `query-cache`) | created | PAY_PER_REQUEST, PITR, TTL, deletion protection on |
| SQS queues (`ingest`, `graph-load`) plus DLQs | created | SSE-SQS, TLS-only policy, redrive after 5 receives |
| Alarms (DLQ depth, queue age, DynamoDB throttles; Neptune/ECS CPU when enabled) and SNS topic | created | no email subscriber unless `budget_notification_emails` is set |
| Budget | created | USD 50 per month, filtered to tag `Project` (activate it as a cost-allocation tag) |
| Neptune Serverless | `enable_neptune = false` | 1 to 2.5 NCU, one instance, 1-day backups, IAM auth, encrypted |
| ECR, ECS cluster, roles, security group | `enable_ecs = false` | Container Insights off, 7-day logs |
| ECS service | no `service_image` means none | Fargate 256 CPU, 512 MiB, `desired_count = 0`, digest-pinned image, no public IP |

Cost caps are enforced by variable validation (for example `neptune_max_ncu <= 8`, `service_desired_count <= 2`). Raising one is a source change plus human approval. Tags: Project, Environment, ManagedBy, CostCenter, Owner (provider `default_tags`).

Assumptions to confirm: DynamoDB key schema (`pk`/`sk`) and table names against the storage module; service port and health paths against the services module; Fargate tasks in private subnets need NAT or VPC endpoints for ECR and Logs (this root creates none); no load balancer is defined.

Known trade-off: the alarm SNS topic is not KMS-encrypted (see `monitoring.tf`).

Run through `scripts/plan.sh --root infra/terraform/runtime --var-file <file outside the repo>`, then a human reviews and approves per `scripts/deploy.sh`.
