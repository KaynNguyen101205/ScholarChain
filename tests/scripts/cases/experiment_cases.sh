# shellcheck shell=bash
# run-experiment.sh cases (WO-P13-T1 item 3), in the disposable clone. Manifests are synthetic and
# labelled LOCAL_FIXTURE unless a case needs REAL_INTEGRATED structure; none is ever run (D-20).

exp_manifest() { # exp_manifest <file> <label> [extra JSON members, each with a leading comma]
  printf '{"schemaVersion":"scholarchain-experiment-manifest-v1","evidenceLabel":"%s","experimentId":"exp-t1-smoke","owner":"experiment-engineer","kind":"load-test","description":"LOCAL_FIXTURE test manifest (WO-P13-T1)","context":{"environment":"dev","accountId":"111122223333","region":"us-east-1"},"limits":{"maxUsd":%s,"maxDurationMinutes":10,"maxRequests":100,"maxConcurrency":2},"inputs":%s,"metrics":[{"name":"p95-latency","location":"evidence:smoke/p95"}]%s}\n' \
    "$2" "${MAXUSD:-1}" "${INPUTS:-[]}" "${3:-}" >"$1"
}

experiment_cases() {
  local S=$CLONE/scripts/run-experiment.sh CTX=(--env dev --account-id 111122223333 --region us-east-1)

  h_case EXP-01 "run-experiment.sh validate: a valid manifest is recorded with its SHA-256, label DRY_RUN, exit 0, nothing started"
  exp_manifest "$CASE/m.json" LOCAL_FIXTURE
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "MANIFEST_VALID" out_has '^VERDICT=MANIFEST_VALID$'
  h_expect "record carries the manifest SHA-256" f_has "$EV/experiment-record.txt" "^manifest-sha256: $(sha_of "$CASE/m.json")\$"
  h_expect "run step SKIP-NOT-ALLOWED" out_has 'run SKIP-NOT-ALLOWED validate-mode'
  h_expect "EVIDENCE label DRY_RUN" f_has "$EV/EVIDENCE.txt" '^# evidence-label: DRY_RUN$'
  h_expect "no stub call" calls_empty
  h_end

  h_case EXP-02 "run-experiment.sh live: a LOCAL_FIXTURE manifest is refused (FIXTURE_NOT_LIVE, exit 4) before the approval is read"
  exp_manifest "$CASE/m.json" LOCAL_FIXTURE
  printf '{}\n' >"$CASE/approval.json"
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --mode live --approval "$CASE/approval.json" "${CTX[@]}" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "FIXTURE_NOT_LIVE" out_has 'REASON=FIXTURE_NOT_LIVE'
  h_expect "approval never evaluated" out_lacks '::step:: run-experiment approval'
  h_end

  h_case EXP-03 "run-experiment.sh: malformed JSON is refused (exit 4)"
  printf '{"schemaVersion": "scholarchain-experiment-manifest-v1",\n' >"$CASE/m.json"
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "MALFORMED_JSON" out_has 'REASON=MALFORMED_JSON'
  h_end

  h_case EXP-04 "run-experiment.sh: an unknown key (a command) is refused (exit 4)"
  exp_manifest "$CASE/m.json" LOCAL_FIXTURE ',"command":"bash -c id"'
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "UNKNOWN_KEY" out_has 'REASON=UNKNOWN_KEY'
  h_end

  h_case EXP-05 "run-experiment.sh: limits.maxUsd 25.5 (above the 25 USD ceiling) is refused (exit 4)"
  MAXUSD=25.5 exp_manifest "$CASE/m.json" LOCAL_FIXTURE
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "BAD_VALUE" out_has 'REASON=BAD_VALUE'
  h_end

  h_case EXP-06 "run-experiment.sh: a duplicate JSON key is refused (exit 4)"
  exp_manifest "$CASE/m.json" LOCAL_FIXTURE ',"owner":"experiment-engineer"'
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "DUPLICATE_KEY" out_has 'REASON=DUPLICATE_KEY'
  h_end

  h_case EXP-07 "run-experiment.sh: a Phase 5 path as an experiment input is refused (exit 4)"
  INPUTS='[{"path":"docs/agent-runs/phase-05/x.json","sha256":"'"$(printf x | sha256sum | cut -d' ' -f1)"'"}]' exp_manifest "$CASE/m.json" LOCAL_FIXTURE
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "PROTECTED_PATH" out_has 'REASON=PROTECTED_PATH'
  h_end

  h_case EXP-08 "run-experiment.sh live without --approval: refused exit 4, no run directory"
  exp_manifest "$CASE/m.json" REAL_INTEGRATED
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --mode live "${CTX[@]}" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "approval-missing marker" out_has 'approval FAIL approval-missing'
  h_expect "no run directory" is_absent "$EV"
  h_end

  h_case EXP-09 "run-experiment.sh live with an approval whose evidence is not committed at HEAD: refused exit 4, nothing started"
  exp_manifest "$CASE/m.json" REAL_INTEGRATED
  printf '{"schemaVersion":"scholarchain-approval-v1","approvalId":"apr-t1-exp-00001","action":"experiment","context":{"environment":"dev","accountId":"111122223333","region":"us-east-1"},"bindings":{"sourceCommit":"%s","experimentManifestSha256":"%s"},"scope":{"targets":["exp-t1-smoke"]},"costBounds":{"maxUsd":1,"maxDurationMinutes":10},"provenance":{"approver":{"identity":"Human Owner","role":"human-project-owner"},"approvedAt":"%s","expiresAt":"%s","evidence":{"kind":"committed-human-record","path":"docs/agent-runs/phase-13/approvals/apr-t1-exp-00001.md","sha256":"%s","gitBlob":"%s"}}}\n' \
    "$CLONE_HEAD" "$(sha_of "$CASE/m.json")" "$(date -u -d '-1 hour' +%Y-%m-%dT%H:%M:%SZ)" "$(date -u -d '+1 hour' +%Y-%m-%dT%H:%M:%SZ)" \
    "$(printf x | sha256sum | cut -d' ' -f1)" "$(printf '%040d' 0)" >"$CASE/approval.json"
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --mode live --approval "$CASE/approval.json" "${CTX[@]}" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "evidence-not-committed-at-HEAD marker" out_has 'approval FAIL evidence-not-committed-at-HEAD'
  h_expect "run never PENDING (nothing reached the runner stage)" out_lacks 'run PENDING'
  h_end

  h_case EXP-10 "run-experiment.sh --mode bogus: usage error exit 2"
  exp_manifest "$CASE/m.json" LOCAL_FIXTURE
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --mode bogus --evidence-dir "$EV"
  h_expect "exit 2" rc_is 2
  h_end

  h_case EXP-11 "run-experiment.sh: a symlinked manifest is not used (exit 2)"
  exp_manifest "$CASE/real.json" LOCAL_FIXTURE
  ln -s "$CASE/real.json" "$CASE/m.json"
  h_run "$CLONE" bash "$S" --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 2" rc_is 2
  h_expect "no record written" is_absent "$EV/experiment-record.txt"
  h_end

  h_case EXP-12 "run-experiment.sh -y: refused exit 4"
  exp_manifest "$CASE/m.json" LOCAL_FIXTURE
  h_run "$CLONE" bash "$S" -y --manifest "$CASE/m.json" --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_end

  exp_ancestry_cases
}

