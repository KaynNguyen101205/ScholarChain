# Policy `exact-identifier-v2` (DRAFT): arXiv, Semantic Scholar and repository-URL namespaces

| Item | Value |
|---|---|
| Label | `exact-identifier-v2`, the proposed successor of `exact-identifier-v1`, which is the J03/J04 `policyVersion` (`modules/hadoop/JOBS.md`, J03 "Provenance"). The proposed normalizer version is `source-identifier-normalization-v2`. |
| Owner | `entity-resolution-engineer` owns these semantics: namespaces, grammars, normalization, refusal, eligibility and the tier role each namespace may have. `domain-engineer` would own the code in shared `modules/core` source for both build variants, `core` (Scala 3) and `core212` (Scala 2.12), with no version-specific source root, under an `entity-resolution-engineer` consult review before `code-reviewer`. `hadoop-engineer` would own the J02 and J03/J04 adoption (§8). `dataset-engineer` would own acquisition of the fields named in §6. This file defines no Scala. |
| Status | **DRAFT, not effective, adopted by nothing.** No run writes, reads or binds this label. Nothing here changes `exact-identifier-v1`, `source-identifier-normalization-v1`, `source-identifier-assertion-v1`, `exact-identifier-observation-v1`, `exact-identifier-group-v1`, `exact-identifier-conflict-v1`, any J01, J02, J03 or J04 behaviour, any accepted or frozen policy, freeze `er-evaluation-freeze-v1` (SHA-256 `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`) or the published held-out report. Acceptance would be a human edit of this Status row alone, and the acceptance record would cite the SHA-256 of the resulting bytes. Acceptance would make the label available. It would adopt it nowhere: §8 lists what adoption requires. |
| Authority | Work order 5A-ER-RB1RB3 (record `809`) item A, under human order record `805` item 1 ("Close the actionable local gaps in R-B1, R-B3 and R-X3 ... add synthetic tests for supported cases the real batches do not exercise. Document exactly which fields are absent from the acquired data."). Requirement R-B1 (record `558`). Gap record `564` R-B1. `match-scoring-v1.md` §1, "Identifiers this label cannot use (R-B1, partial)". Revision D2: work order 5A-ER-RB1RB3-D2 (record `820`), answering review record `819` Part B findings B3 to B6 and B8 (§14). Revision D3: work order 5A-ER-RB1RB3-D3 (record `825`), answering review record `824` findings F1 to F3, I1 and I2 (§14). Revision D4: work order 5A-ER-RB1RB3-D4 (record `831`), answering review record `830` findings N1, N2, I-A and I-B (§14). Revision D5: work order 5A-ER-RB1RB3-D5 (record `837`), answering review record `836` findings F1 and I2 (§14). |
| Revision | **D5** (D4 had SHA-256 `2bb67f10fc38917d9582fbb24990e76003a5e8200681b4b7ba1a89cba6e6ce44`; D3 had SHA-256 `741c8e502244d59c62d7efa822bf58d041ed6ba9f405603b63a4d2f511b22354`; D2 had SHA-256 `381812b42b364fb94a4f75d2a705632dd3b15f740bfaa62885da1ca74244dfb6`; D1 was record `816`, SHA-256 `f3a5ab4940ce8059ae2fc999ae6b52d7dc222b12458168f8264e4f0cfe72ddc8`). Still DRAFT. |
| Inventory basis | Companion record `813` (read-only inventory; to be stored by the orchestrator). Its findings, as quoted in order `809`: arXiv ID, Semantic Scholar ID and repository URL have no namespace, normalizer, assertion or J03 index; `WorkRecord.arxivId` exists but every producer writes None; none of the three occurs in the acquired DBLP, OpenAlex, Crossref or ORCID samples; DBLP `ee`/`url` and OpenAlex `ids`/`landing_page_url` carry them in principle; the OpenAlex author ID has no pair feature. |
| Written against (exact bytes, HEAD `37eb4e5`, clean tree) | `ExactIdentifiers.scala` `659669115378d7182bbec1f3ba437ea0ec103efce6b347986086074640ece461`. `SourceAssertions.scala` `5e3bf9e1bf46f2cacc09db22455500f9dce14703e3e3842b675275195e2af4f7`. `SourceRecords.scala` `933b633828c760324da2853ced993affea4aa6a19dddc3a77ea1fce79cc2c5be`. `WireEnums.scala` `0edc84abc9db4f02de4171a2a8e5fe440886a97d6f9b1048433d13b17960f31e`. `modules/hadoop/JOBS.md` `30b124346567f90b689fd1c00613a260986ffc4cba4b113d4b5486518bad1892`. (D5) `modules/hadoop/src/main/scala/scholarchain/hadoop/IdentifierObservations.scala` `947660e49378de8445166009244247a0e0019956ec4f8f2d453480e1c2f57cfc`. `blocking-key-v1.md` `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad`. `blocking-key-v2.md` `a742dfcbe525f81a7f90dcecd13b2262e987849feb2362618e4bba383260428a`. `candidate-features-v1.md` `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca`. `candidate-features-v2.md` `38ff0bb993788d711de74dacdb0df11c7bacd529782263c33f6f2fdf10497fd8`. `match-scoring-v1.md` (MS, ACCEPTED) `447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594`. `researcher-resolution-v1.md` (RR, ACCEPTED) `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`. |
| Inputs not read | No gold-set file, return file, card, `pool/` file, private evaluation directory, private input directory or real run output was opened to write this file. No label-derived number appears here. Every example value is synthetic. |
| Companion | `candidate-features-v3.md` (DRAFT) in this directory. It does not include the feature annex of §7; §7.3 states how the two would combine. |

**Identifier agreement is evidence inside a decision, never a decision by itself.** Every rule below defines what may be observed and how. It defines no ACCEPT. The tier roles of §5 are requirements on a successor scoring label, which must restate them as rules and pass gold-set evaluation and human acceptance before any run uses them.

## 0. Summary of the change from `exact-identifier-v1`

| Item | `exact-identifier-v1` (frozen, unchanged) | `exact-identifier-v2` (this DRAFT) |
|---|---|---|
| Indexable namespaces | `doi`, `openalex-work` (WORK); `orcid`, `openalex-author` (MENTION) | The same four, plus `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus` and `repository-url`, all subject WORK |
| DOI routing | Every DOI-shaped normalized value is a `doi` observation | A DOI under `10.48550/arxiv.` becomes an `arxiv` observation, and a DOI `10.5281/zenodo.<n>` becomes a `repository-url` observation. Neither is a `doi` observation (§4). `doi` is observed from v1's sources only, DBLP links and the dedicated DOI fields, never from an OpenAlex location (D4) |
| DBLP link fields | `sourceUrls[j]` is offered to `doi` only | `sourceUrls[j]` is offered to the router of §4 |
| OpenAlex fields | `id`, `ids.*`, `doi`, author IDs | Also `locations[k].landing_page_url` and `locations[k].pdf_url`, under the proposed OpenAlex slice label `openalex-slice-v3`, shared with `candidate-features-v3.md` (§6, §8 item 3). A DOI in a location is routed to `arxiv` or `repository-url` (§4 steps 1a, 1b) or counted, and is never a `doi` observation (D4) |
| Conflict kinds | S on every indexable namespace; K on `doi`, `openalex-work`; M on `orcid`, `openalex-author` | S and K also on `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus`. **No conflict kind on `repository-url`** (§3.4) |
| MENTION namespaces | `orcid`, `openalex-author` | Unchanged. No new MENTION namespace and no OpenAlex author pair feature (§9) |

## 1. Conventions

- **Characters.** All grammars below are over ASCII. **This character refusal binds the normalizers of the four new namespaces only:** `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus` and `repository-url`. It does **not** bind `doi`, `openalex-work`, `orcid` or `openalex-author`, which keep `source-identifier-normalization-v1` exactly, and it does **not** bind step 1 of the router (§4), which reads the raw value under v1 rules, so that v1 DOI behaviour is kept. Within those four normalizers, a value holding any non-ASCII code point, any whitespace (U+0009 to U+000D, U+0020), any control character, or any of `\`, `%`, `"`, `<`, `>` is refused. No percent-decoding, Unicode normalization, trimming or entity decoding is ever applied by them. A refused value produces no observation and is counted (§8 item 4); it is never repaired.
- **Folding.** "Fold" means ASCII upper-case `A`-`Z` to lower-case `a`-`z`, nothing else. A rule folds only where it says so.
- **Normalized value.** Each namespace has exactly one normalized form. Every normalized form is a fixed point of its own normalizer, `normalize(ns, v) == Some(v)`, so the K1 ruling of Phase 4D (`ExactIdentifierRules.keyProblem`) carries over unchanged in meaning. Every normalized form is a `Text.isToken` value of at most 512 UTF-16 units.
- **Context of the K1 fixed-point test (D3, F1).** For the four new namespaces, the K1 test `normalize(ns, v) == Some(v)` calls the normalizer in the **dedicated context** of `ns` (§1, "Contexts"): for `semantic-scholar-corpus`, a field documented as holding a corpus ID, where bare `N` is accepted. It never uses a link context. The normalized forms of `arxiv`, `semantic-scholar-paper` and `semantic-scholar-corpus` are bare forms, which a link context refuses (A30), so a link-context reading would refuse every valid group or conflict key in those namespaces. For `repository-url` the two contexts accept the same URL forms, so the choice changes nothing there. For `doi`, `openalex-work`, `orcid` and `openalex-author` the K1 test is v1's, unchanged, with one addition for `doi` keys in `-v2` records: a `doi` key that starts with `10.48550/arxiv.` or `10.5281/zenodo.` fails K1, even though it is a v1 fixed point, because §4 never makes a `doi` observation with either prefix. Vectors FP1 to FP7 (§11.5) fix this: one per new namespace, plus three refusals, two of them one per routed prefix (FP6 for arXiv; FP7 for Zenodo, added in D4).
- **512-unit refusal.** In each of the four new namespaces, the length test is the **last** normalization step: when the complete normalized form would exceed 512 UTF-16 units, the value is refused and counted `NOT_NORMALIZED_<NS>`. It is never truncated. The bound is measured on the normalized form, not on the raw value, so a raw value longer than 512 units whose normalized form fits (for example after a `.git` removal) is accepted. Only `repository-url` on `gitlab.com` can reach the bound (19 + 20 × 255 + 19 units at the grammar maximum). The longest possible normalized forms elsewhere are 16 units (`arxiv`), 40 (`semantic-scholar-paper`), 15 (`semantic-scholar-corpus`), 159 (GitHub), 213 (Bitbucket) and 39 (Zenodo). **Reachability (D3, I2).** A value read from a record is at most 512 units: J01 rejects a `sourceUrls` value that is not a token (`SOURCE_URL_NOT_TOKEN`), and an assertion's raw value is capped at 512 units. A raw value above 512 units (G27, G28) can therefore reach a normalizer only in a unit test. The overflow that a record can reach is the `http` → `https` upgrade of a 512-unit GitLab URL to a 513-unit normalized form (G34).
- **URL form.** A URL form is `scheme "://" host path`, where `scheme` is `http` or `https` (ASCII case-insensitive), and `host` is matched ASCII case-insensitively against the hosts listed for the namespace. A URL holding userinfo (`@` before the path), a port (`:` after the host), a query (`?`), a fragment (`#`), an empty path segment (`//` inside the path) or a `.` or `..` segment is refused. **Exactly one** trailing `/` is removed before the path is matched; two or more are refused.
- **Case of path literals and reserved segments (D3, I1).** Scheme and host are matched ASCII case-insensitively (above). Every **path literal** of §2 is matched exactly as written, case-sensitively: `/abs/`, `/pdf/`, the `.pdf` suffix, `/paper/`, Zenodo `/record/`, `/records/` and `/doi/10.5281/zenodo.`, and GitLab `/-/`. So `https://arxiv.org/ABS/2101.00001` is refused (A36). The only exceptions are the ones a rule states: the `arXiv:` and `CorpusId:` prefixes (and `CorpusID:` in an API URL) are ASCII case-insensitive, the version letter is `v` or `V`, GitHub folds its whole path before matching (§2.3 step 3), and the "ends in" tests of §2.3 are ASCII case-insensitive. The **reserved first-segment lists** of §2.3 are compared ASCII case-insensitively on every host, so a GitLab or Bitbucket first segment `Explore` or `Dashboard` is refused although those hosts keep case (G35, G36). Reason: a case-sensitive reserved check on a case-keeping host would accept a site page as an owner; refusing is abstention.
- **Host selection (D2).** In a link context, the **authority** of a value is the text after `://` up to the first `/` or the end. Steps 2 to 4 of §4 select a namespace when the scheme is `http` or `https` and the authority equals one of that namespace's hosts, ASCII case-insensitively. Once a namespace is selected, its normalizer alone decides, the character refusal above included: a refusal observes nothing, counts `NOT_NORMALIZED_<NS>`, and never falls through to a later step. An authority holding userinfo or a port equals no listed host, so such a value is unclassified (§4 step 5). Either way it is refused, and no observation is made.
- **Contexts.** A value reaches a normalizer from one of two contexts. A **link context** is a field that holds URLs of any kind: DBLP `sourceUrls[j]`, OpenAlex `locations[k].landing_page_url` and `locations[k].pdf_url`. A link-context value is offered to this file's namespaces only when it begins with `http://` or `https://` (ASCII case-insensitive), or is DOI-shaped for §4. A **dedicated context** is a field whose provider documents it as holding exactly one identifier of a known namespace, for example a future `WorkRecord.arxivId`. A dedicated-context value is offered only to that namespace, in any of the forms that namespace accepts. **The dedicated DOI fields** (OpenAlex `doi` and `ids.doi`, Crossref `DOI`) are dedicated contexts of `doi`. Their values reach §4 step 1 only, which may route them to `arxiv` or `repository-url`; they never reach steps 2 to 5 (D3, F2). **Sources of `doi` (D4, N1).** A `doi` observation (§4 step 1c) is made only from a DBLP `sourceUrls[j]` value or a dedicated DOI field value. Those are exactly the `doi` sources of `exact-identifier-v1` (`JOBS.md` J03, "Observation rules"). An OpenAlex location value is a link context for the new namespaces only: a DOI in it may be routed by §4 steps 1a and 1b, and is otherwise counted, never observed as `doi`.

