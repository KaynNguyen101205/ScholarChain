# shellcheck shell=bash
# smoke-test.sh cases (WO-P13-T1 item 3) against tests/scripts/lib/p10_stub_server.py, a loopback
# emulation of the P10 routes cited in record 006 section 5. The stub binds 127.0.0.1 on ephemeral
# ports. A stub pass proves the script's decisions, not the P10 services.

smoke_start() { # smoke_start <scenario>: starts the stub server and writes a mode-600 auth file
  SRV_TOKEN=sc-test-$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')
  (umask 077 && printf '%s\n' "$SRV_TOKEN" >"$CASE/token" && printf 'Authorization: Bearer %s\n' "$SRV_TOKEN" >"$CASE/auth.header")
  timeout -k 5 600 env -i PATH=/usr/bin:/bin HOME="$CASE/home" TMPDIR="$CASE/tmp" \
    python3 -I -B "$H_LIB/p10_stub_server.py" --scenario "$1" --token-file "$CASE/token" \
    --ports-file "$CASE/ports" --log "$CASE/server.log" >"$CASE/server.out" 2>&1 &
  SRV_PID=$!
  local i
  for i in $(seq 1 100); do
    [ -s "$CASE/ports" ] && break
    sleep 0.1
  done
  QP=$(sed -n 's/^query=//p' "$CASE/ports" 2>/dev/null)
  EP=$(sed -n 's/^evidence=//p' "$CASE/ports" 2>/dev/null)
  GP=$(sed -n 's/^graph=//p' "$CASE/ports" 2>/dev/null)
  [ -n "$QP" ] && [ -n "$EP" ] && [ -n "$GP" ]
}

smoke_stop() {
  kill "$SRV_PID" 2>/dev/null || true
  wait "$SRV_PID" 2>/dev/null || true
}

smoke_run() { # smoke_run [extra smoke-test.sh arguments...]
  h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --label LOCAL_FIXTURE \
    --query-url "http://127.0.0.1:$QP" --evidence-url "http://127.0.0.1:$EP" --graph-url "http://127.0.0.1:$GP" \
    --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --poll-interval-ms 50 --evidence-dir "$EV" "$@"
}

smoke_secret_checks() { # the bearer token never lands in saved evidence or output
  h_expect "the bearer token appears in no evidence file" tree_lacks_fixed "$EV" "$SRV_TOKEN"
  h_expect "no 'Authorization: Bearer' line in any evidence file" tree_lacks "$EV" '[Aa]uthorization: *[Bb]earer'
  h_expect "the bearer token is not in stdout or stderr" out_lacks "$SRV_TOKEN"
}

smoke_fault() { # smoke_fault <id> <description> <scenario> <expected exit> <failing step> [extra args...]
  local id=$1 desc=$2 scenario=$3 want=$4 step=$5
  shift 5
  h_case "$id" "$desc"
  if smoke_start "$scenario"; then
    smoke_run "$@"
  else
    RC=server-not-started
  fi
  smoke_stop
  h_expect "exit $want" rc_is "$want"
  if [ "$want" = 3 ]; then
    h_expect "step $step PENDING" out_has "::step:: smoke-test $step PENDING"
    h_expect "finish PENDING exit=3 (not a pass)" out_has '::step:: smoke-test finish PENDING exit=3'
  else
    h_expect "step $step FAIL" out_has "::step:: smoke-test $step FAIL"
    h_expect "finish FAIL exit=$want" out_has "::step:: smoke-test finish FAIL exit=$want"
  fi
  h_expect "no 'all smoke steps passed'" out_lacks 'all smoke steps passed'
  smoke_secret_checks
}

