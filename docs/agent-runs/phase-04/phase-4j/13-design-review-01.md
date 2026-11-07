# 4J-A design review 01 (code-reviewer, work order 4J-A-DESIGN-REVIEW): REQUEST_CHANGES; stored by the orchestrator

**Target:** `12-design-freeze.md`, with `11`, `10`, `00` and the plan.

**Reviewer's report contract:**
- STATUS: COMPLETE;
- FILES CREATED: none, FILES MODIFIED: none;
- no command run;
- no forbidden path read.

## Verified by the reviewer

- **The opener and evidence classes:**
  - `openDblpExtractEvidenceAccepting` is used unchanged (`PublicationGate.scala:869-928`).
  - The `jobs.size == 3` pins are at `:776` and `:893`.
  - The chain inputs are at `PipelineDriver.scala:616-623, :769, :845`.
  - `REAL_RAW_EXTRACT` is confined to the new J09 set, with every existing set unchanged. **Note:** identifier runs have accepted raw extracts since 4H, so J09 is the first consumer of J07 and J08 output from such a run, not the only raw-extract consumer.
- **Count units and multiplicity 1:** `DblpJobs.scala:159-167, :336-337, :511-513`; `StableIds.scala:79-96`.
- **The ChenHW17 trace** matches the tracked S2 run exactly.
- **The `graph-edge-v1` exclusion** is correct (`GraphRecords.scala:1012-1020`).
- **Every hand value matches:** S2 against the XML; S1 against `dblp-types-raw.expected.json` (32, 43, 239, the histogram, 15 zero-author, 13 solo, null year 3/0/0, 13 ORCIDs against 38 `orcid=` lines); the synthetic input recomputed (8, 21, 8, 71, …).
- **M covers every runId.** The empty-table digest is correct.
- **The Scala boundary** is stated, and `checkScalaBoundary` exists.
- **Scope** is within `10`.

## Findings (as reported)

| # | Severity | Finding |
|---|---|---|
| F1 | HIGH | **Fixture ownership drift.** The freeze assigns the `modules/spark/src/test/resources/graph-export*/**` fixtures to hadoop-engineer in 4J-C. But `docs/agents.md` gives `modules/spark/src/test/**` to spark-engineer, `guard-dangerous.sh:91` would block the write, and the plan gives the fixture to spark-engineer in 4J-D (`next-slice-4j/04:56, :72`; `10:46, :96`; `08:88`) |
| F2 | HIGH | **Frozen content lives only in untracked consult reports:** the S1 per-year values, the Spark refusal codes and the criterion-9 adversarial table (`12:355, :443, :501, :402, :255`). The reference "`11`" is also ambiguous between `phase-4j/11` and `next-slice-4j/11` |
| F3 | MEDIUM | **No rule for absent counters.** J07 `TEAMS_ZERO_AUTHOR` and `TEAMS_SOLO`, J08 `EMITTED_PAIR` and `TEAMS` are registered only when they fire. The tracked S2 outcome has J07 counters `{TEAMS:10, TEAMS_SOLO:5}`, so a literal reading refuses S2 |
| F4 | MEDIUM | **The mask path `authors[*]` is undefined for zero-author works:** 15 in S1, 2 in the synthetic input. A strict "must resolve" fails criteria 5, 13 and 15.4 |
| F5 | MEDIUM | **H-D is misleading.** The reused `dblp-seed-works.synthetic.xml` already repeats `orcid="9999-9999-9999-0001"` across two works, and J01 checks ORCIDs only as tokens |
| F6 | MEDIUM | **Criterion 6, "refuses before any write", is silently reinterpreted** by writing a REFUSED outcome after creating the run directory |
| F7 | MEDIUM | **The export root's contents are inconsistent, and there is no allow-list.** Real outputs contain `_SUCCESS` and `job-completion.json`, and the fixture adds `fixture-provenance.json`. The existing gate allows `_SUCCESS` and the completion (`PublicationGate.scala:511-512`) |
| F8 | MEDIUM | **Refusal order:** step 3 needs file contents before the byte bound (step 4) and outside the hash-checked pre-scan (step 5) |
| F9 | MEDIUM-LOW | **Guarantees dropped without disclosure:** I-G15 (chain and line counts bound) and I-G16 (upstream withdrawn just after the commit) (`JOBS.md:916`), and the window between U3 and the commit |
| F10 | LOW | **The UTF-8 against UTF-16 sort trap is not exercised.** The two code points are in different works, and no compared sequence orders them |
| F11 | LOW | **The no-`collect` proof is brittle:** an allow-list of call sites fails on Spark's parallel file listing; the grep misses `tail`, `takeSample`, `lookup`, `reduce`, `fold`, `aggregate` and `treeReduce`, and false-flags local `.head` and `.take`. Use a deny-list, pin the read API or the discovery threshold, and set a small `spark.driver.maxResultSize` |
| F12 | LOW | **The `NOT_MENTION_LEVEL` prefix check is ambiguous.** A substring check would misfire on titles such as "Challenge1:" |
| F13 | LOW | **Stale "called only by `openIdentifierUpstream`" comments:** `PublicationGate.scala:863-868`, `IdentifierPublication.scala:481-483`, `JOBS.md:758, :780` |
| F14 | LOW | **Spark cross-table checks are missing:** works and teams workId sets; `works.authors[].mentionId` in order against `teams.mentionIds`; year agreement |
| F15 | INFO | Use the `WireEnum` pattern, not a Scala 3 `enum`, for the new enumerations. State how the parity spec on the `hadoop` Test classpath locates the `modules/spark` fixture. Limit the core validator to identities internal to the manifest |

**The reviewer's independent S1 per-year derivation** (works/authorships/pairs) appears in `14` §B-2.

**Dispositions:** `14-design-addendum-1.md`. The orchestrator re-verified F3, F5 and F7 against the tracked S2 run and the seed fixture. It also found that the existing gate skips hidden `.<name>.crc` sidecars (`PublicationGate.scala:179`), which bears on F7.
