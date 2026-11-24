# ScholarChain B2 J11 launcher. P12 infra/emr-b2, WO-P12-EMR-B2-BOOTSTRAP-02. Python>=3.9, stdlib only.
# EMR bootstrap action: /usr/bin/python3 -I -c <this file> LAUNCHER-ARGS -- ARTIFACT-ARGS
# Fetches one pinned S3 object version with the AWS CLI into a new 0700 directory under /var/tmp,
# verifies size and SHA-256 through one open read-only descriptor, then runs exactly those bytes as
# /bin/bash /proc/self/fd/<fd> ARTIFACT-ARGS (argv unchanged, no shell).
# Stderr markers: B2J11L_STEP=. Exit: the artifact's status, or 64 usage, 65 fetch failure,
# 66 verification failure, 67 fetch timeout, 68 artifact timeout, 69 artifact not started.
# 64-67 are validation, fetch, or verification refusals before artifact start, and 69 means the
# artifact process did not start; these run nothing. 68 and a propagated nonzero artifact status
# occur after artifact start and can leave partial effects (files, receipts, residue); they do
# not prove that nothing ran and do not authorize automatic retry.
# Limits: a same-UID or root writer can still change the held inode in place; no hardware
# attestation. This file and its arguments are trusted from the reviewed plan and the node image.
import hashlib
import json
import os
import re
import signal
import stat
import subprocess
import sys
import tempfile

WORK_PARENT = "/var/tmp"
BASH = "/bin/bash"
CONNECT_TIMEOUT_S = 20
READ_TIMEOUT_S = 60
FETCH_TIMEOUT_S = 300
RUN_TIMEOUT_S = 2400
RULES = {
    "--bucket": r"[a-z0-9][a-z0-9-]{1,61}[a-z0-9]",
    "--key": r"artifacts/([0-9a-f]{64})/j11-localization-bootstrap\.sh",
    "--version-id": r"[!-~]{1,1024}",
    "--sha256": r"[0-9a-f]{64}",
    "--size": r"[1-9][0-9]{0,9}",
    "--account-id": r"[0-9]{12}",
    "--region": r"[a-z]{2}(-[a-z]+)+-[0-9]",
    "--aws": r"(/[A-Za-z0-9_+-][A-Za-z0-9._+-]*)+",
}


class Stop(Exception):
    def __init__(self, rc, code):
        Exception.__init__(self, code)
        self.rc = rc
        self.code = code


def mark(step, **kv):
    extra = "".join(" %s=%s" % (k.upper(), v) for k, v in sorted(kv.items()))
    sys.stderr.write("B2J11L_STEP=" + step + extra + "\n")
    sys.stderr.flush()


def printable(data):
    text = data.decode("utf-8", "replace")[-300:]
    return "".join(c if "!" <= c <= "~" else "_" for c in text)


def parse(argv):
    if "--" not in argv:
        raise Stop(64, "NO_DELIMITER")
    i = argv.index("--")
    head, tail = argv[:i], argv[i + 1:]
    if len(head) != 2 * len(RULES) or not tail:
        raise Stop(64, "BAD_ARG_COUNT")
    a = {}
    for name, value in zip(head[0::2], head[1::2]):
        if name not in RULES or name in a:
            raise Stop(64, "BAD_OPTION")
        if not re.fullmatch(RULES[name], value):
            raise Stop(64, "BAD_VALUE" + name.replace("-", "_").upper())
        a[name] = value
    if a["--version-id"] == "null" or re.fullmatch(RULES["--key"], a["--key"]).group(1) != a["--sha256"]:
        raise Stop(64, "KEY_NOT_CONTENT_ADDRESSED_OR_NULL_VERSION")
    return a, tail


