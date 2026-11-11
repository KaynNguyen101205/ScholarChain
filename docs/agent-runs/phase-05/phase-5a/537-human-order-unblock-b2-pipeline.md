# Record 537: human order — unblock the local b2 pipeline after record 536

Stored verbatim by the orchestrator on receipt, 2026-11-11. The order was pasted by the human as the whole message.

---

# Human order — unblock the local b2 pipeline after record 536

I choose the bounded input-limit adjustment.

Authorize hadoop-engineer to expose a run-specific maxInputBytes override and use 128 MiB (134217728 bytes) for the new b2 identifier run. Preserve the existing 64 MiB default and all other bounds. Record the effective value in run provenance. Add focused tests for the default, override validation and input-limit refusal, then obtain review.

Reuse the successful J01 and J02 outputs from run-01 after rechecking their public gates and hashes. Preserve the refused J03 run. Use fresh RunIds and output directories for the new J03/J04 and candidate runs.

Before starting J05/J06, measure the exact files its input bound covers. I also authorize a run-specific candidate maxInputBytes of up to 128 MiB if the measured total fits. Preserve its default and existing pair, block, time and work-directory bounds. If input exceeds 128 MiB or another bound refuses the run, report the measured value and smallest justified next step.

Run the compatible v1 candidate chain with explicit OpenAlex v1. Continue through published J06 output, gate verification and the planned determinism check.

Then reconcile eligible semantic pairs against all 24 existing held-out pairs, verify both source records, and produce the blind-review ZIP with up to 176 new pairs. Report the actual count and shortfall if fewer qualify.

This order authorizes local processing only. No new acquisition, AWS, input deletion, pair-cap increase or silent record truncation. Keep policy acceptance and unrelated commits independent of this lane.

Return the J03–J06 results and review package directly when ready.
