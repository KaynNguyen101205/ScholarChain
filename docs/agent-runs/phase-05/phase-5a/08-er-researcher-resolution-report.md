# Record 08: entity-resolution-engineer report, work order 5A-ER-P2 (`researcher-resolution-v1` DRAFT)

Stored by the orchestrator. Order: `07-er-researcher-resolution-order.txt`. File written by the owner: `modules/entity-resolution/policy/researcher-resolution-v1.md`, 357 lines, sha256 `723c4e99989014bd165ed7840559e442cfedca52a47266151ec765c529cbbdb8` (orchestrator re-hashed: match). Status DRAFT; not effective.

**Orchestrator note.** `git status` also shows `docs/phase-04-hadoop-report-addendum.md` (12,600 bytes, mtime 2026-11-08 08:58 -0600). It was not in the pre-existing inventory and no Phase 5A order produced it. Its header says documentation-engineer wrote it "on the project owner's instruction". It is outside this work order, and it is left untouched and unstaged.

## Owner's report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P2. Authority: human order 00 §3 (#4), records 02 and 04. Baseline HEAD 6a4182d921fed1d625607a66621ff443b14a51db (checked with git rev-parse). Build variants: policy text only. The contracts it proposes (`match-decision-v2`, `researcher-v2`, `researcher-membership-v1`, `researcher-count-v1`, `resolution-run-completion-v1`, `review-queue-item-v1`) are domain-engineer work in shared `modules/core` source for both `core` (Scala 3) and `core212` (Scala 2.12). Their Scala is not defined here.

FILES CREATED: modules/entity-resolution/policy/researcher-resolution-v1.md (357 lines), sha256 723c4e99…bdb8. Header status: DRAFT, not effective, pending E5/E6/E7 and the open choices, `code-reviewer` review and human acceptance.
FILES MODIFIED: none. I did not touch blocking-key-v2.md or candidate-features-v2.md; neither existed when I checked.

COMMANDS RUN (all read-only except the one Write): `git rev-parse HEAD`; sed, grep and cat over core sources to check citations: SourceRecords researcher-v1 (:417-560) and authorship-v1 (:591-656), StableIds, Ids, IdHash, Values (:93-97), WireEnums, GraphRecords (:586-757, :709-711), Utf8Order PairOrder, and GraphExportReader:101; the same over the ER policy files, JOBS.md and the 4K records; the k=2000 report.txt; candidate-a run-outcome.json counters; gate: `git status --porcelain`, `git diff --stat`, `sha256sum`, `wc -l`.

TEST RESULTS: none. This order is policy text only, and its stated gate is git status. I did not run `sbt check` or a gold-set evaluation: no code changed and no gold set exists.

VALIDATION RESULTS:
- Gate: `git status --porcelain -- modules/` shows only `?? modules/entity-resolution/policy/researcher-resolution-v1.md`. `git diff --stat` is empty. The only other untracked paths are not mine: `docs/agent-runs/phase-05/` and `docs/phase-04-hadoop-report-addendum.md`.
- Counts rechecked: k=2000, from report.txt lines 10/18/21/23/24/48/50: 12,027 works; 21,387 mentions; 32,287 J08 within-work coauthor pairs (not ER candidates, never a denominator); 2,779 zero-author works; `AUTHOR_ORCID_ASSERTIONS` 4,630 (line 11). candidate-a: `SIDES_MENTION` 44, `NO_CROSS_SOURCE_PARTNER_MENTION` 6, `OVER_CAP` and `ALL_PARTNERS_WITHHELD` 0, so 38 mentions have a published candidate.
- Metrics: precision, recall, F1, resolution coverage, unresolved rate all N/A (0 decisions, 0 gold labels). Under current policies the k=2000 table reads MAPPED 0, researchers 0, UNCOVERED(NOT_IN_CANDIDATE_SCOPE) 21,387, unresolvedRate N/A (0/0). candidate-a cannot produce a table, because no decision run exists (refusal X-2); 38 of 44 is candidate coverage, not resolution coverage.

