# Ohio end-to-end run ohio-demo-20261127-23

| stage | status | seconds |
|---|---|---|
| preflight | OK | 11.0 |
| emr | OK | 1348.0 |
| fetch_prepare | OK | 9.1 |
| store | OK | 105.0 |
| embed | OK | 37.9 |
| graph | OK | 369.6 |
| rest | OK | 18.5 |

Graph run id: run-4f04de3dce4f1cbf15c0a60ac900b430
Items stored: 73
Graph: COUNTS OK sample, coauthors, neighbors, evidence
Voyage: 3 results, usage {"dimension": 512, "estimatedUsdAtListPrice": 0.00010394, "listPriceUsdPerMillionTokens": 0.02, "model": "voyage-4-lite", "provider": "voyage", "tokens": 5197, "tokensEstimated": false}
EMR evidence: PROVEN
Estimated AWS cost: about 0.26 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- Hadoop ran as local runners on the EMR primary node (LocalJobRunner, not YARN). The Spark steps read the Hadoop chain's OWN output of this run (export on S3, resolution run copied to the single node), not the pinned J09/J11.
- The J01 job also ran on YARN on the same cluster (application None): YARN verdict NOT_PROVEN, judged separately from the demo verdict; the other six stages stay local runners.
- Chain stages j01,j02,idn,cand,dec,res,exp were submitted to YARN as MapReduce applications (16 succeeded): YARN-chain verdict PROVEN, judged separately from the demo verdict; this replaces the 'not YARN' wording above for those stages, the others stay local runners.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- 10K and 50K were not run on EMR. Cost figures are estimates from stated rates.
