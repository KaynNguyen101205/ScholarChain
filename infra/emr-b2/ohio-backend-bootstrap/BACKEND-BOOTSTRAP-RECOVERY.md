# Ohio EMR B2 Terraform backend: bootstrap and recovery runbook (DRAFT, DESIGN ONLY)

Work order: P12-OHIO-BACKEND-RUNBOOK-01. Author: `infra-engineer` (P12). Status: DRAFT, revision 2 (corrections to the first independent static review, which returned REQUEST_CHANGES on the 22,065-byte revision 1). For independent read-only re-review. Not approved, not executed.

## 1. Scope, authority and pins

### 1.1 NO EXECUTION authority

This document grants no authority to run anything. It contains no command that may be run as written. Every block is a **bounded placeholder template**: it has unresolved `<...>` values, has not been checked against AWS or Terraform, and must not be pasted into a shell. A later, separately authorized, exact procedure is required for each step, approved by the owner. Nothing here is Terraform, AWS, bootstrap, state, staging, commit or spend.

### 1.2 What this runbook is not

- It is not a Terraform root, schema, script or state infrastructure, and it creates none.
- It does not edit `README.md`. It corrects the README's backend permission wording by erratum (section 4.4).
- It does not change the pinned Ohio candidate or its snapshot.
- It does not close any account gate. A generic template cannot prove an account fact.

### 1.3 Source pins (observed by P12 on the day this draft was written)

| Item | Pin |
|---|---|
| Repository HEAD / branch | `e5dfa8458ea9fe54e6eecd14130eadbb9590390b` / `phase-12-terraform-local` |
| **Selected baseline (owner-selected, frozen)** | `/home/namkhanh/ScholarChain-p12-snapshots/ohio-acca14a74fb5/`, manifest `acca14a74fb53a60c606214cac829674cff48789be45ff272ff4d9f77d10aa6a` (19 members, all verify). Its `README.md` SHA-256 is `1a6af1538d74213f62d8fbaa53c24ce85b9f82b43352b53760727f0a248af4d8`; its backend section starts at README line 168 and its permissions line is line 183. |
| Baseline `versions.tf.json` | `e8c9abf3ba36bc92e0387b6d36a86afe750021e619d730e92b62137f0e518437` (identical bytes in the live working copy and in the east-1 parent) |
| Live working copy (a **distinct observation**, not the selected baseline) | `infra/emr-b2/ohio-candidate/`, manifest `1623e8e6ec94fee60b619c2aa9ca6728cc63953a96e400e66b28a4b762831ef2` (19 members, all verify). Comparing the two manifests shows that only `README.md` and `OHIO-SHAPE.md` differ from the baseline. Its `README.md` SHA-256 is `8314e3aa7086fdec19bcda5d21a4bd0bee1cd4fda55ae3d363c1d00db15f07ec`. |
| Accepted east-1 parent | `infra/emr-b2/*.tf.json` and review-2 snapshot; accepted manifest `702c9e05072d2ccfda792306f6f8f9fb6bd2c699007cfb375103398529cf672f` |
| Vector root | `infra/terraform/` (commit `e5dfa84`), untouched |
| Terraform / provider (declared) | `required_version = "~> 1.11.1"`, `hashicorp/aws = 6.44.0` |
| Backend (declared) | `backend "s3" { encrypt = true, use_lockfile = true }`, partial: no bucket, key or region |

### 1.4 Review state of the baseline and the live copy (not relabelled)

