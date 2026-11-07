# N-1: a blocking prerequisite before Phase 6 or the 100k run (orchestrator record; `32` item 3)

**Status:** OPEN, carried. **No N-1 implementation and no scale run in 4J-F.**

## What N-1 is

**The source:** finding N-1 of the 4J-D re-review (`29` §7). It was carried in `31` §9.

**The problem.** After the F-2 repair, `GraphExportReader` stage 3 decides `FILE_DIGEST_MISMATCH` from a byte count and SHA-256 computed **inside** the single read that frames and decodes each listed file. That read loads and caches the file's decoded rows (`framedLines`; `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala`, `decodeFile`, `DigestingStream`, at the pinned `a20ee09f…`).

**The failure case.** A tampered listed file far larger than its manifest-listed `bytes` is read and cached **in full** before the mismatch is decided.
- The run still fails closed: it is refused, or it fails with an executor error.
- But it can exhaust executor memory instead of returning the typed refusal.

**What kind of problem it is:** a robustness regression (the pre-repair reader hashed in a stream), not a safety defect. It does not apply to the bounded 4J fixtures.

## Owner

**spark-engineer**, the owner of `modules/spark/**`, with code-reviewer review.

## Exit criterion (all required before any Phase 6 Spark consumer or the 100k run)

1. **Bounded reading.**
   - The reader stops reading a listed file once it has consumed `bytes` + 1 bytes, mirroring the Hadoop gate's S-1 G8 cap (`19`).
   - It then emits a mismatching per-file digest with **no rows** for that file.
   - The typed refusal `FILE_DIGEST_MISMATCH` follows in stage order.
2. **A feature test** proving rejection **before the entire file is loaded.**
   - **Construction:** a temporary copy of a fixture in which one listed part file is replaced by a file much larger than its listed `bytes`, while the manifest stays valid.
   - **Assertions:**
     - `open` returns `Left(FILE_DIGEST_MISMATCH)`;
     - the bytes read from that file are at most `bytes` + one read buffer, measured by a counting stream or a test hook;
     - no row of that file is decoded or cached.
3. **The existing behaviour stays intact:**
   - the post-`open` binding (a recompute throws `ListedFileChangedException`);
   - the no-collect proof;
   - the class-load probe;
   - all 4J-D tests.
4. **Gates:** `sparkAnalytics/test`, then `sbt check` run alone, then a code-reviewer APPROVE.

## Related carried limits

These are accepted residuals, not part of N-1:
- `framedLines` holds one file in executor memory (`29` §7, F-6);
- J09's driver and `openGraphExport` sort masked lines in memory, within the 64 MiB bound on listed export bytes (H-C (5), R-4J-A-1).

**The 100k run requires a separate scalability decision** in any case.
