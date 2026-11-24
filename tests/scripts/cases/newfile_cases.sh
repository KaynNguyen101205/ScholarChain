# shellcheck shell=bash
# N-4 cases (WO-P13-T1R3). Owner: test-engineer. Code under test: scripts/lib/new_file.py and
# sc__new_file, sc_copy_new, sc_retry_read_to in scripts/lib/common.sh (owner infra-engineer).
# NF-Pnn: new_file.py run directly (tests/scripts/newfile_test.py). NF-Snn: the common.sh
# functions, called through tests/scripts/lib/common_probe.sh against the disposable clone, in
# the env -i sandbox. Every destination lives in the case directory, outside every repository.

nf_probe() { h_run "$CASE" bash "$H_LIB/common_probe.sh" "$CLONE" "$@"; }
probe_rc() { rc_is 0 && out_has "^rc=$1\$"; }
mtime_of() { stat -c %Y -- "$1"; }

newfile_cases() {
  local d rc HERE_T
  HERE_T=$(cd "$H_LIB/.." && pwd -P)
  printf -- '--- new_file.py direct cases (python3 -I -B tests/scripts/newfile_test.py)\n'
  d=$H_WORK/newfile
  mkdir -p "$d/home" "$d/tmp" "$d/cases"
  rc=0
  timeout -k 10 300 env -i PATH=/usr/bin:/bin HOME="$d/home" TMPDIR="$d/tmp" \
    python3 -I -B "$HERE_T/newfile_test.py" "$CLONE" "$d/cases" >"$d/out" 2>&1 || rc=$?
  cat "$d/out"
  grep -E '^(PASS|FAIL) ' "$d/out" >>"$H_RESULTS"
  if [ "$rc" -ne 0 ] && ! grep -q '^FAIL ' "$d/out"; then
    printf 'FAIL NF-RUNNER newfile_test.py exited %s without a FAIL line\n' "$rc" | tee -a "$H_RESULTS"
  fi
  grep -q -E '^NEWFILE pass=[0-9]+ fail=[0-9]+$' "$d/out" ||
    printf 'FAIL NF-SUMMARY newfile_test.py did not reach its summary line\n' | tee -a "$H_RESULTS"

  printf -- '--- common.sh N-4 cases (sc__new_file, sc_copy_new, sc_retry_read_to)\n'

  h_case NF-S01 "sc__new_file with a 2 s bound and a slow source: exit 124 and no partial file left"
  nf_probe new-file-timeout 2 "$CASE/dest" 6
  h_expect "rc=124" probe_rc 124
  h_expect "no file left" is_absent "$CASE/dest"
  h_end

  h_case NF-S02 "sc_copy_new onto an existing file: non-zero, the existing file intact"
  printf 'source\n' >"$CASE/src"
  printf 'pre-existing\n' >"$CASE/dest"
  nf_probe copy-new "$CASE/src" "$CASE/dest"
  h_expect "rc=1" probe_rc 1
  h_expect "existing bytes intact" test "$(cat "$CASE/dest")" = pre-existing
  h_end

  h_case NF-S03 "sc_copy_new onto a link to a file and onto a dangling link: non-zero, links and targets untouched"
  printf 'source\n' >"$CASE/src"
  printf 'target\n' >"$CASE/target"
  ln -s -- "$CASE/target" "$CASE/dest"
  ln -s -- "$CASE/planted" "$CASE/dest2"
  nf_probe copy-new "$CASE/src" "$CASE/dest"
  h_expect "link to a file: rc=1" probe_rc 1
  nf_probe copy-new "$CASE/src" "$CASE/dest2"
  h_expect "dangling link: rc=1" probe_rc 1
  h_expect "target intact" test "$(cat "$CASE/target")" = target
  h_expect "link intact" test -L "$CASE/dest"
  h_expect "dangling link target not created" is_absent "$CASE/planted"
  h_end

  h_case NF-S04 "sc_copy_new removes nothing it did not create: a helper failure (exit 1, 4, 124, 137, 143) after a foreign file appeared at DEST leaves that file intact"
  printf 'source\n' >"$CASE/src"
  for rc in 1 4 124 137 143; do
    nf_probe copy-new-helper-fails "$rc" "$CASE/src" "$CASE/dest-$rc"
    h_expect "helper exit $rc: sc_copy_new returns 1" probe_rc 1
    h_expect "helper exit $rc: the foreign file is intact" test "$(cat "$CASE/dest-$rc" 2>/dev/null)" = "foreign bytes, not created by sc_copy_new"
  done
  h_end

  h_case NF-S05 "sc_copy_new with an unreadable source: non-zero, and the file it created is removed"
  nf_probe copy-new "$CASE/missing-src" "$CASE/dest"
  h_expect "rc=1" probe_rc 1
  h_expect "no destination left" is_absent "$CASE/dest"
  h_end

  h_case NF-S06 "sc_copy_new --keep-times: exit 0, exact bytes, mode 600, source mtime"
  printf 'source bytes\n' >"$CASE/src"
  touch -d '2001-09-09 01:46:40' -- "$CASE/src"
  nf_probe copy-new "$CASE/src" "$CASE/dest" --keep-times
  h_expect "rc=0" probe_rc 0
  h_expect "bytes equal" cmp -s -- "$CASE/src" "$CASE/dest"
  h_expect "mode 600" test "$(stat -c %a -- "$CASE/dest" 2>/dev/null)" = 600
  h_expect "mtime copied" test "$(mtime_of "$CASE/dest" 2>/dev/null)" = "$(mtime_of "$CASE/src")"
  h_end

  h_case NF-S07 "sc_retry_read_to with a foreign <out>.attempt-1 already present: non-zero, the foreign file intact, no <out>"
  printf 'foreign attempt\n' >"$CASE/out.lst.attempt-1"
  printf 'read output\n' >"$CASE/src"
  nf_probe retry-read-to "$CASE/out.lst" 30 cat -- "$CASE/src"
  h_expect "rc=1" probe_rc 1
  h_expect "foreign attempt file intact" test "$(cat "$CASE/out.lst.attempt-1")" = "foreign attempt"
  h_expect "no output file" is_absent "$CASE/out.lst"
  h_end

  h_case NF-S08 "sc_retry_read_to with an existing <out>: non-zero, <out> intact"
  printf 'pre-existing\n' >"$CASE/out.lst"
  printf 'read output\n' >"$CASE/src"
  nf_probe retry-read-to "$CASE/out.lst" 30 cat -- "$CASE/src"
  h_expect "rc=1" probe_rc 1
  h_expect "existing bytes intact" test "$(cat "$CASE/out.lst")" = pre-existing
  h_end

  h_case NF-S09 "sc_retry_read_to whose read times out: exit 124, no <out> and no attempt file left"
  nf_probe retry-read-to "$CASE/out.lst" 1 sleep 5
  h_expect "rc=124" probe_rc 124
  h_expect "no output file" is_absent "$CASE/out.lst"
  h_expect "no attempt file" is_absent "$CASE/out.lst.attempt-1"
  h_end

  h_case NF-S10 "sc_retry_read_to success: exit 0, exact bytes in <out>, no attempt file left"
  printf 'read output\n' >"$CASE/src"
  nf_probe retry-read-to "$CASE/out.lst" 30 cat -- "$CASE/src"
  h_expect "rc=0" probe_rc 0
  h_expect "bytes equal" cmp -s -- "$CASE/src" "$CASE/out.lst"
  h_expect "no attempt file" is_absent "$CASE/out.lst.attempt-1"
  h_end
}
