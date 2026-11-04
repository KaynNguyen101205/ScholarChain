# 4F: final decision texts, the recorded diff, and the planning summary (orchestrator)

**Status: PROPOSAL, ready for the human.** code-reviewer approved the plan in `07` (APPROVE), on the condition that its findings 1 and 2 are folded into the decision text. They are folded in §1 and recorded as a diff in §2. Its findings 3 and 4 are design conditions for step 2 (§3).

**Precedence:** this file, then `06`, then `04`, then `01` and `02`. The texts in §1 are **the only H1 and H2 texts** the human is asked to decide.

## 1. Decision texts

**H1. Bounded reads of the held DBLP dump and DTD by dataset-engineer. No network, no new transfer.**
1. **Declarations file.**
   - Derived once from the cached DTD `dblp-2023-06-28.dtd`, after verifying SHA-256 `03ec35cb…897d`.
   - General character entities only, at most 64 KiB, tracked.
   - This **lifts the 4B2 ruling "Use no cache DTD" for this derivation only**.
2. **One full-stream pass** of the cached dump `dblp-2026-10-03.xml.gz`, after verifying its manifest SHA-256.
   - **Bounds:** the whole compressed file, at most 12 GiB decompressed, a wall clock of 1,800 s, and 512 MiB of address space.
   - **Stops:** byte bounds and EOF are bounded stops. Wall clock and memory are failures that publish no sample or extract.
   - **Outputs:**
     - Corpus counts per tag, and per authored or editor-only record. If EOF is reached, the result of the gzip CRC check of the whole stream.
     - The raw-shape sample bundle: **at most 2.5 MiB, untracked**.
     - The type-quota extract:
       - `K_max` 10,000 records per quota type. The quota types are the seven H2-accepted types **plus `data` as a provisional type**.
       - At most 96 MiB plain, untracked.
       - **Each quota type has a fixed share of 12 MiB** (96 MiB ÷ 8).
       - Within its share, a type takes records in stream order. Its first record that does not fit closes that type only.
   - One execution.
3. **One re-cut** of the extract into the J01 input:
   - the first k records of each type that H2 finally accepts, in extract order;
   - at most 30 MiB plain, untracked;
   - it reads only the derived extract and refuses rather than truncates.
   - Further re-cuts with another k are allowed under the same rule, and also read only the extract.
4. **Git retention.** Up to 40 verbatim raw DBLP records, including author names and `orcid` attributes, committed under `datasets/samples/dblp-raw/`. The total is at most 128 KiB, in files of at most 64 KiB, plus the declarations file. This **exceeds the earlier human DBLP sample cap** of 20 records and 64 KiB (manifest :176-177).
5. **Decompressed derived copies.** The extract and the re-cut are decompressed copies, untracked, under `datasets/cache/derived/`.
6. **Approval first.** code-reviewer approves the policies and scripts before the single execution.

**H2. The accepted DBLP record types (lifts the 4B2 narrowing R1).**
- **Accept:** `article`, `inproceedings`, `proceedings`, `book`, `incollection`, `phdthesis`, `mastersthesis`.
- **Editors are never authors.** Editor-only works become zero-author works, with no pairs.
- **Keep rejecting, counted:** `www` and `person` (DBLP person pages, kept for a later Phase 5 identity consult) and `data`.
- **The `data` rejection is provisional.** The human confirms or revises it after step 1b shows sampled `data` records. Because `data` is in the extract's quota (H1 item 2), a revision needs **no** further cache read: only a re-cut. If it is revised, H2 is re-issued before step 2.
- **Reporting.** Editor-only and zero-author works are reported separately and do not count toward the 100,000-work minimum (README:461).
- **Consequence.** If the step-2 entity-resolution confirmation declines the candidate-gate widening:
  - J05/J06 keep accepting `dblp-slice-v1` runs only, so no `dblp-slice-v2` DBLP run can feed a candidate run until a later step;
  - J03/J04 still accept v2.

## 2. Recorded diff against `06` §6 (C-6)

| Item | `06` C-6 | Now |
|---|---|---|
| H1 item 2, the extract's quota types | "per H2-accepted type" | The seven H2-accepted types **plus `data` (provisional)** (`07` finding 1) |
| H1 item 2, budget | One shared 96 MiB budget in stream order. The first non-fitting record of a type closes that type | A **fixed 12 MiB share per quota type** (96 ÷ 8). Same fit rule, applied within each share (`07` finding 2) |
| H1 item 2, raw-shape bundle | No cap | **At most 2.5 MiB, untracked**, which is the v2 `max_bundle_bytes` of 2,621,440 (`07` finding 2) |
| H1 item 3, re-cut | "first k records per type" | "first k records of each type that **H2 finally accepts**" |
| H2, `data` | "If the human revises it, H2 is re-issued before step 2" | Adds that a revision needs **no** further cache read, only a re-cut |

Nothing else changed. `06` itself is kept unchanged.

## 3. Conditions carried to the step-2 design freeze (`07` findings 3 and 4)

1. **The observed DBLP label is derived in the driver prescan,** from the hash-bound J01 `works` lines, before `run-manifest.json` is written (`IdentifierPipeline.scala:405-419`, `:902-913`, `:801`).
   - The candidate driver's `UPSTREAM_SET_INCONSISTENT` rebuild (`CandidatePipeline.scala:837-851`) uses **its own** prescan's label, not the identifier completion's. The reorder is specified in the frozen design.
   - The per-record task check stays, as a defence.
2. **Step 2c** (the journal venue ID, domain-engineer, both variants) also gets an **independent test-engineer contract vector** under `tests/contracts/**`, and a full `sbt check`, including contractTests, before step 3.

## 4. Planning summary

| Record | Content |
|---|---|
| `00` | The human's planning order, verbatim |
| `01` | Reconciliation against the assignment (§2), the recommended slice 4F, scope, acceptance criteria, and the remaining Phase 4 work |
| `02` | The proposed step-by-step work order (NOT authorized) |
| `03`, `05`, `07` | code-reviewer: REQUEST_CHANGES (2 HIGH, 6 MEDIUM, 5 LOW), then REQUEST_CHANGES (4 MEDIUM, 4 LOW), then **APPROVE** |
| `04`, `06` | Addenda 1 and 2, which answer the reviews and amend `01` and `02` |
| `08` | This file: the final decision texts, the diff and the conditions |

No implementation, test, job, download, cache read, staging, commit or push was done. Every repository fact came from tracked files. The pinned assignment is the requirements source.

**Carried separately, not in 4F:**
- the whole-run Unicode-validation LOW (test-engineer; `04` B-5);
- the BK §2 wording LOW (entity-resolution-engineer);
- the `.gitignore` `__pycache__` rule (build-engineer);
- R1, R3, L3, RR-4E-1 and the 4C L1/L3 items.
