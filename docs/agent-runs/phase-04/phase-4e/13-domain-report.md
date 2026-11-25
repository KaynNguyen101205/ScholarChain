# 4E step 2a: domain-engineer report (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator checks, observed:**
- `modules/hadoop/target/4e/c1/c1-core.exit.txt` reads `exit=0`.
- `c1-core.out.txt` contains two lines "Tests: succeeded 1451, failed 0", one for core and one for core212, and two `[success]` lines.
- `hashes/c1-core.diff.txt` is 0 bytes (an identical bracket).
- `git status` shows only closed-list modifications, plus new files.

The full report follows.

````text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4E-DOMAIN-1, step 2a of next-slice-4e/15 (docs/agent-runs/phase-04/phase-4e/10-domain-order.txt). It covers the C1 candidate contracts, `blocking-key-v1`, `candidate-features-v1` and C7/D4.

BUILD VARIANTS TARGETED: `core` (Scala 3.3.9) and `core212` (Scala 2.12.18). Everything is in the shared roots `modules/core/src/{main,test}/{scala,resources}`. I used no version-specific root. Nothing uses Scala 3 `enum`, `Option.when`, `distinctBy`, `toIntOption`, or a `\u` escape in Scala source. One incompatibility came up during development: `given` is a Scala 3 keyword, so the field is named `givenTokens`.

FILES CREATED (line counts):
- Main code (all under /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/):
  - domain/MatchCandidates.scala (2180)
  - blocking/BlockingText.scala (260)
  - blocking/BlockingPolicy.scala (489)
  - blocking/CandidateFeatures.scala (429)
- Specs and helpers (under /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/):
  - blocking/BlockingPolicySpec.scala (387)
  - blocking/BlockingVectorsSpec.scala (231)
  - blocking/CandidateFeaturesSpec.scala (357)
  - blocking/SideBuilders.scala (95)
  - domain/CandidateSamples.scala (239)
  - domain/MatchCandidateSpec.scala (1275)
  - config/ConfigBlockingSpec.scala (156)
- New config fixtures (/home/namkhanh/ScholarChain/modules/core/src/test/resources/config/):
  - missing-context-keys-v1.example.conf (92)
  - bad-context-keys-v1.example.conf (92)
- Goldens and vectors (/home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/). There are 13 one-line goldens:
  - candidate-side-mention-dblp, candidate-side-mention-openalex, candidate-side-work-dblp, candidate-side-work-openalex
  - candidate-block, candidate-block-oversize, candidate-block-level
  - candidate-coverage, candidate-coverage-no-block
  - match-candidate, match-candidate-pointer
  - candidate-block-link, candidate-overflow
  - Each file is named `<name>.synthetic.golden.json`.
  - candidate-coverage-oversize-lines.synthetic.jsonl (2 lines)
  - candidate-id-vectors.synthetic.json (1045)
  - candidate-blocking-vectors.synthetic.json (26283)
- Generator: /home/namkhanh/ScholarChain/modules/core/tools/gen_candidate_goldens.py (1008)

FILES MODIFIED (git numstat, +/-). Every one is on the closed list:
- modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala 27/8
- modules/core/src/main/scala/scholarchain/config/ConfigFields.scala 11/1
- modules/core/src/main/scala/scholarchain/config/ConfigModel.scala 12/1
- modules/core/src/main/scala/scholarchain/config/ConfigProblem.scala 1/0
- modules/core/src/main/scala/scholarchain/domain/Ids.scala 25/0 (additive only)
- modules/core/src/main/scala/scholarchain/domain/StableIds.scala 101/0 (additive only)
- test/resources/config/README.md 9/1
- The six example configs, each 1/0: complete-v1, bad-types-v1, blank-values-v1, secret-looking-v1, missing-version, wrong-version. Each gets `blockingMaxContextKeysPerMention = 5`, a valid value.
- test/resources/domain/README.md 60/0 (additive)
- ConfigComponentSpec.scala 27/6
- ConfigDefaultsSpec.scala 3/0
- ConfigLoaderSpec.scala 7/1. Only 46 -> 47 at :48 and one new bounds row. `requiredPaths` (:17) is derived from `ConfigFields.all`, so it needed no edit.
- ConfigTestSupport.scala 1/0

