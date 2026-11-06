# 4I planning addendum 1: resolution of plan review 01 (orchestrator)

**Review:** code-reviewer 4I-PLAN-REVIEW, verdict **REQUEST_CHANGES** (2 MEDIUM, 7 LOW, 3 INFO).

**What the reviewer confirmed:**
- every order item is addressed;
- the trace and tier figures (57 distinct; T1 2, T2 1, T3 11, T3-B 6; slot picks), checked against the tracked 4H expected-file hashes;
- every manifest, validator, README and record citation;
- no raw ORCID iD in the package;
- no identity, coverage or authentication claim;
- S5 compliance;
- ownership.

**This addendum amends `02` and `03`, and wins where they differ.**

## A-1 (F1, MEDIUM): the network rule

**Replace `03` line 5 with:**
- **No network access of any kind happens in 4I.**
- After the human decides D-4, the **only** network step permitted before H-OR-5 is the **I0 official-documentation read** (Q1-Q8), in exactly the form D-4 sets.
- **No ORCID API request of any kind** (works, record, CSV or search) is made before D-10, H-OR-5's code-reviewer APPROVE of the execution package, **and** a separate human execution order.

## A-2 (F2, MEDIUM): a decision on how G2 is closed

**New decision D-G2, placed before D-10:** what a successful pilot closes. **Recommendation:**
- G2 is split into **G2-W**, the works-summary payload shape, and **G2-R**, the record or person envelope.
- A successful pilot with at least one OK_RECORDED body **closes G2-W only**, for the observed shape and n ≤ 2.
- **G2-R stays open** as a named known limitation, unless the human later authorizes a separate `/record` read.
- G2 as a whole is reported as **partly closed** and never as closed.
- If every request stops or is skipped, G2 stays open, and the outcome is reported.

## A-3 (F3, LOW): deprecated, locked and deactivated shapes

**Amend `03` §1:**
- The response shapes for deprecated, locked, deactivated or nonexistent iDs **cannot be observed** by a 1- or 2-iD pilot of live iDs.
- They come **only from the Q2 documentation read**, or **stay OPEN**. The pilot never claims to evidence them.

## A-4 (F4, LOW): S1 record count

**Correct `02` §4:** S1's **38 ORCID attributes sit on 14 records**, not 10 (orchestrator recount from the tracked S1 file):
- `reference/genetic/2015`;
- 5 `data` records;
- `series/isrl/2023-238`;
- `sapere` ×4;
- `lnbip/Weber09`;
- `valuetools/Coppa14`;
- the sensors work.

The 57 distinct, 14 eligible and tier figures are unaffected.

## A-5 (F5, LOW): cross-reference

**`03` §7:** the per-source table is in **`02` §4**, not "§2".

## A-6 (F6, LOW): the accounting identity, every outcome defined

**Replace the identity of `03` §5** with **OK_RECORDED + STOPPED + SKIPPED = N**, where:
- **OK_RECORDED:** HTTP 200, the allowed media type, a body within the per-body cap, parseable JSON object, the iD echo equal to the requested iD, and no forbidden key. The body is stored in the ignored cache.
- **STOPPED** (0 or 1): the first request with any of these outcomes. **The body is not stored:**

  | Outcome | Meaning |
  |---|---|
  | `HTTP_STATUS_STOP` | any status other than 200, including 3xx not followed, 401, 403, 404, 409, 410, 429 and 5xx |
  | `TIMEOUT` | |
  | `CONNECTION_ERROR` | |
  | `PROTOCOL_ERROR` | |
  | `TRUNCATED_BODY` | |
  | `BODY_OVER_CAP` | declared or received |
  | `WRONG_MEDIA_TYPE` | |
  | `MALFORMED_JSON` | |
  | `NON_OBJECT_TOP_LEVEL` | |
  | `ERROR_ENVELOPE` | |
  | `ID_MISMATCH` | |
  | `FORBIDDEN_KEY` | |
  | `INTERRUPTED` | |
  | `INTERNAL_ERROR` | |

- **SKIPPED:** every request after a stop, and every request refused by the cumulative-cap pre-check. In that case STOPPED is 0 and the stop reason is `CUMULATIVE_CAP_PRECHECK`.

**Changes:** `TRACKED_CAP_EXCLUDED` is **removed**, because nothing raw is tracked. Every outcome maps to exactly one term. **Attempted** = OK_RECORDED + STOPPED, reported separately from SKIPPED (FC-5 rule).

## A-7 (F7, LOW): license question 4, retention period, deletion owner

**D-5 is split:**
- **D-5a.** OR-API-TERMS-READING and license questions 1-3 are answered from D-4's verbatim record. **Stop if any answer forbids anonymous reads, storage or course use.**
- **D-5b.** **License question 4** (privacy and publicity rights, legal basis) is a **human or instructor determination**. It is recorded with its basis and is not inferred from an ORCID page.
- **D-5c.** **OR-API-RETENTION:** the human sets a **concrete retention period** and **deletion trigger** for the cached raw bodies, `requests.jsonl` and batch record, which hold raw iDs. Example triggers: deletion when the G2-W shape record is accepted, or at the end of the course term, whichever is first. **Execution is blocked until it is set.**

