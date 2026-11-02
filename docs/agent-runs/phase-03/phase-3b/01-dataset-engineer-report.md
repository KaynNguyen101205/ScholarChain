Phase 3B-DATASET is complete at its own gate, and code review has not happened yet. Phase 3 is not complete. The manifest passes structural validation and all four sources are BLOCKED, so nothing has been acquired, downloaded, or linked. Acquisition execution is NOT IMPLEMENTED.

```text
STATUS: COMPLETE (Phase 3B-DATASET gate only; Phase 3 not complete)
OWNER: dataset-engineer
WORK ORDER: Phase 3B-DATASET, offline dataset manifest and acquisition contract, at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: 24, listed below
FILES MODIFIED: None. Existing .gitkeep files left in place.
COMMANDS RUN: Listed under Gate results
TEST RESULTS: Ran 166 tests, OK. 166 ok, 0 failed, errored, or skipped. Exit 0.
VALIDATION RESULTS: Structural PASS, 17 of 17 assignment fields per source. Readiness BLOCKED for 4 of 4 sources. Validator exit 3, the documented code for that outcome.
ASSUMPTIONS: Listed below
RISKS: Listed below
MANUAL ACTION REQUIRED: Listed below
BLOCKED-ON OWNER: None for 3B. Later acquisition: human, infra-engineer, build-engineer.
BLOCKED-ON EVIDENCE: Readiness blockers printed by the validator and planner
NEXT GATE: Orchestrator archives evidence, code-reviewer reviews read-only, then human manifest review
```

## Baseline and final state

- **Baseline:** branch `main`, HEAD `c7270331d0036144fdc1c041a2ad003277799d5d`, and only `docs/agent-runs/phase-03/` untracked. This matched the work order.
- **Final state:** HEAD and branch were unchanged. Every new path is under `datasets/`, and `docs/agent-runs/phase-03/` remains untracked as before.
- **Nothing staged or committed.**
- **Test marker:** `.claude/.last-test-run` is still dated 2026-11-01 00:17:06.
- **Stop hook:** it has not fired so far in this run.

## Gate results

All commands ran from `/home/namkhanh/ScholarChain`.

| Check | Command | Exit | Result |
|---|---|---|---|
| Validator | `python3 -B datasets/scripts/validate_manifest.py datasets/dataset-manifest.yaml` | 3 | Structural PASS, all sources BLOCKED |
| Planner, all sources | `python3 -B datasets/scripts/plan_acquisition.py --dry-run` | 0 | Plan printed for 4 sources and both modes |
| Refused execution | `python3 -B datasets/scripts/plan_acquisition.py --execute` | 4 | REFUSED, NOT IMPLEMENTED |
| Refused download | same script with `--download` | 4 | REFUSED |
| Refused allow-download | same script with `--allow-download` | 4 | REFUSED |
| Unit tests | `python3 -B -m unittest discover -s datasets/tests -v` | 0 | Ran 166 tests, OK |
| Sample sizes | `find datasets/samples -type f -printf '%s %p\n'`, `du -sb datasets/samples` | Not captured | 21,835 bytes total, largest file 5,865 |
| Python syntax | `ast.parse` over all 7 `.py` files, run with `python3 -B` | 0 | All parse |
| Shell syntax | Not applicable | n/a | No shell scripts exist, so `bash -n` was not needed |
| Git status | `git status --porcelain=v1` | 0 | Only `datasets/**` changed by me |
| Bytecode | `find datasets -name __pycache__ -o -name '*.pyc'` | Not captured | 0 found |

Tests per module:

| Module | Tests |
|---|---|
| `test_cli_and_offline` | 25 |
| `test_manifest_structure` | 55 |
| `test_modes_and_readiness` | 35 |
| `test_samples` | 51 |

**Exit codes:**
- Validator: 0 structural PASS and all READY; 1 structural FAIL; 2 usage or unreadable manifest; 3 structural PASS and at least one BLOCKED.
- Planner: 0 plan printed; 1 invalid manifest; 2 usage or unreadable manifest; 4 refused.

**Test strength:** I also ran an in-memory mutation check, which the order did not ask for. It broke 49 individual validator and planner rules.
- 44 were caught on the first run. The other 5 survived because overlapping checks masked each other.
- I added isolating tests, and all 5 were then caught. That rerun covered only `test_samples` and `test_manifest_structure`.
- The other 44 were not rerun against the final tests, but tests were only added after that run.
- The mutation harness was piped in on stdin and is not a repository artifact, so it cannot be replayed from the repository.

## Readiness per source

Computed by the validator, separately from structural validity.

