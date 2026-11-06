# 4I: issuance, delta APPROVE, and the human-only run instructions (orchestrator)

**Authority:** `10-order-4.txt` and the decision record `11-human-decision-record.md` (`9bfad20b…d704`).

**Issuance work:**
- **entity-resolution-engineer, R2 to R4:**
  - the listing policy is **APPROVED** under D-9: `orcid-works-listing-v1.md`, SHA-256 `2e213e31ba6ba9d794c3507a3517ae60fe3bf7df133e2e80b4f5d3c60585951b`;
  - OC-5 as adjusted by `11`, and the `ABSENT` class;
  - withholding of iD-shaped client paths, under rulings R-ER-OC5 and R-ER-OC5a.
- **dataset-engineer, I1-DS-R2:**
  - re-pins;
  - the finalizer updates;
  - the four I2 INFO items;
  - the D-G2 and D-8 note texts;
  - the D-5c retention fields, citing `11`;
  - **the order and the manifest entry ISSUED.**

**Code-reviewer 4I-I3-DELTA: APPROVE**, 3 INFO, none blocking. It verified:
- the policy implements `11` exactly;
- the finalizer matches the policy;
- the INFO fixes;
- D-5c in the order;
- consistent ISSUED pins;
- the D-G2 and D-8 texts;
- the diagnostic against pilot wording;
- **that only the human's `--execute` can build the real transport.**

It accepted dataset-engineer's three points: G2 status deferred, archive copies at I6, and a non-object source not treated as implied.

## Observed gate evidence (orchestrator, offline; `gates/i3/`)

| Gate | Result |
|---|---|
| Preconditions | HEAD `aa91958`, 0 staged, `modules/core` unchanged, no `datasets/cache/orcid` |
| Selector | **MATCH** `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe` |
| `capture --plan` | exit 0: "**Offline gates are clear.** --execute also checks that the batch directory does not exist. Live execution is the human's." |
| Validator | exit 3, byte-identical to the 4H H7 output |
| Dataset suite | exit 0, **Ran 1304 tests, OK** |
| `sbt check` | exit 0, 0 `*** FAILED`; contractTests 742, core 1486, core212 1486, hadoop 1542, sparkAnalytics 5 |
| Retention | no cohort iD or hash in the evidence. **The raw `gates/i3/sbt-check.out.txt` (and `gates/i2/sbt-check.out.txt`) hold only the two pre-existing test strings,** so they are excluded from any Git scope under option (b); their `sbt-check.summary.txt` files are kept |

**Issued pins:**

| Item | Pin |
|---|---|
| Sampling policy | `8abd98b26e9228619f487adc37d934f527b68ab59036490561ffeeff326e9b7b` |
| Order | `bca8245e6001b399dde17f1a2e38710d899782807a25356d59d3736752942d30` |
| Capture | `7d7bcd3c…39d7` |
| Transport | `ae647640…f0f6` |
| Body rules | `178aa6ff…9511` |
| Selector | `b32639c8…035b` |
| Finalizer | `340bdc42…da87` |

## Open INFO items (do not block the run; the human may ask for them first)

1. **Near-iD client paths are recorded verbatim.** The withholding rule is whole-value, so a client path that **contains** an iD-shaped string, for example with a trailing newline or an `APP-` prefix, is recorded verbatim in the **outside-Git** listing record. The fix (withhold on any iD-shaped substring) is a new policy rule: an ER policy re-pin, gates and a delta check.
2. **Record 10 is not checked by code.** Its hash in the order is informational only; record 11 *is* checked.
3. **Wording.** The policy JSON `deadline_rule` says "enforced before the body too". Read with `header_phase_note` it is accurate, but the phrase overstates the guarantee.

## The package is armed

**`--execute` would now send live requests for whoever runs it.** No agent runs it: live execution is **human-only** (orders 3 and 4). Every agent gate uses `--plan`, the selector, the validator or the unit suite only.

## The human-only run

**From the repository root.**

1. **Pre-check (offline):**
   ```
   python3 -B datasets/scripts/capture_orcid_works_pilot.py --plan
   ```
   - **Expect:** exit 0, and the last line "Offline gates are clear. --execute also checks that the batch directory does not exist. Live execution is the human's."
   - **Any line with "REFUSED" means STOP.**
2. **The single live run:**
   ```
   python3 -B datasets/scripts/capture_orcid_works_pilot.py --execute --confirm-batch orcid-works-pilot-2026-11-05-b1
   ```
   - **Expected success,** exit **0**:
     - first, the WARNING line (the per-slot lines must not enter Git);
     - then `ORCID works pilot orcid-works-pilot-2026-11-05-b1: run COMPLETE (ended by NONE).`;
     - `  slot A: OK_RECORDED` and `  slot B: OK_RECORDED`;
     - `accounting: n 2, ok_recorded 2, stopped 0, skipped 0, attempted 2`;
     - the batch-record SHA-256 line;
     - the CONSUMED line.
   - **Stop instructions.** Any exit other than 0 ends the run. **There is no retry and no second run** (the batch is consumed once started):

     | Exit | Meaning | What to do |
     |---|---|---|
     | **7** | **AUTHENTICATION REFUSAL** (401 or 403) | Stop. Report the exit code and the run-state and accounting lines. **Create no account and obtain no credentials.** The human then decides on the registered Public API route |
     | 6 | stopped by a rule (another non-200, an over-cap body, wrong media type, malformed or error body, iD mismatch, forbidden key, timeout, connect or TLS failure) | stop and report |
     | 5 | interrupted, an internal failure, or a pre-connect refusal after the marker | the run is consumed; stop and report |
     | 8 | the cumulative-cap pre-check | stop and report |
     | 4 | refused before anything was created | nothing consumed; report the reason |

3. **Finalize (offline, after a run with at least one OK_RECORDED):**
   ```
   python3 -B datasets/scripts/finalize_orcid_works_pilot.py --confirm-batch orcid-works-pilot-2026-11-05-b1
   ```
   - **Expect:** exit 0 and "listing record written outside Git: …", then the warning and the per-slot classes.
   - Exit 4 (refusals R-1 to R-5) writes nothing.

**Git rule:** never copy the per-slot, accounting or listing lines into Git, gate logs, reports or commit messages (D-8: only the G2 closure status, after the D-G2 review). Report outcomes to the orchestrator in chat. They are recorded outside Git only.

**After the run** (later orders):
1. the D-G2 parse-and-assess review of the retrieved shape, then the evidence review;
2. the manifest moved to EXECUTED (dataset-engineer), **before** any I6 deletion;
3. the G2 closure status (a fixed-vocabulary field added by a reviewed change);
4. I6 deletion at the D-5c trigger, with the human's approval at the time.

**State:**
- **One non-cohort diagnostic GET was completed** (2026-11-05 22:14:35Z, by the orchestrator, authorized).
- **No cohort request has been sent.**
- No staging, commit, push, AWS or cleanup.
- HEAD is `aa91958`, and the 617 excluded files are untouched.
