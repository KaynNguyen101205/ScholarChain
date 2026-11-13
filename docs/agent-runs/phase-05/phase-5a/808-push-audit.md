# Record 808: pre-push audit of the outgoing history (human order 805 item 4; orchestrator tool under SD-14)

## Tools (in pool/, never staged)

| File | SHA-256 |
|---|---|
| `push_audit.py` | `6e1283eef731120be411cd7f58cf85862b42f96b83dfaaaca8b2555a766bd03b` |
| `push_audit_controls.py` | `ebe9581ab4e55f3d1dfab1886d00237461e1c74084cb3b03c5e516a376e87448` |

## Scope

- Every commit in `origin/main..HEAD`.
- Every blob any of those commits adds or modifies: all versions, not only the tip. Contents are read with `git cat-file`, unfiltered, and file names are checked too.
- Every commit message.
- Protected values: the 716 values of L3 (200 candidate IDs, 242 mention IDs, 237 work IDs, 64 DBLP keys, 173 OpenAlex work IDs).

## Categories

Blocking:
- **RETURN_FILE_NAME**: a return-file name, or a path under the gold, private or inputs roots.
- **RETURN_FILE_CONTENT**: the return header followed by a candidate-ID data row.
- **PER_PAIR_LABEL**: a CSV `id,LABEL` row; a protected ID within 200 bytes of a label token; or a JSON `label` member near a protected ID.
- **PER_PAIR_NOTE**: a protected ID within 300 bytes of an evidence-note member, a `"note"` member or `id_conflict`.
- **CREDENTIAL**: AWS access-key IDs and secret assignments, private-key blocks, GitHub, LLM-API and Slack tokens, generic secret assignments with non-placeholder values, and tracked environment files other than `*.example`.
- **REVIEW_COUNT_FINAL**: a final-claim document (README, `docs/**` outside `docs/agent-runs/**`, `reports/**`) stating a reviewed or labeled count other than 200, 176, 24, 44, 132, 5 or 19.

Informational:
- **RETURN_HEADER_MENTION**: a format description.
- **REVIEW_COUNT_HISTORICAL**: a review count in a progress record under `docs/agent-runs/**`.
- **PROTECTED_ID_SYSTEM**: a protected value with no label or note nearby.

## Run 1, on HEAD `37eb4e5`

**Decision: CLEAR.** 24 commits, 1,415 blobs (1,428 path versions) and every commit message. 0 findings in every blocking category, and 0 in commit messages. The output is `pool/push-audit-r1.json`: paths by category, no values.

| Informational category | Count | Note |
|---|---|---|
| PROTECTED_ID_SYSTEM | 3 paths | system data |
| RETURN_HEADER_MENTION | 9 | policy and record text describing the format |
| REVIEW_COUNT_HISTORICAL | 25 | progress records, e.g. "24 reviewed plus 176 under review" at that time; these are historical snapshots, not final claims |

## Controls (synthetic repository under pool/)

Every category fires on its planted path, and the planted commit message is caught. The negatives do not fire: a placeholder password, and a clean "200 … 176 … 24" statement. No unexpected path fires. The decision is BLOCK_PUSH, exit 4. Output: `pool/push-audit-controls-1.out.json`.

## Limits

- Free-text evidence notes copied without a protected ID nearby cannot be matched without opening the return files, which this order forbids. The proximity checks and the return-header check are the mitigation.
- Number words ("two hundred") are not parsed.

## Next

- code-reviewer reviews the tool and the controls (order 811).
- The audit is rerun on the final HEAD of this order, before any future push.
