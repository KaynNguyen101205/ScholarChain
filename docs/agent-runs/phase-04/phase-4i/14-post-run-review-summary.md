# 4I: post-run review summary and G2 closure status (orchestrator; D-8 redacted)

**Authority:** human order 5 (redacted copy `13-order-5-redacted.txt`; the verbatim order is held privately), decisions D-5c, D-8 and D-G2 in `11-human-decision-record.md`.

**D-8 scope of this record:** only the G2 closure status and its evidenced scope. It holds no per-slot result, accounting, listing class or qualifier result, listing detail, listing-record hash, body hash, raw iD, name or title. The full review evidence is held privately in the git-ignored cache under D-5c (see "Private evidence" below).

**Date basis:** retrieval date **2026-11-06 (UTC)**, the basis of the capture timestamps. The batch ID and orders carry the local date 2026-11-05.

## What was reviewed (offline; no acquisition repeated)

Only the retained files of batch `orcid-works-pilot-2026-11-05-b1`, the approved listing policy `orcid-works-listing-v1` (`2e213e31…951b`) and the issued package code were used. No network request was made and nothing was re-acquired.

| Check | Result |
|---|---|
| Batch record against the human-observed SHA-256 | **MATCH**: `db83200ebd9d6cd400399ec439c80a3e95ff1c1d81ce9c45eb22f5d8a966f0c9` (observed `sha256sum`) |
| Listing record against the human-observed SHA-256 | **MATCH** (the value is held privately under D-8) |
| Every retained body file against its pin in the batch record | **MATCH** |
| Package pins recorded in the batch record | equal to the issued I3 pins (order, sampling policy, ER policy, capture, transport, body rules, selector) |
| Cache directories are git-ignored | confirmed (`git check-ignore`) |

## Private listing-record check

The finalizer logic and the private listing record were checked against `orcid-works-listing-v1`. **No discrepancy was found, and no listing conclusion is held.** The details are held privately (D-8; human order 7, option (b)).

## G2-W criteria (plan `next-slice-4i/03` §1, policy `orcid-works-listing-v1` §4.1)

The G2-W criteria of plan `03` §1 and policy §4.1 were **met in every retrieved works summary**. The observed key-path skeleton and observed vocabulary are §E-C C.4 (b) material, which D-8 does not admit to Git, so they are held privately in the review archive.

## Code-reviewer post-run review (4I-POSTRUN-REVIEW): VERDICT SUPPORTED

It checked integrity, the finalizer logic, listing-record conformance with `orcid-works-listing-v1` and §E-C, the G2-W criteria, and the proposed disposition. Its full report contains per-slot results and is held privately. Findings, all addressed:

| # | Severity | Finding | Disposition |
|---|---|---|---|
| 1 | LOW | The reviewer has no shell and could not hash files | The orchestrator recorded observed `sha256sum` output for all retained batch files privately; batch and listing records match the human's values |
| 2 | LOW | The first private check file holds fields that are an artefact of its own method | A private note records the confirmed cause and that a later private check supersedes those fields; the original file is unedited |
| 3 | INFO | Two dates are in play | This record states one date and its basis (UTC retrieval date) |
| 4 | INFO | Observed-vocabulary limits belong in the disposition | Stated generically below; the enumerated vocabulary is held privately (D-8; delta review F1) |

## G2 closure status (D-G2; the only status D-8 admits to Git)

**G2-W: CLOSED for the ORCID v3.0 public works-summary shape observed in n ≤ 2 retrieved production records, retrieved on 2026-11-06 (UTC) through the anonymous public route.**

**G2-R: OPEN.** **G2: PARTIALLY CLOSED.**

**Limits of the evidenced scope:**
- **One retrieval date and a non-representative cohort of at most two records.** No claim about variation across records, change over time, frequency of any element, or representativeness.
- **Only what is present in the retrieved records is evidenced.** Anything not present in them is not evidenced; what was observed is held privately.
- **No identity, authorship or independent-corroboration claim** is made from any listing (D-9 point 6). A listing describes the public works list at retrieval time only.
- **Official endpoint support for anonymous reads remains unconfirmed** (D-5a).
- G2-R (the record or person envelope, plan `next-slice-4i`) is not addressed by this evidence. It stays a named known limitation unless the human later authorizes a separate `/record` read.

## Private evidence (D-5c; git-ignored; not in Git)

Retained until the earlier of the human's acceptance of Phase 4I or 2026-11-30 23:59 America/Chicago, or earlier on notice of a visibility change or deactivation. Deletion (I6) needs the human's approval at that time, and the manifest EXECUTED update precedes it.

