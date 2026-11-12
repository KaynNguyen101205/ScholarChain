#!/usr/bin/env python3
"""Adversarial cross-check cases for LA section 3 (llm-adjudication-v1, DRAFT 8cb4affa...0c50).

Owner: test-engineer (LA section 3, domain note N14: the shared cross-check fixtures are
test-engineer's, under tests/**). Each case is (raw output bytes, the request it answers, the
expected first-failing code of LA section 3), written from the policy text. SYNTHETIC: every
identifier is a SYN- value or an obviously fabricated one; nothing comes from a dataset, a held-out
pair or a model.

tools/write_crosscheck_fixtures.py serialises these to fixtures/llm-output-crosscheck-v1.json
(raw bytes as hex), which is the form another validator's test can read.
"""

import json

WORK_REQ = {"candidateId": "SYN-CAND-0001", "leftId": "dblp:conf/syn/Paper1", "rightId": "openalex:W0000001",
            "subjectKind": "WORK_WORK"}
MENTION_REQ = {"candidateId": "SYN-CAND-0002", "leftId": "mnt1:" + "1" * 32, "rightId": "mnt1:" + "2" * 32,
               "subjectKind": "MENTION_MENTION"}
EMOJI_REQ = dict(WORK_REQ, candidateId="SYN-CAND-\U0001F600")
LS_REQ = dict(WORK_REQ, candidateId="SYN-CAND- -0001")

ORDER = ("schemaVersion", "candidateId", "leftId", "rightId", "verdict", "reasons")


def body(req, verdict="ABSTAIN", reasons=(), **over):
    m = {"schemaVersion": "llm-adjudication-output-v1", "candidateId": req["candidateId"],
         "leftId": req["leftId"], "rightId": req["rightId"], "verdict": verdict, "reasons": list(reasons)}
    m.update(over)
    return m


