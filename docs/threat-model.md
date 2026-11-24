# Defensive threat model

Local documentation candidate, based on retained source reviews, contracts and scoped tests. This is not a new security audit, penetration test or certification of a deployed release. Read with [architecture](architecture.md), [lineage](data-lineage.md) and [service limits](service-limits.md).

## Assets and trust boundaries

Protect scholarly-record integrity, producer/consumer provenance, canonical answer bytes, request deadlines, private evaluation material, credentials and the gross resource budget. Source metadata and retrieved records are inputs, not administrative authority. A digest establishes byte identity only when the expected digest and its binding are trusted. A review or owner decision covers only its named revision and scope.

Boundaries are: external data to parsers; producer artifacts to receiving profiles; storage references to record retrieval; answer material to final release; agent/tool permissions to local files; and local operational intent to cloud control. P16/private ER rows and gold remain outside this documentation and demo boundary.

## Threats, retained defenses and residual risk

| Threat | Retained defensive evidence | Residual risk / next owner |
|---|---|---|
| Mixed producer runs, windows or policy versions | Receiving-profile design binds producer/job/schema/policy and run identity; P6 records 277/278 establish scoped historical correspondence and published part lists. See lineage for exact pins. | Complete real upstream binding and registration still needed; correspondence is not match quality. P5/P6. |
| Tampered or substituted answer material | Degree C1d M-1 withholds tampered bytes; D13 canonical answer hash is separate from HTTP-response hashing. P7 acceptance record 61 SHA `58c3424fd6b41ba99a06d801a36d42e071e79f50d2c279e1d8a2a59fc2ec86cb`. | Local in-process evidence only; deployed transport, trusted pins and durable authority remain unverified. P7/P9/P10. |
| Stale authority, duplicate execution or late release | C1d retires old handles and preserves bounded retry rules; ReferenceMismatch has zero retry. Original 15,000 ms deadline applies to final release. | Fixed-clock M-2 does not establish real elapsed-time or restart behavior. Recovery rules are design-only until implemented and observed. P10/P14. |
| Malformed or unsafe retrieval references | P8 record 017 corrects no-fetch attribution to API construction and static scanning; SHA `4268961f79621961c176996b569cb09c53c2ebec6ab36fb078f9bf064a5e25de`. | Ambient I/O was not runtime-detected. Do not claim a filesystem sandbox from a static scan. P7/P8/P9. |
| Resource exhaustion through large inventories or retained outcomes | R4 diagnostic listing limits and metadata-only collection are documented; P10 record 008 distinguishes wire limits from retained in-memory state, SHA `c6d1c6cb8ab8c4037d958f090254cf0e52edd8731569b264ad642fa8a5e8f73e`. | No established aggregate replay-storage bound; file-count/byte bounds require release-specific enforcement. TTL and partition counts alone are insufficient. P6/P10. |
| Destructive operator/agent commands | P1's G source crosswalk identifies generic AWS destructive-action matching, explicit Neptune/S3 Vectors settings denies and intended fixture cases. Guard pin `fecba950315751d079027dc70b7271aa633dd21c35d3d1a82703ba53a94f9ebb`. | Static command-text controls do not comprehensively detect SDK calls, hidden scripts, encoded commands or direct HTTP. G's formal R03 FAIL remains unchanged. P1. |
| Credential or evaluation-data disclosure | Keep secrets and private rows outside permitted inputs; use scoped ownership and redacted aggregate reporting. Existing exact K01 hits remain UNKNOWN where no disposition exists. | No selected-release secret/history audit is supplied here. Never expose matched values or test credential validity to resolve a report. Authorized audit owners/HQ. |
| Incorrect trust in emulator or readiness evidence | Emulator conflict/readback tests and offline ACK checks have explicit scope. ACK freeze-2 record 010 SHA `0e53735d295418164da33ced80631ff9703b4d67e3c92162196081a8c4aa471a`. | Emulator TLS verification/authentication were disabled; IAM and real AWS semantics were not tested. Caller-supplied ACK time needs independent clock evidence. P12/P13/P14. |

## Defensive operating rules

Fail closed on unknown required shared authority, mismatched bindings or failed integrity checks; never replace missing real inputs with fixture data silently. Keep expected hashes in a trusted approval/composition record, not merely beside attacker-controlled payloads. Preserve original failed receipts and stop on unexplained pin changes. Unknown remote submission must not trigger automatic resubmission.

Release documentation must contain no benchmark answers, private pair IDs, labels, neighbor lists or credential values. Aggregate evaluation results must identify cohort, denominator and protocol. Public repository access requires a separately reviewed distribution boundary; a local acceptance is not publication authority.

## Verification limits

No new attack was executed. Existing local negative controls demonstrate only their stated inputs and compositions. Missing evidence includes deployed auth/TLS/IAM, real network isolation, durable recovery, quantitative resource limits and final-release audit. The linked [runbook](runbook.md) lists evidence to retain on a separately authorized run; it does not authorize one.

## Portable candidate scope

Historical hashes identify source artifacts, not this relocated successor. External evidence locators are provenance references, not bundled runnable inputs. See [candidate provenance](candidate-provenance.md) for current reporting deltas and pending release verification.
