"""4K-POST-DSE-8 step 3: exact-string manifest edits. Each anchor must occur exactly once. Harness only (git-ignored)."""
from pathlib import Path

P = Path("/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml")
text = P.read_text(encoding="utf-8")
POST = "docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt"
POST_SHA = "a19b79e7a1d6b4e3d4b03e2d1b0e5c9f7a8e6f8b1b6b8c0e2d4f6a8c0e2d4f6a"  # replaced below by the real hash
import hashlib  # noqa: E402

POST_SHA = hashlib.sha256((Path("/home/namkhanh/ScholarChain") / POST).read_bytes()).hexdigest()
BATCH_RECORD_SHA = "54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f"

edits = []

# (A) DEC-3 statement: correct the stale readiness clause and append the post-run record.
edits.append((
    "access_state stays BLOCKED and no route becomes READY until a human ISSUES the new batch. The earlier sentences saying the status stays PENDING",
    "access_state stays BLOCKED and no route becomes READY; issuing the new batch and its one execution change neither (corrected under work order 4K-POST-DSE-8; the earlier wording said until a human ISSUES the new batch). The earlier sentences saying the status stays PENDING",
))
edits.append((
    "its G2 status stays as recorded, and the 4I D-8 and I6 decisions continue to govern the old pilot.\"\n    scoped_choice:",
    "its G2 status stays as recorded, and the 4I D-8 and I6 decisions continue to govern the old pilot. PHASE 4K POST-RUN (human order "
    + POST + ", recorded under work order 4K-POST-DSE-8): the human issued the new batch (human order phase-4k/11, ruling record "
    "phase-4k/12) and ran its single execution. orcid-works-anchor-2026-11-06-b1 is EXECUTED and CONSUMED (UTC date 2026-11-07): a "
    "partial execution that stopped on the per-body cap with 1 of 12 records recorded, its accounting and stop reason recorded in "
    "api_capture_batches. The K-3c (a) projection of the one recorded record is the real sample "
    "orcid-anchor-projection-2026-11-06-b1-record-01. No retry, continuation, cap increase or new batch is authorized; access_state "
    "stays BLOCKED, no route becomes READY, and the status stays DECIDED_BATCH_SCOPE_ONLY.\"\n    scoped_choice:",
))

# (B) DEC-3 new_batch: the batch state, and the entry history.
edits.append((
    "          order_status: ISSUED\n          batch_id: orcid-works-anchor-2026-11-06-b1\n",
    "          order_status: ISSUED\n          batch_state: EXECUTED\n          batch_id: orcid-works-anchor-2026-11-06-b1\n",
))
edits.append((
    "No request has been made; live execution is the human's only, and the capture's own gates decide execution.\"\n        effect_on_readiness:",
    "Set EXECUTED and CONSUMED under work order 4K-POST-DSE-8 (human order " + POST + "): the human ran the single execution, "
    "which stopped on the per-body cap after 1 of 12 records was recorded; the order stays ISSUED, as the 4I order did, and the "
    "entry pins the batch record by sha256. No second run, resume, retry or continuation is authorized.\"\n        effect_on_readiness:",
))
# (C) effect_on_readiness: the stale "until a human ISSUES" clause.
edits.append((
    "effect_on_readiness: \"None. The status DECIDED_BATCH_SCOPE_ONLY clears no readiness blocker; access_state stays BLOCKED and no route becomes READY until a human ISSUES the new batch.\"",
    "effect_on_readiness: \"None. The status DECIDED_BATCH_SCOPE_ONLY clears no readiness blocker; access_state stays BLOCKED and no route becomes READY. Issuing the new batch and its one execution change neither (corrected under work order 4K-POST-DSE-8; the earlier wording said until a human ISSUES the new batch).\"",
))
# (D) next_step: the stale "No request has been made" sentence.
edits.append((
    "No request has been made: live execution of that one batch is the human's only, after code-reviewer's review of the issuance change and the offline --plan pre-check. Every other ORCID request",
    "The human ran its single execution (human order " + POST + "): the batch is EXECUTED and CONSUMED, and no retry, continuation, cap increase or new batch is authorized. Next, each under its own order: the D-1 private equivalence check, J02 normalization of the tracked projection (hadoop-engineer), and the scoped deletion step brought to the human by the 2026-11-30 23:59 America/Chicago cutoff. Every other ORCID request",
))

