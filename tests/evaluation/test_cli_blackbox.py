#!/usr/bin/env python3
"""Black-box tests of the packaged evaluation CLI, route (c), updated to EV R7.

Work orders 5A-TE-CLI (record 623, report record 641) and 5A-TE-BLACKBOX-R7 (record 679).
Owner: test-engineer. Python 3 standard library only. Run with:

    python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation -v

Expected behavior comes from one source only: modules/entity-resolution/policy/er-evaluation-v1.md
at sha256 eb29e689b9a6eac9a6b2c0ae9cbaf7f6b49fc7176a0771e67f51b641c9fd8ab4 (EV R7). Each test names
the EV section it checks. Refusal and error code names (for example REPORT_LOCATION_EXISTS) are not
named by EV; they are the vocabulary observed on jar 0f090af5..., pinned so that a refusal for the
wrong reason fails. A rename alone is a suite update, not a runner defect.

Artifact under test: modules/entity-resolution/target/scala-3.3.9/entityResolution-assembly-0.1.0-SNAPSHOT.jar,
run with JDK 17 as `java -jar <jar> <command> ...`. Overrides: ER_EVAL_CLI_JAR and ER_EVAL_JAVA
(absolute paths). When the jar or the JVM is absent every test here is skipped with a message that
says so. Nothing here builds, modifies or runs sbt.

Inputs are synthetic only. Each test makes a fresh fixture with `synthetic-fixture --dir` under
tests/evaluation/target/<tag>-<pid>-<n>/ (tag from ER_EVAL_FIXTURE_TAG, default r7; `target/` is
git-ignored, and repository scanners that skip target directories leave the watched files alone).
Those directories are left in place; nothing here deletes a directory. No real return file, ZIP, pool
file or gold directory is read: the "gold" and "return" paths below are the synthetic fixture's own.

How input access is instrumented. Linux inotify, through ctypes, watches the return file and the
other inputs (freeze manifest, authorization, decision file, package entries, J11 membership) for
IN_OPEN, IN_ACCESS and IN_CLOSE, and watches directories (the fixture root, the report location's
parent, and, where a test pre-creates it, the private output directory) for IN_CREATE, IN_OPEN and
IN_MODIFY of their entries. One inotify instance keeps one ordered queue, so the events give the
order of the JVM's opens, creations and appends. A watch is on the inode, so an open through any
path, hard link or symbolic link is seen. Limits: inotify does not report stat() or a path check
that does not open the file; it reports opens and reads, not what the reader did with the bytes, so
"refused before parsing" is shown by the logged step and labels-read flag together with the open
count; identical consecutive events are merged by the kernel; a queue overflow (IN_Q_OVERFLOW)
fails the test; the watch is set before the JVM starts and read after it exits.

Independent recomputation. The confusion cells, per-path tables, id_conflict cross-tab, error
totals and return-file statistics are rebuilt from the raw synthetic inputs (return CSV, decision
records, package entries) without the tool. Metrics follow EV section 4.1: a printed percentage
must equal the HALF_UP two-decimal rounding of the exact binary64 value x 100.0, and the Wilson
bounds must equal the EV R3 binary64 steps exactly (EV 4.1: "compares binary64 values for exact
equality").

Changes for EV R7 (record 679), each re-expressing a record-641 property:
- the report location must not exist before a run (EV 11 E3); the harness never creates it;
- the attempt log is read as reserved / opened / end / published events (EV 5 "The attempt log");
- the console is checked as codes and counts only (EV 5 "Console output"), against a line grammar;
- synthetic stand-in hashes carry the SYN- prefix (EV 1.3);
- outcomes are completed / refused / failed with a step E2..E7 and a labels-read flag (EV 5 item 4);
- N2a is retired: EV R7 5 item 5 states that a refusal before reservation is console-only, and the
  N2a scenario (a freeze-pinned file mismatch) is now refused after reservation at E2 and logged.
  Its replacement asserts item 5 itself (PreReservationRefusals).
New R7 cases: the lock, a torn tail, a trailing run, an unrecorded unparseable line, the empty and
non-empty orphan, a failed append, failed publication (staging-name collision, unwritable parent,
the report location appearing before the rename), an existing report location (five kinds), and
evaluate mode refusing an EV entry that is not ACCEPTED in the freeze manifest.

Work order 5A-TE-F1F2 (record 756), F-2: the concurrent pair (Lock) also accepts the loser's
PRIVATE_DIR_NAME_EXISTS_AT_CREATE refusal, the createDirectory race EV R7 5 part 2 "The directory"
specifies, but only when the private output directory was absent before both invocations started and
the loser's console says no attempt was reserved; a variant with the directory present must never
see it. Each round also checks that the loser opens no return file (opens equal a solo completed
run's, measured in the same test) and publishes nothing. ER_EVAL_CONCURRENT_ROUNDS sets the number
of rounds of both concurrent tests (default 2).
"""

import csv
import ctypes
import ctypes.util
import fcntl
import hashlib
import io
import itertools
import json
import math
import os
import re
import resource
import select
import signal
import stat
import struct
import subprocess
import sys
import unittest
from decimal import ROUND_HALF_UP, Decimal
from fractions import Fraction

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
TARGET = os.path.join(ROOT, "modules", "entity-resolution", "target")
DEFAULT_JAR = os.path.join(TARGET, "scala-3.3.9", "entityResolution-assembly-0.1.0-SNAPSHOT.jar")
DEFAULT_JAVA = "/usr/lib/jvm/java-17-openjdk-amd64/bin/java"
RECORD_679_JAR_SHA256 = "0f090af52ed742ee8d81780fb6c5120a61c3b6d45adcbcb6bb173eef30f206f7"
CLI_TIMEOUT_S = 180

LABELS = ("SAME", "DIFFERENT", "UNCERTAIN")
OUTCOMES = ("accepted", "rejected", "unresolved", "conflict")
PATHS = ("EXACT_ID", "DETERMINISTIC_BIBLIOGRAPHIC", "PROBABILISTIC", "LLM_ADJUDICATED", "(unassigned)")
KIND_OF_SUBJECT = {"WORK_WORK": "WORK", "MENTION_MENTION": "MENTION"}
REASON_CODES = ("DOI_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME", "ID_SAME_EVIDENCE_DIFFERENT")
EVENT_KINDS = ("reserved", "opened", "end", "published")
END_OUTCOMES = ("completed", "refused", "failed")
STEPS = ("E2", "E3", "E4", "E5", "E6", "E7")
REPORT_FILES = ("er-evaluation-report.json", "er-evaluation-report.md")
STAGING_PREFIX = "er-eval-staging-"

if HERE not in sys.path:
    sys.path.insert(0, HERE)


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def sha256_bytes(data):
    return hashlib.sha256(data).hexdigest()


JAR = os.environ.get("ER_EVAL_CLI_JAR", DEFAULT_JAR)
JAVA = os.environ.get("ER_EVAL_JAVA", DEFAULT_JAVA)
_STATUS = {}


def setUpModule():
    missing = [p for p in (JAR, JAVA) if not os.path.isfile(p)]
    if missing:
        msg = "[CLI] SKIPPED: not present: %s (route (c) black-box tests did not run)" % ", ".join(missing)
        sys.stderr.write("\n" + msg + "\n")
        raise unittest.SkipTest(msg)
    sha = sha256_file(JAR)
    _STATUS["jar_sha256"] = sha
    sys.stderr.write("\n[CLI] RAN against %s sha256 %s (record 679 artifact: %s); java %s\n"
                     % (JAR, sha, "yes" if sha == RECORD_679_JAR_SHA256 else "NO, DIFFERENT BYTES", JAVA))


# ----------------------------------------------------------------------------------------------
# inotify through ctypes


IN_ACCESS = 0x001
IN_MODIFY = 0x002
IN_CLOSE_WRITE = 0x008
IN_CLOSE_NOWRITE = 0x010
IN_OPEN = 0x020
IN_CREATE = 0x100
IN_Q_OVERFLOW = 0x4000
IN_ISDIR = 0x40000000
_MASK = IN_ACCESS | IN_MODIFY | IN_CLOSE_WRITE | IN_CLOSE_NOWRITE | IN_OPEN | IN_CREATE
_NAMES = ((IN_OPEN, "OPEN"), (IN_ACCESS, "ACCESS"), (IN_MODIFY, "MODIFY"), (IN_CLOSE_WRITE, "CLOSE_WRITE"),
          (IN_CLOSE_NOWRITE, "CLOSE_NOWRITE"), (IN_CREATE, "CREATE"))

_libc = None


def _inotify_libc():
    global _libc
    if _libc is None:
        name = ctypes.util.find_library("c")
        lib = ctypes.CDLL(name, use_errno=True)
        for fn in ("inotify_init1", "inotify_add_watch"):
            if not hasattr(lib, fn):
                raise unittest.SkipTest("inotify is not available: input-access instrumentation cannot run")
        _libc = lib
    return _libc


def _parse_inotify(buf):
    out, i = [], 0
    while i < len(buf):
        wd, mask, _cookie, ln = struct.unpack_from("iIII", buf, i)
        name = buf[i + 16:i + 16 + ln].rstrip(b"\0").decode("utf-8", "replace")
        i += 16 + ln
        if mask & IN_Q_OVERFLOW:
            raise AssertionError("inotify queue overflowed: the access record is incomplete")
        out.append((wd, mask, name))
    return out


class Watch:
    """An ordered record of opens, reads, appends and creations on the watched paths (label -> path)."""

    def __init__(self, paths):
        lib = _inotify_libc()
        self.fd = lib.inotify_init1(os.O_NONBLOCK | os.O_CLOEXEC)
        if self.fd < 0:
            raise OSError(ctypes.get_errno(), "inotify_init1")
        self.labels = {}
        for label, path in paths.items():
            wd = lib.inotify_add_watch(self.fd, os.fsencode(path), _MASK)
            if wd < 0:
                os.close(self.fd)
                raise OSError(ctypes.get_errno(), "inotify_add_watch %s" % path)
            self.labels[wd] = label
        self.events = []

    def drain(self):
        buf = b""
        while True:
            try:
                chunk = os.read(self.fd, 1 << 16)
            except BlockingIOError:
                break
            if not chunk:
                break
            buf += chunk
        os.close(self.fd)
        for wd, mask, name in _parse_inotify(buf):
            for bit, n in _NAMES:
                if mask & bit:
                    self.events.append((self.labels.get(wd, "?"), name, n))
        return self.events

    def opens(self, label):
        return sum(1 for lab, name, k in self.events if lab == label and not name and k == "OPEN")

    def first(self, label, kind="OPEN", name=""):
        for idx, (lab, nm, k) in enumerate(self.events):
            if lab == label and nm == name and k == kind:
                return idx
        return None

    def named(self, label, kind=None):
        return [(nm, k) for lab, nm, k in self.events if lab == label and nm and (kind is None or k == kind)]

    def summary(self):
        out, last = [], None
        for lab, name, k in self.events:
            if k not in ("OPEN", "CREATE", "MODIFY"):
                continue
            item = "%s%s:%s" % (lab, "/" + name if name else "", k)
            if item != last:
                out.append(item)
            last = item
        return out


# ----------------------------------------------------------------------------------------------
# The CLI and its synthetic fixture


_counter = itertools.count(1)


def run_cli(*args, watch=None, java_opts=(), preexec=None):
    proc = subprocess.run([JAVA] + list(java_opts) + ["-jar", JAR] + list(args), capture_output=True, text=True,
                          timeout=CLI_TIMEOUT_S, stdin=subprocess.DEVNULL, preexec_fn=preexec)
    if watch is not None:
        watch.drain()
    return proc.returncode, proc.stdout, proc.stderr


def fresh_dir():
    parent = os.path.join(HERE, "target")
    os.makedirs(parent, exist_ok=True)
    d = os.path.join(parent, "%s-%d-%d" % (os.environ.get("ER_EVAL_FIXTURE_TAG", "r7"), os.getpid(), next(_counter)))
    if os.path.lexists(d):
        raise AssertionError("fixture directory already exists: %s" % d)
    return d


