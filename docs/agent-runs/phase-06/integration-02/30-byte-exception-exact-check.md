# Record 30: exact check of the record-29 byte exception on the record-27 fixture artifacts (orchestrator)

**Purpose.** Record 27 classified differences with a heuristic: a byte-pattern search for a list header. It did not literally sort the lists and compare whole files. Record 29's exception requires all of these:
1. unambiguous matching;
2. equal length;
3. no difference outside the encodings-list ordering;
4. equal multisets;
5. byte identity after sorting only those lists.

This record adds an exact, read-only check of those five clauses. Records 27 and 28 are not modified.

**Tool.** `logs/byte-exception-check/exactcheck.py` (python3 -I, stdlib only).
- It walks every Parquet footer with a Thrift compact-protocol parser, and requires the whole footer to be consumed.
- It locates exactly the element bytes of `FileMetaData.row_groups[*].columns[*].meta_data.encodings` (field path 4 → 1 → 3 → 2, list<i32>).
- It refuses ambiguous or unmatched UUID-stripped keys.
- It sorts only those list elements, in a copy held in memory, and compares the whole files.
- No artifact is written or normalized.

**Results.** Inputs are `modules/spark/target/phase06-int/g4/sp-g4-3/{pre,post,post2}/{core,w7,s2}`. The pairings are post/post2 (identical code), pre/post and pre/post2. Every check passes in every pairing:
- 0 ambiguous keys;
- 0 unmatched keys;
- every file has equal length;
- identical list locations and multisets;
- **0 differing bytes outside the encodings lists**;
- canonical files byte-identical.

| Fixture | Pairing | Files | Pass | Raw-identical | Encodings lists | Differing bytes |
|---|---|---|---|---|---|---|
| core | post vs post2 | 47 | 47 | 2 | 792 | 1214 |
| core | pre vs post | 47 | 47 | 6 | 792 | 196 |
| core | pre vs post2 | 47 | 47 | 9 | 792 | 1018 |
| w7 | post vs post2 | 48 | 48 | 2 | 810 | 1238 |
| w7 | pre vs post | 48 | 48 | 5 | 810 | 637 |
| w7 | pre vs post2 | 48 | 48 | 2 | 810 | 1538 |
| s2 | post vs post2 | 46 | 46 | 2 | 777 | 718 |
| s2 | pre vs post | 46 | 46 | 2 | 777 | 1628 |
| s2 | pre vs post2 | 46 | 46 | 2 | 777 | 1335 |

Reports: `logs/byte-exception-check/{core,w7,s2}-{post-vs-post2,pre-vs-post,pre-vs-post2}.exact.json` and `summary.txt`.

**Negative controls** (`negative-controls.txt`). They were run on scratch copies of one window-summary pair, never on the artifacts:
- a single flipped data byte at offset 100 → FAIL (`diffBytesOutsideEncLists` 1);
- one encodings value replaced, changing the multiset → FAIL (`sameMultisets` false);
- a duplicate part file under the same UUID-stripped key → FAIL (ambiguous key).

**Scope and limits.**
- **Applies only to:** these three fixtures, under the record 27 stack (Spark 3.5.8, parquet-hadoop 1.13.1, AQE off). No claim is made for cohort-level repeatability, AQE on, or other versions or features.
- **Not covered by this check:** the manifest and `.crc` files. Their comparison rules are unchanged (record 29): the manifest may differ only in the documented run-specific fields, which `manifest-compare.txt` (record 17 evidence) recorded.
- **Mechanism:** the HashSet ordering mechanism (record 27, result 3) remains an inference from bytecode. It is separate from the observed byte classification above.
