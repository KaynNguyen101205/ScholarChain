# 4E step 2b repair: test-engineer report for 4E-TEST-CONTRACTS-R1 (gate t1-2 PASSED) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

## Orchestrator verification, observed

The orchestrator diffed the repaired part-A files against its own frozen copies (session scratchpad `vectors-a/`; vectors `572311fc…`, script `b234fd97…`).

Script, `diff`:
```text
606a607,609
>     # Repair 4E-TEST-CONTRACTS-R1 D1: also the NFD and NFC forms of the input (a superset).
>     U.note(unicodedata.normalize("NFD", key_text))
>     U.note(unicodedata.normalize("NFC", key_text))
1159c1162
<     c.observe("orcid", "0000-0003-1415-9265", fo5, 0)
---
>     c.observe("orcid", "0000-0003-1415-9269", fo5, 0)  # R1 D2: checksum-valid
```

Vectors, structural JSON walk (every differing leaf or list):
```text
VAL /corpora[1]/observations[16]/normalizedValue '0000-0003-1415-9265' -> '0000-0003-1415-9269'
VAL /keySets[62]/levels[3]/keys[0] 'RX|orcid|0000-0003-1415-9265' -> 'RX|orcid|0000-0003-1415-9269'
LEN /rootKeyText[8]/codePoints 12 14 ['0075', '0308']
LEN /rootKeyText[9]/codePoints 13 14 ['00FC']
LEN /rootKeyText[32]/codePoints 10 11 ['00FC']
VAL /rootKeyText[318]/keyText 'RX|orcid|0000-0003-1415-9265' -> 'RX|orcid|0000-0003-1415-9269'
VAL /rootKeyText[318]/root 'RX|orcid|0000-0003-1415-9265' -> 'RX|orcid|0000-0003-1415-9269'
```
These are exactly the D1 and D2 changes ruled in `18`. No other input or expected value changed.

Gate t1-2: `t1-2-check.exit.txt` reads `exit=0`. `hashes/t1-2-check.diff.txt` is 0 bytes. The output has 0 `*** FAILED ***` lines. The markTestRun lines are: contractTests 689, core 1451, core212 1451, entityResolution 0, hadoop 979, rag 0, services 0, sparkAnalytics 5, storage 0, all Passed.

## Report

````text
The repair is done and gate t1-2 passed. The full check exited 0, `markTestRun` wrote its marker, and all contractTests pass: 689 of 689. I made only the two ruled changes plus the hash constant, and core now agrees with every vector, with nothing left that cannot be compared.

What changed
- D1: the script now also records the NFD and NFC forms of every rootKeyText input, on top of the input's own code points.
- D2: the ORCID `0000-0003-1415-9265` became `0000-0003-1415-9269`. That is the same digits with the correct ISO 7064 check digit, and it is still distinct from every other ORCID in the corpus.
- Spec: only the frozen-hash constant in `CandidateVectorContractSpec.scala`, now set to the new vector hash. `CandidateCorpus.scala` and `CandidateRecordContractSpec.scala` are untouched.
- Script diff against the frozen copy: exactly the two edits (3 lines added, 1 line changed).

Vector diff against the frozen copy (structural, made from copies kept in `t1-2/logs/`):
- `/corpora/features/observations/16/normalizedValue`: `0000-0003-1415-9265` became `0000-0003-1415-9269`.
- In keySet `default-mention-mnt1:81e06438ec54c90223d62ad4cb950d03`, the RX level-0 key became `RX|orcid|0000-0003-1415-9269`. The byte length is unchanged.
- rootKeyText `derived-RX-0-318`: `keyText` and `root` both became `RX|orcid|0000-0003-1415-9269`.
- Three rootKeyText `codePoints` lists grew:
  - `bk17-f2-precomposed` gained U+0075 and U+0308 (12 to 14);
  - `bk17-f2-decomposed` gained U+00FC (13 to 14);
  - `r1-token-with-mn` gained U+00FC (10 to 11).
- Nothing else changed. The three dependent candidates keep their intent and their feature values: `exactId.orcidDisjoint` = 1 and `orcidShared` = 0 for `initials-prefix` and `year-missing-a`, and `orcid-only-one-side-b` is still MISSING_RIGHT. All other features and the 164-entry Unicode table are unchanged.

Comparison against core after the repair
- 116 keySet entries (740 rows), with the 4 OQ-2 entries refused as ruled.
- All 346 rootKeyText entries.
- 35 of 35 candidates: features, citations, and `fromSides` with mc1.
- The harness checked 164 recorded code points against the JDK, and 595 vector inputs derive 164 distinct code points, every one recorded.

