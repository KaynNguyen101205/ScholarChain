"""tests/scripts/newfile_test.py: direct cases for scripts/lib/new_file.py (WO-P13-T1R3, N-4).

Owner: test-engineer. Code under test: scripts/lib/new_file.py (owner infra-engineer).
Usage: python3 -I -B tests/scripts/newfile_test.py <disposable clone root> <work dir>
The helper is run from the disposable clone (byte-identical to the candidate, META-02); every
destination lives under <work dir>, outside every repository. One line per case,
`PASS NF-Pnn ...` or `FAIL NF-Pnn ...`, then `NEWFILE pass=<n> fail=<n>`. Exit 0 only when no
case failed.
"""

import os
import resource
import signal
import subprocess
import sys
import time

CLONE, WORK = sys.argv[1], sys.argv[2]
NF = os.path.join(CLONE, "scripts", "lib", "new_file.py")
ENV = {"PATH": "/usr/bin:/bin", "LC_ALL": "C"}
RESULTS = []


def cmd(*args):
    return [sys.executable, "-I", "-B", NF] + list(args)


def run(args, data=b"", stdin=None, preexec=None):
    kw = {"input": data} if stdin is None else {"stdin": stdin}
    return subprocess.run(cmd(*args), capture_output=True, timeout=60, env=ENV, preexec_fn=preexec, **kw)


def case(cid, desc, fn):
    d = os.path.join(WORK, cid)
    os.makedirs(d)
    try:
        errs = fn(d)
    except Exception as e:  # a crash in the case is a failure, never a pass
        errs = ["exception: %r" % (e,)]
    RESULTS.append(not errs)
    print("%s %s %s" % ("PASS" if not errs else "FAIL", cid, desc))
    for e in errs:
        print("  failed: %s" % e)
    if errs:
        print("  repro: python3 -I -B %s <dest> (case dir %s)" % (NF, d))
    sys.stdout.flush()


def expect(errs, label, ok):
    if not ok:
        errs.append(label)


def read(p):
    with open(p, "rb") as f:
        return f.read()


def write(p, data):
    with open(p, "wb") as f:
        f.write(data)


# ---------------------------------------------------------------- normal and refused creation

def c_normal(d):
    errs, dest, data = [], os.path.join(d, "out"), b"abc\x00def\n" * 1000
    r = run([dest], data)
    expect(errs, "exit 0 (got %d)" % r.returncode, r.returncode == 0)
    expect(errs, "bytes copied", os.path.isfile(dest) and read(dest) == data)
    expect(errs, "mode 600 under umask 077", os.path.isfile(dest) and (os.stat(dest).st_mode & 0o777) == 0o600)
    expect(errs, "stdout empty", r.stdout == b"")
    return errs


def c_existing(d):
    errs, dest = [], os.path.join(d, "out")
    write(dest, b"original\n")
    before = os.stat(dest)
    r = run([dest], b"new bytes\n")
    expect(errs, "exit 4 (got %d)" % r.returncode, r.returncode == 4)
    expect(errs, "original bytes intact", read(dest) == b"original\n")
    expect(errs, "same inode", os.stat(dest).st_ino == before.st_ino)
    return errs


def c_link_to_file(d):
    errs, dest, target = [], os.path.join(d, "out"), os.path.join(d, "target")
    write(target, b"target bytes\n")
    os.symlink(target, dest)
    r = run([dest], b"attacker bytes\n")
    expect(errs, "exit 4 (got %d)" % r.returncode, r.returncode == 4)
    expect(errs, "link still a link to the same target", os.path.islink(dest) and os.readlink(dest) == target)
    expect(errs, "target bytes intact", read(target) == b"target bytes\n")
    return errs


