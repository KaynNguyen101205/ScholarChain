# code-reviewer report 01 (Phase 3D): APPROVE

Archived by the orchestrator. Read-only reviewer output (Read/Grep/Glob; ran no commands, relied on the orchestrator-supplied evidence). Not a human acceptance record.

```text
STATUS: COMPLETE
OWNER: code-reviewer (read-only)
VERDICT: APPROVE. No blocker or medium defect. Two LOW findings, non-blocking.

VERIFIED IN CODE
- Refusal order: main (acquire_dblp.py:864-881) refuses on gate reasons, calls Acquisition.preflight() with transport=None, only then (transport_factory or build_real_transport)(). evaluate_gates (353-397) requires READY, positive stage limits, valid work order, .gitignore rule, safe destination. Manifest keeps limits 0/0 and CODE_PRESENT_NOT_AUTHORIZED (manifest:14-16, 235). Static refusal test (test_cli_and_offline.py:156-186) not weakened.
- Real transport reach: dblp_http_transport imported only in build_real_transport (791-795); no CLI URL/host/transport option; only injection point is the Python-level transport_factory (tests). Budget takes the minimum of profile, order and hard constants (472-476); load_profile rejects larger manifest values (171-177). A manifest edit plus a self-written record is the documented unprovable-authorship gap (manifest-schema.md:238); docs do not overclaim.
- Transport: ssl.create_default_context() with CERT_REQUIRED, pinned host, fixed path regex, http.client (no redirect handling), one connection per request, Accept-Encoding identity, no retry/resume.
- Redirects/requests: any 3xx rejected; body drained <=4096 bytes and counted (568-571, 594-599); every attempt counted before sending (538); order 4 HEAD then 4 GET within ceilings.
- Byte accounting: read_body (601-634) counts each chunk cumulatively before comparing with object and cumulative caps; failed/incomplete responses counted; HEAD with body aborts (cap 0). Cap leaves 185 bytes slack; sidecars need <=~111.
- Files: gzip streamed to a single .part opened "xb"; size, pinned MD5 and sidecar MD5 verified; renamed not copied; final never overwritten (704-707); no unlink anywhere; existing .part / non-regular file / unverifiable final refuse pre-network (484-507); resolve_destination (322-337) rejects symlink components and confirms resolution under datasets/cache; ETag only a change token.
- Evidence: record written exclusively, fake output labelled FAKE_TRANSPORT_TEST_NOT_ACQUISITION_EVIDENCE; no decompression; tracked manifest keeps PENDING_ACQUISITION (manifest:138-148).
- DTD route uses versioned 2023-06-28 URLs tagged HUMAN_SUPPLIED_CURSOR_ADVISORY, "not verified by Claude"; live dblp.dtd kept as inherited observation (manifest:135, 200); DEC-2, personal data, copyright and privacy pages remain open/unverified.
- Test split not weakened (planner/validator AST no-write check 188-196, import ban 111-116, socket-patch test 258-265; transport directory listing pinned 105-109). 59 tests are non-tautological (e.g. test_a_valid_work_order_cannot_make_a_blocked_route_run). The real HttpsTransport has no behavioural test, deliberate under the offline order.

FINDINGS (LOW, non-blocking)
1. SP-LOCAL-CACHE-IGNORE-RULE SATISFIED (manifest:68-73). Justified as a working-tree statement with honest wording and cited 3C evidence; no must-be-committed prerequisite added. Gap: .gitignore remains an uncommitted modification and the validator/planner count the prerequisite SATISFIED without re-checking; in a fresh clone lacking the rule the manifest would still say SATISFIED, though the downloader's ignore_rule_present (340-345) re-reads .gitignore and fails closed on --execute. That re-check is a text match on four literal lines, not `git check-ignore`, so a later negation line, nested .gitignore or info/exclude would not be detected. Owner: dataset-engineer (wording); commit is a human/build-engineer matter.
2. Uncaught exceptions at edges (acquire_dblp.py:721, 741, 675, 873-875): destination.mkdir, a transport_factory failure, and write_record raising AcquisitionError (called outside run's try) escape as tracebacks instead of exit codes 4/5; a FileExistsError on open(part, "xb") after a counted GET leaves that response unclosed. Budgets and byte counts not violated. Owner: dataset-engineer.

MANUAL ACTION REQUIRED (reviewer's suggestion): before any future approved run, a human or build-engineer confirms /datasets/cache/ is committed in .gitignore.
NEXT GATE: orchestrator accepts Phase 3D; execution work order, DEC-2 and other human decisions still required before any network use.
```

## Orchestrator disposition

- Finding 1 and finding 2 are low and non-blocking, so they were not routed in this order and are carried forward. Finding 2 concerns failure-path ergonomics, not the bounds.
- The reviewer's "confirm the rule is committed before a future run" is a reviewer precaution. The orchestrator found no requirement to commit it in `CLAUDE.md` or `docs/agents.md` (see `03-orchestrator-inspection.txt`). It is recorded as a human-optional check, not a prerequisite.
- This is not a human acceptance record.
