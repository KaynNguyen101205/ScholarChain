# Phase 6 local commit proposal (orchestrator; PROPOSAL ONLY, not staged, not committed)

Prepared under the owner order transcribed in record 41. **Nothing is staged or committed.** This record pins every proposed path except itself. Its own SHA-256 is reported to the owner outside this file, so no file has to contain its own hash.

## Checkpoint

- **Worktree:** cwd and Git root are `/home/namkhanh/ScholarChain-phase06`, branch `phase-06-local-prep`, no upstream configured.
- **Proposed parent:** HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, equal to the last reported HEAD.
- **Index and stash:** nothing staged, no stash.
- **Owner pin:** `38-successor-tree-sp7.sha256` hashes to `57d0ef6a339d24c73839362c0dc78471b3c5699ee24d19be8788eca3aef96989`, equal to the pin. All 143 entries pass `sha256sum -c`. No file in the inventory roots lies outside the inventory, and no source file is newer than the test marker.
- **Preserved, unchanged:**
  - record 32: `6f676bc324dae0e997d7a1b7c4d2832667805dff527828e02771b4a9e706e7d3`;
  - the record-36 tar: `ae6624107c184cc8f531d19ea1bd3730e3dbb08ab9f2969822246728f3167afa`;
  - historical runs 60680–60691: all 1596 files pass `sp7-logs/old-runs-before.sha256`;
  - fresh manifests 60692 / 60693 / 60694: `a426c862d7a21b729b9f909d1f2c9000d9edc319694d588d7a6f752c76adb5b3` / `0f2bcd81c07509ec955bc6ce9309d1f752904db18beaf039954f77cf4a92de15` / `323408b24f3564f7b71c76f8d9059f631e2d352e27d1ff7a029989f6282f543b`.

## Scope

The parent `234cc8c` contains none of the Phase 6 implementation. The commit would therefore carry **the whole Phase 6 local preparation plus SP-7**, not only SP-7's 11-file delta:
- BE-1 and BE-2;
- SP-1 to SP-7;
- TE-1 to TE-5;
- records 00–42 and their evidence.

All of it is inside the owner-pinned 143-file snapshot, which is the reviewed state: CR-5 covered SP-1 to SP-6, and CR-6 covered SP-7 and TE-5.
- A. **Inventory:** 143 entries. 103 are tracked and unchanged at the parent, so they need no staging. 2 are modified. 38 are untracked, to be added.
- B. **Inventory paths in the commit:** 40 (2 modified, 38 added).
- C. **Evidence outside the inventory:** 98 paths in the default allowlist, plus record 42 itself, plus 1 conditional archive.
- D. **Excluded:**
  - ignored build output: `target/`, `.variants/`, `.bsp/`, `.claude/.last-test-run`;
  - session scratchpad files outside the repository: mutation backups, extract directories, temporary logs;
  - no downloaded data exists;
  - the record-36 tar unless the owner opts in (section "Conditional archive").

## Reconciliation

| Changed or untracked path set | Count |
|---|---|
| Observed before records 41 and 42 (2 modified + 136 untracked) | 138 |
| … of which inventory | 40 |
| … of which evidence | 98 |
| Written after acceptance (records 41, 42) | 2 |
| Total observed | 140 |
| Default allowlist (source + evidence + record 42) | 139 |
| Conditional (tar) | 1 |
| Excluded among observed changed or untracked paths | 0, unless the tar is declined |
| Overlap | 0 |
| Omission | 0 |

## Allowlist A: inventory paths (verification source: record 38 entry; also equal to the record-38 SHA-256)

