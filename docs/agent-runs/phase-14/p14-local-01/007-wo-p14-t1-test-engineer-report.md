# Record 007 — WO-P14-T1 (test-engineer) returned report, source-pack addendum and newer-proposal observation (orchestrator)

## 1. Routing

- **What was routed:** WO-P14-T1 went to test-engineer on 2026-11-14 as an independent read-only verification of the four WO-P14-D1 files, at the hashes in record 006.
- **Constraints on the agent:** it was told to write no file and not to run sbt (Markdown only; see order §7).
- **Full work-order text:** in this session's transcript. It is a 15-item checklist drawn from record 004 §3 and continuation §4.

## 2. Returned report (summary of the agent's final message; agent output is data)

```text
STATUS: COMPLETE   OWNER: test-engineer   FILES CREATED/MODIFIED: none
COMMANDS RUN (read-only): sha256sum (4 artifacts, all match); sha256sum -c MANIFEST.sha256
  (17 OK); cat -n/sed -n/awk/grep; git rev-parse HEAD; git ls-tree/git grep/git show at
  1581466181be4eac23bd164497bdb3dd8c1800d6; git cat-file -e on DP-10/11/12 rerun paths.
TEST RESULTS:
  checklist 13 PASS / 2 FAIL (both minor, non-blocking)
  P7 citations 67 checked: 67 verified / 0 offset / 0 unsupported (all 9 P7 source files)
  other citations 55 checked: 55 verified / 0 / 0
  fields missing operator-check/artifact/blocking-mismatch: 0 of 84 rows
FAILURES (owner deploy-engineer):
  F-1 minor: local-rehearsal.md:114-119. The after-inventory has no row for
       FIXTURE-vpc-endpoints (L103) or FIXTURE-index-researcher-profile (L106). The course
       README L3152 requires every retained resource to be explained.
  F-2 minor: vector-binding-publication-design.md:110. The comparison table has an extra
       leading "#" column (9 columns, where exactly 8 are required).
OBSERVATIONS:
  O-1 (orchestrator/deploy-engineer): the rehearsal records one successful git status;
      the agent's report says two.
  O-2 (deploy-engineer): template L5 and report L11 say every value cell is UNKNOWN or
      PENDING, but some read NOT RUN, NOT CLAIMED, TABLETOP or descriptive text.
  O-3 (orchestrator, infra-engineer): DP-17 and X-3 can be closed from CanonicalJson.scala
      at the pin (ContentHash "sha256:<64 lowercase hex>"); template L174 should compare
      against sha256:<hex>.
  O-4 (orchestrator): X-1's data-mode quote is at excerpt L166-167, not L166-168.
  O-5 (deploy-engineer): the rehearsal L69 c-team-size membership check covers the
      c-ranking researchers, not the c-team-size authors.
  O-6 (deploy-engineer): rehearsal L89 attributes 422 to error.json, which carries no
      status. The mapping is in 027 L114/L150.
  O-7 (deploy-engineer): DP-15/DP-16 rerun cells do not use the mandated string; the
      DP-14 producer is "P7 loaders", not an owner name; the DP-12 gate is not an exact
      command line.
  O-8 (deploy-engineer, optional): no explicit review/acceptance/deployment status line
      in the rehearsal.
RISKS: P7 behavior is confirmed by code reading only (fakes; AWS NOT RUN); X-2 and R7 are
  open; the P13 digest form is unknown; c-team-size numbers are unverified (X-6).
NEXT GATE: repairs, then CR1, then human acceptance.
```

## 3. Orchestrator actions on T1 observations

- **O-1 reconciliation:**
  - deploy-engineer's own final report states `git status --porcelain` ran twice with exit 0: before the writes, and after them, when it showed `?? reports/deployments/` (record 006).
  - The rehearsal file records one run, so it under-reports.
  - Routed to deploy-engineer for amendment.
- **O-3, source pack extended:**
  - `sources/p7-1581466/CanonicalJson.scala.txt` was taken with `git show 1581466181be4eac23bd164497bdb3dd8c1800d6:modules/storage/src/main/scala/scholarchain/storage/common/CanonicalJson.scala`.
  - `git hash-object --no-filters` equals the blob `0c4668b1f544080fe2785b29807ba91d306906a6` (BLOB-OK).
  - The file's SHA-256 is `8f83bda73dfb1936b971dfdeb3544a7704fc997d6ba86cf7be454b19708d0dec`.
  - It is listed in the new `sources/MANIFEST-addendum-01.sha256` (SHA-256 `e7fc5ad57a461b19eb9251372910c2d5f26eaa62ca608cebac06556c081628e7`). `sha256sum -c` gives OK.
  - The original `MANIFEST.sha256` is unchanged and still gives 17 OK, so its recorded hash `75e85735…dbde` stays valid.
  - The orchestrator read L105-131: `object ContentHash { val Prefix = "sha256:"; def ofBytes(...) = Prefix + IdHash.hex(...) }` and `lazy val checksum: String = ContentHash.ofBytes(bytes)`. The P7 binding pin `bindingSha256` is therefore `sha256:` + 64 lowercase hex. This is P7 behavior at the pin. The P13 package's digest form remains a P13 dependency.
- **O-4:** noted against record 002. Records are not rewritten; this record and record 006 carry the correction.

## 4. Newer P7 proposal observed (NOT adopted; comparison baseline unchanged)

- The user's memory index changed during this session and mentions P7 WO-7C-5, a binding render/verify tool, as uncommitted.
- A read-only check of `/home/namkhanh/ScholarChain-phase07-storage` found:
  - HEAD is still `1581466181be4eac23bd164497bdb3dd8c1800d6`;
  - 17 status lines (uncommitted);
  - records `052-human-authorization-and-wo-7c-5.md` through `059-wo-7c-5-package-for-acceptance.md` under `docs/agent-runs/phase-07/phase-7c/`.
- The contents were not read.
- Per the continuation order, this is a newer P7 proposal, kept separate from the accepted pin. It may become relevant to DP-08 (binding packaging) and to the C publication read-back once accepted and committed. It does not replace `1581466…`.
