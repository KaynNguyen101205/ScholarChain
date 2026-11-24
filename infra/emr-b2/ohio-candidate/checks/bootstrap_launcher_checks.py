#!/usr/bin/env python3
"""Offline fixture checks for infra/emr-b2/bootstrap/launch_j11.py (P12, WO-P12-EMR-B2-BOOTSTRAP-02).

Standard library only. The checks use a generated fake AWS CLI and an owned stub artifact. They never use the
real AWS CLI, the network, or any P13 artifact, test, or module. The stub self-reads its payload through $0
with awk and base64, the way the accepted header does.

Every fixture and log is written below one NEW directory created inside --evidence-dir. Most cases load the
launcher source in-process and set its WORK_PARENT to that directory. The one end-to-end case runs the real
`python3 -I -c <launcher>` form, so the launcher creates its own new work directory under /var/tmp; that one
directory is identified from the launcher's WORK marker, checked to be new, and moved into the evidence
directory afterwards. Nothing else is removed or touched.

Usage:  python3 -I infra/emr-b2/checks/bootstrap_launcher_checks.py --evidence-dir <existing absolute dir>
Exit:   0 every case passes and every mutation control is detected; 1 otherwise; 2 setup error.
Output: lines start with LAUNCHER-CHECK, LAUNCHER-MUTATION, or LAUNCHER-CHECKS.
"""

import argparse
import base64
import contextlib
import hashlib
import io
import json
import os
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import time
import types

HERE = os.path.dirname(os.path.abspath(__file__))
LAUNCHER = os.path.join(os.path.dirname(HERE), "bootstrap", "launch_j11.py")
SAFE_PATH = re.compile(r"(/[A-Za-z0-9_+-][A-Za-z0-9._+-]*)+")
STUB_PAYLOAD = "B2J11-STUB-PAYLOAD-v1"
REPLACED_PAYLOAD = "B2J11-STUB-PAYLOAD-REPLACED"
VERSION = "FIXTURE-version-1-not-real"
ACCOUNT = "000000000000"
REGION = "us-east-2"
BUCKET = "scholarchain-b2-fixture-not-real"
# Literal argv: spaces, a command substitution, a glob, a separator, quotes, an empty value, and a delimiter.
ODD_ARGS = ["--attempt-id", "b2-fixture-0001", "two words", "$(touch never-created)", "*", "semi;colon",
            "q'uo\"te", "", "--", "--create-parents"]
WORK_MARKER = re.compile(r"^B2J11L_STEP=work WORK=(\S+)$", re.M)

FAKE_AWS = r'''#!{python} -I
# Generated fake AWS CLI for P12 launcher checks. Copies one fixture file; never touches a network.
import json, os, shutil, sys, time
args = sys.argv[1:]
with open(os.environ["B2J11_FAKE_LOG"], "a") as log:
    log.write(json.dumps(args) + "\n")
mode = os.environ.get("B2J11_FAKE_MODE", "ok")
if mode == "transport":
    sys.stderr.write("fake transport failure: could not connect to the endpoint URL\n")
    sys.exit(255)
if mode == "hang":
    time.sleep(30)
shutil.copyfile(os.environ["B2J11_FAKE_OBJECT"], args[-1])
resp = {{"ContentLength": os.path.getsize(os.environ["B2J11_FAKE_OBJECT"])}}
if mode == "wrong-version":
    resp["VersionId"] = "FIXTURE-other-version"
elif mode != "no-version":
    resp["VersionId"] = args[args.index("--version-id") + 1]
sys.stdout.write(json.dumps(resp))
'''


def stub(payload, tag="Owned"):
    """Owned P12 stub artifact; tag keeps the size fixed while changing the SHA-256."""
    body = ("#!/bin/bash\n"
            "# %s P12 launcher-check stub. Not a P13 artifact.\n"
            "set -euo pipefail\n"
            "report=\"${B2J11_STUB_REPORT:?}\"\n"
            "awk 'found { print } /^__B2_STUB_PAYLOAD_BELOW__$/ { found = 1 }' \"$0\" | base64 -d > \"$report.payload\"\n"
            "printf '%%s\\0' \"$@\" > \"$report.argv\"\n"
            "printf '%%s' \"$0\" > \"$report.self\"\n"
            "exit \"${B2J11_STUB_EXIT:-0}\"\n"
            "__B2_STUB_PAYLOAD_BELOW__\n" % tag)
    return (body + base64.b64encode(payload.encode()).decode() + "\n").encode()


