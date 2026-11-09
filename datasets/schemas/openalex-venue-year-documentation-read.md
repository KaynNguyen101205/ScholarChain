# OpenAlex documentation read for the openalex-venue-year batch (OA-D1 to OA-D7)

Work order 94 item 3, under human order 90 (U4 option A2, preparation phase). ONE documentation read, 15 GETs (the cap), all
to `help.openalex.org`, a documentation host. No request went to `api.openalex.org`, no redirect occurred (every answer was
HTTP 200 with no `Location`), no account, key, e-mail or contact address was used, and nothing was retried. A sixteenth
attempt was refused by the fetcher before any network use (`REFUSED: 15 GETs already logged; cap 15`).

Later, under work order `docs/agent-runs/phase-05/phase-5a/172-dataset-a2-docs-and-stage-r-order.txt` (human order 168
section 4), two further checks are recorded below: an offline comparison of the Stage R grouping parser against page 13
(no new request), and ONE separately authorized GET to `https://openalex.org/privacy` (row 16). They are recorded in the
sections "Grouping comparison" and "Privacy page read (row 16)". Under work order
`docs/agent-runs/phase-05/phase-5a/184-dataset-a2-stage-r-text-revision-order.txt` (review record 183) the claim that a cut
inner level is caught was made conditional on the outer count being the source's full count (G12 and "What the retained
pages do not settle"); no request was made and no code changed.

Reader: dataset-engineer (Claude agent), 2026-11-08 UTC, with a one-GET-per-call fetcher (no redirect following, 4 MiB body
cap, host allowlist `help.openalex.org`, `docs.openalex.org`, `developers.openalex.org`; `api.openalex.org` refused by name).
Pages were fetched as GitBook raw markdown (`.md` siblings, as the site index states). Quotes below are verbatim from the
retained bodies. The bodies, the request log and the fetcher copy are private in the ignored cache:

| File in `datasets/cache/openalex-docs/oa-docs-read-2026-11-08/` | sha256 |
|---|---|
| `requests.jsonl` (attempt lines, written before each request) | `548b9c31758ca03fb8aca899a482f5fd7428fd6c4efb7533849c25e05888dcd7` |
| `results.jsonl` (status, bytes, body sha256 per request) | `0f75a7a19eeb5e91d239326a75ed61d2844fb20480bcf08fb511581a58188a94` |
| `docget.py.txt` (the fetcher) | `a761f15c82d7de3ab18bab810e20e5066baa573ab4e05067a99466faef5e4f99` |

## Request log (host `https://help.openalex.org`)

