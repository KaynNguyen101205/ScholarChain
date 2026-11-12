# Record 160: code-reviewer 5A-CR-20 — A11 confirmation (record 158): REQUEST_CHANGES (one sentence), with a second orchestrator JDK probe

Stored by the orchestrator. Order `159`. Read-only (Read, Grep); relied on the orchestrator's hashes (policy `88df01c2…0568`, diff `a5c91161…4b30`); 565 lines.

## Confirmed

1. All 10 hunks match the file.
2. Record 155 finding 1 closed in substance: :84 (i)-(v) is the RC-44 (revised) mechanism and agrees with the probe; fails closed where nothing is determined (no SecureDirectoryStream, failed or non-regular attribute read, null or unequal fileKey → not strict; failed open → absent → unbound); no path-lookup fallback (:84, :86); A-B-A residual limited to the final name and correctly bounded (worst case — a hidden hard-link alias — yields values equal to two distinct files with the listed bytes; only the listing can change).
3. Mirrors :86, :94, :524 consistent; :40 apart from O3.
4. NITs 2-4 closed; no stale wording.
5. No §11 listing changes ((e) symlink → absent; (e) hard link → equal fileKey → not strict; (f) → absent; (a), (b) decided by path strings; F1a-F3′, (A)-(E′) regular files).
6. The owner's flagged change (opened non-regular file → not strict) is within "opened but undetermined → not strict"; only a combined input changes vs A10 (P1 Dc listing a directory d and a regular f2 holding a P2 record: A10 S1 [X-1, X-9]; A11 S2 [X-2, X-9]); no §11 input depends on it; fails closed both ways.

## Findings

1. **MINOR, blocking (two readings, two listings). :84 (i), mirrored at :7:** "opens the entry's run directory, and then each directory segment …, as directory handles that follow no link" — the run directory handle can only come from `Files.newDirectoryStream(runDir)` (no LinkOption; the probe uses it, Check.java:5), while :86 constrains only segments *below* the run directory. Input: baseline with `/runs/R` a symbolic link to a valid `/runs/R-real` → implementation following the probe binds (S4, [X-9] / not refused); a literal reading refuses or leaves it undefined (S2, [X-2, X-9]). Fix (recommended): the run directory is opened with `Files.newDirectoryStream(runDir)`, so a link at or above it is followed (consistent with :86); each segment below with `newDirectoryStream(segment, NOFOLLOW_LINKS)`; mirror at :7. Alternative (refuse such runs) is a human choice. Disclosure: the defect comes from the reviewer's own record 155 wording.

## Observations (non-blocking)

- **O2:** a FIFO at a listed path blocks a READ open (no writer) → gate hangs rather than refuses (present since A10); whether a directory opens for READ is JDK-dependent; any open error (EACCES, EMFILE) counts as absent. Suggestion: if the first (iii) read does not report a regular file with a non-null fileKey, do not open; Dc not strict — removes the hang and the JDK dependence, keeps the owner's classification.
- **O3:** :40 omits the no-SecureDirectoryStream clause (no listing effect).
- **O4:** "local file system only" cites JOBS.md:1469 (the J09 row), support by analogy only; the rule stands as this label's own.
- **O5:** the first probe did not cover a refused symlink segment or an equal fileKey for a hard link; tests should.

## Orchestrator probe 2 (observed; `155-jdk-probe/Check2.java` sha256 `56cdbbcf…d0b5`, `output2.txt` sha256 `38617bb3…7c12`)

Same platform (OpenJDK 17.0.20.1, WSL2 ext-family). Tree: `runs/R → R-real` (symlink); `R-real/seglink → decisions` (symlink); `R-real/decisions/{part-0, hard (hard link), sub/ (directory)}`:

```
1 run dir via symlink: opened, secure=true
2 symlink segment no-follow refused: FileSystemException
3 hard link fileKey equal=true
4 directory attrs before open: regular=false dir=true
5 directory opened for READ: yes
```

So: `Files.newDirectoryStream` follows a link at the run directory (supports the recommended fix); a symlink segment is refused under `NOFOLLOW_LINKS` (covers O5 (f)); hard links give equal fileKeys (covers O5 (e)); a directory *does* open for READ on this JDK, and the pre-open attribute read already reports it as non-regular (supports O2's "check before open"). A FIFO was not probed (an open would block). (A first attempt to set up this probe ran `rm -rf` on a scratch directory and was blocked by `guard-dangerous.sh`; not retried; a fresh directory was used.)

**Orchestrator disposition:** A12 (order `161`): finding 1 with the recommended fix; O2's pre-open check (decide regular-file status and non-null fileKey from the first read, skip the open otherwise → not strict); O3; O4 citation reworded as this label's own rule. Cite probe 2.
