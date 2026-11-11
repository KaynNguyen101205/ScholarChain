# Record 535: entity-resolution-engineer 5A-ER-C18 — specification of the next blind-review package (human order 521 §4)

Stored by the orchestrator. Order `533`. Check-only; nothing under the held-out gold directory read or listed; no label, return file or prediction read.

**Orchestrator disposition:** human order 521 §4 says to continue to the ZIP without another routine permission request when the stated checks pass, so the orchestrator proceeds on ER's stated defaults and reports them for the human to override before any label is used: (A3) record-level held-out exclusion in addition to the 5 held-out work pairs; the 44-pair WORK floor; package role development/calibration with the 24 kept as held-out test data. Salt fixed: `er-blind-package-b2-01`. The tool is written by the orchestrator (as in record 05), reviewed by code-reviewer before it runs, and run once after order 532 publishes.

**Erratum (orchestrator, human order 543):** the owner text below names the DBLP upstream policy as `dblp-slice-v1`. That is stale: the bound J01 run `run-5ab20000000000000000000000000d01` (records 536, 542) is `dblp-slice-v2`, the DBLP driver's only label. The package tool verifies the actual upstream labels, snapshot/run bindings and hashes from the run files and does not rely on this prose. The verbatim text is left unchanged.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/533-er-consult-blind-package-order.txt (5A-ER-C18). This was a check-only consult under human order 521 §4. Build variants: I propose no code change. No `modules/core` change is needed for this package.

VERDICT: The package can be built under the specification below. One point is my own interpretation and needs a human decision, and it does not block the build. In 521 §4 the phrase "prior work-pair exclusions" is not defined in any input I was allowed to read. My interpretation is in A3. Two other points are defaults the human can override: the WORK floor in (4) and the package's role in (6g).

## (1) Eligibility

Source runs (verify every item below, and stop if any check fails):
- B, the base run. This is the one J06 run from order 532 built as blocking-key-v1 + candidate-features-v1 over the OpenAlex v1 chain (521 §3; JOBS.md:1163). Card content comes only from B and B's upstreams (record 02 §4.1, last bullet).
- S, the scan set. This is B, every other successful run from order 532 (replays and any v2 binding run), and the 15 prior runs listed in `pool/pool-summary.json` `runs` (record 05 §2). S is used only for counting and dedup.

Run checks on B. These are the openCandidate rules (JOBS.md:1316, 1320):
- `run-outcome.json` reads as `candidate-run-outcome-v1` for B's runId and snapshot, with `outcome=SUCCEEDED`, `exitCode=0`, `candidateRunCompletion=COMMITTED` and `candidatePublished=true`. The record-05 tool reads `outcome` but never asserts these four fields, so the new tool must assert them.
- For each of the 7 jobs, the `job-completion.json` hash equals the hash recorded in the completion.
- Every listed file matches its size and sha256, and no part files are unlisted. This is the same as `verify_job` in the record-05 tool.
- Recorded candidates equal the published row count. Record `coverageReport` (staged, kept, withheld, overflow).
- `evidenceClass` is REAL_SAMPLE_DERIVED. A SYNTHETIC run is refused.

Upstream checks. For each upstream, the completion's sha256 equals the recorded `runCompletionSha256`, and its outcome is SUCCEEDED.
- DBLP: `dblp-slice-v1`, REAL_RESERIALIZED. The input file sha256 equals the registered hash of the authorized private 100-record export. A REAL_RAW_EXTRACT run is refused (record 02 item 3).
- OpenAlex: `openalex-slice-v1`, REAL_API_SAMPLE. The input sha256 equals the b2 record file and sidecar hashes verified by the finalizer.
- Identifier: `exact-identifier-v1`, `rejectedRecords=0` (P4), bound to exactly these two runs, with no ORCID upstream (JOBS.md:1107).

Run-level policy check: `blockingPolicyVersion=blocking-key-v1` and `featureSetVersion=candidate-features-v1`.

Row source:
- Only the `candidates/part-*` files listed in the CandidateCapJob completion.
- Never `candidates-staged`, `links-staged`, `fanout` or withheld rows. Withheld rows are not negative decisions (JOBS.md:1145, 1320).