# ---------------------------------------------------------------- WO-P13-T1R1: HD-3 ancestry end to end
# run-experiment.sh is the one safe entry point that calls common.sh sc_approval_args, so these cases
# check the facts as the operator path really gathers them (git merge-base and git diff-tree, read
# only) and the gate's decision on them. Each case builds its own small disposable repository in the
# case directory: P0 = the scripts/** candidates + README.txt; S = P0 + a reviewed README change; then
# the case's own HEAD. The live experiment path ends PENDING(D-20) at best: nothing is ever started.

exp_repo() { # exp_repo <dir>: sets XR, XR_P0, XR_S
  XR=$1
  mkdir -p -- "$XR" && "${H_GIT[@]}" -C "$XR" init -q || return 1
  cp -a -- "$H_ROOT/scripts" "$XR/scripts" && printf 'reviewed source\n' >"$XR/README.txt" || return 1
  "${H_GIT[@]}" -C "$XR" add -A && "${H_GIT[@]}" -C "$XR" commit -q -m P0 || return 1
  XR_P0=$("${H_GIT[@]}" -C "$XR" rev-parse --verify HEAD)
  printf 'reviewed change\n' >>"$XR/README.txt"
  "${H_GIT[@]}" -C "$XR" add -A && "${H_GIT[@]}" -C "$XR" commit -q -m S || return 1
  XR_S=$("${H_GIT[@]}" -C "$XR" rev-parse --verify HEAD)
}

# exp_evidence <rel> <approval id> <manifest sha256> <record digest> [mode]: writes and stages the
# human evidence quoting the approval ID, S, the manifest digest and the recordDigest (WO-P13-T1R2, F-1);
# sets XR_REL, XR_EVSHA, XR_EVBLOB.
exp_evidence() {
  XR_REL=$1
  mkdir -p -- "$XR/$(dirname -- "$1")"
  printf '# LOCAL_FIXTURE synthetic approval evidence (test only, WO-P13-T1R1)\n\napprovalId: %s\nsourceCommit: %s\nhash: %s\nrecordDigest: %s\n' \
    "$2" "$XR_S" "$3" "$4" >"$XR/$1"
  chmod "${5:-644}" "$XR/$1"
  XR_EVSHA=$(sha_of "$XR/$1")
  XR_EVBLOB=$("${H_GIT[@]}" -C "$XR" hash-object -- "$1")
  "${H_GIT[@]}" -C "$XR" add -- "$1"
}

