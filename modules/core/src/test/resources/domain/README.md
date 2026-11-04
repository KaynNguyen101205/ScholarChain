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
