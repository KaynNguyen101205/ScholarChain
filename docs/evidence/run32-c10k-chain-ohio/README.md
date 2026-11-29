# Run 32 (ohio-demo-20261127-32): 10K chain mode on EMR, 2026-11-29

Branch `h10k-chain-live`, kept apart from the submitted path. One EMR node, Hadoop stages as plain JVMs (LocalJobRunner, NOT YARN).
The scale Hadoop step ran j03-j04, j05-j06, j10, j11 and J09 (45, 127, 34, 73 and 30 s) and uploaded the J09 export (520 files) and the
J11 resolution run under `hadoop-scale/chain/`; the localize step and Spark (graph, R4) read THOSE, not the pinned scale-inputs.
Evidence script `--scale-chain`: status PROVEN, 24 of 24 checks true, graph manifest COMPLETE, R4 PASS, cluster TERMINATED ALL_STEPS_COMPLETED,
EMR root destroyed by the driver. The EVIDENCE.json here is a masked copy (account number replaced by 123456789012).
Check made afterwards by hand: the 520 export files in the evidence download equal, file by file (sha256), the export of a local rehearsal
of the same script on the same bundle (`h10k-local-rehearsal-2`); the earlier rehearsal against the Phase 4 pinned export differed only in
`producingCommit`. J11 against the pinned resolution run (17 files there, 12 uploaded, the 5 others are .crc files left out): 7 files byte-identical (the data tables); the other 5 differ only in digests of upstream completion files, run directories, the regenerated j11 configuration path and hash, start and end times, the job id, the peak work directory size and the tree statement (field lists in `../hadoop-10k-j09-j11-input-check-20261129.md`); the same fields in run 33. No store, embed, Neptune or REST in this run (`--emr-only`).
Run 31 of the same mode failed before any stage (script object `artifacts/<sha>/emr-hadoop-scale.sh` had not been uploaded: 403 HeadObject);
the cluster was destroyed by the driver; cause: our omission, fixed by uploading the object.