| Source | Readiness | Blockers | `bulk_extract` | `live_api` |
|---|---|---|---|---|
| DBLP | BLOCKED | 14 | BLOCKED | NOT_PLANNED |
| OpenAlex | BLOCKED | 24 | BLOCKED | BLOCKED |
| Crossref | BLOCKED | 22 | BLOCKED | BLOCKED |
| ORCID | BLOCKED | 27 | BLOCKED | BLOCKED |

- A hand-written READY fails structural validation.
- A test-only copy with every fact cleared does compute READY, so BLOCKED is a computed result and not a fixed one.
- Decision 2 (DBLP full dump plan) and decision 3 (ORCID route) are recorded as PENDING.

## Dataset snapshots

These are candidate pins only. Each is inherited from Phase 3A, observed 2026-11-01, and was not re-checked in 3B.

| Source | Release | Identifier | Expected size |
|---|---|---|---|
| DBLP | 2026-10-03 monthly | `10.4230/dblp.xml.2026-10-03` | 1,107,081,001 bytes |
| OpenAlex | 2026-10-14 | `manifest.date=2026-10-14` | 755,513,952,946 bytes JSONL |
| Crossref | 2026 annual, covers part of March 2026 | `10.13003/nggf-vt1j` (torrent DOI) | "208 GB", publisher figure, no byte count |
| ORCID | Snapshot 2026-10-13 | `10.23640/07243.34697766.v1` | 290,958,772,512 bytes, 12 files |

Observed downloaded size is `PENDING_ACQUISITION` for every source, and `locally_acquired_artifacts` is empty for all four.

## Checksums

- **Local SHA-256 of source data:** none exists. It is `PENDING_ACQUISITION` for all four sources.
- **Published metadata recorded separately:**
  - DBLP: 1 MD5 and 2 ETags
  - OpenAlex: 1 manifest ETag
  - Crossref: none observed
  - ORCID: 12 MD5s
- **ETags:** each one is marked `is_cryptographic_content_checksum: false`.
- **Transcription check:** a test confirms that all 16 published values, 5 byte sizes, and all quotes appear verbatim in their cited evidence files.

## Synthetic samples

| Fixture | Records | Bytes |
|---|---|---|
| `dblp-seed-works.synthetic.xml` | 6 | 2,436 |
| `openalex-works.synthetic.jsonl` | 4 | 3,431 |
| `crossref-works.synthetic.jsonl` | 4 | 1,927 |
| `orcid-records.synthetic.jsonl` | 4 | 2,072 |
| `capture-provenance.synthetic.jsonl` | 5 | 3,849 |

- **Records per source across all fixtures:** DBLP 7, OpenAlex 5, Crossref 6, ORCID 5. The limit is 20.
- **Bytes:** the sample tree is 21,835 bytes against a 512 KiB limit. That includes `fixtures.meta.yaml` (5,865 bytes) and `samples/README.md` (2,255 bytes).
- **Labels:** every fixture is marked synthetic with `counts_as_real_linkage: false`. The limits are labelled as project bounds, not instructor requirements.
- **Fixture hashes:** the SHA-256 values in the sidecar are real hashes of the fixture bytes. They say nothing about source data.

## Unresolved license questions

1. DBLP `copyright.html` and the privacy page are unread (Anubis).
2. Does OpenAlex's CC0 validly cover abstract reconstructions from third-party text?
3. The OpenAlex privacy policy is unread (403).
4. Which contact address, if any, may be used for Crossref's polite pool?
5. ORCID API: may data be cached, stored, or redistributed? No clause was found.
6. ORCID API: does the course project fit "non-commercial", including for anonymous use?
7. ORCID API: is a token required? The limits page and the read tutorial conflict.
8. Does the human accept the position on surviving privacy and publicity rights?
9. What legal basis and retention period apply to personal data, for all sources?
10. May real samples with real names live in the repository?

ORCID file terms and API terms are kept separate in both the manifest and `LICENSES.md`. Each question in the manifest's `unresolved_questions` blocks readiness until decided. Question 10 is recorded only in `LICENSES.md`.

## Remaining source and schema questions

- **Endpoints:** REST base URLs for OpenAlex and Crossref, and the narrowest ORCID endpoint, are absent from the evidence. They are UNVERIFIED and I did not fill them from memory.
- **Field names:** Crossref and ORCID field names are UNVERIFIED. Their fixtures use a neutral shape marked `NOT_UPSTREAM_SHAPE` and must not be used to test a source parser.
- **Schema versions:** unverified for OpenAlex, Crossref, and ORCID.
- **OpenAlex:**
  - nesting of `raw_orcid` and `institutions`
  - whether a release is identifiable after replacement
  - anonymous EMR access
  - any separate limit on single GETs
