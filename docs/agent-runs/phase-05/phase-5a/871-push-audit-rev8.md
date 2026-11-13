# Record 871: pre-push audit rev 8, answering review 870 (human order record 805 item 4)

An orchestrator tool under SD-14. It lives in `pool/` and is never staged. This record gives digests and counts only.

| Item | SHA-256 |
|---|---|
| `pool/push_audit.py` rev 8 | `210f79433bb88783e3f37c7d439d036466e571f64cc5665431cb6a48cc10ed5f` |
| `pool/push_audit_controls.py` rev 8 | `32cd8845cf8514e4c1023a9cdab220354cd947af115b44d60dfe242f2fd890e5` |
| `pool/push-audit-controls-13.out.json` | `d161c7ed50843762275f9ca2b7b950d2b80572d06ca01b542eb65e100b689899` |

## Changes from rev 7

- **R-1.** `NAME_TYPED` now accepts `=>` as well as `=` after a typed declaration. New control: `cred/typed-arrow.scala`.
- **R-2.** The backslash strip before the path test is removed. This is fail-closed: escaped-JSON false positives go to dispositions. New control: `cred/continuation.sh`.
- **W-1.** New control `cred/reading2.txt`. Only reading 2 flags this line: the orchestrator checked that reading 1 fails on its placeholder, reading 3 has no match, and reading 2 passes.
- **I-1.** Compressed streams are decompressed in chunks. The last 64 bytes are fed one at a time, so output produced before a failing trailer or check is kept, followed by the raw bytes. New control: `bin/bad-crc.gz`, a gzip with a zeroed CRC trailer, still yields its label row. Rev 7 scanned only the raw bytes for that blob.
- **Docstrings** corrected.

## Controls

The first rev 8 run, `audit-controls-12`, failed exactly on the new `bad-crc.gz` control. The cause was that a single `decompress` call lost its output when the CRC check raised. Chunked feeding of the trailer fixed it.

The rerun, `audit-controls-13`, gave the following results:

| Check | Result |
|---|---|
| Exit code | 0 |
| `allControlsHold` | true |
| Controls | 148 positives, 15 negatives |
| Clean history | CLEAR, exit 0 |
| Planted history | BLOCK_PUSH, exit 4, every path exact |
| Guard branches | exit 3, with the expected stop reasons |
| `__main__` wrapper | exit 3 |
| Protected values in the output | 0 (checked by the orchestrator) |

## Residual false negatives, for the human

These come from reviews 864 and 870, are not regressions, and are not fixed:

- Content inside zip, 7z, zstd, parquet and PDF streams; nested compression; later members of concatenated streams; anything beyond 64 MiB. NON_TEXT still blocks such a blob, so a blob disposition on it is the human's decision.
- UTF-16 or UTF-32 text without a byte-order mark.
- Credential values shorter than 12 characters, without a digit, or containing a placeholder word.
- Credential names with other suffixes (passphrase, credential, auth, bearer).
- Multi-line or block secrets, and a PEM body without its BEGIN line.
- Generic typed declarations such as `Option[String] = Some(…)`.
- Only HEAD is in scope.

The audit on the final HEAD follows (record 874).