Row checks:
- Immediately after parsing, project each row to this whitelist: `schemaVersion, candidateId, subjectKind, leftId, rightId, left, right, blockingPolicyVersion, featureSetVersion`. `features`, `blockIds`, `exactGroupIds` and `exactConflictIds` never enter memory used for selection.
- `subjectKind` is WORK or MENTION.
- One side is DBLP and the other OPENALEX (P1).
- Each side's snapshot equals its bound upstream snapshot.
- The record resolves in the bound J01 or J02 `works`.
- WORK: the side ID equals `<namespace>:<recordId>` and the record's `workId` (StableIds.scala:50-55).
- MENTION: exactly one slot in the bound record has `mentionId` equal to the side ID. Record that slot's 0-based `position`.

Exclusion reasons, counted by kind. Rows excluded for any of these reasons are never issued:
- SNAPSHOT_NOT_BOUND
- SOURCE_RECORD_NOT_FOUND
- WORK_ID_MISMATCH
- MENTION_SLOT_NOT_FOUND
- DUPLICATE_IN_RUN
- HELD_OUT_DUPLICATE: the key K (see (2)) equals a held-out key.
- HELD_OUT_COHORT: the parent pair P (see (2)) equals a held-out work pair. This answers the order's example: a MENTION pair inside an already held-out WORK pair is excluded, even if it uses a different slot pairing.
- HELD_OUT_RECORD_OVERLAP: the pair shares exactly one side record (a DBLP key or a W id) with any held-out pair. Exclusion keeps the new labels record-disjoint from the 24 held-out test pairs, so tuning on them cannot see test records.
- PRIOR_EXCLUSION_LIST: any further ID-only exclusion list the human supplies (A3).
- EXTRA_OUTSIDE_BASE: a key present in another run in S but not in B. These are counted and not issued. For a same-policy replay, report this as an anomaly. For v2 runs, report them as "v2-only" pairs.

J04 groups without a candidate, J08 coauthor pairs, Crossref and synthetic fixtures stay out of scope (record 02 §4.3).

## (2) Dedup key across snapshots and runs

Record 05's tuple `(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot)` is valid only within one snapshot pair. The 24 held-out pairs used OpenAlex snapshot `api-pilot-2026-11-02` and DBLP snapshot `2026-10-03`. In addition, `mnt1 = H(workId, position, rawName)` (StableIds.scala:79-95) changes if a stored name changes. So the cross-run key K is oriented by source and is free of snapshots and names:
- WORK: K = (`WORK`, dblpKey, openalexW)
- MENTION: K = (`MENTION`, dblpKey, dblpPosition, openalexW, openalexPosition)

Here dblpKey and openalexW are the `SourceRef.recordId` of each side, which for a MENTION is the parent work. The work namespaces `dblp:` and `openalex:` are not snapshot-scoped.

The parent pair is P = (dblpKey, openalexW) for both kinds.

How to build the held-out set H:
1. Map the 24 IDs in `pool/all-24-package.membership.txt` (sha256 3f1e11fa…49a4, checked) to the rows of base run `candidate-a` (`run-4e…0d0a`).
2. Resolve each row through its bound d01 and d02 records, using the same resolve rule as the record-05 tool, and compute K and P.
3. Assert 24 distinct K values, 5 distinct P values from WORK rows, and that every MENTION row's P is one of those 5. This is expected from records 02 §4.1 and 05 §3. If the assertion fails, report and stop.

Positions can drift across OpenAlex snapshots, so K alone could miss a moved slot. The P-level and record-level exclusions above remove that risk for the held-out set. Within S, all runs share the same snapshots, so K is equivalent to record 05's tuple.

## (3) Display profile

Use `doi-per-side-orcid-withheld` (record 02 §4.2 and U1; record 05 §4), unless a recorded human U1 decision says otherwise. Record `displayProfile` in the manifest.

