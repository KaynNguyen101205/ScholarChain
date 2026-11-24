# Record 017 — Human decision: scoped implementation exception for Python git-blob hashing

- Date: 2026-11-14. The human's decision is in §1, reproduced as received. The orchestrator recorded it and authored none of it.
- **Scope:** an implementation exception for this local candidate only. **It is not phase acceptance.** It authorizes no commit.

## 1. Decision (as received)

```text
Accept the Python Git-blob hashing deviation for this local candidate.
Do not switch back solely to match the originally named command.

Record this as a scoped implementation exception, not phase acceptance.

P13-CR3 must verify:
- The blob preimage uses the correct header, byte length and raw content,
  with the repository's actual object-hash algorithm. Unsupported formats
  must fail explicitly.
- Symlinks hash their link-target bytes without following the target.
- File type/mode checks remain separate; matching a blob hash alone does
  not establish a clean tree.
- Content comparison does not trust Git filters, stat caches or
  assume-unchanged settings.

Retain the existing 9,211-file comparison evidence. Add focused coverage
only where the existing tests leave these behaviors unverified.

Correct the rationale: git hash-object --stdin --no-filters could also
consume already-read bytes without reopening the pathname. The Python
implementation is an accepted local implementation choice.

Continue the planned regression coverage, candidate manifest v3,
disposable-copy replay with real sbt check and the exported evidence
variable, then P13-CR3. Do not claim N-5 end-to-end verification until
that replay passes. No commit or phase acceptance is authorized here.
```

## 2. Rationale correction

Record 016 §1 lists infra-engineer's reasons for not using `git hash-object`. One of them, that it "would reopen each file", is **not a valid reason**: `git hash-object --stdin --no-filters` can hash bytes that have already been read, without reopening the path. The Python implementation stands as an **accepted local implementation choice**, not as a technical necessity. The two remaining reasons are not relied on for acceptance: `hash-object` with a path argument follows symlinks, and `--stdin-paths` is line-based.

## 3. Retained evidence

infra-engineer reports (record 016 §1) that `git hash-object --no-filters --stdin-paths` over all 9,211 HEAD entries of the checkout reproduces the HEAD blob IDs, and that `tree_state` reports clean on the same tree. This was the agent's observation. The orchestrator did not re-run it.

## 4. Orchestrator observation for P13-CR3 (source reading, not a finding yet)

- `scripts/lib/tree_state.py:181` chooses the hash algorithm from the HEAD ID length: `"sha256" if … len(...) == 64 else "sha1"`.
- It does not read the repository's declared object format (`git rev-parse --show-object-format`).
- Whether this satisfies "the repository's actual object-hash algorithm; unsupported formats must fail explicitly" is for P13-CR3 to decide. test-engineer has been asked to cover it (addendum to WO-P13-T1R3, below).

## 5. Actions

- An addendum to WO-P13-T1R3 (test-engineer) asks for focused coverage under the heading "blob-hash exception coverage", only where existing tests leave gaps:
  - preimage correctness, cross-checked with `git hash-object --no-filters`;
  - an `--object-format=sha256` repository, and malformed or unsupported ID lengths;
  - symlink link-text hashing without following the link;
  - mode and type checks kept separate from content;
  - filters, stat cache and assume-unchanged, naming existing cases rather than duplicating them.
- P13-CR3 will be given the four verification points of §1 verbatim.
- N-5 is **not** verified end to end until the v3 disposable-copy replay, run with real `sbt check` and `SCHOLARCHAIN_EVIDENCE_ROOT` exported, passes.
