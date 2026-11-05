# 4G-C1: domain-engineer report (summary), the full check, and the C1 review order (orchestrator)

## C1-D (domain-engineer)

**Order:** `21` §C1-D. **Status:** COMPLETE.

**Files:**

| File | Status | SHA-256 |
|---|---|---|
| `CrossrefContract.scala` | new | `9e34040c…f89f` |
| `CrossrefContractSpec.scala` (18 tests) | new | `d9eba08b…0442` |
| `CrossrefObservedSampleSpec.scala` (7 tests) | new | `a927affa…ea52` |
| `crossref-contract-vectors.synthetic.json` (synthetic inputs only) | new | `f7102b3f…d366` |
| `modules/core/tools/gen_crossref_vectors.py` | new | `12282bfd…8459` |
| `StableIds.scala`: `crossrefWorkId` and one formula line | modified | `115afde8…6d` |
| `domain/README.md`: an appended section | modified | `f323f2aa…b76` |

**No `CrossrefIssn`** (H-G1). No schema version changed, and there is no contract break. The generator and vector hashes were recorded by the agent before any Scala file existed.

**API as implemented:**
- `CrossrefDoi.recordId(raw): Either[Vector[ValidationError], String]`;
- `StableIds.crossrefWorkId(raw): Either[…, WorkId]`;
- `CrossrefAuthorName` is a named result (`rawName`, `normalizedName`, `basis`, `nameIgnored`), not a Tuple4. `derive` takes a backticked `` `given` ``, a hard keyword in Scala 3. The basis is a sealed class with case objects, and `Version` is `crossref-author-name-v1`;
- `CrossrefSnapshot.problem` is shape-only, consistent with `23`.

**Development runs:** dev-1 failed (exit 1) because of the `given` keyword, and was fixed. dev-2 passed but had Scala 2.12 outer-reference warnings, which were fixed. dev-3 was clean. All three directories are kept.

**Gate `c1-core`** (`gates/c1-core/`):
- exit 0;
- core: 1,486 succeeded, "All tests passed." core212: 1,486, "All tests passed." That is 1,461 plus 25 in each, so the counts are equal;
- bracket identical, `c273c922…48e5`;
- every existing golden byte-identical.

## C1 full check (`gates/c1-check/`, orchestrator)

| Check | Result |
|---|---|
| `offline-sbt.sh check` | **exit 0**, 0 `*** FAILED` |
| markTestRun | contractTests **733** (709 + 24), core **1,486**, core212 **1,486**, hadoop 1,243, sparkAnalytics 5, and 0 for each of the other four projects. All Passed |
| Hash bracket | identical, `c273c922…48e5` |

**C1-T against core:** `CrossrefSourceContractSpec`, the 24 independent tests written before any comparison (`23`), **all pass**:
- (a) the 28 OBSERVED DOIs unchanged, plus every DEFENSIVE vector;
- (b) the work IDs, and the DEFENSIVE collisions;
- (c) 41 GIVEN_FAMILY and 6 FAMILY_ONLY, the non-ASCII names, and the DEFENSIVE name cases;
- (d) the 47 OBSERVED mention IDs, with position = index and L26 included;
- (e) the 30 OBSERVED `sia1` IDs, including through `SourceIdentifierAssertion.derive` with source CROSSREF, and the batch-ID contrast;
- (f) the snapshot predicate.

The recorded C1-T and C2 hashes were re-verified (`sha256sum -c`, all OK).

## Order 4G-C1-REVIEW (code-reviewer; read-only)

**Review:** the C1 delivery above against `16` §1, `17` §6, `18` §5 and `21` §C1-D/§C1-T, the human order `20`, and the gates `gates/c1-core/` and `gates/c1-check/`.

**Check in particular:**
- the helpers implement the frozen rules exactly: the D-C1 steps and their order, the D-C2 cases, blank handling and no trimming, and the D-C9 shape;
- Scala 2.12 compatibility of the shared source;
- C1-T's independence. Its hashes were recorded at 04:31:10Z, before the comparison, while core was in progress; it did not read core;
- C1-T's spec tests the frozen semantics rather than adapting to the implementation. Its API bindings are reflective, by name and arity;
- `CrossrefObservedSampleSpec` follows `17` §6 and `18` §5: hash-first, the code-source root walk, failing rather than skipping;
- the synthetic vector file holds no real record, so the README stays true;
- scope against the closed list;
- every existing golden is unchanged.

**Write nothing.** End with the report contract, then VERDICT and numbered FINDINGS.