## 2. Namespaces, grammars and normalization

### 2.1 `arxiv` (subject WORK)

**What it identifies.** One arXiv submission, across all of its versions. The normalized value carries no version.

**Accepted forms.** In the forms below, `ID` is a new-style or old-style identifier as defined next, and `VER` is an optional version suffix.

| Form | Example (synthetic) | Contexts |
|---|---|---|
| Bare: `ID VER` | `2101.00001v2`, `hep-th/9901001` | dedicated only |
| Prefixed: `arXiv:` `ID VER`, prefix ASCII case-insensitive, no space after the colon | `arXiv:2101.00001`, `ARXIV:hep-th/9901001v1` | dedicated only |
| Abstract URL: host `arxiv.org`, `www.arxiv.org` or `export.arxiv.org`, path `/abs/ID VER` | `https://arxiv.org/abs/2101.00001v3` | dedicated and link |
| PDF URL: same hosts, path `/pdf/ID VER`, optionally followed by exactly `.pdf` | `http://arxiv.org/pdf/2101.00001v1.pdf` | dedicated and link |
| arXiv DataCite DOI: only through the DOI router of §4 | `https://doi.org/10.48550/arXiv.2101.00001` | link (and any DOI field) |

**New-style `ID`** (submissions from April 2007): `YYMM "." NUMBER`.
- `YYMM` is four digits. `MM` is `01` to `12`. `YYMM`, read as a four-digit number, is at least `0704`. `YY` denotes 20`YY`.
- `NUMBER` is exactly 4 digits when `YYMM` ≤ `1412`, and exactly 5 digits when `YYMM` ≥ `1501`. All-zero `NUMBER` is refused.

**Old-style `ID`** (August 1991 to March 2007): `ARCHIVE [ "." CLASS ] "/" YYMMNNN`.
- `ARCHIVE` is folded, then must be one of: `acc-phys`, `adap-org`, `alg-geom`, `ao-sci`, `astro-ph`, `atom-ph`, `bayes-an`, `chao-dyn`, `chem-ph`, `cmp-lg`, `comp-gas`, `cond-mat`, `cs`, `dg-ga`, `funct-an`, `gr-qc`, `hep-ex`, `hep-lat`, `hep-ph`, `hep-th`, `math`, `math-ph`, `mtrl-th`, `nlin`, `nucl-ex`, `nucl-th`, `patt-sol`, `physics`, `plasm-ph`, `q-alg`, `q-bio`, `quant-ph`, `solv-int`, `supr-con`. This closed list is written from the policy owner's knowledge of arXiv's published archive list and **must be verified against arXiv's own documentation before acceptance** (OQ-EI-3). An archive outside the list is refused.
- `CLASS` is exactly two ASCII letters (for example `GT` in `math.GT`). It is accepted and **dropped**: arXiv numbers old-style submissions per archive, so `math.GT/0309136` and `math/0309136` name one submission (EI-PC-2; OQ-EI-3 verifies this reading). Any other subject-class shape is refused.
- `YYMMNNN` is seven digits. `MM` is `01` to `12`. The month `YYMM` lies from `9108` to `9912`, or from `0001` to `0703`. `NNN` is not `000`.

**Version suffix `VER`.** `v` or `V`, then a positive integer of 1 to 4 digits with no leading zero. It is accepted and **dropped** (EI-PC-1). `v0`, `v01` and a version of 5 or more digits are refused.

**Normalized form.** New-style: `YYMM.NUMBER`, for example `2101.00001`. Old-style: `ARCHIVE/YYMMNNN` with the folded archive and no class, for example `math/0309136`. No prefix, no version, no URL.

**Refused** (in addition to §1): an unknown archive; a month `00` or `13`+; a new-style `YYMM` before `0704`; a 5-digit new-style number before `1501` or a 4-digit one from `1501`; an old-style month outside its period; an all-zero number; a bad version; any arXiv host path other than `/abs/` and `/pdf/` (for example `/a/<author>`, `/list/`, `/html/`); any other host, including mirrors and renderers such as `ar5iv.labs.arxiv.org`; a `.pdf` suffix outside the PDF URL form; a bare or prefixed form in a link context; the text `10.48550/arXiv.…` offered directly to `arxiv` (it reaches `arxiv` only through §4).

### 2.2 `semantic-scholar-paper` and `semantic-scholar-corpus` (subject WORK)

Semantic Scholar has two paper identifiers: a 40-hex `paperId` and an integer `CorpusId`. **They are two namespaces, never compared with each other** (EI-PC-4). A pair whose sides hold only a `paperId` on one side and only a `CorpusId` on the other has no comparable value in either namespace. That is absence in both namespaces, never disagreement.

| Namespace | Accepted forms | Normalized form |
|---|---|---|
| `semantic-scholar-paper` | Dedicated: exactly 40 hex digits, folded. URL: host `www.semanticscholar.org` or `semanticscholar.org`, path `/paper/HEX` or `/paper/SLUG/HEX`, where `SLUG` is one non-empty segment of ASCII letters, digits and `-`, and `HEX` is 40 hex digits, folded | 40 lower-case hex digits |
| `semantic-scholar-corpus` | Dedicated: `CorpusId:N` with the prefix ASCII case-insensitive (`CorpusID:`, `corpusid:`), or bare `N` in a field documented as a corpus ID. URL: host `api.semanticscholar.org`, path `/CorpusID:N`, prefix ASCII case-insensitive | `N` |

`N` is 1 to 15 decimal digits with no leading zero, so `0` is refused. **Refused**: 39 or 41 hex digits, a non-hex letter, a `/paper/` path with more than two segments after `paper`, `/author/` and any other path, `api.semanticscholar.org/graph/...` API endpoints, and any other host.

### 2.3 `repository-url` (subject WORK)

**What it identifies.** One code or data repository, or one Zenodo record, that a source associates with the work. **It does not identify the work.** Several works may cite one repository, and one work may have several.

Normalized forms by host:

| Host (accepted spellings) | Path grammar after the one-trailing-`/` rule | Case | Normalized form |
|---|---|---|---|
| `github.com`, `www.github.com` | Exactly two segments `OWNER/REPO`. The path is folded, then one trailing `.git` is removed from `REPO` (steps below) | **Folded** (GitHub owner and repository names are case-insensitive) | `https://github.com/OWNER/REPO` |
| `gitlab.com`, `www.gitlab.com` | 2 to 20 segments `NS/.../PROJECT`; no segment is `-`. One trailing lower-case `.git` is removed from `PROJECT` (steps below) | **Kept as written** (EI-PC-6) | `https://gitlab.com/NS/.../PROJECT` |
| `bitbucket.org`, `www.bitbucket.org` | Exactly two segments `WORKSPACE/REPO`. One trailing lower-case `.git` is removed from `REPO` (steps below) | **Kept as written** (EI-PC-6) | `https://bitbucket.org/WORKSPACE/REPO` |
| `zenodo.org`, `www.zenodo.org` | `/record/N`, `/records/N`, or `/doi/10.5281/zenodo.N` | Not applicable (digits) | `https://zenodo.org/records/N` |
| (DOI router, §4 step 1b only; never this normalizer, D4) | DOI `10.5281/zenodo.N` | — | `https://zenodo.org/records/N` |

**Order of the steps (D2).** For a value whose host selected `repository-url` (§1), in this order, stopping at the first refusal:
1. the character refusal of §1 on the whole raw value;
2. the URL-form checks of §1 (userinfo, port, query, fragment, empty, `.` and `..` segments), then removal of exactly one trailing `/`;
3. **GitHub only:** fold the whole path;
4. **GitHub, GitLab and Bitbucket:** remove one trailing `.git` from the last segment. On GitHub the path is already folded, so a raw `.GIT` is removed too. On GitLab and Bitbucket the case is kept, so only the exact lower-case text `.git` is removed;
5. split into segments and apply the segment grammars below, including the reserved-segment lists. Each "ends in" test is ASCII case-insensitive, so a GitLab or Bitbucket last segment still ending in `.git` or `.GIT` after step 4 is refused, never kept as a distinct value;
6. build the normalized form;
7. the 512-unit refusal of §1 on the normalized form.

Segment grammars:
- GitHub `OWNER`: 1 to 39 characters of `[a-z0-9-]` after folding, not starting or ending with `-`. GitHub `REPO`: 1 to 100 characters of `[a-z0-9._-]` after folding, not `.` or `..`, and not ending in `.git` after the one removal.
- GitLab segment: 1 to 255 characters of `[A-Za-z0-9_.-]`, not starting with `-` or `.`, and the last segment not ending in `.git` or `.atom` (ASCII case-insensitive) after the one removal.
- Bitbucket `WORKSPACE` and `REPO`: 1 to 62 and 1 to 128 characters of `[A-Za-z0-9_.-]`, not starting with `-` or `.`, and `REPO` not ending in `.git` (ASCII case-insensitive) after the one removal.
- Zenodo `N`: 1 to 12 decimal digits with no leading zero.
- **Reserved first segments are refused**, because they are site pages, not owners. GitHub: `about`, `account`, `apps`, `blog`, `collections`, `contact`, `enterprise`, `events`, `explore`, `features`, `issues`, `join`, `login`, `logout`, `marketplace`, `new`, `notifications`, `organizations`, `orgs`, `pricing`, `pulls`, `search`, `security`, `settings`, `site`, `sponsors`, `topics`, `trending`. GitLab: `-`, `admin`, `api`, `dashboard`, `explore`, `groups`, `help`, `projects`, `search`, `users`. Bitbucket: `account`, `dashboard`, `product`, `repo`, `site`. These lists are closed in this label. A first segment is compared with them ASCII case-insensitively on every host (D3, I1; §1), so on GitLab and Bitbucket, which keep case, `Explore` and `DASHBOARD` are refused like `explore` and `dashboard`.

**Deep links are refused, never truncated** (EI-PC-5). `https://github.com/org/monorepo/tree/main/projectA` is refused, not mapped to `https://github.com/org/monorepo`. Truncation would give every paper in one monorepo the same key, which is an over-merge.

**Refused** (in addition to §1): a normalized form longer than 512 UTF-16 units (§1; reachable on GitLab only); SSH and `git@` forms; `git://`; any other host, including `gist.github.com`, `raw.githubusercontent.com`, `*.github.io`, `sandbox.zenodo.org`, every `doi.org` or `dx.doi.org` URL, whether or not its DOI is a Zenodo DOI (D4, N2; next paragraph); GitLab paths containing `/-/`; Bitbucket `/src/`, `/downloads/` and other deeper paths; Zenodo `/badge/`, `/communities/` and other paths; a Zenodo number with a leading zero.

**A Zenodo DOI offered to this normalizer (D4, N2).** The `repository-url` normalizer refuses a Zenodo DOI in every DOI form and in both contexts: a `doi.org` or `dx.doi.org` URL, because that host is not listed (G38), and the bare text `10.5281/zenodo.N` or the `doi:` form, because neither is a URL form (G39). The result is no value, and a router would count `NOT_NORMALIZED_REPOSITORY_URL` if it ever selected this namespace for such a value. This is A33's rule for `arxiv`: a DOI reaches `repository-url` only through §4 step 1b, which reads it under `source-identifier-normalization-v1` and builds `https://zenodo.org/records/N` itself. The router never offers a DOI to this normalizer, because a DOI-shaped value is decided at step 1 and no host of step 4 is a DOI host, so the refusal binds a direct call of the public normalizer and its tests. `https://zenodo.org/doi/10.5281/zenodo.N` is not a DOI form: it is a `zenodo.org` path and stays accepted (G21).

## 3. Eligibility

### 3.1 Table

| Namespace | Primary subject | Indexable by J03 | J04 groups | Conflict kinds that apply | Tier role (§5) |
|---|---|---|---|---|---|
| `doi` | WORK | yes (v1), minus the routed prefixes of §4; observed from v1's sources only, never from an OpenAlex location (§1, D4) | yes | S, K (v1) | Tier 1 (MS §3.1), unchanged |
| `openalex-work` | WORK | yes (v1) | yes | S, K (v1) | As MS (no tier 1 role) |
| `orcid` | MENTION | yes (v1) | yes | S, M (v1) | Tier 1 (MS §4.1), unchanged |
| `openalex-author` | MENTION | yes (v1) | yes | S, M (v1) | As RR (C-5, C-7, S-4); no pair feature (§9) |
| **`arxiv`** | WORK | yes | yes | S, K | **Exact WORK key**, after DOI, with DOI-like corroboration (§5.1) |
| **`semantic-scholar-paper`** | WORK | yes | yes | S, K | Supporting evidence only (§5.2) |
| **`semantic-scholar-corpus`** | WORK | yes | yes | S, K | Supporting evidence only (§5.2) |
| **`repository-url`** | WORK | yes | yes | **none** | Supporting evidence only (§5.3) |

