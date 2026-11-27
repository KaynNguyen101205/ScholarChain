# Ohio end-to-end run ohio-demo-20261127-07

| stage | status | seconds |
|---|---|---|
| emr | OK | 3.5 |
| preflight | OK | 5.1 |
| fetch_prepare | OK | 2.1 |
| store | OK | 30.0 |
| embed | OK | 28.5 |
| graph | OK | 0.0 |
| rest | OK | 3.1 |

Graph run id: run-2274c19203b6d563ad720abd702086bc
Items stored: 73
Graph: SKIPPED 
Voyage: 3 results, usage {"dimension": 512, "estimatedUsdAtListPrice": 0.00010394, "listPriceUsdPerMillionTokens": 0.02, "model": "voyage-4-lite", "provider": "voyage", "tokens": 5197, "tokensEstimated": false}
EMR evidence: PROVEN
Estimated AWS cost: about 0.20 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- Hadoop ran as local runners on the EMR primary node (LocalJobRunner, not YARN). Its output is NOT the input of the Spark step; Spark read the pinned J11 export.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- 10K and 50K were not run on EMR. Cost figures are estimates from stated rates.