smoke_cases() {
  h_case SMK-01 "smoke-test.sh against the faithful loopback stub: all 9 steps pass, exit 0, replay byte-identical, P9 count unchanged"
  if smoke_start ok; then smoke_run; else RC=server-not-started; fi
  smoke_stop
  local H=$EV/http
  h_expect "exit 0" rc_is 0
  h_expect "9 PASS lines in smoke-results.txt" test "$(grep -c '^STEP=.* STATUS=PASS' "$EV/smoke-results.txt" 2>/dev/null)" = 9
  h_expect "no PENDING or FAIL line" f_lacks "$EV/smoke-results.txt" 'STATUS=(PENDING|FAIL)'
  h_expect "replay body equals the first body byte for byte" cmp -s "$H/02-post.body" "$H/06-replay.body"
  h_expect "the posted body equals the O4 request bytes" same_sha "$H/02-post.request.body" efe8a5b5e2a70527f26f0fb46e9c9ef93f2617e1cf99070c71f4d9ad49fa76fc
  h_expect "metrics read before and after the replay" test -s "$H/07-metrics-after.body"
  h_expect "the graph cursor misuse got 400" test "$(cat "$H/08-graph-cursor-misuse.status" 2>/dev/null)" = 400
  h_expect "two graph pages walked" test -s "$H/08-graph-page-02.body"
  h_expect "authenticated routes received the Authorization header" f_has "$CASE/server.log" '^query POST /v1/query auth=present$'
  h_expect "the 401 step sent no Authorization header" f_has "$CASE/server.log" '^query POST /v1/query auth=absent$'
  h_expect "request files carry the redaction marker" f_has "$H/02-post.request" '^header: Authorization: \[REDACTED\]$'
  h_expect "EVIDENCE.txt label LOCAL_FIXTURE" f_has "$EV/EVIDENCE.txt" '^# evidence-label: LOCAL_FIXTURE$'
  h_expect "only loopback requests were made (server saw them all)" test "$(grep -c . "$CASE/server.log" 2>/dev/null)" -ge 20
  smoke_secret_checks
  h_end

  smoke_fault SMK-02 "smoke-test.sh: a job that never becomes terminal ends at --max-polls with exit 124" never-terminal 124 poll --max-polls 3
  h_expect "stopped after exactly 3 polls" test -s "$EV/http/03-poll-003.body" -a ! -e "$EV/http/03-poll-004.body"
  h_end
  smoke_fault SMK-03 "smoke-test.sh: the --timeout-seconds poll deadline ends with exit 124" never-terminal 124 poll --timeout-seconds 1 --max-polls 1000 --poll-interval-ms 200
  h_end
  smoke_fault SMK-04 "smoke-test.sh: a terminal FAILED job fails at once (exit 1)" job-failed 1 poll
  h_expect "the failure names state FAILED" out_has 'state=FAILED'
  h_end
  smoke_fault SMK-05 "smoke-test.sh: a claim without evidence IDs fails (exit 1)" claim-no-evidence 1 result
  h_expect "reason CLAIM_WITHOUT_EVIDENCE" out_has 'CLAIM_WITHOUT_EVIDENCE'
  h_end
  smoke_fault SMK-06 "smoke-test.sh: evidence 404 fails (exit 1)" evidence-404 1 evidence
  h_expect "reason EVIDENCE_STATUS" out_has 'EVIDENCE_STATUS'
  h_end
  smoke_fault SMK-07 "smoke-test.sh: explain bundleId differing from the answer fails (exit 1)" explain-bundle-mismatch 1 evidence
  h_expect "reason EXPLAIN_BUNDLE" out_has 'EXPLAIN_BUNDLE'
  h_end
  smoke_fault SMK-08 "smoke-test.sh: explain originTraceId differing from the POST trace fails (exit 1)" explain-trace-mismatch 1 evidence
  h_expect "reason EXPLAIN_TRACE" out_has 'EXPLAIN_TRACE'
  h_end
  smoke_fault SMK-09 "smoke-test.sh: inBundleOfQueryIds at its cap without this query is PENDING (exit 3), not a pass" inbundle-capped 3 evidence
  h_end
  smoke_fault SMK-10 "smoke-test.sh: a replay body that is not byte-identical fails (exit 1)" replay-different-body 1 replay
  h_expect "reason REPLAY_BYTES" out_has 'REPLAY_BYTES'
  h_end
  smoke_fault SMK-11 "smoke-test.sh: a replay with status 200 instead of 202 fails (exit 1)" replay-status-200 1 replay
  h_expect "reason REPLAY_STATUS" out_has 'REPLAY_STATUS'
  h_end
  smoke_fault SMK-12 "smoke-test.sh: a replay without Idempotency-Replayed: true fails (exit 1)" replay-no-header 1 replay
  h_expect "reason REPLAY_HEADER" out_has 'REPLAY_HEADER'
  h_end
  smoke_fault SMK-13 "smoke-test.sh: p10_p9_runs_total increasing on the replay fails (exit 1)" p9-increments-on-replay 1 p9-count
  h_expect "reason P9_RAN_AGAIN" out_has 'P9_RAN_AGAIN'
  h_end
  smoke_fault SMK-14 "smoke-test.sh: the P9 metrics line absent gives PENDING exit 3, never a pass" metrics-absent 3 p9-count
  h_expect "the other steps still ran (graph OK)" out_has '::step:: smoke-test graph OK'
  h_end
  smoke_fault SMK-15 "smoke-test.sh: a misused cursor answered 200 fails (exit 1)" cursor-misuse-accepted 1 graph
  h_expect "reason ERROR_STATUS on the misuse request" out_has 'cursor-misuse:ERROR_STATUS'
  h_end
  smoke_fault SMK-16 "smoke-test.sh: a misused cursor answered 400 with another error code fails (exit 1)" cursor-misuse-wrong-code 1 graph
  h_expect "reason ERROR_CODE" out_has 'cursor-misuse:ERROR_CODE'
  h_end
  smoke_fault SMK-17 "smoke-test.sh: a nextCursor that never ends is bounded by graph.maxPages (exit 1)" graph-endless 1 graph
  h_expect "maxPages marker" out_has 'nextCursor-still-set-after-maxPages'
  h_end
  smoke_fault SMK-18 "smoke-test.sh: a 401 without WWW-Authenticate fails under LOCAL_FIXTURE (exit 1)" noauth-no-www 1 error
  h_expect "reason ERROR_HEADER" out_has 'ERROR_HEADER'
  h_end
  smoke_fault SMK-19 "smoke-test.sh: an unreachable --metrics-url gives PENDING exit 3, never a pass" ok 3 p9-count --metrics-url "http://127.0.0.1:9/metrics"
  h_end

  # ---- refusals before any request (the stub is not started; any accidental request stays on loopback)
  local u
  local i=20
  for u in "http://127.0.0.2:18081" "https://127.0.0.1:18081" "http://0.0.0.0:18081" "http://127.0.0.1:18081/v1"; do
    h_case "SMK-$i" "smoke-test.sh LOCAL_FIXTURE refuses the non-loopback-allowlisted query URL $u (exit 4) before any request"
    (umask 077 && printf 'Authorization: Bearer sc-test-%s\n' "$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')" >"$CASE/auth.header")
    h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --label LOCAL_FIXTURE --query-url "$u" --evidence-url http://127.0.0.1:9 \
      --graph-url http://127.0.0.1:9 --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --evidence-dir "$EV"
    h_expect "exit 4" rc_is 4
    h_expect "URL_NOT_ALLOWED" out_has 'REASON=URL_NOT_ALLOWED'
    h_expect "no run directory" is_absent "$EV"
    h_end
    i=$((i + 1))
  done

  local mode
  for mode in 644 640 604; do
    h_case "SMK-$i" "smoke-test.sh refuses an auth header file with mode $mode (exit 4) and never prints it"
    TOK=sc-test-$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')
    printf 'Authorization: Bearer %s\n' "$TOK" >"$CASE/auth.header"
    chmod "$mode" "$CASE/auth.header"
    h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --label LOCAL_FIXTURE --query-url http://127.0.0.1:9 --evidence-url http://127.0.0.1:9 \
      --graph-url http://127.0.0.1:9 --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --evidence-dir "$EV"
    h_expect "exit 4" rc_is 4
    h_expect "AUTH_FILE_TOO_OPEN" out_has 'REASON=AUTH_FILE_TOO_OPEN'
    h_expect "token not printed" out_lacks "$TOK"
    h_expect "no run directory" is_absent "$EV"
    h_end
    i=$((i + 1))
  done

  h_case "SMK-$i" "smoke-test.sh refuses a symlinked auth header file (exit 4)"
  (umask 077 && printf 'Authorization: Bearer sc-test-%s\n' "$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')" >"$CASE/real.header")
  ln -s "$CASE/real.header" "$CASE/auth.header"
  h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --label LOCAL_FIXTURE --query-url http://127.0.0.1:9 --evidence-url http://127.0.0.1:9 \
    --graph-url http://127.0.0.1:9 --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "AUTH_FILE_NOT_REGULAR" out_has 'REASON=AUTH_FILE_NOT_REGULAR'
  h_end
  i=$((i + 1))

  h_case "SMK-$i" "smoke-test.sh REAL_INTEGRATED refuses the LOCAL_FIXTURE smoke data (exit 4) before any request"
  (umask 077 && printf 'Authorization: Bearer sc-test-%s\n' "$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')" >"$CASE/auth.header")
  h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --label REAL_INTEGRATED --query-url https://127.0.0.1:9 --evidence-url https://127.0.0.1:9 \
    --graph-url https://127.0.0.1:9 --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "LABEL_MISMATCH" out_has 'REASON=LABEL_MISMATCH'
  h_expect "no run directory" is_absent "$EV"
  h_end
  i=$((i + 1))

  h_case "SMK-$i" "smoke-test.sh --approve: refused exit 4"
  h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --approve --label LOCAL_FIXTURE
  h_expect "exit 4" rc_is 4
  h_end

  smoke_r1_cases
}

