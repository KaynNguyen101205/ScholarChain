# D03: classification of changes from the records and diffs (2026-11-28)

**What this is.** A classification of the work of phases 00 to 14 that rests only on two things: the numbered records kept in `docs/agent-runs/phase-NN` and the Git history. It does not say who typed a line. Authorship is not inferred from a Git identity or a commit name, because the owner stated that they made many edits by hand and cannot say where (see [D03-COMMIT-RECONCILIATION.md](D03-COMMIT-RECONCILIATION.md), section 1). **Where the records say nothing, the entry is "unknown", not "none".**
Figures come from `experiments/d03_evidence_tables.py` (counting rules are printed in its output): [factory-evaluation-table.md](../evidence/factory-evaluation-table.md) and [phase-evidence-table.md](../evidence/phase-evidence-table.md). Phase 15 to 17 folders hold current indexes, not past work: [15](phase-15/INDEX.md), [16](phase-16/INDEX.md), [17](phase-17/INDEX.md).

## The owner's description of their own role (stated 2026-11-28, applies from that date)

"Tôi trực tiếp rà soát kết quả, yêu cầu sửa khi phát hiện vấn đề và quyết định ưu tiên giữa Hadoop 10K, ba video demo và bản nộp. Tôi yêu cầu giữ bằng chứng chạy thật, sửa sai lệch trong hồ sơ và hạn chế thay đổi ngoài phạm vi. Agent thực hiện các chỉnh sửa mã và tài liệu theo phản hồi của tôi."
In English: the owner reviews results directly, asks for fixes when they find problems, and decides priorities among Hadoop 10K, the three demo videos and the submission; they ask for real-run evidence to be kept, record discrepancies to be corrected, and changes outside scope to be limited; agents make the code and document edits in response to their feedback. The owner also asked that edit locations not be invented, and none are listed here.

## Parts where the owner says they already made their own edits (statement of 2026-11-28)

The owner listed these kinds of parts as ones they have already edited themselves (past edits, not planned ones): README (introduction, how to start, current limits); API reference (request/response examples, parameter explanations, common errors); video script (opening, scene changes, explanation of real on-screen results); final report (lessons, reasons for the architecture, unfinished points); runbook (real problems met, such as expired credentials, wrong terminal, missing environment variable, and how each was solved); results tables (titles, units, notes, local versus EMR, measured versus estimated); benchmark (extra questions and expected answers from the data); API error messages (wording, with status codes and logic unchanged); handoff list (video paths, file names, patch order, items they checked). This is the owner's statement about kinds of parts. It names no file version, line or commit, none is inferred here, and the repository history does not separate these edits from agent edits.

## Items the owner says they wrote and typed themselves (statement of 2026-11-28)

The owner listed ten items and then stated, in these words, "Tất cả đều tôi gõ" (all of them were typed by me): (1) the D03 commit-reconciliation guide for phases 03, 05, 06, 07, 09, 13 and 14, including the wrong-base-commit `234cc8…` finding, saved as `READ-ME-CLAUDE.md`; (2) the Phase 0 evidence provenance record, saved as `PROVENANCE.json` (verbatim extracts of four messages, not rewritten); (3) the Phase 15 to 17 completion guide, saved as `D03-PHASE15-17-HANDOFF-20261128.md`; (4) a plan for running Hadoop 10K, the three videos and the D01 to D20 patch in parallel; (5) the per-run video handover request; (6) the autograder-warning approach; (7) the credential-expiry check guidance; (8) the inventory and cleanup guidance; (9) a draft of the owner's D03 contribution; (10) the D01 to D20 status analysis. Items 1 to 3 are files kept outside this repository (the guide folder under `hq-coordination`; a copy of `PROVENANCE.json` is in `phase-00/recovered-20261128/`); items 4 to 10 were drafts in the chat and are not kept as files here.
This is the owner's statement. The repository cannot verify it: the files carry no signature, and a hash shows only which bytes exist. It covers these ten items only. It is not a statement about who edited any repository file, and it does not locate hand edits in the repository, so D03's "manual changes by location" stays unfilled.

## Classes used (each defined by what a record shows)

