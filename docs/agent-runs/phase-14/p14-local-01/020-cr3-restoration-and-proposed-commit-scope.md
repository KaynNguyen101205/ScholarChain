# Record 020 — Option (c) selection, exact CR3 restoration, and the proposed commit scope (orchestrator)

- Authority: the human's message in the worktree session ("ScholarChain-Phase14") on 2026-11-14.
- Records 018 and 019 are unchanged.
  - Record 018 stays the historical account of the acceptance (SHA-256 `fb8d00df7427c768f82d35d7aca57abf5378b441bb4977add2bbc6b3f43e429a`).
  - Record 019 resolved the earlier loss of the accepted bytes (SHA-256 `104a8e925880eb23759ca2a1d2d9ae3493e8f96dc7785a88de6ee7e7c7bff40d`).
- **Commit authorization: NOT GRANTED.** Nothing was staged, committed, pushed, merged, published, loaded, run in the cloud or paid for.

## 1. The human's selection and authorization (verbatim excerpt)

> I choose option (c): use the already accepted, recovered CR3 snapshot as the
> basis for a later commit decision. Preserve CR5 and the P7 CLI delta separately.
>
> This explicitly authorizes deploy-engineer to restore the four recovered CR3
> files to their original reports/deployments/phase-14/ paths.
>
> It does NOT authorize staging, committing, pushing, merging, publication,
> loading, cloud execution or spending.

## 2. Pre-restoration verification (orchestrator, before any live-path change)

| Check | Result |
|---|---|
| `preserved/cr5-current-snapshot/MANIFEST.sha256`: file SHA-256 | `52588f6fcf83e7083d1389dbee75764cc756cfe1bedf1a6173cc4d015110ba98`, equal to record 019 |
| Same manifest: `sha256sum -c` | 11 OK, 0 failed |
| `preserved/cr3-recovered-snapshot/MANIFEST.sha256`: file SHA-256 | `adce047b556882260c18aca3b13db96ffd3124a6be70784d35174b7574dd33ac`, equal to record 019 |
| Same manifest: `sha256sum -c` | 9 OK |
| Four recovered files against the accepted hashes in record 018 | 4 of 4 OK |
| Byte-fragility check of the recovered files | LF only, single final newline, 0 CR, 0 TAB, 0 trailing whitespace. Non-ASCII is limited to UTF-8 symbols. |

Nothing mismatched, so the restoration proceeded.

## 3. Restoration (WO-P14-RESTORE-01, deploy-engineer)

- **Method.** deploy-engineer may not use `cp`, because the copy command is outside its operator command forms. It read each recovered file whole with the Read tool and wrote the destination with the Write tool, removing only Read's line-number prefixes.
- **What the agent reports.** It ran no Bash, script or Git command. Line counts read and written were 229, 196, 159 and 141. It touched no other path.
- **Agent limit.** The agent could not hash the files, so the orchestrator verified them.

| Source (recovered copy) | Destination (live) | Before (CR5) SHA-256 | After SHA-256 | Bytes | `cmp` vs source | Accepted hash (record 018) |
|---|---|---|---|---|---|---|
| `docs/agent-runs/phase-14/p14-local-01/preserved/cr3-recovered-snapshot/reports/deployments/phase-14/deployment-record-template.md` | `reports/deployments/phase-14/deployment-record-template.md` | `0cfd99b86944d04759a24991b817a2fe374b9bcf4008bd894ba96d32e42d4e6a` | `f0d002fd267a27eb965680cf014ddac6d00ca06b6ee51ca6e99e367a84f07fae` | 33390 | IDENTICAL | **MATCH** |
| `…/cr3-recovered-snapshot/reports/deployments/phase-14/local-rehearsal.md` | `reports/deployments/phase-14/local-rehearsal.md` | `66c0b360186c013f76ff94667a55020aaaa031ca26449562d954299607f266b2` | `edf88abccafca4ce22be137e6c64cd21addc3cafceae433197647a4a6aa9e691` | 25428 | IDENTICAL | **MATCH** |
| `…/cr3-recovered-snapshot/reports/deployments/phase-14/vector-binding-publication-design.md` | `reports/deployments/phase-14/vector-binding-publication-design.md` | `9256ce787c1652ef4deab74abe5deaf509c032968a8426bbbc62696d7a220162` | `813ea5d1dc4d6c4b74a4047869d7bf64f645449dc3aa586e4acef54e32b2f893` | 43648 | IDENTICAL | **MATCH** |
| `…/cr3-recovered-snapshot/reports/deployments/phase-14/phase-14-local-report.md` | `reports/deployments/phase-14/phase-14-local-report.md` | `bb4a2787e3c92a426999313ef3a40ff4a51c681ed66d0468db65c74d31f4d95a` | `f9a4742a46c653949c269f473b25b4cde37cdc0044e8c945ca1eb76702784842` | 27920 | IDENTICAL | **MATCH** |

The before (CR5) bytes are preserved in `preserved/cr5-current-snapshot/` (record 019 §2).

