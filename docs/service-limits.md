# Service limits and evidence boundaries

Local release candidate; deployment and fresh-clone verification pending. This section reuses the [data-lineage candidate](data-lineage.md) and retained local Degree evidence. It is not a deployed SLA or a claim of durability.

## Request deadline and release

The approved Degree contract uses one 15,000 ms budget from service receipt/admission through executor queueing, P9, finalize and final release. The service must check the original deadline immediately before releasing an answer. TCP/dispatcher work before admission is not measured by this budget; caller-observed latency cannot be inferred from 15 seconds.

An answer hash covers the canonical answer bytes required by D13. A hash of the whole HTTP response is separate and cannot replace answerHash. Same-key replay must return stored eligible bytes without re-running P9, subject to the existing release checks.

## Observed local evidence

Degree C1d is owner-accepted locally: P7 `docs/agent-runs/phase-07/phase-7c/d13-codec-01/61-degree-local-c1d-owner-acceptance.md`, SHA `58c3424fd6b41ba99a06d801a36d42e071e79f50d2c279e1d8a2a59fc2ec86cb`. Accepted overlay manifest `a1d2d08667c85367d790bbc75f3b59a5beb466bcd33ef14d22f9f78a5657f22c` identifies 140 paths. Retained focused tests passed 17/17 and services 315/315. P10 `docs/agent-runs/phase-10/degree-local-01/006-m1-m2-real-authority-result-and-review.md` SHA `4aacd8776bd240f5f6d5e48ba40dcbea900e31660121cd6f52dac11b4ff96c26` and P7 record 60 SHA `a4acbbf8de8aee0d1c09a8bbb140714df252e6083bff3227dd230c19f8f780a7` record the reviewed successor.

M-1 withholds tampered bytes. M-2 prevents release from a retired handle; a second attempt can succeed on a new handle with the bounded retry behavior. ReferenceMismatch retains zero retry. M-2 uses a fixed fake clock and an in-process registry; it does not demonstrate elapsed-time behavior, process restart, durable recovery or distributed consistency. C1c composition review and separate C1d test-file review remain distinct. Official B01/B2 is not established by this evidence.

## Recovery decisions: approved design, not implementation evidence

| Situation | Approved response / constraint | Unresolved proof |
|---|---|---|
| Indeterminate prior outcome | 503 RECOVERY_INDETERMINATE, retryable=false, withhold answer; no new execution | Durable authority and observed recovery |
| Persisted success expires before a fresh send | 504 WORKFLOW_TIMEOUT for that delivery; preserve exact success | Real clock/restart and final-send observation |
| Oversized response | 502 RESPONSE_ENVELOPE_TOO_LARGE, retryable=false; no truncation or overwrite of prior final | Numeric cap and enforced envelope coverage |
| Retention expiry or absence | Does not authorize re-execution or key reuse | Durable retention policy and storage behavior |

Source: owner-approved P10 O1-O4 proposal `hq-coordination/P10-degree-recovery-owner-options.md`, SHA `becd0a9fa2af98bf2019588825275017fa0e9c9991fe79f0613bdbe27b24eade`, as relayed by HQ. These design decisions do not select a backend or authorize cloud execution.

## Capacity and storage limits

P10 record `008-stored-outcome-envelope-bounds.md`, SHA `c6d1c6cb8ab8c4037d958f090254cf0e52edd8731569b264ad642fa8a5e8f73e`, distinguishes bounded wire responses from an in-memory captured RuntimeResult/authority retained until TTL. No aggregate replay-storage byte cap or numeric durable-storage envelope bound has been established. TTL alone is not a memory-cap proof.

P6's A01 consult similarly distinguishes diagnostic and metadata collection from collection of whole datasets. R4 limits returned diagnostic keys per reason using maxListed, but lacks an established fixed operational CLI ceiling. CollabOutputs collects one FileDigest per target file; ResolutionReader collects FileResult metadata per listed file. Partition/parallelism settings do not cap file cardinality. These are operating-bound gaps, not a demonstrated out-of-memory failure or proof that all records are collected.

## Evidence needed for the first deployed request

| Receipt boundary | Required observation | Owner |
|---|---|---|
| Target and composition | Image digest, entrypoint, caller/service identities, endpoint, network/role/auth/TLS references and common release/run/window pins | P13/P12/P10 |
| Request and admission | Request/trace reference, caller elapsed/timeout, wall and monotonic admission timestamps, queue wait and original deadline | P10/P12 |
| Authority and attempts | Concrete authority configuration, binding/manifest, handle/attempt count, outcomes and separate mismatch observation | P7/P9/P10 |
| Finalize and release | Canonical answer bytes/digest, authority receipt, final deadline check and caller-received bytes; replay provenance if tested | P7/P9/P10 |
| Operations | Approved resource lifecycle, readiness/clock evidence, logs and verified teardown/liabilities | P12/P13/P14/P15 |

P14's R0-R4 map is the source of this receipt sequence. Source/design, synthetic integration and AWS observations must remain separate. The 15-second contract does not establish endpoint uptime, throughput, availability, cost or a complete deployed pipeline.

Known missing release inputs: selected service composition/entrypoint, real bindings and clients, numeric storage/envelope limits, durable retention/recovery, pre-admission timing disposition and live request/teardown receipts. Subsequent local implementation must be cited by its own pins and observed results rather than silently extending C1d acceptance.

All runtime claims above are retained HQ/producer-attributed evidence. This documentation task performed no service invocation, test, deployment or protected-data read.

## Portable candidate scope

Historical hashes identify source artifacts, not this relocated successor. External evidence locators are provenance references, not bundled runnable inputs. See [candidate provenance](candidate-provenance.md) for current reporting deltas and pending release verification.
