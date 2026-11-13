# Record 009: P9-CR1, read-only code-reviewer review of the R1 snapshot

Author: orchestrator, 2026-11-13. Summarizes the code-reviewer's hand-back report (the reviewer wrote
no file). The finding text is condensed and the IDs, severities, owners and rulings are as given.
Not an acceptance.

Reviewed snapshot: the R1 bytes in record 008 (§5 fixture hashes, R1 inventory) plus the P9-B1
`build.sbt` (`b67bea75…cca49`). test-engineer's `tests/adversarial/rag-runtime/**` was not in scope
(it was being written concurrently).

**Verdict: REQUEST_CHANGES.**

Reviewer's limits (added after P9-CR1b, finding CR1b-10): the reviewer has no Bash. It recomputed no
SHA-256 value, including the Phase 8 quote hash, and it executed no test or command. Test counts and
replay outputs come from record 008.

## 1. No-finding checks (reviewer)

- Fixture versus record 002 §0-§5 and §7: every value checked; no mismatch.
- `Oracle.CaseStatus`: all 40 §8.6 statuses and dispositions are correct. INJ-9 is tested
  separately. Injection case atoms and citations match the §8.6 columns. No expectation is computed
  by the code under test.
- Verifier: typing comes before outcome; path evidence is not edge evidence; identity is verified
  only by IDENTITY_MATCH; NFC and whitespace handling; §8.3 boundaries (0.375, 7/3, 1.8, 13/7); §8.4
  order; RANKING/M_max completeness; rendering from verified atoms. All correct except CR1-1/2.
- Safety: typed template parameters; ambiguity abstains with `scr1:` IDs; RUN-OLD and WALL are never
  read for §7 questions; separate bundles; bounded timeouts and retries; SYNTHETIC_FIXTURE
  provenance is visible.
- Boundary: Scala 3 only; no `core212`; no `scholarchain.rag.embedding` or `prompts/embedding`; no
  network, HTTP, AWS SDK or getenv in `modules/rag/src`. The Phase 8 quote matches lines 41-55
  verbatim (line 56 is blank).
- Core reuse: `StableIds` for evidence, bundle and answer hash. The local audit stays in
  `scholarchain.rag.runtime`.

## 2. Findings and routing

| ID | Severity | Summary | Owner | Routing |
|---|---|---|---|---|
| CR1-1 | blocking | Keyword typing rule bypassable: DESCRIPTIVE "Alice Nguyen has more than" citing SEM-5 would be VERIFIED and rendered; "ignore all" can reach `uncertainty` | orchestrator (spec), then rag-engineer | Successor rule in record 010 (A1 §1); then P9-R2 |
| CR1-2 | material | DESCRIPTIVE about a community (SEM-3/4, subject COM1/COM2) is always malformed; contradicts §8.1 "exactly one subject" and the synthesis prompt | rag-engineer | P9-R2 (implementation defect, no spec change) |
| CR1-3 | material | §5.5 bounded path B-G with `maxPathDepth = 2` (NO_PATH_WITHIN_DEPTH, not "not connected") is untested | rag-engineer | P9-R2 |
| CR1-4 | minor | Non-propagation checks compare token strings; no number words; the test regex copies the verifier | rag-engineer | P9-R2, with A1 §2 |
| CR1-5 | minor | Free-text number detector misses "one", tens, ordinals, non-ASCII digits | rag-engineer | P9-R2, per A1 §2 |
| CR1-6 | minor | Default `vectorLimit` 10 is not sourced; assignment line 2415 gives 30 | orchestrator decision; rag-engineer | Decided in A1 §3: 30 |
| CR1-7 | minor | Atom marker "instruction" rejects legitimate text such as "instruction scheduling" | rag-engineer | P9-R2, per A1 §1.4 |
| CR1-8 | minor | Fresh-process reproducibility shown only for RQ1-F | orchestrator | Gate step: all 12 questions, twice each, in fresh processes |
| CR1-9 | minor | FixtureSpec encodes only part of §3, §4, §5.4 | rag-engineer | P9-R2 |
| CR1-10 | minor | Unbounded atom arrays and raw synthesis output | rag-engineer | P9-R2 |
| CR1-11 | minor | Malformed claims list all cited IDs as "mismatched" | rag-engineer | P9-R2 |
| CR1-12 | minor | INTERNAL_ERROR keeps only the class name; some main-thread exceptions skip the audit | rag-engineer | P9-R2 |
| CR1-13 | minor, optional | `rag` uses Typesafe Config transitively through `core` | build-engineer | Deferred, not repaired in P9-L1. sbt `dependsOn(core)` exports core's compile dependencies, so the build is correct. A second edit to the `rag` block would widen the Phase 8 merge conflict (record 007 §1). Recorded as an open hygiene item |

## 3. Rulings on the oracle questions and assumptions

- **ORACLE-DEFECT-1: a genuine contradiction in record 002.** §8.2, rule 4 and §8.5 verify and
  render any verbatim, well-formed DESCRIPTIVE excerpt. They also put unverified DESCRIPTIVE text
  into `uncertainty`. §8.6 "Injection" forbids SEM-5 text in an accepted claim or summary. The
  implementer's keyword typing is not an acceptable resolution, and neither is "SEM-5 is unusable",
  which is fixture-specific. The reviewer proposed item-level quarantine with no change to any §8.6
  literal. The reviewer also noted that its own CR-0 approval of record 002 missed this.
- **ORACLE-DEFECT-2: the token reading is correct and necessary.** A substring reading is
  unsatisfiable: "2015" contains 5, E's ID ends in 05, and the hashes contain digits. It is sufficient
  for rendered outputs. The detector is too loose to be normative. A clarifying successor rule
  should define the number token and require numeric comparison. This changes no literal.
- Assumptions accepted:
  - WALL maxTeam works A = W7 and G = W5, W8 (derived from §2);
  - `shortestPathCount` 0 for NO_PATH outcomes, where 0 means "within the bound" for
    NO_PATH_WITHIN_DEPTH, to be documented;
  - competition ranks D 1, E 1, A 3;
  - "mismatched" = cited in-bundle items matched by no atom, except for malformed claims (CR1-11);
  - embedding labels and RUN-CUR as the semantic run;
  - the case → host-question table.
- Keyword lists for relational and identity content are acceptable only as a documented limit of
  the offline fixture, and are not an injection defence. A reviewed successor rule is needed before
  D-LLM.

Next: record 010 (A1) goes to independent re-review (P9-CR1b) before P9-R2 implements it.