No other tracked file changed. `scholarchain-defaults-v1.conf`, every existing golden and ID vector, DomainContracts, ExactIdentifierContracts and SourceAssertionContracts are unchanged.

COMMANDS RUN (all from the repo root; sbt only through the offline wrapper, one at a time; dev logs in modules/hadoop/target/4e/c1/logs/):
- `core/Test/compile core212/Test/compile`, run four times:
  - run 1: exit 1 (`given` keyword)
  - run 2: exit 0
  - run 3: exit 1 (`run` clashed with `AnyFunSuite.run` in a spec)
  - run 4: exit 0
- `core/testOnly <new and config specs>`: exit 1 (3 failures, fixed), then a second `testOnly` exit 0 (145 passed).
- Format:
  - `core/scalafmtCheckAll`: exit 1 (only my new MatchCandidateSpec and CandidateSamples were unformatted)
  - `core/Test/scalafmt core/scalafmtCheckAll`: exit 0
  - The git status set was unchanged by formatting.
- Dev run of `core/test core212/test`: exit 0, 1451 and 1451 tests.
- `python3 -I -B modules/core/tools/gen_candidate_goldens.py <scratch>/gen1`: exit 0. I copied the outputs into resources (new files only).
- A second run into a fresh `<scratch>/gen2`: exit 0. `cmp` shows all 16 output files byte-identical to resources. No `__pycache__` or `.pyc` exists under modules/core.
- One recursive delete of my own scratch directory was blocked by guard-dangerous. Nothing was deleted; I used a new scratch directory instead. [Orchestrator note: the original report quoted the command name here; it is paraphrased because the guard blocks that text in shell commands.]
- Gate:
  - `bash $G $D/hashes c1-core pre`: exit 0
  - the sbt command of the order: exit 0
  - `bash $G $D/hashes c1-core post`: exit 0
- `sha256sum -c docs/agent-runs/phase-04/phase-4e/base.pre.sha256 | grep -v ': OK$'`

TEST RESULTS (gate output modules/hadoop/target/4e/c1/c1-core.out.txt):
- core: "Tests: succeeded 1451, failed 0, canceled 0, ignored 0, pending 0 / All tests passed."
- core212: "Tests: succeeded 1451, failed 0, canceled 0, ignored 0, pending 0 / All tests passed."
- Recorded in the output of both variants:
  - "core JDK java.version=17.0.20.1 java.specification.version=17 unicode=13.0"
  - "generator python=3.12.3 unicodedata=15.0.0"
  - "unicode code points compared: 90"

VALIDATION RESULTS:
- Exit file modules/hadoop/target/4e/c1/c1-core.exit.txt: `exit=0`.
- Hash bracket:
  - pre: "pre c1-core paths=331 pin-differences=3"
  - post: "post c1-core paths=331 identical=yes sha256-of-snapshot=677ab12eabcb39af3552c74d0d3fbc8eabca2be7ba7eb4242e4fa001a0259dfb"
  - The three pin-4b1 lines (domain/README.md, HadoopTestWiringSpec.scala, SpikeScratchContainmentSpec.scala) are exactly the lines already in phase-4e/base.pin-4b1.txt. I did not touch tests/adversarial.
