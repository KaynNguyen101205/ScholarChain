# 4E human decision: D1, D4 and P1-P4, and ratification of the D1 refinement (orchestrator record)

This is the only decision record for 4E planning. Earlier records `00` to `18` are kept unchanged.

## The human's message (verbatim)

> I approve D1, D4 and P1–P4 exactly as stated in section 4 of your latest clarification reply. That wording supersedes conflicting wording in planning documents 12 and 14.
>
> In particular, I accept:
> - P2 withholds every published candidate and link incident to an overflowing mention. This reduces coverage, is not top-k, and is not a resource bound.
> - D4 retains scholarchain-config-v1 while intentionally changing the required fields for the specified components. Update all affected repository fixtures and tests during implementation.
> - maxKeysPerSubject and maxKeyBytes can reduce coverage; both must be recorded in the candidate manifest and completion.
>
> I ratify the exact single-paragraph docs/agents.md refinement shown in section 3 of your clarification. Authorize factory-engineer to apply that exact diff now. Do not expand the constitutional change to other files.
>
> Record this decision once in next-slice-4e, including the exact approved decision wording and the correction to the earlier misleading P2 summary. Align the implementation work order with the approved clarification. Preserve previous reports.
>
> Verify that:
> - HEAD remains b3af39054eea619a438d4ba203d97ebb9cf3e14a on main.
> - The index remains empty.
> - Outside next-slice-4e, the only change is the ratified docs/agents.md paragraph.
> - No implementation has started.
>
> Do not stage, commit, push, clean up, run tests or jobs, or modify implementation files.
>
> Stop after applying and verifying the refinement. Return a compact restart handoff with the checkpoint, changed paths, approved decision record, governing design/work-order paths, and outstanding limitations.
>
> The repository rules require a session restart before this refinement becomes effective. Implementation is not authorized by this message.

## Approved decision wording (verbatim from §4 of the clarification reply)

This wording **supersedes** any conflicting wording in `12` and `14`.

- **D1:** "D1 (4E): Blocking-key and Phase 4 candidate-feature functions, and the candidate contracts (`candidate-block-v1`, `candidate-coverage-v1`, `match-candidate-v1`, `candidate-block-link-v1`, `candidate-overflow-v1`, and the internal `candidate-side-v1`), live in `modules/core` and are written by `domain-engineer`, shared by `core` and `core212`. `entity-resolution-engineer` owns their policy: key families, key text, fallback order, feature names and definitions, allowed statuses, missing-value rules, and the labels `blocking-key-v<n>` and `candidate-features-v<n>`. It records that policy under `modules/entity-resolution/policy/**`. `hadoop-engineer` owns J05 and J06, bound enforcement and oversize handling, and changes no key or feature semantics. Thresholds, scores and match decisions remain in `modules/entity-resolution`. Hadoop does not depend on entityResolution. Phase 4 consumption of J03/J04 output is governed by the entity-resolution-engineer consult recorded in `next-slice-4e/09` ("J04 CONSUMPTION SENTENCE"). A separate consult is still required before any Phase 5 use." Path refinement: as in the diff above.
- **D4:** "For Phase 4E, Component.Hadoop interprets exactly `application`, `storage.rawBucket`, `storage.curatedBucket`, `matching.blockingMaxBlockSize` (Int 1..1,000,000), `matching.blockingMaxCandidatesPerMention` (Int 1..100,000) and `matching.blockingMaxContextKeysPerMention` (new; Int 1..10,000, `ConfigBounds.MaxContextKeysPerMention`, env `SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION`). Hadoop interprets no other `matching` field. All three blocking fields are required with no default in any layer, code included. The new field is also required by Application and EntityResolution. `MatchingConfig` (a public `final case class`) gains it as its last field, which breaks both positional construction and extraction. `HadoopConfig` gains `blocking: BlockingBounds`, which breaks its extractor arity only, because `make` is `private[config]`. The schema stays `scholarchain-config-v1`: a v1 file without the new field is rejected by Application, EntityResolution and Hadoop, and still loads for SparkAnalytics, Storage, Rag and Services. This is an engineering choice, justified because no deployed profile exists, and every candidate run records `configVersion`, the config file SHA-256 and its base commit. Only the J05/J06 driver loads configuration, once, on the client, with an injected environment. A load problem refuses the run before any write. The values reach tasks as run-scoped job keys and are recorded in the manifest and in the candidate run completion. The DBLP, J02 and J03/J04 drivers are unchanged. All other J05/J06 limits stay run parameters. Two of them, `maxKeysPerSubject` and `maxKeyBytes`, can reduce coverage (`TOO_MANY_KEYS`, `KEY_TOO_LONG`) rather than stop the run, and their values are also recorded in the manifest and in the completion."
- **P1:** "Candidate pairs are mention-mention and work-work only, and cross-source only: one DBLP and one OpenAlex member. Within-source pairs are counted, never emitted."
- **P2:** "For each mention, the cap counts its distinct cross-source partners after deduplication across blocks and before any withholding. Works have no cap. A mention whose count exceeds `blockingMaxCandidatesPerMention` gets one `candidate-overflow-v1` record. Every candidate with that mention on either side, and that candidate's links, is withheld from the published `candidates` and `links`. Withheld pairs remain only in the run's internal staged outputs, which no consumer gate exposes. There is no ranking and no top-k, and the run succeeds. The withheld pairs, the overflow subjects and the partners left without a candidate are counted. The cap reduces published coverage. It is not a resource bound: output growth is bounded by `blockingMaxBlockSize`, `maxPairsTotal`, the byte projection, `maxPairsPerTask` and the work-directory watchdog."
- **P3:** "J04 agreement never excludes a record. Every published record goes through every family. Exact identifiers enter only as the RX, RW and WX families, as cited group IDs and as features."
- **P4:** "The candidate run is REFUSED with `IDENTIFIER_REJECTS_PRESENT`, before any write, when the bound identifier run's completion has `rejectedRecords > 0`."

