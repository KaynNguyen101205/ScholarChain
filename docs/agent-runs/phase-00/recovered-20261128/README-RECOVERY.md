# Phase 0 original messages, recovered on 2026-11-28

**Recovery note dated 2026-11-28.** It supersedes, for the purpose of locating evidence, the older statements that the original Phase 0 prompt and report are not available (`docs/agent-runs/phase-00/handoff-record.md`, `docs/agent-runs/HISTORY-PROVENANCE.md`, `docs/agent-runs/phase-01/human-gate.md`). Those files are kept unchanged as history: they were true of the repository at the time they were written. Nothing here is back-dated.

## What was found, and by whom

A separate assistant session (Codex) located four original messages of the Phase 0 session inside a Claude Code transcript outside the repository and wrote them out with a provenance file. Claude then checked that work independently on 2026-11-28; the checks below are Claude's own.

| Item | Value |
|---|---|
| Source transcript | `/home/namkhanh/.claude/projects/-home-namkhanh-ScholarChain/1e067e07-3334-4d44-8a43-8c2811b83b38.jsonl` (session 1e067e07-3334-4d44-8a43-8c2811b83b38, Claude Code 2.1.314) |
| Source SHA-256 | `67dc6ec5f0104321b1af353d352aae79066b9f20aacef291a73881d0ebc9e985`, recomputed 2026-11-28 and equal to the value in `PROVENANCE.json` |
| Extracted | JSONL lines 5, 49, 58 and 86 (one-based), each as the raw record (`.json`) and its decoded text (`.txt`) |
| Not copied | any other message of that session |

| Line | Type | Time (UTC) | Content |
|---|---|---|---|
| 5 | user | 2026-10-31 05:11:40 | the original work order to create `.claude/agents/factory-engineer.md` (record flags: typed in the CLI by a human) |
| 49 | assistant | 2026-10-31 05:13:12 | the agent's first creation response with the complete file |
| 58 | user | 2026-10-31 05:14:43 | the follow-up asking for the bootstrap clarification, preserving the owned paths and tools, no commit and no push |
| 86 | assistant | 2026-10-31 05:15:59 | the agent's final response: the change made, the risk before ratification, and the full updated file |

## Checks made (2026-11-28)

1. For each of the four lines, the record's `uuid` and `timestamp` equal the values in `PROVENANCE.json`, the decoded text equals the stored `.txt`, and the SHA-256 of the text equals the recorded value. All four passed.
2. The agent file inside the line-86 response is **byte-identical** (after trimming surrounding whitespace) to `.claude/agents/factory-engineer.md` as stored in the Phase 0 seed commit `8a4e2941193d4114aa7134a17260b8e13227292d`. The file inside the line-49 response differs from it in one place only: one sentence of the authority section is reworded and one bootstrap paragraph is added in the line-86 version (the bootstrap clarification that the line-58 follow-up asked for). So the seed commit carries the file as it stood after the follow-up.
3. The extracted text holds no e-mail address, key-like token or home path. The raw `.json` records carry the working directory and session id of the original session, which are not secrets.

## What this does and does not establish

It establishes the original prompt, the requested repair and the agent's responses, with times. It does **not** establish an independent human ratification of Phase 0, a test run, or that the owner reviewed the file at that moment: the agent responses are agent output, not an owner confirmation. Phase 1's ratification stays Phase 1's and is not relabelled as Phase 0's. What the owner did by hand in Phase 0 beyond these messages is not recorded in them.

Files: `MANIFEST.sha256` lists the extracted files (not this note); verify with `sha256sum -c MANIFEST.sha256` from inside it.
