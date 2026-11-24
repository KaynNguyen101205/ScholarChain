"""scripts/lib/tree_state.py: compares HEAD, the index and the work tree WITHOUT Git. Owner: infra-engineer.

Usage: python3 -I -B scripts/lib/tree_state.py --root R --head-list H --index-list I [--object-format F]
       python3 -I -B scripts/lib/tree_state.py --help

H is the output of `git ls-tree -r -z --full-tree HEAD` (`<mode> SP <type> SP <oid> TAB <path> NUL`).
I is the output of `git ls-files -s -v -z` (`<tag> SP <mode> SP <oid> SP <stage> TAB <path> NUL`).
R is the work tree root (scripts/lib/common.sh passes SC_ROOT).
F is the repository's object format as `git rev-parse --show-object-format` prints it
(scripts/lib/common.sh always passes it, CR3 S-1). Only sha1 (40-hex IDs) and sha256 (64-hex
IDs) are supported: any other value, and any HEAD or index object ID whose length disagrees with
F, fails with exit 2. Without --object-format (direct callers only) the format is inferred from the HEAD
IDs' length, as before, and a mismatch shows up as differences rather than as exit 2.

The tree is DIRTY when any of these holds (N-3):
  index   an index entry differs from HEAD in mode, blob ID or path, an entry is missing or extra,
          an entry is unmerged (stage other than 0), or an entry's tag is not H: lowercase tags
          (assume-unchanged), S (skip-worktree) and every other tag hide work-tree changes from Git;
  type    a HEAD path is missing from the work tree, or has another type: 100644 and 100755 need a
          regular file, 120000 a symbolic link, 160000 a directory. A path reached through a
          symbolic-link DIRECTORY counts as missing: every directory component is opened with
          O_DIRECTORY|O_NOFOLLOW relative to its parent;
  mode    a regular file's user-execute bit differs from HEAD (100755 needs it, 100644 must not
          have it), the same rule Git uses with core.fileMode=true;
  content a regular file's or symbolic link's Git blob ID differs from HEAD's. The blob ID is
          computed here, over the raw bytes, as Git defines it: SHA-1 or SHA-256 (the algorithm
          named by F) of b"blob <size>\\0" followed by the bytes. That is the value
          `git hash-object --no-filters` prints, but no Git configuration, attribute, clean
          filter, end-of-line conversion, stat cache (core.checkStat, core.trustctime) or index
          bit can change it. A regular file is read through ONE descriptor opened with
          O_NOFOLLOW whose identity (device, inode) must equal the lstat result, so a link
          swapped in after the type check cannot redirect the read. A symbolic link's blob is
          its target text (readlink).
Not compared here: the checked-out commit inside a submodule (160000 entries). common.sh runs
`git status --ignore-submodules=none` for that, and only when GITLINKS is not 0 (CR3 S-2).

Output: stdout `TRACKED=clean|dirty`, `ENTRIES=<n>`, `DIFFERENCES=<n>` (the work-tree walk stops
once 20 differences are known, so n is a lower bound), `GITLINKS=<n>` (HEAD entries with mode
160000);
stderr lists each difference with the path escaped. Exit: 0 compared (either verdict), 1 a work
tree read failed for another reason than a missing or mistyped path (for example EACCES), 2 usage,
a malformed listing, or an unsupported or disagreeing object format.
It is a READ-ONLY I/O primitive for scripts/lib/common.sh (sc_git_dirty), not a validator: it
reads the two listings and the work tree, writes no file and runs no command.
"""

import errno
import hashlib
import os
import stat
import sys

sys.dont_write_bytecode = True

CHUNK = 1 << 20
MAX_LIST = 256 * 1024 * 1024
MAX_REPORT = 20
DIR_FLAGS = os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW | getattr(os, "O_CLOEXEC", 0)
FILE_FLAGS = os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK | getattr(os, "O_CLOEXEC", 0)
MISSING = (errno.ENOENT, errno.ENOTDIR, errno.ELOOP)
HEX = frozenset(b"0123456789abcdef")
MODES = {b"100644": b"blob", b"100755": b"blob", b"120000": b"blob", b"160000": b"commit"}
FORMATS = {"sha1": 40, "sha256": 64}


