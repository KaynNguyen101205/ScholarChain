# Ohio end-to-end run ohio-demo-20261127-39

| stage | status | seconds |
|---|---|---|
| preflight | OK | 12.3 |
| emr | OK | 3435.0 |
| fetch_prepare | OK | 25.6 |
| store | OK | 1245.3 |
| embed | OK | 850.3 |
| graph | OK | 417.9 |
| rest | OK | 19.3 |

Graph run id: run-edfbea4014d664c48851ad4657c383a2
Items stored: 1121
Graph: COUNTS OK sample, coauthors, neighbors, evidence
Voyage: 3 results, usage {"dimension": 512, "estimatedUsdAtListPrice": 0.0021026, "listPriceUsdPerMillionTokens": 0.02, "model": "voyage-4-lite", "provider": "voyage", "tokens": 105130, "tokensEstimated": false}
EMR evidence: PROVEN
Estimated AWS cost: about 0.71 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- CHAIN RUN (c50k): the scale Hadoop step (j03-j04, j05-j06, j10, j11 and the J09 export) ran on the EMR cluster of this run and Spark and R4 read its output of this run, not the pinned export. ONE primary node, no scale-out or scale-in, no elasticity measurement; the graph is sparse.
- The scale Hadoop step ran as YARN MapReduce applications (SC_HADOOP_FRAMEWORK=yarn) on ONE primary node: YARN with the ResourceManager and the NodeManager on the same node, not a multi-node cluster.
- See the line above for the YARN stages of the scale step.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- Cost figures are estimates from stated rates.
