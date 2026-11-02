# Current carried limitations (supersedes section 4 of `../08-scoped-decisions-and-limitations.md`; sections 1-3 of that file stand, except where `02-correction-supplement.md` section 1 corrects them)

Nothing here is a human acceptance or a Phase 3 completion claim.

- **Readiness.** The manifest is structurally valid; route readiness is BLOCKED for all four sources and SP-ACQUISITION-WORK-ORDER is OPEN. BLOCKED gates future transfers; it does not invalidate the completed DBLP acquisition.
- **Acquired artifacts.** DBLP: the pinned compressed object `dblp-2026-10-03.xml.gz` (1,107,081,001 bytes, local SHA-256 `20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969`, published MD5 matched by the orchestrator's `md5sum`), its MD5 sidecar, the DTD and the DTD sidecar, held in the ignored cache and registered by hash and size. OpenAlex, Crossref and ORCID: no bulk artifact; only the minimized API samples and one ORCID CSV row. S3 raw prefixes: not set (no AWS use). Nothing was decompressed; full gzip integrity (a complete read) and full-corpus counts are unmeasured.
- **Samples.** Bounded, shape-and-variation examples, not statistically representative: DBLP 10 records (derived from a source-order prefix; 100-record bundle, UNDERFILLED run), OpenAlex 5, Crossref 1 of 5 DOIs (HTTP 429), ORCID 1 CSV row. Coverage and the two unresolved narrow gaps (G1 raw-fidelity and non-`inproceedings` DBLP shapes; G2 ORCID record payload shape): `01-sample-coverage-assessment.md`. They are not waived.
- **Unmeasured.** Linkage yield, identity quality, corpus-wide statistics, Hadoop/Spark/EMR parser compatibility.
- **Access.** One ORCID CSV lookup, consumed; no wider ORCID access, no Crossref retry, no bulk acquisition authorized; DEC-3 PENDING.
- **Cache dependence.** Full API bodies and batch records are in `datasets/cache/**` (ignored). The repository holds their pinned hashes and orchestrator evidence copies, so a fresh clone cannot re-verify bodies or the gzip.
- **Documentation.** The ORCID reference gap is closed by the `orcid.md` correction (`02-` section 3). The OpenAlex sidecars' 13-string list stays as hash-pinned history; the inventory is the current record.
- **Carried findings.** Unchanged: `../07-carried-findings.md` (not reopened).
- **Hook note (second mention is a pointer only).** The mtime-only Stop-hook block remains accepted; no action taken.
