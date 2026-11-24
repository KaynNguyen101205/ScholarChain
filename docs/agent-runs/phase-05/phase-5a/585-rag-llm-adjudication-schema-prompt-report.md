# Record 585: rag-engineer 5A-RAG-ADJ: LLM-adjudication schemas, prompt template and offline self-check (order 582)

Stored by the orchestrator. Everything is under `prompts/**`: text, JSON and one standard-library Python checker. No model call, no network, no sbt. All files are untracked and nothing is committed.

## Orchestrator verification (observed)

- Re-run of `python3 -I -B prompts/adjudication/llm-adjudication-v1/tools/check_adjudication.py /home/namkhanh/ScholarChain` gives `FAILURES: 0`, exit 0.
- The prompt pin matches: sha256 ebca4065… on both the pin and the actual file.
- No `__pycache__` was created.

| File | sha256 |
|---|---|
| `prompt.md` | ebca4065… |
| `llm-adjudication-output-v1.schema.json` | 9cd782d5… |
| `llm-adjudication-request-v1.schema.json` | dc0ced5d… |
| `tools/check_adjudication.py` | c1138b60… |
| `README.md` | b7236a9b… |

The full file list with hashes is in the owner's report below.

## Owner's report (summary)

**Output schema.** Draft 2020-12 and closed: six required members, a verdict enum, 12 enumerated reasons (0–6, unique), and no free text.

**Request schema.** Closed. It excludes the score, W, thresholds, outcome and codes.

**Prompt (`llm-adjudication-prompt-v1`).**
- Header: "not used by any live call".
- The request is rendered as one line between data markers.
- Record text is treated as data, as an injection defence. A planted injection and a forged end marker in a SYN example are neutralized.
- Schema-only output; abstain when unsure; no new identifiers; no restating records; no examples.

**Self-check.**
- A minimal standard-library schema checker that fails on unknown keywords, plus a reference §3 validator where the first failure wins.
- 5 requests, 21 outputs and 12 raw-byte cases. Every case is graded as expected, except 3 left ungraded because of open findings F5–F7.
- Static/bound-schema ≡ §3 equivalence holds on every fixture (V13 at fixture level).
- 132 IDs, all SYN-.

**Validator rules V1–V13 (for domain-engineer's core codec, both variants):**
- V1 OUTPUT_TOO_LARGE (> 4096 B); V2 NOT_UTF8 (incl. BOM); V3 NOT_JSON (strict); V4 MEMBER_SET; V5 TYPE; V6 SCHEMA_VERSION; V7 ID_ECHO_MISMATCH (exact); V8 VERDICT_ENUM (case-sensitive); V9 REASONS;
- V10: the checks run in order;
- V11: never repair;
- V12: TRANSPORT (live only);
- V13: the schema/validator equivalence test.

**Renderer rules R1–R10** apply to any future live client.

## Findings for entity-resolution-engineer (F1–F11)

| Item | Open question |
|---|---|
| F1 | §2.1 member names were chosen by rag |
| F2 | The request's `subjectKind` token |
| F3 | Whether `title` may be null |
| F4 | "Canonical bytes", and what `requestTextSha256` covers |
| F5 | An escaped-equivalent ID echo |
| F6 | JSON whitespace counting as "trailing content" |
| F7 | A non-string reasons item: TYPE or REASONS |
| F8 | U+FEFF inside a string value |
| F9 | Verdict and reason meanings are not in the policy; rag-written glosses in prompt rules 5–6 need ER review; VERSION_DIFFERENCE for preprint vs published |
| F10 | No verdict/reasons consistency rule |
| F11 | `cacheKey` binds the prompt label, not its SHA; add the SHA or make R9 normative |

These go into ER's next revision, together with N1–N10 (record 577), once the guard decision of record 579 is made.

**Process:** the order's item 5 wrongly put the checker in the session scratchpad. Subagents may not write outside the project, so the guard refused, the owner stopped, and the orchestrator corrected the order (the CORRECTION appended to 582) to an in-territory path.
