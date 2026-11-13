# Record 752: entity-resolution-engineer 5A-ER-FREEZE (order 749): COMPLETE

Stored by the orchestrator. It condenses the owner's report and adds the orchestrator's checks.

## Owner report (condensed; values verbatim)

- **File created:** `modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json`.
  - SHA-256 `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`, 17,262 bytes, `writtenAtUtc` 2026-11-13T00:16:52Z.
  - The owner wrote it with a python3 -I generator in the session scratchpad. The generator writes only the owned path and refuses to overwrite.
  - The owner did not run sbt, git commit or the CLI. It opened nothing under pool/, the gold directory, a return CSV or a decision part file.
- **Every hash in order 749 matched what the owner recomputed.** That covers:
  - 6 policies, the prompt pin and prompt, and `decision-local-profile-v1.conf`;
  - 18 scorer and 18 tool sources;
  - the J10 Dc and run-outcome, the J11 completions, and the b2 base completion.
- **Dc contents:** each Dc lists exactly the two pinned part files. Its candidate entry is the base run and completion, and its class is REAL_SAMPLE_DERIVED. The 4e candidate entry carries blocking-key-v1 and candidate-features-v1, so A-1 holds.
- **J11:** each J11 completion binds its decision run, its base run and RR `d537eacd`.
- **laPinnedSha256:** read from the "Inputs, pinned" row the way `laPinFromScoring` reads it, giving `a7f31b03…3662`.
- **Grid and salt:** they equal `Sensitivity.scala` and `ErrorAnalysis.Salt`.
- **Byte form:** re-dumping with `json.dumps(indent=2, ensure_ascii=False)` reproduces the file byte for byte, in toJson key order with integral numbers. The six `IdShapes` regexes give 0 hits over every key and string.
- **Values the owner chose:**
  - candidate-features-v1 and blocking-key-v1 are status `FROZEN`, with acceptanceRecord `docs/agent-runs/phase-04/phase-4e/09-orchestrator-policy-acceptance.md`, which lists exactly `6069a14b…` and `3699513d…`.
  - scoreFunction is the first two sentences of MS §5.2, verbatim.
  - The 18 scorer sources are under `modules/core/src/main/scala/scholarchain/`:
    - all 8 `matching/*` files;
    - `domain/{MatchDecisionV2, LlmAdjudication, DecisionRunCompletion, PairReviewQueueItem (MatchScoringLabel), MatchCandidates, SourceRecords, Values, IdHash, ResolutionIds}`;
    - `config/ConfigFields`.

    The owner checked the cited ones against the hashes match-scoring-v1 cites.
  - The 18 tool sources are every file of `modules/entity-resolution/src/main/scala/scholarchain/evaluation/`.
  - The contracts are pinned `commit:32b660f3…`.
  - The statements are ID-free.
- **Risks the owner named:**
  - The manifest cites review record 751, which had to approve before the commit. It did: record 751 is APPROVE.
  - The untracked manifest makes `modules/entity-resolution` dirty until it is committed.
  - A later edit of any pinned file needs a new freeze manifest.
  - The scorer list is the policy owner's choice.

## Orchestrator checks

- `sha256sum` gives `2ccedbb5…2fad`, which equals the owner's value.
- `java -jar …/entityResolution-assembly-0.1.0-SNAPSHOT.jar check-freeze --freeze <abs manifest> --repo-root /home/namkhanh/ScholarChain` was run with JDK 17 and jar `72ed5638…24dd`. It printed **`FREEZE_VALID 2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`**, exit 0.
- The values for development, leakage, sets, policies and contracts equal order 749 and records 747, 748 and 751.
- The protected-value substring check (record 753) also covers the manifest.
