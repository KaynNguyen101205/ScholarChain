# Delivery record

This file was written after the ZIP was built, so it is not inside the ZIP and is not
listed in this directory's `SHA256SUMS`.

| Field | Value |
|---|---|
| Path | `/tmp/ScholarChain-phase2-final-review.zip` |
| SHA-256 | `40e5638b0006f10cecce8a5d6adeaea6b74b74f07f6f780f93589033ed79ae48` |
| Size | 1694082 bytes |
| Files | 984 repository files, plus `STATE.txt` and `ZIP-MANIFEST.sha256` |
| Placeholders | 25 |
| HEAD | `28e1c1976b260637ca7a85d4a3af5c2b19e07e69` |

Selection: tracked and untracked non-ignored files in the ordered areas. 47 files were
left out as out of scope: Phase 0 and Phase 1 evidence. `STATE.txt` lists them.

Excluded: targets, `.variants`, caches, assembled jars, the test marker, credentials,
and user-local tools. The scan found none in the ZIP, and a content scan for AWS key
IDs, private key blocks, and GitHub and Anthropic tokens found no match. That scan is
a pattern check, not a guarantee.

Two non-source binaries are evidence files covered by checksums: the 554-byte fixture
`repair-02/ok-c-provenance/ok-c.jar`, and the probe's `Probe.class` under
`repair-01/process/scratchpad-artifacts/`. A first build left `Probe.class` out by an
over-broad rule, which would have failed `repair-01/SHA256SUMS`. That first ZIP
(`3b50f518...`) was replaced.

Verified from a fresh extraction: all four Phase 2 `SHA256SUMS` files, the Repair 02
implementation checksums, and `ZIP-MANIFEST.sha256` each exit 0.

The ZIP is outside the repository, in `/tmp`, so it may not survive a reboot.
