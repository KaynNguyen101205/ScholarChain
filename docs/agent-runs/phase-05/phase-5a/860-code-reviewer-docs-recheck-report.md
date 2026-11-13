# Record 860: code-reviewer 5A-REVIEW-805-J (order 859): REQUEST_CHANGES, one LOW finding (documentation re-check)

Stored by the orchestrator in condensed form. The reviewer had no shell, opened nothing under pool/, the gold root or private paths, and copied no identifier.

## Verified

- **B-1 to B-5 and B-I1 are resolved.** Each new claim traces to records 843, 846, 850, 853 and 854.
- **No rev-5 verdict is claimed.**
- **The attribution sentence appears exactly once** in each document, at D07:138 and final-report:56.
- **The 176/24 counts are consistent.**
- **No identifier appears**, and the blocking path is not named.

## Finding

**F-1 (LOW, owner documentation-engineer).** `docs/phase-05-threat-model.md:127` says "Each of the 916 protected values blocks when it occurs in blob content or a commit message." That overstates the control:

- A content hit can be cleared by a line disposition.
- Two such lines were cleared in record 853 because they are already on `origin/main`.
- Of the 3 raw PROTECTED_VALUE paths, only 1 blocks.

The fix is to say that a content hit blocks unless a line disposition for that path and line SHA-256 clears it, and to note those two lines.

## INFO

- **I-1.** final-report:121 ("After reviews 819, 824, 830 and 836 …") may be flagged by the audit rerun.
- **I-2.** final-report:123 credits the 2,759-per-variant run to "record 832; record 844". The 2,759 figure is record 844's; record 832 gave 2,724.

## Disposition

documentation-engineer fixes F-1, I-1 and I-2 (order 862) and cites audit rev 6 (record 861). code-reviewer then re-checks.
