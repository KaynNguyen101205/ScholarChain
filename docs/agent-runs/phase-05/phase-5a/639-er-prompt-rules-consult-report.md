# Record 639: entity-resolution-engineer 5A-ER-PROMPT-CONSULT: CONSULT-APPROVE (order 634)

Stored by the orchestrator. Read-only consult over `prompt.md` (c9b56db6…) and LA (8cb4affa…). The orchestrator confirmed both hashes in records 632 and 635.

## Confirmed

- **Rule 5** (questions and verdicts) restates LA §2.4 without adding or narrowing anything.
- **Rule 6** (reason meanings, the closed list of 12 reasons, check-10 cases (a)–(d)) restates LA, with no added restriction.
- **VERSION_DIFFERENCE**: as stated in LA.
- **Header, cacheKey preimage:** domain, version, field order and bare-hex `promptSha256`; the pin is refused on mismatch; the stub's identity is correct.
- **Header, rendering:** RFC 8785 JCS, one line, ≤ 16,384 bytes, validated first; `requestTextSha256` is audit-only.
- **Rename v1 → v2:** acceptable under LA §4. A label is one set of bytes; v1 was never registered, rendered or sent; LA names no label.

## Advisories (non-blocking)

- **A1.** LA's ABSTAIN row (LA:88, mirrored at P:50) does not limit "versions of one work" to WORK_WORK, while LA:103 and check 10(c) do. The safe direction is to abstain, not merge. A later LA revision could qualify it.
- **A2.** JCS leaves U+2028, U+2029 and U+0085 unescaped. The claim that record text cannot forge the `<<<END-OF-REQUEST-DATA>>>` delimiter line therefore depends on the definition of "line". This matters only on a live path, which is not authorized. The fix is to define "line" for the delimiter or escape those characters, and to add an adversarial fixture (test-engineer).
- **A3 (rag).** The rendered text's line separator and trailing-newline convention are unstated, so `requestTextSha256` cannot be reproduced from the template alone (audit-only). The prompt's "< 4096" is one byte stricter than check 1 (harmless).

## Orchestrator note

LA is final at 8cb4affa…, reviewed in records 627 and 635. A1 and A2 would change LA bytes, so they would cascade into MS's LA pin and need a re-review. Because no live adjudication is authorized, the recommendation is:
- accept LA as is;
- route A1 and A2 into a successor-label revision when live use is first authorized;
- add the A2 adversarial fixture to test-engineer's set now.

The alternative is to fix A1 and A2 before acceptance. That is the human's choice, and it is listed in the return.
