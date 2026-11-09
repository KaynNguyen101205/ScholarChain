# Record 196: commit proposal — A2 package and evidence (C1), ratified factory change (C2) (human order 168 §4)

Prepared by the orchestrator. **Not committed. Not pushed.** Base HEAD `62fb992f99f510092292014d5237bf2a62145321`. The obligation-4 policy and reference package is kept out of both commits so its acceptance state stays clear (§4).

## C1 — U4 A2 local preparation package and its evidence

**datasets/** (21 paths; every tracked change under `datasets/` at this time):

```
M datasets/LICENSES.md
M datasets/README.md
M datasets/dataset-manifest.yaml
M datasets/schemas/api-capture.md
M datasets/schemas/manifest-schema.md
M datasets/schemas/openalex.md
M datasets/scripts/validate_manifest.py
M datasets/tests/test_cli_and_offline.py
M datasets/tests/test_crossref_cohort_validator.py
M datasets/tests/test_orcid_anchor_post_run.py
M datasets/tests/test_orcid_anchor_validator.py
M datasets/tests/test_orcid_works_pilot.py
A datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml
A datasets/sampling-policy/openalex-venue-year-v1.json
A datasets/schemas/openalex-venue-year-documentation-read.md
A datasets/scripts/capture_openalex_venue_year.py
A datasets/scripts/export_dblp_private_reserialized.py
A datasets/scripts/finalize_openalex_venue_year.py
A datasets/scripts/openalex_venue_year_transport.py
A datasets/tests/openalex_venue_year_states.py
A datasets/tests/test_openalex_venue_year.py
```

**docs/agent-runs/phase-05/phase-5a/** (A2 evidence; record 80 is already tracked): `90-human-order-commit-obligation4-u4.txt`, `91-commit-result.md`, `94-dataset-a2-preparation-order.txt`, `108-dataset-a2-preparation-report.md`, `110-code-reviewer-a2-package-report.md`, `111-dataset-a2-repair-order.txt`, `123-dataset-a2-repair-report.md`, `123-dataset-a2-repair.diff`, `127-code-reviewer-a2-repair-report.md`, `128-dataset-a2-repair-2-order.txt`, `139-dataset-a2-repair-2-report.md`, `139-dataset-a2-repair-2.diff`, `143-code-reviewer-a2-repair-2-report.md`, `144-dataset-a2-repair-3-order.txt`, `153-dataset-a2-repair-3-report.md`, `153-dataset-a2-repair-3.diff`, `154-code-reviewer-a2-repair-3-order.txt`, `157-code-reviewer-a2-repair-3-report.md`, `168-human-order-final-policy-gold-a2.txt`, `172-dataset-a2-docs-and-stage-r-order.txt`, `180-dataset-a2-docs-report.md`, `180-dataset-a2-docs.diff`, `181-code-reviewer-a2-docs-order.txt`, `183-code-reviewer-a2-docs-report.md`, `184-dataset-a2-stage-r-text-revision-order.txt`, `185-dataset-a2-stage-r-text-report.md`, `185-dataset-a2-stage-r-text.diff`, `186-code-reviewer-stage-r-text-order.txt`, `187-code-reviewer-stage-r-text-report.md`, `188-dataset-a2-issuance-change-order.txt`, `191-dataset-a2-issuance-change-report.md`, `192-dataset-a2-state-independent-tests-order.txt`, `193-dataset-a2-state-independent-tests-report.md`, `193-dataset-a2-tests.diff`, `194-code-reviewer-a2-issuance-package-order.txt`, `195-code-reviewer-a2-issuance-package-report.md`, `196-commit-proposal-a2-and-factory.md`, and `a2-issuance/` (16 files listed in its `SHA256SUMS`).

Every `docs/agent-runs/phase-05/…` path that a tracked `datasets/` file references (90, 94, 110, 111, 128, 144, 172, 184) is in this list (orchestrator grep; references found only in git-ignored proof copies are not needed).

**Proposed message:**
```
phase-05: add U4 A2 OpenAlex venue-year local preparation package (DRAFT, not issued) and its review evidence

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## C2 — ratified ownership refinement (human order 168 §3)

`docs/agents.md`, `.claude/agents/hadoop-engineer.md`, and records `95-factory-ownership-refinement-report.md`, `95a-agents-md.UNRATIFIED.diff`, `95b-hadoop-engineer-OPTIONAL.UNRATIFIED.diff`, `171-factory-ratified-95-order.txt`, `174-factory-ratified-95-report.md`, `174-factory-ratified-95.diff`.
```
docs: apply ratified 95a/95b ownership refinement (ER semantic ownership in every version; decision/resolution jobs to hadoop-engineer)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## Excluded (stay untracked)

- **Obligation-4 package (pending your acceptance; proposed as its own commit C3 after acceptance):** `modules/entity-resolution/policy/researcher-resolution-v1.md`, the two `tests/contracts/**` reference files, every other untracked record in `phase-5a/` not listed under C1 or C2 (the obligation-4 process records from 96 onward, `155-jdk-probe/`, 169, 170, 173, 175-179, 182, 189, 190, 197).
- `pool/` (held-out membership; order 90 D1) and record 05 regeneration files; all git-ignored `datasets/cache/**` and `datasets/target/**`; untracked Phase 4 run directories listed at session start.

## Before committing (procedure)

1. Re-hash every C1/C2 path; stage exactly these paths (`git add -- <path>…`), confirm `git diff --cached --name-status` equals the lists above, commit, and report the SHA; stop before push.
2. After C1 and C2, `git status --porcelain --untracked-files=no` must be empty (no other tracked change exists today).
3. **Replay of 62fb992 (separately authorized):** the record 89 script replays the current HEAD and refuses a dirty tracked tree. After C1/C2 HEAD is no longer 62fb992, but neither commit touches `modules/**`, `build.sbt` or `project/**`, so the replay over the new HEAD exercises the same obligation-3 code. Alternative that needs no commit: replay in a separate `git worktree` checked out at 62fb992. Your choice.
4. Run `sbt check` (JDK 17) after the commits before any replay.
