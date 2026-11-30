# Demo script: retained local evidence

## Main demonstration video (added 2026-11-30)

https://youtu.be/V3u_WQumSrY

a narrated screen recording of about 17 minutes. It was recorded in separate clips and joined: the agent files and guard, the dataset, the Hadoop and Spark evidence of run 39 (read from the stored run files, not rerun in the video), a live read-only query of the run 39 stores, and the cleanup with a resource inventory. It is not a fresh live run of the pipeline, and it contains no elasticity measurement. Production record and file hash: [evidence/demo-video-record-20261130.md](evidence/demo-video-record-20261130.md).

## AWS demonstration videos (status 2026-11-28)

The three demonstrations the course asks for, each rebuilt from the real log of one Ohio run and read over by the owner. A link and a narration file are listed here only after the recording has been played and checked; until then the cell says PENDING. Narration files are generated from the run's own report (`NARRATION.vi.md`, `NARRATION.en.md`), so the numbers a presenter reads are that run's numbers.

| Demonstration | Run | Video | Narration | Status |
|---|---|---|---|---|
| Small real Ohio, full pipeline with the Hadoop chain on YARN | ohio-demo-20261127-25 | PENDING | PENDING | not yet run |
| About 10K works, Spark and R4 (and the Hadoop 10K step if it succeeds) | ohio-demo-20261127-26 | PENDING | PENDING | not yet run |
| About 50K works, Spark and R4 | ohio-demo-20261127-27 | PENDING | PENDING | not yet run |

What each video shows and what it does not: the driver stages in order, the EMR steps and their results, the readback checks and the REST demo (small run only), and the teardown check. It does not show elasticity (one fixed node), a model-generated answer (the gateway uses fixed rules), or a recovery example. The Hadoop stages at 10K run as one local runner on the EMR node, not as YARN, and at 50K Hadoop ran locally outside AWS; the narration says which. The video is rebuilt from the log, with waits over 8 seconds shortened and flagged on screen; a live screen recording made while the driver runs is an equally valid source and does not exclude this one.


Local documentation candidate. This script presents existing artifacts and the existing recording. It authorizes no fresh run, upload or deployment. The primary course requirement for an integrated AWS demonstration remains unfulfilled by this local evidence sequence.

## Preparation without execution

Use [architecture](architecture.md) for the system map, [data lineage](data-lineage.md) for run identities, [evaluation](evaluation.md) for aggregate results, and [service limits](service-limits.md) for limits. Confirm that any screen shown contains only permitted public sample or redacted aggregate evidence. Exclude P16 gold, pair rows, neighbor lists, private locators and credentials. Do not open raw evidence folders live without a reviewed display allowlist.

The sequence below is a proposed approximately four-minute presentation; timings are editorial estimates, not an observed rehearsal. There is no newly recorded full-project demo.

| Segment | Display | Suggested narration | Evidence status |
|---|---|---|---|
| 0:00-0:35 | Architecture diagram and scope label | "ScholarChain separates offline data processing from bound request-time retrieval. The following are retained local results from different compositions, not one end-to-end AWS run." | Documentation prepared; presentation not recorded. |
| 0:35-1:20 | Public DBLP sample registration, pinned r2 command and redacted result summary from the existing sample draft | "This packaged Java 17 runner processed the registered 3,513-byte sample through J01, J07 and J08. The retained output has 10 teams and 38 pairs. It stops before J09, J11 and Spark." | Historical local smoke; do not execute the command during this sequence. |
| 1:20-2:00 | Lineage graph rows for b22/4e2 with their windows | "Separate local graph runs produced 280 and 14 edges, with R4 coverage 280/280 and 14/14. Those receipts do not describe the preceding ten-record runner execution." | Real local producer evidence, AQE off; no cloud claim. |
| 2:00-2:30 | Single b24 localized-reader aggregate | "One P7-localized COMMUNITY_WINDOW unit was read successfully by unchanged P8 code: 27 checks, one matching row and 1,688 reference-identical summary bytes." | Fake-port/local unit only; no embedding/loading claim. |
| 2:30-3:10 | Degree C1d outcome table, not private answers | "Local tests withhold tampered bytes and prevent a retired handle from releasing an answer. The accepted scope is one process with a fixed clock for M-2; durable restart and official benchmark results are not shown." | Retained local synthetic integration; no new HTTP request. |
| 3:10-4:00 | Evaluation aggregate and outstanding work | "The prospective 120/80 split is pair-disjoint and verified; no new held-out scores are available. Integrated AWS, scale, elasticity and fresh-clone reproduction remain separate required evidence." | Aggregate receipt only; no protected rows or scoring. |

