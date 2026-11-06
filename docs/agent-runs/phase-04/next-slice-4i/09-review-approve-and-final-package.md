# 4I planning: final review APPROVE and the decision package (orchestrator)

**Review history:**

| Review | Verdict | Findings | Resolved in |
|---|---|---|---|
| 01 | REQUEST_CHANGES | 2 MEDIUM, 7 LOW, 3 INFO | `04` A-1 to A-12 |
| 02 | REQUEST_CHANGES | 1 MEDIUM, 1 LOW, 2 INFO | `05` B-1 to B-4 |
| 03 | REQUEST_CHANGES | 3 LOW, 1 INFO | `06` C-1 to C-4 |
| 04 | REQUEST_CHANGES | 2 LOW, 2 INFO | `07` E-1 to E-4 and the consolidated §E-C |
| 05 | REQUEST_CHANGES | 2 LOW, 1 INFO | `08` F-1 to F-3 |
| **06** | **APPROVE** | 2 INFO, carried forward below | — |

**What review 06 confirmed:**
- every order item is addressed;
- the trace and tier figures (the slot picks against the tracked 4H hashes);
- every citation;
- no raw ORCID iD anywhere in `00`-`08`;
- no identity, coverage, authentication or representativeness claim;
- the pilot is separate from J02-J06, Phase 5 and 4H (S5);
- the §E-C outcome model is complete for every N ≤ 2 sequence, and the Git default discloses no per-iD outcome;
- the network gate: no ORCID API request before D-10, the H-OR-5 APPROVE and a separate execution order;
- ownership.

**Not independently verified by the reviewer** (it had no SHA-256 tool): the A-12 cohort hashes. The control is rule 6 at I1, which recomputes and refuses on any difference.

## Carried forward into the I1 order and the H-OR-5 review

1. **Refuse the execution package while Q1, Q2 or Q5 is OPEN** (endpoint and media type; response shapes; schema field names). The iD-echo, `ERROR_ENVELOPE` and `FORBIDDEN_KEY` checks depend on them, and no key name may be guessed.
2. **Cache filenames must contain no raw iD.** Use slot- or hash-based names.
3. **The minimized I6 surviving record is held by the human** outside Git, under D-5c.
4. `06` C-4: B-1 and §E-C C.4 apply to every tracked surface, and the new manifest checker records no per-request outcome.
5. `08` F-3: the batch record carries a 128-bit nonce and exact timestamps, and is never in Git.

## Governing texts, by topic

Later records win over earlier ones on the same topic.

| Topic | Governing text |
|---|---|
| Network rule | `04` A-1 |
| G2 closure | `04` A-2 / D-G2 |
| Shapes only from the documentation read | `04` A-3 |
| Selection inputs and rules | `03` §3 as amended by `04` A-10 and `05` B-3 |
| Cohort hashes | `04` A-12 |
| Fields and retention | `03` §4 as amended by `04` A-7 and `07` §E-C C.4 |
| Request limits | `03` §5, lines 119-132 (`08` F-1) |
| Outcome model | `07` §E-C C.1 to C.3, plus `08` F-1's definitions |
| What may enter Git | `07` §E-C C.4, plus `08` F-3 |
| Retention and deletion | `04` A-7, plus `08` F-2 |
| Official-source questions | `03` §6 (Q1 to Q8) |
| Coverage reporting | `03` §7 C1 to C7, held outside Git per C.4 |
| Separation | `03` §7 and C-ER P1 to P6 (`02` §4) |

## The decisions you need to make before any external lookup or acquisition (in order)

| # | Decision | Recommendation |
|---|---|---|
| D-1 | Does DEC-3's Phase 3 scope ("registered DBLP subset", "captured … Crossref metadata") cover S1 (registered in 4F) and the 4G Crossref cohort? | yes; record it as a DEC-3 update |
| D-2 | N = 1 (slot A only, the smallest that answers G2-W) or N = 2 (H-OR-1's ceiling) | N = 2, request order A then B |
| D-3 | Slot B: T3-B `1e5b33fdd679`, DBLP-only on Sandberg13 (tests what ORCID adds), **or** T2 `ed7876dc58b9`, already CSV-looked-up (no new data subject). **With D-2, ratify one cohort SHA-256:** N=1 `258465ea…f0bc`; N=2 with T3-B `bf0020a7…ddfe`; N=2 with T2 `3d2d563a…370e` (`04` A-12) | T3-B, giving `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe` |
| D-4 | **The official read (I0).** Who reads Q1 to Q8; verbatim quotes with URL, date and reader; whether an agent may fetch them over the network. It is the only network step permitted before H-OR-5 | you or a designated reader, verbatim, recorded under `docs/agent-runs/`. Any agent fetch needs its own explicit authorization |
| D-5a | Terms and license questions 1 to 3, from D-4's record. **Stop if they forbid anonymous reads, storage or course use** | decided on the record |
| D-5b | License question 4 (privacy and publicity rights, legal basis): your or the instructor's determination | — |
| D-5c | Retention period and deletion trigger for the cache (bodies, requests, batch record) **and** any human-held per-iD record, or a stated exemption. The I6 surviving record is held by you | a concrete period and trigger |
| D-6 | Request limits (`03` §5 lines 119-132), the `FORBIDDEN_KEY` and `ERROR_ENVELOPE` definitions (`08` F-1), and the §E-C outcome model | approve |
| D-7 | Validator: a new `orcid-works-pilot` batch kind and checker; the existing ORCID rules unchanged, with preservation tests; the checker holds only C.4 items | approve |
| D-8 | Which of §E-C C.4 (a) G2 closure status, (b) shape skeleton, (c) any per-result figure may enter Git, under D-5b | (a) only |
| D-9 | An ER-owned, measurement-only policy for the anchor-DOI listing check; the `ORCID_WORK_CONFIRMED` wording rename (dataset-engineer) | approve both |
| D-G2 | A successful pilot closes **G2-W only**; G2 is reported as **partly closed**, with G2-R a known limitation | approve |
| D-10 | Ratify H-OR-1 to H-OR-5 as amended by D-1 to D-G2, listing any H-OR-4 storage amendment that D-8 makes. **Execution only by a separate later order, after H-OR-5's code-reviewer APPROVE of the execution package** | — |
