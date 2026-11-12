# Record 580: test-engineer 5A-TE-ACC: reference re-pinned to the accepted bytes, and the integrated `sbt check` (order 574)

Stored by the orchestrator. Build: contractTests (Scala 3, on core). D11 is unchanged: there is still no Scala 2.12 independent binding.

## Orchestrator verification (observed)

| File | sha256 |
|---|---|
| New fixture `tests/contracts/src/test/resources/contracts/researcher-resolution-v1.draft-cf75487f.md` | cf75487f… |
| `tests/contracts/tools/researcher_resolution_expected.py` | 4859f957… → a934a21b… |
| Vectors | 5b1e47cb… → b974e7ac… (10,692,530 B) |
| `ResolutionReferenceBindingSpec.scala` | d85b6b17… → 4433acb0… |
| Order diff `580-reference-repin.diff` | b6ef25be… |

- **Orchestrator re-run:**
  - `researcher_resolution_expected.py --check`: "vectors file matches".
  - `selftest`: "TOTAL 3852 checks: 3852 passed, 0 failed; 0 findings".
- **Negative controls:** `runs574/controls.txt` shows 32 of 32 controls with "exit 1 :: vectors file DIFFERS".
- **Integrated gate:** `sbt check` on the full working tree (`580-integrated-sbt-check.log`, 84a77ed8…):
  - `[success] Total time: 775 s`;
  - `checkScalaBoundary: 9 projects, 27 classpaths, clean`;
  - markTestRun all Passed: contractTests 2,210, core 2,526, core212 2,526, entityResolution 0, hadoop 2,247, rag 0, services 0, sparkAnalytics 181, storage 0.
  - Marker 2026-11-11T17:21:35Z.
  - Scope: the A17 delta, the accepted policy bytes, hadoop ACC (568), spark ACC (573) and the reference re-pin, all together.

## Owner's report (summary)

- **What changed:**
  - `POLICY_SHA256` = d537eacd….
  - The DRAFT state is presented only through the pinned fixture (`presented_policy_sha` / `draft_policy_sha`, which fails hard on a mismatch).
  - Status text is ACCEPTED, citing the acceptance record. No rule semantics changed.
- **Vectors:** 796 leaves re-pinned cf75487f → d537eacd, plus 4 status and provenance texts.
- **Derived-digest finding:** 124 further leaves changed. All are digests of bytes that embed the policy hash: 102 + 20 COUNTS-file sha256 values and 2 star-generator `inputSha256` values.
- **Equivalence proof:** regenerating with only the hash literal reverted reproduces the old vectors (5b1e47cb…) on all 184,872 leaves, apart from the 4 texts. So no rule, listing or record changed.
- **Counts:** selftest 3,842 → 3,852; binding spec 1,274 → 1,278, including a new INDEPENDENT unaccepted-hash check on every bindable vector and a negative control.
- **Access:** no production file edited, no denial, no network, no gold-directory or `pool/` access, no recursive search of `docs/`.

**Next:** code-reviewer review of the acceptance changes (order 581). Then the P5 refresh and a separate acceptance proposal.
