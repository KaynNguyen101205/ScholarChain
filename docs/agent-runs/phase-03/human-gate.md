# Phase 3 human gate

**Decision: the human accepted Phase 3 for the candidate reviewed in the archive below, on the scope and conditions recorded here.** This is a record of the human's explicit decision, written by the orchestrator from the human's order of 2026-11-02. It authorizes no staging, commit or push, no acquisition, no sampling and no Phase 4 work. No `commit.txt` exists or was created. The earlier stage gate `phase-3b/13-human-gate.md` (3B offline scope only) is unchanged and is not replaced by this file.

## 1. What was accepted

| Item | Value |
|---|---|
| Reviewed archive | `ScholarChain-phase3-acceptance-review-supplement1-r2.tar.gz`, SHA-256 `8a38005c88bbd94d04afc3bf5f015219e13d6a22eceb5b40e639165b8856cf2e` (outside the checkout, in `/tmp`) |
| Candidate | 482 files in `docs/agent-runs/phase-03/phase-3-acceptance/supplement-1/07-current-candidate-inventory.sha256` (3 tracked modifications plus 479 untracked files), together with the acceptance package `phase-3-acceptance/00-` to `11-` and `supplement-1/` |
| Repository | branch `main`, HEAD `c7270331d0036144fdc1c041a2ad003277799d5d`; nothing staged, no stash, no accepted commit |
| Content | 20 domain records, stable IDs and pair ordering, the versioned configuration loader and wire-contract tests under `modules/core` and `tests/contracts`; the four-source dataset manifest with validator, schema notes and license records; the order-gated bounded scripts; one consumed DBLP acquisition; the registered real samples (DBLP 10 records, OpenAlex 5, Crossref 1, ORCID CSV 1 row) and labelled synthetic fixtures; and the evidence under `docs/agent-runs/phase-03` |

