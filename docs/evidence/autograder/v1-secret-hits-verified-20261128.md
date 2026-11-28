# Secret-scanner hits, verified location by location

Input: the K01 and K02 lists of the V1 self-check output. Each location below was read in the tree (K01) or in the named commit (K02). The scanner is unchanged.

| Check | Location | Reported as | Found on that line | Class |
|---|---|---|---|---|
| K01 | `README.md:232` | AWS access key id | `- `AKIAIOS*************` is the well-known fake access key id from AWS documentation. A `g` | EXAMPLE |
| K01 | `README.md:233` | private key | `- Other scanner-sensitive synthetic strings in the same fixtures: the PEM header `-----BEG` | PEM-HEADER-ONLY |
| K01 | `docs/agent-runs/phase-03/phase-3f-domain/07-domain-engineer-report-2.md:3` | AWS access key id | `Archived by the orchestrator, condensed from the subagent hand-back (model output, not a h` | EXAMPLE |
| K01 | `docs/agent-runs/phase-03/phase-3f-domain/13-code-reviewer-report-approve.md:11` | AWS access key id | `Secret-shaped fixtures: AKIAIOS*************, a bare PEM header, and the AWS-documented fa` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4b2/22-commit-proposal.md:62` | AWS access key id | `- 3 receipts match secret patterns only by quoting the AWS documentation example key, `AKI` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4b2/ext/11-archive-receipt.md:29` | AWS access key id | `- The same 5 core configuration test fixtures as before. They hold the AWS documentation e` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4b2/ext/f6/12-archive-receipt.md:37` | AWS access key id | `**Secret-pattern hits: 7, all reviewed and kept.** The builder therefore exited 1, as for ` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4b2/handoff/02-archive-receipt.md:37` | AWS access key id | `They match the AWS documentation's example access key ID `AKIAIOS*************`, and a bar` | EXAMPLE, PEM-HEADER-ONLY |
| K01 | `docs/agent-runs/phase-04/phase-4b2/handoff/02-archive-receipt.md:37` | private key | `They match the AWS documentation's example access key ID `AKIAIOS*************`, and a bar` | EXAMPLE, PEM-HEADER-ONLY |
| K01 | `docs/agent-runs/phase-04/phase-4c/29-archive-receipt.md:33` | AWS access key id | `- Every hit is the AWS documentation example key `AKIAIOS*************` or a bare `-----BE` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4d/28-archive-receipt.md:38` | AWS access key id | `There were 5 hits, all reviewed and kept, and the builder therefore exited 1. They are in ` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4e/37-archive-receipt.md:38` | AWS access key id | `Each match is the AWS documentation example key `AKIAIOS*************` or a bare `-----BEG` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4e/40-commit-proposal.md:52` | AWS access key id | `**Secret-pattern scan.** The scope matches only the known fake fixtures and specs: `AKIAIO` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4f/55-archive-receipt.md:45` | AWS access key id | `Each match is the AWS documentation example key `AKIAIOS*************` or a bare `-----BEG` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4f/57-commit-proposal.md:64` | AWS access key id | `- The only hit is `55-archive-receipt.md`, which quotes the AWS documentation example key ` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4g/36-archive-receipt.md:34` | AWS access key id | `- **Five core configuration test fixtures, unchanged from `f529c2b`:** `secret-looking-v1.` | EXAMPLE |
| K01 | `docs/agent-runs/phase-04/phase-4h/10-archive-receipt.md:39` | AWS access key id | `- **five core configuration test fixtures, unchanged from HEAD:** the AWS documentation ex` | EXAMPLE |
| K01 | `docs/agent-runs/phase-08/p8-l1/032-acceptance-and-commit-package.md:131` | AWS access key id | `test values (`AKIAABC*************`, a bare PEM header) and regex patterns used to prove t` | SYNTHETIC |
| K01 | `modules/core/src/test/resources/config/secret-looking-v1.example.conf:17` | AWS access key id | `rawBucket = "AKIAIOS*************"` | EXAMPLE |
| K01 | `modules/core/src/test/resources/config/secret-looking-v1.example.conf:84` | private key | `measure = "-----BEGIN PRIVATE KEY-----"` | PEM-HEADER-ONLY |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigComponentSpec.scala:473` | AWS access key id | `val leaking = hadoopText + "neptune { endpoint = \"AKIAIOS*************\" }\n"` | EXAMPLE |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigComponentSpec.scala:476` | AWS access key id | `assert(!shown(ps).contains("AKIAIOS*************"))` | EXAMPLE |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigComponentSpec.scala:747` | AWS access key id | `"SCHOLARCHAIN_EMBEDDING_MODEL_ID" -> "AKIAIOS*************",` | EXAMPLE |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigDottedKeySpec.scala:103` | AWS access key id | `val fakeKeyId = "AKIAIOS*************"` | EXAMPLE |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala:503` | AWS access key id | `"AWS_ACCESS_KEY_ID" -> "AKIAIOS*************",` | EXAMPLE |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala:13` | AWS access key id | `private val fakeAccessKeyId = "AKIAIOS*************"` | EXAMPLE |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala:15` | private key | `private val pem = "-----BEGIN PRIVATE KEY-----"` | PEM-HEADER-ONLY |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala:58` | AWS access key id | `("an AWS access key id", "ASIAIOS*************"),` | SYNTHETIC |
| K01 | `modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala:194` | AWS access key id | `assert(SecretHeuristics.valueShape("AKIAIOS*************").isDefined)` | EXAMPLE |
| K01 | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/ProviderConfigAdversarialSpec.scala:115` | AWS access key id | `"an AWS access key ID" -> "AKIAABC*************",` | SYNTHETIC |
| K01 | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/ProviderConfigAdversarialSpec.scala:117` | private key | `"a PEM header" -> "-----BEGIN PRIVATE KEY-----",` | PEM-HEADER-ONLY |
| K01 | `docs/agent-runs/phase-05/phase-5a/815-push-audit-rev3-and-count-correction.md:48` | possible hard-coded Token | `\| CREDENTIAL \| 10 \| Scala constants (`…Token = "<constant>"`); upper-case rule tokens in t` | NO-MATCH-ON-THIS-LINE |
| K01 | `experiments/benchmark/run_d10_benchmark.py:17` | possible hard-coded TOKEN | `TOKEN = "benchmark-token-" + "x" * 8` | NO-MATCH-ON-THIS-LINE |
| K01 | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/GraphCandidateExportAdversarialSpec.scala:312` | possible hard-coded token | `val token = "9999-9999-9999-0001"` | NO-MATCH-ON-THIS-LINE |
| K01 | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/GraphExportIndependentOracle.scala:32` | possible hard-coded Token | `val Token = "MASKED-RUN-ID"` | NO-MATCH-ON-THIS-LINE |
| K01 | `tests/contracts/src/test/scala/scholarchain/contracts/TextNormalizationContractSpec.scala:743` | possible hard-coded secret | `val secret = "QxSecretFragmentZ7"` | NO-MATCH-ON-THIS-LINE |
| K01 | `tests/contracts/tools/gen_crossref_source_vectors.py:406` | possible hard-coded secret | `secret = "zqx7Echo"  # a marker for the no-echo check; it never appears in a rule` | NO-MATCH-ON-THIS-LINE |
| K01 | `tests/scripts/validators_test.py:1379` | possible hard-coded TOKEN | `TOKEN = "sc-test-" + os.urandom(16).hex()` | NO-MATCH-ON-THIS-LINE |
| K02 | `docs/agent-runs/phase-04/phase-4e/37-archive-receipt.md @ 0bd448c` | AWS access key id | `Each match is the AWS documentation example key `AKIAIOS*************` or a bare `-----BEG` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4e/40-commit-proposal.md @ 0bd448c` | AWS access key id | `**Secret-pattern scan.** The scope matches only the known fake fixtures and specs: `AKIAIO` | EXAMPLE |
| K02 | `docs/agent-runs/phase-08/p8-l1/032-acceptance-and-commit-package.md @ 34e0662` | AWS access key id | `test values (`AKIAABC*************`, a bare PEM header) and regex patterns used to prove t` | SYNTHETIC |
| K02 | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/ProviderConfigAdversarialSpec.scala @ 34e0662` | AWS access key id | `"an AWS access key ID" -> "AKIAABC*************",` | PEM-HEADER-ONLY, SYNTHETIC |
| K02 | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/ProviderConfigAdversarialSpec.scala @ 34e0662` | private key | `"an AWS access key ID" -> "AKIAABC*************",` | PEM-HEADER-ONLY, SYNTHETIC |
| K02 | `modules/core/src/test/scala/scholarchain/config/ConfigDottedKeySpec.scala @ 4c152c8` | AWS access key id | `val fakeKeyId = "AKIAIOS*************"` | EXAMPLE |
| K02 | `modules/core/src/test/scala/scholarchain/config/ConfigDottedKeySpec.scala @ 67ebd0e` | AWS access key id | `val fakeKeyId = "AKIAIOS*************"` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4b2/22-commit-proposal.md @ 71ed4a3` | AWS access key id | `- 3 receipts match secret patterns only by quoting the AWS documentation example key, `AKI` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4b2/ext/11-archive-receipt.md @ 71ed4a3` | AWS access key id | `- The same 5 core configuration test fixtures as before. They hold the AWS documentation e` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4b2/ext/f6/12-archive-receipt.md @ 71ed4a3` | AWS access key id | `**Secret-pattern hits: 7, all reviewed and kept.** The builder therefore exited 1, as for ` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4b2/handoff/02-archive-receipt.md @ 71ed4a3` | AWS access key id | `They match the AWS documentation's example access key ID `AKIAIOS*************`, and a bar` | EXAMPLE, PEM-HEADER-ONLY |
| K02 | `docs/agent-runs/phase-04/phase-4b2/handoff/02-archive-receipt.md @ 71ed4a3` | private key | `They match the AWS documentation's example access key ID `AKIAIOS*************`, and a bar` | EXAMPLE, PEM-HEADER-ONLY |
| K02 | `docs/agent-runs/phase-04/phase-4c/29-archive-receipt.md @ 848122c` | AWS access key id | `- Every hit is the AWS documentation example key `AKIAIOS*************` or a bare `-----BE` | EXAMPLE |
| K02 | `README.md @ a01152a` | AWS access key id | `- `AKIAIOS*************` is the well-known fake access key id from AWS documentation. A `g` | EXAMPLE, PEM-HEADER-ONLY |
| K02 | `README.md @ a01152a` | private key | `- `AKIAIOS*************` is the well-known fake access key id from AWS documentation. A `g` | EXAMPLE, PEM-HEADER-ONLY |
| K02 | `docs/agent-runs/phase-04/phase-4h/10-archive-receipt.md @ aa91958` | AWS access key id | `- **five core configuration test fixtures, unchanged from HEAD:** the AWS documentation ex` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4d/28-archive-receipt.md @ b3af390` | AWS access key id | `There were 5 hits, all reviewed and kept, and the builder therefore exited 1. They are in ` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4g/36-archive-receipt.md @ cd53f45` | AWS access key id | `- **Five core configuration test fixtures, unchanged from `f529c2b`:** `secret-looking-v1.` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4f/55-archive-receipt.md @ f529c2b` | AWS access key id | `Each match is the AWS documentation example key `AKIAIOS*************` or a bare `-----BEG` | EXAMPLE |
| K02 | `docs/agent-runs/phase-04/phase-4f/57-commit-proposal.md @ f529c2b` | AWS access key id | `- The only hit is `55-archive-receipt.md`, which quotes the AWS documentation example key ` | EXAMPLE |
| K02 | `docs/agent-runs/phase-03/phase-3f-domain/07-domain-engineer-report-2.md @ fcdd3cf` | AWS access key id | `Archived by the orchestrator, condensed from the subagent hand-back (model output, not a h` | EXAMPLE |
| K02 | `docs/agent-runs/phase-03/phase-3f-domain/13-code-reviewer-report-approve.md @ fcdd3cf` | AWS access key id | `Secret-shaped fixtures: AKIAIOS*************, a bare PEM header, and the AWS-documented fa` | EXAMPLE |
| K02 | `modules/core/src/test/resources/config/secret-looking-v1.example.conf @ fcdd3cf` | AWS access key id | `rawBucket = "AKIAIOS*************"` | EXAMPLE, PEM-HEADER-ONLY |
| K02 | `modules/core/src/test/resources/config/secret-looking-v1.example.conf @ fcdd3cf` | private key | `rawBucket = "AKIAIOS*************"` | EXAMPLE, PEM-HEADER-ONLY |
| K02 | `modules/core/src/test/scala/scholarchain/config/ConfigComponentSpec.scala @ fcdd3cf` | AWS access key id | `val leaking = hadoopText + "neptune { endpoint = \"AKIAIOS*************\" }\n"` | EXAMPLE |
| K02 | `modules/core/src/test/scala/scholarchain/config/ConfigDottedKeySpec.scala @ fcdd3cf` | AWS access key id | `val secret = "AKIAIOS*************"` | EXAMPLE |
| K02 | `modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala @ fcdd3cf` | AWS access key id | `"AWS_ACCESS_KEY_ID" -> "AKIAIOS*************",` | EXAMPLE |
| K02 | `modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala @ fcdd3cf` | AWS access key id | `private val fakeAccessKeyId = "AKIAIOS*************"` | EXAMPLE, PEM-HEADER-ONLY, SYNTHETIC |
| K02 | `modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala @ fcdd3cf` | private key | `private val fakeAccessKeyId = "AKIAIOS*************"` | EXAMPLE, PEM-HEADER-ONLY, SYNTHETIC |