### Post-restoration verification

- Recovered copies: 9 of 9 OK, unchanged.
- Preserved CR5 snapshot: 11 of 11 OK, unchanged.
- Records 018 and 019: unchanged (hashes above).
- `reports/deployments/phase-14/p7-binding-tool-delta.md`: unchanged at `cbf57ebe2ad745b369cf48859aadee2d02b5122754daf17dd61dcd8345b00627`.

## 4. Accepted CR3 material and unaccepted POST-CR3 material

| Material | Status | Where |
|---|---|---|
| The four CR3 deliverables | **Human-accepted (record 018), restored live, hashes exact** | `reports/deployments/phase-14/` (live). Recovered copies are in `preserved/cr3-recovered-snapshot/`. |
| **Supplement still in the live tree:** `reports/deployments/phase-14/p7-binding-tool-delta.md` (`cbf57ebe…`) | **POST-CR3 supplement; NOT human-accepted.** It is not merged into the CR3 documents, and the restored CR3 report does not reference it. | live path, preserved as is |
| CR5 versions of the four documents (lock clarification, route reframing, DP-13 brief, DP-08/DP-12 refresh for P7 `5a410da`) | **POST-CR3; reviewed (CR5 APPROVE, T2R1 PASS); NOT human-accepted** | `preserved/cr5-current-snapshot/reports/deployments/phase-14/`, plus diffs in `preserved/cr3-recovered-snapshot/diffs-cr3-to-cr5/` |
| POST-CR3 source evidence: addendum 02 (P7 `5a410da`, `LoadLocks`) and addendum 03 (P8 `3fba7b0`) | Supporting evidence for the POST-CR3 work only | `sources/` |

These stay unchanged by this record:
- the historical P7 comparison is pinned to `1581466181be4eac23bd164497bdb3dd8c1800d6`, and the restored CR3 design note keeps that pin;
- stopping before a retry after restoration remains PROPOSED P14 operating policy;
- smoke and rehearsal remain TABLETOP;
- actual deployment remains PENDING;
- Phase 14 remains OPEN.

## 5. Repository-required checks

- `sbt check` was **not run**. Only Markdown changed. `verify-tests-ran.sh` treats only `project/*`, `*.scala` and `*.sbt` as relevant, and the human stated that no new content review is needed for an exact restoration.
- No other repository-required check applies to Markdown under `reports/` or `docs/agent-runs/`.
- No reviewer or test verdict was created for this restoration. The exact-hash verification in §3 is the check.

## 6. Proposed commit scope (for the later commit decision; NOT staged)

The literal allowlist is `docs/agent-runs/phase-14/p14-local-01/PROPOSED-COMMIT-ALLOWLIST.tsv`. Its columns are `category`, `path`, `sha256` and `bytes`. The list does not contain the file itself; its SHA-256 is reported in the orchestrator's return. The rules that produced it are below.

### A — Accepted deliverables (CR3, record 018)

The four restored files in `reports/deployments/phase-14/`.

### B — Necessary supporting evidence

- Records 000-020 in `docs/agent-runs/phase-14/p14-local-01/`. They are the phase's work orders, agent reports, reviews, repairs, human decisions and recovery history.
- `ACCEPTANCE-ALLOWLIST.sha256`. Records 017 and 018 reference it. It is labeled as an **unadopted** CR5-based proposal.
- The source pack the CR3 deliverables cite:
  - `sources/MANIFEST.sha256` and its 17 files (`p7-1581466/*` other than `LoadLocks.scala.txt`, and `p10-632801a/*`);
  - `sources/MANIFEST-addendum-01.sha256` with `p7-1581466/CanonicalJson.scala.txt`.
- `preserved/cr3-recovered-snapshot/**`. This is the record 019 recovery evidence: the recovered bytes, the extraction script, the CR3-to-CR5 diffs and its manifest. The diffs are evidence of the differences only; the CR5 text inside them is not accepted.

### C — Excluded from the proposed commit (kept on disk, untouched)

- `reports/deployments/phase-14/p7-binding-tool-delta.md` (POST-CR3 supplement, not accepted).
- `preserved/cr5-current-snapshot/**` (unaccepted CR5 snapshot, plus copies of records already in B).
- `sources/MANIFEST-addendum-02.sha256` and `sources/p7-5a410da/**`, `sources/p7-1581466/LoadLocks.scala.txt` (POST-CR3 evidence).
- `sources/MANIFEST-addendum-03.sha256` and `sources/p8-3fba7b0/**` (POST-CR3 evidence).
- Consequence: records 013-017 and 019 cite C paths. Those citations resolve only on disk until the human decides to include them.

### Never proposed

- Raw session or subagent transcripts (`~/.claude/projects/**`).
- Private memory.
- The session scratchpad.
- Anything outside these two directories.

## 7. Repository status

| Item | Value |
|---|---|
| Branch | `phase14/deployment-local` |
| HEAD | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Index | empty |
| Status | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`, untracked only |
