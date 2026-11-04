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
