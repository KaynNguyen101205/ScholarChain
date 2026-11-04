# Configuration reference: scholarchain-config-v1

Owner: `domain-engineer` (`modules/core`). Scaladoc on `scholarchain.config` is the source of
truth; this file is the human-readable reference, and a test fails if a path or variable here
differs from the code. It lives under `src/test/resources` so that it is not packaged into any
job jar.

## Layers and precedence

Highest first:

1. **Environment overrides.** An INJECTED `Map[String, String]` passed to the loader. The loader
   never reads the real environment, system properties, `reference.conf` or `application.conf`,
   and never calls `ConfigFactory.load()`. Only the variables in the table below are recognized.
2. **The selected versioned file** (HOCON), chosen by the caller. It must start with
   `configVersion = "scholarchain-config-v1"` (exact allowlist). An unsupported or missing version
   is the only problem reported: no other field is read.
3. **Documented safe defaults**, `scholarchain-defaults-v1.conf` in `src/main/resources`.

Rules that hold at every layer:

* **Unset means absent.** A variable that is not set, a missing key, and a HOCON `null` in the file
  are all "no value at this layer". A `null` value in the injected map is unset too.
* **An explicitly supplied blank value is an error, not an absent value.** This reverses the
  earlier rule that a blank value equals an absent one. A variable of a field the selected
  component interprets, set to the empty string or to whitespace only, is a problem of kind
  `invalid` that names the variable (never a value); it is an error whichever of the canonical
  name and the alias is blank, and even if the file or the defaults hold a valid value. In the
  file, an empty or whitespace-only STRING written for an interpreted field is an error (write
  `null`, or remove the key, to leave it unset). A blank value of a variable that the selected
  component does not interpret is ignored.
* Only the winning layer's value is interpreted.
* `include` directives are rejected. A `${...}` substitution resolves against the same file only,
  never against the environment.
* Every problem is listed, never a partial configuration. No message contains an input value.
* Core ships no `reference.conf` and no `application.conf`.
* **Canonical names are `SCHOLARCHAIN_*`.** The nine unprefixed names (for example `RAW_BUCKET`)
  are COMPATIBILITY FALLBACKS that the assignment's configuration section shows: they are used
  only when the canonical name is unset. If both are set to different values that is a conflict
  that names both variables; the same value in both is fine.
* A `SCHOLARCHAIN_*` variable that is in no row of the table is reported as unknown, for every
  component. Variables without that prefix are ignored unless they are an alias row. A variable
  that belongs to another component's field is known and ignored.
* Environment text is coerced strictly per field: integers are plain digits (no sign, no spaces,
  no leading zero) except that the exact text `-0` is accepted as the number 0, booleans are
  exactly `true` or `false`, decimals are plain decimals that are finite and not negative zero
  (`-0` and `-0.0` stay rejected for a decimal), and nothing is trimmed. The `-0` rule is
  value-based and the same in the wire codec: an integer has no negative zero. Spellings such as
  `+0`, `-00`, `00`, `0.0` and `1e0` stay rejected for integers.
* **A quoted key that contains a dot is a literal key, not a nested path, and is rejected** (kind
  `unknown`, path shown in quotes), even when its text spells a schema path, for example
  `"neptune.iamAuthEnabled" = false` or `neptune { "iam.authEnabled" = false }`. The nested forms
  `neptune { iamAuthEnabled = false }` and the unquoted `neptune.iamAuthEnabled = false` (which
  HOCON itself reads as nested) are the supported spellings. The rejection applies wherever the
  loader interprets or walks the structure; the contents of an uninterpreted open map (for example
  `bridge.parameters` or `graph.windows` items for a component that does not interpret them) are
  not required to satisfy another component's value grammar.
* In the environment, `SCHOLARCHAIN_GRAPH_WINDOWS` is `label=startYear-endYear` entries separated
  by commas, and `SCHOLARCHAIN_BRIDGE_PARAMETERS` is `name=number` entries separated by commas.

