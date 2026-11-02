# Order record: final Phase 3 acceptance-review package (2026-11-02)

NOT VERBATIM. The human's order arrived as a pasted block before a context compaction. The verbatim text was not saved to a file at the time and is not available to the orchestrator now; this file is the orchestrator's summary, written from the summary that survived the compaction. Treat it as a description of the scope the orchestrator worked to, not as the human's wording. If the exact text matters, it is in the session transcript (`~/.claude/projects/-home-namkhanh-ScholarChain/ace8d0a0-237f-4587-a79b-a0b29c738063.jsonl`).

Headline: "Prepare the final Phase 3 acceptance-review package. Do not implement new features, collect more data or create human acceptance."

Scoped technical decisions the order recorded (none is phase-wide human acceptance):
1. The original hash-pinned ORCID sidecar list stays as history; `datasets/schemas/orcid-sample-inventory.md` is the current complete record tied to exact sample hashes. Distinguish 32 occurrences, 19 unique iDs and the old list of 13.
2. The ORCID lookup is accepted only as one observed request/response, with no general documentation or identity guarantee.
3. No Crossref retry, no wider ORCID access and no bulk acquisition is authorized. The CSV lookup is decided and consumed. Broader access stays pending.

Steps required: (1) read-only reconciliation (git state, latest verdicts and snapshots, Scala/build inputs against the last successful Scala gate, dataset inputs against the 941-test result, no mtimes, no sbt rerun); (2) assignment-based acceptance matrix with instructor requirements separate from project controls, no new gates; (3) exact candidate inventory, stage nothing, plus one offline cache-less copy run of the dataset suite if not already demonstrated; (4) readiness review by `code-reviewer`, keeping stage APPROVE, phase-readiness review and human acceptance distinct; (5) a reviewable package under `docs/agent-runs/phase-03/**` (matrix, inventory with hashes, state and gate/review references, scoped decisions and limitations, a clearly marked DRAFT acceptance note, a proposed commit message) and a review archive outside the checkout with size and SHA-256. The accepted Stop-hook false block is to be mentioned once.

Standing constraints: no network, captures, sampling, cache reads, sbt, installs, MCP, AWS, Terraform, stash, staging, commit, push, implementation repair, human-gate or commit.txt creation. No declaration that Phase 3 is accepted or complete.
