# Hadoop 10K: how the Spark input relates to the Hadoop outputs (checked 2026-11-29)

Question: at 10K, does Spark on EMR read what Hadoop produced? Answer from the files, not assumed.

**What Spark reads.** In scale mode `scripts/emr-demo-evidence.sh` pins the 10K inputs (`SCALE["c10k"]`): the J09 export run `run-480189ae851e0dcc1552f551dfb7eca8` and the J11 resolution run `run-2b88cebfc12455849c504f4a259c4def`, both uploaded earlier by `scripts/scale-upload.sh` to `runs/<ns>/working/scale-inputs/c10k/`. They were produced by local Hadoop runs on 2026-11-22 (Phase 4 and Phase 5 handoffs). `--scale-label` excludes `--spark-from-hadoop`, so **Spark in runs 28, 29 and 30 does not read the output of the Hadoop step that ran in the same run.**

**J09 export (local Hadoop, kept from Phase 4).** The retained output (`ScholarChain-p4-ordinary-scale-20261122-01/jobs/c10k-j09/.../run=run-480189ae...`) has `graph-export-manifest.json` SHA-256 `9b75c7517e51090fc907906dd9d7caf93775e08339ad5a6e4319b995f906faa1`, equal to the Phase 4 handoff. Its 520 data files (excluding `.crc`) have SHA-256 identical, file by file, to the copy on S3 that Spark reads (diff of the two sorted hash lists: 0 lines). The handoff text says 517 listed files; this check counted 520 and did not find which three differ in the count.

**J11 resolution run, rerun on EMR (run 29, `demo-scale-hadoop` step, LocalJobRunner on the primary node, not YARN).** Same run id. Of the 12 files in the run directory, 7 have the same SHA-256 as the pinned Spark input and 5 differ (`ResearcherResolutionJob/output/counts/part-r-00000`, `job-completion.json`, `resolution-run-completion.json`, `run-manifest.json`, `run-outcome.json`). Only `resolution-run-completion.json` exists as bytes on the EMR side (10 differing fields, all upstream paths and upstream completion hashes: `artifacts/1/files/0/sha256`, `jobs/0/completionSha256`, `upstreams/0/completionSha256`, `upstreams/0/runDir` and related). For the other four, only hashes of the EMR files exist; **their differing fields were not inspected** and nothing is claimed about whether the data differs. The first `counts` line carries upstream completion hashes in its header, which would explain a difference, but that is an inference.

**Consequence for the videos and report.** Say: Spark at 10K and 50K reads the pinned Hadoop outputs produced locally in November 22 (J09 verified byte for byte against the retained local output); the Hadoop 10K step on EMR re-derived the J11 resolution run, with 7 of 12 files byte-identical; it did not feed Spark in that run. A fully chained Hadoop-to-Spark run on EMR, or Hadoop on YARN, was not done.


## Addendum (2026-11-29): field-level comparison of the J11 run uploaded by runs 32 and 33

Runs 32 and 33 (chain mode) uploaded the J11 resolution run of the EMR node; its files are in each run's evidence download. The pinned run (`run-2b88cebfc12455849c504f4a259c4def`, from the `scale-inputs/c10k` prefix on S3) has 17 files; the EMR upload has 12 because the 5 `.crc` checksum files are excluded on purpose. Each file was compared by sha256, and the five that differ were compared field by field (JSON paths), for both runs.

- **Byte-identical (7):** the data tables of the resolution job (`researchers`, `membership`, `authorships`, `derived-decisions`) and the `_SUCCESS` marker.
- **Different (5), and the exact fields, identical in run 32 and run 33:**
  - `run-outcome.json`: `endedAt`, `startedAt`, `jobs[0].jobId`, `peakWorkDirBytes`, `resolutionRunCompletionSha256`.
  - `run-manifest.json`: `configuration.path`, `configuration.sha256` (the j11 configuration is regenerated for the work directory), `policyFile`, the `runDir` of five upstream slots, `startedAt`, `treeStatement`.
  - `resolution-run-completion.json`: `completionSha256` of the job and of three upstreams, `runDir` of five upstreams, and the sha256 of one artifact file (the `counts` file below).
  - `ResearcherResolutionJob/output/job-completion.json`: `files[1].sha256` (the hash of the `counts` file).
  - `ResearcherResolutionJob/output/counts/part-r-00000`: one line, three fields `header.upstreams[0|2|3].completionSha256`.
- **Reading:** none of the five differences is a data table or a count value; they are the digests of upstream completion files (the upstream runs were produced by a different jar build and on a different path, so their completion files differ), paths, times, a job id and the provenance string. The four upstream runs themselves are not compared in this addendum (only the resolution run is), and the equality of data tables says nothing about the other stages' tables beyond what the Hadoop rehearsal receipts already record.