## Components

One versioned format serves every component. `ConfigLoader.loadComponentText`, `loadComponentFile`
and `loadComponentResource` take a `Component` and return that component's typed configuration:
only its interpreted fields are required, validated and carried. `loadText`, `loadFile` and
`loadResource` are the full application loader (`Component.Application`) and keep their contract.

For the selected component, a key of the schema that belongs only to OTHER components is known but
not interpreted: it may be absent, blank or of any type, and it is not an unknown key. A key outside
the whole schema is an unknown key for every component. The secret heuristics scan the whole file.
Documented safe defaults apply only to fields the component interprets.

A section name is a path prefix, so `storage.rawBucket` is one field. These sets are a PROPOSAL of
the domain owner and are confirmed by each owning agent and the human before use. A test fails if
this table and the code differ.

| Component | Interpreted sections |
|---|---|
| application | `application`, `storage`, `neptune`, `s3Vectors`, `service`, `models`, `matching`, `retrieval`, `graph`, `bridge`, `operations`, `secrets` |
| hadoop | `application`, `storage.rawBucket`, `storage.curatedBucket`, `matching.blockingMaxBlockSize`, `matching.blockingMaxCandidatesPerMention`, `matching.blockingMaxContextKeysPerMention` |
| entity-resolution | `application`, `storage.curatedBucket`, `matching` |
| spark-analytics | `application`, `storage.curatedBucket`, `storage.graphBucket`, `graph`, `bridge`, `matching.policyVersion` |
| storage | `application`, `storage`, `neptune`, `s3Vectors` |
| rag | `application`, `storage`, `neptune`, `s3Vectors`, `models`, `retrieval`, `operations` |
| services | `application`, `storage`, `neptune`, `s3Vectors`, `models`, `retrieval`, `operations`, `service`, `secrets` |

## S3 Vectors names

The two rules are distinct. They are AS REPORTED by the project's external reader (ChatGPT) from
the AWS pages `s3-vectors-buckets-naming.html` and `s3-vectors-indexes.html`; neither page was
read by the domain agent or by a human in the session, and no capture exists locally, so the rules
are unverified locally.

* Vector bucket (`s3Vectors.vectorBucket`): 3 to 63 characters, lowercase letters, digits and
  hyphens only, starting and ending with a letter or digit. No dots.
* Index (`s3Vectors.indexes.*`): 3 to 63 characters, lowercase letters, digits, hyphens and dots,
  starting and ending with a letter or digit.

No other restriction is applied. The four data buckets (`storage.*Bucket`) keep the generic S3
bucket rule, which allows dots.

## Secrets

Configuration holds secret NAMES only (`secrets.serviceAuthSecretName`). The loader rejects, and
never echoes, a key whose name contains password, secret value or key, token, credential, apikey
or private key (unless it is a name holder ending in `SecretName` or `SecretArn`), and a value
shaped like a PEM header, an AWS access key id, an AWS secret access key, a URL with user
information, or a JSON web token. This is a heuristic. The real control is that secret values
come only from AWS Secrets Manager at run time.

## Fields

`default` means a safe default exists, shown in the last column. Every other non-optional field
is required and has NO default. The example numbers in the assignment are not defaults.

