# 4H planning addendum 1: resolution of plan review 01 (orchestrator)

**Review:** code-reviewer 4H-PLAN-REVIEW, verdict **REQUEST_CHANGES** (3 MEDIUM, 5 LOW, 2 INFO).

**What the reviewer confirmed:**
- the trace in `01` §3;
- refusal sites R1, R1b, R2, R3 and R5;
- candidate isolation for Crossref, provided `openUpstream` stays unchanged;
- that "no core change" is plausible;
- the README citations and ownership;
- the consistency of H-7 with the 4G retention ruling;
- the internal consistency of the class counts;
- that every item of `00` is covered.

**This addendum amends `01`, `04` and `05`. Where they differ, it wins.** No earlier record is rewritten.

## A-1 (finding 1, MEDIUM): the true R4 site, and an identifier-only DBLP opener

**Correction to `01` §4, row R4.**
- The refusal of a REAL_RAW_EXTRACT DBLP upstream is in the **gate**:
  - `PublicationGate.openDblpExtractEvidence` → `outcomeRule(… RunOutcomeReader.dblp …)` (`PublicationGate.scala:805`);
  - `RunOutcomeReader.dblp` (`IdentifierPublication.scala:451-462`) checks `UpstreamRoles.evidenceClasses(DblpExtract)` (`:460`, set at `:89-97`).
- `DblpRawExtractEvidenceSpec.scala:104` asserts this reason.
- The same gate is reached through `openUpstream`, which the candidate driver (`CandidatePipeline.scala:815`, `:846`) and the candidate gate (`CandidatePublication.scala:783`) also use. The codec at `IdentifierPublication.scala:206` is a second, later check.

**Amendment to `04` §2. If H-2 is approved, the change is identifier-only:**
- New `UpstreamRoles.identifierEvidenceClasses(DBLP)` = {REAL_RESERIALIZED, SYNTHETIC, REAL_RAW_EXTRACT}.
- New `RunOutcomeReader.dblpAccepting(text, runId, snapshot, accepted)`.
- New `PublicationGate.openDblpExtractEvidenceAccepting(…, accepted)`.
- These are called **only** from `openIdentifierUpstream`. That covers the identifier driver's bind, the in-run check at :941 and `openIdentifier` at :992-1006.
- The identifier codec at :206 uses the identifier set.

**Byte-unchanged:**
- `UpstreamRoles.evidenceClasses`, `RunOutcomeReader.dblp`, `openDblpExtractEvidence`, `openDblpExtract` and `openUpstream`;
- every candidate file.

**Tests added:**
- The candidate driver, given a REAL_RAW_EXTRACT DBLP upstream, is REFUSED at `openPlain` before any write. No manifest exists.
- The public `openDblpExtract` on a raw run is still refused.

## A-2 (finding 2, MEDIUM): the inputs of the option C gate

**The spec that runs inside `sbt check`:** `LocalEnrichmentReportSpec`, on the hadoop test classpath. It builds every upstream **from tracked inputs, in a fresh temporary root**, then compares the report with the expected file, whose hash is pinned first. The runs it builds:
- S2 J01/J07/J08 (REAL_RESERIALIZED);
- S1 J01/J07/J08 (REAL_RAW_EXTRACT with the declarations DTD; only if H-2);
- Crossref J02 over `part-01`;
- IR-S2 and IR-S1.

It needs no `target/4h` tree, so it works on a clean checkout. A second spec runs the synthetic vectors.

**The H6 orchestrator runs** produce the same report from command-line runs under `target/4h/` (R=1, R=2 and a rerun) through the same `LocalEnrichmentReport` entry point. They are compared with the same expected file. The spec and the H6 runs are separate evidence.

**If H-2 is not approved,** IR-S1 is absent everywhere, and the expected file covers IR-S2 only.

## A-3 (finding 3, MEDIUM): the complete hash-bound allowed-input list for the H2 generator

**The H2 generator may read or copy only these.** Each is re-hashed on every run, and any difference stops it.