- **DBLP:**
  - DOI derivation from `ee`
  - homonym suffix format
  - `rel` shape
  - venue elements
  - record count and DOI coverage
  - rate limits
  - whether 1,000,000 edges is reachable
- **Crossref:** 2026 object key, current Requester Pays cost, batch filter limits, polite-pool mechanics.
- **ORCID:** anonymous figshare download and individual file URLs.
- **Overlap:** unmeasured for all sources, and no percentage is stated anywhere.

## Assumptions and judgment calls for review

- **Raw prefixes:** they use `snapshot=<label>`, not the spec example's `snapshot_date=`, because Crossref's release has no single date. Prefix shapes are proposals.
- **Crossref release ID:** it is the torrent DOI, the only identifier 3A recorded for that file.
- **`required: false`:** on the enrichment sources it means "not the mandatory seed". It does not reduce the spec's minimum of three linked datasets.
- **Readiness strictness:** a route must have status `APPROVED` to compute READY. The order did not spell this out, but a merely proposed route should not read as ready.
- **Superseded criterion:** addendum criterion 7 allowed execution behind `--allow-download`. This work order refuses execution outright, so `--allow-download` is refused.
- **URLs without a scheme:** some upstream locations are recorded exactly as the evidence wrote them, for example `drops.dagstuhl.de/...`. The `.md5` sidecar location expands an elided `...` in report 03.

## Risks

- **Evidence dependency:** the validator requires each cited evidence file to exist. `docs/agent-runs/phase-03/` is untracked, so structural validation fails on a checkout without it. The orchestrator's archive step closes this.
- **Bytecode:** `.gitignore` has no `__pycache__` rule, so running the tests without `-B` would leave bytecode in `datasets/tests/`.
- **Fixture limits:**
  - The `Fixture ` name prefix is a marker, not proof that a person is fictional.
  - ORCID check characters are not validated, because the algorithm is not in the evidence.
  - The `9999-` iDs were not checked against ORCID.
  - DTD entities, `rel`, title markup, and homonym suffixes are not covered.
- **Time limit:** the OpenAlex pin lasts only until the 2027-01-13 replacement, unless the manifest and subset are retained.

## Disclosures

- **Files outside the repository:** three of my commands were moved to the background by the tool, which wrote its output under `/tmp/claude-1000/-home-namkhanh-ScholarChain/13136fe0-a9f5-4040-a2f7-24fa83b9e203/tasks/`: the mutation run and two tail commands that waited on it. One of those is `b40244wk6.output`. I wrote nothing there deliberately, and the content is test output only.
- **Sample-size output:** the `du -sb` figure matched the file total, so the "includes directory entries" label in my command output did not hold. Use 21,835 bytes.
- **Not performed:** network use, downloads, installs, MCP, sbt, AWS, Terraform, staging, commits, pushes, or subagent calls.

## Manual action required

1. Decide 2 (DBLP full dump plan) and 3 (ORCID route).
2. Read the gated pages in a browser: DBLP copyright, FAQ, statistics, and privacy; OpenAlex privacy. Record the current DBLP route URLs.
3. Read the ORCID terms and read tutorial, and decide questions 5 to 8.
4. Set the personal-data legal basis and retention period.
5. Decide on any OpenAlex key and Crossref contact address.

## Proposed next stage

A bounded DBLP acquisition order, since the other sources' cohorts depend on the DBLP DOI and iD lists. Its prerequisites are:
- decision 2
- `${RAW_BUCKET}` and Region from `infra-engineer`
- a raw-cache ignore rule from `build-engineer`
- the gated-page reads
- a personal-data position
- an authorized, specified execution path

## Files created

All under `/home/namkhanh/ScholarChain/datasets/`:
- `dataset-manifest.yaml`
- `LICENSES.md`
- `README.md`
- `samples/README.md`
- `samples/fixtures/fixtures.meta.yaml`
- `samples/fixtures/dblp-seed-works.synthetic.xml`
- `samples/fixtures/openalex-works.synthetic.jsonl`
- `samples/fixtures/crossref-works.synthetic.jsonl`
- `samples/fixtures/orcid-records.synthetic.jsonl`
- `samples/fixtures/capture-provenance.synthetic.jsonl`
- `schemas/manifest-schema.md`
- `schemas/api-capture.md`
- `schemas/dblp.md`
- `schemas/openalex.md`
- `schemas/crossref.md`
- `schemas/orcid.md`
- `schemas/sampling-and-resource-limits.md`
- `scripts/validate_manifest.py`
- `scripts/plan_acquisition.py`
- `tests/dataset_test_support.py`
- `tests/test_cli_and_offline.py`
- `tests/test_manifest_structure.py`
- `tests/test_modes_and_readiness.py`
- `tests/test_samples.py`
