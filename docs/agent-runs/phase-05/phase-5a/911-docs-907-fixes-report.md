# Record 911: documentation-engineer 5A-DOC-876-B (order 910), COMPLETE: review 907 findings D-1, D-2 and C-3 fixed

Stored by the orchestrator, which verified the three hashes. No sbt run and no commit.

| File | SHA-256 after | Changed lines |
|---|---|---|
| `docs/phase-05-entity-resolution-D07.md` | `301fa77144187db76ff595eeb96decef38a0881b11c9df106ff942ce6b5bdbd9` | 577, 581, 586, 590, 595–601 |
| `docs/phase-05-threat-model.md` | `e5d3072ae74f348a5d0394fdb37683c504e08e2b06e0ac9860513f9494c31880` | 167, 210, 229 |
| `reports/final-report.md` | `7a2e616ee3d847d15af93037435535fb89ab427eabeb9f5714b320516f9b3101` | 186 |

## What changed

**C-3.** The verify command now uses the fixed base `234cc8c…`. The text also states that the tool writes tree objects but no ref.

**D-1.** The sentence "only the private input rebuilds the original bytes" is removed. The pending item now states what is true:

- The redaction removes the explicit list of pool-01 pairs, but it does not conceal pool-01 membership.
- The values are already public, without the label.
- The derivation rule and the tracked samples re-derive the pairs without the key.
- The published SHA-256 and blob ID confirm a reconstruction.
- Whether to publish on that basis is an open human decision (record 909).

**D-2.** Final report §8.8 now carries the same open item.

## Checks

- Link check: 0 broken links on disk. The linked records and the `sanitization/` directory are committed together with these documents.
- Word rule: respected.
- Unchanged: the attribution sentences, the 176/24 counts, the published report and every record.

## Owner's note, not acted on

D07 §13.1 links the sanitization README, which is the full list of limitations. D07 does not repeat README limitation 4, which covers commands that name original commit IDs. The orchestrator leaves this as is: the README is the authoritative list.