class Fixture(object):
    def __init__(self, root):
        self.root = root
        self.good = stub(STUB_PAYLOAD)
        self.sha = hashlib.sha256(self.good).hexdigest()
        self.aws = os.path.join(root, "fake-aws")
        with open(self.aws, "w") as f:
            f.write(FAKE_AWS.format(python=sys.executable))
        os.chmod(self.aws, stat.S_IRWXU)
        self.objects = {}
        for name, data in (("good", self.good), ("same-size-other-sha", stub(STUB_PAYLOAD, "OWNED")),
                           ("other-size", self.good + b"\n")):
            path = os.path.join(root, "object-" + name)
            with open(path, "wb") as f:
                f.write(data)
            self.objects[name] = path
        if len(stub(STUB_PAYLOAD, "OWNED")) != len(self.good):
            raise RuntimeError("same-size fixture differs in size")

    def argv(self, tail=None, **over):
        opts = {"--bucket": BUCKET, "--key": "artifacts/%s/j11-localization-bootstrap.sh" % self.sha,
                "--version-id": VERSION, "--sha256": self.sha, "--size": str(len(self.good)),
                "--account-id": ACCOUNT, "--region": REGION, "--aws": self.aws}
        opts.update(over)
        out = []
        for k, val in opts.items():
            out += [k, val]
        return out + ["--"] + list(ODD_ARGS if tail is None else tail)


def load(source, name):
    mod = types.ModuleType(name)
    exec(compile(source, LAUNCHER, "exec"), mod.__dict__)
    return mod


def read_report(base):
    def get(suffix):
        try:
            with open(base + suffix, "rb") as f:
                return f.read()
        except FileNotFoundError:
            return None
    raw = get(".argv")
    return {"payload": get(".payload"), "self": get(".self"),
            "argv": None if raw is None else [a.decode() for a in raw.split(b"\0")[:-1]]}


def fake_calls(log):
    if not os.path.exists(log):
        return []
    with open(log) as f:
        return [json.loads(line) for line in f if line.strip()]


def run_case(mod, fx, case, argv, mode="ok", obj="good", stub_exit=0, fetch_timeout=None):
    """Runs mod.main in-process with WORK_PARENT inside the case directory. Returns rc, stderr, report, calls."""
    cdir = os.path.join(fx.root, case)
    os.mkdir(cdir, 0o700)
    report = os.path.join(cdir, "stub-report")
    log = os.path.join(cdir, "fake-aws-calls.jsonl")
    env = {"B2J11_FAKE_LOG": log, "B2J11_FAKE_MODE": mode, "B2J11_FAKE_OBJECT": fx.objects[obj],
           "B2J11_STUB_REPORT": report, "B2J11_STUB_EXIT": str(stub_exit)}
    saved = {k: os.environ.get(k) for k in env}
    os.environ.update(env)
    mod.WORK_PARENT = cdir
    if fetch_timeout is not None:
        mod.FETCH_TIMEOUT_S = fetch_timeout
    err = io.StringIO()
    cwd = os.getcwd()
    try:
        os.chdir(cdir)
        with contextlib.redirect_stderr(err):
            rc = mod.main(list(argv))
    finally:
        os.chdir(cwd)
        for k, val in saved.items():
            if val is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = val
    with open(os.path.join(cdir, "launcher-stderr.log"), "w") as f:
        f.write(err.getvalue())
    return rc, err.getvalue(), read_report(report), fake_calls(log), cdir


def expect_refused(rc, want_rc, rep, problems):
    if rc != want_rc:
        problems.append("exit %r, expected %d" % (rc, want_rc))
    if rep["payload"] is not None or rep["argv"] is not None:
        problems.append("the artifact ran although verification failed")