### 3.2 Observation rules

- An observation in a new namespace is made only from a value whose normalizer gives a result, as in v1 (`ExactIdentifierRules.isEligible`).
- A value whose normalization fails is counted `NOT_NORMALIZED_<NS>` and never represented as an observation, as in v1.
- **One value, at most one namespace.** A link-context value is classified by the router of §4 in a fixed order and observed in at most one namespace. The grammars are host-disjoint, so the order changes no result; it is fixed so that the counters are deterministic.
- **Source role.** Only values that the source asserts **about the record itself** are observed (EI-PC-7). A value that names a *related* record (Crossref `relation`) is never an observation in this label (§6).

### 3.3 `arxiv` S and K conflicts

- **S** (`MULTIPLE_VALUES_ON_SUBJECT`): a record with two distinct normalized arXiv IDs. Example: an OpenAlex work that merged two arXiv submissions. The conflict is visible and blocks acceptance, as for DOI.
- **K** (`KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`): one arXiv ID on two records of one snapshot. Example: a DBLP CoRR record and a DBLP proceedings record that both link the same `arxiv.org/abs/...`. **This is intended.** Two curated records claiming one preprint is exactly the preprint-versus-published ambiguity of OQ-EI-1, and it should stay visible rather than be silently resolved. Its coverage cost is a measured risk (§10, R-EI-2).

### 3.4 Why `repository-url` has no conflict kind

A work legitimately lists several repositories (code, data, a fork, a Zenodo snapshot), and one repository is legitimately listed by several works (a tool and its follow-up papers). S or K conflicts on `repository-url` would therefore mark ordinary records as conflicted and suppress acceptance on unrelated evidence. Groups are still formed, so a shared repository is citable, and oversize groups follow the v1 oversize rule (J04 "Bounded memory").

## 4. The link and DOI router

The router takes two kinds of input: a link-context value `u` (DBLP `sourceUrls[j]`, OpenAlex `locations[k].landing_page_url` and `.pdf_url`), and a value `u` of a dedicated DOI field (OpenAlex `doi` and `ids.doi`, Crossref `DOI`; §1, "Contexts"). The first step that applies decides. Step 1c also depends on the input kind (D4, N1): it observes `doi` from a DBLP link or a dedicated DOI field only.

1. **DOI.** Step 1 reads the **raw** value `u`, exactly as `exact-identifier-v1` receives it, under `source-identifier-normalization-v1` rules. The character refusal of §1 does not apply to `u` here (B4, record `819`), so every value that v1 observes as a `doi` is still recognized under v2.
   - **Condition (D3, F2).** Step 1 takes `u` exactly when the v1 normalizer gives a value: `SourceIdentifierNormalization.normalize(doi, u)` under `source-identifier-normalization-v1` is `Some(d)`. That is: `TextNormalization.lexicalDoi(u)` is a Right with `hasDoiShape`, **and** its normalized value is a `Text.isToken`, which includes the 512-unit cap. `d` is lower-case. A DOI-shaped value alone does not define `d`: lower-casing can lengthen a value past 512 units (U+0130 becomes two UTF-16 units), so a 512-unit DOI-shaped raw value can have no v1 normalized form (R16).
   - 1a. If `d` starts with `10.48550/arxiv.`, let `r` be the rest. `r` is an input of the `arxiv` normalizer in the dedicated context, and only its **bare** form `ID VER` is accepted; a prefixed or URL form of `r` is refused. §1 binds `r` there. If `normalize(arxiv, r)` gives `a`, observe `(arxiv, a)`. Otherwise observe nothing and count `NOT_NORMALIZED_ARXIV_DOI`. **No `doi` observation is made in either case** (EI-PC-3).
   - 1b. If `d` is exactly `10.5281/zenodo.` followed by `N` of the Zenodo grammar, observe `(repository-url, https://zenodo.org/records/N)`. If `d` starts with `10.5281/zenodo.` and the rest is not such an `N`, observe nothing and count `NOT_NORMALIZED_ZENODO_DOI`. **No `doi` observation is made in either case** (EI-PC-3).
   - 1c. Otherwise, when `u` is a DBLP `sourceUrls[j]` value or a dedicated DOI field value, observe `(doi, d)`, exactly as v1. **When `u` is an OpenAlex location value, observe nothing and count `LOCATION_URL_DOI_NOT_OBSERVED`** (D4, N1; R19 to R22). A DOI in a location is counted, never observed, so `doi` keeps v1's observation sources exactly, and v2 creates no `doi` value, `doi` S conflict or `doi` K conflict that v1 would not create from the same records.

   **Fall-through (D3, F2).** When step 1 does not take `u`, the outcome depends on the input kind and on whether `u` is DOI-shaped, meaning `lexicalDoi(u)` is a Right with `hasDoiShape`:
   - **A dedicated DOI field, any value** (DOI-shaped without a v1 normalized form, or not DOI-shaped at all, for example an arXiv or GitHub URL in OpenAlex `doi`): no observation, counter `NOT_NORMALIZED_DOI`, exactly as v1 counts a `doi` assertion with no normalized form (`JOBS.md` J03, `NOT_NORMALIZED_<NS>`). The value never reaches steps 2 to 5, so it is never an `arxiv`, Semantic Scholar or `repository-url` observation and never counts `LOCATION_URL_UNCLASSIFIED` (R14, R15, R17). Reason: a dedicated context is offered only to its own namespace (§1), and a non-DOI value in a DOI field is a provider defect, not an assertion of another identifier; reading it as one would be inference.
   - **A link-context value that is DOI-shaped** but has no v1 normalized form: no observation. A DBLP link counts `NOT_NORMALIZED_DOI`, exactly as v1 (`JOBS.md` J03, 10 N4). An OpenAlex location value counts `LOCATION_URL_DOI_NOT_OBSERVED` (D4, N1; R25), because v1 reads no location and `NOT_NORMALIZED_DOI` keeps its v1 meaning. It does not go on to steps 2 to 5, even when `d` would have started with a routed prefix: the routed counters `NOT_NORMALIZED_ARXIV_DOI` and `NOT_NORMALIZED_ZENODO_DOI` require `d` (R16, R18). Stopping here changes no observation: a DOI-shaped value either starts with `10.` or carries a `doi.org`, `dx.doi.org` or `doi:` wrapper, so no host of steps 2 to 4 could select it.
   - **A link-context value that is not DOI-shaped:** it goes on to steps 2 to 4, where the namespace normalizers, and so §1's character refusal, apply.

   So every input ends in exactly one outcome. A dedicated DOI field value: an observation in `doi`, `arxiv` or `repository-url`, or one of `NOT_NORMALIZED_DOI`, `NOT_NORMALIZED_ARXIV_DOI`, `NOT_NORMALIZED_ZENODO_DOI`. A DBLP link value: an observation in one namespace, or one of those three counters, `NOT_NORMALIZED_<NS>` of a host-selected new namespace, or `DBLP_LINKS_UNCLASSIFIED`. An OpenAlex location value (D4): an observation in one new namespace, never `doi`, or one of `LOCATION_URL_DOI_NOT_OBSERVED`, `NOT_NORMALIZED_ARXIV_DOI`, `NOT_NORMALIZED_ZENODO_DOI`, `NOT_NORMALIZED_<NS>` of a host-selected new namespace, or `LOCATION_URL_UNCLASSIFIED`; never `NOT_NORMALIZED_DOI`. v1's `DBLP_LINKS_NOT_DOI` is a v1 counter and is not part of this partition.
2. **arXiv URL** (§2.1), giving `(arxiv, a)`.
3. **Semantic Scholar URL** (§2.2), giving `(semantic-scholar-paper, h)` or `(semantic-scholar-corpus, n)`.
4. **Repository URL** (§2.3), giving `(repository-url, v)`.
5. Otherwise no observation. A DBLP value counts `DBLP_LINKS_UNCLASSIFIED`, an OpenAlex location value counts `LOCATION_URL_UNCLASSIFIED`.

Steps 2 to 4 select by scheme and host (§1, "Host selection"). A value whose host selects a namespace that then refuses it counts `NOT_NORMALIZED_<NS>` and does not reach step 5.

Steps 1a and 1b apply to every dedicated DOI field (OpenAlex `doi`, `ids.doi`; Crossref `DOI`) and to every link-context value (DBLP links, OpenAlex location URLs), because an OpenAlex work for an arXiv-only preprint carries the arXiv DataCite DOI as its `doi`. Step 1c applies to DBLP links and the dedicated DOI fields only (D4).

**Routed location DOIs (D4, N1).** A location DOI under `10.48550/arxiv.` or `10.5281/zenodo.` is routed like any other: it gives `(arxiv, a)` or `(repository-url, https://zenodo.org/records/N)`, or counts `NOT_NORMALIZED_ARXIV_DOI` or `NOT_NORMALIZED_ZENODO_DOI` (R23, R24). This widens no `exact-identifier-v1` namespace. Locations are already a stated source of `arxiv` and `repository-url` through steps 2 and 4 (§6; R9, R10), and `https://doi.org/10.48550/arXiv.2101.00003` and `https://arxiv.org/abs/2101.00003` in one location field are one assertion in two spellings, which give the same observation. Counting the routed form instead would make the result depend on the spelling.
 A routed observation records its origin namespace `doi`, its origin path and the routed namespace (§8 item 2).

**"Origin namespace `doi`" (D5, I2; an adoption note for the observation-v2 schema of §8 item 2).** An observation has origin namespace `doi` exactly when its value was recognized as a DOI at §4 step 1, that is, `SourceIdentifierNormalization.normalize(doi, u)` under `source-identifier-normalization-v1` is `Some(d)`, and step 1a or 1b then made the observation in `arxiv` or `repository-url`. The term names how the value was recognized. It does not mean that a `doi` observation was made, because a routed value never is one (EI-PC-3), and it does not name the field kind. It applies alike to a DBLP `sourceUrls[j]` value (R1, R4), a dedicated DOI field value (R2) and an OpenAlex location value (R23, R24). So a location observation can have origin namespace `doi` although `doi` is never observed from a location (EI-PC-11). An observation made at steps 2 to 4, or in the dedicated context of its own namespace, has no routed origin, and the schema represents that as absent, never as `doi`. In R8, the `arxiv.org/abs` observation has no routed origin and the DOI-link observation has origin namespace `doi`; they share the value and differ in origin and path. The schema author fixes the field names and encoding. This note fixes the meaning only.

**Effect on `DX(w)` and `exactId.doi*`.** Under an `exact-identifier-v2` identifier run, `DX(w)` excludes the two routed prefixes. A DBLP CoRR record whose only DOI is `10.48550/arXiv.2101.00001` therefore has `DX = {}` under v2, where under v1 it has that DOI, and under MS it gives `doiDisjoint = 1` against the published version's DOI. That v1 behaviour is frozen and stays as it is for v1 runs. **`DX` gains nothing (D4, N1).** `doi` is observed from v1's sources only (step 1c), so, for the same input records, `DX(w)` under v2 is `DX(w)` under v1 minus the routed prefixes. A DOI in an OpenAlex location never enters `DX`. It creates no `doi` S conflict against the work's own `doi` (R20), no `DX` value on a work that has no `doi` (R21), and no `doi` K conflict between two works that share it (R22). Any features label that reads a v2 identifier run must state this difference (`candidate-features-v3.md` §10).

## 5. Tier roles (requirements on a successor scoring label)

These are **requirements and a proposed rule table**, not rules in force. `match-scoring-v1` reads only `candidate-features-v1` and refuses any other feature set (`UNSUPPORTED_FEATURE_SET`, MS §0), so none of this can reach a v1 decision. The feature names refer to the annex of §7.

### 5.1 `arxiv`: exact WORK key, after DOI, with DOI-like corroboration

The successor keeps MS §3.1's DOI rows and their SD-3 reading (i). It adds two cross-check rows ahead of them and a new arXiv step for pairs the DOI rows do not decide.

**Placement (D2, B8).** The table order below is the evaluation order of tier 1, and the first row whose condition holds decides:
1. The two cross-check rows come **first**, before every MS §3.1 row, including `X-W-DOI-SHARED-SIDE-CONFLICT` and `X-W-DOI-SHARED-UNCORROBORATED`. Reason: a namespace disagreement must always be visible in the reason codes. If a DOI side-conflict or uncorroborated row came first, the outcome would still be CONFLICT, but `ARXIV_DISJOINT` or `ARXIV_SHARED` and `ID_NAMESPACES_DISAGREE` would never be written. That would be hidden ambiguity.
2. Next come the five MS §3.1 DOI rows, unchanged and in MS order.
3. When neither DOI flag is present, `DOI_ABSENT` is added as in MS, and the arXiv rows are evaluated in table order: side conflict, then uncorroborated, then version-ambiguous, then shared, then the two disjoint rows. An arXiv row's codes follow `DOI_ABSENT`.
4. The successor must extend MS §3.1's side-conflict code rule to the new rows. When a pair has a side conflict, `SIDE_ID_CONFLICT` is written exactly once, as the last code of part (2). It follows the codes of a cross-check row or an arXiv disjoint row. It is already the last code of `X-W-ARXIV-SHARED-SIDE-CONFLICT`.

When a DOI row decides, an agreeing arXiv value adds nothing: there is no `ARXIV_SHARED` code on a DOI-decided pair. When both identifiers disagree (`doiDisjoint` = 1 and `arxivDisjoint` = 1), the DOI disjoint rows decide. The placement examples in §5.1.1 fix the expected codes.

