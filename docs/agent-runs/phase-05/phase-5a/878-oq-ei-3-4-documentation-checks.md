# Record 878: OQ-EI-3 and OQ-EI-4: bounded, read-only checks of official documentation (human order record 876 item 4)

The orchestrator made 7 read-only page fetches on 2026-11-13. No data was acquired, and nothing was sent except the page URLs. All page content is treated as untrusted data. Quotations come from a summarizing fetcher and are given as returned. The owners verify them in their own records.

## OQ-EI-3: closed lists

### arXiv identifier scheme

Source: `https://info.arxiv.org/help/arxiv_identifier.html`.

- **Old style (1991 to March 2007):**
  - The identifier begins with an archive, optionally followed by "a period and a subject class", then "a forward slash and seven digits".
  - "The last three digits represent the unique number of that article in a given month and archive." The limit is "999 submissions per month in any one archive".
  - Some subject classes "appear only in the metadata (not in the identifier)" (cond-mat, physics).
  - **Reading:** numbers are unique per archive and month, so the subject class does not distinguish submissions. This supports EI-PC-2, which drops the class. The page does not state it in exactly those words.
- **New style:** "From 0704 through 1412 it is 4-digits, starting at 0001." "From 1501 on it is 5-digits, starting at 00001." This matches EI-v2 §2.1.
- **Version:** "vV is a literal v followed by a version number of 1 or more digits starting at v1". With no version, the identifier refers to "the most recent version". This matches EI-v2, which drops the version.

### arXiv archive groups

Source: `https://info.arxiv.org/help/arxiv_identifier_for_services.html`.

The page names these groups of archives:

- archives with an optional subject class (math, cs, nlin, q-bio);
- archives without one (cond-mat, written "cond-math" on the page, and physics);
- archives that match their primary classification (for example hep-th);
- subsumed archives (for example alg-geom into math.AG).

No complete enumeration of old-style archives was found on the two pages fetched. EI-v2's closed list therefore stays the owner's list, now cross-checked only against these groups.

### GitLab reserved names

Source: `https://docs.gitlab.com/user/reserved_names/`.

- **Reserved top-level group names:** `-`, `.well-known`, `404.html`, `422.html`, `500.html`, `502.html`, `503.html`, `admin`, `api`, `apple-touch-icon.png`, `assets`, `dashboard`, `deploy.html`, `explore`, `favicon.ico`, `favicon.png`, `files`, `groups`, `health_check`, `help`, `import`, `jwt`, `login`, `oauth`, `profile`, `projects`, `public`, `robots.txt`, `s`, `search`, `sitemap`, `sitemap.xml`, `sitemap.xml.gz`, `slash-command-logo.png`, `snippets`, `unsubscribes`, `uploads`, `users`, `v2`.
- **Reserved project names:** `-`, `badges`, `blame`, `blob`, `builds`, `commits`, `create`, `create_dir`, `edit`, `environments/folders`, `files`, `find_file`, `gitlab-lfs/objects`, `info/lfs/objects`, `new`, `preview`, `raw`, `refs`, `tree`, `update`, `wikis`.
- **Case:** the page makes no statement about case sensitivity.

### GitHub and Bitbucket

Sources: `https://docs.github.com/en/get-started/learning-about-github/types-of-github-accounts` and `https://support.atlassian.com/bitbucket-cloud/docs/what-is-a-workspace/`.

No official list of reserved first path segments was found for either host. Bitbucket documents the URL form `bitbucket.org/<workspace ID>/<repo name>`.

### Outcome for entity-resolution-engineer (order 879)

- Replace EI-v2's GitLab reserved lists with the documented ones.
- Mark the GitHub and Bitbucket lists as undocumented by the host. A refusal on such a list only abstains.
- Keep the case-insensitive reserved-segment rule. This is a policy choice, because GitLab is silent on case.
- Record EI-PC-2 as supported by "unique ... in a given month and archive".

## OQ-EI-4: is `primary_location` / `best_oa_location` a member of `locations`?

Source: `https://help.openalex.org/api-entities/works/work-object`. The URL redirected there from `docs.openalex.org`.

- `primary_location`: "The location holding the best (closest to the version of record) copy".
- `best_oa_location`: "The best openly available location, or null if none."
- `locations`: "Every unique place this work lives, each a location object."
- **No sentence states that `primary_location` or `best_oa_location` is a member of `locations`.**

The acquired data cannot settle it either. `locations` is a validator-forbidden field and was never requested (record 827 §3).

### Outcome (order 879)

Membership is not confirmed. EI-v2 §8 item 4 / EI-PC-10 says that in this case EI-PC-10 must also read those two objects, with de-duplication against `locations`. This needs a DRAFT revision.
