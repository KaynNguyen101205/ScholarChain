# Phase 4H commit proposal (orchestrator; for the human's review; nothing staged)

**Authority:** `11` (acceptance and order), `12` (the recorded acceptance).
- The exact path list is `13-commit-allowlist.txt`.
- SHA-256 values are in `13-commit-inventory.sha256`, which covers every allowlisted path except itself.
- **Staging, commit and push are not authorized.**

## 1. Totals

| Category | Paths |
|---|---|
| **A.** The accepted 4H delta, exactly `raw-4h-delta-paths.txt`: 13 tracked modifications and 14 new files | 27 |
| **B.** The planning package `docs/agent-runs/phase-04/next-slice-4h/` (`00`-`07`) | 8 |
| **C.** 4H records, tools and gate evidence in `docs/agent-runs/phase-04/phase-4h/`, through `12`, plus the three log summaries, **without** the three raw logs | 398 |
| **D.** This proposal: `13-commit-proposal.md`, `13-commit-allowlist.txt`, `13-commit-inventory.sha256` | 3 |
| **Proposed scope** | **436**: 13 modified and 423 added, 0 deleted |

**Reconciliation with `git status`:**
- `git status --porcelain=v1 --untracked-files=all`, taken before the D files existed, listed **1,050 paths**: 13 modified and 1,037 untracked, nothing else.
- 1,050 = 433 (A + B + C) + 3 raw logs + 614 local 4G files.
- The final allowlist is rechecked against `git status` after the D files are written (§7).

**Category A:**
- **Modified (13):**
  - `modules/hadoop/JOBS.md`;
  - 7 `modules/hadoop/src/main/.../hadoop/` sources: IdentifierCounters (comment only), IdentifierJobs, IdentifierObservations, IdentifierPipeline, IdentifierPublication, PipelineDriver (documentation only), PublicationGate;
  - 3 hadoop test files: CrossrefDownstreamRefusalSpec, DblpRawExtractEvidenceSpec, LocalIdentifierRunner;
  - 2 adversarial specs: HadoopTestWiringSpec, LabelPrescanAdversarialSpec.
- **New (14):**
  - the policy `modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md`;
  - 6 hadoop test files: CrossrefIdentifierRunSpec, EnrichmentPolicyEdgeSpec, EnrichmentTestSupport, IdentifierSourcePairingSpec, LocalEnrichmentReport, LocalEnrichmentReportSpec;
  - 2 adversarial specs: CrossrefEnrichmentAdversarialSpec, EnrichmentCandidateRefusalAdversarialSpec;
  - the generator `expected_crossref_enrichment.py`;
  - 2 expected files: `crossref-enrichment.expected.json`, `crossref-enrichment-vectors.independent.json`;
  - 2 contract files: the vectors and `CrossrefExactIdentifierContractSpec.scala`.
- **No change** to `modules/core`, any `Candidate*.scala` file, the J01/J02 sources, the build, `datasets/**`, or the 4F/4G tools and records.

**Category C:**
- **Records** `00`-`12`, `planning-package.sha256`, and `raw-4h-delta-paths.txt` / `raw-4h-delta.sha256`.
- **Tools:** the 4H copies of the run scripts, `selftest-strict-4h.py`, `compare-enrichment-report.py` (v1) and `-v2.py`, `summarize-log.py`, `package_4h.py`, and the drivers.
- **Gate copies** `gates/h0`, `h1`, `h2`, `h3`, `h3-2`, `h4-r1`, `h5` (including `dev/`), `h6` and `h7`. They hold logs, exit and timestamp files, hash brackets, comparator outputs and command lines, and the three enrichment reports. **No run tree.**

## 2. Excluded

| Excluded | Why |
|---|---|
| `docs/agent-runs/phase-04/phase-4h/gates/h5/h5-check.out.txt`, `gates/h5/h5-focused.out.txt`, `gates/h7/h7-check.out.txt` | **Option (b), `11`.** They contain pre-existing-test ORCID strings. The originals are preserved there and in `target/4h`, and in the review archive. The verified summaries `*.summary.txt` are included (`12` §6) |
| The 614 local 4G run-tree files `docs/agent-runs/phase-04/phase-4g/gates/c5-3/*/*/runs/**` | the human's 4G ruling. Untracked, untouched |
| `modules/hadoop/target/**`: every `4h/` run tree (h0-*, h2, h3*, h4-r1, h5, h6-*, h7, the self-test work directory); all other `target/` trees, `.variants/`, `.bsp/`, `.claude/.last-test-run` | build and run output; ignored |
| `datasets/cache/**` | ignored; never read in 4H |
| The review archive `/home/namkhanh/scholarchain-review-archives/ScholarChain-phase4h-review-20261105T173610Z-cd53f45c.tar.gz` | outside the repository |
| The session scratchpad | outside the repository |

