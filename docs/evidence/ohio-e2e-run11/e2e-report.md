# Ohio end-to-end run ohio-demo-20261127-11

| stage | status | seconds |
|---|---|---|
| preflight | OK | 13.5 |
| emr | OK | 1043.1 |
| fetch_prepare | OK | 25.9 |
| store | OK | 114.3 |
| embed | OK | 0.0 |
| graph | OK | 0.0 |
| rest | OK | 20.3 |

Graph run id: run-8d2b84cc2d93aa07e920c7ab989a655d
Items stored: 73
Graph: SKIPPED 
Voyage: SKIPPED results, usage null
EMR evidence: PROVEN
Estimated AWS cost: about 0.16 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- Hadoop ran as local runners on the EMR primary node (LocalJobRunner, not YARN). The Spark steps read the Hadoop chain's OWN output of this run (export on S3, resolution run copied to the single node), not the pinned J09/J11.
- The J01 job also ran on YARN on the same cluster (application application_1795773032049_0001): YARN verdict PROVEN, judged separately from the demo verdict; the other six stages stay local runners.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- 10K and 50K were not run on EMR. Cost figures are estimates from stated rates.
