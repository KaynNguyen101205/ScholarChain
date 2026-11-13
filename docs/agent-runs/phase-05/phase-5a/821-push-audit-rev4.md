# Record 821: pre-push audit rev 4, fail-closed with listed dispositions (human order record 805 item 4; review 819 Part A)

The orchestrator authored this audit under SD-14 because it handles the protected identifiers. Its tools and outputs live in `docs/agent-runs/phase-05/phase-5a/pool/`, which is never staged. This record gives paths, categories, counts and digests only. It contains no value and no line text.

## Tool and inputs

| Item | SHA-256 |
|---|---|
| `pool/push_audit.py` rev 4 | `cd088627d60d3dbb65518ef8b4ecc1bd7a3e2cf724e6d1f4e3ec358eecebbdb3` |
| `pool/push_audit_controls.py` rev 4 | `38216c62572946d8208136c4981924043e4d66d1be9413fe5959fdb50d40c69b` |
| `pool/push_audit_hitlines.py` (helper: hit lines as path, line and SHA-256 only) | `6b970b15d0f3565e04d9f54638fd69c82463ee9f44e0896882746063de0e8da9` |
| `pool/push-audit-dispositions.json` (23 line dispositions, 0 blob dispositions) | `679df85cbe8b6a5998125da43be6b6b58396a91322cfe398e4dcab97704c58fc` |
| `pool/push-audit-r4.json` (the audit on HEAD `37eb4e5` against `origin/main`) | `f4a07b0300d775411429d1b0662615bc2ab42a68553e9452813191d26845675e` |

Rev 1 to rev 3 are archived in `pool/superseded/`. `push_audit_controls.r2.py` was never archived, as A5 noted. Rev 2 of the controls was edited in place into rev 3, so only r1 and r3 exist.

## Design (answers review 819 Part A)

| Finding | Rev 4 |
|---|---|
| A1 | Credential assignments match a name ending in `password`, `passwd`, `pwd`, `secret`, `key` or `token`, written dotted, dashed or underscored, with `=`, `:`, `->` or `=>`. The value is 12 or more characters drawn from `[A-Za-z0-9/+=_.-]`, so values containing `/` are included. Token shapes cover AKIA and ASIA keys, the private-key headers (RSA, EC, OPENSSH, DSA, ENCRYPTED, PGP), GitHub tokens, `sk-` and `xox`. The `sk-`, `xox` and GitHub shapes require a non-alphanumeric character before them, so `risk-assessment…` no longer matches. |
| A2 | In final-claim documents (`README.md`, `docs/**` outside `docs/agent-runs/**`, and `reports/**`), the audit reads counts in sentence-final position (`150.`), in compounds (`150-pair`), in link text and in code spans. It reads every row of a Markdown table whose header, or the three lines above it, mentions labeled, reviewed, gold, cohort or human. It removes only link targets, single record, order or section references, rule IDs and dates. Any integer outside {200, 176, 24, 44, 132, 5, 19} blocks. |
| A3 | Every one of the 916 protected values blocks as PROTECTED_VALUE, whatever its context. Label detection uses three windows around a value: any-case label words within 80 bytes, UPPER-case tokens or labeling phrases within 400 bytes, and a JSON `"label"` member within 1000 bytes. It also flags delimited rows and short rows (8 fields or fewer) that hold a label field. |
| A4 | NON_TEXT covers any blob that is not strict UTF-8. That includes a non-UTF-8 BOM, a NUL byte, and the magic numbers of zip, gzip, bz2, xz, 7z, parquet, zstd and PDF. Compressed zlib data is caught because it fails strict UTF-8 decoding. |
| A5 | 89 positive and 13 negative controls, including every sub-detector and boundary named in A5 (see Controls). |
| A6 | Each applied disposition is listed in the output with path, line, line SHA-256, category and reason. A disposition clears only the categories it names, only for its own path, and only for the exact line bytes. A blob disposition clears NON_TEXT only, by path and blob SHA-256. A malformed dispositions file stops the audit (exit 3, nothing written). |
| A7 | (i) Path names added or renamed by an outgoing commit are checked even when the blob is already upstream. (ii) Every failure exits 3 and writes nothing, including a failure to load L3, which now happens inside `main`. (iii) The audit must be rerun on the final HEAD; dispositions are keyed by line SHA-256, so a moved but unchanged line keeps its disposition. |

