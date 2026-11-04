# test-engineer report, 4C-TEST-CONTRACTS-1 (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 4C-TEST-CONTRACTS-1, run as written. I added independent vectors and adversarial tests for source-identifier-assertion-v1 and source-association-v1. Build variant: tests/contracts, the contractTests project, Scala 3, tested against `core` only. Nothing was tested on core212 here. I found no 2.12-specific concern to report.

Outcome: the t1-contracts gate passed with `exit=0`, and the hash bracket was identical. The new spec has 42 tests and all of them pass. I found no exposing failure and no production defect, so no owner is named for a defect. My vectors agree with domain-engineer's goldens in every case.

FILES CREATED (only new files, all under /home/namkhanh/ScholarChain/tests/contracts/):
- /home/namkhanh/ScholarChain/tests/contracts/tools/gen_source_assertion_vectors.py — the retained generator. It uses only the Python standard library (hashlib, json, os, re, sys, unicodedata).
  - It implements 08 §1 and 03 §§1–7: the sia1/sas1 hash framing, normalizedValue, sourceIndex, rawValue, SourcePath, ScoreText, the subject table and the wire layout.
  - Before writing, it checks itself against the two example preimages in 03 §3, byte for byte, and against the score, path and sourceIndex examples in 03.
  - SHA-256: 089df5a74120b14bdd502aa21a640eee8bc34a291a980d319a83709f067b2fc6
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/source-assertion-vectors.independent.json — the generator's output.
  - SHA-256: feab07e468c4333dde642c76528672bdd4385a105a0bc64b5a45693e754dbdd2
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/SourceAssertionContractSpec.scala — the new spec, 42 tests.
  - SHA-256: ca922652606e2e5a933a7ffb32b69b439c6bd872147e1cf6ccab9f3979bd745b
- Unintended: /home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/gen_source_assertion_vectors.cpython-312.pyc. My post-hoc comparison script imported the generator, and Python wrote this bytecode cache. The order says delete nothing, so I left it. See MANUAL ACTION.

FILES MODIFIED: none. `git diff --stat tests/` is empty, and PublicApiContractSpec.scala and every other existing file are byte-identical.

COMMANDS RUN (from the repository root):
- Generator, exact command line: `python3 -I tests/contracts/tools/gen_source_assertion_vectors.py`
  - Check mode: `python3 -I tests/contracts/tools/gen_source_assertion_vectors.py --check` printed "identical (1 file)" just before the gate.
- Development runs, logs in modules/hadoop/target/t1-logs/:
  - dev-01-testonly.txt: `contractTests/testOnly scholarchain.contracts.SourceAssertionContractSpec`, exit 0, 42 passed.
  - dev-02-fmtcheck.txt: `contractTests/Test/scalafmtCheck`, exit 0.
- The gate, exactly as ordered:
  - `bash docs/agent-runs/phase-04/phase-4c/tools/gate-hash.sh modules/hadoop/target/gate-hashes-4c t1-contracts pre`
  - `./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "contractTests/test" > modules/hadoop/target/t1-contracts.out.txt 2>&1; echo "exit=$?" > modules/hadoop/target/t1-contracts.exit.txt`
  - `bash … t1-contracts post`
- Post-hoc comparison, done after my vectors were fixed: a script in the session scratchpad, /tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/compare.py.
- I did not run the full check. I did not touch hooks or markers. No network, AWS or MCP was used.

TEST RESULTS:
- Exit file: modules/hadoop/target/t1-contracts.exit.txt contains `exit=0`. SHA-256 19eaf43821a7660ec323a87c8457bf74823beb296c39f5e01aa8a683aa50f061.
- Output: modules/hadoop/target/t1-contracts.out.txt, SHA-256 96a040b11d95d2cc431c9d1e27b1d428d1b721a4faed6681154c8a44dbd54688.
- contractTests: 11 suites completed, 0 aborted. Tests: 583 succeeded, 0 failed, 0 canceled, 0 ignored, 0 pending. That is 541 before plus my 42.
- SourceAssertionContractSpec: 42 passed, 0 failed.

Vector counts (271 entries in the vector file, 298 counting the 7 derived records described below):

| Section | Count | Notes |
|---|---|---|
| stableIds | 30 | 11 namespaces and 3 kinds at one location; path, snapshot, ROR-under-two-authorships and framing-shift pairs; multibyte DBLP record; 512-character path; the 03 §3 examples |
| normalization | 73 | all 11 namespaces |
| openAlexEntity | 35 | 8 accepted |
| rawValue | 31 | |
| sourcePath | 45 | 15 valid |
| scoreText | 42 | 14 valid |
| subjectTable | 44 | 14 allowed |
| records | 28 | 20 assertions, 8 associations; full wire texts |

Seven of the 20 assertion records are derived from the specification, not written by hand: fallback, sentinel, bad checksum, leading space, no DOI shape, ids-other, and a URL-form `id`.

What the 42 tests cover, against the order's list:
- ID recompute and tamper:
  - a flipped hex digit is rejected, and the error names the expected ID;
  - changing the path, namespace, kind, snapshot or record without recomputing the ID is rejected;
  - a wrong prefix, upper-case hex or wrong length is rejected.
