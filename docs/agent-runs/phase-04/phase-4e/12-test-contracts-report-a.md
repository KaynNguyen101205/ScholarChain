# 4E step 2b, part A: test-engineer report (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator checks, observed:**
- `sha256sum` of both created files matches the reported values.
- The stray `tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc` (116,847 bytes) exists and is not git-ignored (`git check-ignore` exit 1). The 4E gate-hash path set excludes `__pycache__/`, so it does not affect any gate bracket. Cleanup is not authorized, so it stays. It is carried to the handoff as a leftover and kept out of the archive.
- The open questions (OQ-1 to OQ-5) are carried into the step 2b-B, 3 and 4 orders.

````text
I created both ordered files. The generator exits 0, its built-in checks all pass, and `--check` reproduces the committed vectors. I did not run sbt or a JDK, as the order says, so the Unicode 13.0 comparison waits for part B. My `py_compile` syntax check left one stray, untracked, non-ignored file under `tests/`, and I did not delete it because the order says "Delete nothing".

The stop hook verify-tests-ran blocked my stop because the test marker is stale. The 14 paths it names are domain-engineer's concurrent 4E core files (config/*, Ids.scala, StableIds.scala and core config specs), not mine. The order forbids sbt in this part ("one sbt at a time"), so I did not run sbt check. The marker is refreshed by the agent that owns those changes, or by the joint sbt check after 2a and 2b.

STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 4E-TEST-CONTRACTS-A (docs/agent-runs/phase-04/phase-4e/11-test-contracts-order-a.txt), step 2b part A of next-slice-4e/15. Build variant: no sbt; standard-library Python 3 only. Part B (separate order) checks these vectors from Scala 3 contractTests against core.

FILES CREATED:
- /home/namkhanh/ScholarChain/tests/contracts/tools/candidate_expected.py (1885 lines, ASCII, sha256 b234fd971222c0ff9e4935cc511d0d770a994ff61337eb81afd31b27c36957a7)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/candidate-vectors.independent.json (5771 lines, 651394 bytes, ASCII, sha256 572311fcdfc0b6dd8a05a633764b4136a56b62d0a36d95712718ff69565ec7cb)
- Stray, not ordered: /home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc. My `python3 -I -B -m py_compile` syntax check wrote it (py_compile ignores -B). It is untracked and not git-ignored. It needs removal by a human or by an authorized order.

FILES MODIFIED: none. During a tamper test I changed one value in my new vector file and copied it back from a scratch backup; a later --check exit 0 confirms it matches regeneration.

COMMANDS RUN (from /home/namkhanh/ScholarChain):
- python3 -I -B tests/contracts/tools/candidate_expected.py --check  -> exit 1, "missing" (first run, before the file existed; all built-in checks passed)
- python3 -I -B tests/contracts/tools/candidate_expected.py  -> exit 0 (THE GENERATOR COMMAND; final run after the ASCII conversion below)
- python3 -I -B tests/contracts/tools/candidate_expected.py --check  -> exit 0, "check: identical (environment excluded)"
- Tamper test: one key edited in the vector file, then --check -> exit 1 "differs from regeneration"; restored, then --check -> exit 0
- Upstream mode (read-only on the 4E baseline runs real-r1, openalex-r1, identifier-r1 under modules/hadoop/target/4e/baseline, output to the scratchpad) with --max-keys-per-subject 16 --max-key-bytes 1024 --max-context-keys 100 -> exit 0: "15 works, 59 subjects, 74 observations, 6 groups, 4 conflicts, 38 code points"
- Upstream mode on scratch copies with one J01 works part file edited -> exit 4, "INTEGRITY: file differs from its listing"; on an unedited copy -> exit 0; with the DBLP run swapped for real-r2 -> exit 4, "identifier run is bound to other upstreams"
- printf '<cbk1 preimage>' | sha256sum -> 65e5560d583c544a83f529cbb6c34810, the same as cbk1-bk17-w1 in the file (shell cross-check of the framing)
- python3 -I -B <scratchpad>/asciify.py on the script -> exit 0. The Write tool had turned my \u escapes into literal characters, including invisible and combining marks. The converter turned them back into ASCII escapes, and § into "s". Regenerated output: only prose changed (§11 became s11 in open-question and note strings); no vector value changed.
- python3 -I -B -m py_compile tests/contracts/tools/candidate_expected.py -> exit 0 (created the stray .pyc above)
- The guard blocked one command (rm -rf of a scratchpad directory); I used a new directory name instead.
- Read-only git commands: status, show HEAD:<base files>, check-ignore, diff --stat. The diff --stat output showed the names and line counts of domain-engineer's concurrent 4E files (Ids.scala, StableIds.scala, blocking/*.scala). I did not open or read their content.
- sbt: not run (forbidden by this order).

TEST RESULTS (checks built into the generator; exit 3 on any failure; all pass):
- BK §17: the full key table, byte lengths 11 and 34, the 23 rootKeyText examples (positive, shape-only and no-value), and the outcome examples (context cap 1 gives CONTEXT_KEY_OVERFLOW with keyCount 2; maxKeyBytes 20 gives KEY_TOO_LONG with keyCount 1; 34 gives membership).
- CF §9: the 22-row mention table and the work-pair values.
- Catalog: 22 MENTION and 18 WORK entries, each list sorted under UnsignedUtf8, and no banned word in any name.
- Coverage:
  - every allowed status of every one of the 40 features appears;
  - all 23 (outcome, family) counter pairs appear, with KEY_TOO_LONG at all 14 levels and TOO_MANY_KEYS at all 10 non-R1 levels;
  - membership appears at all 14 levels, and rootKeyText has a value at all 14 levels;
  - a cbk1 vector exists for all 14 level tags;
  - a routable NO_FALLBACK_KEY occurs only at R1C and W3T;
  - every derived rootKeyText equals the subject's level-0 key.
