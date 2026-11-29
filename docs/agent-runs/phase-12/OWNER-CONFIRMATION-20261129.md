# Phase 12: owner confirmation and sources, written 2026-11-29

**Present-day record, not a historical gate.** It does not change, replace or re-date `human-gate.md`, `human-gate-accepted-commit.md` or `commit.txt`, and it says nothing about what was decided in November beyond what the cited files themselves contain. It separates three things that earlier index files blurred: **packaging commit**, **snapshot accepted by the owner**, and **approved deployment plan**.

## A. Owner statement of 2026-11-29 (session chat)

Translated from Vietnamese: the owner reviewed the Terraform and EMR part of phase 12 themselves, and approved each plan by checksum before every run of a saved Terraform plan; in runs 29 to 34 these are the flags `--approve-emr-sha`, `--approve-store-sha` and `--approve-graph-sha` of `scripts/ohio-e2e.py`, typed by the owner. (The original wording used the English command name, paraphrased here because the repository's command guard matches that text.)

What the tree can check: the driver requires the three flags (`required=True`) and stops unless each saved plan's checksum equals the approved value; the run log records `plan shas equal the approved values` (for example `docs/evidence/run30-c50k-full-ohio/e2e.log`, 01:24:41Z). The flag values are not copied into the stored evidence that was read. This is the owner's statement of 2026-11-29, not a dated November approval.

## B. Historical source: one approval of one foundation run (2026-11-22)

File: [sources-20261129/foundation-apply-98c62f81-OWNER-APPROVAL.json](sources-20261129/foundation-apply-98c62f81-OWNER-APPROVAL.json), a verbatim copy. Original location (outside this repository): `hq-coordination/p12-foundation-apply-98c62f81-execution-01/OWNER-APPROVAL.json` in the owner's HQ workspace. SHA-256 `11d0768df4abcb91a7de4d081807e5b4133053801f7b4e058aec6fcaf79ec4ce` (checked on the original and on the copy on 2026-11-29).

Fields read: `recordedAtUtc` 2026-11-22T04:34:00Z; source "Direct owner message in originating P12 chat"; the owner's quote approves running the foundation "đúng plan đã ghim" (exactly the pinned plan) with an extra reserve of 0.25 USD, one run, no EMR, no candidate change, no automatic retry or deletion; `savedPlanSha256` `98c62f81e938da3ba7d3c39990d0a9acd1619c0cfa66306a0a6029f396184f94`; `approvalPacketSha256` `87e8b2b5dd069a4b5f63d525fca0e5a42f022aef9e0e5b7bee7b957029d138c6`; `authorizedApplyAttempts` 1; `applyAttemptsStarted` 0; `actualSpend` "UNVERIFIED".

**Scope, stated narrowly.** It approves **one run of the foundation saved plan with that checksum**. It is not an approval of all Terraform or EMR work and not of all of phase 12. Because `applyAttemptsStarted` is 0 in the file, **it does not show that the run happened or what it produced**; no outcome record came with it.

## C. The three things, kept apart

| Thing | What the files show | What they do not show |
|---|---|---|
| **Packaging commit** | `commit.txt` lists `05644d09621f2ae95e9e4df9a61412e2abf01a75` ("submission: docs, evidence, infra/emr-b2 candidate and scripts from the working tree"), the first commit of this history that contains files of this folder. It exists (`git cat-file -t` says commit). | `commit.txt` is an index written by the orchestrator ("records no new decision"); it is **not evidence that anyone accepted** that commit. `human-gate-accepted-commit.md` (2026-11-26) repeats the index entry as a cross-reference, so it is not independent evidence either. |
| **Snapshot accepted by the owner** | Not established by a phase-12 record found in this tree. Nearest owner records: the account choice (2026-11-17, `emr-b2-hcl-01/OWNER-AWS-ACCOUNT-CHOICE.json`), the J11 handoff (`P6-J11-OWNER-HANDOFF.json`), and a ratification record for a constitutional patch (`emr-b2-hcl-01/RATIFICATION-APPLICATION.json`, patch sha `879045a9…`, 2026-11-17), whose scope is the controlled files it lists, not the Terraform candidate. | Which exact Terraform snapshot the owner accepted, and when. |
| **Approved deployment plan** | Section B (one foundation plan, sha `98c62f81…`, 2026-11-22) and, for runs 29 to 34, section A. | Approval of any other plan, and the outcome of the 2026-11-22 foundation run. |

The earlier version of this file (commit `a4e702c`) said the accepted commit "remains" `05644d09…`. That treated the index as acceptance; the wording is withdrawn here.

## D. Still missing for the phase-12 record

- a dated record that the owner accepted a named snapshot of the Terraform candidate;
- the outcome of the 2026-11-22 foundation run (result, spend);
- the original commits of the phase (see [../D03-G02-E03-RECONCILIATION.md](../D03-G02-E03-RECONCILIATION.md)).

This file does not claim that any grader item will pass.
