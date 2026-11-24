# Record 913: final gate, outgoing-history audit and provenance check on the exact candidate tip (orders 876 and the human follow-up)

This record and `gates/check-876-final/` are deliberately left uncommitted, so that the audited tip stays the exact candidate. Commit them only with a fresh audit run.

## Candidate

| Item | Value |
|---|---|
| Branch | `publication/phase5-sanitized` (local only) |
| Tip | `230422145a660b03444128554724a0e8b9c8239e` |
| Base | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (`origin/main`) |
| `main` | `f8dc8b4cda26bdba4980e14c9e7bae982a1ba704`, unchanged |
| Original history | `main` and the original objects stay local |
| Throwaway test branch | `tooltest-876` (local; the guard blocks its deletion) |

The tip has 38 outgoing commits:

- 31 commits that are the sanitized images of the original history (`62fb992` unchanged);
- 7 new commits:

| Commit | Content |
|---|---|
| `f32c206` | datasets |
| `9cc3604` | `tests/datasets` |
| `040b355` | DRAFT specs |
| `cb40085` | core |
| `97b850b` | `.gitignore` |
| `a7704c4` | docs |
| `2304221` | records 876–912, `sanitization/`, gate 876-1 |

Each new commit was made with an exact allowlist (`commit-c21-876` … `c27-876`). The staged set equalled each allowlist.

## Gate (run once on the tip)

The tracked working tree was clean (0 changes).

| Check | Result |
|---|---|
| Full offline `sbt check` | exit 0, 872 s. core 2808, core212 2808, hadoop 2400, contractTests 2218, entityResolution 160, sparkAnalytics 181: all passed, 0 `*** FAILED`. Output `gates/check-876-final/check.out.txt`. |
| `datasets/tests` | Ran 1781, OK, exit 0 |
| `tests/datasets` | Ran 135, failures 34, 0 errors. The 34 are exactly the documented record-330 probes: sorted FAIL list `9d7ebe4778b288c4…`, equal to record 563. 0 other failures. |
| Dataset validator | exit 3, the same as the baseline (`5a-ds810`). The only addition is the two INFO notes attesting the keyed redaction for the b1 and b2 `policy.sha256`. |

`.claude/.last-test-run` was refreshed by `markTestRun`.

## Outgoing-history audit: CLEAR

| Item | Value |
|---|---|
| Tool | `pool/push_audit.py` rev 8, `210f7943…` (code review 873 APPROVE) |
| Dispositions | 77 line dispositions, 0 blob dispositions, `9d7edef4b58e8417…` |
| Output | `pool/push-audit-r8-2304221.json`, `f16ee568e4e24f45…` |
| Decision | **CLEAR**, exit 0 |

**Scope:**

| Counted | Number |
|---|---|
| Outgoing commits (`HEAD --not origin/main`) | 38 |
| Blobs, every intermediate version included | 1,581 |
| Added or renamed names | 1,372 |
| Path–commit pairs | 40,412 |
| Protected values checked | 916 |

**Blocking: none.** Commit-message findings: none. The original policy blob `c1939444…` is not among the outgoing objects.

**Raw hits:** all cleared by dispositions, each listed with its reason (9,732 applied entries).

- CREDENTIAL: 19 paths. All are false positives: digests, synthetic keys, constants, and the published keyed digests in the policy.
- PROTECTED_VALUE: 5 paths. Each holds only values already present on `origin/main`, verified line by line against `origin/main` sources.
- REVIEW_COUNT_FINAL: 4 paths. The figures are accurate, or the numbers are record numbers.

**New this round:** 8 dispositions. These are 5 policy digest lines, 1 synthetic test key, 1 check-output line that repeats an `origin/main` test name, and 1 threat-model row of record numbers.

**Informational:** 299 historical review-count paths and 4 final review statements.

## Provenance check (on the tip)

1. **Original commit IDs.** `history_substitution.py verify 234cc8c… 2304221… … c19394440c72…` reproduced 31 of 31 original commit IDs from the sanitized branch: PASS. This includes:
   - C4 `32b660f` (the freeze pin);
   - freeze commit `d672e2e` with tree `4a797420…`;
   - report commit `6b192f9`.
2. **Published bytes.** `git diff f8dc8b4 2304221` changes none of these paths:
   - the published report `docs/phase-05-evaluation-2ccedbb5/`;
   - the freeze;
   - the issued acquisition orders;
   - the dataset manifest;
   - the issuance records.

   No existing `docs/agent-runs` record is modified; there are only additions. The single substituted historical file is the venue-year policy (attested).
3. **Attribution.** The owner-attribution sentence appears once in D07 and once in final-report §8.1 at the tip. The 176 b2 / 24 4e counts are unchanged.
4. **Preservation.** 33 of 33 preserved file hashes are OK (`sha256sum -c` against `preservation-768-before.txt`). The C4 worktree is at `32b660f…` and clean, giving 34 of 34. No gold path was opened.
5. **Private data.** No raw pool-01 value or key is in any committed file (pre-commit scan; audit CLEAR). The private input stays outside Git: `/home/namkhanh/scholarchain-er-private-exclusions-876/`, mode 0600, SHA-256 `5c62e45d…`.

## Pending (the human's publication decision)

**Inference risk (records 907 and 909).** The keyed redaction removes the plaintext pool-01 list. It does not prevent inference:

- the 10 values are already public on `origin/main`, without the label;
- the derivation rule and the tracked samples re-derive the five pairs with no key;
- the published original SHA-256 `1c010d5c…`, pinned in acceptance records whose bytes must not change, confirms a reconstruction;
- the original blob ID `c1939444…` likewise confirms a reconstruction.

Whether to publish on that basis is the human's decision, and it is the only item blocking publication.

**Also open, not blocking publication:**

- custody of the private key (A-4);
- acceptance of EI D6 and then CF3 D7;
- PC-11 confirmation.

No push was made.
