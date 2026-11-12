# Record 310: hadoop-engineer 5A-HE-I1e — JOBS.md repair for record 308

Stored by the orchestrator. Order `309`. Edit tool only (10 edits, inside J10/J11 from :1684); no sbt or code; nothing denied; no gold-related read (owner).

**Orchestrator verification (observed):** JOBS.md `d6f93a14…3838` (orchestrator snapshot) → `12e18797e294a9a647e64a99a1109bcde598e902f130695ba20b1effc01a92c2`, 1958 lines; diff `310-hadoop-jobs-repair-4.diff` from the snapshot; only JOBS.md modified under modules/hadoop.

## Changes (owner)

- **308-1 J10 in-run step (1)** (:1684), first failure in order: RUN_DIRECTORY_NOT_OPENED, NOT_PUBLISHED, COMPLETION_NOT_REGULAR, COMPLETION_TOO_LARGE (over GB), new STAGED_COMPLETION_MISMATCH (raw bytes, before decoding), MALFORMED_RUN_COMPLETION, WRONG_RUN_ID, WRONG_SNAPSHOT; test (:1923) at `DecisionSeams.afterCommit` (strict Dc, same runId/snapshot, one listed `sha256` changed → STAGED_COMPLETION_MISMATCH).
- **308-1 J10 in-run step (4)** (:1684): `records` ≠ summed LF counts or bytes after the last LF → COMPLETION_MISMATCH; a line not decoding as `match-decision-v2` or not re-encoding to its own bytes → RECORD_DECODE_FAILED (path and line number); line count ≠ Cc `candidates` → COMPLETION_MISMATCH. No seam can reach step (4) (steps (1) and (3) pin Dc and every listed file), so `DecisionRunInRunSpec` tests it as a `private[hadoop]` function, one case per code (:1923).
- **308-1 J11 `openResolutionInRun`** (:1888): staged-SHA requirement on (a) is STAGED_COMPLETION_MISMATCH (same placement; `openResolution` never gives it); test (:1927) at `ResolutionSeams.afterCommit` (strict RRC, same runId/snapshot, one artifact `sha256` changed → RESOLUTION_CHECK_REFUSED / STAGED_COMPLETION_MISMATCH, commit withdrawn).
- **308-2(a)** (:1923): exact-bound fixture makes the part length (= bound) ≥ the encoded Dc's and the rendered success outcome's length. **308-2(b)** (:1923): Dc-over case sets ByteBound = Dc length − 1 with every listed part ≤ that bound, so bound (3) decides; the "no lower than Dc's length" rule explicitly excludes this case.
- **N-b policy** (:1927; J10 :1923; residual :1952): (1) injected failures, always run — a `private[hadoop]` seam on the walk's three reads (attribute read, directory open, enumeration step), pass-through to java.nio in production, tests throw `AccessDeniedException` for named paths (the three existing trees plus attribute-read and enumeration failures, stream order permuted; works under root); (2) real mode-000 cases kept behind a precondition — if the test user can still open a mode-000 directory the case is CANCELED via ScalaTest `assume` (never passed), the reason names the uid, the gate report must state the cancelled count; permissions restored in every outcome.
- **N-d (wording/test method):** the "unwritable copy → COPY_NOT_WRITTEN" test (:1925) now places a regular file at `decision-input/part-00000` (or at `decision-input` if absent) at `betweenPasses` instead of using permissions (root-proof); no production change.
- **N-e (owner choice, in-run only):** the staged-SHA check precedes decoding in J10 and J11, so any change to committed bytes gives the single code STAGED_COMPLETION_MISMATCH; only the in-run `innerReason` is affected.
- W-3 PENDING (:1701, :1957); BD-3 returned (:1956); no J01-J09 change.

**Orchestrator ruling:** N-b (injected seam plus a precondition-checked, CANCELED-not-passed real case with the count reported) and N-e (staged-SHA before decode) are routine test/in-run choices — neither changes a reader result or an RR listing — accepted subject to code review.

**Assumptions:** staged Dc/RRC bytes decode and pass the codec (written by the core encoder), so after an equal SHA-256 the decode/runId/snapshot checks are expected never to fail; the job-completion bound override is separate from ByteBound's; ScalaTest CANCELED does not fail `sbt check` and is visible in its summary. **Risks:** under root the java.nio mapping of a real permission failure is not exercised (reported as CANCELED with count); the injected-failure seam must stay unreachable from any runner; J10 step (4) tested only as a function; open for the human: BD-1, BD-2, BD-3, W-3; (p) entry count unbounded.

NEXT (orchestrator): code-reviewer re-review (order `311`).
