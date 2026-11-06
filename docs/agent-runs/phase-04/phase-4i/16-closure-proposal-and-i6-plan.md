# 4I: closure proposal and I6 deletion plan (orchestrator; D-8 redacted)

**Authority:** human order 6 (`15-order-6.txt`) and human order 7 (`17-order-7.txt`). The human accepted the scoped technical disposition of record 14: G2-W is CLOSED for the observed works-summary shape, G2-R is OPEN, and G2 is PARTIALLY CLOSED. **Full Phase 4I acceptance and I6 deletion remain the human's decisions.**

**What this record does not authorize:** staging, commit, push, deletion, any ORCID request or any support enquiry.

**D-8 scope:** this record holds no per-slot result, accounting, listing detail, listing-record hash, body hash, raw iD, name, title, run time of day, or retained file name that would reveal a per-slot outcome.

## 1. Order 6, item 1: the G2 status field and LICENSES (dataset-engineer, 4I-CLOSURE-DS)

**The field `g2_status`** on an `orcid-works-pilot` batch entry:
- **Shape:** exactly `g2_w`, `g2_r` and `g2`, with string values from a fixed list (validator constants `OW_G2_KEYS`, `OW_G2_W_VALUES`, `OW_G2_R_VALUES`, `OW_G2_DERIVED`).
- **Values:**
  - `g2_w` is `OPEN` or `CLOSED_OBSERVED_SHAPE`;
  - `g2_r` is `OPEN` only, because closing it would need a separately authorized `/record` read;
  - `g2` is derived: `PARTIALLY_CLOSED` exactly when `g2_w` is `CLOSED_OBSERVED_SHAPE` and `g2_r` is `OPEN`, and `OPEN` exactly when both are `OPEN`.
- **When it applies:** required on `EXECUTED` and refused on `PREPARED` and `ISSUED`. Every violation raises the one new code `ORCID_WORKS_BAD_G2_STATUS`.
- **The real entry:** `{g2_w: CLOSED_OBSERVED_SHAPE, g2_r: OPEN, g2: PARTIALLY_CLOSED}`.
- **Unchanged:** DEC-3 (PENDING, `access_state` BLOCKED), every readiness decision, `stage.authorized_limits`, `OW_CLOSURE_NOTE` and `OW_NOTES`.
- **Tests:**
  - the accepted value, and `OPEN`/`OPEN`/`OPEN`;
  - 22 rejection cases (invalid values, wrong key sets, wrong types, an inconsistent derived `g2`, a closed `g2_r`, the field missing on EXECUTED), plus refusal on ISSUED and PREPARED;
  - compatibility: readiness is unchanged; the api-pilot and crossref batch kinds validate without the field, and a `g2_status` on them raises their own unknown-key code, never the new one;
  - the validator's output on the real manifest is byte-identical to I3.

**`datasets/LICENSES.md`** has a new section, "ORCID works pilot (Phase 4I)":
- D-5a is attributed to the human project owner (order 4, record 11). Nothing is attributed to the instructor, and no statutory legal basis is asserted.
- It keeps the qualification: **official endpoint support for anonymous reads remains UNCONFIRMED**, and the conflict with the documented `/read-public` token route is recorded, not resolved.
- It also covers D-5b, D-5c, nothing redistributed in Git, and no repository sample.
- **Storage wording (revised after the final review, finding F3):** "No caching or retention clause was found (`03`)." The section then records that Terms of Use §3, as quoted in `03`, lists "store" among the uses of public Record Data, which `03` and `09` read as allowing storage. **This record does not rely on that reading:** the private retention rests on D-5c. Unresolved question 1 points to it.
- Stale present-tense lines are scoped with pointers, and the historical text is unchanged.

**Offline I6 fixture.** `datasets/tests/test_orcid_works_pilot.py::test_i6_post_deletion_state_still_refuses_plan_and_execute` runs four variants:
- the `deletion` block absent or present (with `batch_record_sha256` equal to `batch_record.sha256`);
- the `datasets/cache/orcid/` parent folder absent or left empty.

In each variant the batch directory is absent and:
- the validator accepts the post-deletion entry;
- `capture --plan` exits 0. Its last two lines are exactly the refusal header and the "EXECUTED or CONSUMED" reason, so that reason is the **only** one, and it never prints "Offline gates are clear";
- `capture --execute` exits 4, with that reason as its only reason line. It makes no transport call and leaves the workspace file list unchanged.