- **Selected baseline `acca14a7…`.** Its independent read-only review returned REQUEST_CHANGES for two Low documentation findings: (1) `README.md` line 9 pointed to checker results and pins that `OHIO-SHAPE.md` did not contain; (2) the README "Offline check" section still described 16 checks and 143 mutations, and "The author ran neither checker" was not scoped to BOOTSTRAP-02. Both findings **remain on the baseline**. This runbook does not relabel that review as APPROVE.
- **Live working copy `1623e8e6…`.** It is a distinct directory in which those two findings were corrected, and a later narrow read-only review of that copy returned APPROVE with two optional Low wording points (`README.md:7` and the `README.md:335` table row, both unscoped BOOTSTRAP-02 wording). That review is an **observation about the live copy**. It is not a selection of the live copy and does not change the baseline.
- **Gate.** Any later `terraform init` must run in a working copy whose manifest equals the selected baseline (`acca14a7…`) or equals a successor that the owner has explicitly selected by naming its manifest. If the owner wants the live copy `1623e8e6…`, the owner must select it explicitly. This runbook edits no candidate file, snapshot or manifest.
- Neither has been through `terraform fmt`, `init`, `validate` or `plan`.

### 1.5 Fact classes used in this runbook

- **Declared:** stated in the candidate source (read by P12).
- **Owner-observed, relayed:** reported to P12 by HQ as an owner read-only checkpoint (section 8). P12 did not observe it and has not re-checked it.
- **Documented:** stated in the HashiCorp 1.11.x pages and the AWS CLI reference pages read by P12 (section 4.5).
- **Assumed or missing:** everything else, including the account ID, the principal and trust, bucket name availability, the runtime behavior of `use_lockfile` in the exact Terraform patch version, and IAM evaluation.

## 2. Named roles

| Role | Held by | May do | May not do |
|---|---|---|---|
| Owner (approver, bootstrap and recovery authority) | the human owner | Approve each procedure, name the principal, approve recovery, approve any state purge | n/a |
| Procedure author and provider-lock reviewer | P12 (`infra-engineer`) | Write and revise this procedure; review the first generated `.terraform.lock.hcl` | Run Terraform or AWS; apply; approve its own work |
| Backend runner | a principal to be named by the owner (pending) | Run `terraform init`/`plan` in the Ohio root with routine state permissions | Administer the bucket; delete state; purge versions |
| Bucket bootstrapper | a principal to be named by the owner (pending) | Perform the one-time bucket creation and configuration in section 5, only under an approved exact procedure | Upload workload or evidence data; create any other resource |
| Terraform provisioner | to be named at a later gate | Apply the reviewed plan under a separate human gate | Anything outside the approved plan |
| Submit / terminate operator | P13 / operator under their own gates | Submit steps; terminate the cluster | Edit state; use backend permissions |
| Watchdog | the deployed watchdog, under its own gates | Observe and terminate by its own rules | Touch the backend |
| Recovery actor | the owner, or a person the owner designates for one named recovery | Perform one approved recovery (section 6) | Any recovery without prior approval of its exact scope |

Selection of the ARN and trust relationship is **pending**. This runbook does not edit the managed `AccountFullAccessRole` and proposes no credential in the repository, a variable file, a backend file or a prompt.

## 3. Selected design (design only, owner-approved as design)

| Item | Value | Status |
|---|---|---|
| State bucket | `scholarchain-tfstate-<confirmed-account-id>-us-east-2` | Name availability unverified; account ID not held by P12 |
| Bucket properties | private, SSE-S3, versioning enabled, outside the B2 evidence bucket and outside the vector infrastructure | Design |
| State key | `scholarchain/ohio-smoke/<confirmed-account-id>/us-east-2/emr-b2/terraform.tfstate` | Design; stable across attempts |
| Workspace | `default` only | Design |
| Lock | S3 lock object `<state key>.tflock` via `use_lockfile`; no DynamoDB table | Design |
| Encryption | SSE-S3; no new KMS key | Design |
| Backend region | `us-east-2`, bound to the previously confirmed account | Design; the binding is not verified by P12 |
| External backend config | `/home/namkhanh/.config/scholarchain/backends/emr-b2-ohio-smoke.s3.hcl`, outside the repository, holds no credentials | Design; file does not exist per P12's knowledge |
| Terraform working directory | a verified working copy whose manifest equals the selected baseline `acca14a7…` or an explicitly owner-selected successor (section 1.4) | Not the parent `infra/emr-b2/` and not the immutable snapshot directory itself |
| Fallbacks | no local-state fallback, no DynamoDB table, no new CMK | Design |