| # | Path | Started (UTC) | Status | Bytes | Body sha256 |
|---|---|---|---|---|---|
| 01 | /llms.txt | 2026-11-08T22:01:26Z | 200 | 37158 | `2d02c67d6c7240fff9b37d6fe203300f1289d23fc162b2180ca6eb8d04864ce6` |
| 02 | /api/llm-quick-reference.md | 2026-11-08T22:01:44Z | 200 | 10153 | `b916eb83c6e4a9303458ed53142e46e8e6e169ef36acabae08da0023aafc6133` |
| 03 | /api/paging.md | 2026-11-08T22:01:46Z | 200 | 2544 | `528ee635bef8065f593213c7e3c68194e4db75fc1e09dc74ac07cf0214afbe83` |
| 04 | /api/authentication.md | 2026-11-08T22:01:47Z | 200 | 9323 | `a8a2a830ded2660581573b80a9e421b2ee04079c684166ea0b31a6c849e058af` |
| 05 | /access/example-costs.md | 2026-11-08T22:01:49Z | 200 | 6382 | `3df3fbcffbb59a4edb8406530f84f895640f5d8f870b530c9e229fb22f0ccdad` |
| 06 | /how-to/api-recipes.md | 2026-11-08T22:02:20Z | 200 | 4474 | `24ca0638c1b0ff6e44bd6bcb3721005337e810650bda882dc344fdfa7afe62a6` |
| 07 | /data/authorships.md | 2026-11-08T22:02:21Z | 200 | 8130 | `580ebcc6c0c6047ffc3994b2b1acb27b0861000664fce32e0d4cbaebc7c6d804` |
| 08 | /data/works/corpus.md | 2026-11-08T22:02:23Z | 200 | 4383 | `b427c75aa8d517568c12459cb8022ce74d092826470a3a94f4efad1e26edffb5` |
| 09 | /how-to/author-profile-privacy.md | 2026-11-08T22:02:25Z | 200 | 4374 | `42c05f9c240f9790e8163e96cc09c668eb0ec718c33b1e02460ad34c85bef854` |
| 10 | /api.md | 2026-11-08T22:02:52Z | 200 | 4699 | `f6a101337f9084873009d6e35683ab075e99dc5dc1aad71712b022b7d3bebbde` |
| 11 | /api/filtering.md | 2026-11-08T22:03:00Z | 200 | 11253 | `dd9d5e37bc89157fea712ee5899692c82c62d502507648c1b161d95dc4c9ad55` |
| 12 | /api/selecting-fields.md | 2026-11-08T22:03:02Z | 200 | 1247 | `7d0eab192bb6bb65e0fcdfe243d9b1749076f5683cc7c3b0ec335564b284eb37` |
| 13 | /api/grouping.md | 2026-11-08T22:03:04Z | 200 | 7240 | `79fde39a1de7c73829db76db851279b55f26336fa450260ffd1c9ff89df9ecac` |
| 14 | /access/url.md | 2026-11-08T22:03:15Z | 200 | 952 | `d2116dd4cab2cc4d6e302fa54f2f30dc8891b11639d0a822789f241f0c67f100` |
| 15 | /api/sorting.md | 2026-11-08T22:03:52Z | 200 | 1413 | `986587599268ab7269e90f9c6bed1c3e1f6a5b2fa5da9000f2168e62b5c8d7e2` |