# ---------------------------------------------------------------- WO-P13-T1R1: O-2 and O-3

tmp_empty() { [ -d "$1" ] && [ -z "$(find "$1" -mindepth 1 -print -quit 2>/dev/null)" ]; }

token_only_in_originals() { # the token is in no file of the work dir except this case's own token and header files
  local hits
  hits=$(grep -r -F -l --exclude-dir=clone --exclude-dir=clone-check -- "$SRV_TOKEN" "$H_WORK" 2>/dev/null |
    grep -v -x -F -e "$CASE/token" -e "$CASE/auth.header" || true)
  [ -z "$hits" ]
}

copy_in() { find "$1" -name auth.header -print 2>/dev/null | head -n 1; } # copy_in <dir>: a copy of the auth file under <dir>

mode_is() { [ "$(stat -c %a -- "$1" 2>/dev/null)" = "$2" ]; }

wait_until() { # wait_until <tenths of a second> <command...>
  local n=$1 i
  shift
  for i in $(seq 1 "$n"); do
    "$@" && return 0
    sleep 0.1
  done
  return 1
}

smoke_bg() { # smoke_bg <TMPDIR for the script> [extra arguments]: smoke-test.sh in the background; sets BG_PID
  local tmpd=$1
  shift
  local a
  { # the reproduction command, with this run's TMPDIR (h_cmdline would record $CASE/tmp)
    printf 'cd %q && env -i PATH=%q HOME=%q TMPDIR=%q SCHOLARCHAIN_JAVA_HOME=%q' "$CLONE" "$CASE/stub:/usr/bin:/bin" "$CASE/home" "$tmpd" "$H_JDK"
    for a in bash "$CLONE/scripts/smoke-test.sh" --label LOCAL_FIXTURE --query-url "http://127.0.0.1:$QP" --evidence-url "http://127.0.0.1:$EP" \
      --graph-url "http://127.0.0.1:$GP" --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --evidence-dir "$EV" "$@"; do
      printf ' %q' "$a"
    done
    printf '   # (stub server: tests/scripts/lib/p10_stub_server.py --scenario never-terminal; send SIGTERM while polling)\n'
  } >"$CASE/cmd"
  (cd "$CLONE" && exec env -i PATH="$CASE/stub:/usr/bin:/bin" HOME="$CASE/home" TMPDIR="$tmpd" SCHOLARCHAIN_JAVA_HOME="$H_JDK" \
    bash "$CLONE/scripts/smoke-test.sh" --label LOCAL_FIXTURE --query-url "http://127.0.0.1:$QP" --evidence-url "http://127.0.0.1:$EP" \
    --graph-url "http://127.0.0.1:$GP" --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --evidence-dir "$EV" "$@") \
    >"$CASE/out" 2>&1 </dev/null &
  BG_PID=$!
}

