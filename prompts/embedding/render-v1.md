# Render templates `render-v1`

LOCAL PREPARATION P8-L1: not an accepted integration contract.

Implementation: `scholarchain.rag.embedding.RenderV1` in `modules/rag`. Tests:
`RenderV1Spec`.

## Purpose

`render-v1` turns one typed input into the exact text that is embedded for one of the five logical
indexes. The rendered text is descriptive semantic context only. Exact counts, paths, components,
and bridge metrics come from graph and metric stores, never from this text or from vector
similarity.

## Determinism rules

- Every template is a pure function of its typed input. No clock, locale, default charset,
  hash-map iteration order, random value, run ID, model identity, fingerprint, or policy version
  enters the text.
- Set-like lists are sorted by the ID's unsigned UTF-8 byte order (core `UnsignedUtf8`), so input
  order never changes the text. The sets are topics, institutions, coauthors, members, authors,
  representative works, the works of one path hop, and the researchers of a topic or institution
  summary.
- A collaboration path is ordered. Its researcher order is meaning, so reversing a path changes
  both the text and the logical document ID.
- Numbers are written with `Int.toString`, which is locale-free. No floating-point value is
  rendered.
- Lines are joined with one line feed (U+000A). There is no trailing line feed. An optional line
  whose value is absent or empty is omitted, never rendered blank.
- An ID is written as `Label [id]`.

## Field rules

Every label, description, and synthetic summary must meet all of these rules. Otherwise rendering
is refused with a reason:

- The value is non-null, well-formed Unicode, in NFC, and not blank.
- It contains no control character or line break, and U+0020 is its only whitespace.
- It has no leading, trailing, or repeated space.
- A label is at most 200 characters and contains no `[` or `]`.
- A description or synthetic summary is at most 1,500 characters.
- A set holds at most 64 items, and no ID repeats.
- A path has 2 to 16 distinct researchers and one non-empty work set per hop. A work that appears in
  two hops carries one label.

## Templates

`<years>` is `Active years: <startYear>-<endYear>`, which is omitted without a time window.

### Researcher profile: `researcher-profile`, index `researcher-profile-v1`

```text
Researcher profile
Researcher: <label> [<researcher ID>]
<years>
Topics: <label> [<topic ID>]; ...
Institutions: <label> [<institution ID>]; ...
Coauthors: <label> [<researcher ID>]; ...
Representative works: <title> [<work ID>]; ...
Description: <description>
```

Logical document ID: `researcher-profile:<researcher ID>`. The profiled researcher may not appear
among the coauthors.

### Collaboration community: `collaboration-community`, index `collaboration-community-v1`

```text
Collaboration community
Community: <label> [<community ID>]
<years>
Members: <label> [<researcher ID>]; ...
Topics: ...
Institutions: ...
Description: <description>
```

Logical document ID: `collaboration-community:<community ID>`. The community ID is an opaque token
because core has no community ID type, which is a pending `domain-engineer` contract. Members must
not be empty.

### Representative paper: `representative-paper`, index `paper-abstract-v1`

```text
Representative paper
Work: <title> [<work ID>]
Year: <year>
Authors: <label> [<researcher ID>]; ...
Topics: ...
Synthetic summary (not a real abstract): <synthetic summary>
```

Logical document ID: `representative-paper:<work ID>`. The summary is always labeled synthetic. In
this slice, no real abstract is ever rendered. Author order is not represented in `render-v1`.

### Collaboration path: `collaboration-path`, index `collaboration-path-v1`

```text
Collaboration path
Path: <label> [<id>] -> <label> [<id>] -> ...
<years>
Hop 1: <label> [<id>] to <label> [<id>] via <title> [<work ID>]; ...
Hop 2: ...
Description: <description>
```

Logical document ID: `collaboration-path:cp1:<32 hex>`. The 32 hex characters are the first 128
bits of SHA-256 over core `IdHash.preimage("scholarchain.p8l1.render.collaboration-path", "v1",
<researcher IDs in path order>)`.

### Topic and institution summary: `topic-institution-summary`, index `topic-institution-summary-v1`

```text
Topic and institution summary
Topic: <label> [<topic ID>]
Institution: <label> [<institution ID>]
<years>
Researchers: <label> [<researcher ID>]; ...
Description: <description>
```

At least one of topic and institution is present. Logical document ID:
`topic-institution-summary:tis1:<32 hex>`, over
`IdHash.preimage("scholarchain.p8l1.render.topic-institution-summary", "v1",
["topic=<topic ID or empty>", "institution=<institution ID or empty>"])`.

## Metadata IDs

A rendered document also carries the IDs that storage writes as filterable metadata:

| Document | `researcherIds` | `workIds` | `topicIds` | `institutionIds` | `communityIds` | time window |
|---|---|---|---|---|---|---|
| Researcher profile | the profiled researcher | representative works | topics | institutions | none | window |
| Community | members | none | topics | institutions | the community | window |
| Paper | authors | the work | topics | none | none | year to year |
| Path | path researchers, in path order | union of hop works | none | none | none | window |
| Topic and institution | researchers | none | the topic | the institution | none | window |

## Versioning

Any change to a template, a separator, a sort rule, a field rule, or a document ID formula needs a
new version label. Units carry `renderPolicyVersion = render-v1`, and so does every embedding
fingerprint, so a template change also changes the fingerprint. A run ID never enters the text.
Provenance carries the run ID and the source record.