class Fixture:
    def __init__(self):
        self.dir = fresh_dir()
        rc, out, err = run_cli("synthetic-fixture", "--dir", self.dir)
        if rc != 0:
            raise AssertionError("synthetic-fixture exit %d: %s %s" % (rc, out, err))
        self.paths = json.loads(out)
        for key in ("root", "repoRoot", "freeze", "authorization", "reportDir", "privateDir", "goldRoot",
                    "returnFile", "packageEntries", "decisionRunDir", "j11RunDir"):
            if key not in self.paths:
                raise AssertionError("synthetic-fixture output lacks %r" % key)
        p = self.paths
        self.return_file = p["returnFile"]
        self.decision_file = os.path.join(p["decisionRunDir"], "decisions", "part-00000.jsonl")
        self.dc_file = os.path.join(p["decisionRunDir"], "decision-run-completion.json")
        self.j11_completion = os.path.join(p["j11RunDir"], "resolution-run-completion.json")
        self.membership_file = os.path.join(p["j11RunDir"], "membership", "part-00000.jsonl")
        self.report_dir = p["reportDir"]
        self.report_parent = os.path.dirname(self.report_dir)
        self.private_dir = p["privateDir"]
        self.log_path = os.path.join(self.private_dir, "attempts.jsonl")
        self.original_return = self.read_bytes(self.return_file)
        if os.path.lexists(self.report_dir):
            raise AssertionError("the fresh fixture already has something at its report location")
        if self.auth().get("reportLocation") != self.report_dir:
            raise AssertionError("fixture authorization reportLocation differs from its reportDir")

    @staticmethod
    def read_bytes(path):
        with open(path, "rb") as fh:
            return fh.read()

    @staticmethod
    def write_bytes(path, data):
        with open(path, "wb") as fh:
            fh.write(data)

    def auth(self):
        with open(self.paths["authorization"], "r", encoding="utf-8") as fh:
            return json.load(fh)

    def auth_sha(self):
        return sha256_file(self.paths["authorization"])

    def save_auth(self, auth):
        self.write_bytes(self.paths["authorization"], json.dumps(auth, indent=2).encode("utf-8"))

    def freeze(self):
        with open(self.paths["freeze"], "r", encoding="utf-8") as fh:
            return json.load(fh)

    def save_freeze_and_cite(self, freeze):
        """Write the freeze manifest and make the authorization cite its new SHA-256."""
        data = json.dumps(freeze, indent=2).encode("utf-8")
        self.write_bytes(self.paths["freeze"], data)
        auth = self.auth()
        auth["freezeManifestSha256"] = sha256_bytes(data)
        self.save_auth(auth)

    def set_return(self, data, path=None):
        """Write return-file bytes (at the fixture path or another) and authorize exactly those bytes."""
        path = path or self.return_file
        self.write_bytes(path, data)
        auth = self.auth()
        auth["sets"][0]["returnFile"] = path
        auth["sets"][0]["returnFileSha256"] = sha256_bytes(data)
        self.save_auth(auth)
        return path

    def set_report_location(self, path):
        auth = self.auth()
        auth["reportLocation"] = path
        self.save_auth(auth)
        self.report_dir = path
        self.report_parent = os.path.dirname(path)

    def args(self, mode="synthetic-files", **over):
        a = {"authorization": self.paths["authorization"], "freeze": self.paths["freeze"],
             "repo-root": self.paths["repoRoot"], "report-dir": self.report_dir}
        a.update({k.replace("_", "-"): v for k, v in over.items()})
        out = [mode]
        for k, v in a.items():
            out += ["--" + k, v]
        return out

    def watch(self, extra=None):
        """Never creates anything: the report location must not exist before a run (EV 11 E3)."""
        paths = {"return": self.return_file, "freeze": self.paths["freeze"],
                 "authorization": self.paths["authorization"], "decisions": self.decision_file,
                 "entries": self.paths["packageEntries"], "membership": self.membership_file,
                 "fixture-root": self.dir}
        if os.path.isdir(self.report_parent):
            paths["report-parent"] = self.report_parent
        if os.path.isdir(self.private_dir) and not os.path.islink(self.private_dir):
            paths["private"] = self.private_dir
        paths.update(extra or {})
        return Watch(paths)

    def run(self, mode="synthetic-files", watch=None, java_opts=(), preexec=None, **over):
        return run_cli(*self.args(mode, **over), watch=watch, java_opts=java_opts, preexec=preexec)

    # -- the attempt log (EV 5 "The attempt log") --

    def log_bytes(self):
        """The log's bytes; None when absent; a ('non-regular', mode) tuple when it is not a regular
        file (never opened, so a FIFO cannot block the suite and a link is not followed)."""
        if not os.path.lexists(self.log_path):
            return None
        mode = os.lstat(self.log_path).st_mode
        if not stat.S_ISREG(mode):
            return ("non-regular", stat.S_IFMT(mode))
        return self.read_bytes(self.log_path)

    def log(self):
        return parse_log(self.log_bytes() or b"")

    def events(self, attempt=None):
        return [e for _n, e in self.log()["events"] if attempt is None or e.get("attempt") == attempt]

    def private_listing(self):
        out = []
        if not os.path.isdir(self.private_dir):
            return out
        for root, _dirs, files in os.walk(self.private_dir):
            for name in files:
                full = os.path.join(root, name)
                out.append((os.path.relpath(full, self.private_dir), sha256_file(full)))
        return sorted(out)

    def private_top(self):
        return sorted(os.listdir(self.private_dir)) if os.path.isdir(self.private_dir) else None

    def report_listing(self):
        return sorted(os.listdir(self.report_dir)) if os.path.isdir(self.report_dir) else []

    def staging(self):
        if not os.path.isdir(self.report_parent):
            return []
        return sorted(n for n in os.listdir(self.report_parent) if n.startswith(STAGING_PREFIX))

    def staging_name(self, attempt):
        return "%s%s-attempt-%03d" % (STAGING_PREFIX, self.auth_sha()[:16], attempt)

    def report_json(self):
        return load_json(os.path.join(self.report_dir, "er-evaluation-report.json"))

    def report_md(self):
        return read_text(os.path.join(self.report_dir, "er-evaluation-report.md"))


def parse_log(data):
    """Split attempts.jsonl bytes. Returns lines (1-based numbering), parseable events with their
    line numbers, the unparseable line numbers, and whether the last line lacks a line ending."""
    torn_tail = bool(data) and not data.endswith(b"\n")
    raw = data.split(b"\n")
    if not torn_tail:
        raw = raw[:-1]
    events, bad = [], []
    for i, line in enumerate(raw, 1):
        try:
            obj = json.loads(line.decode("utf-8"))
            if not isinstance(obj, dict) or obj.get("event") not in EVENT_KINDS:
                raise ValueError("not an event")
            events.append((i, obj))
        except (ValueError, UnicodeDecodeError):
            bad.append(i)
    return {"lines": raw, "events": events, "unparseable": bad, "torn_tail": torn_tail}


def return_rows(data):
    """Parse synthetic return-file bytes as RFC 4180 CSV. Returns (bom, header, rows)."""
    bom = data.startswith(b"\xef\xbb\xbf")
    text = data[3:].decode("utf-8") if bom else data.decode("utf-8")
    rows = list(csv.reader(io.StringIO(text, newline="")))
    return bom, rows[0], rows[1:]


def rebuild_return(header, rows, bom=True):
    buf = io.StringIO(newline="")
    w = csv.writer(buf, lineterminator="\n")
    w.writerow(header)
    for r in rows:
        w.writerow(r)
    data = buf.getvalue().encode("utf-8")
    return (b"\xef\xbb\xbf" + data) if bom else data


def write_jsonl(path, records):
    data = b"".join(json.dumps(r, separators=(",", ":"), ensure_ascii=False).encode("utf-8") + b"\n" for r in records)
    Fixture.write_bytes(path, data)
    return data


def read_text(path):
    with open(path, "r", encoding="utf-8") as fh:
        return fh.read()


def load_json(path):
    with open(path, "r", encoding="utf-8") as fh:
        return json.load(fh)


def read_jsonl(path):
    with open(path, "r", encoding="utf-8") as fh:
        return [json.loads(line) for line in fh if line.strip()]


def strip_syn(value):
    return value[4:] if isinstance(value, str) and value.startswith("SYN-") else value


# ----------------------------------------------------------------------------------------------
# Console rule (EV 5 "Console output"): refusal codes, error codes and counts only, on every path.

CONSOLE_LINE_FORMS = (
    re.compile(r"(REFUSED|FAILED)"),
    re.compile(r"[A-Z][A-Z0-9_]*( [0-9]+)?"),
    re.compile(r"attempt [0-9]{1,3} (COMPLETED|REFUSED|FAILED)( at E[2-7]; labels read: (true|false))?"),
    re.compile(r"no attempt reserved"),
    re.compile(r"er-evaluation-report\.(md|json) [0-9a-f]{64}"),
)


def console_violations(out, err):
    bad = []
    for stream, text in (("stdout", out), ("stderr", err)):
        for line in text.splitlines():
            if not any(rx.fullmatch(line) for rx in CONSOLE_LINE_FORMS):
                bad.append((stream, line[:120]))
    return bad


def console_codes(out, err):
    """{CODE: count} from 'CODE n' console lines."""
    codes = {}
    for line in (out + "\n" + err).splitlines():
        m = re.fullmatch(r"([A-Z][A-Z0-9_]*) ([0-9]+)", line)
        if m:
            codes[m.group(1)] = int(m.group(2))
    return codes


# ----------------------------------------------------------------------------------------------
# Independent recomputation (EV section 4.1)


def frac(num, den):
    return None if den == 0 else Fraction(num, den)


def pct_rational(value):
    if value is None:
        return "N/A"
    d = Decimal(value.numerator) / Decimal(value.denominator) * 100
    return "%s%%" % d.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)


def pct_binary(x):
    """EV 4.1 rounding: Decimal(100.0 * x).quantize(0.01, ROUND_HALF_UP) on the exact binary value."""
    if x is None:
        return "N/A"
    return "%s%%" % Decimal(100.0 * x).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)


def wilson64(k, n_trials):
    """EV section 4.1 (R3) binary64 steps, in order."""
    if n_trials == 0:
        return None
    n = float(n_trials)
    p = k / n
    z = 1.96
    z2 = z * z
    d = 1.0 + z2 / n
    c = (p + z2 / (2.0 * n)) / d
    h = (z / d) * math.sqrt(p * (1.0 - p) / n + z2 / ((4.0 * n) * n))
    lower = 0.0 if k == 0 else max(0.0, c - h)
    upper = 1.0 if k == n_trials else min(1.0, c + h)
    return [lower, upper]


def expected_numden(cells):
    """cells: {label: {outcome: count}} -> {metric: (exact value, (num, den))} by the EV 4.1 formulas."""
    tp = cells["SAME"]["accepted"]
    fp = cells["DIFFERENT"]["accepted"]
    s_total = sum(cells["SAME"].values())
    n = sum(sum(cells[lab].values()) for lab in LABELS)
    col = {o: sum(cells[lab][o] for lab in LABELS) for o in OUTCOMES}
    p, r = frac(tp, tp + fp), frac(tp, s_total)
    if p is None or r is None:
        f1 = (None, None)
    elif p + r == 0:
        f1 = (Fraction(0), (0, tp + fp + s_total))
    else:
        f1 = (2 * p * r / (p + r), (2 * tp, tp + fp + s_total))
    return {
        "precision": (p, (tp, tp + fp)),
        "recall": (r, (tp, s_total)),
        "f1": f1,
        "coverage": (frac(col["accepted"] + col["rejected"], n), (col["accepted"] + col["rejected"], n)),
        "unresolvedRate": (frac(col["unresolved"], n), (col["unresolved"], n)),
        "conflictRate": (frac(col["conflict"], n), (col["conflict"], n)),
    }


def binary_value(name, value, nd):
    """The binary64 value EV 4.1 prescribes: num / den for a quotient metric; F1 from P and R."""
    if value is None:
        return None
    if name == "f1":
        return float(value)  # F1 = 2PR/(P+R) has no pinned binary64 expression; compared via its rational
    return nd[0] / nd[1]


def fold_uncertain(cells, into):
    out = {lab: dict(cells[lab]) for lab in LABELS}
    for o in OUTCOMES:
        out[into][o] += out["UNCERTAIN"][o]
        out["UNCERTAIN"][o] = 0
    return out


def zero_cells():
    return {lab: {o: 0 for o in OUTCOMES} for lab in LABELS}


class Checker:
    def __init__(self):
        self.findings = []
        self.compared = 0
        self.rule_disagreements = []
        self.wilson_exact = 0
        self.f1_intervals = []

    def eq(self, where, what, got, exp):
        self.compared += 1
        if got != exp:
            self.findings.append((where, what, got, exp))

    def block(self, where, m, cells=None):
        """m: a metrics block {table, precision, ...}. cells: independently rebuilt cells or None."""
        t = m["table"]
        c = t["cells"]
        for lab in LABELS:
            self.eq(where, "row total " + lab, t["rowTotals"][lab], sum(c[lab][o] for o in OUTCOMES))
        for o in OUTCOMES:
            self.eq(where, "column total " + o, t["columnTotals"][o], sum(c[lab][o] for lab in LABELS))
        self.eq(where, "n", t["n"], sum(t["rowTotals"].values()))
        if cells is not None:
            self.eq(where, "cells vs independent rebuild", c, cells)
        self.metrics(where, m, c)

    def metrics(self, where, m, c):
        exp = expected_numden(c)
        for name, (value, nd) in exp.items():
            got = m[name]
            if nd is None:
                if got is None:  # the whole metric object is null when its inputs are N/A
                    self.compared += 1
                    continue
                self.eq(where, name + " value (N/A)", got.get("value"), None)
                self.eq(where, name + " printed", got.get("printed"), "N/A")
                continue
            self.eq(where, name + " num/den", (got["num"], got["den"]), nd)
            if value is None:
                self.eq(where, name + " value (N/A)", got["value"], None)
                self.eq(where, name + " printed", got["printed"], "N/A")
                self.eq(where, name + " interval (N/A)", got.get("wilson95"), None)
                continue
            x = binary_value(name, value, nd)
            if name != "f1":
                self.eq(where, name + " value (binary64 num/den)", got["value"], x)
            a, b = pct_rational(value), pct_binary(x)
            if a != b:
                self.rule_disagreements.append((where, name, a, b))
            if name == "f1":
                self.eq(where, "f1 printed", got["printed"], pct_binary(got["value"]))
                self.eq(where, "f1 value vs exact rational (1 ulp)", abs(got["value"] - x) <= 2 * math.ulp(x), True)
                if "wilson95" in got or "wilson95Extra" in got:
                    self.f1_intervals.append(where)
                continue
            self.eq(where, name + " printed (EV 4.1 HALF_UP on binary64 x 100)", got["printed"], b)
            interval = got.get("wilson95")
            exp_iv = wilson64(*nd)
            self.eq(where, name + " Wilson (EV 4.1 binary64 steps, exact)", interval, exp_iv)
            if interval == exp_iv:
                self.wilson_exact += 1


def rebuild_from_inputs(fx):
    """Rebuild every label-joined count from the raw synthetic inputs, without the tool."""
    with open(fx.paths["packageEntries"], "r", encoding="utf-8") as fh:
        entries = json.load(fh)["entries"]
    kind_of = {e["candidateId"]: e["kind"] for e in entries}
    decisions = {}
    for rec in read_jsonl(fx.decision_file):
        decisions[rec["candidateId"]] = rec
    bom, header, rows = return_rows(fx.read_bytes(fx.return_file))
    stats = {"rows": len(rows), "bomRemoved": bom, "labelsTrimmed": 0, "labelsFolded": 0,
             "idConflictsTrimmed": 0, "idConflictsFolded": 0, "idConflictUnstated": 0, "nonBlankNotes": 0}
    kinds = {}
    for cid, raw_label, raw_idc, note in rows:
        label = raw_label.strip(" \t")
        idc = raw_idc.strip(" \t")
        stats["labelsTrimmed"] += label != raw_label
        stats["labelsFolded"] += label.upper() != label
        stats["idConflictsTrimmed"] += idc != raw_idc
        stats["idConflictsFolded"] += idc.upper() != idc
        idc = idc.upper() or "UNSTATED"
        stats["idConflictUnstated"] += idc == "UNSTATED"
        stats["nonBlankNotes"] += note.strip() != ""
        label = label.upper()
        dec = decisions[cid]
        kind = kind_of[cid]
        if KIND_OF_SUBJECT[dec["subjectKind"]] != kind:
            raise AssertionError("fixture kind disagreement for a candidate")
        outcome = dec["outcome"].lower()
        path = dec["matchPath"] or "(unassigned)"
        k = kinds.setdefault(kind, {"cells": zero_cells(), "paths": {p: zero_cells() for p in PATHS},
                                    "idc": {v: {"n": 0, "byOutcome": {o: 0 for o in OUTCOMES},
                                                "byReasonCode": {r: 0 for r in REASON_CODES}}
                                            for v in ("Y", "N", "UNSTATED")},
                                    "fp": 0, "fn": 0, "fnByOutcome": {"rejected": 0, "conflict": 0, "unresolved": 0},
                                    "rg1": 0})
        k["cells"][label][outcome] += 1
        k["paths"][path][label][outcome] += 1
        ic = k["idc"][idc]
        ic["n"] += 1
        ic["byOutcome"][outcome] += 1
        for code in REASON_CODES:
            ic["byReasonCode"][code] += code in dec["reasonCodes"]
        if label == "DIFFERENT" and outcome == "accepted":
            k["fp"] += 1
        if label == "SAME" and outcome != "accepted":
            k["fn"] += 1
            k["fnByOutcome"][outcome] += 1
        if idc == "Y" and outcome == "accepted":
            k["rg1"] += 1
    return stats, kinds