def c_dangling_link(d):
    errs, dest, target = [], os.path.join(d, "out"), os.path.join(d, "planted-target")
    os.symlink(target, dest)
    r = run([dest], b"attacker bytes\n")
    expect(errs, "exit 4 (got %d)" % r.returncode, r.returncode == 4)
    expect(errs, "link target not created", not os.path.lexists(target))
    expect(errs, "link intact", os.path.islink(dest))
    return errs


def c_fifo_and_dir(d):
    errs = []
    fifo, sub = os.path.join(d, "fifo"), os.path.join(d, "dir")
    os.mkfifo(fifo)
    os.mkdir(sub)
    r1 = run([fifo], b"x\n")
    r2 = run([sub], b"x\n")
    expect(errs, "FIFO: exit 4 (got %d)" % r1.returncode, r1.returncode == 4)
    expect(errs, "directory: exit 4 (got %d)" % r2.returncode, r2.returncode == 4)
    expect(errs, "directory still empty", os.listdir(sub) == [])
    return errs


def c_usage(d):
    errs = []
    r1 = run([])
    r2 = run(["-dest"], b"x")
    r3 = run([os.path.join(d, "out"), "--times-from"], b"x")
    expect(errs, "no argument: exit 2 (got %d)" % r1.returncode, r1.returncode == 2)
    expect(errs, "dash DEST: exit 2 (got %d)" % r2.returncode, r2.returncode == 2)
    expect(errs, "--times-from without value: exit 2 (got %d)" % r3.returncode, r3.returncode == 2)
    expect(errs, "nothing created", os.listdir(d) == [])
    return errs


# ---------------------------------------------------------------- failures after creation (exit 1)

def c_write_failure(d):
    errs, dest = [], os.path.join(d, "out")

    def limit():
        resource.setrlimit(resource.RLIMIT_FSIZE, (4096, 4096))

    r = run([dest], b"z" * (1 << 20), preexec=limit)
    expect(errs, "exit 1 (got %d)" % r.returncode, r.returncode == 1)
    expect(errs, "partial file removed", not os.path.lexists(dest))
    return errs


def c_read_failure(d):
    errs, dest = [], os.path.join(d, "out")
    fd = os.open(d, os.O_RDONLY | os.O_DIRECTORY)
    try:
        r = run([dest], stdin=fd)
    finally:
        os.close(fd)
    expect(errs, "exit 1 (got %d)" % r.returncode, r.returncode == 1)
    expect(errs, "created file removed", not os.path.lexists(dest))
    return errs


def c_times_failure(d):
    errs, dest = [], os.path.join(d, "out")
    r = run([dest, "--times-from", os.path.join(d, "missing-source")], b"bytes\n")
    expect(errs, "exit 1 (got %d)" % r.returncode, r.returncode == 1)
    expect(errs, "created file removed", not os.path.lexists(dest))
    return errs


def c_times(d):
    errs, dest, src = [], os.path.join(d, "out"), os.path.join(d, "src")
    write(src, b"bytes\n")
    os.utime(src, ns=(1_000_000_000_123_456_789, 1_000_000_000_987_654_321))
    r = run([dest, "--times-from", src], b"bytes\n")
    expect(errs, "exit 0 (got %d)" % r.returncode, r.returncode == 0)
    expect(errs, "mtime copied", os.path.isfile(dest) and os.stat(dest).st_mtime_ns == os.stat(src).st_mtime_ns)
    return errs


# ---------------------------------------------------------------- signals (exit 128+N, file removed)

def start_partial(dest):
    p = subprocess.Popen(cmd(dest), stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=ENV)
    p.stdin.write(b"partial bytes\n" * 512)
    p.stdin.flush()
    deadline = time.monotonic() + 20
    while time.monotonic() < deadline:
        try:
            if os.lstat(dest).st_size > 0:
                return p, True
        except FileNotFoundError:
            pass
        time.sleep(0.02)
    return p, False


def finish(p):
    try:
        rc = p.wait(timeout=20)
    except subprocess.TimeoutExpired:
        p.kill()
        rc = p.wait()
    p.stdin.close()
    p.stdout.close()
    p.stderr.close()
    return rc


