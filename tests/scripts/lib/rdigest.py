#!/usr/bin/env python3
"""rdigest.py: an INDEPENDENT implementation of the approval recordDigest (WO-P13-T1R2, F-1).

Owner: test-engineer. It never imports or loads scripts/lib/approval.py. The canonical form is
written out by hand from the contract text, so a test that compares this value with the
validator's catches a validator that drifts from the contract:

  recordDigest = lowercase hex SHA-256 of the UTF-8 bytes of the canonical JSON of the PARSED
  record with the one key provenance.evidence removed. Canonical JSON: object keys sorted by
  code point at every level; no whitespace; "," between items and ":" between key and value;
  strings with only the quote, the backslash and the control characters below U+0020 escaped
  (\\b \\f \\n \\r \\t, otherwise \\u00xx in lower-case hex); non-ASCII left as UTF-8; integers
  in decimal; non-integer numbers in Python's shortest round-trip float repr; true, false, null.

Usage as a program:  python3 -I -B rdigest.py <record.json>   prints the digest.
As a module (loaded by path): canonical(obj) -> str, digest(record dict) -> str,
digest_bytes(raw JSON bytes) -> str.
"""

import copy
import hashlib
import json
import sys

_ESC = {'"': '\\"', "\\": "\\\\", "\b": "\\b", "\f": "\\f", "\n": "\\n", "\r": "\\r", "\t": "\\t"}


def _string(s):
    out = ['"']
    for c in s:
        if c in _ESC:
            out.append(_ESC[c])
        elif ord(c) < 0x20:
            out.append("\\u%04x" % ord(c))
        else:
            out.append(c)
    out.append('"')
    return "".join(out)


def canonical(v):
    if v is True:
        return "true"
    if v is False:
        return "false"
    if v is None:
        return "null"
    if isinstance(v, str):
        return _string(v)
    if isinstance(v, int):
        return str(v)
    if isinstance(v, float):
        return repr(v)
    if isinstance(v, list):
        return "[" + ",".join(canonical(x) for x in v) + "]"
    if isinstance(v, dict):
        return "{" + ",".join(_string(k) + ":" + canonical(v[k]) for k in sorted(v)) + "}"
    raise TypeError("not a JSON value: %r" % (v,))


def digest(record):
    body = copy.deepcopy(record)
    del body["provenance"]["evidence"]
    return hashlib.sha256(canonical(body).encode("utf-8")).hexdigest()


def digest_bytes(raw):
    return digest(json.loads(raw.decode("utf-8")))


if __name__ == "__main__":
    with open(sys.argv[1], "rb") as f:
        print(digest_bytes(f.read()))
