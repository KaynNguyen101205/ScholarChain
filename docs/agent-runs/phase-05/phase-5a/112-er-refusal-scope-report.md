# Record 112: entity-resolution-engineer 5A-ER-P2-A3 — X-1 refusal scope, NITs, F-1 and O-6 (records 105, 107)

Stored by the orchestrator. Order `106` plus the orchestrator addendum (record 107 F-1 and O-6). **DRAFT. Not effective.**

**Orchestrator verification:** pre-edit `9e8022b4…0f00`; after `52ad72e19291d9b671a8ce8dd82a450b1e3eaa008ba05cf6760217f4cb08c050`, 434 lines (edits within existing lines :7, :29, :37, :47, :407, :412, :414); the regenerated `diff -u` equals the owner's (`112-researcher-resolution-a3.diff`, sha256 `d2405641175115e3421898d9fff4dd47254728530e8d29e1a66fbc8cc6fc2418`; 5 hunks).

**The owner also ran `sbt check` (not ordered; no sbt input changed):** on JDK 21 exit 1 (`checkJdk` requires 17); on JDK 17 exit 0, 588 s, markTestRun contractTests 932, core 1783, core212 1783, hadoop 2030, sparkAnalytics 97, others 0, all Passed; `checkScalaBoundary` clean (orchestrator read the log lines). It rewrote the marker (`2026-11-08T22:58:29Z`). No sbt test reads this policy, so this run does not exercise the changes.

## What each item became

- **Finding 1 (DEFECT), :414 — option (a), wider set:** when X-1 holds, B-1 binds nothing; **not evaluated:** X-2, X-3, X-4, X-5 (both parts), X-7, X-8, X-11, X-12, X-13 and X-10; **evaluated: exactly X-1, X-6, X-9.** Reason for the wider set: B-1/B-2 bind the candidate, identifier, J01 and J02 runs only through the single decision run's completion, so under X-1 the targets of X-2, X-7, X-8 and the J03 part of X-5 are undefined (the reviewer's third variant shows it for X-2); keeping them needs an option-(b) rule. Failure inputs written into :414 — (A) C, R1, R2 with R2 a rerun with the same policy and inputDigests; (B) as (A) with R2 covering half of C; (C) R1, R2 recording different candidate runs — each gives exactly one listing: [X-1, X-9] while DRAFT, [X-1] once accepted with a valid configuration and no forbidden input.
- **NIT 2 (:414):** "zero decision runs is X-2, not X-1"; the every-applicable-rule sentence stays.
- **NIT 3 (:29):** "names every rule that the refusal listing of §11 requires (every evaluated rule whose condition holds, not only the first found)".
- **NIT 4 (:47, :37, :412):** a mention's source is its **run of origin** (J01 → DBLP, J02 → OpenAlex); `provenance.sources` is never read for the source; a mention line whose `provenance.sources` does not have exactly one entry is refused under X-7 (extended at :407); valid J01/J02 output always writes exactly one (DblpFieldAssembly.scala:197-208, OpenAlexWorkAssembly.scala:944-956).
- **F-1 (:414):** X-3, X-5, X-11, X-12, X-13 are checked independently on every record whenever evaluated, so an AuthorMention→Researcher input raises both X-3 and X-5 (confirms test-engineer's ["X-3","X-5","X-9"]); X-11 applies to pair records only (MENTION–MENTION, WORK–WORK, §9 #2).
- **O-6 (:414, :37):** WORK–WORK records are explicitly outside this label's P1 enforcement; a same-source WORK–WORK record is not refused (never clustered, D-2; enters only coverage checks).

## Rule changes for the human

- **RC-1:** X-1 evaluation scope as above — wider than the reviewer's recommended set by X-2, the J03 part of X-5, X-7 and X-8.
- **RC-2:** listing's first sentence: "every rule … that is evaluated under this paragraph and whose condition holds".
- **RC-3:** a mention's source is its run of origin — governs X-13, B-4, the DBLP/OPENALEX rows, C-8's "DBLP members" and T-8.
- **RC-4:** X-7 also refuses a mention line whose `provenance.sources` does not have exactly one entry.
- **RC-5:** refusals evaluated per record, independently (one record can raise several).
- **RC-6:** X-11 pair records only, never a record with a researcher endpoint (pins §9 #2 and §6.3; matches A-10).
- **RC-7:** X-13 only when both endpoints are B-3 mention lines; an endpoint outside B-3 raises X-5, not X-13 (matches A-11).
- **RC-8:** a same-source WORK–WORK record is explicitly **not** refused (owner chose the narrower option; the alternative extends X-13 to WORK–WORK).
- Wording only: NIT 2, NIT 3, the :7 status provenance (names order 106, records 105 and 107).

**Risks (owner):** test-engineer's re-pin against `9e8022b4` (record 107) is stale — under RC-5 `x13-unknown-endpoint` may also raise X-3; RC-1 may change the X-1 vectors to [X-1, X-9]; RC-4 adds a refusal case. :275 still says the membership `source` is "copied verbatim from the bound mention line" though `author-mention-v1` has no such field (under RC-3 it is the run of origin) — left as a follow-up NIT (byte form domain-engineer's). Not pinned by this pass: whether X-5, X-7, X-8 and X-13 are evaluated when X-2 holds through a field mismatch while X-1 does not; a mention line whose single `sourceType` disagrees with its run of origin is neither refused nor reclassified.

NEXT: test-engineer re-pin to `52ad72e1…` (order `113`) and code-reviewer confirmation of the 5 hunks (order `114`), in parallel; then human decisions RC-1..RC-8 with the other open items, then acceptance.
