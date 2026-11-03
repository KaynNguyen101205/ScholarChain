# Design addendum 1 (orchestrator, after work order 1)

`01-frozen-design.md` stays unchanged. This addendum takes precedence over it where they differ. Item numbers refer to report `03`. Nothing here changes a human ruling, a wire schema or `text-normalization-v1`.

| Item | Decision |
|---|---|
| 1, 2 | Accepted: `maxEntityTableBytes` 1 MiB and `maxRejectExcerptBytes` 256, both [ENG], unevaluated, local only |
| 3 | Accepted: `TOO_MANY_ENTITY_REFS`, `MULTIPLE_TITLES`. Differing `year` values give `INVALID_YEAR` |
| 4 | Accepted: `UNMAPPED_RECORD_TEXT` [text runs] |
| 5 | **Design correction.** Section 5's claim that a `lexicalDoi` Left always fails the token rule is wrong. A Left on a value that is still a contract token is counted in `LINK_VALUES_LEXICAL_LEFT`. The value stays in `sourceUrls`, the record is accepted, and that value gives no DOI |
| 6 | `DOI_CONTRACT_INVALID` stays as a defensive outcome. It must be reported as not reached through `lexicalDoi`, and never claimed as exercised end to end |
| 7, 8, 9 | Accepted as fail-closed mappings. `JOBS.md` must list them |
| 10 | Accepted as literal and loud. A nested child with the record's own name fails the run. It is uncertain content, and amendment 2 prefers failure to guessing |
| 11 | Accepted. A refusal caused by a real DTD's declarations would be correct behavior until G1 work exists. No claim is made about the real DTD |
| 12, 13 | Accepted |

## Item 14: Venue provenance, new rule

`venue-v1` requires provenance with either source references or a `sourcesPointer`. A venue is an aggregate over many works, so listing sources would buffer without bound.

- J01 emits one `Venue` per distinct `(venueId, name)`.
- Its provenance has empty `sources` and `sourcesPointer = works-by-venueId:<venueId>`, which is a pointer to the join on `WorkRecord.venueId` in the same run's `works` output.
- It holds no path and no buffered list, and it does not depend on which work came first.
- `VENUE_NAME_VARIANT` [groups] counts each `venueId` that has more than one distinct name. No name is chosen.

## Item 15: source attributes

Attributes were dropped without a count, which conflicts with the order's rule against silently discarding source evidence. `work-v1` has no slot for them, and no field is added.

- Add `UNMAPPED_ATTRIBUTE` [attributes], counted per attribute occurrence on the record element and its children, excluding `key` on the record and `orcid` on `author`.
- `mdate`, `publtype` and similar stay unmapped. This is a reported contract gap, alongside unmapped child elements.
- The real sample carries no such attribute, because the sampler dropped them. That is a G1 limit.

## Additional requirement: gzip trailing content

Report `03` states from memory that `GZIPInputStream` may ignore trailing garbage and may stop at a member boundary. This must be measured, not assumed. Test-engineer characterizes trailing garbage, concatenated members and a truncated stream. If trailing bytes after a complete document pass unnoticed, that is a defect to route to `hadoop-engineer`, since amendment 2 forbids silently skipping uncertain content.
