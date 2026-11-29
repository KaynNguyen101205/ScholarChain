# Run 32 (ohio-demo-20261127-32): 10K chain mode on EMR, 2026-11-29

Branch `h10k-chain-live`, kept apart from the submitted path. One EMR node, Hadoop stages as plain JVMs (LocalJobRunner, NOT YARN).
The scale Hadoop step ran j03-j04, j05-j06, j10, j11 and J09 (45, 127, 34, 73 and 30 s) and uploaded the J09 export (520 files) and the
J11 resolution run under `hadoop-scale/chain/`; the localize step and Spark (graph, R4) read THOSE, not the pinned scale-inputs.
Evidence script `--scale-chain`: status PROVEN, 24 of 24 checks true, graph manifest COMPLETE, R4 PASS, cluster TERMINATED ALL_STEPS_COMPLETED,
EMR root destroyed by the driver. The EVIDENCE.json here is a masked copy (account number replaced by 123456789012).
Check made afterwards by hand: the 520 export files in the evidence download equal, file by file (sha256), the export of a local rehearsal
of the same script on the same bundle (`h10k-local-rehearsal-2`); the earlier rehearsal against the Phase 4 pinned export differed only in
`producingCommit`. Not shown: J11 field-level equality with the pinned resolution run; no store, embed, Neptune or REST in this run (`--emr-only`).
Run 31 of the same mode failed before any stage (script object `artifacts/<sha>/emr-hadoop-scale.sh` had not been uploaded: 403 HeadObject);
the cluster was destroyed by the driver; cause: our omission, fixed by uploading the object.