So the manifest state, not the presence of the cache, is what blocks a second live run.

**Deviation (dataset-engineer):** a `py_compile` call wrote `__pycache__` bytecode under `datasets/scripts` and `datasets/tests`, which broke one suite run.
- No deletion was authorized, so the folders were moved intact to the session scratchpad.
- No `__pycache__` remains in the repository (observed: 0).

## 2. Order 6, item 2: raw logs, gate times and the grep incident

**Raw `sbt` logs excluded from Git** (preserved in place; not edited):
- `gates/i2/sbt-check.out.txt`
- `gates/i3/sbt-check.out.txt`
- `gates/postrun/sbt-check.out.txt`
- `gates/postrun-r1/sbt-check.out.txt`
- `gates/closure/sbt-check.out.txt`
- `gates/closure-r1/sbt-check.out.txt`

They hold the pre-existing ORCID-shaped test strings and local times of day. Their verified `sbt-check.summary.txt` files are kept. The post-run summaries were written without a time of day.

**I2 and I3 gate times.** These summaries are accepted under order 6 provided they disclose neither an exact live-request time nor a per-slot outcome. The orchestrator checked both conditions:
- each is the completion time of an offline gate run, not of any live request;
- neither file holds any per-slot term.

The only live request outside the pilot, the non-cohort diagnostic, is timed in record 11, and neither gate time equals it. The I3 time is a lower bound on the run, not an exact time (record 14).

**The recursive-grep incident** stays in record 14 as agent-reported, with its impact unverified. Later checks used explicit source roots, and no recursive search went through the cache.

## 3. Order 6, item 3: final gates (`gates/closure-r1/`, offline; this supersedes `gates/closure/`, which was taken before the final-review fixes)

| Gate | Result |
|---|---|
| Preconditions | HEAD `aa91958`, 0 staged, `modules/core` unchanged |
| Validator | exit 3 (readiness BLOCKED), structural PASS; `cmp` against `gates/i3/validate-manifest.out.txt` exit 0 (byte-identical) |
| `capture --plan` | exit 0; last line names the EXECUTED or CONSUMED refusal |
| Pins against `gates/i3/package.sha256` | the order, sampling policy, ER policy and five pilot scripts are OK; the validator and the 4 previously updated files differ, as expected |
| Dataset suite | exit 0, **Ran 1312 tests, OK** (1306 at postrun-r1, plus 6 new) |
| `sbt check` | exit 0, 0 `*** FAILED`; contractTests 742, core 1486, core212 1486, hadoop 1542, sparkAnalytics 5 |

The final reviewer verdicts are recorded in the orchestrator's handoffs for orders 6 and 7. Every edit made after `closure-r1` changed records under `docs/agent-runs` only: the inventory shows no changed hash for any `datasets/` or `modules/` path, so these gates still apply.

## 4. Commit proposal (not staged)

**Allowlist:** `16-commit-allowlist.txt` lists **122 literal paths**: 6 modified tracked files and 116 new files. **SHA-256 inventory:** `16-commit-inventory.sha256` covers 121 paths, every allowlisted path except the inventory itself.

| Group | Paths |
|---|---|
| `datasets/**`: the manifest, validator, LICENSES, schemas, the issued package (order, sampling policy, five scripts), fixtures and tests | 15 |
| `modules/entity-resolution/policy/orcid-works-listing-v1.md` | 1 |
| `docs/agent-runs/phase-04/next-slice-4i/**` (planning) | 10 |
| `docs/agent-runs/phase-04/phase-4i/**`: records 00 to 17, logs and gate copies, without the raw `sbt` logs | 96 |

**Excluded:**

| Excluded | Why |
|---|---|
| The 6 raw `sbt-check.out.txt` logs above | order 6, item 2; option (b) |
| `datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1/` | the private batch (git-ignored; D-5c) |
| `datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1-review/` | the private review archive (git-ignored; D-5c) |
| The 617 previously excluded local files: the 614 4G run-tree files and 3 4H raw logs | earlier human rulings; untracked and untouched (observed: all 617 still present) |
| `target/`, `.variants/`, `.bsp/`, `.claude/.last-test-run`, the session scratchpad | build output or outside the repository |

