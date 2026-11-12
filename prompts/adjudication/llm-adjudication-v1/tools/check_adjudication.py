"""Stdlib-only self-check for the llm-adjudication-v1 prompt and schemas (SYNTHETIC/OFFLINE).

Usage: python3 -I -B prompts/adjudication/llm-adjudication-v1/tools/check_adjudication.py <repo-root>

It holds a minimal JSON Schema (draft 2020-12) checker for the keywords these schemas use, and
raises on any keyword it does not know, so no constraint is skipped silently. It also refuses
any keyword form it cannot check exactly: a `pattern` that is not in its closed table of
patterns with an exact ECMA-262 implementation (whole-string semantics, ECMA `\\s`), and an
`additionalProperties` value other than `false`. It also holds a
reference section 3 validator (checks 1 to 10 in order, first failure decides the code), an
RFC 8785 serializer for the requests this directory uses, and an illustrative cacheKey preimage.
None of them is a production artifact: the authoritative validator, stub and key functions are
domain-engineer's core functions. No network, no model.

Raw-byte fixtures are generated here, never hand-typed: a rawText value may contain markers of
the form <U+XXXX> (4 to 6 uppercase hex digits), each replaced by the UTF-8 bytes of that scalar
value. So a raw byte-order mark, a raw control character or a backslash for a JSON escape is
written as ASCII text in expected.json, and no file under prompts/ holds a raw EF BB BF sequence.
"""

import hashlib
import json
import os
import re
import sys
import unicodedata

ANNOTATIONS = {"$schema", "$id", "title", "description", "$comment", "$defs"}
KNOWN = ANNOTATIONS | {
    "$ref", "type", "const", "enum", "required", "properties", "additionalProperties",
    "items", "minItems", "maxItems", "uniqueItems", "minLength", "maxLength", "pattern",
    "minimum", "allOf", "anyOf", "if", "then", "else",
}

BOM_BYTES = bytes((0xEF, 0xBB, 0xBF))
PROMPT_VERSION = "llm-adjudication-prompt-v3"
POLICY_LABEL = "llm-adjudication-v1"
LA_PATH = os.path.join("modules", "entity-resolution", "policy", "llm-adjudication-v1.md")
END_MARKER = "<<<END-OF-REQUEST-DATA>>>"
BEGIN_MARKER = "<<<BEGIN-REQUEST-DATA>>>"

# Schema identity members. The LA section 2.1 edit rule lets later edits change only $comment and
# description text, so these values are checked exactly, never stripped (review 646 finding 7).
SCHEMA_IDENTITY = {
    "llm-adjudication-output-v1.schema.json": {
        "$schema": "https://json-schema.org/draft/2020-12/schema",
        "$id": "urn:scholarchain:schema:llm-adjudication-output-v1",
        "title": "llm-adjudication-output-v1",
    },
    "llm-adjudication-request-v1.schema.json": {
        "$schema": "https://json-schema.org/draft/2020-12/schema",
        "$id": "urn:scholarchain:schema:llm-adjudication-request-v1",
        "title": "llm-adjudication-request-v1",
    },
}
# The members the LA section 2.1 edit rule lets change. The fingerprint is the SHA-256 of the
# RFC 8785 form of the schema with only these removed, at every depth. It is recorded from the
# bytes of work order 647 (no record 585 byte copy exists, record 646 finding 7), so it detects
# any later change to a validation keyword or an identity member, not one made before 647.
EDITABLE = {"$comment", "description"}
SCHEMA_FINGERPRINT = {
    "llm-adjudication-output-v1.schema.json": "c638aeb832f2cb126f1705fd3d3b5eb6eb1a48ba3d41a63f7cceb7360c731f0b",
    "llm-adjudication-request-v1.schema.json": "3dcbd660d8de4079976c6c1b99254d4ef65f83ffc87638038327ff999f9bd102",
}

# ECMA-262 \s: WhiteSpace (TAB, VT, FF, ZWNBSP, every Zs code point) and LineTerminator (LF, CR,
# LS, PS). Python's re \s differs: it also matches U+001C to U+001F and U+0085 and does not match
# U+FEFF. The Zs set is checked against unicodedata at run time, so a Python with another Zs set
# fails loudly instead of checking a different set.
ECMA_WHITESPACE = frozenset(map(chr, (
    0x09, 0x0B, 0x0C, 0xFEFF, 0x20, 0xA0, 0x1680, *range(0x2000, 0x200B), 0x202F, 0x205F, 0x3000,
    0x0A, 0x0D, 0x2028, 0x2029)))


def _ecma_whole_non_whitespace(s):
    """ECMA-262 /^\\S+$/ (no m flag, so ^ and $ are the string ends): one or more characters,
    none of them ECMA whitespace. Python re.search would also accept a final LF before $."""
    return len(s) >= 1 and not any(c in ECMA_WHITESPACE for c in s)


# The closed pattern table. Any other pattern is refused, because it would need a full
# ECMA-262 regular expression engine to check exactly.
PATTERNS = {"^\\S+$": _ecma_whole_non_whitespace}


