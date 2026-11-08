# Record 14: entity-resolution-engineer repair report 5A-ER-P1-R1 (`blocking-key-v2`, `candidate-features-v2`)

Stored by the orchestrator. Order `13`; review being repaired: record `12`.

**Orchestrator verification (sha256sum after the repair):**

| File | Before | After | Lines |
|---|---|---|---|
| `blocking-key-v2.md` | `7ddd6ad2…e490` | `c31ee4f6101f19d0c2277cdf8ac6b9bc794a206e66af1e2f5162500fd09234ab` | 421 |
| `candidate-features-v2.md` | `ec3d0571…fbe6` | `512e52d2fc1167e1ede666650c9d91f8873db810a5e10a2d6c4f7c3d50246f10` | 216 |
| `blocking-key-v1.md` | `3699513d…24ad` | unchanged | |
| `candidate-features-v1.md` | `6069a14b…00ca` | unchanged | |

`git diff --stat HEAD`: no tracked-file change. Both headers still DRAFT.

## Owner's disposition table (verbatim)

| # | Sev | Disposition | Fix location |
|---|---|---|---|
| 1 | MED | FIXED. §5.5 now separates the key outcome from feature status. `NO_KEY` for WV still applies when VN, VS or the year is missing. A venue feature is MISSING only when that side's VN is absent. "No VS" and "no year" give NO_KEY for WV only, and the venue features follow CF2 §4 and stay PRESENT. V5 and V6 now state the feature status. CF2 says explicitly that the venue features do not read VS or the year, and the F6 note now cites BK2 V5. Consult point 5 extended. | BK2 §5.5:134-138; §14.1 V5:324, V6:325; §16 consult pt 5:415. CF2 §2:47; §9.1 F6 note:183 |
| 2 | MED | FIXED. §10 point 1 now limited to "every record both OpenAlex labels accept". Names the v2-only J02 rejects (MALFORMED_FIELD for a non-object `primary_location` or `.source`, and for a wrong JSON type in `source.id` or `display_name`; JOBS.md :481, :482, :487, :508, :512); notes INVALID_TEXT on `display_name` would also be v2-only if the :508 text check applies, and hadoop-engineer must state the complete list. Gives the `"primary_location":"x"` and `{"source":5}` examples and the subject-set consequence. §11 exit evidence measured inside the v2 run: "added pairs" are candidates whose citing blocks are all WV (WORK) or all RA (MENTION), pointer-form candidates counted through block-link lines, no diff against candidate-a. J02 v2 reject counts reported by reason beside the v1 run (d02). H5 and H6 require all of this. | BK2 §10 pt 1:265-267; §11:287-291; §16 H5:399, H6:400 |
| 3 | LOW | FIXED, as decision PC-35. v1-labelled records (candidate-side-v1 and every published record) encode and decode byte-identically. Published schema versions stay -v1 (candidate-block-v1, candidate-coverage-v1, match-candidate-v1, candidate-block-link-v1, candidate-overflow-v1). Only validation changes: family, tag and feature checks scoped to each record's own label. Only new schema: internal candidate-side-v2. New D1a and extended D6 for domain-engineer. CF2 §7 and §11 cross-reference PC-35. | BK2 §3:55-58; §15 header:370, PC-35:379; §16 D1:386, D1a:387, D6:392, consult pt 1:411. CF2 §7:136; §11:210 |
| 4 | LOW | FIXED. J05-Li catalog scoped by label: v1 stays exactly 46 (9+7+23+4+3), names, order and values unchanged; v2 is 54 (9+9+29+4+3, incl. KEYS_WV and KEYS_RA), within 64. Risk stated: CandidateCounters.scala:266-267, :284-289, :298-301, touch :386-389, and CandidatePipeline.scala:326, :353, :391 iterate `BlockingFamily.values`; D1 requires every family iteration to use the label's list. H4 and consult point 7 rewritten. | BK2 §8:217-220; §16 D1:386, H4:398, consult pt 7:417 |
| 5 | LOW | FIXED. "J02 records no venue type (`venueType` None)" in both places. | BK2 §5.1:92; §15 PC-24:373 |
| 6 | LOW | FIXED. CF2 §2 takes v1 §2 "unchanged except §2.8", with a §2.8 line: a subject "was seen" when J05s wrote a `candidate-side-v2` for it. | CF2 §2:39, :41 |
| Adv. | — | FOLDED IN. All-Nd and ordinal checks iterate code points with the int overloads; Scala 2.12 `StringOps.forall(_.isDigit)` and Char loops forbidden; example U+1D7CE; ordinal suffix is the last two code points. Supplementary-Nd vector added to D6 and T2; consult point 4 extended. | BK2 §5.3:107; §16 D6:392, T2:405, consult pt 4:414 |

**Validation (owner):** V5/F6 re-checked: VN `proceedings` → tokens [proceedings], dropped by the stoplist → empty venueSignificant, no VS → NO_KEY for WV; features nameEqual PRESENT 1, TokenInter PRESENT 0, TokenUnion PRESENT 0; BK2 and CF2 agree. V6: NO_KEY for WV, venue features PRESENT. F6 values unchanged.

**Assumptions:** PC-35 is the owner's decision as ordered; domain-engineer implements it; code-reviewer and the human may overturn it. JOBS.md does not settle whether the :508 INVALID_TEXT check applies to `primary_location.source.display_name`, so the policy names it conditional and asks hadoop-engineer for the complete v2-only reject list.

**Risks:** Under PC-35 a reader cannot tell a v1 from a v2 record by schema version alone and must read its label fields. The venue stoplist (PC-26) is still unevaluated.

**Commands (owner):** `sha256sum`, `wc -l` before and after; `git status --short`, `git diff --stat HEAD`, `git log -1`; `sed`/`grep` reads of JOBS.md, CandidateCounters.scala, MatchCandidates.scala, BK1 §2, CF1 §2.8; python3 exact-once string replacements asserting count 1. No sbt, no evaluation (policy text only).

STATUS: COMPLETE. MANUAL ACTION REQUIRED: human acceptance after re-review, including PC-35. NEXT GATE: code-reviewer re-review.