| Status | Path | Owner | Reason | SHA-256 | Git blob | Bytes |
|---|---|---|---|---|---|---|
| M | `.scalafmt.conf` | build-engineer | BE-2: scala212 dialect for tests/adversarial/spark | `ea49f3915ee638008929173ffaeae2e55c25d3eef898fad93e42dfff198f0982` | `fc984f0f33d46024c127fe6b5f8edd6f73608e55` | 1182 |
| M | `build.sbt` | build-engineer | BE-1: tests/adversarial/spark Test roots for sparkAnalytics | `ba90219c2780f5fa4a9a538ca14dab029e4e2a472ce4588fd068fe2cd952c28b` | `f7264cd2b42d0872a2135382d0399ca18d51fb76` | 15966 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraph.scala` | spark-engineer | collab producer (SP-1..SP-7) | `abb9ada581df226d7d152e8188b777a1d7e3759c2c81f87d64bb011598d69f68` | `3690029cb8857ae34cad7d52cdb233b35aa281ad` | 71953 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala` | spark-engineer | collab producer (SP-1..SP-7) | `7f705024d3c22bd70bab3a82df7de5a2da530367c85b6f64948f5bdc2c0776fe` | `e4147dedc0b29e37d70083ddd7a4468d28c3b338` | 12171 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala` | spark-engineer | collab producer (SP-1..SP-7) | `cd2f00c19570ca20d9b24037860609c485d6c796f754cd4e43b4ee73772d3d31` | `4e87799020793019336d04da29d7512fca32d49f` | 12755 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala` | spark-engineer | collab producer (SP-1..SP-7) | `c374e75d6b7cb6e822861fc9c91e6d2d084ff7cc5e2df4f900b8b0c8b121fd40` | `fff2630b5f2f6135983b25a481a31263d2c3ede9` | 50591 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/ExportInput.scala` | spark-engineer | collab producer (SP-1..SP-7) | `778119f987ad91c4f572de838ac1e6f5226ccf98ddcc923e606832bbe195cef8` | `bd709e64cbb8c30ae49a718128ff6f2b8629eb65` | 3640 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/GraphAlgorithms.scala` | spark-engineer | collab producer (SP-1..SP-7) | `c71c0fbb93fdc56f67dd8b0c3d0b242c20fafb608060635afda2fe92c3881f1c` | `8f52ca4518e4d20c2bba6dbdd0dcab3c4bc9cd20` | 25013 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala` | spark-engineer | collab producer (SP-1..SP-7) | `1990cb42bd15437d4120b44794c3d42490e4b66d78f424d3a829658967262ddd` | `5ade2b8fb5cdddea7b849c760c587d650cfbc14a` | 9887 |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala` | spark-engineer | collab producer (SP-1..SP-7) | `9a1980878b4ac1ab3777699a755f22d2814ab890f3c397d48a68926759ba3964` | `83d899dcbc2572c0be95e35130d109a12fa2d86f` | 4864 |
| A | `modules/spark/src/test/resources/collab/known-graph-path-pairs.tsv` | spark-engineer | module tests/resources (SP-1..SP-7) | `fe86edc98e5145cf58e80f78fb1423ec0cdadb97945bf7dd46d3886c92c2cda9` | `f173fb875db676347b80af0c78dfa78726fc79b4` | 323 |
| A | `modules/spark/src/test/resources/collab/known-graph-supplied-partition.tsv` | spark-engineer | module tests/resources (SP-1..SP-7) | `95b6ad8bb101b9e847d1d0417bf8394b208cc8aed1419efcc1c7fc0962dc261b` | `ad73c28e3f4a114ab68e9eea1b3b34b25a5186af` | 394 |
| A | `modules/spark/src/test/resources/collab/s2-fixture-mapping-bytevariant.tsv` | spark-engineer | module tests/resources (SP-1..SP-7) | `431f09ad2ea539dfba3aa36d379bdd2f3b01d557b397238214d7f59c2bc17fb6` | `0f1deaa08368f8e10861ac682e36b645a7f0e854` | 3556 |
| A | `modules/spark/src/test/resources/collab/s2-fixture-mapping.tsv` | spark-engineer | module tests/resources (SP-1..SP-7) | `4954290f62657367d0d01631097d2726a4411e04d205a594e2c905d3bc51ebf0` | `41cecf3d0841498e3f14dc048a75f4d5d814c317` | 3431 |
| A | `modules/spark/src/test/resources/collab/s2-path-pairs.tsv` | spark-engineer | module tests/resources (SP-1..SP-7) | `895d1778580a2c84f814fbf3bccfbe2ca83e1bf864696f55d8a6fdeb2eee3ac0` | `84c50ecc791600a0a0ed08d9ae5193f7c9484b5b` | 405 |
| A | `modules/spark/src/test/resources/log4j2.properties` | spark-engineer | module tests/resources (SP-1..SP-7) | `40324754d6b4e38c07b7773df2d6be9b3626ea39ffc58ce186893d34149b704a` | `5a52fa1d4c509660d2536e9606773fd3a3bc7a0f` | 467 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/AqeOnSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `6b0e6b4e0b91b746e4019f315a5a465627e1cda30d5c51161ff41545101b5e1d` | `82171dbeb777be68086b651656ca0494b55a5632` | 4392 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/CollabGraphJobSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `5ef2f755ee67e06d7ea098779b4c88b360077b4bc5362464a4481cb2b6340b7b` | `1b46b209841d6d7294f5e75632756f1541184288` | 7120 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/CollabGraphLocalRun.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `1b57d67b5bb6c64cb581f5b5c2a0df8c7226d428073a2855bca1cc664343b6a0` | `c3843d00cb4f85c5e76056a547aec573d79d185d` | 5499 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/CollabTestSupport.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `4f1cedc0ea96b6f6ed34fa83037d1240040b2262a72439960d3fc1826c1fbcd9` | `dede4c0d37d0a872a3779634c3657acea620037b` | 16089 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/CommunityReproducibilitySpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `b5e3956782c4769e5749c28171bbbbf2b5d75e16d84b00ab0f2f280d42166250` | `1fa8aa1503b7c163b737a826665cff13d6b6f4dd` | 5262 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/FailClosedSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `9db73496a193ad8d7cd355a1105a5ad80b356d0650ea27caa7ea10cefa923149` | `c6849468d93fe90e878c3af41f007ca4d87f88b2` | 6083 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/InputIntegritySpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `6618672eda85f464b9f47a388bb181bc83f0a1f342ae0b4c055701243feebde8` | `83a223977bf03eb9a904f3e4fbace7a11a5ea65b` | 26639 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/KnownGraphExpected.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `11c966eef2bcfcb2874b949b8897da3dc913e7a4d1f417a99ffcfcb7e4d0cbf3` | `6f27c8fe18d370c514b8483c9bf7e5ade80c8911` | 7967 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/KnownGraphSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `afcd933a5a1336213386541ac2a72f18b4246bcffab6057ea08071f2fd9d3143` | `01cccb22159307a7f8a37801738a844eb5ce06b4` | 20306 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/MappingContentSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `220eac2441c90577a912ef127868394840db2e319361835c8033271857c3ccea` | `9b7f03a2b8ef5cd16e4e053fa236b7e750c0b7f8` | 28389 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/NoCollectSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `a56debe9c1fcac435f58388ce558ab5356adcd6713e4fc7fb3d5b785d36cd5ff` | `6a9fa34fbaf5ef49974f855dcdbe706cc5f37291` | 7080 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/ProvenanceRulesSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `96e48575dfa1459552d96cfad311e19abcff2a35717f714fd91b527e3dcded91` | `6b605f62de6197e6f888c8293e22d1435c812eb6` | 4774 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/ReaderHardeningSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `fdac17c769b116acb664573cf6c6d1748bd40c8b57482a7b6f48ceb5d9c1bc61` | `d6e7da0e2b9ebe7d4eb9e6fe2e2ff56ac841da5c` | 20790 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/RealInputGateSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `cc263eb93e53c05a273a2d8dbb1bb4cda9e6d77156fb325cf888fb7b3dd58ce4` | `5d1960ef9f0f696210fe248539da8015d46f0f53` | 4385 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/Record02Checks.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `0e83d1293ef037d28510eb4d948db0d8a692a9df252d5313117349a0762a6bb2` | `30f3c99ef302cbc2541b65537d87d53dbc723d43` | 8997 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/S2EndToEndSpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `870bf9b27d4532de45e3aca980f92f666fbf1b30444309f2516e299ee1f0b0b7` | `56e1895597064fd93c04e21d63e6499abf4416ac` | 10256 |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/UncertaintySpec.scala` | spark-engineer | module tests/resources (SP-1..SP-7) | `0f826c17760f96c1238ad5c5391e06e197086d953747a59d535c55f3b997ee64` | `12d108cae52ef2d5f23cbad3790052a5a0ee0c45` | 10186 |
| A | `tests/adversarial/spark/src/test/resources/te1/oracle.out.json` | test-engineer | independent adversarial tests (TE-1..TE-5) | `be00cbeb241eb2b55ce413d427e1dfc0c0ca752549a5148446fb450bf8b58174` | `6eb465d88b9b87c3ca7c0ab6ad1518768912c847` | 8822 |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1AdversarialInputSpec.scala` | test-engineer | independent adversarial tests (TE-1..TE-5) | `ed028eb6e02a1664e50d43113799d4de1e8ffd81c55fb989a6f539cd21761358` | `4e43fb45e7b83abc619b052dfc3bbb519cecfff7` | 17011 |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1CoreFixtureSpec.scala` | test-engineer | independent adversarial tests (TE-1..TE-5) | `748dabd27133eaae0411ebdd3155060d4ca096f3822ccc93a6d1e5a82502fd06` | `2fc345f392ca77fd6974a4a4e559aa2099948aec` | 40118 |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1MappingContentSpec.scala` | test-engineer | independent adversarial tests (TE-1..TE-5) | `887078f34838ad686a08a253b90186a2b3f3f1f0010aecf30d33b3ed7920c9b9` | `a729f07bc4e2c5749182c8c139ef6afa0982d611` | 43357 |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1NewGraphsSpec.scala` | test-engineer | independent adversarial tests (TE-1..TE-5) | `4ffecc470bd0cd180fda28e5810c580724fa332d5eb2eb5066c8282ad2f14c7d` | `343301befe95864514eaa0dffd2c35ccdbef7cda` | 25571 |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1ReaderContractSpec.scala` | test-engineer | independent adversarial tests (TE-1..TE-5) | `da3133fc51c2de8abe0476485cf9f10eff7f13a3bfec2b8a4feeadeb1bc053fa` | `260683362373e19996180e4c3d16f5887fe9a997` | 37033 |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1Support.scala` | test-engineer | independent adversarial tests (TE-1..TE-5) | `178e024dea3071e1556dc2c400a148655d50ae4893da96ba754ca3664a574e36` | `50bd23b1d0978d77baa8b207dea1ff4105d5e70a` | 12813 |

## Allowlist B: evidence paths (status A; owner: orchestrator, human-owned evidence; verification source: pinned here)

| Path | Reason | SHA-256 | Git blob | Bytes |
|---|---|---|---|---|
| `docs/agent-runs/phase-06/local-prep-01/00-order.txt` | order/report/review record | `c87a6a7ad47857478a7a2019792095651082b2e79aa7b0745f2d4543537c8157` | `12e39ab30106e7a70de63aa01bb8f1ec18edc451` | 12430 |
| `docs/agent-runs/phase-06/local-prep-01/01-checkpoint-and-isolation.md` | order/report/review record | `c963f0949eff27ba7823ece26f413590d430a4ae98892643b110c3001a2e0e92` | `62e2f74e26b2db0c8467593d63237338b26d5f0a` | 5401 |
| `docs/agent-runs/phase-06/local-prep-01/02-expected-values.md` | order/report/review record | `4bb7f90bec6c57c14cc4eee7002fa917fce8488a37f4628b092950d34a88ab15` | `b9cf845156ea813311b9f3f3e02605702bf0b112` | 7145 |
| `docs/agent-runs/phase-06/local-prep-01/03-sp0-spark-engineer-report.md` | order/report/review record | `7130d749591739f37af6e59d38508da23c16e02b7c7be38c6a727ecb4d55d187` | `b806c49609a7edd3a2d845898751acb279c16715` | 11818 |
| `docs/agent-runs/phase-06/local-prep-01/04-integration-dependencies.md` | order/report/review record | `c9535833f5aafb864eb2f5922cfb03ddc2b437d8b9ad1c0d9b953bd51ff293cb` | `8f4c649fd824a1b4e9c944dfb55302cd6f2706b0` | 4511 |
| `docs/agent-runs/phase-06/local-prep-01/05-continuation-order-for-worktree-session.md` | order/report/review record | `8b54ee5a4bb714d4686aeeb450f3ec8ff00eeed54a81b57375e6f4b2767a3b52` | `8988e6833e9c4a52e1f1fc00c14a0efb404f533f` | 3710 |
| `docs/agent-runs/phase-06/local-prep-01/06-baseline-gate.md` | order/report/review record | `68b52663d55bb31209cb383e755288301200c36786ae957f3d2b15e4bf4ea902` | `db8e90e1eb4ba064082e165e0df900640f9000d6` | 2505 |
| `docs/agent-runs/phase-06/local-prep-01/07-human-continuation-order.txt` | order/report/review record | `19d781288b5928fb746924d5557a90a13a7fafd07be5ec91fb2f7647bc4f3e1c` | `4c2142142298087ad8a0dff0a980ee2191b39d3b` | 5423 |
| `docs/agent-runs/phase-06/local-prep-01/08-expected-values-addendum-w7.md` | order/report/review record | `82d74e048625473bd03f03084f107fd61b9d6937c4eb0040d00a6fb673824140` | `3b0eea84e2a52aecb0012d113f63e14bbf987c27` | 2219 |
| `docs/agent-runs/phase-06/local-prep-01/09-sp1-spark-engineer-order.txt` | order/report/review record | `901b6be70aab57ab95ceedaf29b1731992984a1c4f94de5f4d063b3e7816c623` | `8d7b4cf7a1840c5240147a90f964c5ad586018ba` | 6399 |
| `docs/agent-runs/phase-06/local-prep-01/10-write-path-finding-and-be1-report.md` | order/report/review record | `a1ca4f5a1b747d2bd7cc6b86106da17157fc6afab42a7034645366f9b17a9368` | `4460e17e65d670149f394231bebbbb8eb390c76e` | 4295 |
| `docs/agent-runs/phase-06/local-prep-01/11-worktree-session-verification.md` | order/report/review record | `8877baa525a38bea019a0da2d6227be966a91457a02d8619e57bfb4354f27afb` | `32a48fbc3daef716da066eae13ed0b733d0b4713` | 3032 |
| `docs/agent-runs/phase-06/local-prep-01/12-be1-reissue-report.md` | order/report/review record | `53edbd4d358c64ef5ecfa4962193df630dbe7e74d4e8e431cdaef20ce039494c` | `2056fb6c7183f5910ce44cb6b55d4012bf18dbf6` | 2412 |
| `docs/agent-runs/phase-06/local-prep-01/13-sp1-report-and-record-08-erratum.md` | order/report/review record | `43640ae3fc6b7423c2967c0c6eeaa99a3faeb341315e330ab417c5198d7a1fc5` | `21bb4267fb654a4b294c972586a3aa4b0d5797fd` | 4647 |
| `docs/agent-runs/phase-06/local-prep-01/14-integration-dependencies-implemented-cli.md` | order/report/review record | `de08428c7d0442936cfd1d900ded649e5c7a53e5dbe35190961461d53c605132` | `c56bdb195bfbf5932eb90863bd6fc553510e670b` | 5765 |
| `docs/agent-runs/phase-06/local-prep-01/15-cr1-review-and-routing.md` | order/report/review record | `0874b6dd449f84ddd165cd31d2b88517c1d790e1144e1f480a49360983aafcbb` | `46521324d373509eb1247b408daf65baeb176fbe` | 5456 |
| `docs/agent-runs/phase-06/local-prep-01/16-te1-report-rulings-and-record-02-erratum.md` | order/report/review record | `e770bc1d171037cef98cd328dc8856471f87a8d0c0525e67461af6d0af4a37f2` | `cad8307f8595e585247a18dc219230e4de4734e9` | 5075 |
| `docs/agent-runs/phase-06/local-prep-01/17-sp2-spark-engineer-report.md` | order/report/review record | `58ea0abd9acd192380a6f39673a0c7f4c6c4a61349da89b0381d8ebce8ba6669` | `9fcf10cca3934ea0841dac8e93da0adb25d6a33a` | 14189 |
| `docs/agent-runs/phase-06/local-prep-01/18-sp2-be2-results-and-next-gates.md` | order/report/review record | `c29297442c4db58b049889738567afad47ccdd5339153ada0ffaeadc1272238d` | `f0ec9bea1c775153eace016bc5b2f50b5fa3f4db` | 4524 |
| `docs/agent-runs/phase-06/local-prep-01/19-cr2-review-and-record-18-correction.md` | order/report/review record | `1d385e9b36bdab3c6fb1626b280ad6595dea2ad5be29323f960d6e59fb315111` | `7907ae9b69161a5445dba0840d011535ea92d8d2` | 4340 |
| `docs/agent-runs/phase-06/local-prep-01/20-full-check-and-status.md` | order/report/review record | `b16da20e1c45aab959f2ec983b93c3247392eacb04bb2882052e5e3694ddda34` | `6bac676a4688f9cbfbec749206fde151a7fd3d1d` | 3499 |
| `docs/agent-runs/phase-06/local-prep-01/21-human-continuation-order-2.md` | order/report/review record | `53005e23e07f64a0390cd2f0d54179f986b607b328e2580eac969ea18719d293` | `f7ee67648b9feabdf473bf381a6390b1e97b3b44` | 9394 |
| `docs/agent-runs/phase-06/local-prep-01/22-integration-ledger-corrected.md` | order/report/review record | `fd049673094834168f407a0db9449becc84d2f0b46a935440075f494c60f69f0` | `32b2315f73f17af0eb8f2d09d7e6f65ba3895f0c` | 7808 |
| `docs/agent-runs/phase-06/local-prep-01/23-te2-reproduction-and-sp3-order.md` | order/report/review record | `fa99ab4419251d623ee15fffd54988f0bb0fbe1e4c20fdf9b14cbc6a431e8d56` | `fcab6961702e79903cd46d827e8aa11e84bfe098` | 10484 |
| `docs/agent-runs/phase-06/local-prep-01/23a-cr3-frozen-tree.sha256` | inventory/integrity evidence | `855a8e285e21213b0841260a42a7ffd970d4bb42e54f95130f13af26ba15a86d` | `5888f02ebdd719700684fe163b9124bc914faddf` | 19808 |
| `docs/agent-runs/phase-06/local-prep-01/24-sp3-spark-engineer-report.md` | order/report/review record | `ad652f8714b07aa598e6a91a330223512bbcd1d57e37d18b52bf70298fa117a9` | `17d5cd5998ab5812c6af922e56e284e52647cae5` | 17877 |
| `docs/agent-runs/phase-06/local-prep-01/25-sp3-te2b-results-and-finding-dispositions.md` | order/report/review record | `8fcecc8aec2313e59d14c21a14124eda04767f946d907b5b3a42a1cbbddd8e0a` | `214d0ea50f058d42da2f0c4c6db2599f35503d49` | 7174 |
| `docs/agent-runs/phase-06/local-prep-01/26-cr3-review-correction-and-sp4-routing.md` | order/report/review record | `431c1dc7aa35d47dd0b626a8c7d15ecbd88e827d53ad5fde89c49bba13c03308` | `637361bcc5e71a60b54acb36bb8737cd7b0db423` | 10329 |
| `docs/agent-runs/phase-06/local-prep-01/27-sp4-spark-engineer-report.md` | order/report/review record | `e3b0fafe9d99b28222ac1c2a17e72e591b8f5b7c876504d18325c9ca27cf5984` | `f869a4bc0769440a3164a095be335a44d0061df3` | 14958 |
| `docs/agent-runs/phase-06/local-prep-01/28-cr4-review-and-sp5-te4-routing.md` | order/report/review record | `dfebdee9821383b9dc2a9987d55b7077175d0d339cc87ccb66f2ecfd84a3539f` | `9c7ea974039994a14771047acaa8f9b5318f38b1` | 5994 |
| `docs/agent-runs/phase-06/local-prep-01/28a-cr4-frozen-tree.sha256` | inventory/integrity evidence | `2deb29737050807733e42c4dbc614d1cf79e381135e70c989b3f871a81880c66` | `786eb2a1749d74e3220dafac3dde6dbfd9794212` | 19955 |
| `docs/agent-runs/phase-06/local-prep-01/29-sp5-spark-engineer-report.md` | order/report/review record | `ef0853bc86beaac8af7a0d054183acf31636d86afc80e4ac5d8dd65bd705997a` | `329d62770656e461bccb7e47637116ab9645c2dd` | 12070 |
| `docs/agent-runs/phase-06/local-prep-01/30-te4-ng-reproduction-and-sp6-order.md` | order/report/review record | `6e4fe0587daa81bda4fb118e2d68d6120d7349eeb20e07f43fbec6934e17d254` | `0e637a46007eb0c623ee33b248ef3cb970541dfb` | 3789 |
| `docs/agent-runs/phase-06/local-prep-01/31-sp6-spark-engineer-report.md` | order/report/review record | `0fbd40bf0c942665ef91cda9f4245927df407ff6a0a03e6b79c11617af7898c6` | `667cd717e480f6284add517888e0b872eb975cc0` | 11295 |
| `docs/agent-runs/phase-06/local-prep-01/32-frozen-tree.sha256` | inventory/integrity evidence | `6f676bc324dae0e997d7a1b7c4d2832667805dff527828e02771b4a9e706e7d3` | `387a8932705553a8cfa486f70e0daca1102d231a` | 19955 |
| `docs/agent-runs/phase-06/local-prep-01/33-cr5-review.md` | order/report/review record | `ecd5f8287cbc72df6acfc1ba24103227b547f2747f739cbf3b68291371bbf715` | `f83ac1c4d000322e00809e1d79edf934c862d463` | 3516 |
| `docs/agent-runs/phase-06/local-prep-01/34-final-check-status-and-handoff.md` | order/report/review record | `d10c82d3b808a7b976474c72541bcd0f81e5b2c35a994ff86d4b26ce00222fa9` | `7af7020e3675e6eee916b25dc4ddc0a5e496f3bb` | 7720 |
| `docs/agent-runs/phase-06/local-prep-01/35-human-order-sp7-mapping-content-digest.md` | order/report/review record | `b4dfef284f28ce23cabbe99b4e0a9752d77e3d6197c62e793243b3ea45ca36ec` | `2f42f5712f487a0419b8bc2a7037247515423701` | 7272 |
| `docs/agent-runs/phase-06/local-prep-01/36-sp7-owner-order-refinement-and-pre-sp7-archive.md` | order/report/review record | `6f95e589a7b075f08ed01e6d625d275638b078802a61982b3c806bc533d7eebe` | `0741a3f7949c876c90c0767637ab716fbcbf451f` | 3047 |
| `docs/agent-runs/phase-06/local-prep-01/37-sp7-spark-engineer-report.md` | order/report/review record | `71dd3b224728752ccecdec4e7c5c75c58a45904d946c2f24a45e4f6a743c1049` | `8a1f7ccf95ca06eeaef65f4a36d834ad1ea53896` | 26271 |
| `docs/agent-runs/phase-06/local-prep-01/38-successor-tree-sp7.sha256` | inventory/integrity evidence | `57d0ef6a339d24c73839362c0dc78471b3c5699ee24d19be8788eca3aef96989` | `be727a9d9e928541eb49427a0822f08695bbc62f` | 20555 |
| `docs/agent-runs/phase-06/local-prep-01/39-te5-and-cr6-results.md` | order/report/review record | `0595063982a21b34587f9b6091a1224bc22d294ca16df21c7de164881ad2d7df` | `3edbb77af628d1e909c99fed2d6abade02b41102` | 6428 |
| `docs/agent-runs/phase-06/local-prep-01/40-sp7-final-check-and-handoffs.md` | order/report/review record | `7c75bec600f9596ddf948f5a752eec37c131283db89515eacae7007aad1d1595` | `991b65a6d97adb4c97ee0b82ef6b6e48a10a6c85` | 4948 |
| `docs/agent-runs/phase-06/local-prep-01/baseline-check.out.txt` | command/test log evidence | `da1fa877c861c17580fe4c3fa1e646c75166c61a13c8f5caf7e386592463e909` | `191409d5a47d2b17810a52c974f7c6ddbaaf212c` | 5294384 |
| `docs/agent-runs/phase-06/local-prep-01/full-check-1.out.txt` | command/test log evidence | `40714e0ebddbae7d2d460f0a63d70e0bc72542b0007072c314697eed2e6d463f` | `150904a832392c44f448a036c046bb002048e514` | 688636 |
| `docs/agent-runs/phase-06/local-prep-01/full-check-2-cancelled.out.txt` | command/test log evidence | `94e0646c2f59c6b04dcdb131f1297392b1830f9e793c5a4282c25491afc8213f` | `c834cb0982bd8b810b6137f4dfc3f9dfd0407341` | 546056 |
| `docs/agent-runs/phase-06/local-prep-01/full-check-3-cancelled.out.txt` | command/test log evidence | `123cab19b158414084caf533f33eec369acad63b420367541e3e96fbdc5c5d72` | `2a352119da84a9ea37dfc1deee473a7c8e764dda` | 616698 |
| `docs/agent-runs/phase-06/local-prep-01/full-check-4.out.txt` | command/test log evidence | `bf733388209808ceff6bb8883cf843ef1223571d507a8df4d9395916a45a1f75` | `29e812e2db1b2e3fff7841a86a43134a782da966` | 700956 |
| `docs/agent-runs/phase-06/local-prep-01/full-check-5.out.txt` | command/test log evidence | `f0b20675231f5979f5914a7e763c9bdc3cbe864771151bdb861a40e900cbba6b` | `b39823f3c21da899e89a2169ebe50d8c86e8d652` | 705321 |
| `docs/agent-runs/phase-06/local-prep-01/oracle/oracle.out.json` | independent expected-value oracle (record 02) | `be00cbeb241eb2b55ce413d427e1dfc0c0ca752549a5148446fb450bf8b58174` | `6eb465d88b9b87c3ca7c0ab6ad1518768912c847` | 8822 |
| `docs/agent-runs/phase-06/local-prep-01/oracle/oracle.py` | independent expected-value oracle (record 02) | `670b0786dccd2fefb9a95dafbf59bb103fccbd0582f9f55fcdba0ad978868acc` | `08291427ff96010ef8b4561f508f7dbbd0d5ddab` | 4753 |
| `docs/agent-runs/phase-06/local-prep-01/rerun-2specs.out.txt` | command/test log evidence | `31a7804d139c029c3a4c7d300892a9516655f2cebab9f981c0ffbfc92ebbba7b` | `ae741abb35d95ecb5ebdb1dd1f998afd1edabd62` | 2500 |
| `docs/agent-runs/phase-06/local-prep-01/sp4-mutation.log.txt` | command/test log evidence | `9ee9ef237e808707646015755d9acdeebeebc7a2675d51cbc80a8575643bc271` | `cbd7dd21fe4435ac1705bb149859e7cc1f6f50ad` | 5242 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-gate-fmt.log.txt` | command/test log evidence | `89b18162c1b64f24adf02ecd1161044aca4b21493c6c0a78ef11229d8ebefe4a` | `a71c4274dbfb977c8be5923cd31e9ff7631a491e` | 782 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-gate-test.log.txt` | command/test log evidence | `edfe7966073456ae05537915a2a07f8121d40fef1cea9929c349d7670524eb47` | `8e82c01343397b6164b539214e868d05d8b30bd9` | 86141 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-mutation.log.txt` | command/test log evidence | `d28cd06f366707702b6697dcfdaecd28e18d4b6027d83892273553ea07f1e2cf` | `0a6a919266d981b81b02bddd585a3731019fdfa4` | 2017 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-runA.log.txt` | command/test log evidence | `4d92f74123e45cd37b37b8a47e807862ce2f0f8eb9e33a1e89d685228d4e475f` | `e449b2a33534873ab972ff061c2a5e68c159c954` | 2070 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-runB.log.txt` | command/test log evidence | `cad28f4f06f0e54f56aad10e2a9541e8d31a9a7bf1e463433cc623ca1af513d6` | `847e7601e9ff68a46ca7d9fbac86eb6e3ac74258` | 2060 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-t1.log.txt` | command/test log evidence | `ab2c2e4997674c693937f2534440e680b2236f47d67fcc0d3d0fe6ae594c18b6` | `bdb99e31d9d8c7cf6f49e6ba3909071f2b74246e` | 18601 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-verifyA.log.txt` | command/test log evidence | `d6a43a8af5bf32bd0c8779c301554482866665f3bf8ec61184e4eebf7057131a` | `1a4605ac41ad6ea0d4e68f15022b92626c51850f` | 2450 |
| `docs/agent-runs/phase-06/local-prep-01/sp5-verifyB.log.txt` | command/test log evidence | `5eb4c942254c34481ff49ac0665b078a72b3c492bb53b0e45352339e8eb7b678` | `a7f3484b2de0fea9a66c78b7cfc3b47b3d54f76d` | 2385 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-gate-fmt.log.txt` | command/test log evidence | `004a2012ffa6dc88d0f07b87622b1b143db0e8f327f123933e2ed842149d2103` | `482b0d206d328a97e65538f078247632c109420d` | 780 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-gate-test.log.txt` | command/test log evidence | `82f032dcab222fc9b06a64c1d2bceb0ecc17f4a8ff6825ea9edb0f54f7bed9ec` | `47d9fd8d6ece1f1259e61a1a99511a524048a9b7` | 88989 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-mutation.log.txt` | command/test log evidence | `b2a5184a4c7be860d0bad7eed0ebcc1c6b858cef07d1ad6072c1293082e3f43d` | `d529f15f25eb886a7063053e895fa631c925d444` | 2535 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-mutation2.log.txt` | command/test log evidence | `d1b131519958a1efca527ca55717a945f83ba49e8591d8048e499fc64271a9f7` | `cd56c56becde8c189355908546f1ce15aa9316aa` | 2560 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-runA.log.txt` | command/test log evidence | `17463cae838972f717187afd90c919fe6877cfe2d81041eb306a3596c69e603a` | `1e78e21af30b94328232f5b0bc6f3e122d15e472` | 2069 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-runB.log.txt` | command/test log evidence | `7f30f1c2041ea60a2f14cb3c6840c48a511d76889ea59586745b387faa8dba9a` | `c602bf81b7a9091463928fce62adc6b2cc3cc0a9` | 2059 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-t1.log.txt` | command/test log evidence | `54a55d85b2c5eb348dd575016b01a983ca8c31f4d2c1e53b6618e57b23d62120` | `11e6852d5cbb48ee7beb273713e4555fd89287a8` | 13495 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-t2.log.txt` | command/test log evidence | `007126828df16840100be9678073acee814d3395b2374fc8b45f46a5c95f45dc` | `bd11ecd40123d5da7f181a8bf26d5f172f3c919d` | 3859 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-verifyA.log.txt` | command/test log evidence | `51b35df85c24cdbbc7641740369bb4957d8c5360422cf9f17f6313d703b7a4ea` | `3f4c80684a94d8678b23fdc4b61c6d4058b381da` | 2449 |
| `docs/agent-runs/phase-06/local-prep-01/sp6-verifyB.log.txt` | command/test log evidence | `47de8cb276ecd5387ea3eef59ee4bb012744c22293c86f51b2736da93fb0b815` | `feec10bb82a9e13e8945ea563e5cf489257c8328` | 2384 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/old-runs-before.sha256` | inventory/integrity evidence | `f30e0ad7a694562e91eb51709867e756b80300b6e5d40e7fa6302a2764676a8d` | `93499c366c46b3ff347aa78578d9478d0ba879eb` | 305226 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-compile1.log` | command/test log evidence | `a34d0cbc2653910310c77a61037dfc43255dacbf3d64842903307087e916a3e4` | `ab039db98d26e05a4f3b20360795b286ad24571a` | 2851 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-focused1.log` | command/test log evidence | `5ef93250a66373f76561163600d07bf5dbb8c27157fc58a4703f0c142b5c3e1b` | `ce29252d8affe32322d0fb1b37df228fae651e7b` | 104307 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-focused2.log` | command/test log evidence | `820114f8333967bed0571ba657b399b3a3a82960631484f5179ef69f4f5d54ee` | `d0c8020568542dd2239a14f1a8c45339cf12ba0b` | 4117 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-focused3.log` | command/test log evidence | `8d22bd80d95f43a486492751f203a6fde571cc3dba4409aeafeed0439c08a2b1` | `6bdf9fb47f8a28599406a8e8c6ca8183bab96f45` | 3796 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-gate-fmt.log` | command/test log evidence | `46dbd68b01885c99c6e7ac7abdd43006223b5a3bf4b82712f481299f53067b7a` | `991850cd3c3b1dbbf1425a32012ce81bee882861` | 868 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-gate-test.log` | command/test log evidence | `f398f254450b5233af914e6c29203a1725c827f974ce5d0cf436a3e676670e20` | `eea5585bb0483096813db274fdce15dd5f9b2799` | 90198 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-mutation-m1.log` | command/test log evidence | `0706008aa8140b1495274f92cbdde1b1919e866ff109f7fa3dde9352a9d88cbc` | `6e30fa6455924c98241757250bdf09e3b629adc5` | 2855 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-mutation-m2.log` | command/test log evidence | `d836b8381c1517ca55027c763cfe20c0b4d81a4885cbf8b49d0a8352a542d1d3` | `c9077ebfaacdc7e29b8ab54b04a0ce80e28d163b` | 2682 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-runA.log` | command/test log evidence | `6bf72270f1e118d8cfa8c3f79a3340c51b186315c5d384631f94e27e38fe5f38` | `56a5e5401c361a25d5129a3d436e6cc62c258feb` | 2062 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-runB.log` | command/test log evidence | `b300e22897387f2e4a408ea6d9b61a61e63c115e040c3e984df73d90e7116a9a` | `f73aff8170911aa8e5826107d859d6c3e150b5ce` | 2064 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-runBv.log` | command/test log evidence | `fc16ffa709cdec5e6724f16c526d0a24f18bdbdfbd70ba9e4567808e9b3005d7` | `b9481c89f58397e5e8b48fc7367fb88063324c60` | 2076 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-verify-v0-60691.log` | command/test log evidence | `64982a5a070ac0fa478e7cf29d6ddbd11c41608a77fa5ce536397f40533a39e7` | `b48423e566a8fb1d3bf01d5695d36471a220b053` | 2496 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-verifyA.log` | command/test log evidence | `75002885cb372ac3d75b9119bc15b4398bfde7e08f9ae9973f9b188a3465f79a` | `3737a6d3cacb240dc02677092fd3d55fabcd2a34` | 2520 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-verifyB-cross.log` | command/test log evidence | `2e925e4e04afdc02cab72cd58846505e5028def1b6af3d60f477715b3ee942c1` | `faedfddc1d0fc853cfe5f6d7559ef26e42d5edfd` | 3090 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-verifyB.log` | command/test log evidence | `b4f4815ff2774e71836cf204a0047049453293c6ae8c2b68d8302a9e3b2b2908` | `ea52eb0279dec57c6f73e488a5d3d52eafd6cc10` | 2847 |
| `docs/agent-runs/phase-06/local-prep-01/sp7-logs/sp7-verifyBv.log` | command/test log evidence | `7a85485cfa752aac1e99a28a355be18c5f52c0414d2db033add168ec578cf206` | `b078d035200fa3e7b9011e41b87644b8fd6bca82` | 2871 |
| `docs/agent-runs/phase-06/local-prep-01/te2-run4.out.txt` | command/test log evidence | `3d3ebda3d822c674d9b7f5f2d389ddac8f9203e89a3010fb4453d163d1d18680` | `811ed3f97509efe9a449004e269d1e60d12a4cbc` | 15927 |
| `docs/agent-runs/phase-06/local-prep-01/te2-run5.out.txt` | command/test log evidence | `04373a0f167aae24679c104a93e4fed2325b992623fb83a9e089dd3a33627df9` | `3f8549cd9b52b326365fcb01ccfdd9a23055a443` | 13760 |
| `docs/agent-runs/phase-06/local-prep-01/te2b-run6.out.txt` | command/test log evidence | `2b05a0405d72ff567ceef8eab79aee9b56a3e4778ff820b6d9cfafef582e36df` | `e546fb6f86a8444dc1de357847ced93026f042e2` | 13369 |
| `docs/agent-runs/phase-06/local-prep-01/te3-run7.out.txt` | command/test log evidence | `e05884ae5b3b5f97c69e2bff59eaa910e59a3e91f2cd73920c9fde5368460a08` | `1bcb2bfd67a37e280e7b7d5c59d4430d15bd0ea4` | 13638 |
| `docs/agent-runs/phase-06/local-prep-01/te4-run8.out.txt` | command/test log evidence | `6a6e2fb4787097972397eef1ffa6c1ceaae16797047d90861fa7bee884699c2a` | `a687e916619bb238957aa8207b59c0d5b40c4c72` | 14508 |
| `docs/agent-runs/phase-06/local-prep-01/te4-run9.out.txt` | command/test log evidence | `4429c13e49f27781729b674f917d426e2eb4fc07ac7226fc87ba9d22a8476ef9` | `b84df4f5665e08d00b7f85590fd051d6a5840d10` | 16123 |
| `docs/agent-runs/phase-06/local-prep-01/te5-logs/te5-compile1.log` | command/test log evidence | `f99de246cbadec67b50fb2361abadf5df8b806bff79c1737d0187710e00f8326` | `7fe3c3639c98cc9aef1afe876344cd48b12bfa3e` | 580 |
| `docs/agent-runs/phase-06/local-prep-01/te5-logs/te5-focused1.log` | command/test log evidence | `5e17eb6ffecc150d28d661b550820699f6c91756fdcdb13cd5d51b2591c47bfa` | `83bb76bd66c6d81665e4ab8acc1ff551d066019c` | 3965 |
| `docs/agent-runs/phase-06/local-prep-01/te5-logs/te5-gate.log` | command/test log evidence | `ffff404f21544ae3fdb11e93c0eb8163943118a6a8c8071dcf0873c4705cd28d` | `8ba5d27658bba4959b95831251d5851673587fc2` | 18677 |
| `docs/agent-runs/phase-06/local-prep-01/41-owner-acceptance-sp7-local-producer.md` | order/report/review record | `aa8f76240e31746bf33ec4763843e173204acbbfafefa2832bad9b40645074f5` | `9985b3d246dc68f8e9d08ec354597933eb39fe85` | 5787 |
| `docs/agent-runs/phase-06/local-prep-01/42-commit-proposal.md` | this proposal | pinned outside this file (reported to the owner) | computed at staging | — |

## Conditional archive (owner decision)

- **Path:** `docs/agent-runs/phase-06/local-prep-01/36-pre-sp7-source-record32.tar`.
- **Size and hashes:** 1218560 bytes; SHA-256 `ae6624107c184cc8f531d19ea1bd3730e3dbb08ab9f2969822246728f3167afa`; Git blob `55b4e5e949e897e31551cde291d712f6c0ed6b40`.
- **Contents:** an uncompressed POSIX tar of exactly the 139 record-32 text files, so it compresses well in Git.
- **Git policy:** no `.gitattributes` and no LFS; `.gitignore` does not match it; a tar is already tracked at `docs/agent-runs/phase-01/repair-03-baseline.tar`.
- **Why it matters:** it is the only in-repository copy of the pre-SP-7 bytes that CR-5 and full check 4 verified.
- **Recommendation:** include it. If it is declined, it stays untracked and is pinned by records 36 and 42.

## Size note

`baseline-check.out.txt` is 5294384 bytes. That is larger than any agent-run file tracked so far (the largest is 1.5 MB). It is the only log of the failed baseline gate (record 06). It is included by default; the owner may drop it, in which case it stays pinned by record 06 and this record.

## Later staging plan (needs separate authorization)

1. **Re-verify before staging:**
   - `sha256sum -c 38-successor-tree-sp7.sha256` (143 OK);
   - the SHA-256 of record 42 equals the value reported to the owner;
   - every SHA-256 above re-hashes equal;
   - nothing is staged; HEAD is still `234cc8c…`.
2. **Stage the literal list only.** Write the allowlist NUL-separated to the scratchpad, then run `GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=<file> --pathspec-file-nul`. Never use `-f`, `-A` or directory arguments.
3. **Verify the index:**
   - `git diff --cached --name-status -z` equals the allowlist exactly: 2 `M`, the rest `A`, nothing else;
   - for every path, the blob in `git ls-files -s -z -- <path>` equals the Git blob above. For record 42, compare with `git hash-object` of the verified file.
4. **Then stop.** Committing needs the owner's explicit authorization. After a commit, a new record would bind the commit hash; none is claimed here.

## Evidence to reuse (no new build needed: the accepted bytes match)

| Claim | Evidence |
|---|---|
| Final full `sbt check` on the accepted bytes | `full-check-5.out.txt`, exit 0, SHA-256 `f0b20675231f5979f5914a7e763c9bdc3cbe864771151bdb861a40e900cbba6b`. Its header names the record-38 hash, and the tree equalled record 38 after the run (record 40). |
| CR-6 APPROVE, F1–F7 | record 39 |
| TE-5 independent tests | record 39; `te5-logs/` |
| SP-7 implementation claims, mutations, runs | record 37; `sp7-logs/` |
| Historical preservation | records 36 and 40; `sp7-logs/old-runs-before.sha256` |
| Fresh run manifests and mapping-byte checks | records 37, 39 and 40; `sp7-logs/sp7-verify*.log` |
| Successor inventory | record 38 |
| Owner acceptance | record 41, written after acceptance and pinned here |

## Proposed commit message

```
phase-06: add local Spark collaboration graph preparation with mapping content digest (SP-1..SP-7)

