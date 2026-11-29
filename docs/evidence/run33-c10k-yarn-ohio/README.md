# Run 33 (ohio-demo-20261127-33): 10K chain mode with the Hadoop stages as YARN applications, 2026-11-29

Same shape as run 32 (`../run32-c10k-chain-ohio/`), with `scale_hadoop_yarn = true`: the scale Hadoop step ran j03-j04, j05-j06, j10, j11 and the J09
export with `SC_HADOOP_FRAMEWORK=yarn` (117, 326, 61, 95 and 61 s) from the YARN variant bundle (`scale/build_scale_yarn_variant.py`: the pinned scale
sources with the modules/ JobSupport that has the YARN switch, plus a fat jar; it is NOT the pinned scholarchain-scale.jar). Spark (graph COMPLETE) and R4
(PASS) read the Hadoop output of this run. Evidence script `--scale-chain --scale-yarn`: PROVEN, 28 of 28 checks true, cluster TERMINATED ALL_STEPS_COMPLETED.
`yarn-applications.txt` is the cluster's own list of the MapReduce applications created after the script's baseline: 12, every one FINISHED and SUCCEEDED.
Checked by hand afterwards: the 520 export files in the evidence download equal, file by file (sha256), the export of a local (LocalJobRunner) rehearsal of the
same script on the same bundle; a local rehearsal of the YARN variant bundle matched the pinned-jar run in every data file (16 manifest, outcome and
completion files and one `counts` file embedding an upstream digest differ, as they do between any two runs).
Limits: ONE EMR node (YARN with the ResourceManager and the NodeManager on the primary node), no multi-node cluster, no scale-out or scale-in; EMR only (no store,
embed, Neptune or REST); J11 against the pinned run: the same 7 identical files and 5 files differing in the same fields as run 32 (digests of upstream completion files, run directories, configuration path and hash, times, job id, peak work directory size, tree statement). The EVIDENCE.json is a masked copy (account number replaced).
