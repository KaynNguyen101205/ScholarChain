# Documentation candidate provenance and P2/P11 handoff

Local successor r1, prepared by the existing P17 author under the owner's local README/docs approval. This is not an implementation checkout or selected submission revision. No original W01 or P12 checkout file was modified. No clone, build, test, dependency download, private read, cloud call or publication was performed.

## Baselines and changes

README derives from p17-hadoop-r2-proposed-root-README.md, incorporating the finalized r2 subsection dcae6f9b5d8d4f6fdd9152aca6a77159223ecdb052a23da0f8a71751365dadd5. Seven W01 sections are reused with local reader links. Workflow derives from v3 903fb4103ee4a4546f46d7540810ff347beb3162cd4974545db251a86ce892a5 (17,818 bytes), P1-R4 APPROVED with bash -n only. Its Bash command block is reused unchanged. Catalog and release-input handoff are byte-identical copies; their historical wording does not override newer dispositions below.

Changes are navigation, explicit unbundled provenance references, r2 commit attribution, and explicit JDK17 selection plus checkJdk/checkVersionMirrors for the packaged recipe. This successor has not itself received independent exact-byte review or execution. External evidence is not automatically authorized for public attachment.

## Later reporting deltas (HQ/producer-attributed)

- P5 remains OPEN. Checklist revision 3 f3bae2dd354963d76c6042b0f7a0095095d206c3d579680496cf6d0e3bc09209 supersedes earlier checklist interpretations. R-B1/R-B3 partial; helpers unwired. R-B2 exactly-one-comma names and DBLP nested XML supported; unmarked names and JSON markup qualified. PC-11 closed by record 90. The verified prospective 120/80 split remains unscored; prior all-200 evaluation exposure stays explicit.
- P10 record 017 (8d4c83dfbd619ec4eff897ff0276a80738a6b45380bdf687c7846909c705195c): R7 focused 13/13, CR-J11-LOW APPROVE; 343/343 services belongs to the earlier base. No successor full gate.
- P9 record 066 section 12.2 (16bfe67f1ac53eb632e2371fd7e11fa340afccc7c35e3c0446fabb70eac6e487): C6R1W rag 1535, storage 311, services 298; N2 fixture 24 PASS and 264 normalized outputs identical. Four P7 suites excluded; second-format loader unexercised. No full gate, real serving or owner acceptance inferred.
- P13 record 063 (b724e2651ab849e8f3055e5fd419d1a102048e2543873e3e2518b686d7b49858): completed synthetic offline R55 smoke, 192 matched comparisons across 52 parts; zero P6 receiving cells. LF occurrences are not record counts.
- P13 freeze-8 manifest f84ecb589b05b205f2ddb5f60bed7eb063d1a15e58ea40c5a0ac672bf619d4ab is the current offline export/step-10 package. Freeze-6 review/tests remain historical. Record 087 (6001c47c4592e0ce78535fb92a7e34d832a7389c93d845329062ca61d32ae83d) reports S-0 synthetic preparation rc0, 68 anchored and three additional synthetic files matched. This is not real b2/4e counts or AWS evidence; subsequent operator permissions are separately scoped.

## Remaining release-input checks

1. P2/P11/HQ: select actual source composition/revision, verify source/sample/dependency inclusion and resolve ownership. No implementation source is contained in this bundle.
2. Review the successor README commands and relative layout. P1's earlier approval covers original v3 bytes, not every changed file here.
3. Establish public read access and separately verify a fresh clone using README instructions. Capture actual tools, commands, cwd, timestamps, stdout/stderr, exits, source pins and output hashes. No clean-clone claim exists yet.
4. Verify dependency retrieval, packaging, selected exercise and outputs on that revision. Prior smoke is matching precommit composition evidence, not release execution.
5. Resolve selected-release K01 without exposing values, W02 catalog/replay and P01 historical exceptions without fabricating approvals/history. Preserve authentic grading CSVs.
6. W01 closure, physical intake, integrated pipeline, scale, deployment and held-out metrics need their respective evidence. Documentation preparation alone closes none of them.

## Observed source-file SHA-256 values
- p17-w01-candidate\docs\architecture.md: 0c6b402b3a771e8b63fcb771c28e45c61dd01de6ee62bdfa8152899c1a0d9b27
- p17-w01-candidate\docs\data-lineage.md: 9de56d861916225ffb604b8910db0ba7be5bf8139966b5d6856df028823e4018
- p17-w01-candidate\docs\demo-script.md: 06eb86ba0d299ec613e9b2beb10e0ad8f2ce99927b56223c213062722439be28
- p17-w01-candidate\docs\evaluation.md: bf1cfe6118d179fd92c9416de8a8cb9c38845f9f7bacce79e1e2d57b061a3b0c
- p17-w01-candidate\docs\runbook.md: 8c9a049ca8c03b58a8b2e87f0217d4fdf8eaa8df5a01c951db9f17a5b54985d9
- p17-w01-candidate\docs\service-limits.md: 0c6ac27e4962ee1b94e4083f419aeed050ed20eb1960451ba8c0f65710ad0129
- p17-w01-candidate\docs\threat-model.md: 8ebf25ea79c0ac28605cb2f8b893ce2a4ee71feba639482916d9c42eb103d991
- p17-agentic-workflow-readme-candidate-v3.md: 903fb4103ee4a4546f46d7540810ff347beb3162cd4974545db251a86ce892a5
- p17-hadoop-r2-proposed-root-README.md: aadd5da69eb1ff634cc52143b8691e7e9c699aea568e33d0d7e9af78355bdaa1
- P1-r2-factory-catalog-remediation-v1.md: 0831ece56108d222c157cc8ee0f956e2cacb0eda15ae583e6bc8b4f1e7d8c471 (53,516 bytes; updated for the 2026-11-25 history rewrite; superseded pins kept as history: 3f48155340997ba876208b9d3e77801bf81c221abf89b117d33c4e233020861b at 53,347 bytes; first candidate 7df260f0b3f0cdf3..., 53,164 bytes)
- p17-v3-release-input-handoff.md: ee1ae02a808023ed9b599200a5ae4d038c61fb0a8123e8ef470a6ab1c59517d6
