"""scripts/lib/new_file.py: creates ONE new regular file. Owner: infra-engineer.

Usage: python3 -I -B scripts/lib/new_file.py DEST [--times-from SOURCE]
       python3 -I -B scripts/lib/new_file.py --help

DEST is opened exactly once, with O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC and mode 0666
reduced by the umask (077 gives 600). Any existing path at DEST therefore fails the open: a
regular file, a directory, a FIFO, a device, and a symbolic link to anything or to nothing. The
path is never reopened. Standard input is copied to DEST through that descriptor.
--times-from copies SOURCE's access and modification times (following links, as touch -r does)
through the same descriptor.

Cleanup contract (N-4): the file this call created is removed, and only while DEST still names
that same file (device and inode, checked with lstat), when
  - a read, write, time or close step fails (exit 1), or
  - SIGTERM, SIGINT or SIGHUP arrives (exit 128 + signal number; `timeout` sends SIGTERM first
    and its caller then sees 124).
The signals are blocked from just before the creating open until the identity is recorded, so a
signal in between is delivered after the identity is known; they are blocked again once the copy
is complete, so a zero exit always means a complete DEST. SIGKILL cannot be handled: if the
helper is killed that way (timeout --kill-after, only after it ignored SIGTERM for the grace
period), a partial DEST can remain. Callers treat every non-zero exit as failure and never use
DEST then; scripts/lib/common.sh removes nothing after a helper failure, timeout or kill.

Exit codes: 0 created and complete, 1 read, write, time or close failure (the file this call
created was removed), 2 usage, 4 DEST exists or cannot be created (nothing was created), 128+N signal N.
Diagnostics go to standard error; standard output stays empty. It writes no other path, reads no
configuration and runs no command. It is an I/O primitive for scripts/lib/common.sh
(sc_copy_new, sc_retry_read_to), not a validator.
"""

import os
import signal
import stat
import sys

CHUNK = 1 << 20
SIGNALS = (signal.SIGTERM, signal.SIGINT, signal.SIGHUP)

# What the signal handler may remove: DEST and the (device, inode) this call created there.
_created = {"dest": None, "ident": None}


def _err(msg):
    try:
        sys.stderr.write("new_file: %s\n" % msg)
        sys.stderr.flush()
    except (OSError, ValueError):
        pass


def _remove_created():
    dest, ident = _created["dest"], _created["ident"]
    if dest is None or ident is None:
        return
    _created["ident"] = None
    try:
        cur = os.lstat(dest)
        if (cur.st_dev, cur.st_ino) == ident:
            os.unlink(dest)
    except OSError:
        pass


def _on_signal(signum, _frame):
    _remove_created()
    _err("%s: interrupted by signal %d; the file this call created was removed" % (_created["dest"], signum))
    os._exit(128 + signum)


def _copy(src_fd, fd):
    while True:
        buf = os.read(src_fd, CHUNK)
        if not buf:
            return
        view = memoryview(buf)
        while view:
            n = os.write(fd, view)
            view = view[n:]


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return 0 if argv else 2
    dest, rest, times_from = argv[0], argv[1:], None
    if rest:
        if len(rest) == 2 and rest[0] == "--times-from" and rest[1]:
            times_from = rest[1]
        else:
            _err("usage: new_file.py DEST [--times-from SOURCE]")
            return 2
    if not dest or dest.startswith("-"):
        _err("DEST must be a path that does not start with a dash")
        return 2
    for s in SIGNALS:
        signal.signal(s, _on_signal)
    flags = os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW | getattr(os, "O_CLOEXEC", 0)
    signal.pthread_sigmask(signal.SIG_BLOCK, SIGNALS)
    try:
        try:
            fd = os.open(dest, flags, 0o666)
        except OSError as e:
            _err("%s: not created: %s" % (dest, e.strerror or e))
            return 4
        st = os.fstat(fd)
        _created["dest"], _created["ident"] = dest, (st.st_dev, st.st_ino)
    finally:
        signal.pthread_sigmask(signal.SIG_UNBLOCK, SIGNALS)
    ok = False
    try:
        if not stat.S_ISREG(st.st_mode):
            raise OSError("the created path is not a regular file")
        _copy(0, fd)
        if times_from is not None:
            s = os.stat(times_from)
            os.utime(fd, ns=(s.st_atime_ns, s.st_mtime_ns))
        ok = True
    except OSError as e:
        _err("%s: copy failed: %s" % (dest, getattr(e, "strerror", None) or e))
    try:
        os.close(fd)
    except OSError as e:
        _err("%s: close failed: %s" % (dest, e.strerror or e))
        ok = False
    if not ok:
        _remove_created()
        return 1
    # Complete. A signal handled before this point removed the file and exited 128+N; from here
    # the signals stay blocked until exit, so exit 0 and a complete DEST always go together.
    signal.pthread_sigmask(signal.SIG_BLOCK, SIGNALS)
    _created["ident"] = None
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
