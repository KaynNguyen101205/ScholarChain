# Scoped decisions, current state and carried limitations (2026-11-02)

Nothing here is a phase-wide human acceptance.

## 1. Current repository state (observed read-only; `01-reconciliation.txt`)

Branch `main`, HEAD `c7270331d0036144fdc1c041a2ad003277799d5d`. Staged 0, stash 0. Tracked modifications: `.gitignore` (+5), `build.sbt` (+4/-1), `project/versions.properties` (+1). Untracked candidate files: 479 (datasets 68, docs/agent-runs 314 before this package, modules/core 73, tests/contracts 24). Controlled files (`CLAUDE.md`, `docs/agents.md`, `.claude/**`, `.mcp.json`) are unchanged against HEAD. Candidate inventory with hashes: `05-candidate-inventory.sha256` (482 files, excludes this package directory).

## 2. Gate and review references

| Item | Result | Evidence |
|---|---|---|
| Last Scala gate (`sbt check`) | EXIT=0; contractTests 456, core 852, core212 852, hadoop 3, sparkAnalytics 5 | `phase-3f-domain/followup2/04-final-sbt-check.out.txt`; snapshot `02-snapshot-before-gate.sha256` |
| Scala/build inputs now | 108 non-dataset snapshot entries hash-match; `build.sbt` and `project/versions.properties` hash-match | `01-reconciliation.txt` |
| Dataset suite, repository | 941 tests OK, exit 0 | `phase-3i-closure/12-final-suite.*` |
| Dataset inputs now | 71/71 hash-match the snapshot taken before that suite | `01-reconciliation.txt` |
| Dataset suite, cache-less candidate copy (outside checkout) | Ran 941 tests, OK, EXIT=0, no bytecode created | `03-candidate-suite.*`, copy list `02-candidate-copy-source-list.txt` (1421 files, no `datasets/cache`), copy hashes `02-candidate-copy-inventory.sha256` |
| Stage verdicts (APPROVE, stage-scoped) | 3F `phase-3f-domain/followup2/05-code-reviewer-report-approve.md`; 3G-2 `phase-3g-attempt2/09-code-reviewer-final-delta-approve.md`; 3G hardening `phase-3g-hardening/05-code-reviewer-delta-approve.md`; 3H `phase-3h-enrichment/12-code-reviewer-final-delta-approve.md`; 3I `phase-3i-closure/14-code-reviewer-final-delta-approve.md` | stage records in each directory; interim `phase-3i-closure/13-code-reviewer-final-delta-interim.md` is an incomplete first pass, NOT an approval |
| Phase-readiness review | see `06-` | distinct from stage APPROVE and from human acceptance |
| Human acceptance | none given | — |

The one candidate-copy run is the only suite run made for this package. It re-demonstrates the repository result in a copy; it did not rewrite any earlier result.

## 3. Scoped decisions (recorded, scope-limited)

1. **Scoped data decision (3I, `phase-3i-closure/01-scoped-data-decision.md`).** Retain the six minimized OpenAlex/Crossref sample records, including provider-asserted ORCID strings, in this PRIVATE course repository. Full response bodies stay in the ignored cache and are not authorized for Git. No abstracts, full text, contact details or account data. Not claimed: that the human read provider policies personally, any universal legal determination, or Phase 3 acceptance.
2. **ORCID inventory authority.** `datasets/schemas/orcid-sample-inventory.md` (generated and drift-tested) is the current complete record: 32 occurrences, 19 unique normalized iDs, all checksum-valid, none chosen among or dropped. The original sidecar's `author_orcid_strings_asserted_by_source` list (13 strings) is historical, hash-pinned and under-reports. Neither is verification that any iD belongs to a named person.
3. **ORCID lookup scope.** The single CSV lookup (`orcid:0000-0002-3950-3209`, rows=1, three public fields; HTTP 200, `text/csv;charset=UTF-8`, 63 bytes, header plus one row, body sha256 `f760836f14346761e661b8549313be6567c955724a5eb08c84dd4574967034cc`) is accepted only as one observed request/response. It is a registry observation: not an authenticated identity, not a DBLP-to-ORCID match verdict, not linkage yield. It does not establish general documentation guarantees, works-by-DOI access, rate behaviour or other iDs. It is consumed.
4. **No further access authorized.** No Crossref retry (1 of 5 DOIs, then HTTP 429 at the observed 1 request per 1 s public-pool limit), no wider ORCID access, no bulk acquisition. DEC-3 stays PENDING; the route readiness of every source stays BLOCKED.

## 4. Carried limitations (not new gates)

- Dataset manifest is structurally valid but all four sources are BLOCKED; SP-ACQUISITION-WORK-ORDER is OPEN. No bulk release, observed total size or bulk checksum exists for any source.
- Real samples are bounded and not representative: DBLP prefix subset (10 records exported from a 100-record UNDERFILLED sampling run), 5 OpenAlex works, 1 Crossref work, 1 ORCID row.
- Linkage yield, identity quality and corpus-wide statistics are unmeasured. A DOI match is a source-record observation only.
- Hadoop/Spark/EMR parser compatibility and full gzip integrity of the dump are unmeasured.
- Full API response bodies and batch records live in the ignored cache (`datasets/cache/**`). The repository holds their pinned sha256 values and orchestrator evidence copies, so a fresh clone cannot re-verify bodies.
- Reference gap (reported, not fixed): `datasets/schemas/orcid.md` still states the older 13-string figure at line 63 without naming the inventory.
- Carried reviewer findings with owners: `07-carried-findings.md`.
- Hook note, stated once: the Stop hook `verify-tests-ran.sh` reports a false block because the mtimes of `build.sbt` and `project/versions.properties` were rewritten by a stray `git stash`/`git stash pop`. Their contents hash-match the last Scala gate. This is accepted; no sbt rerun, hook edit or marker edit was made to silence it.
