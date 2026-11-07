# 4J plan addendum 2: dispositions of review 02 (orchestrator)

**How this addendum works:**
- It supersedes the passages of `03`, `04` and `06` named below. No earlier record is rewritten.
- Where this addendum differs from `02`-`06`, it governs.
- **All findings of `07` are accepted.** The orchestrator re-verified N2, N3, N4, N6 and INFO-2 against source.
- **The `c356db2` message body (reviewer's manual action):** the orchestrator ran `git log -1 --format=%B c356db2` in this planning stage. Lines 9-12 read verbatim, ending: "Manual / after-exit cleanup was pending when record 20 was written. The owner / subsequently reported that the check, apply and final verification / each returned ALL PASS." The quotation in A-6 of `06` matches.

## B-1. The complete 4J-0 work order and gate (N1, N5 and INFO-1; replaces A-2, A-3(a) and A-3(d) of `06` and `03` §4 items 1-4)

### Who writes what

**test-engineer, under `tests/**`:**
1. **R4, the mechanism test**, written first.
   - **Pre-fix step:** run it against the unhardened `regularFiles` and record the result. If it never throws within 1000 trials or 60 s, the mechanism is reported as still INFERRED.
   - **In the suite:** it stays in, bounded at 1000 trials **and** 10 s.
   - **Logging:** it writes an `ADVERSARIAL-MEASURE` line with the trial and vanish counts.
   - **Deletion:** it deletes **only the tree it created inside its own `freshWorkDir`**. This is a stated, narrow exception to `AdversarialHadoopSupport.scala:11-12`, which says these tests never delete directories. The exception is documented in the spec's header.
2. **Hardening** of every test-engineer site in the inventory (B-2) that is classified EXPOSED:
   - A walk or listing that meets a vanished entry counts as "not settled" and is retried, or a visitor continues on `visitFileFailed` **and** `postVisitDirectory`.
   - **Unexpected exceptions are recorded, with their stack, in `problem` and in the `ADVERSARIAL-MEASURE` line.**
   - **The :176 message is corrected** so that it no longer blames J08 when the throw came from the seam.
   - **Every existing assertion is kept.** No assertion is removed, weakened or loosened in tolerance.
3. **R3, the stack capture:** a temporary, uncommitted debug variant, run before the hardening if the human authorizes the runs.

**hadoop-engineer, under `modules/hadoop/src/test/**`, by a separate order:**
- classify the 15 module-local sites (B-2);
- fix every EXPOSED site under the same rules, or record a reasoned exemption.

### Pinned tree

**Every gate-of-record run** uses one tree. Under `modules/`, `tests/`, `project/` and `build.sbt`, it equals HEAD plus the 4J-0 test changes **of both test-engineer and hadoop-engineer**, both landed before the first gate-of-record run.
- A path-set SHA-256 snapshot is taken before and after each run.
- **Exempt from the pinned tree:** the R4 pre-fix run and R3, which by design run on a different tree. They are recorded as such.
- **4J-B**, the first stage that writes outside `tests/**` and `modules/hadoop/src/test/**`, starts only after the gate-of-record runs.

### The gate of record, in this order

1. R4 is green on the hardened code.
2. **R1:** the isolated `DblpFinalizationBreachAdversarialSpec` runs 20 consecutive times, bounded at 50 runs or 60 minutes, **stopping at the first `*** FAILED`**.
3. **3 consecutive green `sbt check` runs, each run alone (G-1).**
4. `code-reviewer` APPROVE of both orders' changes.

### A red gate-of-record run

The runs stop at once, and the red run is classified under G-2 and recorded.
- **The count does not reset by rerunning.** 4J-0 returns to triage, and a new attempt needs a new, recorded order.
- **At most one such re-attempt** is planned. A second red result goes to the human.

### The stress run S-1

S-1 is **one** `sbt check` alongside the dataset suite, run **after** the gate-of-record runs and labelled "stress run, not a gate of record". It is the sole exception to G-1.
- **If S-1 is red,** it is classified and reported, and **the human** dispositions it before 4J-0 is accepted.

### Risk carried

R4's deletion loop adds IO load to the hadoop suites, which run in parallel in one JVM (`03` K7). It is bounded by the 10 s cap, and its effect is watched in the gate-of-record runs.

## B-2. The inventory, widened (N3; replaces A-3(b) of `06`)

**The inventory covers more than the `Files.walk` and `Files.list` sites of A-3(b), which stay listed.** It also covers:
- every `Files.walkFileTree`;
- every `Files.newDirectoryStream`;
- every Hadoop `listFiles` and `listStatus` in test code;
- **every per-entry read** (`Files.size`, `readAttributes`, `readAllBytes`, `Files.lines`) **of a path obtained from a walk or listing of a live run directory**, as defined in A-3(e) of `06`.

**Known EXPOSED sites added, both owned by test-engineer:**
- **`DblpFinalizationBreachAdversarialSpec.scala:94`** (`FillBeforeFinalCheckControl.walk`). It overrides `visitFileFailed` but **not** `postVisitDirectory`, and it is on the K2 path through `settledTotal` (`:55-56`) and `:80`.
- **`DblpFinalizationBreachAdversarialSpec.scala:161`**, `Files.size` over the entries of `files(run.runDir)`. These can include `hadoop-tmp` entries that cleanup is still deleting.

**Method:** each order builds its final list by grep over its own tree for all the patterns above, and records the command and its output. Every hit is classified EXPOSED or NOT EXPOSED, with a reason.

## B-3. Export parity and provenance, made measurable (N2; replaces the A-5 wording of `06` and `04` §5 criterion 5)

**The run-variant field set.** The 4J-A design freeze must list, as a closed set, every export and manifest field whose value depends on the run rather than the input. At minimum:
- `RunId`;
- every `job-completion-v1` and `run-completion-v1` SHA-256 or digest that covers a RunId or a path;
- every path-derived value.

The set is frozen with the design, and code-reviewer checks it.

**The preferred design:** the export manifest separates **run-invariant content** (table names, schema versions, row counts, partition list, per-table SHA-256 of the data files, evidence class, snapshot, policy versions) from **run-variant provenance** (upstream RunIds, completion digests, the commit).

**The comparison:**
- **Criteria 5 and 13** compare the run-invariant content **byte for byte**.
- They compare the run-variant provenance **only for shape**: present, well-formed, and pointing to the producing upstream run.

**Criterion 13** is assigned to **test-engineer at stage 4J-E**, because it needs the 4J-D fixture.

**Provenance in the fixture sidecar (criterion 14, reworded).** The sidecar **keeps** the provenance CLAUDE.md requires:
- the source record (S2's registered sample ID and SHA-256);
- the producing run ID;
- the producing commit;
- the policy and schema versions.

It **may not** contain an absolute local path: no repository root, no home directory, no `/tmp/`, and no value that begins with `/`. Paths are repository-relative.

## B-4. The ORCID portfolio wording (N4; replaces the finding-10 part of A-6 of `06`)

**The governing record is `phase-4f/58-human-commit-authorization.md:46`:** "OpenAlex, Crossref and ORCID are the planned three datasets beyond DBLP, and a replacement is needed only if one stays unavailable." It supersedes `phase-4f/56` §4.1, "the third dataset is undecided".

**So, for N2:**
- **ORCID is the planned third dataset.** N2 is blocked on DEC-3, together with the missing retained input (`02` §3).
- **The alternative,** a replacement for ORCID if it stays unavailable, is a human decision that **amends** `DEC-1-PORTFOLIO` and its `candidate_scope` (manifest :42-46). It is not a choice under DEC-1. A replacement source, such as OpenCitations at README :443 or Semantic Scholar at :447, would then need its own acquisition order and manifest entry.

## B-5. Raw-extract acceptance, if D-J2 (ii) is chosen (N6; adds criterion 15 to `04` §5)

**Criterion 15** applies only under (ii). `phase-4f/39:47` records raw-extract J01 runs as "not validated as downstream inputs in 4F", so J09 under (ii) is the first DBLP-pipeline consumer to validate one. Criterion 15 has three parts:
- J09 accepts a `REAL_RAW_EXTRACT` upstream, namely a DBLP pipeline run over the tracked S1 raw subset `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`.
- It records `REAL_RAW_EXTRACT` in the manifest.
- The Spark reader accepts the result.

**The refusal set is stated and tested:**
- any class outside {`REAL_RESERIALIZED`, `SYNTHETIC`, `REAL_RAW_EXTRACT`};
- an upstream whose own completion records a different class;
- mixed classes across the J01, J07 and J08 runs read together.

## B-6. Attestation label (N7; amends A-6 of `06`)

The sentence "This planning session has not [seen the C.4 (b) material]: its transcript began after I6" is **the orchestrator's own account.** No independent record verifies it.

## B-7. Counter source and the duplicate case (INFO-2; amends A-1 of `06`)

**The counter source.** J08's `DUPLICATE` is read from the upstream `run-outcome.json` `jobs[].counters` (`PipelineDriver.scala:1016-1022`).

**The adversarial "duplicate lines" case** must rewrite the J08 `pairs` file **and** its `job-completion.json` and `run-completion.json` digests consistently. Only then does it reach the new A-1 refusal, rather than the existing completion SHA-256 check. It names the reason it expects, and that reason is frozen in 4J-A.

**A second case** tampers only the `pairs` file. It asserts the **existing** completion-digest refusal, which proves that order.

## B-8. D-J5 widened (N5 (f); replaces `04` §6 D-J5)

**D-J5.** The human is asked to:
- ratify gate rules G-1 to G-3, as amended by `06` A-3(e) and B-1;
- authorize **the test-engineer 4J-0 order and the hadoop-engineer 4J-0 order**, each under its own work order;
- authorize **the single labelled stress run S-1**;
- authorize the R1 and R3 runs that the 4J-0 gate needs.

## Consolidated view of `04` §5 after both addenda

| # | Criterion | Defined in |
|---|---|---|
| 1 | Count reconciliation: works = J01 `PUBLISHED_WORKS`; `authorships` = the J07 `authorships` line count; teams = J07 `TEAMS`; pairs = `EMITTED_PAIR` = the `pairs` lines = `emittedPairs`. J09 refuses `DUPLICATE` ≠ 0 | `04` §5, `06` A-1 and A-9, B-7 |
| 2, 3, 4 | Provenance on every row; partitions; mention level only | `04` §5 |
| 5 | Determinism over the run-invariant content | `04` §5, B-3 |
| 6 | Fail closed | `04` §5 |
| 7, 8 | The contract in both variants; Spark reads without collecting | `04` §5 |
| 9 | Adversarial cases, including the two duplicate and tamper cases | `04` §5, B-7 |
| 10 | `sbt check` under G-1 to G-3; 4J-0 accepted first | `04` §5, `06` A-2, B-1 |
| 11, 12 | `JOBS.md` contract; design and final APPROVE | `04` §5 |
| 13 | Fixture parity (4J-E, test-engineer) | `06` A-5, B-3 |
| 14 | No absolute paths; full provenance in the sidecar | `06` A-5, B-3 |
| 15 | Raw-extract acceptance, under D-J2 (ii) only | B-5 |
