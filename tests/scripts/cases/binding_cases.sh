# shellcheck shell=bash
# BND cases (WO-P13-T1B): scripts/package-binding.sh and scripts/lib/binding_package.py.
# Owner: test-engineer. Code under test owner: infra-engineer (WO-P13-B1).
#
# Sandbox (harness.sh pattern): every case runs under `env -i` in its own directory. The script
# runs from a disposable minimal repository BND_ROOT (git init + a copy of this checkout's
# scripts/**, committed) so its HEAD is 40-hex; the synthetic P12 previews are committed there as
# side commits (commit-tree, refs/sc-bnd/<variant>), never on HEAD. A disposable git repository
# BND_P7 stands in for the P7 checkout. No real sbt and no real JVM are run:
#   <case>/stub/sbt       tests/scripts/lib/stubs/sbt-binding (classpath query only)
#   <case>/jdk/bin/java   tests/scripts/lib/stubs/java-binding + tests/scripts/lib/java_stub.py
#                         (IndexBindingTool emulation; faithful verify by default). Its calls.log
#                         is created by the FIRST java call, so "java never invoked" is "calls.log
#                         absent".
# P7 fixtures: tests/scripts/fixtures/p7-cli-7c5/{render-input,binding,binding-extra-lf}.json are
# byte copies of docs/agent-runs/phase-07/phase-7c/gates/cli-7c5/ at P7 commit
# 5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131 (`git show <rev>:<path>`); their SHA-256 values are
# pinned below and checked by BND-00. The synthetic P12 previews are FICTIONAL, LOCAL_PREVIEW
# (tests/scripts/lib/bnd_fixture.py). The real-sbt and real-JVM runs belong to the orchestrator.

BND_FX_SHA_INPUT=3f76b327233a77d06b1b18aa9619cb1794613187db09d299bb6f610a85f9db5c
BND_FX_SHA_BINDING=9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99
BND_FX_SHA_EXTRA_LF=af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea
BND_PINNED_P7=5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131
BND_LOC_BUCKET=adv-local-bucket
BND_LOC_KEY=adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json
BND_P12_FILE=infra/terraform/examples/v0-serving-v1-preparing.output.preview.json
BND_TARGET=v1/researcher-profile-v1

# ------------------------------------------------------------------ one-time setup

bnd_p12_commit() { # bnd_p12_commit <variant>: commits a synthetic preview as a side commit; prints its SHA
  local v=$1 f=$H_WORK/bnd-p12/$1.json b t1 t2 t3 t4 c
  python3 -I -B "$H_LIB/bnd_fixture.py" preview "$f" "$v" || return 1
  b=$("${H_GIT[@]}" -C "$BND_ROOT" hash-object -w -- "$f") || return 1
  t1=$(printf '100644 blob %s\tv0-serving-v1-preparing.output.preview.json\n' "$b" | "${H_GIT[@]}" -C "$BND_ROOT" mktree) || return 1
  t2=$(printf '040000 tree %s\texamples\n' "$t1" | "${H_GIT[@]}" -C "$BND_ROOT" mktree) || return 1
  t3=$(printf '040000 tree %s\tterraform\n' "$t2" | "${H_GIT[@]}" -C "$BND_ROOT" mktree) || return 1
  t4=$(printf '040000 tree %s\tinfra\n' "$t3" | "${H_GIT[@]}" -C "$BND_ROOT" mktree) || return 1
  c=$("${H_GIT[@]}" -C "$BND_ROOT" commit-tree "$t4" -m "test-only: synthetic P12 preview ($v)") || return 1
  "${H_GIT[@]}" -C "$BND_ROOT" update-ref "refs/sc-bnd/$v" "$c" || return 1
  printf '%s\n' "$c" >"$H_WORK/bnd-p12/$v.rev"
  printf '%s\n' "$b" >"$H_WORK/bnd-p12/$v.blob"
}
bnd_rev() { cat "$H_WORK/bnd-p12/$1.rev"; }

