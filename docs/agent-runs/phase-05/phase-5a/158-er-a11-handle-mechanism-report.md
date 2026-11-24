# Record 158: entity-resolution-engineer 5A-ER-P2-A11 — RC-44 (revised) mechanism, NITs (record 155)

Stored by the orchestrator. Order `156`. **DRAFT. Not effective.**

**Orchestrator verification (observed):** pre-edit copy `eace17d7…3e00` (equals the required hash); after `88df01c284346958d898f4e8863f7b728a1265f1147410780d079c38cbea0568`, 565 lines; regenerated `diff -u` body equals the owner's; diff stored as `158-researcher-resolution-a11.diff`, sha256 `a5c91161a02dd396a91b0a984170d5b55debd765d21e6649eea2f9dfc2894b30`, 103 lines, 10 hunks (old -4, -35, -81, -91, -153, -263, -356, -390, -461, -521). "DRAFT. Not effective." once. `git status -- modules tests`: only the policy and the two unchanged test-engineer files, all untracked. No sbt; no gold or packet file read.

## Changes (owner's account; 13 lines: :7, :38, :40, :44, :84, :86, :94, :156, :266, :359, :393, :464, :524)

1. **RC-44 (revised), :84 (for the human):** (i) run directory and each segment opened as no-follow directory handles (`SecureDirectoryStream`, `newDirectoryStream(seg, NOFOLLOW_LINKS)`); no `SecureDirectoryStream` → every listed file undeterminable; (ii) file opened relative to its parent handle with `READ` + `NOFOLLOW_LINKS`; a failed segment or file open → absent; (iii) `BasicFileAttributes` read relative to the parent handle with `NOFOLLOW_LINKS` before and after the open; (iv) determined only when both reads succeed, both are regular files and give one equal non-null `fileKey` (the identity); opened but undetermined → Dc not strict; (v) SHA-256 and lines from the opened channel only; no path lookup substitutes. A-B-A residual stated with its SHA-256 bound (a swap can change only whether and with which listing the run is refused, never a computed value). Probe `155-jdk-probe/` cited (OpenJDK 17.0.20.1, Linux) — other platforms fail closed. Decision runs read from a local file system only (no Hadoop `FileSystem`, no S3; JOBS.md:1469). RC-25 requires the codec/gate to state it uses this mechanism and where observed, and fail closed.
2. Mirrors: :86 (presence by the mechanism; identity = `fileKey` from (iv), never `isSameFile`; "no file is read twice" qualified by the A-B-A residual), :40 (B-2 item 1), :94 (DL(e)), :524 (§11 baseline item (2)) → "determined by the mechanism of §2.1".
3. NIT 2 (:44, :86): "X-2's condition holds …; it is listed unless X-1 holds (§11)".
4. NIT 3 (:38, :266, :359, :393, :464): "… with X-6 and X-9 where they hold, X-9 always while DRAFT".
5. NIT 4 (:156, D-1): enforced by X-11, not the codec (which decodes and keeps stored order, §3).
6. Status row :7 records A11.

**Owner's validation:** §11 :495-:545 byte-identical apart from :524 (`cmp`); (e) symlink alias → absent; (e) hard link → equal `fileKey`, not strict; (f) symlink segment → absent; (a), (b) not strict before any open; others inherit baseline (2). No stale "opened handle"/"Unless X-1" wording outside :7 history.

**Owner's risks:** an opened non-regular file (e.g. a directory that opens for READ) now makes Dc not strict instead of absent — both unbind (X-2), but X-1 then reads no lines from that Dc's other files; no §11 example depends on it (reviewer to confirm); probe covers JDK 17 on Linux only; A-B-A accepted, not eliminated; no S3/Hadoop decision runs under this label; re-pin must target `88df01c2…0568`.

NEXT: code-reviewer confirmation of the 10 hunks (order `159`); then the test-engineer re-pin (order `120`).
