# Record 018 — Human acceptance: P14 local preparation (CR3-approved snapshot)

- The orchestrator records the human's decision here. The decision itself, in §1, is quoted verbatim from the human's message of 2026-11-14 in the worktree session ("ScholarChain-Phase14"). The orchestrator authored none of it.
- The orchestrator wrote §2-§7 as a factual record. They add no authorization beyond the human's statement.
- No reviewer verdict was created for this decision, and no reviewed deliverable was changed to record it.

## 1. The human's decision (verbatim)

> Tôi nghiệm thu phạm vi P14 local preparation của snapshot đã được CR3 duyệt,
> gồm deployment-record template, TABLETOP rehearsal, binding-publication design
> note và dependency register. Ghi quyết định này vào hồ sơ nghiệm thu.
> Quyết định commit sẽ đưa ra riêng.
> Giữ kết quả đối chiếu lịch sử tại 1581466. Khi cập nhật dependency của CLI P7
> 5a410da, ghi rõ phần bổ sung nằm sau snapshot CR3. Smoke vẫn là TABLETOP,
> actual deployment vẫn PENDING. Việc dừng trước retry sau restoration được ghi
> là đề xuất vận hành của P14.

## 2. Status

| Item | Status |
|---|---|
| Scope | **P14 LOCAL PREPARATION ACCEPTED** (the CR3-approved snapshot only) |
| Commit authorization | **NOT GRANTED**. A separate decision is required ("Quyết định commit sẽ đưa ra riêng"). |
| Smoke / rehearsal | **TABLETOP**. No script, API, AWS or provider call was run. |
| Actual deployment | **PENDING** |
| Overall Phase 14 completion | **NOT CLAIMED** |
| Staging, push, merge, deploy, binding publication, load, provisioning, rollback, cleanup, spending | Not authorized by this decision |
| DP-13, DP-16, DP-20 | Not decided by this decision |

## 3. Accepted snapshot: the CR3-approved bytes

The snapshot is resolved from the full hashes recorded in record 012 §1, which is the CR3 and T1R2 closing record. They are identical to record 011's orchestrator-observed D1R2 outputs.