A bucket name that already exists, in any account, is a stop condition (section 5). No automatic suffix is added.

## 4. Permissions

### 4.1 Routine backend runner (least privilege, per the 1.11.x S3 backend page)

| Action | Resource | Condition / note |
|---|---|---|
| `s3:ListBucket` | `arn:aws:s3:::<state-bucket>` | Limited with an `s3:prefix` condition. `s3:prefix` is the **object-key prefix** of the list request (the state key path, for example `scholarchain/ohio-smoke/...`), not a bucket-qualified path. The documentation's own example condition value contains the bucket name, which does not match that meaning, so do not copy it. The exact value needs verification before use. |
| `s3:GetObject`, `s3:PutObject` | `arn:aws:s3:::<state-bucket>/<state key>` | Exact object only |
| `s3:GetObject`, `s3:PutObject`, `s3:DeleteObject` | `arn:aws:s3:::<state-bucket>/<state key>.tflock` | Exact lock object only. `DeleteObject` here is only for Terraform's own lock release. |

Not granted to the routine runner: `s3:DeleteObject` on the state object, `s3:DeleteObjectVersion` anywhere, `s3:GetObjectVersion`, `s3:ListBucketVersions`, any bucket-policy, versioning, lifecycle or encryption administration, any KMS permission, any non-default workspace path, and any access to B2 evidence or vector buckets. The 1.11.x page states that `s3:DeleteObject` is not required on the state file.

A later `terraform plan` can also write the lock object (it takes the state lock), so the `.tflock` permissions above apply to `plan` as well as to the apply step, and the versioning gate in section 5.6 applies to the first `plan` too.

### 4.2 Owner recovery permissions (separate principal or session, used only under an approved recovery)

| Action | Use |
|---|---|
| `s3:ListBucketVersions`, `s3:GetObjectVersion` | List and read prior state and lock versions as evidence |
| `s3:PutObject` on the state key | Restore one chosen version as a new current version, only with owner approval |
| `s3:GetBucketVersioning`, `s3:GetEncryptionConfiguration`, `s3:GetBucketPublicAccessBlock`, `s3:GetBucketLocation`, `s3:GetBucketPolicy` | Verification checks in section 5 |
| `s3:DeleteObjectVersion`, state purge | Not granted by this runbook; a purge needs separate named authority (section 7) |

### 4.3 What the create-only rules do not apply to

The create-only publication and binding rules used for the B2 evidence bucket (`If-None-Match`, `s3:ObjectCreationOperation`) must not be applied to the mutable state object. Terraform overwrites the state object on every successful run, and it acquires and releases the lock object itself. A create-only Deny on the state key would break normal operation. The only normal deletion is Terraform's release of its own `.tflock`.

### 4.4 Erratum to the README backend section (README is not edited)

README line 183 (the same line number in the baseline and in the live copy) says the operator needs "list, get, put and delete on the state key and on its `.tflock` object". Per the 1.11.x S3 backend page, delete is needed only on the `.tflock` object, not on the state object. The README overgrants delete on the state key. This erratum overrides that line for any procedure written from this runbook. A candidate change, if wanted, is a separate order that changes the pinned bytes.

### 4.5 Documentation read for this draft

P12 downloaded the pages on the day of writing, read them offline and extracted text. The HTML digests identify what was read and are not an authenticity proof. The AWS CLI pages are the "latest" reference and are not pinned to any installed CLI version.