# (E) the batch entry: comment, state, note, execution and batch record.
edits.append((
    "  # Phase 4K: ONE bounded ORCID public works-summary batch of the batch kind orcid-works-anchor over the frozen 12-iD cohort (K-3a,\n"
    "  # K-3e (i)), ISSUED by the human under work order 4K-ISSUE-DSE-7 (human order\n",
    "  # Phase 4K: ONE bounded ORCID public works-summary batch of the batch kind orcid-works-anchor over the frozen 12-iD cohort (K-3a,\n"
    "  # K-3e (i)). POST-RUN (work order 4K-POST-DSE-8, human order " + POST + "): the human ran the single\n"
    "  # execution, and the batch is EXECUTED and CONSUMED: it stopped on the per-body cap (BODY_OVER_CAP) at record 02 after record 01\n"
    "  # was recorded, and records 03 to 12 were skipped after the stop. K-3c (a) admits the full batch accounting to Git, so the\n"
    "  # execution block records it in coded form; the raw bodies, requests.jsonl, the marker and the batch record stay private in the\n"
    "  # ignored cache until the retention cutoff, and only the batch-record hash is here. The order stays ISSUED (as the 4I order did).\n"
    "  # Before the run: ISSUED by the human under work order 4K-ISSUE-DSE-7 (human order\n",
))
edits.append((
    "  # datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml is ISSUED; this entry pins it by sha256, so any change to the\n"
    "  # order needs a reviewed re-pin here. No request has been made, and live execution is the human's only. The validator reports this\n"
    "  # entry NO_VALIDATOR_BLOCKER, which is not authorization. It makes no route READY, clears no readiness blocker, and is not counted\n"
    "  # in stage.authorized_limits. The 4I entry above is unchanged.\n",
    "  # datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml is ISSUED; this entry pins it by sha256, so any change to the\n"
    "  # order needs a reviewed re-pin here. The validator now reports this entry NOT_EXECUTABLE with the blocker CONSUMED. It makes no\n"
    "  # route READY, clears no readiness blocker, and is not counted in stage.authorized_limits. The 4I entry above is unchanged.\n",
))
edits.append((
    "    source: orcid\n    batch_state: ISSUED\n    order: {path: datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml,",
    "    source: orcid\n    batch_state: EXECUTED\n    order: {path: datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml,",
))
edits.append((
    "    note: \"ISSUED by the human: no request has been made. Live execution is the human's only. Separate from the executed 4I pilot batch, the consumed Phase 3H batch and the consumed Phase 3I CSV lookup, whose rules are unchanged.\"\n",
    "    note: \"EXECUTED and CONSUMED: the human ran the single execution, and no second run, resume, retry or continuation is authorized. The raw bodies, request log, marker and batch record stay private in the ignored cache until the retention cutoff. Separate from the executed 4I pilot batch, the consumed Phase 3H batch and the consumed Phase 3I CSV lookup, whose rules are unchanged.\"\n"
    "    execution:\n"
    "      date: \"2026-11-07\"\n"
    "      consumed_state: CONSUMED\n"
    "      run_state: STOPPED\n"
    "      ended_by: BODY_OVER_CAP\n"
    "      records:\n"
    "        ok_recorded: [1]\n"
    "        stopped: {record: 2, outcome: BODY_OVER_CAP}\n"
    "        skipped: {first: 3, last: 12, reason: AFTER_STOP}\n"
    "      accounting: {n: 12, ok_recorded: 1, tracked_cap_excluded: 0, stopped: 1, skipped: 10, attempted: 2}\n"
    "      human_report: {path: " + POST + ", sha256: " + POST_SHA + "}\n"
    "    batch_record: {path: datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/batch-record.json, sha256: " + BATCH_RECORD_SHA + "}\n",
))

for old, new in edits:
    count = text.count(old)
    if count != 1:
        raise SystemExit(f"anchor occurs {count} times: {old[:90]!r}")
    text = text.replace(old, new)
P.write_text(text, encoding="utf-8")
print(f"applied {len(edits)} edits; human report sha256 {POST_SHA}")