Changes after the reviewed candidate, recorded so they are not mistaken for drift: this file, and the one-paragraph update to `docs/agent-runs/phase-03/README.md` that points here (that README's hash therefore differs from the reviewed value `1d5471da8ddc2c50f3200e96bc3d060a867fc710fe3ec326464631216529dc72`). Nothing else was edited.

## 2. Pre-acceptance verification (orchestrator-observed, 2026-11-02)

| Check | Result |
|---|---|
| Branch, HEAD, status | `main`, `c7270331...`, staged 0, stash 0; tracked modifications only `.gitignore`, `build.sbt`, `project/versions.properties` |
| Archive SHA-256 | equals `8a38005c...` as stated above |
| `supplement-1/07-current-candidate-inventory.sha256` | 482 of 482 hashes match; the current set of candidate files (tracked modifications plus untracked files outside the package directory) is the same set |
| `phase-3-acceptance/11-package-hashes.sha256` | 14 of 14 match; every package file is listed |
| `supplement-1/09-supplement-hashes.sha256` | 13 of 13 match; every supplement file is listed |
| Archive contents versus tree | the 482 archive entries match 07; the acceptance directory is identical to the working tree (`diff -r`); every HEAD-tracked file in the archive equals the tree file |
| Drift | none found |

## 3. Acceptance decisions (the human's, as ordered)

1. **Manifest validation.** A structural manifest PASS satisfies the Phase 3 manifest-validation gate. Validator exit 3 separately records that route readiness is BLOCKED for future acquisition; it does not negate the PASS and does not invalidate the completed, consumed DBLP acquisition.
2. **Samples.** The documented shape-and-variation interpretation (`phase-3-acceptance/supplement-1/01-sample-coverage-assessment.md`, section 2) is adopted for the Phase 3 sample examples, without statistical or population claims. Carried conditions: **G1** (raw-fidelity and non-`inproceedings` DBLP shapes) must be addressed in Phase 4 before any claim of support for unrepresented raw DBLP shapes; **G2** (ORCID record and works payload shape) must be addressed before ORCID record or works ingestion. This does not waive any instructor requirement.
3. **Retention.** The existing private-repository retention scope for the registered minimized samples and provider-asserted personal metadata is confirmed (`phase-3i-closure/01-scoped-data-decision.md`; `datasets/LICENSES.md`). Full response bodies remain excluded from Git.
4. **OpenAlex author anchor.** The current anchor contract (`A<digits>`, including rejection of the sentinels `A9999999999` and `A5317838346`) is confirmed. Syntax validity does not verify identity.
5. **ORCID history.** The historical hash-pinned OpenAlex sidecar list (13 `author.orcid` strings) is preserved as history. The generated `datasets/schemas/orcid-sample-inventory.md` is authoritative: 32 occurrences, 19 unique normalized iDs, all provider assertions, none chosen among.
6. **Hook limitation.** The mtime-only Stop-hook false block on `build.sbt` and `project/versions.properties` is accepted and preserved. No action is taken.

## 4. Evidence references

- Last successful `sbt check`: `phase-3f-domain/followup2/04-final-sbt-check.out.txt`, EXIT=0 (contractTests 456, core 852, core212 852, hadoop 3, sparkAnalytics 5); snapshot `phase-3f-domain/followup2/02-snapshot-before-gate.sha256`. Current Scala and build inputs hash-match it (`phase-3-acceptance/01-reconciliation.txt`). sbt was not rerun for acceptance.
- Dataset suite: 941 tests OK in the repository (`phase-3i-closure/12-final-suite.*`) and in a cache-less candidate copy (`phase-3-acceptance/03-candidate-suite.*`). After the one ORCID schema-note correction, `test_orcid_csv.py` (76) and `test_orcid_inventory.py` (12) were rerun and passed (`supplement-1/08-focused-*`); the 941-test suite was not rerun.
- Stage APPROVEs: `phase-3f-domain/followup2/05-code-reviewer-report-approve.md`; `phase-3g-attempt2/09-code-reviewer-final-delta-approve.md`; `phase-3g-hardening/05-code-reviewer-delta-approve.md`; `phase-3h-enrichment/12-code-reviewer-final-delta-approve.md`; `phase-3i-closure/14-code-reviewer-final-delta-approve.md`. Readiness APPROVE: `phase-3-acceptance/06-code-reviewer-readiness-review-approve.md`. Focused APPROVE of the documentation delta: `supplement-1/06-focused-review.md`. Reviewer verdicts are not human acceptance; this file is the human's.
- Matrix, inventory, scoped decisions, correction supplement and coverage assessment: `phase-3-acceptance/04-`, `05-`, `08-`, `supplement-1/02-`, `01-`, `03-`.
- External advisory hash check of the archive is recorded in `supplement-1/00-work-order.txt` and `02-`.

## 5. Scope clarifications

- **DBLP gzip handling.** The acquisition fetched the full pinned compressed object (1,107,081,001 bytes) with plain GET under explicit bounds and did **not** decompress it. Later sampling **did** decompress a bounded prefix of the gzip (the sampler reads the local cached gzip with `GzipFile`) to extract the 100-record bundle and the 10-record subset. **Full-stream decompression and CRC validation of the whole file remain unperformed.** Its integrity evidence is the locally computed SHA-256 and the MD5 match to the published value, which are whole-file digests, not a decompression check. Full-corpus content and counts are unmeasured.
- **Build changes.** The three tracked modifications are Phase 3 work and are part of the candidate: `.gitignore` adds `/datasets/cache/` so acquisition caches stay untracked; `build.sbt` adds the `com.typesafe:config` dependency to the shared `core` dependency list, used by both build variants for the HOCON configuration loader, read from the dependency ledger; `project/versions.properties` adds the ledger key `typesafeConfig=1.4.9`. (An earlier proposed commit message called them Phase 2 follow-up; that wording is superseded.)
- **Historical records.** All historical reports, snapshots, raw outputs, verdicts and the original acceptance-package files are preserved unchanged. The 3I snapshot `phase-3i-closure/11-snapshot-before-final-suite.sha256` and the frozen candidate inventory `phase-3-acceptance/05-candidate-inventory.sha256` list the pre-correction hash of `datasets/schemas/orcid.md` and the pre-pointer hash of the phase README; that is expected and was not rewritten.

## 6. Carried findings and limitations (none blocks this acceptance)

- Reviewer findings with owners: `phase-3-acceptance/07-carried-findings.md` (unchanged; for example the stale `.gitignore` comment "Real samples taken from it stay ignored", owner build-engineer; sampler hardening items N1-N4 and validator cache-hash gap L1, owner dataset-engineer; 3F F4/F5/F6/F10/F11 and followup items, owners domain-engineer, test-engineer, spark-engineer, rag-engineer or the human as listed).
- Limitations: `supplement-1/03-current-limitations.md`. In short: route readiness BLOCKED for all four sources and SP-ACQUISITION-WORK-ORDER open; no bulk artifact for OpenAlex, Crossref or ORCID; real samples are bounded and not statistically representative; Crossref covers 1 of 5 DOIs (HTTP 429); ORCID access is one consumed lookup, DEC-3 PENDING; linkage yield, identity quality, corpus statistics and Hadoop/Spark/EMR parser compatibility are unmeasured; response bodies and batch records live in the ignored cache, so a fresh clone cannot re-verify them.
- Conditions carried into later work: G1 before claiming support for unrepresented raw DBLP shapes (Phase 4); G2 before ORCID record or works ingestion; any new acquisition needs a new human-issued work order.

## 7. Not authorized by this gate

Staging, committing or pushing; any network request, acquisition, sampling or cache read; Terraform, AWS, installation or MCP use; any change to hooks or the generated test marker; any Phase 4 work. A commit needs a separate decision on the proposed scope reported with this record.


## Update note, 2026-11-29 (appended; the record above is unchanged)

The record above says "no accepted commit" at the time of the decision. The commit that later carried this work is `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d` ("phase-03: complete accepted contracts, configuration and dataset foundation"); it exists in this history (`git cat-file -t` says commit) and is listed in [../D03-COMMIT-RECONCILIATION.md](../D03-COMMIT-RECONCILIATION.md) section 3.

**Check made on 2026-11-29** (read-only; each file of the reviewed inventory `phase-3-acceptance/supplement-1/07-current-candidate-inventory.sha256` was read from that commit with `git show` and hashed with SHA-256): of the 482 files of the candidate the human accepted, **481 are byte-identical** in `fcdd3cfd` and none is missing. The one that differs is `docs/agent-runs/phase-03/README.md`, which is the file this gate says changed after the reviewed candidate (the one-paragraph update that points to this gate); this check did not diff its contents against that description.

What this shows: the content the human accepted is the content of that commit, with that one stated exception. What it does not show: that the owner reviewed or approved the commit object itself at the time (no record of that was found), or why the commit was made after the gate.
