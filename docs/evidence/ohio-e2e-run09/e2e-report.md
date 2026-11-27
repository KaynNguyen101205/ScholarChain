# Ohio end-to-end run ohio-demo-20261127-09

| stage | status | seconds |
|---|---|---|
| preflight | OK | 11.7 |
| emr | OK | 1072.4 |
| fetch_prepare | OK | 25.6 |
| store | OK | 110.0 |
| embed | OK | 0.0 |
| graph | OK | 0.0 |
| rest | OK | 18.6 |

Graph run id: run-e989c7125e268b1ea4546905e54a9f40
Items stored: 73
Graph: SKIPPED 
Voyage: SKIPPED results, usage null
EMR evidence: PROVEN
Estimated AWS cost: about 0.17 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- Hadoop ran as local runners on the EMR primary node (LocalJobRunner, not YARN). The Spark steps read the Hadoop chain's OWN output of this run (export on S3, resolution run copied to the single node), not the pinned J09/J11.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- 10K and 50K were not run on EMR. Cost figures are estimates from stated rates.