def check_report_json(report, fx):
    """Return a Checker after binding every count in the JSON report to an independent rebuild."""
    c = Checker()
    stats, kinds = rebuild_from_inputs(fx)
    freeze = fx.freeze()
    th = freeze["thresholds"]
    grid = freeze["grid"]
    nf = report["numberFormat"]
    c.eq("report", "numberFormat rule (EV 4.1)", nf.get("rule"), "HALF_UP_2DP_EXACT_BINARY")
    c.eq("report", "numberFormat wilsonZ", nf.get("wilsonZ"), 1.96)
    c.eq("report", "findings sets", [f["set"] for f in report["findings"]], ["SYN-b2"])
    pooled = {k: zero_cells() for k in ("WORK", "MENTION")}
    for f in report["findings"]:
        where = f["set"]
        c.eq(where, "returnFileSha256 (SYN- marked, EV 1.3)", f["returnFileSha256"],
             "SYN-" + sha256_file(fx.return_file))
        c.eq(where, "return-file statistics", f["returnFile"], stats)
        c.eq(where, "kinds", [k["kind"] for k in f["kinds"]], ["WORK", "MENTION"])
        for k in f["kinds"]:
            kind = k["kind"]
            exp = kinds[kind]
            w = "%s/%s" % (where, kind)
            c.block(w + " headline", k["headline"], exp["cells"])
            for into, key in (("SAME", "uncertainAsSame"), ("DIFFERENT", "uncertainAsDifferent")):
                folded = fold_uncertain(exp["cells"], into)
                bm = k[key]
                for name in ("precision", "recall", "f1"):
                    e_val, e_nd = expected_numden(folded)[name]
                    got = bm[name]
                    c.eq(w + " " + key, name + " num/den",
                         None if e_nd is None else (got["num"], got["den"]), e_nd)
                    if e_nd is not None and name != "f1":
                        c.eq(w + " " + key, name + " printed", got["printed"],
                             pct_binary(binary_value(name, e_val, e_nd)))
            c.eq(w, "byPath order", [p["path"] for p in k["byPath"]], list(PATHS))
            for p in k["byPath"]:
                c.block("%s path %s" % (w, p["path"]), p["metrics"], exp["paths"][p["path"]])
                c.eq("%s path %s" % (w, p["path"]), "outcomes vs column totals", p["outcomes"],
                     p["metrics"]["table"]["columnTotals"])
            c.eq(w, "id_conflict cross-tab", k["idConflict"], exp["idc"])
            c.eq(w, "R-G1 count", k["rg1AcceptedWithIdConflict"], exp["rg1"])
            for lab in LABELS:
                for o in OUTCOMES:
                    pooled[kind][lab][o] += exp["cells"][lab][o]
            errs = [e for e in f["errors"] if e["kind"] == kind]
            c.eq(w, "one error block", len(errs), 1)
            if errs:
                e = errs[0]
                c.eq(w, "errors fp", e["fp"], exp["fp"])
                c.eq(w, "errors fn", e["fn"], exp["fn"])
                c.eq(w, "errors fn by outcome", e["fnByOutcome"], exp["fnByOutcome"])
                c.eq(w, "errors rg1", e["rg1"], exp["rg1"])
                letter = kind[0]
                ords = [x["ordinal"] for x in e["entries"]]
                c.eq(w, "FP entries listed", sum(1 for o in ords if " FP-%s-" % letter in o), min(exp["fp"], 10))
                c.eq(w, "FN entries listed", sum(1 for o in ords if " FN-%s-" % letter in o), min(exp["fn"], 10))
                c.eq(w, "RG1 entries listed", sum(1 for o in ords if " RG1-%s-" % letter in o), exp["rg1"])
            sens = f["sensitivityPostHoc"]
            g = sens["grid"][kind]
            c.eq(w, "grid cells (A, R, T_L)", sorted((r["A"], r["R"], r["T_L"]) for r in g),
                 sorted((a, r, th["T_L"]) for a in grid["accept"] for r in grid["reject"]))
            sw = sens["tlSweep"][kind]
            c.eq(w, "sweep rows (A, R, T_L)", [(r["A"], r["R"], r["T_L"]) for r in sw],
                 [(th["T_A"], th["T_R"], t) for t in grid["tl"]])
            for label_, rows in (("grid", g), ("sweep", sw)):
                frozen = [r for r in rows if (r["A"], r["R"], r["T_L"]) == (th["T_A"], th["T_R"], th["T_L"])]
                c.eq(w, label_ + " frozen cells", len(frozen), 1)
                if frozen:
                    c.eq(w, label_ + " frozen cell vs headline", frozen[0]["metrics"]["table"]["cells"], exp["cells"])
                for r in rows:
                    rw = "%s %s A=%s R=%s T_L=%s" % (w, label_, r["A"], r["R"], r["T_L"])
                    c.block(rw, r["metrics"])
                    c.eq(rw, "label totals fixed across thresholds", r["metrics"]["table"]["rowTotals"],
                         {lab: sum(exp["cells"][lab].values()) for lab in LABELS})
        cl = f["clusterLevel"]
        mention = kinds["MENTION"]["cells"]
        c.block(where + "/cluster", cl["headline"])
        c.eq(where + "/cluster", "label totals vs pair level", cl["headline"]["table"]["rowTotals"],
             {lab: sum(mention[lab].values()) for lab in LABELS})
        for into, key in (("SAME", "uncertainAsSame"), ("DIFFERENT", "uncertainAsDifferent")):
            folded = fold_uncertain(cl["headline"]["table"]["cells"], into)
            for name in ("precision", "recall"):
                e_val, e_nd = expected_numden(folded)[name]
                got = cl["bounds"][key][name]
                c.eq(where + "/cluster " + key, name + " printed", got["printed"],
                     pct_binary(binary_value(name, e_val, e_nd)))
        c.eq(where, "returnFile.rows vs WORK + MENTION n", stats["rows"],
             sum(k["headline"]["table"]["n"] for k in f["kinds"]))
    for kind in ("WORK", "MENTION"):
        c.block("pooled/" + kind, report["pooled"][kind], pooled[kind])
    return c


# ----------------------------------------------------------------------------------------------
# Identifier and label scans for tracked text, console text and the attempt log

ID_PATTERNS = (
    ("candidate ID mc1:", re.compile(r"mc1:[0-9a-f]{6,}")),
    ("mention ID mnt1:", re.compile(r"mnt1:[0-9a-f]{6,}")),
    ("decision ID md2:", re.compile(r"md2:[0-9a-f]{6,}")),
    ("source record ID", re.compile(r"SYN-[WM]\d\d-")),
    ("card number", re.compile(r"\bcards?\b\s*(?:no\.?|number|#)?\s*:?\s*\d+", re.IGNORECASE)),
    ("card key", re.compile(r"\"card(No)?\"\s*:")),
)


def id_hits(text):
    return [(name, m.group(0)) for name, rx in ID_PATTERNS for m in rx.finditer(text)]


def note_texts(data):
    _bom, _h, rows = return_rows(data)
    return [r[3] for r in rows if r[3].strip()]


def unprefixed_hex(text):
    """Hex runs of 32 or more characters (SHA-256s, commits, run IDs) not marked SYN- (EV 1.3)."""
    out = []
    for m in re.finditer(r"(?<![0-9a-fA-F])[0-9a-f]{32,64}(?![0-9a-fA-F])", text):
        before = text[max(0, m.start() - 8):m.start()]
        if not (before.endswith("SYN-") or before.endswith("SYN-run-")):
            out.append(text[max(0, m.start() - 30):m.end()])
    return out


# ----------------------------------------------------------------------------------------------
# Expected attempt list, derived from the raw log and the private-directory listing (EV 5 item 6)


def expected_attempts(fx, publishing):
    log = fx.log()
    by = {}
    for _n, e in log["events"]:
        by.setdefault(e["attempt"], []).append(e)
    dirs = set()
    for name in fx.private_top() or []:
        m = re.fullmatch(r"attempt-([0-9]{3})", name)
        if m:
            dirs.add(int(m.group(1)))
    out = []
    for n in sorted(set(by) | dirs):
        evs = by.get(n, [])
        opened = [e for e in evs if e["event"] == "opened"]
        ends = [e for e in evs if e["event"] == "end"]
        pubs = [e for e in evs if e["event"] == "published"]
        if not evs:
            item = {"outcome": "interrupted reservation", "step": None, "labelsRead": False, "refusalCodes": {},
                    "errorCode": None}
        elif not ends:
            item = {"outcome": "interrupted", "step": None, "labelsRead": bool(opened), "refusalCodes": {},
                    "errorCode": None}
        else:
            e = ends[0]
            item = {"outcome": e["outcome"].lower(), "step": e["step"], "labelsRead": e["labelsRead"],
                    "refusalCodes": e["refusalCodes"], "errorCode": e.get("errorCode")}
        if n == publishing:
            pub = "publishing: this report"
        elif pubs:
            pub = "published"
        elif ends and ends[0]["outcome"].lower() == "completed":
            pub = "completed, not published"
        else:
            pub = "not published"
        item.update({"attempt": n, "publication": pub,
                     "returnFiles": [(o["set"], o["observedSha256"], o["match"]) for o in opened]})
        out.append(item)
    return out


def normalized_report_attempts(report):
    out = []
    for a in report["attempts"]:
        out.append({"attempt": a["attempt"], "outcome": (a["outcome"] or "").lower(), "step": a.get("step"),
                    "labelsRead": a["labelsRead"], "refusalCodes": a.get("refusalCodes") or {},
                    "errorCode": a.get("errorCode"), "publication": a["publication"],
                    "returnFiles": [(r["set"], strip_syn(r["observedSha256"]), r["match"])
                                    for r in a.get("returnFiles") or []]})
    return out


def md_attempt_rows(md):
    """(attempt, outcome lower, labels read, publication) from the md '## Attempts' table."""
    m = re.search(r"^## Attempts\n(.*?)(?=^## )", md, re.S | re.M)
    if not m:
        return None
    rows = []
    for line in m.group(1).splitlines():
        cells = [c.strip() for c in line.strip().strip("|").split("|")]
        if len(cells) >= 10 and cells[0].isdigit():
            rows.append((int(cells[0]), cells[3].lower(), cells[5], cells[9]))
    return rows


class EvidenceAsserts:
    """Shared assertions on one fixture after one or more runs."""

    def assert_console_codes_only(self, out, err):
        self.assertEqual(console_violations(out, err), [], "EV 5 'Console output': non-code console text")
        self.assertEqual(id_hits(out + err), [], "EV 1.2 / 5: identifiers or card numbers on the console")

    def assert_common_fields(self, fx):
        """EV 5 'The attempt log': every event carries kind, attempt, UTC time, both SHA-256s."""
        auth_sha = fx.auth_sha()
        freeze_sha = fx.auth()["freezeManifestSha256"]
        log = fx.log()
        for n, e in log["events"]:
            where = "log line %d (%s)" % (n, e.get("event"))
            self.assertIsInstance(e.get("attempt"), int, where)
            self.assertRegex(e.get("utc") or "", r"^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d+)?)?Z$", where)
            self.assertEqual(e.get("authorizationSha256"), auth_sha, where)
            self.assertEqual(e.get("freezeManifestSha256"), freeze_sha, where)
        text = (fx.log_bytes() or b"").decode("utf-8", "replace")
        self.assertEqual(id_hits(text), [], "EV 5 item 4: identifiers or card numbers in the attempt log")
        for note in note_texts(fx.read_bytes(fx.return_file)):
            self.assertNotIn(note, text, "EV 5 item 4: note text in the attempt log")

    def assert_contiguous(self, fx):
        """One attempt at a time (EV 5 'The path checks'): one attempt's events are never interleaved."""
        seq = [e["attempt"] for _n, e in fx.log()["events"]]
        collapsed = [k for k, _g in itertools.groupby(seq)]
        self.assertEqual(len(collapsed), len(set(collapsed)), "interleaved attempts in the log: %r" % seq)
        self.assertEqual(collapsed, sorted(collapsed), "attempt numbers out of order: %r" % seq)

    def assert_logged_refusal(self, fx, attempt, step, code, labels_read=False, opened=0):
        evs = fx.events(attempt)
        kinds = [e["event"] for e in evs]
        self.assertEqual(kinds, ["reserved"] + ["opened"] * opened + ["end"], "attempt %d events" % attempt)
        end = evs[-1]
        self.assertEqual((end["outcome"].lower(), end["step"], end["labelsRead"]), ("refused", step, labels_read),
                         end)
        self.assertIn(code, end["refusalCodes"], end)
        for k, v in end["refusalCodes"].items():
            self.assertRegex(k, r"^[A-Z][A-Z0-9_]*$")
            self.assertIsInstance(v, int)
            self.assertGreater(v, 0)
        return end

    def assert_no_report(self, fx, w=None):
        self.assertFalse(os.path.lexists(fx.report_dir), "something was created at the report location")
        self.assertEqual(fx.staging(), [], "a staging directory was left in the report location's parent")
        if w is not None:
            self.assertEqual([x for x in w.named("report-parent", "CREATE")], [],
                             "the report location's parent was written: %s" % w.summary())

    def assert_not_reserved(self, fx, before_log, before_top):
        """EV 5 item 5: a refusal before reservation appends nothing and reserves nothing."""
        after_log = fx.log_bytes()
        if before_log is None and after_log == b"":
            pass  # EV 5 part 2 'One channel': the lock step may create the log empty; nothing is appended
        else:
            self.assertEqual(after_log, before_log, "the attempt log changed on a pre-reservation refusal")
        top = fx.private_top()
        if before_top is None:
            # Only the directory itself and an empty log may have been created by the lock step.
            self.assertIn(top, (None, [], ["attempts.jsonl"]), top)
            if top == ["attempts.jsonl"]:
                self.assertEqual(fx.log_bytes(), b"")
        else:
            allowed = sorted(set(before_top) | {"attempts.jsonl"}) if before_log is None and after_log == b"" else before_top
            self.assertEqual(top, allowed, "the private output directory changed")


# ----------------------------------------------------------------------------------------------
# Item 1: the happy path


