# domain-engineer report, work order 4B1-DOMAIN-1 (stored by the orchestrator, as delivered)

STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4B1-DOMAIN-1, versioned text and lexical DOI normalization. Base: main at fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d (HEAD unchanged). Build variants: core (Scala 3.3.9) and core212 (Scala 2.12.18), one shared source set, no version-specific root.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/TextNormalization.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/TextNormalizationSpec.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/text-normalization-v1.synthetic.golden.json

FILES MODIFIED:
- /home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/README.md (5 added lines). The file's rule for `*.synthetic.golden.json` describes codec output, and this golden is not codec output, so the note was needed.

Nothing was staged or committed. `git diff --check` exited 0 on the tracked change.

PUBLIC NAMES ADDED (package scholarchain.domain). The spec freezes the public surface of `TextNormalization` to the five members below.
- `object TextNormalization`
  - `Version: String` = "text-normalization-v1"
  - `isWhitespace(codePoint: Int): Boolean`
  - `canonical(raw: String): Either[Vector[ValidationError], String]`
  - `folded(raw: String): Either[Vector[ValidationError], String]`
  - `lexicalDoi(raw: String): Either[Vector[ValidationError], LexicalDoi]`
- `sealed abstract case class LexicalDoi(original: String, normalized: String, wrapper: Option[DoiWrapper], hasDoiShape: Boolean)`. Only `lexicalDoi` constructs it, following the existing `sealed abstract case class` convention.
- `sealed abstract class DoiWrapper(val prefix: String)`
- `object DoiWrapper`: `HttpsDoiOrg`, `HttpDoiOrg`, `HttpsDxDoiOrg`, `HttpDxDoiOrg`, `DoiScheme`, `values: Vector[DoiWrapper]`

Test-only public name: `object TextNormalizationLocaleProbe`, defined in the spec file.

Names the order left open: `Version`, `isWhitespace`, `lexicalDoi`, `LexicalDoi`, `DoiWrapper`. Failure path is "$" for all Lefts. Messages reuse the `Errors` vocabulary. One new message: "has no value after the wrapper".

STABLE FORMULAS AND VERSIONS:
- Version label: text-normalization-v1. Any behavior change needs a new label.
- whitespace: exactly U+0009..U+000D, U+0020, U+0085, U+00A0, U+1680, U+2000..U+200A, U+2028, U+2029, U+202F, U+205F, U+3000 (25 code points, literals, exhaustive test over all of Unicode).
- canonical(raw) = null or unpaired surrogate: Left; NFC; trim and collapse each internal run to one U+0020; `Text.isBlank` on the result: Left.
- folded(raw) = canonical(raw), then toLowerCase(Locale.ROOT), then NFC.
- lexicalDoi(raw) = null or surrogate: Left; NFC; trim; not `Text.isToken`: Left; remove at most one wrapper (hand-written ASCII case comparison); toLowerCase(Locale.ROOT), then NFC; empty: Left.
- hasDoiShape = normalized starts with "10.", the first "/" at or after index 3 is above index 3, and it is not the last character.
- No stable ID formula or record schema version was added or changed.

CONTRACT BREAK: None. This is purely additive. `Text`, `Limits`, `Errors` and every existing record are unchanged. Affected consumers: none today, because nothing calls this API yet. contractTests still passed unchanged.

COMMANDS RUN (all from the repository root through the offline wrapper, on Java 17):
- ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh core/scalafmt core/Test/scalafmt plus the two testOnly commands (dev run, 197 of 197 in the core212 output I viewed; the core output was cut off by `tail`). The spec gained tests afterwards.
- Eight single-rule mutation runs of `core/testOnly scholarchain.domain.TextNormalizationSpec` (dev runs, details under VALIDATION RESULTS).
- ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh core/Test/scalafmt (twice), exit 0.
- Gate 1: "core/testOnly scholarchain.domain.TextNormalizationSpec" "core212/testOnly scholarchain.domain.TextNormalizationSpec". First pass was 200 of 200 in both with exit 0, but core212 emitted one existential-type feature warning from the spec. I fixed it with `Try[Class[_]]`, which justified the rerun below.
- Gate 1 rerun on the final source: exit 0, no warnings.
- Gate 2: check, exit 0.
- Two inline `python3 -I -` programs from stdin wrote the golden file; a third inline `python3 -I -` program edited the spec.
- `git rev-parse HEAD`, `git status --short`, `git diff --stat`, `git diff --check`, `wc -l`, `grep`.