| Proposed rule ID | Condition (MS §0.1 notation; "side conflict" as MS §3.1) | Outcome | Reason codes |
|---|---|---|---|
| `X-W-DOI-SHARED-ARXIV-DISJOINT` | First row of tier 1: `f.exactId.doiShared` = 1 and `f.exactId.arxivDisjoint` = 1, with or without a side conflict | CONFLICT | `DOI_SHARED`, `ARXIV_DISJOINT`, `ID_NAMESPACES_DISAGREE` |
| `X-W-DOI-DISJOINT-ARXIV-SHARED` | Second row of tier 1: `f.exactId.doiDisjoint` = 1 and `f.exactId.arxivShared` = 1, with or without a side conflict | CONFLICT | `DOI_DISJOINT`, `ARXIV_SHARED`, `ID_NAMESPACES_DISAGREE` |
| (the five DOI rows of MS §3.1) | As MS, in MS order | As MS | As MS |
| `X-W-ARXIV-SHARED-SIDE-CONFLICT` | DOI rows did not decide; `f.exactId.arxivShared` = 1 and a side conflict | CONFLICT | `ARXIV_SHARED`, `SIDE_ID_CONFLICT` |
| `X-W-ARXIV-SHARED-UNCORROBORATED` | `f.exactId.arxivShared` = 1, no side conflict, and (the TITLE group is −40, or `W ≤ T_R`) | CONFLICT | `ARXIV_SHARED`, `ID_SAME_EVIDENCE_DIFFERENT` |
| `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` | `f.exactId.arxivShared` = 1, no side conflict, and `f.exactId.doiShared` has status `MISSING_LEFT` or `MISSING_RIGHT` (exactly one side has a publisher DOI) | UNRESOLVED | `ARXIV_SHARED`, `ARXIV_VERSION_AMBIGUOUS` |
| `X-W-ARXIV-SHARED` | `f.exactId.arxivShared` = 1, otherwise | ACCEPTED | `ARXIV_SHARED` |
| `X-W-ARXIV-DISJOINT-CONTRADICTED` | `f.exactId.arxivDisjoint` = 1 and `W ≥ T_L` | CONFLICT | `ARXIV_DISJOINT`, `ID_DIFFERENT_EVIDENCE_SAME` |
| `X-W-ARXIV-DISJOINT` | `f.exactId.arxivDisjoint` = 1, otherwise | REJECTED | `ARXIV_DISJOINT` |
| (none) | Neither arXiv flag present | not decided; add `ARXIV_ABSENT`, go to tier 2 | — |

Requirements on the successor:
- `W` reads no `exactId.arxiv*` feature, so tier 1 compares identifier evidence with bibliographic evidence, as MS §2 does for DOI.
- An arXiv disagreement is never silently accepted, matching SD-3.
- **`X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` stays UNRESOLVED until the human decides OQ-EI-1** (is an arXiv preprint and its published version one WORK?). Only that decision can turn it into ACCEPTED or REJECTED, and only through a further scoring label and gold-set evaluation.
- Every `T_*` and group value is MS's or the successor's, and it must be justified by evaluation, not chosen to look good.
- The successor must adopt the placement above, or state a different placement together with its reason-code consequences. Either way, the choice is reviewed before acceptance.

#### 5.1.1 Placement examples (synthetic; reason codes of part (2) only)

| # | `doiShared` / `doiDisjoint` | `arxivShared` / `arxivDisjoint` | Other | Deciding row | Outcome | Part (2) codes, in order |
|---|---|---|---|---|---|---|
| PL1 | 1 / 0 | 0 / 1 | side conflict | `X-W-DOI-SHARED-ARXIV-DISJOINT` | CONFLICT | `DOI_SHARED`, `ARXIV_DISJOINT`, `ID_NAMESPACES_DISAGREE`, `SIDE_ID_CONFLICT` |
| PL2 | 1 / 0 | 0 / 1 | no side conflict; TITLE group −40 | `X-W-DOI-SHARED-ARXIV-DISJOINT` | CONFLICT | `DOI_SHARED`, `ARXIV_DISJOINT`, `ID_NAMESPACES_DISAGREE` |
| PL3 | 0 / 1 | 1 / 0 | side conflict | `X-W-DOI-DISJOINT-ARXIV-SHARED` | CONFLICT | `DOI_DISJOINT`, `ARXIV_SHARED`, `ID_NAMESPACES_DISAGREE`, `SIDE_ID_CONFLICT` |
| PL4 | 1 / 0 | 1 / 0 | side conflict | `X-W-DOI-SHARED-SIDE-CONFLICT` | CONFLICT | `DOI_SHARED`, `SIDE_ID_CONFLICT` |
| PL5 | 0 / 1 | 0 / 1 | `W` < `T_L` | `X-W-DOI-DISJOINT` | REJECTED | `DOI_DISJOINT` |
| PL6 | both absent | 1 / 0 | side conflict | `X-W-ARXIV-SHARED-SIDE-CONFLICT` | CONFLICT | `DOI_ABSENT`, `ARXIV_SHARED`, `SIDE_ID_CONFLICT` |
| PL7 | `MISSING_LEFT` | 1 / 0 | no side conflict; TITLE group −40 | `X-W-ARXIV-SHARED-UNCORROBORATED` | CONFLICT | `DOI_ABSENT`, `ARXIV_SHARED`, `ID_SAME_EVIDENCE_DIFFERENT` |
| PL8 | `MISSING_RIGHT` | 1 / 0 | no side conflict; corroborated | `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` | UNRESOLVED | `DOI_ABSENT`, `ARXIV_SHARED`, `ARXIV_VERSION_AMBIGUOUS` |
| PL9 | `MISSING_BOTH` | 1 / 0 | no side conflict; corroborated | `X-W-ARXIV-SHARED` | ACCEPTED | `DOI_ABSENT`, `ARXIV_SHARED` |
| PL10 | `MISSING_BOTH` | 0 / 1 | side conflict; `W` < `T_L` | `X-W-ARXIV-DISJOINT` | REJECTED | `DOI_ABSENT`, `ARXIV_DISJOINT`, `SIDE_ID_CONFLICT` |

Notes:
- **PL1 and PL2.** Under the D1 wording ("before `X-W-DOI-SHARED`"), these pairs could have been decided by the DOI side-conflict or uncorroborated row, and the arXiv codes would have been lost. That is the ambiguity B8 named.
- **PL10.** As MS §3.1 for DOI, a disjoint identifier with a side conflict is still decided by its disjoint row, and `SIDE_ID_CONFLICT` follows the row's codes. Whether the successor keeps REJECTED here, as MS does for `X-W-DOI-DISJOINT`, is its own choice, made under SD-3.

### 5.2 `semantic-scholar-paper` and `semantic-scholar-corpus`: supporting evidence only

- They never decide tier 1 and never ACCEPT alone, in any combination with each other or with `repository-url`.
- Reason: both are an aggregator's own cluster identifiers, like `openalex-work`, which MS also gives no tier-1 role. Semantic Scholar merges and splits clusters, and merges preprints with published versions. No acquired source carries them.
- A successor may add at most a bounded positive contribution from `exactId.s2PaperShared` = 1 or `exactId.s2CorpusShared` = 1 to `W`, with its value justified by evaluation.
- **Disagreement is never negative evidence.** The annex therefore defines no `…Disjoint` flag for them (EI-PC-8).

### 5.3 `repository-url`: supporting evidence only

- It never decides tier 1, never ACCEPTs alone, and enters no blocking key (§8 item 6).
- A successor may add at most a bounded positive contribution from `exactId.repositoryShared` = 1.
- **Disagreement is never negative evidence:** works have several repositories, and repositories are renamed, moved and forked. The annex defines no `repositoryDisjoint` flag (EI-PC-8).
- A shared repository between two different works is common (a tool and its follow-ups), so the successor must not treat it as stronger than shared-venue evidence without evaluation.

## 6. Source fields that would carry each namespace

"Acquired samples" means the DBLP, OpenAlex, Crossref and ORCID samples inventoried in record `813`. **None of the three identifiers occurs in any acquired sample** (record `813`, quoted in order `809`). Every supported case is therefore reachable only through synthetic tests until a new acquisition is authorized.

| Source, field | Role | Namespaces it could carry | Read under `exact-identifier-v2` | Slice change needed | In acquired samples |
|---|---|---|---|---|---|
| DBLP `ee` (all, including `type="oa"`) and `url`, stored by J01 as `WorkRecord.sourceUrls[j]` | Self (curated electronic edition of this record) | `arxiv` (abs, pdf, arXiv DataCite DOI), `semantic-scholar-*` (rare), `repository-url` (DBLP `data` and software records) | Yes, through the router of §4, path `sourceUrls[j]` | **None.** J01 already stores every `ee` and `url` token in `sourceUrls` (`JOBS.md` J01 reject 14, `SOURCE_URL_NOT_TOKEN`) | Not observed (record `813`) |
| DBLP record key (for example `journals/corr/abs-2101-00001`) and `<journal>CoRR</journal>`, `<volume>abs/…</volume>` | Self | `arxiv` by derivation | **No** (EI-PC-9): an identifier is never derived from a key or a volume string | — | — |
| `WorkRecord.arxivId` | Self, dedicated | `arxiv` | Yes, path `arxivId`, dedicated context, if a future slice fills it | Every producer writes None today (J01, J02 OpenAlex and Crossref). This label does **not** require filling it | Always None |
| OpenAlex `doi`, `ids.doi` | Self | `arxiv` via §4 step 1a; `repository-url` via step 1b | Yes, through the router | None for the routing itself; it acts on existing `doi` assertions at J03 | Not observed (record `813`) |
| OpenAlex `ids.<other>` | Self | None today (OpenAlex `ids` has no arXiv or Semantic Scholar key) | Stays `openalex-ids-other`, no normalized value | — | — |
| OpenAlex `locations[k].landing_page_url`, `locations[k].pdf_url` | Self (OpenAlex asserts the location is this work) | `arxiv`, `repository-url` (Zenodo), rarely `semantic-scholar-*` | Yes, link context, path `locations[k].landing_page_url` or `.pdf_url`. A DOI there is routed by §4 steps 1a and 1b, or counted `LOCATION_URL_DOI_NOT_OBSERVED`; it is **never a `doi` observation** (D4, N1) | **Yes:** the proposed OpenAlex slice label `openalex-slice-v3`, one slice shared with `candidate-features-v3.md`, which requests and reads `locations` (this file) and `referenced_works` (that file); see §8 item 3. Today only `primary_location.source` is read (v2) | Not observed (record `813`) |
| OpenAlex `primary_location.*_url`, `best_oa_location.*_url` | Self; by OpenAlex's model, copies of `locations` members | As above | **No**: counted only, to avoid double observations (EI-PC-10; `dataset-engineer` verifies that both are always members of `locations`, OQ-EI-4) | — | — |
| Crossref `relation.<type>[k]` with `id-type` `arxiv`, `doi` or `uri` (for example `has-preprint`, `is-supplemented-by`) | **Related** record, not this record | `arxiv`, `repository-url` | **No** (EI-PC-7): a relation names another record. A successor could define a related-identifier record; this label does not | Would need `crossref-slice-v2` (today `relation` is not requested) | Not requested |
| Crossref `link[k].URL` | Full-text delivery URL | Rarely `arxiv` | **No**: a delivery URL is not an identifier assertion | Would need `crossref-slice-v2` (today `link` is not requested) | Not requested |
| Crossref `DOI` | Self (the record anchor) | `arxiv`/`repository-url` via §4 only if Crossref ever held a DataCite DOI, which it does not | Yes, through the router | None | Never routed |
| ORCID works listing external IDs | Researcher-claimed, per `orcid-works-listing-v1.md` | `arxiv` (`external-id-type` `arxiv`) | **No** in this label: ORCID claims are a separate role (`ORCID_CLAIMS`) with their own policy | — | Not used |

## 7. Feature annex (for a features label that consumes an `exact-identifier-v2` run)

### 7.1 Value sets

From the bound identifier run's J03 `observations`, as `candidate-features-v1.md` §2.6:
- `AX(w)`: the distinct `arxiv` normalized values observed on work `w`;
- `SP(w)`, `SC(w)`: the distinct `semantic-scholar-paper` and `semantic-scholar-corpus` values;
- `RU(w)`: the distinct `repository-url` values.

`DX(w)` excludes the routed prefixes (§4) and is drawn from v1's `doi` sources only, so no OpenAlex location value enters it (D4, N1). `WIDV(w)` is **unchanged**: it stays the `doi` and `openalex-work` pairs, unless a blocking-key successor widens it (§8 item 6).

### 7.2 Entries (WORK pairs only; kinds and statuses as `candidate-features-v1.md` §1)

| Name | Kind | Allowed statuses | Definition |
|---|---|---|---|
| `exactId.arxivDisjoint` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | MISSING by side when the side's `AX` is empty. Otherwise 1 when `AX(L) ∩ AX(R)` is empty, else 0 |
| `exactId.arxivShared` | FLAG | as above | As above, with 1 when `AX(L) ∩ AX(R)` is non-empty, else 0. When both are present, `arxivShared + arxivDisjoint = 1` |
| `exactId.repositoryShared` | FLAG | as above | MISSING by side when `RU` is empty. Otherwise 1 when `RU(L) ∩ RU(R)` is non-empty, else 0. **0 is not negative evidence** |
| `exactId.s2CorpusShared` | FLAG | as above | As `repositoryShared`, on `SC` |
| `exactId.s2PaperShared` | FLAG | as above | As `repositoryShared`, on `SP` |

