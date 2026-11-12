#!/usr/bin/env python3
"""Independent validator of llm-adjudication-output-v1, LA section 3 checks 1 to 11.

Owner: test-engineer (work order 5A-TE-SCORE, record 668, item 2). Python 3 standard library only.
Written from modules/entity-resolution/policy/llm-adjudication-v1.md (DRAFT 8cb4affa...0c50)
sections 2.2, 2.4 and 3, not from LlmOutputValidator.scala or rag-engineer's checker. The JSON
parser is hand-written and strict (LA section 3 check 3); the standard `json` module is not used
for parsing model output, because it accepts NaN, duplicates and lone surrogates.

validate(raw, request, transport_failed=False) -> (code, parsed_or_None)
  code is "VALID" or one failure code of LA section 3, the first check that fails.
  request is a dict with candidateId, leftId, rightId and subjectKind (decoded strings).
"""

MAX_BYTES = 4096
SCHEMA = "llm-adjudication-output-v1"
MEMBERS = ("schemaVersion", "candidateId", "leftId", "rightId", "verdict", "reasons")
VERDICTS = ("ACCEPT", "REJECT", "ABSTAIN")
REASONS = (
    "TITLE_AGREES", "TITLE_DISAGREES", "AUTHORS_AGREE", "AUTHORS_DISAGREE", "YEAR_AGREES",
    "YEAR_DISAGREES", "NAME_AGREES", "NAME_DISAGREES", "COAUTHORS_AGREE", "VERSION_DIFFERENCE",
    "INSUFFICIENT_EVIDENCE", "RECORDS_CONTRADICT",
)
DIFFERENT = ("TITLE_DISAGREES", "AUTHORS_DISAGREE", "YEAR_DISAGREES", "NAME_DISAGREES", "RECORDS_CONTRADICT")
ACCEPT_FORBIDDEN = DIFFERENT + ("INSUFFICIENT_EVIDENCE",)
MENTION_ONLY = ("NAME_AGREES", "NAME_DISAGREES", "COAUTHORS_AGREE")
WS = " \t\n\r"
CODES = (
    "VALID", "OUTPUT_TOO_LARGE", "NOT_UTF8", "NOT_JSON", "MEMBER_SET", "TYPE", "SCHEMA_VERSION",
    "ID_ECHO_MISMATCH", "VERDICT_ENUM", "REASONS", "REASONS_INCONSISTENT", "TRANSPORT",
)


class NotJson(Exception):
    pass


class Num:
    """A JSON number, kept as its text (never a string, never a bool)."""

    def __init__(self, text):
        self.text = text


class Obj:
    """A JSON object: members in received order, names decoded."""

    def __init__(self, items):
        self.items = items
        self.map = dict(items)


_HEX = "0123456789abcdefABCDEF"


class _Parser:
    def __init__(self, s):
        self.s = s
        self.i = 0

    def ws(self):
        while self.i < len(self.s) and self.s[self.i] in WS:
            self.i += 1

    def peek(self):
        return self.s[self.i] if self.i < len(self.s) else ""

    def expect(self, ch):
        if self.peek() != ch:
            raise NotJson("expected %r at %d" % (ch, self.i))
        self.i += 1

    def value(self):
        c = self.peek()
        if c == "{":
            return self.obj()
        if c == "[":
            return self.arr()
        if c == '"':
            return self.string()
        if c == "-" or c.isdigit() and c in "0123456789":
            return self.number()
        for lit, v in (("true", True), ("false", False), ("null", None)):
            if self.s.startswith(lit, self.i):
                self.i += len(lit)
                return v
        raise NotJson("unexpected %r at %d" % (c, self.i))

    def obj(self):
        self.expect("{")
        items = []
        seen = set()
        self.ws()
        if self.peek() == "}":
            self.i += 1
            return Obj(items)
        while True:
            self.ws()
            if self.peek() != '"':
                raise NotJson("member name expected")
            name = self.string()
            if name in seen:
                raise NotJson("duplicate member %r" % name)
            seen.add(name)
            self.ws()
            self.expect(":")
            self.ws()
            v = self.value()
            items.append((name, v))
            self.ws()
            c = self.peek()
            if c == ",":
                self.i += 1
                continue
            if c == "}":
                self.i += 1
                return Obj(items)
            raise NotJson("',' or '}' expected")

    def arr(self):
        self.expect("[")
        out = []
        self.ws()
        if self.peek() == "]":
            self.i += 1
            return out
        while True:
            self.ws()
            out.append(self.value())
            self.ws()
            c = self.peek()
            if c == ",":
                self.i += 1
                continue
            if c == "]":
                self.i += 1
                return out
            raise NotJson("',' or ']' expected")

    def _u4(self):
        h = self.s[self.i:self.i + 4]
        if len(h) != 4 or any(ch not in _HEX for ch in h):
            raise NotJson("bad \\u escape")
        self.i += 4
        return int(h, 16)

    def string(self):
        self.expect('"')
        out = []
        while True:
            if self.i >= len(self.s):
                raise NotJson("unterminated string")
            c = self.s[self.i]
            if c == '"':
                self.i += 1
                return "".join(out)
            if ord(c) < 0x20:
                raise NotJson("raw control character in string")
            if c != "\\":
                out.append(c)
                self.i += 1
                continue
            self.i += 1
            e = self.peek()
            self.i += 1
            simple = {'"': '"', "\\": "\\", "/": "/", "b": "\b", "f": "\f", "n": "\n", "r": "\r", "t": "\t"}
            if e in simple:
                out.append(simple[e])
            elif e == "u":
                cp = self._u4()
                if 0xD800 <= cp <= 0xDBFF:
                    if self.s[self.i:self.i + 2] != "\\u":
                        raise NotJson("lone high surrogate")
                    self.i += 2
                    lo = self._u4()
                    if not 0xDC00 <= lo <= 0xDFFF:
                        raise NotJson("high surrogate not followed by low")
                    cp = 0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00)
                elif 0xDC00 <= cp <= 0xDFFF:
                    raise NotJson("lone low surrogate")
                out.append(chr(cp))
            else:
                raise NotJson("bad escape")

    def number(self):
        start = self.i
        if self.peek() == "-":
            self.i += 1
        if self.peek() == "0":
            self.i += 1
        elif self.peek() in "123456789" and self.peek():
            while self.peek() and self.peek() in "0123456789":
                self.i += 1
        else:
            raise NotJson("bad number")
        if self.peek() == ".":
            self.i += 1
            if not (self.peek() and self.peek() in "0123456789"):
                raise NotJson("bad fraction")
            while self.peek() and self.peek() in "0123456789":
                self.i += 1
        if self.peek() and self.peek() in "eE":
            self.i += 1
            if self.peek() and self.peek() in "+-":
                self.i += 1
            if not (self.peek() and self.peek() in "0123456789"):
                raise NotJson("bad exponent")
            while self.peek() and self.peek() in "0123456789":
                self.i += 1
        return Num(self.s[start:self.i])