Show, verbatim from B's bound records:
- the `candidateId` and kind
- each side's source type, record ID, snapshot and upstream runId
- title, year and record type
- venue: the DBLP venue name as stored. For OpenAlex, print "absent in bound record (openalex-slice-v1)". Never fill the OpenAlex venue from a v2 run or from the acquisition pin.
- DOI as stored on each side
- the full ordered author list. For a MENTION, highlight the slot and show the parent work.
- stored raw affiliations, with absence stated

Forbidden on cards:
- `features`, scores, thresholds and confidence
- `blockIds`, `blockCount`, `blockDigest`, links, family, level and key text
- `exactGroupIds`, `exactConflictIds` and any J04 group or conflict status
- coverage, overflow and withheld status
- any match-decision, J10/J11 decision or resolution output, LLM output or suggested answer
- any ORCID, including asserted and listing values
- OpenAlex author IDs (A…) and ROR or institution IDs
- Crossref fields
- OpenAlex v2 venue, topics and any other non-v1 field
- equality markers
- held-out, overlap, stratum or hash-rank information
- any description of how the OpenAlex sample was acquired (for example "all DAC")

Side order is the stored left/right order.

## (4) Selection rule

The salt is `er-blind-package-b2-01`. Record the salt, this rule and the tool's sha256 in a tracked record before the eligible set is computed. Run the tool once. A rerun must reproduce the membership digest.

Hash and order:
- rank(K) = lowercase hex sha256 of UTF-8(salt + U+001F + join(U+001F, K fields)).
- Write positions as 0-based decimal numbers.
- Break ties by K under UTF-8 byte order.

Let E_W and E_M be the eligible counts by kind.
- If E_W + E_M ≤ 176, issue all of them.
- Otherwise:
  1. Set W = min(E_W, 44).
  2. Set M = min(E_M, 176 − W).
  3. If M fell short, raise W to min(E_W, 176 − M).

The 44 is a sampling quota, not a match threshold, and the human may override it. It gives about 25% WORK overall (5 + 44 of 200). The 24 held-out pairs are about 21% WORK, and proportional allocation would starve WORK because each work pair yields several mention pairs.

Within each kind, pick in two passes:
- Pass 1 walks ascending rank and applies caps, skipping a pair that would exceed one:
  - WORK: at most 2 per dblpKey.
  - MENTION: at most 2 per P, and at most 3 per mention slot on either side.
- Pass 2 fills the remaining quota in ascending rank with no caps.

The rule reads no label, prediction, feature or J04 value.

Card order is ascending sha256(UTF-8(salt + U+001F + "order" + U+001F + K)). Cards are numbered 001 to N.

Shortfall: issued = W + M. Report the shortfall as max(0, 176 − issued). The tracker becomes: unique eligible = 24 + E_W + E_M, and remaining to 200 = max(0, 176 − issued).

## (5) Return template and scale

Keep the record-05 columns for evaluator compatibility: `candidate_id,label,id_conflict,evidence_note`. Write one row per card, in card order, with `candidate_id` prefilled and the other columns blank.

The scale is unchanged:
- `label`: SAME, DIFFERENT or UNCERTAIN. Use UNCERTAIN whenever the card does not settle the question, rather than guessing.
- `id_conflict`: Y or N. Y means the identifiers shown on the card conflict, which in this profile means the DOIs.
- `evidence_note`: free text. Note any outside source consulted.
- The record-05 guideline on a preprint versus its published article stays.

Instructions:
- Keep the filled file outside the repository, store it separately from the 24, and give the orchestrator only its location.
- Labels are keyed on K through the manifest.

## (6) Leakage controls

a. Fix the salt, rule and tool hash before computing anything (see 4). Apply the field whitelist at parse time. A body check fails closed and stops the build. It checks for the forbidden field names, for ORCID-shaped strings (`\d{4}-\d{4}-\d{4}-\d{3}[\dX]`), for `A\d+` author IDs and for ROR URLs.

b. Inputs never read: anything under `/home/namkhanh/scholarchain-er-gold/` except writing the new package, return files, J10 and J11 decision or resolution outputs, and staged outputs. The held-out set H uses only the membership IDs and candidate-a rows.

