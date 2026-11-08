# Record 54: hadoop-engineer report 5A-HE-1 (H1–H7, prerequisites, H5 local runs, H6 coverage)

Stored by the orchestrator. Order `40` (with "ADDED BEFORE LAUNCH"). Build variant: `hadoop` (Scala 3) against `core` (Scala 3) only; no `modules/core` edit. All runs local, JDK 17, `unshare --net`; no AWS, no acquisition; nothing written under `docs/agent-runs/**` or over committed runs. **Both policies are DRAFT: none of these runs is accepted evidence; nothing is committed.**

## Owner's implementation (summary)

- **New:** `CandidateLabels.scala` (`CandidateLabel`: feature label, OpenAlex pin, per-kind families from the run label via core `forKind(label, kind)`; `None` is a refusal). Tests `CandidateBlockingV2Spec.scala` (14), `CandidateBlockingV2SeamSpec.scala` (6).
- **Modified:** `CandidateCounters.scala` (label-scoped `levelCatalog`, `noBlockNames`, `subjectsCatalog`, `catalog(job, label)`; v1 vals unchanged; six v2-only counters; three v2-only integrity reasons); `CandidateSubjectJobs.scala` (label read first; `AssociationSubjectMapper`; `CandidateVenueJoin`, `CandidateInstitutionJoin`; v2 sides via `forWorkV2`/`forMentionV2` and `CandidateSides.write`, replacing :1016); `CandidateBlockJobs.scala` (`CandidateSides.read` at old :231, :435; `AllLabels` decoding at old :86, :144 then label check; label iteration at old :243; WV single-key family); `CandidateJoinJobs.scala` (`CandidateSides` at old :173, :313, :505; `AllLabels` at old :307; `FragmentBound.of(label, …)` adds `maxKeysPerSubject` + 1 under v2; overflow carries the label pair); `CandidatePublication.scala` (completion parse via `CandidateFeatures.isLabelPair` and per-label pin, replacing :451-453; `CandidateSides` at old :961, :1034; in-run gate checks every side's pair); `CandidatePipeline.scala` (`CandidateRunParams.blockingPolicyVersion` default `blocking-key-v1`, unsupported label REFUSED INVALID_PARAMETER; pin, pre-scan, v2 inputs, venue bound, label-scoped invariants at old :326, :353, :370-371, :391; `CandidateSides` at old :1468; label in manifest, completion, outcome); `JOBS.md` (H7: :955 cites the D1 ruling; :1163 "WORK catalog entry 17, `venue.equal`"; new section "`blocking-key-v2` (Phase 5A…)" at :1370; failure catalog); `CandidateOpenAlexPinSpec.scala` (three new pin cases), `CandidateCounterBudgetSpec.scala` (v2 measured), `CandidateTestSupport.scala`, `LocalCandidateRunner.scala` (`--blocking-policy`, default v1).
- **Owner's gate (JDK 17):** `hadoop/scalafmtCheckAll` success; `hadoop/test` 2004 run, 164 suites, **2004 succeeded, 0 failed** (includes tests/adversarial/hadoop; 24 new); `CandidateGateSpec` "completion record is read strictly" now passes. Log: scratchpad `gate1.out`.

## H5(a): v1 rerun of candidate-a (orchestrator-verified)

Upstreams read from `modules/hadoop/target/4e/demo`, which the owner verified identical to the tracked docs copies. Two reruns, explicit `--blocking-policy blocking-key-v1`, `demo-a.conf`, R=2:

1. Fresh RunId `run-5a000000000000000000000000000a0a`: every consumer part differs raw (the RunId is in each record's provenance) and is EQUAL with the RunId masked.
2. Replay with candidate-a's RunId `run-4e…d0a` in a separate root (`target/5a/he1/candidate-a-v1-replay`). **The owner flags this reuse of a committed RunId (separate directory, nothing overwritten).**

**Orchestrator verification of the replay (sha256 prefix, committed vs replay):**

```text
CandidateCapJob/output/candidates/part-r-00000  2d11818def8d9a30  SAME
CandidateCapJob/output/candidates/part-r-00001  fa20893624f5e979  SAME
BlockKeyL0Job/output/blocks/part-r-00000         2efcfaf6cfef0ba0  SAME
BlockKeyL0Job/output/blocks/part-r-00001         b435b6883251c2f8  SAME
BlockKeyL0Job/output/coverage/part-r-00000       0f632223248e38bd  SAME
BlockKeyL0Job/output/coverage/part-r-00001       c0bd21f74f6d8e60  SAME
job-completion.json: 7 of 7 identical (L0, L1, L2, Cap, Join, IdentifierAttach, SubjectSummary)
candidate-run-completion.json: differs only in recorded.baseCommit (b3af390… vs 234cc8c…)
```

**v1 behaviour is byte-identical under the new code.**

## H5(b): v2 chain (orchestrator-verified)

| Run | RunId | Result | Completion sha256 (prefix) |
|---|---|---|---|
| J02 `openalex-slice-v2` over `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl` | `run-5a…b02` | SUCCEEDED, published | `bcc9b35382980ca2` |
| Identifier over DBLP d01 + b02 | `run-5a…b03` | SUCCEEDED, REAL_SAMPLE_DERIVED | `86d4c5dffe73fee4` |
| Candidate `--blocking-policy blocking-key-v2` | `run-5a…b0a` | SUCCEEDED, COMMITTED, in-run check passed | `b67210da6b009581` |

Candidate completion (orchestrator read): `blocking-key-v2`, `candidate-features-v2`; blocks 155, coverage 278, candidates 24, links 0, overflow 0, rejects 0; upstreams DBLP_EXTRACT `run-4e…d01` (`dblp-slice-v1`, REAL_RESERIALIZED), IDENTIFIER `run-5a…b03` (`exact-identifier-v1`, REAL_SAMPLE_DERIVED), SOURCE_NORMALIZE `run-5a…b02` (`openalex-slice-v2`, REAL_API_SAMPLE). `exits.txt`: all five runs exit 0. Run root `modules/hadoop/target/5a/he1/` preserved (untracked build output).

## H6: coverage, two separate views

**Implementation (SYNTHETIC only):** labels, default and refusals; strict completion label pairs and per-label pin with nothing written on refusal; J05s v2 inputs, VN copied unchanged, IA from associations; a WV-only added pair `(dblp:conf/v/2, openalex:W12)` via `WV|gdc|2020`; an RA block of two OpenAlex members forming no pair; catalogs v1 46 and 16 unchanged, v2 54 and 22, all ≤ 64; fragment bound; v2 determinism; integrity failures SIDE_INPUT_CHANGED, VENUE_JOIN_FAILED, UPSTREAM_SOURCE_MISMATCH, ASSOCIATION_NOT_IN_RECORD, DBLP_INSTITUTION_PRESENT, venue inputs listed in a v1 run.

**Real data, inside the v2 run only (candidate generation only; not identity, not negative evidence):**

| Line | Count |
|---|---|
| EXPANDED WV blocks with ≥1 DBLP and ≥1 OpenAlex member | **0** |
| All WV blocks | 15, all SINGLETON (10 DBLP, 5 OpenAlex) |
| Added WORK pairs (every citing block WV) | **0** |
| Added MENTION pairs (every citing block RA) | **0** |
| Candidates citing any WV or RA block | 0 |
| RA blocks | 20, all SINGLETON, 0 cross-source |

- WV 0 (wording corrected per record 56 Finding 1): DBLP side VNs `dac`, `igarss`; OpenAlex side VNs `acm/ieee design automation conference (dac)`, `ieee international geoscience and remote sensing symposium (igarss)`. The abbreviation **is** shared (`venue.nameTokenInter` = 1 on all 5 WORK candidates), but it is the last token of each OpenAlex name, outside the three-token VS prefix (`acm ieee design`, `ieee geoscience remote`), so no WV key matches. This is a recall limit of the WV ladder (PC-26/PC-27), not evidence.
- RA 0: structural — every DBLP mention has empty IA and P1 needs a DBLP member.
- J05s v2 counters: INPUT_ASSOCIATIONS 40, SKIPPED_ASSOCIATIONS 20, INPUT_MENTION_INSTITUTIONS 20, UNKEYED_INSTITUTIONS 0, WORK_SIDES_WITH_VENUE_NAME 15, MENTION_SIDES_WITH_INSTITUTIONS 18; J05-L0 54 user counters. RA coverage 26 NO_KEY (25 DBLP + 1 OpenAlex without institution), 20 memberships.
- Features on the 24 v2 candidates: `venue.nameEqual` PRESENT 0 (5/5 WORK); `venue.nameTokenInter` 1, `venue.nameTokenUnion` 5 (5/5); `venue.equal` NOT_APPLICABLE (5); `affiliation.institutionInter` MISSING_LEFT 12, MISSING_RIGHT 6, MISSING_BOTH 1.
- Informational: v1-family blocks equal candidate-a's (120/120 by family, level, key text, members); semantic pairs equal (24/24); `mc1` IDs all differ (label in the preimage).
- J02 rejects over the same input: v1 d02 INPUT 5 / ACCEPTED 5 / REJECTED 0; v2 b02 5 / 5 / 0 (VENUE_POPULATED 5, PUBLISHED_VENUES 2). Lines whose reason changed: 0. Complete v2-only reject paths (from OpenAlexWorkAssembly.scala): MALFORMED_FIELD on `primary_location`, `.source`, `.source.id`, `.source.display_name`; INVALID_TEXT on `.source.id`, `.source.display_name`; SCHEMA_FAILURE (no path) when `venueIdFromName` or `Venue.create` refuses (:956-972); BUNDLE_TOO_LARGE (no path) because the v2 work line carries `venueId` — the venue record itself is not passed to `SourceBundle.render` (:1053-1055), so BK2 §10's "the venue record counts toward the rendered bundle" wording is inaccurate about the mechanism (conclusion holds; NIT for ER).

## Owner's assumptions and risks

RunIds `run-5a…`; integrity reason names and the six v2 counter names are the owner's; an association naming no mention of its record fails the run (OQ-V2-3 leaves this to hadoop-engineer); a non-`openalex:I` `toId` is counted, not a failure; venues held per reducer bounded by `maxSideInputBytes`. Risks: DRAFT policies; `CandidateRunParams` gained a 12th field (default) — positional matches break; one task error message changed (unpinned); stale comment OpenAlexWorkAssembly.scala:127 still cites "candidate-features-v1 §17" (NIT); `tests/contracts` not re-run by the owner.

`git status` (excluding the 67 pre-existing phase-04 entries): 32 entries. NEXT: ER consult (order `55`), code-reviewer, integrated `sbt check` (running).
