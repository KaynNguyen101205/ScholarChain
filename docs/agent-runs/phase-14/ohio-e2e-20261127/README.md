# Ohio runs of 2026-11-27: 10K and 50K on EMR, and one full end-to-end run

Two Spark-only runs on EMR in us-east-2 (account number masked as `123456789012` in these copies). Each run starts a single-node EMR cluster,
runs three steps (`demo-localize-resolution`, `demo-collab-graph`, `demo-r4-verifier`) and terminates the cluster. The Spark jar is the one that reads
`resolution-run-completion-v2` (policy `researcher-resolution-v2`, accepted digest `bbf358124370bf629ffae4ecdabb6b20a0a620d2bf2e5b158b16fd555d93f739`,
see `docs/agent-runs/phase-05/v2-acceptance/`), sha256 `352ad47dad3be281cef05e17db4427c8b0e2baf56adadb508c6df40f981d3040`.

| Run | Scale | EMR steps | Graph | Works / mentions | R4 | Evidence status |
|---|---|---|---|---|---|---|
| `ohio-demo-20261127-18` | 10K | 3 of 3 COMPLETED, cluster `ALL_STEPS_COMPLETED` | `run-300254fe15b25542003fe13fc3972967` COMPLETE | 10,000 / 16,801 | PASS, 21 of 21 edges | PROVEN |
| `ohio-demo-20261127-19` | 50K | 3 of 3 COMPLETED, cluster `ALL_STEPS_COMPLETED` | `run-bdfc177318c15d64165dd6f6500fc26c` COMPLETE | 50,000 / 121,948 | PASS, 171 of 171 edges | PROVEN |

Each folder holds `EVIDENCE.json` (all checks true), `steps.json`, the graph run manifest, the R4 summary and the sha256 list of the downloaded outputs.
The graph `counts` of each run equal those of a local run of the same Spark code on the same inputs.

## Limits
- Spark and R4 only. No Hadoop job, store, embedding or Neptune stage ran in these two runs; they read the 10K and 50K graph exports and resolution runs that were
  produced earlier and uploaded to S3 beforehand (`scripts/scale-upload.sh`).
- 10K and 50K are author-subset inputs derived from the DBLP dump, not the whole dump.
- Cost figures in the generated reports are estimates, not a bill.

## Full end-to-end run `ohio-demo-20261127-21` (folder `run21-full-e2e/`)
One command, seven stages, all OK: EMR (Hadoop chain, a separate J01 step on YARN, localize, graph, R4), fetch and prepare, store (73 items), embeddings
(Voyage, 3 results), Neptune Analytics (counts checked, then destroyed), REST demo. EMR evidence status PROVEN, J01 on YARN PROVEN. The other six Hadoop stages ran as
LocalJobRunner on the EMR node. Earlier attempts that failed (run 15: YARN staging unreadable by the NodeManager; run 20: stage `cand` refused the framework environment
variable) are described in the commit messages of the chain script fixes.

## Run `ohio-demo-20261127-23` (folder `run23-yarn-all-stages/`): all seven Hadoop stages on YARN
Same pipeline as run 21 (all seven stages OK, evidence PROVEN, graph COMPLETE, R4 PASS), but the chain stages `j01,j02,idn,cand,dec,res,exp` all ran as YARN MapReduce applications on the EMR node: 16 applications, all FINISHED and SUCCEEDED, YARN-chain verdict PROVEN. The jars come from the change that put the cluster HDFS in as the default file system, turned off task retries, and killed leftover applications after each stage.
- The copy of the report in that folder was generated before this change to the report text. Two of its lines are stale: the first limit line says all Hadoop stages ran as local runners (it was reworded since), and the separate `yarn-j01` step reads NOT_PROVEN because the check then wanted exactly one MapReduce application on a cluster that now holds 17. The check now needs at least one, with no failed application.
- An earlier try (run 22, same jars) was stopped by the driver only because it was started without `--yarn-j01`; its chain had passed. No evidence from run 22 is kept here.
