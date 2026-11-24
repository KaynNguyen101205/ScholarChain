# Proposal 001: read-only exporter policy (DRAFT, not in the Ohio candidate)

Status: PROPOSAL ONLY. A security change: `infra-engineer` proposes, `code-reviewer` reviews, a human approves. Nothing here is attached, applied, simulated or validated. It is not part of the pinned Ohio candidate (manifest `1623e8e6…1ef2`), and adding it would change that candidate's bytes and need a new review.

## Why

P13's operator capture exporter needs a read-only principal for exactly ten API calls. The candidate's `b2_collector_policy_proposed_json` is S3-only. The candidate's `b2_operator_policy_proposed_json` contains mutating EMR actions (`AddJobFlowSteps`, `CancelSteps`, `TerminateJobFlows`), so the exporter must not use it.

## Proposed policy document (unattached)

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "ExporterListClustersRequiresWildcard",
      "Effect": "Allow",
      "Action": "elasticmapreduce:ListClusters",
      "Resource": "*"
    },
    {
      "Sid": "ExporterReadClustersInThisAccountAndRegion",
      "Effect": "Allow",
      "Action": [
        "elasticmapreduce:DescribeCluster",
        "elasticmapreduce:ListInstances"
      ],
      "Resource": "arn:aws:elasticmapreduce:us-east-2:<ACCOUNT_ID>:cluster/*"
    },
    {
      "Sid": "ExporterDescribeComputeAndNetworkRequiresWildcard",
      "Effect": "Allow",
      "Action": [
        "ec2:DescribeInstances",
        "ec2:DescribeVolumes",
        "ec2:DescribeNetworkInterfaces",
        "ec2:DescribeNatGateways",
        "ec2:DescribeAddresses"
      ],
      "Resource": "*"
    },
    {
      "Sid": "ExporterDescribeLogGroups",
      "Effect": "Allow",
      "Action": "logs:DescribeLogGroups",
      "Resource": "arn:aws:logs:us-east-2:<ACCOUNT_ID>:log-group:*"
    },
    {
      "Sid": "ExporterListThisAttemptEmrLogsOnly",
      "Effect": "Allow",
      "Action": "s3:ListBucket",
      "Resource": "arn:aws:s3:::<B2_BUCKET>",
      "Condition": {
        "StringLike": {
          "s3:prefix": [
            "runs/<ATTEMPT_ID>/emr-logs",
            "runs/<ATTEMPT_ID>/emr-logs/*"
          ]
        }
      }
    }
  ]
}
```

That is exactly the ten calls P13 listed: `ListClusters`, `DescribeCluster`, `ListInstances`, five EC2 `Describe*` actions, `logs:DescribeLogGroups`, and `s3:ListBucket` limited to this attempt's EMR log prefix. There are no writes, no deletes, no object reads, no `PassRole`, no `RunJobFlow` and no step actions.

## Design notes and limits

- `<ACCOUNT_ID>`, `<B2_BUCKET>` and `<ATTEMPT_ID>` are placeholders. No real value is pinned here.
- `ListClusters` and the EC2 `Describe*` actions cannot be resource-scoped, so they are `*`. The exporter therefore can see every cluster and instance in the account and Region. Attempt scoping happens in the exporter's tag filters, not in IAM. This is the same limit the watchdog policy already has.
- `DescribeCluster` and `ListInstances` are limited to this account and Region by ARN pattern, not by attempt tag. Tag conditions on read actions were not verified and are not assumed.
- A bucket-level read of the log objects is deliberately not granted. The proposal lists the log prefix only, as P13 asked. If the exporter must read log bytes, that is a separate grant.
- Which principal assumes this policy (a role, an IAM user, or a profile) is not designed. The candidate creates no operator principal, and account IAM permissions are unverified.
- IAM evaluation of every condition and the exact action names were not verified against AWS sources or a simulator.

## If approved, the follow-up (a later work order)

Add the document as a local in the Ohio candidate plus an output, add a checker with negative controls (a write action, a delete, `iam:PassRole`, `RunJobFlow`, step actions, a broadened S3 list prefix), refresh the pinned inventory and get an independent review. No apply.