| Class | Shown by | Not shown by |
|---|---|---|
| Agent output reviewed | a numbered reviewer record with APPROVE | an approval says nothing about who edited the files afterwards |
| Repaired after review | a numbered reviewer record with REQUEST_CHANGES, then a later repair record | the absence of such a record means "no repair recorded", which is not "no repair" |
| Human-directed | a record named as a human order, decision or acceptance (`human`/`owner` in the name) | whether the human also edited files |
| Hand-edited by the owner | **the owner's own statement only** (below); nothing in the records locates an edit | files, lines and commits: the owner says there were many hand edits in unremembered places |

## Per phase (figures from the generated tables; "unknown" where a column cannot be filled)

| Phase | Reviewer APPROVE / REQUEST_CHANGES | BLOCKED-ON / FAILED statuses | Human-direction records | Labelled commits (files changed) | Reading |
|---|---|---|---|---|---|
| 00 | 0 / 0 | 0 / 0 | 1 | 2 (5) | no reviewer record; the original messages are recovered ([recovered-20261128](phase-00/recovered-20261128/README-RECOVERY.md)) |
| 01 | 1 / 0 | 0 / 0 | 7 | 1 (65) | reviewed; no repair recorded in a countable form (unknown) |
| 02 | 2 / 2 | 1 / 1 | 10 | 1 (1) | repair after review recorded |
| 03 | 16 / 4 | 1 / 0 | 3 | 1 (513) | repair after review recorded |
| 04 | 23 / 20 | 1 / 2 | 21 | 12 (7,924) | repair after review recorded (many records are copies; 1,998 were skipped by hash) |
| 05 | 37 / 17 | 2 / 1 | 39 | 19 (1,502) | repair after review recorded; the most human-directed records |
| 06 | 11 / 1 | 2 / 3 | 10 | 3 (487) | repair after review recorded once; phase open |
| 07 | 14 / 4 | 2 / 0 | 17 | 7 (497) | repair after review recorded |
| 08 | 4 / 2 | 2 / 0 | 9 | 2 (2) | repair after review recorded |
| 09 | 1 / 1 | 0 / 0 | 2 | 2 (3) | one repair cycle recorded |
| 10 | 2 / 6 | 0 / 0 | 6 | 1 (7) | repair after review recorded |
| 11 | 5 / 0 | 4 / 0 | 2 | 1 (69) | reviewed; BLOCKED-ON events recorded |
| 12 | 4 / 4 | 1 / 0 | 4 | 2 (16) | repair after review recorded |
| 13 | 1 / 1 | 1 / 0 | 5 | 1 (126) | one repair cycle recorded |
| 14 | 0 / 1 | 0 / 0 | 3 | 1 (103) | one reviewer REQUEST_CHANGES recorded |

**Caution on the commit column.** It counts only commits whose subject starts with `phase-NN`. Some implementation commits carry another subject (for example the phase 08 embedding commits and the phase 09 commit `7bea988` are titled `feat(...)`), so for those phases the figure undercounts the diff; the real anchors are in the commit reconciliation.

All phases: reviewer APPROVE 121, REQUEST_CHANGES 63, STATUS COMPLETE 281, BLOCKED-ON 17, FAILED 7, over 4,462 distinct records. These are lower bounds: a record that states neither a verdict nor a status is not counted. The full line, file and line-count figures of each phase's labelled commits are in [phase-evidence-table.md](../evidence/phase-evidence-table.md).

## Risk lines taken from the original acceptance records

[phase-evidence-table.md](../evidence/phase-evidence-table.md) quotes, word for word and with file and line, the limitation lines found in each phase's original gate or acceptance records (for example `phase-03/human-gate.md` lines 51 and 54, and the "Carried forward" sections of phase 04's gate records). They are the risks as recorded at the time. They are **not** a new statement by the owner. The risks the owner accepts now, for the final submission, are in section 1 of the commit reconciliation, and they take effect from 2026-11-28.

## What is still not known

Which files each phase's owner edited by hand; the severity of each reviewer finding; the number of repair iterations per phase (a repair record is not always labelled as one); which hook or test stopped an unsafe action during the build; and which agent artifacts needed a substantial human rewrite. D03 therefore stays PARTIAL.
