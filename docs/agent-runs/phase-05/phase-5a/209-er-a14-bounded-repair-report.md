# Record 209: entity-resolution-engineer 5A-ER-P2-A14 — bounded repair before acceptance (human order 198 §1)

Stored by the orchestrator. Order `204`. **DRAFT. Not effective.** No real count.

**Orchestrator verification (observed):** snapshot `bc2e9504…6ee` (= required pre-edit hash); after `6c2b4d99a83d607d55534ee366e3480b42238885aa190e377c70f2deba060530`, 646 lines (was 628); diff `209-researcher-resolution-a14.diff` (orchestrator, from its own snapshot), sha256 `73cf3d845a307774bbc3d2b0974f2c2ba50b744604b5be0f8238b033fcbd0ecb`, 266 lines, 22 hunks; "DRAFT. Not effective." once; `git status -- modules tests`: only the policy and the two unchanged test-engineer files (untracked). The owner wrote nothing else; three `sed -i` substitutions on the policy itself replaced no denied operation.

## Rule changes (owner)

- **RC-57 (F-5, O5): T-12 extended to authorship integrity** (:437): one expected `authorship-v1` line for every B-3 mention in every class — `mentionId`, `workId`, `position` from the mention line, `year` from the works line, `resolution` and `researcherId` from the class (T-1) and ID (T-9) recomputation; (a) missing, (b) duplicate, (c) extra `mentionId`, (d) any differing member → X-10; nothing recomputed from written outputs. New "One `authorship-v1` line per mention" paragraph (:361-362) listing each class's representation; §6.3 (:364) and §2.2 T-12 row (:193) updated.
- **RC-58 (O4): new T-13** (:438) recomputes the complete COMPONENT_BLOCKED and ORCID_SPLIT_ACROSS_RESEARCHERS set (key, members, decision IDs, checks, facts, observation IDs; ID = the `review-queue-item-v1` ID function of the recomputed key); missing, extra, duplicate or differing → X-10. §2.2 T-13 row (:194); :214 corrected to state exactly what each invariant checks and what no invariant checks (membership `componentDigest`, `acceptedDecisionIds`; an emitted decision's cited IDs and `md2` ID; `authorship-v1` `confidence`, `provenance`). "T-1 to T-12" → "T-1 to T-13" throughout.
- **RC-59 (O1): completion read (c)**: for every decision-slot entry, before its completion is read, the run directory handle is opened; the completion's attributes are read relative to it with NOFOLLOW_LINKS before any open; opened only if a regular file with a non-null fileKey, then read again; Dc's bytes come only from that channel. Seven new table rows (:93-99): NoSuchFileException → absent; symlink, directory, FIFO, other, null fileKey → not strict, never opened; failed open/second read/channel read → not strict; agreement → present. Residuals rewritten (:118): (1) adds the completion A-B-A case (not bounded by a listed SHA-256); (2) the earlier read-by-path re-pointing gap no longer arises (rests on PA-5); (4) completion FIFO swap (PE-17, PA-6). Platform evidence (:120, :136-138, :143-144): PE-15 FIFO rejected before open, PE-16 regular completion accepted (single channel read ≤ 4096 bytes in the probe), PE-17 read by path blocks until timeout (exit 124) — VERIFIED from record 205; PA-5 (handle keeps its directory after re-pointing), PA-6 (a swap blocks the open; only an external timeout bounds it) — ASSUMPTION. Mirrors at B-2 item 1 (:40), fail-closed clause (:146), DL(e) (:154), baseline item (2) (:598).
- **RC-60 (O2/F-1):** every completion SHA-256 in the header (all five runs, the decision run's included) is written `sha256:` + 64 lowercase hex as a JSON string, never bare (:76, :390).
- **RC-61 (F-2):** a header-only counter in a form other than the §2.2 (2) number form is written `NOT_RECORDED`; no rule reads it; the run proceeds (:387, :216).
- **RC-62 (F-3/O3):** one result — `openCandidate` reads the outcome only through `readOutcome` (`CandidatePublication.scala:1262-1281`), which checks no counter value (`:1222-1251`), so the run stays bound and T-3/T-4 fails → X-10 (:216).
- **RC-63 (F-4):** `matchPath` must be exactly one of the four strings (exact bytes); any other value is rejected by the codec → the line is not a record (X-14 included) → X-7, plus X-4 if it was the only line citing its candidate (§9 #6, :490).
- **RC-64 (Q-A):** `md2` is not added to `IdGrammar.ReservedPrefixes` in either variant (frozen v1 and namespace codecs unchanged); a dedicated `MatchDecisionV2Id` (`md2:` + 32 lowercase hex) validates record and cited IDs (invalid → X-7); the Spark `NonMentionIdPrefixes` `md2:` entry is a reader classification, not a reservation; domain-engineer reconciles with record 175 before implementing (:503, :375).
- **RC-65 (Q-B):** producer refuses a non-canonical pair; decoder keeps a reversed pair as stored so X-11 can fire; **self-pairs (ER consult decision): producer refuses and decoder rejects → not a record → X-7** (:220, :222, §9 #2 :486).
- **RC-66: new §11 inputs** (:621):

| Input | State | While DRAFT | Once accepted |
|---|---|---|---|
| (o) authorship row missing, duplicate, extra or differing | S4 | [X-9] | [X-10] |
| (p) review item missing, extra, duplicate or differing | S4 | [X-9] | [X-10] |
| (q) completion FIFO, symlink, directory or other; open/second read/channel read fails; fileKey differs | S2 | [X-2, X-9] | [X-2] |
| (q′) completion absent, or run directory does not open | S2 | [X-2, X-9] | [X-2] |
| (r) header-only counter in another form | S4 | [X-9] | not refused; header shows NOT_RECORDED |
| (r′) CO counter in another form | S4 | [X-9] | [X-10] |
| (s) out-of-enum `matchPath` on the only line citing a candidate | S4 | [X-4, X-7, X-9] | [X-4, X-7] |
| (t) self-pair line in addition to the baseline records | S4 | [X-7, X-9] | [X-7] |
| (u) invalid `md2` ID | S4 | [X-4, X-7, X-9] | [X-4, X-7] |

- **RC-67 (wording):** Status row records A14 and the pending gates; §12 notes order 198 §1 authorized A14 and decided Q-A/Q-B; "A1 to A14 is DRAFT".

**Sweep (owner):** records 105, 115, 121, 129, 133, 137, 170 inputs, T-9 (A)-(E), §4.4 (A)/(B), §2/§2.1 examples, X1-X10 and the combined table keep their listings and outputs; T-9 (C)/(D) may now also fail T-10/T-12 (and (D) T-1) — X-10 listed once, no change; record 170 (m) completion now "not read" — same listing; an entry with no completion and a non-opening run directory moves from absent to not strict — identical consequences.

**Assumptions (owner):** the completion file name is a single segment directly in the run directory, fixed by the domain-engineer contract; T-13 depends on a `review-queue-item-v1` ID function of the key alone (not yet defined); outcome readers as of 4255f3b. **Risks:** reference refresh needed (completion states, A-21 now pinned, header-only counters → NOT_RECORDED, (o)-(u), T-12/T-13 output-failure vectors, absent→not-strict labelling); fields still checked by no invariant are named in the policy; PA-5/PA-6 unprobed; evidence JDK 17/WSL2 only; concurrent swap can still block (external timeout only); an `md2` ExternalId namespace stays legal (Spark classification for spark-engineer).

NEXT: code-reviewer review of the A14 delta and cited code (order `210`), test-engineer refresh (order `211`) and domain-engineer reconciliation of Q-A/Q-B with record 175 (order `212`), in parallel; then human acceptance.
