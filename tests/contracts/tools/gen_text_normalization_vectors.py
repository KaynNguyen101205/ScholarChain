#!/usr/bin/env python3
"""Independent text-normalization vectors for tests/contracts (test-engineer, work order 4B1-TEST-1).

Run as:  python3 -I tests/contracts/tools/gen_text_normalization_vectors.py [--check]

Standard library only. This is a second implementation of the stated text-normalization-v1 rules,
written from the work order. It reads nothing from modules/core and shares no code with it, and no
expected value here comes from the code under test.

Strings are stored as space-separated UTF-16 code units in hex, because an unpaired surrogate has no
JSON text form and because invisible code points are unreadable otherwise. An expected value of null
means Left. Every input is synthetic.

Two deliberate limits keep the second implementation honest:
- Capital sigma is absent from the mixed-input generator. The stated rule is Java's
  toLowerCase(Locale.ROOT), and Java and Python decide final sigma with different context rules for
  some punctuation. The Scala spec covers sigma by hand with plain letters.
- Text.isBlank and Text.isToken are existing core predicates that the rules cite by name. They are
  modelled below as explicit code point sets taken from the JDK documentation of
  Character.isWhitespace, Character.isSpaceChar and Character.isISOControl.

The mixed inputs come from a fixed linear congruential generator, so the output does not depend on
the Python random module. With --check the script regenerates in memory and exits 1 if the committed
file differs.
"""
import json
import os
import sys
import unicodedata

RES = os.path.normpath(os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "..", "src", "test", "resources", "contracts",
))
OUT = "text-normalization-vectors.independent.json"

VERSION = "text-normalization-v1"
MAX_TOKEN = 512

WHITESPACE = (
    [0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680]
    + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
assert len(WHITESPACE) == 25 and len(set(WHITESPACE)) == 25
WHITESPACE_SET = frozenset(WHITESPACE)

NOT_WHITESPACE = [0x1C, 0x1D, 0x1E, 0x1F, 0x200B, 0x200C, 0x200D, 0xFEFF, 0xAD]

# Character.isWhitespace or Character.isSpaceChar: the space, line and paragraph separators, tab to
# carriage return, and U+001C to U+001F. U+0085 is in neither predicate.
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21))
    + [0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)

WRAPPERS = [
    ("https://doi.org/", "HttpsDoiOrg"),
    ("http://doi.org/", "HttpDoiOrg"),
    ("https://dx.doi.org/", "HttpsDxDoiOrg"),
    ("http://dx.doi.org/", "HttpDxDoiOrg"),
    ("doi:", "DoiScheme"),
]


def has_unpaired_surrogate(s):
    return any(0xD800 <= ord(c) <= 0xDFFF for c in s)


def nfc(s):
    return unicodedata.normalize("NFC", s)


def trim(s):
    start = 0
    end = len(s)
    while start < end and ord(s[start]) in WHITESPACE_SET:
        start += 1
    while end > start and ord(s[end - 1]) in WHITESPACE_SET:
        end -= 1
    return s[start:end]


def collapse(s):
    out = []
    in_run = False
    for c in s:
        if ord(c) in WHITESPACE_SET:
            if not in_run:
                out.append(" ")
            in_run = True
        else:
            out.append(c)
            in_run = False
    return "".join(out)


def is_blank(s):
    return all(ord(c) in JAVA_SPACE_LIKE for c in s)


def canonical(s):
    if has_unpaired_surrogate(s):
        return None
    result = collapse(trim(nfc(s)))
    return None if is_blank(result) else result


def folded(s):
    c = canonical(s)
    return None if c is None else nfc(c.lower())


def utf16_length(s):
    return sum(2 if ord(c) > 0xFFFF else 1 for c in s)


def is_iso_control(cp):
    return cp <= 0x1F or 0x7F <= cp <= 0x9F