# exp_approval <file> <approval id> <manifest sha256> <approvedAt> <expiresAt>: an experiment approval
# bound to S, pointing at XR_REL / XR_EVSHA / XR_EVBLOB. The times are fixed by the caller, so the
# draft whose digest the evidence quotes and the final record differ only in provenance.evidence.
exp_approval() {
  printf '{"schemaVersion":"scholarchain-approval-v1","approvalId":"%s","action":"experiment","context":{"environment":"dev","accountId":"111122223333","region":"us-east-1"},"bindings":{"sourceCommit":"%s","experimentManifestSha256":"%s"},"scope":{"targets":["exp-t1-smoke"]},"costBounds":{"maxUsd":1,"maxDurationMinutes":10},"provenance":{"approver":{"identity":"Human Owner","role":"human-project-owner"},"approvedAt":"%s","expiresAt":"%s","evidence":{"kind":"committed-human-record","path":"%s","sha256":"%s","gitBlob":"%s"}}}\n' \
    "$2" "$XR_S" "$3" "$4" "$5" "$XR_REL" "$XR_EVSHA" "$XR_EVBLOB" >"$1"
}

# exp_anc_case <id> <description> <base: S|P0> <evidence mode> <extra change: none|readme|gatecode|reissue>
# Builds the case repository and HEAD, then runs run-experiment.sh live with the approval.
exp_anc_case() {
  local id=$1 desc=$2 base=$3 mode=$4 extra=$5 aid msha at ex dig
  h_case "$id" "$desc"
  aid=apr-t1r1-$(printf '%s' "$id" | tr 'A-Z' 'a-z')
  exp_manifest "$CASE/m.json" REAL_INTEGRATED
  msha=$(sha_of "$CASE/m.json")
  if ! exp_repo "$CASE/repo"; then RC=setup-failed; h_expect "repository setup" false; return 1; fi
  if [ "$base" = P0 ]; then "${H_GIT[@]}" -C "$XR" checkout -q -b side "$XR_P0" || h_expect "checkout P0" false; fi
  # F-1 (WO-P13-T1R2): draft the record, digest it independently (tests/scripts/lib/rdigest.py, never
  # approval.py), let the evidence quote that digest, then point the final record at the evidence.
  at=$(date -u -d '-1 hour' +%Y-%m-%dT%H:%M:%SZ) ex=$(date -u -d '+1 hour' +%Y-%m-%dT%H:%M:%SZ)
  XR_REL=docs/agent-runs/phase-13/approvals/$aid.md XR_EVSHA=$(printf '%064d' 0) XR_EVBLOB=$(printf '%040d' 0)
  exp_approval "$CASE/approval.json" "$aid" "$msha" "$at" "$ex"
  dig=$(python3 -I -B "$H_LIB/rdigest.py" "$CASE/approval.json") || h_expect "independent digest" false
  exp_evidence "$XR_REL" "$aid" "$msha" "$dig" "$mode"
  case "$extra" in
    readme) printf 'unreviewed change\n' >>"$XR/README.txt" && "${H_GIT[@]}" -C "$XR" add README.txt ;;
    gatecode) printf '# unreviewed change to the automation code\n' >>"$XR/scripts/lib/experiment_manifest.py" && "${H_GIT[@]}" -C "$XR" add scripts/lib/experiment_manifest.py ;;
  esac
  "${H_GIT[@]}" -C "$XR" commit -q -m "human approval evidence ($id)" || h_expect "evidence commit" false
  XR_HEAD=$("${H_GIT[@]}" -C "$XR" rev-parse --verify HEAD)
  exp_approval "$CASE/approval.json" "$aid" "$msha" "$at" "$ex"
  [ "$(python3 -I -B "$H_LIB/rdigest.py" "$CASE/approval.json")" = "$dig" ] || h_expect "the final record keeps the drafted digest" false
  if [ "$extra" = reissue ]; then # F-1: the operator re-issues the record with maxUsd 1 -> 25, keeping the evidence
    sed -i 's/"maxUsd":1,/"maxUsd":25,/' "$CASE/approval.json"
    grep -q '"maxUsd":25,' "$CASE/approval.json" || h_expect "test setup: re-issue applied" false
  fi
  h_run "$XR" bash "$XR/scripts/run-experiment.sh" --manifest "$CASE/m.json" --mode live --approval "$CASE/approval.json" \
    --env dev --account-id 111122223333 --region us-east-1 --evidence-dir "$EV"
}

