# Phase 3 acceptance-readiness review (code-reviewer, read-only)

Archive note: stored by the orchestrator, condensed from the reviewer's hand-back (model output, not user authority). The full text is in the session transcript. Sections (a) to (e) are the reviewer's; wording is shortened, no finding was dropped.

STATUS: COMPLETE. OWNER: code-reviewer (Read/Grep/Glob only; ran nothing, wrote nothing). WORK ORDER: P3-ACCEPT-REVIEW.
Unverified by the reviewer: all hash-match statements in `01-reconciliation.txt` (orchestrator-observed; only two recorded hash lists were compared by eye), the assignment blob pin, the 3H/3I evidence copies' body-free content, `api-capture.md` ORCID wording, and provider terms.

DISTINCTION: this is (1) a readiness review. It is not (2) human acceptance and not (3) a stage approval. It authorizes no staging, commit, push, acquisition or Phase 4 work.

## (a) Verdict: APPROVE (ready to put in front of a human; no blocker found)

- Candidate copy list has no `datasets/cache`, `__pycache__`, `.pyc` or `target` path. Suite stderr: "Ran 941 tests ... OK"; exit 0. Scala gate output lines 2532-2540: contractTests 456, core 852, core212 852, hadoop 3, sparkAnalytics 5, EXIT=0.
- Inventory complete against the tree for modules/core, tests/contracts and datasets (68 entries + 3 tracked `.gitkeep` = the 71-entry snapshot). No cache, target, `.variants`, `.bsp`, `.claude` or marker path. No controlled file in the inventory.
- Honesty: no document claims Phase 3 accepted or complete, no human acceptance, no ORCID access beyond the one lookup (DEC-3 PENDING), every sidecar/manifest entry carries `representative: false`.
- `retainedHeaders` null: not a defect (wrong key name; `responseHeaders` populated, `phase-3i-closure/09-batch-record.json:71-75`).
- `build.sbt` and `project/versions.properties` hashes equal the Scala-gate snapshot lines. `.gitignore` is NOT in that snapshot; the same hash appears in 3D and 3H records (reviewer's inference: unchanged since).

Non-blocking conditions: (1) `docs/agent-runs/phase-03/README.md` lines 3-6 are stale; (2) the package was incomplete when reviewed (06-08 not yet written); (3) keep "structurally satisfied" wording for manifest validation.

## (b) Carried findings

See `07-carried-findings.md` (built from the reviewer's table). No item blocks the assignment's Phase 3 gate.

## (c) Corrections requested

ORCID gap: `datasets/schemas/orcid.md:63` states "13 with an orcid string" without an inventory pointer (owner dataset-engineer). The OpenAlex sidecar's pinned list has no under-report text (pinned, no edit asked). No other 13-wording gap found; `api-capture.md` unchecked. Matrix: keep "structurally satisfied" for manifest validation; add the chunk/profile and run ID principles (assignment lines ~1087-1096); state the shortfall against "representative" explicitly; correct the `.gitignore` premise; date the Scala gate and say sbt was not rerun.

## (e) Questions for the human (not blockers)

1. Does validator exit 3 (structurally valid, sources BLOCKED) count as "validation passes"?
2. Is the bounded, not-representative sample set acceptable for "representative legal sample files"? Crossref covers 1 of 5 DOIs.
3. Confirm retaining living persons' names, affiliations and provider-asserted ORCID iDs in this private repo (3I scoped decision), including four multi-candidate authors left unresolved.
4. Confirm the OpenAlex anchor contract tightening (3F followup N3) before any producer emits OPENALEX anchors.
5. Accept that the sidecar 13-vs-19 ORCID count stays history with the inventory as the current record.
6. Accept the known Stop-hook mtime-only false block.
