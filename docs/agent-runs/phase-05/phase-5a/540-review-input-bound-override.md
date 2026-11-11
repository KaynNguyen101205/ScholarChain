# Record 540: code-reviewer 5A-CR-B2-BOUND — APPROVE (run-specific maxInputBytes override, record 539)

Stored by the orchestrator. Read-only review of human order 537 / order 538 / return 539 (five files hashed in record 539).

**Verdict: APPROVE.** Nothing blocks the b2 run.

Seven checks hold with line evidence (reviewer, summarized):
1. Defaults: absent the flag, both runners build the previous bounds (64 MiB, IdentifierPipeline.scala:88, CandidatePipeline.scala:85) and the child command is unchanged (`childArguments(None)` empty).
2. Only `maxInputBytes` changes (`bounds.copy(maxInputBytes = v)`); in the drivers it feeds only the input check and the manifest.
3. Validation: ASCII-digit pre-filter before `toLongOption` (blocks Unicode digits), overflow → refused, ≤0 / >134,217,728 refused, repeated flag refused, odd argument count refused earlier; refusal exits 2 before `supervise`.
4. The child prints and the driver uses the same `bounds`; strict `>` input check; manifest `parameters.maxInputBytes`; refusal detail and stdout lines truthful.
5. Tests pin the T−1 / T boundary for both runners, default and ceiling recording, and the child round trip.
6. Record 539's frozen-contract statement is accurate (strict outcome/completion field sets; no bound or manifest hash).
7. JOBS.md accurate except F1.

Findings (both low, non-blocking, owner hadoop-engineer):
- **F1** JOBS.md:1042 says kill grace keeps its design value and no flag reaches it; the pre-existing `--kill-grace-seconds` does set it. Orchestrator confirmed the sentence and the flag (LocalIdentifierRunner.scala:98, :175). Not a behavior change.
- **F2** InputBoundOverrideSpec.scala:199 / :339 "nothing written" assertions cannot fail (parse never creates the directory); the exit-2 path through `main` is untested. The property holds by code reading.

Informational: I1 leading zeros accepted (canonical value recorded); I2 a misspelled flag fails safe on b2 (90,265,026 > 64 MiB → refused, not widened); I3 a manifest showing 67,108,864 cannot distinguish explicit-default from default — only the stdout `override=` line can.

**Orchestrator disposition:** F1 and F2 are deferred to a follow-up hadoop order before any commit of this change, so the reviewed tree (code diff 0e5ccd8c…) stays fixed for the b2 run. The b2 run order 541 asserts the `max.input.bytes=` / `max.input.bytes.override=true` stdout lines and does not pass `--kill-grace-seconds`.
