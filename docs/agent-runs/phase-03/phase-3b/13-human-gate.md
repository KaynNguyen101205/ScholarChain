# Phase 3B human gate

**Decision: the human accepted Phase 3B's offline manifest and acquisition-contract scope
only.** This does not ratify Phase 3 and does not authorize acquisition.

Recorded by the orchestrator from the human's order on 2026-11-01. This is a stage gate,
not the phase-wide `human-gate.md`, and no `commit.txt` exists.

## Accepted state

| Item | Value |
|---|---|
| Accepted scope | Offline manifest and acquisition contract under `datasets/**`, as reviewed |
| Stated basis | Reviewer verdict 04, and the human's external review of the exported bundle |
| Reviewer verdict | APPROVE, `12-code-reviewer-report-04-approve.md`, limited to Repair 03 and covering the 3B contract only |
| Repository HEAD | `c7270331d0036144fdc1c041a2ad003277799d5d`, branch `main` |
| Accepted commit | **None.** The 3B files are untracked. No Phase 3 commit has been accepted |

The external review and its bundle were not supplied to the orchestrator. They are
recorded as the human's statement, not as evidence held here.

## Reviewer conditions

| Condition | Status | Evidence |
|---|---|---|
| A human removes `datasets/.repair-baseline/` from the checkout before any staging, and `git status` shows it absent | **Fulfilled, by relocation** | See below |
| `replay.py` from that directory is not rerun | **Standing** | It applies wherever the directory is retained. It does not refer to the orchestrator's scratchpad script of the same name |
| Human manifest review is the next gate | **Closed for the 3B offline scope** by this acceptance | The human's order |

## Cleanup observation

**Human-provided evidence, not an agent-executed action.** The human reports that
`datasets/.repair-baseline` was moved to
`/tmp/ScholarChain-phase3b-baseline.eribs1/.repair-baseline`, that the human's absence
check passed, and that `git status` no longer lists it.

The directory was relocated, not deleted, so it still exists outside the checkout. The
orchestrator did not access, inspect, or modify the retained directory, and it makes no
claim about its contents or integrity.

**Orchestrator observation at recording:** `datasets/.repair-baseline` does not exist in
the checkout, and `git status` does not list it.

The three pre-repair files remain preserved in `pre-repair-01-baseline/` with
`SHA256SUMS`.

## Test evidence

The 248-test result is **reused historical evidence and was not rerun for this gate**.

| Check | Historical result | Evidence |
|---|---|---|
| Local tests | Ran 248 tests, OK, exit 0 | `verification-repair-03/06-unittest.txt` |
| Validator | Exit 3: structural PASS, 17 of 17 fields per source, readiness BLOCKED for 4 of 4 sources | `verification-repair-03/01-validator.txt` |
| Refused execution | `--execute`, `--download`, and `--allow-download` each exit 4 | `verification-repair-03/03` to `05` |

No `sbt` run belongs to this stage, because it changed no Scala or build files.

## Acquisition state

Acquisition remains **blocked**, and execution is **NOT IMPLEMENTED**.

| Source | Readiness | Blockers |
|---|---|---|
| DBLP | BLOCKED | 19 |
| OpenAlex | BLOCKED | 27 |
| Crossref | BLOCKED | 31 |
| ORCID | BLOCKED | 34 |

Addendum decisions 2 (DBLP full dump plan) and 3 (ORCID sample route) remain pending. This
acceptance decides neither. No payload, API data, or real sample has been acquired, and no
real linkage exists.

## Open observations

These are non-blocking and remain open, from `09-code-reviewer-report-03-request-changes.md`.

| ID | Observation |
|---|---|
| O1 | `release_identifiable_after_replacement` is learnable only after the 2027-01-13 replacement, not during acquisition, so its label is loose |
| O2 | `<!-- snapshot=2026-10-03 -->` in the XML fixture escapes the parsed-element rule. Full release identifiers are still caught by the text scan |
| O3 | Unknown keys nested under `integrity` or `documented_upstream_release` are not rejected |
| O4 | A later edit could defer Crossref or ORCID `schema_version` without a validator failure. Human diff review covers this |
| O5 | An artifact can pass with `network_requests: 0` if `payload_bytes` is positive |
| O6 | Unkeyed elements nested inside a title are uncounted, within byte limits |

## Existing evidence limitations

- All source observations are inherited from Phase 3A, dated 2026-11-01, and were not
  re-verified in 3B.
- Offline validation cannot prove manifest facts true, and READY is not evidence of
  authorization. Other stated limits are in `datasets/schemas/manifest-schema.md`.
- The validator requires its cited files under `docs/agent-runs/phase-03/`, which are
  untracked. Structural validation fails on a checkout without them.
- The `dataset-engineer` mutation checks are not stored and cannot be replayed. Its claims
  that regression tests failed on earlier code were not independently verified.
- Reviewers traced code by hand and ran nothing.
- Orchestrator replays cover manifest inputs through the real scripts. Fixture inputs rest
  on the tests and on tracing.
- The test file was not snapshotted before Repair 03, so its change is not in
  `11-repair-03-diff.txt`.
- Pre-repair `verification/` files `10` and `11` keep the L7 limitation.
- Phase 3A evidence limits in `../README.md` still apply, and accepted Phase 2 limitations
  are unchanged.

## Requirement for the next acquisition stage

The next acquisition work order must distinguish **local** prerequisites from **S3**
prerequisites. The manifest and validator do not make that distinction today.
`SP-RAW-BUCKET` currently applies to all sources. **Readiness rules are not changed by
this gate.**

## Manual changes and scope of this record

The human relocated the temporary directory. The human made no other change reported here.

This record is evidence only. Only this file and `../README.md` were written. No
implementation file, test, hook, marker, or original report was changed. No tests, `sbt`,
replay, network, installation, MCP activation, AWS, staging, commit, or push occurred.

**Phase 3 remains incomplete.** No phase-wide human gate exists, and no Phase 3 commit has
been accepted.
