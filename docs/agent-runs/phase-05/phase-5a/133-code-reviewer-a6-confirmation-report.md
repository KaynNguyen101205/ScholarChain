# Record 133: code-reviewer 5A-CR-13 — A6 confirmation (record 131): REQUEST_CHANGES

Stored by the orchestrator. Order `132`. Read-only (Read, Grep). Policy sha256 `10855bc10230e1fd5258659eb8f63017da00e554418dc946c882b61432a0ee27` (orchestrator re-hashed after the review: unchanged).

**Orchestrator spot-check of finding 1 (observed):** `SourceRecords.scala:242-251` — `WorkRecord` has `year: Option[Int]`, and "a work with no year … is excluded from windowed metrics by its consumers"; `:668` encodes `"year" -> Enc.optional(v.year)(Enc.int)`; `:679` decodes `r.optInt("year")`; `DblpJobs.scala:318-325` — J07 `AuthorshipRecord.create(work.workId, mention.mentionId, mention.position, work.year, …)`; policy :144 reads "No artifact above supplies `authorship-v1` `year`, and none is read for it".

## Confirmed

1. Record 129 finding 1 closed (:80; fails closed; JOBS.md:400 verified 0-byte only; Cc fallback left to the human).
2. Finding 2 closed lexically (:84, referenced :82, :38, :92; matches JOBS.md:331; absolute path caught by the empty first segment).
3. Finding 4 closed (rows :143-146; closure :148).
4. Listings re-derived: (a), (b) S2 [X-2, X-9] / [X-2]; (c) S2 [X-2, X-9] / [X-2]; record 105 (A)-(C), 115 (E), (E′), 121 F1a-F3′ unchanged (F1c's in-tree regular f1 is present under RC-38).
5. RC-38 fails closed and does not conflict with JOBS.md (governs only Dc-listed files; JOBS.md symlink handling only at :1493 `NOFOLLOW_LINKS` and :187).
6. No silent merge in any of the 6 hunks.

## Findings

1. **MAJOR, blocking (wrong statement, silent loss). Policy :144 with WL :97.** WL (`work-v1`) does carry `year` (SourceRecords.scala:251, :369, :386), and the policy already reads WL by `workId` (:97, :133). In `authorship-v1` the `year` key is required, value nullable (:679 → Wire.scala:194-199, :261-263; encoder always writes it, :668, Wire.scala:157-161), so "written absent" = `"year":null`: not a wire violation, but a null year means "the work has no year" project-wide (SourceRecords.scala:242-243; J07 writes the work's year, DblpJobs.scala:319-323; J09 requires "every row's year is the work's", JOBS.md:1463, nulls to `__HIVE_DEFAULT_PARTITION__`, counted in `NULL_YEAR_WORKS`, :1464, :1467). Input: J01 work `dW1` year 2023, mention `d1` MAPPED → `d1`'s line `"year":null` → every windowed consumer drops every resolved authorship, unmarked. Fix: name WL `year` in :97 and :144; each `authorship-v1` line carries its work's `year` (looked up by the mention's `workId` in its run of origin), null exactly when the work has none, as DblpJobs.scala:323.
2. **MINOR (wrong statement). :84 "no listed file is read twice", :92 "is read once".** A symlink or hard link `decisions/alias` → `part-0`, both listed with the same SHA-256: strings differ, both canonical paths in-tree → DL reads `part-0` twice; D-3 inflates `duplicateDecisionsCollapsed`; R binds (S4). Deterministic, no over-merge; same defect as the owner's case-insensitive note. Fix: no two listed paths name one file (equal canonical paths or same file key, as `Files.isSameFile`); otherwise not strict / unbound.
3. **MINOR, blocking as non-reproducible. :84 "that location is a regular file".** Follows links (stat) or not (lstat, as JOBS.md:1493)? In-tree link `decisions/part-0` → `../store/part-0` (regular, in-tree): S4 bound vs S2 [X-2, X-9]. Fix (preferred): no segment below the run directory, the listed file included, may be a symbolic link (checked without following), and the file must be a regular file — also removes the symlink half of finding 2.
4. OBSERVATION: canonical path well defined on local Linux/WSL2 ext4 (JOBS.md:1469 local mode only); restate in FileSystem terms if decision runs ever move to S3 (gates take a Hadoop `fs`, :1539); WSL `/mnt` DrvFs is case-insensitive (finding 2).
5. OBSERVATION: time-of-check/time-of-use between presence, SHA-256 and line read; hash and read from one read, as gate step G8 (JOBS.md:1552). A requirement for the domain-engineer codec / gate, not a policy rule.

**Manual action (reviewer):** the human confirms that `authorship-v1` `year` carries the work's year (finding 1), or orders a separate contract.

**Orchestrator disposition:** findings 1-3 to entity-resolution-engineer as A7 (order `134`), with the work's-year rule as the default (it matches the existing J07 and J09 contracts) listed as an RC for the human; finding 5 recorded as a requirement in the RC-25 proposal; finding 4 recorded only. Test-engineer re-pin (order `120`) waits for A7.
