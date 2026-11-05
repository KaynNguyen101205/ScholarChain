# 4H: recorded human acceptance, ratifications and clarifications (orchestrator)

**Order:** `11-human-acceptance-4h.txt` (verbatim). Records `09`, the policy, the code and the expected files are **preserved unchanged**. This record adds to them and rewrites none of them.

## 1. Pre-acceptance verification (orchestrator, observed, read-only): no drift

| Check | Result |
|---|---|
| HEAD, branch | `cd53f45c99024c4db6856ee8023feebe90e55713`, `main` |
| Index | 0 staged |
| Archive digest against `10` | `e2a57a0736410ce36b6592fcc5b42eac8f4ee405ad989ab837ca9aa70e193edc`, equal |
| Archive repository members against the live files | 944 of 944 equal. The only live 4H or planning file not archived is `10`, written after the build by design |
| Reviewed source and tests (`raw-4h-delta.sha256`, 27 paths) | all OK |
| Final-gate snapshot `gates/h7/h7.post.sha256` (534 paths) | all OK; byte-equal to the `target/` original |
| Policy `0ae20590…` (`gates/h1/policy.sha256`) | OK |
| Frozen expectations (`gates/h2/t-record.sha256`, 5 files) | OK |
| Planning package (`planning-package.sha256`, 8 files) | OK |
| The 614 excluded 4G files | unchanged and untracked; equal to the recorded 4G excluded list |

## 2. Acceptance (human)

**The human accepted the scoped offline Phase 4H measurement on the 28 joined DBLP works** (`11`). **Phase 4 remains open.**

**Who established what:**
- The gates and reviews (`02`-`10`) were observed by agents and the orchestrator.
- Acceptance is the human's decision in `11`.

## 3. Ratifications for this slice

**FC-1 to FC-11** (policy §13) are ratified as reconciled.

**FC-5, recorded as required:**
- All 33 cohort DOIs were actually requested in the one 4G-A batch (`meta.json` `accounting`: records kept 28, NO_MATCH 5, skipped 0, stopped 0, not found 0; `run.get_attempts` 33).
- **Any future use on a partially executed batch must distinguish attempted requests from skipped entries before reporting a queried denominator.**

**R-1 and R-2:** the implemented behaviour is accepted for this slice.

**Recorded for a future policy revision**, together with the earlier wording follow-ups:
- **R-2 is path-sensitive.** "The same Crossref run" compares every recorded field of the source upstream, including the run directory string. So the same run recorded under two different path strings would refuse.
- **R-8 field-list omission.** Policy §2.2 does not list J04 `groups.subjectKind`, which R-8 reads.
- **The stricter R-1 reading,** a DBLP DOI-observation subject in both runs, should become a recorded FC item.

**Existing wording follow-ups, still carried:**
- `modules/hadoop/JOBS.md:777` and `:784`, and the `IdentifierCounters.scala:25` comment, still say J03 reads J01 only through `openDblpExtract`.
- The 4G stale `CrossrefTextRepairSpec` title and header.

## 4. The ORCID clarification

`orcidSet` is a set comparison (policy §5.6). The per-class figures in the hand-off (REPEATED 1, DBLP_ONLY 7, BOTH_ABSENT 21) count works whose class set *includes* the class. They are not exclusive and do not sum to |J1| (policy §5, "its counts do not sum to |J1|").

**The mutually exclusive work counts over the 28 J1 works:**

| Class set | Works |
|---|---|
| {BOTH_ABSENT} | **21** |
| {DBLP_ONLY} alone | **6** |
| {REPEATED, DBLP_ONLY} | **1** (`dblp:journals/sensors/AbotGAKMCRKBACC18`) |
| **Total** | **28** |

**Sources:**
- report: `measurement.works[*].classes.orcidSet` and `measurement.fields.orcidSet.classCounts`;
- expected file: `measurement.works[*].classes.orcidSet` and `measurement.fieldClassCounts.orcidSet`.

The report and the expected file agree. No raw ORCID is needed or shown.

## 5. Determinism wording (reconciled)

- **Same-RunId repeats:** byte-for-byte equal for the J03 and J04 output part files of both identifier runs, and for the **complete rerun report** (`report-again` equals `report-r1`).
- **Across reducer counts** (1 against 2):
  - the identifier output line multisets are equal after RunId masking;
  - the report measurement section is equal after RunId masking;
  - `runs[]` differs, because it holds the RunIds and completion hashes.