def jtype(v):
    if v is None:
        return "null"
    if isinstance(v, bool):
        return "boolean"
    if isinstance(v, int):
        return "integer"
    if isinstance(v, float):
        return "number"
    if isinstance(v, str):
        return "string"
    if isinstance(v, list):
        return "array"
    if isinstance(v, dict):
        return "object"
    raise TypeError(type(v))


def same(a, b):
    return jtype(a) == jtype(b) and a == b


def resolve(root, ref):
    if not ref.startswith("#/"):
        raise ValueError("non-local $ref " + ref)
    node = root
    for part in ref[2:].split("/"):
        node = node[part]
    return node


def validate(root, schema, inst, path="$"):
    """Returns a list of error strings (empty when valid)."""
    unknown = set(schema) - KNOWN
    if unknown:
        raise ValueError("unknown keywords " + repr(sorted(unknown)) + " at " + path)
    if "additionalProperties" in schema and schema["additionalProperties"] is not False:
        raise ValueError("unsupported additionalProperties form %r at %s" % (schema["additionalProperties"], path))
    if "pattern" in schema and schema["pattern"] not in PATTERNS:
        raise ValueError("unsupported pattern %r at %s (no exact ECMA-262 check)" % (schema["pattern"], path))
    errs = []
    if "$ref" in schema:
        errs += validate(root, resolve(root, schema["$ref"]), inst, path)
    if "type" in schema:
        types = schema["type"] if isinstance(schema["type"], list) else [schema["type"]]
        t = jtype(inst)
        if not (t in types or (t == "integer" and "number" in types)):
            errs.append(path + ": type " + t + " not in " + repr(types))
            return errs
    if "const" in schema and not same(inst, schema["const"]):
        errs.append(path + ": not const " + repr(schema["const"]))
    if "enum" in schema and not any(same(inst, e) for e in schema["enum"]):
        errs.append(path + ": not in enum")
    if isinstance(inst, dict):
        for k in schema.get("required", []):
            if k not in inst:
                errs.append(path + ": missing " + k)
        props = schema.get("properties", {})
        for k, v in inst.items():
            if k in props:
                errs += validate(root, props[k], v, path + "." + k)
            elif schema.get("additionalProperties") is False:
                errs.append(path + ": extra member " + k)
    if isinstance(inst, list):
        if "minItems" in schema and len(inst) < schema["minItems"]:
            errs.append(path + ": fewer than minItems")
        if "maxItems" in schema and len(inst) > schema["maxItems"]:
            errs.append(path + ": more than maxItems")
        if schema.get("uniqueItems"):
            for i in range(len(inst)):
                for j in range(i + 1, len(inst)):
                    if same(inst[i], inst[j]):
                        errs.append(path + ": duplicate items")
        if "items" in schema:
            for i, v in enumerate(inst):
                errs += validate(root, schema["items"], v, path + "[" + str(i) + "]")
    if isinstance(inst, str):
        n = len(inst)  # code points, as JSON Schema counts
        if "minLength" in schema and n < schema["minLength"]:
            errs.append(path + ": shorter than minLength")
        if "maxLength" in schema and n > schema["maxLength"]:
            errs.append(path + ": longer than maxLength")
        if "pattern" in schema and not PATTERNS[schema["pattern"]](inst):
            errs.append(path + ": pattern mismatch")
    if jtype(inst) in ("integer", "number") and "minimum" in schema:
        if inst < schema["minimum"]:
            errs.append(path + ": below minimum")
    for sub in schema.get("allOf", []):
        errs += validate(root, sub, inst, path)
    if "anyOf" in schema:
        if not any(not validate(root, s, inst, path) for s in schema["anyOf"]):
            errs.append(path + ": no anyOf branch matches")
    if "if" in schema:
        if not validate(root, schema["if"], inst, path):
            if "then" in schema:
                errs += validate(root, schema["then"], inst, path)
        elif "else" in schema:
            errs += validate(root, schema["else"], inst, path)
    return errs


class NotJson(Exception):
    pass


def _pairs(pairs):
    # Python hands the hook decoded member names, so duplicates are compared after JSON
    # unescaping (LA section 3 check 3, domain note N4).
    seen = set()
    for k, _ in pairs:
        if k in seen:
            raise NotJson("duplicate member " + k)
        seen.add(k)
    return dict(pairs)


def _const(name):
    raise NotJson("non-standard literal " + name)


def _has_lone_surrogate(v):
    if isinstance(v, str):
        return any(0xD800 <= ord(c) <= 0xDFFF for c in v)
    if isinstance(v, list):
        return any(_has_lone_surrogate(x) for x in v)
    if isinstance(v, dict):
        return any(_has_lone_surrogate(k) or _has_lone_surrogate(x) for k, x in v.items())
    return False


