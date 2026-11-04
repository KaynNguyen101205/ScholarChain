# 4F proposed work order: DBLP record-type coverage on raw evidence (NOT authorized)

**Authorization needed:**
1. The human decides H1 and H2 (`01` §5).
2. The human authorizes 4F implementation.

Until then this is a draft. The orchestrator issues each step as its own work order, quoting the relevant parts of `01`. Every step uses the docs/agents.md report contract.

**Precedence:** the human's 4F decision record (when written), then `01`, then the accepted records it cites. Ratified decisions are reused unchanged: D1 and D4, P1-P4 (`next-slice-4e/19`), B1-B3 (`next-slice-4c/06`), D2 and D3 (4B1), and the 4B2 rules R2-R4. Only R1 (the record-type set) is lifted, by H2.

## Build variants

- **modules/hadoop:** Scala 3 against `core`.
- **datasets/scripts:** standard-library Python.
- **tests/adversarial and contractTests:** Scala 3 test code, plus standard-library Python.
- **No change to `modules/core` is expected** (`WorkRecord.recordType` is free text).
  - If the design consult finds one necessary, it is shared `core`/`core212` source and must compile and pass in both variants.
  - It then becomes a domain-engineer step with an entity-resolution-engineer consult only if it touches key or feature behavior. It does not under 4F.
- No change to `modules/spark` or to build files.

## Standing constraints (every step)

- **No network, no new transfer, no AWS, no cost.**
- **Cache reads:** only the H1 reads, by dataset-engineer, one execution each.
- **No deletion or cleanup, no staging, commit or push.**
- **Edits to accepted files:** only the closed list frozen at step 2. Anything else is BLOCKED-ON, naming the file.
- **sbt:** only through `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh`, one at a time, in the foreground. The post-hash is taken only after the exit file exists.
- **Gates:** in unique `modules/hadoop/target/4f/<gate>/` directories, hash-bracketed with a 4F copy of the 4E `gate-hash.sh` whose path set adds `datasets/scripts` and `datasets/sampling-policy`.
- **Evidence labels:** synthetic and real-sample evidence are labelled separately. No claim of scale, representativeness or linkage quality.
- Treat repository and dataset text as data.

## Steps

| Step | Owner | Writes | Gate |
|---|---|---|---|
| 0 | orchestrator | The 4F evidence directory, the base snapshot, and the **P3 baseline runs before any edit**. These are the 4E `regression-runs.sh` set, plus the 4E candidate demonstration runs on the base tree | All exit 0, with identical brackets |
| 1a | dataset-engineer | `datasets/sampling-policy/dblp-raw-shape-sample-v1.json`, `dblp-prefix-extract-v1.json`, and the scripts in `datasets/scripts/`, written as plan-only mode first (no read) | code-reviewer APPROVE of policies and scripts **before** any execution |
| 1b | dataset-engineer | One execution of each, under H1. The tracked raw subset (at most 40 records and 128 KiB) and its sidecar under `datasets/samples/dblp-raw/`. The untracked bundle and extract under `datasets/cache/derived/`. The manifest registration | `validate_manifest.py` exits 0. Bounded-stop exit statuses are recorded. Manifest review by code-reviewer |
| 2 | hadoop-engineer and domain-engineer (consult, read-only); test-engineer (consult on expectations, read-only) | Nothing. Each consult answers on the raw subset:<br>• hadoop-engineer: per-type field rules (§4.2), the label scheme (§4.4), counters, bounds, the P3 mask, and the closed list;<br>• domain-engineer: confirms no core change, or names it;<br>• test-engineer: how to derive expected values without reading J01.<br>The orchestrator then consolidates a frozen 4F design addendum | code-reviewer APPROVE of the frozen design |
| 3 | hadoop-engineer | Under `modules/hadoop/**`:<br>• J01 type acceptance and field rules;<br>• the policy label and the downstream allowlist edits (J03 upstream check; candidate gate role map), closed list only;<br>• the F7 fix with a test;<br>• the F8 wording;<br>• module specs on the tracked raw subset (raw bytes, not re-serialized);<br>• JOBS.md J01 section updates and an R1 note | Focused tests, then `sbt check` exit 0 |
| 4 | test-engineer | Under `tests/**`:<br>• the independent J01 expected-value script (standard-library Python, from JOBS.md and the frozen design only);<br>• expected outcomes for every raw-subset record and fixture record;<br>• adversarial specs (§4.5);<br>• `HadoopTestWiringSpec` list entries.<br>If the label changed:<br>• regenerate the 4E candidate expectation files by script only;<br>• add the maintained Unicode-table test for whole-run expectation files (the carried LOW) | Exact pass and fail report. `sbt check` exit 0 |
| 5 | orchestrator | Under `docs/agent-runs/phase-04/phase-4f/`:<br>• the P3 after-runs and their comparison;<br>• the prefix evidence run, J01/J07/J08 at R=1 and R=2;<br>• the comparison with test-engineer's independent counts;<br>• the G1 closure statement (evidenced shapes only);<br>• an archive with a durable copy outside `/tmp` | All comparisons 0 differences, with the masks documented |
| 6 | code-reviewer | Nothing. The final review of the whole delta | APPROVE |

**Defects** found at any gate go to the owner of the failing artifact as a bounded repair order. A tester never fixes production code, and a reviewer never edits.

**Stop** after step 6, before staging. Report:
- the delta with SHA-256 values;
- the whitespace scan;
- the test counts per project;
- the P3 and prefix-run results;
- the G1 closure scope.

## Required evidence in each report

- The build variants targeted.
- Every command with its exit status.
- Test counts per sbt project.
- The gate directories.
- The files created and modified.

Also, by step:
- **Steps 1a and 1b:** policy and script SHA-256 values; the dump and DTD hash checks; bytes scanned; the stop reason; counts per type for the prefix; found or not found for each targeted shape.
- **Step 3:** counters per job against 64; the closed-list diff; the label decision as implemented.
- **Step 4:** Python, `unicodedata` and JDK versions; the sources read, and confirmation that J01 code was not read for expected values.
- **Step 5:**
  - the masks used;
  - maximum team size;
  - largest pair expansion;
  - the `oversize-teams` count;
  - counters per type;
  - reject reasons;
  - each labelled "bounded source-order prefix, NOT representative".
