# shellcheck shell=bash
# Blob-hash exception coverage (WO-P13-T1R3 addendum). Owner: test-engineer. Code under test:
# scripts/lib/tree_state.py and sc_git_dirty in scripts/lib/common.sh (owner infra-engineer).
#
# The human accepted Python Git-blob hashing (tree_state.py) in place of `git hash-object`.
# These cases check it against Git itself. Each case builds a small sandbox repository in its
# own case directory (outside every repository): scripts/lib copied from the disposable clone
# plus data files with exact bytes, committed. `git hash-object --no-filters` is the
# independent oracle. tree_state.py is run directly on Git's own listings (blb_ts), and
# sc_git_dirty through common_probe.sh (blb_probe).
# Points 5 (filters, stat cache, index bits) and part of 4 (TRE-21, TRE-22) are covered in
# tree_cases.sh and are not duplicated here.

BLB_FILES=(empty.bin nul.bin trailing-nl.txt no-trailing-nl.txt non-utf8.txt crlf.txt large.bin)
BLB_N=0

blb_git() { "${H_GIT[@]}" -C "$R" "$@"; }
blb_repo() { # blb_repo <sha1|sha256>: builds $CASE/repo; sets R. The link referent lives outside it.
  R=$CASE/repo
  printf 'referent v1\n' >"$CASE/referent.txt"
  "${H_GIT[@]}" -c init.defaultBranch=main init -q --object-format="$1" -- "$R" || return 1
  mkdir -p "$R/scripts/lib" "$R/data"
  cp -a -- "$CLONE/scripts/lib/." "$R/scripts/lib/" || return 1
  : >"$R/.git/sc-p13-test-clone"
  python3 -I -B -c 'import os, sys
d = sys.argv[1]
files = {
    "empty.bin": b"",
    "nul.bin": bytes(range(256)) * 4,
    "trailing-nl.txt": b"line one\nline two\n",
    "no-trailing-nl.txt": b"line one\nline two",
    "non-utf8.txt": b"caf\xe9 \xff\xfe\x80 \xc3\x28\n",
    "crlf.txt": b"a\r\nb\r\n",
    "large.bin": (bytes(range(251)) * 12600)[: 3 * 1024 * 1024 + 7],
}
for name, data in files.items():
    with open(os.path.join(d, name), "wb") as f:
        f.write(data)' "$R/data" || return 1
  printf '#!/bin/sh\necho tool\n' >"$R/data/tool.sh"
  chmod 755 "$R/data/tool.sh"
  printf '%s' 'link/target/text' >"$R/data/linktext-as-file"
  ln -s -- "$CASE/referent.txt" "$R/data/link-abs"
  ln -s -- does/not/exist "$R/data/link-dangling"
  blb_git add -A && blb_git commit -q -m "blob-hash sandbox" || return 1
}
blb_probe() { h_run "$R" bash "$H_LIB/common_probe.sh" "$R" dirty; }
blb_ts() { # tree_state.py on R's own listings; output (stdout and stderr) in $CASE/out
  BLB_N=$((BLB_N + 1))
  blb_git ls-tree -r -z --full-tree HEAD >"$CASE/head-$BLB_N.lst"
  blb_git ls-files -s -v -z >"$CASE/index-$BLB_N.lst"
  h_run "$R" python3 -I -B "$R/scripts/lib/tree_state.py" --root "$R" --head-list "$CASE/head-$BLB_N.lst" --index-list "$CASE/index-$BLB_N.lst"
}
ts_raw() { # ts_raw <head list> <index list> <root>: tree_state.py on given listings
  h_run "$3" python3 -I -B "$CLONE/scripts/lib/tree_state.py" --root "$3" --head-list "$1" --index-list "$2"
}
ts_clean() { rc_is 0 && out_has '^TRACKED=clean$' && out_has '^DIFFERENCES=0$'; }
ts_dirty_with() { rc_is 0 && out_has '^TRACKED=dirty$' && grep -q -x -F "tree_state: difference $1 $2" "$CASE/out"; }
ts_never_clean() { out_lacks '^TRACKED=clean'; }
blb_oracle() { # every data file: git hash-object --no-filters equals HEAD's blob ID, of the expected length
  local f want=$1 id
  for f in "${BLB_FILES[@]}"; do
    id=$(blb_git rev-parse "HEAD:data/$f") || return 1
    [ "${#id}" -eq "$want" ] || return 1
    [ "$(blb_git hash-object --no-filters -- "data/$f")" = "$id" ] || return 1
  done
}
link_oracle() { # link_oracle <path>: HEAD has mode 120000 and the blob of the link text
  local t
  t=$(readlink -- "$R/$1") || return 1
  [ "$(blb_git ls-tree HEAD -- "$1" | cut -d' ' -f1)" = 120000 ] &&
    [ "$(printf '%s' "$t" | blb_git hash-object --stdin --no-filters)" = "$(blb_git rev-parse "HEAD:$1")" ]
}
blb_flip() { # one-byte change: the last byte XOR 1, or one byte added to an empty file
  python3 -I -B -c 'import sys
p = sys.argv[1]
b = bytearray(open(p, "rb").read())
if b:
    b[-1] ^= 1
else:
    b = bytearray(b"\0")
open(p, "wb").write(bytes(b))' "$1"
}
blb_status_empty() { [ -z "$(blb_git status --porcelain=v1 --untracked-files=all)" ]; }
ids_rewrite() { # ids_rewrite <in> <out> <trunc40|pad64>: rewrites every object ID in a listing
  python3 -I -B -c 'import sys
src, dst, how = sys.argv[1:4]
recs = open(src, "rb").read().split(b"\0")[:-1]
out = []
for r in recs:
    meta, tab, path = r.partition(b"\t")
    parts = meta.split(b" ")
    for i, p in enumerate(parts):
        if len(p) in (40, 64) and all(c in b"0123456789abcdef" for c in p):
            parts[i] = p[:40] if how == "trunc40" else (p + b"0" * 24)
    out.append(b" ".join(parts) + tab + path)
open(dst, "wb").write(b"".join(o + b"\0" for o in out))' "$1" "$2" "$3"
}