class Usage(Exception):
    pass


def _esc(path):
    return path.decode("utf-8", "backslashreplace").encode("unicode_escape").decode("ascii")


def _read_list(name):
    with open(name, "rb") as f:
        data = f.read(MAX_LIST + 1)
    if len(data) > MAX_LIST:
        raise Usage("%s is larger than %d bytes" % (name, MAX_LIST))
    if data and not data.endswith(b"\0"):
        raise Usage("%s is not NUL-terminated" % name)
    return data.split(b"\0")[:-1] if data else []


def _oid(raw, what, fmt=None):
    if len(raw) not in (40, 64) or not set(raw) <= HEX:
        raise Usage("%s: bad object ID" % what)
    if fmt is not None and len(raw) != FORMATS[fmt]:
        raise Usage("%s: a %d-hex object ID disagrees with object format %s" % (what, len(raw), fmt))
    return raw


def _path(raw, what):
    if not raw or raw.startswith(b"/") or b"\0" in raw or any(p in (b"", b".", b"..", b".git") for p in raw.split(b"/")):
        raise Usage("%s: bad path %s" % (what, _esc(raw)))
    return raw


def parse_head(records, fmt=None):
    out = {}
    for rec in records:
        meta, tab, path = rec.partition(b"\t")
        parts = meta.split(b" ")
        if not tab or len(parts) != 3:
            raise Usage("HEAD listing: malformed record")
        mode, typ, oid = parts
        if MODES.get(mode) != typ:
            raise Usage("HEAD listing: unsupported mode or type %s %s" % (mode.decode("ascii", "replace"), typ.decode("ascii", "replace")))
        path = _path(path, "HEAD listing")
        if path in out:
            raise Usage("HEAD listing: duplicate path %s" % _esc(path))
        out[path] = (mode, _oid(oid, "HEAD listing", fmt))
    return out


def parse_index(records, fmt=None):
    out, problems = {}, []
    for rec in records:
        meta, tab, path = rec.partition(b"\t")
        parts = meta.split(b" ")
        if not tab or len(parts) != 4:
            raise Usage("index listing: malformed record")
        tag, mode, oid, stage = parts
        path = _path(path, "index listing")
        _oid(oid, "index listing", fmt)
        if tag != b"H":
            problems.append(("index-tag-%s" % tag.decode("ascii", "replace"), path))
        if stage != b"0":
            problems.append(("index-unmerged", path))
        if path in out:
            continue  # unmerged stages repeat a path; already reported above
        out[path] = (mode, oid)
    return out, problems


def blob_id(algo, size, chunks):
    h = hashlib.new(algo)
    h.update(b"blob %d\0" % size)
    n = 0
    for c in chunks:
        n += len(c)
        h.update(c)
    return h.hexdigest().encode("ascii"), n


def _file_chunks(fd):
    while True:
        b = os.read(fd, CHUNK)
        if not b:
            return
        yield b


class Walker:
    """Opens directory components with O_NOFOLLOW, keeping one descriptor per open level."""

    def __init__(self, root):
        self.root = os.open(root, os.O_RDONLY | os.O_DIRECTORY | getattr(os, "O_CLOEXEC", 0))
        self.names = []  # open directory components below root
        self.fds = []    # matching descriptors; None after a component failed to open

    def parent(self, dirs):
        k = 0
        while k < len(self.names) and k < len(dirs) and self.names[k] == dirs[k]:
            k += 1
        while len(self.names) > k:
            self.names.pop()
            fd = self.fds.pop()
            if fd is not None:
                os.close(fd)
        for name in dirs[k:]:
            base = self.fds[-1] if self.fds else self.root
            fd = None
            if base is not None:
                try:
                    fd = os.open(name, DIR_FLAGS, dir_fd=base)
                except OSError as e:
                    if e.errno not in MISSING:
                        raise
            self.names.append(name)
            self.fds.append(fd)
        if not dirs:
            return self.root
        return self.fds[-1]


