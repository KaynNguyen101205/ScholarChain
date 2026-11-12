# Record 164: code-reviewer 5A-CR-21 — A12 confirmation (record 162): APPROVE

Stored by the orchestrator. Order `163`. Read-only (Read, Grep, Glob); relied on the orchestrator's hashes (policy `54198809…7054`, diff `c26d33ed…e8ad`) and `cmp` of lines 95-565. **researcher-resolution-v1 at `541988099851c878e49080aa63abb44be58cedffddb988ffcc81c87969617054` is approved by code review (DRAFT; human acceptance pending).**

## Confirmed

1. The 4 hunks match the file (:7, :40, :84, :86, :94 only).
2. Record 160 finding 1 closed: run directory via `Files.newDirectoryStream(runDir)` (link at or above followed), segments `NOFOLLOW_LINKS`; non-opening run directory or no SecureDirectoryStream → nothing opened, Dc not strict (:84, :86, :94, :40); `/runs/R` → `R-real` binds (S4, [X-9]); probe 2 `output2.txt:1-2`, `Check2.java:6-10`.
3. O2 applied with the owner's sorting (orchestrator ruling, record 162): first read `NoSuchFileException` or symlink → absent, not opened; other failure or non-regular / null fileKey → not opened, not strict; open only after the check; (iv) unchanged; :86 ties "absent" to the first read only (a second-read link or missing name → not strict; fails closed). Record 160 combined input → S2 [X-2, X-9] independent of JDK directory-open behaviour.
4. O3 applied (:40). 5. O4 applied (:84; JOBS.md:1469 dropped). 6. Evidence citations accurate (probe 1 `Check.java:17-18`, `output.txt:4`; probe 2 `output2.txt:1-4`, `Check2.java:6-16`); unprobed cases stated. 7. Mirrors agree. 8. No §11 listing changes (:524, (e), (f), 129 (a)/(b)).

**No blocking findings.**

## Non-blocking observations (carried to the human; owner entity-resolution-engineer for text)

- **O1:** a FIFO at a *directory segment* may hang the gate — reviewer's recollection (unverified) that JDK 17 `UnixSecureDirectoryStream.newDirectoryStream` opens with `O_RDONLY|O_NOFOLLOW` without `O_DIRECTORY`; same if an A-B-A swap turns the file into a FIFO between the first read and (iii). Hang, no silent loss. Record 162's "A FIFO is never opened, so the gate cannot hang on one" is too broad (it holds for the final file only). Suggestion: read each segment's attributes before opening it; open only a directory; otherwise absent. Probe needed.
- **O2:** Dc listing zero files in a run directory that does not open (search but not read permission): one reading strict (S4), the other not strict (S2, [X-2]). Contrived; no merge or loss. Suggestion: open the run directory once for every present Dc, or make :94 unconditional.
- **O3:** failed opens → absent for any error (EACCES, EMFILE) while failed first reads → not strict; fd exhaustion can flip [X-1,…] vs [X-2,…]; refused either way (pre-dates A12). Option: limit "absent" to ELOOP and ENOENT.
- **O4:** run-directory link re-pointed between reading Dc and opening the directory is a residual with the same SHA-256 bound; :84 names only the final-name residual.
- **O5 (NIT):** :84 (iii) "a second time, as in (ii)" → "with the same call as in (ii)".
- **O6:** probe 2 point 3 would pass with two null fileKeys; probe 1 shows non-null on the same platform; the policy makes no non-null claim for probe 2.

**Orchestrator disposition:** the policy is review-approved; the test-engineer re-pin (order `120`, issued with addendum `165`) runs now against `54198809…`. O1-O6 are carried to the human as an optional final wording pass (O1 and O2 are the substantive ones: a possible hang, and a contrived two-reading input), to be decided together with RC-1..RC-44; if the human orders that pass, the re-pin is refreshed against its diff only.