def strict_parse(text):
    """RFC 8259 strict: json.loads allows only the four RFC 8259 whitespace characters around and
    between tokens (F6), rejects raw control characters in strings (strict=True), and every bare
    word except true, false and null; NaN and the infinities are refused by _const."""
    try:
        v = json.loads(text, object_pairs_hook=_pairs, parse_constant=_const)
    except NotJson:
        raise
    except ValueError as e:
        raise NotJson(str(e))
    if _has_lone_surrogate(v):
        raise NotJson("lone surrogate")
    return v


MEMBERS = {"schemaVersion", "candidateId", "leftId", "rightId", "verdict", "reasons"}
VERDICTS = {"ACCEPT", "REJECT", "ABSTAIN"}
CODES = [
    "OUTPUT_TOO_LARGE", "NOT_UTF8", "NOT_JSON", "MEMBER_SET", "TYPE", "SCHEMA_VERSION",
    "ID_ECHO_MISMATCH", "VERDICT_ENUM", "REASONS", "REASONS_INCONSISTENT", "TRANSPORT",
]
DIFFERENT = {"TITLE_DISAGREES", "AUTHORS_DISAGREE", "YEAR_DISAGREES", "NAME_DISAGREES", "RECORDS_CONTRADICT"}
NOT_WITH_ACCEPT = DIFFERENT | {"INSUFFICIENT_EVIDENCE"}
MENTION_ONLY = {"NAME_AGREES", "NAME_DISAGREES", "COAUTHORS_AGREE"}


def check10_cases(verdict, reasons, subject_kind):
    """LA section 3 check 10 (F10): every case, (a) to (d), that the output falls in."""
    s = set(reasons)
    cases = []
    if verdict == "ACCEPT" and s & NOT_WITH_ACCEPT:
        cases.append("a")
    if verdict == "REJECT" and ("INSUFFICIENT_EVIDENCE" in s or not s & DIFFERENT):
        cases.append("b")
    if subject_kind == "WORK_WORK" and "VERSION_DIFFERENCE" in s and verdict != "ABSTAIN":
        cases.append("c")
    if subject_kind == "WORK_WORK" and s & MENTION_ONLY:
        cases.append("d")
    return cases


def section3(raw, request, reason_enum):
    """Reference LA section 3 order, checks 1 to 10 (check 11 TRANSPORT is live-client only).
    Returns (first failure code or VALID, check-10 cases)."""
    if len(raw) > 4096:  # check 1: every byte, whitespace included
        return "OUTPUT_TOO_LARGE", []
    if BOM_BYTES in raw:  # check 2: a raw U+FEFF anywhere, byte level, before parsing (F8)
        return "NOT_UTF8", []
    try:  # check 2: RFC 3629; Python's strict decoder refuses overlong forms and encoded surrogates
        text = raw.decode("utf-8", errors="strict")
    except UnicodeDecodeError:
        return "NOT_UTF8", []
    try:  # check 3
        v = strict_parse(text)
    except NotJson:
        return "NOT_JSON", []
    if not isinstance(v, dict):
        return "NOT_JSON", []
    if set(v) != MEMBERS:  # check 4
        return "MEMBER_SET", []
    for k in ("schemaVersion", "candidateId", "leftId", "rightId", "verdict"):  # check 5
        if not isinstance(v[k], str):
            return "TYPE", []
    if not isinstance(v["reasons"], list) or not all(isinstance(r, str) for r in v["reasons"]):
        return "TYPE", []  # a non-string reasons item is TYPE (F7)
    if v["schemaVersion"] != "llm-adjudication-output-v1":  # check 6
        return "SCHEMA_VERSION", []
    for k in ("candidateId", "leftId", "rightId"):  # check 7: decoded strings, no normalization (F5)
        if v[k] != request[k]:
            return "ID_ECHO_MISMATCH", []
    if v["verdict"] not in VERDICTS:  # check 8: case sensitive
        return "VERDICT_ENUM", []
    rs = v["reasons"]  # check 9
    if len(rs) > 6 or len(set(rs)) != len(rs) or any(r not in reason_enum for r in rs):
        return "REASONS", []
    cases = check10_cases(v["verdict"], rs, request["subjectKind"])  # check 10
    if cases:
        return "REASONS_INCONSISTENT", cases
    return "VALID", []


def bound_schema(out_schema, request):
    """The output schema plus the per-request const binding of the three ID echoes (V7)."""
    return {
        "allOf": [
            {"$ref": "#/$defs/output"},
            {"properties": {k: {"const": request[k]} for k in ("candidateId", "leftId", "rightId")}},
        ],
        "$defs": {"output": out_schema},
    }


MARKER = re.compile(r"<U\+([0-9A-F]{4,6})>")