- Adds scholarchain.spark.collab to sparkAnalytics (Scala 2.12, core212):
  canonical authorship under fixture rule FX-COMPLETE-WORK-1, window-scoped
  ce1 edges, P/C/T/A/M/W metrics, components, paths, coreness, label-
  propagation communities, bridge metrics, temporal comparison, and
  closed-world verified Parquet publication with readVerified.
- SP-7: TSV-backed fixture mappings record inputs.mapping.contentSha256
  (contentOrigin TSV_FILE) under draft manifest collab-graph-run-manifest-v1.
  v0 manifests stay readable and report UNAVAILABLE_FOR_BYTE_VERIFICATION.
- build.sbt adds tests/adversarial/spark as sparkAnalytics Test roots, and
  .scalafmt.conf formats them as Scala 2.12. Independent adversarial tests
  are added under tests/adversarial/spark.
- docs/agent-runs/phase-06/local-prep-01 holds orders, reports, reviews
  CR-1..CR-6, full-check logs, and inventories (record 32 pre-SP-7, record 38
  accepted). The final sbt check exited 0, and CR-6 approved.
- The owner accepted SP-7 as local producer work only, on the record-38
  snapshot (record 41). All evidence is SYNTHETIC or SYNTHETIC_DERIVED.
  Manifest v1 is a draft. G1-G6, real integration and CR-6 F1-F7 remain
  open, and Phase 6 remains open.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## Retained findings and Phase 7 wording

- **CR-6 F1–F7 stay open** (record 39). F1 and F2 must be resolved before anyone relies on the verification helper:
  - F1: `MappingContent.verifyFile` file-read and error behavior;
  - F2: one manifest snapshot used throughout verification.
- **Manifest v1** remains a local draft.
- **G1–G6 and real integration** remain open.
- **Producer identity:** the producer is identified by the accepted snapshot (record 38, `57d0ef6a…6989`) on baseline `234cc8c`, not by a commit that does not exist yet.

## Scope questions for the owner

1. **Commit coverage.** The acceptance names SP-7, on a snapshot that also contains the unaccepted-until-now original Phase 6 preparation (SP-1 to SP-6, TE-1 to TE-4, BE-1 and BE-2). Committing the snapshot commits all of it. Please confirm that this is intended.
2. **The record-36 tar:** include it or not.
3. **`baseline-check.out.txt` (5.3 MB):** include it or not.
4. **Record 40** still says "No acceptance has been given". It was true when written, and record 41 supersedes it. Historical records are not edited.
