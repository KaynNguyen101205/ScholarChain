# Record 844: domain-engineer 5A-DOM-EI2 (order 838): COMPLETE. EI-v2 normalizers, K1 and router; CF3 PC-46 (unwired DRAFT core code, both variants)

Stored by the orchestrator, which checked all eight file hashes itself. `git diff --quiet -- modules/core` succeeds, and the eight files below are the only untracked files under `modules/core`. Nothing is committed.

## Files

| File | Status | SHA-256 |
|---|---|---|
| `modules/core/src/main/scala/scholarchain/domain/SourceIdentifierNormalizationV2Draft.scala` (603 lines) | new | `abbabb445b79b4feac17cf614f53fa5693be6d90b916520797d2a3bb32625839` |
| `modules/core/src/main/scala/scholarchain/domain/IdentifierRouterV2Draft.scala` (211 lines) | new | `4ef49436f5e71463f4ef41ef9d2e030af4c2fefcc461611020bce797fd00d6b6` |
| `modules/core/src/test/scala/scholarchain/domain/SourceIdentifierNormalizationV2DraftSpec.scala` (15 tests) | new | `b95b5da09c924cfa28798ff7ddaae39fe5f3b7dd2bcc7a3e3900a14733183dc8` |
| `modules/core/src/test/scala/scholarchain/domain/IdentifierRouterV2DraftSpec.scala` (14 tests) | new | `ddecc27ba40673b59b009ebb2da5b50b02b5ecc9b614ca681cb9eacc125553a4` |
| `modules/core/src/main/scala/scholarchain/blocking/CandidateFeaturesV3Draft.scala` | order-826 file, PC-46 | `7ff5fdd53f1c420cc4758c9cf1168a46df9ef4fc882932432b17a57811d7d783` |
| `modules/core/src/test/scala/scholarchain/blocking/CandidateFeaturesV3DraftVectorsSpec.scala` (27 tests, was 21) | order-826 file | `367d825f0cb24ec82e05fca9e6ae0a09c00457d7f19cdb5b821f822a891d7022` |
| `modules/core/src/test/scala/scholarchain/blocking/CandidateFeaturesV3DraftCatalogSpec.scala` | header comment only | `837fab31b5eaa3964cb154788a2f49e7a6ba11e0a4c7934fd89367c6994917b9` |
| `modules/core/src/test/scala/scholarchain/blocking/SideBuildersV3.scala` | unchanged since record 832 | `61875c5a399251235472fa251573a4e1508d590b51515847c7a7f051e56f3d86` |

## Content

**EI-v2.** Four parts:

- **Namespace type.** `IdentifierNamespaceV2Draft` is a separate DRAFT type with eight namespaces. The four v1 namespaces delegate to v1 unchanged.
- **Normalizer.** `normalize(ns, ctx, raw)` takes a Dedicated or Link context. It applies, in order: the §1 character refusal for the new namespaces, the grammar, then the 512-unit check on the normalized form.
- **K1 rule.** `ExactIdentifierRulesV2Draft.keyProblem` adds FP6 and FP7 for `doi`.
- **Router.** `IdentifierRouterV2Draft.route` handles DBLP links, OpenAlex locations and dedicated DOI fields. It is built on the unchanged v1 `normalize(doi, _)` and `lexicalDoi`. It has a closed outcome partition per input kind and the ten D4 counter names.

**CF3 PC-46.** `coCitedByInter` and `coCitedByUnion` become NOT_APPLICABLE on a comparable cross-snapshot WORK pair, checked before the presence rules. The D4 invariant replaces the old one and is also checked over 63 cross-snapshot pairs. T15, T16, M7, RE1–RE4, the RE5 string rows and RE6 are added.

**Unwired.** These are unchanged:

- `IdentifierNamespace`, `ExactIdentifierRules`, v1 `SourceIdentifierNormalization` and its Version;
- `BlockingPolicy`, `CandidateFeatures`, `MatchCandidates` dispatch, J01–J07 and configuration.

Tests assert that `IdentifierNamespace.fromWire` rejects the four new wire names.

## Gate (owner's run)

The owner checked before each sbt start that no other sbt process was running in this checkout.

| Step | Result |
|---|---|
| `core/scalafmtAll`, `core/Test/compile`, `core212/Test/compile` | exit 0 |
| `core/test` | 2759 of 2759 passed, 66 suites |
| `core212/test` | 2759 of 2759 passed, 66 suites |
| `core/scalafmtCheckAll` | success |
| Warnings | 0 |
| Freeze-pinned files against the freeze manifest (`sha256sum -c`) | 18 of 18 OK |

The tests grew by 35 over record 832: 15 + 14 + 6.

## Vectors not fully expressible (no semantics chosen)

- **S15:** only partly testable, because its expected statuses belong to the §7.2 annex features, which are OQ-EI-5 (human).
- **R8, R10, R20–R22:** expressed as per-subject observation and counter collections. The S and K conflict records are J03/J04 output.
- **RE5 and RE6:** the member rows are slice-level, as settled in D5.

## Implementer assumptions (for the ER consult)

1. The new namespaces are a separate DRAFT type, because adopting them into `IdentifierNamespace` would be wiring.
2. `viaDoiRoute` records only which step decided. It is not an observation-v2 schema.
3. `route` returns Left on a null kind or a null value.
4. The `NOT_NORMALIZED_<NS>` names follow v1's rule.
5. Case-insensitive host and prefix comparison is ASCII-only, so U+212A does not match `k`. A test covers this.
6. A URL form is accepted in the dedicated context for every new namespace.

**Specs implemented:** D4 (`2bb67f10…`, `b22f4e7f…`). D5 (records 840 and 842) changed no vector or definition implemented here.

**Next gate:** entity-resolution-engineer consult review (order 845), then code-reviewer, then the final full `sbt check`.