bnd_setup() {
  local v
  BND_FX=$H_ROOT/tests/scripts/fixtures/p7-cli-7c5
  BND_ROOT=$H_WORK/bnd-root BND_P7=$H_WORK/bnd-p7 BND_JARS=$H_WORK/bnd-jars
  mkdir -p -- "$BND_ROOT" "$H_WORK/bnd-p12" "$BND_JARS" "$BND_P7/modules/storage/src" || return 1
  # The script under test, from a minimal committed repository (its SC_ROOT).
  "${H_GIT[@]}" -c init.defaultBranch=main init -q -- "$BND_ROOT" || return 1
  cp -a -- "$H_ROOT/scripts" "$BND_ROOT/scripts" || return 1
  "${H_GIT[@]}" -C "$BND_ROOT" add -A && "${H_GIT[@]}" -C "$BND_ROOT" commit -q -m "test-only: scripts/** candidates (WO-P13-T1B)" || return 1
  BND_S=$BND_ROOT/scripts/package-binding.sh
  BND_PY=$BND_ROOT/scripts/lib/binding_package.py
  for v in ok rid-mismatch lidx-mismatch locator-key relative-key namespace unknown-entry-key unknown-binding-key extra-wire-field; do
    bnd_p12_commit "$v" || return 1
  done
  # The stand-in P7 checkout: committed sources; class directories are empty, so Git lists nothing.
  printf 'lazy val storage = project.in(file("modules/storage"))\n' >"$BND_P7/build.sbt"
  printf 'object Stub\n' >"$BND_P7/modules/storage/src/Stub.scala"
  "${H_GIT[@]}" -c init.defaultBranch=main init -q -- "$BND_P7" || return 1
  "${H_GIT[@]}" -C "$BND_P7" add -A && "${H_GIT[@]}" -C "$BND_P7" commit -q -m "stand-in P7 checkout (WO-P13-T1B)" || return 1
  BND_P7_HEAD=$("${H_GIT[@]}" -C "$BND_P7" rev-parse --verify HEAD) || return 1
  mkdir -p -- "$BND_P7/modules/storage/target/scala-3.3.4/classes" "$BND_P7/modules/core/target/scala-3.3.4/classes" \
    "$BND_P7/modules/rag/target/scala-3.3.4/classes" "$BND_P7/modules/storage/target/scala-2.12/classes" \
    "$BND_P7/.variants/core212/target/scala-3.3.4/classes" || return 1
  printf 'stub jar\n' >"$BND_JARS/scala3-library_3-3.3.4.jar"
  printf 'stub jar two\n' >"$BND_JARS/scala-library-2.13.12.jar"
  printf 'stub 2.12 jar\n' >"$BND_JARS/scholarchain-core212_2.12-0.1.0.jar"
  ln -s scala3-library_3-3.3.4.jar "$BND_JARS/linked-library_3-1.0.0.jar" || return 1
  BND_VALID_CP=$BND_P7/modules/storage/target/scala-3.3.4/classes:$BND_P7/modules/core/target/scala-3.3.4/classes:$BND_JARS/scala3-library_3-3.3.4.jar:$BND_JARS/scala-library-2.13.12.jar
  [ -z "$("${H_GIT[@]}" -C "$BND_P7" status --porcelain=v1 --untracked-files=all)" ]
}

# ------------------------------------------------------------------ per case

bnd_case() { # bnd_case <id> <description> [sbt mode] [sbt exit] [P7 dir]: sandbox + stub sbt + stub JDK
  h_case "$1" "$2"
  cp -- "$H_LIB/stubs/sbt-binding" "$CASE/stub/sbt"
  chmod 700 "$CASE/stub/sbt"
  mkdir -p -- "$CASE/jdk/bin"
  cp -- "$H_LIB/stubs/java-binding" "$CASE/jdk/bin/java"
  cp -- "$H_LIB/java_stub.py" "$CASE/jdk/bin/java_stub.py"
  chmod 700 "$CASE/jdk/bin/java"
  : >"$CASE/jdk/java.env"
  BP7=${5:-$BND_P7}
  h_env BSBT_MODE "${3:-valid}"
  h_env BSBT_EXIT "${4:-0}"
  h_env BSBT_JDK "$CASE/jdk"
  h_env BSBT_P7 "$BP7"
  h_env BSBT_JARS "$BND_JARS"
}
bnd_java() { printf '%s=%s\n' "$1" "$2" >>"$CASE/jdk/java.env"; } # bnd_java <KEY> <value>
bnd_p7_copy() { # bnd_p7_copy: a per-case copy of the stand-in P7 checkout; prints its path
  cp -a -- "$BND_P7" "$CASE/p7" && printf '%s' "$CASE/p7"
}

bnd_run() { # bnd_run <P7 revision> <args...>: package-binding.sh in the sandbox with the stub JDK
  local rev=$1
  shift
  h_run "$CASE" env SCHOLARCHAIN_JAVA_HOME="$CASE/jdk" bash "$BND_S" --evidence-dir "$EV" \
    --p7-checkout "$BP7" --p7-revision "$rev" "$@"
}
bnd_fixture_args() { # the --binding / --input fixture locator arguments
  printf '%s\n' --locator-bucket "$BND_LOC_BUCKET" --locator-key "$BND_LOC_KEY" --label LOCAL_FIXTURE
}
bnd_run_binding() { # bnd_run_binding <binding file>
  local a
  mapfile -t a < <(bnd_fixture_args)
  bnd_run "$BND_P7_HEAD" --binding "$1" "${a[@]}"
}
bnd_run_input() { # bnd_run_input <render input file>
  local a
  mapfile -t a < <(bnd_fixture_args)
  bnd_run "$BND_P7_HEAD" --input "$1" "${a[@]}"
}
bnd_run_p12() { # bnd_run_p12 <variant whose commit pins the preview> [preview file] [target]
  bnd_run "$BND_P7_HEAD" --p12-preview "${2:-$H_WORK/bnd-p12/$1.json}" --p12-revision "$(bnd_rev "$1")" --target "${3:-$BND_TARGET}"
}

