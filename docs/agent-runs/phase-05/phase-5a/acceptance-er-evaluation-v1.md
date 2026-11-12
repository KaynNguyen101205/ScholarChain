# Human acceptance record: `er-evaluation-v1`

This is the fixed acceptance-record path cited by the accepted Status row. The orchestrator assembled it from human order 728 (record 728, stored verbatim). It is human-owned evidence.

## Accepted bytes

- **Policy:** `modules/entity-resolution/policy/er-evaluation-v1.md`.
- **Accepted SHA-256:** **`514c0e019028ec9aaa01edb2f83ac962ef8059a28cc1e86df989b4759d9038f4`**.
- **Exact bytes:** the final DRAFT R7 `eb29e689b9a6eac9a6b2c0ae9cbaf7f6b49fc7176a0771e67f51b641c9fd8ab4` (committed in `b72fb18c…`), with only line 7 (the Status row) replaced by `acceptance-templates/er-evaluation-v1.status-accepted.txt` (6da07a13…).
- **Package:** record 672, which supersedes 665. The template fix is record 671, and template review 669 is the precedent.
- **Applied by:** entity-resolution-engineer (order 729), after MS.
- **Orchestrator verification on 2026-11-12:**
  - `sha256sum` gives 514c0e01…f4;
  - `git diff HEAD` changes line 7 only;
  - the line count stays 462.

## Human decisions (record 728)

- **Acceptance:** EV was accepted third, at the exact SHA-256 of record 726 §3.
- **Symlink rule:** keep the accepted EV symlink rule. A return file reached through a symbolic link is compared after resolution (EV §5; record 641).
- **Issued-manifest schema:** `phase5a-blind-package-manifest-v1` is confirmed, which closes record 677 I1.
- **Labels:** all 200 evaluation pairs are reviewed (24 in 4e, 176 in b2). The labels stay private until the human authorizes evaluation against a specific freeze SHA-256.

## Consequences

- **Evaluate mode:** it now requires this file recorded ACCEPTED in the freeze manifest, with this acceptance record (order 643 item 15).
- **First held-out report:** it carries `heldOutResultFreezeSha256: null` and `labelsSeenDuringTuning: false`. No report has been published on these 200 pairs.
