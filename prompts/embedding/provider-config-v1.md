# Embedding provider configuration example `p8l1-provider-config-v1`

LOCAL PREPARATION P8-L1: not an accepted integration contract.

File: `modules/rag/src/main/resources/embedding/provider-config.example.conf` (HOCON). Loader,
validator, and selector: `scholarchain.rag.embedding.ProviderConfig`. Tests: `ProviderConfigSpec`.

## What the example states

| Item | Value |
|---|---|
| Default provider | `fake`, the local default and the only executable provider |
| `bedrock` | Preserved as a selectable option: `role = preserved-option`, `status = PENDING-APPROVED-CONFIGURATION`, `executable = false` |
| `voyage` | An explicit fallback option: `role = explicit-fallback`, `fallbackFor = bedrock`. The instructor approved Voyage for embeddings as a fallback for a stated Bedrock quota restriction. It is never activated automatically |
| Model identifiers, dimension, metric, normalization, input type, data type | `fake`: configuration A's values. `bedrock` and `voyage`: NON-EXECUTABLE PLACEHOLDERS (`PLACEHOLDER-...`) pending an approved configuration. No real model ID, dimension, or capability is asserted |
| Chunk and render policy | `chunk-v1`, `render-v1` |
| Index fingerprint | `fake`: the computed `efp1-...` ID for each index. `bedrock` and `voyage`: `PENDING-APPROVED-CONFIGURATION` |
| Credentials | A Secrets Manager secret NAME placeholder only (`apiKeySecretName = PLACEHOLDER-...`), plus an IAM-role placeholder for Bedrock. No credential value appears anywhere |
| Real execution | Disabled: `executionEnabled = false` |
| Quota | `quotaStatus = UNVERIFIED` |
| Budget | `combinedCeilingUsd = 25` for AWS and external runtime providers combined. The ceiling is not authorization to spend. Any call needs separate authorization |

## Loader rules

- Parsing reads only the given text. Every include form is refused, including plain, `file()`,
  `url()`, and `classpath()`, so no file is read and no URL is fetched. Any substitution is refused,
  so the environment is never read.
- Keys are strict. The root holds only `embedding`, and the known provider names are `fake`,
  `bedrock`, and `voyage`. Each provider holds exactly the five logical indexes, and each index
  holds exactly `modelId`, `modelVersion`, `dimension`, `distanceMetric`, `normalization`,
  `inputType`, `dataType`, and `fingerprintId`.
- `defaultProvider` must be `fake` in local preparation, and `combinedCeilingUsd` must be 25. The
  budget note must say that calls need authorization.
- The `fake` entries must be executable and placeholder-free. Each declared `fingerprintId` must
  equal the ID computed from its fields and equal configuration A's fingerprint.
- A `bedrock` or `voyage` index entry must consist entirely of placeholders, and the provider must
  not be executable.
- Secret checks use core `SecretHeuristics`. A key that names a secret holder and has a value is
  refused, unless its name ends in `secretName` or `secretArn`. A value shaped like a secret is
  refused, such as an AWS access key, a 40-character secret key run, a PEM header, a URL with user
  information, or a JWT. A secret-name holder must hold a `PLACEHOLDER` value in the example.
  Messages name the path and the category, never the value.

## Selection

`ProviderConfig.select(set, requested)`:

- `None` or `fake` returns the configuration A fingerprints for the five indexes.
- `bedrock` or `voyage` is refused, with every reason that applies: real execution is disabled,
  the provider is not executable, it holds placeholders, the quota is UNVERIFIED, no real provider
  adapter exists in local preparation P8-L1, and any call needs separate authorization. Refusal
  happens even when execution is enabled and the quota is marked verified.
- An unknown name is refused.

Selection constructs nothing and contacts nothing. The entry point accepts `--provider`, which
defaults to the example's `fake`, and it refuses with exit 3 for anything else, before any state
is written.

## Pending approval dependency

A real `bedrock` or `voyage` entry needs an approved provider and model configuration with
verified quota and access. It also needs a real adapter behind a separate authorization and a
recorded spending authorization within the USD 25 combined ceiling. All of these are NOT YET
PUBLISHED.