| Page | HTML SHA-256 |
|---|---|
| `https://developer.hashicorp.com/terraform/language/v1.11.x/backend/s3` | `114c25f6e06706da0a8c5dac4e2cfa99685b0dfae6190f8a1c38d9cdd4d7b983` |
| `https://developer.hashicorp.com/terraform/language/v1.11.x/files/dependency-lock` | `25ed4155a8a69dc5f6ffef53a71ee33db0d9b2389a0e460e89d7c70108c0b64c` |
| `https://docs.aws.amazon.com/cli/latest/reference/s3api/head-bucket.html` | `bcbd7870f1f8c836c20d63a12ab7237943c9d02474d890a1351f8efb1f41814c` |
| `https://docs.aws.amazon.com/cli/latest/reference/s3api/create-bucket.html` | `5387f5a95340c4bf9c1b841de0fed50b090a482924b46093243f24c640388577` |
| `https://docs.aws.amazon.com/cli/latest/reference/s3api/put-public-access-block.html` | `1d24daf1ce866ee354d1ac4db4082ec7e4f2af16f4d123b31788791398895db0` |
| `https://docs.aws.amazon.com/cli/latest/reference/s3api/put-bucket-encryption.html` | `e9ad8f6187caa5a51bdf325b8ec36ef9d52a243cdb4dc5d54fc7bcfea969dfae` |
| `https://docs.aws.amazon.com/cli/latest/reference/s3api/put-bucket-versioning.html` | `7a0e96e0ae38e0389c806315b8d19ee0fce26d910ed12f803b0a55ebae75ea6a` |

Terraform statements relied on: `use_lockfile` enables S3 locking and defaults to false; the lock object is `<key>.tflock` with Get, Put and Delete required on it; Delete is not required on the state object; bucket versioning is "highly recommended" for state recovery; `encrypt` covers the state and lock files; DynamoDB locking is deprecated; `-backend-config` values are written into `.terraform/` and plan files, so no credentials belong there; the dependency lock file is created or updated by `terraform init`, `-upgrade` makes Terraform disregard existing selections, and the file is meant to be reviewed in version control. The exact `v1.11.1` GitHub documentation fetch failed earlier, so patch-level behavior of `use_lockfile` in 1.11.1 has **no runtime proof**.

AWS statements relied on:

- `head-bucket`: when the bucket does not exist or the caller lacks permission, the request returns a generic 400, 403 or 404 with no message body, so the exception cannot be determined beyond the code. An `--expected-bucket-owner` that does not match the actual owner fails with 403. A 200 means the bucket exists and the caller can access it, and the output contains `BucketRegion`.
- `create-bucket`: general purpose bucket names are in a global namespace and must be unique across all accounts and Regions in the partition; outside `us-east-1` a `LocationConstraint` names the Region; applications must handle a 307 redirect. The page does not list collision error codes, so none is assumed in this runbook.
- `put-public-access-block`, `put-bucket-encryption`, `put-bucket-versioning`: each accepts `--expected-bucket-owner`, and a mismatch fails with 403. `put-bucket-versioning` states that after enabling versioning you might see intermittent HTTP 404 NoSuchKey errors for objects created or updated after enabling, and recommends waiting 15 minutes before issuing write operations (PUT or DELETE). That is AWS guidance on this API, not a course rule and not a runtime guarantee.

## 5. Ordered bootstrap procedure (to be separately authorized; never executed from here)

The bucket is created and configured once, before any `terraform init`, by the bootstrapper under an exact approved procedure. This section lists intended operations only. Every block is an inert placeholder template.

### 5.1 Preconditions (all must hold; any failure stops the procedure)

1. The owner has named the bootstrapper principal and its trust, and the exact procedure has been approved for this one bootstrap.
2. The caller account equals the previously confirmed account, checked by the identity query below. A mismatch stops everything.
3. The target Region is `us-east-2`.
4. The bucket name is built from the confirmed account ID, with no suffix.
5. A separate approval names the single `CreateBucket` attempt in 5.2.3 for this exact account, name and Region.
6. No Terraform, no AWS write other than the steps below, no workload or evidence upload, no cluster, NAT, EIP or IAM attachment.

### 5.2 Steps (placeholder templates, not copy-paste live commands)