exp_anc_common() { # assertions shared by every ancestry case
  h_expect "no stub call (no sbt, terraform, aws or docker)" calls_empty
  h_expect "the case repository is still clean (the script only read it)" test -z "$("${H_GIT[@]}" -C "$XR" status --porcelain=v1 --untracked-files=all)"
  h_expect "nothing was started (no run OK)" out_lacks '::step:: run-experiment run OK'
}

exp_ancestry_cases() {
  local want
  exp_anc_case EXP-13 "run-experiment.sh live (HD-3): HEAD = S + evidence only; common.sh gathers the real facts; gate EVIDENCE_ONLY_DESCENDANT; PENDING(D-20) exit 3" S 644 none
  want=$("${H_GIT[@]}" -C "$XR" diff-tree -r -z --no-renames --no-abbrev "$XR_S" "$XR_HEAD" | sha256sum | cut -d' ' -f1)
  h_expect "exit 3" rc_is 3
  h_expect "approval OK approval-valid" out_has '::step:: run-experiment approval OK approval-valid'
  h_expect "run PENDING D-20" out_has '::step:: run-experiment run PENDING D-20'
  h_expect "HEAD_RELATION=EVIDENCE_ONLY_DESCENDANT" out_has '^HEAD_RELATION=EVIDENCE_ONLY_DESCENDANT$'
  h_expect "REVIEWED_COMMIT is S" out_has "^REVIEWED_COMMIT=$XR_S\$"
  h_expect "EVIDENCE.txt records head-is-descendant: true" f_has "$EV/EVIDENCE.txt" '^head-is-descendant: true$'
  h_expect "EVIDENCE.txt records the source commit S" f_has "$EV/EVIDENCE.txt" "^approval-source-commit: $XR_S\$"
  h_expect "the recorded ancestry diff SHA-256 equals an independent diff-tree S..HEAD" f_has "$EV/EVIDENCE.txt" "^ancestry-diff-sha256: $want\$"
  h_expect "inputs/ancestry.diff holds exactly those bytes" same_sha "$EV/inputs/ancestry.diff" "$want"
  exp_anc_common
  h_end

  exp_anc_case EXP-14 "run-experiment.sh live (HD-3): the evidence commit also changes a reviewed file: HEAD_HAS_UNREVIEWED_CHANGES, exit 4" S 644 readme
  h_expect "exit 4" rc_is 4
  h_expect "REASON=HEAD_HAS_UNREVIEWED_CHANGES" out_has '^REASON=HEAD_HAS_UNREVIEWED_CHANGES$'
  h_expect "approval FAIL" out_has '::step:: run-experiment approval FAIL'
  h_expect "never PENDING" out_lacks 'run PENDING'
  exp_anc_common
  h_end

  exp_anc_case EXP-15 "run-experiment.sh live (HD-3): the evidence commit also changes the automation code under scripts/lib: refused, exit 4" S 644 gatecode
  h_expect "exit 4" rc_is 4
  h_expect "REASON=HEAD_HAS_UNREVIEWED_CHANGES" out_has '^REASON=HEAD_HAS_UNREVIEWED_CHANGES$'
  h_expect "never PENDING" out_lacks 'run PENDING'
  exp_anc_common
  h_end

  exp_anc_case EXP-16 "run-experiment.sh live (HD-3): HEAD on a branch from P0, not a descendant of S: NOT_A_DESCENDANT, exit 4" P0 644 none
  h_expect "exit 4" rc_is 4
  h_expect "REASON=NOT_A_DESCENDANT" out_has '^REASON=NOT_A_DESCENDANT$'
  h_expect "EVIDENCE.txt records head-is-descendant: false" f_has "$EV/EVIDENCE.txt" '^head-is-descendant: false$'
  h_expect "the ancestry diff file is empty" test -f "$EV/inputs/ancestry.diff" -a ! -s "$EV/inputs/ancestry.diff"
  exp_anc_common
  h_end

  exp_anc_case EXP-17 "run-experiment.sh live (HD-3): the evidence committed with mode 100755: HEAD_HAS_UNREVIEWED_CHANGES, exit 4" S 755 none
  h_expect "exit 4" rc_is 4
  h_expect "REASON=HEAD_HAS_UNREVIEWED_CHANGES" out_has '^REASON=HEAD_HAS_UNREVIEWED_CHANGES$'
  exp_anc_common
  h_end

  exp_anc_case EXP-18 "run-experiment.sh live (F-1, WO-P13-T1R2): the EXP-13 flow with the record re-issued (maxUsd 1 -> 25) and the old evidence: EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST, exit 4" S 644 reissue
  h_expect "exit 4" rc_is 4
  h_expect "REASON=EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST" out_has '^REASON=EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST$'
  h_expect "approval FAIL" out_has '::step:: run-experiment approval FAIL'
  h_expect "never PENDING" out_lacks 'run PENDING'
  exp_anc_common
  h_end
}
