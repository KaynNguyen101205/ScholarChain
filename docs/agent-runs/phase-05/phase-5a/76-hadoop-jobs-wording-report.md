# Record 76: hadoop-engineer report 5A-HE-4 (JOBS.md wording re-pin)

Stored by the orchestrator. Order `74`. Documentation only; no code or test change; no sbt.

`modules/hadoop/JOBS.md` sha256 `1c2e0160e3aaf2a1…6a8d` → `f2c4ad3ec3f58b526568ce3b348927cc826bbc15927b3c9ff96667c2a59ce745` (orchestrator-verified); 1609 lines before and after.

- **:1372** BEFORE: "Both policies are **DRAFTS pending human acceptance** (SHA-256 `e4a7a63e…929a` and `910ecd01…3606`): until they are accepted, no `blocking-key-v2` run is accepted evidence." AFTER: "Both policies are **ACCEPTED by human order `phase-5a/68`** and frozen (SHA-256 `a742dfcbe525f81a…428a` and `38ff0bb993788d71…7fd8`; full hashes in record `phase-5a/72`): a `blocking-key-v2` run made before that acceptance or from an uncommitted tree is not accepted evidence (BK2 Status)."
- **:1374 (H1)** BEFORE: "…(`featureSetVersion` is null when no label was bound)." AFTER: "…: a run refused for an unsupported label writes no outcome (the outcome writer's null `featureSetVersion` branch is defensive and unreachable, record `phase-5a/65`)."
- **Line-number citations into BK2/CF2:** none; every JOBS.md citation is by section, and no section was renumbered.

Owner checks: no "draft" remains in JOBS.md (orchestrator re-grep: 0); policy files hash to record 72 values. Nothing returned for human decision.