**Checks on the scope:**
- No path in scope matches `/runs/`, `/target/`, `datasets/cache`, `.tar.gz`, `.pyc` or `__pycache__`.
- No path in scope is a symlink or ignored.

## 3. Retention checks on the scope (H-7 and `11`)

**ORCID-shaped strings.** Present only in the 7 artifacts the human approved, and only the 6 approved values (`12` §7):
- documentation examples `1dad02f2…` and `6fe0c90d…`;
- synthetic values `49195fca…`, `6dbdc127…` and `81b490ed…`;
- the checksum-invalid test value `368b9cfe…`.

No other file in scope has one, including all gate copies, the three summaries and the three reports.

**No Crossref title or name text** is in any report or gate copy. Titles and ORCIDs in the reports appear as SHA-256 only.

**Local absolute paths** (`/home/namkhanh/…`) appear in 89 files in scope: sbt logs, classpath and listing files, run stdout. This is the same class the human accepted in 4G, noted for completeness.

## 4. Secret-pattern scan (433 pre-D paths)

There are 2 hits, both expected:
- `10-archive-receipt.md` quotes the AWS documentation example key and the bare private-key header;
- `tools/package_4h.py` contains the scan pattern itself (`github_pat_`).

The core configuration fixtures that also match are unchanged from HEAD and not in scope. Of the D files, this proposal also matches, because it quotes the pattern text above.

No credential is present.

## 5. Whitespace (read-only)

**Method:** the 4F scanner (blank-at-eol, space-before-tab, blank-at-eof) over every new file in scope, scanned whole. `git diff --check HEAD` was run on the 13 tracked files and **exits 0**. There is no `.gitattributes`, and `core.whitespace` is unset.

| Scope | Files | Trailing-whitespace lines |
|---|---|---|
| A. Implementation, tests, policy | 27 | **0** |
| B, D, and C records, tools, summaries and reports | — | 0 |
| C. Captured sbt focused-gate logs | 3 | **276** |

**Other findings:** 0 space-before-tab, 0 blank-at-eof, 0 CR.

**The 3 files** under `docs/agent-runs/phase-04/phase-4h/gates/`:

| File | Lines |
|---|---|
| `h3/h3-focused.out.txt` | 92 |
| `h3-2/h3-focused.out.txt` | 92 |
| `h4-r1/h4r1-focused.out.txt` | 92 |

**Human decision needed:** a whitespace exception for exactly these 3 files and 276 lines, as in 4F and 4G. Their bytes are preserved. `git diff --cached --check` is expected to **fail** with exactly these findings and would be reported as failing.

## 6. Draft commit message

```text
phase-04: add accepted 4H Crossref-to-DBLP enrichment measurement (J03/J04)

Let the exact-identifier runs J03/J04 bind one CROSSREF source run under
its paired policy crossref-slice-v1, through identifier-only gate and
reader paths, and accept the REAL_RAW_EXTRACT raw-subset DBLP run as an
identifier upstream only (derived class REAL_SAMPLE_DERIVED). The
identifier labels exact-identifier-v1 and identifier-run-completion-v1
are unchanged. Candidate runs (J05/J06) still refuse Crossref and raw
DBLP input before any write; no candidate, core, J01 or J02 source
changes.

Add the measurement-only policy dblp-crossref-field-comparison-v1 and a
test-classpath report that compares each DOI-joined DBLP work with its
Crossref record per field (year, title, venue presence, record type,
author count, work-level ORCID set). On the 28 joined works (J1 = 28 of
28 queried, by construction; not a match rate or linkage yield; the
cohort is not representative): no work gains a new value on the five
counted fields, 12 works have a conflicting title or year, and venue
presence is reported separately. Author-level comparison is deferred.

Independent expected values were recorded before the implementation and
matched with zero differences; same-RunId repeats were byte-equal and
reducer counts agreed after RunId masking. The final offline check
passed (contractTests 742, core 1486, core212 1486, hadoop 1542,
sparkAnalytics 5); the dataset suite passed (1191); the manifest
validator output is unchanged (structural PASS, readiness BLOCKED; not a
readiness pass). Strict preservation showed zero problems.

The human accepted the scoped 4H measurement (review archive SHA-256
e2a57a07). Phase 4 remains open. Three raw gate logs holding
pre-existing-test ORCID strings stay out of Git; verified summaries are
included. <whitespace sentence after the human's decision>

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

The message names no external reviewer and has no external-review section.

## 7. Post-write checks (reported by the orchestrator; no new repository file)

After the D files are written:
- the allowlist equals `git status` minus the 3 raw logs and the 614 4G files;
- the inventory verifies;
- the D files add no whitespace, ORCID or unexpected secret finding.

## 8. Decisions needed before staging

1. The whitespace exception for the 3 files and 276 lines (§5).
2. Authorization to stage and commit, with the final message.
