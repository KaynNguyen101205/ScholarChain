# 4H H2: independent expectations recorded before implementation (test-engineer, fresh instance; orchestrator-verified)

**Order:** `04-h2-work-order.md` (`da7edae9…`). Its input hashes were recorded before the agent started, in `gates/h2/order-inputs.sha256`.
- **Read:** the allowed inputs only.
- **Not read:** `next-slice-4h/03` and `04`, any run tree, any other `modules/**` file, and `datasets/cache`.

**Recorded at `2026-11-05T15:46:20Z`** (`gates/h2/recorded-at.txt`):
- `git status --porcelain modules/hadoop modules/core` was empty, so **no 4H implementation existed**.
- The hashes are in `gates/h2/t-record.sha256`.

| File | SHA-256 |
|---|---|
| `tests/adversarial/hadoop/tools/expected_crossref_enrichment.py` | `138550835ae0e5c06267b3b530c35c1bdc5a455eed63f5d890162ec38c1fc52f` |
| `…/expected/crossref-enrichment.expected.json` | `2f60381af281ec1b09e4533226979e35bdae67d0c7cf51f7be6d6a8cb1dc68a3` |
| `…/expected/crossref-enrichment-vectors.independent.json` | `5cf0f77b1ff1670d6e5f3e9baa9332d25437d265b674ba5a388c3c7466711eff` |
| `tests/contracts/src/test/resources/contracts/crossref-exact-identifier-vectors.independent.json` | `9739b41ac77e7a81b4347f6ac27aa6ad2ab0ebbbdb2f3915f9a178ab5438c2e8` |
| `tests/contracts/src/test/scala/scholarchain/contracts/CrossrefExactIdentifierContractSpec.scala` | `f2cdfb577d3ca5ef0f5516f57ae393ce1981b39611293d61af47fa040c632cdb` |

## Gates (`gates/h2/`, copied from `modules/hadoop/target/4h/h2`)

| Gate | Result |
|---|---|
| `--check` | exit 0, "identical (3 files)". Re-run by the orchestrator: exit 0 |
| Regeneration into a scratch path | exit 0; all 3 files byte-identical |
| Negative `--check` (`"j1": 28` changed to 27) | exit 1. The control against the regeneration exits 0 |
| `contractTests/testOnly …CrossrefExactIdentifierContractSpec` | **exit 0, 9 of 9**. Core already accepts CROSSREF WORK `doi` and MENTION `orcid` observations: the read/create/fromAssertion path, the eio1 ID, and cross-source groups. **This supports "no core change"** |
| Hash bracket around the contract gate | identical=yes; 3 known pre-existing 4B1 pin differences |
| Retention (H-7) | the expected file has 0 ORCID-shaped strings and no title or name text (orchestrator grep). ORCIDs appear as `normalizedValueSha256` |

## What the expected file predicts, structurally

**Identifier runs:**

| Run | J03 observations | J04 groups | J04 conflicts |
|---|---|---|---|
| IR-S2 | 36 | 4 | 0 |
| IR-S1 | 67 | 26 (24 `doi`, 2 `orcid`) | 0 |

**Evidence classes:**
- DBLP upstream: REAL_RESERIALIZED for IR-S2, REAL_RAW_EXTRACT for IR-S1.
- Crossref upstream: REAL_API_SAMPLE.
- Derived class: REAL_SAMPLE_DERIVED for both runs.

**Measurement:**
- No refusal.
- |B| = 29 (5 in IR-S2, 24 in IR-S1).
- The partition: J5_EXCLUDED 0, NOT_QUERIED 1 (`dblp:conf/dac/DuanWLL0ZM22`), QUERIED_NO_CROSSREF_GROUP 0, J1 28.
- |Q| = 28, so J1 of Q is 28 of 28, by construction.
- The per-field classes, unions and profiles are in the file.

## Interpretations and open questions (for the final review)

- **I-01 to I-10 and V-01 to V-06** are stated in the output files.
  - Notably, I-02: a Crossref assertion is observed exactly as 4D observes OpenAlex.
  - Notably, V-05: the NONE profile bucket is structurally empty, because the title is always present on both sides.
- **OQ-H2-1:** the work order excluded `04` entirely. That is stricter than `06` A-3, and is accepted.
- **OQ-H2-2:** no IR-S2-only variant was generated. It is moot, because H-2 is approved.
- **OQ-H2-3:** the role of the Crossref upstream is not predicted. It is SOURCE_NORMALIZE, unchanged (`next-slice-4h/04` §2).
- **Gate files under `modules/hadoop/target/4h/h2`:** these are build output named by the order, and are accepted.

## Amendment to `06` A-2 (orchestrator, for independence, as in 4G C3/C4)

- **The comparison with the H2 expected file and vectors is made by test-engineer's adversarial spec at H5.** It runs inside `sbt check`, over runs built from tracked inputs in a temporary root.
- **hadoop-engineer does not read the H2 deliverables at H3 or H4.** Its own `LocalEnrichmentReportSpec` tests behaviour, policy rules and refusals on its own synthetic and tracked-input runs.
- The H6 orchestrator runs are compared with the expected file by the orchestrator.