def parse_strict(text):
    """Strict RFC 8259 parse of one top-level object. Raises NotJson."""
    p = _Parser(text)
    p.ws()
    if p.peek() != "{":
        raise NotJson("top level is not an object")
    v = p.value()
    p.ws()
    if p.i != len(text):
        raise NotJson("content after the object")
    return v


def _decode_utf8(raw):
    """Strict RFC 3629 decoding: Python's codec rejects overlong forms, encoded surrogates and
    code points above U+10FFFF."""
    return raw.decode("utf-8", "strict")


def validate(raw, request, transport_failed=False):
    if transport_failed:
        return "TRANSPORT", None
    if not isinstance(raw, (bytes, bytearray)):
        raise TypeError("raw must be bytes")
    raw = bytes(raw)
    # 1
    if len(raw) > MAX_BYTES:
        return "OUTPUT_TOO_LARGE", None
    # 2
    try:
        text = _decode_utf8(raw)
    except UnicodeDecodeError:
        return "NOT_UTF8", None
    if b"\xef\xbb\xbf" in raw:
        return "NOT_UTF8", None
    # 3
    try:
        obj = parse_strict(text)
    except NotJson:
        return "NOT_JSON", None
    # 4
    if set(obj.map) != set(MEMBERS) or len(obj.items) != len(MEMBERS):
        return "MEMBER_SET", None
    m = obj.map
    # 5
    for k in ("schemaVersion", "candidateId", "leftId", "rightId", "verdict"):
        if not isinstance(m[k], str):
            return "TYPE", None
    if not isinstance(m["reasons"], list) or any(not isinstance(x, str) for x in m["reasons"]):
        return "TYPE", None
    # 6
    if m["schemaVersion"] != SCHEMA:
        return "SCHEMA_VERSION", None
    # 7
    for k in ("candidateId", "leftId", "rightId"):
        if m[k] != request[k]:
            return "ID_ECHO_MISMATCH", None
    # 8
    if m["verdict"] not in VERDICTS:
        return "VERDICT_ENUM", None
    # 9
    rs = m["reasons"]
    if len(rs) > 6 or len(set(rs)) != len(rs) or any(r not in REASONS for r in rs):
        return "REASONS", None
    # 10
    v, kind = m["verdict"], request["subjectKind"]
    if inconsistency_cases(v, rs, kind):
        return "REASONS_INCONSISTENT", None
    return "VALID", {"verdict": v, "reasons": list(rs)}


def inconsistency_cases(verdict, reasons, kind):
    """The letters of LA section 3 check 10 that hold, in order (a)..(d)."""
    rs = set(reasons)
    out = []
    if verdict == "ACCEPT" and rs & set(ACCEPT_FORBIDDEN):
        out.append("a")
    if verdict == "REJECT" and ("INSUFFICIENT_EVIDENCE" in rs or not (rs & set(DIFFERENT))):
        out.append("b")
    if kind == "WORK_WORK" and "VERSION_DIFFERENCE" in rs and verdict != "ABSTAIN":
        out.append("c")
    if kind == "WORK_WORK" and rs & set(MENTION_ONLY):
        out.append("d")
    return out


# ----------------------------------------------------------------------------------------------
# RFC 8785 string serialization (for the record-text render-gap test, LA section 2.1 F4)


def jcs_string(s):
    """RFC 8785 section 3.2.2.2: escape only '"', '\\' and U+0000..U+001F (short forms for
    \\b \\t \\n \\f \\r, else \\u00xx lowercase). Every other code point is written raw."""
    short = {0x08: "\\b", 0x09: "\\t", 0x0A: "\\n", 0x0C: "\\f", 0x0D: "\\r"}
    out = ['"']
    for ch in s:
        o = ord(ch)
        if ch == '"':
            out.append('\\"')
        elif ch == "\\":
            out.append("\\\\")
        elif o < 0x20:
            out.append(short.get(o, "\\u%04x" % o))
        else:
            out.append(ch)
    out.append('"')
    return "".join(out)