def case_valid_dash_c(mod_source, fx):
    """Real `python3 -I -c` form: exact-version fetch, size and SHA-256, literal argv, $0 self-read."""
    problems = []
    cdir = os.path.join(fx.root, "valid-exact-version-dash-c")
    os.mkdir(cdir, 0o700)
    report = os.path.join(cdir, "stub-report")
    log = os.path.join(cdir, "fake-aws-calls.jsonl")
    env = dict(os.environ, B2J11_FAKE_LOG=log, B2J11_FAKE_MODE="ok", B2J11_FAKE_OBJECT=fx.objects["good"],
               B2J11_STUB_REPORT=report, B2J11_STUB_EXIT="0")
    before = set(n for n in os.listdir("/var/tmp") if n.startswith("scholarchain-b2-j11-launch."))
    p = subprocess.run([sys.executable, "-I", "-c", mod_source] + fx.argv(), env=env, cwd=cdir,
                       stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=120)
    stderr = p.stderr.decode("utf-8", "replace")
    with open(os.path.join(cdir, "launcher-stderr.log"), "w") as f:
        f.write(stderr)
    with open(os.path.join(cdir, "launcher-stdout.log"), "wb") as f:
        f.write(p.stdout)
    work = WORK_MARKER.search(stderr)
    if work:
        path = work.group(1)
        name = os.path.basename(path)
        st = os.lstat(path)
        if (os.path.dirname(path) == "/var/tmp" and name.startswith("scholarchain-b2-j11-launch.")
                and name not in before and stat.S_ISDIR(st.st_mode) and st.st_uid == os.getuid()):
            if stat.S_IMODE(st.st_mode) != 0o700:
                problems.append("launcher work dir mode is %o, expected 700" % stat.S_IMODE(st.st_mode))
            shutil.move(path, os.path.join(cdir, "moved-launcher-work"))
        else:
            problems.append("launcher WORK marker does not name a new owned /var/tmp work dir; left untouched")
    else:
        problems.append("no WORK marker")
    rep = read_report(report)
    calls = fake_calls(log)
    if p.returncode != 0:
        problems.append("exit %d, expected 0" % p.returncode)
    if rep["payload"] != STUB_PAYLOAD.encode():
        problems.append("stub payload self-read failed: %r" % rep["payload"])
    if rep["argv"] != ODD_ARGS:
        problems.append("argv not preserved: %r" % rep["argv"])
    if not re.fullmatch(rb"/proc/self/fd/[0-9]+", rep["self"] or b""):
        problems.append("artifact did not run from the held descriptor: %r" % rep["self"])
    if os.path.exists(os.path.join(cdir, "never-created")):
        problems.append("an argument was interpreted by a shell")
    if len(calls) != 1:
        problems.append("expected exactly one AWS CLI call, got %d" % len(calls))
    else:
        c = calls[0]
        for flag, want in (("--version-id", VERSION), ("--expected-bucket-owner", ACCOUNT), ("--region", REGION),
                           ("--bucket", BUCKET)):
            if flag not in c or c[c.index(flag) + 1] != want:
                problems.append("fetch lacks %s %s" % (flag, want))
        if c[:2] != ["s3api", "get-object"] or "--cli-connect-timeout" not in c or "--cli-read-timeout" not in c:
            problems.append("fetch is not a bounded s3api get-object: %r" % c[:2])
    if "VERSION_RESPONSE=MATCH" not in stderr:
        problems.append("no verified marker with VERSION_RESPONSE=MATCH")
    return problems


def case_version_not_returned(mod, fx):
    problems = []
    rc, err, rep, calls, _ = run_case(mod, fx, "valid-version-not-returned", fx.argv(["--attempt-id", "a"]),
                                      mode="no-version")
    if rc != 0 or rep["argv"] != ["--attempt-id", "a"] or "VERSION_RESPONSE=NOT_RETURNED" not in err:
        problems.append("exit %r, argv %r" % (rc, rep["argv"]))
    if len(calls) != 1 or "--version-id" not in calls[0] or calls[0][calls[0].index("--version-id") + 1] != VERSION:
        problems.append("the request did not pin --version-id %s" % VERSION)
    return problems


def case_transport_failure(mod, fx):
    problems = []
    rc, err, rep, calls, _ = run_case(mod, fx, "transport-failure", fx.argv(), mode="transport")
    expect_refused(rc, 65, rep, problems)
    if "CODE=FETCH_FAILED" not in err:
        problems.append("no FETCH_FAILED marker")
    return problems


