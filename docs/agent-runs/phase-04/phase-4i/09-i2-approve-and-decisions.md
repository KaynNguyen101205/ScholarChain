# 4I I2 (H-OR-5): execution package APPROVE, and the decisions for the human (orchestrator)

**Order:** `07-order-3.txt`; work orders in `08`.

**Review history:**

| Review | Verdict | Findings |
|---|---|---|
| 4I-I2 | REQUEST_CHANGES | 4 LOW, 10 INFO |
| 4I-I2-R2 | **APPROVE** | 4 INFO |

**Repairs:**
- `4I-I1-DS-R1` (dataset-engineer): F1, F2, F4 to F8, F11 to F14.
- `4I-I1-ER-R1` (entity-resolution-engineer): F3, F9.
- **F10, ruled by the orchestrator:** DEC-3 `next_step` stays unchanged.

**What the APPROVE covers:** exactly the hashes in `gates/i2/package.sha256`. **Any edit changes them**, and then needs the pins updated, the gates re-run and a delta check.

## Observed gate evidence (orchestrator, offline; `gates/i2/`)

| Gate | Result |
|---|---|
| Preconditions | HEAD `aa91958`, 0 staged, `modules/core` unchanged (diff empty, 0 porcelain lines), so **core and core212 are byte-unchanged**; no `datasets/cache/orcid` |
| Cohort selector | recomputed `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe`, **MATCH**, exit 0; output holds digests only |
| `capture --plan` | exit 0. It prints the exact request, the bounds, slots "A (T1), B (T3-B)", and that **`--execute` is refused**: the order is not ISSUED; the four D-5c retention fields are unset; the manifest batch is PREPARED |
| Validator | exit 3, structural PASS, ORCID BLOCKED; **byte-identical** to the 4H H7 output |
| Dataset suite | exit 0, **Ran 1298 tests, OK**. 107 are new: DOCUMENTED-SHAPE 13, DEFENSIVE 31, PROCESS 63 |
| `sbt check` | exit 0, 0 `*** FAILED`; contractTests 742, core 1486, core212 1486, hadoop 1542, sparkAnalytics 5; all Passed |
| Retention scan of the evidence | no cohort iD or cohort hash. **The raw `gates/i2/sbt-check.out.txt` holds two pre-existing test-output ORCID strings** (the documentation example, and the S2 sample iD from an existing 4D test). It is **excluded from any Git scope** under the human's 4H option (b); `sbt-check.summary.txt` is its summary |

**Package pins** (from `package.sha256` and the `--plan` output):

| Item | Pin |
|---|---|
| Sampling policy | `961e171834de6ba995c5e25fe88f9b71fc6014f85ade8b1d23d03c971fefe442` |
| Order | `70a2c64f1acec6440ad05a360fbafefb0f8785348fa67ea58443ebf7cea01818` |
| Listing policy | `7861535f01236b07311f38421d5c3bfe782f7a2857f77bdbb3da769b5d167f23` |
| Capture script | `f74fe206…64c2` |
| Transport | `80a1ee83…5802` |
| Body rules | `178aa6ff…9511` |
| Selector | `b32639c8…035b` |

## Open INFO items (do not block; recommended to fold into the issuance step)

1. **Header-phase timing.** During header reception the 60 s budget is enforced per receive, so a slow drip of header bytes can exceed 60 s. The run then records TIMEOUT. Document this next to the DNS limit.
2. **Warning order.** The capture prints the "run STOPPED (ended by <outcome>)" line, which is a per-request result, **before** the Git warning. The warning should print first.
3. **One test label.** `test_documented_bare_media_type_is_allowed` should be PROCESS, not DOCUMENTED-SHAPE.
4. **Stale policy text.** `cohort.printing` in the sampling policy still describes the old output. Fixing it changes the policy hash, so the order and manifest pins follow.

## The decisions for the human, each with a recommendation

