# Intended deployment compatibility target

**Target: `emr-7.14.0`.** Recorded by human order in Phase 2B Repair 01.

This is an intended compatibility target only. It is not a tested runtime, and it
is not a deployment authorization. No AWS account was accessed. Nothing in Phase 2
ran on EMR.

## Published component labels versus ledger pins

Source: https://docs.aws.amazon.com/emr/latest/ReleaseGuide/emr-7140-release.html,
HTTP 200, fetched 2026-11-01T04:28:05Z by `dependency-updater`. Raw copy:
`reports/dependencies/repair-01-raw/`.

| Component | Published for emr-7.14.0 | Ledger pin |
|---|---|---|
| Spark | 3.5.8-amzn-0 | 3.5.8 |
| Hadoop | 3.4.2-amzn-2 | 3.4.2 |
| Scala | 2.12.18 | 2.12.18 |
| Java | Corretto 17 default for Spark and Hadoop, no patch level stated | 17 |

These are published labels. AWS builds may differ from upstream artifacts of the
same base version, and local evidence used upstream artifacts only.

## Known gap

`sparkAnalytics` compiles and tests against Spark's own upstream Hadoop client
3.3.4, while the target publishes Hadoop 3.4.2-amzn-2. The `hadoop` module uses
3.4.2. This is an open human and `build-engineer` decision, recorded as proposal 5
in `reports/dependencies/phase-2b-repair-01-review.md`.
