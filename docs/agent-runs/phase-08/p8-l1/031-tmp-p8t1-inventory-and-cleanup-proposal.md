# Record 031: `/tmp/p8t1-*` inventory and proposed bounded cleanup (NOT executed)

Author: orchestrator, 2026-11-13. Inventory taken read-only. Nothing was deleted, moved or
modified. Cleanup needs explicit human approval.

## Inventory (observed)

| Check | Observed |
|---|---|
| Top-level entries matching `/tmp/p8t1-*` | 768, all directories (`find -maxdepth 1 -printf %y`) |
| Owner:group | 768 x `namkhanh:namkhanh` |
| Symlinks inside | 0 |
| Entries that are neither regular files nor directories | 0 |
| Filesystem boundaries | none crossed (`-xdev` directory count 12,975 = unrestricted count 12,975) |
| Regular files | 13,203 (json 9,801; txt 1,863; jsonl 860; lock 679) |
| Size | 105,844 KiB (`du -sc`, about 103 MiB) |
| Top-level mtime range | 2026-11-13 02:27 to 06:37 CST |
| Created after the P8-T2 hygiene fix (07:00 onwards) | 0 |
| Name prefixes (top) | `p8t1-direct-` 112, `p8t1-bounds-` 48, then `p8t1-zero-euclid-`, `p8t1-too-many-`, `p8t1-tmp-left-`, `p8t1-text-bytes-`, `p8t1-tamper-before-`, `p8t1-tamper-` (8 each), others |
| JSON files lacking the P8 local label (first 400 checked) | 0 |
| Sample text content | e.g. `Synthetic adversarial doc number 1 for test P8-T1.` |
| Secret-shaped content (`AKIA...`, private-key headers, `aws_secret_access_key`) | 0 files |
| Active use | No process has a cwd or open fd under `/tmp/p8t1-` (scan of `/proc/*/cwd` and `/proc/*/fd`); `lsof +D /tmp` lists 0 such paths |

Origin: test-engineer P8-T1 suites (`Emb.tempDir`, removed in P8-T2), run by P8-T1, P8-S2 and
P8-R2 `rag/test`/`check` invocations. P8-T2 moved temp state under
`modules/rag/target/p8-embedding-test-tmp/` with cleanup; its gate observed 768 before and after.

## Proposed bounded cleanup procedure (for a human to run, or to authorize an agent to run)

Preconditions, each checked immediately before deletion; abort on any failure:

1. No sbt/java process is running tests from `/home/namkhanh/ScholarChain-phase08-embedding`
   (`pgrep -af 'sbt|java'` and check each `/proc/<pid>/cwd`).
2. Re-run the inventory: count is still 768 (or the human accepts the new count), every entry is a
   directory owned by `namkhanh`, 0 symlinks, 0 special files, nothing newer than 2026-11-13 07:00,
   nothing open (`lsof +D /tmp 2>/dev/null | grep -c /tmp/p8t1-` = 0).
3. Write the exact list first and keep it as evidence:
   `find /tmp -maxdepth 1 -mindepth 1 -type d -name 'p8t1-*' -user namkhanh ! -newermt '2026-11-13 07:00' -print | LC_ALL=C sort > <EVIDENCE_DIR>/p8t1-delete-list.txt`

Deletion (bounded to the listed directories, same filesystem, no symlink following):

```bash
while IFS= read -r d; do
  case "$d" in /tmp/p8t1-*) ;; *) echo "refusing $d"; exit 1 ;; esac
  [ -d "$d" ] && [ ! -L "$d" ] || { echo "skip $d"; continue; }
  find "$d" -xdev -depth \( -type f -o -type d \) -delete
done < <EVIDENCE_DIR>/p8t1-delete-list.txt
```

Post-check: `find /tmp -maxdepth 1 -name 'p8t1-*' | wc -l` = 0 (or only entries not on the list),
and record the count and the list's SHA-256 under `docs/agent-runs/phase-08/`.

Note: the repository guard text-matches some deletion commands; this procedure is for the human's
shell or a separately authorized operation, and it is not part of the P8-L1 commit.
