# 4J plan review 02 (code-reviewer, work order 4J-PLAN-REREVIEW): REQUEST_CHANGES

**Stored by the orchestrator.**
- **Review target:** `06-addendum-1.md`, read with `00`-`05`.
- **Verdict:** REQUEST_CHANGES.
- **Reviewer's report contract:**
  - STATUS: COMPLETE;
  - FILES CREATED: none, FILES MODIFIED: none;
  - COMMANDS RUN: none (no shell; Read, Grep and Glob only).
  - The reviewer states it read no `datasets/cache/`, no raw `*.out.txt`, no `~/.claude` and no archive path.

The dispositions are in `08-addendum-2.md`. Before accepting the findings, the orchestrator re-verified N2, N3, N4, N6 and INFO-2 against source.

## Closure of the review-01 findings

| Finding | Status |
|---|---|
| 1, 2, 4, 6-9, 11-15 | **CLOSED.** Finding 6 was checked by consistency only: the reviewer has no shell and could not read the `c356db2` message body |
| 3 | **PARTIAL.** See N1 and N3 |
| 5 | **PARTIAL.** See N2 |
| 10 | **PARTIAL.** See N4 |

**The reviewer's grep** returned exactly the 8 and 15 sites listed in A-3(b), with matching line numbers.

## New findings (as reported)

- **N1. MEDIUM. A-2 and A-3 supersede `03` §4 items 2 and 3 without restating these requirements:**
  - R1's bound and stop rule;
  - recording exceptions with their stack;
  - correcting the :176 message;
  - "every existing assertion is kept".

  Without the bound and stop rule, the gate could be met by rerunning until green.
- **N2. MEDIUM. Criteria 13 and 5 cannot be measured.** RunId-only masking leaves the completion hashes and run-path-derived fields different between runs (`JOBS.md:327, :331`). Two further problems:
  - The sidecar wording could be read as dropping the provenance that CLAUDE.md requires.
  - The parity spec's stage is unnamed. It must be 4J-E.
- **N3. MEDIUM. The inventory grep misses `walkFileTree`.**
  - `DblpFinalizationBreachAdversarialSpec.scala:94` (`FillBeforeFinalCheckControl.walk`) overrides only `visitFileFailed`. That makes it non-compliant with A-3(e), and it lies on the K2 path.
  - `:161`, `Files.size` over walk results, can throw on vanished `hadoop-tmp` entries.
  - The inventory must widen to `walkFileTree`, `newDirectoryStream` and per-entry reads.
- **N4. MEDIUM. A-6 relies on a superseded wording.**
  - `phase-4f/58:46` supersedes `56:77`: "OpenAlex, Crossref and ORCID are the planned three datasets beyond DBLP, and a replacement is needed only if one stays unavailable."
  - A different third source would **amend** DEC-1.
- **N5. LOW. A-2 and A-3 consistency:**
  - (a) "every 4J-0 run" should be "every gate-of-record run";
  - (b) hadoop-engineer writes `modules/hadoop/src/test/**` in 4J-0;
  - (c) S-1 comes after the three runs;
  - (d) a red gate-of-record run needs a rule;
  - (e) the human dispositions S-1 if it is red;
  - (f) D-J5 must cover S-1 and the hadoop-engineer order.
- **N6. LOW. A-4 (ii) conflicts with no accepted decision.** However, `phase-4f/39:47` records `REAL_RAW_EXTRACT` runs as "not validated as downstream inputs". So a criterion is needed for accepting a raw-extract upstream, for example S1.
- **N7. LOW.** The statement "this planning session has not seen C.4 (b)" should be labelled as the orchestrator's account.
- **INFO-1. R4 inside `sbt check` is acceptable.** It must:
  - log trial and vanish counts;
  - delete only its own `freshWorkDir` tree, which is a stated exception to `AdversarialHadoopSupport.scala:11-12`;
  - have the added IO load recorded as a risk.
- **INFO-2. Name the counter source**, `run-outcome.json` `jobs[].counters` (`PipelineDriver.scala:1016-1022`). The "duplicate lines" case must rewrite the completion chain consistently to reach the new refusal, and must name the reason it expects.

## Confirmed by the reviewer

- A-6 is D-8-safe.
- Criteria 13 and 14 respect ownership and module boundaries: a `tests/**` spec in the `hadoop` Test configuration reads the spark fixture as a file only.
- The Scala-boundary statements are intact.
- Nothing exceeds the planning order.