```text
# 5.2.1  Identity: record the caller's account and ARN; compare with the confirmed account.
aws sts get-caller-identity --region us-east-2

# 5.2.2  Informational probe only. Its result never establishes availability, ownership or adoption (5.3).
aws s3api head-bucket --bucket <state-bucket> --expected-bucket-owner <confirmed-account-id> --region us-east-2

# 5.2.3  Atomic creation: one attempt, separately approved. It must succeed unambiguously.
aws s3api create-bucket --bucket <state-bucket> --region us-east-2 \
  --create-bucket-configuration LocationConstraint=us-east-2

# 5.2.4  After a successful create and BEFORE any configuration write: verify owner and Region.
aws s3api head-bucket --bucket <state-bucket> --expected-bucket-owner <confirmed-account-id> --region us-east-2
#        Expect 200 with BucketRegion us-east-2. Anything else stops the procedure.

# 5.2.5  Configure, each call bound to the Region and the owner.
aws s3api put-public-access-block --bucket <state-bucket> --region us-east-2 \
  --expected-bucket-owner <confirmed-account-id> --public-access-block-configuration <all four true>
aws s3api put-bucket-encryption   --bucket <state-bucket> --region us-east-2 \
  --expected-bucket-owner <confirmed-account-id> --server-side-encryption-configuration <AES256>
aws s3api put-bucket-versioning   --bucket <state-bucket> --region us-east-2 \
  --expected-bucket-owner <confirmed-account-id> --versioning-configuration Status=Enabled

# 5.2.6  Record the UTC time of the first successful versioning-enable response (see 5.6).
```

The parameter spellings come from the AWS CLI reference pages named in section 4.5. They were read, not executed, and the CLI version that will run them is not known.

### 5.3 Handling of results (stop on ambiguity)

A `head-bucket` 400, 403 or 404 carries no message body, so it cannot distinguish "does not exist" from "no permission" or from another account's bucket. The probe therefore cannot establish availability or adoption.

| Observation | Action |
|---|---|
| Probe 404, 400, 403, a redirect, a timeout, or any answer other than 200 | Informational only. It neither shows the name is free nor authorizes creation. Creation happens only through the separately approved 5.2.3. A 403 or redirect is a reason to stop and return to the owner. |
| Probe 200 for the confirmed account | Do not adopt. Stop and return to the owner. |
| `CreateBucket` succeeds unambiguously | Continue to 5.2.4. |
| `CreateBucket` returns any error (including a name collision, "already owned", access denied or a redirect), times out, or gives an uncertain result | Stop. No retry, no name change, no suffix, no adoption, no other Region. Preserve the full output and return to the owner. |
| 5.2.4 returns anything other than 200 with `BucketRegion` `us-east-2` for the confirmed owner | Stop. Make no configuration write. Return to the owner. |

### 5.4 Verification checks after configuration (read-only; all must pass)

- The bucket is in `us-east-2` and its owner is the confirmed account.
- All four public-access blocks are on.
- Default encryption is SSE-S3 (AES256), with no KMS key.
- Versioning status is `Enabled`, and the first successful enable time is recorded.
- The bucket policy contains no public grant, no `Principal: "*"` allow, and no allow beyond what the owner approved.
- The bucket is empty or contains only what the owner expects. No B2 evidence or workload data is present.

### 5.5 Durable receipts

For each step record: the time (UTC), the caller account and ARN, the exact commands as run, the raw responses, the verification results, and a SHA-256 of the receipt file. Receipts contain no secrets. They are stored privately by the owner, outside the repository and outside any evidence bucket, and are treated as sensitive infrastructure records. P12 never sees the unredacted bucket policy unless the owner shares it.

### 5.6 Versioning wait gate (for the later, separately authorized procedure)

The AWS `put-bucket-versioning` page recommends waiting 15 minutes after enabling versioning before issuing write operations (PUT or DELETE) on objects in the bucket, because intermittent 404 NoSuchKey errors can occur. In the later procedure:

1. Record the UTC time of the first successful versioning-enable response (5.2.6).
2. Do not issue the first backend object PUT or DELETE until at least 15 minutes after that time. This covers the state write, the first `.tflock` write or delete from `init`, `plan` or the apply step, and any owner recovery write.
3. A failed or uncertain enable call does not start the clock.

This is AWS guidance, not a course rule and not a runtime guarantee. No wait and no call is made now.

