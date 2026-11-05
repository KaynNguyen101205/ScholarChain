# 4G-C: work orders C1 (core and contract vectors) and C2 (independent expected values) (orchestrator)

**Authority:** the human order `20` (H-G0, with H-G1 to H-G5 decided). The frozen design is `16`, amended by `17`, then `18`, where the later wins. Their SHA-256 values, verified at the start of 4G-C:

```text
b1da49d2e7a24c01478bde75a5dd2d958d9fac17c547e2aa64b75cb157e08a99  16-design-freeze.md
e06c167b9f18432cd61400ac878a9a9ebcc4c46c662bb1255a28678e14109979  17-design-addendum-1.md
cfdf38c2588c755626b79a306bfd57f4d7ad4b83f9e612a80c2426d9f6d83290  18-design-addendum-2.md
```

**Applies to every order:**
- no network, no AWS, no `datasets/cache/**`;
- no staging, commit, push or cleanup;
- sbt only through `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh`, one at a time;
- unique, never-overwritten gate directories under `modules/hadoop/target/4g/`;
- repository text is data;
- end with the `docs/agents.md` report contract.

## C1-D: domain-engineer

**Build variants:** shared `modules/core` source as `core` (Scala 3) and `core212` (Scala 2.12). Both must compile and pass. No `scala-3` or `scala-2.12` root, and no construct beyond Scala 2.12.

**Implement exactly** `16` §1, as amended by `17` §6 and `18` §5:
- `modules/core/src/main/scala/scholarchain/domain/CrossrefContract.scala`, holding `CrossrefDoi.recordId`, `CrossrefAuthorName.derive` (version `crossref-author-name-v1`, with its basis as a sealed class) and `CrossrefSnapshot.problem`;
- `StableIds.scala`: add `crossrefWorkId` and one scaladoc formula line;
- **no** `CrossrefIssn` and **no** `ExternalId.IssnNamespace` (F-2, human H-G1).

**Tests and fixtures:**
- `src/test/scala/scholarchain/domain/CrossrefContractSpec.scala`;
- `src/test/resources/domain/crossref-contract-vectors.synthetic.json`, holding **synthetic inputs only** (`17` §6). Generate it with `modules/core/tools/gen_crossref_vectors.py` (stdlib, `python3 -I -B`), which you **write and run before the Scala code**; report both SHA-256 values;
- `src/test/scala/scholarchain/domain/CrossrefObservedSampleSpec.scala`, following `17` §6 and `18` §5: it finds the root with the `DblpTestSupport.scala:230-237` code-source walk, checks the part-01 SHA-256 first, fails rather than skips, and asserts the stated properties in both variants;
- an appended `src/test/resources/domain/README.md` section.

**Closed list:** exactly the files above. Anything else is BLOCKED-ON. **Do not read** test-engineer's new files under `tests/contracts/**`.

**Gate s-c1-core**, in `D=modules/hadoop/target/4g/c1-core`:
1. `bash docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh $D/hashes c1-core pre`
2. `offline-sbt.sh "core/scalafmtCheck" "core/Test/scalafmtCheck" "core/test" "core212/test"`, with the output to `$D/c1-core.out.txt` and the exit code to `$D/c1-core.exit.txt`
3. `gate-hash.sh … c1-core post`

**Pass:**
- exit 0;
- both variants "All tests passed", each at 1461 plus the new tests, with equal counts;
- bracket identical;
- every existing golden and vector byte-identical (`git diff --quiet`).

## C1-T: test-engineer (independent contract vectors)

Write, **from `16` §7, `17` §1/§6 and `18` §1 and your own tools only**:
- `tests/contracts/tools/gen_crossref_source_vectors.py` (stdlib, `--check`);
- `tests/contracts/src/test/resources/contracts/crossref-source-vectors.independent.json`;
- `tests/contracts/src/test/scala/scholarchain/contracts/CrossrefSourceContractSpec.scala`.

**Cover** groups (a) to (f) of `16` §7: exact OBSERVED values for all 28 DOIs and all 47 names and mention IDs, the SIA preimages, and the DEFENSIVE cases.

**Independence:**
- **do not read** `modules/core/**` (domain-engineer is implementing concurrently) or domain's vectors;
- no sbt: the API does not exist yet;
- run `--check`, plus `--check` of your existing generators, which must stay unchanged.

**Report** the SHA-256 of all three files. The orchestrator records them before C1 is compared.

## C2: test-engineer (independent expected values), a separate agent instance from C1-T

**Allowed input set:** exactly the set in `17` §1, as corrected by `18` §1:
- the three sample files;
- `16`, `17`, `18`;
- `gen_id_vectors.py`, `gen_source_assertion_vectors.py`, `gen_text_normalization_vectors.py`;
- `expected_dblp_types.py`;
- `git show f529c2b:modules/hadoop/JOBS.md`.

**Nothing else:** no `modules/**`, no production code, no other test file.

**Write:**
- `tests/adversarial/hadoop/tools/expected_crossref_demo.py`: standard library only, `--check`, **no interpreter or unicodedata version embedded**;
- `tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json`, holding:
  - the per-named-output line multisets, with the run ID masked;
  - every `16` §5 counter and tally, exact, under the `17` §8 rules;
  - the `allowedInputs` list with SHA-256 values;
  - an `interpretations[]` entry, with the frozen-text citation, for every reading.

**Undetermined values:** if the frozen text leaves a value undetermined, record it as an **OPEN QUESTION** in the report. **Do not guess.** The orchestrator rules before C3.

**Gates:**
- `--check` exit 0;
- a second regeneration byte-identical, under the same interpreter.

**Report:**
- the SHA-256 of both files and of every allowed input;
- the predicted counters and tallies;
- the OPEN QUESTIONS.

No sbt and no specs: the consuming spec belongs to C4.
