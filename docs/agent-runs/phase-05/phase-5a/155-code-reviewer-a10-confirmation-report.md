# Record 155: code-reviewer 5A-CR-18 — A10 confirmation (record 151): REQUEST_CHANGES (RC-44 implementability), with an orchestrator JDK probe

Stored by the orchestrator. Order `152`. Read-only (Read, Grep, Glob); relied on the orchestrator's hashes (policy `eace17d7…3e00`, diff `31ab0319…c12b`); hunks match; 565 lines.

## Confirmed

1. Record 149 closed: finding 1 (:34, :435; :530 agrees; no other §10 refusal statement), finding 2 (:38, :266, :359, :391, :393, :464; matches S1 at :517 and F1c :537), NIT 3 (:80, :318), NIT 4 (:435), NIT 5 (:33; X9 suffixes declared at :472), O2 (:154, §9 #2 :414).
2. The §0 bullet (:32) changes no rule; each stated fact matches §11 (:505, :517-:522, :545).
3. Every X-n outside §11, found by the reviewer's own grep (:7 … :549), is true under :32 (D-1 :156, D-2 :157, D-5 :160, D-6 :161, B-4 :46, :56, :60, :82, :225, :295, :319, :365, :405, :413-:415, :459, :469, :198 checked individually; others read-set or non-normative). The reviewer's grep replaces a row-by-row check of the owner's table, which record 151 stores only in summary (reviewer O1; accepted — the independent grep is the evidence).
4. No silent merge or loss; baseline item (2) :524 includes determinability; (e) symlink variant :541 remains "absent".

## Findings

1. **MAJOR, blocking, human decision. RC-44 plus the "through the opened handle" requirements (:84, :86, :40, :94, :524) are, to the reviewer's knowledge, not implementable with public JDK 17 APIs** (no attribute read on `FileChannel`/`FileDescriptor`; `fileKey` only through a path lookup or `SecureDirectoryStream.getFileAttributeView(name, …, NOFOLLOW_LINKS)`, i.e. `fstatat` relative to a directory handle). Repository: Java 17 (`project/versions.properties:11`, `build.sbt:31`); no handle-based attribute read in main sources; G8 precedent uses Hadoop `FileSystem` and a path lookup before `fs.open` (`PublicationGate.scala:1553`, :180-218, :1684); Hadoop `FileSystem` has no no-follow open and no file key. As written, a conforming gate leaves every decision run unbound ([X-2, X-9] / [X-2] for the baseline). Fails closed, but the label could never produce a table without native code. **Proposed narrowest wording (RC-44 revised):** open the run directory and each segment as directory handles without following links (`SecureDirectoryStream`; if unavailable, every listed file is undeterminable); open the file relative to its parent handle with `READ` + `NOFOLLOW_LINKS`; read its `BasicFileAttributes` relative to the same parent handle with `NOFOLLOW_LINKS` once before and once after the open; determined only if both reads succeed, both report a regular file and give one equal non-null `fileKey` (the identity); hash and lines from the opened channel only. At :86: a failed open = absent; opened but not determined = Dc not strict; no lookup from the run root instead. Residual: an A-B-A swap undone before the second read is undetected; bounded by the listed SHA-256 (only which refusal is listed can change, not any computed output). Mirror at :40, :94, :524.
2. NIT: :44, :86 "X-2 holds unless X-1 does" → "X-2's condition holds; it is listed unless X-1 holds (§11)".
3. NIT: parentheticals at :38, :266, :359, :393, :464 omit X-6 and post-acceptance X-9; add "with X-6 and X-9 where they hold".
4. NIT: D-1 :156 could be read as a codec validation (forbidden by :154 after O2); say it is enforced by X-11, not the codec.

## Orchestrator JDK 17 probe (observed; evidence in `155-jdk-probe/`)

Platform: `openjdk version "17.0.20.1" 2026-08-18` (`/usr/lib/jvm/java-17-openjdk-amd64`), scratchpad on ext2/ext3-family file system (WSL2). Source `155-jdk-probe/Check.java` (sha256 `81f7691a…4d41`), output `155-jdk-probe/output.txt` (sha256 `4c6fbb7e…8113`), run against a scratch tree `run/decisions/{part-0, alias → part-0}`:

```
SecureDirectoryStream: true
regular=true/true fileKey=(dev=830,ino=9324532) equal=true size=5
alias no-follow open refused: IOException
alias isSymbolicLink=true
```

This confirms, on the project's platform with public JDK 17 APIs only: `Files.newDirectoryStream` returns a `SecureDirectoryStream`; a sub-directory opens relative to it with `NOFOLLOW_LINKS`; a file opens relative to the directory handle with `READ` + `NOFOLLOW_LINKS`; a symbolic link refuses that open; `BasicFileAttributes` read relative to the directory handle with `NOFOLLOW_LINKS` gives `isRegularFile` and a non-null `fileKey` (dev, inode), equal before and after the open. The reviewer's revised wording is implementable for local runs. Not probed: attribute read on the opened channel itself (the reviewer's claim that none exists is not contradicted). Hadoop `FileSystem` / S3 runs remain outside this mechanism (decision runs are local-only in the current slice, JOBS.md:1469).

**Orchestrator disposition:** A11 (order `156`) adopts the reviewer's revised wording as RC-44 (revised) for the human, with this probe as evidence, plus NITs 2-4; it also states that decision runs are local-file-system only under this label.
