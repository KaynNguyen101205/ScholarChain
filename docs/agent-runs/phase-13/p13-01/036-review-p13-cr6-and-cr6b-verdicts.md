# Record 036 — Code review P13-CR6 (REQUEST_CHANGES) and P13-CR6b (APPROVE) of the v5 evidence and decision materials

- Date: 2026-11-16. Reviewer: `code-reviewer`, read-only; it wrote nothing. Stored by the orchestrator.
- Scope: records 031–035, `commit-allowlist-proposed.sha256`, `commit-allowlist-optional-v4-snapshot-redundant.sha256`, `commit-allowlist-proposed-v2.sha256`, and the external replay evidence `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-v5-replay/`.
- Not in scope: the implementation bytes. Candidate v5 `93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8` is covered by P13-CR4 (record 023) and P13-CR5 (record 030).
- **Neither verdict is human acceptance.**

## P13-CR6: REQUEST_CHANGES

- **Verified faithful against the raw logs:**
  - 727/727;
  - markTestRun counts summing to 6,463, with 0 CANCELED;
  - `# cwd:` and the N-5 scrub line;
  - decoy untouched;
  - smoke steps;
  - jar hashes;
  - archive MISSING;
  - `check.sh` INCOMPLETE / exit 3 with FAILED=none.
- **Procedure consistent with records 022 §3 and 026:** no guard-blocked operator entry point was invoked.
- **Contract citations verified:** approval, `zone_prefix`, `LOCAL_PREVIEW`.
- **Allowlist v1:** 120 entries as stated; the 4-file `v4-snapshot/` argument is sound.
- **Findings (all fixed in record 035):**
  - F1 (Medium): "Reviewed runners" overclaimed.
  - F2: D-30 left out `deploy.sh:140,146`.
  - F3: records 032 and 025 contained unqualified "no Terraform" claims.
  - F4: the L2 row omitted `CLASSPATH_NOT_UTF8`.
  - F5: allowlist vs the 60-file snapshot statements.
- **Suggestions (applied in record 035):** S1–S6.

## P13-CR6b (delta re-review of record 035 and allowlist v2): APPROVE

- F1–F5 closed. Each correction was verified at the cited lines: `deploy.sh:140,146`, `binding_package.py:213-214, 321-323`, `package-binding.sh:9-10, 112-116`, and `approval.py:197-198`.
- S1–S6 accurate. The empty `fixtures/` directory was confirmed.
- **Allowlist v2:** 124 entries, broken down as:
  - records 000–035: 36
  - manifests v1–v5: 5
  - D1 manifest: 1
  - allowlists v1 and optional: 2
  - `gates/baseline`: 5
  - `v4-snapshot` (required 4): 4
  - `scripts/**`: 27
  - `tests/scripts/**`: 44

  Hashes for 000–033 are unchanged. No forbidden path.
- **Non-blocking wording note:** record 035:12 says "CR1–CR5 reviewed `scripts/**` and `tests/scripts/**` only", but CR5 also reviewed record 028 §3. The conclusion stands: **no review covered the replay or smoke runner bytes.**

## Final identities for the owner decision

| Item | SHA-256 |
|---|---|
| Candidate v5 (71 files) | `93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8` |
| Proposed commit allowlist v2 (124 entries) | `a7f6b20ae64e258d39b14c12f079d8d5a3c686bbbb87b3b093e3b74169ee5aa2` |
| Optional `v4-snapshot/` redundant set (56) | `2f1f3c142feaf98151df938b9785f101b4697f41281ea9a82d704c7446e0ffeb` |
| Record 035 | `a537aebb1ac4e78001d0371da746b53d29c9ac087bafc5f39353235f5eb27b47` |
| Fresh replay evidence manifest | `80b45200b7455da54af3efe57bf57ecb69efddf52ef33e8d3d6203d1d5a979d8` |

**A commit, if authorized,** would contain:
- the 124 v2 entries;
- `commit-allowlist-proposed-v2.sha256` itself;
- this record 036;
- optionally the 56 files, with the consequences in record 035 F5.

Nothing is staged.
