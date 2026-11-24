# Record 05: candidate pool reconciliation and issue of Blind packet 01 (orchestrator)

**Authority.** Human order `00` §2; consult 5A-ER-C1 (record `02`), verdict PERMITTED WITH CONDITIONS, items 4.1–4.4.
**Tool.** `pool/verify_pool_and_build_packet.py` (sha256 `015759f2…705c`), run once:

```text
python3 -I -B docs/agent-runs/phase-05/phase-5a/pool/verify_pool_and_build_packet.py \
  /home/namkhanh/ScholarChain docs/agent-runs/phase-05/phase-5a/pool /home/namkhanh/scholarchain-er-gold/packets
```

Exit 0, `problems: {}`. Machine summary: `pool/pool-summary.json` (sha256 `d9058a71…aab4`). It holds IDs, hashes and counts only, no card bodies.

## 1. Base run verification (committed 4E demo `candidate-a`)

| Check | Result |
|---|---|
| Run ID and snapshot | `run-4e000000000000000000000000000d0a`, `2026-10-03__api-pilot-2026-11-02` |
| `candidate-run-completion.json` | sha256 `ba8f3767…5fd4` (matches consult) |
| Every job's `job-completion.json` hash = completion's recorded hash | 7 of 7 OK |
| Every listed output file: size and sha256; no unlisted part files | OK. Candidate parts `2d11818d…6a26`, `fa208936…c9d` |
| Policy and config | `blocking-key-v1`, `candidate-features-v1`, `scholarchain-config-v1` sha256 `53135da6…` |
| Upstream DBLP | `run-…d01`, snapshot `2026-10-03`, `dblp-slice-v1`, REAL_RESERIALIZED, SUCCEEDED; tracked copy's `run-completion.json` hash equals the recorded hash; J01 files verify |
| Upstream OpenAlex | `run-…d02`, snapshot `api-pilot-2026-11-02`, **`openalex-slice-v1`**, REAL_API_SAMPLE, SUCCEEDED; tracked copy's completion hash equals the recorded hash; J02 files verify |
| Upstream identifier | `run-…d03`, `exact-identifier-v1`, REAL_SAMPLE_DERIVED, SUCCEEDED; completion hash equals the recorded hash |
| Recorded counts | candidates 24, links 0, overflow 0, rejects 0 |

## 2. All authorized local runs and deduplication

15 candidate runs found under `docs/agent-runs/**` (4E a, a-r1, b; 4F demo-baseline, demo-after, demo-after-2 ×3; untracked 4G `c5-demo-after-3` ×3, read for counting only per record 02 item 3). Every run: SUCCEEDED, REAL_SAMPLE_DERIVED, `blocking-key-v1`, OpenAlex `openalex-slice-v1`, 24 published (5 WORK, 19 MENTION), all job and file hashes verify. Two config hashes occur (`53135da6…` for the a runs, `fedee463…` for the b runs).

Deduplication key: (subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot). One `mc1` per tuple across all runs.

## 3. Reconciliation (order 00 §2)

| Count | WORK | MENTION | Total |
|---|---|---|---|
| Published rows, all 15 runs | 75 | 285 | 360 |
| Duplicates (reducer replays, configurations; one policy version present) | 70 | 266 | 336 |
| Unique semantic pairs | 5 | 19 | **24** |
| Traceable: both sides resolve in the bound snapshot records (MENTION: exact author slot by `mentionId`, and its parent work, on each side) | 5 | 19 | 24 |
| Excluded by reason (staged/withheld 0 in the published set; synthetic runs 0; J08 pairs never read; J04 groups without a published candidate: none exist, all 5 DOI groups and the ORCID group are covered) | 0 | 0 | 0 |
| **Unique eligible** | **5** | **19** | **24** |

**Recorded 5 WORK and 19 MENTION reconcile exactly with the files.**

**Shortfall to 200: `max(0, 200 − 24)` = 176.**

