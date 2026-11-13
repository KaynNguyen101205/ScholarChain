# Record 822: entity-resolution-engineer 5A-ER-RB1RB3-D2 (order 820): COMPLETE. Both DRAFTs revised to D2

Stored by the orchestrator. The orchestrator verified the hashes and line counts below itself. No code, sbt or commit, and no frozen or accepted policy byte changed.

| File | D2 SHA-256 | Lines | D1 SHA-256 |
|---|---|---|---|
| `modules/entity-resolution/policy/exact-identifier-v2.md` | `381812b42b364fb94a4f75d2a705632dd3b15f740bfaa62885da1ca74244dfb6` | 504 | `f3a5ab49…` (421 lines) |
| `modules/entity-resolution/policy/candidate-features-v3.md` | `ad665a3ad38507d298cab45979a4bff99112aabe3ce7bf4c08c1f6dfb75a4a53` | 497 | `8a8785d3…` (441 lines) |

## Disposition of review 819 Part B

| Finding | File | Resolution in D2 |
|---|---|---|
| B1 | CF3 | Q2's author is genuinely family-less under `blocking-key-v1` §3 (`, ana`, PC-1), so Q2, C1 and C3 keep K = 3. The single-token case is the new Q6 (has a family, K = 4) with pairs C6 and C7. §2.6 states the §3 reading. |
| B2 | CF3 | §11 item 1a adds authoring and human acceptance of `blocking-key-v3`. Item 6 adds the `BlockingPolicy` version constant, `supported`, `bindingFor`, `CandidateFeatures.supported/labelPairs/bindingFor`, and the candidate ID from both labels. |
| B3 | both | No "automatically". A successor features label must restate `candidate-features-v1` §2.7 over the widened namespace set, or refuse a v2 run. |
| B4 | EI-v2 | §1's character refusal binds the four new namespaces only. Router step 1 reads the raw value under v1 rules (vectors R11–R13). |
| B5 | EI-v2 | 512-unit refusal on the normalized form, as the last step (G26–G28). Fixed step order: trailing `/`, GitHub folding, one `.git` removal, segment grammars, length check (G29–G33). |
| B6 | EI-v2 | OQ-EI-3 (owner entity-resolution-engineer) and OQ-EI-4 (owner dataset-engineer) are verification tasks. OQ-EI-1, -2 and -5 stay human decisions. Exact vector count: 96 (A 35, R 13, S 15, G 33); D1 had 85. |
| B7 | CF3 | Self-citation defined in §2.2–2.3 and dropped from `RF`, so a work is never in its own `CB` (PC-44). New vectors §9.1a, T12–T14, M6. Catalog sizes unchanged (29 and 32). |
| B8 | EI-v2 | §5.1 places the two arXiv cross-check rows first in tier 1, before every MS §3.1 DOI row, with placement examples PL1–PL10. |

Also corrected: EI-v2 §1's counter reference is now §8 item 4.

## Human decisions still open from these DRAFTs

OQ-EI-1 (preprint and published version: one WORK? owner recommends distinct, abstain), OQ-EI-2 (route Zenodo DOIs to `repository-url`? owner recommends yes), OQ-EI-5 (merge the EI feature annex into CF3?).

Next gate: code-reviewer re-review of Part B.
