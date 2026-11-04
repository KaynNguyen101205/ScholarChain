# 4F step 2: frozen design, addendum 2 (orchestrator; answers `25`)

**Precedence: this addendum, then `24`, then `22`.** `22` and `24` are unchanged. Each B-item answers the finding with the same number in `25`.

## B-1. The stats parts in the fixture rule (F1)

This replaces `24` A-5 rule 2. **Exactly the expected extra lines:** the extra lines in the after tree are exactly those the expected file gives for the two newly accepted article keys (work-0002, work-0005), in these parts:
- J01 `works`, `mentions` and **`stats`** (the `kind:work` lines);
- J07 teams, authorships and **`stats`** (the `teamSize` lines);
- J08 pairs and **`stats`** (the `pairs` lines, only for works with pairs).

There must be no more and no fewer.

The expected file lists the stats lines with the other lines. `24` A-5 rule 8 gains one more self-test case: **a missing expected stats line is detected.**

## B-2. More JOBS.md places (F2)

`24` A-4's table gains these rows, and the rule "any other line is BLOCKED-ON" still applies.

| Place | Why |
|---|---|
| :699 | J03 failure model: a prescan label problem is a **driver-level** FAILED INTEGRITY (UPSTREAM_DECODE_FAILED, UNSUPPORTED_UPSTREAM_POLICY), not a task TaskSignal |
| :777 | J03 parameters: the UPSTREAM_SET_INVALID zero-works refusal happens after the run directory exists and writes run-outcome.json, so the "refused before any write" wording is qualified for that case |
| :955 | J05 failure model: a candidate-prescan label problem is REFUSED UPSTREAM_REFUSED with the INTEGRITY reason in the detail, before any write (`24` A-3), and is not a FAILED |

`24` A-7's documentation bullet now names **both** definitions of UPSTREAM_SET_INVALID: :777 (J03) and :859 (J05).

## B-3. Binding the expected file to runs (F3)

This replaces `24` A-5 rule 6. The expected file has **one entry per run**, keyed by runId. Each entry gives:
- the snapshot;
- the extra lines, with that run's ID in their provenance;
- the counter and outcome-scalar deltas.

The comparator:
- takes the entry whose runId matches each fixture tree's run manifest;
- **refuses** a tree whose runId has no entry, or whose snapshot differs;
- refuses an entry that matches no tree.

test-engineer computes each entry independently. It does not substitute a template.

`24` A-5 rule 8 gains one more self-test case: **an unknown runId is refused.**

## B-4. Mention-line strictness stated (observation)

The new J03 and J05 prescan paragraphs (`24` A-4, A-6) state that the prescan decodes and label-checks every DBLP `mentions` line, which no task does today. So an undecodable or wrongly labelled mentions line now stops the run: J03 FAILED INTEGRITY, J05 REFUSED UPSTREAM_REFUSED. This is a deliberate tightening. Each driver's prescan spec includes one test for it.