What the policy contains:
- §1 Binding: one resolution run binds exactly one decision run and one decision-policy version; field-by-field, path-independent; pair scope inherited, never widened.
- §3 Duplicate decisions: `PairOrder`; same-outcome duplicates collapse and are counted; different outcomes become CONFLICT (`DUPLICATE_DISAGREES`) and never form an edge.
- §4 Clustering: edges are ACCEPTED mention-to-mention decisions only; components; singletons never minted. Minting blocks: C-1 REJECT inside; C-2 CONFLICT inside; C-3 same work at different positions; C-4 two ORCIDs (every E5 option); C-5 two OpenAlex author IDs (gated by E6.2); C-6 oversize; **C-7 (added beyond record 04)** an anchor value carried by two separate clusters. A blocked cluster is held as CONFLICT with a review item, never minted, never split by heuristic. An UNRESOLVED decision inside a cluster does not block it and is counted.
- §5 Researcher IDs: never from a name, no runId or decision ID. Ladder: ORCID, then OpenAlex author ID, then `scc1`, else UNRESOLVED(`UNANCHORED_COMPONENT`). E5 as options A/B/C, E6 as E6.1 and E6.2, E7 as A or B with variants a1/a2, each with consequences; recommendations marked as not rulings. `scc1` hash input: label, member count, sorted member mention IDs. ORCID listing outputs never read.
- §6 Mention classes: MAPPED, CONFLICT, UNRESOLVED, COVERED_ALL_REJECTED, UNCOVERED(reason), exclusive, mapped to `authorship-v1`. Unlinked mentions never counted as researchers.
- §7 `researcher-count-v1`: header, denominator (author slot), DBLP/OPENALEX/ALL rows, columns and ratios, invariants T-1 to T-10, one-row-per-mention membership file.
- §8 k=2000 units and candidate-a scope. §9 the 13 gaps in `match-decision-v1` and the matching `match-decision-v2` fields. §10 worked synthetic examples X1–X7 and a combined table (12 mentions, 2/4/2/3/1 by class, unresolvedRate 6/11). §11 refusals X-1 to X-10. §12 open choices OC-1 to OC-3.

ASSUMPTIONS: The 25 DBLP / 19 OpenAlex split of the 44 mentions comes from record 04 (counters do not split by source; the per-source split of the 6 uncovered is unknown). Source-asserted ORCID and OpenAlex author values are read from J01/J02 `source-identifier-assertion-v1` lines in namespaces `orcid` and `openalex-author` on mention subjects. Using those values only to block minting (C-4, C-5) is conflict detection, which consult record 02 item 1(a) permits.

RISKS: Under E5-A, `researcher-v1` cannot list an asserted ORCID in `externalIds` without forcing an `orcid:` ID (SourceRecords.scala:494-517); `researcher-v2` needs a separate field for asserted, non-identity values. `scc1` IDs change whenever membership changes (no supersession in v1). GraphExportReader.scala:101 must add `scc1:` (and `md2:`) to its prefix list in the same change (spark-engineer). Under P1, DBLP mentions connect only through OpenAlex mentions, so cross-work DBLP author disambiguation stays structurally limited. The OC-1 cluster bound of 1,024 is not evaluated. `orcid:` IDs and raw names must not be copied into tracked files without a human decision.

MANUAL ACTION REQUIRED: the human decides E5 (A/B/C), E6.1 (A/B), E6.2 (A/B), E7 (A/B, and a1/a2 if A), OC-1; and record 04 E1 and E4. OC-3 (a DBLP homonym-suffix check) goes to an ER consult and the human.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: `code-reviewer` reviews this DRAFT (read-only), then human acceptance with the E5–E7 decisions. Then domain-engineer writes the proposed contracts in both `core` and `core212`, the E1 owner implements the resolution run, test-engineer derives independent vectors from §10 and T-1 to T-10, and ER does a consult review before `code-reviewer`.
