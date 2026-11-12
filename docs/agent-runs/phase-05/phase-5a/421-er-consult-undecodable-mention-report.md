# Record 421: entity-resolution-engineer 5A-ER-C10 — policy reading on record 418 L-1 (X-5 and a non-decoding mention line): core correct; reference wrong

Stored by the orchestrator. Order `419`. Check-only; no file written; no sbt; vectors JSON not opened; nothing under the held-out gold directory read or listed.

**Orchestrator verification (observed):** policy 7c7b8abd…, reference tool 7e64ae13… unchanged after the reading.

**Ruling (owner):** policy :738 ("A line that does not decode … is not a record, a mention line or a `works` line for any rule") with :682 X-5 requires X-5 for a decision record whose mention endpoint appears only on a non-decoding mention line. Core's [X-5, X-7] is correct for rc4-provenance-sources-empty and -two-same; the reference is wrong, and also wrong for rc4-provenance-and-shared-slot (not raised before: correct listing adds X-5). The reference's STATED full-listing items derived from citations (tool :6903-6921) violate §0 :32. No domain action. Wording W-d1..W-d4 queued for a later policy pass.

## Owner report (verbatim)

STATUS: COMPLETE

**Ruling on L-1 / FINDING-2:** The question is not open. The policy text requires X-5 to hold for a decision record whose mention endpoint appears only on a mention line that does not decode. The deciding sentence is policy :738 (§11 "Per record"): "A line that does not decode under its record contract ... is not a record, a mention line or a `works` line for any rule". X-5 is one of those rules. Its MENTION–MENTION clause at :682 holds when an endpoint "is not the `mentionId` of a mention line of B-3". So the record's endpoint names no mention line, and X-5 holds. Core's [X-5, X-7] is correct. The wrong side is test-engineer's reference, `tests/contracts/tools/researcher_resolution_expected.py`. The X-7 half of 418 L-1 also stands: the reference's STATED entries at tool :6912-6915 claim a full listing that the text they cite does not state (§0 :32).

OWNER: entity-resolution-engineer

WORK ORDER: 5A-ER-C10, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/419-er-consult-undecodable-mention-order.txt. Check-only policy reading. Policy /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md, sha256 7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6 (DRAFT, matches the order).

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN: read-only `cat`, `sed -n`, `grep`, `wc`, `ls`, `sha256sum` and `git status --porcelain`, all inside /home/namkhanh/ScholarChain, with no search of target directories. No sbt, no background command, no redirection, no writes. I did not open the vectors JSON, and I did not read or list anything under the held-out gold directory.

TEST RESULTS: none run (check-only order).

VALIDATION RESULTS (policy line numbers):

1. Text that decides it
   - **:738, §11 "Per record".** The sentence is general. A line that does not decode is "not a record, a mention line or a `works` line for any rule". The same sentence then works through the consequences for other rules: X-4 for a candidate cited by no record, and X-5 for a WORK–WORK endpoint whose only `works` line does not decode. "The line raises X-7 only" describes what the line itself raises. It does not stop rules from holding on other records, because the sentence itself derives X-4 and X-5 right after it.
   - **:682, X-5.** The MENTION–MENTION clause and the J03-observation clause both test "the `mentionId` of a mention line of B-3". By :738, a line that does not decode is not a mention line for X-5. The decision record decodes, so it is a record and X-5 is checked on it. Its endpoint is the `mentionId` of no mention line, so X-5 holds.
   - **:703, S4 evaluation scope.** "X-5: those records' endpoints against the mention lines of B-3 ..." uses the same term, so the same reading applies.
   - **Decoding is the frozen codec's.** :684 says "does not decode under its record contract (... `author-mention-v1` ...)", and :945 says "codec (X-7)". The `author-mention-v1` decoder reads `provenance` through the `provenance-v1` codec (`/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/SourceRecords.scala:221`). That codec validates on decode (:12-13), and the policy cites the same principle for `work-v1` at :726. `Provenance.validate` (:62-73) refuses empty `sources` with no `sourcesPointer`, and it refuses repeated entries (`e.distinct`). So in rc4-provenance-sources-empty and rc4-provenance-sources-two-same, d11's line does not decode. In x1, d11 is an endpoint of the only decision record (d11, o11) (tool :3960-3961), so X-5 holds.

