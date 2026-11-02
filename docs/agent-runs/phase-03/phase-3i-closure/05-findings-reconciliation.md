# Findings reconciliation (orchestrator): current open list vs already recorded 3F decisions

Sources: `../phase-3f-domain/followup/22-finding-disposition-table.md`, `../phase-3f-domain/followup/25-orchestrator-followup-stage-record.md`, `../phase-3f-domain/followup2/06-orchestrator-stage-record.md` and `05-code-reviewer-report-approve.md`, `../phase-3h-enrichment/12-...`. Core work is NOT reopened; this list only separates resolved from still-open items. No code was read or changed for this table.

| Item | Status now | Basis |
|---|---|---|
| 3F F1 quoted dotted keys, F3 integer -0, F7 S3 Vectors grammars, F8 config owner path, F9 untracked evidence dependency | RESOLVED earlier | followup/22- |
| 3F N1 literal dotted keys inside bridge.parameters / graph.windows | RESOLVED by decision | followup2/06- "N1 open-map behavior accepted" |
| 3F N2 stale "no OpenAlex author grammar documented" messages | RESOLVED | followup2/06- (two messages replaced) |
| OpenAlex numeric sentinels A9999999999 / A5317838346 accepted as anchors | RESOLVED | followup2/06-, reviewer APPROVE 05-; the sentinel IDs themselves remain unverified locally (ChatGPT external read) |
| 3F N3 A<digits> anchor tightening | DECIDED as ScholarChain syntax (followup2/06-); not proof of existence or resolved identity; the 3H OpenAlex sample is the first real data seen with these anchors, no producer emits them yet |
| Values.scala:141-142 scaladoc omits numeric special IDs | OPEN, non-blocking, domain-engineer |
| 3F F4 hand-built WireValue limits, F5 typed-null NPEs, F10 AnswerResponse grounding, F11 golden generator provenance / WorkRecord size / GraphNode.properties, F6 Spark DTOs | OPEN or CARRIED to named later owners (domain-engineer, rag-engineer, spark-engineer, human); unchanged |
| 3F N4-N6 informational | RETAINED |
| 3G sampler N1-N4, validator L1 (cache not hashed), sidecar run_id/order_id agreement | CARRIED (dataset-engineer) |
| 3H F1 execution block optional | ADDRESSED in this follow-up (3I-DATASET-1 A1) pending its gate |
| 3H F2 DECIDED wording | ADDRESSED by the new scoped decision `01-scoped-data-decision.md` pending the gate |
| 3H F3 ORCID strings not fully inventoried | ADDRESSED by 3I-DATASET-1 A2 pending the gate |
| 3H F4 cache-read guard test weak, F5 exporter sequential writes | CARRIED, low |
| Stale wording (observed_downloaded_size, LICENSES.md line 3, README exit-3 list) | ADDRESSED by 3I-DATASET-1 A4 pending the gate |
| .gitignore comment "Real samples taken from it stay ignored" | CARRIED (build-engineer, cosmetic) |
| Stop-hook mtime false block | KNOWN, unchanged; contents of build.sbt/project/versions.properties match the last Scala gate (reconciliation recorded earlier) |
| Interim "review pending" wording | The authoritative record is `../phase-3h-enrichment/12-code-reviewer-final-delta-approve.md` (APPROVE, 820 tests OK `11-final-suite.*`, snapshot `10-snapshot-before-final-suite.sha256`); `13-orchestrator-stage-record.md` already cites it. No chat message is used as approval. |
