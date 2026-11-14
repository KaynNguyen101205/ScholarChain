# Record 890: code-reviewer 5A-REVIEW-876-B (order 889): APPROVE, CF3 D7 and decidedAt D4 (EI D6 APPROVE carried)

Stored by the orchestrator in condensed form. The reviewer had no shell, opened no forbidden content, and copied no identifier.

## Verdicts

| File | Bytes | Verdict | Ready for human acceptance |
|---|---|---|---|
| `exact-identifier-v2.md` | D6 `3c90056ee43b3821427c827e1237eb5d92a173661554e80b8af9bb47b1a09d80` | APPROVE (from review 886) | Yes. It is accepted **first**. |
| `candidate-features-v3.md` | D7 `a0479ed84bf862b7e8e313c5c4b9eca435fdf60dedc43f6477b21b495db5f7b4` | APPROVE | Yes, after EI. Its acceptance record must cite EI's accepted SHA-256. |
| `match-decision-v3-decided-at.md` | D4 `dba7c2806980576364188bc9c00c2a971104e1164dd499fa043fe95fc8320cbf` | APPROVE | Yes, at the human's discretion. It stays not adopted under O-1. |

## Findings from review 886, all closed

- **F1:** closed. The slice text now matches EI §8 item 3.
- **F2:** closed. The reviewer recomputed IX18 and IX19 from the §9.7 works x and y and confirmed both:
  - **IX19 (v1):** `doiShared` 1, `doiDisjoint` 0, identifier entries NA.
  - **IX18 (v2):** DX = {}, so the DOI entries are MB; `arxivShared` 1; RU, S2P and S2C are MB.
  - Conflicts are 0/0 in both vectors, and the vector count is 62.
- **F6:** closed.
- **F7:** closed. The successor reading is unambiguous, and §8 item 8 states the arXiv provenance requirement. This is consistent with EI §5.1, which says "may keep … ACCEPTED".
- **F8:** closed.

## New INFO notes (owner: entity-resolution-engineer; none blocks acceptance)

- **G1:** the descriptive sentence in CF3 §2.8 omits one precondition: the routed DOI must normalize to an arXiv value. The definitions and the vectors are correct.
- **G2:** "paired with this file in §12" (§11 item 1a) is loose wording. §12 governs.
- **G3, for acceptance:** under an accepted CF3, a pair of the PL9 shape can never be ACCEPTED through `X-W-ARXIV-SHARED` until a later revision or successor cites arxiv groups. This is intended, and the human should accept it knowingly.

## Carried forward

- **F9:** no human PC-11 decision is recorded, so accepting CF3 would inherit PC-11 unconfirmed.
- **EI F3–F5:** INFO.
- **Review 842 N1–N3:** carried.
- **Review 886 F4:** at adoption, J03 must group location URLs by work (owner: hadoop-engineer).

## Orchestrator check

The reviewer asked about "64 rows". The orchestrator compared all 63 vector-table rows of D6 against the D6 baseline copy, which hashes to `a7a0835f…`, and found all 63 present byte-identically in D7. That is the 60 vectors plus 3 rows of the RE test-level table.