**New stage I6 in `03` §9:** cache deletion at the set trigger.
- It is a **destructive data action**: it needs explicit human approval at the time (CLAUDE.md).
- **Owner:** dataset-engineer prepares the deletion list (paths and hashes), the human approves, and the orchestrator executes and records it.

## A-8 (F8, LOW): what the hash-only provenance file really is

**Amend D-8 and `03` §4:**
- The proposed "hash-only provenance file" is **not anonymous.** An iD's SHA-256 links one-to-one to the raw iD and the author name in the tracked S1 and S2 samples, and anyone can hash those.
- Tracking it would therefore **track ORCID-derived facts about identifiable people**: group counts, DOI counts, anchor-listed.
- **Tracking it would amend H-OR-4's "private-only storage" and the manifest privacy proposal** (`manifest:1592-1593`). It must be decided **under D-5b**.

**Recommendation:** track **neither** the per-iD provenance file **nor** per-iD counts. Track at most the **shape skeleton**: key paths, JSON types and schema vocabulary only, **with no per-iD values and no counts tied to an iD**. Any per-iD figure stays in a human-held record outside Git, or is not kept. Reports state only aggregate "k of n" figures.

**D-10's "as amended"** must list the H-OR-4 storage amendment explicitly, if D-8 allows any tracked output.

## A-9 (F9, LOW): owners

**Amend `03` §9:**
- **I1 (dataset-engineer)** also covers the **D-9 rename** of `ORCID_WORK_CONFIRMED` in `datasets/schemas/orcid.md:32`.
- **I3, the single execution:** the orchestrator, using dataset-engineer's reviewed capture script. This is the precedent of the 3I CSV lookup (`datasets/schemas/orcid.md:73`) and 4G A3.

## A-10 (F10, INFO): excluded samples

**Amend `03` §3 rule 1.** Two tracked samples are **deliberately excluded** from the selection inputs:
- the tracked api-pilot Crossref sample (`af738638…`), which carries **0 ORCIDs** (`orcid-sample-inventory.md:12`, `:28`), so including it changes nothing;
- the `orcid-csv` sample, which is **registry output, not a provider assertion**.

The rule still reads "every registered tracked sample that carries provider ORCID assertions", and a changed hash of an excluded file does not affect selection.

## A-11 (F11, INFO): wording

**`03` §1:** "the one *independent* observation" becomes "**the one new observation**". A listed DOI may come from the same deposit chain (`02` §3).

## A-12 (F12, INFO): frozen cohort hashes to ratify

**The cohort file** is the ordered list of normalized iDs in request order. Each iD is uppercase with hyphens, followed by LF, including a final LF. Its SHA-256 was computed offline by the orchestrator from the tracked S1 and S2 samples, and no iD is printed:

| Option | Members, in request order (hash prefixes) | Cohort SHA-256 |
|---|---|---|
| N = 1 | `1e88424fac1c` | `258465ea421b8b8c24005ddad3f3b82c26a8f33ad27cbbcb42c9fdf02062f0bc` |
| N = 2, slot B = T3-B (recommended) | `1e88424fac1c`, `1e5b33fdd679` | `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe` |
| N = 2, slot B = T2 | `1e88424fac1c`, `ed7876dc58b9` | `3d2d563a4058ddfdc165dd12576fb944860fe13c1fc2152dfb371e4d6e48370e` |

**D-2 and D-3 together select exactly one of these values.** The I1 selection script must recompute it, and refuse on any difference (rule 6).

## The decisions, as amended (`03` §8 replaced in order)

| # | Decision |
|---|---|
| D-1 | DEC-3 scope covers S1 and the 4G cohort |
| D-2 | N = 1 or 2 |
| D-3 | Slot B option. **Together with D-2: one cohort SHA-256 from A-12** |
| D-4 | The official read: who reads, in what form, and whether network fetch is allowed (A-1) |
| D-5a | Terms and license questions 1-3, from D-4's record |
| D-5b | License question 4 (human or instructor) |
| D-5c | Retention period and deletion trigger |
| D-6 | Caps, limits and the stop list (A-6 outcomes) |
| D-7 | Validator approach |
| D-8 | Tracked outputs (A-8). Recommended: the shape skeleton at most, after D-5 |
| D-9 | The ER listing-check policy, and the `ORCID_WORK_CONFIRMED` rename |
| **D-G2** | G2 closure scope (A-2) |
| D-10 | Ratify H-OR-1 to H-OR-5 as amended, listing any H-OR-4 storage amendment. **Execution needs a separate order after H-OR-5 APPROVE** |
