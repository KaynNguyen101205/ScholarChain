# D10 benchmark: 30 questions on the Ohio gateway (offline, run 23 data)

Command: `python3 -I experiments/benchmark/run_d10_benchmark.py --out <new file>`; the committed raw result is `results-run23-offline.json` (30 of 30 passed, 2026-11-28).

| Category | Questions | What is checked against values computed from the stored items |
|---|---|---|
| COAUTHORS_OF | Q01-Q12, one per stored researcher | the set of coauthor ids, the edge id and weight of each, the run id in the answer provenance |
| BROADEST_NETWORKS | Q13-Q14 (two phrasings) | the top value is the stored maximum of `distinctCoauthors`, every listed value equals the stored one |
| PAIR_EVIDENCE | Q15-Q20, six stored edges | edge id, weight, number of evidence rows |
| UNKNOWN_SUBJECT, NO_EDGE | Q21-Q22 | the answer abstains with a reason instead of inventing one |
| UNSUPPORTED, VALIDATION | Q23-Q24, Q29-Q30 | HTTP 422 or 400 for questions outside the fixed set, a too short question, a malformed id |
| INJECTION | Q25-Q26 | an instruction inside the question is not followed; the response holds no token and no table name |
| AUTH | Q27-Q28 | HTTP 401 without a token and with a wrong token |

**Independence of the check.** Expected values come from the items file by code that never calls the gateway. The gateway reads the same items through an in-memory fake of DynamoDB.
Two negative controls prove the checks can fail: serving a copy with one adjacency item removed gives 29 of 30 (Q02), and a copy with one weight raised by 7 gives 29 of 30 (Q04).
Run them with `--store-items <tampered file>`; the expectations still come from `--items`.

**What this is not.** The gateway uses fixed rules and no language model, so this is not an answer-quality evaluation of the Scala `modules/rag` runtime and not a groundedness
or retrieval-recall measurement. It does not exercise semantic search or AWS, and the milliseconds in the result file are in-process times. The graph is the 12-researcher, 14-edge sample
of run 23, so the benchmark is small. The questions are not a held-out set: they were generated from the data after the run. A run against the live stores of a later demo uses the same script
with a client for the real table and is not part of this result.