# smoke_signal_case <id> <signal> <expected exit>: while the job is still polling, the private copy
# exists (mode 600 regular file in a mode-700 directory under TMPDIR, byte-identical to the checked
# file, outside the clone and the run directory); after the signal it is gone.
smoke_signal_case() {
  local id=$1 sig=$2 want=$3 copy
  h_case "$id" "smoke-test.sh (O-2): SIG$sig mid-run exits $want and removes the private auth copy; before that the copy is mode 600 in a mode-700 dir under TMPDIR"
  if smoke_start never-terminal; then
    smoke_bg "$CASE/tmp" --max-polls 1000 --timeout-seconds 120 --poll-interval-ms 200
    wait_until 150 test -s "$EV/http/03-poll-001.body" || H_ERRS+=("the run never reached the poll step")
    copy=$(copy_in "$CASE/tmp")
    h_expect "a private copy exists under TMPDIR while the run is live" test -n "$copy"
    h_expect "the copy is a regular file, not a link" test -f "$copy" -a ! -L "$copy"
    h_expect "the copy is mode 600" mode_is "$copy" 600
    h_expect "the copy's directory is mode 700" mode_is "$(dirname -- "$copy")" 700
    h_expect "the copy is byte-identical to the checked file" cmp -s "$copy" "$CASE/auth.header"
    h_expect "no copy inside the clone" test -z "$(copy_in "$CLONE")"
    h_expect "no copy inside the run directory" test -z "$(copy_in "$EV")"
    kill -s "$sig" "$BG_PID" 2>/dev/null || H_ERRS+=("could not signal the run")
    RC=0
    wait "$BG_PID" || RC=$?
  else
    RC=server-not-started
  fi
  smoke_stop
  h_expect "exit $want" rc_is "$want"
  h_expect "TMPDIR is empty afterwards (copy and its directory removed)" tmp_empty "$CASE/tmp"
  h_expect "the token is in no file of the work dir except the originals" token_only_in_originals
  smoke_secret_checks
  h_end
}