def case_wrong_version(mod, fx):
    problems = []
    rc, err, rep, calls, _ = run_case(mod, fx, "wrong-version", fx.argv(), mode="wrong-version")
    expect_refused(rc, 66, rep, problems)
    return problems


def case_wrong_sha(mod, fx):
    problems = []
    rc, err, rep, calls, _ = run_case(mod, fx, "wrong-sha-same-size", fx.argv(), obj="same-size-other-sha")
    expect_refused(rc, 66, rep, problems)
    return problems


def case_wrong_size(mod, fx):
    problems = []
    rc, err, rep, calls, _ = run_case(mod, fx, "wrong-size", fx.argv(), obj="other-size")
    expect_refused(rc, 66, rep, problems)
    return problems


def case_timeout(mod, fx):
    problems = []
    start = time.monotonic()
    rc, err, rep, calls, _ = run_case(mod, fx, "fetch-timeout", fx.argv(), mode="hang", fetch_timeout=1)
    expect_refused(rc, 67, rep, problems)
    if time.monotonic() - start > 20:
        problems.append("the fetch timeout did not bound the call")
    return problems


def case_nonzero(mod, fx):
    problems = []
    rc, err, rep, calls, _ = run_case(mod, fx, "nonzero-propagation", fx.argv(), stub_exit=7)
    if rc != 7 or rep["payload"] != STUB_PAYLOAD.encode():
        problems.append("exit %r, expected the artifact's 7" % rc)
    return problems


def case_usage(mod, fx):
    problems = []
    bad = {
        "no-delimiter": fx.argv()[:16],
        "key-sha-mismatch": fx.argv(**{"--key": "artifacts/%s/j11-localization-bootstrap.sh" % ("ab" * 32)}),
        "null-version": fx.argv(**{"--version-id": "null"}),
        "relative-aws": fx.argv(**{"--aws": "bin/aws"}),
        "no-artifact-args": fx.argv([]),
    }
    for name, argv in bad.items():
        rc, err, rep, calls, _ = run_case(mod, fx, "usage-" + name, argv)
        expect_refused(rc, 64, rep, problems)
        if calls:
            problems.append("%s: the AWS CLI ran before argument validation" % name)
    return problems


def case_descriptor(mod, fx):
    """The verified inode runs even if the path is replaced after verification; a path reopen would not."""
    problems = []
    cdir = os.path.join(fx.root, "verified-descriptor-after-replacement")
    os.mkdir(cdir, 0o700)
    report = os.path.join(cdir, "stub-report")
    env = {"B2J11_FAKE_LOG": os.path.join(cdir, "fake-aws-calls.jsonl"), "B2J11_FAKE_MODE": "ok",
           "B2J11_FAKE_OBJECT": fx.objects["good"], "B2J11_STUB_REPORT": report, "B2J11_STUB_EXIT": "0"}
    saved = {k: os.environ.get(k) for k in env}
    os.environ.update(env)
    err = io.StringIO()
    try:
        with contextlib.redirect_stderr(err):
            a, tail = mod.parse(fx.argv(["--attempt-id", "kept"]))
            work = tempfile.mkdtemp(prefix="launcher-work.", dir=cdir)
            path, _state = mod.fetch(a, work)
            fd = mod.open_verified(path, a["--sha256"], int(a["--size"]))
            with open(path + ".new", "wb") as f:
                f.write(stub(REPLACED_PAYLOAD))
            os.replace(path + ".new", path)
            rc = mod.run(fd, tail)
            os.close(fd)
        held = read_report(report)
        os.environ["B2J11_STUB_REPORT"] = report + "-control"
        subprocess.run(["/bin/bash", path, "--attempt-id", "control"], stdin=subprocess.DEVNULL, timeout=60)
        control = read_report(report + "-control")
    finally:
        for k, val in saved.items():
            if val is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = val
    with open(os.path.join(cdir, "launcher-stderr.log"), "w") as f:
        f.write(err.getvalue())
    if rc != 0 or held["payload"] != STUB_PAYLOAD.encode() or held["argv"] != ["--attempt-id", "kept"]:
        problems.append("held descriptor did not run the verified bytes: rc %r payload %r" % (rc, held["payload"]))
    if control["payload"] != REPLACED_PAYLOAD.encode():
        problems.append("control: the path was not replaced, so the case proves nothing")
    return problems


