# G1 investigation: minimum acquisition scope (proposal only)

Nothing was read from `datasets/cache/**` and nothing was fetched. Every fact below comes from tracked files.

## Starting point

- **G1** (`phase-03/human-gate.md:55`) blocks claims of support for raw DBLP shapes that are not yet represented.
- The tracked real sample has 10 `inproceedings` records that were re-serialized: entities expanded, markup removed. It is not raw bytes.
- The full pinned dump was already acquired in Phase 3E: release `10.4230/dblp.xml.2026-10-03`, 1,107,094,224 body bytes, run `dblp-run-f3c69bf9d717179dd8ab1cbe0b1b634f`. Its order is `CONSUMED` (`datasets/acquisition-orders/dblp-2026-10-03.yaml`).
- **The minimum scope therefore needs no network transfer.** It needs a human order (Phase 4A decision D5) authorizing a bounded **read of the existing cache** by `dataset-engineer`.

## Proposed scope

| Item | Proposal |
|---|---|
| Source | The cached compressed dump and the cached DTD `dblp-2023-06-28.dtd`, both verified against their manifest SHA-256 before use. No decompressed copy is written |
| Owner | `dataset-engineer`, `datasets/scripts/**` and `datasets/**`, under a new sampling policy `dblp-raw-shape-sample-v1` |
| Read bounds | At most 64 MiB compressed and 512 MiB decompressed scanned (the v2 policy's caps). Wall clock 300 s. Address space 512 MiB. Streaming only |
| Selection | Stratified by record type: `article`, `inproceedings`, `proceedings`, `book`, `incollection`, `phdthesis`, `mastersthesis` and `www`, up to 5 each. Plus targeted shapes when they occur in the scanned prefix: character entities, title markup (`<i>`, `<sub>`, `<sup>`, `<tt>`), a multiline title, a homonym suffix, an author `orcid` attribute, `ee` with several values or a `type` attribute, `crossref`, `journal`, `rel` and `cdate` |
| Retained fields | **Raw record bytes verbatim**, with no entity expansion and no re-serialization. Also the byte offset in the decompressed stream, the record type, the key, and the SHA-256 of the record bytes |
| Storage | A derived bundle under `datasets/cache/derived/` (ignored, untracked), plus a tracked subset of at most 40 records and at most 128 KiB with a meta sidecar |
| Evidence | The order and the policy with their SHA-256, the dump and DTD SHA-256, counts per type within the scanned prefix only, every requested shape marked found or not found, and the scan's exit status |
| Labels | "Bounded source-order prefix sample, NOT representative". A shape absent from the prefix is *not established absent* |
| Review | `code-reviewer` APPROVE before the run, then manifest review |

## What it would and would not settle

- **Would allow:** parser work and tests against real raw bytes of the shapes found, starting with the types beyond `inproceedings` that 4B2 rejects today (R1).
- **Would not settle:** full-corpus behavior, rarer shapes outside the prefix, or EMR. G1 closes only for the shapes actually evidenced, and only after the parser handles them and a human accepts it.
- The full dump is gzip. A full decompression check (`gzip -t`) remains a separate EMR prerequisite (Phase 4A §9).