- Distinct and stable IDs:
  - two paths, two snapshots and the same ROR under two authorships give distinct IDs;
  - the same ID across runId, producer, policyVersion, rawValue, subject and score.
- The full 11×4 subject and namespace table, through both the enum API and `derive`, plus:
  - the fallback-only-when-not-normalized rule;
  - openalex-ids-other is WORK only, never normalized, and a forged Some is rejected.
- OpenAlexEntityId:
  - rejects fixture-openalex:*, http, a trailing slash, lower case, a wrong letter (with its own message), an upper-case host, `openalex:`, a query, a fragment, the URL twice, non-ASCII digits, and more than 512 characters;
  - error messages never repeat the input;
  - the StableIds.openAlexWorkId, openAlexInstitutionId and openAlexTopicId constructors agree.
- Normalization:
  - ORCID: URI, bare, check character X, lower-case x, checksum failure, http, www, leading and trailing space;
  - DOI: wrappers and no-shape cases;
  - author ID: sentinels A9999999999 and A5317838346, null and deleted markers, W-shaped, fixture.
  - A producer can neither omit nor invent a normalized value.
- rawValue:
  - 512 versus 513 units, including surrogate pairs at the boundary (510+pair passes, 511+pair fails);
  - C0 and C1 control characters, `\t`, a trailing `\n`, unpaired and reversed surrogates, blanks;
  - a leading space, NBSP, zero-width and NFD text are kept byte-exact through the wire.
- SourcePath: the grammar, including a 64- versus 65-character key, a 512- versus 513-character path, 9- versus 10-digit indexes, and leading zeros.
- ScoreText: the grammar, and an exact byte round trip for "1.0", "0.000699999975040555", "1E+2" and "-0.0". A score written as a JSON number is rejected at decode.
- sourceIndex consistency, through both decode and create: `"0"`, `0.0`, `1e0`, 2^31 and -1 are rejected, and a null versus present index must match the path.
- Strict decoding:
  - each key missing, each key duplicated, unknown keys at the top level and nested in provenance and SourceRef;
  - a wrong, foreign, absent or non-string schemaVersion is rejected.
- Field vocabulary: the exact key order from 03 §7, no verification or confidence name, and no boolean values.
- DomainContracts still has exactly 20 records and excludes both new schema versions; SourceAssertionContracts holds exactly those two.
- Provenance must hold exactly one dataset SourceRef: two refs, a sourcesPointer, and the ORCID, SCHOLARCHAIN_DERIVED and USER_QUERY source types are all rejected.

VALIDATION RESULTS:
- Hash bracket: `pre t1-contracts paths=212 pin-differences=3`, then `post t1-contracts paths=212 identical=yes sha256-of-snapshot=280ea9abd9d9f7809fea0f9037a9a7ea80c0e7008dd714879b3a2279ee834804`. modules/hadoop/target/gate-hashes-4c/t1-contracts.diff.txt is 0 bytes.
- The 3 pin differences in t1-contracts.pin-4b1.txt are the same ones domain-engineer reported, and none come from me:
  - domain/README.md;
  - HadoopTestWiringSpec.scala;
  - SpikeScratchContainmentSpec.scala.
- Disagreement with domain-engineer's goldens: none. I compared only after my vectors were fixed.
  - All 8 vectors in source-assertion-id-vectors.synthetic.json match my framing (preimage hex and ID): 8 agree, 0 disagree.
  - All 4 golden records match my recomputed ID, normalizedValue, subject-table check, path and rawValue rules, and sourceIndex and score rules.

ASSUMPTIONS:
- DOI token limit (spec ambiguity). 03 §1.3 says a DOI normalizes to Some(lexicalDoi.normalized) when it has DOI shape, and also that any Some must be a Text.isToken.
  - I read normalize as total, so a lower-cased DOI longer than 512 units gives None. The vector is "doi-lowercase-expands-past-token-limit": İ×300, which becomes 608 units after lower-casing.
  - Core agrees with this reading. The orchestrator may want domain-engineer to state it in the contract text.
- The DOI rules and the Text.isBlank and isToken code-point sets are copied from my own earlier generator, gen_text_normalization_vectors.py. The ORCID check uses a weighted-sum reference rather than the core algorithm.

RISKS:
- Messages and paths are checked loosely: by the path prefix of the error and by the absence of the input in the message, not by exact wording.
- The OpenAlex author markers are compared with Python `lower()`. All inputs are ASCII, so this matches Java's `Locale.ROOT` here, but the two are not equivalent in general.
- RR8 (DOI folding uses the JDK Unicode tables) still applies to the NFC and lower-case DOI vectors.
- Core212 was not exercised by this gate.
- Bounds and behavior at the Hadoop level are out of scope here; they are next for J02 and the step-4 adversarial order.

MANUAL ACTION REQUIRED: a human may remove /home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/. It is an untracked bytecode cache, written when my comparison script imported the generator. It is not listed in .gitignore and shows as `??`. It is excluded from the gate hash set. I did not delete it, because the order says delete nothing.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: hadoop-engineer J02 (step 3 of 08 §9), then test-engineer's adversarial order for tests/adversarial/hadoop/**, then code-reviewer.
````
