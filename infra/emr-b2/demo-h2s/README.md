# demo-h2s: Hadoop output feeds Spark (same cluster run)

Copy of `../demo-nonat` (same NAT-less network design, same ten resources, same pins and stop design) with
these differences, and only these:

- The Spark steps (`demo-collab-graph`, `demo-r4-verifier`) read the **Hadoop chain's own outputs of this run**
  instead of the pinned J09 export and J11 run: `--export` is the chain's `GraphCandidateExportJob/output` on S3
  and `--resolution-run` is a local copy of the chain's resolution run.
- A new step `demo-localize-resolution` (between the Hadoop chain and Spark) copies that resolution run from S3
  to a local path, because the Spark reader reads local files on every node that runs an executor.
- The cluster has **one node** (primary only, `m5.2xlarge`, no core group), so the driver and executors all see
  that local path. YARN memory is 26 GiB. Fewer nodes make it cheaper, not more expensive.
- `enable_hadoop_step` defaults to true.

What was checked before this root was written (no cloud cost): the Spark job `CollabGraphJob` was run locally
(Spark local mode) on the run 07 Hadoop output and completed (`status COMPLETE`). Compared with the graph of
run 07 built from the pinned inputs: the same 73 store items and 12 + 5 vectors, the same researcher ids; only
the provenance fields differ (graph run id, mapping run id `run-3600...06` instead of the pinned J11 run, and the
content hashes that depend on them).

Honest limits: Hadoop still runs as local runners on the primary node (not YARN). The chain's run ids derive from the demo run id (first two hex digits of its md5, stage 7 export, stage 6
resolution); `locals.tf` and the evidence script compute them the same way. The ordering of
steps is the order of the `step` blocks. Evidence: `scripts/emr-demo-evidence.sh --root demo-h2s --expect-hadoop
--spark-from-hadoop --hadoop-command-file F --localize-command-file G`. Owner commands are the same as in
`../demo-nonat/README.md` with this directory; the owner types the apply and the destroy.