Name order is checked: `exactId.arxivDisjoint` < `exactId.arxivShared` < `exactId.conflictsLeft` < … < `exactId.doiShared` < `exactId.repositoryShared` < `exactId.s2CorpusShared` < `exactId.s2PaperShared`. No name contains a banned word of `candidate-features-v1.md` §8.

**`exactId.conflicts*` (`C(x)`) do not widen by themselves (D2, B3).** `candidate-features-v1.md` §2.7 defines the S, K and M scopes, and its last bullet lists the namespaces whose observations are used: exactly `doi`, `openalex-work`, `orcid` and `openalex-author`. Two things stop the new conflicts from reaching `C(x)` without new text:
- A K-scope test ("`x` has an observation of the conflict's (`namespace`, `normalizedValue`)") over that list cannot see an `arxiv` or `semantic-scholar-*` K conflict, because the subject's observations in those namespaces are not among the observations used.
- An `exact-identifier-v2` run publishes `exact-identifier-conflict-v2` and `-observation-v2` records (§8 item 2), which the v1-era text does not name.

The S row reads no observation, but it reads the conflict records, so the second point applies to S as well. **Any successor features label that binds an `exact-identifier-v2` run must therefore restate §2.7 in full:**
- the scope table, unchanged in meaning, over the `-v2` conflict and observation records;
- the observation-namespace list over all eight indexable namespaces of §3.1 (the four of v1, plus `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus` and `repository-url`);
- a statement that the new namespaces carry S and K conflicts and no M conflict, and that `repository-url` carries no conflict at all (§3.4). Its observations are listed for completeness and contribute no conflict.

Only that restatement brings the S and K conflicts of `arxiv`, `semantic-scholar-paper` and `semantic-scholar-corpus` into `C(x)`. A label that does not restate it either counts no v2-namespace conflict, which is silent loss of a visible conflict, or must refuse an `exact-identifier-v2` run. The frozen §2.7 text is not reinterpreted.

### 7.3 Relation to `candidate-features-v3`

`candidate-features-v3.md` (DRAFT) is written so that it can be adopted **without** this label. If the human accepts this label before v3 is accepted, the five entries above are inserted into v3's WORK catalog in name order by a DRAFT revision of v3, before v3's acceptance, together with the restatement of `candidate-features-v1.md` §2.7 that §7.2 requires. Otherwise they need their own features label. Either way, the human chooses (OQ-EI-5). No MENTION entry is added.

## 8. What adoption would require

Each item is required. None is authorized by this file.

1. **Human acceptance** of this file (Status row edit; acceptance record with the resulting SHA-256), after an `entity-resolution-engineer` self-consistency pass and `code-reviewer` review.
2. **Core contracts (domain-engineer, both build variants, ER consult review):**
   - `IdentifierNamespace` gains `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus` and `repository-url`. `SourceAssertions.scala` says a new member needs a new schema version, so this needs `source-identifier-assertion-v2`.
   - New schema versions `exact-identifier-observation-v2`, `exact-identifier-group-v2` and `exact-identifier-conflict-v2`, whose namespace domain widens. The observation adds the routed-origin members of §4: origin namespace and the routed namespace, with the meaning that §4 "Origin namespace `doi`" fixes (D5). The `-v1` codecs, IDs and bytes are unchanged and still read `-v1` lines only.
   - `SourceIdentifierNormalization` version `source-identifier-normalization-v2` implementing §2. The v1 object and its `Version` string are unchanged.
   - The router of §4, `ExactIdentifierRules` successor tables (indexable set, conflict `applies`, WORK_FIELD paths `sourceUrls[j]` and `arxivId` for the new namespaces), and the vectors of §11 as tests.
3. **J02 (hadoop-engineer):**
   - OpenAlex: a new slice label, proposed `openalex-slice-v3`, reading `locations[k].landing_page_url` and `.pdf_url` and writing them as `source-identifier-assertion-v2` assertions in a link context. `openalex-slice-v1` and `-v2` stay byte-identical and producible.
   - **One shared slice proposal (D3, F3).** `openalex-slice-v3` is one proposal shared by this file and `candidate-features-v3.md` §11 item 2. It requests and reads **both** field groups: `locations[k].landing_page_url` and `.pdf_url` for this label, and `referenced_works` for `candidate-features-v3`. Each label reads only its own fields from a run of that slice, so neither label's semantics depends on the other. If, when `hadoop-engineer` authors the slice, only one of the two DRAFTs has been accepted, the slice may read only that DRAFT's fields under the name `openalex-slice-v3`. The other DRAFT then names its own later slice label (`openalex-slice-v4`) in a further DRAFT revision before its acceptance. Two different slices never share one label.
   - Crossref: no change is required by this label.
   - J01: no change is required (EI-PC-9; `sourceUrls` already holds `ee`/`url`).
4. **J03/J04 (hadoop-engineer):** an identifier run labelled `exact-identifier-v2`, with the router of §4, the eligibility of §3 and the v2 record schemas. Its counters gain `NOT_NORMALIZED_<NS>` for the new namespaces, `NOT_NORMALIZED_ARXIV_DOI`, `NOT_NORMALIZED_ZENODO_DOI`, `DBLP_LINKS_UNCLASSIFIED`, `LOCATION_URL_UNCLASSIFIED` and `LOCATION_URL_DOI_NOT_OBSERVED` (D4). `NOT_NORMALIZED_DOI` keeps its v1 meaning exactly: it counts every step-1 fall-through that stops, that is, every dedicated DOI field value and every DOI-shaped DBLP link value with no v1 normalized form (§4, D3, D4). `LOCATION_URL_DOI_NOT_OBSERVED` counts every DOI-shaped OpenAlex location value that steps 1a and 1b do not decide, with or without a v1 normalized form (§4, D4). `exact-identifier-v1` runs stay producible and byte-identical.

   **The R3 cross-check under v2 (D5, F1).** v1's J03 enforces J01's R3 rule one way (`JOBS.md` J03 "Observation rules", R3 cross-check; `IdentifierObservations.scala` lines 278–289): for a DBLP work, `doi = Some(d)` implies that the work's DOI keys are exactly `{d}`, and two or more DOI keys imply `doi = None`; a violation is FAILED `DBLP_DOI_INCONSISTENT`. J01 is unchanged under this label (item 3), so a DBLP work whose only DOI link is an arXiv or Zenodo DOI still has `doi = Some(d)` with a routed `d`, while its v2 `doi` keys are `{}` (R1, R3, R4, R5, R8; XC1 to XC5). **A v2 J03 that kept v1's check over v2 `doi` keys would therefore FAIL the whole run on such a work.** A v2 J03 applies this check instead:
   - **The step-1 DOI set `DS(w)`.** For a DBLP work `w`, `DS(w)` is the set of distinct `d` that §4 step 1 obtains from the work's `sourceUrls[j]` values: every `d` with `SourceIdentifierNormalization.normalize(doi, sourceUrls[j])` = `Some(d)` under `source-identifier-normalization-v1`, whether step 1a, 1b or 1c then applies. By §4's step-1 condition, `DS(w)` is exactly the set of DOI keys that an `exact-identifier-v1` J03 observes on `w`. The mapper computes it at step 1 from the raw values; no observation record needs to carry `d`.
   - **The check (normative), one way only, as v1:** (i) `doi = Some(d)` implies `DS(w) = {d}`; (ii) `|DS(w)| ≥ 2` implies `doi = None`. A violation is FAILED `DBLP_DOI_INCONSISTENT`, v1's reason, unchanged in name and meaning. `doi = None` imposes nothing.
   - **Effect.** Because `DS(w)` is v1's key set, a v2 run fails this check on exactly the records on which a v1 run over the same input fails it. v2 adds no failure and removes none.
   - **What the v2 keys must then be.** These follow from (i) and §4 and need no further check. When `doi = Some(d)`:
     - `d` starts with `10.48550/arxiv.`: the v2 `doi` keys of `w` are `{}`. Every observation of `w` with origin namespace `doi` (§4, "Origin namespace") is `(arxiv, a)` with `a` = `normalize(arxiv, r)` of §4 step 1a, `r` being `d` without the prefix. If that normalization gives no value, `w` has no such observation, and `NOT_NORMALIZED_ARXIV_DOI` is counted once for each `sourceUrls[j]` value whose step-1 value is `d`;
     - `d` starts with `10.5281/zenodo.`: the v2 `doi` keys are `{}`. Every observation with origin namespace `doi` is `(repository-url, https://zenodo.org/records/N)` when `d` is `10.5281/zenodo.N` under the Zenodo grammar. Otherwise there is none, and `NOT_NORMALIZED_ZENODO_DOI` is counted once for each such value;
     - any other `d`: the v2 `doi` keys are exactly `{d}`, and `w` has no observation with origin namespace `doi` and no routed counter.
     Two or more v2 `doi` keys imply `|DS(w)| ≥ 2`, so they imply `doi = None`. `arxiv` and `repository-url` observations made at steps 2 to 4 (for example the `arxiv.org/abs` link of R8) are not constrained by the check. An `arxiv` value there that differs from the routed value is an `arxiv` S conflict, visible as a DBLP multi-DOI work is under v1. Two `repository-url` values are simply two values, with no conflict (§3.4).
   - **A check over v2 `doi` keys alone is not conforming.** "Routed `d` requires `{}`, any other `d` requires `{d}`" is implied by the check, but it is weaker than v1's: it would pass XC8, XC9 and XC10 (§11.6), which v1 fails. The check must be stated over `DS(w)`.
   - **Vectors.** XC1 to XC12 (§11.6) are J03-level tests for `hadoop-engineer` at adoption. They are not core normalizer tests.
5. **Downstream gates that pin `exact-identifier-v1` must be widened explicitly, or a v1 run kept beside the v2 run:**
   - J05i refuses any other label (`JOBS.md` J05i "Mapper checks", `UNSUPPORTED_UPSTREAM_POLICY`).
   - RR decodes OBS and GRP under `exact-identifier-observation-v1` and `-group-v1` (X-7). An RR successor, or a J11 bound to a separate `exact-identifier-v1` run, is required.
   - The frozen evaluation is bound to v1 runs and is not touched.
6. **Blocking:** a blocking-key successor (for example `blocking-key-v3`) if `arxiv` (and optionally `semantic-scholar-*`) should **create** candidate pairs, with a new key family over `AX`. `repository-url` must enter no key (§5.3). Without it, the new namespaces only describe pairs that other keys form.
7. **Features:** a features label containing §7.2 (OQ-EI-5) **and restating `candidate-features-v1.md` §2.7 over the widened namespace set and the `-v2` record schemas, as §7.2 requires**. Without that restatement, the label must refuse an `exact-identifier-v2` run.
8. **Scoring:** a new scoring label, for example `match-scoring-v2`, that restates §5 as rules, with its own rule IDs, reason codes, `inputDigest` fields and threshold-set label. It also fixes the tier-1 placement of §5.1 (or states a reviewed alternative) and extends the side-conflict code rule to the new rows. It must not be adopted with OQ-EI-1 open except with `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` = UNRESOLVED.
9. **Evaluation:** a gold-set evaluation of the successor under an evaluation label that is not `er-evaluation-v1`'s frozen held-out run. Precision, recall, F1, coverage and unresolved rate must be reported against `match-scoring-v1` on the same pairs. Because no acquired sample carries the new namespaces, this needs either a new authorized acquisition or an explicit human statement that only synthetic tests support the change.
10. **Acquisition (dataset-engineer):** OpenAlex requests with `locations` selected. This order authorizes no new acquisition.
11. **Verification tasks completed:** OQ-EI-3 and OQ-EI-4, which are verification tasks, not human decisions (§12.2). Their results must be recorded, and if a list or rule changes, a further DRAFT revision of this file is needed before acceptance.

## 9. Should the OpenAlex author ID become a MENTION feature?

**No, not in this label and not in `candidate-features-v3`.** Reasons:

1. **It is unreachable on every real pair.** Under P1 every candidate is DBLP × OpenAlex. DBLP carries no OpenAlex author ID (`candidate-features-v1.md` §5), so a feature such as `exactId.openalexAuthorShared` would be `MISSING_LEFT` or `MISSING_RIGHT` on every real pair. It would add a catalog entry that measures nothing on the data this project evaluates.
2. **It is a provider's resolution output, not an asserted identifier.** OpenAlex author IDs come from OpenAlex's own algorithmic author disambiguation. Equality imports OpenAlex's merges, including its over-merges, into a pair decision. That conflicts with the law "prefer abstaining to over-merging". A difference is often an OpenAlex split, so it is not reliable negative evidence either. An ORCID, by contrast, is asserted for one person and is the MENTION tier-1 namespace (MS §4.1).
3. **It already acts where it is safest, at resolution time, and only toward abstention or anchoring:**
   - RR C-5 `TWO_OPENALEX_AUTHOR_IDS` blocks a component that carries two distinct values (abstain);
   - RR C-7 blocks an anchor value shared across components;
   - RR S-4 uses it as the researcher-ID anchor (E6.1-A).
   A pair feature would let it push pairs *toward* acceptance before those checks run.
4. **What would change the answer.** A pairing that forms OpenAlex × OpenAlex MENTION pairs (not P1), together with gold-set evidence on such pairs, could justify a successor flag `exactId.openalexAuthorShared` (FLAG, MISSING by side when a side has no `openalex-author` value). It would be usable **only to block ACCEPT when it is 0 against a shared ORCID (route to CONFLICT)**, and never to ACCEPT. That is a separate label and a human decision.

## 10. What does not change, and residual risks

