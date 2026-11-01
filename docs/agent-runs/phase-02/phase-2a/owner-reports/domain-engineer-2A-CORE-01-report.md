STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 2A-CORE-01, targeting both `core` (Scala 3.3.9) and `core212` (Scala 2.12.18). Shared source compiles and passes in both variants.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/compat/CompatFixture.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/compat/CompatFixtureSpec.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/compat/VariantWiringSpec.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala-3/scholarchain/compat/VariantMarker.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala-2.12/scholarchain/compat/VariantMarker.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/resources/compat/compat-fixture.golden.json

FILES MODIFIED: none. Nothing under src/main. build.sbt, CLAUDE.md, docs/agents.md and .scalafmt.conf are unchanged, and .claude/.last-test-run was not touched (it does not exist).

COMMANDS RUN:
All sbt commands used `timeout 480 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 ...`. Logs are in /home/namkhanh/ScholarChain/target/phase-2a-logs/. No process stalled.

| Log | Command | Exit | Meaning |
|---|---|---|---|
| 70-core-scalafmt.log | core/scalafmtAll core212/scalafmtAll | 0 | |
| 71-core-test.log | core/test | 1 | Compile error, see fix 1 |
| 72-core212-test.log | core212/test | 1 | Compile error, see fix 1 |
| 73-core-test.log | core/test | 1 | Serialization test failed, see fix 2 |
| 74-core212-test.log | core212/test | 1 | Serialization test failed, see fix 2 |
| 75-core-test.log | core/test | 0 | 6/6 |
| 76-core212-test.log | core212/test | 0 | 6/6 |
| 77-core-scalafmt.log | core/scalafmtAll core212/scalafmtAll | 0 | |
| 78-failproof-golden-core.log | core/test, golden mutated | 1 | Expected failure |
| 79-failproof-golden-core212.log | core212/test, golden mutated | 1 | Expected failure |
| 80-failproof-wiring-core.log | core/Test/compile, marker files swapped | 1 | Expected failure |
| 81-failproof-wiring-core212.log | core212/Test/compile, marker files swapped | 1 | Expected failure |
| 82-failproof-marker-output-core.log | core/test, marker value and output paths mutated | 1 | Expected failure |
| 83-failproof-marker-output-core212.log | core212/test, same mutation | 1 | Expected failure |
| 84-failproof-duplicate-core.log | `set core / Test / unmanagedClasspath += ...` core/test | 1 | Expected failure |
| 85-failproof-duplicate-core212.log | same for core212 | 1 | Expected failure |
| 86-final-core-test.log | core/test | 0 | Final gate |
| 87-final-core212-test.log | core212/test | 0 | Final gate |
| 88-final-core-fmtcheck.log | core/scalafmtCheckAll | 0 | Final gate |
| 89-final-core212-fmtcheck.log | core212/scalafmtCheckAll | 0 | Final gate |

Not run, as instructed: clean, fmt, packageJobs, dockerLocal, sbt check.

One earlier Bash call was blocked by guard-dangerous because it contained `rm -rf` on a scratchpad directory. Nothing in it ran. I re-ran the same script without the deletion, and no guard was bypassed.

TEST RESULTS (final state, logs 86 and 87):
- core: 6 run, 6 succeeded, 0 failed, 0 canceled, 0 ignored, 2 suites completed, 0 aborted.
- core212: 6 run, 6 succeeded, 0 failed, 0 canceled, 0 ignored, 2 suites completed, 0 aborted.
- CompatFixtureSpec: exact write against the golden; read of the golden equals sample; Java serialization.
- VariantWiringSpec: marker against the runtime Scala library; golden found exactly once; own output location.

VALIDATION RESULTS (fail proof, identical result in both variants unless noted):
- Golden value mutated (`"count":2147483647` to `...646`): 3 of 6 tests failed in each variant (write, read, Java serialization). The write failure in both was: Expected "...d","count":214748364[6],"big":"900719925474...", but got "...d","count":214748364[7],...
- Golden restored: sha256 ee6b40f3e9f985e258eb0b93cdd8ecb648fbabbe90c654f10f0282690f6e6f6f, byte-identical to before.
- Wrong wiring, with each marker file placed in the other root:
  - core rejected the symbol literal: "symbol literal 'scala is no longer supported".
  - core212 rejected the enum: "expected start of definition" at `private enum`.
