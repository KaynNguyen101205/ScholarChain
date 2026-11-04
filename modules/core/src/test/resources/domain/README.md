# Synthetic domain fixtures

Every file in this directory is a **synthetic fixture**. None of them is a real DBLP, OpenAlex,
ORCID, or other source record. Names, titles, keys, run IDs, and years are invented. The ORCID iD
`0000-0002-1825-0097` is the example that ORCID documents publicly, used here only because its
check character is known to be valid; its checksum was computed by the test code and independently
by the generator below, and was not re-verified against ORCID's website.

- `<record>.synthetic.golden.json`: the exact text that the codec of that record writes and reads,
  with a final newline. The files contain no `_fixture` marker, because the strict decoders reject
  unknown keys; this README and the filename carry the label instead.
- `id-vectors.synthetic.json`: the preimage (as text and as hex), the SHA-256, and the resulting ID
  for each stable-ID formula, plus the framing rules in `scholarchain.domain.IdHash`.
- `text-normalization-v1.synthetic.golden.json`: input and output pairs for
  `scholarchain.domain.TextNormalization`. It is not codec output, so it carries a `synthetic` field,
  and every non-ASCII character is a JSON `\u` escape. A null `output` means a Left. A separate Python
  program computed the outputs with `unicodedata` NFC and `str.lower`. Changing this file needs a new
  version label, not a record schema version.

The values were produced by a Python program that shares no code with the Scala implementation. It
frames each field as `<utf8 byte length>:<utf8 bytes>,`, starting with the domain tag and the scheme
version `v1`, hashes with SHA-256, and keeps the first 32 hex characters:

```python
import hashlib
def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode() + b":" + b + b","
def stable_id(prefix, tag, fields):
    pre = b"".join(field(x) for x in [tag, "v1"] + fields)
    return prefix + ":" + hashlib.sha256(pre).hexdigest()[:32]
```

Changing any golden file is a contract change: it needs a new schema version for the affected record
and a note naming the consumers.

## Phase 4C source assertions (added; the files above are unchanged)

Also synthetic. `W9000000001`, `I9000000001`, `T9000000001`, the snapshot labels and the names are
invented, and the ORCID iD is the documented example above.

- `source-identifier-assertion.synthetic.golden.json` (a MENTION `orcid` assertion with a
  normalized value) and `source-identifier-assertion-unnormalized.synthetic.golden.json` (a WORK
  `mag` assertion, `normalizedValue` null): the exact codec text of
  `source-identifier-assertion-v1`.
- `source-association.synthetic.golden.json` (WORK_TOPIC, score `"1.0"`, sourceIndex 0) and
  `source-association-mention-institution.synthetic.golden.json` (score null): the exact codec text
  of `source-association-v1`.
- `source-assertion-id-vectors.synthetic.json`: preimages, SHA-256 and IDs for
  `sia1:H(sourceType, snapshot, recordId, sourcePath, namespace)` and
  `sas1:H(sourceType, snapshot, recordId, sourcePath, kind)`, with tags
  `scholarchain.source-identifier-assertion` and `scholarchain.source-association`. It is a new file,
  so `id-vectors.synthetic.json` stays byte-identical.

All five were written by the retained program `modules/core/tools/gen_source_assertion_goldens.py`,
which uses the framing shown above and shares no code with the Scala implementation. Every value is a
provider assertion only. Nothing in these files is a verified identity or a match.

## Phase 4D exact identifiers (added; the files above are unchanged)

Also synthetic. The DBLP keys `conf/synthetic/ExactA2024` and `conf/synthetic/ExactB2024`,
`W9000000001`, the DOI `10.1234/synthetic.1`, the snapshot label, the run IDs, the policy labels
`example-upstream-policy-v0` and `example-exact-policy-v0`, and the names are invented. The ORCID
iDs are the documented example above and `0000-0001-5109-3700`, another example that ORCID
publishes, used only for its known check character.

- `exact-identifier-observation-assertion.synthetic.golden.json` (a SOURCE_ASSERTION `orcid`
  observation on an OpenAlex mention) and `exact-identifier-observation-work-field.synthetic.golden.json`
  (a WORK_FIELD `doi` observation read from a DBLP `sourceUrls[0]`): the exact codec text of
  `exact-identifier-observation-v1`.
