# Outstanding decisions before 4B2

All are the human's. None is decided here, and 4B2 is not issued.

| ID | Decision | Orchestrator recommendation |
|---|---|---|
| H1 | Accept or reject 4B1 after external review | Decide after the review result |
| H2 | Run the cleanup proposal | Run it before any further Hadoop gate, so the first-appearance signal works again |
| H3 | Commit scope if accepted: the 19 files, the evidence tree and this handoff | Keep the `.pyc` out. The evidence holds 163 trailing-whitespace lines in 7 files, mostly captured logs. If evidence bytes are preserved, a staged whitespace check will not pass, and that needs an explicit decision as in Phase 3 |
| H4 | Whether the spike stays in the tree after real jobs exist | Keep until J01 replaces it as execution evidence |
| D7 | `WorkRecord.doi` has one slot, and 4B1 forbids choosing among several DOIs | Fill it only for exactly one distinct normalized DOI. Otherwise leave it empty, count `MULTI_DOI_WORK`, and keep every `ee` in `sourceUrls` |
| H5 | Policy for a normalized DOI above the token limit | Counted reject, never truncation |
| H6 | Whether F4 needs repair | Carry it unless external review asks for a retained generator |
| H7 | How Scala 2.12 gets independent normalization coverage | Decide before any Spark consumer relies on it. A new test edge would be a constitutional matter |
| H8 | Containment standard for real jobs | Use a before and after listing plus a work-directory assertion, and isolate any future mutation run so it cannot reach `/tmp` |
| H9 | `.gitignore` for `__pycache__` | Route to `build-engineer` if wanted. It is outside this order |
| H10 | Whether to treat the earlier 13-of-13 run as sufficient | The final `check` runs the job through tests. A fresh `main` run needs an explicit decision, since it is not a change-driven rerun |

Carried from Phase 4A and unchanged: D1 (blocking and feature ownership), D4 (Hadoop configuration sections), D5 (order for a raw DBLP sample), D6 (DBLP record types).
