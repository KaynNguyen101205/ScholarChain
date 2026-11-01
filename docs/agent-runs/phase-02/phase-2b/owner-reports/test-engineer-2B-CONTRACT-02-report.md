STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 2B-CONTRACT-02

All three parts are done. The contract suite went from 52 tests to 18, all passing, and the fail proof worked. `sbt check` was not run, as instructed.

FILES CREATED (all empty):
- /home/namkhanh/ScholarChain/tests/integration/.gitkeep
- /home/namkhanh/ScholarChain/tests/end-to-end/.gitkeep
- /home/namkhanh/ScholarChain/tests/adversarial/.gitkeep

FILES MODIFIED:
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/WireContractSpec.scala
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/compat-wire-contract.json: mutated and restored for the fail proof, net unchanged (sha256 below)

FILES DELETED:
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/AwsFreeContractSpec.scala
  - It was untracked, so git cannot recover it. Pre-edit copies of it and of WireContractSpec.scala are in /tmp/claude-1000/-home-namkhanh-ScholarChain/958677bc-f6fe-4821-8395-1f917faf1d32/scratchpad/
  - Its name still appears in archived evidence under docs/agent-runs/phase-02/ (logs, the 2A owner report, a manifest snapshot). No source or build file references it. Those records are historical and I did not touch them.

COUNTS PER SPEC:
| Spec | Before | After |
|---|---|---|
| WireContractSpec | 42 | 18 |
| AwsFreeContractSpec | 10 | 0 (deleted) |
| Total for contractTests | 52 | 18 |

The 18 tests break down as:
- 5 agreement tests: resource separation, golden semantic, golden exact, encoder exact, read
- 9 named encoding rules
- 1 control
- 3 rejection tests

COMMANDS RUN (all with `timeout 480 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`; logs in /home/namkhanh/ScholarChain/target/phase-2b-logs/):
| Command | Exit | Log | Result |
|---|---|---|---|
| contractTests/scalafmtAll | 0 | c01-scalafmtAll.log | reformatted the spec |
| contractTests/test | 0 | c02-test.log | 18 run, 18 passed |
| contractTests/test, contract mutated | 1 (expected) | c03-failproof-mutated.log | 13 passed, 5 failed |
| contractTests/test, restored | 0 | c04-test-restored.log | 18 run, 18 passed |
| contractTests/scalafmtCheckAll | 0 | c05-scalafmtCheckAll.log | success |

No log stalled. I also ran non-build commands: `sha256sum`, `git check-ignore`, `git status`, `grep`, `find`, `ls`, `cp` to the scratchpad, and `rm` of AwsFreeContractSpec.scala.

TEST RESULTS: 18 passed, 0 failed, 0 canceled, 0 ignored, 0 pending. No failure is open, so no owner is named.

FAIL PROOF:
- Mutation, made once with the Edit tool: in compat-wire-contract.json, `"big":"9007199254740993"` became the bare number `"big":9007199254740993`.
- sha256 before: ee6b40f3e9f985e258eb0b93cdd8ecb648fbabbe90c654f10f0282690f6e6f6f
- sha256 while mutated: ca29b84b89695a5ce2fc91769969c4afde5b41bc4f53bd7bbebcf46334ec772a
- sha256 after restore: ee6b40f3e9f985e258eb0b93cdd8ecb648fbabbe90c654f10f0282690f6e6f6f, which equals before and equals core's golden.
- The 5 tests that failed:
  - golden semantic equality
  - golden exact equality
  - encoder exact text
  - encoding rule "a Long above 2^53 is a JSON string"
  - the rewrite control
- The rule failure names the rule and the side that moved: `Expected List(), but got List("contract copy lacks "big":"9007199254740993"")`
- `reading the contract copy gives the sample` still passed under this mutation, because uPickle also reads a Long from a bare number. The rule and exact-text tests are what catch this drift.
- The control failed because a ujson rewrite loses Long precision on a bare number, which is what the control is there to detect.

COVERAGE REMOVED OR MERGED

A. AWS-free scope: the whole of AwsFreeContractSpec is gone.
- Removed: the forbidden-class list, marker scan, planted-name controls, classpath walking and all six positive controls. Those controls only tested the scanner itself, so nothing of distinct value was left.
- No substitute was added.
- Absence of an AWS dependency is a property of how the suite runs. These tests use only local classpath resources and in-process uPickle. They need no AWS account or credentials and open no network connection.
- It is now no longer asserted by any test.

B. WireContractSpec, lost nothing distinct:
- "one line with one final newline" is merged into the encoder test, which now asserts `contractFile == write(sample) + "\n"`. The encoder's output has no raw newline, so this covers both old tests.
- The two read tests are merged into one that reads the unedited file, final newline included.
- 20 per-form pins became 9 table-driven tests, one per rule. Each checks both the contract copy and live output, so a failure still names the rule and the side.
- Pins are now raw text fragments. The removed ujson parsed assertions were implied by those fragments plus the exact-text and read tests.
- The `> 2^53` premise check is gone, because the pinned literal fixes that value.
- Removed the field declaration order pin. It read as policy, and this fixture's order stays pinned by the exact-text tests.
- The rule "$type first" was reworded to "carries a $type tag". The fragment still pins this fixture's text, including the key order.
- 12 per-field missing-key cases became 3: top-level `text`, nested `kinds`, tagged subtype `label`.
- Added one control: an unedited ujson rewrite still reads as the sample. Rejection is now proved by `intercept[Exception]`, so this keeps the rewrite itself from being the cause.

B. WireContractSpec, deliberately given up:
- The 3 unknown-field tolerance tests are removed entirely. uPickle's current ignore behaviour is now unpinned, and Phase 3 is free to decide it.
- Missing-key rejection for Option fields (`present`, `absent`, `limit`) is removed, along with the comment that Option fields are required. The 3 kept cases use non-Option fields only, so the Option question stays open.
- Exact exception class, message text and jsonPath are not pinned. I chose to prove rejection only, because the exact text has no distinct contract value. The trade-off is that a test would still pass if the decoder rejected for a different reason. The control limits that risk but does not remove it.

Kept as ordered: golden equals contract (semantic and exact), read gives sample, write equals contract, and the rules for large Long, whole Double, None, Some, case object and $type tag. Also kept: the Int, Map and escape rules, plus the resource-separation test, which stops the comparison from reading one file against itself.

VALIDATION RESULTS:
- `contractTests/scalafmtCheckAll` exit 0.
- Under tests/, the only authored files are the spec, the contract JSON and the three .gitkeep files.
- `git check-ignore` confirms none of the placeholders is ignored.

ASSUMPTIONS:
- Deleting the spec with `rm` under tests/** is within this work order, which authorized the deletion. No hook blocked it.
- Mutating the contract with Edit stayed under tests/**.

RISKS:
- The resource-separation test matches `/tests/contracts/` and `/modules/core/` in resource URLs, so it depends on where the build places those resources.
- Nothing fails automatically if a future contract test starts needing AWS. That now relies on review and on how the suite runs.

MANUAL ACTION REQUIRED: None for this work order. The orchestrator still has to run `check`.

BLOCKED-ON OWNER: None
BLOCKED-ON EVIDENCE: None

OBSERVATION: `git status` now shows new untracked top-level directories that were not in the starting snapshot: datasets/, experiments/, infra/, load-tests/, prompts/, reports/, scripts/. They hold .gitkeep files dated 22:49, before my first write. I did not create or touch them.

STOP HOOK: The SubagentStop hook may block my first stop on a stale marker. I am not acting on it and did not touch the marker.

NEXT GATE: Orchestrator runs `check`, then `code-reviewer`.
