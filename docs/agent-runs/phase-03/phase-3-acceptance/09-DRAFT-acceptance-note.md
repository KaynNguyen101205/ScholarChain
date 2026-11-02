# DRAFT: Phase 3 acceptance note — NOT SIGNED, NOT ACCEPTED

**This is a draft prepared by the orchestrator for a human to adopt, edit or reject. It is not a human gate, creates no acceptance, and does not authorize staging, commit, push, acquisition, or any Phase 4 work. Phase 3 is accepted only if the human records that decision themselves (a `human-gate.md` they write or explicitly authorize).**

## What is offered for acceptance

The candidate set in `05-candidate-inventory.sha256` (3 tracked modifications, 479 untracked files) plus this package: 20 domain records with stable IDs, pair ordering, a versioned configuration loader and wire-contract tests; a four-source dataset manifest with validator, schema notes and license records; bounded order-gated scripts; registered real samples (DBLP 10 records, OpenAlex 5, Crossref 1, ORCID CSV 1 row) and labelled synthetic fixtures; provenance and evidence for every run.

## Evidence

- Last successful `sbt check`: EXIT=0 (contractTests 456, core 852, core212 852, hadoop 3, sparkAnalytics 5); current Scala/build inputs hash-match it (`01-reconciliation.txt`). sbt was not rerun for this package.
- Dataset suite: 941 tests OK in the repository and in a cache-less copy outside the checkout (`03-candidate-suite.*`).
- Stage APPROVEs (3F, 3G-2, 3G hardening, 3H, 3I) and a separate readiness APPROVE with no blocker (`06-`).
- Matrix against the pinned assignment: `04-acceptance-matrix.md`.

## What this does NOT establish

Representativeness; linkage yield or identity correctness; any bulk snapshot; ORCID access beyond one observed lookup; Crossref coverage beyond 1 of 5 DOIs; Hadoop/Spark/EMR compatibility; any universal legal determination. All four sources remain BLOCKED (SP-ACQUISITION-WORK-ORDER open). See `08-scoped-decisions-and-limitations.md` and `07-carried-findings.md`.

## Decisions only the human can make

1. Does validator exit 3 (structurally valid, sources BLOCKED) satisfy "dataset manifest validation passes"?
2. Is the bounded, not-representative sample set acceptable for "representative legal sample files"?
3. Confirm retention of living persons' names, affiliations and provider-asserted ORCID iDs in this private repository (including four multi-candidate authors left unresolved).
4. Confirm the OpenAlex anchor `A<digits>` tightening before any producer emits OpenAlex anchors.
5. Accept the 13-versus-19 ORCID history (inventory is the current record).
6. Accept the Stop-hook mtime-only false block.
7. Whether and when to commit (proposed message: `10-proposed-commit-message.txt`).

Signature, date, scope: ______ (left blank on purpose)