class HappyPath(EvidenceAsserts, unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fx = Fixture()
        cls.w = cls.fx.watch()
        cls.rc, cls.out, cls.err = cls.fx.run(watch=cls.w)
        cls.md = os.path.join(cls.fx.report_dir, "er-evaluation-report.md")
        cls.js = os.path.join(cls.fx.report_dir, "er-evaluation-report.json")
        sys.stderr.write("\n[CLI] happy path exit %d; stdout %r; stderr %r\n" % (cls.rc, cls.out, cls.err))
        sys.stderr.write("[CLI] happy path access order: %s\n" % " ".join(cls.w.summary()))

    def test_exit_0_report_hashes_and_console(self):
        self.assertEqual(self.rc, 0, self.out + self.err)
        lines = self.out.strip().splitlines()
        self.assertEqual(lines[-1], "attempt 1 COMPLETED")
        printed = dict(line.split(" ", 1) for line in lines[:-1])
        self.assertEqual(set(printed), set(REPORT_FILES))
        for name in REPORT_FILES:
            self.assertEqual(printed[name], sha256_file(os.path.join(self.fx.report_dir, name)))
            sys.stderr.write("[CLI] output %s sha256 %s\n" % (name, printed[name]))
        self.assert_console_codes_only(self.out, self.err)

    def test_event_log_reserved_opened_end_published(self):
        """EV 5 'The attempt log' items 1, 2, 4 and 'Publication' step 5."""
        fx = self.fx
        log = fx.log()
        self.assertFalse(log["torn_tail"])
        self.assertEqual(log["unparseable"], [])
        evs = fx.events()
        self.assertEqual([(e["event"], e["attempt"]) for e in evs],
                         [("reserved", 1), ("opened", 1), ("end", 1), ("published", 1)])
        self.assert_common_fields(fx)
        res, opn, end, pub = evs
        self.assertEqual(res["mode"], "synthetic")
        self.assertEqual(res["tornLines"], [])
        rsha = sha256_file(fx.return_file)
        self.assertEqual((opn["set"], opn["observedSha256"], opn["authorizedSha256"], opn["match"]),
                         ("SYN-b2", rsha, fx.auth()["sets"][0]["returnFileSha256"], True))
        self.assertEqual((end["outcome"].lower(), end["step"], end["labelsRead"], end["refusalCodes"]),
                         ("completed", "E7", True, {}))
        self.assertIsNone(end.get("errorCode"))
        self.assertEqual(pub["files"], {n: sha256_file(os.path.join(fx.report_dir, n)) for n in REPORT_FILES})
        for rel, digest in (end.get("privateOutputs") or {}).items():
            self.assertEqual(sha256_file(os.path.join(fx.private_dir, rel)), digest, rel)
        self.assertLessEqual(res["utc"], opn["utc"])
        self.assertLessEqual(opn["utc"], end["utc"])
        self.assertLessEqual(end["utc"], pub["utc"])

    def test_publication_layout_and_no_staging_left(self):
        """EV 5 'Publication': reports in attempt-NNN/report, published by rename; no staging left."""
        fx = self.fx
        self.assertEqual(fx.report_listing(), sorted(REPORT_FILES))
        self.assertEqual(fx.private_top(), ["attempt-001", "attempts.jsonl"])
        own = os.path.join(fx.private_dir, "attempt-001", "report")
        self.assertEqual(sorted(os.listdir(own)), sorted(REPORT_FILES))
        for n in REPORT_FILES:
            self.assertEqual(sha256_file(os.path.join(own, n)), sha256_file(os.path.join(fx.report_dir, n)), n)
        self.assertEqual(fx.staging(), [])
        created = self.w.named("report-parent", "CREATE")
        names = [nm for nm, _k in created]
        self.assertIn(fx.staging_name(1), names, "no staging directory was created: %s" % self.w.summary())
        self.assertNotIn(os.path.basename(fx.report_dir), names,
                         "the report location was created directly, not by renaming the staging directory")

    def test_report_lists_its_own_attempt(self):
        """EV 5 item 6 and 'Publication' step 3."""
        report = load_json(self.js)
        self.assertEqual(normalized_report_attempts(report), expected_attempts(self.fx, 1))
        self.assertEqual(report["attempts"][0]["publication"], "publishing: this report")
        rows = md_attempt_rows(read_text(self.md))
        self.assertEqual(rows, [(1, "completed", "true", "publishing: this report")])

    def test_return_file_opened_once_after_label_free_inputs(self):
        """L2 (EV 13): positive control for the instrumentation, and the order on the happy path."""
        w = self.w
        self.assertEqual(w.opens("return"), 1, w.summary())
        r = w.first("return")
        for label in ("freeze", "authorization", "decisions", "entries", "membership"):
            self.assertIsNotNone(w.first(label), label + " never opened")
            self.assertLess(w.first(label), r, "%s opened after the return file: %s" % (label, w.summary()))
        priv = w.first("fixture-root", "CREATE", "private")
        self.assertIsNotNone(priv, "the private output directory was not created: %s" % w.summary())
        self.assertLess(priv, r)

    def test_json_counts_recompute_independently(self):
        report = load_json(self.js)
        c = check_report_json(report, self.fx)
        sys.stderr.write("[CLI] JSON recomputation: comparisons %d; mismatches %d; rational-vs-binary rounding "
                         "differences %d; Wilson exact binary64 %d; F1 intervals present %d\n"
                         % (c.compared, len(c.findings), len(c.rule_disagreements), c.wilson_exact,
                            len(c.f1_intervals)))
        for f in c.findings[:40]:
            sys.stderr.write("[CLI] MISMATCH %s | %s | report %r | independent %r\n" % f)
        self.assertEqual(c.findings, [])

    def test_json_f1_has_no_interval(self):
        """EV 4.1: 'F1 has no interval'."""
        report = load_json(self.js)
        c = check_report_json(report, self.fx)
        self.assertEqual(c.f1_intervals, [], "JSON f1 blocks carry an interval (%d blocks, first %r)"
                         % (len(c.f1_intervals), c.f1_intervals[:3]))

    def test_md_recomputes_with_record_607_checker(self):
        import test_synthetic_metrics_independent as r607
        text = read_text(self.md)
        self.assertNotIn("extra: not an EV", text, "EV 4.1 requires the conflict-rate interval; it is not 'extra'")
        c, model = r607.check_all(text)
        sys.stderr.write("[CLI] md recomputation (record 607 checker): comparisons %d; mismatches %d; ties %d\n"
                         % (c.compared, len(c.findings), len(c.ties)))
        for f in c.findings:
            sys.stderr.write("[CLI] MD MISMATCH %s | %s | printed %r | recomputed %r\n" % f)
        self.assertEqual(c.findings, [])
        self.assertEqual(sorted(model["sets"]), ["SYN-b2"])

    def test_reports_log_and_console_carry_no_ids_cards_or_notes(self):
        texts = {"md": read_text(self.md), "json": read_text(self.js), "stdout": self.out, "stderr": self.err,
                 "attempts.jsonl": self.fx.log_bytes().decode("utf-8")}
        notes = note_texts(self.fx.read_bytes(self.fx.return_file))
        self.assertTrue(notes)
        for name, text in texts.items():
            self.assertEqual(id_hits(text), [], name)
            for n in notes:
                for part in (n, n[:12]):
                    self.assertNotIn(part, text, "%s carries evidence_note text" % name)
        report = json.loads(texts["json"])

        def keys(o):
            if isinstance(o, dict):
                for k, v in o.items():
                    yield k
                    yield from keys(v)
            elif isinstance(o, list):
                for v in o:
                    yield from keys(v)

        forbidden = {"candidateId", "card", "cardNo", "label", "labels", "note", "evidenceNote", "mentionId"}
        self.assertEqual(sorted(set(keys(report)) & forbidden), [])

    def test_syn_prefix_on_every_stand_in_value(self):
        """EV 1.3 'Synthetic marking': the report is headed SYNTHETIC and every stand-in hash, commit
        or run ID carries SYN-."""
        md, js = read_text(self.md), read_text(self.js)
        self.assertIn("SYNTHETIC", "\n".join(md.splitlines()[:4]))
        self.assertEqual(load_json(self.js)["mode"], "synthetic")
        self.assertEqual(unprefixed_hex(md), [], "md")
        self.assertEqual(unprefixed_hex(js), [], "json")
        report = load_json(self.js)
        self.assertEqual(report["freezeManifestSha256"], "SYN-" + sha256_file(self.fx.paths["freeze"]))
        self.assertTrue(report["codeCommit"].startswith("SYN-"))


# ----------------------------------------------------------------------------------------------
# Item 2: instrumented input access (L2 event order)


def tamper_decision_sources(fx):
    """A decision-side defect: one decision's provenance source differs from its manifest SourceRef.
    Every hash that pins the decision file is updated so only the defect remains."""
    recs = read_jsonl(fx.decision_file)
    recs[0]["provenance"]["sources"][1]["recordId"] = recs[0]["provenance"]["sources"][1]["recordId"] + "-x"
    data = write_jsonl(fx.decision_file, recs)
    with open(fx.dc_file, encoding="utf-8") as fh:
        dc = json.load(fh)
    dc["files"][0]["sha256"] = "sha256:" + sha256_bytes(data)
    dc["files"][0]["bytes"] = len(data)
    dc_bytes = json.dumps(dc, separators=(",", ":")).encode("utf-8")
    Fixture.write_bytes(fx.dc_file, dc_bytes)
    fr = fx.freeze()
    b = fr["sets"][0]["binding"]
    b["decisionFiles"][0]["sha256"] = sha256_bytes(data)
    b["dcSha256"] = sha256_bytes(dc_bytes)
    fx.save_freeze_and_cite(fr)


def tamper_j11_coverage(fx):
    """A J11-side defect: one MENTION membership row removed, J11 completion and freeze rehashed."""
    recs = read_jsonl(fx.membership_file)
    data = write_jsonl(fx.membership_file, recs[1:])
    with open(fx.j11_completion, encoding="utf-8") as fh:
        comp = json.load(fh)
    for art in comp["artifacts"]:
        if art["artifact"] == "MEMBERSHIP":
            art["records"] = len(recs) - 1
            art["files"][0]["bytes"] = len(data)
            art["files"][0]["sha256"] = "sha256:" + sha256_bytes(data)
    comp_bytes = json.dumps(comp, separators=(",", ":")).encode("utf-8")
    Fixture.write_bytes(fx.j11_completion, comp_bytes)
    fr = fx.freeze()
    fr["sets"][0]["binding"]["j11CompletionSha256"] = sha256_bytes(comp_bytes)
    fx.save_freeze_and_cite(fr)


class InputAccessOrder(EvidenceAsserts, unittest.TestCase):
    def assert_refused_unopened(self, fx, w, rc, out, err, code, step):
        msg = out + err
        sys.stderr.write("\n[CLI] %s: exit %d; %r; access order: %s\n"
                         % (self.id().rsplit(".", 1)[-1], rc, msg.strip(), " ".join(w.summary())))
        self.assertEqual(rc, 1, msg)
        self.assertTrue(msg.startswith("REFUSED"), msg)
        self.assertIn(code, console_codes(out, err), msg)
        self.assertIn("attempt 1 REFUSED at %s; labels read: false" % step, msg)
        self.assert_console_codes_only(out, err)
        self.assertEqual(w.opens("return"), 0, "the return file was opened: %s" % w.summary())
        self.assert_no_report(fx, w)
        self.assert_logged_refusal(fx, 1, step, code)
        self.assert_common_fields(fx)
        top = fx.private_top()
        self.assertEqual(top, ["attempt-001", "attempts.jsonl"])
        self.assertNotIn("report", os.listdir(os.path.join(fx.private_dir, "attempt-001")))

    def test_a_decision_sources_defect_refused_at_E3_return_never_opened(self):
        fx = Fixture()
        tamper_decision_sources(fx)
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        self.assert_refused_unopened(fx, w, rc, out, err, "ENTRY_DECISION_MISMATCH", "E3")
        self.assertIsNotNone(w.first("decisions"), "the decision file was never opened")

    def test_a_j11_coverage_defect_refused_at_E3_return_never_opened(self):
        fx = Fixture()
        tamper_j11_coverage(fx)
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        self.assert_refused_unopened(fx, w, rc, out, err, "J11_CLASS_COVERAGE", "E3")

    def test_b_authorization_cites_another_freeze_refused_at_E2(self):
        fx = Fixture()
        auth = fx.auth()
        auth["freezeManifestSha256"] = sha256_bytes(b"another freeze manifest")
        fx.save_auth(auth)
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        self.assert_refused_unopened(fx, w, rc, out, err, "AUTHORIZATION_DOES_NOT_CITE_FREEZE", "E2")

    def test_b_freeze_pinned_policy_changed_refused_at_E2(self):
        """Also the former N2a scenario: under EV R7 it is refused after reservation, and logged."""
        fx = Fixture()
        p = os.path.join(fx.paths["repoRoot"], "SYN", "policy", "er-evaluation-v1.md")
        Fixture.write_bytes(p, Fixture.read_bytes(p) + b"\n")
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        self.assert_refused_unopened(fx, w, rc, out, err, "FREEZE_BINDING_MISMATCH", "E2")

    def test_b_freeze_run_hashes_differ_refused_at_E2(self):
        """EV 11 E2: 'It then verifies the freeze manifest against the files and runs, and refuses on
        any difference.' EV 8 item 5 pins these run hashes. The step logged must be E2."""
        cases = {"decision-file SHA-256": ("decisionFiles", "DECISION_FILES_DIFFER_FROM_FREEZE"),
                 "Dc SHA-256": ("dcSha256", "DECISION_RUN_INVALID"),
                 "J10 run-outcome SHA-256": ("runOutcomeSha256", "RUN_OUTCOME_INVALID"),
                 "J11 completion SHA-256": ("j11CompletionSha256", "J11_RUN_INVALID")}
        for name, (key, code) in cases.items():
            with self.subTest(pinned=name):
                fx = Fixture()
                fr = fx.freeze()
                b = fr["sets"][0]["binding"]
                if key == "decisionFiles":
                    b["decisionFiles"][0]["sha256"] = "0" * 64
                else:
                    b[key] = "0" * 64
                fx.save_freeze_and_cite(fr)
                w = fx.watch()
                rc, out, err = fx.run(watch=w)
                self.assert_refused_unopened(fx, w, rc, out, err, code, "E2")

    def test_c_return_bytes_differ_refused_after_hash_before_parse(self):
        """EV 1.2 'First, the file's SHA-256', EV 5 item 2, EV 11 E4. The substituted bytes break the
        header and carry a non-ASCII label, so any parse would add HEADER or LABEL codes."""
        fx = Fixture()
        bom, header, rows = return_rows(fx.original_return)
        rows[0][1] = "S\u00c1ME"
        bad = rebuild_return(["candidate_id", "label", "id_conflict"] + ["extra"], [r + [""] for r in rows], bom)
        Fixture.write_bytes(fx.return_file, bad)
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        msg = out + err
        sys.stderr.write("\n[CLI] (c) exit %d; %r; access order: %s\n" % (rc, msg.strip(), " ".join(w.summary())))
        self.assertEqual(rc, 1, msg)
        self.assertEqual(console_codes(out, err), {"RETURN_FILE_HASH_MISMATCH": 1}, msg)
        self.assertIn("labels read: false", msg)
        self.assert_console_codes_only(out, err)
        self.assertEqual(w.opens("return"), 1, "the return file must be read once to be hashed: %s" % w.summary())
        end = self.assert_logged_refusal(fx, 1, "E4", "RETURN_FILE_HASH_MISMATCH", opened=1)
        self.assertEqual(end["refusalCodes"], {"RETURN_FILE_HASH_MISMATCH": 1})
        opn = fx.events(1)[1]
        self.assertEqual((opn["set"], opn["observedSha256"], opn["authorizedSha256"], opn["match"]),
                         ("SYN-b2", sha256_bytes(bad), fx.auth()["sets"][0]["returnFileSha256"], False))
        self.assert_common_fields(fx)
        self.assert_no_report(fx, w)
        self.assertEqual(Fixture.read_bytes(fx.return_file), bad, "the tool changed the return file")
        listing = [p for p, _ in fx.private_listing()]
        self.assertTrue(all(p == "attempts.jsonl" or p == "attempt-001/refusals.txt" for p in listing), listing)

    def test_d_retry_after_refusal_then_second_publication_refused(self):
        """Leakage rule 'Attempts and retries'; EV 5 item 6; EV 11 E3 (the second run refuses)."""
        fx = Fixture()
        Fixture.write_bytes(fx.return_file, fx.original_return + b"\n")
        rc1, out1, err1 = fx.run()
        self.assertEqual(rc1, 1, out1 + err1)
        self.assert_no_report(fx)
        Fixture.write_bytes(fx.return_file, fx.original_return)
        w = fx.watch()
        rc2, out2, err2 = fx.run(watch=w)
        self.assertEqual(rc2, 0, out2 + err2)
        self.assertTrue(out2.strip().endswith("attempt 2 COMPLETED"), out2 + err2)
        self.assertEqual(w.opens("return"), 1)
        evs = fx.events()
        sys.stderr.write("\n[CLI] (d) attempts.jsonl events: %s\n" % [(e["event"], e["attempt"]) for e in evs])
        self.assertEqual([(e["event"], e["attempt"]) for e in evs],
                         [("reserved", 1), ("opened", 1), ("end", 1),
                          ("reserved", 2), ("opened", 2), ("end", 2), ("published", 2)])
        self.assert_logged_refusal(fx, 1, "E4", "RETURN_FILE_HASH_MISMATCH", opened=1)
        self.assert_common_fields(fx)
        self.assertEqual(fx.private_top(), ["attempt-001", "attempt-002", "attempts.jsonl"])
        report = fx.report_json()
        self.assertEqual(report["attempt"], 2)
        self.assertEqual(normalized_report_attempts(report), expected_attempts(fx, 2))
        published = [(n, sha256_file(os.path.join(fx.report_dir, n))) for n in fx.report_listing()]
        before = fx.log_bytes()
        # A third run under the same authorization: the report location exists, so E3 refuses.
        w3 = fx.watch()
        rc3, out3, err3 = fx.run(watch=w3)
        self.assertEqual(rc3, 1, out3 + err3)
        self.assertEqual(console_codes(out3, err3), {"REPORT_LOCATION_EXISTS": 1})
        self.assert_console_codes_only(out3, err3)
        self.assertEqual(w3.opens("return"), 0, "the return file was opened after publication")
        self.assertTrue(fx.log_bytes().startswith(before), "the log was rewritten")
        self.assert_logged_refusal(fx, 3, "E3", "REPORT_LOCATION_EXISTS")
        self.assertEqual([(n, sha256_file(os.path.join(fx.report_dir, n))) for n in fx.report_listing()], published)
        self.assertEqual(fx.staging(), [])

    def test_d_repeated_validator_refusals_keep_separate_attempt_folders(self):
        fx = Fixture()
        bom, header, rows = return_rows(fx.original_return)
        rows[2][1] = "SAME\u00a0"
        fx.set_return(rebuild_return(header, rows, bom))
        rc1, out1, err1 = fx.run()
        first = dict(fx.private_listing())
        rc2, out2, err2 = fx.run()
        self.assertEqual((rc1, rc2), (1, 1), out1 + err1 + out2 + err2)
        for out, err in ((out1, err1), (out2, err2)):
            self.assertEqual(console_codes(out, err), {"LABEL_NON_ASCII": 1})
            self.assert_console_codes_only(out, err)
        self.assert_no_report(fx)
        for n in (1, 2):
            end = self.assert_logged_refusal(fx, n, "E4", "LABEL_NON_ASCII", labels_read=True, opened=1)
            self.assertEqual(end["refusalCodes"], {"LABEL_NON_ASCII": 1})
        self.assert_common_fields(fx)
        listing = dict(fx.private_listing())
        self.assertIn("attempt-001/refusals.txt", first)
        self.assertEqual(listing["attempt-001/refusals.txt"], first["attempt-001/refusals.txt"],
                         "attempt 2 rewrote attempt 1's folder")
        self.assertIn("attempt-002/refusals.txt", listing)


class ReservationBeforeReturnOpen(EvidenceAsserts, unittest.TestCase):
    def test_reserved_append_and_attempt_dir_precede_return_open(self):
        """EV 5 item 1: the attempt number is reserved, and the reserved event appended, before any
        return file is opened. The private output directory is pre-created empty (allowed)."""
        fx = Fixture()
        os.makedirs(fx.private_dir)
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        self.assertEqual(rc, 0, out + err)
        r = w.first("return")
        self.assertIsNotNone(r)
        made = w.first("private", "CREATE", "attempt-001")
        appended = w.first("private", "MODIFY", "attempts.jsonl")
        sys.stderr.write("\n[CLI] reservation order: %s\n" % " ".join(w.summary()))
        self.assertIsNotNone(made, w.summary())
        self.assertIsNotNone(appended, w.summary())
        self.assertLess(made, r, "attempt-001 was created after the return file was opened")
        self.assertLess(appended, r, "the reserved event was appended after the return file was opened")
        after = [i for i, (lab, nm, k) in enumerate(w.events)
                 if lab == "private" and nm == "attempts.jsonl" and k == "MODIFY" and i > r]
        self.assertTrue(after, "no append after the return file was read (the opened event)")


# ----------------------------------------------------------------------------------------------
# Item 3: evaluate on the SYN tree, and EV not ACCEPTED in evaluate mode


class EvaluateMode(EvidenceAsserts, unittest.TestCase):
    def _evaluate(self, fx):
        w = fx.watch()
        rc, out, err = fx.run("evaluate", watch=w)
        sys.stderr.write("\n[CLI] evaluate: exit %d; %r\n" % (rc, (out + err).strip()))
        return w, rc, out, err

    def test_evaluate_on_synthetic_tree_refused_at_E2(self):
        """EV 1.3: a SYNTHETIC run is refused in evaluation mode; EV 11 E2 refuses before any label."""
        fx = Fixture()
        w, rc, out, err = self._evaluate(fx)
        self.assertEqual(rc, 1, out + err)
        self.assertTrue((out + err).startswith("REFUSED"), out + err)
        self.assertIn("FREEZE_INVALID", console_codes(out, err))
        self.assert_console_codes_only(out, err)
        self.assert_no_report(fx, w)
        self.assertEqual(w.opens("return"), 0, w.summary())
        self.assert_logged_refusal(fx, 1, "E2", "FREEZE_INVALID")
        self.assertNotEqual(fx.events(1)[0]["mode"], "synthetic", "EV 5 item 1: the reserved event names the mode")
        self.assert_common_fields(fx)

    def test_evaluate_refuses_ev_not_accepted_in_manifest(self):
        """Order 679 item 2. Differential: two fixtures identical but for the er-evaluation-v1 entry's
        status in the freeze manifest. The DRAFT arm must carry exactly one more freeze refusal than
        the ACCEPTED arm, and only the DRAFT arm's private refusal list names er-evaluation-v1."""
        arms = {}
        for status in ("DRAFT", "ACCEPTED"):
            fx = Fixture()
            fr = fx.freeze()
            ev = [p for p in fr["policies"] if p["label"] == "er-evaluation-v1"]
            self.assertEqual(len(ev), 1)
            if status == "ACCEPTED":
                ev[0]["status"] = "ACCEPTED"
                ev[0]["acceptanceRecord"] = "SYN-acceptance-record-ev"
            fx.save_freeze_and_cite(fr)
            w, rc, out, err = self._evaluate(fx)
            self.assertEqual(rc, 1, out + err)
            self.assert_console_codes_only(out, err)
            self.assertEqual(w.opens("return"), 0, w.summary())
            self.assert_no_report(fx, w)
            end = self.assert_logged_refusal(fx, 1, "E2", "FREEZE_INVALID")
            refusals = os.path.join(fx.private_dir, "attempt-001", "refusals.txt")
            text = read_text(refusals) if os.path.exists(refusals) else ""
            arms[status] = (console_codes(out, err), end["refusalCodes"], text)
        draft, acc = arms["DRAFT"], arms["ACCEPTED"]
        sys.stderr.write("[CLI] EV-status differential: DRAFT %r; ACCEPTED %r\n" % (draft[0], acc[0]))
        self.assertEqual(draft[0].get("FREEZE_INVALID", 0), acc[0].get("FREEZE_INVALID", 0) + 1,
                         "an EV entry that is not ACCEPTED adds no refusal in evaluate mode")
        self.assertEqual(draft[1], draft[0], "the end event's codes differ from the console's")
        ev_lines = lambda t: [ln for ln in t.splitlines() if "er-evaluation-v1" in ln]
        self.assertEqual(len(ev_lines(draft[2])), 1, draft[2])
        self.assertEqual(ev_lines(acc[2]), [], acc[2])

    def test_synthetic_mode_does_not_require_ev_acceptance(self):
        """Mode symmetry: the stock synthetic fixture has every policy DRAFT and completes in
        synthetic-files mode (EV 11 step 9 runs before acceptance)."""
        fx = Fixture()
        self.assertTrue(all(p["status"] == "DRAFT" for p in fx.freeze()["policies"]))
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)