c. ZIP contents (one ZIP, written outside the repository next to the record-05 packets):
- the cards
- the blank CSV
- `manifest.json` with:
  - salt, rule text and tool sha256
  - B's runId, snapshot and completion sha256, and each upstream's runId, snapshot, policy, evidence class and completion sha256
  - the export and b2 input hashes
  - the all-24 digest
  - per pair: card_no, candidateId, kind, K fields, leftId, rightId, left and right SourceRef, and cardSha256
  - membership digests: sha256 of the sorted candidateIds and sha256 of the sorted K lines
  - exclusion counts by reason
- `INSTRUCTIONS.md`

The manifest carries no rank, stratum, overlap flag or J04 data. Build the ZIP deterministically: sorted entries and a fixed mtime. Record its sha256.

d. The tracked record holds counts, digests, hashes and aggregate cohort overlap only:
- the count for each exclusion reason
- the number of new pairs whose DBLP key or W id appears in the base 4E d01 or d02 records
- structural strata from candidates only: MENTION pairs whose P is also a published WORK candidate in B, versus cross-work pairs

It holds no card bodies and no per-pair IDs. The private DBLP keys go only in `pool/`, which is excluded from commits (record 169), and in the ZIP.

e. Gold tracker updates are aggregate only (records 05 §5 and 169). No label ever appears in a work order.

f. Remaining bias, to be recorded:
- pairs are produced by blocking-key-v1, including identifier families, over a DAC venue-year OpenAlex sample and a 100-record DBLP export, so blocking recall cannot be estimated
- P1 still excludes DBLP×DBLP pairs
- the same person appearing across held-out and new works cannot be detected without labels or identity

g. Before any label is read, the human designates the package's role. My default is development and calibration, with the 24 remaining held-out test data (record 169).

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- Reads of records 02, 05, 169 and 521, the order file, and `pool/verify_pool_and_build_packet.py`.
- `python3 -I -B` printing counts, ref shape and upstreams from `pool/pool-summary.json`.
- `sha256sum` and `wc` on the two membership files.
- `git grep` and `grep`/`sed` on `modules/core` (StableIds.scala, MatchCandidates.scala, Values.scala, WireEnums.scala), `modules/hadoop/JOBS.md` and `modules/entity-resolution/policy/blocking-key-v1.md` §14-16.
- `git status` on the phase-5a directory.
- No sbt, no writes and no background commands.
TEST RESULTS: none run (check-only order).
VALIDATION RESULTS:
- Precision, recall, F1, coverage and unresolved rate: N/A. No new decisions or labels exist, and none were read.
- Observed: pool-summary shows 15 runs, 360 rows and 24 unique pairs (5 WORK, 19 MENTION), with shortfall 176.
- all-24 membership sha256 is 3f1e11fa…49a4, which matches record 169.
- packet-01 membership sha256 is e6ae6df5…8c11, which matches record 05.
ASSUMPTIONS:
- A1: Order 532 produces exactly one v1 base run B. Other runs are replays or v2 binding runs.
- A2: J01 and J02 completions record input file hashes that can be checked against the registered export and the finalizer hashes.
- A3: "Prior work-pair exclusions" means the 5 held-out work pairs, with every mention pair inside them. I extended this to record-level overlap. Any other ID-only list the human holds is applied as PRIOR_EXCLUSION_LIST.
- A4: Records 02 through 05 are untracked (`git status` shows `??`). I cite them as the precedents named in the order.
RISKS:
- The record-05 tool does not assert the outcome fields required by openCandidate. Reusing it unchanged would let a non-published run through.
- If H fails its assertion (24 K values, 5 P values), dedup is unsafe. Stop.
- The record-level exclusion may cut the eligible count if the 100-record export overlaps the 4E DAC keys.
- The orchestrator handles both the package and the tracker, so leakage depends on control (e) holding.
MANUAL ACTION REQUIRED: The human decides three things: A3 (whether record-level exclusion is wanted), the 44 WORK floor, and the package's role (6g). None of these blocks the build if the defaults are accepted.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator stores this record, fixes the salt and rule, then runs the build after order 532 publishes. code-reviewer reviews the tool before it runs.