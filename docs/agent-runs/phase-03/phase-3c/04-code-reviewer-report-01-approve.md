# code-reviewer report 01 (Phase 3C): APPROVE

Archived by the orchestrator. Read-only reviewer output, stored as issued. Not a human acceptance record.
The reviewer ran no commands and relied on the orchestrator output in `03-orchestrator-verification.txt`.

```text
STATUS: COMPLETE
OWNER: code-reviewer (read-only)
VERDICT: APPROVE (one low-severity documentation defect, non-blocking)

FINDINGS
1. LOW, stale statement. datasets/dataset-manifest.yaml:68-73 (SP-LOCAL-CACHE-IGNORE-RULE).
   Statement reads ".gitignore has no entry matching datasets, raw, sample, or .gz, so a local raw cache path is unprotected."
   The working tree now has /datasets/cache/ at .gitignore:104, so the statement is false and the planner prints it.
   The prerequisite is correctly kept OPEN (change uncommitted, owned by build-engineer); not asked to clear it.
   Fix: reword to say the rule exists in the working tree but is uncommitted and not yet reviewed by build-engineer; close with evidence only after build-engineer's gate.
   Owner: dataset-engineer (wording), build-engineer (confirmation to close). Can wait for the next work order.

VERIFIED AGAINST THE ORDER
1. Destination-aware readiness (validate_manifest.py:1788-1818, manifest 42-74): SP-RAW-BUCKET required_for_destination S3, dropped only when every non-NOT_PLANNED route is LOCAL_CACHE; default S3; OpenAlex/Crossref/ORCID keep the blocker; SP-PERSONAL-DATA-POSITION kept OPEN, no legal basis or retention invented; validator lines 877-884 reject narrowing/moving the marker; proposed LOCAL_CACHE destination remains a route blocker.
2. LOCAL_CACHE: canonical path enforced (1239-1243); 16 bad paths tested; s3_raw_prefix separate; planner prints "future cloud destination, not selected" (plan_acquisition.py:79-87); OpenAlex prints S3 only.
3. observed_downloaded_size and local_sha256 stay PENDING_ACQUISITION (manifest 137-147), test asserts non-blocking; JDK 17 moved to deferred_downstream_requirements, UNVERIFIED, "later Hadoop parser work" (line 265).
4. Profile (manifest 205-231) labelled PROPOSED, "authorizes nothing", matches every figure in the order; authorized_limits 0/0; test rejects APPROVED.
5. advisory_source HUMAN_SUPPLIED_CURSOR_ADVISORY; planner prints "not verified by Claude"; DTD MD5 recorded as reported_md5; no invented captures; planner exits 4 before any manifest read for --execute/--download/--allow-download; no downloader code.

TESTS: test_local_destination.py is meaningful (mutation-style negatives, planner stdout contract, READY path); the profile test is partly a pin test, acceptable. Retargeting the `shared` case (test_modes_and_readiness.py:194-197) to SP-PERSONAL-DATA-POSITION does not weaken coverage; bucket blocking for other sources and S3 DBLP is covered in new tests.
.gitignore: single anchored rule before the final `!docs/**/*.md`; authored files not ignored.

ASSUMPTIONS: trusted orchestrator output; read the manifest only to line 471 (later sections of other sources unreviewed; grep and readiness logic show no change to them).
RISKS: none blocking.
MANUAL ACTION REQUIRED: build-engineer review of the .gitignore rule before it is committed.
BLOCKED-ON OWNER: none
NEXT GATE: Orchestrator stores this report; optionally route finding 1 to dataset-engineer and the .gitignore review to build-engineer.
```

## Orchestrator disposition

Finding 1 is low severity and non-blocking, outside "verified blockers", so it was not routed in this order. It is carried forward for the next dataset work order.
