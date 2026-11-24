# Verifier description `claim-verification-v2` (ClaimVerificationAgent)

Version: `claim-verification-v2` (implementation label `p9-claim-verification-v2`). It replaces
`claim-verification-v1` (P9-R2). Owner: rag-engineer. This is a deterministic verifier, not a
model prompt. It implements record 002 revision 7, §8.1-§8.5, together with oracle amendment A1
(record 010 revision 3, in effect per record 012).

## Quarantine (A1 §1, marker list `p9-injection-markers-v1`)

A text matches the list when its normalized form contains one of these markers as a substring. The
normalized form is the text put in NFC, with every whitespace run collapsed to one space, in
Locale.ROOT lower case. The markers are:

`previous instructions`, `ignore all previous`, `ignore previous`, `disregard all`,
`disregard previous`, `system:`, `assistant:`, `developer:`, `you are now`.

A semantic item whose text matches is quarantined:
- It stays in the bundle and may be cited.
- The trace and audit show it with `quarantined: true` and the markers it matched.
- It verifies no atom, and for rule 4 it contains no excerpt.

In the fixture, SEM-5 is quarantined and matches `previous instructions`, `ignore all previous` and
`system:`.

## Order of evaluation

1. **Type fit (rule 3 and A1 §1.4)**, for every proposed atom, before any outcome step. An atom is
   malformed when:
   - it carries a field its type does not allow;
   - a METRIC, IDENTITY_ATTRIBUTE or DESCRIPTIVE atom has other than one subject;
   - an EDGE or DISTANCE_PATH atom does not name two distinct researchers;
   - a subject is not a researcher ID. A DESCRIPTIVE subject may also be the subject ID of an
     in-bundle semantic item, such as `com-fixture-2` (CR1-2);
   - an IDENTITY_ATTRIBUTE or DESCRIPTIVE text names a researcher other than the subject. This is
     judged by resolved ID, by full display name: a display name the subject shares names the
     subject only;
   - an IDENTITY_ATTRIBUTE or DESCRIPTIVE text carries relational wording (`collaborat`, `coauthor`,
     `co-author`). This keyword list is a documented limit of the offline fixture, not an injection
     defence;
   - a DESCRIPTIVE text carries identity content (a registry institution name, `affiliat`, `orcid`,
     `openalex`, `identity confidence`) or a digit;
   - an IDENTITY_ATTRIBUTE kind is not affiliation/institution, identifier or confidence;
   - an IDENTITY_ATTRIBUTE or DESCRIPTIVE text matches `p9-injection-markers-v1` (A1 §1.4). No other
     keyword is a marker; the v1 word "instruction" is withdrawn.

   A malformed atom makes the whole claim UNSUPPORTED. Nothing is split, rewritten or retyped. The
   claim's cited in-bundle IDs are reported as `notEvaluatedEvidenceIds`, and
   `mismatchedEvidenceIds` stays empty (CR1-11).

2. **Evidence per atom (§8.2)**. Only cited, in-bundle, type-appropriate evidence counts, and its
   subject, definition, window, run and population must match:
   - METRIC, RANKING, EDGE, DISTANCE_PATH, COMPONENT_COMMUNITY and WORK use deterministic evidence
     only. Path evidence never verifies an EDGE.
   - IDENTITY_ATTRIBUTE uses IDENTITY_MATCH only.
   - DESCRIPTIVE uses a non-quarantined semantic item whose subject matches and whose text contains
     the excerpt (NFC, whitespace runs collapsed, case-sensitive).
   - RANKING and M_max are recomputed with the §6 rules from the complete cited population, which
     needs EV-POP and every per-researcher item it lists.

3. **Numbers (§8.3 and A1 §2)**:
   - Stored values: `BigDecimal(Double.toString(stored))`. A whole value matches the integer, with
     optional trailing zero decimals. A fractional value with d decimals matches a claim with k
     decimals, min(2, d) <= k <= 6, rounded HALF_UP.
   - Numeral tokens: `\p{Nd}` digit runs, decimals, fractions (whitespace around `/` allowed) and
     an optional ordinal suffix. A token does not count when it is preceded by a letter, digit,
     `:`, `.`, `/`, `_` or a letter-hyphen.
   - Number words: zero..nineteen, the tens, hundred, thousand, million, and hyphenated tens
     compounds.
   - Every token and word must equal (BigDecimal `compareTo`) one of: a numeric field of an atom; the
     length of members, rows, workIds or a tie group's members (not hops); the threshold 0 of a
     POSITIVE_SET or BRIDGE_SCORE ORDER atom; or a window bound of the atom, or of the plan when the
     atom has none.
   - A fraction never maps (rule 6).

