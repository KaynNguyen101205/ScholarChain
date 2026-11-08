# 4K review 04 and addendum 4 (orchestrator; supersedes the cited parts of `01`, `05` and `06`)

## Review 04: code-reviewer, REQUEST_CHANGES (0 HIGH, 1 MEDIUM, 3 LOW; no HUMAN-STOP)

**Confirmed:**
- The C-1 to C-3 changes fix the round-3 findings.
- The anchor-only replay is exact for CONFLICT, normalized-variant de-duplication, `OTHER_ORCID_ID` and the joins.
- The synthetic DOI passes the core DOI shape check (`TextNormalization.scala:201-206`).
- The sentinel's check digit is 1.
- The consolidated DEC-3 text, C-2 and C-3 are consistent.

| # | Severity | Finding | Fixed in |
|---|---|---|---|
| 1 | MEDIUM | `01:120` keys the de-duplication on a put-code hash, but C-1 turns put-codes into ordinals. The tracked claims would then not reproduce from the projection | D-1 |
| 2 | LOW | Under K-3c (b), an HMAC token cannot pass J02's iD regex and checksum, so "J02 replayable" is overstated | D-2 |
| 3 | LOW | C-1 misses the work-summary `path` attribute, which embeds the put-code, and the `uri`, `path` and `host` parts of a source iD. The malformed-DOI reason is not kept | D-3 |
| 4 | LOW | Whether the claim keeps `lastModified` is ambiguous | D-4 |

## D-1 (finding 1): the claim key, and how real and projected runs are reconciled

- **Key.** The `orcid-work-claim-v1` work-summary key is **(holder key, put-code ordinal within the record)**, where the ordinal is the C-1 integer. It replaces "a hash used for de-duplication" (`01:120`) and "keyed by the iD and the work summary" (`01:104`). No put-code value or hash is stored.
- **The tracked claims are defined as J02's output on the tracked projection.** They reproduce byte for byte from the tracked fixture.
- **Private equivalence check.** Before the private bodies are deleted, dataset-engineer and hadoop-engineer run J02 on the real bodies **and** on the projection. They compare every claim field that redaction cannot change:
  - the anchor DOI;
  - `doi` null or CONFLICT status;
  - the `self` relationship outcome;
  - `externalIdTypes`;
  - `sourceKind` and `assertionOriginKind`;
  - `visibility`;
  - `year`;
  - claim counts per record.

  **Git holds only** the check's result (equal or not, with field-level counts) and a SHA-256 digest of its comparison table. A difference blocks the slice.

## D-2 (finding 2): replay under K-3c (b)

Under (b), the projection's holder iD and every iD echo, including the `path` and `uri` parts, are replaced by a **per-record synthetic holder iD**:
- The 15-digit body is the zero-padded value `k + 1`, where `k` is the record ordinal. That gives at least 2, so it never equals the sentinel's body 0.
- The mod 11-2 check digit is computed for it.
- Generation refuses on any collision with a cohort, tracked-sample or sentinel iD.

J02's regex, checksum and echo checks then replay exactly. HMAC tokens appear only in the tracked claims and the join outputs. Without the key, the join tests are reported as **skipped** (C-3).

## D-3 (finding 3): additions to the C-1 table

| Field | Rule |
|---|---|
| work-summary `path` attribute (`/{orcid}/work/{put-code}`) | rewritten as `/{holder}/work/{n}`. `{holder}` is the raw iD under (a), or the D-2 synthetic iD under (b). `{n}` is the C-1 put-code ordinal |
| another person's `source-orcid` or `assertion-origin-orcid` | **all three parts** are replaced: `uri` becomes `https://orcid.org/0000-0000-0000-0001`, `path` becomes `0000-0000-0000-0001`, and `host` becomes `orcid.org` |
| holder iD echoes (`path` and `uri` anywhere) | the raw iD under (a), or the D-2 synthetic iD under (b) |
| a malformed DOI token | keeps the **malformed class only**, not the specific reject reason. No reason-level counter for redacted values is tracked. Reason-level counts for redacted values come only from the private run, as counts |

## D-4 (finding 4): `lastModified`

**The claim does not keep `lastModified`.** `04` A-4 item 4 stands for the claim, and `01:114` is withdrawn. `05` B-5 governs only the projection's timestamps, which keep their integer type truncated to UTC midnight.

The consolidated DEC-3 text in `06` is unchanged by this addendum.