| Input | SHA-256 |
|---|---|
| `datasets/samples/dblp-real/dblp-real-sample.xml` | `93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4` |
| `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl` | `0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea` |
| `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl` (A-5) | `0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f` |
| `tests/adversarial/hadoop/src/test/resources/expected/dblp-types-raw.expected.json` | `e16d1eb1d3efb9e29487894db0a1ca34b9927a82d75979817b2b1042181d8914` |
| `tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json` | `ffab569cd0e2bf9a7571aca29e096aa234889ab511631ba8b90681d622df83c7` |
| `tests/adversarial/hadoop/tools/expected_identifier_demo.py` (J03/J04 formulas, copied) | `770cf80a44733c86e06457b68422eede40810e684abf1cb8df9a2c3943aa1498` |
| `tests/adversarial/hadoop/tools/expected_openalex_demo.py` (assertion visit, as copied by the above) | `14b6993db716eeb6620cf81108dfc9f7405effd20c581e581ad96c791beb4097` |
| `tests/adversarial/hadoop/tools/expected_crossref_demo.py` (Crossref assertions and `folded`) | `05b319e9a425ec3aca67f212a565b9f8b536ff56698fc1379dc5cb66b8211d4a` |
| `tests/adversarial/hadoop/tools/expected_dblp_types.py` (J01 field assembly) | `d4045d6fd762872e288e1b273f1927d5a48d22ccd446c15a2398d34d0e0c4b2f` |
| `tests/contracts/tools/gen_text_normalization_vectors.py` (`folded`) | `24e1ff410fd429dfa304db034c41e0669e3f47a9e84cf79dcbed3d05cdedb0c6` |
| `docs/agent-runs/phase-04/phase-4b2/01-frozen-design.md` (J01 §5) | `7e708ed0d2f152edd66f379af43378c1891c162c10c20c82af9bb6325ade1148` |
| `docs/agent-runs/phase-04/phase-4c/08-frozen-design.md` | `099f1395028b697e5f282672f9d56f5cbae1e73e78e793adfdcbfb9a0cc60fa4` |
| `docs/agent-runs/phase-04/phase-4c/11-frozen-design-addendum-1.md` | `ed79330ebf76c4b2ceb60ef7da323ff3a7eb9bae18b7dbe93ba164f34fa67947` |
| `docs/agent-runs/phase-04/phase-4d/08-frozen-design.md` | `1a00ff40b0dae6091045025ebb2b88f533766753f51c411ac3d35a477d8eb7d3` |
| `docs/agent-runs/phase-04/phase-4d/10-frozen-design-addendum-1.md` | `36369db80b3483a2c578949e955dd7760841def85643f6722a9112fca61c11a9` |
| `docs/agent-runs/phase-04/phase-4d/11-code-reviewer-design-report-03-approve.md` | `039ec7e8139d04f57b46d1838783cf6a45de21ebeb06491e11476f1aa63398b1` |
| `docs/agent-runs/phase-04/phase-4d/16-ruling-key-fixed-point.md` | `72b1a45e2835eeb13c0dd40a467b0c95649b5acc713e49ec5dacb24e3a21e161` |
| `docs/agent-runs/phase-04/phase-4g/16-design-freeze.md` | `b1da49d2e7a24c01478bde75a5dd2d958d9fac17c547e2aa64b75cb157e08a99` |
| `docs/agent-runs/phase-04/phase-4g/17-design-addendum-1.md` | `e06c167b9f18432cd61400ac878a9a9ebcc4c46c662bb1255a28678e14109979` |
| `docs/agent-runs/phase-04/phase-4g/18-design-addendum-2.md` | `cfdf38c2588c755626b79a306bfd57f4d7ad4b83f9e612a80c2426d9f6d83290` |
| `modules/hadoop/JOBS.md` **as of `cd53f45`**, read by `git show cd53f45:modules/hadoop/JOBS.md` | `07697ea6f1dc3856693ed574ff9b8e7c6b27c8b4c374040fd7118b8ae79eae1e` |
| `modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md` (H1, ratified) | recorded at H1 |
| the next-slice-4h records `04`, without §4's planning-observation table, plus `06`, `07` and the H2 work order | recorded at H2 |

**Forbidden:**
- any other file under `modules/**`, including the working-tree JOBS.md after `cd53f45`;
- `experiments/**`;
- any 4H implementation diff;
- every run tree;
- `03` and the planning observations of `04` §4 (A-10).

## A-4 (finding 4, LOW): undefined J5 and profile cases, now defined

**Amendment to `04` §4:**

**The profile** uses **F_total** (venue excluded). A second profile over F_total ∪ {venue} is reported, labelled "with venue presence".