def compare(root, head, index, problems, fmt=None):
    diffs = list(problems)
    if len(head) and len({len(o) for _, o in head.values()}) != 1:
        raise Usage("HEAD listing mixes object ID lengths")
    if fmt is not None:
        algo = fmt  # every ID's length was checked against it while parsing
    else:
        algo = "sha256" if head and len(next(iter(head.values()))[1]) == 64 else "sha1"
    for path in sorted(set(head) | set(index)):
        if path not in index:
            diffs.append(("index-missing", path))
        elif path not in head:
            diffs.append(("index-extra", path))
        elif index[path] != head[path]:
            diffs.append(("index-differs", path))
    w = Walker(root)
    for path in sorted(head):
        if len(diffs) >= MAX_REPORT:
            break
        mode, oid = head[path]
        dirs = path.split(b"/")
        leaf = dirs.pop()
        d = w.parent(dirs)
        if d is None:
            diffs.append(("missing-parent", path))
            continue
        try:
            st = os.stat(leaf, dir_fd=d, follow_symlinks=False)
        except OSError as e:
            if e.errno in MISSING:
                diffs.append(("missing", path))
                continue
            raise
        if mode == b"160000":
            if not stat.S_ISDIR(st.st_mode):
                diffs.append(("type", path))
            continue
        if mode == b"120000":
            if not stat.S_ISLNK(st.st_mode):
                diffs.append(("type", path))
                continue
            target = os.readlink(leaf, dir_fd=d)
            got, _ = blob_id(algo, len(target), [target])
            if got != oid:
                diffs.append(("content", path))
            continue
        if not stat.S_ISREG(st.st_mode):
            diffs.append(("type", path))
            continue
        if bool(st.st_mode & stat.S_IXUSR) != (mode == b"100755"):
            diffs.append(("mode", path))
            continue
        try:
            fd = os.open(leaf, FILE_FLAGS, dir_fd=d)
        except OSError as e:
            if e.errno in MISSING:
                diffs.append(("type", path))
                continue
            raise
        try:
            fst = os.fstat(fd)
            if (fst.st_dev, fst.st_ino) != (st.st_dev, st.st_ino) or not stat.S_ISREG(fst.st_mode):
                diffs.append(("changed-during-read", path))
                continue
            got, n = blob_id(algo, fst.st_size, _file_chunks(fd))
            if n != fst.st_size:
                diffs.append(("changed-during-read", path))
            elif got != oid:
                diffs.append(("content", path))
        finally:
            os.close(fd)
    return diffs


def main(argv):
    if argv in (["-h"], ["--help"]):
        sys.stdout.write(__doc__)
        return 0
    opts = {}
    it = iter(argv)
    for a in it:
        if a not in ("--root", "--head-list", "--index-list", "--object-format") or a in opts:
            sys.stderr.write("tree_state: usage: --root R --head-list H --index-list I [--object-format F]\n")
            return 2
        v = next(it, "")
        if not v or v.startswith("-"):
            sys.stderr.write("tree_state: %s needs a value\n" % a)
            return 2
        opts[a] = v
    if not {"--root", "--head-list", "--index-list"} <= set(opts):
        sys.stderr.write("tree_state: usage: --root R --head-list H --index-list I [--object-format F]\n")
        return 2
    fmt = opts.get("--object-format")
    if fmt is not None and fmt not in FORMATS:
        sys.stderr.write("tree_state: unsupported object format (only sha1 and sha256 are supported)\n")
        return 2
    try:
        head = parse_head(_read_list(opts["--head-list"]), fmt)
        index, problems = parse_index(_read_list(opts["--index-list"]), fmt)
        diffs = compare(opts["--root"], head, index, problems, fmt)
    except Usage as e:
        sys.stderr.write("tree_state: %s\n" % e)
        return 2
    except OSError as e:
        sys.stderr.write("tree_state: work tree read failed: %s\n" % (e.strerror or e))
        return 1
    for reason, path in diffs[:MAX_REPORT]:
        sys.stderr.write("tree_state: difference %s %s\n" % (reason, _esc(path)))
    gitlinks = sum(1 for mode, _ in head.values() if mode == b"160000")
    sys.stdout.write("TRACKED=%s\nENTRIES=%d\nDIFFERENCES=%d\nGITLINKS=%d\n" % ("dirty" if diffs else "clean", len(head), len(diffs), gitlinks))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