## Required live demonstration videos (PENDING)

These three recordings are the primary requirement. None exists. Each link is filled in only after the recording is verified to contain the query and the evidence listed in [demo status](demo-status.md).

| Demo | Link | Verified |
|---|---|---|
| Small real Ohio | PENDING | No |
| About 10K real works | PENDING | No |
| About 50K real works | PENDING | No |

Per-video outline, following the rubric's "Demonstration requirements" (22 items): (1) repository and ownership map, role file, guard probe (`bash .claude/hooks/test-guard.sh`), validator (`bash .claude/hooks/validate-agent-files.sh`); (2) manifest and samples; (3) Hadoop counters and Spark outputs of that run; (4) Neptune, DynamoDB and S3 Vectors reads; (5) `POST /v1/query`, then the evidence and explain endpoints, including one unsupported-claim refusal; (6) elasticity dashboard with scale-out and scale-in, one failure and recovery; (7) teardown and resource inventories. Items 4 to 6 are steps that cannot be recorded until a deployment exists.

## Optional separate emulator clip

Play the existing **44-second** `hq-coordination/emulator-bonus/emulator-demo.mp4`, SHA-256 `9e39c8cff001f7e368809705e5eb08b4128c850fd962f79874c3e7fd91dcc66d`, only where audience access and use are approved. It is the recorded repeat, not the initial run. HQ reports the course-demonstration upload is Private at https://youtu.be/33kcBaAv-w0; a Private URL alone does not establish instructor/TA access. The separate 7-second recording-tool test is not application evidence.

Use the existing English report (external retained evidence, not bundled: ../../emulator-bonus/report.md) with the following retained P13 clarification. The cast navigation points are 6.519 s start, 8.239 s version, 10.270 s loopback/auth setting, 11.348 s health, 12.851 s versioned bucket, 21.708 s refused endpoint override, 23.211 s transport experiment, 30.792 s identity/results, 32.807 s raw CLI error, 35.808 s limits and 42.871 s shutdown. These are approximate MP4 navigation times: the cast capture is 42.9 seconds and the rendered video 44.0 seconds.

Narration: "This is the unchanged freeze-5 AwsCliTransport using real AWS CLI against an isolated loopback emulator. A conditional PUT succeeds, version-specific GET returns matching bytes, and a conflicting conditional write is rejected with 412 while the original remains current. This tests transport behavior only. TLS certificate verification and emulator authentication are disabled; no IAM, real S3, remote bootstrap, IMDSv2 or EMR behavior is demonstrated."

Initial endpoint was `https://127.0.0.1:35217`; recorded repeat used `https://127.0.0.1:46045`. Initial results are under `/home/namkhanh/ScholarChain-p13-evidence/2026-11-18-emulator-demo/`, inventory SHA `0771240609a8d5af425c03ef4be89fff502eb410ef4937e2d285ade9feeecfd3`. Recorded-repeat evidence is under `/home/namkhanh/ScholarChain-p13-evidence/2026-11-18-emulator-video/`, inventory SHA `f9d82494264efc0420b17448d18706da93c6bf551771c2cfea9900df4971b7d3`.

**Existing report correction to retain:** its sentence that both runs returned the same VersionId is not supported by a new two-results.json comparison in this task. Present the table's VersionId as belonging to the initial experiment; each run's identifiers are documented separately and treated as opaque. Do not infer deterministic AWS version generation. The report's older navigation prose does not supersede the cast timings above. No existing pinned report was rewritten here.

## What still needs footage or execution evidence

- No recorded full four-minute sequence or verified clean-clone reproduction is supplied.
- No live integrated ScholarChain request on AWS, required two-scale experiment, bounded elasticity or real vector ingestion/retrieval footage is supplied.
- No new held-out evaluation metrics are available to narrate.
- The evidence directory previously checked by HQ had no videos before the approved single repeat. Footage elsewhere is unknown; do not request or perform a duplicate recording without checking existing authorized material.
- Final demo audience permissions, Teams submission and final-release selection need their own evidence. The optional emulator bonus, TA CSV email and main project assignment are distinct deliveries.

Any future live demonstration must use the [runbook](runbook.md) and exact approved attempt, with receipts retained even on failure. Do not replace a failed live attempt with historical output while presenting it as live.

## Portable candidate scope

Historical hashes identify source artifacts, not this relocated successor. External evidence locators are provenance references, not bundled runnable inputs. See [candidate provenance](candidate-provenance.md) for current reporting deltas and pending release verification.
