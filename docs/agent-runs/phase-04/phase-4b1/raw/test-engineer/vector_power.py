"""Throwaway: does the committed vector set notice a broken second implementation? Takes the generator path."""
import importlib.util, json, sys, unicodedata, urllib.parse
path = sys.argv[1]
def load():
    spec = importlib.util.spec_from_file_location("gen", path)
    m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m); return m
base = load()
doc = json.load(open(base.os.path.join(base.RES, base.OUT), encoding="utf-8"))
def dec(u): return "" if u == "" else "".join(chr(int(x,16)) for x in u.split(" ")).encode("utf-16-be","surrogatepass").decode("utf-16-be","surrogatepass")
def differing(m):
    n = {"canonical":0,"folded":0,"lexicalDoi":0}
    for key, fn in (("canonical",m.canonical),("folded",m.folded)):
        for v in doc[key]:
            s = dec(v["input"]); e = None if v["expected"] is None else dec(v["expected"])
            if fn(s) != e: n[key]+=1
    for v in doc["lexicalDoi"]:
        s = dec(v["input"]); r = m.lexical_doi(s)
        e = None if v["left"] else (dec(v["normalized"]), v["wrapper"], v["hasDoiShape"])
        if r != e: n["lexicalDoi"]+=1
    return n
def mut(name, patch):
    m = load(); patch(m); d = differing(m); print(f"{'CAUGHT' if sum(d.values()) else 'MISSED':6} {name}: {d}")
print("control", differing(load()))
def m_no_nfc(m): m.nfc = lambda s: s
def m_strip(m): m.trim = lambda s: s.strip()
def m_nocollapse(m): m.collapse = lambda s: s
def add_ws(m, cp): m.WHITESPACE_SET = m.WHITESPACE_SET | {cp}
def rm_ws(m, cp): m.WHITESPACE_SET = m.WHITESPACE_SET - {cp}
def m_casefold(m):
    m.folded = lambda s: (lambda c: None if c is None else m.nfc(c.casefold()))(m.canonical(s))
def m_no_final_nfc_fold(m):
    m.folded = lambda s: (lambda c: None if c is None else c.lower())(m.canonical(s))
def m_unicode_wrapper(m): m.ascii_lower = lambda s: s.casefold().replace("ı","i")
def m_recursive(m):
    orig = m.lexical_doi
    def f(s):
        r = orig(s)
        while r and r[1] and orig(r[0]) and orig(r[0])[1]: r = (orig(r[0])[0], r[1], orig(r[0])[2])
        return r
    m.lexical_doi = f
def m_shape_lo(m):
    def f(n):
        if not n.startswith("10."): return False
        rest=n[3:]; i=rest.find("/"); return i>=0 and i<len(rest)-1
    m.has_doi_shape=f
def m_shape_hi(m):
    def f(n):
        if not n.startswith("10."): return False
        rest=n[3:]; i=rest.find("/"); return i>=1
    m.has_doi_shape=f
def m_limit(m): m.MAX_TOKEN = 513
def post(m, g):
    orig=m.lexical_doi
    def f(s):
        r=orig(s)
        if r is None: return None
        n=g(r[0]); return (n,r[1],m.has_doi_shape(n))
    m.lexical_doi=f
def m_blank_pred(m): m.is_blank = lambda s: all(ord(c) in m.WHITESPACE_SET for c in s)
def m_tok_before_nfc(m):
    orig=m.lexical_doi; tok=m.is_token
    m.lexical_doi=lambda s: None if (not m.has_unpaired_surrogate(s) and not tok(m.trim(s))) else orig(s)
for name,p in [("no NFC",m_no_nfc),("str.strip trim",m_strip),("no collapse",m_nocollapse),
  ("U+200B is whitespace",lambda m:add_ws(m,0x200b)),("U+FEFF is whitespace",lambda m:add_ws(m,0xfeff)),
  ("U+001C is whitespace",lambda m:add_ws(m,0x1c)),("U+0085 not whitespace",lambda m:rm_ws(m,0x85)),("U+2029 not whitespace",lambda m:rm_ws(m,0x2029)),
  ("casefold",m_casefold),("no NFC after lower",m_no_final_nfc_fold),("Unicode-aware wrapper match",m_unicode_wrapper),
  ("recursive unwrap",m_recursive),("shape allows empty registrant",m_shape_lo),("shape allows empty suffix",m_shape_hi),
  ("token limit 513",m_limit),("percent decoding",lambda m:post(m,urllib.parse.unquote)),("strip trailing period",lambda m:post(m,lambda n:n.rstrip("."))),
  ("strip query",lambda m:post(m,lambda n:n.split("?")[0])),("isBlank uses only the predicate",m_blank_pred),("token check before NFC",m_tok_before_nfc),
  ("NFKC",lambda m:setattr(m,"nfc",lambda s:unicodedata.normalize("NFKC",s)))]:
    mut(name,p)
