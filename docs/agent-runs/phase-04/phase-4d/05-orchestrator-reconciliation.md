# 4D design reconciliation: provisional rulings (orchestrator)

This reconciles `03` (domain-engineer, C5) with `04` (hadoop-engineer, J03 and J04). Every ruling stays inside the human's order `00`. They are **provisional until the code-reviewer design review** (`06`, `07`). After that review, `08` freezes the design.

## Accepted as designed

- **`03` in full**, with one change: the conflict set is the three kinds of `03` §4 (R3 below).
  - Records `exact-identifier-observation-v1`, `exact-identifier-group-v1` and `exact-identifier-conflict-v1`. The rename in `03` P3 is accepted.
  - New ID kinds `eio1`, `eig1` and `exc1`.
  - The registry is `ExactIdentifierContracts`. `DomainContracts` stays at 20 records.
- **`04` §1, §2 and §4 to §9**, as amended below:
  - one identifier run with jobs J03 then J04, and upstream roles `DBLP_EXTRACT` and `SOURCE_NORMALIZE`;
  - the new gates `openDblpExtract` (with the SUCCEEDED outcome rule) and `openIdentifier`, the guard on `open`, and the identifier run's completion, manifest and outcome;
  - the bounds, used as run parameters;
  - I-G1 to I-G15, the determinism classes C1 to C6, and the DBLP and J02 preservation proof.
- **Agreed by both designs:**
  - Indexable namespaces: `doi` and `openalex-work` (subject WORK), `orcid` and `openalex-author` (subject MENTION).
  - Excluded and counted, never dropped silently: values that are not normalized, values that are not indexed, and fixture values. Core has no fixture predicate.
  - A key with one subject produces no group. It is counted as `SINGLE_SUBJECT_KEYS`, and its observation stays published.
  - J04 expands no candidate pairs, and `EMITTED_PAIR` must be 0. Pairwise expansion belongs to J06, which depends on D1.
  - The output is identifier agreement only. It never states an identity or a match.
- **D1 and D4 do not block 4D.** No blocking key, feature, threshold or MatchCandidate is introduced, and no ConfigComponents or C7 change is made. JOBS.md must state that J05 does not consume J04 output until D1 is ruled.

## How C5 maps to J03 and J04

| Requirement (assignment step 3, J03 and J04) | Record | Producer |
|---|---|---|
| "Normalize DOI, arXiv, ORCID, OpenAlex, Semantic Scholar … identifiers" | `exact-identifier-observation-v1`. Origins: `SOURCE_ASSERTION` (a J02 `sia1`) or `WORK_FIELD` (DBLP work-v1 `sourceUrls[j]` and `authors[i].sourceAuthorIds[k]`). **arXiv and S2: no accepted source; recorded as a gap** | J03 |
| "keyed indexes" | Key (namespace, normalizedValue), as J03 `observations` | J03 |
| "exact matches" = **identifier-agreement groups**, never match decisions | `exact-identifier-group-v1` | J04 |
| "exact conflicts", "duplicate or conflict counters" | `exact-identifier-conflict-v1`, plus the DUPLICATE and CONFLICT counters | J04, and J03 for duplicates |

## Rulings on the differences

| ID | Point | `03` (domain) | `04` (hadoop) | Ruling |
|---|---|---|---|---|
| R1 | Group member representation | Members inline in the group record, up to `memberLimit`. Oversize gives `members=[]` and a pointer `observations-by-group:<id>` | A header with no members, plus a separate `group-members` output streamed for every member | **Contract as in `03`.** The J04 reducer buffers at most `maxGroupMembers` members, then switches to streaming the digest with `ExactMemberDigest.Builder`. Memory is bounded by the limit. Oversize groups still list every member in J03 `observations`, reachable through the pointer, so nothing is truncated or lost. The `group-members` output is dropped |
| R2 | Member order and group ID | Members ascending by `observationId`. ID `eig1:H(ns, value, memberCount, memberDigest)`, content-addressed | Order (subjectKind, sourceType, recordId, subjectId). ID `H(ns, value)` | **Contract as in `03`.** J04 may use extra key families, such as a per-source key for the record-level conflict, so that conflict detection stays contiguous and bounded. The group's own key family sorts by `observationId` |
| R3 | Conflict kinds | `MULTIPLE_VALUES_ON_SUBJECT` (all 4 namespaces), `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` (`doi`, `openalex-work`), `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` (`orcid`, `openalex-author`) | K1 to K4, where K3 is `SUBJECT_KIND_MISMATCH` (defensive) | **The three kinds of `03`.** K1, K2 and K4 map onto them. K3 is impossible by construction, because core `create` rejects it, so it is a job failure (`SCHEMA_FAILURE`) and not a conflict record. Every conflict lies within one source snapshot. No winner is chosen, and no group is suppressed. All three kinds are **proposals** grounded in accepted rulings, as `03` states |
| R4 | Upstream integrity failures: `DBLP_DOI_INCONSISTENT`, `NORMALIZATION_DRIFT`, an observation ID collision, a gate-verified upstream line that fails to decode, an upstream source mismatch | Fails the run (FAILED) | Rejects per record | **The run FAILS, typed, with nothing published (fail closed).** These records come from verified, committed upstream runs, so any inconsistency is an upstream or contract defect, not bad input. Per-record rejects stay only for `TOO_MANY_OBSERVATIONS`, a bound. An unsupported upstream policy is REFUSED before any job, from the manifest. If that is not decidable there, it FAILS |
| R5 | Singletons | No group | No group | Agreed: no group, counted |
| R6 | Per-record upstream run ID | `originRunId` required | Optional | **Required** (`03`) |

## Carried observations, not repaired

- **RR, new:** `PublicationGate.open` still reads DBLP J01 output without the run gate, because J07 depends on that (`04` R2). J03 must read only through `openDblpExtract`, and review enforces this rule.
- RR1 to RR9, F7, F8, G11, and the 4C LOW items L1 to L4 stay as recorded in 4C.

## What the real samples can and cannot show

`04` §7 gives hand counts. They are **to be confirmed by test-engineer's retained independent script.**
- **Agreement groups expected:** 5 cross-source DOI groups and 1 cross-source ORCID group (`0000-0002-3950-3209`).
- **Expected conflicts:** `MULTIPLE_VALUES_ON_SUBJECT` on 4 OpenAlex mentions that carry several ORCID candidates.
- **Why this is not linkage yield:** the OpenAlex DOIs were allowlisted from these same DBLP records.
- **Synthetic only:** the other two conflict kinds, DBLP multi-DOI, oversize and skew, every bound, every publication fault, and the drift and collision failures.

A real demonstration needs fresh upstream runs, because the reboot cleared `/tmp`, which held the earlier ones. Those runs are an offline DBLP run on the tracked real sample and a J02 run on the tracked API sample.