2. Why the other passages do not make it open
   - **:181 (§2.2 ML) and :223 (X-7 read set)** name the lines that are read. X-7 must read every ML line, including lines that do not decode, to check that they decode (:223 "every ML line (decoding; ...)"). Being read for that check does not make a line a mention line for other rules. :738 settles that.
   - **:45, B-3**, "exactly the `mentions` lines", gives the universe. :738 says, for every rule, which lines count as mention lines. The two are consistent, and neither one says that a line which does not decode is in B-3 for X-5.
   - **"decoding" written only for `works` at :682 and (g) :726.** The `works` parenthetical exists because (g) and the year lookup needed it to be explicit (record 137). Leaving out the matching mention wording is a gap in wording, not a contrary rule. No passage says that a mention line which does not decode still carries its `mentionId`, and :738 says it does not. Reading the omission as a deliberate exclusion would contradict :738.
   - **:56 and the X-7 sources clause in :684.** These are §0 :32 citations. They state only that X-7's condition is met, not the listing. The sources clause is not redundant, because it still covers lines that do decode: two or more distinct entries (rc4-provenance-sources-two, where X-5 does not hold and [X-7] is correct), a wrong `sourceType`, and zero entries with a non-null `sourcesPointer`.

3. Sides compared
   - **Core:** `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionRules.scala:620-647`. `mentionIds` takes decoded mention lines only, and `x5` tests MENTION–MENTION endpoints and anchor-namespace observation subjects against that set. This matches :682, :703 and :738.
   - **Reference:** it lists [X-7] for rc4-provenance-sources-empty and rc4-provenance-sources-two-same (built at tool :4430-4439). Its `provenance_ok` (:430-445) is weaker than the frozen validator (it allows empty sources with no pointer and repeated entries, as FINDING-3 notes). Its X-5 therefore counts these lines as mention lines. It is wrong in two places: the line should not decode, and its endpoint should then raise X-5.
   - **Another affected vector, not raised in 412 or 418:** rc4-provenance-and-shared-slot (tool :4440-4445). Both d11 (`[]`) and o11 (`[OPENALEX, OPENALEX]`) fail to decode. The (d11, o11) record and the `openalex-author` observation on o11 both raise X-5, so the correct listing adds X-5 to the reference's [X-7]. Its description, "Both X-7 conditions hold", is also wrong under :738. A line that does not decode is not a mention line for the shared-slot clause, so d12 shares its slot with no mention line. X-7 still holds because d11 and o11 do not decode. This vector is in M-3's set that is currently not bound, but it must be corrected along with FINDING-2.
   - The x1-failure "ev" spec (tool :4375-4384, d13 `[]`) is S1, where X-5 is not evaluated. It is unaffected.