- `exact-identifier-group.synthetic.golden.json` (inline, 3 observations on 2 subjects across DBLP
  and OpenAlex) and `exact-identifier-group-oversize.synthetic.golden.json` (the same members with
  `memberLimit` 2, so no member is listed): the exact codec text of `exact-identifier-group-v1`. Both
  carry the same content-addressed `groupId`.
- `exact-identifier-conflict-multiple-values.synthetic.golden.json`,
  `exact-identifier-conflict-records.synthetic.golden.json` and
  `exact-identifier-conflict-subjects.synthetic.golden.json`: one example of each PROPOSED kind of
  `exact-identifier-conflict-v1`.
- `exact-identifier-id-vectors.synthetic.json`: preimages, SHA-256 and results for
  `eio1:H(sourceType, snapshot, recordId, originKind, sourcePath, namespace)`,
  `eig1:H(namespace, normalizedValue, memberCount, memberDigest)`,
  `exc1:H(kind, namespace, sourceType, snapshot, recordId|"", subjectId|"", normalizedValue|"",
  observationCount, memberDigest)`, the member digests (`sha256:` and the full SHA-256 over the
  sorted observation IDs, tags `scholarchain.exact-identifier-group-members` and
  `scholarchain.exact-identifier-conflict-members`), and the `sia1` IDs of the observed assertions.

All eight were written by the retained program `modules/core/tools/gen_exact_identifier_goldens.py`,
run as `python3 -I -B`, which uses the framing shown above and shares no code with the Scala
implementation. Every record states identifier agreement or a structural inconsistency only. None is
an identity, a match or a decision, and no conflict kind is evidence of duplicate records.

## Phase 4E candidate generation (added; the files above are unchanged)

Also synthetic. The DBLP keys `conf/synthetic/Cand*`, the OpenAlex work IDs `W9000000004` to
`W9000000008`, the DOIs `10.1/abc`, `10.1/def`, `10.1/ghi` and `10.1000/x|y`, the snapshot labels
`synthetic-snapshot-1` (DBLP) and `synthetic-snapshot-2` (OpenAlex), the run ID and the names are
invented. The ORCID iDs are the two documented examples above. Candidate generation only; not
identity, not a match: no file here is a match decision, a score or evidence of identity.

- `candidate-side-mention-dblp`, `candidate-side-mention-openalex`, `candidate-side-work-dblp` and
  `candidate-side-work-openalex` (`.synthetic.golden.json`): the exact codec text of the INTERNAL
  `candidate-side-v1`, which is never published. They are the left and right sides of the worked
  example of `modules/entity-resolution/policy/candidate-features-v1.md` section 9.
- `candidate-block` (WX level 0, EXPANDED, inline, citing a J04 group), `candidate-block-oversize`
  (W1 level 0, `maxBlockSize` 1, OVERSIZE_REKEYED, no member listed, `coverage-by-block:` pointer)
  and `candidate-block-level` (W1 level 1, SINGLETON, with `rootBlockId`): `candidate-block-v1`.
- `candidate-coverage` (a membership line of the oversize block) and `candidate-coverage-no-block`
  (CONTEXT_KEY_OVERFLOW, `keyCount` 2, under a context cap of 1): `candidate-coverage-v1`.
  `candidate-coverage-oversize-lines.synthetic.jsonl` holds every membership line of the oversize
  block, one compact line each, so its member digest can be recomputed from coverage.
- `match-candidate` (the MENTION pair, inline, two blocks) and `match-candidate-pointer` (the WORK
  pair in the pointer form, written with `maxInlineBlockIds` 1): `match-candidate-v1`. Their
  features are the section 9 tables.
- `candidate-block-link` (`candidate-block-link-v1`) and `candidate-overflow` (`candidate-overflow-v1`,
  a mention with 2 distinct partners above a cap of 1).
- `candidate-id-vectors.synthetic.json`: preimages, SHA-256 and results of every hash these files
  use, including `cbk1`, `mc1`, the two new digests, and the `mnt1`, `eio1`, `eig1` and `exc1` IDs of
  the synthetic inputs.
- `candidate-blocking-vectors.synthetic.json`: the second derivation of `blocking-key-v1` and
  `candidate-features-v1`: 49 sides, text vectors, every key set, outcomes under four sets of bounds,
  `rootKeyText` values and no-value cases, feature vectors, Levenshtein vectors, the generator's
  Python and `unicodedata` versions, and the `unicode` table: the General Category and canonical
  decomposition the generator used for every distinct code point it classified or normalized.
  Every non-ASCII character is a JSON `\u` escape.