smoke_auth_refusal() { # smoke_auth_refusal <id> <description> <reason>: $CASE/auth.header prepared by the caller
  h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --label LOCAL_FIXTURE --query-url http://127.0.0.1:9 --evidence-url http://127.0.0.1:9 \
    --graph-url http://127.0.0.1:9 --auth-header-file "$CASE/auth.header" --smoke-data "$H_FIX" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "REASON=$3" out_has "REASON=$3"
  h_expect "no run directory" is_absent "$EV"
  h_expect "no copy and no temp dir left in TMPDIR" tmp_empty "$CASE/tmp"
  h_expect "no curl call" calls_empty
  h_end
}

curl_stub() { # a curl that never reaches the network: logs its call and fails
  printf '#!/bin/sh\nprintf "curl %%s\\n" "$*" >>"%s/calls.log"\nexit 97\n' "$CASE/stub" >"$CASE/stub/curl"
  chmod 700 "$CASE/stub/curl"
}

real_smoke_data() { # a synthetic REAL_INTEGRATED-labelled copy of the fixture (test only, never a release)
  sed -e 's/"label": "LOCAL_FIXTURE"/"label": "REAL_INTEGRATED"/' -e 's/"release": "[^"]*"/"release": "synthetic-test-only-not-a-release"/' "$H_FIX" >"$CASE/sd.json"
}

