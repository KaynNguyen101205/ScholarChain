# Record 201: factory-engineer 5A-FE-3 — ratified frozen-contract sentence applied and validated (human order 198 §2)

Stored by the orchestrator. Order `199`. Authority: human order 198 §2 ("Ratify the exact frozen-contract sentence proposed in record 174 item 1. Factory-engineer applies it and validates the controlled files.").

**Orchestrator verification (observed):** `docs/agents.md` `340b6f1b…c43c` → `67671161cbf367adbf2438dc71a669c2545e8229909d819e618d6aeb7f1ef09a`; deleting line 54 gives back `340b6f1b…` exactly (one-line change); line 54 is exactly:

> - These match-scoring, clustering, and resolution refinements assign responsibility and consult review for future changes only. They do not change the behavior of any existing frozen contract version, including `match-decision-v1` and `researcher-v1`.

`.claude/agents/hadoop-engineer.md` unchanged at `573e65c3…` (95b); no other controlled file changed (`git status` on `.claude`, `CLAUDE.md`, `.mcp.json`, `docs/agents.md`). Validators rerun by the orchestrator: `validate-agent-files: 18 agents, 0 finding(s)`; `SIMULATED guard cases: 653 fixture rows, runs pass=2406 fail=0`. Combined controlled-file diff against HEAD (95a + 95b + this sentence) stored as `201-factory-controlled-files.diff` (sha256 `39f9f5ee84cd1bb30605a252cda48b01f0b998daac3208a21a29fe9e2a77489a`).

**Owner's checks:** wrote only `docs/agents.md`; no scratchpad or temporary file (pipes and process substitution only); nothing denied or rerouted; no widening; floor invariants intact; collision, orphan and one-writer audits pass; JSON, hook syntax and modes checked.

**Status:** ratified text applied; project procedure requires a session restart before the constitutional changes are treated as effective. Committed in C2 (order 198 §3).