def is_token(s):
    return (
        len(s) > 0
        and utf16_length(s) <= MAX_TOKEN
        and not has_unpaired_surrogate(s)
        and not any(ord(c) in JAVA_SPACE_LIKE or is_iso_control(ord(c)) for c in s)
    )


def ascii_lower(s):
    return "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in s)


def has_doi_shape(n):
    if not n.startswith("10."):
        return False
    rest = n[3:]
    slash = rest.find("/")
    return slash >= 1 and slash < len(rest) - 1


def lexical_doi(s):
    """None for a Left, else (normalized, wrapper name or None, shape)."""
    if has_unpaired_surrogate(s):
        return None
    trimmed = trim(nfc(s))
    if not is_token(trimmed):
        return None
    wrapper = None
    body = trimmed
    for prefix, name in WRAPPERS:
        if ascii_lower(trimmed[:len(prefix)]) == prefix:
            wrapper = name
            body = trimmed[len(prefix):]
            break
    normalized = nfc(body.lower())
    if normalized == "":
        return None
    return normalized, wrapper, has_doi_shape(normalized)


def units(s):
    if s is None:
        return None
    raw = s.encode("utf-16-be", "surrogatepass")
    return " ".join(raw[i:i + 2].hex().upper() for i in range(0, len(raw), 2))


def text_vector(name, s, fn):
    return {"name": name, "input": units(s), "expected": units(fn(s))}


def doi_vector(name, s):
    result = lexical_doi(s)
    if result is None:
        return {"name": name, "input": units(s), "left": True}
    normalized, wrapper, shape = result
    return {"name": name, "input": units(s), "left": False, "normalized": units(normalized),
            "wrapper": wrapper, "hasDoiShape": shape}


class Lcg:
    """Fixed 64-bit linear congruential generator; the multiplier and increment are MMIX's."""

    def __init__(self, seed):
        self.state = seed

    def below(self, n):
        self.state = (self.state * 6364136223846793005 + 1442695040888963407) % (1 << 64)
        return (self.state >> 33) % n

    def pick(self, items):
        return items[self.below(len(items))]


TEXT_ALPHABET = (
    [chr(cp) for cp in WHITESPACE]
    + [chr(cp) for cp in NOT_WHITESPACE]
    + ["A", "a", "E", "e", "I", "i", "Z", "q", "7", "-", "'", ".", ",", "\u0000", "\u007f"]
    + ["\u0301", "\u0323", "\u0307", "\u0308", "\u00e9", "\u1ea1", "\u0227", "\u1e69"]
    + ["\u1100", "\u1161", "\u11a8", "\uac00", "\u0958", "\u0915", "\u093c"]
    + ["\u00df", "\u1e9e", "\u0130", "\u0131", "\u212a", "\u212b", "\u2126"]
    + ["\ufb01", "\u0430", "\u0410", "\u03b1", "\u0391", "\uff21", "\uff41"]
    + ["\U0001f600", "\U00010400", "\U00010428"]
)

DOI_PIECES = (
    [p for p, _ in WRAPPERS]
    + ["HTTPS://DOI.ORG/", "Http://Dx.Doi.Org/", "DOI:", "dOi:", "doi", "doi.org/"]
    + ["10.", "10", "1", "1234", "/", "//", ".", "a", "B", "%2F", "%2f", "?q=1", "#f", ")", ";", ","]
    + ["e\u0301", "\u00e9", "\u0131", "\u0130", "\u00df", "\u1e9e", "\u0430", "\uff24"]
    + ["\u200b", "\ufeff", "\u00ad", "\U0001f600", "\U00010400"]
    + [" ", "\u00a0", "\u0085", "\u2003", "\t", "\u001c", "\u0000", "\u007f"]
)


