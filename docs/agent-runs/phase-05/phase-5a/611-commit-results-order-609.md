# Record 611: commit results for human order 609 §5 (orchestrator, observed)

All on `main`, in order. For each commit, the orchestrator verified before staging:
- HEAD and an empty index;
- the inventories rechecked against their sources.

After each commit it verified:
- staged names equal the allowlist (`--no-renames`) and every staged blob equals its inventory sha256;
- the parent;
- the raw message byte-identical to the message file;
- committed paths and blobs equal the inventory;
- an empty index.

No push; `main` is 11 ahead of `origin/main`.

| # | Commit | Parent | Package | Paths |
|---|---|---|---|---|
| 1 | `13403b16e2ad49facbc82f4fa43c8b3a6ee078b9` | 4aec9756… | dataset-b2 (record 563) | 76: 65 A, 10 M, 1 D (the never-issued 2026-11-10 DRAFT order, approved E2; recoverable from a57de70) |
| 2 | `787ca35be35e4a3857b48924d12ad62a19bc8753` | 13403b16… | P3: records 228–499 (`500-…paths.txt`, 334) + cited prerequisites below 228 (`459-…paths.txt`, 64) | 398 A |
| 3 | `5b5441f163056c37688f2c751fb3c18bf351fffe` | 787ca35b… | P5: A17 implementation (record 586) | 29: 21 M, 8 A |
| 4 | `6b9f5c9e6573b95f1bfca65a21f56f8847495374` | 5b5441f1… | P6: the acceptance delta (record 592) | 52: 20 M, 32 A |

## Corrections and disclosures

- **Dataset E1 recomputed.** The five pinned diffs hold exactly 66 trailing-whitespace lines (505: 12, 510: 7, 516: 5, 524: 21, 530: 21). Every one is a blank unified-diff context line (" "), and the whole 76-path scope holds no other trailing whitespace. Record 563 had stated "87", an addition error; it is corrected in place, and the inventory was refreshed before staging.
- **Dataset rename display.** Git's rename detection shows the D + A pair as R; with `--no-renames` the staged set equals the allowlist (65 A, 1 D, 10 M).
- **P3 message.** No final message had been written for P3's widened scope; record 451 suggested one for 228–452 only. The commit uses that suggestion updated to the actual scope, stored as `611-p3-commit-message.txt`.
- **P3 screens** (re-run before staging over all 398 files):
  - 0 membership IDs, 0 secrets, 0 new ORCIDs, 0 CR, nothing over 1 MiB;
  - nothing from `pool/`, `gates/` or `a2-issuance*`;
  - "emails" are only `noreply@anthropic.com` and a `+@unittest.skipIf` false positive;
  - trailing whitespace beyond blank diff-context lines: 3 lines each in two stored outputs (`484-…selftest-full.txt`, `491-…selftest-full.txt`), committed byte-for-byte as pinned evidence.
- **P5** was staged from the persisted A17 blob IDs (`commit-p5/a17-blobs.txt`), each re-verified against its sha256, with `JOBS.md` via `jobs-md-a17-only.patch`. The working-tree acceptance edits were preserved and then landed as P6.
