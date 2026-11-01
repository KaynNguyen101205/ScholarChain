STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 2A-CONTRACT-01. Target: `contractTests`, Scala 3.3.9, depending on `core` with test->compile;test->test. No core212 or Scala 2.12 artifact is used.

FILES CREATED:
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/compat-wire-contract.json (byte copy of core's golden, sha256 ee6b40f3e9f985e258eb0b93cdd8ecb648fbabbe90c654f10f0282690f6e6f6f)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/WireContractSpec.scala
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/AwsFreeContractSpec.scala

FILES MODIFIED: None outside the three above. `git status` shows `tests/` as the only new entry, and all of it is untracked. `.claude/.last-test-run` does not exist and I did not touch it.

COMMANDS RUN (each `timeout 480 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 <args>`, logs in /home/namkhanh/ScholarChain/target/phase-2a-logs/):
| Args | Exit | Result | Log |
|---|---|---|---|
| contractTests/scalafmtAll contractTests/test | 1 | 40 pass, 12 fail. My error: I guessed `AbortException` for the rejection type | 95-contract-first-test.log |
| contractTests/test | 1 | 40 pass, 12 fail. Deliberate temporary probe to print the exception shape, since removed | 96-contract-exception-probe.log |
| contractTests/scalafmtAll contractTests/test | 0 | 52 pass, 0 fail | 97-contract-test.log |
| contractTests/test (contract mutated) | 1 | 43 pass, 9 fail, as intended | 98-contract-failproof.log |
| contractTests/test (restored, final) | 0 | 52 pass, 0 fail | 99-contract-final-test.log |
| contractTests/scalafmtCheckAll | 0 | Clean | 100-contract-fmtcheck.log |

No process stalled. I ran no `clean`, root `fmt`, `packageJobs`, `dockerLocal`, or `check`. The role procedure lists `sbt check`, but this work order forbids it, so `sbt check` was NOT run.

TEST RESULTS (final run):
- 52 run, 52 passed, 0 failed, 0 canceled, 0 ignored, 0 pending. 2 suites completed, 0 aborted.
- WireContractSpec: 42 tests. AwsFreeContractSpec: 10 tests (6 positive controls, 1 inspectability check, 3 AWS-free assertions).
- No failure is open, so there is no failure to assign to an owner.

VALIDATION RESULTS:

Part 1, golden equals contract: semantic and exact-text equality both pass. The contract is also pinned as one line with one final newline. Added beyond the order: each of the two resources resolves exactly once and from a different tree, and `write(sample)` equals the contract text.

Part 2, field pins: every pin you listed matched the actual golden, and none differed.
- Each pin parses with ujson and runs on both the stored contract copy and live `write(sample)` output, so a uPickle upgrade fails it even when the stored files stay the same.
- `2` cannot be told from `2.0` after parsing, so the Double pin also checks raw text: `"ratios":[0.1,2,1.0E-7]`.
- Extra pins added:
  - field declaration order
  - Int.MaxValue as a bare number
  - the `1.0E-7` form
  - a String-keyed Map as an object
  - control characters escaped, other Unicode left literal
  - `$type` as the first key

Part 3, uPickle behavior (observed on uPickle 4.4.1, Scala 3 codec):
- Unknown field: TOLERATED and dropped at the top level, in a nested case class, and in a tagged subtype. The result equals `sample`.
- Missing field: REJECTED in all 12 cases. `read` throws `upickle.core.TraceVisitor$TraceException`, not a bare `AbortException`.
  - Its `jsonPath` is pinned: `$`, `$['inner']`, or `$['inner']['kinds'][1]`.
  - Its cause is `upickle.core.AbortException`, with the message `missing keys in dictionary: <field> at index N`.
- `Option` fields are also required. Dropping `present`, `absent`, or `inner.limit` is rejected, because no default values are declared.

Part 4, AWS-free:
- In sbt's non-forked run the walk saw 33 classpath entries, 31 of them on disk. I did not identify the other 2 absent entries. They hold nothing, so no class can load from them.
- All entries use `file:` URLs, and that is asserted.
- No entry under `software/amazon/awssdk/` or `com/amazonaws/` exists, and none of 8 known SDK classes loads.
- No project directory file names an AWS credential source or endpoint, across 12 markers.
- Reads no environment variable and makes no network call.

Positive controls:
- The walk finds `ujson/Value.class` in a jar.
- The walk finds `CompatFixture.class` in a directory.
- `ujson.Value` and `upickle.default` load through the same probe.
- The file scan finds a known marker.

Two more controls plant every forbidden class name and every marker in a temp directory (deleted afterwards, confirmed none left in /tmp) and require each to be caught. This guards against a typo in a forbidden name, which the ujson control cannot detect.

Fail proof:
- Mutation: changed `"big":"9007199254740993"` to `...994` in the contract copy. sha256 before was ee6b40f3..., mutated was 52c27d8a....
- Result: exit 1, 9 failed, 43 passed. Failed tests:
  - semantic equality
  - exact text
  - encoder equals contract
  - the contract-copy Long pin
  - both read-to-sample tests
  - the 3 unknown-field tests
- Restored: final sha256 is ee6b40f3e9f985e258eb0b93cdd8ecb648fbabbe90c654f10f0282690f6e6f6f, equal to before and to core's golden. Rerun: exit 0, 52 of 52.
- Scope: the mutation went to the contract copy only. I did not mutate core's golden or run a real uPickle version change.
- The optional AWS-name fail proof was skipped. An absent name on the list proves nothing, and the planted-name control covers what it would have shown.

ASSUMPTIONS:
- "No AWS credential or endpoint is needed" is met by the absent SDK plus the static marker scan, because a runtime test of that claim would need network or environment access, both of which the order rules out.
- The contract was created as a byte copy, so that is what makes it independent of the golden. Later edits are the case it catches.

RISKS:
1. Phase 3 design input for `domain-engineer`, not a defect and not blocking: because `Option` fields without defaults are required on read, adding an optional field to a future record breaks reading old data unless it declares a default. Unknown fields being tolerated also means a misspelled field name is silently dropped when that field has a default.
2. These pins cover the Scala 3 codec only. The 2.12 side is held only by core212's own tests and the shared golden, per this order's scope.
3. The AWS check does not observe runtime behavior:
   - A raw HTTP call would pass it.
   - Jars are checked by entry prefix only, so a relocated (shaded) SDK or an entry under `META-INF/versions/` would be missed.
   - The marker scan covers classpath directories only, and skips the two AwsFreeContract* class groups because they must name the markers.
4. The Long-as-string boundary at exactly 2^53, a read of a bare-number Long, and an unknown `$type` tag are not pinned. No golden value exercises them.
5. If sbt ever exports jars, the resource-location test fails loudly, because it matches `/tests/contracts/` and `/modules/core/` in the resource URLs. That failure would be path-related, not a wire change.
6. The rejection pins depend on uPickle's exact message text and `TraceException` type. A uPickle upgrade may fail them with no real behavior change. That is deliberate, and the update would be a decision for `test-engineer`.

MANUAL ACTION REQUIRED: None. The SubagentStop hook may block my first stop on the absent `.claude/.last-test-run` marker, which you said to expect. I took no action on it.
BLOCKED-ON OWNER: None.
BLOCKED-ON EVIDENCE: None. Nothing here requires a change to `modules/core`.
NEXT GATE: `code-reviewer` review of the tests, then the orchestrator's `sbt check`, which covers this project through `requiredTestProjects`.
