# shellcheck shell=bash
# CR3 S-1 (object format) and S-2 (gitlinks, rule 2) cases (WO-P13-T1R4). Owner: test-engineer.
# Code under test: sc_git_dirty in scripts/lib/common.sh and scripts/lib/tree_state.py (owner
# infra-engineer).
#
# Sandbox repositories are built per case in the case directory (blb_repo from blob_cases.sh, or
# fmt_gl_repo below), each with scripts/lib copied from the disposable clone. sc_git_dirty runs
# through common_probe.sh (blb_probe). Two case-local stubs (never installed by h_case):
#   stubs/python3  passes every call to /usr/bin/python3 and logs tree_state.py's argv, so the
#                  --object-format value sc_git_dirty passed is visible;
#   stubs/git      changes only `--show-object-format` (sha512, sha256, nothing, or exit 128) and
#                  passes every other call to /usr/bin/git. SC_GIT runs `env ... git`, so the stub
#                  is found through PATH without editing scripts/**.
# The S-2 case without a gitlink is TRE-28 (tree_cases.sh), on the real repository's shape.

fmt_ts() { # fmt_ts <head list> <index list> <root> [format]: tree_state.py of the clone, with --object-format when given
  if [ "$#" -ge 4 ]; then
    h_run "$3" python3 -I -B "$CLONE/scripts/lib/tree_state.py" --root "$3" --head-list "$1" --index-list "$2" --object-format "$4"
  else
    h_run "$3" python3 -I -B "$CLONE/scripts/lib/tree_state.py" --root "$3" --head-list "$1" --index-list "$2"
  fi
}
fmt_lists() { # fmt_lists <repo> <prefix>: Git's own HEAD and index listings of <repo> as <prefix>.head, <prefix>.index
  "${H_GIT[@]}" -C "$1" ls-tree -r -z --full-tree HEAD >"$2.head" && "${H_GIT[@]}" -C "$1" ls-files -s -v -z >"$2.index"
}
fmt_exit2() { rc_is 2 && out_lacks '^TRACKED='; } # usage failure: exit 2 and no verdict at all
fmt_failed_closed() { rc_is 1 && out_lacks '^(true|false)$' && out_has 'dirty check failed'; }
git_stub() { # git_stub <mode>: installs the git stub for this case only
  cp -- "$H_LIB/stubs/git" "$CASE/stub/git"
  chmod 700 "$CASE/stub/git"
  printf '%s\n' "$1" >"$CASE/stub/git.mode"
}
pycalls_fmt() { # pycalls_fmt <n> <format>: n tree_state calls, each ending in --object-format <format>
  local f=$CASE/stub/py-calls.log
  [ -f "$f" ] && [ "$(grep -c '^tree_state ' "$f")" -eq "$1" ] &&
    [ "$(grep -c -E -- "--object-format $2\$" "$f")" -eq "$1" ]
}
fmt_gl_repo() { # fmt_gl_repo: $CASE/repo with submodule sub recorded at commit GL_B of $CASE/subsrc (GL_A is its parent); sets R
  local s=$CASE/subsrc
  R=$CASE/repo
  "${H_GIT[@]}" -c init.defaultBranch=main init -q -- "$s" || return 1
  printf 'a\n' >"$s/a.txt"
  "${H_GIT[@]}" -C "$s" add -A && "${H_GIT[@]}" -C "$s" commit -q -m A || return 1
  GL_A=$("${H_GIT[@]}" -C "$s" rev-parse HEAD)
  printf 'b\n' >"$s/b.txt"
  "${H_GIT[@]}" -C "$s" add -A && "${H_GIT[@]}" -C "$s" commit -q -m B || return 1
  GL_B=$("${H_GIT[@]}" -C "$s" rev-parse HEAD)
  "${H_GIT[@]}" -c init.defaultBranch=main init -q -- "$R" || return 1
  mkdir -p "$R/scripts/lib"
  cp -a -- "$CLONE/scripts/lib/." "$R/scripts/lib/" || return 1
  : >"$R/.git/sc-p13-test-clone"
  printf 'top\n' >"$R/top.txt"
  "${H_GIT[@]}" -C "$R" -c protocol.file.allow=always submodule add -q -- "$s" sub >/dev/null 2>&1 || return 1
  "${H_GIT[@]}" -C "$R" add -A && "${H_GIT[@]}" -C "$R" commit -q -m "gitlink sandbox" || return 1
  [ "$("${H_GIT[@]}" -C "$R" ls-tree HEAD -- sub | cut -d' ' -f1,3 | cut -f1)" = "160000 $GL_B" ]
}
fmt_gl_ts() { # tree_state on R's own listings: TRACKED=clean and GITLINKS=1 (only rule 2 can see the submodule)
  fmt_lists "$R" "$CASE/gl-$1" && python3 -I -B "$R/scripts/lib/tree_state.py" --root "$R" --head-list "$CASE/gl-$1.head" \
    --index-list "$CASE/gl-$1.index" >"$CASE/gl-$1.out" 2>&1 &&
    grep -q -x -F TRACKED=clean "$CASE/gl-$1.out" && grep -q -x -F GITLINKS=1 "$CASE/gl-$1.out"
}

