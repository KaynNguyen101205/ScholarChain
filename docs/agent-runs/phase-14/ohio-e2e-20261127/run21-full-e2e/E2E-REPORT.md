# Ohio end-to-end run ohio-demo-20261127-21

| stage | status | seconds |
|---|---|---|
| preflight | OK | 12.3 |
| emr | OK | 1237.6 |
| fetch_prepare | OK | 17.9 |
| store | OK | 130.4 |
| embed | OK | 45.8 |
| graph | OK | 372.2 |
| rest | OK | 20.6 |

Graph run id: run-4b52fc477def34c00ce4e40e7e289f68
Items stored: 73
Graph: COUNTS OK sample, coauthors, neighbors, evidence
Voyage: 3 results, usage {"dimension": 512, "estimatedUsdAtListPrice": 0.00010394, "listPriceUsdPerMillionTokens": 0.02, "model": "voyage-4-lite", "provider": "voyage", "tokens": 5197, "tokensEstimated": false}
EMR evidence: PROVEN
Estimated AWS cost: about 0.19 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- Hadoop ran as local runners on the EMR primary node (LocalJobRunner, not YARN). The Spark steps read the Hadoop chain's OWN output of this run (export on S3, resolution run copied to the single node), not the pinned J09/J11.
- The J01 job also ran on YARN on the same cluster (application application_1795822443459_0001): YARN verdict PROVEN, judged separately from the demo verdict; the other six stages stay local runners.
- No chain stage other than J01 was submitted to YARN.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- 10K and 50K were not run on EMR. Cost figures are estimates from stated rates.
