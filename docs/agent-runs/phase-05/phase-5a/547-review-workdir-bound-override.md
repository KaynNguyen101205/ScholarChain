# Record 547: code-reviewer 5A-CR-B2-WORKDIR — APPROVE (candidate maxWorkDirBytes override, F1/F2; record 546)

Stored by the orchestrator. Read-only review of human order 543 / order 544 / return 546 (six files hashed in record 546; diff b4cfb81f…).

**Verdict: APPROVE.** Six checks pass with line evidence (reviewer, summarized):
1. Default 256 MiB unchanged (CandidatePipeline.scala:101); the override copies only `maxWorkDirBytes`; default child command byte-identical; pairs, blocks, deadline not overridable; kill grace only via the pre-existing flag; identifier runner unaffected.
2. ASCII-digit parse, overflow and ≤0 / >1 GiB refused, repeated flag refused; `main` exits 2 before `supervise`, the first code that creates directories.
3. The one effective value reaches every work-dir check: watchdog, polled breach, post-job sample, J06 projection, final sample, commit-time outcome-bytes check, after-commit breach; manifest, outcome and stdout provenance truthful.
4. F1 accurate (JOBS.md:1042); F2 entry-point tests run both runners by main class and can fail (success controls populate the asserted locations; stderr usage check excludes other exit-2 causes).
5. Tests meaningful (below peak BOUND_EXCEEDED with the exact value; above peak and ceiling SUCCEEDED with the same candidate IDs; round trip; combined flags).
6. JOBS.md accurate; no frozen contract, gate or modules/core change.

Informational findings (non-blocking): I1 with two invalid flags only the first is named; **I2 the J06 projection must fit in `bound − sample` — for b2, up to 5,000 pairs project to about 179 MB, so a run under 1 GiB can still stop with `WORK_DIR_PROJECTION`, whose detail does not name the bound (run expectation for the human)**; I3 detail check by prefix (closed by exact manifest/outcome assertions); I4 runner working directory not checked (no I/O on the refusal path); I5 leading zeros accepted, unknown flags ignored (fails safe).

**Orchestrator disposition:** no change requested. Order 548 (b2 run-03) proceeds; I2 is stated as a run expectation and order 548 already requires the exact bound kind and detail on any stop.
