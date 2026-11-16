# shellcheck shell=bash
# Tree-state cases for sc_git_dirty (WO-P13-T1R3: N-1 inverted dirty rule, N-2 rule tests, N-3
# tree_state.py). Owner: test-engineer. Code under test: scripts/lib/common.sh and
# scripts/lib/tree_state.py (owner infra-engineer).
#
# Every case runs in TREE_CLONE, a third disposable clone used only by this group, through
# tests/scripts/lib/common_probe.sh (sc_init + sc_git_dirty, the function package.sh records as
# the manifest's dirty flag) inside the env -i sandbox; TRE-24 and TRE-25 go through package.sh
# end to end. Each case changes the clone, probes, restores the clone and asserts the restore.
# A precondition label marks a fact about Git's OWN view (with the clone's repository-local
# configuration): that the path is ignored, or that git status hides the change. It shows the
# case exercises the new rule rather than one the old rule already covered.
#
# NOT COVERED here (see the WO-P13-T1R3 report): the sbt marker path under .claude/ as a
# directory or symbolic link (sc_git_dirty compares that exact name, so no stand-in name
# exercises the logic, and the guard fences the name); credentials-named resources (stand-in
# derby.log is used: the inverted rule consults no exclude source, so it is name-independent);
# safe.directory (needs a second uid).

tre_git() { "${H_GIT[@]}" -C "$TREE_CLONE" "$@"; }
tre_probe() { h_run "$TREE_CLONE" bash "$H_LIB/common_probe.sh" "$TREE_CLONE" dirty; }
verdict_is() { rc_is 0 && [ "$(tail -n 1 "$CASE/out")" = "$1" ]; }
tre_ignored() { tre_git check-ignore -q -- "$1"; }
tre_status_empty() { [ -z "$(tre_git status --porcelain=v1 --untracked-files=all)" ]; }
tre_others_empty() { [ -z "$(tre_git ls-files --others)" ]; }
tre_put() { # tre_put <relative path> [content]: creates an untracked file in the tree clone
  mkdir -p -- "$(dirname -- "$TREE_CLONE/$1")"
  printf '%s\n' "${2:-sc-p13 test content}" >"$TREE_CLONE/$1"
}
tre_same_size_edit() { # flips the first byte of a tracked file, keeping its size
  python3 -I -B -c 'import sys
p = sys.argv[1]
with open(p, "r+b") as f:
    b = f.read(1)
    f.seek(0)
    f.write(b"Y" if b == b"X" else b"X")' "$1"
}

tre_restore() { # back to the committed state: config, info files, index bits, tracked and untracked files
  cp -- "$TRE_SNAP/config" "$TREE_CLONE/.git/config"
  cp -- "$TRE_SNAP/exclude" "$TREE_CLONE/.git/info/exclude"
  rm -f -- "$TREE_CLONE/.git/info/attributes"
  tre_git read-tree HEAD                      # a fresh index: no staged change, no tag bit
  tre_git update-index -q --refresh >/dev/null 2>&1 || true
  tre_git checkout -f -q HEAD -- .
  tre_git clean -q -ffdx
  tre_git update-index -q --refresh >/dev/null 2>&1 || true
}

tre_is_baseline() {
  [ -z "$(tre_git status --porcelain=v1 --untracked-files=all --ignored)" ] &&
    [ -z "$(tre_git ls-files -v | grep -v '^H ')" ] &&
    cmp -s -- "$TRE_SNAP/config" "$TREE_CLONE/.git/config" &&
    cmp -s -- "$TRE_SNAP/exclude" "$TREE_CLONE/.git/info/exclude" &&
    [ ! -e "$TREE_CLONE/.git/info/attributes" ]
}

tre_close() { # restore, assert the restore, report
  tre_restore
  h_expect "the tree clone was restored to its committed state" tre_is_baseline
  h_end
}

