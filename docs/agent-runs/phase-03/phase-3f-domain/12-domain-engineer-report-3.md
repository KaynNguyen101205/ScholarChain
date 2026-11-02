# domain-engineer report (Phase 3F, order 3F-DOMAIN-3, repair of test-engineer findings F1-F4): COMPLETE

Archived by the orchestrator, condensed from the subagent hand-back (model output, not a human acceptance record; model unknown). The final gate in `11-final-sbt-check.out.txt` ran AFTER this repair on the snapshot recorded in `10-final-snapshot-pre-check.sha256`.

```text
Targets: BOTH core (Scala 3.3.9) and core212 (Scala 2.12.18), shared roots only. Files untracked in git, so no git diff exists; the summary below is the agent's.
FILES CREATED: modules/core/src/test/scala/scholarchain/domain/TotalityRepairSpec.scala (13 tests)
FILES MODIFIED (modules/core/src/main/scala/scholarchain/domain/): Utf8Order.scala (F1, F3, F4), StableIds.scala (F2 + 2 extra holes), Orcid.scala, Ids.scala (extra holes), IdHash.scala (doc comment only)
F1: PairOrder.canonicalize returns Left("pair endpoints must not be null") for a null endpoint; never throws.
F2: StableIds.graphEdgeId runs the ID-grammar check on each endpoint first; the undirected order check only on endpoints that passed; null/surrogate endpoints give a Left with the fromId/toId grammar error.
F3: PairOrder.problem is total (same message as canonicalize for null/not-well-formed text); isCanonical == problem(a,b).isEmpty. Raw primitives (UnsignedUtf8.compare, IdHash.field, Utf8.encode) keep their exception contract, documented; no Either-returning public path reaches them with hostile input.
F4: canonicalizeIds[A <: StableIdValue](x: A, y: A)(implicit pairable: PairableId[A]); PairableId is a sealed invariant trait with one implicit per ID class (14), so two different ID classes cannot be paired; same behavior under 2.12 and 3.3. Null ID gives a Left.
EXTRA HOLES FIXED (each tested): workId(source, null) returned Right("dblp:null") (now Left at sourceRecordId); researcherIdFromOrcid(null) gave a misleading ORCID error (now Left "bareOrcid must not be null"); Orcid.problem(null) threw NPE (now Some); IdGrammar.split(null) threw NPE (now None).
NOT CHANGED (left for human): functions returning neither Either nor Option (Orcid.checkCharacter, IdGrammar.isLowerHex, StableIds.answerHash) can NPE on null; null typed arguments (SourceType, WorkId, RunId, EdgeClass) to StableIds still NPE; the integer `-0` observation untouched.
No wire format, ID formula, golden file or schema version changed.
RESULTS (agent-observed): core/test 766 passed; core212/test 766 passed; contractTests/test 392 passed (the 4 FINDING tests now pass); scalafmtCheck passed for core, core/Test, core212, core212/Test. sbt check not run by the agent.
SHA256: Utf8Order.scala 82cfbd31...2ea3, StableIds.scala 157b2e09...9ed1, Orcid.scala 1bb01fd6...c1ca, Ids.scala 65ccf1b8...2f53, IdHash.scala ed6843d7...5b0f, TotalityRepairSpec.scala 8592b6c4...0d84 (full values agree with 10-final-snapshot-pre-check.sha256 as recorded by the orchestrator after the repair).
RISKS: new public type PairableId and a second implicit parameter list (callers passing canonicalizeIds as a function value or pinning A to the supertype would break; none found); typed-null arguments unguarded; no mutation testing of the new tests.
```