- `sha256sum -c` lines, all of them closed-list files:
  - modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala: FAILED
  - modules/core/src/main/scala/scholarchain/config/ConfigFields.scala: FAILED
  - modules/core/src/main/scala/scholarchain/config/ConfigModel.scala: FAILED
  - modules/core/src/main/scala/scholarchain/config/ConfigProblem.scala: FAILED
  - modules/core/src/main/scala/scholarchain/domain/Ids.scala: FAILED
  - modules/core/src/main/scala/scholarchain/domain/StableIds.scala: FAILED
  - modules/core/src/test/resources/config/README.md: FAILED
  - modules/core/src/test/resources/config/bad-types-v1.example.conf: FAILED
  - modules/core/src/test/resources/config/blank-values-v1.example.conf: FAILED
  - modules/core/src/test/resources/config/complete-v1.example.conf: FAILED
  - modules/core/src/test/resources/config/missing-version.example.conf: FAILED
  - modules/core/src/test/resources/config/secret-looking-v1.example.conf: FAILED
  - modules/core/src/test/resources/config/wrong-version.example.conf: FAILED
  - modules/core/src/test/resources/domain/README.md: FAILED
  - modules/core/src/test/scala/scholarchain/config/ConfigComponentSpec.scala: FAILED
  - modules/core/src/test/scala/scholarchain/config/ConfigDefaultsSpec.scala: FAILED
  - modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala: FAILED
  - modules/core/src/test/scala/scholarchain/config/ConfigTestSupport.scala: FAILED
  - sha256sum: WARNING: 18 computed checksums did NOT match