- No sbt project tests were run in this part, so there are no sbt pass or fail counts.

VALIDATION RESULTS:
- Python 3.12.3 (main, Aug 31 2026, 10:18:26) [GCC 13.3.0]; unicodedata.unidata_version 15.0.0. Both are recorded in the JSON "environment" block, which --check excludes. The policy Unicode version, 13.0, is recorded too. JDK version: not applicable in part A.
- Policy hashes: the script refuses to run (exit 2) unless the two policy documents match the frozen hashes 3699513d… and 6069a14b…. Both matched.
- Unicode record: 164 distinct code points, each with its General Category and the NFD of the one-code-point string. Every entry also lists its own code points.
- Vector counts by category:
  - text (bt and tokens): 42
  - names: 36
  - titles: 20
  - keySets: 116 (71 keys-default, 45 outcomes; 768 level rows)
  - rootKeyText: 346 (23 policy examples, 52 edge cases, 271 derived; 45 have no value)
  - candidates: 35 (25 MENTION, 10 WORK; 730 feature values, each with exactGroupIds, exactConflictIds and mc1)
  - ids: 102 (67 cbk1, of which 35 also carry a rootBlockId vector; 35 mc1)
  - corpora: 2
- §9 cases covered: comma and no comma, single token, ' ’ ʼ, precomposed and decomposed, "0001", ², Ⅳ/ⅳ, U+0660, initials only, no letters, family of 129 code points (and 128 measured), CJK, Cyrillic, '|' '_' U+0000, DOI '10.1000/x|y' in RW and WX, generic, stopword-only and empty titles, a truncated title, a trailing period, missing year and a one-year difference, R1C with no coauthors, context cap exactly at and one above, mixed R1C (one key too long withholds all four).

ASSUMPTIONS:
- Sources read: the two frozen policy documents and planning records 19, 14, 12, 09 and 15. Also 04:78 and 10:44, for the mc1 tag and the members-tag pattern. Also JOBS.md, and these base (HEAD b3af390, pre-4E) files: IdHash.scala, domain/README.md, id-vectors.synthetic.json (for mnt1), and the record-shape goldens. I read no 4E core file and no candidate golden.
- Corpus mention IDs are real mnt1(workId, position, rawName). For the §9 example, only the DBLP mention's rawName is chosen so that PairOrder puts DBLP on the left as the example states. rawName is not a policy input.
- Group and conflict IDs are placeholders, not recomputed eig1 or exc1. The policy reads them as opaque.
- keySets rows give the §11 result "if reached", plus a `routable` flag. Blocks and routing are not computed in part A.
- PC-11 is not yet confirmed by the human. The vectors use distinct counts: title.tokenCount* for "on the the road" is 3.
- No PC-9 contract-invalid S-conflict vector is included.

RISKS:
- Unicode 13.0 agreement is not verified here. I chose code points from Unicode 3.1 or earlier with no category or decomposition change I know of. Part B's JDK harness is the check.
- OQ-1: if core's cbk1 tag differs, every cbk1 vector fails in part B.
- Upstream mode checks job-completion listings and hashes, the identifier run's binding by runId, mention lines against inline authors, and observation ownership. It does not apply the full openDblpExtract, openSource or openIdentifier gate rules. Blocks, candidates, P2 overflow and counters are still to be added at step 6.
- The vector file is about 4 times the size of the largest existing vector file.
- The test marker is stale because of domain-engineer's concurrent core changes; sbt check has not run on the combined tree.

OPEN QUESTIONS (also in the JSON under openQuestions):
- OQ-1 (domain-engineer): The cbk1 tag is stated nowhere; I used "scholarchain.candidate-block". The mc1 tag "scholarchain.match-candidate" comes only from 04:78, which 12 §4 does not restate. I also assumed level as decimal text, subjectKind as MENTION or WORK, and sourceType as its wire value.
- OQ-2 (entity-resolution-engineer for policy; hadoop-engineer for the run-parameter range): Is maxKeysPerSubject = 0 admissible? It is the only way to reach TOO_MANY_KEYS at the W levels; the entries named max-keys-per-subject-zero-* use it.
- OQ-3 (entity-resolution-engineer): K(W3, 1) is not stated when FF or Y is absent. I treat it as empty (unreachable).
- OQ-4 (entity-resolution-engineer): The §11 table gives NO_FALLBACK_KEY for any empty level, but the "where each can occur" list allows it only at R1C and W3T. The two differ only on unreachable levels; I mark those rows routable false.
- OQ-5 (entity-resolution-engineer): §2 does not enumerate which code points count as "classified under §10 step 5". I record every code point of the whole input, a superset.

MANUAL ACTION REQUIRED: remove the untracked file tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc. The human decides PC-11 and the open questions. Run the joint sbt check after 2a and 2b; it also refreshes the stale marker.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: Part B contract spec (JDK harness for the Unicode record, and core checked against these vectors), then the one sbt check after 2a and 2b.
````
