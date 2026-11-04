# 4E planning: requirements, current state and the D1/D4 questions (orchestrator, read-only)

## Checkpoint

| Item | State |
|---|---|
| Branch | `main` |
| HEAD | `b3af39054eea619a438d4ba203d97ebb9cf3e14a` |
| Parent | `848122c` |
| `git status -sb` | `## main...origin/main`, from the local ref; not fetched |
| Index, tracked changes, untracked files | 0, 0, 0 before this directory |
| Assignment reference | `~/cs441-reference/course-project` at `a139f4a`, clean |
| Tutorial reference | `~/cs441-reference/agent-tutorial` at `4372cf0`, clean |

No test, job or cache read was used.

## Requirements (assignment `README.md`, quoted by line)

**What the assignment requires:**

| Line | Requirement |
|---|---|
| 154 | Goal 5: "Generate deterministic and probabilistic cross-dataset entity-link candidates, with special attention to author identity resolution." |
| 179 | Input: "Researcher and work entity-linking thresholds and matching policies." |
| 335 (matrix) | `entity-resolution-engineer` owns "`modules/entity-resolution/**`, blocking keys, match features, thresholds, calibration tools, match decision schemas" |
| 517-525 | Evidence hierarchy: (1) exact identifiers; (2) exact normalized bibliographic fields; (3) "Blocked probabilistic matching next: title similarity, author overlap, venue compatibility, year distance, coauthor evidence, affiliation evidence, and citation-neighborhood evidence." |
| 1078 | "Do not hardcode … thresholds …" |
| **1140-1142**, Phase 4 step 4 | "Researcher and work blocking. Emit bounded candidate blocks using normalized names, initials, coauthor context, title, year, venue, affiliation, and source. Prevent pathological common-name or title blocks from overwhelming reducers." |
| **1144-1147**, Phase 4 step 5 | "Candidate feature construction. Join records within blocks. Compute deterministic match features. Emit MatchCandidate records rather than final guesses hidden inside logs." |
| 1161 | Counters include "oversize block". 1172: report "the largest observed blocking group" |
| 1184 | Data flow: "all normalized records → blocking-key mappers → candidate identity groups" |
| 1197 | Gate: adversarial cases include "common-name" |
| 1213 | Phase 5 runs "against the Phase 3 contracts and **Phase 4 MatchCandidate records**" |
| 1218 | Phase 5 feature functions: name similarity, initials, author order, coauthor overlap, affiliation compatibility, ORCID/external IDs, title similarity, year distance, venue compatibility, citation neighbourhood, source reliability |
| 1220 | Phase 5: "Separate thresholds for accepted, rejected, and unresolved results" |
| 1682, 1686 | Adversarial categories: "Very large blocking groups"; "common-name researcher-resolution cases" |
| **2215-2232** | Recommended chain. "J05 BlockingKeyJob: unmatched records -> bounded title, author, year, venue, and coauthor blocks". "J06 CandidateJoinJob: blocks -> MatchCandidate feature records" |
| **2245** | "A giant reducer group is a correctness and availability risk. The blocking design must include maximum block size, fallback keys, counters, and a policy for oversize groups. Simply allocating a larger reducer is not a strategy." |
| 2658-2663, 2682 | Config example `entityResolution: policyVersion, acceptThreshold, …`. "The values shown are examples, not required defaults. Thresholds and budgets must be justified and evaluated." |

**Tutorial (`agent-tutorial` at `4372cf0`).** It contains no blocking or match requirement; grep finds only unrelated uses of "block" and "candidate". It is a control-workflow reference only, as in Phase 4A.

**Reading.** Phase 4 must produce **bounded blocks** (step 4) and **MatchCandidate records with deterministic features** (step 5). **Decisions and thresholds belong to Phase 5** (lines 1213-1237). Phase 4 must not emit decisions or hidden final guesses (line 1147).

## Current state in the repository (`b3af390`)

| Item | State |
|---|---|
| **C1, `MatchCandidate`** | **Absent.** It is not anywhere in core. `MatchDecision` (`match-decision-v1`, `GraphRecords.scala:598`) exists for Phase 5, with `features: Map[String, Double]`, `rulesFired` and `MatchOutcome` |
| **C7, Hadoop-readable blocking bounds** | **Partly present.** `ConfigFields.scala:490-507` defines `matching.blockingMaxBlockSize` (1..1,000,000) and `matching.blockingMaxCandidatesPerMention` (1..100,000), both **required with no default**. The defaults file forbids blocking limits, and a test enforces this (`scholarchain-defaults-v1.conf:9-12`). Missing: `Component.Hadoop` interprets only `application`, `storage.rawBucket` and `storage.curatedBucket` (`ConfigComponents.scala:58`). The `matching` section belongs to EntityResolution and Application only. **No Hadoop pipeline loads `ConfigLoader` today**; every bound is a run parameter (RR9) |
| **D1, ownership** | `docs/agents.md:18` gives "blocking keys, match features, thresholds" to `entity-resolution-engineer`. The `hadoop-engineer` role description lists "blocking, joins" (`.claude/agents/hadoop-engineer.md:3`). The assignment's Phase 4 work order is addressed to hadoop-engineer and includes steps 4 and 5 (line 1120). `modules/entity-resolution` holds only `.gitkeep` files. Hadoop must not depend on entityResolution (CLAUDE.md module table). **Unresolved** |
| **D4, configuration** | `ConfigComponents.scala:51-53`: the component section sets are "A PROPOSAL of the domain owner". **Unresolved** |
| **Accepted upstreams** | Committed DBLP runs (J01 works and mentions; J07 teams; J08 pairs). J02 OpenAlex source runs (works, mentions, assertions, associations, institutions, topics). J03/J04 identifier runs (observations, agreement groups, and conflicts of three confirmed kinds), read through `openDblpExtract`, `openSource` and `openIdentifier` |
| **Normalization available in core** | `text-normalization-v1`, which folds titles and names (4B1); `AuthorMention.normalizedName`, documented as usable as "a blocking input" (`SourceRecords.scala:128`); `homonymSuffix` None (4B2 R2) |

## Meanings that stay distinct

| Layer | Producer | Meaning |
|---|---|---|
| Identifier agreement | J03 and J04 (accepted) | Equal normalized identifiers; structural conflicts |
| Candidate generation | J05 blocks, J06 MatchCandidate (this slice) | "These two records are worth comparing", with deterministic features. **Not a decision** |
| Match decision | Phase 5 entity resolution | ACCEPTED, REJECTED, UNRESOLVED or CONFLICT, with thresholds and confidence |
| Graph export | J09 and Phase 6 | Spark inputs. Researcher edges only after Phase 5 |