smoke_url_refusal() { # smoke_url_refusal <label> <smoke data> <query> <evidence> <graph> [--metrics-url URL]
  local label=$1 sd=$2 q=$3 e=$4 g=$5
  shift 5
  curl_stub
  (umask 077 && printf 'Authorization: Bearer sc-test-%s\n' "$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')" >"$CASE/auth.header")
  h_run "$CLONE" bash "$CLONE/scripts/smoke-test.sh" --label "$label" --query-url "$q" --evidence-url "$e" --graph-url "$g" \
    --auth-header-file "$CASE/auth.header" --smoke-data "$sd" --evidence-dir "$EV" "$@"
  h_expect "exit 4" rc_is 4
  h_expect "REASON=URL_NOT_ALLOWED" out_has '^REASON=URL_NOT_ALLOWED$'
  h_expect "preflight FAIL url-refused" out_has '::step:: smoke-test preflight FAIL url-refused'
  h_expect "no request: curl never called" calls_empty
  h_expect "no run directory" is_absent "$EV"
  h_expect "no p9-count step" out_lacks 'p9-count'
  h_end
}

smoke_r1_cases() {
  h_case SMK-30 "smoke-test.sh (O-2): after a full passing run against the stub no copy of the auth file remains in TMPDIR or anywhere in the work dir"
  if smoke_start ok; then smoke_run; else RC=server-not-started; fi
  smoke_stop
  h_expect "exit 0" rc_is 0
  h_expect "TMPDIR is empty afterwards" tmp_empty "$CASE/tmp"
  h_expect "the token is in no file of the work dir except the originals" token_only_in_originals
  h_expect "no file named auth.header under the run directory or the clone" test -z "$(copy_in "$EV")$(copy_in "$CLONE")"
  smoke_secret_checks
  h_end

  smoke_signal_case SMK-31 TERM 143
  smoke_signal_case SMK-32 HUP 129

  # A refused auth file never reaches the copy step, and nothing is left in TMPDIR.
  local mode i=33
  for mode in 660 620 602; do
    h_case "SMK-$i" "smoke-test.sh (O-2): an auth file with mode $mode is still refused (AUTH_FILE_TOO_OPEN) and nothing is left in TMPDIR"
    (umask 077 && printf 'Authorization: Bearer sc-test-%s\n' "$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')" >"$CASE/auth.header")
    chmod "$mode" "$CASE/auth.header"
    smoke_auth_refusal "SMK-$i" "" AUTH_FILE_TOO_OPEN
    i=$((i + 1))
  done
  h_case "SMK-$i" "smoke-test.sh (O-2): a symlink to a mode-600 auth file is still refused (AUTH_FILE_NOT_REGULAR) and nothing is left in TMPDIR"
  (umask 077 && printf 'Authorization: Bearer sc-test-%s\n' "$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')" >"$CASE/real.header")
  ln -s "$CASE/real.header" "$CASE/auth.header"
  smoke_auth_refusal "SMK-$i" "" AUTH_FILE_NOT_REGULAR
  i=$((i + 1))
  h_case "SMK-$i" "smoke-test.sh (O-2): a symlink to a symlink to a mode-600 auth file is refused (AUTH_FILE_NOT_REGULAR)"
  (umask 077 && printf 'Authorization: Bearer sc-test-%s\n' "$(od -An -tx1 -N20 /dev/urandom | tr -d ' \n')" >"$CASE/real.header")
  ln -s "$CASE/real.header" "$CASE/mid.header"
  ln -s "$CASE/mid.header" "$CASE/auth.header"
  smoke_auth_refusal "SMK-$i" "" AUTH_FILE_NOT_REGULAR
  i=$((i + 1))
  h_case "SMK-$i" "smoke-test.sh (O-2): a directory as the auth file is refused (AUTH_FILE_NOT_REGULAR)"
  mkdir -m 700 "$CASE/auth.header"
  smoke_auth_refusal "SMK-$i" "" AUTH_FILE_NOT_REGULAR
  i=$((i + 1))
  h_case "SMK-$i" "smoke-test.sh (O-2): a FIFO as the auth file is refused (AUTH_FILE_NOT_REGULAR) without blocking"
  mkfifo -m 600 "$CASE/auth.header"
  smoke_auth_refusal "SMK-$i" "" AUTH_FILE_NOT_REGULAR
  i=$((i + 1))

  # O-2 claim "a private mktemp directory outside the repository and the evidence directory": with
  # TMPDIR pointing inside the repository the copy must not land there (refused or placed elsewhere).
  h_case "SMK-$i" "smoke-test.sh (O-2): with TMPDIR inside the repository the auth copy is never placed inside the repository"
  local intmp=$CLONE/.sc-t1r1-tmpdir copy=
  mkdir -m 700 "$intmp"
  if smoke_start never-terminal; then
    smoke_bg "$intmp" --max-polls 1000 --timeout-seconds 120 --poll-interval-ms 200
    wait_until 150 test -s "$EV/http/03-poll-001.body" || ! kill -0 "$BG_PID" 2>/dev/null || true
    copy=$(copy_in "$intmp")
    kill -s TERM "$BG_PID" 2>/dev/null || true
    RC=0
    wait "$BG_PID" || RC=$?
  else
    RC=server-not-started
  fi
  smoke_stop
  h_expect "no copy of the auth file inside the repository while the run was live (seen: ${copy:-none})" test -z "$copy"
  h_expect "nothing left inside the repository afterwards" tmp_empty "$intmp"
  h_expect "the token is in no file of the work dir except the originals" token_only_in_originals
  # This test's own directory inside the disposable clone is removed so later cases see a clean clone.
  [ -n "$(copy_in "$intmp")" ] && rm -f -- "$(copy_in "$intmp")"
  find "$intmp" -mindepth 1 -type d -empty -delete 2>/dev/null
  rmdir -- "$intmp" 2>/dev/null || H_ERRS+=("could not remove $intmp from the clone")
  h_end
  i=$((i + 1))

  # O-3 at the entry point: refused at preflight, before any request (curl is a failing stub here).
  local u
  for u in "https://127.0.0.1:9" "https://localhost:9" "https://api.localhost" "https://[::1]:9" "https://0x7f.0.0.1" "https://2130706433" "http://q.sc-test.invalid"; do
    h_case "SMK-$i" "smoke-test.sh (O-3) REAL_INTEGRATED refuses the query URL $u at preflight (exit 4), no request"
    real_smoke_data
    smoke_url_refusal REAL_INTEGRATED "$CASE/sd.json" "$u" https://e.sc-test.invalid https://g.sc-test.invalid
    i=$((i + 1))
  done
  for u in "http://127.0.0.1:9/metrics" "https://localhost/metrics" "https://127.0.0.1/metrics"; do
    h_case "SMK-$i" "smoke-test.sh (O-3) REAL_INTEGRATED refuses the loopback metrics URL $u at preflight (never counted), no request"
    real_smoke_data
    smoke_url_refusal REAL_INTEGRATED "$CASE/sd.json" https://q.sc-test.invalid https://e.sc-test.invalid https://g.sc-test.invalid --metrics-url "$u"
    i=$((i + 1))
  done
  h_case "SMK-$i" "smoke-test.sh (O-3) LOCAL_FIXTURE refuses a non-loopback DNS query URL (exit 4), no request"
  smoke_url_refusal LOCAL_FIXTURE "$H_FIX" http://q.sc-test.invalid:18081 http://127.0.0.1:9 http://127.0.0.1:9
  i=$((i + 1))
  h_case "SMK-$i" "smoke-test.sh (O-3) LOCAL_FIXTURE refuses localhost.localdomain (exit 4), no request"
  smoke_url_refusal LOCAL_FIXTURE "$H_FIX" http://localhost.localdomain:18081 http://127.0.0.1:9 http://127.0.0.1:9
  i=$((i + 1))
  h_case "SMK-$i" "smoke-test.sh (O-3) LOCAL_FIXTURE refuses a non-loopback metrics URL (exit 4), no request"
  smoke_url_refusal LOCAL_FIXTURE "$H_FIX" http://127.0.0.1:9 http://127.0.0.1:9 http://127.0.0.1:9 --metrics-url http://m.sc-test.invalid:9/metrics
}