# ----------------------------------------------------------------------------------------------
# Item 4: field-scoped ASCII


class FieldScopedAscii(EvidenceAsserts, unittest.TestCase):
    def _with_field(self, row_index, field, value):
        fx = Fixture()
        bom, header, rows = return_rows(fx.original_return)
        rows[row_index][field] = value
        fx.set_return(rebuild_return(header, rows, bom))
        return fx

    def test_vietnamese_evidence_note_accepted(self):
        fx = Fixture()
        bom, header, rows = return_rows(fx.original_return)
        blank = [i for i, r in enumerate(rows) if not r[3].strip()]
        notes = {blank[0]: "Nguy\u1ec5n Th\u1ecb \u00c1nh v\u00e0 Tr\u1ea7n V\u0103n \u0110\u1ee9c: \u0111\u00e3 \u0111\u1ed1i chi\u1ebfu DOI, kh\u1edbp",
                 blank[1]: "Ghi ch\u00fa d\u1ea1ng NFD: Nguye\u0302\u0303n, \u201cngo\u1eb7c k\u00e9p\u201d, d\u1ea5u ph\u1ea9y, xu\u1ed1ng\nd\u00f2ng"}
        for i, n in notes.items():
            rows[i][3] = n
        data = rebuild_return(header, rows, bom)
        fx.set_return(data)
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        report = fx.report_json()
        self.assertEqual(report["findings"][0]["returnFile"]["nonBlankNotes"], len(note_texts(data)))
        md = fx.report_md()
        js = json.dumps(report, ensure_ascii=False)
        log = fx.log_bytes().decode("utf-8")
        for n in notes.values():
            for part in (n, n[:10], "Nguy\u1ec5n", "Nguye\u0302\u0303n"):
                for name, text in (("md", md), ("json", js), ("console", out + err), ("log", log)):
                    self.assertNotIn(part, text, name)
        c = check_report_json(report, fx)
        self.assertEqual(c.findings, [])

    def _assert_refused(self, fx, code):
        rc, out, err = fx.run()
        self.assertEqual(rc, 1, out + err)
        self.assertEqual(console_codes(out, err), {code: 1}, out + err)
        self.assert_console_codes_only(out, err)
        self.assert_no_report(fx)
        self.assert_logged_refusal(fx, 1, "E4", code, labels_read=True, opened=1)
        refusals = os.path.join(fx.private_dir, "attempt-001", "refusals.txt")
        self.assertIn(code, read_text(refusals))
        return out + err

    def test_non_ascii_label_refused(self):
        variants = {"trailing NBSP": "SAME\u00a0", "long s": "\u017fame", "dotless i": "D\u0131FFERENT",
                    "full-width S": "\uff33AME", "combining acute": "SAME\u0301", "leading NBSP": "\u00a0SAME"}
        for name, value in variants.items():
            with self.subTest(variant=name):
                self._assert_refused(self._with_field(3, 1, value), "LABEL_NON_ASCII")

    def test_non_ascii_id_conflict_refused(self):
        variants = {"full-width Y": "\uff39", "trailing NBSP": "N\u00a0", "full-width n": "\uff4e"}
        for name, value in variants.items():
            with self.subTest(variant=name):
                self._assert_refused(self._with_field(3, 2, value), "ID_CONFLICT_NON_ASCII")

    def test_ascii_trim_and_fold_still_accepted(self):
        fx = self._with_field(3, 1, "\t dIfFeReNt \t")
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)


# ----------------------------------------------------------------------------------------------
# Item 5: path refusals (all before reservation: EV 5 'The path checks' part 1, item 5)


