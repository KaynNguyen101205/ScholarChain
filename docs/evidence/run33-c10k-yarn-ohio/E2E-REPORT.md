# Ohio end-to-end run ohio-demo-20261127-33

| stage | status | seconds |
|---|---|---|
| preflight | OK | 10.8 |
| emr | OK | 1622.3 |

Graph run id: None
Items stored: None
Graph: None 
Voyage: None results, usage null
EMR evidence: PROVEN
Estimated AWS cost: about 0.28 USD (EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill)
Still alive: nothing except the store and embed indexes

## HONEST LIMITS
- SPARK-ONLY SCALE RUN (c10k): no Hadoop job ran in this run. The Spark steps read the local 10K/50K J09 export and J11 resolution run uploaded to S3 beforehand; this shows the Spark graph and R4 on that input size on one node, not Hadoop scale, not elasticity, and the graph is sparse.
- No job ran on YARN in this run.
- No chain stage other than J01 was submitted to YARN.
- Voyage embeddings are external and billed separately; no bill was read.
- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.
- Cost figures are estimates from stated rates.