**Unchanged, byte for byte and in meaning:** every file pinned in "Written against" and every label named in Status. Specifically:
- `exact-identifier-v1` runs keep their namespaces, their DOI handling, including the arXiv and Zenodo DOIs that v1 observes as `doi`, and their conflicts;
- `blocking-key-v1`/`-v2` keys, `candidate-features-v1`/`-v2` values and `match-scoring-v1` decisions are unchanged;
- freeze `2ccedbb5` and the published held-out report are unchanged;
- `WorkRecord` and its `arxivId` member are unchanged;
- (D4, N1) the sources of `doi` observations are unchanged: a v2 run observes `doi` from DBLP links and the dedicated DOI fields only, as v1 does, minus the routed prefixes, and never from an OpenAlex location.
- (D5, F1) the outcome of J03's R3 cross-check is unchanged: a v2 run checks it over the step-1 DOI set `DS(w)`, which is v1's DOI key set, so it fails on exactly the records on which a v1 run fails (§8 item 4, §11.6).

A v2 identifier run is a different run with a different label. It never relabels or rewrites a v1 run.

Residual risks:
- **R-EI-1. No real-data support.** No acquired record exercises any new namespace (record `813`). Every case is synthetic until an authorized acquisition. The gain in recall or coverage is unknown and must not be claimed.
- **R-EI-2. K conflicts on `arxiv` cost coverage.** DBLP records that list the same arXiv `ee` as their CoRR twin become side-conflicted, so no tier accepts them. This is intended abstention. Its size must be measured before adoption.
- **R-EI-3. DOI routing removes keys.** A work whose only DOI is a Zenodo DOI loses its tier-1 DOI key under v2. That is an abstention, not a merge, and it is measured by comparing v1 and v2 runs on the same input.
- **R-EI-4. The closed lists** (old-style archives, reserved segments) come from the policy owner's knowledge and need verification (OQ-EI-3, a verification task, §12.2). A missing archive causes refusal, which is abstention, never a merge.
- **R-EI-5. GitLab and Bitbucket case.** Keeping case on a host that may be case-insensitive yields missed agreement only, which §5.3 makes non-evidence.
- **R-EI-6 (D4, N1). Location DOIs are not observed.** A publisher DOI that appears only in an OpenAlex location, and not in the work's `doi` or `ids.doi`, gives no `doi` observation, so any agreement or disagreement it would show is unused. That is abstention, never a merge. Its size is the `LOCATION_URL_DOI_NOT_OBSERVED` counter, which must be measured before adoption. Observing location DOIs would widen `doi` beyond v1's sources and would need its own human decision (EI-PC-11).

## 11. Synthetic normalizer vectors (for `domain-engineer` tests)

**Every value is synthetic.** "D" is a dedicated context and "L" a link context. "→ none" means refused, with no observation.

### 11.1 `arxiv`

| # | Context | Raw | Result | Reason |
|---|---|---|---|---|
| A1 | D | `2101.00001` | `2101.00001` | new-style, 5 digits |
| A2 | D | `2101.00001v3` | `2101.00001` | version dropped |
| A3 | D | `arXiv:2101.00001v2` | `2101.00001` | prefix |
| A4 | D | `ARXIV:2101.00001` | `2101.00001` | prefix case-insensitive |
| A5 | L | `https://arxiv.org/abs/2101.00001v1` | `2101.00001` | abs URL |
| A6 | L | `http://arxiv.org/pdf/2101.00001v1.pdf` | `2101.00001` | pdf URL with `.pdf` |
| A7 | L | `https://export.arxiv.org/abs/0704.0001` | `0704.0001` | first new-style month, 4 digits |
| A8 | L | `https://arxiv.org/abs/2101.00001/` | `2101.00001` | one trailing `/` |
| A9 | D | `1412.9999` | `1412.9999` | last 4-digit month |
| A10 | D | `0704.00001` | none | 5 digits before `1501` |
| A11 | D | `1501.0001` | none | 4 digits from `1501` |
| A12 | D | `0703.0001` | none | new-style before `0704` |
| A13 | D | `2113.00001` | none | month 13 |
| A14 | D | `2101.00000` | none | all-zero number |
| A15 | D | `2101.00001v0` | none | version 0 |
| A16 | D | `2101.00001v01` | none | leading zero in version |
| A17 | D | `hep-th/9901001` | `hep-th/9901001` | old-style |
| A18 | D | `math.GT/0309136` | `math/0309136` | class dropped |
| A19 | D | `arXiv:hep-th/9901001v2` | `hep-th/9901001` | prefix, version dropped |
| A20 | L | `https://arxiv.org/abs/hep-th/9901001` | `hep-th/9901001` | old-style abs URL |
| A21 | D | `HEP-TH/9901001` | `hep-th/9901001` | archive folded |
| A22 | D | `foo-bar/9901001` | none | unknown archive |
| A23 | D | `hep-th/0704001` | none | old-style after `0703` |
| A24 | D | `hep-th/9107001` | none | old-style before `9108` |
| A25 | D | `hep-th/9901000` | none | `NNN` = `000` |
| A26 | L | `https://arxiv.org/abs/2101.00001?context=cs` | none | query |
| A27 | L | `https://arxiv.org/abs/2101.00001#v2` | none | fragment |
| A28 | L | `https://arxiv.org/a/smith_j_1` | none | author page |
| A29 | L | `https://ar5iv.labs.arxiv.org/html/2101.00001` | none | other host |
| A30 | L | `arXiv:2101.00001` | none | prefixed form in a link context |
| A31 | D | ` 2101.00001` | none | whitespace |
| A32 | D | `arXiv: 2101.00001` | none | space after prefix |
| A33 | D | `10.48550/arXiv.2101.00001` | none | DOI text offered directly to `arxiv` |
| A34 | L | `https://arxiv.org/abs/2101.00001//` | none | two trailing `/` |
| A35 | D | `math.GTX/0309136` | none | class not two letters |
| A36 (D3) | L | `https://arxiv.org/ABS/2101.00001` | none | path literal `/abs/` is case-sensitive (§1, I1) |
| A37 (D3) | L | `https://arxiv.org/pdf/2101.00001.PDF` | none | the `.pdf` suffix is case-sensitive (§1, I1) |

### 11.2 Router (§4)

| # | Source, context | Raw | Observation(s) | Counter |
|---|---|---|---|---|
| R1 | DBLP `sourceUrls[0]` | `https://doi.org/10.48550/arXiv.2101.00001` | `(arxiv, 2101.00001)` only, no `doi` | — |
| R2 | OpenAlex `doi` | `https://doi.org/10.48550/arxiv.hep-th/9901001` | `(arxiv, hep-th/9901001)` only | — |
| R3 | DBLP `sourceUrls[0]` | `https://doi.org/10.48550/arXiv.2101.0001` | none | `NOT_NORMALIZED_ARXIV_DOI` (4 digits after `1501`) |
| R4 | DBLP `sourceUrls[1]` | `https://doi.org/10.5281/zenodo.9000001` | `(repository-url, https://zenodo.org/records/9000001)` only, no `doi` | — |
| R5 | DBLP `sourceUrls[1]` | `https://doi.org/10.5281/zenodo.09000001` | none | `NOT_NORMALIZED_ZENODO_DOI` |
| R6 | DBLP `sourceUrls[0]` | `https://doi.org/10.9999/SYN.0001` | `(doi, 10.9999/syn.0001)` | — (v1 behaviour) |
| R7 | DBLP `sourceUrls[2]` | `https://example.org/paper.pdf` | none | `DBLP_LINKS_UNCLASSIFIED` |
| R8 | DBLP work with `sourceUrls` = [`https://arxiv.org/abs/2101.00001`, `https://doi.org/10.48550/arXiv.2101.00001`] | — | two observations of `(arxiv, 2101.00001)` on one subject, from two paths; one distinct value, so **no** S conflict | — |
| R9 | OpenAlex `locations[1].landing_page_url` | `http://arxiv.org/abs/2101.00001v2` | `(arxiv, 2101.00001)` | — |
| R10 | OpenAlex work with `doi` `10.9999/syn.0002` and `locations[1].landing_page_url` `https://arxiv.org/abs/2101.00002` | — | `(doi, 10.9999/syn.0002)` and `(arxiv, 2101.00002)` | — |
| R11 (D2) | OpenAlex `doi` | `https://doi.org/10.9999/SYN.0003` followed by one U+0020 | `(doi, 10.9999/syn.0003)`, exactly as v1: step 1 reads the raw value under v1 rules, which trim it; §1 does not refuse it (B4) | — |
| R12 (D2) | DBLP `sourceUrls[0]` | one U+0020, then `https://doi.org/10.48550/arXiv.2101.00001` | `(arxiv, 2101.00001)` only: v1 trims in step 1, and `r` = `2101.00001` passes §1 | — |
| R13 (D2) | DBLP `sourceUrls[0]` | one U+0020, then `https://arxiv.org/abs/2101.00001` | none: not DOI-shaped, so step 1 does not take it, and it does not begin with `http://` or `https://` (§1, "Contexts") | `DBLP_LINKS_UNCLASSIFIED` |
| R14 (D3) | OpenAlex `doi` (dedicated DOI field) | `https://arxiv.org/abs/2101.00001` | none: not DOI-shaped, so step 1 does not take it, and a dedicated DOI field never reaches steps 2 to 5. No `arxiv` observation | `NOT_NORMALIZED_DOI` (not `LOCATION_URL_UNCLASSIFIED`) |
| R15 (D3) | Crossref `DOI` (dedicated DOI field) | `https://github.com/owner/repo` | none: as R14. No `repository-url` observation. **A router unit test only (D4, I-A):** J02 refuses a Crossref record whose `DOI` is not a DOI with `INVALID_ANCHOR` (`JOBS.md` J02 CROSSREF, `DOI` row), so no record brings this value to J03, as for G28 | `NOT_NORMALIZED_DOI` |
| R16 (D3) | DBLP `sourceUrls[0]` | `10.9999/` + `a` × 503 + U+0130 (512 UTF-16 units) | none: DOI-shaped, but U+0130 lower-cases to two units, so the v1 normalized value is 513 units and fails `Text.isToken`; `normalize(doi, u)` is None. Not offered to steps 2 to 5 | `NOT_NORMALIZED_DOI` (v1, 10 N4; not `DBLP_LINKS_UNCLASSIFIED`) |
| R17 (D3) | OpenAlex `ids.doi` (dedicated DOI field) | the R16 raw value | none | `NOT_NORMALIZED_DOI` |
| R18 (D3) | DBLP `sourceUrls[0]` | `10.48550/arXiv.` + `a` × 496 + U+0130 (512 UTF-16 units) | none: DOI-shaped with no v1 normalized form (513 units after lower-casing), so `d` is undefined and step 1a is never reached | `NOT_NORMALIZED_DOI` (not `NOT_NORMALIZED_ARXIV_DOI`) |
| R19 (D4, N1) | OpenAlex `locations[0].landing_page_url` | `https://doi.org/10.9999/SYN.0004` | none: v1 normalizes it to `d` = `10.9999/syn.0004`, which has no routed prefix, and step 1c observes `doi` from DBLP links and dedicated DOI fields only | `LOCATION_URL_DOI_NOT_OBSERVED` |
| R20 (D4, N1) | OpenAlex work with `doi` `10.9999/syn.0005` and `locations[0].landing_page_url` `https://doi.org/10.9999/syn.0006` | — | `(doi, 10.9999/syn.0005)` only: one `doi` value on the subject, so **no** S conflict | `LOCATION_URL_DOI_NOT_OBSERVED` (once) |
| R21 (D4, N1) | OpenAlex work with no `doi`, no `ids.doi`, and `locations[0].pdf_url` `https://doi.org/10.9999/syn.0007` | — | none: `DX` = {}, as under v1 | `LOCATION_URL_DOI_NOT_OBSERVED` |
| R22 (D4, N1) | Two OpenAlex works of one snapshot, with `doi` `10.9999/syn.0009` and `10.9999/syn.0010`, both with `locations[0].landing_page_url` `https://doi.org/10.9999/syn.0008` | — | `(doi, 10.9999/syn.0009)` on the first and `(doi, 10.9999/syn.0010)` on the second only: `10.9999/syn.0008` is observed on neither work, so **no** K conflict | `LOCATION_URL_DOI_NOT_OBSERVED` (once per work) |
| R23 (D4, N1) | OpenAlex `locations[0].landing_page_url` | `https://doi.org/10.48550/arXiv.2101.00003` | `(arxiv, 2101.00003)` only (step 1a): the same observation as `https://arxiv.org/abs/2101.00003` in that field (R9) | — |
| R24 (D4, N1) | OpenAlex `locations[1].pdf_url` | `https://doi.org/10.5281/zenodo.9000002` | `(repository-url, https://zenodo.org/records/9000002)` only (step 1b) | — |
| R25 (D4, N1) | OpenAlex `locations[0].landing_page_url` | the R16 raw value | none: DOI-shaped with no v1 normalized form, and not offered to steps 2 to 5 | `LOCATION_URL_DOI_NOT_OBSERVED` (not `NOT_NORMALIZED_DOI`, which keeps its v1 meaning) |

### 11.3 Semantic Scholar