| # | Decision | Recommendation |
|---|---|---|
| **D-5a** | Terms: license questions 1 to 3 (`03` decision sheet) | **Accept for this pilot:** ToS §1 names the "Anonymous API"; Terms of Use §3 allows storing and distributing public Record Data; a non-revenue course project fits ToS §2's "non-commercial". **Record the remaining uncertainty explicitly:** official support for anonymous direct reads is unconfirmed, and the documented read uses a token. The human selected the route knowing this (order 3) |
| **D-5b** | License question 4: privacy and publicity rights, legal basis (human or instructor) | Record the human's determination. Minimization supports it: 2 public works summaries only; no names, titles or raw iDs tracked; outside-Git storage; short retention; no identity claim. If the human is unsure, **confirm with the instructor before issue** |
| **D-5c** | Retention period and deletion trigger for the cache batch directory **and** any human-held per-iD record | **Delete both at the earlier of (i) the human's acceptance of the G2-W record (I5) or (ii) the end of the course term, and immediately on any notice of a visibility change or deactivation.** The I6 surviving minimized record is held by the human. The manifest EXECUTED update precedes deletion |
| **D-8** | What may enter Git | **(a) only:** the G2 closure status. This is the one H-OR-4 storage amendment, listed under D-10. No skeleton, no per-slot figure |
| **D-9** | Approve `orcid-works-listing-v1` (`7861535f…`) | **Approve,** with its OC recommendations: per-class wording; an unspecified relationship counts as not listed, with a qualifier; exact matching; implied assertion origin; client ID never read; an anomaly refuses the whole evaluation; own-DOI counting; the Python normalization (all 15 vectors pass). Qualifier rendering is "Qualifiers: NAME, …." |
| **D-G2** | G2 closure scope | **G2-W closes only on at least one OK_RECORDED, for the observed shape and n ≤ 2. G2 is reported as partly closed. G2-R stays open** |
| **D-10** | Ratify H-OR-1 to H-OR-5 as amended | **Ratify**, with these amendments: the anonymous production route (order 3); N = 2 and the cohort (D-2, D-3); the D-8 (a) storage amendment to H-OR-4; the H-OR-5 APPROVE recorded here |
| (impl.) | FORBIDDEN_KEY breadth (person and credential keys anywhere fail closed) | keep it |
| (impl.) | Media type only `application/vnd.orcid+json` (optionally `charset=utf-8`) | keep it |
| (impl.) | Policy `retention` block stays `null`, so the order is the single source | keep it |
| (impl.) | Batch-kind spelling `orcid-works-pilot` | accept it |

## Issuance procedure (after the decisions; then the human runs the pilot)

1. **The orchestrator records the human's decisions** verbatim in a `docs/agent-runs/phase-04/phase-4i/` decision record, which supplies the order's `decision_record` path and SHA-256.
2. **dataset-engineer, under a short order:**
   - sets the order's retention fields from D-5c, with `decided_by: human` and the decision record and its hash;
   - sets `order_status: ISSUED`, `issued_by: human`;
   - sets the manifest entry `batch_state: ISSUED` with the new order pin;
   - **folds in INFO 1 to 4**, updating the pins consistently.
3. **The orchestrator re-runs the gates**, and **code-reviewer does a delta check** of only those changes.
4. **The human runs the pilot,** with these exact commands:
   - **Pre-check, offline:** `python3 -B datasets/scripts/capture_orcid_works_pilot.py --plan`. It must show no refusal reasons.
   - **The single live run:** `python3 -B datasets/scripts/capture_orcid_works_pilot.py --execute --confirm-batch orcid-works-pilot-2026-11-05-b1`
     - **Exit codes:** 0 all slots OK_RECORDED; 4 refused (nothing created); 5 interrupted or internal; 6 stopped; **7 authentication refusal (401 or 403): stop and report**; 8 cumulative pre-check.
   - **Finalize, offline:** `python3 -B datasets/scripts/finalize_orcid_works_pilot.py --confirm-batch orcid-works-pilot-2026-11-05-b1`
   - **Never copy** the per-slot or accounting console lines into Git, gate logs, reports or commit messages, unless D-8 names them.

**State:** no ORCID request has been sent by any agent. No staging, commit, push or cleanup. HEAD is `aa91958`, and the 617 excluded files are untouched.