### 5.7 Stop conditions

Stop and return to the owner on: an account mismatch, any outcome in 5.3 that says stop, any verification failure, an unexpected object in the bucket, an error whose cause is not clear, or any difference between the approved procedure and what is about to run.

## 6. First-init handoff and recovery

### 6.1 First `terraform init` (a separate approval, not part of bootstrap)

1. Run only in a verified working copy whose manifest equals the selected baseline `acca14a7…`, or an explicitly owner-selected successor (section 1.4). Not in the parent `infra/emr-b2/`, and not in the snapshot directory itself.
2. Do not start before the 15-minute versioning gate in 5.6 has passed. The first `plan` and the first apply step are covered by the same gate, because each can write the lock object.
3. Backend config comes only from the external file named in section 3, with `-input=false` so a missing value fails.
4. Terraform and provider versions must equal the pins in section 1.3. No `init -upgrade`. No automatic `-migrate-state` or `-reconfigure`.
5. The backend account gate and the provider account gate are **independent**. Each must be confirmed separately against the confirmed account. A successful backend connection proves nothing about the provider's account.
6. `.terraform.lock.hcl` belongs to the actual Ohio root. It is generated by the first approved `init`. P12 reviews it (provider source, version, `h1:` and `zh:` hash lines, no unexpected provider). It stays **unstaged and uncommitted** until a separate order. This differs from the documentation's recommendation to commit it, which applies after review. It is not the S3 `.tflock` object, and it protects nothing about state.

### 6.2 Abandoned lock or interrupted writer

**Lock lifecycle.** The current `.tflock` object exists only while an operation is active. Its holder releases it normally when the operation ends. A `.tflock` found when no authorized operation is active is not a normal state: it is an **abandoned-lock incident**. It is preserved, not deleted, pending an authorized recovery. Its presence is not proof that a writer is dead, its absence is not proof that no cluster exists, and the lock does not cover steps or resources created outside Terraform.

Forbidden without an approved recovery: `terraform force-unlock`, `state rm`, `state push`, `-migrate-state`, `-reconfigure`, blind retry, deleting the `.tflock` object by hand, restoring an old state version and then applying.

