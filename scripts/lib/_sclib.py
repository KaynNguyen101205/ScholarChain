"""Shared helpers for the ScholarChain pure validators under scripts/lib/.

Every validator in this directory is PURE:
- it reads only the files and arguments named on its command line;
- it prints a verdict line (and KEY=VALUE facts) on stdout, diagnostics on stderr;
- it never spawns a subprocess, never opens a network connection, never calls terraform, aws,
  docker, git or sbt, and never creates, changes or deletes a file;
- facts that need a tool (HEAD SHA, dirty flag, plan SHA-256, the current time) arrive as
  explicit arguments, so the validators are testable without any operator script.

Run every validator as `python3 -I -B scripts/lib/<name>.py ...`. Under -I the script directory
is not on sys.path, so validators load this helper by explicit path with load_sibling().

Exit codes (shared with the shell scripts):
  0 ok, 1 gate failure, 2 usage or unreadable input, 3 pending dependency, 4 refused by safety
  or approval.
"""

import hashlib
import importlib.util
import json
import os
import re
import sys
from datetime import datetime, timezone

sys.dont_write_bytecode = True

EX_OK = 0
EX_GATE = 1
EX_USAGE = 2
EX_PENDING = 3
EX_REFUSED = 4

LABELS = ("DRY_RUN", "LOCAL_FIXTURE", "REAL_INTEGRATED")

SHA40 = re.compile(r"^[0-9a-f]{40}$")
SHA256 = re.compile(r"^[0-9a-f]{64}$")
ACCOUNT = re.compile(r"^[0-9]{12}$")
REGION = re.compile(r"^[a-z]{2}(-gov)?-[a-z]+-[0-9]$")
ENV_NAME = re.compile(r"^[a-z][a-z0-9-]{1,30}$")
UTC_TS = re.compile(r"^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$")
SAFE_TOKEN = re.compile(r"^[A-Za-z0-9._:-]{1,128}$")
SAFE_TEXT = re.compile(r"^[^\x00-\x1f\x7f]{1,512}$")

# The project-wide runtime ceiling across AWS and external providers (P13-01 work order).
PROJECT_USD_CEILING = 25.0

MAX_JSON_BYTES = 16 * 1024 * 1024


class Refusal(Exception):
    """A check failed. code is the exit code, reason a stable UPPER_SNAKE word."""

    def __init__(self, code, reason, detail=""):
        super().__init__(detail or reason)
        self.code = code
        self.reason = reason
        self.detail = detail


def fail(code, reason, detail=""):
    raise Refusal(code, reason, detail)


