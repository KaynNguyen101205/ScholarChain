# Record 195: code-reviewer 5A-CR-26 — A2 test changes, issuance package and final Stage-R-only text (record 193): APPROVE

Stored by the orchestrator. Order `194`. Read-only (Read, Grep, Glob); pins compared character by character against records 185, 193, `a2-issuance/SHA256SUMS` and the constants in `openalex_venue_year_states.py` and `build_issuance.py`. **No blocking finding.**

## Confirmed (order items 1-7)

1. Every assertion removed from a tracked-state test reappears on a copy at equal or greater strength (`test_openalex_venue_year.py` :79, :101, :173, :201, :1387, :1536, :1557; `test_crossref_cohort_validator.py` :170-178); mutants killed in both states (`mutants-tracked.txt:24`, `mutants-proof-issued.txt:24`). `classify()` (`openalex_venue_year_states.py:162-192`) accepts only DRAFT (order `dda08b49…`, section `9e69f1f5…`) or ISSUED (backwards and forwards reconstruction of order and section, record a canonical `docs/agent-runs/` regular file with the stated sha256) — the only free inputs are the record path and digest; the ISSUED pairs equal `build_issuance.py:16-55`. The overlay is a `mock.patch.object` context manager (`states.py:225-237`) imported only by three test files.
2. Baseline relaxations allow exactly the DEC-3 line and the privacy line (exact before/after) (`test_crossref_cohort_validator.py:195-202`; `test_orcid_anchor_validator.py:626-635`).
3. Issuance diffs change only what item (1)(b) lists; the ISSUED note equals the validator's fixed note (`manifest.issuance.diff:48` vs `validate_manifest.py:944-947`); tokens: order P=2 H=2 O=0, manifest P=2 H=2 O=1, LICENSES none.
4. `fill_issuance.py` performs steps 2-5 and nothing else (refuses leftover tokens).
5. Proof outputs support the post-issuance claims (`validator-proof-issued.txt:1,93-96`; `gate-proof-issued.txt:4-12`).
6. Item (1)(a)/(c) pins match; items (2)-(10) authorize nothing beyond Stage R.
7. Record 187 findings 1-5 closed.

## Findings (non-blocking) and orchestrator actions

1. **LOW — template derivation outside the venue-year section not machine-checked.** Fix: before issuance, rerun `build_issuance.py` on the pinned DRAFT tree and confirm it reproduces the three templates. **Done by the orchestrator now (observed):** `python3 -I -B a2-issuance/build_issuance.py <repo> <scratch>` exit 0; outputs `ed302832…c079486` (order, P=2 H=2 O=0), `b0dd06b7…c218b0` (manifest, P=2 H=2 O=1), `a4c9dbac…b829e2` (LICENSES), source manifest `3121f6f8…1e47` — identical to the stored templates. To be repeated at issuance.
2. LOW — `fill_issuance.py:16-36` checks no hash before writing; relies on the manual step 1 (the orchestrator will run the item (1)(a) checks and the finding-1 reproduction immediately before the fill). Hardening (assert the six hashes) is optional for dataset-engineer.
3. NIT — `fill_issuance.py:17` accepts non-canonical record paths (`./`, `//`); caught later by the validator (`validate_manifest.py:5055`) and `classify` (`states.py:176`). The orchestrator will use a canonical path.
4. **LOW (provenance) — full-suite outputs not stored. Done by the orchestrator now:** `full-suite-tracked.txt` `dee0f389…`, `full-suite-proof-draft.txt` `d9ffff86…`, `full-suite-proof-issued.txt` `9aa51243…` copied into `a2-issuance/`; `SHA256SUMS` regenerated (16 files).
5. LOW (cost) — copy-based tests reread the sample tree on every call (`states.py:240-243`); plausible contributor to the suite time going 519 s → 909 s (unmeasured). Optional fix: pass `support.samples()`.
6. NIT — LICENSES template line 71 stale after issuance (accepted as history).
7. INFO — `classify` cannot tell who wrote the issuance record (procedure guarantees it); the issuance commit must include the record at P (else ISSUED-state tests fail on a clean checkout); any later reviewed change to the venue-year section (e.g. `source_pin` CONFIRMED) makes `classify` raise and needs a reviewed test update; the Stage-R-only limit is procedural (record 187).

**Manual action (reviewer):** remove the git-ignored proof copies only after finding 4 (now done). They also contain copies of `docs/agent-runs/**`, including the held-out `pool/` membership files, inside the git-ignored `datasets/target/`.
