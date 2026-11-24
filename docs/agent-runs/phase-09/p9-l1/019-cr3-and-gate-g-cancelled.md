# Record 019: P9-CR3 re-review of snapshot G; gate G cancelled; P9-R5 order

Author: orchestrator, 2026-11-13. Not an acceptance.

## 1. P9-CR3 (the CR2 reviewer instance, read-only, no Bash): REQUEST_CHANGES on snapshot G

Closed, with the reviewer's re-trace on the code:
- CR2-1: `hasDigit` works on code points and is used for rule 3 and rule 5. Inputs (a) and (b) are
  now UNSUPPORTED.
- CR2-2: `NumberTokens` is total.
- CR2-3: the verifier and assembly share `InjectionMarkers.units`.
- CR2-4: the error hints match `StageRunner` and `QueryPlanner`.
- CR2-5: `windowHasMetrics` is abstract.
- T3-D1: `renderableTextProblem` calls core `Text.isWellFormed` and `isBlank`.
- `renderableTextProblem` changes no record 002 or A1 value. There is no regression for ASCII or
  BMP inputs, which agrees with the unchanged RQ1-F answer hash. Test independence holds.
  KL-1..KL-4 are stated honestly.

Findings:

| ID | Severity | Finding | Owner |
|---|---|---|---|
| CR3-1 | **blocking** (present since snapshot F; missed in CR2) | The rule 3 checks for other names, identity content and relational words only lower-case the text, with no NFC and no whitespace collapse. §8.2 and A1 §1.1 define text identity with both. DESCRIPTIVE(D, "works with Kofi Mensah" with an NBSP) beside a verified METRIC is kept as PARTIALLY_SUPPORTED, with another researcher's name in `uncertainty`. "Institution X" with an NBSP escapes the same way | rag-engineer |
| CR3-2 | minor | The renderer inserts ": " after names, and assembly's §1.5 rejects "system:". A name ending in "System", "Assistant" or "Developer" would fail the whole answer, and there is no verifier twin. The fixture cannot reach this; real data can | rag-engineer |
| CR3-3 | minor (docs) | The Phase 10 contract says INTERNAL_ERROR `detail` is not to be served verbatim, yet lists `error` for explain. "Plan errors never echo user text" is inexact | rag-engineer |

Not verified by the reviewer: hashes and execution. CR3-1 and CR3-2 were traced from the code.

## 2. Gate G cancelled

The final gate on snapshot G (record 018 §3) was in step 1 (`sbt check`) when CR3 returned. The
orchestrator cancelled it (TaskStop), because a CR3-1 repair supersedes G. `01-check.exit` was never
written, so there is no check result for G. Afterwards, `pgrep -x java` with a `/proc/<pid>/cwd` check
showed only the other session's two JVMs in `/home/namkhanh/ScholarChain-phase06`. The marker stays
at gate F (`2026-11-13T19:00:22.135646572Z`).

## 3. P9-R5 order (rag-engineer)

1. CR3-1: every text comparison that decides typing uses the §8.2/A1 §1.1 normalization on both
   sides. rag-engineer audits every such comparison site in the package, with a verdict for each, and
   adds whitespace and NFD tests. ZWJ inside a name is added to KL-1.
2. CR3-2: a general verifier-side twin. Each kept claim is pre-rendered, and the §1.5 checks and
   core text validity are applied before it is kept. A failure removes only that claim. Rendered
   bytes do not change.
3. CR3-3: correct the two doc statements.

Gate: `fmt`; `rag/test` with test-engineer's 386 tests unedited; the RQ1-F / INJ-1 replays, with
the answer.json SHA-256 unchanged.