tre_dirty_case() { # tre_dirty_case <id> <description> <relative path> <ignored|plain>: one untracked file
  h_case "$1" "$2"
  tre_put "$3"
  [ "$4" = ignored ] && h_expect "precondition: Git ignores $3 under the clone's own rules" tre_ignored "$3"
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close
}

tree_cases() {
  local f r
  printf -- '--- tree-state cases (sc_git_dirty, tree_state.py) in %s\n' "$TREE_CLONE"
  TRE_SNAP=$H_WORK/tree-snap
  mkdir -p "$TRE_SNAP"
  cp -- "$TREE_CLONE/.git/config" "$TRE_SNAP/config"
  cp -- "$TREE_CLONE/.git/info/exclude" "$TRE_SNAP/exclude"
  cp -- "$TREE_CLONE/README.md" "$TRE_SNAP/README.md"

  # ---------------------------------------------------------------- controls (dirty=false)
  h_case TRE-01 "control: the committed tree clone gives dirty=false (a probe that always says true fails here)"
  h_expect "precondition: the clone holds no untracked or ignored path and no info/attributes" tre_is_baseline
  tre_probe
  h_expect "sc_git_dirty prints false" verdict_is false
  tre_close

  h_case TRE-02 "control: a simulated build writing into every allowlisted generated-output directory gives dirty=false (the .claude marker is NOT COVERED)"
  for f in target/scala-3.3.9/classes/A.class \
    modules/core/target/scala-3.3.9/classes/A.class \
    modules/hadoop/target/scala-3.3.9/scholarchain-hadoop-assembly-0.1.0.jar \
    modules/entity-resolution/target/streams/x \
    modules/spark/target/scala-2.12/scholarchain-spark-assembly-0.1.0.jar \
    modules/storage/target/x modules/rag/target/x modules/services/target/universal/stage/bin/x \
    .variants/core212/target/scala-2.12/classes/A.class .variants/another/target/x \
    tests/contracts/target/test-reports/x.xml project/target/config-classes/A.class \
    project/project/target/config-classes/A.class .bsp/sbt.json \
    infra/terraform/.terraform/x infra/terraform/environments/dev/.terraform/providers/p/x \
    infra/terraform/modules/net/.terraform/modules/m/main.tf; do
    tre_put "$f"
  done
  tre_probe
  h_expect "sc_git_dirty prints false" verdict_is false
  tre_close

  h_case TRE-03 "control: a tree edited (content, exec bit, skip-worktree bit) and then restored gives dirty=false although stat data changed"
  printf 'edit\n' >>"$TREE_CLONE/README.md"
  chmod u+x "$TREE_CLONE/README.md"
  tre_git update-index --skip-worktree README.md
  tre_git update-index --no-skip-worktree README.md
  cp -- "$TRE_SNAP/README.md" "$TREE_CLONE/README.md"
  chmod u-x "$TREE_CLONE/README.md"
  h_expect "precondition: README.md has a new modification time" test "$TREE_CLONE/README.md" -nt "$TRE_SNAP/config"
  tre_probe
  h_expect "sc_git_dirty prints false" verdict_is false
  tre_close

  # ---------------------------------------------------------------- untracked paths (N-1, dirty=true)
  tre_dirty_case TRE-04 "ignored untracked resource modules/core/src/main/resources/derby.log (stand-in for a credentials-named resource) gives dirty=true" \
    modules/core/src/main/resources/derby.log ignored
  tre_dirty_case TRE-05 "ignored untracked resource under a nested target/ (modules/storage/src/main/resources/target/application.conf) gives dirty=true" \
    modules/storage/src/main/resources/target/application.conf ignored
  tre_dirty_case TRE-06 "ignored .variants/core212/x.sbt (core212 base, loaded by sbt) gives dirty=true" \
    .variants/core212/x.sbt ignored
  tre_dirty_case TRE-07 "untracked modules/services/src/universal/conf/application.ini (Docker stage input) gives dirty=true" \
    modules/services/src/universal/conf/application.ini plain
  tre_dirty_case TRE-08 "ignored scripts/lib/__pycache__/x.pyc gives dirty=true" \
    scripts/lib/__pycache__/x.pyc ignored
  tre_dirty_case TRE-09 "ignored infra/terraform/environments/sc-test/sc-test.tfvars gives dirty=true" \
    infra/terraform/environments/sc-test/sc-test.tfvars ignored
  tre_dirty_case TRE-10 "ignored project/project/x.sbt (meta-build input) gives dirty=true" \
    project/project/x.sbt ignored

  h_case TRE-11 "an untracked file ignored only by .git/info/exclude containing * gives dirty=true"
  printf '*\n' >>"$TREE_CLONE/.git/info/exclude"
  tre_put sc-new-input.conf
  h_expect "precondition: Git ignores sc-new-input.conf" tre_ignored sc-new-input.conf
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-12 "an untracked nested .gitignore containing * that hides itself and a resource gives dirty=true"
  tre_put modules/rag/src/main/resources/.gitignore '*'
  tre_put modules/rag/src/main/resources/prompt-override.txt
  h_expect "precondition: Git ignores the resource" tre_ignored modules/rag/src/main/resources/prompt-override.txt
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-13 "a symbolic link NAMED modules/hadoop/target (pointing outside the clone) gives dirty=true"
  mkdir -p "$CASE/elsewhere"
  printf 'poisoned class\n' >"$CASE/elsewhere/A.class"
  ln -s -- "$CASE/elsewhere" "$TREE_CLONE/modules/hadoop/target"
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-14 "a regular FILE named project/target (the allowlist covers only paths below it) gives dirty=true"
  tre_put project/target
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-15 "core.ignoreCase=true in the clone's .git/config does not hide an untracked BUILD.sbt (SC_GIT pins core.ignoreCase=false)"
  tre_git config core.ignoreCase true
  tre_put BUILD.sbt
  h_expect "precondition: Git's own ls-files --others hides BUILD.sbt" tre_others_empty
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  # ---------------------------------------------------------------- index and work tree (N-3, dirty=true)
  h_case TRE-16 "skip-worktree bit plus an edit (hidden from git status) gives dirty=true"
  tre_git update-index --skip-worktree README.md
  printf 'hidden edit\n' >>"$TREE_CLONE/README.md"
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-17 "assume-unchanged bit plus an edit (hidden from git status) gives dirty=true"
  tre_git update-index --assume-unchanged README.md
  printf 'hidden edit\n' >>"$TREE_CLONE/README.md"
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-18 "a staged change whose work-tree file is back to the HEAD bytes gives dirty=true"
  printf 'staged edit\n' >>"$TREE_CLONE/README.md"
  tre_git add -- README.md
  cp -- "$TRE_SNAP/README.md" "$TREE_CLONE/README.md"
  h_expect "precondition: the work-tree file equals HEAD" cmp -s -- "$TRE_SNAP/README.md" "$TREE_CLONE/README.md"
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-19 "a clean filter in .git/config plus .git/info/attributes that prints the HEAD blob hides a same-size edit from git status; dirty=true"
  cp -- "$TRE_SNAP/README.md" "$CASE/readme.head"
  tre_git config filter.schide.clean "cat $CASE/readme.head"
  printf 'README.md filter=schide\n' >"$TREE_CLONE/.git/info/attributes"
  tre_same_size_edit "$TREE_CLONE/README.md"
  h_expect "precondition: the work-tree bytes differ from HEAD" test "$(sha_of "$TREE_CLONE/README.md")" != "$(sha_of "$TRE_SNAP/README.md")"
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-20 "a same-size edit with the mtime restored under core.checkStat=minimal and core.trustctime=false gives dirty=true"
  tre_git config core.checkStat minimal
  tre_git config core.trustctime false
  # An old mtime before the refresh: an entry whose mtime is not older than the index file is
  # "racily clean" and Git would re-hash it, which is not the attack this case models.
  touch -d '2001-01-01 00:00:00' -- "$TREE_CLONE/README.md"
  tre_git update-index -q --refresh >/dev/null 2>&1 || true
  cp -p -- "$TREE_CLONE/README.md" "$CASE/readme.orig"
  tre_same_size_edit "$TREE_CLONE/README.md"
  touch -r "$CASE/readme.orig" -- "$TREE_CLONE/README.md"
  h_expect "precondition: same size and mtime as before" test "$(stat -c '%s %Y' "$TREE_CLONE/README.md")" = "$(stat -c '%s %Y' "$CASE/readme.orig")"
  h_expect "precondition: git status (the clone's stat settings) shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-21 "the execute bit added to a 100644 file gives dirty=true"
  chmod u+x "$TREE_CLONE/README.md"
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-22 "a tracked file replaced by a symbolic link to identical bytes outside the clone gives dirty=true"
  cp -- "$TRE_SNAP/README.md" "$CASE/readme.same"
  rm -f -- "$TREE_CLONE/README.md"
  ln -s -- "$CASE/readme.same" "$TREE_CLONE/README.md"
  h_expect "precondition: the bytes read through the link equal HEAD" cmp -s -- "$TREE_CLONE/README.md" "$TRE_SNAP/README.md"
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-23 "a tracked directory (prompts/) replaced by a symbolic link to an identical copy gives dirty=true"
  mv -- "$TREE_CLONE/prompts" "$CASE/prompts-moved"
  ln -s -- "$CASE/prompts-moved" "$TREE_CLONE/prompts"
  r=0
  while IFS= read -r f; do
    cmp -s -- "$TREE_CLONE/$f" <(tre_git cat-file blob "HEAD:$f") || r=1
  done < <(tre_git ls-files -- prompts)
  h_expect "precondition: every prompts/ file read through the link equals HEAD" test "$r" = 0
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  rm -f -- "$TREE_CLONE/prompts"
  mv -- "$CASE/prompts-moved" "$TREE_CLONE/prompts"
  tre_close

  # ---------------------------------------------------------------- end to end through package.sh
  h_case TRE-24 "package.sh: an ignored .variants/core212/x.sbt makes the manifest record dirty=true"
  tre_put .variants/core212/x.sbt
  h_env SBT_MODE package
  h_env SBT_JDK "$H_JDK"
  h_env PKG_CLONE "$TREE_CLONE"
  h_env PKG_QUERY normal
  h_env PKG_MAIN NONE
  h_run "$TREE_CLONE" bash "$TREE_CLONE/scripts/package.sh" --evidence-dir "$EV"
  h_expect "exit 3 (SERVICE_IMAGE pending)" rc_is 3
  h_expect "manifest dirty=true" json_is "$EV/package-manifest.json" dirty true
  h_expect "source step shows dirty=true" out_has 'source OK commit=[0-9a-f]{40} dirty=true'
  tre_close

  h_case TRE-25 "package.sh: generated output in every allowlisted directory plus the stub jars keeps the manifest at dirty=false"
  for f in target/x modules/core/target/x .variants/core212/target/x tests/contracts/target/x \
    project/target/x project/project/target/x .bsp/sbt.json infra/terraform/environments/dev/.terraform/x; do
    tre_put "$f"
  done
  h_env SBT_MODE package
  h_env SBT_JDK "$H_JDK"
  h_env PKG_CLONE "$TREE_CLONE"
  h_env PKG_QUERY normal
  h_env PKG_MAIN NONE
  h_run "$TREE_CLONE" bash "$TREE_CLONE/scripts/package.sh" --evidence-dir "$EV"
  h_expect "exit 3 (SERVICE_IMAGE pending)" rc_is 3
  h_expect "manifest dirty=false" json_is "$EV/package-manifest.json" dirty false
  tre_close

  # ---------------------------------------------------------------- N-7: an index bit alone (WO-P13-T1R4)
  h_case TRE-26 "N-7: an assume-unchanged bit alone on an UNCHANGED file (bytes, mode and git status all clean) gives dirty=true"
  tre_git update-index --assume-unchanged README.md
  h_expect "precondition: git ls-files -v shows tag h for README.md" test "$(tre_git ls-files -v -- README.md | cut -c1-2)" = 'h '
  h_expect "precondition: README.md bytes equal HEAD" cmp -s -- "$TRE_SNAP/README.md" "$TREE_CLONE/README.md"
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  h_case TRE-27 "N-7: a skip-worktree bit alone on an UNCHANGED file (bytes, mode and git status all clean) gives dirty=true"
  tre_git update-index --skip-worktree README.md
  h_expect "precondition: git ls-files -v shows tag S for README.md" test "$(tre_git ls-files -v -- README.md | cut -c1-2)" = 'S '
  h_expect "precondition: README.md bytes equal HEAD" cmp -s -- "$TRE_SNAP/README.md" "$TREE_CLONE/README.md"
  h_expect "precondition: git status shows nothing" tre_status_empty
  tre_probe
  h_expect "sc_git_dirty prints true" verdict_is true
  tre_close

  # ---------------------------------------------------------------- CR3 S-2: rule 2 and repo-local filters (WO-P13-T1R4)
  h_case TRE-28 "S-2: no gitlink in HEAD (GITLINKS=0) plus a repo-local clean filter that appends to a marker file, README.md stat changed: dirty=false and the filter did NOT run (git status, run afterwards, does run it)"
  tre_ts_facts "$CASE/ts.out"
  h_expect "precondition: tree_state on the clone prints GITLINKS=0" grep -q -x -F GITLINKS=0 "$CASE/ts.out"
  tre_filter "$CASE/filter-ran" '2002-02-02 02:02:02'
  h_expect "precondition: no marker yet" is_absent "$CASE/filter-ran"
  tre_probe
  h_expect "sc_git_dirty prints false" verdict_is false
  h_expect "the clean filter did not run (no marker)" is_absent "$CASE/filter-ran"
  tre_git status --porcelain=v1 >/dev/null 2>&1
  h_expect "oracle: git status itself runs the filter on this tree (marker now exists)" test -s "$CASE/filter-ran"
  tre_close

  h_case TRE-29 "S-2 fail-safe: the same filter setup with tree_state's GITLINKS line removed (python3 wrapper): rule 2 runs (the filter marker appears) and dirty=false"
  py_stub drop-gitlinks
  tre_filter "$CASE/filter-ran" '2003-03-03 03:03:03'
  tre_probe
  h_expect "sc_git_dirty prints false" verdict_is false
  h_expect "the wrapper removed the GITLINKS line" f_has "$CASE/stub/py-stub.log" 'dropped the GITLINKS line \(tree_state exit 0\)'
  h_expect "rule 2 ran: the clean filter wrote its marker" test -s "$CASE/filter-ran"
  tre_close
}

tre_ts_facts() { # tre_ts_facts <out>: tree_state.py of the clone on Git's own listings of the clone
  tre_git ls-tree -r -z --full-tree HEAD >"$1.head" && tre_git ls-files -s -v -z >"$1.index" &&
    python3 -I -B "$TREE_CLONE/scripts/lib/tree_state.py" --root "$TREE_CLONE" --head-list "$1.head" \
      --index-list "$1.index" >"$1" 2>&1
}
tre_filter() { # tre_filter <marker> <date>: a repo-local clean filter on README.md that appends to <marker>;
  # README.md gets the modification time <date> (each case passes its own, so the index's stat data never matches)
  tre_git config filter.scmark.clean "echo ran >>'$1'; cat"
  printf 'README.md filter=scmark\n' >"$TREE_CLONE/.git/info/attributes"
  touch -d "$2" -- "$TREE_CLONE/README.md"
}
py_stub() { # py_stub <mode>: installs the python3 wrapper for this case only
  cp -- "$H_LIB/stubs/python3" "$CASE/stub/python3"
  chmod 700 "$CASE/stub/python3"
  printf '%s\n' "$1" >"$CASE/stub/py.mode"
}
