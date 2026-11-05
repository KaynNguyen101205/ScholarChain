# 4G-A: A5 APPROVE and the handoff at the 4G-A gate (orchestrator)

## The A5 gate

**Order:** 4G-A5-2, a delta check after `11`. **Verdict: APPROVE.**
- F1-F4 are resolved with no new claim beyond what was observed. F5-F7 are carried, as recorded in `11`.
- The only files changed by the repair are `crossref.md` (`656aacb19169b6039cb4a9e8aaa7c93f16ef1f03fca1f0ce9358530824957807`), `manifest-schema.md` (`51056a4cab97fe6f13184098f61f0e35687fd2782d67b5c15c72b99be66daf17`) and `datasets/README.md` (`eaf4c5952e26d255cd2b1b813aca4b0dc0cc4c2339e218ccb3fabaccb3b35ec8`).
- Gates `a4-2`: suite 1191 OK; validator exit 3, byte-identical to `g0-start`; bracket identical (`3d873b12…0a4c`).

## Review chain of 4G-A

| Step | Records | Verdicts |
|---|---|---|
| A1 | `01`, `02`; repair `05`, `06` | — |
| A2 | `03`, `04` | REQUEST_CHANGES, then **APPROVE** (`07`, hash-bound to script `28b848f1…` and transport `6feee7b0…`) |
| A3 | `08` | — |
| A4 | `08`, `09`; doc repair in `11` | — |
| A5 | `10`, `11` | REQUEST_CHANGES, then **APPROVE** (this record) |

## Per-DOI outcomes (from the tracked `provenance.jsonl`)

All 33 were HTTP 200, in cohort order.

**RECORD_KEPT (28):** seq 1-25, 27, 28 and 29.
- 20 DOIs with prefix 10.1007;
- 3 IGARSS DOIs from 10.1109: all now answered, though they were unanswered in the 3H pilot;
- 10.1145/1065579.1065685 and 10.1145/154630.154641;
- 10.3233/ssw200006-mono;
- 10.3390/s18020464, which has 22 authors and is the largest body at 7,412 B;
- 10.4108/icst.valuetools.2014.258172.

**NO_MATCH (5):** seq 26 `10.3217/4pk9w-pc814`, and seq 30-33, the four `10.5281/zenodo.*` DOIs. Each body is 186 B.

**Not found, stopped, skipped, excluded:** none.

## State at the stop

- HEAD is `f529c2b`, with 0 staged.
- Changes are under `datasets/**` only (21 porcelain entries) and the untracked `docs/agent-runs/phase-04/next-slice-4g/` and `phase-4g/`.
- The cache holds only `datasets/cache/crossref/crossref-doi-cohort-2026-11-04-b1/`, which is new, consumed and kept.
- **No cleanup** (F8).

## Carried items

- **Review INFOs** (`07` 1-3): the theoretical F1 residual, the deadline wording, and the response not being closed explicitly.
- **F5 (`11`):** after consumption, `--plan` still says "Offline gates are clear". This is for a future order, because the approval is hash-bound.
- **Byte accounting is at the application level:** socket and TLS read-ahead and the response headers are not counted (A2 F7).
- **The 2 ORCID strings** are not yet in `orcid-sample-inventory.md`.
- **The 3 known 4B1 pin differences.**
- Every row of `next-slice-4g/03` and `06` §4 stays open.