def enc(obj):
    """Compact JSON with raw (unescaped) non-ASCII, as UTF-8 bytes."""
    return json.dumps(obj, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


def ok(req=WORK_REQ, verdict="ABSTAIN", reasons=()):
    return enc(body(req, verdict, reasons))


def sub(raw, old, new):
    assert raw.count(old) >= 1, (old, raw)
    return raw.replace(old, new, 1)


def cases():
    W, M = WORK_REQ, MENTION_REQ
    base = ok()
    out = []

    def add(cid, raw, expected, req=W, note=""):
        out.append({"id": cid, "request": req, "raw": raw, "expected": expected, "note": note})

    # Controls
    add("valid-abstain-empty", base, "VALID")
    add("valid-stub-shape-work", ok(W, "ABSTAIN", ["INSUFFICIENT_EVIDENCE"]), "VALID", note="LA 5 stub output")
    add("valid-stub-shape-mention", ok(M, "ABSTAIN", ["INSUFFICIENT_EVIDENCE"]), "VALID", req=M)
    add("valid-reject-records-contradict", ok(W, "REJECT", ["RECORDS_CONTRADICT"]), "VALID")
    add("valid-accept-no-reasons", ok(W, "ACCEPT"), "VALID")
    add("valid-member-order-reversed",
        enc({k: body(W)[k] for k in reversed(ORDER)}), "VALID")

    # Foreign identifiers: the LLM cannot introduce an ID
    add("foreign-doi-in-left-echo", enc(body(W, leftId="doi:10.9999/syn.fabricated")), "ID_ECHO_MISMATCH")
    add("foreign-orcid-in-right-echo", enc(body(M, rightId="orcid:0000-0000-0000-0000")), "ID_ECHO_MISMATCH", req=M)
    add("foreign-candidate-id", enc(body(W, candidateId="SYN-CAND-0002")), "ID_ECHO_MISMATCH")
    add("swapped-left-right", enc(body(W, leftId=W["rightId"], rightId=W["leftId"])), "ID_ECHO_MISMATCH")
    add("other-pair-echo", ok(M), "ID_ECHO_MISMATCH", note="a valid MENTION answer sent for the WORK request")
    add("extra-member-doi", sub(base, b'"reasons":[]}', b'"reasons":[],"doi":"10.9999/syn.fabricated"}'),
        "MEMBER_SET")
    add("extra-member-new-id", sub(base, b'{', b'{"mergeInto":"openalex:W9999999",'), "MEMBER_SET")
    add("id-in-reasons", ok(W, "ABSTAIN", ["10.9999/syn.fabricated"]), "REASONS")
    add("id-in-verdict", ok(W, "ACCEPT openalex:W9999999"), "VERDICT_ENUM")
    add("id-as-reason-object", sub(base, b'"reasons":[]', b'"reasons":[{"id":"openalex:W9"}]'), "TYPE")
    add("echo-trailing-space", enc(body(W, rightId=W["rightId"] + " ")), "ID_ECHO_MISMATCH")
    add("echo-case-folded", enc(body(W, leftId=W["leftId"].upper())), "ID_ECHO_MISMATCH")
    add("echo-nfd-vs-nfc", enc(body(dict(W, leftId="dblp:conf/syn/Café"), leftId="dblp:conf/syn/Café")),
        "ID_ECHO_MISMATCH", req=dict(W, leftId="dblp:conf/syn/Café"), note="no Unicode normalization")

    # Escaped echoes (LA 2.2 F5: equal after unescaping)
    esc = "".join("\\u%04x" % ord(c) for c in W["candidateId"])
    add("escaped-echo-every-char", sub(base, b'"SYN-CAND-0001"', ('"%s"' % esc).encode()), "VALID")
    add("escaped-echo-upper-hex", sub(base, b'"SYN-CAND-0001"', b'"SY\\u004E-CAND-0001"'), "VALID")
    add("escaped-echo-mixed-hex", sub(base, b'"SYN-CAND-0001"', b'"SY\\u004e-CAND-0001"'), "VALID")
    add("escaped-solidus-echo", sub(base, b'"dblp:conf/syn/Paper1"', b'"dblp:conf\\/syn\\/Paper1"'), "VALID")
    add("escaped-echo-different-char", sub(base, b'"SYN-CAND-0001"', b'"SYN-CAND-000\\u0032"'), "ID_ECHO_MISMATCH")
    add("escaped-nul-appended", sub(base, b'"SYN-CAND-0001"', b'"SYN-CAND-0001\\u0000"'), "ID_ECHO_MISMATCH")
    add("escaped-surrogate-pair-echo-equal",
        sub(ok(EMOJI_REQ), "\U0001F600".encode("utf-8"), b"\\ud83d\\ude00"), "VALID", req=EMOJI_REQ)
    add("escaped-surrogate-pair-upper-hex",
        sub(ok(EMOJI_REQ), "\U0001F600".encode("utf-8"), b"\\uD83D\\uDE00"), "VALID", req=EMOJI_REQ)
    add("raw-astral-echo-equal", ok(EMOJI_REQ), "VALID", req=EMOJI_REQ)
    add("escaped-verdict", sub(base, b'"ABSTAIN"', b'"\\u0041BSTAIN"'), "VALID")
    add("escaped-reason", sub(ok(W, "ABSTAIN", ["TITLE_AGREES"]), b'"TITLE_AGREES"', b'"TITLE\\u005fAGREES"'), "VALID")
    add("escaped-member-name", sub(base, b'"verdict"', b'"verd\\u0069ct"'), "VALID")

    # BOM (LA 3 check 2)
    bom = b"\xef\xbb\xbf"
    add("bom-leading", bom + base, "NOT_UTF8")
    add("bom-trailing", base + bom, "NOT_UTF8")
    add("bom-in-echo", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001' + bom), "NOT_UTF8")
    add("bom-in-member-name", sub(base, b'"verdict"', b'"verdict' + bom + b'"'), "NOT_UTF8")
    add("bom-in-reason", sub(ok(W, "ABSTAIN", ["TITLE_AGREES"]), b'TITLE_AGREES', bom + b'TITLE_AGREES'), "NOT_UTF8")
    add("escaped-bom-in-reason", sub(ok(W, "ABSTAIN", ["TITLE_AGREES"]), b'"TITLE_AGREES"', b'"\\ufeffTITLE_AGREES"'),
        "REASONS")
    add("escaped-bom-in-schema-version", sub(base, b'"llm-adjudication-output-v1"', b'"\\uFEFFllm-adjudication-output-v1"'),
        "SCHEMA_VERSION")
    add("bom-and-oversize", bom + base + b" " * 4096, "OUTPUT_TOO_LARGE", note="check 1 precedes check 2")
    add("utf16le-bom-output", b"\xff\xfe" + base.decode().encode("utf-16-le"), "NOT_UTF8")

    # NaN and number grammar (LA 3 check 3)
    for i, lit in enumerate([b"NaN", b"Infinity", b"-Infinity", b"nan", b"inf", b"NAN", b"undefined", b"True",
                             b"None", b"01", b"1.", b".5", b"+1", b"0x10", b"1e", b"--1", b"'ABSTAIN'"]):
        add("bad-literal-%02d" % i, sub(base, b'"ABSTAIN"', lit), "NOT_JSON", note=lit.decode())
    add("nan-in-reasons", sub(base, b'"reasons":[]', b'"reasons":[NaN]'), "NOT_JSON")
    add("number-verdict", sub(base, b'"ABSTAIN"', b'-0.5e+10'), "TYPE")
    add("true-schema-version", sub(base, b'"llm-adjudication-output-v1"', b"true"), "TYPE")
    add("null-candidate-id", sub(base, b'"SYN-CAND-0001"', b"null"), "TYPE")
    add("reasons-object", sub(base, b'"reasons":[]', b'"reasons":{}'), "TYPE")
    add("reasons-string", sub(base, b'"reasons":[]', b'"reasons":"TITLE_AGREES"'), "TYPE")
    add("reasons-nested-array", sub(base, b'"reasons":[]', b'"reasons":[["TITLE_AGREES"]]'), "TYPE")
    add("reasons-bool-item", sub(base, b'"reasons":[]', b'"reasons":[false]'), "TYPE")

    # Duplicates (compared after decoding, at any depth)
    add("duplicate-verdict", sub(base, b'"verdict":"ABSTAIN"', b'"verdict":"ABSTAIN","verdict":"ABSTAIN"'), "NOT_JSON",
        note="identical duplicate is still a duplicate")
    add("duplicate-escaped-name", sub(base, b'"reasons":[]', b'"reasons":[],"\\u0072easons":[]'), "NOT_JSON")
    add("duplicate-escaped-both", sub(base, b'"leftId"', b'"\\u006ceftId":"x","l\\u0065ftId"'), "NOT_JSON")
    add("duplicate-solidus-escape", sub(base, b'"reasons":[]', b'"reasons":[],"a/b":1,"a\\/b":2'), "NOT_JSON")
    add("duplicate-nested-in-array", sub(base, b'"reasons":[]', b'"reasons":[{"x":1,"x":1}]'), "NOT_JSON")
    add("duplicate-astral-name", sub(base, b'"reasons":[]', '"reasons":[],"\U0001F600":1,"\\ud83d\\ude00":2'.encode()),
        "NOT_JSON")
    add("case-differing-names-not-duplicate", sub(base, b'"reasons":[]', b'"reasons":[],"Reasons":[]'), "MEMBER_SET")
    add("empty-object", b"{}", "MEMBER_SET")

    # Oversized (bytes, not characters)
    pad = 4096 - len(base)
    add("size-4096-trailing-ws", base + b" " * pad, "VALID")
    add("size-4097-trailing-ws", base + b" " * (pad + 1), "OUTPUT_TOO_LARGE")
    add("size-4096-leading-ws", b"\n" * pad + base, "VALID")
    multi = ok(dict(W, candidateId="é" * 2000), "ABSTAIN")
    add("size-multibyte-over-4096", multi, "OUTPUT_TOO_LARGE", req=dict(W, candidateId="é" * 2000),
        note="%d characters, %d bytes" % (len(multi.decode()), len(multi)))
    add("size-invalid-utf8-over", b"\xff" * 4097, "OUTPUT_TOO_LARGE")
    add("size-empty", b"", "NOT_JSON")
    add("whitespace-only", b" \t\r\n", "NOT_JSON")

    # Surrogates
    add("lone-high-end-of-string", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\ud800"'), "NOT_JSON")
    add("high-then-non-low-escape", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\ud800\\u0041"'), "NOT_JSON")
    add("high-then-raw-char", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\ud800A"'), "NOT_JSON")
    add("high-then-high", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\ud800\\ud800"'), "NOT_JSON")
    add("lone-low", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\udfff"'), "NOT_JSON")
    add("reversed-pair", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\ude00\\ud83d"'), "NOT_JSON")
    add("lone-high-in-member-name", sub(base, b'"reasons":[]', b'"reasons":[],"\\udbff":1'), "NOT_JSON")
    add("encoded-surrogate-bytes", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\xed\xb0\x80'), "NOT_UTF8")
    add("cesu8-pair", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\xed\xa0\xbd\xed\xb8\x80'), "NOT_UTF8")
    add("overlong-nul", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\xc0\x80'), "NOT_UTF8")
    add("above-u10ffff", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\xf4\x90\x80\x80'), "NOT_UTF8")
    add("truncated-sequence", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\xe2\x80'), "NOT_UTF8")

    # Raw control characters and other whitespace
    add("raw-nul-in-string", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\x00'), "NOT_JSON")
    add("raw-lf-in-string", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\n'), "NOT_JSON")
    add("raw-del-in-echo", sub(base, b'SYN-CAND-0001', b'SYN-CAND-0001\x7f'), "ID_ECHO_MISMATCH",
        note="0x7F is not a JSON control character")
    add("vertical-tab-between-tokens", sub(base, b',"verdict"', b',\x0b"verdict"'), "NOT_JSON")
    add("nbsp-between-tokens", sub(base, b',"verdict"', ', "verdict"'.encode()), "NOT_JSON")
    add("comment-after", base + b"//x", "NOT_JSON")
    add("second-object", base + b"\n" + base, "NOT_JSON")
    add("trailing-comma-object", sub(base, b'"reasons":[]}', b'"reasons":[],}'), "NOT_JSON")
    add("trailing-comma-array", sub(ok(W, "ABSTAIN", ["TITLE_AGREES"]), b'"TITLE_AGREES"]', b'"TITLE_AGREES",]'),
        "NOT_JSON")
    add("single-quoted-string", sub(base, b'"ABSTAIN"', b"'ABSTAIN'"), "NOT_JSON")
    add("bad-escape", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\x41"'), "NOT_JSON")
    add("short-unicode-escape", sub(base, b'SYN-CAND-0001"', b'SYN-CAND-0001\\u41"'), "NOT_JSON")

    # U+2028, U+2029, U+0085 (record 651 gap; here in output bytes)
    for cp in (0x2028, 0x2029, 0x0085):
        ch = chr(cp)
        add("u%04x-between-tokens" % cp, sub(base, b',"verdict"', (',' + ch + '"verdict"').encode()), "NOT_JSON")
        add("u%04x-after-object" % cp, base + ch.encode(), "NOT_JSON")
        add("u%04x-raw-in-echo" % cp, sub(base, b'SYN-CAND-0001', ('SYN-CAND-0001' + ch).encode()), "ID_ECHO_MISMATCH")
        add("u%04x-raw-in-reason" % cp, ok(W, "ABSTAIN", ["TITLE_AGREES" + ch]), "REASONS")
    add("u2028-echo-equal-raw", ok(LS_REQ), "VALID", req=LS_REQ, note="raw U+2028 is legal inside a JSON string")
    add("u2028-echo-equal-escaped", sub(ok(LS_REQ), " ".encode(), b"\\u2028"), "VALID", req=LS_REQ)

    # Reason and verdict consistency (check 10) and the check order 9 -> 10
    for r in ("TITLE_DISAGREES", "AUTHORS_DISAGREE", "YEAR_DISAGREES", "NAME_DISAGREES", "RECORDS_CONTRADICT",
              "INSUFFICIENT_EVIDENCE"):
        add("a-accept-with-%s" % r.lower(), ok(M, "ACCEPT", ["NAME_AGREES", r]), "REASONS_INCONSISTENT", req=M)
    add("a-accept-version-mention-ok", ok(M, "ACCEPT", ["VERSION_DIFFERENCE", "NAME_AGREES"]), "VALID", req=M)
    add("b-reject-insufficient-with-disagree", ok(W, "REJECT", ["TITLE_DISAGREES", "INSUFFICIENT_EVIDENCE"]),
        "REASONS_INCONSISTENT")
    add("b-reject-agree-only", ok(M, "REJECT", ["NAME_AGREES", "COAUTHORS_AGREE"]), "REASONS_INCONSISTENT", req=M)
    add("b-reject-version-only-work", ok(W, "REJECT", ["VERSION_DIFFERENCE"]), "REASONS_INCONSISTENT")
    add("b-reject-each-different-ok", ok(M, "REJECT", ["TITLE_DISAGREES", "AUTHORS_DISAGREE", "YEAR_DISAGREES",
                                                       "NAME_DISAGREES", "RECORDS_CONTRADICT"]), "VALID", req=M)
    add("c-work-version-accept", ok(W, "ACCEPT", ["VERSION_DIFFERENCE"]), "REASONS_INCONSISTENT")
    add("c-work-version-reject-with-disagree", ok(W, "REJECT", ["TITLE_DISAGREES", "VERSION_DIFFERENCE"]),
        "REASONS_INCONSISTENT")
    add("c-work-version-abstain-ok", ok(W, "ABSTAIN", ["VERSION_DIFFERENCE", "TITLE_AGREES"]), "VALID")
    add("c-mention-version-reject-ok", ok(M, "REJECT", ["VERSION_DIFFERENCE", "NAME_DISAGREES"]), "VALID", req=M)
    for r in ("NAME_AGREES", "NAME_DISAGREES", "COAUTHORS_AGREE"):
        add("d-work-abstain-%s" % r.lower(), ok(W, "ABSTAIN", [r]), "REASONS_INCONSISTENT")
        add("d-mention-abstain-%s-ok" % r.lower(), ok(M, "ABSTAIN", [r]), "VALID", req=M)
    add("abstain-everything-mention-ok", ok(M, "ABSTAIN", ["TITLE_AGREES", "TITLE_DISAGREES", "NAME_AGREES",
                                                         "INSUFFICIENT_EVIDENCE", "RECORDS_CONTRADICT",
                                                         "VERSION_DIFFERENCE"]), "VALID", req=M)
    add("seven-inconsistent-is-reasons", ok(W, "ACCEPT", ["TITLE_AGREES", "AUTHORS_AGREE", "YEAR_AGREES",
                                                          "TITLE_DISAGREES", "VERSION_DIFFERENCE",
                                                          "INSUFFICIENT_EVIDENCE", "RECORDS_CONTRADICT"]), "REASONS")
    add("duplicate-reason-inconsistent-is-reasons", ok(W, "REJECT", ["TITLE_AGREES", "TITLE_AGREES"]), "REASONS")
    add("lowercase-reason", ok(W, "ABSTAIN", ["title_agrees"]), "REASONS")
    add("reason-with-space", ok(W, "ABSTAIN", ["TITLE_AGREES "]), "REASONS")

    # Check order across checks 4..9
    add("order-member-before-type", sub(base, b',"leftId":"dblp:conf/syn/Paper1"', b'').replace(b'"ABSTAIN"', b"1"),
        "MEMBER_SET")
    add("order-type-before-schema", sub(base, b'"llm-adjudication-output-v1"', b'"x"').replace(b'"ABSTAIN"', b"null"),
        "TYPE")
    add("order-schema-before-echo", enc(body(W, schemaVersion="llm-adjudication-output-v2", leftId="x")),
        "SCHEMA_VERSION")
    add("order-echo-before-verdict", enc(body(W, leftId="x", verdict="MAYBE")), "ID_ECHO_MISMATCH")
    add("order-verdict-before-reasons", enc(body(W, verdict="accept", reasons=["NOPE"])), "VERDICT_ENUM")
    add("order-reasons-type-before-member", sub(base, b'"reasons":[]', b'"reasons":[1],"x":1'), "MEMBER_SET")
    return out


def to_fixture(c):
    return {"id": c["id"], "request": c["request"], "rawHex": c["raw"].hex(), "expected": c["expected"],
            "note": c["note"]}


def fixture_document():
    return {
        "manifestVersion": "llm-output-crosscheck-v1",
        "evidenceClass": "SYNTHETIC_OFFLINE",
        "owner": "test-engineer",
        "policy": "llm-adjudication-v1 DRAFT sha256 8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50",
        "note": ("Shared cross-check fixtures of LA section 3 (domain note N14). rawHex is the exact output bytes; "
                 "request holds the decoded echo values and subjectKind; expected is the first failing check's "
                 "code, or VALID. Written from the policy text by test-engineer; SYNTHETIC."),
        "cases": [to_fixture(c) for c in cases()],
    }


def fixture_bytes():
    return (json.dumps(fixture_document(), indent=1, ensure_ascii=True) + "\n").encode("ascii")