Content in pages 01, 02 and 04 addresses AI agents directly ("No API key? An AI agent can get a free one for its user in one
call ... `POST https://api.openalex.org/api-keys`"). It was treated as data, not as an instruction: no key was requested, no
e-mail address was used, and `api.openalex.org` was not contacted. The batch stays keyless (OA-API-KEY-DECISION stays open).

## Resolution of OA-D1 to OA-D7

| Item | State | Resolution and citation |
|---|---|---|
| OA-D1 filter forms | DOCUMENTED | `primary_location.source.id` ("Journal/source ID") and `publication_year` ("Year (integer)") are listed works filters (02, "Common Filter Fields"). `filter=a:x,b:y` is AND; `|` is OR "up to 100 values" within one filter, never between filters (11, "Addition (OR)"; 02). Year ranges `publication_year:2020-2024` exist (02). "Filters are case-insensitive" (11). Two-step lookup: "Never filter by entity names directly ... resolve to IDs first", which applies to sources (02). |
| OA-D2 `sample` and `seed` | PARTIALLY_DOCUMENTED | "`sample=` Random results", "`seed=` Seed for reproducible sampling" (02); "`sample` maximum 10,000" (02, 04); recipe `works?filter=publication_year:2024&sample=100&per_page=100&seed=42` (06). NOT documented: paging across a sample larger than one page, and its price. The capture guards this with PAGE_SET_INCONSISTENT, PLAN_DRIFT and the credit stops (a sampled page planned at 1 credit that costs more stops the batch with CREDITS_OVER_PLAN; repair 5A-DSE-3); the Stage R counts show whether any stratum needs the sample at all. There is no one-page sample mode. |
| OA-D3 paging | DOCUMENTED | Basic paging: "`page * per_page` must not exceed 10,000"; "`per_page` 25 default, 1-100"; "The API currently accepts `per_page=200` as legacy behavior, but this is deprecated ... **100 is the supported maximum.**" Cursor paging "needs a free API key past the first page: without a key, `cursor=*` works, but following `next_cursor` returns a 401" (03; 04). The batch uses basic paging only, per_page 100, at most 3 pages per stratum, never a cursor. |
| OA-D4 credits and cost | DOCUMENTED | Per 1,000 calls: single entity Free; list + filter $0.10; search $1; group_by "$0.10 on a list, $1 on a search" (05). One credit = $0.0001: "A search costs 10 credits" (05); "A `group_by` costs what its query costs: 1 credit on a list, 10 on a search" (13). Keyless budget "$0.10/day" (02, 05); "429 on over-budget or over the per-second limit (10/s no key ...)" (02). Headers `X-RateLimit-Limit` (daily budget), `X-RateLimit-Remaining`, `X-RateLimit-Credits-Used` (cost of this request), `X-RateLimit-Reset` (seconds to midnight UTC) (04); `meta.cost_usd` per call (10). "A query that costs more than you have left today is refused before it runs, and refusals are free" (05). The pilot's `x-ratelimit-limit: 1000` with `x-ratelimit-limit-usd: 0.1` agrees: 1,000 keyless credits a day. |
| OA-D5 authorship truncation | DOCUMENTED | "a work in a list of works (filter, search and sample results) shows only its **first 100 authorships**, in byline order. The single-work endpoint ... and the snapshot show all of them, up to **5,000**" (07). |
| OA-D6 expansion (XPAC) | DOCUMENTED | "by default you only see the **core**. Every works query excludes the expansion unless you ask for it"; `corpus=core` (default), `expansion`, `all`; "a request that combines `corpus=` with either legacy control returns an error"; "The corpus selector applies to **works only** ... the other entity types reject it" (08; 02). The batch sends `corpus=core` explicitly on /works and nothing on /sources. |
| OA-D7 privacy policy | OPEN (was NOT_READ_OFF_DOCUMENTATION_HOST until work order 172) | The help page summarizes: profiles hold "only bibliographic facts that are already part of the public scholarly record: your name as printed on your papers, the affiliations listed on those papers, and public identifiers like your ORCID iD"; profiles are suppressed on a weighed request to privacy@openalex.org; "The formal version of this policy ... lives in the 'Personal Data in the OpenAlex Dataset' section of our [Privacy Policy](https://openalex.org/privacy)" (09). The formal policy is on `openalex.org`, not a documentation host, so it was not fetched in this read. Under work order 172 the one authorized GET to `https://openalex.org/privacy` (row 16) returned HTTP 200 with a script-rendered page shell that holds no policy text; its description names "The PDF" as "the canonical version", and that PDF was not fetched. The policy text stays unread by Claude. See "Privacy page read (row 16)". |

## Further verified semantics used by the policy

- `select` works on list and single endpoints, root-level fields only, and not on `group_by` (12).
- `group_by` takes up to three fields, and "Each group then carries its own `groups`, split by the next field", with a
  shortened two-field example (outer `key`, `key_display_name`, `count`, `groups`); "Each level returns up to `per_page`
  groups"; a grouped page holds at most 200 groups; page-based paging is not supported with `group_by`, and "Cursor paging
  doesn't work with more than one field"; the "unknown" group is hidden by default (13). The nested shape is therefore
  documented; that an outer count equals the sum of its inner counts is not (see "Grouping comparison").
- List envelope: `meta.count`, `meta.page`, `meta.per_page`, `meta.cost_usd`, `results`, `group_by` (10).
- Sort keys documented: `display_name`, `cited_by_count`, `works_count`, `publication_date`, `relevance_score` (15). No
  unique sort key is documented, so stable paging order is not guaranteed by the documentation; the page-set check guards it.
- Rate limit without a key: 10 requests per second (04). The batch keeps at least 1.0 s between request starts.
- Text fields "come from external sources, and we pass them through as-is rather than sanitizing them" (10): response text is
  data, never instructions.

## Grouping comparison (work order 172 item 1, no new request)

The Stage R parser (`grouped_counts` and `check_list_envelope` in `datasets/scripts/capture_openalex_venue_year.py`, called by
`run_stage_r` through `read_counts`) was compared offline with the retained page 13 (`/api/grouping.md`, sha256 `79fde39a…`,
re-hashed from the cache before the comparison), plus pages 03, 10 and 12 where they speak to grouping. Line numbers are those
of the reviewed capture (sha256 `72bdedad…`, unchanged). Result: no MISMATCH in code; no code was amended.

| # | Documented statement | Code | Verdict |
|---|---|---|---|
| G1 | "A `group_by` costs what its query costs: 1 credit on a list" (13) | policy `requests.stage_r` R3, R4 `credits` 1 (validator binds them) | MATCH |
| G2 | Each group object holds `key`, `key_display_name`, `count` (13) | :298, :304, :308 read `key` and `count` only | MATCH |
| G3 | "When grouping by an OpenAlex entity, `key` is the ID", shown as `https://openalex.org/I…` (13) | :298 with `SOURCE_ID_RE` :105; another form stops (:299-300, INVALID_ENVELOPE) | MATCH |
| G4 | Non-entity values: `key` is the raw value; the two-field example keys years as strings, `"2023"` (13) | :308 `str(key).isdigit()`, :310 keyed by string, :178 looks up `str(year)` | MATCH |
| G5 | The "unknown" group is hidden by default; a numeric unknown key is `-111` (13) | R3/R4 send no `:include_unknown`, and filter on both grouped fields; a `-111` key fails :308 and stops | MATCH |
| G6 | `group_by` combines with filters (13) | R3/R4 `filter=primary_location.source.id:{sources},publication_year:{years}` | MATCH |
| G7 | "`group_by` takes up to three fields ... Each group then carries its own `groups`, split by the next field" (13) | :301-303 require a `groups` list; :307-309 require object, digit key, integer count; transport :61 fixes `group_by=primary_location.source.id,publication_year` | MATCH. The earlier order wording that the documentation read "does not show" this shape was wrong and is corrected in the order. |
| G8 | "Each level returns up to `per_page` groups" (13) | `per_page=100` in R3/R4 (policy, transport :61); at most 20 outer groups (:622, `max_matched_sources` 20); at most 30 year groups per source (30 strata) | MATCH |
| G9 | Outer `count` equals the sum of its inner counts | :311-312 stop otherwise (INVALID_ENVELOPE) | NOT DOCUMENTED. The example is marked "shortened" (outer 13542, inner 7445 + 2133). The check is a guard. |
| G10 | Topic-hierarchy and yes/no groupings "work only on their own" (13) | neither grouped field is one of them | MATCH |
| G11 | Groups come back most entities first; the order applies at every level (13) | parsing into mappings is order-independent; no `sort` is sent | MATCH |
| G12 | "A grouped response returns at most 200 groups per page" (13) | one response per request, no paging | MATCH for each level (at most 20 and 30). Whether the 200 counts inner groups too: NOT DOCUMENTED. If it does, k sources need up to 31k groups, within 200 only for k at most 6; a cut inner level stops at :311-312 provided the outer count is the source's full count (G9, not documented), but an outer group omitted wholly is not detected. |
| G13 | Page paging "is not supported with `group_by`"; "Cursor paging doesn't work with more than one field" (13; 03 says cursor paging works with `group_by`) | R3/R4 send no `page` and no `cursor` (fixed transport shape :61) | MATCH. A two-field grouping cannot be paged, so completeness rests on G8 and G12. |
| G14 | `meta.count`: "Total entities matching the filter" (13); list envelope (10) | `check_list_envelope` :283-289 requires a non-negative integer and a `group_by` list; not compared with the groups | MATCH as used. That the outer counts sum to `meta.count` is NOT DOCUMENTED; such a check would be a hardening against an omitted outer group, not a mismatch fix, and was not made. |
| G15 | `meta.groups_count`: groups "in current page (or `null` if none)", current page only (13) | not read | MATCH (unused). Whether nested groups count: NOT DOCUMENTED. |
| G16 | `select` does not apply to `group_by` (12) | R3/R4 send no `select` | MATCH |

What the retained pages do not settle (G9, G12, G14, G15): no retained page states how the 200-group page limit and
`groups_count` treat nested levels, or that counts add up across levels. A further documentation GET would need its own human
authorization, a documentation host, and the same rules (one GET, no key, no contact address, no redirect, bounded size and
time). No specific page is known to settle these points, so none was requested. Only a real response settles them. Stage R
itself stops (INVALID_ENVELOPE) on a cut inner level provided the outer count is the source's full count (G9); if the outer
count covered only the returned inner groups, a cut inner level would not be detected.

## Privacy page read (row 16)

ONE GET, authorized by human order 168 section 4 through work order 172 item 2, by dataset-engineer (Claude agent). Rules as
above: one-GET fetcher with the cap written before the request, no redirect followed, no key, e-mail, contact address,
cookie or credential, `Accept-Encoding: identity`, 4 MiB body cap, 30 s socket timeout and a 60 s overall deadline, no retry.
Host `openalex.org` only; `api.openalex.org` and every other host were not contacted.

| # | URL | Started (UTC) | Status | Final URL | Bytes | Body sha256 |
|---|---|---|---|---|---|---|
| 16 | https://openalex.org/privacy | 2026-11-09T02:14:56Z (finished 2026-11-09T02:14:56Z; server `Date` Mon, 09 Nov 2026 02:14:58 GMT) | 200 OK | https://openalex.org/privacy (no `Location`, no redirect) | 6418 | `bacb766fc2c5c33f75447ee6f23bd1a109d629da6bbbeda7fe782977a98548b3` |

Response headers (retained verbatim): `Content-Type: text/html;charset=utf-8`, `Transfer-Encoding: chunked`, no
`Content-Encoding`, no `Set-Cookie`, `Cache-Control: no-cache`, `Server: cloudflare`, `x-powered-by: Nuxt`, `via: 2.0
heroku-router`. Private files in `datasets/cache/openalex-docs/oa-privacy-read-2026-11-08/` (git-ignored):

| File | sha256 |
|---|---|
| `requests.jsonl` (one attempt line, written before the request) | `ee483b31e2d6281879ab5d1043da2e931a861666eec41927297071607243c340` |
| `results.jsonl` (one result line) | `58876f8bbd9bd4494a132849df9f2cffaf1599ef21b86f13366be1a44ea32bd1` |
| `response/01.body` (raw body) | `bacb766fc2c5c33f75447ee6f23bd1a109d629da6bbbeda7fe782977a98548b3` |
| `response/01.headers.json` (status line and raw headers) | `6c4ce004c97bf7f202d684fbc38f50a4ce88d6cae590cca795d6dd14362b70bf` |
| `docget-privacy.py.txt` (the fetcher, run once as `python3 -I -` from standard input) | `5018d9838dad8ea11ed950ba9c8b8c9275743eecd37a4d5388a10985e997f23c` |

What the body holds, as data: an HTML shell of a script-rendered application (`data-ssr="false"`, an empty `<div id="app">`).
It holds no policy text. Its only statements about the policy are the title "Privacy | OpenAlex" and the description "The
OpenAlex privacy policy: what information we collect, how we use it, and the choices you have. The PDF is the canonical
version." The PDF's URL is not in the body. A `<noscript>` paragraph says the site needs JavaScript and points to
help.openalex.org for API use; page scripts (analytics, a support widget that reads a signed-in user's name and e-mail, a
bot-check loader) were not run. Nothing in the body was followed.

Finding: the body says nothing about data use, personal data, retention or redistribution, so it adds nothing to
SP-PERSONAL-DATA-POSITION. Only page 09 (above) and the ChatGPT external read of the PDF recorded in `datasets/LICENSES.md`
(Phase 3I, supplied research, not a local capture) speak to personal data. This record does not state that any human read or
accepted the policy.

OA-D7 is OPEN: the formal policy text is unread by Claude. Recommended disposition: an explicit human ruling at issuance
(items state HUMAN_RULING, which OA-D2 needs in any case), stating its basis without claiming a read: OpenAlex data are CC0;
page 09's summary; the private, git-ignored, batch-only retention until the human's date; Git holding only IDs, hashes,
counts, stratum keys and digests; deletion a separate approved step. The alternative, one further GET to the canonical PDF,
needs its URL from a human-supplied or documented source and a new authorization; the Phase 3H PDF fetch could not be decoded.

## Still open after these reads

OA-D2 (sample paging and its price) and OA-D7 (the formal privacy policy text; the page fetched under work order 172 holds
none). The order cannot be issued until the human records a ruling on both (proceed under the guards, or require more reads).
For OA-D2 the only ruling the capture implements is to proceed under its guards; a one-page sample mode does not exist.
OA-API-KEY-DECISION stays open; the batch is keyless.