format_cases() {
  local CASE_SAVE R1 v
  printf -- '--- CR3 S-1 object-format and S-2 gitlink cases (sc_git_dirty, tree_state.py)\n'

  # ---------------------------------------------------------------- S-1
  h_case FMT-01 "S-1: SHA-256 repository through sc_git_dirty: tree_state receives --object-format sha256 (as rev-parse prints it); clean gives false, an edit gives true"
  h_expect "sandbox SHA-256 repository built" blb_repo sha256
  h_expect "precondition: git rev-parse --show-object-format prints sha256" test "$(blb_git rev-parse --show-object-format 2>/dev/null)" = sha256
  py_stub passthrough
  blb_probe
  h_expect "clean tree: sc_git_dirty prints false" verdict_is false
  h_expect "tree_state was called once with --object-format sha256" pycalls_fmt 1 sha256
  blb_flip "$R/data/crlf.txt"
  blb_probe
  h_expect "edited tree: sc_git_dirty prints true" verdict_is true
  h_expect "tree_state was called twice, each with --object-format sha256" pycalls_fmt 2 sha256
  h_end

  h_case FMT-02 "S-1: tree_state --object-format that disagrees with the listings' ID length exits 2 with no verdict (sha1 on SHA-256 IDs, sha256 on SHA-1 IDs, an index-only disagreement); matching or omitted formats are clean"
  h_expect "sandbox SHA-256 repository built" blb_repo sha256
  fmt_lists "$R" "$CASE/s256"
  fmt_ts "$CASE/s256.head" "$CASE/s256.index" "$R" sha256
  h_expect "control: sha256 on SHA-256 listings is clean" ts_clean
  fmt_ts "$CASE/s256.head" "$CASE/s256.index" "$R" sha1
  h_expect "sha1 on SHA-256 listings: exit 2, no verdict" fmt_exit2
  h_expect "sha1 on SHA-256 listings: disagreement message" out_has 'a 64-hex object ID disagrees with object format sha1'
  CASE_SAVE=$CASE
  mkdir -p "$CASE/s1"
  CASE=$CASE/s1
  h_expect "sandbox SHA-1 repository built" blb_repo sha1
  CASE=$CASE_SAVE
  R1=$R
  fmt_lists "$R1" "$CASE/s1l"
  fmt_ts "$CASE/s1l.head" "$CASE/s1l.index" "$R1" sha1
  h_expect "control: sha1 on SHA-1 listings is clean" ts_clean
  fmt_ts "$CASE/s1l.head" "$CASE/s1l.index" "$R1"
  h_expect "control: the option is optional; omitted, the format is inferred and the tree is clean" ts_clean
  fmt_ts "$CASE/s1l.head" "$CASE/s1l.index" "$R1" sha256
  h_expect "sha256 on SHA-1 listings: exit 2, no verdict" fmt_exit2
  h_expect "sha256 on SHA-1 listings: disagreement message" out_has 'a 40-hex object ID disagrees with object format sha256'
  ids_rewrite "$CASE/s1l.index" "$CASE/s1l-pad.index" pad64
  fmt_ts "$CASE/s1l.head" "$CASE/s1l-pad.index" "$R1" sha1
  h_expect "index-only disagreement (64-hex index IDs, sha1): exit 2, no verdict" fmt_exit2
  h_expect "index-only disagreement: the index listing is named" out_has '^tree_state: index listing: a 64-hex object ID disagrees with object format sha1$'
  h_end

  h_case FMT-03 "S-1: unsupported --object-format values (sha512, SHA1, sha-1, 'sha1 ', sha256x, md5) exit 2 with no verdict; an empty value and a dash value exit 2 as usage errors"
  h_expect "sandbox SHA-1 repository built" blb_repo sha1
  fmt_lists "$R" "$CASE/l"
  fmt_ts "$CASE/l.head" "$CASE/l.index" "$R" sha1
  h_expect "control: sha1 is clean" ts_clean
  for v in sha512 SHA1 sha-1 'sha1 ' sha256x md5; do
    fmt_ts "$CASE/l.head" "$CASE/l.index" "$R" "$v"
    h_expect "'$v': exit 2, no verdict" fmt_exit2
    h_expect "'$v': unsupported-format message" out_has '^tree_state: unsupported object format'
  done
  fmt_ts "$CASE/l.head" "$CASE/l.index" "$R" ''
  h_expect "empty value: exit 2, no verdict" fmt_exit2
  h_expect "empty value: needs-a-value message" out_has '^tree_state: --object-format needs a value$'
  fmt_ts "$CASE/l.head" "$CASE/l.index" "$R" -sha1
  h_expect "dash value: exit 2, no verdict" fmt_exit2
  h_end

  h_case FMT-04 "S-1: sc_git_dirty fails closed (exit 1, no true/false) when rev-parse --show-object-format reports sha512 (git stub); tree_state received sha512 and refused it"
  h_expect "sandbox SHA-1 repository built" blb_repo sha1
  blb_probe
  h_expect "control without the stub: sc_git_dirty prints false" verdict_is false
  git_stub report-sha512
  py_stub passthrough
  blb_probe
  h_expect "exit 1, no verdict, dirty-check-failed message" fmt_failed_closed
  h_expect "the git stub answered the format read" f_has "$CASE/stub/git-stub.log" 'mode=report-sha512'
  h_expect "tree_state was called once with --object-format sha512" pycalls_fmt 1 sha512
  h_expect "tree_state's unsupported-format message" out_has '^tree_state: unsupported object format'
  h_end

  h_case FMT-05 "S-1: sc_git_dirty fails closed when rev-parse reports sha256 for a SHA-1 repository (git stub): tree_state exits 2 on the disagreement"
  h_expect "sandbox SHA-1 repository built" blb_repo sha1
  git_stub report-sha256
  blb_probe
  h_expect "exit 1, no verdict, dirty-check-failed message" fmt_failed_closed
  h_expect "tree_state's disagreement message" out_has 'a 40-hex object ID disagrees with object format sha256'
  h_end

  h_case FMT-06 "S-1: sc_git_dirty fails closed when the format read prints nothing, and when it fails (exit 128) (git stub)"
  h_expect "sandbox SHA-1 repository built" blb_repo sha1
  git_stub report-empty
  blb_probe
  h_expect "empty format: exit 1, no verdict, dirty-check-failed message" fmt_failed_closed
  h_expect "empty format: tree_state's needs-a-value message" out_has '^tree_state: --object-format needs a value$'
  git_stub fail
  blb_probe
  h_expect "failed format read: exit 1, no verdict, dirty-check-failed message" fmt_failed_closed
  h_expect "failed format read: retried, as a listed idempotent read (3 attempts)" test "$(grep -c 'mode=fail' "$CASE/stub/git-stub.log")" = 3
  h_end

  # ---------------------------------------------------------------- S-2 with a gitlink
  h_case FMT-07 "S-2: HEAD records a submodule commit and the submodule checkout is at another commit: tree_state alone is clean with GITLINKS=1, rule 2 runs and sc_git_dirty prints true; a modified tracked file inside the submodule is dirty too"
  h_expect "gitlink sandbox built (submodule sub recorded at commit B)" fmt_gl_repo
  "${H_GIT[@]}" -C "$R/sub" checkout -q "$GL_A" 2>/dev/null
  h_expect "precondition: the submodule checkout is at commit A" test "$("${H_GIT[@]}" -C "$R/sub" rev-parse HEAD)" = "$GL_A"
  h_expect "precondition: git status reports sub" eval '"${H_GIT[@]}" -C "$R" status --porcelain=v1 | grep -q -E "^ M sub$"'
  h_expect "precondition: tree_state alone prints TRACKED=clean and GITLINKS=1" fmt_gl_ts moved
  blb_probe
  h_expect "submodule at another commit: sc_git_dirty prints true" verdict_is true
  "${H_GIT[@]}" -C "$R/sub" checkout -q "$GL_B" 2>/dev/null
  printf 'edited inside the submodule\n' >>"$R/sub/a.txt"
  h_expect "precondition: tree_state alone still prints TRACKED=clean and GITLINKS=1" fmt_gl_ts edited
  blb_probe
  h_expect "modified file inside the submodule: sc_git_dirty prints true" verdict_is true
  h_end

  h_case FMT-08 "S-2: the submodule checkout equals the recorded commit: sc_git_dirty prints false; with a gitlink, rule 2 runs (a repo-local clean filter on a stat-changed file runs, as documented, R-1)"
  h_expect "gitlink sandbox built (submodule sub recorded at commit B)" fmt_gl_repo
  h_expect "precondition: the submodule checkout is at the recorded commit" test "$("${H_GIT[@]}" -C "$R/sub" rev-parse HEAD)" = "$GL_B"
  h_expect "precondition: git status shows nothing" eval '[ -z "$("${H_GIT[@]}" -C "$R" status --porcelain=v1 --untracked-files=all)" ]'
  h_expect "precondition: tree_state alone prints TRACKED=clean and GITLINKS=1" fmt_gl_ts equal
  "${H_GIT[@]}" -C "$R" config filter.scmark.clean "echo ran >>'$CASE/filter-ran'; cat"
  printf 'top.txt filter=scmark\n' >"$R/.git/info/attributes"
  touch -d '2004-04-04 04:04:04' -- "$R/top.txt"
  blb_probe
  h_expect "sc_git_dirty prints false" verdict_is false
  h_expect "rule 2 ran with GITLINKS=1: the clean filter wrote its marker" test -s "$CASE/filter-ran"
  h_end
}