class PathRefusals(EvidenceAsserts, unittest.TestCase):
    def _refused(self, fx, codes, watch_extra=None, never_opened=("return",), **over):
        before_log, before_top = fx.log_bytes(), fx.private_top()
        loc = over.get("report_dir", fx.report_dir)
        loc_before = sorted(os.listdir(loc)) if os.path.isdir(loc) else os.path.lexists(loc)
        w = fx.watch(watch_extra)
        rc, out, err = fx.run(watch=w, **over)
        msg = out + err
        sys.stderr.write("\n[CLI] %s: exit %d; %r\n" % (self.id().rsplit(".", 1)[-1], rc, msg.strip()))
        self.assertEqual(rc, 1, msg)
        got = console_codes(out, err)
        for code in codes:
            self.assertIn(code, got, msg)
        self.assertIn("no attempt reserved", msg)
        self.assert_console_codes_only(out, err)
        self.assert_not_reserved(fx, before_log, before_top)
        for label in never_opened:
            self.assertEqual(w.opens(label), 0, "%s was opened: %s" % (label, w.summary()))
        loc_after = sorted(os.listdir(loc)) if os.path.isdir(loc) else os.path.lexists(loc)
        self.assertEqual(loc_after, loc_before, "the report location changed")
        self.assertEqual(fx.staging(), [])
        return msg

    def test_return_file_inside_repository(self):
        fx = Fixture()
        inside = os.path.join(fx.paths["repoRoot"], "return-copy.csv")
        fx.set_return(fx.original_return, inside)
        self._refused(fx, ["RETURN_FILE_IN_REPOSITORY"], {"inside": inside}, ("return", "inside"))
        self.assertFalse(os.path.lexists(fx.private_dir))

    def test_symlink_outside_repository_to_a_file_inside(self):
        fx = Fixture()
        inside = os.path.join(fx.paths["repoRoot"], "return-copy.csv")
        Fixture.write_bytes(inside, fx.original_return)
        link = os.path.join(fx.paths["goldRoot"], "returns", "link.csv")
        os.symlink(inside, link)
        auth = fx.auth()
        auth["sets"][0]["returnFile"] = link
        fx.save_auth(auth)
        self._refused(fx, ["RETURN_FILE_IN_REPOSITORY"], {"inside": inside}, ("return", "inside"))

    def test_relative_return_path(self):
        fx = Fixture()
        auth = fx.auth()
        auth["sets"][0]["returnFile"] = os.path.relpath(fx.return_file, fx.dir)
        fx.save_auth(auth)
        self._refused(fx, ["RETURN_PATH_NOT_ABSOLUTE"])

    def test_relative_cli_paths(self):
        fx = Fixture()
        for flag in ("authorization", "freeze", "repo_root", "report_dir"):
            with self.subTest(flag=flag):
                rel = os.path.relpath(fx.args()[fx.args().index("--" + flag.replace("_", "-")) + 1], ROOT)
                rc, out, err = fx.run(**{flag: rel})
                self.assertIn(rc, (1, 2), out + err)
                self.assert_console_codes_only(out, err)
                self.assertIsNone(fx.log_bytes())
        self.assert_no_report(fx)

    def test_private_dir_inside_gold_root(self):
        fx = Fixture()
        auth = fx.auth()
        auth["privateOutputDir"] = os.path.join(fx.paths["goldRoot"], "private")
        fx.save_auth(auth)
        self._refused(fx, ["PRIVATE_DIR_RELATED_TO_GOLD_ROOT"])
        self.assertFalse(os.path.lexists(auth["privateOutputDir"]))

    def test_private_dir_symlinked_into_gold_root(self):
        fx = Fixture()
        link = os.path.join(fx.dir, "private-link")
        os.symlink(fx.paths["goldRoot"], link)
        auth = fx.auth()
        auth["privateOutputDir"] = os.path.join(link, "private")
        fx.save_auth(auth)
        self._refused(fx, ["PRIVATE_DIR_RELATED_TO_GOLD_ROOT"])
        self.assertFalse(os.path.lexists(os.path.join(fx.paths["goldRoot"], "private")))

    def test_private_dir_inside_repository(self):
        fx = Fixture()
        auth = fx.auth()
        auth["privateOutputDir"] = os.path.join(fx.paths["repoRoot"], "private")
        fx.save_auth(auth)
        self._refused(fx, ["PRIVATE_DIR_IN_REPOSITORY"])
        self.assertFalse(os.path.lexists(auth["privateOutputDir"]))

    def test_report_location_inside_gold_root(self):
        fx = Fixture()
        fx.set_report_location(os.path.join(fx.paths["goldRoot"], "reports"))
        self._refused(fx, ["REPORT_LOCATION_RELATED_TO_GOLD_ROOT"])
        self.assertFalse(os.path.lexists(fx.report_dir))

    def test_report_location_equal_to_gold_root(self):
        fx = Fixture()
        fx.set_report_location(fx.paths["goldRoot"])
        self._refused(fx, ["REPORT_LOCATION_RELATED_TO_GOLD_ROOT"])

    def test_report_location_is_the_return_file_directory(self):
        fx = Fixture()
        fx.set_report_location(os.path.dirname(fx.return_file))
        self._refused(fx, ["REPORT_LOCATION_RELATED_TO_RETURN_DIR"])

    def test_report_location_inside_private_dir(self):
        fx = Fixture()
        os.makedirs(fx.private_dir)
        fx.set_report_location(os.path.join(fx.private_dir, "reports"))
        self._refused(fx, ["REPORT_LOCATION_RELATED_TO_PRIVATE_DIR"])
        self.assertFalse(os.path.lexists(fx.report_dir))

    def test_report_location_contains_private_dir(self):
        fx = Fixture()
        auth = fx.auth()
        auth["privateOutputDir"] = os.path.join(fx.paths["repoRoot"], "SYN", "reports", "private")
        fx.save_auth(auth)
        self._refused(fx, ["REPORT_LOCATION_RELATED_TO_PRIVATE_DIR"])

    def test_report_location_parent_missing(self):
        fx = Fixture()
        fx.set_report_location(os.path.join(fx.dir, "no-such-parent", "reports"))
        self._refused(fx, ["REPORT_LOCATION_PARENT_MISSING"])
        self.assertFalse(os.path.lexists(os.path.join(fx.dir, "no-such-parent")))

    def test_report_dir_flag_differs_from_authorization(self):
        fx = Fixture()
        self._refused(fx, ["REPORT_LOCATION_FLAG_MISMATCH"], report_dir=os.path.join(fx.paths["goldRoot"], "reports"))
        self.assertFalse(os.path.lexists(os.path.join(fx.paths["goldRoot"], "reports")))

    def test_benign_symlink_is_resolved_not_refused(self):
        """EV 5 'compared after resolving symbolic links': a symlink to a return file outside the
        repository is followed. Recorded for the orchestrator (order 623 item 5)."""
        fx = Fixture()
        link = os.path.join(fx.paths["goldRoot"], "returns", "link.csv")
        os.symlink(fx.return_file, link)
        auth = fx.auth()
        auth["sets"][0]["returnFile"] = link
        fx.save_auth(auth)
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        sys.stderr.write("\n[CLI] benign symlink: exit %d; %r\n" % (rc, out.strip()))
        self.assertEqual(rc, 0, out + err)
        self.assertEqual(w.opens("return"), 1)


# ----------------------------------------------------------------------------------------------
# EV R7 5 'The path checks' parts 2 and 3, and item 5: refusals before reservation


class PreReservationRefusals(EvidenceAsserts, unittest.TestCase):
    """Replaces record-641 test_N2a. EV R7 5 item 5: a refusal before an attempt number is reserved
    is not written to attempts.jsonl; it is printed as codes on the console only."""

    def _run_refused(self, fx, code, watch_extra=None):
        before_log, before_top = fx.log_bytes(), fx.private_top()
        w = fx.watch(watch_extra)
        rc, out, err = fx.run(watch=w)
        msg = out + err
        sys.stderr.write("\n[CLI] %s: exit %d; %r\n" % (self.id().rsplit(".", 1)[-1], rc, msg.strip()))
        self.assertEqual(rc, 1, msg)
        self.assertEqual(console_codes(out, err), {code: 1}, msg)
        self.assertIn("no attempt reserved", msg)
        self.assert_console_codes_only(out, err)
        self.assert_not_reserved(fx, before_log, before_top)
        self.assertEqual(w.opens("return"), 0, w.summary())
        self.assert_no_report(fx, w)
        return w

    def test_private_dir_holding_a_foreign_file(self):
        fx = Fixture()
        os.makedirs(fx.private_dir)
        Fixture.write_bytes(os.path.join(fx.private_dir, "foreign.txt"), b"x")
        self._run_refused(fx, "PRIVATE_DIR_FOREIGN_ENTRY")

    def test_private_dir_badly_named_attempt_dir(self):
        fx = Fixture()
        os.makedirs(os.path.join(fx.private_dir, "attempt-01"))
        self._run_refused(fx, "PRIVATE_DIR_FOREIGN_ENTRY")

    def test_private_dir_attempt_entry_is_a_symlink(self):
        fx = Fixture()
        os.makedirs(fx.private_dir)
        os.symlink(fx.paths["goldRoot"], os.path.join(fx.private_dir, "attempt-001"))
        self._run_refused(fx, "PRIVATE_DIR_FOREIGN_ENTRY")

    def test_log_from_another_authorization(self):
        fx = Fixture()
        os.makedirs(fx.private_dir)
        line = {"event": "reserved", "attempt": 1, "utc": "2026-01-01T00:00:00Z", "authorizationSha256": "1" * 64,
                "freezeManifestSha256": fx.auth()["freezeManifestSha256"], "mode": "synthetic", "tornLines": []}
        Fixture.write_bytes(fx.log_path, (json.dumps(line) + "\n").encode())
        self._run_refused(fx, "ATTEMPT_LOG_OTHER_AUTHORIZATION_OR_FREEZE")

    def test_log_is_a_symlink_nothing_created_through_it(self):
        """EV 5 part 2 'The log's type': a symbolic link (here dangling) refuses; nothing is created
        or locked through it."""
        fx = Fixture()
        os.makedirs(fx.private_dir)
        target = os.path.join(fx.dir, "elsewhere.jsonl")
        os.symlink(target, fx.log_path)
        self._run_refused(fx, "ATTEMPT_LOG_NOT_REGULAR_FILE")
        self.assertFalse(os.path.lexists(target), "the tool created a file through the log symlink")
        self.assertTrue(os.path.islink(fx.log_path))

    def test_log_is_a_directory(self):
        fx = Fixture()
        os.makedirs(fx.log_path)
        self._run_refused(fx, "ATTEMPT_LOG_NOT_REGULAR_FILE")

    def test_log_is_a_fifo(self):
        fx = Fixture()
        os.makedirs(fx.private_dir)
        os.mkfifo(fx.log_path)
        self._run_refused(fx, "ATTEMPT_LOG_NOT_REGULAR_FILE")
        self.assertTrue(stat.S_ISFIFO(os.lstat(fx.log_path).st_mode))

    def test_unrecorded_unparseable_line_in_the_middle_refuses(self):
        """EV 5 'Torn lines' (review 653 finding A): an unparseable complete line that is neither
        recorded nor in the trailing run refuses."""
        fx = Fixture()
        Fixture.write_bytes(fx.return_file, fx.original_return + b"\n")
        rc, out, err = fx.run()
        self.assertEqual(rc, 1, out + err)
        lines = fx.log_bytes().splitlines(True)
        self.assertEqual(len(lines), 3)
        Fixture.write_bytes(fx.log_path, lines[0] + b"not an event\n" + b"".join(lines[1:]))
        Fixture.write_bytes(fx.return_file, fx.original_return)
        self._run_refused(fx, "ATTEMPT_LOG_UNRECORDED_UNPARSEABLE_LINE")

    def test_non_empty_orphan_refuses_without_reading_it(self):
        """EV 5 'Orphan directories': a non-empty orphan refuses; emptiness is established by listing,
        never by opening an entry."""
        fx = Fixture()
        orphan = os.path.join(fx.private_dir, "attempt-001")
        os.makedirs(orphan)
        planted = os.path.join(orphan, "planted.txt")
        Fixture.write_bytes(planted, b"synthetic planted entry\n")
        w = self._run_refused(fx, "ATTEMPT_ORPHAN_NOT_EMPTY", {"planted": planted})
        self.assertEqual(w.opens("planted"), 0, "the tool opened an entry inside an orphan: %s" % w.summary())


# ----------------------------------------------------------------------------------------------
# EV R7: the lock (5 'The path checks' part 2)


