# Record 552: package role decision for `blind-package-b2-01` (human order 551)

Recorded by the orchestrator against the package hash. Membership is unchanged; nothing in the ZIP or in `pool/` was modified, rebuilt or reissued.

- Package: `blind-package-b2-01`, ZIP sha256 **9c632e4dbdba1a53d5e54db19162abb82ec4ed7e99937f91d01d818f2bf6e96c** (69,762 bytes), membership digest 6f5902db8b952bc7a248988a7dc00b1c2c1eff0b6dd0d377e49d411008430c93, key-line digest 0a29a47b7393ea0999deb6ba0262d03666053612e2cec312ff794703497cfd00, 176 pairs (WORK 44, MENTION 132). Builder 1a478062…, record 550.
- Earlier held-out set: 24 pairs, membership sha256 3f1e11fa… (base run `run-4e000000000000000000000000000d0a`).
- Accepted by the human: record 535 A3 record-level held-out exclusion (removed 317 pairs) and the 44 WORK / 132 MENTION selection.
- **Role: EVALUATION RESERVE.** The 176 pairs of this package, together with the earlier 24, are reserved for evaluation. Their labels must not be used for calibration, threshold tuning, prompt examples or development fixtures. This replaces the record 535 default (development/calibration for the 176, held-out test for the 24).
- Consequence for later work orders: any calibration, threshold, prompt or fixture work must draw from pairs outside these 200 and must show disjointness from both membership digests above (and, since A3 was record-level, should state whether it also excludes record overlap with them). Calibration supply is therefore currently zero labeled real pairs.
- Labels and membership stay outside Git: the ZIP and any return file in the private gold directory; `pool/` membership lists excluded from commits.