"The diff above" in the D1 text refers to this paragraph, which the human ratified. It is the single line inserted after `docs/agents.md:48`:

> - Blocking-key and candidate-feature code consumed by `hadoop` lives in `modules/core/**` and belongs to `domain-engineer`. Its policy specification belongs to `entity-resolution-engineer` under `modules/entity-resolution/policy/**`. A change to key or feature behavior, or to its version label, needs an `entity-resolution-engineer` consult review before `code-reviewer`. `hadoop-engineer` owns the blocking jobs and their bounds, not their key or feature semantics.

factory-engineer applies it. Under `docs/agents.md:111` and `.claude/agents/factory-engineer.md:106`, it takes effect only after a session restart.

## Correction to the earlier P2 summary

Two of the orchestrator's chat summaries described P2 in Vietnamese as "giữ lại mọi cặp" or "mọi cặp … bị giữ lại":
- the summary of the `03` consultation;
- the final 4E planning reply.

"Giữ lại" was meant as **withheld**, that is, not published. It can also be read as **retained**, which is the opposite. Those summaries also did not say that the cap reduces coverage, or that it is not a resource bound.

The P2 wording above is the only governing meaning:
- every candidate and every link incident to an overflowing mention is withheld from the published `candidates` and `links`;
- published coverage is therefore reduced, for that mention and for its partners;
- there is no top-k;
- the cap is not a resource bound.

The English texts in `06`, `12`, `14` and `18` already said "withheld". They are kept unchanged and are governed by this record.

## Precedence for 4E

1. This record (`19`).
2. `14-design-addendum-1.md`.
3. `12-proposed-design-r1.md`.
4. The policy in the entity-resolution-engineer reply `09`.

The implementation work order is `15`, aligned with this record (see its header). Implementation is **not authorized**.

## Not changed by this decision

- G1 and G2 stay open.
- G-4E-1 (venue and affiliation keys) stays a partial requirement gap.
- Phase 4 is not complete.
- No staging, commit, push, cleanup, test or job is authorized.