class Lock(EvidenceAsserts, unittest.TestCase):
    def test_second_attempt_refuses_while_the_lock_is_held(self):
        """A process holding the lock on attempts.jsonl makes the CLI refuse at once with a lock code,
        reserving, appending, creating and opening nothing. Released, the same fixture completes
        (positive control)."""
        fx = Fixture()
        os.makedirs(fx.private_dir)
        fd = os.open(fx.log_path, os.O_RDWR | os.O_CREAT, 0o644)
        try:
            fcntl.lockf(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
            w = fx.watch()
            rc, out, err = fx.run(watch=w)
        finally:
            os.close(fd)
        msg = out + err
        sys.stderr.write("\n[CLI] lock held: exit %d; %r; %s\n" % (rc, msg.strip(), " ".join(w.summary())))
        self.assertEqual(rc, 1, msg)
        self.assertEqual(console_codes(out, err), {"ATTEMPT_LOCK_NOT_GRANTED": 1}, msg)
        self.assertIn("no attempt reserved", msg)
        self.assert_console_codes_only(out, err)
        self.assertEqual(fx.log_bytes(), b"")
        self.assertEqual(fx.private_top(), ["attempts.jsonl"])
        self.assertEqual(w.named("private", "CREATE"), [])
        self.assertEqual(w.opens("return"), 0)
        self.assertEqual(w.opens("freeze"), 0, "the freeze manifest was verified without the lock")
        self.assert_no_report(fx, w)
        rc2, out2, err2 = fx.run()
        self.assertEqual(rc2, 0, out2 + err2)
        self.assertEqual([e["attempt"] for e in fx.events() if e["event"] == "reserved"], [1])

    def test_two_concurrent_invocations_one_publishes(self):
        """Two invocations started together on one fixture whose private output directory is absent:
        exactly one completes and publishes; the other refuses before reservation (lock not granted,
        or the EV R7 createDirectory race), or at E3 if it ran after publication; the log holds whole,
        non-interleaved attempts; the loser opens no return file and publishes nothing.
        Rounds: ER_EVAL_CONCURRENT_ROUNDS (default 2)."""
        baseline = _solo_return_opens(self)
        kinds = []
        for _round in range(concurrent_rounds()):
            kinds.append(_concurrent_round(self, Fixture(), precreate_private=False, baseline_opens=baseline))
        _report_kinds("absent private directory", kinds, baseline)

    def test_two_concurrent_invocations_private_dir_present(self):
        """The same pair when the private output directory already exists (empty) before both start.
        No createDirectory race is possible, so PRIVATE_DIR_NAME_EXISTS_AT_CREATE fails the test here
        (work order 5A-TE-F1F2 F-2). Rounds: ER_EVAL_CONCURRENT_ROUNDS."""
        baseline = _solo_return_opens(self)
        kinds = []
        for _round in range(concurrent_rounds()):
            kinds.append(_concurrent_round(self, Fixture(), precreate_private=True, baseline_opens=baseline))
        _report_kinds("private directory present", kinds, baseline)


CONCURRENT_ROUNDS_ENV = "ER_EVAL_CONCURRENT_ROUNDS"
CONCURRENT_ROUNDS_DEFAULT = 2
RACE_CODE = "PRIVATE_DIR_NAME_EXISTS_AT_CREATE"


def concurrent_rounds():
    raw = os.environ.get(CONCURRENT_ROUNDS_ENV, "")
    if raw == "":
        return CONCURRENT_ROUNDS_DEFAULT
    if not re.fullmatch(r"[1-9][0-9]{0,3}", raw):
        raise AssertionError("%s must be an integer from 1 to 9999, got %r" % (CONCURRENT_ROUNDS_ENV, raw))
    return int(raw)


def console_lines(out, err):
    return out.splitlines() + err.splitlines()


def loser_refusal_kind(out, err, private_dir_absent_at_start):
    """Classify the losing invocation's console (EV 5 "The path checks", item 5, EV 11 E3).
    Returns 'lock', 'create-race' or 'e3'; raises AssertionError for anything else.
    'create-race' is accepted only when the private output directory was absent when both
    invocations started, and only with the console saying no attempt was reserved."""
    lines = console_lines(out, err)
    if lines == ["REFUSED", "ATTEMPT_LOCK_NOT_GRANTED 1", "no attempt reserved"]:
        return "lock"
    if lines == ["REFUSED", RACE_CODE + " 1", "no attempt reserved"]:
        if private_dir_absent_at_start is not True:
            raise AssertionError("%s while the private output directory existed before both invocations "
                                 "started: no createDirectory race is possible (EV 5 part 2 'The directory'); "
                                 "console %r" % (RACE_CODE, lines))
        return "create-race"
    if lines == ["REFUSED", "REPORT_LOCATION_EXISTS 1", "attempt 2 REFUSED at E3; labels read: false"]:
        return "e3"
    raise AssertionError("unexpected losing console (absent at start: %r): %r" % (private_dir_absent_at_start, lines))


def _solo_return_opens(tc):
    """Baseline: return-file opens of one completed, published run on a fresh fixture."""
    fx = Fixture()
    w = fx.watch()
    rc, out, err = fx.run(watch=w)
    tc.assertEqual(rc, 0, out + err)
    tc.assertEqual([e["event"] for e in fx.events()], ["reserved", "opened", "end", "published"])
    n = w.opens("return")
    tc.assertGreaterEqual(n, 1, "instrumentation saw no return-file open on a completed run: %s" % w.summary())
    return n


def _concurrent_round(tc, fx, precreate_private, baseline_opens):
    if precreate_private:
        os.makedirs(fx.private_dir)
        tc.assertEqual(os.listdir(fx.private_dir), [])
    absent = not os.path.lexists(fx.private_dir)
    tc.assertEqual(absent, not precreate_private, "precondition: private output directory state before start")
    tc.assertFalse(os.path.lexists(fx.report_dir), "precondition: nothing at the report location")
    w = fx.watch()
    cmd = [JAVA, "-jar", JAR] + fx.args()
    procs = [subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True,
                              stdin=subprocess.DEVNULL) for _ in range(2)]
    res = [(p.wait(timeout=CLI_TIMEOUT_S), p.stdout.read(), p.stderr.read()) for p in procs]
    for p in procs:
        p.stdout.close()
        p.stderr.close()
    w.drain()
    tc.assertEqual(sorted(r[0] for r in res), [0, 1], res)
    winner = [r for r in res if r[0] == 0][0]
    loser = [r for r in res if r[0] == 1][0]
    for r in res:
        tc.assert_console_codes_only(r[1], r[2])
    kind = loser_refusal_kind(loser[1], loser[2], absent)

    # The winner: attempt 1 completed and printed the hashes of what it published.
    wl = console_lines(winner[1], winner[2])
    tc.assertEqual(wl[-1], "attempt 1 COMPLETED", winner)
    printed = dict(line.split(" ", 1) for line in wl[:-1])
    tc.assertEqual(set(printed), set(REPORT_FILES), winner)

    # The log: whole, non-interleaved; one reserved attempt (two only after publication, E3).
    log = fx.log()
    tc.assertEqual(log["unparseable"], [])
    tc.assertFalse(log["torn_tail"])
    tc.assert_contiguous(fx)
    tc.assert_common_fields(fx)
    seq = [(e["event"], e["attempt"]) for e in fx.events()]
    head = [("reserved", 1), ("opened", 1), ("end", 1), ("published", 1)]
    if kind == "e3":
        tc.assertEqual(seq, head + [("reserved", 2), ("end", 2)], seq)
        tc.assert_logged_refusal(fx, 2, "E3", "REPORT_LOCATION_EXISTS", labels_read=False, opened=0)
    else:
        tc.assertEqual(seq, head, seq)
    tc.assertEqual(sum(1 for e in fx.events() if e["event"] == "published"), 1)
    tc.assertEqual(sum(1 for e in fx.events() if e["event"] == "opened"), 1, "a second attempt opened a return file")
    end1 = fx.events(1)[2]
    tc.assertEqual((end1["outcome"].lower(), end1["step"], end1["labelsRead"]), ("completed", "E7", True))
    reserved = [e["attempt"] for e in fx.events() if e["event"] == "reserved"]
    tc.assertEqual(sorted(n for n in fx.private_top() if n.startswith("attempt-")),
                   ["attempt-%03d" % n for n in reserved])
    tc.assertEqual([n for n in fx.private_top() if not n.startswith("attempt-")], ["attempts.jsonl"])

    # Return-file opens: no more than a single completed run makes (baseline measured on a solo run).
    tc.assertEqual(w.opens("return"), baseline_opens, "return-file opens differ from one completed run: %s"
                   % w.summary())

    # The report location holds exactly the winner's publication, and nothing else was created.
    tc.assertEqual(fx.report_listing(), sorted(REPORT_FILES))
    published = [e for e in fx.events() if e["event"] == "published"][0]
    for name in REPORT_FILES:
        digest = sha256_file(os.path.join(fx.report_dir, name))
        tc.assertEqual(digest, printed[name], name)
        tc.assertEqual(digest, published["files"][name], name)
        tc.assertEqual(digest, sha256_file(os.path.join(fx.private_dir, "attempt-001", "report", name)), name)
    tc.assertEqual([a["attempt"] for a in fx.report_json()["attempts"]], [1])
    tc.assertEqual(fx.report_json()["attempts"][0]["publication"], "publishing: this report")
    tc.assertEqual(fx.staging(), [])
    tc.assertEqual([nm for nm, _k in w.named("report-parent", "CREATE")], [fx.staging_name(1)],
                   "the report location's parent was written by another attempt: %s" % w.summary())
    creates = [nm for nm, _k in w.named("fixture-root", "CREATE") if nm == os.path.basename(fx.private_dir)]
    tc.assertEqual(len(creates), 1 if absent else 0, "private output directory creations: %s" % w.summary())
    return kind


def _report_kinds(what, kinds, baseline):
    counts = {k: kinds.count(k) for k in ("lock", "create-race", "e3")}
    sys.stderr.write("\n[CLI] concurrent pair (%s): rounds %d; loser kinds %r; per round %r; return opens per round "
                     "%d (solo baseline)\n" % (what, len(kinds), counts, kinds, baseline))


class LoserClassification(unittest.TestCase):
    """F-2 acceptance rule for the losing console, without the JVM (but under setUpModule's skip)."""

    LOCK = ("", "REFUSED\nATTEMPT_LOCK_NOT_GRANTED 1\nno attempt reserved\n")
    RACE = ("", "REFUSED\n" + RACE_CODE + " 1\nno attempt reserved\n")
    E3 = ("", "REFUSED\nREPORT_LOCATION_EXISTS 1\nattempt 2 REFUSED at E3; labels read: false\n")

    def test_accepted_forms(self):
        self.assertEqual(loser_refusal_kind(*self.LOCK, private_dir_absent_at_start=True), "lock")
        self.assertEqual(loser_refusal_kind(*self.LOCK, private_dir_absent_at_start=False), "lock")
        self.assertEqual(loser_refusal_kind(*self.RACE, private_dir_absent_at_start=True), "create-race")
        self.assertEqual(loser_refusal_kind(*self.E3, private_dir_absent_at_start=False), "e3")

    def test_race_code_refused_when_the_directory_pre_existed_or_state_unknown(self):
        for absent in (False, None):
            with self.assertRaises(AssertionError):
                loser_refusal_kind(*self.RACE, private_dir_absent_at_start=absent)

    def test_race_code_refused_unless_no_attempt_was_reserved(self):
        for err in ("REFUSED\n" + RACE_CODE + " 1\n",
                    "REFUSED\n" + RACE_CODE + " 1\nattempt 1 REFUSED at E2; labels read: false\n",
                    "REFUSED\n" + RACE_CODE + " 1\nno attempt reserved\nattempt 1 COMPLETED\n",
                    "REFUSED\n" + RACE_CODE + " 2\nno attempt reserved\n",
                    "REFUSED\n" + RACE_CODE + " 1\nATTEMPT_LOCK_NOT_GRANTED 1\nno attempt reserved\n"):
            with self.assertRaises(AssertionError, msg=err):
                loser_refusal_kind("", err, private_dir_absent_at_start=True)

    def test_other_codes_and_extra_text_refused(self):
        for out, err in (("", "REFUSED\nPRIVATE_DIR_IN_REPOSITORY 1\nno attempt reserved\n"),
                         ("", "REFUSED\nREPORT_LOCATION_EXISTS 1\nattempt 2 REFUSED at E3; labels read: true\n"),
                         ("", "REFUSED\nATTEMPT_LOCK_NOT_GRANTED 1\nno attempt reserved\nsyn-id-1\n"),
                         ("er-evaluation-report.md " + "0" * 64, self.LOCK[1])):
            with self.assertRaises(AssertionError, msg=err):
                loser_refusal_kind(out, err, private_dir_absent_at_start=True)

    def test_round_count_variable(self):
        old = os.environ.get(CONCURRENT_ROUNDS_ENV)
        try:
            os.environ.pop(CONCURRENT_ROUNDS_ENV, None)
            self.assertEqual(concurrent_rounds(), CONCURRENT_ROUNDS_DEFAULT)
            os.environ[CONCURRENT_ROUNDS_ENV] = "25"
            self.assertEqual(concurrent_rounds(), 25)
            for bad in ("0", "-1", "x", "1.5", "01"):
                os.environ[CONCURRENT_ROUNDS_ENV] = bad
                with self.assertRaises(AssertionError):
                    concurrent_rounds()
        finally:
            if old is None:
                os.environ.pop(CONCURRENT_ROUNDS_ENV, None)
            else:
                os.environ[CONCURRENT_ROUNDS_ENV] = old


# ----------------------------------------------------------------------------------------------
# EV R7: torn tails, trailing runs and orphans (5 'What the private output directory may already hold')


def _refused_attempt_1(fx):
    Fixture.write_bytes(fx.return_file, fx.original_return + b"\n")
    rc, out, err = fx.run()
    if rc != 1:
        raise AssertionError("setup: expected a hash refusal, got %d %s %s" % (rc, out, err))
    Fixture.write_bytes(fx.return_file, fx.original_return)


class TornLinesAndOrphans(EvidenceAsserts, unittest.TestCase):
    def test_torn_tail_terminated_and_recorded(self):
        """EV 5 item 1: the next reservation terminates a torn tail with one line ending and records
        its line number; item 3: an interrupted attempt with an opened event counts as labels-read;
        item 6: the report lists it and the recorded torn line."""
        fx = Fixture()
        _refused_attempt_1(fx)
        lines = fx.log_bytes().split(b"\n")
        self.assertEqual(len(lines), 4)
        torn = lines[2][:30]
        Fixture.write_bytes(fx.log_path, lines[0] + b"\n" + lines[1] + b"\n" + torn)
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        self.assertTrue(out.strip().endswith("attempt 2 COMPLETED"), out)
        raw = fx.log_bytes().split(b"\n")
        self.assertEqual(raw[2], torn, "the torn line was rewritten, not terminated")
        log = fx.log()
        self.assertEqual(log["unparseable"], [3])
        self.assertFalse(log["torn_tail"])
        res2 = [e for e in fx.events(2) if e["event"] == "reserved"][0]
        self.assertEqual(res2["tornLines"], [3])
        self.assert_common_fields(fx)
        report = fx.report_json()
        exp = expected_attempts(fx, 2)
        self.assertEqual(normalized_report_attempts(report), exp)
        self.assertEqual((exp[0]["outcome"], exp[0]["labelsRead"]), ("interrupted", True))
        self.assertEqual(report["attemptLogTornLines"], [3])
        rows = md_attempt_rows(fx.report_md())
        self.assertEqual([(r[0], r[1]) for r in rows], [(1, "interrupted"), (2, "completed")])

    def test_trailing_run_of_complete_unparseable_lines_recorded(self):
        """EV 5 'Torn lines': unparseable lines after the last parseable event are tolerated and
        recorded by the next reservation."""
        fx = Fixture()
        _refused_attempt_1(fx)
        with open(fx.log_path, "ab") as fh:
            fh.write(b"not an event 1\nnot an event 2\n")
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        res2 = [e for e in fx.events(2) if e["event"] == "reserved"][0]
        self.assertEqual(res2["tornLines"], [4, 5])
        self.assertEqual(fx.report_json()["attemptLogTornLines"], [4, 5])
        # A later attempt still accepts the now-recorded lines (they are no longer trailing).
        self.assertEqual(fx.log()["unparseable"], [4, 5])

    def test_empty_orphan_tolerated_and_reported(self):
        """EV 5 'Orphan directories' and item 1: an empty attempt-NNN no event names is tolerated,
        listed as an interrupted reservation, and the next number is one more than the highest."""
        fx = Fixture()
        _refused_attempt_1(fx)
        os.mkdir(os.path.join(fx.private_dir, "attempt-002"))
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        self.assertTrue(out.strip().endswith("attempt 3 COMPLETED"), out)
        self.assertEqual(os.listdir(os.path.join(fx.private_dir, "attempt-002")), [], "the orphan was written")
        report = fx.report_json()
        exp = expected_attempts(fx, 3)
        self.assertEqual(normalized_report_attempts(report), exp)
        self.assertEqual([a["outcome"] for a in exp], ["refused", "interrupted reservation", "completed"])
        rows = md_attempt_rows(fx.report_md())
        self.assertEqual([r[1] for r in rows], ["refused", "interrupted reservation", "completed"])

    def test_empty_orphan_alone_in_a_new_private_dir(self):
        """EV 5 residual: a directory holding only empty orphans and no log passes."""
        fx = Fixture()
        os.makedirs(os.path.join(fx.private_dir, "attempt-004"))
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        self.assertTrue(out.strip().endswith("attempt 5 COMPLETED"), out)


# ----------------------------------------------------------------------------------------------
# EV R7: a failed append ends the attempt at once (5 'The attempt log', review 658 finding 3)


def _fsize_limit(limit):
    def pre():
        signal.signal(signal.SIGXFSZ, signal.SIG_IGN)
        resource.setrlimit(resource.RLIMIT_FSIZE, (limit, limit))
    return pre


class FailedAppend(EvidenceAsserts, unittest.TestCase):
    """RLIMIT_FSIZE on the JVM makes a log append fail part-way (EFBIG), leaving a partial line.
    -XX:-UsePerfData keeps the JVM's own perf file out of the limit."""

    def _fail(self, limit):
        fx = Fixture()
        w = fx.watch()
        rc, out, err = fx.run(watch=w, java_opts=("-XX:-UsePerfData",), preexec=_fsize_limit(limit))
        sys.stderr.write("\n[CLI] failed append (limit %d): exit %d; %r\n" % (limit, rc, (out + err).strip()))
        self.assertEqual(rc, 3, out + err)
        self.assertTrue((out + err).startswith("FAILED"), out + err)
        self.assertTrue(any(c.startswith("ERROR_") for c in (out + err).split()), out + err)
        self.assert_console_codes_only(out, err)
        data = fx.log_bytes()
        self.assertEqual(len(data), limit)
        self.assertFalse(data.endswith(b"\n"), "a failed append should leave a partial trailing line")
        self.assertEqual([e["event"] for e in fx.events() if e["event"] == "end"], [], "an end event after a failed append")
        self.assert_no_report(fx, w)
        return fx, w

    def test_failed_reserved_append_then_retry(self):
        fx, w = self._fail(100)
        self.assertEqual(fx.events(), [])
        self.assertEqual(w.opens("return"), 0, "a return file was opened after the reserved append failed")
        self.assertEqual(fx.private_top(), ["attempt-001", "attempts.jsonl"])
        self.assertEqual(os.listdir(os.path.join(fx.private_dir, "attempt-001")), [])
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        self.assertTrue(out.strip().endswith("attempt 2 COMPLETED"), out)
        self.assertEqual([e for e in fx.events(2) if e["event"] == "reserved"][0]["tornLines"], [1])
        exp = expected_attempts(fx, 2)
        self.assertEqual(normalized_report_attempts(fx.report_json()), exp)
        self.assertEqual((exp[0]["outcome"], exp[0]["labelsRead"]), ("interrupted reservation", False))

    def test_failed_opened_append_then_retry(self):
        fx, w = self._fail(400)
        self.assertEqual([e["event"] for e in fx.events()], ["reserved"])
        self.assertEqual(w.opens("return"), 1)
        self.assertEqual(os.listdir(os.path.join(fx.private_dir, "attempt-001")), [],
                         "the attempt wrote private outputs after its opened append failed")
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        self.assertEqual([e for e in fx.events(2) if e["event"] == "reserved"][0]["tornLines"], [2])
        exp = expected_attempts(fx, 2)
        self.assertEqual(normalized_report_attempts(fx.report_json()), exp)
        self.assertEqual((exp[0]["outcome"], exp[0]["labelsRead"]), ("interrupted", False))