def main():
    # Sanity of the second implementation against values worked out by hand from the rules.
    assert canonical("  a\u2003\n b ") == "a b"
    assert canonical("\u001c") is None
    assert canonical("e\u0301") == "\u00e9"
    assert folded("I\u0130\u0131") == "ii\u0307\u0131"
    assert folded("\u1e9e\u00df") == "\u00df\u00df"
    assert folded("\u0391\u03a3") == "\u03b1\u03c2"
    assert lexical_doi(" DOI:10.1/AB ") == ("10.1/ab", "DoiScheme", True)
    assert lexical_doi("doi:doi:10.1/a") == ("doi:10.1/a", "DoiScheme", False)
    assert lexical_doi("10./x") == ("10./x", None, False)
    assert lexical_doi("10.1/") == ("10.1/", None, False)
    assert lexical_doi("doi:") is None
    assert lexical_doi("10.1/a 10.2/b") is None

    canonical_vectors = []
    folded_vectors = []
    doi_vectors = []

    def both(name, s):
        canonical_vectors.append(text_vector(name, s, canonical))
        folded_vectors.append(text_vector(name, s, folded))

    # Every whitespace code point at each position, next to letters that keep their case.
    for cp in WHITESPACE:
        ws = chr(cp)
        tag = "U+%04X" % cp
        both("ws-start " + tag, ws + "Qz")
        both("ws-middle " + tag, "Qz" + ws + "Az")
        both("ws-end " + tag, "Qz" + ws)
        both("ws-alone " + tag, ws)
    for cp in NOT_WHITESPACE:
        ch = chr(cp)
        tag = "U+%04X" % cp
        both("non-ws-start " + tag, ch + "Qz")
        both("non-ws-middle " + tag, "Qz" + ch + "Az")
        both("non-ws-end " + tag, "Qz" + ch)
        both("non-ws-alone " + tag, ch)
    for name, s in [
        ("empty", ""),
        ("high-surrogate-alone", "\ud800"),
        ("low-surrogate-alone", "\udc00"),
        ("high-surrogate-at-end", "Qz\ud83d"),
        ("low-surrogate-at-start", "\ude00Qz"),
        ("surrogates-reversed", "\ude00\ud83d"),
        ("surrogate-pair", "Qz\U0001f600"),
        ("decomposed-acute", "Re\u0301sume\u0301"),
        ("marks-below-then-above", "a\u0323\u0307"),
        ("marks-above-then-below", "a\u0307\u0323"),
        ("hangul-jamo", "\u1100\u1161\u11a8"),
        ("kelvin-sign", "\u212a"),
        ("angstrom-sign", "\u212b"),
        ("ohm-sign", "\u2126"),
        ("composition-exclusion", "\u0958"),
        ("ligature", "\ufb01n"),
        ("full-width", "\uff21\uff42\uff43"),
        ("cyrillic-a", "\u0410\u0430"),
        ("greek-alpha", "\u0391\u03b1"),
        ("turkish-letters", "I\u0130\u0131i"),
        ("sharp-s", "\u1e9e\u00df"),
        # J has no precomposed caron form and j does, so only the NFC after lowercasing composes it.
        ("composes-only-after-lowercasing", "J\u030c"),
    ]:
        both(name, s)

    rng = Lcg(0x4B31)
    for i in range(300):
        length = 1 + rng.below(9)
        both("mixed-text-%03d" % i, "".join(rng.pick(TEXT_ALPHABET) for _ in range(length)))

    # DOI values, one at each listed rule.
    for prefix, _ in WRAPPERS:
        doi_vectors.append(doi_vector("wrapper " + prefix, prefix + "10.1/Ab"))
        doi_vectors.append(doi_vector("wrapper-upper " + prefix, prefix.upper() + "10.1/Ab"))
        doi_vectors.append(doi_vector("wrapper-empty " + prefix, prefix))
        doi_vectors.append(doi_vector("wrapper-twice " + prefix, prefix + prefix + "10.1/Ab"))
    for name, s in [
        ("bare", "10.1234/Abc.Def"),
        ("padded", " \u2003\t10.1/a\u3000\n"),
        ("decomposed", "10.1/e\u0301"),
        ("composes-only-after-lowercasing", "10.1/J\u030c"),
        ("percent", "10.1/a%2Fb"),
        ("trailing-period", "10.1/a."),
        ("query", "10.1/a?b=C"),
        ("fragment", "10.1/a#B"),
        ("shape-empty-registrant", "10./x"),
        ("shape-empty-suffix", "10.1/"),
        ("shape-double-slash", "10.1//"),
        ("shape-leading-slash", "10.//x"),
        ("shape-no-slash", "10.1"),
        ("shape-letters", "10.Ab/Cd"),
        ("landing-page", "https://example.org/article/10.1/x"),
        ("look-alike-dotless-i", "do\u0131:10.1/a"),
        ("look-alike-cyrillic-o", "d\u043ei:10.1/a"),
        ("look-alike-long-s", "http\u017f://doi.org/10.1/a"),
        ("look-alike-full-width", "\uff24\uff2f\uff29:10.1/a"),
        ("capital-dotted-i", "DO\u0130:10.1/a"),
        ("doi-inside-url", "https://doi.org/doi:10.1/a"),
        ("url-inside-doi", "doi:https://doi.org/10.1/a"),
        ("two-values-space", "10.1/a 10.2/b"),
        ("two-values-nbsp", "10.1/a\u00a010.2/b"),
        ("two-values-comma", "10.1/a,10.2/b"),
        ("control-inside", "10.1/\u0000a"),
        ("information-separator-inside", "10.1/\u001ca"),
        ("next-line-inside", "10.1/\u0085a"),
        ("next-line-at-ends", "\u008510.1/a\u0085"),
        ("information-separator-at-end", "10.1/a\u001c"),
        ("zero-width-inside", "10.1/\u200ba"),
        ("high-surrogate", "10.1/\ud800"),
        ("at-limit", "10.1/" + "a" * (MAX_TOKEN - 5)),
        ("above-limit", "10.1/" + "a" * (MAX_TOKEN - 4)),
        ("above-limit-only-before-nfc", "10.1/" + "a" * (MAX_TOKEN - 6) + "e\u0301"),
        ("above-limit-only-after-nfc", "10.1/" + "a" * (MAX_TOKEN - 6) + "\u0958"),
        ("limit-counts-the-wrapper", "https://doi.org/" + "a" * (MAX_TOKEN - 15)),
        ("limit-with-padding", " " + "10.1/" + "a" * (MAX_TOKEN - 5) + " "),
        ("expansion-after-limit", "\u0130" * MAX_TOKEN),
    ]:
        doi_vectors.append(doi_vector(name, s))

    rng = Lcg(0xD01)
    for i in range(300):
        count = 1 + rng.below(6)
        doi_vectors.append(doi_vector(
            "mixed-doi-%03d" % i, "".join(rng.pick(DOI_PIECES) for _ in range(count))))

    doc = {
        "generator": "tests/contracts/tools/gen_text_normalization_vectors.py",
        "version": VERSION,
        "synthetic": True,
        "encoding": "space-separated UTF-16 code units in hex; a null expected value means Left",
        "whitespace": ["%04X" % cp for cp in WHITESPACE],
        "notWhitespace": ["%04X" % cp for cp in NOT_WHITESPACE],
        "canonical": canonical_vectors,
        "folded": folded_vectors,
        "lexicalDoi": doi_vectors,
    }
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n"


if __name__ == "__main__":
    text = main()
    path = os.path.join(RES, OUT)
    if "--check" in sys.argv:
        try:
            with open(path, encoding="utf-8") as fh:
                committed = fh.read()
        except FileNotFoundError:
            sys.stderr.write("missing: " + OUT + "\n")
            sys.exit(1)
        if committed != text:
            sys.stderr.write("differs from regeneration: " + OUT + "\n")
            sys.exit(1)
        print("identical (1 file)")
    else:
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(text)
        print("wrote " + path)
