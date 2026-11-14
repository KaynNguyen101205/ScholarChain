# Record 886: code-reviewer 5A-REVIEW-876-A (order 884): EI D6 APPROVE, CF3 D6 REQUEST_CHANGES (LOW), decidedAt D3 APPROVE

The orchestrator stored this report and condensed it here. The reviewer had no shell and copied no identifier.

## Verdict per file

| File | Hash | Verdict |
|---|---|---|
| `exact-identifier-v2.md` D6 | `3c90056e…` | **APPROVE.** Ready to put to the human; it goes first. Precise enough to code without semantic choices. |
| `candidate-features-v3.md` D6 | `a7a0835f…` | **REQUEST_CHANGES.** Two LOW findings need a small D7 before acceptance. D6 is already precise enough for the order 885 code update. |
| `match-decision-v3-decided-at.md` D3 | `e82a01bd…` | **APPROVE.** Ready to put to the human. Under O-1 there is no code. |

## Human decisions from record 876

All were implemented exactly, and nothing else was decided silently.

**OQ-EI-5.** Carried into CF3 §2.7–§2.9 and WORK entries 14, 15, 20, 21 and 22. EI §7 is now a set of pointers.

**OQ-EI-1.** The decision is quoted verbatim in EI §5.1.2 and §12.1, as is the human-review rule from `00-order.txt` §2. The frozen labels are untouched.

**OQ-EI-2.** Quoted verbatim. "Keep both" now appears only in the change log.

**OQ-EI-3 and OQ-EI-4.**
- The GitLab lists match record 878 entry for entry (39 group names and 21 project names).
- GitHub and Bitbucket are marked host-undocumented.
- EI-PC-2's support is recorded.
- EI-PC-10 now reads `primary_location` and `best_oa_location`, de-duplicated, with `LOCATION_URL_DUPLICATE`.
- Both tasks are closed.

**O-1 to O-4.** Recorded exactly in decidedAt §9, with R-B10 Partial.

**Acceptance versus adoption.** Both drafts have a row keeping the two distinct, and the evaluated configuration is unchanged.

## The owner's judgement calls

| Item | Assessment |
|---|---|
| EI-PC-12 | Sound. Any weaker reading would make the abstention empty. |
| R-EI-8 | Sound. |
| PC-49 / PC-50 | Sound. See F7. |
| GitLab project-name refusal | Acceptable as abstention. See F3. |
| Archive list | Acceptable. |

## Vectors and counts

The reviewer recomputed these by hand and found every one correct: EI R26–R32 and G40–G44; CF3 IX1–IX17; the counts (EI 147, CF3 60); and the CF3 renumbering map.

The location of PC-11 and its example are correct.

## Findings

| ID | Severity | Location | Finding |
|---|---|---|---|
| F1 | LOW | CF3 §11 item 2 | The shared `openalex-slice-v3` description reads only `locations[k].*_url` for EI. It omits `primary_location` and `best_oa_location`, which EI §8 item 3, CF3 §2.8 and IX10 need. |
| F2 | LOW | CF3 §2.8, last bullet | IX1 and IX2 are cited for the routed-DOI effect, but neither has a shared DOI under v1. Add a WORK pair x × y under both bindings. Under v1: `doiShared` 1, `doiDisjoint` 0, the five identifier entries NA, conflicts 0/0. Under v2: doi entries MISSING_BOTH, `arxivShared` 1, `arxivDisjoint` 0, the other identifier entries MISSING_BOTH, conflicts 0/0. |
| F3 | INFO | EI §2.3 | Legacy GitLab deep links without `/-/` are accepted as a distinct value. This is supporting evidence only. |
| F4 | INFO | EI §8 item 3 / §4 | Location de-duplication needs J03 to group by work at adoption. Owner: hadoop-engineer. |
| F5 | INFO | EI S15 | Still uses the old symbols SP and SC. |
| F6 | INFO | CF3 WORK rows 16–19 | Cite §2.7 where §2.9 and §2.8 are meant. |
| F7 | LOW | CF3 §12 bullet 2 | Ambiguous "successor label". It also leaves a provenance gap: an ACCEPT based on arXiv cites no arxiv group. |
| F8 | INFO | decidedAt | The change log says no gate changed, but §6 items 3–4 are now requirements. §6 item 4 still points to §8 O-4. |
| F9 | INFO | — | No human PC-11 decision is recorded. The return must say so; accepting CF3 would inherit PC-11 unconfirmed. |

Review 842's N1–N3 are carried forward unchanged.

## Dispositions

- **entity-resolution-engineer, order 887:** produce CF3 D7 for F1, F2, F6 and F7, and fix the decidedAt wording for F8. code-reviewer then re-checks.
- **domain-engineer, order 885:** proceed now on EI D6 and CF3 D6, including the F2 vector as specified above.
