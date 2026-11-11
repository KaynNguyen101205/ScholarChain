# Record 536: hadoop-engineer 5A-HE-B2-PIPE — local J01/J02 committed; J03 REFUSED INPUT_LIMIT_EXCEEDED (human order 521 §3): BLOCKED-ON human

Stored by the orchestrator. Order `532`. Local only (empty network namespace, JDK 17); no AWS, no network; no code or bound change; run root git-ignored `modules/hadoop/target/5a/b2-pipe/run-01/`.

**Orchestrator verification (observed):** `exits.txt` — prechecks ok; export 0; dblp 0; source 0; identifier 2 ("STOP: identifier did not succeed"); gates 0; inputs unchanged; tree state unchanged. J01 `run-5ab2…0d01` run-completion.json `249c7a6f44eaa9ec…`; J02 `run-5ab2…0d02` source-run-completion.json `d91f0f39f027ce72…`; J03/J04 `run-5ab2…0d03` run-outcome.json `f2a5b11781796163…`: `outcome REFUSED`, `exitCode 2`, `refusalCode INPUT_LIMIT_EXCEEDED`, detail "the consumed upstream files hold 90265026 bytes, above maxInputBytes 67108864", `manifestWritten false`, `identifierRunCompletion NOT_STAGED`. DBLP input = the registered private 100-record REAL_RESERIALIZED export `dblp-prefix-sample-v2-reserialized-100` (sha256 f0e835bb…, observed); OpenAlex input = b2 minimized e510bfc4… (5,382 lines). No candidate run exists, so human order 521 §4 (review package) cannot proceed.

**Measured (owner):** J01 100 records in/accepted, 0 rejects, 314 mentions; J02 5,382 in/accepted, 0 rejected — works 5,382, mentions 20,161, assertions 136,052 (89,806,304 bytes), associations 40,731; J03 consumed bytes 90,265,026 = J01 works 271,655 + J01 mentions 187,067 + J02 assertions 89,806,304 (134.5% of the 64 MiB bound; assertions alone exceed it). J02 at ~2.4% input headroom and 61.7% of its work-dir bound.

**Discrepancy noted (owner):** the order's "export used for the committed 4E demo" — the 4E demo used the tracked 10-record subset; the owner used the one registered private 100-record export as human order 521 §3 names it (the 10-record subset is contained in it). Also the DBLP driver's only policy label is `dblp-slice-v2`.

**Options for the human (owner's proposals; none done):** (a) an approved raise of J03 `maxInputBytes` (≥ 90,265,026 bytes; a hadoop code/parameter change with review — the candidate run's own 64 MiB `maxInputBytes` and `maxPairsTotal` 5,000 are untested on this input and may refuse next); (b) partition the b2 records into smaller J02 inputs, each with its own chain (dataset-engineer derived artifact, human authorization); (c) stop.

## Owner report (verbatim)

## 5A-HE-B2-PIPE (order 532): the chain stopped at J03 because the input bound refused it

J01 and J02 committed, and their gates accept them. J03/J04 was REFUSED before any job ran, with `INPUT_LIMIT_EXCEEDED`, so no candidate run exists. I stopped there as the order requires. I changed no code and proposed no bound change. Nothing ran on AWS or the network, and no background command is still running.

**The refusal, exactly as recorded:** "the consumed upstream files hold 90265026 bytes, above maxInputBytes 67108864". The bound is J03's 64 MiB default. Measured breakdown:

| Consumed file | Bytes |
|---|---|
| J01 `works` | 271,655 |
| J01 `mentions` | 187,067 |
| J02 `assertions` (136,052 lines) | 89,806,304 |
| Total | 90,265,026 |

- The total is 134.5% of the bound, 23,156,162 bytes over.
- J02 `assertions` alone exceeds the bound.
- The refused run directory holds only `run-outcome.json` (sha256 f2a5b117…e6) and `jvm-tmp/`. The outcome has `manifestWritten` false, completion NOT_STAGED, and peak work-dir 0.

**Input: one discrepancy with the order.** The order says the private 100-record export was the one used for the committed 4E demo. The tracked evidence says otherwise: the 4E demo (`phase-4e/tools/candidate-demo.sh`, `raw/demo/dblp.out.txt`) used the tracked 10-record subset `datasets/samples/dblp-real/dblp-real-sample.xml` (sha256 93917f5d…). That subset appears byte-identically inside the private export. Per human order 521 §3 I used the one registered private 100-record REAL_RESERIALIZED export, from manifest entry `dblp-prefix-sample-v2-reserialized-100`:
- path: `/home/namkhanh/ScholarChain/datasets/cache/derived/dblp/2026-10-03-policy-v2/dblp-prefix-sample-v2.reserialized-100.xml`
- sha256 f0e835bbf6cda506856fb2f66f00aaa97eb8f903e16ff381d9fb719b4cdeb41d, 37,944 bytes, 100 records
- It is also the export the b2 strata were drawn from.

