# Record 015: work order P8-R2 to rag-engineer (review repairs F5, F6 and test-engineer T1 failure)

Issued by the orchestrator after code-reviewer P8-CR1 (record 013) and test-engineer P8-T1.
Stored verbatim.

```text
WORK ORDER P8-R2 — Phase 8 local preparation P8-L1, rag-engineer, repairs

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding (branch
phase-08-embedding-local, baseline 234cc8cc). Build variant: `rag` (Scala 3) on core and storage;
same compatibility requirement and limits as P8-R1 (record 007). Write only modules/rag/** and
prompts/**. Do not modify tests/adversarial/** (test-engineer) or modules/storage/** (storage-engineer).

READ: docs/agent-runs/phase-08/p8-l1/013-review-CR1-code-reviewer.md (F5, F6) and the failing
independent test tests/adversarial/embedding/src/test/scala/**/SemanticContextAdversarialSpec.scala
(read-only for you).

REPAIRS
T1 failure (defect). semantic-context-v1 exceeds its own maxTotalBytes bound: test-engineer's
  "claim: the rendered document never exceeds maxTotalBytes at the documented minimum 1,024"
  observed `rendered 1222 bytes for maxTotalBytes 1024 with 0 items kept, 5 omitted, 0 dropped`
  (SemanticContextAdversarialSpec.scala:196). The bound must hold for the whole rendered document,
  envelope included, for every allowed setting; either make the rendering honor it (e.g. compact
  envelope, bounded omission listing) or raise the documented minimum so that the envelope always
  fits, and document the accounting precisely in prompts/embedding/semantic-context-v1.md. Do not
  edit the independent test; make it pass by fixing the implementation/contract, or report why the
  test's reading of the contract is wrong.
F5 (LOW). The ingest summary reports providerSelection "A" for every configuration. Derive it from
  the configuration actually used or remove the field; the summary must not misstate what drove
  ingestion. Test it.
F6 (LOW). A query exits 0 when integrity verification drops hits. Exit 2 when any hit is dropped
  (or another documented non-zero code), update the exit table in EMBEDDING-RAG-LOCAL.md, test it.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt now):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check   (ONCE, run_in_background, wait for the
     completion notification; record `uptime` before and after; report hadoop-only timing
     failures separately)
Save outputs and exit statuses under target/p8l1-gates/R2/.

STANDING LIMITS: as in P8-R1. No AWS, network, LLM, provider call, credentials, data acquisition
or spending. Do not read or touch the other checkouts. Do not write under docs/ or tests/. Do not
commit or push. Never hand-edit the generated test marker. A denied operation is never retried
through another tool.

REPORT: the repository report contract plus, per item, the change (file:line), tests added, exact
per-suite counts, and whether the record 002 Runs A-D behavior is unchanged.
```