| Path | Type | Presence | Environment variable(s) | Default |
|---|---|---|---|---|
| `application.environment` | label | required | `SCHOLARCHAIN_ENVIRONMENT` |  |
| `application.region` | region name | required | `SCHOLARCHAIN_AWS_REGION` |  |
| `application.logLevel` | ERROR|WARN|INFO|DEBUG|TRACE | default | `SCHOLARCHAIN_LOG_LEVEL` | `INFO` |
| `storage.rawBucket` | bucket name | required | `SCHOLARCHAIN_RAW_BUCKET`, `RAW_BUCKET` |  |
| `storage.curatedBucket` | bucket name | required | `SCHOLARCHAIN_CURATED_BUCKET`, `CURATED_BUCKET` |  |
| `storage.graphBucket` | bucket name | required | `SCHOLARCHAIN_GRAPH_BUCKET`, `GRAPH_BUCKET` |  |
| `storage.ragBucket` | bucket name | required | `SCHOLARCHAIN_RAG_BUCKET`, `RAG_BUCKET` |  |
| `storage.dynamodb.researcherMetricsTable` | table name | required | `SCHOLARCHAIN_DYNAMODB_RESEARCHER_METRICS_TABLE` |  |
| `storage.dynamodb.coauthorEdgeTable` | table name | required | `SCHOLARCHAIN_DYNAMODB_COAUTHOR_EDGE_TABLE` |  |
| `storage.dynamodb.evidenceTable` | table name | required | `SCHOLARCHAIN_DYNAMODB_EVIDENCE_TABLE` |  |
| `neptune.endpoint` | host name | required | `SCHOLARCHAIN_NEPTUNE_ENDPOINT`, `NEPTUNE_ENDPOINT` |  |
| `neptune.port` | integer 1..65535 | required | `SCHOLARCHAIN_NEPTUNE_PORT` |  |
| `neptune.iamAuthEnabled` | true|false | default | `SCHOLARCHAIN_NEPTUNE_IAM_AUTH` | `true` |
| `neptune.queryTimeoutMs` | integer 1..600000 | default | `SCHOLARCHAIN_NEPTUNE_QUERY_TIMEOUT_MS` | `10000` |
| `s3Vectors.vectorBucket` | vector bucket name | required | `SCHOLARCHAIN_VECTOR_BUCKET`, `VECTOR_BUCKET` |  |
| `s3Vectors.indexes.researchers` | index name | required | `SCHOLARCHAIN_VECTOR_INDEX_RESEARCHERS` |  |
| `s3Vectors.indexes.communities` | index name | required | `SCHOLARCHAIN_VECTOR_INDEX_COMMUNITIES` |  |
| `s3Vectors.indexes.abstracts` | index name | required | `SCHOLARCHAIN_VECTOR_INDEX_ABSTRACTS` |  |
| `s3Vectors.indexes.paths` | index name | required | `SCHOLARCHAIN_VECTOR_INDEX_PATHS` |  |
| `s3Vectors.indexes.topicInstitutions` | index name | required | `SCHOLARCHAIN_VECTOR_INDEX_TOPIC_INSTITUTIONS` |  |
| `service.publicBaseUrl` | http(s) URL | required | `SCHOLARCHAIN_SERVICE_PUBLIC_BASE_URL` |  |
| `service.bindPort` | integer 1..65535 | required | `SCHOLARCHAIN_SERVICE_BIND_PORT` |  |
| `service.pageSize` | integer 1..1000 | default | `SCHOLARCHAIN_SERVICE_PAGE_SIZE` | `25` |
| `models.region` | region name | required | `SCHOLARCHAIN_MODEL_REGION` |  |
| `models.embeddingModelId` | model identifier | required | `SCHOLARCHAIN_EMBEDDING_MODEL_ID`, `EMBEDDING_MODEL_ID` |  |
| `models.synthesisModelId` | model identifier | required | `SCHOLARCHAIN_SYNTHESIS_MODEL_ID`, `SYNTHESIS_MODEL_ID` |  |
| `models.verificationModelId` | model identifier | required | `SCHOLARCHAIN_VERIFICATION_MODEL_ID`, `VERIFICATION_MODEL_ID` |  |
| `matching.policyVersion` | label | required | `SCHOLARCHAIN_MATCHING_POLICY_VERSION` |  |
| `matching.acceptThreshold` | decimal in [0,1] | required | `SCHOLARCHAIN_MATCHING_ACCEPT_THRESHOLD` |  |
| `matching.rejectThreshold` | decimal in [0,1] | required | `SCHOLARCHAIN_MATCHING_REJECT_THRESHOLD` |  |
| `matching.llmBandMin` | decimal in [0,1] | required | `SCHOLARCHAIN_MATCHING_LLM_BAND_MIN` |  |
| `matching.llmBandMax` | decimal in [0,1] | required | `SCHOLARCHAIN_MATCHING_LLM_BAND_MAX` |  |
| `matching.blockingMaxBlockSize` | integer 1..1000000 | required | `SCHOLARCHAIN_MATCHING_BLOCKING_MAX_BLOCK_SIZE` |  |
| `matching.blockingMaxCandidatesPerMention` | integer 1..100000 | required | `SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION` |  |
| `matching.blockingMaxContextKeysPerMention` | integer 1..10000 | required | `SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION` |  |
| `retrieval.graphLimit` | integer 1..10000 | required | `SCHOLARCHAIN_RETRIEVAL_GRAPH_LIMIT` |  |
| `retrieval.vectorLimit` | integer 1..10000 | required | `SCHOLARCHAIN_RETRIEVAL_VECTOR_LIMIT` |  |
| `retrieval.contextTokenBudget` | integer 1..1000000 | required | `SCHOLARCHAIN_RETRIEVAL_CONTEXT_TOKEN_BUDGET` |  |
| `retrieval.fusionPolicyVersion` | label | required | `SCHOLARCHAIN_RETRIEVAL_FUSION_POLICY_VERSION` |  |
| `graph.windows` | list of {label,startYear,endYear} | required | `SCHOLARCHAIN_GRAPH_WINDOWS` |  |
| `graph.representativeWorkCap` | integer 1..1000 | required | `SCHOLARCHAIN_GRAPH_REPRESENTATIVE_WORK_CAP` |  |
| `bridge.measure` | label | required | `SCHOLARCHAIN_BRIDGE_MEASURE` |  |
| `bridge.parameters` | object of name: number | required | `SCHOLARCHAIN_BRIDGE_PARAMETERS` |  |
| `operations.synchronousDeadlineMs` | integer 1..600000 | default | `SCHOLARCHAIN_OPERATIONS_SYNCHRONOUS_DEADLINE_MS` | `20000` |
| `operations.maxWorkflowRetries` | integer 0..10 | default | `SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES` | `1` |
| `operations.maxConcurrentLlmCalls` | integer 1..64 | default | `SCHOLARCHAIN_OPERATIONS_MAX_CONCURRENT_LLM_CALLS` | `4` |
| `secrets.serviceAuthSecretName` | secret name or ARN | optional | `SCHOLARCHAIN_SERVICE_AUTH_SECRET_NAME` | (absent) |

