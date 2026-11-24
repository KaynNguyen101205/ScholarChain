# Record 001: human work order, Phase 7A (verbatim)

Received by the orchestrator on 2026-11-12 (session rooted at `/home/namkhanh/ScholarChain`).
Stored verbatim below. The orchestrator authored nothing in the order text.

```text
SCHOLARCHAIN — PHASE 7A: LOCAL STORAGE CONTRACTS AND REPLAY

You are the ScholarChain orchestrator. Delegate implementation to
storage-engineer. Follow the actual local constitution and one-writer
ownership rules. Do not perform specialist implementation inline.

Execute this work order now. Produce tested local artifacts, not only a plan.

CONTEXT AND AUTHORIZED SCOPE

- Repository: ~/ScholarChain on WSL.
- Official assignment:
  ~/cs441-reference/course-project/README.md
- Phase 4 local acceptance:
  6a4182d921fed1d625607a66621ff443b14a51db
- Phase 4 report addendum:
  234cc8ccafaa29a6a35791bcc91c0465b687d8df
- The instructor permitted parallel preparation of later phases.
- Phase 5 remains OPEN. Its 200-pair evaluation is managed separately.
  Do not inspect, copy, reinterpret, or modify its held-out labels,
  candidate IDs, individual review sheets, or evaluation contents.
- Real storage integration depends on accepted Phase 6 identifiers,
  schemas, exports, manifests, and evidence references.
- Coordinate storage paths and vector contracts with Phase 8.
- This order authorizes local preparation and local tests only.
- No AWS execution, cloud account probing, deployment, infrastructure
  mutation, paid provider calls, embedding API calls, or new data acquisition.
- The USD 25 ceiling covers AWS and external runtime providers combined.
  It is a project ceiling, not spending authorization for this order.
- Public documentation lookup is allowed through permitted tools.
  Do not enable disabled MCP servers or weaken hooks.

1. VERIFY THE REAL LOCAL CHECKPOINT

Before writing, run read-only checks from ~/ScholarChain:

    cd ~/ScholarChain
    pwd
    git branch --show-current
    git rev-parse HEAD
    git status --short --branch
    git diff --stat
    git diff --cached --stat
    git worktree list --porcelain
    git log -5 --oneline
    git rev-parse --verify '6a4182d921fed1d625607a66621ff443b14a51db^{commit}'
    git rev-parse --verify '234cc8ccafaa29a6a35791bcc91c0465b687d8df^{commit}'

Do not assume the active branch is main or that its tree is clean.
Keep detailed Phase 5 path inventories local; the handoff needs only
the preservation conclusion and relevant checkpoint information.

Read the entire local official assignment before implementation.
Record its repository commit and README SHA-256. Read applicable
AGENTS.md instructions, CLAUDE.md, docs/agents.md, storage-engineer,
test-engineer, code-reviewer, and relevant published contracts.

Inspect existing storage code, module wiring, dependency ledger,
configuration contracts, identifiers, provenance records, serializers,
Phase 4 J09 exports/readers, and any published Phase 6/8 interfaces.
Use rg for focused discovery. Do not scan secret-bearing locations.

Record discrepancies between the local sources and this work order.
Use the newest professor-provided material actually available.
Do not invent a requirement or an acceptance decision.

2. ISOLATE PHASE 7 WITHOUT DISTURBING PHASE 5

Use an existing isolated Phase 7 checkout if its ownership, baseline,
and work in progress are documented and suitable.

Otherwise, for this local preparation use the committed Phase 4
addendum baseline:
234cc8ccafaa29a6a35791bcc91c0465b687d8df

After verifying that commit exists and the proposed branch and
destination are unused, create a separate worktree, for example:

    git worktree add -b phase-07-storage-local \
      "$HOME/ScholarChain-phase07-storage" \
      234cc8ccafaa29a6a35791bcc91c0465b687d8df

Do not reuse an occupied path or overwrite an existing branch.
Do not reset, stash, clean, switch, stage, commit, or cherry-pick
anything in the active Phase 5 checkout.

Start or resume the Claude Code implementation session from the
Phase 7 worktree so its project root and hooks target that worktree.
If a new session is needed, return the exact launch instructions
and continuation order. Do not bypass a hook to continue.

Do not silently use active Phase 5 HEAD as the baseline.
If the specified baseline is unavailable or incompatible, continue
read-only contract/access-pattern work and report the exact missing
baseline dependency before making code edits.

3. OWNER ROUTING

storage-engineer:
- Own modules/storage/** and its module-local tests/resources.
- Target the existing Scala 3 storage project and its allowed core dependency.
- Do not depend directly on Spark or entity-resolution implementation code.

Route shared domain records, ID semantics, and shared serialization
changes to domain-engineer.
Any core change must compile and pass tests in both core and core212.
Spark remains Scala 2.12/core212; storage remains Scala 3/core.

Route build structure or new dependency wiring to build-engineer.
Respect the separate ownership of existing dependency-version values.

test-engineer owns independent tests under tests/**.
code-reviewer is read-only; the orchestrator archives its report.
Use documentation-engineer for documentation it owns.
The orchestrator may assemble phase evidence under docs/agent-runs/**
as allowed by the local rules, without authoring human acceptance.

Do not change constitutional files or widen any agent's authority.
For a blocked shared-file change, return an owner-specific request
and continue independent storage work.

4. IMPLEMENT THE FIRST LOCAL STORAGE SLICE

Reuse published contracts. Do not create a competing canonical-ID
scheme or treat fixture contracts as accepted upstream interfaces.

Create a small deterministic fixture with clearly synthetic IDs,
source-record references, supporting work IDs, explicit years/window,
schema revision, run ID, and resolution-policy revision.

Include:
- Works supporting a repeated collaboration.
- Canonical researcher and authorship records.
- Separately represented unresolved mention evidence.
- At least one isolated researcher.
- A coauthor edge with its complete supporting-work set in this fixture.
- A semantic document and deterministic test vectors.

Consume graph counts as supplied input and validate their invariants.
Do not reimplement Phase 6 analytics inside the storage module.
Synthetic vectors test storage behavior only; they prove no semantic quality.

For each store, document an access-pattern table with:
operation, lookup key, returned fields, boundedness, provenance path,
write/replay rule, and owning producer.

A. ORDINARY S3

Design configurable logical zones:
raw, curated, graph, semantic-context, reports, logs.

Implement/test versioned object keys and manifests containing:
artifact identity, schema revision, run/snapshot, content checksum,
source references, record counts, and evidence references as applicable.

Distinguish stable logical identity from run-specific artifact versions.
Do not hardcode a real bucket, account, Region, or endpoint.

Define behavior for:
- Identical object replay.
- Same immutable identity with different content.
- Interrupted upload/publication.
- Missing or checksum-mismatched evidence objects.

Publish a completion manifest/pointer only after the required local
artifacts validate. Do not present an incomplete run as consumable.

B. NEPTUNE

Prepare a concrete bulk-load file/manifest contract and bounded,
parameterized query templates. Validate actual serialized load files,
not just an in-memory graph map.

Cover Researcher, Work, Venue, Institution, Topic, and context nodes
as applicable to the implemented model. Account explicitly for:
AUTHORED, COAUTHORED_WITH, PUBLISHED_IN, AFFILIATED_WITH, HAS_TOPIC,
RESOLVES_TO, DERIVED_FROM, SUPPORTED_BY.

Do not fabricate enrichment to populate an absent relationship.
Mark unsupported upstream fields as pending.

Preserve canonical identifiers from the upstream contract.
For undirected collaboration, use deterministic endpoint ordering and
a stable relationship identity including the relevant graph/window scope.

Include jointPublicationCount, firstCollaborationYear,
lastCollaborationYear, selected time window, and evidence pointer.
Preserve unresolved mention evidence without asserting resolved identity.

Validate endpoints, self-pairs, duplicate relationship IDs, temporal
bounds, supporting-work references, and fixture count consistency.

Define replay and recovery behavior for the selected Neptune database
bulk-loader format using current official documentation.
Do not conflate Neptune Database with Neptune Analytics.
Do not claim a local fake reproduces all service behavior.

Specify the future separation between loader write access and runtime
read-only graph access. Do not implement IAM or provision credentials.

C. DYNAMODB

Provide explicit key/schema examples and access patterns for:
- RunLedger
- EntityLinkCache
- QuerySession
- EvidenceBundle
- ArtifactRegistry

Add ResearcherMetricCache only if justified.

Test conditional creation/update, identical replay, conflicting payload,
and valid versus invalid run-state transitions.
Include policy/model/schema revisions wherever they affect identity
or cache validity.

Do not model BatchWriteItem as supporting per-item conditions.
Use appropriate conditional-write ports for correctness-sensitive records.
If batch writes are used elsewhere, handle UnprocessedItems correctly.

Use TTL only for genuinely disposable records. Do not expire retained
run, audit, or evidence records merely for convenience.

D. S3 VECTORS

Define vector-bucket/index ports, write/query contracts, stable keys,
and compact metadata. Account for all required logical indexes:
- researcher-profile-v1
- collaboration-community-v1
- paper-abstract-v1
- collaboration-path-v1
- topic-institution-summary-v1

Do not provision indexes or generate paid embeddings.

Keep authoritative text in ordinary S3. Vector metadata should carry
the text reference/hash and compact identity, document type, source,
time window, provenance, run, model/configuration revision, and relevant
researcher/community/topic/institution/work references.

Coordinate filterable versus non-filterable metadata with Phase 8.
Test supported filters and reject unsupported or malformed requests.

Specify dimension and distance configuration per index.
Test wrong dimensions, non-finite values, missing metadata,
oversized metadata, and duplicate keys.

Account for complete overwrite when writing an existing vector key.
Define identical replay and conflicting-content behavior explicitly.

An embedding-model/configuration change must not silently mix
incompatible vectors in one index. Record the rebuild/migration dependency.

5. REPLAY AND PARTIAL-FAILURE EXPERIMENT

For EACH of the four stores, run:
1. A clean load.
2. An identical repeat load.
3. A load interrupted after a known subset of writes succeeded.
4. Recovery using a fresh loader instance and retained backend state.
5. A further replay after recovery.

Show expected versus actual:
- Logical artifact counts.
- Stable key/ID sets.
- Canonical content hashes where applicable.
- Created, unchanged, rejected, retried, and failed counts.
- Completion/publication state.
- Evidence-pointer resolution back to supporting works.

Successful replay must preserve logical state and avoid duplicate
relationships or accumulated edge weights. Avoid relying solely on
an in-memory "already processed" set.

Test a persisted write followed by lost acknowledgement where feasible.
Use bounded retry classification, attempt/time limits, and an injectable
clock/backoff so tests do not perform long sleeps.
Keep permanent validation failures separate from transient failures.

Do not claim a cross-store atomic transaction. Define the local
manifest/ledger publication rule and recovery behavior for partial
success across stores.

6. PHASE 6 AND PHASE 8 HANDOFFS

Prepare a Phase 6 input dependency matrix covering:
- Canonical researcher/work IDs and namespaces.
- Authorship and unresolved-mention representation.
- Edge identity, endpoints, weight, and window semantics.
- Full supporting-work evidence or an explicit completeness contract.
- Metrics/community/path exports when consumed.
- Schema/policy revisions, partitions, encoding, checksums, and manifests.

For Phase 8, propose the shared path and ingestion contract:
text locations, text hash, logical document/vector key, index,
embedding model revision, dimension/distance, metadata/filter schema,
run ledger fields, and replay/rebuild rules.

Reuse an already published contract if present.
Proposals remain proposals until the relevant owners accept them.
Do not edit another phase's checkout or shared files yourself.

For EVERY dependency, record:
producer owner;
exact artifact path or contract name;
required revision/checksum, or explicitly "not yet published";
consumer behavior currently tested with fixtures;
exact validation/rerun command;
remaining acceptance gate.

A pending dependency must not stop unrelated local implementation,
testing, documentation, or review.

7. VALIDATION AND INDEPENDENT REVIEW

Run the actual discovered storage test command, the bounded local
loader/recovery suite, and sbt check in the isolated worktree.
Discover test class names and build wiring; do not invent successful commands.

Delegate independent adversarial/contract checks to test-engineer.
Have code-reviewer review schema/key design, upstream compatibility,
provenance, failure handling, replay behavior, and the cloud-disabled default.

Route findings to their owning agent, repair, and rerun affected checks.
Record unavailable or failing gates honestly.
Do not silently count a baseline failure as a Phase 7 pass.

Default tests must make no AWS or provider calls and must not require
credentials. Any future AWS suite must be separately enabled and bounded,
and remains NOT RUN under this work order.

Capture relevant current AWS documentation URLs, access date,
API/format assumptions, and verified limits.
Do not quote numeric service limits from memory.

8. FIRST DELIVERABLE AND HQ HANDOFF

Produce a reviewable Phase 7A package containing:

- Verified local branch/worktree/baseline checkpoint.
- Evidence that the original Phase 5 checkout was preserved.
- Access-pattern table and one concrete serialized key/schema example
  per store, plus all required DynamoDB table examples.
- Tested Neptune load files and example bounded query parameters.
- S3 path/manifest examples and Phase 8 vector metadata/index contract.
- Expected-versus-actual replay and recovery results for all four stores.
- Supporting-work evidence-pointer checks.
- Commands, exit codes, test counts, and raw local evidence paths.
- Dependency matrix with producer, artifact, revision, and rerun command.
- Independent test report, reviewer verdict, and remaining findings.
- Proposed commit scope and the next human acceptance gate.

Use the local agent report contract, including idempotency evidence
and load counts. Distinguish clearly:
LOCAL FIXTURE RESULTS;
REAL INTEGRATED RESULTS, if actually run;
AWS RESULTS: NOT RUN.

Return an HQ-ready summary with:
COMPLETED;
TEST EVIDENCE;
READY FOR OTHER PHASES;
WAITING ON PRODUCERS;
REVIEW AND ACCEPTANCE STATUS.

A reviewed local preparation slice may be ready for owner acceptance.
Do not claim Phase 7 completion, human acceptance, real Phase 6 integration,
or AWS readiness from fixture-only results.

Do not commit or push before the required review and human acceptance.
Do not author the human's acceptance record.

Begin with checkpoint verification and ownership inspection, then
continue every independent authorized local item.
```
