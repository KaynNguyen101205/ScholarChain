# Commit hash map (pre-rewrite to current `main`)

`main` was rewritten once, changing commit messages only (no content change). Older documents under `docs/` and `reports/` quote pre-rewrite commit hashes; those hashes no longer exist on `main`. This file maps each quoted old hash to the current commit with the same author date and subject. It is an additive pointer: the original documents are unchanged.

Method: old hashes were collected from the pre-rewrite object store (reflog and unreachable commits); each was matched to a current `main` commit by author date plus subject. Old hashes quoted in documents that match no commit in any store (digests, record IDs) are not listed. Some quoted tokens are abbreviations of the same old commit, so a new commit can list several old tokens.

| Old hash(es) quoted in documents | Current commit | Date | Subject |
|---|---|---|---|
| `00b107c` | `83eea022404c6966df571de0690482d6d65fc30c` | 2026-11-12 | hadoop: R-B11 local export of a committed J10 run to match-decisions/policy=/run_id= (LocalDecisionExportRunne |
| `03641870867bcf0bbdc5d413e5b25119279cfed5`, `12139b5` | `f08cd13b994c6e9c9a07bbd4c1779d95a6d23562` | 2026-11-13 | phase-05: records 805-872 for human order 805 (orders, reports, reviews, audit records, final gate 854) |
| `040b355` | `90b479d52146b1e0b5be5e9333dde8de8fd9bebe` | 2026-11-13 | entity-resolution: DRAFT exact-identifier-v2 D6, candidate-features-v3 D7, decidedAt D4 with the record-876 de |
| `07c494e`, `07c494e1`, `07c494e1ddca884ed3bda0e6e3519d1d912d2e53`, `f8dc8b4`, `f8dc8b4c`, `f8dc8b4cda26bdba4980e14c9e7bae982a1ba704` | `7005f27f81caaa30580a6468e72960bba8a43ffa` | 2026-11-13 | phase-05: records 873-875 for human order 805 (audit rev 8 review APPROVE, final audit and preservation, retur |
| `13403b16`, `13403b16e2ad49facbc82f4fa43c8b3a6ee078b9` | `88b3aeb1392d543baf74d84791bb0a2ac81542dc` | 2026-11-11 | phase-05: dataset b2 OpenAlex venue-year lane evidence: BC-R4-2, issuance, Stage R/F execution and output regi |
| `1581466181be4eac23bd164497bdb3dd8c1800d6` | `1c205bada3b5cd80c2fbdecded4183f69ae92494` | 2026-11-14 | phase-07 storage-engineer: require provisioned release targets |
| `1bd0fda`, `1bd0fda74028b8b3b1973de66de5ccc4929ffab5`, `6b192f9`, `6b192f91`, `6b192f91823380091b80ccedae7764df4816d1ce` | `dc92cee9f4b0594594c8690273c0bb86dc8ba0ff` | 2026-11-12 | phase-05: held-out evaluation under freeze 2ccedbb5 (attempt 1 COMPLETED, published) and records 753-767 |
| `230422145a66`, `230422145a660b03444128554724a0e8b9c8239e` | `38cf2dbd715b1b751ada5179d373880d0117b0ca` | 2026-11-13 | phase-05: records 876-912 for human order 876, the sanitization tooling and map, and gate output 876-1 |
| `2b97a83` | `be61aa6d5338e6da6723ad7fcfc1ac6e560c150a` | 2026-11-12 | entity-resolution: evaluator r8 (development revision) - verified 17-member issued-manifest reader, EV §6 abla |
| `32b660f`, `32b660f3`, `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` | `2c7ae27700fe134c870d4f35d8459c1163e5b41c` | 2026-11-12 | phase-05: evidence records 609-744 for human orders 609 and 728 (scoring/J10/evaluation implementation, accept |
| `33ca7b0`, `33ca7b01736c2ced48a98b265d21efca7d48d4d9` | `34e066253ddd667ca04e5bb1e02624475f119b36` | 2026-11-13 | feat(embedding): add verified local embedding preparation |
| `37eb4e5`, `37eb4e5b`, `37eb4e5bf53406090e9ae42c1b41ad111adce57d` | `86bdefc0bc78a59aba6676db8b76646039aae14c` | 2026-11-12 | phase-05: records 768-804 for human order 768 (orders, reports, reviews, final gate, return) |
| `3861ff4` | `46f7937148cb81a30249a188119f4a98d757d8b1` | 2026-11-12 | docs: D07 deliverable and final-report section 8 from published evidence (orders 769/789/793/797/801; review 8 |
| `3a5a80b` | `fe6eb3cbca28c5fe5b68d277a7404d8bbf866690` | 2026-11-13 | docs: Phase 5 threat model, R-B1/R-B3/R-X3 status, owner attribution sentence, 716->916 correction (orders 806 |
| `3fba7b0`, `3fba7b01`, `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` | `152dfdd31f88cfbc7e3a95a6eab82df84980cb5d` | 2026-11-13 | feat(embedding): add verified local metadata reconciliation and failure isolation |
| `4255f3b`, `4255f3b2`, `4255f3b2b1d0`, `4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3` | `a38e09aff0eabb669ebe9fb359e32d0d32af6fd6` | 2026-11-09 | docs: apply ratified 95a/95b ownership refinement (ER semantic ownership in every version; decision/resolution |
| `46f0428`, `46f0428f`, `46f0428f3a94d16a22fbbd1c514ae70c2610c034` | `7bea98864aab2b6c62054ccb852140a7474e1a59` | 2026-11-13 | feat(rag): add verified local runtime Graph-RAG slice (P9-L1) |
| `47c7914`, `47c79145`, `47c79145031883a05dde1c192923395282ed194c` | `b290b414d5424a5d72595d330cc743c08e8a997d` | 2026-11-13 | phase-07 storage-engineer: add per-resource load locks |
| `49a5297`, `49a5297f29abff9141c274c8c4ea14fe6b08b320` | `fbe5849bea2dbb84b488c0dfebf8df83b3c558b4` | 2026-11-13 | phase-06 spark-engineer: add local graph analytics and mapping byte binding |
| `4aec975`, `4aec9756`, `4aec975631231849e7604aba8d8812aa385e9c1e` | `05972f697c7c19f951547ccc580b057a46b18c96` | 2026-11-11 | phase-05: b2 local v1 pipeline bound overrides and the blind-package evidence (records 532-555) |
| `4b98559` | `b09fd83268523a74b695fa706467cbb473073d53` | 2026-11-13 | datasets: Phase 5 identifier and feature field-presence counts, offline and value-free (order 810; record 827; |
| `5146619fcde560ecb019e084b67965331248c9fe` | `c6e279860f487bd512c8bac9cc43462e41177d98` | 2026-11-16 | phase-06 spark-engineer: G4 resolved-pair policy, iteration-stats repair and edge-evidence R4 (local) |
| `5a410da`, `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` | `5b9febb486d31d269d921d6ebdc7b7ca990ea80e` | 2026-11-14 | phase-07 storage-engineer: add binding render and verify tool |
| `5b5441f1`, `5b5441f163056c37688f2c751fb3c18bf351fffe` | `c880520a173d31b17c0a3b246e4a8245dc9b7469` | 2026-11-11 | phase-05: A17 implementation checkpoint for researcher-resolution-v1 (P5: core/core212, hadoop, spark, indepen |
| `632801a`, `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` | `85cfafd78539f7c00ff17fade5421bcfb25f0612` | 2026-11-13 | feat(services): add local three-unit REST slice over P9 fixture runtime (P10-L1) |
| `6b9f5c9`, `6b9f5c9e6573b95f1bfca65a21f56f8847495374` | `8e2323355e80d3c8855d673aeca27b9619c46b97` | 2026-11-11 | phase-05: accept researcher-resolution-v1 (d537eacd) and propagate it: hadoop/spark ACC, DRAFT fixtures, refer |
| `74e1626` | `65fa1508d621273fb8477692ed80226dac2488b9` | 2026-11-14 | phase-11 test-engineer: add P1 independent local adversarial tests |
| `787ca35b`, `787ca35be35e4a3857b48924d12ad62a19bc8753` | `9a7a6323cc54efcc30792e03179929b491fa09fc` | 2026-11-11 | phase-05: 5A evidence records 228-499 and their cited prerequisites below 228 (P3) |
| `87010da`, `87010daf`, `87010daf4f4325385eded817f7624999021e218e` | `97fa36d8cfc03c2d0210accdc0785eefd9040aaf` | 2026-11-24 | docs: submission composition, video links, O11 outcome and extension note |
| `918a4ef` | `e52de449421d4d92290c04cbe2a6e61df8fffdf3` | 2026-11-24 | storage test: adopt the owner-accepted P8-P7 integration CloudDisabledSpec (F3 repair df0c88f5) |
| `96372a83`, `96372a83d1b65543f0aa18bcaacf2d25947b051b` | `714b8d2e57549b05346a3e5c77451e0792399ab2` | 2026-11-09 | phase-05: issue A2 Stage R for batch b1 (executed once, stopped at R1, consumed) and record the obligation-3 c |
| `97b850b` | `38b2bc0727ad0229a945443615a676d13d84ba7f` | 2026-11-13 | build: ignore the orchestrator's SD-14 pool/ directory only (record 882; residual N-5) |
| `9cc3604` | `b03d2dde1e54736633ee0bffbb0e3f5ccbdbf99e` | 2026-11-13 | tests: independent dataset tests follow the attested redaction and the sanitized commit IDs (orders 902; recor |
| `9dd4f11`, `9dd4f11ae5c3eaf6f1abf4079a59b4717c205114` | `508a514743808b1db4df5c04d196fd6d40fce90b` | 2026-11-13 | phase-07 storage-engineer: harden local storage recovery and validation |
| `9f63bc9`, `9f63bc91`, `9f63bc916a2192724549db55ecd6e703b416d356` | `a4985136a28b665197c920ceb1ac9900e5ada081` | 2026-11-12 | phase-05: accept llm-adjudication-v1 (a7f31b03), match-scoring-v1 (447f264a) and er-evaluation-v1 (514c0e01);  |
| `9fb9d5f0a02530a9badc79c62cc2668f0a33b37f` | `0d519ecba37f4b0a276de11030528593c8567b29` | 2026-11-14 | phase-07 storage-engineer: guard whole-run loads and resumes |
| `a57de70`, `a57de70e`, `a57de70e69205faf6b95f878f249bc3aaf2bf866` | `3ccc4e73c35108b38d5ec41f37536aa22f13d390` | 2026-11-10 | phase-05: A2 decisions D12-D14 (BD-1..BD-5, D13, guard BC-R4-1) and the b2 DRAFT issuance package (not issued) |
| `a7704c4`, `a7704c4e5d19df3fb52da5d06d8819d6b94c09c3` | `60a370564f8af12b2aaa56fabde67685dcb54fed` | 2026-11-13 | docs: order-876 decisions, successor-draft status, R1-R4 routing and publication provenance with the open conc |
| `aae84ab`, `aae84ab8ee287823b47f199c5adfccd0c8598e26` | `b4f7b55260f054728c044c83eb61c3d5c1c57394` | 2026-11-13 | phase-07 storage-engineer: add local pre-write collision checks |
| `b3e9293` | `05644d09621f2ae95e9e4df9a61412e2abf01a75` | 2026-11-24 | submission: docs, evidence, infra/emr-b2 candidate and scripts from the working tree |
| `b72fb18`, `b72fb18c`, `b72fb18c740606c88f1418c5ac3e791ac2f6757e` | `8bcd111f14a163440a3afd4b6961ee271cb62ee5` | 2026-11-12 | phase-05: match-scoring-v1 / llm-adjudication-v1 implementation, J10 decision run, pair review queue, SD-13 gu |
| `b8d56b0`, `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4` | `1f43a6726b0ea392806d0a403792113008b98777` | 2026-11-14 | phase-06 spark-engineer: G1 ResolutionMappingSource and DBLP mapping projection (local) |
| `ba0e1e4` | `4794765765d513f36bb5f5146b54855bbbee4d4f` | 2026-11-12 | core: additive GuardVariant evaluation for the EV §6 ablation and the DRAFT match-decision-v3 codec, both buil |
| `c2ee023`, `c2ee0230`, `c2ee0230c60f8bd6497934ecf9c06119c7eb3524` | `76f60d26225d29a122c784eb6402c243f4457857` | 2026-11-12 | docs: ratify SD-14 (variant 617a) - orchestrator authors and runs the EV development-selection tool and L3 sca |
| `c31f9bc`, `c31f9bc3a4c0ca750f055056bc73a635d3842f58` | `bd5021277a798a552272fb7e6d1bdbdaaa8cca03` | 2026-11-08 | phase-05: add U4 A2 OpenAlex venue-year local preparation package (DRAFT, not issued) and its review evidence |
| `cb40085` | `831551e08b0fde64615b820b477da96fe0264188` | 2026-11-13 | core: unwired DRAFT code updated to EI D6 / CF3 D7, both build variants (order 885; records 891, 893, 895, 898 |
| `ce9e030` | `2474bbbb5aa3b561e0d32e022a04d582f27f4fe4` | 2026-11-12 | tests: close A-1 - L1 re-reports a hit lost by masking an allowed freeze tool-source path (order 770, record 7 |
| `d672e2e`, `d672e2e45082cd3e7a8982d5b69b2bebf26c6369` | `0f2dfbbfab90c8e7048ed859608a3fbdbc4e5a57` | 2026-11-12 | phase-05: freeze er-evaluation-freeze-v1 (2ccedbb5) with SD-14 development selection, L1-L3 guard evidence and |
| `e0fb89f`, `e0fb89f7`, `e0fb89f71a22ee55f487a171bea2d64b4f332aff` | `e268f4a49390ecf107a172933fdbd46965d3d272` | 2026-11-13 | phase-07 storage-engineer: add local storage contracts and replay tests |
| `e5dfa84`, `e5dfa8458ea9fe54e6eecd14130eadbb9590390b` | `e28ec2a697ad211a42d09bc75a9c29629a5c0d21` | 2026-11-15 | phase-12: add reviewed local Terraform vector targets |
| `eed8da8`, `eed8da8ec816e5393cdbf1f3a089a803eecc8c29` | `93bb4c3cbbd7c6ec6dd079328cbe502dd4105dc6` | 2026-11-13 | docs(embedding): record P8-L1 acceptance and commit verification |
| `f32c206` | `de46b035bc8becc38bd654e37666473a40817091` | 2026-11-13 | datasets: keyed redaction attestation and attested-redaction consumers for the venue-year policy (orders 877;  |
| `f4771b2`, `f4771b29`, `f4771b29d61f7a14d4fd60b98971f00265a47e19` | `058c546ee8358c3193b29ef81c4e2d60bc427fdc` | 2026-11-10 | phase-05: obligation 4 — researcher-resolution-v1 implementation (core/core212, hadoop J10/J11 gates and drive |
| `f695d0c` | `b463ab3e0d7ea176ec669f02ff9ec7a360a52b6e` | 2026-11-24 | test: make the embedding ChildProcess drain lambda parseable by scalafmt 3.11.5 |
