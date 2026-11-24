# Proposal 002: U-STEP-POL, create-only enforcement for step records (DRAFT, not in the Ohio candidate)

Status: PROPOSAL ONLY. A security change: `infra-engineer` proposes, `code-reviewer` reviews, a human approves. Nothing here is applied, simulated or validated. It is not part of the pinned Ohio candidate (manifest `1623e8e6…1ef2`).

## The gap (verified in the candidate source)

P13 record 021 says step records under `runs/<attemptId>/control/steps/*` should be create-only, but storage does not enforce it:

- The operator proposal statement `StagePinnedArtifactsInputsAndControl` (`locals.tf.json`, in `policy_operator_proposed`) allows `s3:PutObject` on `artifacts/<digest>/*`, `runs/<attemptId>/inputs/*` and `runs/<attemptId>/control/*` with no `s3:if-none-match` condition.
- The bucket policy `policy_bucket_b2` already has a bucket-wide create-only Deny for other protected keys: `RequireIfNoneMatchForJ11ProtectedAndHostReceiptCreation`, a `Deny s3:PutObject` for every principal when `Null s3:if-none-match` is `true` and `Bool s3:ObjectCreationOperation` is `true`. It covers the J11 artifact, `inputs/j11/*` and `receipts/j11-localization/*`. It does not cover `control/*`.

Because IAM allows are additive, a new conditional Allow cannot restrict the existing unconditioned Allow. Enforcement has to be a Deny.

## Option A (recommended): extend the existing bucket Deny

Add one resource to the Resource list of `RequireIfNoneMatchForJ11ProtectedAndHostReceiptCreation`:

```json
"${local.bucket_arn}/runs/${var.attempt_id}/control/steps/*"
```

The statement then also denies, for every principal, any object-creating `PutObject` on the step records that lacks an `If-None-Match` header. This is the same pattern and condition the candidate already uses. The Sid names J11, so a rename (for example to `RequireIfNoneMatchForProtectedAndCreateOnlyKeys`) would be needed, and any checker text that matches the old Sid would change with it.

## Option B: a separate Deny with an exact-value test

```json
{
  "Sid": "RequireIfNoneMatchStarForStepRecords",
  "Effect": "Deny",
  "Principal": "*",
  "Action": "s3:PutObject",
  "Resource": "${local.bucket_arn}/runs/${var.attempt_id}/control/steps/*",
  "Condition": {
    "StringNotEquals": { "s3:if-none-match": "*" }
  }
}
```

This also rejects a header that is present but not `*`. Whether `StringNotEquals` evaluates as intended when the header is absent was not verified, so Option B would need a policy-simulator check later, with no AWS access today.

## What neither option does

- It does not make deletion impossible. The existing denies (`DenyRetainedEvidenceDeleteByB2Roles`, `DenyEveryOtherDeleteByB2Roles` and the operator policy's delete denies) should be re-checked against `control/steps/*`; I did not verify that they cover it.
- It does not enforce the step record schema or prevent a client from skipping the record. Client-side create-only handling stays P13's.
- It does not prove the step was or was not submitted.

## Limits

IAM and S3 evaluation of `s3:if-none-match` and `s3:ObjectCreationOperation` is unverified. The candidate's static checker has no check for the step prefix yet.

## If approved, the follow-up (a later work order)

Make the edit in the Ohio candidate, add a checker rule and negative controls (resource removed, the Null condition removed, a second unconditioned Allow added), refresh the inventory and get an independent review. No apply.
