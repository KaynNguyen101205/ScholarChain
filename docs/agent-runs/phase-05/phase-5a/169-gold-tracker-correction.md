# Record 169: gold-set tracker correction (human order 168 §1)

Orchestrator record. Aggregate counts only. **No per-candidate label, note or return-file content is recorded here or anywhere in the engineering lane.** The human's finalized return file (`ScholarChain-24-human-reviewed.csv`, held by the human at the path given with order 168) was **not read, opened, hashed or copied** by the orchestrator or any agent.

## Issued membership reconciliation

- Source of IDs: the 24 published rows of the base run `candidate-a` (`run-4e000000000000000000000000000d0a`), candidate parts sha256 `2d11818d…` and `fa208936…` (prefixes observed; equal to record 05 §1). Only `candidateId`, `subjectKind`, `leftId`, `rightId` were read — no features were used and no decision or label exists there.
- Deduplication: 24 rows → 24 unique `candidateId`s → 24 unique semantic tuples (subjectKind, leftId, rightId); 5 WORK, 19 MENTION. Matches record 05 §3 (24 unique eligible across all 15 runs).
- All-24 package membership: the 24 IDs, sorted, one per line, written to `pool/all-24-package.membership.txt` (sha256 `3f1e11fa075ba1db5e480dcdc1bce8c490ce7727745fdc155de7a57d514849a4`). `pool/` stays excluded from commits (order 90 D1: held-out membership outside the committed repository).
- Packet 01 (10 IDs, digest `e6ae6df5…8c11`) is contained in it; 14 IDs lie outside packet 01. The engineering lane holds no packet-02 membership record; the human's account (packet 01 + packet 02 + four additional cards = the all-24 package) is consistent with 24 = 10 + 14 but the packet-02 split is not verifiable here and is not needed for the aggregate.

## Corrected aggregate tracker (replaces record 05 §5; record 68 line 20 and later "issued 10, reviewed 0" statements are superseded)

| Unique eligible | Issued | Human-reviewed | Definitive (SAME + DIFFERENT) | UNCERTAIN | Remaining to 200 |
|---|---|---|---|---|---|
| 24 (5 WORK, 19 MENTION) | 24 | 24 | 24 | 0 | 176 (no eligible pair exists for them yet) |

Source of the reviewed/definitive/uncertain counts: the human's statement in order 168 §1 (not derived from the return file).

## Consequences recorded for engineering

- Every currently eligible real pair is now issued and human-reviewed, and packets 01 and 02 (and so the all-24 package) are held out from tuning. **No real pair remains for tuning or development**; any tuning or calibration set needs new, separately authorized acquisition (U4).
- The sampling limitation of record 05 §3 applies to all 24 labels: DOI-selected, author-slot alignment inside 5 DOI-joined work pairs; they cannot estimate blocking recall, non-identifier precision or cross-work disambiguation (obligation 4).
- Leakage controls (record 05 §6) unchanged: matcher, prompt examples, threshold tuning and development fixtures must not read the held-out labels; labels stay outside the repository with the human as sole writer (U2).
