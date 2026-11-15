# Record 051: WO-7C-4 owner acceptance, I1 trace clarification, and commit preparation

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Sections 2 to 5 are the orchestrator's factual records.
- Records 049 and 050 are preserved unchanged. Their SHA-256 values before this record was written:
  - 049: `f1b7ac6363f746b4ecf2e08797c396b5bbc0acaadbc63fe9da09100891b79475`
  - 050: `eb257759ee31427f7991e7e692660e4f8dbafbcf7b0b4328b8aa805652491494`

## 1. The human's decision (verbatim, received 2026-11-14)

> I accept WO-7C-4 locally at the repaired, R9-reviewed and final-tested snapshot described in record 050, subject to the verification below. I authorize one local commit on phase-07-storage-local with expected parent 9fb9d5f0a02530a9badc79c62cc2668f0a33b37f.
>
> I accept release-exclusive physical indexes, the standalone legacy-binding diagnostic behavior, and the documented LOADING recovery limitation. Carry R9-1 and the other open findings forward. Record that identical-content restoration is observable only as content equivalence through the current ports.
>
> Before staging, clarify the I1 trace using existing evidence. Identify where its counters start, the earlier stage data writes, the injected loss, and the later failure. Keep interval counts distinct from whole-run counts. Preserve records 049 and 050. If I1 adds no evidence beyond its measured interval, say so and cite I2/I3 as the executed evidence for loss after VERIFIED-stage writes.
>
> Verify the branch, full parent SHA, index and exact work-order change set. Match every tested file against the final gate's full hashes. Reuse the passing 7,042-test Java 17 gate when those hashes match.
>
> Write the owner acceptance and trace clarification in the next evidence record. Freeze an in-project inventory from the actual approved code, test, documentation and WO-7C-4 evidence paths. Enumerate literal paths, verify disk and staged hashes, and check the inventory file's own hash separately. Preserve all earlier committed evidence.
>
> Report whitespace findings before committing. Keep verbatim gate logs under the established evidence treatment. Stop on unexpected source whitespace, path differences, hash differences or a guard denial.
>
> Commit once with subject:
> phase-07 storage-engineer: require provisioned release targets
>
> Verify committed paths and hashes. Return the full commit and parent SHAs, path count, inventory digest, final git status and an English HQ handoff. State that D-5 release loading now consumes existing bindings/indexes, while target lifecycle and stability remain P12/P14 responsibilities. D13 read isolation remains open.
>
> Authority ends after local commit verification. Merge, push, Terraform, provisioning, restoration, promotion, retirement, AWS/provider execution and spending remain separately authorized.

## 2. I1 trace clarification

**Source.** The evidence is the printed trace in `gates/check-7c4/check.log`, in the test "Case 2 I1:
V1 lost after earlier stages wrote data, before the vector stage". It starts at log line 3012
(`ProvisionedReleaseAdversarialSpec:` begins at line 2628, and the test is offset +385).

**How the counters work.**
- The spies reset their counters at each printed `==` section marker.
- Every `counts:` line is therefore an **interval** count for that section. It is not a whole-run
  count.

**Interval 1: the first `execute` (token p-1, release adv-release-1), up to the injection point.**
- **Where the counters start:** at the `== I1 run` marker, which is the entry to `execute`.
- **Coordination writes:**
  - 5 ledger create-only puts;
  - the pin read of each binding, then 1 TARGETS put;
  - 2 lock acquisitions (a put and an update each);
  - PLANNED→LOADING;
  - stage transitions for S3 and NEPTUNE.
- **Guard reads, which come before any data write:** 3 graph nodes, 2 graph relationships, then
  `getIndex`, the binding and `getVectors` on topic V1. At this point V1 exists and is empty.
- **Earlier stage data writes:**
  - S3 staging: 2 artifacts, the manifest and `_COMPLETE.json`, which is 4 B writes.
  - NEPTUNE: 3 load files, `load-manifest.json` and `startLoad`, which is 5 B writes.
  - Each is followed by its read-back, then LOADED and VERIFIED.
- **Ends:** at the vector stage's PENDING→LOADING update. The loss is injected at entry to that
  update.
- **Interval counts:** coordination 23, stageData 9, pointer 0, provisioning 0.

**The injected loss.**
- The marker reads `== I1: V1 lost (before the vector stage enters LOADING)`.
- The injection is made by the test-side `IncarnationVectors` layer, below the spies.

**Interval 2: the remainder of the same `execute`.**
1. `VectorStage.loadAndVerify` → `VectorLoader.load`.
2. It reads the binding, then `getIndex` returns None.
3. The load is rejected, with no `createIndex` and no binding write.
4. The S3_VECTORS stage moves LOADING→FAILED and the run moves LOADING→FAILED.
5. No pointer is written, and the locks stay held.

