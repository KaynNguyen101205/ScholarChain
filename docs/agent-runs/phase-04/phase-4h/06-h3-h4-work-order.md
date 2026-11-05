# 4H H3 and H4 work order: join enablement and the measurement report (hadoop-engineer)

**Authority:** human order `phase-4h/00`.
- H-1: keep `exact-identifier-v1` and `identifier-run-completion-v1`.
- H-2: raw-subset DBLP input is allowed for identifier runs only.
- H-3: the derived class is REAL_SAMPLE_DERIVED.
- H-4: the labels of `next-slice-4h/07` F1.
- H-5: the measurement goes on the hadoop test classpath, under `sbt check`.
- H-6: the policy.
- H-7: retention.
- H-8.

**Design:** `next-slice-4h/04` §2, §6 and §8, as amended by `06` A-1, A-2, A-4 and A-5 and by `07` F1 and F4, plus `phase-4h/05` (the A-2 amendment).

**Build variant:** `modules/hadoop` is Scala 3 against `core`. Shared `modules/core` builds as `core` (Scala 3) and `core212` (Scala 2.12), and **must stay byte-unchanged**. `sbt check` exercises both.

## H3: join enablement (closed list; anything else is BLOCKED-ON)

**`IdentifierObservations.scala`:**
- Add `acceptedSources(role)`: SN gives {OPENALEX, CROSSREF}; DBLP gives {DBLP}.
- Add `policiesFor(role, source)`: OPENALEX↔`openalex-slice-v1`, CROSSREF↔`crossref-slice-v1`, DBLP↔the DBLP policies, and the empty set for anything else.
- `checkOrigin` checks `context.sourceType` and the paired policy.
- **`acceptedPolicies` and `expectedSource` stay as they are; they remain the candidate's OpenAlex pin.** Only their documentation text may change.

**`IdentifierJobs.scala`:** add a source job key. The task fails if the key is missing or its value is not accepted.

**`IdentifierPipeline.scala`:**
- Add `IdentifierRunParams.sourceType`, default OPENALEX.
- `checkUpstreamSet` refuses a source that is not accepted with UPSTREAM_SET_INVALID, before any write.
- Use the bound source, its paired policy and the job key.
- R5, at most one upstream per role, is unchanged.

**`PublicationGate.scala`:**
- Add `openSourceEvidenceOf(…, source)`.
- Add `openIdentifierUpstream(…, role, source, …)`, used by the identifier driver's bind, the in-run check (:941) and `openIdentifier` (:992-1006).
- **Per `06` A-1:**
  - add `openDblpExtractEvidenceAccepting(…, accepted)`;
  - the identifier path uses `UpstreamRoles.identifierEvidenceClasses(DBLP)` = {REAL_RESERIALIZED, SYNTHETIC, REAL_RAW_EXTRACT}.
- **`openUpstream`, `openSourceEvidence`, `openDblpExtractEvidence` and `openDblpExtract` keep their behaviour**, preferably byte-unchanged.

**`IdentifierPublication.scala`:**
- `RunOutcomeReader.source(…, source = OpenAlex)`.
- New `RunOutcomeReader.dblpAccepting(…, accepted)`.
- New `UpstreamRoles.identifierEvidenceClasses`.
- In the codec, :196 checks `acceptedSources`, :204 checks `policiesFor`, and :206 checks the identifier DBLP set.
- **`UpstreamRoles.evidenceClasses` (:89-97) and `RunOutcomeReader.dblp` keep their behaviour** (the candidate run delegates to them).

**Also changed:**
- `PipelineDriver.scala`: documentation text only.
- `LocalIdentifierRunner.scala` (test classpath): `--source-type`, default OPENALEX.
- `JOBS.md`, the J03/J04 section:
  - the source and policy pairing;
  - identifier-only raw input;
  - "J1 by construction";
  - the separation rules S1 to S7.

**No candidate file and no core file changes.**

## H4: the measurement report (option C; test classpath)