blob_cases() {
  local f id t
  printf -- '--- blob-hash exception cases (tree_state.py against git hash-object)\n'

  # ---------------------------------------------------------------- point 1: preimage
  h_case BLB-01 "SHA-1 repository: for empty, NUL-binary, trailing-newline, no-newline, non-UTF-8, CRLF and 3 MiB files tree_state's IDs equal Git's real blob IDs (oracle git hash-object --no-filters); clean, sc_git_dirty=false"
  h_expect "sandbox repository built" blb_repo sha1
  h_expect "oracle: git hash-object --no-filters equals every HEAD blob ID (40 hex)" blb_oracle 40
  blb_ts
  h_expect "tree_state: TRACKED=clean, DIFFERENCES=0" ts_clean
  blb_probe
  h_expect "sc_git_dirty prints false" verdict_is false
  h_end

  h_case BLB-02 "SHA-1 repository: a one-byte change to each of those files is reported as a content difference for that file; sc_git_dirty=true; the restored bytes are clean again"
  h_expect "sandbox repository built" blb_repo sha1
  for f in "${BLB_FILES[@]}"; do
    cp -p -- "$R/data/$f" "$CASE/orig"
    blb_flip "$R/data/$f"
    blb_ts
    h_expect "$f: tree_state reports content data/$f" ts_dirty_with content "data/$f"
    if [ "$f" = nul.bin ]; then
      blb_probe
      h_expect "$f: sc_git_dirty prints true" verdict_is true
    fi
    cp -- "$CASE/orig" "$R/data/$f"
    rm -f -- "$CASE/orig"
  done
  blb_ts
  h_expect "restored bytes: tree_state clean" ts_clean
  h_end

  # ---------------------------------------------------------------- point 2: object format
  h_case BLB-03 "SHA-256 repository (git init --object-format=sha256): IDs equal Git's (64 hex), the clean tree is clean, and an edit is dirty"
  h_expect "sandbox SHA-256 repository built" blb_repo sha256
  h_expect "precondition: Git reports object format sha256" test "$(blb_git rev-parse --show-object-format 2>/dev/null)" = sha256
  h_expect "oracle: git hash-object --no-filters equals every HEAD blob ID (64 hex)" blb_oracle 64
  blb_ts
  h_expect "tree_state: TRACKED=clean" ts_clean
  blb_probe
  h_expect "sc_git_dirty prints false on the clean tree" verdict_is false
  blb_flip "$R/data/non-utf8.txt"
  blb_ts
  h_expect "tree_state reports content data/non-utf8.txt" ts_dirty_with content data/non-utf8.txt
  blb_probe
  h_expect "sc_git_dirty prints true after the edit" verdict_is true
  h_end

  h_case BLB-04 "malformed HEAD or index listings (50-hex ID, mixed 40/64 IDs, upper-case hex, mode 100664, 39-hex index ID) fail with exit 2 and never print TRACKED=clean; the well-formed control is clean"
  mkdir -p "$CASE/root"
  printf 'x\n' >"$CASE/root/a.txt"
  printf 'y\n' >"$CASE/root/b.txt"
  id=$(printf 'x\n' | "${H_GIT[@]}" hash-object --stdin --no-filters)
  t=$(printf 'y\n' | "${H_GIT[@]}" hash-object --stdin --no-filters)
  printf 'H 100644 %s 0\ta.txt\0' "$id" >"$CASE/i-ok.lst"
  printf '100644 blob %s\ta.txt\0' "$id" >"$CASE/h-ok.lst"
  ts_raw "$CASE/h-ok.lst" "$CASE/i-ok.lst" "$CASE/root"
  h_expect "control: the well-formed listing is clean" ts_clean
  printf '100644 blob %s\ta.txt\0' "${id}0123456789" >"$CASE/h-50.lst"
  ts_raw "$CASE/h-50.lst" "$CASE/i-ok.lst" "$CASE/root"
  h_expect "50-hex HEAD ID: exit 2" rc_is 2
  h_expect "50-hex HEAD ID: never clean" ts_never_clean
  { # one printf per record: a NUL followed by a digit would read as one octal escape
    printf '100644 blob %s\ta.txt\0' "$id"
    printf '100644 blob %s\tb.txt\0' "${t}000000000000000000000000"
  } >"$CASE/h-mix.lst"
  {
    printf 'H 100644 %s 0\ta.txt\0' "$id"
    printf 'H 100644 %s 0\tb.txt\0' "${t}000000000000000000000000"
  } >"$CASE/i-mix.lst"
  ts_raw "$CASE/h-mix.lst" "$CASE/i-mix.lst" "$CASE/root"
  h_expect "mixed 40/64 HEAD IDs: exit 2" rc_is 2
  h_expect "mixed 40/64 HEAD IDs: never clean" ts_never_clean
  printf '100644 blob %s\ta.txt\0' "$(printf '%s' "$id" | tr a-f A-F)" >"$CASE/h-upper.lst"
  ts_raw "$CASE/h-upper.lst" "$CASE/i-ok.lst" "$CASE/root"
  h_expect "upper-case HEAD ID: exit 2" rc_is 2
  h_expect "upper-case HEAD ID: never clean" ts_never_clean
  printf '100664 blob %s\ta.txt\0' "$id" >"$CASE/h-mode.lst"
  ts_raw "$CASE/h-mode.lst" "$CASE/i-ok.lst" "$CASE/root"
  h_expect "unsupported mode 100664: exit 2" rc_is 2
  h_expect "unsupported mode 100664: never clean" ts_never_clean
  printf 'H 100644 %s 0\ta.txt\0' "${id:0:39}" >"$CASE/i-39.lst"
  ts_raw "$CASE/h-ok.lst" "$CASE/i-39.lst" "$CASE/root"
  h_expect "39-hex index ID: exit 2" rc_is 2
  h_expect "39-hex index ID: never clean" ts_never_clean
  h_end

  h_case BLB-05 "algorithm inference fails closed: SHA-256 IDs truncated to 40 hex (read as SHA-1) and SHA-1 IDs padded to 64 hex (read as SHA-256) give TRACKED=dirty, never clean"
  h_expect "sandbox SHA-256 repository built" blb_repo sha256
  blb_git ls-tree -r -z --full-tree HEAD >"$CASE/h256.lst"
  blb_git ls-files -s -v -z >"$CASE/i256.lst"
  ids_rewrite "$CASE/h256.lst" "$CASE/h-trunc.lst" trunc40
  ids_rewrite "$CASE/i256.lst" "$CASE/i-trunc.lst" trunc40
  ts_raw "$CASE/h-trunc.lst" "$CASE/i-trunc.lst" "$R"
  h_expect "truncated SHA-256 IDs: exit 0 and TRACKED=dirty" eval 'rc_is 0 && out_has "^TRACKED=dirty$"'
  h_expect "truncated SHA-256 IDs: content differences reported" out_has '^tree_state: difference content data/'
  mkdir -p "$CASE/s1"
  CASE_SAVE=$CASE
  CASE=$CASE/s1
  h_expect "sandbox SHA-1 repository built" blb_repo sha1
  CASE=$CASE_SAVE
  blb_git ls-tree -r -z --full-tree HEAD >"$CASE/h1.lst"
  blb_git ls-files -s -v -z >"$CASE/i1.lst"
  ids_rewrite "$CASE/h1.lst" "$CASE/h-pad.lst" pad64
  ids_rewrite "$CASE/i1.lst" "$CASE/i-pad.lst" pad64
  ts_raw "$CASE/h-pad.lst" "$CASE/i-pad.lst" "$R"
  h_expect "padded SHA-1 IDs: exit 0 and TRACKED=dirty" eval 'rc_is 0 && out_has "^TRACKED=dirty$"'
  h_end

  # ---------------------------------------------------------------- point 3: symbolic links
  h_case BLB-06 "120000 entries are hashed over the link text without following: HEAD holds the blob of the link text; changing or replacing only the referent outside the tree stays clean"
  h_expect "sandbox repository built" blb_repo sha1
  h_expect "oracle: data/link-abs is 120000 with the blob of its link text" link_oracle data/link-abs
  h_expect "oracle: data/link-dangling is 120000 with the blob of its link text" link_oracle data/link-dangling
  blb_ts
  h_expect "tree_state clean (dangling link included)" ts_clean
  printf 'referent v2, a different length\n' >"$CASE/referent.txt"
  blb_ts
  h_expect "referent content changed: still clean" ts_clean
  blb_probe
  h_expect "referent content changed: sc_git_dirty prints false" verdict_is false
  rm -f -- "$CASE/referent.txt"
  mkdir -- "$CASE/referent.txt"
  blb_ts
  h_expect "referent replaced by a directory: still clean" ts_clean
  h_end

  h_case BLB-07 "changing a link's text (re-pointing it) is a content difference; sc_git_dirty=true"
  h_expect "sandbox repository built" blb_repo sha1
  printf 'other\n' >"$CASE/other.txt"
  ln -s -f -n -- "$CASE/other.txt" "$R/data/link-abs"
  blb_ts
  h_expect "tree_state reports content data/link-abs" ts_dirty_with content data/link-abs
  blb_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  h_end

  h_case BLB-08 "a 120000 link replaced by a regular file holding exactly the link text (same blob ID) is a type difference; sc_git_dirty=true"
  h_expect "sandbox repository built" blb_repo sha1
  t=$(readlink -- "$R/data/link-abs")
  rm -f -- "$R/data/link-abs"
  printf '%s' "$t" >"$R/data/link-abs"
  h_expect "precondition: the file's blob ID equals HEAD's link blob ID" test "$(blb_git hash-object --no-filters -- data/link-abs)" = "$(blb_git rev-parse HEAD:data/link-abs)"
  blb_ts
  h_expect "tree_state reports type data/link-abs" ts_dirty_with type data/link-abs
  blb_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  h_end

  # ---------------------------------------------------------------- point 4: mode and type apart from content
  h_case BLB-09 "a regular file replaced by a symbolic link whose text equals the file's bytes (same blob ID) is a type difference; sc_git_dirty=true"
  h_expect "sandbox repository built" blb_repo sha1
  t=$(cat -- "$R/data/linktext-as-file")
  rm -f -- "$R/data/linktext-as-file"
  ln -s -- "$t" "$R/data/linktext-as-file"
  h_expect "precondition: the link's blob ID equals HEAD's file blob ID" test "$(printf '%s' "$(readlink -- "$R/data/linktext-as-file")" | blb_git hash-object --stdin --no-filters)" = "$(blb_git rev-parse HEAD:data/linktext-as-file)"
  blb_ts
  h_expect "tree_state reports type data/linktext-as-file" ts_dirty_with type data/linktext-as-file
  blb_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  h_end

  h_case BLB-10 "identical bytes with the execute bit removed from a 100755 file, or added to a 100644 file, are mode differences; sc_git_dirty=true"
  h_expect "sandbox repository built" blb_repo sha1
  chmod u-x "$R/data/tool.sh"
  blb_ts
  h_expect "tree_state reports mode data/tool.sh" ts_dirty_with mode data/tool.sh
  blb_probe
  h_expect "exec bit removed: sc_git_dirty prints true" verdict_is true
  chmod u+x "$R/data/tool.sh"
  chmod u+x "$R/data/trailing-nl.txt"
  blb_ts
  h_expect "tree_state reports mode data/trailing-nl.txt" ts_dirty_with mode data/trailing-nl.txt
  h_end

  h_case BLB-11 "core.fileMode=false in the repository's .git/config hides an added execute bit from git status; sc_git_dirty=true"
  h_expect "sandbox repository built" blb_repo sha1
  blb_git config core.fileMode false
  chmod u+x "$R/data/trailing-nl.txt"
  h_expect "precondition: git status shows nothing" blb_status_empty
  blb_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  h_end

  h_case BLB-12 "core.symlinks=false in the repository's .git/config hides a link replaced by a regular file holding its text; sc_git_dirty=true"
  h_expect "sandbox repository built" blb_repo sha1
  blb_git config core.symlinks false
  t=$(readlink -- "$R/data/link-abs")
  rm -f -- "$R/data/link-abs"
  printf '%s' "$t" >"$R/data/link-abs"
  h_expect "precondition: git status shows nothing" blb_status_empty
  blb_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  h_end
}