**Interval counts:** coordination 2, stageData 0, pointer 0, provisioning 0.

**Whole-invocation total** for that `execute` (interval 1 + interval 2): coordination 25, stageData 9,
pointer 0, provisioning 0.

**Later intervals**, each a separate `execute`:
- **Resume while V1 is missing (p-2):** TARGETS read, 2 lock adoptions, then the strict guard stops at
  V1 `getIndex`. Counts: 7 / 0 / 0 / 0.
- **Raw setup (unobserved):** an empty V1 is recreated with the same definition. Counts: 0.
- **Resume over the recreated V1 (p-3):**
  - presence reads of the VERIFIED S3 and NEPTUNE stages;
  - the strict guard passes on the empty, provisioned index;
  - the FAILED vector stage reloads, writing text and `putVectors`;
  - then DynamoDB, both presence checks, PUBLISHED, the pointer and the releases.
  - Counts: 23 / 8 / 1 / 0.

**What I1 shows.**
- The loss occurs **before any vector data is written**. The lost index belongs to a stage that is not
  VERIFIED. The data of the VERIFIED S3 and NEPTUNE stages is not lost.
- I1 therefore adds evidence of four things:
  1. the release loader fails without any fallback provisioning (P=0);
  2. the run fails with no pointer and with locks held;
  3. a resume is refused while the index is missing;
  4. a same-name recreation under a non-VERIFIED stage reloads and publishes (the E3 restoration case).
- **I1 is not evidence of loss after VERIFIED-stage writes.** The executed evidence for that is:
  - **I2** (log offset +594): V1 is lost after the vector stage is VERIFIED. The presence check
    before VALIDATING fails; the run moves LOADING→FAILED with interval counts 3/2/0/0; an empty
    recreation gives NotPresent; an identical restoration publishes.
  - **I3** (log offset +868): V1 is lost during VALIDATING recovery. The presence check before
    PUBLISHED fails; the run moves VALIDATING→FAILED; an empty recreation gives NotPresent.

**Correction to the presentation in record 050 §5.** The I1/I2/I3 rows there are per-interval counts,
as described above, not whole-run counts. Record 050 itself is preserved unchanged.

## 3. Acceptance as recorded

**Accepted:** WO-7C-4, locally, at the snapshot in `gates/check-7c4/pre-check.sha256`. This is the
version repaired in S10 and S11/T7, reviewed in R9, and tested by the final gate in record 049.

**Also accepted:**
- Release-exclusive physical indexes: one physical index serves exactly one release.
- The standalone legacy-binding diagnostic, which reads v1 in the standalone mode only.
- The documented LOADING recovery limitation: `NotPresent` before dispatch leaves the ledger
  unchanged, and the operator route is LOADING→FAILED→ABANDONED.

**Restoration** of identical content can be observed **only as content equivalence** through the
current ports. They expose no physical incarnation identity and no versionId.

**D-5.**
- The release loader now **consumes existing bindings and indexes**. It never creates an index and
  never writes a binding.
- The target lifecycle (provisioning, restoration, retirement) and target stability between
  verification and publication remain **P12/P14 responsibilities**.
- D13 read isolation remains **open**.

**Carried forward (open):**
- R9-1 (Low): the `STORAGE.md:1788` signature.
- R7-1 and R7-2.
- R3-3 and R4-1.
- L1 to L4.
- The guard drift risk.
- Fake-only limitations: AWS was not run.
- The process findings PD-7C-1 to PD-7C-4. PD-7B-1 to PD-7B-4 are tracked separately.

## 4. Pre-staging verification

- **Repository state:** branch `phase-07-storage-local`, HEAD
  `9fb9d5f0a02530a9badc79c62cc2668f0a33b37f`, and the index empty.
- **Tested files:** all 21 code, test and documentation paths match the final gate's full hashes
  (`sha256sum -c gates/check-7c4/pre-check.sha256`).
- **Build:** `build.sbt` and `project/` are unchanged.
- **The 7,042-test gate (record 049) is reused.**
- **Change set:** exactly these paths:
  - the 21 tested paths;
  - records 040-051;
  - the WO-7C-4 gate files under `gates/S9`, `T6`, `S10`, `S11`, `T7` and `check-7c4`.
- **Inventory:** frozen at `gates/commit-7c4/inventory.sha256`, written with Write. Its own hash is
  computed separately.

## 5. Whitespace

Findings are reported before the commit in the orchestrator's message. They are not recorded here.