def fetch(a, work):
    out = os.path.join(work, "artifact.sh")
    cmd = [a["--aws"], "s3api", "get-object", "--bucket", a["--bucket"], "--key", a["--key"],
           "--version-id", a["--version-id"], "--expected-bucket-owner", a["--account-id"],
           "--region", a["--region"], "--cli-connect-timeout", str(CONNECT_TIMEOUT_S),
           "--cli-read-timeout", str(READ_TIMEOUT_S), "--output", "json", out]
    env = dict(os.environ, AWS_PAGER="", AWS_RETRY_MODE="standard", AWS_MAX_ATTEMPTS="2")
    mark("fetch", key=a["--key"], version_id=a["--version-id"])
    try:
        p = subprocess.run(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                           env=env, timeout=FETCH_TIMEOUT_S, close_fds=True)
    except subprocess.TimeoutExpired:
        raise Stop(67, "FETCH_TIMEOUT")
    except OSError:
        raise Stop(65, "FETCH_NOT_STARTED")
    if p.returncode != 0:
        mark("fetch-failed", rc=p.returncode, stderr=printable(p.stderr))
        raise Stop(65, "FETCH_FAILED")
    try:
        resp = json.loads(p.stdout.decode("utf-8"))
    except ValueError:
        raise Stop(65, "FETCH_RESPONSE_UNPARSEABLE")
    if not isinstance(resp, dict):
        raise Stop(65, "FETCH_RESPONSE_UNPARSEABLE")
    got = resp.get("VersionId")
    if got is not None and got != a["--version-id"]:
        raise Stop(66, "VERSION_MISMATCH")
    length = resp.get("ContentLength")
    if length is not None and length != int(a["--size"]):
        raise Stop(66, "CONTENT_LENGTH_MISMATCH")
    return out, ("MATCH" if got is not None else "NOT_RETURNED")


def open_verified(path, sha256, size):
    try:
        fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK | os.O_CLOEXEC)
    except OSError:
        raise Stop(66, "OPEN_REFUSED")
    try:
        st = os.fstat(fd)
        if not stat.S_ISREG(st.st_mode) or st.st_size != size:
            raise Stop(66, "NOT_REGULAR_OR_SIZE_MISMATCH")
        h = hashlib.sha256()
        n = 0
        while n <= size:
            block = os.read(fd, 65536)
            if not block:
                break
            n += len(block)
            h.update(block)
        if n != size or h.hexdigest() != sha256:
            raise Stop(66, "SIZE_OR_SHA256_MISMATCH")
        os.lseek(fd, 0, os.SEEK_SET)
        return fd
    except BaseException:
        os.close(fd)
        raise


def run(fd, tail):
    argv = [BASH, "/proc/self/fd/%d" % fd] + list(tail)
    mark("run", fd=fd, argc=len(tail))
    try:
        p = subprocess.Popen(argv, stdin=subprocess.DEVNULL, pass_fds=(fd,), start_new_session=True)
    except OSError:
        raise Stop(69, "RUN_NOT_STARTED")
    try:
        rc = p.wait(timeout=RUN_TIMEOUT_S)
    except subprocess.TimeoutExpired:
        os.killpg(p.pid, signal.SIGKILL)
        p.wait()
        raise Stop(68, "RUN_TIMEOUT")
    return rc if rc >= 0 else 128 - rc


def main(argv):
    os.umask(0o077)
    try:
        a, tail = parse(argv)
        mark("start", artifact_key=a["--key"], artifact_version_id=a["--version-id"],
             artifact_sha256=a["--sha256"], artifact_size=a["--size"])
        work = tempfile.mkdtemp(prefix="scholarchain-b2-j11-launch.", dir=WORK_PARENT)
        mark("work", work=work)
        path, version_state = fetch(a, work)
        fd = open_verified(path, a["--sha256"], int(a["--size"]))
        mark("verified", sha256=a["--sha256"], size=a["--size"], version_response=version_state)
        rc = run(fd, tail)
        mark("end", rc=rc)
        return rc
    except Stop as e:
        mark("stop", code=e.code, rc=e.rc)
        return e.rc
    except OSError as e:
        mark("stop", code="OS_ERROR", errno=e.errno, rc=65)
        return 65


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
