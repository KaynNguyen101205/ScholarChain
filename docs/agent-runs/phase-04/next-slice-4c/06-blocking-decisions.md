# Decisions that block the recommended slice

Only these three block `04`. Each has a recommended default.

| ID | Decision | Recommended default | Practical consequence |
|---|---|---|---|
| B1 | Does D4 gate the whole of stage 4C, as in Phase 4A's stage table, or only C7, the Hadoop configuration keys? | **Only C7.** J02 takes its bounds as run parameters, as 4B2 does, and adds no configuration key | The slice can start now. `Component.Hadoop` stays a proposal, and D4 must be ruled before J05 and J06 |
| B2 | Are C2 to C4 new additive records, or a version change to `work-v1` and `author-mention-v1`? | **New additive records**, `source-identifier-assertion-v1` and `source-association-v1` | J01, J07 and J08 and their accepted outputs do not change. Consumers join the assertions by subject ID. J01 does not yet emit DBLP `orcid` attributes as assertions; that is a later retrofit |
| B3 | Which sources does J02 cover in this slice? | **OpenAlex only** | One real Crossref record is too thin to specify a parser, and the synthetic Crossref fixture is forbidden as a parser specification. Step 2 of the assignment ("one normalizer per selected dataset") stays partly open until a Crossref slice and G2 |

## Choices made by default in the design, which do not block

- Abstracts are counted (`ABSTRACT_NOT_PROCESSED`) and not stored. The tracked samples contain none. Assignment step 2's "abstracts ... when available" (`README.md:1133`) stays open until a storage decision is made.
- `is_xpac` works are kept and counted.
- When `raw_author_name` is blank, `rawName` falls back to `author.display_name`, with a counter.
- A blank title is a reject, with no fallback to `display_name`.
- The run-completion schema for a source run is local to Hadoop.

Any of these can be changed in the issuing order. None needs a ruling before the work starts.

## Not blocking this slice

- D1, which blocks J05 and J06.
- D5, which concerns the G1 sample; see `05`.
- G1 and G2.
- The carried Low findings F5, R1 and R3. This slice reuses the F6 settle path but does not depend on fixing them.
