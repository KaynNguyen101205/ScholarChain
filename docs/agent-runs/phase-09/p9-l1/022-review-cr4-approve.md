# Record 022: P9-CR4, read-only re-review of snapshot H: APPROVE

Author: orchestrator, 2026-11-13. Summarizes the code-reviewer's hand-back report (the CR2/CR3
reviewer instance, read-only, no Bash). This is the independent code review required by the
procedure. **It is not a human acceptance.**

Reviewed snapshot: H, `target/p9l1-gates/H/snapshot-H.txt`, 65 paths. The inventory file's SHA-256
is `310368b41dbbd2d1d784cba94af6e412f8c444a489e57dc27379fe3d3caf8149`.

**Verdict: APPROVE. No blocking findings.**

## 1. Closure (re-traced on the code)

- CR3-1: `ClaimVerifier.fold` = `InjectionMarkers.normalize`, applied to both sides of names,
  institutions, identity words, relational words and identity-kind checks. The NBSP "Kofi Mensah"
  input is UNSUPPORTED/REMOVED. No §8.6 or Q text flips.
- CR3-2: `renderedProblem` pre-renders each KEPT verdict inside VERIFICATION, with the same checks as
  `keptClaim`, `assemble` and `researcherRows`. A failure removes only that claim.
- CR3-3: the explain list and plan-error statements are accurate.

## 2. Exhaustive text-predicate pass (reviewer)

The reviewer enumerated 14 predicate families with their normalization: `normalize`, `units`,
`hasDigit`, `NumberTokens`, `fold`, the ID regex, `descriptiveCheck`, `identityCheck`,
`renderableTextProblem`, `renderedProblem` and `assemble`, the resolver `fold`, `sharedName`, the
planner, and the codec. Conclusions:
- **No single candidate claim can fail the whole answer**, apart from fatal JVM errors:
  - every verifier `.get` is guarded;
  - the normalizers and tokens are total;
  - the guard mirrors every assembly check;
  - markers cannot span claims, because each rendered atom ends in "." or a quote;
  - core answer validation cannot be triggered by a candidate.
- The only remaining whole-answer fail-closed path is driven by registry data (abstention summaries
  built from registry values that contain a marker), not by candidates.
- `renderedProblem` cannot throw past its NonFatal guard. It changes no record 002 or A1 value; no
  §8.6 KEPT case renders a violation.
- Test independence holds for the new suites.
- rag-engineer's audit table is confirmed, except the resolver row, which is partly refuted, and a
  missing `sharedName` row (CR4-1).

## 3. Minor findings, recorded as known limitations for this fixture-only slice

| ID | Finding | Reach | Disposition |
|---|---|---|---|
| CR4-1 | `ResearcherResolver.fold` (trim plus lower case) and `AnswerRenderer.sharedName` (exact equality) do not use the A1 normalization. Two registry names equal only after NFC or whitespace collapse would resolve silently to one, and render without a disambiguating ID | Not reachable with the fixture: H1 and H2 are byte-identical "Hana Sato". Record 002 §1 specifies only trim and case-fold | **Known limitation KL-5**, to be fixed by rag-engineer **before a real Phase 5 registry is wired in** (dependency D-P5) |
| CR4-2 | KL-1's abstention-summary example in `RUNTIME-RAG-LOCAL.md:391-394` describes ": " after a name, but abstention rendering never does that. The real residual is registry values that themselves contain a marker | docs only | **Known doc correction**, outstanding for rag-engineer. Not repaired in P9-L1, because any byte change to the reviewed snapshot would require another review round. The accurate statement is in this record |

The orchestrator's decision not to repair CR4-1 and CR4-2 now is recorded for the human. Both are
minor, not reachable with the fixture, and the reviewer judged both acceptable to record.

## 4. Other known limitations carried to the handoff

- KL-1: A1 §1.6 heuristic residuals (marker-list wording, partial names, format characters inside
  names, value-not-meaning number mapping, "top-5", ordinal words), §2.4 enforced by tests only, and
  relational wording that names no researcher.
- KL-2: `claimId` comes from the candidate ID.
- KL-3: BUNDLE_OVER_BUDGET hint 422 versus 429 at assignment line 2563.
- KL-4: CR1-13 (`rag` uses Typesafe Config transitively).
- KL-5: CR4-1, above.

Not verified by the reviewer: hashes and execution; the reviewer did not read the new adversarial
suite or the test-only fixture variants line by line.