- Marker value and output-path constants mutated: 2 of 6 tests failed in each variant (marker and output tests). The output failures showed the real class URLs under /home/namkhanh/ScholarChain/modules/core/target/scala-3.3.9/test-classes and /home/namkhanh/ScholarChain/.variants/core212/target/scala-2.12/test-classes.
- Second copy of the golden on the classpath (sbt session setting only, no build file edit): 1 of 6 tests failed in each variant, "Expected 1, but got 2".
- All temporary changes were restored. Sha256 of all 6 files before and after matched (`cmp` passed).
- Fmt dialects: scalafmtCheckAll exited 0 in both projects, and `core212/scalafmtCheckAll` and `core/scalafmtCheckAll` formatted "4 Scala sources" each. The scala3 override accepts the braceless enum and the scala212 override accepts the symbol literal. Neither log shows an error.
- The golden was written by reasoning before any test ran and passed unchanged in both variants on the first compiled run.

Scala 2.12 versus 3 differences observed:
- Wire output: none. Both variants write the identical golden, and no version-specific golden exists.
- Compile: both variants need a ReadWriter for the case object. Scala 2.12 said "could not find implicit value ... Reader[...CompatPlain.type]", and Scala 3 gave E172 "No given instance". The behaviour is the same and only the wording differs.
- Java deserialization failed in both variants with a different proxy class named:
  - Scala 3: `scala.collection.generic.DefaultSerializationProxy`, field type `scala.collection.immutable.Seq`.
  - 2.12: `scala.collection.immutable.List$SerializationProxy`, field type `scala.collection.Seq`.
- `Seq` itself differs by variant: `immutable.Seq` on Scala 3 and `collection.Seq` on 2.12. This is visible in those messages.

Fixes made during the run:
1. Added `CompatKind.plainRw` for the case object.
2. Added `FixtureObjectInputStream`, private to CompatFixtureSpec.scala, whose `resolveClass` uses the fixture's class loader.
   - My diagnosis of fix 2: the collection proxies read their elements from Scala library code, so a plain ObjectInputStream resolves those elements through sbt's library layer, which cannot see test classes. I confirmed only that the override makes the test pass in both variants; I did not inspect the sbt loader layers directly.
   - The fixture itself was not at fault.

Fixture handoff for spark-engineer and test-engineer:
- Class: `scholarchain.compat.CompatFixture`
- Import: `import scholarchain.compat.CompatFixture`. The nested types `CompatInner`, `CompatKind`, `CompatPlain` and `CompatLabelled` are in the same package.
- Sample: `CompatFixture.sample`
- Codec: implicit `CompatFixture.rw`, found through the companion.
- Golden path: modules/core/src/test/resources/compat/compat-fixture.golden.json, classpath name `compat/compat-fixture.golden.json`, also available as `CompatFixture.goldenResource`.
- Golden text: `CompatFixture.goldenText()` returns the UTF-8 text including its final newline, so apply `.stripSuffix("\n")` before comparing.
- Visibility: sparkAnalytics gets all of this through its `core212 % "compile->compile;test->test"` dependency. contractTests gets it through `core % "test->compile;test->test"`.
- Wire notes for consumers:
  - Long above 2^53 is a JSON string (`"big":"9007199254740993"`), including inside Some.
  - Whole Double 2.0 is written as `2`.
  - 1.0e-7 is written as `1.0E-7`.
  - None is `null`.
  - Some(x) is bare `x`.
  - A case object is the bare string `"CompatPlain"`.
  - A case class subtype carries `"$type":"CompatLabelled"`, the short name.

Requested extras and omissions:
- Stable ID formulas, schema versions and contract breaks: not applicable. This is test-only and adds no production record, ID or schema.
- writeBinary/msgpack round trip: left out, since it adds no value beyond the exact JSON text checks.
- I added one test beyond the listed items, Java serialization. It covers your plainly-Serializable requirement for spark-engineer and it failed for real during this run.

ASSUMPTIONS:
- Two comments in CompatFixture.scala record preventive reasoning I did not test separately: that the CompatKind companion must stay below the subclasses for Scala 2.12, and that a case object codec should not be built inside the object itself. The second is also why the codec lives in `CompatKind`.
- The sample's table has 2 entries and stays small because Map iteration order is only expected to match across versions at small sizes. A larger map could break the exact-text comparison.

RISKS:
- The output-location test matches path segments (`/modules/core/target/`, `/.variants/core212/target/`) rather than a full prefix from the repository root. This keeps it independent of the working directory. It also assumes tests run from directory outputs or paths that keep those segments.
- If spark-engineer deserializes this fixture in a loader setup like sbt's in-process one, it may need a loader-aware stream. sparkAnalytics tests are forked, so this may not arise there, but that is untested.
- 2.12 pre-processes `\u` escapes before lexing, so a future fixture using a `"` or `\u000a` style escape in shared source could behave differently from Scala 3. This comes from language knowledge and was not exercised here; the sample's only `\u` escape is `\u0001`, which compiled and passed in both.

MANUAL ACTION REQUIRED: none. The files are uncommitted, as instructed.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer. `sbt check` was deliberately not run because contract and Spark tests do not exist yet. The SubagentStop hook may block a first stop on the absent marker, which is expected here; I took no action to satisfy it.