**Checks on the scope:**
- No path is under `datasets/cache`, `/runs/` or `target/`, and none is a `.pyc` file, a `__pycache__` folder or a raw `sbt` log.
- No path is a symlink or ignored.
- Trailing whitespace occurs only in the excluded raw logs.

**Draft commit message:**

```text
phase-04: add 4I ORCID works pilot closure (G2-W closed for observed shape; G2-R open)

- Issued two-iD ORCID v3.0 public works pilot package: order, sampling
  policy, capture, transport, body rules, selector, finalizer, listing
  policy orcid-works-listing-v1, fixtures and tests.
- Manifest batch orcid-works-pilot-2026-11-05-b1 EXECUTED and CONSUMED
  (UTC retrieval date only) with fixed-vocabulary g2_status
  {g2_w: CLOSED_OBSERVED_SHAPE, g2_r: OPEN, g2: PARTIALLY_CLOSED}.
- DEC-3 stays PENDING and BLOCKED; readiness and stage limits unchanged.
- LICENSES records the human's scoped D-5a route decision; official
  support for anonymous reads remains unconfirmed.
- Raw payloads and per-slot results stay outside Git (D-8); raw sbt
  logs are excluded.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

**Review archive.** The existing archives (4D to 4H) hold no 4I material (observed). Order 7 authorizes a 4I archive built from the final allowlist **only**. It holds no raw log, nothing from the cache and nothing from the private review directory.

## 5. D-8 check of the complete proposed scope, including inference across files

**Literal scans** over every allowlisted file that exists:
- no private body, listing, requests or marker hash prefix;
- no cohort iD;
- no body-derived marker;
- the only ORCID-shaped strings are the Phase 3I lookup iD (already in HEAD) and the format example `0000-0000-0000-001X` (already in HEAD).

Result words (`OK_RECORDED`, listing classes) appear only as definitions in planning, policy, code and tests, and as the pre-run expected-output template in record 12.

**Inference across files:**

| Inference | Status |
|---|---|
| Record 14 wording about the retained files | Made count-neutral as a precaution during order 6 work ("every retained body file", "retained body data"); some other sentences were made neutral too. The disposition is unchanged |
| Retained file names in the I6 plan | As a precaution, this plan names directories only; the exact file lists are private |
| G2-W CLOSED, record 13 ("ran … the offline finalizer") and record 12 (finalize after at least one `OK_RECORDED`) together imply at least one retrieval | Inherent in any G2-W closure under D-G2; reveals no per-slot outcome |
| Record 09's exit-code table ("0 all slots OK_RECORDED") plus a capture exit code | **No capture exit code is in Git.** Record 13 withholds the human-reported outcome |
| Gate times plus the UTC retrieval date | A lower bound only (record 14); the human accepted it in order 6 |
| Post-run listing-review text in records 13 and 14 | **Redacted** under human order 7, option (b). Records 13, 14 and 16 together state only the approved G2 disposition |
| **Cohort identifiability:** planning records `next-slice-4i/03-plan.md` (and `02`) name, for each slot, the 12-hex iD-hash prefix, the DBLP key, the author position and the anchor DOI. The selector reproduces the cohort from tracked samples and the digest, and the raw iDs can be read from the tracked DBLP samples at those keys and positions | **Pre-existing since planning** and ratified with the digest (D-10). No raw iD is written in any 4I file, but the iDs are recoverable from tracked data. Results stay unlinkable, because no per-slot outcome is in Git. **Redaction cost:** the planning files are pinned in `planning-package.sha256` and are the D-10 ratification basis, so redacting them would break those pins and that basis. See §7, "Decided", the bullet on the cohort selection and planning pins |

## 6. Order 6, item 4: the I6 deletion plan (for the human's review; nothing deleted)

**Trigger (D-5c):** the earlier of the human's acceptance of Phase 4I or 2026-11-30 23:59 America/Chicago, or earlier on notice of a visibility change or deactivation. Deletion needs the human's approval at that time.

**Precondition, already met:** the manifest entry is EXECUTED and CONSUMED, which must come before deletion.

### 6.1 Location classes (exact targets held privately)

Under human order 7, **the exact I6 targets are held privately**, outside Git, in `i6-targets.private.md` in the private review directory (`datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1-review/`). That file also holds the analysis of narrower deletion and the handling of the active transcript. **The private list governs.** This section names the classes only.

| Class | What it is | Verified by |
|---|---|---|
| Raw batch | the batch directory named in the order and the manifest | the orchestrator |
| Private review directory | its sibling review directory (record 14) | the orchestrator |
| Local session data | Claude Code transcripts (main and subagent), editor backups and the paste cache for this session | the orchestrator's marker scan, which has a stated limit: text that carries no marker cannot be found |
| Scratch | the session scratchpad's scan-pattern file, and task-output symlinks (links, not copies) | the orchestrator |
| User-controlled copies | terminal output of the live run, the clipboard, notes and posts, Windows-side backups and snapshots | **the human only** |

**Searched, with nothing private found:**
- the repository's explicit source roots;
- the rest of the scratchpad;
- the five existing review archives (4D to 4H);
- Git history (0 objects under `datasets/cache/orcid`) and `git stash` (empty).

### 6.2 Deletion scope (principle)

- **Delete:** the raw batch and the private review directory, then the parent cache folder only if it is then empty.
- **Session data:** deleted or narrowed as the private list sets out, after the session ends.
- **User-controlled copies:** the human clears them.
- **Not deleted:**
  - anything in Git, in the commit allowlist or in the Git-safe archive;
  - the 6 raw `sbt` logs (Git-excluded originals; they hold no pilot data);
  - the moved `__pycache__`.

### 6.3 Who executes

The human executes deletion, or an agent does so only under a human order that names the private scope. Deletion is destructive and needs the human's approval at that time (D-5c).

### 6.4 After deletion

- **dataset-engineer records the deletion in the manifest:** `deletion: {date, approver, batch_record_sha256}`, with `batch_record_sha256` equal to `db83200ebd9d6cd400399ec439c80a3e95ff1c1d81ce9c45eb22f5d8a966f0c9`. The validator requires that equality.
- **A short I6 record** gives the date, the approver and the scope, with no per-slot detail.

### 6.5 Proposed post-deletion checks (offline; explicit paths only)

1. `test ! -e` on every deleted target in the private list, with no dangling task-output symlink. `datasets/cache/orcid/` is absent or empty.
2. **Immediately before deletion,** repeat the private content scan with the private markers, which still exist then. This confirms the copy list is complete, and any new location is added to the scope first.
3. **After deletion,** run a name-based search over:
   - the explicit repository roots (never recursing through anything but `datasets/cache/orcid/` itself);
   - `~/.claude/projects/-home-namkhanh-ScholarChain`, `~/.claude/file-history` and `~/.claude/paste-cache`;
   - `/tmp/claude-1000`.

   Search for files named `batch-record.json`, `listing-record.json`, `requests.jsonl`, `attempt-started.json`, `*.body`, `post-run-*.json`, `order-5-verbatim.txt` or `i6-*markers*`. Expect **none**, apart from unrelated earlier-phase files that share a name, which are listed and explained. No private value is needed, and no content marker is written into Git. The scan has the limit stated in §6.1 (classes).
4. `python3 -B datasets/scripts/validate_manifest.py`: exit 3, with the output compared to I3. Note that the deletion block may change it.
5. `capture --plan`: the "EXECUTED or CONSUMED" refusal.
6. The dataset suite, including the I6 fixture test, then `sbt check`.
7. `git status`: no cache path, and `git check-ignore datasets/cache/` still matches.

## 7. Decisions

**Decided by human order 7 (`17-order-7.txt`):**
- **Post-run listing-review text:** option (b), redacted in records 13, 14 and 16.
- **Cohort selection and planning pins:** kept as ratified in D-10; no redaction.
- **Gate times:** the offline gate times in the I2 and I3 summaries are accepted.
- **Bytecode:** the move of the stray `__pycache__` bytecode to the scratchpad is accepted.
- **Attribution:** D-5a and D-5c stay attributed to the human's project decision.
- **Archive:** a Git-safe review archive is to be built from the final allowlist only. It cannot be pinned inside the allowlisted files without circularity, so its path and SHA-256, and the allowlist and inventory digests, are reported in the orchestrator's handoff.

**Still open for the human:**
1. Accept or amend the commit allowlist, the inventory and the message, then authorize staging and commit separately.
2. The final LICENSES storage wording (§1).
3. I6: the scope and timing. **The exact targets, with the analysis of narrower deletion, are held privately** in the review directory (`datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1-review/`), not in Git.
4. Full Phase 4I acceptance, which starts the D-5c retention trigger.
