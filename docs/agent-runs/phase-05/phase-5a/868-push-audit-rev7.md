# Record 868: pre-push audit rev 7, answering review 864 (human order record 805 item 4)

This is an orchestrator tool under SD-14. It lives in `pool/`, which is never staged. This record gives paths, categories, counts and digests only. It holds no values.

| Item | SHA-256 |
|---|---|
| `pool/push_audit.py` rev 7 (archived as `superseded/push_audit.r7.py`) | `6a0614c0d4c22cf4d8e9a50ab8c238889bc454b74a8b03f0de89d4611e0661af` |
| `pool/push_audit_controls.py` rev 7 (archived as `superseded/push_audit_controls.r7.py`) | `2e980092bedbbbf6ce8686497bc600edac8bbe0e486e5b8a0179b5b1deaf5329` |
| `pool/push-audit-controls-11.out.json` | `c07898ddf2f12eaf28d1f859281b719237b8cd62a8ed31fa8d9396d7c0bd07d2` |

## Changes from rev 6

- **G-1 to G-3: credential assignment detection rebuilt.**
  - Names are found with `NAME_PLAIN` and `NAME_TYPED`, separately from values. The search resumes right after the separator, so a later assignment hidden inside an earlier value is still found.
  - At each value start, all three readings in `VALUE_READINGS` are tried:
    - the rev 4 allow-list;
    - the rev 5 deny-list, which includes the backslash;
    - the rev 6 deny-list, which excludes it.
  - The typed and the untyped form of a declaration are both evaluated.
- **G-4: new controls.**
  - bz2, xz and zlib blobs, each carrying a planted label row.
  - A broken gzip stream, to exercise the fallback.
  - Both output-guard branches, each with its stop reason asserted ("protected value" and "identifier"). The identifier branch is triggered by an `mc1:` shape in a disposition reason.
- **G-5: cleanup.** The dead conditional is removed and the docstrings are corrected.
- **Commit-message hits (record 867, INFO-1).** These are counted in `commitMessageFindings`, which records no path. Line dispositions are never consulted for them. Any blocking category in a commit message sets BLOCK_PUSH. This holds in revisions 4 to 8.

## Results

**Controls:** `audit-controls-11` gave exit 0 and `allControlsHold: true`, with 144 positives and 15 negatives. The output contains 0 protected values.

**Hit lines on HEAD `3a5a80b`** (after commits C14 to C18): 65 hit lines in total, 2 of them new.

| New hit | Verdict |
|---|---|
| A `cacheKey` member in the synthetic matching vectors | False positive: a synthetic SHA-256 digest |
| A typed Scala `…IdsKey` regex constant in `OpenAlexWorkAssembly.scala` | False positive: a regular-expression pattern |

Both lines got CREDENTIAL dispositions, bringing the total to 65 (SHA-256 `20c981b3…`).

**Review 870 (REQUEST_CHANGES)** found two small regressions, R-1 and R-2. Rev 8 (record 871) answers both.
