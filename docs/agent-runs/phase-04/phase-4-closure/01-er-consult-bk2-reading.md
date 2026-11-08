# Recorded entity-resolution-engineer consult: the `blocking-key-v1` §2 reading (R14 "BK §2 wording LOW")

**Authority.** This record rests on three sources:
- human order `00` (Phase 4 closure), item 1, which covers the bounded R14 owner repairs;
- consult 4C-ER-C1, by entity-resolution-engineer, the owner of `modules/entity-resolution/policy/**`. The orchestrator stores the consult here, and entity-resolution-engineer wrote no file;
- `blocking-key-v1.md` line 41, which accepts "a recorded `entity-resolution-engineer` consult" as a route for reconciling this wording. Code-reviewer finding 2 (`phase-4e/21-code-reviewer-step4-report.md`:85-89) names the same route as an acceptable fix.

**No bytes change.** `blocking-key-v1.md` keeps its SHA-256 `3699513d…`. That hash is pinned by:
- `tests/contracts/tools/candidate_expected.py` (`verify_policy`);
- `CandidateVectorContractSpec.scala`:563-573;
- the frozen `candidate-*.expected.json` files.

So an edit in place is barred by the policy header (line 7) and by those pins.

## The finding

The finding was first observed in 4E (`phase-4e/17`:20-28, D1). It was ruled in `phase-4e/18`, and has been carried since then through `phase-4f/56`:109 and ledger R14.

- **Line 42, the reference obligation,** requires the reference to record every code point of every string it passed to `bt` or `tokens`: the input, its NFD form and its final NFC form. It also requires every code point the reference classified under §10 step 5, which are the components of a `rootKeyText` input.
- **Line 43, the harness obligation,** derives on the JDK the input plus its NFD and NFC forms for **every** vector input, a `rootKeyText` input included. It fails the gate when any of those code points is missing.
- **The mismatch.** For a `rootKeyText` input, the harness asks for NFD and NFC code points that line 42 does not explicitly ask the reference to record.
  - A false pass is impossible.
  - A minimal, literally conforming reference could fail the gate.
  - The current reference records the superset (4E ruling D1), so the gate passes today.

## Authoritative reading (consult 4C-ER-C1)

1. Line 43, the harness obligation, is the gate.
2. Line 42 states a lower bound on what the reference records. It is not an exhaustive list.
3. A conforming reference also records the NFD and NFC code points of every `rootKeyText` input, as line 43 derives them.
4. Recording more than line 42 lists stays conforming. 4E OQ-5 (`phase-4e/16`:137-142) already ruled that no clarification is needed for soundness.
5. `candidate-features-v1` §2.2, which restates the same scope, is read the same way.

**Effect.**
- The R14 item "BK §2 wording LOW" is closed by this recorded consult.
- No policy text, label, vector, expectation or test changes.
- Any future label that rewrites §2 should fold this reading into the text.
