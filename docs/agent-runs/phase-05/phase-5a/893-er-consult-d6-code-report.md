# Record 893: entity-resolution-engineer consult (order 892): CONSULT-APPROVE on the D6 DRAFT core code

Stored by the orchestrator in condensed form. The consult was read-only: no sbt, no write, no commit, and no label, return, card or pool/ file opened. The owner checked that all 12 hashes (2 specs and the 10 files of record 891) match.

## Checks (all PASS)

**1. GitLab lists.** The two GitLab lists equal §2.3 entry for entry (39 and 21 names), checked by script. The project-name refusal compares the last k segments, ASCII case-insensitive, after `.git` removal. GitHub and Bitbucket are unchanged.

**2. EI-PC-10.**
- Offers come in §4 order.
- `locations` entries are not de-duplicated against each other.
- A tail value is withheld when its raw text was already offered.
- A null offers nothing.
- Every offer goes through step 1c.
- The counter is in the partition and is reached.

**3. EI-PC-12 and R-EI-8.** The router reads exactly three self-asserted kinds, a closed enumeration pinned by a test. The core encodes no link or decision.

**4. CF3 identifier entries.**
- Entries, statuses and side validation match. Mixed bindings are refused.
- `applies` equals EI §3.1. Scope membership is byte-for-byte v1's.
- An out-of-scope conflict refuses the binding.
- PC-50 holds.

**5. Catalog.** The 37-entry catalog, its name order, the vocabulary check and the D5→D6 renumbering are correct.

**6. Vectors.**
- R26–R32, G40–G44 and IX1–IX19 are tested at their stated levels. The IX sets are derived through the router.
- The §2.8 DX identity holds on all 27 works.
- The §4.1 invariants hold on 702 pair-binding combinations.
- Nothing is wired.

## Rulings

All seven implementer choices are **ACCEPTED**. Two of them carry adoption conditions:

- **Choice 1:** the binding must come from `BlockingPolicy.bindingFor`, never per run.
- **Choice 5:** C(x) must come from `exact-identifier-conflict-v2` IDs.

## Advisories (no value or result changes)

| ID | Advisory | Disposition |
|---|---|---|
| V1 | File headers pin CF3 D6. The pin should move to the reviewed D7, `a0479ed8…`. | Routed to domain-engineer |
| V2 | The PC-50 test uses `fold`, which would also pass on a Left. It should use `ok(...)`. | Routed to domain-engineer |
| V3 | `conflictProblem` should refuse a conflict that lacks its per-kind scope scalars (S: subjectId and recordId; K: normalizedValue; M: normalizedValue and recordId). | Routed to domain-engineer as a refusal-only hardening |
| V4 | The D5 vectors do not each assert NA for the five identifier entries. | Coverage note, no action |

No precision, recall or F1 figures apply: this is a consult on unwired DRAFT code, and the evaluated configuration is unchanged.
