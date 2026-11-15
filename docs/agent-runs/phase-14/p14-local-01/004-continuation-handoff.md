# Record 004 — Continuation handoff and draft work orders (orchestrator, 2026-11-14)

**Status: DRAFT work orders. Nothing below has been executed by a subagent.**

The guard blocks subagent writes outside `CLAUDE_PROJECT_DIR` (record 001 R-2). The session that wrote records 000-004 is rooted in the Phase 5 checkout, so it cannot route `deploy-engineer`, `test-engineer` or `code-reviewer` work into this worktree.

## 1. Resume procedure (human)

1. Launch `claude` with the working directory `/home/namkhanh/ScholarChain-phase14`.
2. The new orchestrator verifies:
   - project root, branch `phase14/deployment-local` and HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`;
   - status: only `?? docs/agent-runs/phase-14/` is expected;
   - `sha256sum -c` of `sources/MANIFEST.sha256`, run from `docs/agent-runs/phase-14/p14-local-01/sources/`; expected 17 OK;
   - the hashes of records 000-004, which are returned in the originating session's report.
3. Route WO-P14-D1, then WO-P14-T1 and WO-P14-CR1, then repairs. Store reports as records 005 and later.
4. Before closing, compare the Phase 5 status in `/home/namkhanh/ScholarChain` with record 001 §1 (178 `??` lines, SHA-256 `3fd8be4f…73a1`). Concurrent Phase 5 sessions may legitimately change it. Report differences; do not "fix" them.

## 2. WO-P14-D1 — `deploy-engineer` (draft)

```text
WORK ORDER WO-P14-D1 (deploy-engineer) — LOCAL RECORDS AND TABLETOP ONLY

Authorization: P14-LOCAL-01 and addendum P14-LOCAL-01-HQ (record 000). This order is NOT a
deployment approval. The live prerequisites in your role file are NOT met: there is no approved
commit, plan checksum, account, Region or environment. Run no script. scripts/ is empty at this
baseline. Bash: only the read-only Git forms in docs/agents.md "Operator command forms".
Write only reports/deployments/phase-14/**.

Inputs (Read only):
- docs/agent-runs/phase-14/p14-local-01/000..003 and sources/** (verbatim P7/P10 copies,
  verified against their Git blobs: see record 002 §2).
- .claude/agents/deploy-engineer.md, .claude/commands/deploy.md, rollback.md, docs/agents.md.

Deliverables:
1. reports/deployments/phase-14/deployment-record-template.md
   - States: preparation status; rehearsal status and evidence type; independent review
     status; human acceptance status (PENDING); actual deployment status: PENDING.
   - Field groups, exactly as in record 000 §4: Provenance; Reviewed plan (with explicit
     invalidation rules); Target and authorization (rollback/teardown approvals recorded
     separately); Cost and bounds (USD 25 combined ceiling, ceiling is not authorization;
     budget alert vs immediate hard stop); Execution.
   - Per field: what the operator checks | against which artifact | mismatch that blocks.
   - Add a "Vector release targets" group derived from record 002 §3: release ID, per index
     bucket/indexName/definition, binding key, binding SHA-256, run-targets-v2 pin, P8
     generation and model fingerprints.
   - Every value UNKNOWN/PENDING. Never prefill approval. Invent no account, resource ID,
     digest, price or output. Use FIXTURE- prefixes only in the rehearsal file.
2. reports/deployments/phase-14/local-rehearsal.md — label TABLETOP; script execution NOT RUN.
   Scenarios A-G from record 000 §5. For each: precondition, expected result, observed
   (tabletop transition), evidence that would be retained, and the future real check. Smoke:
   follow sources/p10-632801a/query-request.json -> query-response-sync.json (queryId,
   evidenceIds, provenance runId) -> evidence.json/explain.json, and check one material claim
   (e.g. c-team-size) against the fixture source. Mark actual API execution NOT RUN. Keep four
   separate sections: commands executed (with exit codes), observed local behavior,
   simulated/tabletop transitions, future real integration checks. Fabricate no log or
   timestamp. Rollback: no prior deployment exists; record that limitation and require a
   separately approved recovery alternative. Teardown: fixture before/after inventories
   classified ephemeral / stateful / retained evidence / shared; execute nothing.
3. reports/deployments/phase-14/vector-binding-publication-design.md (addendum §2-§5) —
   DESIGN COMPARISON, kept separate from the rehearsal evidence:
   - publication order a-f with, per transition: producer, input artifact/revision,
     responsible actor (operator, verifier and mutation owner named separately), verification,
     failure condition and evidence to retain. Mark each step EXISTING (pinned P7 behavior,
     with file:line from sources/) or PROPOSED. Address the verification-to-use interval;
     do not claim a lock or freeze exists for P12 targets (none was found).
   - target-validity table P12/P13/P14/P7/P8: who invokes, which port, available now or
     dependency. A schema match does not prove a live target exists.
   - loss/restoration decision table: 5 cases from addendum §4, proposed behavior vs actual
     pinned P7 behavior (record 002 §3.4 E3: a same-name recreation with identical binding
     bytes is accepted as restoration for non-VERIFIED stages and the stage reloads), gap,
     owner, approvals, revalidation. No automatic recreate/republish/reuse/promotion.
   - the verbatim limitation from addendum §4 ("Current ports can verify equivalent content
     after restoration. They cannot establish immutable target-version identity or prove
     uninterrupted existence. Neither a binding checksum nor equivalent restored content
     supplies the missing versionId guarantee."), with stronger continuity routed to P7
     (port/contract) and P12 (infrastructure), status PENDING.
   - comparison table: requirement | pinned P7 source | P14 design | matched/mismatch/
     unverified | exact gap | responsible owner | required artifact/revision | recheck.
4. reports/deployments/phase-14/phase-14-local-report.md — the dependency table (from record
   003, columns as given), questions Q-P12-*/Q-P13-*, and your report contract.