**Pre-checks (all passed):**
- OpenAlex minimized file: sha256 e510bfc4…0d, 32,761,464 bytes, 5,382 lines.
- Provenance sidecar: sha256 cfa0cdb7…4b, 5,382 lines. Its `workId` equals the record's bare W id on 5,382 of 5,382 lines.
- Config `demo-a.conf`: sha256 53135da6…49, the same as record 05's base run.
- All inputs had identical hashes after the run.

**REAL_API_SAMPLE is accepted.** It is one of exactly two `SourceEvidenceClass` values (`SourcePipeline.scala`). The identifier and candidate readers pin {REAL_API_SAMPLE, SYNTHETIC} (`SourceEvidencePinSpec`). J02 ran with it, and the outcome rule accepted it.

## Runs
- **Run root (git-ignored):** `/home/namkhanh/ScholarChain/modules/hadoop/target/5a/b2-pipe/run-01/`. It is fresh, and no existing run or evidence directory was touched.
- **Base and tree:** base f4771b29d61f7a14d4fd60b98971f00265a47e19. The runs used the uncommitted working tree:
  - code diff (`git diff HEAD -- modules/core modules/hadoop build.sbt project`) sha256 6368682059ed82bf…;
  - porcelain status sha256 9ae07b3c…;
  - both values were unchanged after the runs.

