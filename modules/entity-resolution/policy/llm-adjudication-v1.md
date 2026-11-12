# Policy `llm-adjudication-v1`

| Item | Value |
|---|---|
| Label | `llm-adjudication-v1`. It is the `policyVersion` of the adjudication cache key (§4). |
| Owner | `entity-resolution-engineer` owns the routing rules, the meaning of verdicts and reasons, the validation rules, the cache identity and the stub behaviour. `domain-engineer` owns the core codecs and validator, the stub and the key functions, in shared `modules/core` for `core` (Scala 3) and `core212` (Scala 2.12). `rag-engineer` owns the prompt text (`prompts/**`), the JSON Schema documents under `prompts/schemas`, the renderer and any live client. This file defines no code and no prompt. |
| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-llm-adjudication-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). Only the offline stub (§5) is authorized. Decision SD-4 (`scoring-decision-sheet.md`, DECIDED by the human in record `609` §2) uses the stub for this freeze. No external LLM call and no AWS execution is authorized, and this acceptance authorizes none: a live adjudication needs everything §6 lists. J10 binds this file only through the accepted `match-scoring-v1.md` bytes (row "Acceptance procedure"), and no rule reads this row. |
| Authority | Work order 5A-ER-SCORE (`565`), human order `556` §3 and §4; record `558` R-B6, R-B7, R-G2, R-X1 and R-X3; RR (`researcher-resolution-v1.md`, ACCEPTED `d537eacd…fe53`) §12 E2-c and §11 X-14. Revision R1: work order `572` (review `571`). Revision R2: work order 5A-ER-SCORE-R2b (`610`, resuming `578`) under human order record `609` §1 and §2, for review `577` (N7, N8) and `rag-engineer`'s findings F1 to F11 (record `585`). Revision R3: work order 5A-ER-SCORE-R3 (`619`), for review `618` and `domain-engineer`'s reconciliation (record `619`). |
| Used by | `match-scoring-v1.md` §5.3 and §5.4. That label pins this file's accepted SHA-256 (its "Inputs, pinned" row). This file names the scoring label by name only and never by hash, so the pin has no cycle. |
| Acceptance procedure (exact final bytes) | **This file is accepted first.** (1) Its acceptance edit changes exactly one line, the Status row of this table, from the DRAFT text to the accepted text that the human approves. No other byte changes. (2) The orchestrator reproduces the SHA-256 of the resulting bytes, and the human acceptance record cites it. (3) Only then is `match-scoring-v1.md` accepted: its acceptance edit changes exactly its own Status row and replaces the placeholder in its "Inputs, pinned" row with this file's accepted SHA-256, and the human accepts those resulting bytes. (4) J10's accepted scoring set holds the scoring file's accepted SHA-256 only; this file is bound through those bytes. This row is the same in the DRAFT and the accepted bytes: only the Status row shows whether the acceptance edit has been made. |
| Revision | R1 (`572`), R2 (`610`) and R3 (`619`). Change logs at the end. |

## 1. Bounded routing

1. **The band only.** A pair is routed only when `match-scoring-v1` tier 3 sends it to the LLM band: rules `P-LLM-BAND`, `P-SINGLE-GROUP-GUARD`, `P-SIDE-CONFLICT-GUARD` or `P-SAME-WORK-POSITION-GUARD`, which is `W ≥ 9`, not accepted by `P-ACCEPT`. No pair decided by tier 1 or 2 is routed. No pair with `W ≤ 8` is routed. No CONFLICT is ever routed.
2. **At most once.** The adjudicator is called at most once per candidate per decision run, with no retry, no second model and no voting. A failed or invalid call is an abstention (§3).
3. **Bounded input (live only; the stub renders no request).** A request's canonical bytes (§2.1) are at most 16,384 bytes. A pair whose request would be larger is not adjudicated: it is UNRESOLVED `PROBABILISTIC` with `LLM_NOT_ADJUDICATED`.
4. **Bounded volume (live only).** A live cache fill (§6) adjudicates at most `maxAdjudicationsPerFill` pairs. That number is set by the human in the authorization, and it has no default. Pairs are taken in ascending `candidateId` order under `UnsignedUtf8`, which is fixed by the candidate run and independent of score and labels. A band pair with no cache entry is UNRESOLVED `PROBABILISTIC` with `LLM_NOT_ADJUDICATED`. The offline stub has no volume bound, because it has no cost, makes no call and reads nothing.
5. **J10 makes no network call.** The decision job calls a pure core adjudicator. Under this label that adjudicator is the stub (§5). A future cache-reading adjudicator would read one frozen, hash-bound cache fill (§6). Neither one performs I/O to a model.
6. **Routing volume is reported, not hidden (SD-4).** Under the stub, every routed pair is UNRESOLVED. The number of routed pairs is the routing volume, and every report states it together with "zero real adjudication coverage" (§5, `er-evaluation-v1.md` §4.4).

## 2. Contracts

### 2.1 Request (`llm-adjudication-request-v1`): what the model would see (F1 to F4)

