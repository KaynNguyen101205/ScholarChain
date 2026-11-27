# Ohio EMR demonstration, run 4: blocked by an organization policy

Run 4 was meant to add the optional local-mode Hadoop step before the Spark steps (`enable_hadoop_step`, see `infra/emr-b2/demo-single/hadoop.tf`). It never reached a cluster.

## What happened

The owner typed the provisioning command for `infra/emr-b2/demo-single` twice (2026-11-26 evening US Central, 2026-11-27 UTC). Both attempts failed at `aws_nat_gateway.egress` with `403 UnauthorizedOperation`: an explicit deny in service control policy `p-udj9vpmu` (organization `o-5q7u8gtypf`) on `ec2:CreateNatGateway`. Run 3, earlier the same day on the same root and account, created its NAT gateway without error, so the deny is new.

| Attempt | Plan checksum (sha256) | Error RequestID |
|---|---|---|
| 1 | `5033a4407421b9392182f06413a70b276d49dc2329191327451409cd814e9001` | `90a8f184-91fa-4d1b-bc5a-8acc1fc33d73` |
| 2 | `0dc3861b8095517c3427b9c26a84a9f229afd049a8205eb30ae06908f0e88f0d` | `44dc848a-23d6-45c3-b1d9-41733dec7ef1` |

After each attempt the owner removed the 7 partially created resources. Read-only checks showed 0 NAT gateways, 0 Elastic IPs, 0 clusters and an empty state file. No cluster, step or Hadoop job ever ran.

## What this does not show

- Hadoop did **not** run on EMR. The Hadoop step is reviewed code that has never executed on EMR, and it would be local-mode MapReduce on the primary node, not YARN-distributed.
- Nothing here changes run 3, which stays the only completed EMR demonstration (Spark graph and R4 only): [../ohio-emr-demo-run3/](../ohio-emr-demo-run3/README.md).

## Handling

The deny was not bypassed or worked around: it is an organization access control. No third attempt is planned. No staff answer was received (holiday week). A NAT-less design using VPC endpoints is possible in principle, but it is unverified and may be blocked as well.

The redacted error summary is in [error-summary.txt](error-summary.txt).

## Resolution

Resolved by moving to a NAT-less root, `infra/emr-b2/demo-nonat` (no NAT gateway, Elastic IP, internet gateway or default route; five interface VPC endpoints plus the existing S3 gateway endpoint). The policy was not worked around. Run 5 (Spark graph and R4) and run 6 (the optional Hadoop local-runner step, then Spark graph and R4) both completed: [../ohio-emr-demo-run5-nonat/](../ohio-emr-demo-run5-nonat/README.md), [../ohio-emr-demo-run6-hadoop/](../ohio-emr-demo-run6-hadoop/README.md).
