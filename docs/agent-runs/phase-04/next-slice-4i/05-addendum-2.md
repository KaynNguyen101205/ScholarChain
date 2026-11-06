# 4I planning addendum 2: resolution of plan review 02 (orchestrator)

**Review:** code-reviewer 4I-PLAN-REVIEW-2, verdict **REQUEST_CHANGES** (1 MEDIUM, 1 LOW, 2 INFO).

**What the reviewer confirmed:**
- A-1 to A-5, A-7, A-9 to A-12 resolve review 01's findings.
- No raw ORCID iD in the package.
- The A-4 recount (14 records).
- The A-12 construction rule. The hashes themselves are the orchestrator's computation; rule 6 at I1 is the control.

**This addendum amends `03` and `04`, and wins where they differ.**

## B-1 (F1, MEDIUM): per-iD results never reach Git by default

**Why:**
- With N ≤ 2, every per-slot or per-record figure is a fact about an identifiable person: an outcome, a status, a work count, anchor-listed, a source class.
- The cohort is bound to tracked S1 positions that hold the raw iD and the name. That remains true even as "k of r" for one slot.

**Default rule, which replaces A-8's last paragraph and `03` §7's reporting:**
- **Tracked anywhere in Git:** reports under `docs/agent-runs/**`, any `datasets/**` file, the manifest and test fixtures. They may state **only**:
  1. whether G2-W was **evidenced** (yes or no) and its closure status under D-G2;
  2. the **shape skeleton**, defined below;
  3. **the run-level facts:** N, the cohort SHA-256, the order and policy hashes, the start and finish times, and the evidence that the accounting identity holds (**without** the per-term values, while N ≤ 2);
  4. the **raw-body SHA-256 values only as opaque integrity pins**, never labelled by slot.
- **Held outside Git only:** a human-held record, or the ignored cache's batch record. **Every per-slot and per-record result:**
  - C1 and C2: attempted, skipped and outcome per request, the HTTP status and the stop reason;
  - C3 to C6: retrieved, work groups, work-item totals, items with a DOI, anchor-listed, and the source classes;
  - the per-term accounting values;
  - any count derived from one or two records.
- **Exception:** any of the outside-Git figures may enter Git **only** if D-8 and D-5b explicitly allow it, naming the figure.

**The shape skeleton, redefined:**
- JSON key paths, JSON value types, and the **set** of schema vocabulary values observed: for example external-id types, relationship and visibility enumerations.
- **No** presence counts, array lengths, length ranges, put-codes, identifiers, names, titles, URLs or dates.
- With N = 1 the skeleton is still a description of one record's structure. **D-8 decides whether even the skeleton may be tracked, under D-5b.**

**D-8 wording, as amended:** "Which outputs may enter Git, covering data files, manifest entries **and tracked reports or records under `docs/agent-runs/**`**; default: the B-1 items 1 to 4 only."

**`03` §7 C1 to C7 stay defined.** They are produced in the outside-Git record. Coverage statements in Git are limited to B-1 item 1. Any "k of n" figure appears in Git only under the B-1 exception.

## B-2 (F2, LOW): outcome edge cases

**Attempted means the request send started:** the first byte of the HTTP request was written to a connected socket.

**SKIPPED also covers** any stop before a send starts, with a recorded reason. STOPPED is 0 in each case:

| Reason | When |
|---|---|
| `CUMULATIVE_CAP_PRECHECK` | the pre-check refuses the request |
| `INTERRUPTED_BEFORE_SEND` | interrupted before the send |
| `INTERNAL_ERROR_BEFORE_SEND` | an internal error before the send |
| `AFTER_STOP` | any request after an earlier stop |

**OK_RECORDED** additionally requires **"not an error envelope"**.

**Stop precedence:** after a send starts, the first applicable outcome in this order is the STOPPED outcome:
1. INTERRUPTED, INTERNAL_ERROR, CONNECTION_ERROR, TIMEOUT, PROTOCOL_ERROR, TRUNCATED_BODY;
2. HTTP_STATUS_STOP;
3. BODY_OVER_CAP;
4. WRONG_MEDIA_TYPE;
5. MALFORMED_JSON;
6. NON_OBJECT_TOP_LEVEL;
7. ERROR_ENVELOPE;
8. ID_MISMATCH;
9. FORBIDDEN_KEY.

**The identity holds:** OK_RECORDED + STOPPED + SKIPPED = N, with attempted = OK_RECORDED + STOPPED.

## B-3 (F3, INFO): which selection-input wording governs

- **`03` §3 rule 1's closed list of five pinned files governs:** S1, S2, the Crossref cohort part and its provenance file, and the OpenAlex pilot sample.
- **The wording A-10 quoted ("every registered tracked sample that carries provider ORCID assertions") is withdrawn.** A future registered sample is **not** an input without a new decision.
- A-10's stated exclusions stand: the api-pilot Crossref sample (0 ORCIDs) and the `orcid-csv` registry output.

## B-4 (F4, INFO): recommendations

- **`03` §8's recommendations stand unless amended by `04` or `05`:** D-1 yes; D-2 N = 2; D-3 T3-B; D-4 human or designated reader, verbatim; D-6 approve; D-7 approve; D-9 approve both.
- **Amended:** D-8. Recommendation: the B-1 default; any further item only by explicit naming, under D-5b.
- **New, with recommendations:**
  - D-5c: a concrete period and trigger;
  - D-G2: close G2-W only, report G2 as partly closed.
