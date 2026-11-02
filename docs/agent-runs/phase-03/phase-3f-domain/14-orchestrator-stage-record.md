# Orchestrator stage record, Phase 3F (2026-11-01 local; sbt output stamps Nov 1, 2026)

OUTCOME: shared domain contracts, stable IDs, versioned wire formats and versioned configuration implemented; default dataset-test portability repaired. The single required gate `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` exited 0 on the assembled snapshot; code-reviewer verdict APPROVE with 11 non-blocking findings. NOT claimed: Phase 3 complete, human acceptance, sampling, real-dump parsing. No human acceptance was created.

Preflight: branch main; HEAD c7270331d0036144fdc1c041a2ad003277799d5d (unchanged at the end); tracked files modified at the end: .gitignore (pre-existing), build.sbt and project/versions.properties (build-engineer, this stage); nothing staged; no controlled-file (CLAUDE.md, docs/agents.md, .claude/**, hooks, markers) changes by any agent. Raw cache datasets/cache/dblp/2026-10-03/ untouched by this stage: no agent read, listed, moved, hashed or decompressed it, and the real-cache audit was NOT run against it; the consumed order (order_status: CONSUMED, sha256 b178223b...) is byte-identical.

Work orders and owners (separate, ownership-scoped; each archived report is model output, not human acceptance):
 00 human order (sha256 da517c1a...189a75) | 01 orchestrator design decisions (delegated, flagged for human confirmation)
 02 build-engineer 3F-BUILD-1: com.typesafe:config 1.4.9 (ledger key typesafeConfig, one coreDependencies line)
 03 dataset-engineer 3F-DATASET-1: default suite independent of the real cache; explicit datasets/scripts/audit_cache.py; 26 new synthetic tests
 05 domain-engineer 3F-DOMAIN-1: 20 records, enums, IDs, strict wire codecs, goldens
 07 domain-engineer 3F-DOMAIN-2: versioned HOCON configuration
 09 test-engineer 3F-TEST-1: independent vectors, adversarial, config and public-API contract tests; 4 FINDING tests failed on purpose
 12 domain-engineer 3F-DOMAIN-3: repair of F1-F4 and four extra holes
 13 code-reviewer: APPROVE
Tools and models are attributed per file; the orchestrator is Claude Sonnet 5.5; subagent models are not known. Cursor was not used.

Gate evidence: `10-final-snapshot-pre-check.sha256` (138 files: modules/core/src, tests/contracts, datasets without cache, build.sbt, ledger, the work order) was taken before the gate and `sha256sum -c` showed NO difference after it. `11-final-sbt-check.out.txt` (2293 lines, sha256 d4b88c06...ee064; EXIT=0): checkScalaBoundary "9 projects, 27 classpaths, clean"; markTestRun: contractTests 392, core 766, core212 766, hadoop 3, sparkAnalytics 5, other modules 0, all Passed; 0 lines starting with [warn] or [error]. The gate refreshed .claude/.last-test-run (mtime 22:47:30 local); no agent edited it. Phase 2 was not rerun; the global Java default, hooks and the marker were not changed. The known mtime false-block limitation was preserved: the stop hook blocked repeated stop attempts while the marker was stale, and sbt was not rerun to silence it.

Dataset suite: 484 tests OK, exit 0, in the repo and in a cache-less rsync copy, AGENT-REPORTED by dataset-engineer (raw output not archived here, not orchestrator-observed; reviewer finding F2). The orchestrator re-hashed the 11 dataset files on disk and they match.

Record inventory (20): WorkRecord, AuthorMention, CanonicalResearcher, AuthorshipRecord, PublicationTeam, CoauthorPairCandidate, CoauthorEdge, ResearcherMetrics, Venue, Institution, Topic, Provenance, MatchDecision, GraphNode, GraphEdge, EvidenceItem, EvidenceBundle, QueryPlan, AnswerClaim, AnswerResponse; schema versions `<record>-v1` (see 05).
ID formulas, pair ordering (unsigned UTF-8 byte order, strict a<b), run IDs (`run-<32hex>`, entropy allocated once), config precedence (env > selected versioned file > 7 documented defaults), 46 config fields and 55 env rows: see 05, 07, 12.
Representative JSON: modules/core/src/test/resources/domain/*.synthetic.golden.json and tests/contracts/src/test/resources/contracts/records/*.independent.json (synthetic fixtures).

Remaining dataset questions: license and personal-data questions, DBLP record count, DOI coverage and linkage yield unmeasured; real_samples empty; the 01:47:00Z/01:46:59Z request-timestamp reversal unexplained; OpenAlex, Crossref, ORCID acquired nothing and stay BLOCKED; no OpenAlex author-ID grammar documented; the real-cache audit has never run on the real files; the gzip digest is never recomputed by any check.

Not run: network, dataset traffic, real-dump parsing/decompression/gzip -t, sampling, new acquisition, AWS, Terraform, MCP activation, staging, commit, push. Disclosures: guard-dangerous.sh blocked a few subagent Bash commands on harmless text (secret-related words, an rm -rf of a scratch directory); none ran and no policy was bypassed.

Disposition of reviewer findings: not fixed in this stage. F1 and F3 need a domain-engineer order and would require a new `sbt check` and re-review; the human order asks for one final gate on the assembled snapshot, so they are carried forward. F2 is labelled above. F9 needs the human to stage datasets/** and docs/agent-runs/phase-03/** together. F5-F8, F10, F11 and the decisions list are for the human or later owners.