def raw_bytes(c):
    """The raw output bytes of a rawOutputs case, generated from ASCII manifest text."""
    if "rawHex" in c:
        out = bytes.fromhex(c["rawHex"])
    else:
        t = c["rawText"]
        buf = bytearray()
        pos = 0
        for m in MARKER.finditer(t):
            buf += t[pos:m.start()].encode("utf-8")
            cp = int(m.group(1), 16)
            if 0xD800 <= cp <= 0xDFFF or cp > 0x10FFFF:
                raise ValueError("marker is not a scalar value; use rawHex: " + m.group(0))
            buf += chr(cp).encode("utf-8")
            pos = m.end()
        buf += t[pos:].encode("utf-8")
        out = bytes(buf)
    return out + b" " * c.get("padSpaces", 0)


def jcs_str(s):
    if _has_lone_surrogate(s):
        raise ValueError("lone surrogate")
    # ensure_ascii=False escapes exactly what RFC 8785 escapes: quote, backslash, and the
    # controls (b t n f r as short escapes, the rest as six-character lowercase-hex escapes).
    return json.dumps(s, ensure_ascii=False)


def jcs(v):
    """RFC 8785 for the value types a request holds (no floating-point numbers)."""
    if v is None:
        return "null"
    if v is True:
        return "true"
    if v is False:
        return "false"
    if isinstance(v, int):
        if abs(v) >= 2 ** 53:
            raise ValueError("integer outside the IEEE 754 exact range")
        return str(v)
    if isinstance(v, str):
        return jcs_str(v)
    if isinstance(v, list):
        return "[" + ",".join(jcs(x) for x in v) + "]"
    if isinstance(v, dict):
        keys = sorted(v, key=lambda k: k.encode("utf-16-be"))  # UTF-16 code unit order
        return "{" + ",".join(jcs_str(k) + ":" + jcs(v[k]) for k in keys) + "}"
    raise TypeError(type(v))


def id_field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, scheme, fields):
    return b"".join(id_field(x) for x in [tag, scheme] + fields)


def strip_editable(v):
    """The schema without the members the LA section 2.1 edit rule lets change, at every depth."""
    if isinstance(v, dict):
        return {k: strip_editable(x) for k, x in v.items() if k not in EDITABLE}
    if isinstance(v, list):
        return [strip_editable(x) for x in v]
    return v


def la_status(la_bytes):
    """DRAFT or ACCEPTED, read from the Status row of the policy table; anything else is None."""
    rows = [l for l in la_bytes.decode("utf-8").split("\n") if l.startswith("| Status |")]
    if len(rows) != 1:
        return None
    if rows[0].startswith("| Status | **DRAFT."):
        return "DRAFT"
    if "ACCEPTED" in rows[0] and "DRAFT" not in rows[0]:
        return "ACCEPTED"
    return None


LINE_LF_CR = re.compile("\r\n|\r|\n")
# Every Unicode line-boundary character (Python str.splitlines: LF, VT, FF, CR, FS, GS, RS, NEL,
# LS, PS), used to document the open live-path gap of the end-marker claim.
UNICODE_BREAKS = "\n\x0b\x0c\r\x1c\x1d\x1e\x85\u2028\u2029"


def set_path(v, path, value):
    for k in path[:-1]:
        v = v[k]
    v[path[-1]] = value