CASES = [
    ("valid exact-version fetch, size, SHA-256, literal argv, self-read (python3 -I -c)", None),
    ("valid fetch when the CLI returns no VersionId", case_version_not_returned),
    ("transport failure", case_transport_failure),
    ("wrong response version", case_wrong_version),
    ("wrong SHA-256, same size", case_wrong_sha),
    ("wrong size", case_wrong_size),
    ("fetch timeout", case_timeout),
    ("nonzero artifact exit propagated", case_nonzero),
    ("usage refusals run no fetch", case_usage),
    ("verified descriptor survives path replacement", case_descriptor),
]
MUTATIONS = [
    ("SHA-256 comparison skipped", "h.hexdigest() != sha256", "False", case_wrong_sha),
    ("response version binding skipped", 'if got is not None and got != a["--version-id"]:', "if False:",
     case_wrong_version),
    ("requested version pin dropped", '"--version-id", a["--version-id"], ', "", case_version_not_returned),
]


def main():
    ap = argparse.ArgumentParser(allow_abbrev=False)
    ap.add_argument("--evidence-dir", required=True)
    args = ap.parse_args()
    ev = args.evidence_dir
    try:
        st = os.lstat(ev)
    except OSError as exc:
        print("LAUNCHER-CHECKS SETUP-ERROR evidence dir unreadable: %s" % type(exc).__name__)
        return 2
    if not os.path.isabs(ev) or not stat.S_ISDIR(st.st_mode) or not SAFE_PATH.fullmatch(ev):
        print("LAUNCHER-CHECKS SETUP-ERROR --evidence-dir must be an existing absolute directory (not a link) whose "
              "path uses only letters, digits, and . _ + - (the launcher's --aws rule)")
        return 2
    if not os.path.isdir("/var/tmp"):
        print("LAUNCHER-CHECKS SETUP-ERROR /var/tmp is missing")
        return 2
    root = tempfile.mkdtemp(prefix="bootstrap-launcher-checks.", dir=ev)
    print("LAUNCHER-CHECKS EVIDENCE: %s" % root)
    with open(LAUNCHER, encoding="utf-8") as f:
        source = f.read()
    with open(os.path.join(root, "launcher-source.sha256"), "w") as f:
        f.write(hashlib.sha256(source.encode("utf-8")).hexdigest() + "  bootstrap/launch_j11.py\n")
    failed = False
    fx = Fixture(root)
    for name, fn in CASES:
        try:
            problems = case_valid_dash_c(source, fx) if fn is None else fn(load(source, "b2_launcher"), fx)
        except Exception as exc:  # noqa: BLE001 - report, never mask
            problems = ["INTERNAL %s: %s" % (type(exc).__name__, exc)]
        print("LAUNCHER-CHECK %-80s %s" % (name, "PASS" if not problems else "FAIL"))
        for problem in problems:
            print("  - %s" % problem)
        failed = failed or bool(problems)
    missed = 0
    for i, (name, old, new, fn) in enumerate(MUTATIONS):
        if source.count(old) != 1:
            print("LAUNCHER-MUTATION %-40s SETUP-ERROR anchor not found exactly once" % name)
            missed += 1
            continue
        mfx = Fixture(tempfile.mkdtemp(prefix="mutation-%d." % i, dir=root))
        try:
            problems = fn(load(source.replace(old, new), "b2_launcher_mutant"), mfx)
        except Exception as exc:  # noqa: BLE001
            problems = ["INTERNAL %s: %s" % (type(exc).__name__, exc)]
        detected = bool(problems) and not all(p.startswith("INTERNAL") for p in problems)
        print("LAUNCHER-MUTATION %-40s %s" % (name, "DETECTED" if detected else "MISSED"))
        missed += 0 if detected else 1
    print("LAUNCHER-CHECKS MUTATIONS: %d total, %d missed" % (len(MUTATIONS), missed))
    failed = failed or missed > 0
    print("LAUNCHER-CHECKS RESULT: %s" % ("FAIL" if failed else "PASS"))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