Recovery sequence (every step needs the owner's approval for its exact scope before any mutation):

1. **Prove no live writer.** Confirm with the runners and operators that no Terraform process and no authorized operation is active. If ownership is uncertain or a writer may be active, abort and keep the checkpoint.
2. **Preserve evidence, read-only.** Copy the current `.tflock` object (it records who holds it), the current state object, and the list of state versions, to private storage outside the repository. Record each object's version ID and SHA-256.
3. **Compare lineage and serial.** From the preserved states, compare `lineage` and `serial` of the current and previous versions. A lineage mismatch or a serial that moves backwards is a stop.
4. **Compare with reality.** Compare the state's resource inventory with the actual resources, using read-only inspection (the proposed read-only exporter, if approved, or owner console review). Include resources and steps created outside Terraform.
5. **Owner approves the exact recovery** (for example, release one named lock, or restore one named prior version), with the account, bucket, key, version IDs and the expected result written down.
6. **Execute only that.** Never restore an old state and then apply blindly. After the recovery, run a read-only `plan` first and review it with the owner.
7. **Record** a private receipt as in 5.5.

## 7. Retention and decommission

- **State records.** The current state object and its historical (noncurrent) versions remain while any resource of the root exists, and for a proposed 30 days after the final verified retirement. This is a proposal, not a decision.
- **Lock.** The `.tflock` object is not a retained record. It exists only while an operation is active and is released by its holder (section 6.2). Private copies of a lock found during an abandoned-lock incident are retained as evidence, separately from the state records, under the same privacy rule.
- **Deletion limits.** The routine runner has no `s3:DeleteObject` on the state object and no `s3:DeleteObjectVersion` anywhere (section 4.1). Purging state or its versions needs separate named authority.
- State may contain sensitive infrastructure values. Treat the bucket and receipts as private. Do not send state or lock contents to logs, prompts, reports or the repository.
- The O1 raw-data ceiling (AWS 7 days, local 30 days) is separate from backend retention and starts at attempt start, not at this approval.
- Deleting data, purging versions, emptying or deleting the state bucket needs separate named authority with a scope and retained evidence. This runbook grants none.
- Candidate partition (declared, no plan run): the 13-entry teardown allowlist, against 19 retained and 31 retained-support declared entries (63 declared in total; the NAT and EIP are per-attempt teardown). Retained S3 versions, logs, alarms and this backend can keep costing after teardown.
- The watchdog's 55-minute and 60-minute timing is an objective, not a billing cap. Reclamation must be proved before disarming the watchdog.

## 8. Owner-observed facts, relayed to P12 via HQ (not verified by P12; no recheck)

Owner read-only account checkpoint, 2026-11-21 23:57:41Z:

- EMR 7.14.0 with Spark 3.5.8 and Hadoop 3.4.2.
- `m5.xlarge` (4 vCPU, 16 GB) supported and offered in both Ohio AZs.
- vCPU quota 16 (previously confirmed; the candidate uses 12 vCPU).
- Elastic IP quota 5 with 0 allocated; NAT gateway quota 5 per AZ and 0 regional count.
- Budget monthly USD 0 and credit USD 100 do not prove cumulative headroom. The budget email, the external-provider ledger and an all-in estimate are pending.
- P15's conditional EMR and network estimates, which exclude any new quote: normal about USD 0.9891 to 0.9917, abort 1.4145 to 1.4177, late 2.1756 to 2.1809, with miscellaneous items included. These rest on unverified rates. The late figure is not an allowed duration.

None of this establishes the state bucket's name availability, the owner's IAM, or the principal.

## 9. Unresolved inputs before any separately authorized bootstrap or first init

| # | Input | Owner |
|---|---|---|
| 1 | Confirmed account ID (not held by P12), and the privately held binding to the Region | Owner |
| 2 | State bucket name availability and ownership, established only by the single approved `CreateBucket` attempt (never by `head-bucket`), no suffix | Owner, under an approved procedure |
| 3 | Bootstrapper and backend-runner principals, ARNs and trust (the managed `AccountFullAccessRole` is not edited) | Owner |
| 4 | Narrowed policy documents for 4.1 and 4.2, reviewed (including the correct `s3:prefix` object-key condition) | P12 proposes; `code-reviewer` reviews; owner approves |
| 5 | This recovery procedure reviewed and approved, including who may run it | Owner |
| 6 | Bounded execution order and cost for bootstrap and first init | Owner |
| 7 | Existence and content of the external backend config file | Owner |
| 8 | Verification that Terraform 1.11.1 honors `use_lockfile` as documented, and the S3 conditional-write behavior it depends on | Later `init` gate; unverified |
| 9 | Provider-lock review of the first `.terraform.lock.hcl` | P12 after the init approval |
| 10 | J09, J11 and source-use staging gate | Separate; not closed by this runbook |
| 11 | Budget email verification, external-provider ledger, cumulative headroom | Owner |
| 12 | Candidate items F4 (receipt readback permission) and F5 (the root tag reaching the cluster) | Open in the candidate |
| 13 | Owner selection of the baseline (`acca14a7…`) or an explicit successor for the first init (section 1.4) | Owner |
| 14 | The recorded versioning-enable time and the 15-minute gate before the first backend object write or delete (sections 5.2.6 and 5.6) | Owner, later procedure |

No claim here closes an account gate.

## 10. Limits of this draft

- Written from source reading and public documentation only. No Terraform, AWS or SDK call, no bootstrap, no execution of any template, no producer, build or test.
- The AWS CLI reference pages in section 4.5 were read, not run, and are not pinned to an installed CLI version. IAM evaluation of the table in section 4 was not verified.
- The README is not changed. The candidate, snapshot, east-1 parent and vector root are not changed.
- A static self-check of this file (links, pins, forbidden-secret patterns) is reported separately in the handoff.