## Controls: `pool/push-audit-controls-8.out.json`

Command: `python3 -I -B push_audit_controls.py audit-controls-8`. Result: exit 0, `allControlsHold: true`. The orchestrator checked that the output holds 0 protected values.

The controls build throwaway repositories under `pool/` and run four checks.

**1. A clean outgoing history** gives CLEAR with exit 0. The one clean final review statement is listed as informational only.

**2. A planted history** gives BLOCK_PUSH with exit 4, and every planted path gets its exact expected category set. The planted cases are:
- **PRIVATE_PATH:** pool/, gold, private and inputs roots, and both return file names.
- **CREDENTIAL_FILE:** 19 names, including a root `.env`, `.env.local`, tfstate and its backup, tfvars, pem, key, p12, pfx, jks, keystore, `id_rsa`, `id_ed25519.pub`, `credentials`, `.netrc`, `.git-credentials` and `.aws/`.
- **CREDENTIAL:** AKIA, ASIA, PGP, RSA, OPENSSH, ghp, sk-ant and xoxb tokens. Assignments in JSON, YAML, properties, a value containing `/`, a dotted name with `->`, a dashed name, and Ruby `=>`.
- **NON_TEXT:** zip, gzip, bz2, xz, 7z, parquet, zstd, PDF, zlib, UTF-16 LE and BE, UTF-32 BE, NUL and Latin-1.
- **RETURN_FILE_CONTENT:** a return file, plus an informational header mention.
- **PER_PAIR_LABEL:**
  - a protected row;
  - an unprotected `mc1` row;
  - a JSON label;
  - a labeling phrase;
  - an UPPER-case token within 400 bytes;
  - a lower-case word within 80 bytes, with more than 8 fields;
  - as a boundary case, a lower-case word beyond 80 bytes, which gives PROTECTED_VALUE only.
- **PER_PAIR_NOTE:** a `rationale` member and a `notes:` token.
- **PROTECTED_VALUE:** in system data.
- **REVIEW_COUNT_FINAL:** in prose, sentence-final, as a compound, in link text, in a code span, after a record list, in a gold-cohort table, in a reviewed-table row and in a README.
- **Informational:** a clean statement, a statement with references, a date and a rule ID, and a historical record.

The scope cases are:
- a file added and then removed;
- a merge resolution;
- a symlink turned into a data file;
- names only: a `.env` and a pool/ copy whose content is already upstream, and a rename to `id_ecdsa`.

The commit messages include a protected label row and a secret placed after the word "test".

**The 13 negatives** give no category:
- `.env.example` and `tfvars.example`;
- a placeholder, a Secrets Manager ARN, and the AWS documentation example secret;
- a file-path value, and a value with no digit;
- a Scala `Token` constant, rule tokens, and `risk-assessment…`;
- a table with no review context;
- a historical file with no review;
- a plain count.

**3. Dispositions.** A correct line disposition clears only its listed category: on a line that also has PER_PAIR_LABEL, clearing PROTECTED_VALUE leaves PER_PAIR_LABEL blocking. A wrong SHA-256 clears nothing. The same line under another path is not cleared. A blob disposition clears its own path but not an identical blob under another path. The applied list is exact.

**4. Failures.** A malformed dispositions file (a blank reason) and an output that would hold a protected value, here a protected value in a listed path name, each exit 3 and write nothing.

## Audit on HEAD `37eb4e5` against `origin/main`: BLOCK_PUSH (exit 4)