| # | Namespace offered | Raw | Result |
|---|---|---|---|
| S1 | paper, D | `0123456789abcdef0123456789abcdef01234567` | `0123456789abcdef0123456789abcdef01234567` |
| S2 | paper, D | `0123456789ABCDEF0123456789ABCDEF01234567` | `0123456789abcdef0123456789abcdef01234567` (folded) |
| S3 | paper, D | `0123456789abcdef0123456789abcdef0123456` (39) | none |
| S4 | paper, D | `0123456789abcdef0123456789abcdef0123456g` | none (non-hex) |
| S5 | paper, L | `https://www.semanticscholar.org/paper/A-Synthetic-Title/0123456789abcdef0123456789abcdef01234567` | `0123456789abcdef0123456789abcdef01234567` |
| S6 | paper, L | `https://www.semanticscholar.org/paper/0123456789abcdef0123456789abcdef01234567` | same |
| S7 | paper, L | `https://www.semanticscholar.org/paper/x/y/0123456789abcdef0123456789abcdef01234567` | none (too many segments) |
| S8 | corpus, D | `CorpusId:9000001` | `9000001` |
| S9 | corpus, D | `corpusid:9000001` | `9000001` |
| S10 | corpus, D | `CorpusId:09000001` | none (leading zero) |
| S11 | corpus, D | `CorpusId:0` | none |
| S12 | corpus, L | `https://api.semanticscholar.org/CorpusID:9000001` | `9000001` |
| S13 | either, L | `https://www.semanticscholar.org/author/9000001` | none |
| S14 | paper, L | `https://www.semanticscholar.org/paper/0123456789abcdef0123456789abcdef01234567?utm=x` | none (query) |
| S15 | Pair: L has only `SP` = {S1 value}, R has only `SC` = {`9000001`} | — | `s2PaperShared` `MISSING_RIGHT`, `s2CorpusShared` `MISSING_LEFT`; never "different" |

### 11.4 `repository-url`

| # | Raw (link context) | Result |
|---|---|---|
| G1 | `https://github.com/Owner-1/My.Repo` | `https://github.com/owner-1/my.repo` |
| G2 | `http://www.github.com/owner/repo.git` | `https://github.com/owner/repo` |
| G3 | `https://github.com/owner/repo/` | `https://github.com/owner/repo` |
| G4 | `https://github.com/owner/repo/tree/main/sub` | none (deep link) |
| G5 | `https://github.com/owner` | none (no repository) |
| G6 | `https://github.com/topics/nlp` | none (reserved) |
| G7 | `https://github.com/-owner/repo` | none (owner grammar) |
| G8 | `https://github.com/owner/repo.git.git` | none (still ends in `.git`) |
| G9 | `git@github.com:owner/repo.git` | none (not http) |
| G10 | `https://github.com/owner/repo#readme` | none (fragment) |
| G11 | `https://github.com:443/owner/repo` | none (port) |
| G12 | `https://user@github.com/owner/repo` | none (userinfo) |
| G13 | `https://github.com/owner/repo%20x` | none (`%`) |
| G14 | `https://gitlab.com/Group/Sub/Project` | `https://gitlab.com/Group/Sub/Project` (case kept) |
| G15 | `https://gitlab.com/group/project.git` | `https://gitlab.com/group/project` |
| G16 | `https://gitlab.com/group/project/-/tree/main` | none (`-` segment) |
| G17 | `https://bitbucket.org/workspace/repo` | `https://bitbucket.org/workspace/repo` |
| G18 | `https://bitbucket.org/workspace/repo/src/master/` | none (deep path) |
| G19 | `https://zenodo.org/record/9000001` | `https://zenodo.org/records/9000001` |
| G20 | `https://zenodo.org/records/9000001` | `https://zenodo.org/records/9000001` |
| G21 | `https://zenodo.org/doi/10.5281/zenodo.9000001` | `https://zenodo.org/records/9000001` |
| G22 | `https://zenodo.org/records/09000001` | none (leading zero) |
| G23 | `https://sandbox.zenodo.org/records/1` | none (host) |
| G24 | `https://zenodo.org/badge/latestdoi/9000001` | none (path) |
| G25 | `https://GitHub.com/owner/repo` | `https://github.com/owner/repo` (host case-insensitive) |
| G26 (D2) | `https://gitlab.com/` + `a` × 245 + `/` + `b` × 247 | the same text, 19 + 245 + 1 + 247 = **512** units: accepted |
| G27 (D2) | `https://gitlab.com/` + `a` × 245 + `/` + `b` × 248 | none: normalized form 513 units; counter `NOT_NORMALIZED_REPOSITORY_URL`; never truncated |
| G28 (D2) | `https://gitlab.com/` + `a` × 245 + `/` + `b` × 247 + `.git` (raw 516 units) | `https://gitlab.com/` + `a` × 245 + `/` + `b` × 247 (512 units): the bound is on the normalized form. A normalizer unit test only: no record holds a 516-unit value (§1, "Reachability") |
| G29 (D2) | `https://github.com/Owner/Repo.GIT` | `https://github.com/owner/repo` (folded first, then `.git` removed) |
| G30 (D2) | `https://gitlab.com/group/project.GIT` | none: case kept, `.GIT` is not removed, and the last segment still ends in `.git` case-insensitively |
| G31 (D2) | `https://bitbucket.org/workspace/repo.git` | `https://bitbucket.org/workspace/repo` |
| G32 (D2) | `https://github.com/owner/repo.git/` | `https://github.com/owner/repo` (trailing `/` removed first, then `.git`) |
| G33 (D2) | `https://bitbucket.org/workspace/repo.git.git` | none (still ends in `.git`) |
| G34 (D3, I2) | `http://gitlab.com/` + `a` × 245 + `/` + `b` × 248 (raw **512** units, so a record can hold it) | none: the `https` upgrade makes the normalized form 19 + 245 + 1 + 248 = **513** units; counter `NOT_NORMALIZED_REPOSITORY_URL`; never truncated |
| G35 (D3, I1) | `https://gitlab.com/Explore/project` | none (reserved first segment, compared case-insensitively although GitLab keeps case) |
| G36 (D3, I1) | `https://bitbucket.org/DASHBOARD/repo` | none (reserved first segment, case-insensitive) |
| G37 (D3, I1) | `https://zenodo.org/Records/9000001` | none (path literal `/records/` is case-sensitive) |
| G38 (D4, N2) | `https://doi.org/10.5281/zenodo.9000001` | none: `doi.org` is not a listed host. A Zenodo DOI reaches `repository-url` only through §4 step 1b (R4), as A33 for `arxiv` |
| G39 (D4, N2) | `10.5281/zenodo.9000001`, offered directly in either context | none: a bare DOI is not a URL form (§2.3, "A Zenodo DOI offered to this normalizer") |

### 11.5 K1 fixed-point test (D3, F1)

Each row is a key of an `exact-identifier-group-v2` or `-conflict-v2` record, checked by the K1 test of §1 in the dedicated context.

| # | Namespace | Key | K1 result | Reason |
|---|---|---|---|---|
| FP1 | `arxiv` | `math/0309136` | passes: dedicated `normalize(arxiv, v)` = `Some(v)` | bare old-style form, accepted in the dedicated context only; a link-context reading would refuse it (A30) |
| FP2 | `semantic-scholar-paper` | `0123456789abcdef0123456789abcdef01234567` | passes | bare 40-hex form, dedicated only |
| FP3 | `semantic-scholar-corpus` | `9000001` | passes | bare `N` in a dedicated corpus-ID field |
| FP4 | `repository-url` | `https://gitlab.com/Group/Sub/Project` | passes | URL form, accepted in both contexts, case kept |
| FP5 | `arxiv` | `2101.00001v2` | fails | `normalize` gives `Some("2101.00001")`, not the key: a versioned value is not a normalized form |
| FP6 | `doi` | `10.48550/arxiv.2101.00001` | fails | a v1 fixed point, but a routed prefix: §4 never makes this `doi` observation under v2 (§1) |
| FP7 (D4, I-B) | `doi` | `10.5281/zenodo.9000001` | fails | a v1 fixed point, but the routed Zenodo prefix: §4 step 1b never makes this `doi` observation under v2 (§1). Depends on OQ-EI-2 (§12.1) |

### 11.6 J03 R3 cross-check (D5, F1)

Each row is one DBLP work-v1 record offered to a v2 J03, checked by §8 item 4. "J01 `doi`" is the record's `doi` member. XC1 to XC7 are records that J01's R3 rule can write. XC8 to XC11 are defect inputs that J01 never writes, because J01 populates `doi` only from exactly one distinct DOI value (`JOBS.md` J01, R3): a J03 test supplies them as hand-built synthetic work-v1 lines, since the check is defensive, and each must fail. XC12 must pass; it is shown for the one-way rule, whether or not J01 writes such a record. "Key-only check" is the non-conforming check over v2 `doi` keys alone (§8 item 4). These are J03-level vectors for `hadoop-engineer` at adoption, not core tests.