1. **J01 (LocalPipelineRunner).**
   - RunId `run-5ab20000000000000000000000000d01`, snapshot `2026-10-03`, REAL_RESERIALIZED, policy `dblp-slice-v2` (the driver's only label), reducers 2. Exit 0, SUCCEEDED, COMMITTED, pairs published.
   - `run-completion.json` sha256 249c7a6f44eaa9ec8bd53a25fb3676653d94b0b21ebe80b2de82cb397d748289.
   - Job completions: DblpExtractJob 7df829b2…, PublicationTeamJob f2f2ed09…, CoauthorPairExpansionJob 85f15233….
   - Counters:
     - Ingest INPUT 100, ACCEPTED 100, DUPLICATE 0, **rejects 0**; RECORD_TYPE_inproceedings 100.
     - PUBLISHED_WORKS 100, MENTIONS / PUBLISHED_MENTIONS 314.
     - DOI_POPULATED 49, DOI_NOT_SHAPED 50, MULTI_DOI_WORK 1, AUTHOR_ORCID_ASSERTIONS 48, LINK_VALUES_INSPECTED 103 / DOI_SHAPED 51.
     - TEAMS 100 (26 solo), max team 21; EMITTED_PAIR 666 (pair budget 666).
   - Peak work-dir 1,344,400 bytes.
2. **J02 (LocalSourceRunner).**
   - RunId `run-5ab20000000000000000000000000d02`, snapshot `openalex-venue-year-2026-11-11`, OPENALEX, REAL_API_SAMPLE, explicit `openalex-slice-v1`, reducers 2. Exit 0, SUCCEEDED, COMMITTED, published.
   - `source-run-completion.json` sha256 d91f0f39f027ce7266079c5c43b206f297165106820c82baaa3ac557e6d63d01: input 5,382, accepted 5,382, **rejected 0**, DUPLICATE 0.
   - Published records: works 5,382, mentions 20,161, assertions 136,052, associations 40,731, institutions 1,022, topics 477.
   - Assertions by kind: ORCID 31,139; OPENALEX_TOPIC 20,796; INSTITUTION 19,935; ROR 19,935; AUTHOR 19,112; WORK 10,764; DOI 10,684; MAG 3,679; PMID 4; PMCID 4.
   - DOI_POPULATED 5,342, DOI_NOT_SHAPED 40.
   - Peak work-dir 165,639,223 bytes of the 256 MiB bound (61.7%). Input headroom against `maxInputBytes` is about 2.4%.
3. **J03/J04 (LocalIdentifierRunner).** RunId `run-5ab20000000000000000000000000d03`, snapshot `2026-10-03__openalex-venue-year-2026-11-11`. Exit 2, REFUSED `INPUT_LIMIT_EXCEEDED`, details above.
4. **Not run:** candidate v1 R=2 (`…0d0a`), the R=1 determinism replay (`…0d1a`), and the gate checks on them. So there are no published candidate parts and no WORK/MENTION counts. The reviewed v2 binding was not exercised.

**Gates.** A read-only probe on the same classpath, exit 0:
- `PublicationGate.openDblpExtract` on J01: ACCEPTED.
- `openSource` on J02: ACCEPTED.
- `openSourceEvidence` (the outcome rule) on J02: ACCEPTED.

## For the orchestrator and the human (proposals only, nothing done)
None of these is authorized. The current runners have no CLI flag for J03 bounds.
- **(a)** A human-approved raise of J03 `maxInputBytes` (it would need at least 90,265,026 bytes). That is a hadoop-engineer code and parameter change with review. The candidate run's own `maxInputBytes` (64 MiB) and `maxPairsTotal` (5,000) are untested on this input and may refuse next.
- **(b)** Partition the b2 records into smaller J02 inputs, each with its own chain. That needs a dataset-engineer derived artifact and human authorization.

Record 05's base-run pattern does not apply until a candidate run exists.

STATUS: BLOCKED-ON
OWNER: hadoop-engineer
WORK ORDER: /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/532-hadoop-b2-local-pipeline-order.txt (human order 521 §3; inputs 528, 530, record 05)
FILES CREATED (all git-ignored under modules/hadoop/target; none tracked):
- /home/namkhanh/ScholarChain/modules/hadoop/target/5a/tools/b2-pipe.sh (run script)
- /home/namkhanh/ScholarChain/modules/hadoop/target/5a/tools/B2GateProbe.java (read-only gate probe)
- /home/namkhanh/ScholarChain/modules/hadoop/target/5a/tools/b2-analyze.py (hash and count summary)
- /home/namkhanh/ScholarChain/modules/hadoop/target/5a/tools/b2-pipe-run-01.console.txt
- /home/namkhanh/ScholarChain/modules/hadoop/target/5a/b2-pipe/run-01/** (runs, logs, exits.txt 7b2f9b53…, inputs.sha256, sidecar-alignment.txt, tree-state-before/after.txt, gates.out.txt cb513160…, analysis.txt, classpath.txt 2dae3c62…)
FILES MODIFIED: none
COMMANDS RUN:
- `bash modules/hadoop/target/5a/tools/b2-pipe.sh run-01`. Inside it:
  - `SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath"`: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`, offline, no network namespace; exit 0.
  - LocalPipelineRunner exit 0, LocalSourceRunner exit 0, LocalIdentifierRunner exit 2. Each ran in an empty network namespace on JDK 17.
  - The script stopped at J03.
- Then the gate probe (exit 0) and `python3 -I -B b2-analyze.py` (exit 0).
- Post-checks (input hashes and tree state unchanged), and `git grep` and reads inside the repository.
TEST RESULTS: `sbt check` not run. No code changed, and the order says to stop on a bound refusal. The working-tree classpath export succeeded (exit 0).
VALIDATION RESULTS:
- Pre-checks: input hashes, sizes and line counts all match, sidecar aligned 5,382 of 5,382.
- J01 and J02 committed with 0 rejects, and their public gates accept them.
- J03 REFUSED `INPUT_LIMIT_EXCEEDED` (90,265,026 > 67,108,864).
- Inputs and the tracked tree were unchanged afterwards.
ASSUMPTIONS:
- The DBLP input is the registered private export. The order's "used for the committed 4E demo" does not match the evidence, as explained above.
- The DBLP snapshot is `2026-10-03`, and the identifier and candidate snapshot is `2026-10-03__openalex-venue-year-2026-11-11`.
- The candidate config is the 4E demo (a) profile (53135da6…).
- `openSourceEvidence` is `private[hadoop]` in Scala. I called it from bytecode, read-only.
RISKS:
- The J01/J02 outputs hold record content (about 150 MB under the run root). Deciding their retention and deletion by 2026-11-26 is a human decision.
- J02 is at about 2.4% input headroom and 61.7% of its work-dir bound.
- After any J03 fix, the candidate run's bounds are unmeasured on this input.
MANUAL ACTION REQUIRED: A human decides how to proceed: (a) an approved J03 bound change, (b) partitioning the input, or (c) stopping. No bound was changed.
BLOCKED-ON OWNER: human (bound decision). Then hadoop-engineer for any bound or code change, or dataset-engineer for any partition artifact.
BLOCKED-ON EVIDENCE: `/home/namkhanh/ScholarChain/modules/hadoop/target/5a/b2-pipe/run-01/identifier.out.txt` (036e002a…) and the identifier run's `run-outcome.json` (f2a5b117…): refusal INPUT_LIMIT_EXCEEDED, 90,265,026 bytes against 67,108,864. Per-file sizes are in `analysis.txt`.
NEXT GATE: Human decision on the J03 input bound or an input partition, then a fresh J03 to J06 run with new RunIds. After that comes the deterministic replay and the gate check.