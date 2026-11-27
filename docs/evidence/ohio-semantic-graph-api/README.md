# Ohio addendum 2026-11-27: REST gateway, Neptune Analytics, Voyage embeddings, YARN runner

Everything below was observed on 2026-11-27 against the run-06 data (graph run
`run-941471ea7036c3e89b70294d35e29fe3`, Spark output of EMR run 6). The owner typed every command that
creates, writes or deletes cloud resources; read-only queries were run by the orchestrator. The Python
scripts are separate demonstration tools, not part of the Scala modules.

## What was shown
| Piece | Observed | Evidence |
|---|---|---|
| REST gateway (`scripts/ohio_api.py`, separate Python process on 127.0.0.1) | 11 live calls read-only against the real DynamoDB table and S3 Vectors bucket: `GET /health`, `POST /v1/query` (broadest networks, coauthors, pair evidence, similar researchers), researcher, evidence, neighbours, explain; a 401 without a token and a 422 `UNSUPPORTED_PLAN` / `UNSUPPORTED_QUESTION` for an off-topic question. Every answer carries graph run id, mapping policy version, evidence class and content hashes. 30 offline tests with fake clients. | [transcript.txt](transcript.txt), [scripts/README-ohio-api.md](../../../scripts/README-ohio-api.md) |
| Amazon Neptune Analytics graph (`infra/emr-b2/demo-graph`) | Apply created graph `g-bm4wr5xae9` in 3 min 25 s (the organization policy did not block it). The loader ended `COUNTS OK`: 12 Researcher, 5 Community, 14 COAUTHOR, 14 Evidence, 12 MEMBER_OF, 28 HAS_EVIDENCE. Sample, coauthors, two-hop neighbours, edge evidence and shortest-path queries returned rows with provenance. The service rejected `p = shortestPath(...)` ("NamedPatternPart in MATCH clause is not supported in this release"), so the path query is the fewest-hops match of an unnamed variable-length pattern. The graph was then destroyed by the owner (a listing showed no graph). 24 offline tests. | [graph-transcript.txt](graph-transcript.txt), [infra/emr-b2/demo-graph/README.md](../../../infra/emr-b2/demo-graph/README.md) |
| Semantic embeddings with Voyage `voyage-4-lite` (`scripts/ohio-embed-*.py`, root `infra/emr-b2/demo-embed`) | 4 new S3 Vectors indexes created (two per provider tag); 12 researcher and 5 community vectors of 512 dimensions loaded with provider, model, text hash and run id in the metadata. One API call, 5,221 tokens (reported by the provider), estimated 0.000104 USD at list price. A natural-language query ("researchers with many coauthors") returned three researchers; all three have 4 distinct coauthors, the maximum in this sample (five researchers have 4). | [embed-report-voyage4lite.json](embed-report-voyage4lite.json), [docs/ohio-embedding-providers.md](../../ohio-embedding-providers.md) |
| One real MapReduce job on YARN (`YarnDblpExtractRunner`) | Source and 6 tests only (local-framework run against the real sample matches the driver's J01 output counts). **Nothing ran on YARN.** | `modules/hadoop/src/test/scala/scholarchain/hadoop/YarnDblpExtractRunner*.scala`, `infra/emr-b2/demo-nonat/yarn-step.proposal.tf.txt` |

## Amazon Bedrock and the approved substitute
Bedrock embedding calls were not possible in this account: the applied quotas in `us-east-2` were 0 (Titan Text
Embeddings V2 on-demand requests and tokens per minute, not adjustable; Cohere Embed V4 requests and tokens per
minute, and the daily token quotas), and a real Titan call returned `ThrottlingException` (HTTP 429). Quota
increase requests for the two adjustable Cohere quotas were opened with AWS (status `CASE_OPENED` when last
read, no approval seen). The owner asked the course instructor directly and reported that using Voyage AI
(`voyage-4-lite`) for embeddings is allowed; the instructor's written replies to other students in the same
situation (Teams, 2026-11-19 to 2026-11-27) set these conditions, which this addendum follows: the Bedrock
integration stays implemented and configurable (`--provider bedrock`), models, configuration and cost are
documented, external cost is reported separately from AWS cost, and no key is stored in the repository (the key
is read only from an environment variable and was never written to a file or log). The Voyage API sends the
embedded text to an external service; the texts are summaries derived from public data.

## Cost record (separate lines)
| Item | Observed |
|---|---|
| Voyage `voyage-4-lite` | 1 call, 5,221 tokens, about 0.0001 USD at list price (first 200 million tokens free), one further call per natural-language query of a few tens of tokens |
| Amazon Neptune Analytics (16 m-NCU, 0 replicas) | 0.48 USD per hour from the Price List API while the graph existed (created, loaded, queried, destroyed within the evening); the real charge is not read from a bill |
| DynamoDB, S3 Vectors | a few dozen small writes and reads; empty indexes bill nothing |
| Anthropic API | not used |

## Not shown, and limits
- The gateway is not the Scala `modules/services`, which still runs only with fixtures and has no AWS adapters. It
  runs on the owner's machine, not on AWS compute. Whether it counts for evidence item 4 ("POST /v1/query through a
  service") is the owner's judgement; the small Ohio row stays PARTIAL and the count stays 0 of 3 (no bill, no video).
- The gateway does not read Neptune Analytics or call Voyage; those two were queried by their own scripts.
- The steps are not one automated chain: moving the Spark output into DynamoDB, S3 Vectors and Neptune Analytics
  was done by owner-run scripts. The Hadoop chain output is not the input of the Spark step.
- The 17 embedded texts describe numeric graph summaries (counts of works and coauthors), without titles or
  names: the ranking separates researchers with many coauthors from those with few, and cannot order researchers
  inside a group (observed distances 0.3946 to 0.3978). Titles exist in the J01 works export; joining them to
  researchers was not built or verified.
- A local open model (`--provider local`, BAAI/bge-small-en-v1.5) is implemented and tested, but its vectors were
  not loaded into the indexes at the time of writing.
- 10K and 50K on EMR were not run. The submission tree's candidate stage refuses the raw DBLP extract class
  (`REAL_RAW_EXTRACT`), so a 10K graph run from this tree cannot be produced without changing a frozen contract;
  the 10K and 50K results remain local only.
- The demo table, vector bucket and indexes may still exist when this file is read; check before relying on it.
