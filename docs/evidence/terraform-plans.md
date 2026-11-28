# Terraform plan evidence (summaries only)

Plan transcripts of the EMR demo root (`infra/emr-b2/demo-h2s`, earlier `demo-single` and `demo-nonat`) were saved outside the repository under
`/home/namkhanh/work/demo-plan-*.txt` and are not committed because they carry resource identifiers of the owner's account. This file records what each plan
said, read on 2026-11-28, with the SHA-256 of each transcript so a reviewer who is given the transcripts can check them. Every infrastructure change used a
**saved plan whose sha256 the owner approved** (the driver checks it twice), and every teardown used a saved destroy plan.

| Transcript | Plan summary line | SHA-256 of the transcript |
|---|---|---|
| `demo-plan-20261127-02.txt` | Plan: 10 to add, 0 to change, 0 to destroy. | `1d88dae84b6bda6d417896c65ce517db29618485c84c28c98006fb29cbec94dc` |
| `demo-plan-20261127-03.txt` | Plan: 10 to add, 0 to change, 0 to destroy. | `f3edbb055b5a11d8e299ccc6ffa06670179c4fc697426f32f48dc0104f3af031` |
| `demo-plan-20261127-04.txt` | Plan: 10 to add, 0 to change, 0 to destroy. | `ea327cbbc1c1ec359dbb1d5584007fd993cc89757ab2607d132c170e61442b83` |
| `demo-plan-20261127-04b.txt` | Plan: 10 to add, 0 to change, 0 to destroy. | `aa7616f6b9cca4e2ebfbb22202a7f682d854d9bb34f36d437b109d873bd7a11e` |
| `demo-plan-20261127-06.txt` | Plan: 10 to add, 0 to change, 0 to destroy. | `3ec824c217789a241ec5aeb14c208ae61434b4a0edb8a88a5faccb9dbdb6b851` |
| `demo-plan-20261127.txt` | Plan: 10 to add, 0 to change, 0 to destroy. | `ea3058f0fc2b2bf7e2bb7ec4a2a587d0abeee843bbd2367cbe3b673c00c2bb37` |

Other roots used by the full run, planned in the same way before each run (run 25 preparation, 2026-11-28): the store root `Plan: 4 to add, 0 to change, 0 to destroy`
(a DynamoDB table and S3 Vectors bucket and indexes), the graph root `Plan: 1 to add, 0 to change, 0 to destroy` (one Neptune Analytics graph, always removed after the
queries), and the embed root, which the driver creates and accepts only if it is exactly two `aws_s3vectors_index` creations. The EMR plan: `Plan: 10 to add, 0 to change, 0 to destroy`.

What this does **not** cover: `infra/terraform` (foundation) and `infra/terraform/runtime` (DynamoDB, SQS, ECR, ECS, Neptune cluster, alarms, budget) have no provider-backed
plan and no security scan; they are authored and statically reviewed only (`infra/terraform/STATIC-REVIEW.md`, `infra/terraform/runtime/README.md`). `terraform fmt` and
`terraform validate` were run on the demo root after each change (the validate result is recorded in the run notes, not in a committed log).