## 6. Log retention, option (b)

**Excluded from Git:** the three raw logs. Their originals stay in `docs/agent-runs/phase-04/phase-4h/gates/` and `modules/hadoop/target/4h/`, and copies are in the archive.

**The summaries** were written by `tools/summarize-log.py` (`c284d534…`). Each summary quotes the actual test-count and result lines verbatim with line numbers, and holds:
- the full original-log SHA-256;
- the exit-file reference;
- the archive member path.

**Verification (`--verify`):** every quoted line matches its original line; the SHA-256 is rechecked; the number of quoted lines equals the number of matching lines in the log; no ORCID-shaped string is present. All 3 summaries pass with 0 problems.

| Excluded raw log | Full SHA-256 | Exit file | Summary (SHA-256) | Archive member |
|---|---|---|---|---|
| `gates/h5/h5-check.out.txt` | `f19e5ef31e888225f79c8d3af794a2ca4a73b3b0b9ba0da496098bca3a6eed05` | `gates/h5/h5-check.exit.txt` (0) | `gates/h5/h5-check.summary.txt` (`0a31f8d0…`; 16 lines, hadoop 1533) | `ScholarChain-phase4h-review-20261105T173610Z-cd53f45c/repo/docs/agent-runs/phase-04/phase-4h/gates/h5/h5-check.out.txt` |
| `gates/h5/h5-focused.out.txt` | `a0b52395596d3dd1d995e84e0ac898b219a4e39bd0dfb9a3eec8c71d48d99ddf` | `gates/h5/h5-focused.exit.txt` (0) | `gates/h5/h5-focused.summary.txt` (`11e006f7…`; 6 lines, "Tests: succeeded 626, failed 0") | `…/repo/docs/agent-runs/phase-04/phase-4h/gates/h5/h5-focused.out.txt` |
| `gates/h7/h7-check.out.txt` | `d55bec5ed809b9cef3e45318eecfbed5fea9fe5b3976e417caed3cbd5d3d5db6` | `gates/h7/h7-check.exit.txt` (exit=0) | `gates/h7/h7-check.summary.txt` (`2d8bb95a…`; 16 lines, contractTests 742, core 1486, core212 1486, hadoop 1542, sparkAnalytics 5) | `…/repo/docs/agent-runs/phase-04/phase-4h/gates/h7/h7-check.out.txt` |

**The archive:** `/home/namkhanh/scholarchain-review-archives/ScholarChain-phase4h-review-20261105T173610Z-cd53f45c.tar.gz`, SHA-256 `e2a57a07…3edc`.

## 7. Fixture ORCID permission (limited)

**What is permitted:** the human approved **only these values, only in these artifacts.**

**The values:** ORCID's published documentation-example iDs, the synthetic checksum-valid iDs in the `0000-0000-0000-00xx` block, and one checksum-invalid test value.

**The artifacts:**
- `tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment-vectors.independent.json`;
- `tests/adversarial/hadoop/tools/expected_crossref_enrichment.py`;
- `tests/contracts/src/test/resources/contracts/crossref-exact-identifier-vectors.independent.json`;
- `modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md`;
- `modules/hadoop/JOBS.md`;
- `modules/hadoop/src/test/scala/scholarchain/hadoop/CrossrefDownstreamRefusalSpec.scala`;
- `modules/hadoop/src/test/scala/scholarchain/hadoop/IdentifierSourcePairingSpec.scala`.

The values are identified by SHA-256 (none is a cohort value):
- `1dad02f27ebc996207f39eddf23f6b298935f710a789bd50dd703642ffecd021` (documentation example);
- `6fe0c90d12893c6166b04cf29de4280b3f2df8b2706f68fd4a4d2d102b9b98db` (documentation example);
- `49195fca762e06776f2bbf1d3a58a97c903976ccd4570461764460293c9bcd56` (synthetic);
- `6dbdc127365bae0e46c70e5c809b449776623e4db35b9171906d8650e9b4e0e0` (synthetic);
- `81b490ed1467c59c338273c75636e1cbe3646b474ad8721926be2fca13056de5` (synthetic);
- `368b9cfeeef342eeed52889cfa64c74d40b18ce1a29592ff32e5508c29253768` (checksum-invalid test value).

None occurs in the Crossref or DBLP samples.