The new framing, in the notation above (`H` = the first 32 hex characters of SHA-256 over the
framed preimage; a digest keeps all 64, written `sha256:<64 hex>`):

- `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`, tag
  `scholarchain.candidate-block`. `subjectKind` is `WORK` or `MENTION`, `family` its wire value
  (`R1`, `RX`, `RW`, `W1`, `W2`, `W3`, `WX`), `level` decimal text. Example:
  `28:scholarchain.candidate-block,2:v1,15:blocking-key-v1,4:WORK,2:WX,1:0,15:WX|doi|10.1/abc,` gives
  `cbk1:bf8d2c994922e2891cd17dda02734376`.
- `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType,
  right.snapshot, blockingPolicyVersion, featureSetVersion)`, tag `scholarchain.match-candidate`, with
  `leftId < rightId` under unsigned UTF-8 byte order. Example: `28:scholarchain.match-candidate,2:v1,
  4:WORK,29:dblp:conf/synthetic/CandA2019,20:openalex:W9000000004,4:DBLP,20:synthetic-snapshot-1,
  8:OPENALEX,20:synthetic-snapshot-2,15:blocking-key-v1,21:candidate-features-v1,` (one line, no
  line breaks) gives `mc1:af7a9e92008b6c30c74e919ce6d4f022`.
- Block member digest: `sha256:` over `IdHash.preimage("scholarchain.candidate-block-members", "v1",
  subject IDs)`, the subject IDs sorted ascending and distinct.
- Candidate block digest: `sha256:` over `IdHash.preimage("scholarchain.match-candidate-blocks",
  "v1", block IDs)`, the block IDs sorted ascending and distinct.

All the files of this section were written by the retained program
`modules/core/tools/gen_candidate_goldens.py`, run as `python3 -I -B`, which implements the two
frozen policy documents and the framing above independently of the Scala code. It ran on Python
3.12.3 with `unicodedata` 15.0.0; core runs on JDK 17, whose tables are Unicode 13.0, the version
that defines `blocking-key-v1`. The core spec `BlockingVectorsSpec` checks every recorded code point
against the JDK, and any difference fails.

## Phase 4F journal venue ID (added; the files above are unchanged)

Also synthetic. The names `journal of synthetic examples`, `synthetic systems` and
`revue de synthèse` are invented, and no vector is a real DBLP or OpenAlex venue.

- `venue-journal-id-vectors.synthetic.json`: the preimage (as text and as hex), the SHA-256 and the
  resulting ID of `StableIds.venueIdFromJournalName` for three inputs, plus `booktitleId`, the
  `venueIdFromName` ID of the same fields. Every non-ASCII character is a JSON `\u` escape. The spec
  is `VenueJournalIdSpec`.

The formula, in the notation above: `scv1:H(source, normalizedName)`, tag
`scholarchain.venue-journal`, for a venue named by a DBLP `journal` element. Example:
`26:scholarchain.venue-journal,2:v1,4:DBLP,29:journal of synthetic examples,` gives
`scv1:eb99fb34a937fbf8cc7669815d3ccf45`. It differs from the booktitle formula (tag
`scholarchain.venue`) by the tag only, so the `scv1` prefix and the VenueId grammar are unchanged,
and the ID shape alone cannot tell a journal venue from a booktitle venue. The caller passes the
`TextNormalization.folded` (text-normalization-v1) form of the name; the function hashes it as given
and does not fold again. A null, blank or ill-formed name is a Left at `normalizedName`.

The booktitle formula, `venueIdFromName`, is unchanged, and so are `id-vectors.synthetic.json`
(whose `venue-name` entry, `scv1:e44070efb082d4f3a20e88da3f49ce46`, is the `booktitleId` of the first
journal vector) and every golden file above. A residual limit is carried, not changed: `booktitle`
values of `inproceedings`, `incollection` and `proceedings` share one venue namespace, because DBLP
uses `booktitle` for all three.

The file was written by the retained program `modules/core/tools/gen_venue_journal_vectors.py`, run
as `python3 -I -B`, standard library only, sharing no code with the Scala implementation. Its
`--check` option compares the file with the generated bytes and writes nothing.
