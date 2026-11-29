# Ohio end-to-end run ohio-demo-20261127-30

| stage | status | seconds |
|---|---|---|
| preflight | OK | 10.7 |
| emr | OK | 1067.0 |
| fetch_prepare | OK | 25.7 |
| store | OK | 1211.2 |
| embed | OK | 825.3 |
| graph | OK | 435.1 |
| rest | OK | 20.0 |

Graph run id: run-1cd7f6729087c359ac8af5a6788aae64
Items stored: 1121
Graph: COUNTS OK sample, coauthors, neighbors, evidence
Voyage: 3 results, usage {"dimension": 512, "estimatedUsdAtListPrice": 0.00210732, "listPriceUsdPerMillionTokens": 0.02, "model": "voyage-4-lite", "provider": "voyage", "tokens": 105366, "tokensEstimated": false}
EMR evidence: PROVEN
Estimated AWS cost: about 0.22 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- SPARK-ONLY SCALE RUN (c50k): no Hadoop job ran in this run. The Spark steps read the local 10K/50K J09 export and J11 resolution run uploaded to S3 beforehand; this shows the Spark graph and R4 on that input size on one node, not Hadoop scale, not elasticity, and the graph is sparse.
- No job ran on YARN in this run.
- No chain stage other than J01 was submitted to YARN.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- Cost figures are estimates from stated rates.
