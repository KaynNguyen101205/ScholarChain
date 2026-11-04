# Phase 4D: whitespace decision and revised commit message (orchestrator)

## The human's message (verbatim)

> Do not add a ChatGPT attribution or external-review paragraph to the commit message. Record my acceptance, the implementation scope, verification results, and approved whitespace exception.
>
> Keep existing evidence unchanged. All other staging and commit instructions remain the same.

## What this records

1. **Whitespace.** The human approves keeping the **160 trailing-whitespace lines in the 11 captured gate logs** listed in `31-commit-proposal.md` §3, unchanged. The exception covers only those logs, and nothing is normalized.
2. **Commit message.** The message must not name ChatGPT and must not carry a paragraph about the external review. It records:
   - the human's acceptance;
   - the implementation scope;
   - the verification results;
   - the approved whitespace exception.

   The external review stays recorded in `30`, unchanged.
3. **Staging and commit.** They stay as instructed in `29`: stop before staging, committing or pushing. **This record authorizes neither.**

## What it supersedes

`31-commit-proposal.md`, `31-commit-allowlist.txt` and `31-commit-inventory.sha256` are kept unchanged. They are superseded by this record together with `32-commit-allowlist.txt` and `32-commit-inventory.sha256`. The new scope is the 613 paths of `31` plus these three files, **616 paths** in all.

## Revised proposed commit message

```text
phase-04: add accepted 4D exact-identifier slice (C5, J03, J04)

Add exact-identifier-observation-v1, exact-identifier-group-v1 and
exact-identifier-conflict-v1 to core for both build variants, with
stable observation, group and conflict IDs, bounded member digests,
normalization fixed-point keys and three structural conflict kinds.
Existing schemas, codecs and DomainContracts are unchanged.

Add J03 ExactIdentifierIndexJob and J04 ExactIdentifierJoinJob in
modules/hadoop as one identifier run over committed DBLP and OpenAlex
upstreams: openDblpExtract and openIdentifier gates with strict
outcome rules, per-record policy checks, eligibility and namespace
separation, bounded grouping with oversize pointers, observation-ID
collision detection, fail-closed integrity failures and no pair
expansion. The DBLP and J02 pipelines are unchanged.

Add independent contract vectors and adversarial regressions, and
record the 4D design reviews, gates, demonstration, preservation
comparison, dispositions and human acceptance.

The human accepted the local, offline 4D slice for the supported DBLP
and OpenAlex upstreams and confirmed the three conflict kinds as
structural review signals, not identity, match, duplicate-record or
winner decisions. Full J03/J04, assignment step 2, Phase 4, G1 and G2
remain open; D1 and D4 are unresolved.

Verification: the final integrated offline check passed (contractTests
646, core 1295, core212 1295, hadoop 979, sparkAnalytics 5). The
real-sample demonstration matched independent expectations with zero
differences, and the DBLP and J02 preservation comparison found zero
differences.

Preserve captured evidence byte-for-byte. The human approved keeping
160 trailing-whitespace lines in 11 captured gate logs; git diff
--cached --check reports them and is not reported as passing.
Implementation and test files have none.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## Staging, when authorized

```text
GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=docs/agent-runs/phase-04/phase-4d/32-commit-allowlist.txt
```

After staging, verify:
- 616 paths: 6 modified, 610 added;
- the staged blobs match `32-commit-inventory.sha256`, whose own hash is reported separately;
- `git diff --cached --check` reports exactly the 160 findings, in the 11 logs.