Bounds in the Type column are structural sanity limits (`ConfigBounds`), not tuned values.

## Notes for consumers

* A component needs only the values of its own sections (see Components). One profile file may
  still hold every section: the other components' keys are known and not interpreted.
* `matching.*` thresholds are evaluated policy values owned by entity resolution. Core validates
  range and two orderings (`rejectThreshold <= acceptThreshold`, `llmBandMin <= llmBandMax`) and
  supplies no value.
* The three blocking bounds `matching.blockingMaxBlockSize`,
  `matching.blockingMaxCandidatesPerMention` and `matching.blockingMaxContextKeysPerMention` are
  required with no default in any layer, code included. `hadoop` interprets exactly these three
  `matching` fields and no other. The schema stays `scholarchain-config-v1`: since Phase 4E a v1
  file without `matching.blockingMaxContextKeysPerMention` is rejected by `application`,
  `entity-resolution` and `hadoop`, and still loads for `spark-analytics`, `storage`, `rag` and
  `services`.
* `graph.windows` and `bridge.parameters` are stored in a deterministic order (windows by
  start year, end year, label; parameters by name).
* Downstream records cite `ScholarChainConfig.configVersion`, `policyVersion`,
  `fusionPolicyVersion` and `windows`. No run ID is created here.
* The unprefixed alias variables are the names the assignment's configuration section shows, kept
  as compatibility fallbacks. The assignment's values are examples, not defaults.