**Sampling limitation (record 02 item 4.1).** The pool is DOI-selected by construction. All 24 cite a J04 DOI group (one MENTION also cites the ORCID group). It is author-slot alignment inside 5 DOI-joined DBLP–OpenAlex work pairs, plus those 5 work pairs. Labels from it cannot estimate blocking recall, precision of non-identifier paths, cross-work author disambiguation (obligation #4), or DBLP×DBLP resolution (P1 never emits it). In addition, the 5 MENTION cards sit inside the same work pairs as the 5 WORK cards, so packet 01 judgements are not independent across kinds.

## 4. Blind packet 01 (issued)

- **Selection rule.** Within each kind, sort eligible candidates by `sha256("blind-packet-01" + candidateId)` and take the first 5 WORK and first 5 MENTION. The rule does not read features, predictions or labels.
- **Display profile.** `doi-per-side-orcid-withheld` (record 02 default, pending U1). Cards show title, year, record type, venue (DBLP venue name; OpenAlex "absent in bound record" under v1), DOI per side, ordered authors with the highlighted slot, stored affiliations. Excluded: features, blocks, group and conflict IDs, ORCID, OpenAlex author and institution IDs, Crossref, any decision.
- **Membership digest (frozen):** `e6ae6df5504e830f642de45b8564f0eef73cff828a50434d6ae4e3fac62d8c11` = sha256 of `pool/blind-packet-01.membership.txt`.
- **Card bodies are outside the repository** (record 02 item 4.4 interim rule): `/home/namkhanh/scholarchain-er-gold/packets/blind-packet-01.md` (sha256 `a195e403…e31c`) and the blank return form `blind-packet-01-return-template.csv` (sha256 `4fe586ed…5302`).

| # | Kind | candidateId | Side A record | Side B record | card sha256 (prefix) |
|---|---|---|---|---|---|
| 01 | WORK | `mc1:22d8798adf9d942aed2a168581e05997` | DBLP `conf/dac/Vasudevan05` | OpenAlex `W2156475353` | `2feeaf5d11b3df45` |
| 02 | WORK | `mc1:d2bc557438bdc08a4ae98c8e02acde01` | DBLP `conf/igarss/MatsudaAS02` | OpenAlex `W2131598612` | `c1352778af8862d5` |
| 03 | WORK | `mc1:7be889c53988318c523572149d1463fe` | DBLP `conf/dac/DuanWLL0ZM22` | OpenAlex `W4293024177` | `70875a29a2c5115f` |
| 04 | WORK | `mc1:22c2b6e7169e7d636a5a276368b9de24` | DBLP `conf/igarss/ChenHW17` | OpenAlex `W2771167643` | `72c09c84a52f5efb` |
| 05 | WORK | `mc1:a7bca5868c143c50e0993a202e63d216` | DBLP `conf/igarss/TangYZLY07` | OpenAlex `W2135148321` | `6a654afb5919d75a` |
| 06 | MENTION | `mc1:740d7eeb69faf481e922c758f56781eb` | OpenAlex `W2131598612` | DBLP `conf/igarss/MatsudaAS02` | `46257847389f6e04` |
| 07 | MENTION | `mc1:d54d06d06cde41838c4341cfb074f5db` | OpenAlex `W4293024177` | DBLP `conf/dac/DuanWLL0ZM22` | `eb0d911d4baf7394` |
| 08 | MENTION | `mc1:dad938411980f1e51b88a4b62a1d9b5a` | DBLP `conf/igarss/ChenHW17` | OpenAlex `W2771167643` | `adc0a1bd297ddb9c` |
| 09 | MENTION | `mc1:2582f385d36c4a7d5e4d177f493443b8` | DBLP `conf/dac/DuanWLL0ZM22` | OpenAlex `W4293024177` | `ca0650b432df4660` |
| 10 | MENTION | `mc1:8a19dd12cd728487fc9d7a31ae557325` | DBLP `conf/igarss/TangYZLY07` | OpenAlex `W2135148321` | `d88821a5cb5323a4` |

Full card hashes are in `pool/pool-summary.json`. Gold labels must key on the semantic pair, not on `mc1` alone (record 04 A.2), because `mc1` changes under a new blocking label.

## 5. Gold-set tracker (aggregate counts only; no per-candidate labels are ever recorded here)

| Unique eligible | Issued | Human-reviewed | Definitive (SAME + DIFFERENT) | UNCERTAIN | Remaining to 200 |
|---|---|---|---|---|---|
| 24 | 10 | 0 | 0 | 0 | 200 (176 of them have no eligible pair yet) |

After packet 01, 14 eligible pairs remain, all MENTION (0 WORK left).

## 6. Leakage controls in force (interim)

- Labels stay outside the repository; this directory records aggregate counts only, and no work order will contain a label.
- The matcher, threshold tuning, prompt examples and development fixtures get no path to `/home/namkhanh/scholarchain-er-gold/`. A test-engineer guard test and a factory-engineer read-deny need the human's U2 decision first.
- Recommended (U3): treat packet 01 as held-out test data only, with no threshold tuning on it.
