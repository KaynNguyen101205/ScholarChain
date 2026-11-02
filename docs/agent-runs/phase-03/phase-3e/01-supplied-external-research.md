# Supplied external research (attributed to ChatGPT)

Source: supplied by the human in the Phase 3E work order (`00-work-order.txt`, section 3) as an
advisory-session result. **ChatGPT** is reported to have read the pages below. Neither Claude nor any
repository agent read them, and the human did not state that they read them personally. This file
holds no curl output, raw transcript, page capture or timestamp, and none was invented.

Pages reported as read:
- https://dblp.org/db/about/copyright.html
- https://dblp.org/db/about/privacy.html
- https://drops.dagstuhl.de/entities/artifact/10.4230/dblp.xml.2026-10-03
- https://drops.dagstuhl.de/entities/artifact/10.4230/dblp.xml.dtd.2023-06-28

Reported content (as supplied, unverified by Claude):
- DBLP releases its bibliographic metadata, including XML exports, under CC0.
- The privacy page describes public person-related bibliographic metadata and its availability
  through full downloads. Its English policy is an abridged, legally non-binding summary.
- The October release page publishes gzip MD5 `cbd329100ea1bbb2873fa2f6d414ea00` and identifies the
  June 2023 DTD as its schema.
- The versioned DTD page publishes MD5 `96e4283e71886dec2173718957293648`.

Distinct from earlier evidence: the historical Phase 3A Anubis failures (the pages were gated and
unread) are unchanged. These are later successful reads by a different party, not a revision of 3A.

Not supplied: an independently verified numeric DROPS rate limit. No limit is invented here and no
dblp.org crawling limit is applied to DROPS. Execution is sequential, with no retries, and stops on
HTTP 429.

Decisions delegated by the human through the work order (section 2), recorded as such, not as a human
acceptance of Phase 3D or Phase 3:
- Pinned release DOI 10.4230/dblp.xml.2026-10-03; local destination datasets/cache/dblp/2026-10-03/.
- One compressed dump, its MD5 sidecar, the versioned DTD and its sidecar; no decompressed XML.
- Public scholarly metadata, including author names, may be retained locally for this course project
  through assessment; cleanup is a later explicit decision; no upload of the raw cache to Git, AWS or an
  LLM service.
- Selection is the complete pinned compressed release; sampling is a later stage; no refresh or
  incremental acquisition.