Total locations: 67. Classes: {'EXAMPLE': 50, 'PEM-HEADER-ONLY': 16, 'SYNTHETIC': 8, 'NO-MATCH-ON-THIS-LINE': 7}. Locations needing a person: **7**.

## The seven locations the script left to a person, read by hand on 2026-11-28 (not produced by the script)

Each was opened at the line shown above and read in its context. None holds a credential; the scanner matched the word "token" or "secret" in an assignment.

| Location | What the line is |
|---|---|
| `docs/agent-runs/phase-05/phase-5a/815-push-audit-rev3-and-count-correction.md:48` | a table row in a report that describes an earlier scan (`Token = "<constant>"` is quoted as a pattern, not a value) |
| `experiments/benchmark/run_d10_benchmark.py:17` | the made-up bearer token (`benchmark-token-xxxxxxxx`) that the benchmark gives its own offline gateway; it authorizes nothing |
| `tests/adversarial/hadoop/.../GraphCandidateExportAdversarialSpec.scala:312` | a test literal shaped like an ORCID id (`9999-9999-9999-0001`), the reserved fake range used in tests |
| `tests/adversarial/hadoop/.../GraphExportIndependentOracle.scala:32` | the placeholder string `MASKED-RUN-ID` |
| `tests/contracts/.../TextNormalizationContractSpec.scala:743` | a marker string (`QxSecretFragmentZ7`) used to prove that a rule does not echo its input |
| `tests/contracts/tools/gen_crossref_source_vectors.py:406` | a marker string (`zqx7Echo`) for the same no-echo check |
| `tests/scripts/validators_test.py:1379` | a token generated at test time from `os.urandom`, never stored |

**Reading of the whole list.** 67 locations: 50 are the AWS documentation example key, 8 are made-up key-shaped values, 16 are private-key header lines with no key body next to them (some locations carry two of these classes), and 7 are the test literals above. No location holds a value that could be a live credential. The scanner was not disabled or changed, and it will keep reporting these. Repeat with `python3 -I experiments/verify_scanner_hits.py --repo TREE --v1-stdout FILE --out NEWFILE`.