**Scope:** 24 commits, 1,415 blobs and 1,236 added or renamed names. All 916 protected values were checked.

**Raw hits:**

| Category | Hits |
|---|---|
| CREDENTIAL | 7 paths |
| PROTECTED_VALUE | 3 paths |
| REVIEW_COUNT_FINAL | 3 paths |
| PRIVATE_PATH, CREDENTIAL_FILE, NON_TEXT, RETURN_FILE_CONTENT, PER_PAIR_LABEL, PER_PAIR_NOTE | 0 each |

The commit messages have no findings.

**Informational:**

| Category | Paths |
|---|---|
| REVIEW_STATEMENT_FINAL | 3 |
| REVIEW_COUNT_HISTORICAL | 276 |
| RETURN_HEADER_MENTION | 6 |

### Dispositions applied

There are 23 line dispositions. They appear as 24 applied entries because one line occurs at two line numbers across commits.

| Path | Category cleared | Lines | Reason (category only) |
|---|---|---|---|
| `datasets/sampling-policy/openalex-venue-year-v1.json` | CREDENTIAL | 5 | False positive: the JSON member is named like a key but holds a bibliographic record key. **PROTECTED_VALUE is not cleared.** |
| `datasets/schemas/openalex.md` | PROTECTED_VALUE | 1 | Historical sample reference. The identical line is already on `origin/main`, so nothing new is exposed. |
| `modules/core/src/main/scala/scholarchain/domain/OpenAlexEntityId.scala` | PROTECTED_VALUE | 1 | Doc-comment example. The identical line is already on `origin/main`. |
| `datasets/tests/test_sample_dblp_v2.py` | CREDENTIAL | 1 | False positive: a synthetic fixture record key. |
| `tests/contracts/tools/researcher_resolution_expected.py` and `docs/agent-runs/phase-05/phase-5a/580-reference-repin.diff` | CREDENTIAL | 1 + 1 | False positive: a constant holding a JSON member name. |
| `CandidateFeatures.scala`, `CandidateFeaturesSpec.scala`, `CandidateFeaturesV2Spec.scala` | CREDENTIAL | 1 + 1 + 1 | False positive: policy-family names mapped to version labels. |
| `docs/agents.md` | REVIEW_COUNT_FINAL | 1 | False positive: an MCP table row; "human-issued" refers to a token. |
| `docs/phase-05-entity-resolution-D07.md` | REVIEW_COUNT_FINAL | 5 | Accurate final figures from published aggregates: the gold cohort label distributions, the exclusion count (record 552) and the pooled metric rows. |
| `reports/final-report.md` | REVIEW_COUNT_FINAL | 4 | Accurate stub-contribution table rows from the published aggregates. |

### Remaining blocker (a decision for the human)

`datasets/sampling-policy/openalex-venue-year-v1.json` holds PROTECTED_VALUE on 5 lines. This file is new in local commit `c31f9bc` (the DRAFT U4 A2 venue-year package) and is not on `origin/main`. Its exclusion entries carry the bibliographic key and OpenAlex work reference of held-out works. Pushing that commit would publish, for the first time, which works are in the held-out set.

The orchestrator does not clear this. Only a history rewrite can remove the blob from the outgoing history: a later edit cannot, because the blob stays in the commit. No push is authorized under order 805.

### Per the order's checks

| Check | Result |
|---|---|
| Private return data | none (RETURN_FILE_CONTENT 0, PRIVATE_PATH 0) |
| Per-pair human labels or notes | none (PER_PAIR_LABEL 0, PER_PAIR_NOTE 0) |
| Credentials | none: 7 hits, all triaged false positives |
| Misleading final review counts | none: 3 paths hit, all accurate published figures. Historical progress records (276 paths under `docs/agent-runs/**`) are listed as informational and kept separate from final claims. |
| Protected values | 1 blocking path, as above |

The audit must be rerun on the final HEAD after this order's commits. New final-document lines will need dispositions or corrections.