| Location | Contents |
|---|---|
| `datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1/` | the raw batch: retained body data, `requests.jsonl`, attempt marker, batch record, listing record |
| `datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1-review/` | **a review archive that holds per-iD results; it must be listed for I6 deletion together with the batch directory.** It contains the verbatim order 5, the private checks, the supersession note, the observed `sha256sum` output and the full code-reviewer report |

No agent made a deliberate file copy of per-slot results elsewhere. Incidental copies in local session data (transcripts, editor backups, paste cache) are listed in record 16 §6.1.

## Procedural deviation (reported by dataset-engineer, 4I-EXECUTED-DS)

dataset-engineer's order forbade opening anything under `datasets/cache/`. One read-only search, `grep -rln … datasets … | grep -v "^datasets/cache"`, recursed into `datasets/cache/` before its output filter, so `grep` opened cache files.
- **What it printed:** only the names of matching files outside the cache, according to dataset-engineer's report. Its `grep -v` filter did not cover `grep`'s standard error, so the claim that no cache content or cache filename reached the agent rests on that report and is not independently verified. No cache content or cache filename is in any Git-bound byte.
- **After it:** every later search used `--exclude-dir=cache`.
- **Effect:** no effect was observed on Git-bound bytes; the impact on the agent is unverified.

## Manifest EXECUTED update (dataset-engineer, 4I-EXECUTED-DS and R1)

- **The entry:** `orcid-works-pilot-2026-11-05-b1` is `EXECUTED`, with exactly the approved C.4 items:
  - the fixed `OW_NOTES["EXECUTED"]` note;
  - `execution` = {`date` 2026-11-06 (UTC retrieval date), `consumed_state` CONSUMED, `closure_note` = `OW_CLOSURE_NOTE`};
  - `batch_record` = {path in the cache, sha256 `db83200e…f0c9`};
  - no `deletion` block.
- **Unchanged:** DEC-3 stays PENDING with `access_state` BLOCKED; no route is READY; `stage.authorized_limits` is unchanged.
- **Machinery:** the order, sampling policy, ER policy, validator and all five scripts still equal the I3 pins.
- **Refusal:** `capture --plan` now names the refusal "the manifest batch is EXECUTED or CONSUMED", and the new fixture tests show `--execute` refuses.
- **R1 fixes:**
  - the stale "Nothing from ORCID has been downloaded or stored" claim, plus two present-tense "ORCID BLOCKED with 0 attempts" statements, now scoped to the api-pilot batch;
  - the schema hex-run length;
  - a fixture guard.
- **Review:** code-reviewer 4I-EXECUTED-DELTA and R1 checked the entry, DEC-3 and readiness, the pins and refusal, and the fixture pattern. They also checked the redactions of this record (findings F1, F2 and F5).

## Final gate evidence (`gates/postrun-r1/`, offline; supersedes `gates/postrun/`, taken before R1)

| Gate | Result |
|---|---|
| Preconditions | HEAD `aa91958`, 0 staged, `modules/core` unchanged |
| Validator | exit 3 (readiness BLOCKED), structural PASS; `cmp` against `gates/i3/validate-manifest.out.txt` exit 0 (byte-identical) |
| `capture --plan` | exit 0, last line names the EXECUTED or CONSUMED refusal |
| Package recheck against `gates/i3/package.sha256` | 9 pinned machinery files OK; only the 4 files edited by this update differ (fixtures, test module, manifest, `manifest-schema.md`) |
| Dataset suite | exit 0, **Ran 1306 tests, OK** (1304 at I3 plus 2 new) |
| `sbt check` | exit 0, 0 `*** FAILED`; contractTests 742, core 1486, core212 1486, hadoop 1542, sparkAnalytics 5 |

## Git-scope notes for the human (D-8)

- **Raw `sbt` logs:** `gates/postrun/sbt-check.out.txt` and `gates/postrun-r1/sbt-check.out.txt` hold the two pre-existing ORCID-shaped test strings and local times of day. They are **excluded from any Git scope**, as at I3 under option (b), and their `sbt-check.summary.txt` files (no time of day) are kept.
  - `.gitignore` does not enforce this. Any staging must use **explicit paths, never a directory-level add**.
- **Earlier gate times:** the kept I2 and I3 `sbt-check.summary.txt` files carry the time of day of those **pre-run** gates. They are gate facts, not pilot facts, and they precede issuance (record 12). With the post-run times excluded, they give no upper bound on the run. **They do give a lower bound:** the I3 time, read with the UTC retrieval date, shows the run happened after 01:35Z on 2026-11-06. That is not an exact time.
  - The orchestrator has left those historical records unedited. **Whether to trim them at staging is the human's decision.**
- **Suite durations:** the dataset-suite outputs state a test-runner duration, not a pilot time (reviewer: no D-8 effect).
