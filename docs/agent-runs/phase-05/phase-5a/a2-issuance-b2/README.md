# b2 issuance proof copies (orchestrator-assembled; excluded from commits)

Built 2026-11-10 by the orchestrator after code-reviewer APPROVE (record 420) with:
`python3 -I -B datasets/scripts/build_openalex_venue_year_issuance.py --templates docs/agent-runs/phase-05/phase-5a/a2-issuance-b2/templates-2026-11-10 --issuance-date 2026-11-10` (exit 0).

Observed sha256 (equal to record 416's reported values):
- templates-2026-11-10/openalex-venue-year-2026-11-10.ISSUED.yaml 9e681e9c943a234ec139cf6a1f578f3bd106a9d15ca1c61aef4f983c63eae760
- templates-2026-11-10/dataset-manifest.ISSUED.yaml 7b7c8e7b4f50d03804b433e36663e3017fdcf904f4fb72b79f386a7018891e7b
- templates-2026-11-10/LICENSES.ISSUED.md a70c82f969e4bb79f7a62e8fba6dc8c07a2ecca262f4d652ed87a300b5ad9413

Inputs (DRAFT, reviewed in record 420): order bbc5173d…, manifest 3f4836ab…, LICENSES.md c42da205…, builder 6d1e1f7c….
No `--fill` was run: it needs the human's own b2 issuance record, executor and retention date. For an issuance date other than 2026-11-10, rebuild the templates for that date; `--fill` then removes the untracked DRAFT order file, so commit the DRAFT (or keep a pinned copy) before running it (record 420 L1).
These templates issue and authorize nothing.