Gate: self-check every state is PENDING/UNKNOWN where unverified; every source citation
resolves to a file under sources/; no approval or acceptance is prefilled.
Return the docs/agents.md report contract plus the role's added fields (all PENDING/NOT RUN).
```

## 3. WO-P14-T1 — `test-engineer` (draft)

This is independent verification, read-only. Markdown-only changes get no implementation-mirroring test (record 000 §7), so the agent writes **no file**. It returns a report with exact counts for this checklist:

- every record-000 §4 field present, with operator check, artifact and blocking mismatch;
- all five states present, and deployment PENDING;
- scenarios A-G each have expected and observed columns and an evidence type;
- no command claimed as run;
- each source citation exists in `sources/`, with the line numbers spot-checked;
- FIXTURE prefixes on every synthetic identifier;
- no prefilled approval;
- the 5 restoration cases;
- the verbatim limitation sentence;
- the comparison table columns;
- the dependency table columns.

The agent reports each failure with its owner (`deploy-engineer`).

## 4. WO-P14-CR1 — `code-reviewer` (draft)

The orchestrator supplies:
- the file list with SHA-256;
- `git status` and the record-002 source pack.

The reviewer focuses on:
- unsupported claims (tabletop presented as observed);
- contract drift from the pinned P7 sources (field names, hash rule, etag treatment, E3 restoration behavior);
- ownership (no script or Terraform authored);
- missing invalidation rules;
- cost-ceiling wording;
- any statement implying P12/P13/P14 integration or Phase 14 completion.

The orchestrator stores the verdict as a record.

## 5. Gates for the worktree session

- `sbt check` is the repository definition of done, but this order changes Markdown only.
  - Run it only if a later Stop hook (`verify-tests-ran.sh`) requires a fresh marker.
  - Use JDK 17 (`-java-home /usr/lib/jvm/java-17-openjdk-amd64`).
  - Never report it as passing without its observed exit status.
- Do not commit, push, deploy, clean up or record human acceptance (record 000).