**`modules/hadoop/src/test/scala/scholarchain/hadoop/LocalEnrichmentReport.scala`, with a `main` entry point.** It implements policy `dblp-crossref-field-comparison-v1` (`modules/entity-resolution/policy/…`, SHA-256 `0ae20590c60e9ede23252ff84f83315d276b1a0aa7f86e8ba900c09ee0fa0421`) exactly.

**How it reads:**
- It opens IR-S2 and IR-S1 only through the public `openIdentifier`.
- It reopens the recorded upstreams through their gates, with the recorded hashes.
- It re-hashes every file it parses against its hash-bound completion: J01 `works`, J02 `works` and `assertions`, J03 `observations`, J04 `groups` and `conflicts`.
- It requires both runs to name the same Crossref run.
- It reads the tracked cohort `provenance.jsonl` for Q.

**What it writes:**
- One JSON report under a caller-given directory below `target/`, containing the policy §7 figures.
- **Content rule, policy §9 and H-7:** identifiers, classes, numbers and non-text scalars only. Titles and ORCIDs appear as lowercase hex SHA-256 of the compared key or normalized value.
- Provenance: the policy label and hash, and both identifier RunIds with their upstream RunIds and snapshots.
- **Refusals R-1 to R-8** produce a refusal report and a nonzero exit, never figures.

**Independence (`phase-4h/05`):** **do not read** the H2 deliverables:
- `tests/adversarial/hadoop/tools/expected_crossref_enrichment.py`;
- `…/expected/crossref-enrichment*.json`;
- `tests/contracts/…/crossref-exact-identifier-vectors.independent.json`.

Test-engineer compares them at H5.

## Module tests (yours)

**`CrossrefDownstreamRefusalSpec`:**
- T-R1 keeps the `openUpstream` WRONG_SOURCE assertion. Its J03 half now succeeds with `sourceType = CROSSREF`.
- Add: J03 declared OPENALEX over a Crossref run is REFUSED with WRONG_SOURCE.
- T-R2 and T-R5 are kept.
- T-R3: the J03 half flips to success; the candidate halves stay.
- T-R4 is kept. Add its mirror (a CROSSREF completion over OpenAlex records) and a policy forgery.
- Codec and observation cases for every (source, policy) pairing.

**Candidate refusals, each proved before any write (no manifest):**
- a candidate run with a Crossref source run;
- a candidate run with an OpenAlex source plus a Crossref-bound identifier run;
- a candidate run with a REAL_RAW_EXTRACT DBLP upstream, refused at `openPlain`;
- a candidate run with a raw-derived identifier run.

**Also:**
- the public `openDblpExtract` on a raw run is still refused;
- a second source or DBLP upstream gives UPSTREAM_SET_INVALID;
- IR-S2 and IR-S1 over in-test runs built from tracked inputs (as `DblpRawExtractEvidenceSpec` and `CrossrefDeterminismSpec` do), with determinism checks;
- `DblpRawExtractEvidenceSpec.scala:96-114`: re-target the identifier half to success, keep :116-131, and add the explicit candidate pin;
- `LocalEnrichmentReportSpec`: the policy rules, refusals R-1 to R-8, set-union totals, profiles and the J5 partition, on your own synthetic cases plus one tracked-input run of both identifier runs (behavioural assertions only; no H2 values);
- a test for the new runner argument.

## Gates (`D=modules/hadoop/target/4h/h3`; bracket each gate with `bash docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh $D <gate> pre|post`)

- `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "hadoop/scalafmtCheckAll" "hadoop/testOnly scholarchain.hadoop.*"`: exit 0. This is gate `h3-focused`.
- **Report:**
  - every changed and new file with its SHA-256 and hunks;
  - the exact test counts;
  - every interpretation;
  - confirmation that the files listed as unchanged are byte-unchanged (`git diff --quiet`).

## Rules

- Write only `modules/hadoop/**`.
- No `tests/**` edits.
- No `datasets/cache`.
- No network.
- No staging, commit or cleanup.
- End with the `docs/agents.md` report contract.