Gate t1-2
- Pre-hash: finished 01:21:45.006, "pre t1-2-check paths=334 pin-differences=3". The three pin lines are the base.pin-4b1 lines: core `domain/README.md`, `HadoopTestWiringSpec.scala` and `SpikeScratchContainmentSpec.scala`.
- Check: ran in the foreground from 01:21:45 to 01:24:36. sbt reported "[success] Total time: 156 s … 1:24:35 AM".
- Exit file: `t1-2-check.exit.txt` reads `exit=0`, mtime 01:24:36.571.
- Post-hash: written at 01:24:42.640, after the exit file existed. "post t1-2-check paths=334 identical=yes sha256-of-snapshot=921be74e6d9c5ed16e0edee8de784e0d80831a1011a44ed6dbab747abde2ca3d". `t1-2-check.diff.txt` is 0 bytes.
- Marker: `.claude/.last-test-run` was written by `markTestRun` at 01:24:35.88.
- `sha256sum -c base.pre.sha256 | grep -v ': OK$'`: 22 lines, all on the closed list.
  - `modules/core/src/main/scala/scholarchain/config/`: `ConfigComponents.scala`, `ConfigFields.scala`, `ConfigModel.scala`, `ConfigProblem.scala`: FAILED
  - `modules/core/src/main/scala/scholarchain/domain/`: `Ids.scala`, `StableIds.scala`: FAILED
  - `modules/core/src/test/resources/config/`: `README.md`, `bad-types-v1.example.conf`, `blank-values-v1.example.conf`, `complete-v1.example.conf`, `missing-version.example.conf`, `secret-looking-v1.example.conf`, `wrong-version.example.conf`: FAILED
  - `modules/core/src/test/resources/domain/README.md`: FAILED
  - `modules/core/src/test/scala/scholarchain/config/`: `ConfigComponentSpec.scala`, `ConfigDefaultsSpec.scala`, `ConfigLoaderSpec.scala`, `ConfigTestSupport.scala`: FAILED
  - `tests/contracts/src/test/scala/scholarchain/contracts/`: `ConfigComponentContractSpec.scala`, `ConfigContractSpec.scala`, `ConfigEnvironmentContractSpec.scala`, `ConfigFixtures.scala`: FAILED
  - `sha256sum: WARNING: 22 computed checksums did NOT match`

STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 4E-TEST-CONTRACTS-R1 (docs/agent-runs/phase-04/phase-4e/18-test-contracts-repair-order.txt), bounded repair of step 2b (D1, D2 of 17), then gate t1-2. Build variant: contractTests (Scala 3, test-only, against core) plus the standard-library Python script.
FILES CREATED: none in the repository source. Gate and scratch output under modules/hadoop/target/4e/t1-2/: hashes/, logs/ (frozen copies of both part-A files, dev01-candidate.txt), t1-2-check.out.txt, t1-2-check.exit.txt.
FILES MODIFIED:
- /home/namkhanh/ScholarChain/tests/contracts/tools/candidate_expected.py (1888 lines; sha256 b234fd97… -> 3843636bdb59aeae10baafa3725c0c74bd3d7a1a55050d5f120ccea456368628)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/candidate-vectors.independent.json (5771 lines; sha256 572311fc… -> a6ea13be32889eec7cd7647003530818b0d095cd9d6b974a3bead4755869baa0)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/CandidateVectorContractSpec.scala (585 lines; hash constant and its clue only; sha256 314f6ba0fd66dbb1ff1a31ec83f75aadb92c318ba13d74f3a0f870b2fd119a9c)
COMMANDS RUN:
- Generator: python3 -I -B tests/contracts/tools/candidate_expected.py -> exit 0
- python3 -I -B tests/contracts/tools/candidate_expected.py --check -> exit 0, "check: identical (environment excluded)"
- Structural diff of both part-A files against the frozen copies (results above)
- offline-sbt "contractTests/testOnly scholarchain.contracts.Candidate*" "contractTests/Test/scalafmtCheck" -> exit 0 (34 passed)
- gate-hash pre -> exit 0; offline-sbt check -> exit=0; gate-hash post -> exit 0
- sha256sum -c base.pre.sha256 -> exit 1 (the 22 closed-list lines above)
TEST RESULTS (markTestRun lines):
- contractTests 689 Passed
- core 1451 Passed
- core212 1451 Passed
- entityResolution 0 Passed
- hadoop 979 Passed
- rag 0 Passed
- services 0 Passed
- sparkAnalytics 5 Passed
- storage 0 Passed
- 0 "*** FAILED ***" lines in the gate output
VALIDATION RESULTS: exit file exit=0; hash bracket identical=yes, with the post-hash at 01:24:42.640 after the exit file at 01:24:36.571; Python 3.12.3, unicodedata 15.0.0, JDK 17.0.20.1; 164 of 164 harness code points agree; no disagreement with core.
ASSUMPTIONS: The replacement ORCID is a synthetic checksum-valid value, not a real person's iD claim.
RISKS:
- The BK §2 reference and harness wording mismatch is carried as a LOW for entity-resolution-engineer.
- Core cannot bind a mention ID to a source without its work, so hadoop-engineer must bind it.
- core212 is not tested in contractTests.
- PC-11 is still pending human confirmation.
MANUAL ACTION REQUIRED: none from this order. The stray tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc remains a recorded leftover, and no new .pyc was created.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: Orchestrator diff of the repaired part-A files against the frozen copies, then the step 3 entity-resolution-engineer consult and the step 4 code-reviewer review.
````
