# Ohio end-to-end run ohio-demo-20261127-37

| stage | status | seconds |
|---|---|---|
| preflight | OK | 15.3 |
| emr | OK | 2741.9 |
| fetch_prepare | OK | 26.7 |
| store | OK | 1281.5 |
| embed | OK | 852.0 |
| graph | OK | 430.3 |
| rest | OK | 19.3 |

Graph run id: run-f1619a6d15b8fddfde0210372e6ffe37
Items stored: 1121
Graph: COUNTS OK sample, coauthors, neighbors, evidence
Voyage: 3 results, usage {"dimension": 512, "estimatedUsdAtListPrice": 0.00209788, "listPriceUsdPerMillionTokens": 0.02, "model": "voyage-4-lite", "provider": "voyage", "tokens": 104894, "tokensEstimated": false}
EMR evidence: PROVEN
Estimated AWS cost: about 0.56 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- CHAIN RUN (c50k): the scale Hadoop step (j03-j04, j05-j06, j10, j11 and the J09 export) ran on the EMR cluster of this run and Spark and R4 read its output of this run, not the pinned export. ONE primary node, no scale-out or scale-in, no elasticity measurement; the graph is sparse.
- No job ran on YARN in this run.
- No chain stage other than J01 was submitted to YARN.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- Cost figures are estimates from stated rates.