def main(root):
    sch_dir = os.path.join(root, "prompts", "schemas")
    adj = os.path.join(root, "prompts", "adjudication", "llm-adjudication-v1")
    ex = os.path.join(adj, "examples")
    failures = 0

    def load(p):
        with open(p, "rb") as f:
            return strict_parse(f.read().decode("utf-8"))

    out_schema = load(os.path.join(sch_dir, "llm-adjudication-output-v1.schema.json"))
    req_schema = load(os.path.join(sch_dir, "llm-adjudication-request-v1.schema.json"))
    print("PASS parse    output schema (strict JSON, no duplicate members)")
    print("PASS parse    request schema (strict JSON, no duplicate members)")
    ident_ok = True
    for fn, sch in (("llm-adjudication-output-v1.schema.json", out_schema),
                    ("llm-adjudication-request-v1.schema.json", req_schema)):
        got = {k: sch.get(k) for k in SCHEMA_IDENTITY[fn]}
        fp = hashlib.sha256(jcs(strip_editable(sch)).encode("utf-8")).hexdigest()
        ok = got == SCHEMA_IDENTITY[fn] and fp == SCHEMA_FINGERPRINT[fn]
        ident_ok = ident_ok and ok
        failures += 0 if ok else 1
        print("%s identity  %s: $schema=%s $id=%s title=%s; fingerprint without $comment/description %s%s" % (
            "PASS" if ok else "FAIL", fn, got["$schema"], got["$id"], got["title"], fp,
            "" if fp == SCHEMA_FINGERPRINT[fn] else " | expected " + repr(SCHEMA_FINGERPRINT[fn])))
    assert out_schema["additionalProperties"] is False
    assert set(out_schema["required"]) == MEMBERS and len(out_schema["required"]) == 6
    assert set(out_schema["properties"]) == MEMBERS
    assert out_schema["properties"]["verdict"]["enum"] == ["ACCEPT", "REJECT", "ABSTAIN"]
    r = out_schema["properties"]["reasons"]
    assert r["maxItems"] == 6 and r["uniqueItems"] is True and r["minItems"] == 0
    reason_enum = r["items"]["enum"]
    assert len(reason_enum) == 12 and len(set(reason_enum)) == 12
    assert DIFFERENT | MENTION_ONLY | {"INSUFFICIENT_EVIDENCE", "VERSION_DIFFERENCE"} <= set(reason_enum)
    assert all(out_schema["properties"][k]["type"] == "string" for k in MEMBERS - {"reasons"})
    print("PASS struct   output schema: closed, 6 required members, types, verdict enum, 12 reasons, 0..6 unique")

    # The pattern table is exact ECMA-262: check the whitespace set and the cases where Python's
    # re.search differs, and that every form the checker cannot check exactly is refused.
    zs = {chr(cp) for cp in range(0x110000) if unicodedata.category(chr(cp)) == "Zs"}
    ecma_set_ok = ECMA_WHITESPACE == zs | set("\t\x0b\x0c\ufeff\n\r\u2028\u2029")
    token = req_schema["$defs"]["token"]
    if token["pattern"] not in PATTERNS:
        raise ValueError("unsupported pattern %r at $defs.token (no exact ECMA-262 check)" % token["pattern"])
    # (value, ECMA /^\\S+$/ result). Python re.search differs on exactly four: the final LF, U+FEFF
    # (ECMA whitespace, not Python's), U+001C and U+0085 (Python whitespace, not ECMA's).
    probes = [
        ("SYN-A", True), ("", False), ("SYN-A\n", False), ("SYN A", False), ("SYN\u00a0A", False),
        ("SYN\ufeffA", False), ("SYN\u2028A", False), ("SYN\u3000A", False), ("SYN\x1cA", True),
        ("SYN\x85A", True), ("SYN\U0001F600", True),
    ]
    probe_ok = all((not validate(req_schema, token, v)) == want for v, want in probes)
    differs = sum(1 for v, want in probes if bool(re.search(token["pattern"], v)) != want)
    refused = 0
    for bad in ({"pattern": "^SYN"}, {"pattern": "\\S+"}, {"additionalProperties": True},
                {"additionalProperties": {}}, {"additionalProperties": {"type": "string"}}):
        try:
            validate(bad, bad, {"a": "SYN"})
        except ValueError:
            refused += 1
    ok = ecma_set_ok and probe_ok and differs == 4 and refused == 5
    failures += 0 if ok else 1
    print("%s keywords  pattern %r is checked as ECMA-262 whole-string with ECMA \\s (Zs set %s); %d of %d probes "
          "where Python re.search would differ all graded; %d of 5 unsupported pattern/additionalProperties forms refused" % (
              "PASS" if ok else "FAIL", token["pattern"], "matches unicodedata" if ecma_set_ok else "MISMATCH",
              differs, len(probes), refused))

    # The policy hash and status are required in the unpinned files, and above all in
    # prompt-pin.json. The pinned prompt.md names the policy by label only (review 646 finding 1),
    # so the policy's acceptance edit does not change the prompt bytes.
    with open(os.path.join(root, LA_PATH), "rb") as f:
        la_bytes = f.read()
    la_sha = hashlib.sha256(la_bytes).hexdigest()
    status = la_status(la_bytes)
    cited = {}
    for name, p in (
        ("output schema", os.path.join(sch_dir, "llm-adjudication-output-v1.schema.json")),
        ("request schema", os.path.join(sch_dir, "llm-adjudication-request-v1.schema.json")),
        ("README.md", os.path.join(adj, "README.md")),
    ):
        with open(p, "rb") as f:
            cited[name] = la_sha.encode("ascii") in f.read()
    pin = load(os.path.join(adj, "prompt-pin.json"))
    cited["prompt-pin.json"] = (pin.get("policyVersion") == POLICY_LABEL and pin.get("policySha256") == la_sha
                                and status is not None and pin.get("policyStatus") == status)
    with open(os.path.join(adj, "prompt.md"), "rb") as f:
        pbytes = f.read()
    # Every hex token of 8 or more characters in prompt.md must be a retired prompt pin, so no
    # policy hash, full or abbreviated, is in the pinned bytes.
    retired_shas = {x["sha256"] for x in pin.get("retired", [])}
    hex_tokens = set(re.findall(r"\b[0-9a-fA-F]{8,}\b", pbytes.decode("utf-8")))
    label_only = (("`" + POLICY_LABEL + "`").encode("ascii") in pbytes and la_sha.encode("ascii") not in pbytes
                  and hex_tokens <= retired_shas)
    ok = all(cited.values()) and label_only
    failures += 0 if ok else 1
    print("%s policy    LA %s sha256 %s status %s in %s; prompt.md names the policy by label only: %s%s" % (
        "PASS" if ok else "FAIL", POLICY_LABEL, la_sha, status, ", ".join(sorted(cited)), label_only,
        "" if all(cited.values()) else " | missing in " + repr(sorted(k for k, v in cited.items() if not v))))

    manifest = load(os.path.join(ex, "expected.json"))
    requests = {}
    for c in manifest["requests"]:
        inst = load(os.path.join(ex, c["file"]))
        errs = validate(req_schema, req_schema, inst)
        got = "valid" if not errs else "invalid"
        ok = got == c["expectSchema"]
        if ok and got == "valid":
            canon = jcs(inst).encode("utf-8")
            ok = b"\n" not in canon and b"\r" not in canon and len(canon) <= 16384  # R1, LA section 1 item 3
        failures += 0 if ok else 1
        print("%s request %-44s schema=%-7s expected=%-7s %s" % (
            "PASS" if ok else "FAIL", c["file"], got, c["expectSchema"],
            ("JCS %d bytes" % len(canon)) if got == "valid" else "| " + errs[0]))
        requests[c["file"]] = inst

    graded = 0
    seen_codes = set()
    seen_cases = set()

    def grade(c, code, cases):
        """Every case must carry an expected code; REASONS_INCONSISTENT also names its cases."""
        nonlocal graded
        exp = c.get("s3Code")
        if exp not in CODES + ["VALID"]:
            return False, "ungraded or unknown expected code " + repr(exp)
        graded += 1
        seen_codes.add(code)
        seen_cases.update(cases)
        if code != exp:
            return False, "code"
        if exp == "REASONS_INCONSISTENT" and sorted(c.get("check10Cases", [])) != sorted(cases):
            return False, "check-10 cases %r expected %r" % (cases, c.get("check10Cases"))
        if exp != "REASONS_INCONSISTENT" and "check10Cases" in c:
            return False, "check10Cases given for a non-check-10 code"
        return True, ""

    for c in manifest["outputs"]:
        with open(os.path.join(ex, c["file"]), "rb") as f:
            raw = f.read()
        inst = strict_parse(raw.decode("utf-8"))
        req = requests[c["request"]]
        se = validate(out_schema, out_schema, inst)
        bs = bound_schema(out_schema, req)
        be = validate(bs, bs, inst)
        code, cases = section3(raw, req, reason_enum)
        st = "valid" if not se else "invalid"
        bt = "valid" if not be else "invalid"
        ok, why = grade(c, code, cases)
        ok = ok and st == c["staticSchema"] and bt == c["boundSchema"]
        # G3 on this case: the bound schema accepts exactly the outputs that pass checks 1 to 9;
        # check 10 is validator-only, so VALID means bound-valid and in no check-10 case.
        ok = ok and ((bt == "valid") == (code in ("VALID", "REASONS_INCONSISTENT")))
        c10 = check10_cases(inst["verdict"], inst["reasons"], req["subjectKind"]) if bt == "valid" else []
        ok = ok and ((code == "VALID") == (bt == "valid" and not c10))
        failures += 0 if ok else 1
        print("%s output  %-52s vs %-26s static=%-7s bound=%-7s s3=%s%s%s" % (
            "PASS" if ok else "FAIL", c["file"], c["request"], st, bt, code,
            (" (" + ",".join(cases) + ")") if cases else "", (" | " + why) if why else ""))

    raw_bound = 0
    for c in manifest["rawOutputs"]:
        raw = raw_bytes(c)
        req = requests[c["request"]]
        code, cases = section3(raw, req, reason_enum)
        ok, why = grade(c, code, cases)
        bt = "-"
        if code not in ("OUTPUT_TOO_LARGE", "NOT_UTF8", "NOT_JSON"):
            # G3 on every raw case that passes checks 1 to 3 (review 646 finding 6): it has a parsed
            # value, so the bound schema must accept it exactly when it passes checks 4 to 9.
            raw_bound += 1
            inst = strict_parse(raw.decode("utf-8"))
            bs = bound_schema(out_schema, req)
            bt = "valid" if not validate(bs, bs, inst) else "invalid"
            g3 = (bt == "valid") == (code in ("VALID", "REASONS_INCONSISTENT"))
            c10 = check10_cases(inst["verdict"], inst["reasons"], req["subjectKind"]) if bt == "valid" else []
            g3 = g3 and ((code == "VALID") == (bt == "valid" and not c10))
            if c.get("boundSchema") != bt:
                ok, why = False, (why + "; " if why else "") + "boundSchema %s expected %r" % (bt, c.get("boundSchema"))
            elif not g3:
                ok, why = False, (why + "; " if why else "") + "G3"
        elif "boundSchema" in c:
            ok, why = False, (why + "; " if why else "") + "boundSchema given for a case that fails checks 1 to 3"
        failures += 0 if ok else 1
        print("%s raw     %-44s s3=%-20s expected=%-20s bound=%-7s (%d bytes)%s" % (
            "PASS" if ok else "FAIL", c["id"], code, c.get("s3Code"), bt, len(raw),
            (" | " + why) if why else ""))
    print("INFO raw     %d of %d raw cases pass checks 1 to 3 and were compared with the bound schema (G3)" % (
        raw_bound, len(manifest["rawOutputs"])))

    total = len(manifest["outputs"]) + len(manifest["rawOutputs"])
    missing = [x for x in CODES + ["VALID"] if x not in seen_codes and x != "TRANSPORT"]
    ok = graded == total and not missing and seen_cases == {"a", "b", "c", "d"}
    failures += 0 if ok else 1
    print("%s grading   %d of %d output cases graded, 0 ungraded; codes covered: all of checks 1-10 and VALID%s; "
          "check-10 cases covered: %s (TRANSPORT is live-client only)" % (
              "PASS" if ok else "FAIL", graded, total,
              "" if not missing else " EXCEPT " + repr(missing), ",".join(sorted(seen_cases))))

    id_keys = {"candidateId", "leftId", "rightId", "snapshot", "recordId", "doi"}

    def ids(v):
        if isinstance(v, dict):
            for k, x in v.items():
                if k in id_keys and isinstance(x, str):
                    yield x
                yield from ids(x)
        elif isinstance(v, list):
            for x in v:
                yield from ids(x)

    all_ids = []
    for fn in sorted(os.listdir(ex)):
        if fn.startswith("syn-"):
            all_ids += list(ids(load(os.path.join(ex, fn))))
    for c in manifest["rawOutputs"]:
        all_ids += re.findall(r'"(?:candidateId|leftId|rightId)":"([^"]*)"', c.get("rawText", ""))
    bad = [i for i in all_ids if not i.startswith("SYN-")]
    failures += 1 if bad else 0
    print("%s ids       SYN-only identifiers: %d checked, %d non-SYN %s" % (
        "PASS" if not bad else "FAIL", len(all_ids), len(bad), bad[:5]))

    with open(os.path.join(adj, "prompt.md"), "rb") as f:
        praw = f.read()
    ptext = praw.decode("utf-8")
    lines = ptext.split("\n")
    assert lines.count("=====TEMPLATE-BEGIN=====") == 1 and lines.count("=====TEMPLATE-END=====") == 1
    b, e = lines.index("=====TEMPLATE-BEGIN====="), lines.index("=====TEMPLATE-END=====")
    body = lines[b + 1:e]
    assert body.count("{{REQUEST_JSON}}") == 1
    assert "| `promptVersion` | `" + PROMPT_VERSION + "` |" in ptext
    assert re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", PROMPT_VERSION)
    btext = "\n".join(body)
    assert all(rn in btext for rn in reason_enum)
    assert sum(1 for l in body if l == END_MARKER) == 1 and sum(1 for l in body if l == BEGIN_MARKER) == 1

    def render(request):
        canon = jcs(request)
        return canon, "\n".join(canon if l == "{{REQUEST_JSON}}" else l for l in body)

    unicode_split = re.compile("\r\n|[" + re.escape(UNICODE_BREAKS) + "]")
    for fn in ("syn-request-work.json", "syn-request-mention.json"):
        canon, rendered = render(requests[fn])
        rl = LINE_LF_CR.split(rendered)
        ok = ("\n" not in canon and "\r" not in canon
              and rl.count(END_MARKER) == 1 and rl.count(BEGIN_MARKER) == 1)
        failures += 0 if ok else 1
        print("%s prompt    render %-26s JCS request line, LF/CR-delimited data-marker lines=1 each, %d bytes" % (
            "PASS" if ok else "FAIL", fn, len(rendered.encode("utf-8"))))
    print("PASS prompt    markers, one placeholder line, promptVersion label form, all 12 reasons in the template")

    # The end-marker claim and its open live-path gap (review 646 finding 2, ER consult A2).
    # RFC 8785 escapes U+0000 to U+001F; of the Unicode line-boundary characters it leaves exactly
    # U+0085, U+2028 and U+2029 raw. Render cases put the end marker between two such characters.
    raw_breaks = sorted("U+%04X" % ord(ch) for ch in UNICODE_BREAKS if ch in jcs_str(ch))
    gap_open = raw_breaks == ["U+0085", "U+2028", "U+2029"]
    gap_cover = set()
    for c in manifest.get("renderCases", []):
        req = json.loads(json.dumps(requests[c["request"]]))
        text = raw_bytes({"rawText": c["text"]}).decode("utf-8")
        set_path(req, c["field"], text)
        valid = not validate(req_schema, req_schema, req)
        canon, rendered = render(req)
        lf_cr = LINE_LF_CR.split(rendered).count(END_MARKER)
        uni = unicode_split.split(rendered).count(END_MARKER)
        in_canon = sorted("U+%04X" % ord(ch) for ch in UNICODE_BREAKS if ch in canon)
        ok = (valid and len(canon.encode("utf-8")) <= 16384 and "\n" not in canon and "\r" not in canon
              and LINE_LF_CR.split(rendered).count(BEGIN_MARKER) == 1
              and lf_cr == c["lfCrEndMarkerLines"] == 1 and uni == c["unicodeEndMarkerLines"]
              and in_canon == c["rawBreaksInCanonical"]
              and (uni > 1) == ("liveGap" in c))
        if uni > 1:
            gap_cover.update(in_canon)
        failures += 0 if ok else 1
        print("%s render    %-34s request schema=%s; end-marker lines: LF/CR-delimited %d, at any Unicode "
              "line boundary %d; raw breaks in canonical bytes %s%s" % (
                  "PASS" if ok else "FAIL", c["id"], "valid" if valid else "INVALID", lf_cr, uni, in_canon,
                  " | LIVE-PATH GAP (blocker)" if uni > 1 else ""))
    blockers = [b for b in pin.get("liveBlockers", []) if b.get("status") == "OPEN"]
    ok = (gap_open and gap_cover == set(raw_breaks) and pin.get("liveUseAuthorized") is False
          and len(blockers) == 1 and set(blockers[0].get("characters", [])) == set(raw_breaks))
    failures += 0 if ok else 1
    print("%s gap       RFC 8785 leaves %s raw: LF/CR-delimited end-marker claim holds; Unicode line separators are an "
          "OPEN live-path gap, covered by render cases %s, recorded as a live-authorization blocker in prompt-pin.json" % (
              "PASS" if ok else "FAIL", raw_breaks, sorted(gap_cover)))

    actual = hashlib.sha256(praw).hexdigest()
    retired = [x["promptVersion"] for x in pin.get("retired", [])]
    ok = (pin["promptVersion"] == PROMPT_VERSION and pin["sha256"] == actual
          and pin["byteLength"] == len(praw) and PROMPT_VERSION not in retired
          and {"llm-adjudication-prompt-v1", "llm-adjudication-prompt-v2"} <= set(retired)
          and len(set(retired)) == len(retired)
          and all(x["sha256"] != actual for x in pin.get("retired", [])))
    failures += 0 if ok else 1
    print("%s prompt    pin %s sha256 %s actual %s, %d bytes; retired labels %s not reused" % (
        "PASS" if ok else "FAIL", pin["promptVersion"], pin["sha256"], actual, len(praw), retired))

    # Illustrative cacheKey preimage (LA section 4, F11). Not the authoritative key function.
    syn_input = hashlib.sha256(b"SYN-input").hexdigest()

    def cache_key(prompt_version, prompt_sha, model_version):
        return hashlib.sha256(preimage("scholarchain.llm-adjudication-cache", "v1", [
            syn_input, prompt_version, prompt_sha, model_version, "llm-adjudication-v1"])).hexdigest()

    pre = preimage("scholarchain.llm-adjudication-cache", "v1", [syn_input, "", "", "", ""])
    k_now = cache_key(PROMPT_VERSION, actual, "SYN-model")
    k_other = cache_key(PROMPT_VERSION, hashlib.sha256(b"SYN other prompt bytes").hexdigest(), "SYN-model")
    k_stub = cache_key("llm-offline-stub-noprompt-v1", "", "llm-offline-stub-v1")
    stub_pre = preimage("scholarchain.llm-adjudication-cache", "v1", [
        syn_input, "llm-offline-stub-noprompt-v1", "", "llm-offline-stub-v1", "llm-adjudication-v1"])
    ok = (pre.startswith(b"35:scholarchain.llm-adjudication-cache,2:v1,")
          and k_now != k_other and len({k_now, k_other, k_stub}) == 3
          and b"28:llm-offline-stub-noprompt-v1,0:,19:llm-offline-stub-v1," in stub_pre
          and re.fullmatch(r"[0-9a-f]{64}", actual))
    failures += 0 if ok else 1
    print("%s cachekey  preimage prefix per LA section 4; same promptVersion with other bytes gives another key; "
          "stub promptSha256 is the zero-length field; promptSha256 is bare 64 lowercase hex" % (
              "PASS" if ok else "FAIL"))

    # Byte hygiene: no raw EF BB BF in any file under prompts/ (record 624 caution), and no raw
    # U+2028, U+2029 or U+0085 either: the render cases generate those from markers.
    seps = ("\u2028".encode("utf-8"), "\u2029".encode("utf-8"), "\x85".encode("utf-8"))
    with_bom = []
    with_sep = []
    nfiles = 0
    for dp, dns, fns in os.walk(os.path.join(root, "prompts")):
        dns.sort()
        for fn in sorted(fns):
            nfiles += 1
            with open(os.path.join(dp, fn), "rb") as f:
                data = f.read()
            if BOM_BYTES in data:
                with_bom.append(os.path.relpath(os.path.join(dp, fn), root))
            if any(x in data for x in seps):
                with_sep.append(os.path.relpath(os.path.join(dp, fn), root))
    failures += 1 if with_bom or with_sep else 0
    print("%s bytes     %d files under prompts/: raw EF BB BF in %d %s; raw U+2028/U+2029/U+0085 in %d %s" % (
        "PASS" if not (with_bom or with_sep) else "FAIL", nfiles, len(with_bom), with_bom, len(with_sep), with_sep))

    print("FAILURES: %d" % failures)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
