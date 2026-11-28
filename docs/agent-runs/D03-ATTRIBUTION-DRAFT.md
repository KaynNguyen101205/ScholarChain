# D03 draft: per-phase attribution and statements (DRAFT, needs the owner's answers)

Written 2026-11-28 from `git log` and the folders under `docs/agent-runs/`. Only facts a reader can check in this repository are filled in. Everything marked **OWNER** is
a statement that only the person who ran the phase can make (what was edited by hand, what risk remains); none of it is guessed here, and nothing in this file claims a
phase had no manual change. Of the 190 commits in the history, 56 have a subject starting with `phase-NN`; the other 134 (docs, build, chore, ratification commits)
carry no phase label and cannot be assigned by subject alone.

| Phase | Commits labelled `phase-NN` (hash, date) | `commit.txt` | `human-gate.md` or accepted-commit record | Manual changes | Remaining risk |
|---|---|---|---|---|---|
| 00 | 8a4e294 2026-10-31, d5e1e0e 2026-11-25 | yes | human-gate.md | OWNER | OWNER |
| 01 | 56e97f9 2026-10-31 | yes | human-gate.md, human-gate-accepted-commit.md | OWNER | OWNER |
| 02 | b02fb82 2026-11-25 | yes | other records only (see folder) | OWNER | OWNER |
| 03 | fcdd3cf 2026-11-02 | no | human-gate.md | OWNER | OWNER |
| 04 | 71ed4a3 2026-11-03, 848122c 2026-11-03, b3af390 2026-11-03, 0bd448c 2026-11-04, f529c2b 2026-11-04, cd53f45 2026-11-05, aa91958 2026-11-05, cf8bc89 2026-11-05, c356db2 2026-11-06, 27ec567 2026-11-06, b0b05c7 2026-11-07, 6a4182d 2026-11-08 | no | human-gate-accepted-commit.md | OWNER | OWNER |
| 05 | 62fb992 2026-11-08, bd50212 2026-11-08, 714b8d2 2026-11-09, 3ccc4e7 2026-11-10, 058c546 2026-11-10, 05972f6 2026-11-11, 88b3aeb 2026-11-11, 9a7a632 2026-11-11, c880520 2026-11-11, 8e23233 2026-11-11, 8bcd111 2026-11-12, a498513 2026-11-12, 2c7ae27 2026-11-12, 0f2dfbb 2026-11-12, dc92cee 2026-11-12, 86bdefc 2026-11-12, f08cd13 2026-11-13, 7005f27 2026-11-13, 38cf2db 2026-11-13 | no | other records only (see folder) | OWNER | OWNER |
| 06 | fbe5849 2026-11-13, 1f43a67 2026-11-14, c6e2798 2026-11-16 | no | other records only (see folder) | OWNER | OWNER |
| 07 | e268f4a 2026-11-13, 508a514 2026-11-13, b290b41 2026-11-13, b4f7b55 2026-11-13, 0d519ec 2026-11-14, 1c205ba 2026-11-14, 5b9febb 2026-11-14 | no | human-gate.md, human-gate-accepted-commit.md | OWNER | OWNER |
| 08 | 225409c 2026-11-25, 41f226c 2026-11-25 | yes | human-gate.md, human-gate-accepted-commit.md | OWNER | OWNER |
| 09 | c8192e4 2026-11-25, 7e13092 2026-11-25 | no | human-gate-accepted-commit.md | OWNER | OWNER |
| 10 | 1fbaa5e 2026-11-25 | yes | human-gate.md, human-gate-accepted-commit.md | OWNER | OWNER |
| 11 | 65fa150 2026-11-14 | yes | human-gate-accepted-commit.md | OWNER | OWNER |
| 12 | e28ec2a 2026-11-15, 37a6273 2026-11-25 | yes | human-gate.md, human-gate-accepted-commit.md | OWNER | OWNER |
| 13 | 578b506 2026-11-16 | no | human-gate.md, human-gate-accepted-commit.md | OWNER | OWNER |
| 14 | c828c67 2026-11-15 | no | human-gate.md, human-gate-accepted-commit.md | OWNER | OWNER |

## Questions for the owner (answer once, in any form; I will copy your words in unchanged)

1. For each phase 00 to 14: did you edit any generated file by hand, or only accept, reject or ask for a repair? One line per phase is enough ("no manual edits", or which file and why).
2. For each phase: which risk did you knowingly leave open when you accepted it?
3. Phases 03, 05, 06, 07, 09, 13 and 14 have no `commit.txt`. Is the accepted commit the one named in `human-gate-accepted-commit.md` (where that file exists), or another one?
4. The original phase-0 evidence is not in the repository. Is a copy available outside it, and may it be added?
5. Do you want the classification (unchanged by humans, repaired after review, manually edited, human-authored) built per phase from the repair-order files already in each folder, or left at phase level as above?

## What can be said without the owner

The phase folders exist for 00 to 14; phases 15 to 17 have no folder because their work (Ohio runs, videos, final report) is recorded under `docs/agent-runs/phase-14/ohio-e2e-20261127/`, `docs/evidence/` and
`docs/incidents/` instead. The repair and rejection history of each phase is in its numbered report files (for example the REQUEST_CHANGES reviews), which a grader can read as the repair trail.