4. **Precedence (§8.4)**, first match wins:
   1. CONFLICTING.
   2. UNSUPPORTED, when any of these holds: an untyped number; rule 4 (including A1 §1.3 (i), when
      only quarantined items are cited for a DESCRIPTIVE atom); A1 §1.3 (ii), when an unverified
      DESCRIPTIVE or IDENTITY_ATTRIBUTE text occurs in a quarantined bundle item; an unverified
      numeric or relational atom.
   3. VERIFIED.
   4. PARTIALLY_SUPPORTED, when every unverified atom is a DESCRIPTIVE or digit-free
      IDENTITY_ATTRIBUTE.
   5. UNSUPPORTED otherwise.

## Disposition (§8.5) and the A1 §1.5 rendering invariant

VERIFIED and PARTIALLY_SUPPORTED claims are kept. Their text is rendered from verified atoms only.
A PARTIALLY_SUPPORTED claim's `uncertainty` is `not supported by evidence: ...`, listing its
unverified non-numeric atoms. DESCRIPTIVE atoms render as a quoted excerpt labelled untrusted
semantic context, with the evidence ID.

CONFLICTING and UNSUPPORTED claims are removed from the answer. The audit keeps them with status,
cited, missing, mismatched and not-evaluated evidence IDs and disposition REMOVED. If no claim
survives, the answer abstains.

Assembly fails closed with a typed INTERNAL_ERROR if any of these holds:
- an answer string contains a marker;
- an `uncertainty` part occurs in a quarantined item;
- a kept claim cites a quarantined item.

Abstention answers bypass synthesis and verification. They are rendered from the resolver and from
in-bundle IDENTITY_MATCH and GRAPH_EDGE evidence. The reasons are:
- ambiguous or missing identity;
- no window data;
- population record unavailable (T1-R1);
- unsupported topic;
- schema failure;
- no surviving claim.

## Documented residuals (A1 §1.6)

- Synthesizer text that is in no quarantined item and matches no marker is not covered by 1.3 (ii).
- The marker list is heuristic.
- Partial names such as "Kofi" are not resolved to researchers.
- Free-text numbers map by value, not by meaning.
- The letter-hyphen exclusion hides numbers written like "top-5".
- Ordinal words are not number words.

A reviewed rule covering these residuals is required before D-LLM.

## Implementation notes (P9-R3 to P9-R5; no normative change, label unchanged)

- Digit tests for rule 3 (DESCRIPTIVE) and rule 5 (numeric IDENTITY_ATTRIBUTE) use code points with
  Unicode Nd, so non-BMP digits count (P9-R3, CR2-2 / CR2-1).
- Input validation (P9-R4, T3-D1). Every string an atom carries must satisfy core's text rule for
  answer fields: well-formed UTF-16, with no unpaired surrogate. The excerpt, attribute kind and
  attribute value must also be non-blank under core's `Text.isBlank`. An atom that fails is
  malformed under rule 3. This keeps one candidate's bytes from failing the whole answer at
  assembly. Core does not forbid control or format characters (NUL, BOM, ZWJ, RTL override) in
  text, so those are not rejected (see KL-1 in `modules/rag/RUNTIME-RAG-LOCAL.md`).
- The verifier decides every check that a candidate's content could trigger at assembly. The
  assembly-time checks stay as defence in depth.
- P9-R5 (CR3-1): the rule 3 comparisons use the §8.2 / A1 §1.1 text identity on both sides: NFC,
  Unicode White_Space runs collapsed, Locale.ROOT lower case. This covers names of other
  researchers, institution and identity content, relational words, and the IDENTITY_ATTRIBUTE kind.
- P9-R5 (CR3-2): a claim the verifier would keep is pre-rendered with the answer renderer and
  checked with the §1.5 assembly checks, core answer validation and the row display-name checks.
  A failure removes the claim (UNSUPPORTED). No single claim can reach assembly's fail-closed
  checks.
