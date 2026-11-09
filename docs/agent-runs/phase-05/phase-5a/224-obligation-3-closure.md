# Record 224: obligation 3 closed for its stated local scope (human order 223 §1)

Orchestrator record of the human's decision. **Obligation 3 is CLOSED for its stated local scope** (blocking-key-v2 venue/affiliation families and candidate-features-v2, as accepted in human order 68, implemented in 62fb992 and replayed from the committed tree). Larger-sample limitations and the other closure obligations stay OPEN.

| Evidence | Value |
|---|---|
| Replayed SHA | `4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3` (C2; no `modules`, `build.sbt` or `project` change since `62fb992f99f510092292014d5237bf2a62145321`) |
| Record | 207; log `207-replay-evidence/replay-4255f3b2b1d0.log` sha256 `2d4ea625ffb627b1dd1e46a181fa36ea16605ec4c2eacc3f0babb00e58d8eb10` |
| Gate reused | `gates/check-197` (exit 0; contractTests 932, core/core212 1783, hadoop 2030, sparkAnalytics 97) |
| v1 byte comparison (H5(a)) | replay `run-4e…d0a` vs committed candidate-a: 38 files, 35 SAME, 3 DIFFER (run-level only: baseCommit, timestamps, tree statement, staged-completion hash, framework counters); 6/6 published parts and 7/7 job completions byte-identical; fresh rerun `run-5a…a0a` runId-masked-equal on all 6 consumer parts |
| v2 labels and counts (H5(b)) | source-v2 `openalex-slice-v2`, identifier-v2, candidate-v2 all SUCCEEDED; candidate labels `blocking-key-v2` / `candidate-features-v2`; blocks 155, coverage 278, candidates 24 (5 WORK, 19 MENTION), links 0, overflow 0, rejects 0 |
| H6 real-data coverage | WV 15 blocks, all SINGLETON, 0 cross-source; RA 20 blocks, all SINGLETON, 0 cross-source; added WORK pairs 0; added MENTION pairs 0; candidates citing a WV or RA block 0 |

**Open (not closed by this decision):** the larger-sample limitations (the measured slice is the 4E demo sample; the families add no cross-source pairs there) and every other Phase 5 closure obligation.