def signal_case(sig):
    def fn(d):
        errs, dest = [], os.path.join(d, "out")
        p, seen = start_partial(dest)
        expect(errs, "precondition: a partial DEST existed before the signal", seen)
        p.send_signal(sig)
        rc = finish(p)
        expect(errs, "exit %d (got %d)" % (128 + sig, rc), rc == 128 + sig)
        expect(errs, "partial file removed", not os.path.lexists(dest))
        return errs
    return fn


def c_signal_foreign(d):
    errs, dest, foreign = [], os.path.join(d, "out"), os.path.join(d, "foreign")
    p, seen = start_partial(dest)
    expect(errs, "precondition: a partial DEST existed", seen)
    write(foreign, b"foreign bytes\n")
    os.rename(foreign, dest)  # another writer replaces DEST: a different inode
    p.send_signal(signal.SIGTERM)
    rc = finish(p)
    expect(errs, "exit 143 (got %d)" % rc, rc == 143)
    expect(errs, "the foreign file at DEST is not removed", os.path.isfile(dest) and read(dest) == b"foreign bytes\n")
    return errs


def c_timeout(d):
    errs, dest = [], os.path.join(d, "out")
    # `timeout` sends SIGTERM to the helper while it waits for more input from a slow source.
    p = subprocess.Popen(["timeout", "2"] + cmd(dest), stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                         stderr=subprocess.PIPE, env=ENV)
    p.stdin.write(b"slow source, first part\n")
    p.stdin.flush()
    rc = finish(p)
    expect(errs, "timeout exit 124 (got %d)" % rc, rc == 124)
    expect(errs, "no file left", not os.path.lexists(dest))
    return errs


def main():
    os.umask(0o077)
    case("NF-P01", "new_file.py copies stdin into a new file (exit 0, exact bytes, mode 600, empty stdout)", c_normal)
    case("NF-P02", "new_file.py: an existing destination gives exit 4 and the original stays intact", c_existing)
    case("NF-P03", "new_file.py: a planted link to an existing file gives exit 4; link and target intact", c_link_to_file)
    case("NF-P04", "new_file.py: a planted dangling link gives exit 4 and its target is not created", c_dangling_link)
    case("NF-P05", "new_file.py: a FIFO or directory at DEST gives exit 4 without blocking or writing", c_fifo_and_dir)
    case("NF-P06", "new_file.py: usage errors give exit 2 and create nothing", c_usage)
    case("NF-P07", "new_file.py: a write failure (RLIMIT_FSIZE) gives exit 1 and removes the partial file", c_write_failure)
    case("NF-P08", "new_file.py: a read failure (stdin is a directory) gives exit 1 and removes the created file", c_read_failure)
    case("NF-P09", "new_file.py: a missing --times-from source gives exit 1 and removes the created file", c_times_failure)
    case("NF-P10", "new_file.py --times-from copies the modification time", c_times)
    case("NF-P11", "new_file.py: SIGTERM during the copy gives exit 143 and no file left", signal_case(signal.SIGTERM))
    case("NF-P12", "new_file.py: SIGINT during the copy gives exit 130 and no file left", signal_case(signal.SIGINT))
    case("NF-P13", "new_file.py: SIGHUP during the copy gives exit 129 and no file left", signal_case(signal.SIGHUP))
    case("NF-P14", "new_file.py: on SIGTERM a foreign file that replaced DEST (other inode) is not removed", c_signal_foreign)
    case("NF-P15", "new_file.py under timeout 2 with a slow source: timeout exit 124 and no file left", c_timeout)
    npass = sum(1 for r in RESULTS if r)
    print("NEWFILE pass=%d fail=%d" % (npass, len(RESULTS) - npass))
    return 0 if npass == len(RESULTS) else 1


if __name__ == "__main__":
    sys.exit(main())
