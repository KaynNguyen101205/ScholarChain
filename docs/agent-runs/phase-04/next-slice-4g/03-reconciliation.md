# 4G planning: remaining Phase 4 requirements (one table)

**Sources:** the pinned assignment `a139f4a`, README 435-530 and 1107-1199; `phase-4f/56` §4 and `58`; `next-slice-4f/01` §2 and §6; the consults in `02`. **Every row stays open** unless an accepted decision closes it, and none is closed here.

**Gap kinds:**
- **I**: implementation;
- **A**: acquisition, which needs data or network and a human order;
- **V**: validation or evidence;
- **S**: scale;
- **G**: governance or decision.

| # | Requirement | Implemented behavior | Available real evidence | Missing work | Gap | Dependency | Owner | Acceptance criterion |
|---|---|---|---|---|---|---|---|---|
| R1 | Job 2: a Crossref normalizer | None. J02 refuses CROSSREF | **1 record**, select-limited (15 keys) | A bounded acquisition, then `crossref-slice-v1` J02 | **A**, then **I** | H-CR-1..8; D-C1..5 frozen on acquired evidence | dataset, domain, hadoop, test | A Crossref J02 run over the acquired sample with 0 differences against independent expected values. Field presence reported as counts |
| R2 | Job 2: an ORCID normalizer (G2) | None | One 63-byte CSV lookup. iDs only as source assertions | DEC-3, an official terms read, a record and works sample, then G2 and a normalizer | **G**, then **A**, then **I** | H-OR-1..5 | human, dataset, then domain and hadoop | The G2 shape is evidenced on a real sample before any parser |
| R3 | Job 2: abstracts and venues when available | OpenAlex abstracts counted, not stored. OpenAlex venue not processed | OpenAlex 5 records | An abstract storage contract and an OpenAlex venue mapping | **I** | An abstract-handling decision (license: Crossref abstracts are excluded) | domain, hadoop | A stored abstract reference with provenance, or an accepted decision to keep counting |
| R4 | Job 3: arXiv and S2 identifiers | No namespace or source | None | A source, which is outside the planned three datasets | **A** | A portfolio decision | human, dataset | A namespace plus a real sample, or an accepted out-of-scope decision |
| R5 | Job 4: venue and affiliation blocking (G-4E-1) | Keys ignore venue and affiliation | — | A cross-source venue and affiliation normalization, then `blocking-key-v2` | **I** | ER policy; Phase 5 match semantics | entity-resolution, domain | An ER-approved v2 policy with vectors |
| R6 | Job 7: J09 graph export | None | — | A Spark input contract and a partition layout. The researcher-level export needs Phase 5 match decisions | **I** | spark and domain contract; **Phase 5 for the researcher level** | domain, spark, hadoop | A mention-level partitioned export consumed by a Spark contract test |
| R7 | REAL_RAW_EXTRACT downstream use | Refused by J03 and J05 (pinned set) | 40-record subset; k=2000 prefix | A decision reversing `56` §3, the set and evidence-class mapping, and inverted tests | **G**, then **I** | A human decision | hadoop, test | Identifier and candidate runs over a raw extract SUCCEED, and existing runs are unchanged |
| R8 | An integrated run of at least 100,000 DBLP works | Largest run is 12,027 records | k=2000 prefix | The bounded reads and bounds raised for scale (32 MiB input today), probably R7, and the identifier `maxInputBytes` | **S** | Human scale and bound approval; R7 | hadoop, dataset, human | At least 100,000 works through J01, J07 and J08 (and J03-J06 if R7 is decided), with counts and invariants |
| R9 | The bounded EMR smoke script | None | — | Terraform and scripts (Phases 12-13) | **I**, **G** | Infrastructure workflow; human approval for any AWS | infra | A reviewed plan and script. Execution is a human-gated deploy |
| R10 | Report items: maximum team size, largest pair expansion, largest blocking group | Prefix values only (37, 666), not representative; blocking group from the 4E demo | k=2000 prefix | Representative values | **V**, **S** | R8 | hadoop | Values from the integrated run |
| R11 | G1 residue | Scoped closure (`phase-4f/47`) | 40 tracked records | `rel` and `multiline_title` evidence; representativeness | **V** | A bounded dump read (H1-like) | dataset, hadoop | Each shape parsed in a tracked raw record, or an accepted residual |
| R12 | Acquisition readiness | All 4 sources BLOCKED (validator exit 3) | — | Human decisions, plus stale-text corrections (DBLP and Crossref cohort text, the Crossref endpoint) | **G** | A human-ordered manifest change | human, dataset | The validator readiness section changes only by an ordered decision |
| R13 | Real-data evidence for J02-J06 (E3) | 5 OpenAlex records; candidate oversize and the cap only on synthetic data | 5 + 1 records | A larger OpenAlex sample | **A**, **V** | An OpenAlex acquisition order | dataset | Field-presence counts on a larger sample |
| R14 | Carried defects | R1/R3 (4B2), L3, RR-4E-1, the 4E Unicode LOW, the BK §2 LOW, 4C L1/L3, F5, the `.gitignore` `__pycache__` rule, the counters and helpers, and the 4F carried risks | — | Owner repairs | **I** | none | various | Each closed by its owner, or carried |
| R15 | The final Phase 4 code-reviewer APPROVE across all jobs | Per-slice approvals only | — | A Phase 4 integrated review, after R1, R2, R6, R8 and R9 or accepted residuals | **G** | All of the above | code-reviewer, human | APPROVE over the Phase 4 job graph |

**Phase 5 dependencies.** These rows really depend on Phase 5:
- R6, at the researcher level;
- R5, for match semantics;
- the use of J04, J05 and J06 records, which needs an ER consult.

Every other row is Phase 4 work. Nothing above is dropped or closed.