# assertions
java_never() { [ ! -e "$CASE/jdk/calls.log" ]; }
java_count() { # java_count <regex> <n>
  local n=0
  [ -f "$CASE/jdk/calls.log" ] && n=$(grep -E -c -- "$1" "$CASE/jdk/calls.log")
  [ "$n" -eq "$2" ]
}
java_lacks_unexpected() { [ ! -f "$CASE/jdk/calls.log" ] || ! grep -q UNEXPECTED "$CASE/jdk/calls.log"; }
sbt_count() { calls_count '^sbt ' "$1"; }
no_package() { [ ! -e "$EV/package" ]; }
no_receipt() { no_file_named "$CASE" handoff-receipt.txt; }
marker() { out_has "^::step:: package-binding $1\$"; }   # marker <step STATUS detail regex>
sha_is() { [ -f "$1" ] && same_sha "$1" "$2"; }
fixtures_unchanged() {
  sha_is "$BND_FX/render-input.json" "$BND_FX_SHA_INPUT" && sha_is "$BND_FX/binding.json" "$BND_FX_SHA_BINDING" &&
    sha_is "$BND_FX/binding-extra-lf.json" "$BND_FX_SHA_EXTRA_LF"
}
p7_clean() { [ -z "$("${H_GIT[@]}" -C "$1" status --porcelain=v1 --untracked-files=all)" ]; }
receipt_last() { # no package or run file is newer than the receipt (the run log files are appended last)
  [ -f "$EV/package/handoff-receipt.txt" ] &&
    [ -z "$(find "$EV" -type f -newer "$EV/package/handoff-receipt.txt" ! -name EVIDENCE.txt ! -name steps.log -print)" ]
}
tar_member_is() { # tar_member_is <archive> <sha>: exactly one member binding.json with those bytes (GNU tar, independent of Python)
  [ "$(tar -tf "$1")" = binding.json ] && [ "$(tar -xOf "$1" binding.json | sha256sum | cut -d' ' -f1)" = "$2" ]
}
cp_file_is_valid() { [ "$(cat "$EV/classpath/sbt.stdout")" = "$BND_VALID_CP" ] && [ "$(wc -l <"$EV/classpath/sbt.stdout")" -eq 1 ]; }
java_cp_all_valid() { [ -f "$CASE/jdk/cp.log" ] && [ -z "$(grep -v -x -F -- "$BND_VALID_CP" "$CASE/jdk/cp.log")" ]; }
java_env_clean() { [ -f "$CASE/jdk/env.log" ] && ! grep -q '^ENV-NAME ' "$CASE/jdk/env.log"; }
render_input_is_binding_input() { # the derived render input is binding_input re-serialized, nothing else
  python3 -I -B -c '
import json, sys
doc = json.load(open(sys.argv[1], encoding="utf-8"))
want = (json.dumps(doc[sys.argv[3]]["binding_input"], ensure_ascii=False, indent=2, separators=(",", ": ")) + "\n").encode()
sys.exit(0 if open(sys.argv[2], "rb").read() == want else 1)' "$1" "$2" "$3"
}

# the common "stopped before java" postconditions of a classpath failure
bnd_cp_refused() { # bnd_cp_refused <exit> <REASON or marker regex>
  h_expect "exit $1" rc_is "$1"
  h_expect "java never invoked (no call log)" java_never
  h_expect "no package directory" no_package
  h_expect "no handoff receipt" no_receipt
  h_expect "exactly one sbt call" sbt_count 1
  h_expect "sbt ran in the P7 checkout" f_has "$CASE/stub/cwd.log" "^CWD $BP7\$"
  h_expect "classpath FAIL marker says java-not-invoked" marker "classpath FAIL .*java-not-invoked"
  h_expect "stopped for: $2" out_has "$2"
  h_expect "no p7-recheck or java step started" out_lacks '::step:: package-binding (p7-recheck|java) START'
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
}

# the common postconditions of a stop at or before verify (no package)
bnd_stopped_before_package() { # bnd_stopped_before_package <exit>
  h_expect "exit $1" rc_is "$1"
  h_expect "no package directory" no_package
  h_expect "no handoff receipt" no_receipt
  h_expect "no HANDOFF_READY line" out_lacks '^HANDOFF_READY'
  h_expect "no unexpected java call" java_lacks_unexpected
}

# the common postconditions of a stop at read-back (package exists, no receipt)
bnd_stopped_at_readback() { # bnd_stopped_at_readback <marker detail regex>
  h_expect "exit 1" rc_is 1
  h_expect "readback FAIL marker: $1" marker "readback FAIL $1"
  h_expect "the package directory exists (the failure is after the package step)" test -d "$EV/package"
  h_expect "no handoff receipt" no_receipt
  h_expect "no receipt step started" out_lacks '::step:: package-binding receipt START'
  h_expect "no HANDOFF_READY line" out_lacks '^HANDOFF_READY'
  h_expect "no render call (never re-rendered)" java_count ' render ' 0
}

bnd_lib_extract() { # bnd_lib_extract <tar kind> [expected sha override]: archive-extract on a crafted archive
  python3 -I -B "$H_LIB/bnd_fixture.py" tar "$1" "$BND_FX/binding.json" "$CASE/a.tar"
  local sha
  sha=${2:-$(sha_of "$CASE/a.tar")}
  h_run "$CASE" sh -c 'exec python3 -I -B "$1" archive-extract --archive "$2" --expect-archive-sha256 "$3" >"$4"' \
    _ "$BND_PY" "$CASE/a.tar" "$sha" "$CASE/member.out"
}
bnd_lib_refused() { # bnd_lib_refused <exit> <REASON regex>
  h_expect "exit $1" rc_is "$1"
  h_expect "REASON=$2 on stderr" out_has "^REASON=$2\$"
  h_expect "nothing on stdout (no member bytes)" test ! -s "$CASE/member.out"
}

