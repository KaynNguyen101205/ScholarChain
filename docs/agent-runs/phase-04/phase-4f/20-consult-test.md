# 4F step 2 consult C-T: test-engineer (summary, recorded by the orchestrator; full text in the agent's hand-back)

**Read-only.** No production J01 logic was read. One grep printed label lines from `modules/hadoop/src/main`, which the agent disclosed.

## Key answers

**T1. Independent J01/J07/J08 expected values.**
- **Script:** a new `tests/adversarial/hadoop/tools/expected_dblp_types.py`, standard library only.
  - It injects the tracked declarations into expat as an internal subset, which is a different mechanism from J01's StAX rewrite.
  - It frames records from expat depth-1 byte positions.
  - It cross-checks each record against the dataset sidecar.
  - It is written from JOBS.md and the frozen design only. Its SHA-256 is recorded in a gate **before** the step 3 J01 change exists. It must not contain the string `modules/`.
- **Expected-value files:** three new ones (`dblp-types-{raw,fixture,adversarial}.expected.json`), plus a new `DblpTypeCoverageAdversarialSpec`.
- **Adversarial cases, in a new synthetic document:**
  - an editor-only proceedings record;
  - an article with both `journal` and `booktitle`;
  - two journals;
  - nested title markup;
  - entities;
  - a type tag nested inside another record;
  - `www`, `person` and `data` records;
  - a journal and a booktitle with the same folded name;
  - a phdthesis with `school`;
  - a zero-author article (the dblpnote shape);
  - a 101-author article.
- **k-run check:** counts are verified against the C-DS statistics (`18`). No extract read is granted to test-engineer.
- **Q1-Q12** must be answered in the frozen design before authoring. They have been forwarded to hadoop-engineer.

**T2. The journal-venue contract vector.**
- New files: `tests/contracts/tools/gen_journal_venue_vectors.py`, `journal-venue-vectors.independent.json` and `JournalVenueIdVectorSpec.scala`.
- Includes a collision probe on the existing `venue-name` inputs.
- Written from the D1 text only. It runs against `core` only, because contractTests does not depend on core212.

**T3.** The literal `dblp-slice-v1` occurs in 27 lines of 8 files in `tests/**` (target excluded). The affected tests:
- `identifier-demo.expected.json`: 6 lines change, `originPolicyVersion` only. It is regenerated through `expected_identifier_demo.py`, with a `--dblp-policy v1` byte-identity proof.
- Label-only edits: `DblpFieldRulesAdversarialSpec:206,215`, `DblpTrackedInputsAdversarialSpec:60` and `IdentifierSyntheticAdversarialSpec:277`.
- **Missed by the plan:** `IdentifierIntegrityAdversarialSpec:114` uses `dblp-slice-v2` as its "unsupported" label. It changes to v9, plus a new mixed-label case.
- **Also missed:** five specs use `article` as the stand-in for "rejected". `DblpFraming` (:257-292, :372, :392-405), `DblpRepeatability:42`, `DblpPublication:27` and `DblpGzip:27-29` change `article` to `www`. `DblpTrackedInputs:21-27, :105-126` takes the fixture row from T1.
- **Unchanged:** `exact-identifier-vectors.independent.json`, `gen_exact_identifier_vectors.py`, `CandidateCorpus.scala:170` (core-contract data; v1 stays a valid label), all candidate expectation files and `openalex-demo`.
- **Proposed new tests:**
  - a fully consistent v1 upstream is accepted, and the observed v1 label is recorded;
  - a candidate run whose prescan label differs is `UPSTREAM_SET_INCONSISTENT`.

**T4. Versions:**
- Python 3.12.3, unicodedata 15.0.0, expat 2.6.1;
- test JDK 17.0.20.1, which is Unicode 13.0;
- the `java` on PATH is 21.0.12.1 and is not the test JVM.

The new expectation files carry a code-point table that is asserted against JDK 17 NFC and lowercase. That closes the Unicode LOW for these new files.

**Risks:**
- The contract vector covers core (Scala 3) only.
- `dblpnote` placeholder articles become accepted zero-author works.
