# DRAFT v2: Phase 3 acceptance note — NOT SIGNED, NOT ACCEPTED

**Draft prepared by the orchestrator for a human to adopt, edit or reject. It supersedes `../09-DRAFT-acceptance-note.md`. It is not a human gate, creates no acceptance, and authorizes no staging, commit, push, acquisition or Phase 4 work. No `human-gate.md` and no `commit.txt` exist or were created.**

## Offered for acceptance

The candidate set in `07-current-candidate-inventory.sha256` plus the acceptance package and this supplement: 20 domain records with stable IDs, pair ordering, a versioned configuration loader and wire-contract tests; a four-source dataset manifest with validator, schema notes and license records; bounded order-gated scripts; one completed, consumed DBLP acquisition of the full pinned compressed object (registered size and SHA-256); registered real samples (DBLP 10 records, OpenAlex 5, Crossref 1, ORCID CSV 1 row) and labelled synthetic fixtures.

## Evidence

Last successful `sbt check` EXIT=0 with hash-matched current inputs (sbt not rerun); dataset suite 941 tests OK in the repository and in a cache-less copy (`../03-candidate-suite.*`; not rerun after the one documentation edit, whose asserting tests, 76 + 12, were run by the dataset-engineer); stage APPROVEs; readiness APPROVE `../06-...`; focused review of this supplement `06-focused-review.md`; external advisory hash check recorded in `02-`.

## What this does NOT establish

Statistical representativeness or population coverage; linkage yield or identity correctness; a bulk artifact for OpenAlex, Crossref or ORCID; full-corpus content of the DBLP gzip; ORCID access beyond one observed lookup; Crossref beyond 1 of 5 DOIs; Hadoop/Spark/EMR compatibility; any universal legal determination.

## Decisions only the human can make

1. Does validator exit 3 (structurally valid; route readiness BLOCKED for future transfers) satisfy "dataset manifest validation passes"?
2. Representative sample files: adopt, amend or reject the engineering interpretation in `01-sample-coverage-assessment.md` section 2 (shape and variation coverage, no statistical criterion). If adopted, decide whether to carry the unresolved narrow gaps G1 (raw-fidelity and non-`inproceedings` DBLP shapes) and G2 (ORCID record payload shape) as known limitations into Phase 4, or to order a new, bounded work item. They are not waived by this draft.
3. Confirm retention of living persons' names, affiliations and provider-asserted ORCID iDs in this private repository, including four multi-candidate authors left unresolved.
4. Confirm the OpenAlex anchor `A<digits>` tightening before any producer emits OpenAlex anchors.
5. Accept the ORCID 13-versus-19 history (inventory is the current record).
6. Accept the known mtime-only Stop-hook block.
7. Whether and when to commit, and any attribution line (draft: `05-proposed-commit-message-v2.txt`).

Signature, date, scope: ______ (left blank on purpose)
