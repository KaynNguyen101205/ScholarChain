# Record 043: code-reviewer verdict P8-CR6 (documentation re-check) and order P8-S7

## Verdict (stored by the orchestrator; model output, condensed)

**REQUEST_CHANGES** — one LOW documentation inaccuracy, two INFO; no code change requested. The
P8-CR5 APPROVE of the PB3/PB4 repairs stands (EmbeddingIngestion.scala :868-894, :910, :922, :951;
LocalGenerationStore.scala :288-323, :364-403, :416-452 unchanged).

1. LOW (storage-engineer, doc only): EMBEDDING-LOCAL.md:351-354, :360-361 claim a resume selects
   "only if the selection is unchanged since the crash" with two other branches. A third branch
   exists: if the selection moved to a newer generation (e.g. fc) whose chunks absent from the
   resume input are all held by the target at the same revision, coverage passes and the resume
   selects the target (fc -> fb) (EmbeddingIngestion.scala:574-578, :870, :901-906, :1078-1102,
   :915-918, :951; LocalGenerationStore.scala:288-323). Safe in the F1 coverage sense; with PB5 it
   can restore fb's keys for carried chunks. Not test-pinned. This was missing from P8-CR5 finding 5.
2. INFO (storage-engineer): EMBEDDING-LOCAL.md:489-491 omits that a mismatched selected live.json
   also stops being served when another fingerprint's run switches the selection away; the
   selected-generation case recovers through `manifestHolds` on the Unchanged short-circuit (:910)
   plus a recommit, not through `select` (lines 366-369 state this correctly).
3. INFO (rag-engineer): SemanticContextV1GoldenSpec.scala:26-27 comment overstates provenance of
   g1's three detail texts; accepted as stale history because semantic-context-v1.md:298-305 records
   the accurate history; amend at the next edit of that spec for another reason.

Verified accurate: resume unchanged-selection (pinned), target-selected-by-another-run branch,
blocked branch, intro 431-433, PB5, PB1/PB2 intact with tests, Limitations finding-1 text;
semantic-context-v1.md detail texts complete and word for word, escape pair, golden provenance and
hashes equal to the spec constants, v1 binding references.

## Triage

Finding 1 and finding 2 → P8-S7 (doc only). Finding 3 → recorded as a non-blocking follow-up (a test
file edit would require another check cycle; no current false claim).

## P8-S7 (storage-engineer), verbatim

```text
WORK ORDER P8-S7 — documentation only. Write only modules/storage/EMBEDDING-LOCAL.md. No Scala,
test, build or docs/** change. Do NOT run sbt. Verify each statement against the code read-only.
1. Finding 1: rewrite the resume description (~350-362) so it states the actual rule: a resume
   (same run ID, same input) re-reads the current selection and completes the switch whenever the
   candidate passes the coverage check against the CURRENT selection and validation; list the
   branches exactly — selection unchanged (pinned by tests), target since selected by another run
   (LIVE_SET_UPDATED, or UNCHANGED when selectable and the manifest holds), selection moved to a
   newer generation that the target covers (the resume selects the target, moving the selection off
   the newer generation; may restore the target's keys for carried chunks, see PB5), selection moved
   to a generation the target does not cover (blocked incomplete-relative-to-selected) — and say
   which are not test-pinned.
2. Finding 2: make the Limitations text (~481-492) exact: the mismatched selected live.json stops
   being served either when a later run under that fingerprint (with eligible input) recommits it
   via the manifestHolds condition on the Unchanged short-circuit, or when another fingerprint's
   run switches the selection away; select is not involved in the first case.
Keep PB1, PB2, PB5 unchanged; do not change behaviour. No commit or push; never touch the generated
test marker; a denied operation is never retried through another tool. Report changed line ranges
with justifying code lines and the final SHA-256.
```

## Outcome P8-S7 (orchestrator verification; report text is model output)

STATUS COMPLETE, doc only. `modules/storage/EMBEDDING-LOCAL.md` (515 lines) SHA-256
`74f3b2276cfd5fa0414a1915edc448818b91448cea54f6ea163c3cf4d68a6d28`. Lines 350-376: resume rule
(re-reads the current selection; completes whenever coverage against the CURRENT selection and
validation pass) with four branches — unchanged selection (pinned), target since selected by another
run (UNCHANGED/LIVE_SET_UPDATED), selection moved to a newer generation the target covers (resume
selects the target; may restore its keys for carried chunks, see PB5), not covered (blocked) —
branches 2-4 not test-pinned. Lines 502-512: Limitations exact (mismatched selected live.json stops
being served on a recommit by a later same-fingerprint run with eligible input, or when another
fingerprint's run switches away; select not involved in the first case). PB1, PB2, PB5 text
unchanged (now lines 443-484). No sbt run.

## P8-CR7 verdict (read-only re-check of P8-S7; stored by the orchestrator; model output, condensed)

**APPROVE**. EMBEDDING-LOCAL.md :350-354 resume rule, branches 1-4, :375 pinning statement,
:386-391 seam, :495-512 Limitations verified against EmbeddingIngestion.scala (:486-526, :574-578,
:844, :867-871, :901-918, :922, :949-951, :1084-1099) and LocalGenerationStore.scala (:288-323,
:309-321, :364-409); PB1, PB2, PB5 present (:443-484) and consistent with code and tests.
Two INFO wording notes (storage-engineer, next edit): :363 "a newer generation" should read
"another generation" (age is not considered); :358-362 branch 2 could state that this run's units
replace the target's entries for those chunks and that a validation-failed block is possible.
Overall: no remaining technical acceptance blocker within local-preparation scope; PB1, PB2, PB5 and
the real S3 Vectors manifest-checked selection are promotion items. Reviewer asks that the package
attach the observed check output and final `git status` / `git diff --stat`.
Orchestrator disposition: INFO notes recorded as non-blocking follow-ups (no further round).