def load_sibling(name):
    """Loads scripts/lib/<name>.py by explicit path (sys.path is isolated under -I)."""
    here = os.path.dirname(os.path.realpath(__file__))
    path = os.path.join(here, name + ".py")
    spec = importlib.util.spec_from_file_location("sc_" + name, path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def read_bytes(path, limit=MAX_JSON_BYTES, what="input"):
    try:
        st = os.stat(path, follow_symlinks=False)
    except OSError:
        fail(EX_USAGE, "INPUT_UNREADABLE", "%s does not exist or cannot be read: %s" % (what, path))
    if os.path.islink(path):
        fail(EX_REFUSED, "INPUT_IS_SYMLINK", "%s must not be a symbolic link: %s" % (what, path))
    if not os.path.isfile(path):
        fail(EX_USAGE, "INPUT_NOT_FILE", "%s is not a regular file: %s" % (what, path))
    if st.st_size > limit:
        fail(EX_REFUSED, "INPUT_TOO_LARGE", "%s exceeds %d bytes: %s" % (what, limit, path))
    with open(path, "rb") as f:
        return f.read(limit + 1)


def sha256_file(path, limit=4 * 1024 * 1024 * 1024):
    h = hashlib.sha256()
    n = 0
    with open(path, "rb") as f:
        while True:
            chunk = f.read(1 << 20)
            if not chunk:
                break
            n += len(chunk)
            if n > limit:
                fail(EX_REFUSED, "INPUT_TOO_LARGE", path)
            h.update(chunk)
    return h.hexdigest()


def git_blob_sha1(data):
    """The Git object ID of a blob with these bytes (no git call needed)."""
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


def _no_dupes(pairs):
    seen = {}
    for k, v in pairs:
        if k in seen:
            fail(EX_REFUSED, "DUPLICATE_KEY", "duplicate JSON key: %s" % k)
        seen[k] = v
    return seen


def _no_constant(name):
    fail(EX_REFUSED, "NON_FINITE_NUMBER", "JSON constant %s is not allowed" % name)


def parse_json_bytes(data, what="input"):
    try:
        text = data.decode("utf-8")
    except UnicodeDecodeError:
        fail(EX_REFUSED, "NOT_UTF8", "%s is not UTF-8" % what)
    try:
        return json.loads(text, object_pairs_hook=_no_dupes, parse_constant=_no_constant)
    except Refusal:
        raise
    except ValueError as e:
        fail(EX_REFUSED, "MALFORMED_JSON", "%s is not valid JSON: %s" % (what, e))


def load_json(path, what="input", limit=MAX_JSON_BYTES):
    return parse_json_bytes(read_bytes(path, limit, what), what)


def parse_ts(value, field):
    if not isinstance(value, str) or not UTC_TS.match(value):
        fail(EX_REFUSED, "BAD_TIMESTAMP", "%s must be YYYY-MM-DDTHH:MM:SSZ" % field)
    try:
        return datetime.strptime(value, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
    except ValueError:
        fail(EX_REFUSED, "BAD_TIMESTAMP", "%s is not a real UTC time" % field)


def iso(dt):
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def expect_keys(obj, where, required, optional=()):
    """Allowlisted object: every required key present, no key outside required + optional."""
    if not isinstance(obj, dict):
        fail(EX_REFUSED, "WRONG_TYPE", "%s must be an object" % where)
    allowed = set(required) | set(optional)
    for k in obj:
        if k not in allowed:
            fail(EX_REFUSED, "UNKNOWN_KEY", "%s has a key outside the schema: %s" % (where, k))
    for k in required:
        if k not in obj:
            fail(EX_REFUSED, "MISSING_KEY", "%s lacks required key %s" % (where, k))
    return obj


def expect_str(value, where, pattern=None, maxlen=512):
    if not isinstance(value, str) or not value or len(value) > maxlen:
        fail(EX_REFUSED, "WRONG_TYPE", "%s must be a non-empty string of at most %d characters" % (where, maxlen))
    if pattern is not None and not pattern.match(value):
        fail(EX_REFUSED, "BAD_VALUE", "%s does not match %s" % (where, pattern.pattern))
    return value


def expect_int(value, where, lo, hi):
    if isinstance(value, bool) or not isinstance(value, int) or value < lo or value > hi:
        fail(EX_REFUSED, "BAD_VALUE", "%s must be an integer in [%d, %d]" % (where, lo, hi))
    return value


def expect_number(value, where, lo, hi):
    if isinstance(value, bool) or not isinstance(value, (int, float)) or value < lo or value > hi:
        fail(EX_REFUSED, "BAD_VALUE", "%s must be a number in [%s, %s]" % (where, lo, hi))
    return value


def expect_list(value, where, lo=0, hi=1000):
    if not isinstance(value, list) or len(value) < lo or len(value) > hi:
        fail(EX_REFUSED, "WRONG_TYPE", "%s must be a list of %d to %d items" % (where, lo, hi))
    return value


def expect_bool(value, where):
    if not isinstance(value, bool):
        fail(EX_REFUSED, "WRONG_TYPE", "%s must be true or false" % where)
    return value


def bool_arg(value, name):
    if value not in ("true", "false"):
        fail(EX_USAGE, "BAD_ARGUMENT", "%s must be true or false" % name)
    return value == "true"


def emit(verdict, facts=(), out=sys.stdout):
    """Prints KEY=VALUE facts, then the verdict line last. Values never contain line breaks."""
    for k, v in facts:
        v = str(v)
        if "\n" in v or "\r" in v:
            v = v.replace("\n", " ").replace("\r", " ")
        out.write("%s=%s\n" % (k, v))
    out.write("VERDICT=%s\n" % verdict)
    out.flush()


def dump_json(obj):
    sys.stdout.write(json.dumps(obj, indent=2, sort_keys=False, ensure_ascii=True) + "\n")
    sys.stdout.flush()


def main_guard(fn):
    """Runs fn(argv); maps Refusal to its exit code with a REASON line and a verdict."""
    try:
        code = fn(sys.argv[1:])
        sys.exit(code if isinstance(code, int) else EX_OK)
    except Refusal as r:
        verdict = {EX_GATE: "FAIL", EX_USAGE: "USAGE", EX_PENDING: "PENDING", EX_REFUSED: "REFUSED"}.get(r.code, "FAIL")
        sys.stdout.write("REASON=%s\n" % r.reason)
        if r.detail:
            sys.stderr.write("%s: %s\n" % (r.reason, r.detail))
        sys.stdout.write("VERDICT=%s\n" % verdict)
        sys.exit(r.code)


class Args:
    """A tiny strict argument parser: --name value or --name=value, every name allowlisted."""

    def __init__(self, argv, allowed, repeatable=()):
        self.values = {}
        self.multi = {k: [] for k in repeatable}
        i = 0
        while i < len(argv):
            a = argv[i]
            if not a.startswith("--"):
                fail(EX_USAGE, "BAD_ARGUMENT", "unexpected argument: %s" % a)
            if "=" in a:
                name, value = a[2:].split("=", 1)
            else:
                name = a[2:]
                if i + 1 >= len(argv):
                    fail(EX_USAGE, "BAD_ARGUMENT", "--%s needs a value" % name)
                i += 1
                value = argv[i]
            if name in self.multi:
                self.multi[name].append(value)
            elif name in allowed:
                if name in self.values:
                    fail(EX_USAGE, "BAD_ARGUMENT", "--%s given twice" % name)
                self.values[name] = value
            else:
                fail(EX_USAGE, "BAD_ARGUMENT", "unknown option --%s" % name)
            i += 1

    def get(self, name, default=None):
        return self.values.get(name, default)

    def need(self, name):
        if name not in self.values or self.values[name] == "":
            fail(EX_USAGE, "BAD_ARGUMENT", "--%s is required" % name)
        return self.values[name]


def safe_repo_relative(path, where):
    """A repository-relative path without traversal, globs, absolute roots or odd characters."""
    if not isinstance(path, str) or not path or len(path) > 1024:
        fail(EX_REFUSED, "BAD_PATH", "%s must be a non-empty relative path" % where)
    if path.startswith("/") or path.startswith("~") or "\\" in path:
        fail(EX_REFUSED, "BAD_PATH", "%s must be repository-relative: %s" % (where, path))
    if any(c in path for c in "*?[]{}$`'\"\n\r\t") or "//" in path:
        fail(EX_REFUSED, "BAD_PATH", "%s contains a glob or unsafe character: %s" % (where, path))
    parts = path.split("/")
    if any(p in ("", ".", "..") for p in parts):
        fail(EX_REFUSED, "PATH_TRAVERSAL", "%s has an empty, '.' or '..' segment: %s" % (where, path))
    return path