| Accepted artifact (human's term) | Path | Full SHA-256 at CR3 |
|---|---|---|
| deployment-record template | `reports/deployments/phase-14/deployment-record-template.md` | `f0d002fd267a27eb965680cf014ddac6d00ca06b6ee51ca6e99e367a84f07fae` |
| TABLETOP rehearsal | `reports/deployments/phase-14/local-rehearsal.md` | `edf88abccafca4ce22be137e6c64cd21addc3cafceae433197647a4a6aa9e691` |
| binding-publication design note | `reports/deployments/phase-14/vector-binding-publication-design.md` | `813ea5d1dc4d6c4b74a4047869d7bf64f645449dc3aa586e4acef54e32b2f893` |
| dependency register (in the phase report) | `reports/deployments/phase-14/phase-14-local-report.md` | `f9a4742a46c653949c269f473b25b4cde37cdc0044e8c945ca1eb76702784842` |

### Review references for this snapshot

| Reference | Location | Result |
|---|---|---|
| CR3 verdict | record 012 §2 | VERDICT **APPROVE** (WO-P14-CR3, code-reviewer, read-only), on exactly these four hashes |
| Final test check | record 012 §3 | WO-P14-T1R2 (test-engineer, read-only): STATUS COMPLETE, 0 blocking failures. Hashes 4/4, findings 11/11 fixed, re-run items 6/6 PASS, citations 103/103 verified. |
| Preceding cycle | records 006-011 | D1, T1, CR1, D1R1, T1R1/CR2, D1R2 |
| Open non-blocking observations at CR3 | record 012 §2-§4 | CR3 P1-P6 and T1R2 L-1..L-5. They were carried at the time of the CR3 snapshot. |

### Retention limitation: the accepted bytes are not on disk

- **What happened.** WO-P14-D2 (received after CR3) and its repair D2R1 rewrote all four files (records 014 and 016). The orchestrator ran `sha256sum` over every `*.md` under the worktree and the session scratchpad. No file matches any of the four CR3 hashes.
- **What remains.** The accepted snapshot is identified **by hash only**. Its bytes are not retained in the worktree, in Git (they were never staged or committed), or in the scratchpad.
- **What the orchestrator did not do.** It did not substitute the current files and did not reconstruct the old bytes.
- **Effect on a commit.** Any later commit decision must decide which bytes to commit: the current post-CR3 files, or an owner-reproduced CR3 snapshot verified against these hashes. This record does not make that decision.

## 4. Current working files (POST-CR3; NOT covered by this acceptance)

Status of these files:
- They are the current files in the worktree.
- They passed a separate later review: CR5 APPROVE and T2R1 PASS (record 017 §1).
- They are **not** the accepted snapshot.
- They are not overwritten or altered by this record.

| Path | Current SHA-256 | Relation to CR3 snapshot |
|---|---|---|
| `deployment-record-template.md` | `0cfd99b86944d04759a24991b817a2fe374b9bcf4008bd894ba96d32e42d4e6a` | differs (changed by WO-P14-D2) |
| `local-rehearsal.md` | `66c0b360186c013f76ff94667a55020aaaa031ca26449562d954299607f266b2` | differs (WO-P14-D2) |
| `vector-binding-publication-design.md` | `9256ce787c1652ef4deab74abe5deaf509c032968a8426bbbc62696d7a220162` | differs (WO-P14-D2, D2R1) |
| `phase-14-local-report.md` | `bb4a2787e3c92a426999313ef3a40ff4a51c681ed66d0468db65c74d31f4d95a` | differs (WO-P14-D2, D2R1) |
| `p7-binding-tool-delta.md` | `cbf57ebe2ad745b369cf48859aadee2d02b5122754daf17dd61dcd8345b00627` | new after CR3; did not exist in the snapshot |

`ACCEPTANCE-ALLOWLIST.sha256` (SHA-256 `dc4665674538bc80a4a90c776ac850663943ef5fa99c599e86c1d718fe54cb02`) and the acceptance statement proposed in record 017 §7 describe these post-CR3 files. **The human did not adopt that proposal.** The decision in §1 covers the CR3 snapshot instead.

## 5. Historical P7 comparison and the POST-CR3 CLI supplement

- **Historical comparison.** It stays at P7 `1581466181be4eac23bd164497bdb3dd8c1800d6`, as the CR3 snapshot of the design note had it (record 012).
- **POST-CR3 supplement** for P7 CLI `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` (binding render/verify tool, accepted by the human locally per P7 record 061 §1):
  - Where it lives: `reports/deployments/phase-14/p7-binding-tool-delta.md`, the DP-08/DP-12 dependency rows of the current report, record 013, and source-pack addendum 02.
  - Every part of it was added **after the CR3 snapshot**, under WO-P14-D2.
  - **It is not included in this acceptance.** Its presence in the current working tree does not bring it into scope.
  - Its own status: reviewed (CR5 APPROVE, T2R1 PASS, record 017), with human acceptance not given.

## 6. Stopping before retry after restoration: PROPOSED P14 operating policy

- **The policy.** After any target loss or restoration, stop, fail closed, retain the evidence, and require a human decision before any retry. It is recorded as **PROPOSED P14 operating policy**, as the CR3 snapshot of the design note labels it.
- **What this acceptance does not do:**
  - make it an existing P7 requirement;
  - change P7's documented E3 behavior (a same-name recreation with identical binding bytes is treated as restoration for non-VERIFIED stages);
  - authorize any restoration, retry, recovery, abandonment or rollback execution.

## 7. Repository state when recorded

| Item | Value |
|---|---|
| Worktree | `/home/namkhanh/ScholarChain-phase14` |
| Branch | `phase14/deployment-local` |
| HEAD | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Index | empty |
| Status (before this record) | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` (untracked only) |

Nothing was staged, committed, pushed or merged.
