"""4K-ISSUE-DSE-7: run the capture's --plan in process with a FAIL-HARD tripwire on datasets/cache (not a test module).
Every os.stat/lstat/scandir/listdir/open call and every audited open is checked BEFORE it runs; a path under datasets/cache
raises instead of being accessed. Also counts calls, so the tripwire is shown to be live."""
import io, os, sys, contextlib
ROOT = "/home/namkhanh/ScholarChain"
CACHE = os.path.join(ROOT, "datasets", "cache")
sys.path[:0] = [f"{ROOT}/datasets/scripts"]
hits, seen = [], {"n": 0}

def check(path):
    try:
        p = os.fspath(path)
    except TypeError:
        return
    if isinstance(p, bytes):
        p = p.decode("utf-8", "replace")
    if not isinstance(p, str):
        return
    seen["n"] += 1
    a = os.path.normpath(p if os.path.isabs(p) else os.path.join(os.getcwd(), p))
    if a == CACHE or a.startswith(CACHE + os.sep):
        hits.append(a)
        raise AssertionError("TRIPWIRE: a datasets/cache path was requested")

def wrap(fn):
    def inner(path=".", *a, **k):
        check(path)
        return fn(path, *a, **k)
    return inner

for name in ("stat", "lstat", "scandir", "listdir", "open"):
    setattr(os, name, wrap(getattr(os, name)))
sys.addaudithook(lambda event, args: check(args[0]) if event in ("open", "os.listdir", "os.scandir") and args else None)

import capture_orcid_anchor_batch as cap  # noqa: E402
out = io.StringIO()
with contextlib.redirect_stdout(out):
    code = cap.main(["--plan"])
print(out.getvalue(), end="")
print(f"TRIPWIRE: exit {code}; path checks {seen['n']}; datasets/cache requests {len(hits)}", file=sys.stderr)
