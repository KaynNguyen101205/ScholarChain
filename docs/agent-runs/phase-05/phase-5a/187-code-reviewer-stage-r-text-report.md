# Record 187: code-reviewer 5A-CR-24 — revised Stage-R-only text re-check (record 185): REQUEST_CHANGES

Stored by the orchestrator. Order `186`. Read-only (Read, Grep, Glob); no cache, gold or return file read.

**Confirmed closed:** record 183 F1 (item (4) `python3 -I -B`, matching capture :851; `-I` imports still resolve via capture :82-84), F2 (item (6) word for word equal to record 153 item (6); every item (1) pin names its path and equals a recorded value), F3 (comment lines correct, no added authority — but see finding 1), F4 (accurate against capture :311-312), F5, F6, F7. Re-pins consistent with the validator (:4925, :4927); item (3)(a) matches the documentation-read record (:61, :120, :134-137); the text grants nothing beyond Stage R.

## Findings

1. **BLOCKING (text vs validator):** the manifest entry's `note` field (`dataset-manifest.yaml:979`, "DRAFT: the order is not issued, …") must equal the validator's fixed note for the batch state (`validate_manifest.py:4747-4748`, OVY_NOTES; ISSUED note :945-948; `note` required :930-936), but item (1) says "Every other field and file is unchanged" and the comment allowance covers comments only. Applying item (1) literally fails structural validation (:1246-1247, :1791-1792) and the capture refuses (capture :769-770). Fix: add "note set to the validator's fixed ISSUED note" to item (1)'s manifest list. (Record 183 item 6 missed :4747.)
2. NIT: "every other … file is unchanged" also freezes `LICENSES.md` :65 ("scoped retention, DRAFT") and :67-68 ("not issued, and nothing has been requested"), stale after issuance — allow them or accept as history.
3. NIT: item (1) pins the pre-issuance manifest `62e6e57b…` and DRAFT order `dda08b49…` and then says the orchestrator does not run if any file differs at execution, but both change by design at issuance — state that these two are checked before the issuance change and that at execution the issued files must equal the reviewed issuance change.
4. NIT: manifest :1530 still says "returned 403"; fix together with finding 1 and re-pin.
5. LOW: item (7)'s tracked report puts request URLs, HTTP statuses, outcome codes, matched patterns and byte counts in Git, in literal tension with item (9) / yaml :83, :107 ("only IDs, hashes, counts, stratum keys and digests") — word item (9) "besides the item (7) report".

**Risk (reviewer):** the Stage-R-only limit is procedural — once ISSUED, a reviewed change setting `source_pin` CONFIRMED clears Stage F at the validator (test :176-182); item (8)(b) depends on review of that change.

**Orchestrator disposition:** the issuance text has now needed three rounds because it describes the issuance change in prose. Order `188` asks dataset-engineer to fix findings 1-5 and to prepare the exact issuance change itself (the ISSUED order file and manifest entry, with only the issuance-record path and sha256 left as placeholders), proven valid by running the validator and the capture's gate (no network) against a git-ignored copy with a stand-in record — so the human approves a concrete, tested change rather than a description.