TEST RESULTS:
- Gate 1, core: Total number of tests run: 200. Tests: succeeded 200, failed 0, canceled 0, ignored 0, pending 0.
- Gate 1, core212: Total number of tests run: 200. Tests: succeeded 200, failed 0, canceled 0, ignored 0, pending 0.
- Gate 2, markTestRun totals (all Passed):
  - contractTests 456
  - core 1052
  - core212 1052
  - entityResolution 0
  - hadoop 3
  - rag 0
  - services 0
  - sparkAnalytics 5
  - storage 0
- checkScalaBoundary: 9 projects, 27 classpaths, clean. sparkAnalytics compiled and passed against core212.

VALIDATION RESULTS:
- Mutation: all eight mutants were killed, on core only, and the source was restored afterwards.
  - default-locale lower-casing: killed by the Turkish child-JVM test
  - no NFC after lower-casing: 6 failures
  - regionMatches wrapper match: 4 failures
  - JDK whitespace tables: 8 failures
  - no NFC before trim in lexicalDoi: 1 failure
  - blank judged by emptiness: 4 failures
  - original keeps the trimmed value: 7 failures
  - shape allows an empty registrant: 3 failures
- Scan of the main file: the only lower-casing call is `toLowerCase(Locale.ROOT)`. It has no toUpperCase, format, getDefault, trim, System, clock, random or getenv use.
- Golden file: 48 canonical, 28 folded and 74 lexicalDoi cases. It has a `synthetic` field and is ASCII only, with \u escapes.
- Default locale: `Locale.setDefault` is process-wide and `core` runs suites in parallel in one JVM, so the test never calls it. It runs every golden input in a child JVM started with -Duser.language=tr -Duser.country=TR. It asserts the child's default is tr-TR, asserts a control line showing "I" lowers to U+0131 there, and compares all results with this JVM's. No temp probe file was left behind.
- Exhaustive idempotence of folded passed for every Unicode scalar value alone, and for every cased letter up to U+1FFFF followed by each mark in U+0300..U+036F.

ASSUMPTIONS:
- The golden outputs came from an independent inline Python program (unicodedata NFC plus str.lower), not from the Scala code. I reviewed its printed cases by hand before running Scala. The program is not stored in the repository, and the README note says a separate program computed the outputs but does not say where it is. Inputs were chosen so that Python's Unicode tables and JDK 17's agree, and the Scala run confirmed that for those cases.
- Writing the generator to the session scratchpad was blocked by guard-dangerous ("this path is outside the project root"). I did not work around that destination. I ran the program from stdin instead, and it wrote only the owned golden path.

RISKS:
- A `lexicalDoi` value at the token limit can lengthen past it: 512 of U+0130 gives a normalized length of 1024. The order applies the token rule only before lower-casing, so this stays a Right, and a test freezes that behavior. `WorkRecord.doi` uses `e.optToken`, so storing such a value would fail at record validation. A producer must handle that Left.
- `normalized` can contain token-legal format characters such as U+200B, U+00AD or a leading U+FEFF, as ordered. A leading U+FEFF also blocks wrapper recognition, so that value returns hasDoiShape false.
- NFC and lower-casing come from the running JDK's Unicode tables. Only the whitespace set is literal. Code points the JDK does not know would pass through unmapped, so a runtime JDK with a different Unicode version could lower-case newly assigned code points differently. The scaladoc states this.
- The rule-5 public-surface test is reflective and uses non-synthetic public methods without `$`. It passed in both variants, and a compiler change in name mangling could affect it.

MANUAL ACTION REQUIRED: None.
BLOCKED-ON OWNER: None.
BLOCKED-ON EVIDENCE: None. No artifact was missing. No Stop hook block was observed during this run.
NEXT GATE: Step 3 (build-engineer) and the later steps, then independent tests by test-engineer against the stated rules, then code-reviewer. This report does not claim Phase 4 completion.
