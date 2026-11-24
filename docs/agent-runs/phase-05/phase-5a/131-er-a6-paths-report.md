# Record 131: entity-resolution-engineer 5A-ER-P2-A6 — listed-path rule, RC-24 consequence, closure over outputs (record 129)

Stored by the orchestrator. Order `130`. **DRAFT. Not effective.**

**Orchestrator verification (observed):** pre-edit copy `495fc843…c5f7` (equals the required hash); after `10855bc10230e1fd5258659eb8f63017da00e554418dc946c882b61432a0ee27`, 546 lines; regenerated `diff -u` body equals the owner's; diff stored as `131-researcher-resolution-a6.diff`, sha256 `f0d9f59f5b9cb49696053c84285d507394a2beb951c9bcc6bfedc673e55c0688`, 65 lines, 6 hunks (old -4, -35, -77, -85, -136, -513). "DRAFT. Not effective." appears once. `git status -- modules tests`: only the policy and the two unchanged test-engineer reference files, all untracked. No sbt; no gold or packet file read.

## Rule changes for the human

- **RC-35 (record 129 finding 1; RC-24 kept), §2.1 :80:** an OpenAlex J02 run with no decoding `works` line has no own policy value and is unbound (X-2) although its gates accepted it (JOBS.md:400 refuses only a 0-byte input; :1155's zero-works refusal is DBLP only). Fails closed: S2, no table. The Cc `SOURCE_NORMALIZE` fallback is not adopted; the text says adopting it is a human decision.
- **RC-36 (finding 2), new paragraph :84, referenced at :82 (RC-25), :38 (B-2 item 1), :92 (DL(e)):** each listed path relative, non-empty, no empty, `.` or `..` segment, listed once (as `job-completion-v1` `files`, JOBS.md:331). Part of reading Dc strictly: a violating completion contributes nothing to X-1 and the decision run is unbound.
- **RC-37 (finding 4), §2.2:** four read-set rows for §6.1 class assignment and reasons, §6.3 outputs with their §7.5 fields, §4.4 review items, §7.3 columns and diagnostics; the "Closed" sentence (:148) covers them (T-1..T-10 recompute them).
- **RC-38 (owner-added, beyond the order; flagged for review or rejection):** a listed file is present only if it is a regular file whose canonical path, after resolving symbolic links, lies below the entry's canonical run directory; otherwise absent (no line read; decision run unbound). Closes the symbolic-link route to another run's edges, failing closed.
- **Wording:** Status row records A6; §11 gains the listings below.

## Listings (owner; written into §11 :524)

| Input | While DRAFT | Once accepted |
|---|---|---|
| (a) one decision entry R1 whose completion lists `../R2/decisions/part-0` | S2 [X-2, X-9] | [X-2] |
| (b) one entry whose completion lists one path twice | S2 [X-2, X-9] | [X-2] |
| (c) OpenAlex J02 with zero `works` lines (non-empty input, every line rejected) | S2 [X-2, X-9] | [X-2] |

Record 105, 115 and 121 listings unchanged.

**Owner-raised item for the human and reviewer (not settled):** `authorship-v1` has a `year` field (SourceRecords.scala:598-606) that no §2 artifact supplies; the new §6.3 row states this and reads nothing for it, which under the closure means the field is written absent.

**Assumptions (owner):** "listed once" = no two listed path strings byte-equal. **Risks (owner):** case-insensitive file systems could let two byte-different paths name one file (inflates D-3 only; no over-merge); re-pin must target `10855bc1…` with vectors (a)-(c); no decision run can exist until domain-engineer defines the decision-run completion (with the listed-path rule) and canonical `match-decision-v2`.

NEXT: code-reviewer confirmation of the 6 hunks, including RC-38 and the `year` item (order `132`); then the test-engineer re-pin (order `120`, re-targeted to `10855bc1…`).