# ----------------------------------------------------------------------------------------------
# EV R7: publication (5 'Publication', 'Staging removal'; 11 E3)


class ReportLocationExists(EvidenceAsserts, unittest.TestCase):
    """EV 11 E3: anything at the report location refuses, logged, before any label is read."""

    def _variant(self, make):
        fx = Fixture()
        describe = make(fx)
        st_before = os.lstat(fx.report_dir)
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        sys.stderr.write("\n[CLI] report location exists (%s): exit %d; %r\n" % (describe, rc, (out + err).strip()))
        self.assertEqual(rc, 1, out + err)
        self.assertEqual(console_codes(out, err), {"REPORT_LOCATION_EXISTS": 1}, out + err)
        self.assertIn("attempt 1 REFUSED at E3; labels read: false", out + err)
        self.assert_console_codes_only(out, err)
        self.assertEqual(w.opens("return"), 0, w.summary())
        self.assert_logged_refusal(fx, 1, "E3", "REPORT_LOCATION_EXISTS")
        self.assert_common_fields(fx)
        st_after = os.lstat(fx.report_dir)
        self.assertEqual((st_before.st_ino, st_before.st_mode), (st_after.st_ino, st_after.st_mode))
        self.assertEqual(fx.staging(), [])
        return fx

    def test_empty_directory(self):
        fx = self._variant(lambda fx: os.mkdir(fx.report_dir) or "empty directory")
        self.assertEqual(os.listdir(fx.report_dir), [])

    def test_regular_file(self):
        fx = self._variant(lambda fx: Fixture.write_bytes(fx.report_dir, b"x") or "regular file")
        self.assertEqual(Fixture.read_bytes(fx.report_dir), b"x")

    def test_dangling_symlink(self):
        def make(fx):
            os.symlink(fx.report_dir + "-nowhere", fx.report_dir)
            return "dangling symlink"
        fx = self._variant(make)
        self.assertFalse(os.path.lexists(fx.report_dir + "-nowhere"))

    def test_symlink_to_a_directory(self):
        def make(fx):
            target = fx.report_dir + "-target"
            os.mkdir(target)
            os.symlink(target, fx.report_dir)
            return "symlink to directory"
        fx = self._variant(make)
        self.assertEqual(os.listdir(fx.report_dir + "-target"), [])


class FailedPublication(EvidenceAsserts, unittest.TestCase):
    """EV 5 'Publication' steps 4 and 5, 'Staging removal': no partial report, staging left clean,
    the attempt is 'completed, not published', and a retry can publish."""

    def _assert_unpublished_attempt_1(self, fx):
        evs = fx.events(1)
        self.assertEqual([e["event"] for e in evs], ["reserved", "opened", "end"])
        self.assertEqual(evs[-1]["outcome"].lower(), "completed")
        self.assertEqual(sorted(os.listdir(os.path.join(fx.private_dir, "attempt-001", "report"))),
                         sorted(REPORT_FILES))

    def _assert_retry_lists_completed_not_published(self, fx):
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        exp = expected_attempts(fx, 2)
        self.assertEqual(normalized_report_attempts(fx.report_json()), exp)
        self.assertEqual(exp[0]["publication"], "completed, not published")
        rows = md_attempt_rows(fx.report_md())
        self.assertEqual(rows[0][3], "completed, not published")

    def test_staging_name_collision_refuses_publication(self):
        fx = Fixture()
        planted = os.path.join(fx.report_parent, fx.staging_name(1))
        os.mkdir(planted)
        Fixture.write_bytes(os.path.join(planted, "planted.txt"), b"synthetic")
        w = fx.watch()
        rc, out, err = fx.run(watch=w)
        sys.stderr.write("\n[CLI] staging collision: exit %d; %r\n" % (rc, (out + err).strip()))
        self.assertEqual(rc, 1, out + err)
        self.assertEqual(console_codes(out, err), {"PUBLICATION_STAGING_NAME_EXISTS": 1}, out + err)
        self.assert_console_codes_only(out, err)
        self.assertFalse(os.path.lexists(fx.report_dir), "a report was published")
        self.assertEqual(os.listdir(planted), ["planted.txt"], "the tool touched a staging directory it did not create")
        self.assertEqual(fx.staging(), [fx.staging_name(1)])
        self._assert_unpublished_attempt_1(fx)
        self._assert_retry_lists_completed_not_published(fx)
        self.assertEqual(fx.staging(), [fx.staging_name(1)])

    def test_unwritable_report_parent_is_a_technical_failure(self):
        fx = Fixture()
        os.chmod(fx.report_parent, 0o555)
        try:
            rc, out, err = fx.run()
        finally:
            os.chmod(fx.report_parent, 0o755)
        sys.stderr.write("\n[CLI] unwritable parent: exit %d; %r\n" % (rc, (out + err).strip()))
        self.assertEqual(rc, 3, out + err)
        self.assertTrue((out + err).startswith("FAILED"), out + err)
        self.assert_console_codes_only(out, err)
        self.assert_no_report(fx)
        self._assert_unpublished_attempt_1(fx)
        self._assert_retry_lists_completed_not_published(fx)

    def test_report_location_appearing_before_the_rename_refuses_and_removes_staging(self):
        """The report location is created (empty) the moment the tool creates its staging directory,
        after E3. Step 5 must find it and publish nothing: on Linux, rename(2) would silently replace
        an empty directory, so only the step-5 check prevents it. The staging directory must then be
        removed. If the tool publishes before the location is created, the race is lost: skipped."""
        fx = Fixture()
        lib = _inotify_libc()
        ifd = lib.inotify_init1(os.O_CLOEXEC)
        try:
            if lib.inotify_add_watch(ifd, os.fsencode(fx.report_parent), IN_CREATE) < 0:
                raise OSError(ctypes.get_errno(), "inotify_add_watch")
            proc = subprocess.Popen([JAVA, "-jar", JAR] + fx.args(), stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                    text=True, stdin=subprocess.DEVNULL)
            won = None
            while won is None:
                ready, _w, _x = select.select([ifd], [], [], CLI_TIMEOUT_S)
                if not ready:
                    won = "timeout"
                    break
                for _wd, _mask, name in _parse_inotify(os.read(ifd, 1 << 16)):
                    if name.startswith(STAGING_PREFIX):
                        try:
                            os.mkdir(fx.report_dir)
                            won = "won"
                        except FileExistsError:
                            won = "lost"
                        break
            out, err = proc.communicate(timeout=CLI_TIMEOUT_S)
        finally:
            os.close(ifd)
        sys.stderr.write("\n[CLI] report-location race: %s; exit %d; %r\n" % (won, proc.returncode, (out + err).strip()))
        if won != "won":
            self.skipTest("race not won (%s): the tool published before the location was created" % won)
        self.assertEqual(proc.returncode, 1, out + err)
        self.assertEqual(console_codes(out, err), {"PUBLICATION_REPORT_LOCATION_EXISTS": 1}, out + err)
        self.assert_console_codes_only(out, err)
        self.assertEqual(os.listdir(fx.report_dir), [], "a partial or full report reached the report location")
        self.assertEqual(fx.staging(), [], "the staging directory was not removed")
        self._assert_unpublished_attempt_1(fx)


# ----------------------------------------------------------------------------------------------
# Record 629 findings, re-expressed for EV R7. Owner of every fix: entity-resolution-engineer.


def _all_strings(o):
    if isinstance(o, dict):
        for k, v in o.items():
            yield str(k)
            yield from _all_strings(v)
    elif isinstance(o, list):
        for v in o:
            yield from _all_strings(v)
    else:
        yield str(o)


class Record629Findings(EvidenceAsserts, unittest.TestCase):
    def test_N1_tracked_report_lists_every_attempt(self):
        fx = Fixture()
        _refused_attempt_1(fx)
        rc, out, err = fx.run()
        self.assertEqual(rc, 0, out + err)
        exp = expected_attempts(fx, 2)
        self.assertEqual(normalized_report_attempts(fx.report_json()), exp)
        rows = md_attempt_rows(fx.report_md())
        self.assertEqual([(r[0], r[1], r[3]) for r in rows],
                         [(1, "refused", "not published"), (2, "completed", "publishing: this report")])
        md = fx.report_md()
        self.assertIn("RETURN_FILE_HASH_MISMATCH 1", md)

    # test_N2a_early_refusal_is_logged is RETIRED (order 679 item 1). Reason: EV R7 5 item 5 states the
    # exception (a refusal before an attempt number is reserved is console-only, never logged), and the
    # N2a scenario itself, a freeze-pinned file mismatch, is now refused after reservation at E2 and
    # logged (InputAccessOrder.test_b_freeze_pinned_policy_changed_refused_at_E2). Item 5 is asserted by
    # PreReservationRefusals and PathRefusals.

    def test_N2b_hash_mismatch_logs_observed_sha256(self):
        fx = Fixture()
        bad = fx.original_return + b"\n"
        Fixture.write_bytes(fx.return_file, bad)
        rc, out, err = fx.run()
        self.assertEqual(rc, 1, out + err)
        opened = [e for e in fx.events(1) if e["event"] == "opened"]
        self.assertEqual(len(opened), 1)
        self.assertEqual((opened[0]["observedSha256"], opened[0]["match"]), (sha256_bytes(bad), False))

    def test_N2c_attempt_log_carries_refusal_codes(self):
        fx = Fixture()
        bom, header, rows = return_rows(fx.original_return)
        rows[3][1] = "SAME\u00a0"
        fx.set_return(rebuild_return(header, rows, bom))
        rc, out, err = fx.run()
        self.assertEqual(rc, 1, out + err)
        end = [e for e in fx.events(1) if e["event"] == "end"][0]
        self.assertEqual(end["refusalCodes"], {"LABEL_NON_ASCII": 1})

    def test_N5_console_and_log_carry_no_card_numbers(self):
        """EV 1.2 (record 605 finding 3): card numbers appear only in the private refusal list."""
        cases = {}
        fx = Fixture()
        bom, header, rows = return_rows(fx.original_return)
        rows[3][1] = "SAME\u00a0"
        rows[5][1] = ""
        fx.set_return(rebuild_return(header, rows, bom))
        cases["validator refusal"] = (fx, fx.run())
        fx = Fixture()
        tamper_decision_sources(fx)
        cases["decision-side refusal"] = (fx, fx.run())
        fx = Fixture()
        tamper_j11_coverage(fx)
        cases["J11-side refusal"] = (fx, fx.run())
        hits = {}
        for name, (f, (rc, out, err)) in cases.items():
            self.assertEqual(rc, 1, out + err)
            self.assert_console_codes_only(out, err)
            text = out + err + (f.log_bytes() or b"").decode("utf-8")
            h = [m for n, m in id_hits(text) if n in ("card number", "card key")]
            if h:
                hits[name] = h
        self.assertEqual(hits, {}, "card numbers reach console or log text: %r" % hits)
        refusals = read_text(os.path.join(cases["validator refusal"][0].private_dir, "attempt-001", "refusals.txt"))
        self.assertRegex(refusals, r"card \d+", "the private refusal list should carry the card numbers")

    def test_N12_synthetic_mode_does_not_open_a_foreign_return_file(self):
        """Review 629 N12 / order 643 item 10 (not an EV R7 rule): a return file outside the synthetic
        tree, whose IDs are not package members, under a self-made authorization, is refused before
        it is opened or any field is parsed."""
        fx = Fixture()
        other = fresh_dir()
        os.makedirs(other)
        bom, header, rows = return_rows(fx.original_return)
        rows = [["mc1:%032x" % i, r[1], r[2], r[3]] for i, r in enumerate(rows)]
        foreign = fx.set_return(rebuild_return(header, rows, bom), os.path.join(other, "foreign.csv"))
        w = fx.watch({"foreign": foreign})
        rc, out, err = fx.run(watch=w)
        sys.stderr.write("\n[CLI] N12 probe: exit %d; foreign opens %d; %r\n" % (rc, w.opens("foreign"), out + err))
        self.assertEqual(rc, 1, out + err)
        self.assertEqual(w.opens("foreign"), 0, "synthetic mode opened a return file outside the synthetic tree")
        self.assertFalse([e for e in fx.events() if e["event"] == "end" and e["labelsRead"]])
        self.assert_console_codes_only(out, err)
        self.assert_no_report(fx, w)


class CliSurface(unittest.TestCase):
    def test_help_and_usage_exit_codes(self):
        rc, out, _ = run_cli("help")
        self.assertEqual(rc, 0)
        for cmd in ("synthetic-fixture", "synthetic-files", "evaluate", "this tool runs no Git",
                    "Console", "fatal virtual-machine error"):
            self.assertIn(cmd, out)
        for args in ((), ("no-such-command",), ("synthetic-fixture",)):
            with self.subTest(args=args):
                rc, out, err = run_cli(*args)
                self.assertEqual(rc, 2, (args, out, err))
        # Missing flags on synthetic-files: EV does not say 1 or 2. Recorded, not asserted.
        rc, out, err = run_cli("synthetic-files")
        sys.stderr.write("\n[CLI] synthetic-files without flags: exit %d; %r\n" % (rc, (out + err).strip()))
        self.assertIn(rc, (1, 2))

    def test_synthetic_fixture_refuses_non_empty_or_relative_dir(self):
        d = fresh_dir()
        os.makedirs(d)
        Fixture.write_bytes(os.path.join(d, "x"), b"x")
        rc, out, err = run_cli("synthetic-fixture", "--dir", d)
        self.assertNotEqual(rc, 0, out + err)
        self.assertEqual(os.listdir(d), ["x"])
        rc, out, err = run_cli("synthetic-fixture", "--dir", os.path.relpath(fresh_dir(), ROOT))
        self.assertNotEqual(rc, 0, out + err)


if __name__ == "__main__":
    unittest.main()