binding_cases() {
  local v d rid
  printf -- '--- BND cases (package-binding.sh, binding_package.py; stub sbt and stub JVM)\n'
  h_case BND-00 "setup: minimal script repository, synthetic P12 side commits, stand-in P7 checkout; the P7 fixture copies carry the pinned SHA-256 values"
  h_expect "setup succeeded" bnd_setup
  h_expect "P7 fixtures match the pinned SHA-256 values (render-input 3f76, binding 9e8b, extra-LF af3f)" fixtures_unchanged
  h_expect "the extra-LF fixture is the valid binding plus one LF" cmp -s "$BND_FX/binding-extra-lf.json" <(cat "$BND_FX/binding.json"; printf '\n')
  h_expect "the code under test in the sandbox equals this checkout's candidate" diff -r -q "$H_ROOT/scripts" "$BND_ROOT/scripts"
  RC=0
  h_end

  # ---------------------------------------------------------------- positive controls
  bnd_case BND-01 "control --binding (P7 binding.json, 898 B): HANDOFF_READY; receipt last; tar member, standalone and read-back equal the fixture; java = -version + 2 verify; classpath = sbt stdout exactly"
  bnd_run_binding "$BND_FX/binding.json"
  h_expect "exit 0" rc_is 0
  h_expect "HANDOFF_READY line" out_has '^HANDOFF_READY package='
  h_expect "receipt first line HANDOFF_READY" test "$(head -n 1 "$EV/package/handoff-receipt.txt" 2>/dev/null)" = HANDOFF_READY
  h_expect "receipt binding-sha256 = fixture" f_has "$EV/package/handoff-receipt.txt" "^binding-sha256: sha256:$BND_FX_SHA_BINDING\$"
  h_expect "receipt binding-bytes 898" f_has "$EV/package/handoff-receipt.txt" '^binding-bytes: 898$'
  h_expect "receipt is the last package/run file written" receipt_last
  h_expect "standalone copy = fixture bytes" sha_is "$EV/package/binding.json" "$BND_FX_SHA_BINDING"
  h_expect "tar holds exactly binding.json = fixture bytes (GNU tar)" tar_member_is "$EV/package/binding-package.tar" "$BND_FX_SHA_BINDING"
  h_expect "read-back copy = fixture bytes" sha_is "$EV/readback/binding.json" "$BND_FX_SHA_BINDING"
  h_expect "manifest member sha256" json_is "$EV/package/binding-package-manifest.json" member.sha256 "\"sha256:$BND_FX_SHA_BINDING\""
  h_expect "manifest label LOCAL_FIXTURE" json_is "$EV/package/binding-package-manifest.json" label '"LOCAL_FIXTURE"'
  h_expect "no versionId anywhere in the package" tree_lacks_fixed "$EV/package" versionId
  h_expect "java: exactly 3 calls" java_count '^java ' 3
  h_expect "java: one -version" java_count '^java -version$' 1
  h_expect "java: verify of inputs/binding.json" java_count " verify $EV/inputs/binding.json\$" 1
  h_expect "java: verify of readback/binding.json" java_count " verify $EV/readback/binding.json\$" 1
  h_expect "java: no render" java_count ' render ' 0
  h_expect "classpath file = the sbt stdout line exactly" cp_file_is_valid
  h_expect "java -cp argument = the classpath line" java_cp_all_valid
  h_expect "java saw no SCHOLARCHAIN_* or *JAVA*OPTIONS variable" java_env_clean
  h_expect "one sbt call, working directory = P7 checkout" f_has "$CASE/stub/cwd.log" "^CWD $BND_P7\$"
  h_expect "exactly one sbt call" sbt_count 1
  h_expect "P7 checkout still clean" p7_clean "$BND_P7"
  h_expect "fixtures unchanged" fixtures_unchanged
  h_end

  bnd_case BND-02 "control --input (P7 render-input.json): render once, then 2 verify; the rendered bytes equal the P7 binding.json (898 B, 9e8b)"
  bnd_run_input "$BND_FX/render-input.json"
  h_expect "exit 0" rc_is 0
  h_expect "rendered candidate = P7 binding.json" sha_is "$EV/render/binding.json" "$BND_FX_SHA_BINDING"
  h_expect "receipt binding-sha256 = P7 binding.json" f_has "$EV/package/handoff-receipt.txt" "^binding-sha256: sha256:$BND_FX_SHA_BINDING\$"
  h_expect "input copy = render-input fixture" sha_is "$EV/inputs/render-input.json" "$BND_FX_SHA_INPUT"
  h_expect "java: one render" java_count " render $EV/inputs/render-input.json $EV/render/binding.json\$" 1
  h_expect "java: two verify" java_count ' verify ' 2
  h_expect "java: 4 calls" java_count '^java ' 4
  h_end

  bnd_case BND-03 "control --p12-preview, explicit target v1/researcher-profile-v1 (not the first key): pinned blob recorded, render input = binding_input re-serialized, locator from the entry"
  bnd_run_p12 ok
  h_expect "exit 0" rc_is 0
  h_expect "receipt p12-revision" f_has "$EV/package/handoff-receipt.txt" "^p12-revision: $(bnd_rev ok)\$"
  h_expect "receipt p12-blob = Git blob ID of the preview" f_has "$EV/package/handoff-receipt.txt" "^p12-blob: $(cat "$H_WORK/bnd-p12/ok.blob")\$"
  h_expect "receipt release-id v1" f_has "$EV/package/handoff-receipt.txt" '^release-id: v1$'
  h_expect "receipt logical-index researcher-profile-v1" f_has "$EV/package/handoff-receipt.txt" '^logical-index: researcher-profile-v1$'
  h_expect "receipt locator-key from the selected entry" f_has "$EV/package/handoff-receipt.txt" '^locator-key: sc-example/vector-index-bindings/v2/bucket=example-sc-vectors/index=ix-test1v1rp/binding\.json$'
  h_expect "receipt locator-bucket from the selected entry" f_has "$EV/package/handoff-receipt.txt" '^locator-bucket: example-sc-semantic-context$'
  h_expect "render input = binding_input of the selected key, re-serialized" render_input_is_binding_input "$H_WORK/bnd-p12/ok.json" "$EV/inputs/render-input.json" "$BND_TARGET"
  h_expect "manifest label LOCAL_PREVIEW" json_is "$EV/package/binding-package-manifest.json" label '"LOCAL_PREVIEW"'
  h_expect "manifest p12.target" json_is "$EV/package/binding-package-manifest.json" p12.target "\"$BND_TARGET\""
  h_end

  bnd_case BND-04 "sbt stderr noise (classpath-looking text before and after) does not reach the classpath: sbt.stdout is the one line, the noise is in sbt.stderr only, java -cp is the line" noise
  bnd_run_binding "$BND_FX/binding.json"
  h_expect "exit 0" rc_is 0
  h_expect "classpath file = the stdout line exactly" cp_file_is_valid
  h_expect "noise kept in sbt.stderr" f_has "$EV/classpath/sbt.stderr" 'noise-from-stderr_3-9\.9\.9\.jar'
  h_expect "noise absent from the classpath file" f_lacks "$EV/classpath/sbt.stdout" 'noise'
  h_expect "java -cp argument = the classpath line" java_cp_all_valid
  h_expect "noise absent from every java argument" f_lacks "$CASE/jdk/calls.log" 'noise'
  h_end

  # ---------------------------------------------------------------- 1. classpath failures
  bnd_case BND-10 "sbt exits 1 while printing a VALID classpath: exit 1, sbt's own status decides first (classpath rule never run), java never invoked" valid 1
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 'classpath FAIL sbt-exit=1 java-not-invoked'
  h_expect "the classpath validator never ran (no classpath.facts)" is_absent "$EV/facts/classpath.facts"
  h_expect "sbt.exit records 1" f_has "$EV/classpath/sbt.exit" '^1$'
  h_end

  bnd_case BND-11 "sbt exits 124 (timeout): exit 124, java never invoked" empty 124
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 124 'classpath FAIL sbt-exit=124 java-not-invoked'
  h_end

  bnd_case BND-12 "sbt exits 0 with EMPTY stdout: refused CLASSPATH_EMPTY, java never invoked" empty
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_EMPTY$'
  h_end

  bnd_case BND-13 "sbt exits 0 with whitespace-only stdout: refused CLASSPATH_EMPTY, java never invoked" blank
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_EMPTY$'
  h_end

  bnd_case BND-14 "classpath shape: two lines: refused CLASSPATH_NOT_ONE_LINE, java never invoked" two-lines
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_NOT_ONE_LINE$'
  h_end

  bnd_case BND-15 "classpath shape: a relative entry: refused CLASSPATH_NOT_ABSOLUTE, java never invoked" relative
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_NOT_ABSOLUTE$'
  h_end

  bnd_case BND-16 "classpath shape: a missing entry: refused CLASSPATH_ENTRY_MISSING, java never invoked" missing
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_ENTRY_MISSING$'
  h_end

  bnd_case BND-17 "classpath shape: a symbolic-link jar entry: refused CLASSPATH_ENTRY_SYMLINK, java never invoked" symlink
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_ENTRY_SYMLINK$'
  h_end

  bnd_case BND-18 "classpath shape: a third in-checkout class directory (modules/rag): refused CLASSPATH_CHECKOUT_ENTRIES, java never invoked" extra-dir
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_CHECKOUT_ENTRIES$'
  h_end

  bnd_case BND-19 "classpath shape: storage classes under target/scala-2.12: refused CLASSPATH_CHECKOUT_ENTRIES, java never invoked" scala2-dir
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_CHECKOUT_ENTRIES$'
  h_end

  bnd_case BND-20 "classpath shape: an entry under <checkout>/.variants/ (core212): refused SCALA_BOUNDARY, java never invoked" variants
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=SCALA_BOUNDARY$'
  h_end

  bnd_case BND-21 "classpath shape: a _2.12 jar: refused SCALA_BOUNDARY, java never invoked" jar212
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=SCALA_BOUNDARY$'
  h_end

  bnd_case BND-22 "a valid classpath printed on sbt STDERR only, stdout empty: refused CLASSPATH_EMPTY (stderr is never captured into the classpath), java never invoked" stderr-only
  bnd_run_binding "$BND_FX/binding.json"
  bnd_cp_refused 1 '^REASON=CLASSPATH_EMPTY$'
  h_expect "the classpath text is in sbt.stderr" f_has "$EV/classpath/sbt.stderr" 'scala3-library_3-3\.3\.4\.jar'
  h_expect "sbt.stdout is empty" test ! -s "$EV/classpath/sbt.stdout"
  h_end

  bnd_case BND-23 "sbt leaves an untracked file in the P7 checkout: p7-recheck refuses (exit 4) before java" dirty-after
  BP7=$(bnd_p7_copy)
  h_env BSBT_P7 "$BP7"
  bnd_run_binding "$BND_FX/binding.json"
  h_expect "exit 4" rc_is 4
  h_expect "p7-recheck FAIL p7-tree-dirty" marker 'p7-recheck FAIL p7-tree-dirty'
  h_expect "java never invoked" java_never
  h_expect "no package directory" no_package
  h_expect "no receipt" no_receipt
  h_end

  # ---------------------------------------------------------------- 2. P7 exit handling
  for v in 2 3 4 5; do
    bnd_case "BND-3$((v - 2))" "P7 render exits $v (--input): exit 1, p7-exit=$v marker, render called once, no verify, no re-render, input bytes unchanged, no package, no receipt"
    bnd_java RENDER_EXIT "$v"
    bnd_run_input "$BND_FX/render-input.json"
    bnd_stopped_before_package 1
    h_expect "render FAIL p7-exit=$v" marker "render FAIL p7-exit=$v"
    h_expect "cli/render.exit records $v" f_has "$EV/cli/render.exit" "^$v\$"
    h_expect "render called exactly once" java_count ' render ' 1
    h_expect "verify never called" java_count ' verify ' 0
    h_expect "no rendered candidate left" is_absent "$EV/render/binding.json"
    h_expect "input copy bytes unchanged" sha_is "$EV/inputs/render-input.json" "$BND_FX_SHA_INPUT"
    h_expect "fixtures unchanged" fixtures_unchanged
    h_end
  done

  bnd_case BND-34 "P7 verify exits 3 on the INITIAL check (--binding): exit 1, p7-exit=3, one verify, no render, candidate bytes unchanged, no package, no receipt"
  bnd_java VERIFY_EXIT_INITIAL 3
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_before_package 1
  h_expect "verify FAIL p7-exit=3" marker 'verify FAIL p7-exit=3'
  h_expect "verify called once" java_count ' verify ' 1
  h_expect "no render" java_count ' render ' 0
  h_expect "candidate copy bytes unchanged" sha_is "$EV/inputs/binding.json" "$BND_FX_SHA_BINDING"
  h_end

  bnd_case BND-35 "P7 verify exits 3 on the READ-BACK copy only: exit 1, readback FAIL p7-exit=3, no receipt, package bytes unchanged, no re-render"
  bnd_java VERIFY_EXIT_READBACK 3
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_at_readback 'p7-exit=3'
  h_expect "verify called twice (initial + read-back)" java_count ' verify ' 2
  h_expect "standalone copy unchanged" sha_is "$EV/package/binding.json" "$BND_FX_SHA_BINDING"
  h_expect "read-back copy unchanged" sha_is "$EV/readback/binding.json" "$BND_FX_SHA_BINDING"
  h_expect "tar member unchanged" tar_member_is "$EV/package/binding-package.tar" "$BND_FX_SHA_BINDING"
  h_end

  bnd_case BND-36 "stub verify reports bytes= one more than the real length: refused digest-mismatch at verify, no package"
  bnd_java VERIFY_LIE_INITIAL bytes
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_before_package 1
  h_expect "verify FAIL digest-mismatch" marker 'verify FAIL digest-mismatch'
  h_end

  bnd_case BND-37 "stub verify reports a sha256: that is not the real digest: refused digest-mismatch at verify, no package"
  bnd_java VERIFY_LIE_INITIAL sha
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_before_package 1
  h_expect "verify FAIL digest-mismatch" marker 'verify FAIL digest-mismatch'
  h_end

  bnd_case BND-38 "stub READ-BACK verify reports a wrong sha256: refused digest-mismatch at readback, no receipt"
  bnd_java VERIFY_LIE_READBACK sha
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_at_readback 'digest-mismatch'
  h_end

  bnd_case BND-39 "stub render reports a digest that differs from the bytes it wrote (--input): refused, no package"
  bnd_java RENDER_LIE sha
  bnd_run_input "$BND_FX/render-input.json"
  bnd_stopped_before_package 1
  h_expect "verify FAIL render-verify-mismatch" marker 'verify FAIL render-verify-mismatch'
  h_end

  # ---------------------------------------------------------------- 4. invalid binding (real P7 bytes)
  bnd_case BND-40 "the committed P7 extra-LF binding (899 B, af3f) via --binding, faithful stub verify: exit 3 from P7, run exit 1, bytes packaged as-is never normalized, no package, no receipt"
  bnd_run_binding "$BND_FX/binding-extra-lf.json"
  bnd_stopped_before_package 1
  h_expect "verify FAIL p7-exit=3" marker 'verify FAIL p7-exit=3'
  h_expect "P7 INVALID reason kept in cli/verify.stderr" f_has "$EV/cli/verify.stderr" 'not the canonical rendering'
  h_expect "candidate copy = extra-LF bytes (not normalized)" sha_is "$EV/inputs/binding.json" "$BND_FX_SHA_EXTRA_LF"
  h_expect "verify called once, no render" java_count ' verify ' 1
  h_expect "no render" java_count ' render ' 0
  h_expect "no file holding the canonical bytes was produced" test -z "$(find "$EV" -type f -exec sha256sum {} + | grep -F "$BND_FX_SHA_BINDING")"
  h_end

  # ---------------------------------------------------------------- 3. packaged-copy verification
  bnd_case BND-41 "hook at read-back verify changes one byte of the read-back copy (report keeps the old digest): cmp refuses, no receipt"
  bnd_java TAMPER_READBACK readback-file
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_at_readback 'cmp-differs'
  h_expect "the hook fired" f_has "$CASE/jdk/tamper.log" 'TAMPERED .*/readback/binding\.json$'
  h_end

  bnd_case BND-42 "hook at read-back verify changes one byte of the packaged archive: the read-back manifest check refuses, no receipt"
  bnd_java TAMPER_READBACK archive
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_at_readback '(manifest-readback-refused|package-changed)'
  h_expect "the hook fired" f_has "$CASE/jdk/tamper.log" 'TAMPERED .*/package/binding-package\.tar$'
  h_end

  bnd_case BND-43 "hook at read-back verify changes one byte of the standalone copy: cmp refuses, no receipt"
  bnd_java TAMPER_READBACK standalone
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_at_readback 'cmp-differs'
  h_end

  bnd_case BND-44 "the archive is replaced between packaging and read-back by a well-formed archive of other canonical bytes (python3 hook): extraction refuses on the digest, read-back verify never runs, no receipt"
  cp -- "$H_LIB/stubs/python3-tamper" "$CASE/stub/python3"
  chmod 700 "$CASE/stub/python3"
  printf '%s' "$H_LIB/bnd_fixture.py" >"$CASE/stub/bnd_fixture.path"
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_at_readback 'extract-refused rc=1'
  h_expect "the hook fired once" calls_count_file "$CASE/stub/tamper.log" '^TAMPERED ' 1
  h_expect "ARCHIVE_DIGEST_MISMATCH reported" out_has '^REASON=ARCHIVE_DIGEST_MISMATCH$'
  h_expect "read-back verify never ran (one verify)" java_count ' verify ' 1
  h_expect "no read-back file kept" is_absent "$EV/readback/binding.json"
  h_end

  bnd_case BND-50 "binding_package.py archive-extract, control: the canonical archive gives the member bytes, exit 0"
  bnd_lib_extract canonical
  h_expect "exit 0" rc_is 0
  h_expect "stdout = member bytes" sha_is "$CASE/member.out" "$BND_FX_SHA_BINDING"
  h_end

  for d in "51 wrong-name ARCHIVE_MEMBER_NAME" "52 extra-member ARCHIVE_MEMBERS" "53 symlink ARCHIVE_MEMBER_TYPE" \
    "54 hardlink ARCHIVE_MEMBER_TYPE" "55 directory ARCHIVE_MEMBER_TYPE" "56 fifo ARCHIVE_MEMBER_TYPE" \
    "57 header-mtime ARCHIVE_MEMBER_HEADER" "58 header-mode ARCHIVE_MEMBER_HEADER" "59 pax ARCHIVE_[A-Z_]+" \
    "60 traversal ARCHIVE_MEMBER_NAME" "61 gnu-format ARCHIVE_NOT_USTAR"; do
    read -r v rid reason <<<"$d"
    h_case "BND-$v" "binding_package.py archive-extract refuses a $rid archive (exit 4, $reason, no bytes on stdout)"
    bnd_lib_extract "$rid"
    bnd_lib_refused 4 "$reason"
    h_end
  done

  h_case BND-62 "binding_package.py archive-extract refuses a canonical archive whose SHA-256 is not the recorded one (exit 1, ARCHIVE_DIGEST_MISMATCH)"
  bnd_lib_extract canonical "$(printf '0%.0s' {1..64})"
  bnd_lib_refused 1 ARCHIVE_DIGEST_MISMATCH
  h_end

  # ---------------------------------------------------------------- 5. P12 mode
  bnd_case BND-70 "P12: target key v2/researcher-profile-v1 not in the preview: exit 4 TARGET_NOT_FOUND, no sbt, no java"
  bnd_run_p12 ok "" v2/researcher-profile-v1
  bnd_stopped_before_package 4
  h_expect "REASON=TARGET_NOT_FOUND" out_has '^REASON=TARGET_NOT_FOUND$'
  h_expect "inputs FAIL p12-target-refused" marker 'inputs FAIL p12-target-refused'
  h_expect "no sbt call" sbt_count 0
  h_expect "java never invoked" java_never
  h_end

  bnd_case BND-71 "P12: a preview copy differing from the pinned blob by one trailing space: exit 4 p12-preview-not-pinned, no sbt, no java"
  { cat "$H_WORK/bnd-p12/ok.json"; printf ' '; } >"$CASE/preview-tampered.json"
  bnd_run_p12 ok "$CASE/preview-tampered.json"
  bnd_stopped_before_package 4
  h_expect "inputs FAIL p12-preview-not-pinned" marker 'inputs FAIL p12-preview-not-pinned'
  h_expect "no sbt call" sbt_count 0
  h_expect "java never invoked" java_never
  h_end

  for d in "72 rid-mismatch TARGET_MISMATCH binding_input.releaseId=v0 under key v1/..." \
    "73 lidx-mismatch TARGET_MISMATCH binding_input.logicalIndex differs from the key" \
    "74 locator-key LOCATOR_MISMATCH binding.key names another index" \
    "75 relative-key LOCATOR_MISMATCH binding.relative_key names another index" \
    "76 namespace LOCATOR_MISMATCH binding.namespace_prefix is v1/" \
    "77 unknown-entry-key UNKNOWN_KEY an unknown key in the entry" \
    "78 unknown-binding-key UNKNOWN_KEY an unknown key in the entry's binding object" \
    "79 extra-wire-field BINDING_INPUT_FIELDS a 16th binding_input field"; do
    read -r v rid reason desc <<<"$d"
    bnd_case "BND-$v" "P12 (pinned preview, $rid): $desc: exit 4 $reason, no sbt, no java, no package"
    bnd_run_p12 "$rid"
    bnd_stopped_before_package 4
    h_expect "pinned blob accepted first (not a pin failure)" out_lacks 'p12-preview-not-pinned'
    h_expect "REASON=$reason" out_has "^REASON=$reason\$"
    h_expect "inputs FAIL p12-target-refused" marker 'inputs FAIL p12-target-refused'
    h_expect "no sbt call" sbt_count 0
    h_expect "java never invoked" java_never
    h_end
  done

  bnd_case BND-80 "P12: --target omitted: usage (exit 2), no run directory, no sbt, no java (there is no default selection)"
  h_run "$CASE" env SCHOLARCHAIN_JAVA_HOME="$CASE/jdk" bash "$BND_S" --evidence-dir "$EV" --p7-checkout "$BND_P7" \
    --p7-revision "$BND_P7_HEAD" --p12-preview "$H_WORK/bnd-p12/ok.json" --p12-revision "$(bnd_rev ok)"
  h_expect "exit 2" rc_is 2
  h_expect "usage names --target" out_has 'needs --p12-revision and --target'
  h_expect "no run directory" is_absent "$EV"
  h_expect "no sbt call" sbt_count 0
  h_expect "java never invoked" java_never
  h_end

  bnd_case BND-81 "P12: a --p12-revision that is not in the object store: exit 4 p12-revision-unknown, no sbt"
  bnd_run "$BND_P7_HEAD" --p12-preview "$H_WORK/bnd-p12/ok.json" --p12-revision "$(printf 'ab%.0s' {1..20})" --target "$BND_TARGET"
  bnd_stopped_before_package 4
  h_expect "inputs FAIL p12-revision-unknown" marker 'inputs FAIL p12-revision-unknown'
  h_expect "no sbt call" sbt_count 0
  h_end

  bnd_case BND-82 "P12: P7 renders a binding whose releaseId (v0) is not the selected target: the locator/target check refuses (exit 4), no package"
  bnd_java RENDER_SET_RELEASE v0
  bnd_run_p12 ok
  bnd_stopped_before_package 4
  h_expect "REASON=TARGET_MISMATCH" out_has '^REASON=TARGET_MISMATCH$'
  h_expect "locator FAIL locator-refused" marker 'locator FAIL locator-refused'
  h_end

  # ---------------------------------------------------------------- 6. P7 checkout gates
  bnd_case BND-90 "P7 checkout HEAD is not --p7-revision (the pinned 5a410da against the stand-in): exit 4 wrong-revision, no sbt, no java"
  bnd_run "$BND_PINNED_P7" --binding "$BND_FX/binding.json" --locator-bucket "$BND_LOC_BUCKET" --locator-key "$BND_LOC_KEY" --label LOCAL_FIXTURE
  bnd_stopped_before_package 4
  h_expect "p7-checkout FAIL wrong-revision" marker "p7-checkout FAIL wrong-revision head=$BND_P7_HEAD"
  h_expect "no sbt call" sbt_count 0
  h_expect "java never invoked" java_never
  h_end

  bnd_case BND-91 "P7 checkout with an untracked file: exit 4 p7-tree-dirty, no sbt, no java"
  BP7=$(bnd_p7_copy)
  h_env BSBT_P7 "$BP7"
  printf 'untracked\n' >"$BP7/sc-bnd-untracked.txt"
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_before_package 4
  h_expect "p7-checkout FAIL p7-tree-dirty" marker 'p7-checkout FAIL p7-tree-dirty'
  h_expect "no sbt call" sbt_count 0
  h_expect "java never invoked" java_never
  h_end

  bnd_case BND-92 "P7 checkout with a modified tracked file: exit 4 p7-tree-dirty, no sbt, no java"
  BP7=$(bnd_p7_copy)
  h_env BSBT_P7 "$BP7"
  printf '// changed\n' >>"$BP7/build.sbt"
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_before_package 4
  h_expect "p7-checkout FAIL p7-tree-dirty" marker 'p7-checkout FAIL p7-tree-dirty'
  h_expect "no sbt call" sbt_count 0
  h_expect "java never invoked" java_never
  h_end

  bnd_case BND-93 "--p7-checkout is a subdirectory of the P7 work tree: exit 4 not-toplevel, no sbt"
  BP7=$BND_P7/modules
  bnd_run_binding "$BND_FX/binding.json"
  bnd_stopped_before_package 4
  h_expect "p7-checkout FAIL not-toplevel" marker 'p7-checkout FAIL not-toplevel'
  h_expect "no sbt call" sbt_count 0
  h_end
}

calls_count_file() { # calls_count_file <file> <regex> <n>
  local n=0
  [ -f "$1" ] && n=$(grep -E -c -- "$2" "$1")
  [ "$n" -eq "$3" ]
}