4. Wording item (separate from the ruling, not applied). Queue it for the next ER policy pass together with W-a to W-c from record 415, since any edit moves the SHA-256 and forces re-pins.
   - **W-d1, :682 X-5.** Add the mention analogue of the `works` parenthetical: "an endpoint of a MENTION–MENTION record that is not the `mentionId` of a decoding mention line of B-3 (a mention line that does not decode under `author-mention-v1`, including one whose `provenance` the `provenance-v1` validator refuses, carries no `mentionId` for X-5, as for X-7 and X-13; §11 'Per record')". Use the same wording in the observation clause.
   - **W-d2, :738.** After the `works` consequence, add: "and a MENTION–MENTION endpoint, or an `orcid` or `openalex-author` observation subject, whose only mention line does not decode is the `mentionId` of no mention line of B-3, so its record or observation raises X-5."
   - **W-d3, :221 X-5 read-set row and :45 B-3.** Say "decoding" mention lines. In the X-7 sources clause at :684, note that zero entries with no `sourcesPointer`, and repeated identical entries, already fail to decode under `provenance-v1`, so the clause on its own covers lines that decode.
   - **W-d4.** Add a failure input (g″) under :726. In the baseline, one mention line that is an endpoint of a decision record has `provenance.sources` [] and a null `sourcesPointer`: S4, exactly [`X-5`, `X-7`, `X-9`] while DRAFT and [`X-5`, `X-7`] once accepted.
   - **Reference wording (test-engineer's artifact, not policy):** the STATED entries at tool :6912-6915 turn the citation "s2 :56" into the full listing `refusals == ["X-7"]`, which §0 :32 does not permit. The same pattern appears at :6903-6906, :6907-6912 and :6916-6921. Only "exactly [...]" text may yield a full-listing item. A citation should yield only an "X-7 is in the listing" item. Several refs (":503", ":406") are also stale against the current X-7 line (:684).

ASSUMPTIONS:
- 418 L-1 says rc4-provenance-sources-empty has `sourcesPointer` null, and I take that as given. That matches how the tool builds every mention line (`"sourcesPointer": None`, tool :1146-1150).
- Under the vectors' configuration, the core and reference listings are [X-5, X-7] and [X-7] as 412 reports. I did not open the vectors JSON.
- "Decode" for an ML line means the frozen `author-mention-v1` codec, nested `provenance-v1` included (:684, :945).

RISKS:
- Low. Until W-d1 to W-d4 land, the ruling depends on :738's general sentence and not on the X-5 row itself. A reader of :682 alone could still take the opposite view.
- Correcting the reference changes three expected listings (the two FINDING-2 vectors and rc4-provenance-and-shared-slot) and the STATED entries. That rewrites the 9.5 MB vectors file and needs a re-pin, `--check`, `selftest` and all controls. The FINDING-2 pin should become an ordinary INDEPENDENT check, not be deleted.
- If the reference's `provenance_ok` is tightened to match the frozen validator (FINDING-3), other vectors whose provenance the validator refuses may change too. Test-engineer should list every vector whose listing moves.

MANUAL ACTION REQUIRED:
- Route a test-engineer order, batched with record 415 FINDING-1, FINDING-3, M-1 to M-3, L-2 to L-5 and NIT. It should cover:
  - Make a mention line whose provenance the frozen validator refuses count as not decoding, and exclude it from X-5's mention set and the shared-slot clause.
  - Correct the listings of rc4-provenance-sources-empty, rc4-provenance-sources-two-same and rc4-provenance-and-shared-slot to include X-5.
  - Replace the full-listing STATED items that come from citations (tool :6903-6921) with items that only require X-7 to be in the listing.
  - Turn the FINDING-2 pin into an INDEPENDENT check.
- No domain-engineer action, because core is correct.
- Optionally queue W-d1 to W-d4 for the next ER policy pass, under human acceptance of the DRAFT.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: test-engineer correction of the reference and re-pin, then code-reviewer re-review. The orchestrator observes `selftest` and all controls on the final reference.

Gold-set evaluation metrics (precision, recall, F1, coverage, unresolved rate): not applicable. This is a check-only policy reading, no evaluation was run, and no thresholds changed.

Files read, for reference: /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md (:32, :45, :56, :181, :221, :223, :682, :684, :703, :726, :738, :945); /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/SourceRecords.scala (:12-13, :62-73, :212-221); /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionRules.scala (:620-647); /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py (sha256 7e64ae13..., unchanged; :430-445, :1138-1150, :3960, :4375-4445, :6551-6556, :6903-6921). The policy SHA-256 was 7c7b8abd... before and after the reading.