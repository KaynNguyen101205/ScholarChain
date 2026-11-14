#!/usr/bin/env python3
"""Single-blob history substitution and its reader-side verification (human order record 876 items 1-2).

The sanitized publication branch differs from the original local history in exactly one thing: every commit in
<base>..<original tip> that contains <path> holds the sanitized blob instead of the original one. Every other byte of
every tree and commit object (author, committer, dates, message, other headers) is kept. Commit and tree IDs change
only through that substitution and through the rewritten parents.

  rewrite  <base> <original-tip> <path> <sanitized-blob-oid> <new-branch> <map-out.tsv>
           (orchestrator only; creates a LOCAL branch; refuses an existing branch; never touches other refs)
  verify   <base> <sanitized-tip> <path> <original-blob-oid> <map.tsv>
           (any reader of the sanitized branch: rebuilds every ORIGINAL tree by putting <original-blob-oid> back at
           <path> with `git mktree --missing` - the original blob content is NOT needed - then rebuilds every ORIGINAL
           commit object from the sanitized one with the original tree and parents, and checks that the resulting
           commit IDs and tree IDs equal the map. The original commit IDs cited by the frozen evidence (for example the
           freeze commit and the C4 commit) are thereby reproduced from the sanitized branch alone.)

Map format (TSV, one line per commit, oldest first): original_commit, sanitized_commit, original_tree, sanitized_tree.
Exit 0 when every check holds, 1 otherwise. stdlib + git only.
"""
import os
import subprocess
import sys


def git(*args, inp=None, env=None):
    e = dict(os.environ)
    if env:
        e.update(env)
    r = subprocess.run(["git", *args], input=inp, capture_output=True, env=e)
    if r.returncode != 0:
        sys.exit("git " + " ".join(args[:2]) + " failed: " + r.stderr.decode(errors="replace").strip())
    return r.stdout


def commits(base, tip):
    out = git("rev-list", "--reverse", "--topo-order", "--parents", tip, "--not", base).decode().split("\n")
    rows = [l.split() for l in out if l.strip()]
    if any(len(r) != 2 for r in rows):
        sys.exit("only a linear history (one parent per commit) is supported")
    return [r[0] for r in rows]


def replace_in_tree(tree, parts, new_oid, missing_ok):
    """Returns the ID of <tree> with the blob at the path <parts> set to <new_oid> (mode kept); tree unchanged if the
    path is absent."""
    entries = git("ls-tree", "-z", tree).split(b"\0")
    out, changed = [], False
    for e in entries:
        if not e:
            continue
        meta, name = e.split(b"\t", 1)
        mode, typ, oid = meta.decode().split()
        if name.decode() == parts[0]:
            if len(parts) == 1 and typ == "blob":
                oid, changed = new_oid, True
            elif len(parts) > 1 and typ == "tree":
                sub = replace_in_tree(oid, parts[1:], new_oid, missing_ok)
                changed = changed or sub != oid
                oid = sub
        out.append(f"{mode} {typ} {oid}\t".encode() + name)
    if not changed:
        return tree
    args = ["mktree", "-z"] + (["--missing"] if missing_ok else [])
    return git(*args, inp=b"\0".join(out) + b"\0").decode().strip()


def rebuild(raw, tree, parents):
    head, sep, body = raw.partition(b"\n\n")
    lines = head.split(b"\n")
    new = [b"tree " + tree.encode()]
    new += [b"parent " + p.encode() for p in parents]
    new += [l for l in lines if not (l.startswith(b"tree ") or l.startswith(b"parent "))]
    return b"\n".join(new) + sep + body


def main():
    mode = sys.argv[1]
    if mode == "rewrite":
        base, tip, path, blob, branch, map_out = sys.argv[2:8]
        if git("for-each-ref", "refs/heads/" + branch).strip() or os.path.lexists(map_out):
            sys.exit("the branch or the map file already exists")
        mapping, rows = {}, []
        for c in commits(base, tip):
            raw = git("cat-file", "commit", c)
            tree = raw.split(b"\n", 1)[0].split()[1].decode()
            parents = [l.split()[1].decode() for l in raw.split(b"\n\n", 1)[0].split(b"\n") if l.startswith(b"parent ")]
            ntree = replace_in_tree(tree, path.split("/"), blob, False)
            nparents = [mapping.get(p, p) for p in parents]
            new = git("hash-object", "-t", "commit", "-w", "--stdin", inp=rebuild(raw, ntree, nparents)).decode().strip()
            mapping[c] = new
            rows.append((c, new, tree, ntree))
        git("branch", branch, mapping[commits(base, tip)[-1]])
        with open(map_out, "x") as f:
            for r in rows:
                f.write("\t".join(r) + "\n")
        print(f"rewrote {len(rows)} commits; {sum(1 for r in rows if r[2] != r[3])} trees changed; branch {branch} -> {rows[-1][1]}")
    elif mode == "verify":
        base, tip, path, orig_blob, map_in = sys.argv[2:7]
        rows = [l.rstrip("\n").split("\t") for l in open(map_in) if l.strip()]
        smap = {r[1]: r for r in rows}
        sanitized = commits(base, tip)
        ok, rev = True, {}
        checked = 0
        for s in sanitized:
            if s not in smap:
                continue  # commits added after the substitution are not part of the original history
            o_commit, s_commit, o_tree, s_tree = smap[s]
            raw = git("cat-file", "commit", s)
            tree = raw.split(b"\n", 1)[0].split()[1].decode()
            parents = [l.split()[1].decode() for l in raw.split(b"\n\n", 1)[0].split(b"\n") if l.startswith(b"parent ")]
            otree = replace_in_tree(tree, path.split("/"), orig_blob, True)
            oparents = [rev.get(p, p) for p in parents]
            oc = git("hash-object", "-t", "commit", "--stdin", inp=rebuild(raw, otree, oparents)).decode().strip()
            good = tree == s_tree and otree == o_tree and oc == o_commit
            ok &= good
            rev[s] = oc
            checked += 1
            print(("OK  " if good else "BAD ") + oc + " <- " + s)
        ok &= checked == len(rows)
        print(f"{checked} of {len(rows)} original commits reproduced from the sanitized branch: " + ("PASS" if ok else "FAIL"))
        sys.exit(0 if ok else 1)
    else:
        sys.exit("usage: history_substitution.py rewrite|verify ...")


if __name__ == "__main__":
    main()