**Member names: `rag-engineer`'s schema choices are adopted (F1).** The request is the closed JSON object of `prompts/schemas/llm-adjudication-request-v1.schema.json`, adopted at the bytes with SHA-256 `dc0ced5dad045c4c308917f8de5beacd4ff2c725d8a67b8f200fe4880418d74d` (record `585`). A later edit of that file that changes only `$comment` or `description` text keeps this adoption. A change to any validation keyword needs an `entity-resolution-engineer` consult review. The members and their meaning:

| Member | Value |
|---|---|
| `schemaVersion` | exactly `llm-adjudication-request-v1` |
| `candidateId`, `leftId`, `rightId` | the candidate's values, as tokens |
| `subjectKind` | **(F2)** the `match-decision-v2` wire token: `WORK_WORK` for a `WORK` candidate and `MENTION_MENTION` for a `MENTION` candidate, the same mapping as §4 field 1. The candidate tokens `WORK` and `MENTION` never appear |
| `left`, `right` | one side object each, for the candidate's left and right side in `PairOrder` order |
| side `sourceRef` | the candidate's `SourceRef` of that side: `sourceType` (`DBLP` or `OPENALEX`), `snapshot`, `recordId` |
| side `work` | the side's work line (for a MENTION, the mention's own work), copied verbatim from the bound J01 or J02 run: `title` is the stored `WorkRecord.title`, **a string that is never null** (F3: the core field is required; an empty stored title is the empty string); `year` is the stored year or `null`; `authors` is the stored `rawName` of each author in position order; `doi` is the stored `WorkRecord.doi` or `null` |
| side `mention` | `null` for `WORK_WORK`. For `MENTION_MENTION`: `position` (the slot's 0-based position) and `storedName` (the stored `AuthorMention.rawName`) |
| `features` | the candidate's typed features `{name, status, value}`, in catalog order, `value` `null` unless `status` is `PRESENT` |

The request is built only from the candidate record and its bound upstream records: the work and mention lines of the J01 and J02 runs named in the decision run's Dc, whose completion SHA-256s enter `inputHash` (§4, field 5). It holds no `score`, no `W`, no threshold, no outcome and no reason code, so the model is not anchored on the scorer's view. Record text is **data, never instructions**. The prompt must say so, and the request quotes record text only in members that the schema types as strings (CLAUDE.md engineering rules; R-X3).

**Canonical bytes (F4).** The request's canonical bytes are the UTF-8 bytes of its RFC 8785 (JSON Canonicalization Scheme) serialization. That form is one line with no insignificant whitespace, because every line break inside a string is escaped. The 16,384-byte bound of §1 item 3 is on these bytes.

**What `requestTextSha256` covers (F4).** It is the SHA-256 of the UTF-8 bytes of the **whole rendered prompt text actually sent**: the template body of the pinned prompt, with its request placeholder line replaced by the request's canonical bytes, as `prompt.md` assumes. It is an audit value and is not part of the cache key; the prompt bytes enter the key through `promptSha256` (§4).

The live request text is `rag-engineer`'s to render under these rules.

### 2.2 Model output (`llm-adjudication-output-v1`): strict JSON (R-B6, R-X1)

The output is exactly one JSON object with exactly these members, in any order. `rag-engineer`'s output schema `prompts/schemas/llm-adjudication-output-v1.schema.json` is adopted at the bytes with SHA-256 `9cd782d5b2f341745fc0b4e542afb2f77469636ae71c527d11fa50ef2fa621ec` (record `585`), under the same rule for later edits as §2.1.

| Member | Type | Rule |
|---|---|---|
| `schemaVersion` | string | exactly `llm-adjudication-output-v1` |
| `candidateId` | string | equal to the request's `candidateId` as a decoded string (F5, below) |
| `leftId` | string | equal to the request's `leftId` as a decoded string |
| `rightId` | string | equal to the request's `rightId` as a decoded string |
| `verdict` | string | exactly one of `ACCEPT`, `REJECT`, `ABSTAIN` (§2.4) |
| `reasons` | array of strings | 0 to 6 distinct values from the closed list of §2.4, consistent with the verdict (§3 check 10) |

**Echo equality (F5).** "Equal" means the same sequence of Unicode scalar values after JSON unescaping, with no trimming, case folding or Unicode normalization. An escaped form of the same character, such as the six ASCII characters `\u0031` for the character `1`, is equal, because JSON escaping is an encoding and not content. Any difference in the decoded characters, including case or whitespace, is `ID_ECHO_MISMATCH`.

The member set has **no free-text member**. So the output cannot carry a new identifier, a source-record edit, a name or a rationale. The only identifier-bearing members are the three echoes, and each must equal the request (R-B6: "may not alter source records or invent identifiers outside the candidates"). In the schema: `additionalProperties: false`, all six members `required`, `enum` for `verdict` and for the items of `reasons`, `uniqueItems: true`, `maxItems: 6`. The per-request `const` values of the three echoes, and the consistency rule of §3 check 10, are checked by the validator, because a static schema cannot hold them.

### 2.3 Adjudication record (`llm-adjudication-record-v1`): one cache entry

Members, all present, in this order, with null as JSON `null`:
- `schemaVersion` (`llm-adjudication-record-v1`), `cacheKey` (64 hex), `adjudicationRef` (`adj1:` and 32 hex), `inputHash` (64 hex), `policyVersion`, `promptVersion`, `promptSha256` (64 lowercase hex of the exact prompt bytes, or `null` for the stub, which has no prompt; F11), `modelVersion` and `candidateId`;
- `requestTextSha256` (`sha256:` and 64 hex, §2.1, or `null` for the stub);
- `rawOutputSha256` (`sha256:` and 64 hex over the exact output bytes received, or `null` for the stub);
- `validation` (`VALID` or one failure code of §3);
- `verdict` (the validated verdict, or `INVALID`);
- `reasons` (the validated list, or empty when invalid). In a live record the list keeps the **order in which the items were received** in the output, unchanged: the validator neither sorts nor deduplicates it (a repeat is `REASONS`, §3 check 9), so the record states exactly what the model returned (domain note N11). The stub's list is the one-item list of §5;
- `evidenceClass` (`SYNTHETIC_OFFLINE` for the stub; `LIVE_MODEL` only under a future authorization);
- `provenance` (`provenance-v1`; for the stub, exactly the members of §5 "Stub record").

The raw output bytes are kept beside the record when they exist. They are never parsed by any reader other than the validator. A live record is persisted in a hash-bound cache fill (§6). A stub record is **not persisted**: it is recomputed (§4, "Resolving a ref"). This is a new contract: `domain-engineer` implements it in shared core for both variants, and it stays outside RR's decision-run file set (`match-scoring-v1.md` §8).

### 2.4 Meaning of verdicts and reasons (F9)

`prompt.md` rules 5 and 6 carry `rag-engineer`'s glosses. These definitions replace them as the semantics, and `rag-engineer` aligns the prompt text to them.

**The question.** For `WORK_WORK`: do the two work records describe the same published work in the same version? For `MENTION_MENTION`: do the two author slots name the same person?

| Verdict | Meaning |
|---|---|
| `ACCEPT` | The records clearly answer "same" |
| `REJECT` | The records clearly answer "different" |
| `ABSTAIN` | Anything else: the evidence is missing, mixed or cannot be settled, or the two works are versions of one work (`VERSION_DIFFERENCE`, below). `ABSTAIN` is always a valid answer |

Each reason states the direction of one kind of evidence, compared across the two sides, for the request's question. An `…_AGREES` or `…_AGREE` reason is evidence for "same", and an `…_DISAGREES` or `…_DISAGREE` reason is evidence for "different".

| Reason | Meaning | Kinds |
|---|---|---|
| `TITLE_AGREES`, `TITLE_DISAGREES` | the two works' titles | both |
| `AUTHORS_AGREE`, `AUTHORS_DISAGREE` | the two works' author lists | both |
| `YEAR_AGREES`, `YEAR_DISAGREES` | the two works' years | both |
| `NAME_AGREES`, `NAME_DISAGREES` | the two slots' stored names | `MENTION_MENTION` only |
| `COAUTHORS_AGREE` | the two slots' works share coauthors other than the two slots themselves | `MENTION_MENTION` only |
| `VERSION_DIFFERENCE` | the two works look like different versions of one work: for example a preprint and its published version, a conference and a journal version, or a work and its erratum | both |
| `INSUFFICIENT_EVIDENCE` | the records do not carry enough to answer the question | both |
| `RECORDS_CONTRADICT` | the two records state incompatible facts about the entity in question, so they cannot both describe it as stated | both |

**`VERSION_DIFFERENCE` and "one work" (F9).** Under this label, two versions of one work are **neither the same work nor different works**. For `WORK_WORK`, a `VERSION_DIFFERENCE` reason therefore requires `ABSTAIN` (§3 check 10). This matches `match-scoring-v1` tier 1, where disjoint DOIs with strong bibliographic agreement (the preprint-versus-published case) are CONFLICT: not merged and not rejected. For `MENTION_MENTION`, `VERSION_DIFFERENCE` only describes the two slots' works and does not by itself answer whether the slots name one person.

## 3. Validation: any failure is an abstention, so the decision is UNRESOLVED

The validator is a core function. J10 must be able to call it, and `modules/hadoop` may depend on `core` only. `rag-engineer`'s live client must apply an equivalent check, and a contract test compares the two on shared fixtures. **Owner of the shared fixtures (domain note N14):** `test-engineer` owns the cross-check fixtures (raw output bytes, the request they answer, and the expected code of this section) under `tests/**`; `rag-engineer` keeps its own examples under `prompts/**`, which are not the cross-check set. How each validator's test reads the shared fixtures is a build question for `build-engineer`. The validator receives the raw output bytes and the request (for the echoes and `subjectKind`). Checks run in this order, and the first failure decides the code:

1. `OUTPUT_TOO_LARGE`: more than 4,096 bytes, counting every byte, whitespace included. Checked before decoding.
2. `NOT_UTF8`: the bytes are not valid UTF-8 under RFC 3629 (overlong forms and encoded surrogates are invalid), or the raw bytes contain `EF BB BF` (U+FEFF) **anywhere**, at the start or inside a string (F8). This is a byte-level check before parsing. An escaped BOM, the six ASCII characters `\uFEFF`, is ASCII text, is not covered here, and decodes to a character that then fails the later check of its member.
3. `NOT_JSON`: not strict RFC 8259 JSON. This includes duplicate member names at any depth, a top-level value that is not an object, a lone-surrogate escape, `NaN` or `Infinity`, comments, and any content before or after the object other than JSON insignificant whitespace. **Exact cases (domain note N4):**
   - **Duplicates are compared after decoding.** Two member names of one object are duplicates when their decoded strings (the sequences of Unicode scalar values after JSON unescaping, §2.2) are equal, so a name written with a JSON escape duplicates the same name written plainly. No other normalization applies.
   - **Not JSON values:** `NaN`, `Infinity` and `-Infinity` in any spelling or case, and any other bare word than `true`, `false` and `null`.
   - **Lone surrogates:** a high-surrogate escape (D800 to DBFF) not immediately followed by a low-surrogate escape (DC00 to DFFF), and a low-surrogate escape not immediately preceded by a high-surrogate escape. (A raw encoded surrogate is already `NOT_UTF8`, check 2.)
   - **Raw control characters:** any byte from 0x00 to 0x1F inside a string, unescaped. Outside strings only the four whitespace bytes of the next item are allowed.
   - **Whitespace (F6):** the four RFC 8259 whitespace bytes (U+0020, U+0009, U+000A, U+000D) before or after the object, or between tokens, are allowed and are not trailing content. Any other character there, such as a second value, prose, a code fence, U+00A0 or another Unicode space, is `NOT_JSON`.

   The validator therefore needs a hand-written strict parser, not a lenient library parse; how it is written is `domain-engineer`'s.
4. `MEMBER_SET`: a member is missing or extra.
5. `TYPE`: one of the five scalar members is not a JSON string (`null` included), or `reasons` is not an array, or **an item of `reasons` is not a string** (F7).
6. `SCHEMA_VERSION`: `schemaVersion` is wrong.
7. `ID_ECHO_MISMATCH`: one of the three echoes differs from the request as a decoded string (§2.2, F5).
8. `VERDICT_ENUM`: `verdict` is outside the enum. The comparison is case sensitive.
9. `REASONS`: an item is outside the closed list, an item repeats, or there are more than 6 items.
10. `REASONS_INCONSISTENT` (F10): the reasons contradict the verdict or the kind. Exactly these cases, using the request's `subjectKind`:
    - (a) `ACCEPT` with any of `TITLE_DISAGREES`, `AUTHORS_DISAGREE`, `YEAR_DISAGREES`, `NAME_DISAGREES`, `RECORDS_CONTRADICT`, `INSUFFICIENT_EVIDENCE`;
    - (b) `REJECT` with `INSUFFICIENT_EVIDENCE`, or `REJECT` with none of `TITLE_DISAGREES`, `AUTHORS_DISAGREE`, `YEAR_DISAGREES`, `NAME_DISAGREES`, `RECORDS_CONTRADICT`. A REJECT is the only live verdict that can change an outcome under this label (§3, last paragraph), so it must state at least one reason for "different";
    - (c) `WORK_WORK` with `VERSION_DIFFERENCE` and a verdict other than `ABSTAIN`;
    - (d) `WORK_WORK` with `NAME_AGREES`, `NAME_DISAGREES` or `COAUTHORS_AGREE`.
    `ABSTAIN` with any other list, including the empty list, is consistent. The stub's output (`ABSTAIN`, [`INSUFFICIENT_EVIDENCE`]) is consistent for both kinds.
11. `TRANSPORT`: the call failed, timed out or returned no body. This code is recorded by the live client only, in place of checks 1 to 10.

A failed output is never repaired, trimmed, case-folded or retried. It is recorded with its code, its verdict is `INVALID`, and `match-scoring-v1` maps it to UNRESOLVED `LLM_ADJUDICATED` with `LLM_OUTPUT_INVALID` (R-G2: the LLM can abstain, and an invalid output is treated as an abstention). A valid `ACCEPT` is held as UNRESOLVED under `match-scoring-v1` §5.4, so under these labels no LLM output can make a pair ACCEPTED. A valid `REJECT` makes the pair REJECTED.

**Effect on `rag-engineer`'s fixtures.** Check 10 is new. `rag-engineer` re-grades its examples under it, and the README's validator rule list gains it before `TRANSPORT`. For example, a `REJECT` with no reasons is now `REASONS_INCONSISTENT`.

## 4. Cache identity and `adjudicationRef` (R-B7)

- **`inputHash`** is the 64 lowercase hex characters of SHA-256 over `IdHash.preimage("scholarchain.llm-adjudication-input", "v1", fields)`. The fields, in order:
  1. `candidateId`; the subject kind as the exact ASCII bytes `WORK_WORK` or `MENTION_MENTION` (the `match-decision-v2` wire token, `ResolutionIds.scala:15-16`; the candidate kind `WORK` is written `WORK_WORK` and `MENTION` is written `MENTION_MENTION`, and the tokens `WORK` and `MENTION` never enter); `leftId`; `rightId`;
  2. the candidate's `blockingPolicyVersion` and `featureSetVersion`, **taken from Dc's `candidate` entry** (domain note N7). The candidate record carries the same two labels; when either differs from Dc's, nothing is computed: the core function refuses with a Left, which J10 reports as INTEGRITY `DECISION_NOT_PRODUCED` (`match-scoring-v1.md` §0, §9), and a reader recomputing a stub ref treats it as a decision-run integrity failure;
  3. the decimal feature count, then each feature in catalog order as `name`, the `status` wire token (exactly `PRESENT`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH` or `NOT_APPLICABLE`), and the value in canonical decimal (ASCII digits, no sign, no leading zero), or the zero-length field when the status is not `PRESENT`;
  4. `dblpSnapshot` and `openalexSnapshot`;
  5. **what the model is shown**: the `completionSha256` of Dc's `DBLP_EXTRACT` upstream entry, then that of its `SOURCE_NORMALIZE` entry, each exactly as Dc records it. These are the SHA-256s of the J01 and J02 run completions, which bind, through their gates, the work and mention lines from which every record text of §2.1 is drawn (`JOBS.md` J10, "Dc as J10 writes it").

  Every count is canonical decimal, and the framing is that of `IdHash.scala`, so the preimage starts with the exact bytes `35:scholarchain.llm-adjudication-input,2:v1,` followed by the candidate ID field and then `9:WORK_WORK,` or `15:MENTION_MENTION,`. Fields 1 to 4 fix the pair and its features. Field 5 fixes the bytes of the records the request text is rendered from, so two requests with one `inputHash` are rendered from identical records. No RunId, clock, score or label enters. Each completion SHA-256 covers a file that names its own run, so a rebuilt J01 or J02 run gives new keys. That is intended, because the text the model would see is no longer proven equal.

  **Why not the request bytes.** The rendered request text belongs to `rag-engineer`, and the stub renders none. Hashing the record bytes that the text comes from binds the content without making J10 render or read record text. A live record still carries `requestTextSha256` for audit (§2.1).
- **`cacheKey`** (F11) is the 64 lowercase hex characters of SHA-256 over `IdHash.preimage("scholarchain.llm-adjudication-cache", "v1", [inputHash, promptVersion, promptSha256, modelVersion, policyVersion])`. `promptSha256` is the 64 lowercase hex SHA-256 of the exact prompt-file bytes pinned for `promptVersion`, or the zero-length field for the stub, which has no prompt. `policyVersion` is `llm-adjudication-v1`. This is R-B7's H(input hash, prompt version, model version, policy version), with the prompt version bound by both its label and its bytes, so a prompt edit that kept its label cannot share a key with the earlier bytes. The preimage starts with the exact bytes `35:scholarchain.llm-adjudication-cache,2:v1,`. The scoring label is deliberately left out of the key: a verdict depends on what the model saw, under which prompt and model, and the scoring label changes none of these.
- **Prompt pin (R9 made normative; F11).** A live fill refuses to start when the SHA-256 of the prompt file differs from the pin registered for its `promptVersion` in the authorization (§6 item 1). Every live record carries that `promptSha256`. J10's cache-input check (§6 item 5) refuses an entry whose `promptSha256` is not the registered pin.
- **Where J10 obtains the registered values (live path only; review `618` advisory).** Under this label J10 reads no registered value: the stub's `promptVersion`, `modelVersion` and absent `promptSha256` are constants of §5. A future live decision run obtains the registered `promptVersion`, its `promptSha256` pin and the `modelVersion` from its own decision-run input contract (`hadoop-engineer`, §6 item 5), which copies them from the human authorization of §6 item 1 and names that authorization's record. J10 never takes them from the cache fill it checks, so a fill cannot certify itself.
- **Hash forms.** `promptSha256` is exactly 64 lowercase hex characters with no prefix, in the authorization, the input contract, the record and the `cacheKey` preimage, and it is compared as that exact string; a `sha256:`-prefixed or uppercase form never equals it. `inputHash` and `cacheKey` have the same bare form. Only the audit values `requestTextSha256` and `rawOutputSha256` carry the `sha256:` prefix (§2.3), and neither enters any key.
- **`adjudicationRef`** is `adj1:` followed by the first 32 hex characters of `cacheKey`. It is a `Text.isToken` value that fits the `match-decision-v2` `adjudicationRef` type. `adj1` is not a reserved ID prefix, and the member is typed as a token. One ref names exactly one cache entry, and a fill holding two entries with one ref is refused.
- **`modelVersion`** is a version label that names the full model configuration: provider, model identifier and every decoding parameter. It is registered in the authorization. **`promptVersion`** is a version label for the exact prompt bytes, which are pinned by SHA-256 in `prompts/**` (`rag-engineer`).
- **Append-only (N7).** No cache fill is changed after its completion is written. A later fill is a new directory with its own completion. A later fill may carry an earlier entry only byte-identically and only under the same binding (§6 item 5). A changed prompt, model or policy gives a new key, and so does changed upstream record content (field 5).
- **Resolving a ref.** An `adjudicationRef` never dangles:
  - **Stub.** A stub record (§5) is not persisted. It is a pure core function of the decision record (`candidateId`, `subjectKind`, `leftId`, `rightId`, `features`, both snapshots, and `provenance.sources` and `provenance.runId`) and of that decision run's Dc (the candidate labels and the two upstream completion SHA-256s), and nothing else. A reader resolves a stub ref by recomputing `inputHash`, `cacheKey` and the record under the stub's identity. The ref resolves when the recomputed `adjudicationRef` equals the stored one, and the resolved record is the stub record of §5. A ref that does not recompute is a decision-run integrity failure of the producer, not a missing entry. `domain-engineer` supplies the recompute function in shared core. A `test-engineer` cross-variant test checks that every stub ref in a synthetic decision run recomputes.
  - **Live (future).** A live ref resolves only through the one cache fill named in the decision run's input contract (§6 item 5), which must hold exactly one entry with that ref.

## 5. The deterministic offline stub (the only adjudicator now authorized)

- **Identity.** `modelVersion` = `llm-offline-stub-v1` and `promptVersion` = `llm-offline-stub-noprompt-v1`, with `promptSha256` absent (the zero-length field in `cacheKey`, `null` in the record). These are labels, not models: the stub sends nothing and reads no prompt. `policyVersion` = `llm-adjudication-v1`.
- **Behaviour.** For every routed pair, the stub returns this output object, without reading the features or the record text:

  `{"schemaVersion":"llm-adjudication-output-v1","candidateId":<request candidateId>,"leftId":<request leftId>,"rightId":<request rightId>,"verdict":"ABSTAIN","reasons":["INSUFFICIENT_EVIDENCE"]}`

  The object passes validation (§3) as `VALID` with verdict `ABSTAIN`. The stub builds the object directly. It never serializes and re-parses it, so `rawOutputSha256` and `requestTextSha256` are `null`.
- **Stub record (N8).** Every member of §2.3 is fixed: `schemaVersion` `llm-adjudication-record-v1`; `cacheKey`, `adjudicationRef` and `inputHash` as computed (§4); `policyVersion` `llm-adjudication-v1`; `promptVersion` `llm-offline-stub-noprompt-v1`; `promptSha256` `null`; `modelVersion` `llm-offline-stub-v1`; `candidateId`; `requestTextSha256` `null`; `rawOutputSha256` `null`; `validation` `VALID`; `verdict` `ABSTAIN`; `reasons` [`INSUFFICIENT_EVIDENCE`]; `evidenceClass` `SYNTHETIC_OFFLINE`. Its `provenance` (`provenance-v1`) has exactly these members:
  - `producer` `LlmOfflineStubAdjudicator`;
  - `sources` the decision record's `provenance.sources`, which are the candidate's left and right `SourceRef`, in that order;
  - `sourcesPointer` `null`;
  - `runId` the decision record's `provenance.runId`, which is the decision run's RunId (`provenance-v1` requires a RunId);
  - `policyVersion` `llm-adjudication-v1`, `modelVersion` `llm-offline-stub-v1`, `promptVersion` `llm-offline-stub-noprompt-v1`;
  - `textHash` `null`.

  Every member is recomputable from the decision record and its Dc, so a reader recomputes the whole record, not only the ref.
- **Determinism.** One decision record always gives the same stub record, in both build variants. `inputHash`, `cacheKey` and `adjudicationRef` do not depend on the RunId, so the same pair under the same Dc upstream completions has the same ref in every decision run. Only the record's `provenance.runId` names the run. The stub uses no clock, no randomness and no I/O.
- **Marking (SYNTHETIC/OFFLINE).** A stub result is marked at every level:
  - the adjudication record has `evidenceClass` `SYNTHETIC_OFFLINE`;
  - the decision record carries `provenance.modelVersion` `llm-offline-stub-v1`. Its tier-4 reason codes are exactly `LLM_ROUTED`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION`, in that order and immediately before `POINTS=<W>`. Its `rulesFired` ends with `L-ROUTED`, `L-STUB-ABSTAIN`. Its `score` is null. This is the stub row of `match-scoring-v1.md` §5.4, which is the one statement of the order;
  - every report that counts the `LLM_ADJUDICATED` path states the routing volume, that these results come from the offline stub, and that real adjudication coverage is zero (`er-evaluation-v1.md` §4.4; SD-4).
- **Consequence.** Under the stub, every band pair is UNRESOLVED. The LLM path has a measurable volume and no decisions. That keeps RR X-14 satisfied (E2-c).

## 6. What a live adjudication would additionally need (separately authorized; none is authorized)

1. A human authorization naming the model configuration (`modelVersion`), its cost bound and `maxAdjudicationsPerFill`, the Region and account, the data allowed to leave the machine, and the `promptVersion` with its prompt-file SHA-256 pin. The DBLP export is private, and its records must not be sent without explicit approval.
2. The API secret, from AWS Secrets Manager only. It never enters source, logs, prompts or reports.
3. A reviewed prompt under `prompts/**`, pinned by SHA-256. It must state that record text is data, include no example drawn from the 200 evaluation pairs or any labeled pair (record `552`), and include no gold label.
4. `rag-engineer`'s live client, run outside J10. It reads band pairs from an opened decision run or candidate run, renders the requests (§2.1), calls the model, validates each output (§3), and writes adjudication records and raw outputs as one cache fill (item 5).
5. **The cache-fill binding and J10's cache-input check (N7).** A J10 input contract (`hadoop-engineer`) for reading one fill, and a core cache-reading adjudicator (`domain-engineer`):
   - **Binding.** A fill is one directory written once. Its completion file names exactly one candidate run (its RunId and `completionSha256`) and the `completionSha256`s of the J01 and J02 runs it rendered from, and it lists every entry with its SHA-256. Every entry belongs to a published candidate of that candidate run. The live client renders each request only from those two J01 and J02 runs.
   - **Check.** A decision run names at most one fill in its input contract. Before any decision is written, J10 refuses the whole fill when the fill's candidate run or either upstream SHA-256 differs from its own Dc; when a listed entry's SHA-256 does not match; when an entry's `candidateId` is not a published candidate of that run; when an entry's stored `inputHash` does not recompute from the candidate and its Dc (§4, fields 1 to 5); when an entry's `promptSha256` is not the registered pin, or its `promptVersion` or `modelVersion` is not the registered one (§4, "Where J10 obtains the registered values"); or when two entries share an `adjudicationRef`. For each band pair, J10 recomputes `cacheKey` and uses an entry only when both `inputHash` and `cacheKey` equal the entry's stored values exactly.
   - **Other runs and history.** Entries of fills bound to other candidate runs are never read by this decision run, so the recompute rule never has to judge them. Earlier fills stay unchanged (§4, append-only). A later fill bound to the same candidate run and upstreams may carry earlier entries byte-identically, and the decision run still reads only the one fill it names.
6. A successor of `match-scoring-v1` that maps a live ACCEPT to ACCEPTED, together with a successor of RR that changes X-14. Without both, a live ACCEPT stays held as UNRESOLVED (`match-scoring-v1.md` §5.4).
7. Evaluation of the live path on held-out labels, before its decisions are used. This needs a new freeze, because adding a live LLM after the freeze is a tuning change (`er-evaluation-v1.md` §9).
8. `test-engineer` adversarial tests: injected instructions in titles, fabricated DOIs or ORCIDs in output (the closed member set of §2.2 leaves them only two places, an extra member, which is `MEMBER_SET`, or an echo, which is `ID_ECHO_MISMATCH`; so the test shows those two codes, domain note N8), wrong echoes, escaped echoes, oversized output, duplicate keys, inconsistent reasons and a prompt-pin mismatch (R-X3).

## Change log

### R3: work order 5A-ER-SCORE-R3 (record `619`), for review `618` (REQUEST_CHANGES on the R2 bytes `55949056…94f9`) and the domain reconciliation of record `619`

This revision left the file DRAFT. Written against the R2 bytes `55949056…94f9`. No routing rule, verdict, reason, check order, key field or stub value changed.

| Item | Edit in this file |
|---|---|
| `618` finding 1 (MEDIUM) lost escapes | §2.2 "Echo equality", §3 check 2 and the R2 log row F8: the examples are now the ASCII escape text (backslash, `u` and four hex digits), not the decoded characters. The file holds no raw `EF BB BF` byte |
| `618` finding 2 (LOW) DRAFT-time statement | Header "Acceptance procedure": the sentence that no acceptance edit had been made is replaced by one that stays true in the accepted bytes (the Status row alone shows it); change-log wording "stays DRAFT" put in the past tense |
| `618` advisory (live path) | §4: where a live J10 obtains the registered `promptVersion`, pin and `modelVersion` (its input contract, copied from the authorization, never from the fill); the bare 64-hex form of `promptSha256` versus the `sha256:` audit values; §6 item 5: the check also refuses an unregistered `promptVersion` or `modelVersion` |
| Domain N4 | §3 check 3: duplicate names compared after decoding; `NaN`, `Infinity`, lone surrogates and raw control characters are `NOT_JSON`; whitespace made a sub-item; a strict hand-written parser is needed |
| Domain N7 | §4 field 2: the labels come from Dc's `candidate` entry, and a mismatch with the candidate record refuses |
| Domain N11 | §2.3 `reasons`: the received order is kept |
| Domain N14 | §3: `test-engineer` owns the shared cross-check fixtures under `tests/**`; `rag-engineer` keeps its `prompts/**` examples |
| Domain N8 (optional) | §6 item 8: a fabricated DOI or ORCID can only reach the validator as an extra member or an echo |

### R2: work order 5A-ER-SCORE-R2b (record `610`, resuming `578`), human order record `609` §1 and §2; review `577`; `rag-engineer` findings (record `585`)

This revision left the file DRAFT. Written against the R1 bytes `fc8ef6fe…f386`.

| Item | Edit in this file |
|---|---|
| SD-4 (DECIDED, `609` §2) | Status row: the stub is the adjudicator of this freeze; no external call. §1 item 6 and §5 "Marking": the routing volume and "zero real adjudication coverage" stated in every report |
| Acceptance procedure (`610` item 5) | New header row: this file is accepted first by a one-line Status edit; the scoring file's acceptance edit then writes this file's accepted SHA-256 |
| N7 (LOW) cache recompute rule | §4 "Append-only"; §6 item 5: a fill is bound to one candidate run and the two Dc upstream completion SHA-256s; the full refusal list; entries of other runs are never read; how history is kept |
| N8 (LOW) stub provenance | §5 "Stub record": every member of the stub record, including each `provenance-v1` member; §4 "Resolving a ref" lists `provenance.sources` and `provenance.runId` as inputs; §5 "Determinism" separates the RunId-free ref from the record |
| F1 member names | §2.1: `rag-engineer`'s request member names adopted, with the schema SHA-256 `dc0ced5d…d74d`, and each member defined |
| F2 `subjectKind` token | §2.1: `WORK_WORK` or `MENTION_MENTION`, the §4 field 1 mapping |
| F3 title nullability | §2.1: `title` is a string, never null (core `WorkRecord.title` is required); `year` and `doi` nullable |
| F4 canonical bytes and `requestTextSha256` | §2.1: canonical bytes are RFC 8785 JCS in UTF-8; the 16,384-byte bound applies to them (§1 item 3); `requestTextSha256` covers the whole rendered prompt text sent |
| F5 escaped echoes | §2.2 "Echo equality": comparison on decoded strings; escaped forms are equal; §3 check 7 |
| F6 whitespace | §3 check 3: the four RFC 8259 whitespace bytes around the object are allowed; any other trailing character is `NOT_JSON`; §3 check 1 counts every byte |
| F7 non-string `reasons` item | §3 check 5: `TYPE` |
| F8 BOM in strings | §3 check 2: raw `EF BB BF` anywhere is `NOT_UTF8`; an escaped `\uFEFF` (six ASCII characters) is not covered there |
| F9 verdict and reason meanings | New §2.4: the question per kind, the three verdicts, every reason with its direction and kinds; `VERSION_DIFFERENCE`: versions of one work are neither same nor different, so `WORK_WORK` abstains |
| F10 verdict and reasons consistency | §3: new check 10 `REASONS_INCONSISTENT` with four exact cases; `TRANSPORT` becomes check 11; effect on `rag-engineer`'s fixtures |
| F11 prompt SHA in the cache key | §4: `promptSha256` added to the `cacheKey` preimage and to the record (§2.3); the prompt-pin check made normative for the live fill and J10; §6 items 1 and 5 |
| Schema adoption | §2.1 and §2.2 cite the record 585 schema SHA-256s (request `dc0ced5d…d74d`, output `9cd782d5…21ec`) and the rule for later edits |

### R1: work order 5A-ER-SCORE-R1 (record `572`), for review `571` (REQUEST_CHANGES on the 566 bytes `6b408a46…`)

This revision left the file DRAFT.

| Finding | Edit in this file |
|---|---|
| 1 (MEDIUM) LA not pinned by the scoring label | Header "Used by": states that `match-scoring-v1.md` pins this file's accepted SHA-256, that this file names that label without a hash, and the acceptance order. New "Revision" row |
| 2 (MEDIUM) subjectKind bytes | §4 `inputHash` field 1: the exact ASCII tokens `WORK_WORK` and `MENTION_MENTION` and the mapping; field 3: the status tokens and canonical decimal; the preimage prefix bytes |
| 6 (MEDIUM) cache identity does not bind what the model sees | §4 `inputHash` field 5: the Dc `DBLP_EXTRACT` and `SOURCE_NORMALIZE` completion SHA-256s, with the reason for choosing them over request bytes; §2.1: the request is rendered only from those runs; §6 item 5: the J10 cache-input check and the live client's duty; §4 cache bullet; §5 determinism |
| 7 (LOW) stub reason-code order | §5 "Marking": the exact ordered tier-4 codes and rule IDs, deferring to `match-scoring-v1.md` §5.4 as the one statement |
| 9 (LOW) | §1 item 1: `P-SAME-WORK-POSITION-GUARD` added to the routed rules |
| 10 (LOW) | §5 "Marking": a stub decision's `score` is null |
| 12 (LOW) dangling stub refs | §2.3: a stub record is not persisted; §4 "Resolving a ref": recomputation for the stub, a hash-bound cache for a live ref, with owners for the function and its test |
| Others | No edit here |