- Frozen policy hashes after my work: 3699513d…524ad blocking-key-v1.md and 6069a14b…200ca candidate-features-v1.md. Both are unchanged.
- I did not read tests/contracts/**. git status shows untracked test-engineer files there: tests/contracts/tools/candidate_expected.py, tests/contracts/tools/__pycache__/, and tests/contracts/src/test/resources/contracts/candidate-vectors.independent.json. They were present at both bracket points, and the bracket was identical.

GREP FOR HARD-CODED COUNTS (10 A12 step 7, over modules/core/src/test):
- `46`: only ConfigLoaderSpec:48 and ConfigComponentSpec:225 and :802. All are on the closed list and are now 47.
- `38`: no hits.
- `MatchingConfig(`: no hits.
- `HadoopConfig`, `Component.Hadoop` and `blockingMaxCandidatesPerMention`: only in ConfigComponentSpec, ConfigLoaderSpec, ConfigDefaultsSpec, ConfigTestSupport, the config README, the six example configs, and my two new fixtures and ConfigBlockingSpec.
- No further core spec needed a count change, so I have nothing extra for the step 4 reviewer to accept or reject.
- No module outside core references MatchingConfig, HadoopConfig or Component.Hadoop (I searched modules/** and tests/adversarial/**, not tests/contracts).

GENERATOR COMMAND AND OUTPUT: `python3 -I -B modules/core/tools/gen_candidate_goldens.py modules/core/src/test/resources/domain`. It uses mode "x" and never overwrites. I ran it into scratch directories, then compared against resources. Output:
```
python 3.12.3 unicodedata 15.0.0
goldens 13 id-vectors 71 sides 49 text 40 keys 281 outcomes 1124 roots 432 features 23 unicode-code-points 90
```
It then prints one `golden <name>` line for each of the 13 goldens.

STABLE ID FORMULAS (IdHash v1 framing; H = first 128 bits of SHA-256 as 32 hex):
- `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`, tag `scholarchain.candidate-block`. `level` is decimal text.
- `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion)`, tag `scholarchain.match-candidate`, with leftId < rightId under UnsignedUtf8.
- Block member digest: `sha256:` over `IdHash.preimage("scholarchain.candidate-block-members","v1",sorted distinct subject IDs)`.
- Candidate block digest: tag `scholarchain.match-candidate-blocks` over the sorted distinct block IDs. Both digests also have a streamed Builder, following the C5 pattern.
- `cbk1` and `mc1` are not reserved (R-8).
- The framing and worked preimages are documented in domain/README.md, for example `cbk1:bf8d2c994922e2891cd17dda02734376` and `mc1:af7a9e92008b6c30c74e919ce6d4f022`.

SCHEMA VERSIONS:
- Published: candidate-block-v1, candidate-coverage-v1, match-candidate-v1, candidate-block-link-v1, candidate-overflow-v1.
- Internal: candidate-side-v1.
- These are registered in the new `CandidateContracts` (`records` and `internal`).
- Labels: `BlockingPolicy.Version = blocking-key-v1` and `CandidateFeatures.Version = candidate-features-v1`, each with an exact allowlist.
- Config schema stays scholarchain-config-v1.

MAPPING OF THE DELIVERED API:
- 12 §4, 10 A1, 10 A2 → CandidateBlock:
  - `memberCount` ≥ 1; there is no keySize.
  - `oversize == memberCount > maxBlockSize`.
  - `BlockDisposition.of` gives SINGLETON, EXPANDED, OVERSIZE_REKEYED or OVERSIZE_UNEXPANDED, with `lastLevel`.
  - Inline form: members complete, strictly ascending, each bound by `subjectProblem`, and source counts equal.
  - Oversize form: empty lists and the `coverage-by-block:` pointer.
  - `rootBlockId` is present exactly at level ≥ 1 and is recomputed with `rootKeyText`.
  - `exactGroupId` is allowed only for RX, RW and WX.
  - Factories: `fromMembers` and `oversize` (streamed).
- 10 A3 → CandidateCoverage:
  - Membership lines carry blockId and a null keyCount.
  - No-block lines carry keyCount, validated by `noBlockProblem`.
  - The subject must be bound to a single SourceRef, and `policyVersion` must equal the blocking label.
- 10 A5 → CandidateFeatures:
  - `exactGroupIds` intersects the carried values, and the two sides must agree on the group.
  - `exactConflictIds` = C(L) ∪ C(R).
  - Neither list is bounded by maxInlineBlockIds (14 A-6).
- 10 A6 → FeatureStatus and the catalog:
  - FeatureStatus has 5 members; a value is present iff PRESENT.
  - `MatchCandidate.featureProblems` enforces the catalog in order, allowed statuses, and value kind (FLAG is 0 or 1).
- 12 §4, 19 P1/P2 → MatchCandidate:
  - Inline or pointer form, with `formProblems(c, maxInlineBlockIds)` as the validation parameter.
  - ID recomputed; PairOrder; P1 as exactly one DBLP and one OPENALEX side; provenance sources exactly {left, right}.
  - Factory: `fromSides`.
- CandidateBlockLink: factory `of`.
- CandidateOverflow: its Scaladoc states the 19 P2 meaning verbatim in substance.
- CandidateSide: factories `forWork` and `forMention`, plus the binding.
- 10 A12, 19 D4, 14 A-8 → config:
  - `ConfigFields.blockingMaxContextKeys` with the exact 12 §6 descriptions.
  - `ConfigBounds.MaxContextKeysPerMention = 10000`.
  - `MatchingConfig` gains the field last.
  - `BlockingBounds(maxBlockSize, maxCandidatesPerMention, maxContextKeysPerMention)`.
  - `Component.Hadoop` sections are exactly application, storage.rawBucket, storage.curatedBucket and the three `matching.blocking*` paths.
  - `HadoopConfig.blocking`, the Scaladoc row, the README rows, and the six example configs.
- Policy sections → code:
  - BK §2–5: `BlockingText` (`categoryCode`, `isLetter`/`isDigit` on `getType(int)`, `bt`, `tokens`, `nameTokens`, `name`, `title`, `yearText`, `canonicalDecomposition`).
  - BK §6–8: `BlockingPolicy.keys`.
  - BK §10: `components` and `rootKeyText`, with a split that keeps empty components.
  - BK §11: `evaluate` with `BlockingKeyBounds` (three explicit parameters, each ≥ 1, no default) and `KeyResult`.
  - BK §12: `BlockDisposition`.
  - BK §13: `citedKey` and `citesExactGroup`.
  - CF §1–4: `catalog`, `compute` and `FeatureKind`.
  - CF §2.7: `conflictContains`, for S, K and M, oversize included.
  - CF §6: `exactGroupIds` and `exactConflictIds`.
  - CF §7: `CandidateSide` and `binding`.
  - CF §8: vocabulary spec.
- Specs:
  - BK §9 edge table, §17 worked examples, outcome order, split cases, and the U+31350 pin.
  - CF §9 worked tables.
  - Unicode: every generator code point is checked on the JDK, and the harness-derived coverage set is verified.
  - Unicode 13.0 pin: U+08C7 and U+1FAD6 assigned, U+0870 and U+1FAD7 unassigned.
  - Records: golden byte equality, round trip, frozen field order, strict decoding of unknown, missing and repeated keys and wrong schemaVersion, and every rule named in order item 5.
  - The oversize digest is recomputed from the coverage lines.
  - D4: affected components (Application, EntityResolution, Hadoop) reject a v1 file without the field; unaffected ones (SparkAnalytics, Storage, Rag, Services) still load it. Both sets are tested explicitly, on new fixtures.

ASSUMPTIONS:
- Record shapes not spelled out in 12 are my choice as codec owner:
  - The side carries `authorNames`, the normalizedName for each position, rather than family and i1.
  - The link's provenance is the candidate's two sources.
- `CandidateFeatures.conflictContains` is an additive helper. It keeps the C(x) semantics in core rather than in hadoop.

RISKS (policy ambiguities, flagged for entity-resolution-engineer at step 3; none blocked the work):
1. W3 level 1 when FF or Y is absent. The BK §8 row names only "s1 absent". This input is unreachable, because routing needs a level-0 key. To keep the function total, I return an empty K (NO_FALLBACK_KEY).
2. `CandidateOverflow.withheldPairs` must equal `distinctCandidates`. I derive this from the P2 wording: one candidate per distinct partner, and all of them are withheld.
3. P1 is enforced as exactly {DBLP, OPENALEX}, not just "the source types differ".
4. Coverage validation encodes derived occurrence rules:
   - NO_FALLBACK_KEY only at (R1, 2) and (W3, 1).
   - keyCount ≥ 2 for CONTEXT_KEY_OVERFLOW and TOO_MANY_KEYS, since every bound is ≥ 1.
5. PC-11, distinct-token title counts, is implemented as written and is still pending human confirmation.
6. The generator is written by the same agent as the Scala code. It is a second derivation, not an independent one; test-engineer's script is the independent one.

CONTRACT BREAKS AND AFFECTED CONSUMERS:
- `MatchingConfig` gains a last field, which breaks positional construction and extraction.
- `HadoopConfig` gains `blocking`, which breaks its extractor arity.
- Under the same scholarchain-config-v1, a v1 file without `matching.blockingMaxContextKeysPerMention` is now rejected by Application, EntityResolution and Hadoop.
- Affected consumers: the core config specs (updated here), and test-engineer's paired 2b files (ConfigFixtures, ConfigComponentContractSpec, ConfigContractSpec, ConfigEnvironmentContractSpec). `contractTests` will fail until 2b lands.
- No hadoop or services source references these types.

MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
- Step 2b (test-engineer paired fixtures and independent vectors).
- Then the single full `sbt check`.
- Then step 3 entity-resolution-engineer consult review of this code against blocking-key-v1.md and candidate-features-v1.md, including risks 1–4 above.
- Then step 4 code-reviewer.
````


## Path corrections (added 2026-11-25)

Only path strings were corrected so that each points to the real repository path; no other word of this report was changed. Old string to real path:

- `main/.../config/ConfigComponents.scala` -> `modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala`
- `main/.../config/ConfigFields.scala` -> `modules/core/src/main/scala/scholarchain/config/ConfigFields.scala`
- `main/.../config/ConfigModel.scala` -> `modules/core/src/main/scala/scholarchain/config/ConfigModel.scala`
- `main/.../config/ConfigProblem.scala` -> `modules/core/src/main/scala/scholarchain/config/ConfigProblem.scala`
- `main/.../domain/Ids.scala` -> `modules/core/src/main/scala/scholarchain/domain/Ids.scala`
- `main/.../domain/StableIds.scala` -> `modules/core/src/main/scala/scholarchain/domain/StableIds.scala`