| # | J01 `doi` | `sourceUrls` | `DS(w)` | v2 `doi` keys | Other observations; counters | v2 check | Key-only check | v1 check (same record) |
|---|---|---|---|---|---|---|---|---|
| XC1 | `10.48550/arxiv.2101.00001` | [`https://doi.org/10.48550/arXiv.2101.00001`] | {`10.48550/arxiv.2101.00001`} | {} | `(arxiv, 2101.00001)`, origin `doi` (R1) | passes | passes | passes (v1 keys {`d`}) |
| XC2 | `10.48550/arxiv.2101.0001` | [`https://doi.org/10.48550/arXiv.2101.0001`] | {`10.48550/arxiv.2101.0001`} | {} | none; `NOT_NORMALIZED_ARXIV_DOI` once (R3) | **passes** (v1's check applied to v2 keys would FAIL the run here: F1) | passes | passes |
| XC3 | `10.48550/arxiv.2101.00001` | [`https://arxiv.org/abs/2101.00001`, `https://doi.org/10.48550/arXiv.2101.00001`] | {`10.48550/arxiv.2101.00001`} | {} | `(arxiv, 2101.00001)` twice: no routed origin from `sourceUrls[0]`, origin `doi` from `sourceUrls[1]`; one value, no S conflict (R8) | passes | passes | passes |
| XC4 | `10.5281/zenodo.9000001` | [`https://doi.org/10.5281/zenodo.9000001`] | {`10.5281/zenodo.9000001`} | {} | `(repository-url, https://zenodo.org/records/9000001)`, origin `doi` (R4) | passes | passes | passes |
| XC5 | `10.5281/zenodo.09000001` | [`https://doi.org/10.5281/zenodo.09000001`] | {`10.5281/zenodo.09000001`} | {} | none; `NOT_NORMALIZED_ZENODO_DOI` once (R5) | passes | passes | passes |
| XC6 | `10.9999/syn.0001` | [`https://doi.org/10.9999/SYN.0001`] | {`10.9999/syn.0001`} | {`10.9999/syn.0001`} | none (R6, v1 behaviour) | passes | passes | passes |
| XC7 | null | [`https://doi.org/10.9999/syn.0011`, `https://doi.org/10.48550/arXiv.2101.00004`] | {`10.9999/syn.0011`, `10.48550/arxiv.2101.00004`} | {`10.9999/syn.0011`} | `(arxiv, 2101.00004)`, origin `doi`. One `doi` value, so no `doi` S conflict under v2, where v1 has one (EI-PC-3) | passes ((ii) holds) | passes | passes |
| XC8 | `10.9999/syn.0012` | [`https://doi.org/10.9999/syn.0012`, `https://doi.org/10.48550/arXiv.2101.0001`] | {`10.9999/syn.0012`, `10.48550/arxiv.2101.0001`} | {`10.9999/syn.0012`} | none; `NOT_NORMALIZED_ARXIV_DOI` once | **FAILED** `DBLP_DOI_INCONSISTENT` | passes (wrongly) | FAILED |
| XC9 | `10.48550/arxiv.2101.00001` | [`https://doi.org/10.48550/arXiv.2101.00001`, `https://doi.org/10.48550/arXiv.2101.00001v2`] | {`10.48550/arxiv.2101.00001`, `10.48550/arxiv.2101.00001v2`} | {} | `(arxiv, 2101.00001)` twice, origin `doi`; one value | **FAILED** `DBLP_DOI_INCONSISTENT` | passes (wrongly) | FAILED |
| XC10 | `10.48550/arxiv.2101.00001` | [`https://arxiv.org/abs/2101.00001`] | {} | {} | `(arxiv, 2101.00001)`, no routed origin | **FAILED** `DBLP_DOI_INCONSISTENT` | passes (wrongly) | FAILED |
| XC11 | `10.9999/syn.0013` | [`https://doi.org/10.48550/arXiv.2101.00001`] | {`10.48550/arxiv.2101.00001`} | {} | `(arxiv, 2101.00001)`, origin `doi` | **FAILED** `DBLP_DOI_INCONSISTENT` | FAILED | FAILED |
| XC12 | null | [`https://doi.org/10.48550/arXiv.2101.00001`] | {`10.48550/arxiv.2101.00001`} | {} | `(arxiv, 2101.00001)`, origin `doi` | passes (one way: `doi = None` imposes nothing) | passes | passes |

On every row the v2 check and v1's check give the same result, as §8 item 4 ("Effect") states. XC12 shows the one-way rule only.

## 12. Open questions and verification tasks

**Exact vector count (D5).** §11 holds **135** synthetic vectors. 123 are core normalizer, router and K1 vectors: A1–A37 (37), R1–R25 (25), S1–S15 (15), G1–G39 (39) and FP1–FP7 (7). 12 are J03-level vectors for `hadoop-engineer` at adoption: XC1–XC12 (§11.6). D5 adds the 12 XC vectors and changes no D4 vector's raw value or result. D4 held 123 and added 10: R19–R25 (7), G38–G39 (2) and FP7 (1). No D3 vector's raw value or result changed in D4; R15 gained a unit-test-only note. D3 held 113 and added 17: A36–A37 (2), R14–R18 (5), G34–G37 (4) and FP1–FP6 (6). D2 held 96 (A 35, R 13, S 15, G 33). D1 held 85 (A 35, R 10, S 15, G 25), and record `816`'s "about 75" was wrong (record `819`, B6). No D2 vector's raw value or result changed in D3; G28 gained a reachability note only. The ten placement examples PL1–PL10 of §5.1.1 are scoring examples for a successor label and are not counted among the normalizer vectors.

### 12.1 Human decisions

- **OQ-EI-1.** Is an arXiv preprint and its published version one WORK? Until this is decided, §5.1 keeps `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` UNRESOLVED. The answer also determines whether the K conflicts of §3.3 are the intended outcome. Recommended answer: keep them distinct for now (abstain), because DBLP keeps CoRR and published records separate and the gold set was labelled without a stated version policy known to this file.
- **OQ-EI-2.** Should DOI routing (EI-PC-3) remove the Zenodo DOI from `doi`, or keep both observations? Recommended answer: remove it, as written. The alternative keeps a key that produces false `doiDisjoint` against the publisher DOI. **Dependency (D4, I-B).** A "keep both" answer removes the Zenodo half of §1's K1 addition: a `doi` key starting with `10.5281/zenodo.` would pass K1, so FP7 would change from fails to passes, and only FP6's arXiv prefix would remain. It also changes R4 and R5, which would each also observe `(doi, d)` as v1 does, and R-EI-3; a DRAFT revision would fix those rows. It changes neither R24 nor G38: a location DOI is never a `doi` observation (§4 step 1c), and the `repository-url` normalizer refuses DOI forms either way.
- **OQ-EI-5.** Insert the §7.2 annex into the DRAFT `candidate-features-v3` before its acceptance, together with the §2.7 restatement, or keep it for a later features label?

### 12.2 Verification tasks (not human decisions; D2, B6)

These IDs keep their `OQ-` prefix so that earlier references still resolve, but neither one asks the human to choose anything. Each is a factual check with a named owner. Its result is recorded, and if the check changes a list or a rule, the change is made in a further DRAFT revision of this file before acceptance (§8 item 11).

| ID | Owner | Task | Effect of a negative result |
|---|---|---|---|
| **OQ-EI-3** | `entity-resolution-engineer` | Verify each closed list against its own source (D3, I1): the old-style archive list of §2.1 and the class-drop reading of EI-PC-2 (old-style numbers are unique per archive and month, whatever the subject class) against **arXiv's** own documentation; the reserved first-segment lists of §2.3 against **each host's** own documentation (GitHub, GitLab and Bitbucket), including whether each host treats those path segments case-sensitively (R-EI-4). The policy owner could not consult that documentation while writing D1, D2 or D3 | A missing archive or segment is added or removed in a DRAFT revision. If the class-drop reading is wrong, EI-PC-2 changes to "refuse any class". The case-insensitive reserved comparison of §1 stays unless a host's documentation shows that it would refuse a real owner name, in which case a DRAFT revision states the change |
| **OQ-EI-4** | `dataset-engineer` | Confirm, from OpenAlex's documentation and from any acquired raw OpenAlex responses that include these objects, that `primary_location` and `best_oa_location` are always members of `locations` | EI-PC-10 must read them too, with de-duplication, in a DRAFT revision |

## 13. Policy choices

- **EI-PC-1.** arXiv versions are dropped. All versions of one submission are one identifier. Reason: version-level identity would make a v1-versus-v3 citation look like disagreement, and arXiv itself treats the version-less ID as the paper.
- **EI-PC-2.** The old-style subject class is dropped (`math.GT/0309136` → `math/0309136`). Reason: old-style numbers are unique per archive and month. Alternative: refuse any class, which is safer but loses common DBLP spellings. Pending OQ-EI-3.
- **EI-PC-3.** The arXiv DataCite DOIs (`10.48550/arxiv.`) and Zenodo DOIs (`10.5281/zenodo.`) are routed out of `doi`. Reason: under v1 they produce `doiDisjoint` = 1 between a preprint or software deposit and the publisher's DOI, which MS turns into REJECTED or CONFLICT for what may be one work. Routing makes the arXiv comparison explicit (§5.1) and the Zenodo comparison supporting-only (§5.3).
- **EI-PC-4.** `paperId` and `CorpusId` are separate namespaces. Reason: they cannot be mapped to each other without a lookup, and one namespace would turn "different forms" into false disagreement.
- **EI-PC-5.** Repository deep links are refused, not truncated. Reason: truncation over-merges monorepos.
- **EI-PC-6.** GitHub names are folded. GitLab and Bitbucket names keep their case. Reason: GitHub's case-insensitivity is well established. For the other two hosts, keeping case can only miss agreement, which is non-evidence, never a false merge.
- **EI-PC-7.** Only self-assertions are observed. Crossref `relation` values name another record and are not observed. Reason: treating "has-preprint X" as "is X" would equate a work with a related work, which is OQ-EI-1 decided implicitly.
- **EI-PC-8.** No `…Disjoint` flag for Semantic Scholar or repository URLs. Reason: their disagreement is not evidence (§5.2, §5.3), and a flag that exists invites use.
- **EI-PC-9.** No identifier is derived from a DBLP key, a `<volume>` or a `<journal>` string, and `WorkRecord.arxivId` need not be filled. Reason: the explicit `ee` link is DBLP's curated assertion; derivation from naming conventions is inference.
- **EI-PC-10.** OpenAlex `primary_location` and `best_oa_location` URLs are counted, not read. Reason: they duplicate `locations` members, and duplicates would only add identical observations. Pending OQ-EI-4.
- **EI-PC-11 (D4, N1).** `doi` is observed only from v1's sources, DBLP links and the dedicated DOI fields. A DOI in an OpenAlex location is routed by §4 steps 1a and 1b, or counted `LOCATION_URL_DOI_NOT_OBSERVED`, and is never a `doi` observation. Reason: observing it would widen `doi` beyond every v1 run's sources and create `doi` values, S conflicts and K conflicts that no v1 run has, which would need a new human decision. Restricting it keeps v1's `doi` behaviour, apart from the routed prefixes, and only abstains (R-EI-6). Alternative, not chosen: observe location DOIs, with full disclosure, vectors, a residual risk and a new human decision.

## 14. Change log

| Revision | Record | Change |
|---|---|---|
| D1 | `809` / `816` | First DRAFT. SHA-256 `f3a5ab4940ce8059ae2fc999ae6b52d7dc222b12458168f8264e4f0cfe72ddc8`, 421 lines. |
| D2 | `820`, answering review `819` Part B | **B3:** §7.2 no longer says the conflicts of the new namespaces enter `C(x)` "automatically". A successor features label must restate `candidate-features-v1.md` §2.7 over the eight namespaces and the `-v2` records, or refuse a v2 run. §7.3 and §8 item 7 now say the same. **B4:** §1's character refusal binds the four new namespaces only, and §4 step 1 reads the raw value under v1 rules (vectors R11–R13). **B5:** §1 adds the 512-unit refusal on the normalized form, as the last step (vectors G26–G28). §2.3 fixes the step order: trailing `/`, then GitHub folding, then one `.git` removal, then the segment grammars with case-insensitive "ends in" tests, then the length check (vectors G29–G33). §1 adds host selection, so a selected namespace's refusal counts `NOT_NORMALIZED_<NS>`. **B6:** OQ-EI-3 (owner `entity-resolution-engineer`) and OQ-EI-4 (owner `dataset-engineer`) become verification tasks (§12.2, §8 item 11). OQ-EI-1, -2 and -5 stay human decisions. The exact vector count is stated: 96 now, 85 in D1. **B8:** §5.1 places the two cross-check rows first in tier 1, before every MS §3.1 DOI row, with placement examples PL1–PL10. Also corrected: §1 cited "§8 item 5" for counters, which is now §8 item 4. B1, B2 and B7 concern `candidate-features-v3.md` only. Nothing frozen or accepted changed. |
| D3 | `825`, answering review `824` | **F1:** §1 states that the K1 fixed-point test runs in the dedicated context of each new namespace, and that a `doi` key with a routed prefix fails K1 in `-v2` records. New vectors FP1–FP6 (§11.5), one passing vector per new namespace (FP1–FP4) and two refusals (FP5, FP6). **F2:** §4 step 1 is now conditioned on the v1 `normalize(doi, u)` being `Some(d)`, not on DOI shape alone. §1 names the dedicated DOI fields (OpenAlex `doi`, `ids.doi`, Crossref `DOI`), which reach step 1 only. §4 defines the fall-through. A dedicated DOI field value that step 1 does not take, whether DOI-shaped or not, gives no observation and counts `NOT_NORMALIZED_DOI`. A DOI-shaped link value with no v1 normalized form also counts `NOT_NORMALIZED_DOI` and stops there. A non-DOI-shaped link value goes on to steps 2 to 4. §4 states the resulting outcome partition, and §8 item 4 states the `NOT_NORMALIZED_DOI` meaning. New vectors R14–R18. **F3:** `openalex-slice-v3` is one shared proposal that reads both `locations[k].*_url` (this file) and `referenced_works` (`candidate-features-v3.md`), with a stated rule if only one DRAFT is accepted when the slice is authored (§0, §6, §8 item 3). `candidate-features-v3.md` D3 says the same. **I1:** OQ-EI-3 now verifies the reserved-segment lists against each host's own documentation, not arXiv's. §1 states that path literals are case-sensitive and that reserved first segments are compared case-insensitively on every host (§2.3 repeats this). New vectors A36, A37, G35–G37. **I2:** §1 states which overflows a record can reach. New vector G34, the `http` → `https` upgrade from 512 to 513 units. G28 gains a note that it is a unit-test input only. Vector count: 113 (A 37, R 18, S 15, G 37, FP 6), up from 96. No D2 vector's raw value or result changed. F4 and I3 concern `candidate-features-v3.md` only. Nothing frozen or accepted changed. |
| D4 | `831`, answering review `830` | **N1:** restricts §4 step 1c. A `doi` observation is made only from a DBLP `sourceUrls[j]` value or a dedicated DOI field value, which are v1's `doi` sources. A DOI in an OpenAlex location is counted `LOCATION_URL_DOI_NOT_OBSERVED` (new counter, §8 item 4) and never observed as `doi`, so `DX` gains nothing under v2 (EI-PC-11). A routed location DOI (`10.48550/arxiv.`, `10.5281/zenodo.`) is still routed by steps 1a and 1b, because locations already feed `arxiv` and `repository-url` through steps 2 and 4. A DOI-shaped location value with no v1 normalized form counts `LOCATION_URL_DOI_NOT_OBSERVED`, not `NOT_NORMALIZED_DOI`, which keeps its v1 meaning. Stated in §0, §1, §3.1, §4 (step 1c, fall-through, partition, routed location DOIs, "Effect on `DX`"), §6, §7.1, §8 item 4, §10 (new unchanged bullet and R-EI-6) and §13 (EI-PC-11). New vectors R19–R25, including DOI landing pages in locations (R19–R22, R25). No new human decision. **N2:** §2.3 states that the `repository-url` normalizer refuses a Zenodo DOI given as a `doi.org` or `dx.doi.org` URL, bare or as `doi:`, by analogy with A33. New vectors G38 and G39. **I-A:** R15 is marked as a router unit test only (J02 `INVALID_ANCHOR`). **I-B:** new vector FP7 (Zenodo prefix fails K1). OQ-EI-2 notes that a "keep both" answer removes the Zenodo half of the K1 addition and changes R4, R5 and R-EI-3. Vector count: 123 (A 37, R 25, S 15, G 39, FP 7), up from 113. No D3 vector's raw value or result changed. N3 and I-C concern `candidate-features-v3.md` only. Nothing frozen or accepted changed. |
| D5 | `837`, answering review `836` | **F1:** §8 item 4 states the R3 cross-check of a v2 J03 (`JOBS.md` J03 "Observation rules"; `IdentifierObservations.scala` lines 278–289, now pinned in "Written against"). J01 is unchanged, so a DBLP work whose only DOI link is routed has `doi = Some(d)` with v2 `doi` keys `{}`, and v1's check over v2 keys would FAIL the run. The v2 check is stated over the step-1 DOI set `DS(w)`, which equals v1's DOI key set: `doi = Some(d)` implies `DS(w) = {d}`, and two or more values in `DS(w)` imply `doi = None`, FAILED `DBLP_DOI_INCONSISTENT` otherwise, one way only. So a v2 run fails on exactly the records on which a v1 run fails. The consequences for v2 keys are stated: a routed `d` (`10.48550/arxiv.`, `10.5281/zenodo.`) gives `doi` keys `{}` and only the routed value of `d`, or none with the routed counter; any other `d` gives exactly `{d}` and no routed observation. A check over v2 keys alone is stated to be non-conforming, because it passes defects that v1 fails. New J03-level vectors XC1–XC12 (§11.6). §10 gains an unchanged-outcome bullet. **I2:** §4 defines "origin namespace `doi`" as an adoption note for the observation-v2 schema: the value was recognized as a DOI at step 1 and routed by step 1a or 1b, from any input kind, location values included. It never means that a `doi` observation was made, and an observation from steps 2 to 4 has no routed origin. Vector count: 135 (123 core: A 37, R 25, S 15, G 39, FP 7; 12 J03-level: XC 12), up from 123. **No D4 vector changed:** A1–A37, R1–R25, S1–S15, G1–G39 and FP1–FP7 are byte-identical to D4, and no normalizer, K1 or router definition changed, so order `838` is unaffected. L1 and I1 concern `candidate-features-v3.md` only. Nothing frozen or accepted changed. |
