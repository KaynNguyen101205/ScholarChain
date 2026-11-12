# Record 617: factory-engineer 5A-FE-SD14: SD-14 ownership refinement prepared, UNRATIFIED (order 616)

Stored by the orchestrator. Nothing was applied: `docs/agents.md` is still 67671161…, and `git status` is clean for `CLAUDE.md`, `docs/agents.md` and `.claude`.

| Variant | Diff | Content | `docs/agents.md` after applying |
|---|---|---|---|
| **A** | `617a-agents-md-sd14.UNRATIFIED.diff` (9db687d6…) | The decided SD-14 only (record 609 §2) | **3b04942a865ecefe14a80d2c0aa8328b39446ec6de23ef45d0d6f4ab831dbec9** |
| **B** | `617b-agents-md-sd14-plus-diagnostics.UNRATIFIED.diff` (d6f999ad…) | A plus an optional bullet putting the development-diagnostics tool (EV §10, review 577 N6) under the same arrangement. **Not decided by the human.** | **617bacf3b30f7b7c41d3d9692971ce4b5913dde2e7d36f74077309b9cecc9950** |

Variant A adds one bullet to "Path refinements": the orchestrator (main session) authors and runs the development-selection tool and the L3 leakage content scan of EV §10 and §13, under `phase-5a/pool/` (kept out of commits). code-reviewer reviews both, with planted-overlap negative controls. Reports hold counts and digests only, and no label or return file is read. No subagent gains a path, and no hook enforces these limits; review and procedure carry them.

**Checks (owner):**
- `git apply --check` passes for both. The orchestrator re-checked Variant A.
- No guard or fixture change is needed: the main session can already write under `docs/agent-runs/**`. A guard simulation allows the main session and blocks three subagents.
- JSON is valid; `bash -n` passes on the hooks; "18 agents, 0 findings".
- The guard fixture replay was not completed by the owner (the run was moved to the background); reported as unobserved.

**Open (owner):**
- `pool/` is not git-ignored, so "kept out of commits" is staging discipline only. A `.gitignore` change would be build-engineer's, under a separate order.
- The bullet names a phase-specific path.

**Human action:** ratify the exact bytes of Variant A or Variant B. factory-engineer then applies it, followed by a session restart.
