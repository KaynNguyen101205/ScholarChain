# Record 876: human order (verbatim)

Received 2026-11-13 after return record 875, at `main` = `f8dc8b4`.

> Continue from record 875 at `f8dc8b4`. Prioritize clearing `BLOCK_PUSH`. This order authorizes local work only.
>
> 1. I choose option (a). Build a sanitized publication branch from the same base. Keep the original local history and C4 evaluation worktree available privately. Replace the five held-out references introduced in `c31f9bc` with digest-based exclusions and update the consumer and tests wherever necessary. Verify on the existing inputs that the same five exclusions still take effect. Check whether the digests can be matched back to works by enumerating public IDs. If so, use a private exclusion input or a keyed construction whose secret stays outside Git. Keep raw values out of logs, commit messages and tracked evidence.
>
> 2. Re-audit every outgoing commit and blob on the candidate branch, including intermediate versions. Verify the 200-pair attribution, private-data checks, final gate and all 34 preservation checks. The original freeze, report and acceptance records must retain their published bytes. Document how a reader of the sanitized branch can verify the historical code and evidence even though commit SHAs change. If any required verification still depends on an unavailable old commit, report that limitation explicitly. Keep `main` at its current tip until the publication candidate passes. Do not push, force-push, publish backup refs, or delete original evidence.
>
> 3. For `decidedAt`, adopt the four recommendations in record 875: keep run-level time for Phase 5, require a successor scoring label for any v3 adoption, require the successor chronology check, and keep the published report scoped to v1. Record R-B10 as Partial. I decline live LLM calls, new acquisition and another run on the 200 pairs for this order.
>
> 4. For the successor drafts, choose OQ-EI-5 first: incorporate the §7.2 annex, §2.7 restatement and DOI-set differences into CF3 before acceptance. For OQ-EI-1, preserve the agreed human-review rule: an explicit source link between a preprint and its publication supports SAME; similar title and authors alone remain UNCERTAIN. The automated identifier path must abstain when it lacks that link. For OQ-EI-2, route the Zenodo DOI as drafted and remove the duplicate `doi` observation. Authorize OQ-EI-3/4 as bounded, read-only checks of the named official documentation. In the return, quote the exact PC-11 decision and one worked example, and give the reviewed EI and CF3 acceptance hashes in dependency order. Keep production adoption and the original evaluated configuration distinct.
>
> 5. Carry R1–R3 as documented limitations of the frozen run and route follow-up to entity-resolution-engineer. Route R4's evidence-existence check to the graph producer/consumer owners for the Phase 6 handoff. Have build-engineer add the narrow `pool/` ignore rule. Continue independent local work without waiting for another routine approval.
>
> Return one compact handoff with the sanitized branch and tip, audit result and scope, exclusion-equivalence result, freeze provenance check, and any decision that actually blocks publication. Do not push.