**J5 replaces (e) and removes "bound subject".** In the `doi` namespace only, a DOI value d is a J5 DOI when any of these holds:
- (a) d's J04 group has 2 or more DBLP work subjects;
- (b) d's group has 2 or more CROSSREF work subjects;
- (c) a DBLP work in B has 2 or more DOI keys and at least one of them has a CROSSREF subject in its group;
- (d) a CROSSREF work subject with value d is grouped with DBLP works in both identifier runs;
- (e) a J04 `conflicts` line in namespace `doi` lists, among its members, a DBLP work in B or a CROSSREF work. For example, KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT, or MULTIPLE_VALUES_ON_SUBJECT on a DBLP work.

**Excluded workIds:** every DBLP work in B named by a J5 DOI, or a J5 conflict, is excluded from J1 and from every class.

**ORCID-namespace J04 conflicts** never exclude a work. They are reported, with conflict IDs and kinds. The `orcidSet` rule takes every observed normalized ORCID value as it is.

**The lists are disjoint.** B is partitioned, first match wins:
1. J5-excluded;
2. **not queried**: the DOI is absent from the cohort provenance (A-5);
3. **queried, no Crossref group**;
4. J1.

The four counts sum to |B|.

**Mention-to-work mapping for `orcidSet`:**
- **DBLP:** a J03 `orcid` observation's subject `mentionId` maps to the J01 `works` line whose `authors[].mentionId` contains it.
- **Crossref:** the subject maps to the J02 `works` line whose `authors[].mentionId` contains it.
- J02 `mentions` is not read.
- A mention ID found in no work, or in two, fails closed.

## A-5 (finding 5, LOW): J1's denominator

- **Q** = the B works whose DOI was **queried**, meaning it appears in the Crossref cohort provenance (`…provenance.jsonl`, hash in A-3). The report and the generator read this tracked file.
- **J1 is reported against Q** (planning read: 28 of 28). It is labelled **"by construction; not a match rate or linkage yield"**.
- |B| and the B partition (A-4) are reported separately, so the pilot-DOI work appears as "not queried".

## A-6 (finding 6, LOW): retention of 4H runs

- **Run trees** from H0, H6 and the spec temporary roots stay under the ignored `target/` and in the review archive only.
- **`docs/agent-runs/phase-04/phase-4h/gates/**`** holds logs, exit files, comparator outputs, hash brackets, driver scripts and the report JSON (IDs, classes and hashes per H-7). It holds **no `runs/` tree and no J02 or J03 output lines**.
- This is the human's 4G ruling, applied up front.

## A-7 (finding 7, LOW): the self-test case n7

- **The 4G tools stay byte-unchanged:** `phase-4g/tools/selftest-strict.py`, `compare-strict.py` and the run scripts.
- **The 4H copies** go in `docs/agent-runs/phase-04/phase-4h/tools/`:
  - `selftest-strict-4h.py` (the 4G self-test plus n7);
  - `regression-runs.sh`, `candidate-demo.sh`, `crossref-runs.sh` and a new `raw-s1-runs.sh` and `identifier-runs.sh`, all with BASE `cd53f45` and `run-4a…`.
- `compare-strict.py` is invoked from `phase-4g/tools/` unchanged, and its hash is verified first.

## A-8 (finding 8, LOW): ER review of the implemented rule

**Amendment to `05`:**
- **H4's gate** adds an **entity-resolution-engineer consult review**, read-only. It checks that `LocalEnrichmentReport`'s classification implements the ratified policy exactly: classes, missing values, the title fold, the type table, venue presence, the ORCID set, J5, and the profile.
- That review comes before code-reviewer. H7's delta review repeats the ER consult if the classification changed after H4.

## A-9 (finding 9, INFO)

- **The `LabelPrescanAdversarialSpec` range** is `:318-335`: the raw-identifier refusal test, including its SYNTHETIC twin control. `:306-316`, the evidence-set pin, stays unchanged. `03`:88 is superseded.
- **The build-variant statement** was omitted from the read-only consult orders in `02`. **Every 4H stage work order states:** "modules/hadoop and tests/** are Scala 3 against `core`; shared modules/core builds as `core` (Scala 3) and `core212` (Scala 2.12) and must stay byte-unchanged; `sbt check` exercises both."

## A-10 (finding 10, INFO): visibility of the planning counts

- **The C-T consult instance saw counts:** its own planning probe, and the counts named in `02`.
- **The H2 generator is written by a fresh test-engineer instance.** Its work order excludes `03` and `04` §4's planning-observation table, and it may not read them (A-3).
- The visibility of the planning counts to the consult instance is recorded here.
- Independence rests on four things:
  - the rules are ratified before H2;
  - the allowed-input list is hash-bound;
  - the generator is recorded before any implementation;
  - the vectors are hand-checkable.
