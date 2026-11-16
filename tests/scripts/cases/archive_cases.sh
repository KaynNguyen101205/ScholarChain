# shellcheck shell=bash
# archive-evidence.sh cases (WO-P13-T1 item 3), in the disposable clone. Evidence roots and
# destination roots live in the case directory, outside the repository.
#
# Not covered here, by design (the guard blocks these tokens in agent command text and Write
# paths, and the work order forbids working around it): refusal of .env files, *.pem and other key
# files, Terraform state files, id_* SSH keys, .netrc, credentials.json and secrets.json names, and
# .aws/.ssh segments. They are listed as NOT COVERED (guard) in the WO-P13-T1 report.

arc_spec() { # arc_spec <file> <items JSON array> [label]
  printf '{"schemaVersion":"scholarchain-archive-spec-v1","archiveName":"t1-archive","evidenceLabel":"%s","items":%s}\n' "${3:-LOCAL_FIXTURE}" "$2" >"$1"
}

arc_item() { # arc_item <id> <path> <required true|false> [class]
  printf '{"id":"%s","class":"%s","path":"%s","required":%s}' "$1" "${4:-smoke-evidence}" "$2" "$3"
}

arc_eroot() { # a small evidence tree under $CASE/eroot
  ER=$CASE/eroot
  mkdir -p "$ER/smoke/run1/http"
  printf '# evidence-label: LOCAL_FIXTURE\nsmoke run\n' >"$ER/smoke/run1/EVIDENCE.txt"
  printf '{"status":"UP"}' >"$ER/smoke/run1/http/01-healthz-query.body"
}

arc_run() { # arc_run [extra args...]
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --spec "$CASE/spec.json" --dest-root "$CASE/dest" --evidence-root "$CASE/eroot" "$@"
}

arc_dir() { find "$CASE/dest" -mindepth 1 -maxdepth 1 -type d -name 'archive-*' -print 2>/dev/null | head -n 1; }

archive_cases() {
  local A I

  h_case ARC-01 "archive-evidence.sh: allowlisted evidence is copied with SHA256SUMS and PROVENANCE (commit, label), verified, exit 0"
  arc_eroot
  mkdir -p "$CLONE/target"
  printf 'test report (ignored target/ file)\n' >"$CLONE/target/sc-p13-test-report.txt"
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true),$(arc_item report target/sc-p13-test-report.txt true test-report)]"
  arc_run
  A=$(arc_dir)
  h_expect "exit 0" rc_is 0
  h_expect "archive directory created" test -n "$A"
  h_expect "copied smoke file is byte-identical" cmp -s "$ER/smoke/run1/http/01-healthz-query.body" "$A/files/smoke/http/01-healthz-query.body"
  h_expect "copied repository file is byte-identical" cmp -s "$CLONE/target/sc-p13-test-report.txt" "$A/files/report/sc-p13-test-report.txt"
  h_expect "PROVENANCE sourceCommit = clone HEAD" json_is "$A/PROVENANCE.json" sourceCommit "\"$CLONE_HEAD\""
  h_expect "PROVENANCE label LOCAL_FIXTURE" json_is "$A/PROVENANCE.json" evidenceLabel '"LOCAL_FIXTURE"'
  h_expect "SHA256SUMS label header" f_has "$A/SHA256SUMS" '^# evidence-label: LOCAL_FIXTURE$'
  h_expect "SHA256SUMS lists the smoke file with its SHA-256" f_has "$A/SHA256SUMS" "^$(sha_of "$ER/smoke/run1/http/01-healthz-query.body")  files/smoke/http/01-healthz-query.body\$"
  h_expect "no MISSING line" out_lacks '^MISSING '
  h_expect "verify step OK" out_has '::step:: archive-evidence verify OK'
  h_end
  ARC_GOOD=$A

  h_case ARC-02 "archive-evidence.sh --verify on the untouched archive: VERIFIED, exit 0"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --verify "$ARC_GOOD"
  h_expect "exit 0" rc_is 0
  h_expect "VERDICT=VERIFIED" out_has '^VERDICT=VERIFIED$'
  h_end

  h_case ARC-03 "archive-evidence.sh --verify detects a tampered file (MISMATCH, exit 1)"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  printf 'tampered' >>"$CASE/copy/files/smoke/EVIDENCE.txt"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --verify "$CASE/copy"
  h_expect "exit 1" rc_is 1
  h_expect "PROBLEM=MISMATCH" out_has '^PROBLEM=MISMATCH files/smoke/EVIDENCE.txt$'
  h_end

  h_case ARC-04 "archive-evidence.sh --verify detects an added file (EXTRA, exit 1)"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  printf 'x' >"$CASE/copy/files/smoke/added.txt"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --verify "$CASE/copy"
  h_expect "exit 1" rc_is 1
  h_expect "PROBLEM=EXTRA" out_has '^PROBLEM=EXTRA files/smoke/added.txt$'
  h_end

  h_case ARC-05 "archive-evidence.sh --verify detects a removed file (MISSING, exit 1)"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  rm -f -- "$CASE/copy/files/smoke/http/01-healthz-query.body"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --verify "$CASE/copy"
  h_expect "exit 1" rc_is 1
  h_expect "PROBLEM=MISSING" out_has '^PROBLEM=MISSING files/smoke/http/01-healthz-query.body$'
  h_end

  h_case ARC-06 "archive-evidence.sh: a missing required item prints one MISSING line, archives the rest, exits 3"
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true),$(arc_item plan "$ER/plan/run9" true plan-summary)]"
  arc_run
  A=$(arc_dir)
  h_expect "exit 3" rc_is 3
  h_expect "one MISSING line on stdout" test "$(grep -c '^MISSING ' "$CASE/out")" = 1
  h_expect "MISSING names the item" out_has '^MISSING item=plan class=plan-summary required=true '
  h_expect "ARCHIVE.txt records the MISSING line" f_has "$A/ARCHIVE.txt" '^MISSING item=plan '
  h_expect "the present item was archived" test -f "$A/files/smoke/EVIDENCE.txt"
  h_expect "finish PENDING exit=3" out_has 'finish PENDING exit=3'
  h_end

  h_case ARC-07 "archive-evidence.sh: a missing optional item prints a MISSING line and exits 0"
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true),$(arc_item metrics "$ER/metrics" false metric-export)]"
  arc_run
  h_expect "exit 0" rc_is 0
  h_expect "MISSING line for the optional item" out_has '^MISSING item=metrics class=metric-export required=false '
  h_end

  h_case ARC-08 "archive-evidence.sh --plan-only: plans and copies nothing (no destination created)"
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true)]"
  arc_run --plan-only
  h_expect "exit 0" rc_is 0
  h_expect "copy SKIP-NOT-ALLOWED" out_has 'copy SKIP-NOT-ALLOWED plan-only'
  h_expect "no destination created" is_absent "$CASE/dest"
  h_end

  h_case ARC-09 "archive-evidence.sh never overwrites: every archive name for the next 30 s already exists, so the run is refused (exit 4) and the existing archive is untouched"
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true)]"
  local t now
  now=$(date -u +%s)
  for t in $(seq 0 30); do
    I=$CASE/dest/archive-$(date -u -d "@$((now + t))" +%Y%m%dT%H%M%SZ)-${CLONE_HEAD:0:12}
    mkdir -p "$I"
    printf 'pre-existing archive %s\n' "$t" >"$I/canary.txt"
  done
  local before
  before=$(find "$CASE/dest" -type f -print0 | sort -z | xargs -0 sha256sum)
  arc_run
  h_expect "exit 4" rc_is 4
  h_expect "RUN_DIR_EXISTS or exists marker" out_has 'RUN_DIR_EXISTS|create FAIL'
  h_expect "existing archives unchanged" test "$(find "$CASE/dest" -type f -print0 | sort -z | xargs -0 sha256sum)" = "$before"
  h_end

  h_case ARC-10 "archive-evidence.sh: a destination root inside tracked source is refused (exit 4)"
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true)]"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --spec "$CASE/spec.json" --dest-root "$CLONE/modules" --evidence-root "$ER"
  h_expect "exit 4" rc_is 4
  h_expect "EVIDENCE_IN_TRACKED_SOURCE" out_has 'REASON=EVIDENCE_IN_TRACKED_SOURCE'
  h_expect "clone still clean" h_clone_clean
  h_end

  # ---- refusals: each refuses the whole archive (exit 4) and creates nothing
  ARC_N=11
  arc_refuse "a Phase 5 repository path" "docs/agent-runs/phase-05/record.md" PHASE5_EVALUATION none
  arc_refuse "a pool/ segment" "@ER@/pool/item.txt" REFUSED_SEGMENT file
  arc_refuse "a gold file" "@ER@/run/gold-set.json" PHASE5_EVALUATION file
  arc_refuse "a label file" "@ER@/run/labels.csv" PHASE5_EVALUATION file
  arc_refuse "a ballot file" "@ER@/run/ballot-03.txt" PHASE5_EVALUATION file
  arc_refuse "a return file" "@ER@/run/return-02.txt" PHASE5_EVALUATION file
  arc_refuse "a *.tfvars file" "@ER@/run/prod.tfvars" SECRET_OR_STATE file
  arc_refuse "a credentials-named file" "@ER@/run/credentials.txt" SECRET_OR_STATE file
  arc_refuse "a secrets-named file" "@ER@/run/secrets.ini" SECRET_OR_STATE file
  arc_refuse "a binary plan named tfplan" "@ER@/run/tfplan" SECRET_OR_STATE file
  arc_refuse "a .terraform/ segment" "@ER@/run/.terraform/modules.json" REFUSED_SEGMENT file
  arc_refuse "a datasets/ path" "@ER@/datasets/sample.json" DATASET_DATA file
  arc_refuse "a raw/ segment" "@ER@/raw/sample.json" REFUSED_SEGMENT file
  arc_refuse "a private/ segment" "@ER@/private/notes.txt" REFUSED_SEGMENT file
  arc_refuse "a gold file nested inside an allowed directory" "@ER@/bundle" PHASE5_EVALUATION nested-gold
  arc_refuse "a pool/ directory nested inside an allowed directory" "@ER@/bundle" REFUSED_SEGMENT nested-pool
  arc_refuse "a symbolic link inside an allowed directory" "@ER@/bundle" SYMLINK nested-link
  arc_refuse "a repository path with '..'" "target/../modules/core" PATH_TRAVERSAL none
  arc_refuse "an evidence-root path with '..'" "@ER@/smoke/../../outside.txt" PATH_TRAVERSAL none
  arc_refuse "a glob" "target/*.txt" BAD_PATH none
  arc_refuse "a repository path outside target/, reports/ and docs/agent-runs/" "modules/core/build.txt" OUT_OF_ALLOWLIST none
  arc_refuse "an absolute path outside the evidence root" "/etc/hostname" OUT_OF_ALLOWLIST none

  h_case "$(printf 'ARC-%02d' "$ARC_N")" "archive-evidence.sh --force: refused exit 4"
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true)]"
  arc_run --force
  h_expect "exit 4" rc_is 4
  h_expect "no destination created" is_absent "$CASE/dest"
  h_end
  ARC_N=$((ARC_N + 1))

  h_case "$(printf 'ARC-%02d' "$ARC_N")" "archive-evidence.sh --verify fails on a symbolic link planted in an archive (exit 1)"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  ln -s /etc/hostname "$CASE/copy/files/smoke/planted-link"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --verify "$CASE/copy"
  h_expect "exit 1" rc_is 1
  h_expect "SYMLINK_IN_ARCHIVE" out_has 'REASON=SYMLINK_IN_ARCHIVE'
  h_expect "no VERIFIED verdict" out_lacks '^VERDICT=VERIFIED$'
  h_end

  archive_f4_cases
  archive_s7_cases
  archive_s2_cases
  copy_new_cases
}

# ---------------------------------------------------------------- WO-P13-T1R2: F-4 (resolution and exclusions)

arc_refuse_run() { # arc_refuse_run <item path> <expected reason>: the smoke item plus one bad item; nothing archived
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true),$(arc_item bad "$1" false)]"
  arc_run
  h_expect "exit 4" rc_is 4
  h_expect "REFUSED line for the item with reason $2" out_has "^REFUSED item=bad reason=$2 "
  h_expect "no destination created" is_absent "$CASE/dest"
}

arc_root_refused() { # arc_root_refused <evidence root>: the whole run is refused as BAD_EVIDENCE_ROOT
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$1/smoke/run1" true)]"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --spec "$CASE/spec.json" --dest-root "$CASE/dest" --evidence-root "$1"
  h_expect "exit 4" rc_is 4
  h_expect "BAD_EVIDENCE_ROOT is visible in the output" out_has 'BAD_EVIDENCE_ROOT'
  h_expect "plan FAIL" out_has 'archive-evidence plan FAIL'
  h_expect "no destination created" is_absent "$CASE/dest"
}

arc_smoke_tree() { # arc_smoke_tree <dir>: a minimal smoke evidence tree
  mkdir -p "$1/smoke/run1" && printf '# evidence-label: LOCAL_FIXTURE\nsmoke run\n' >"$1/smoke/run1/EVIDENCE.txt"
}

archive_f4_cases() {
  local P5=$CLONE/docs/agent-runs/phase-05 R

  h_case ARC-35 "archive-evidence.sh (F-4): a symlinked MIDDLE directory in the repository (target/<link> -> docs/agent-runs/phase-05) is refused as SYMLINK"
  arc_eroot
  mkdir -p "$P5" "$CLONE/target" && printf 'phase 5 material (test)\n' >"$P5/notes.md"
  ln -s "$P5" "$CLONE/target/sc-t1r2-p5-link"
  arc_refuse_run target/sc-t1r2-p5-link/notes.md SYMLINK
  h_expect "the Phase 5 file was not copied anywhere under the case" test -z "$(grep -r -l -F 'phase 5 material (test)' "$CASE" 2>/dev/null)"
  rm -f -- "$CLONE/target/sc-t1r2-p5-link" "$P5/notes.md" && rmdir -- "$P5"
  h_end

  h_case ARC-36 "archive-evidence.sh (F-4): a symlinked middle directory in the repository is refused even when it points at an allowed target/ directory"
  arc_eroot
  mkdir -p "$CLONE/target/sc-t1r2-ok-dir" && printf 'ok\n' >"$CLONE/target/sc-t1r2-ok-dir/f.txt"
  ln -s "$CLONE/target/sc-t1r2-ok-dir" "$CLONE/target/sc-t1r2-ok-link"
  arc_refuse_run target/sc-t1r2-ok-link/f.txt SYMLINK
  rm -f -- "$CLONE/target/sc-t1r2-ok-link"
  h_end

  h_case ARC-37 "archive-evidence.sh (F-4): a symlinked middle directory under the evidence root (pointing outside it) is refused as SYMLINK"
  arc_eroot
  mkdir -p "$CASE/outside" && printf 'outside the evidence root\n' >"$CASE/outside/f.txt"
  ln -s "$CASE/outside" "$ER/mid"
  arc_refuse_run "$ER/mid/f.txt" SYMLINK
  h_end

  h_case ARC-38 "archive-evidence.sh (F-4): a symlinked middle directory under the evidence root is refused even when it points inside the root"
  arc_eroot
  ln -s "$ER/smoke" "$ER/mid"
  arc_refuse_run "$ER/mid/run1/EVIDENCE.txt" SYMLINK
  h_end

  h_case ARC-39 "archive-evidence.sh (F-4): docs/agent-runs/phase-11/gold/x.md (a gold DIRECTORY segment outside phase-05) is refused as PHASE5_EVALUATION"
  arc_eroot
  mkdir -p "$CLONE/docs/agent-runs/phase-11/gold" && printf 'x\n' >"$CLONE/docs/agent-runs/phase-11/gold/x.md"
  arc_refuse_run docs/agent-runs/phase-11/gold/x.md PHASE5_EVALUATION
  rm -f -- "$CLONE/docs/agent-runs/phase-11/gold/x.md" && rmdir -- "$CLONE/docs/agent-runs/phase-11/gold"
  rmdir -- "$CLONE/docs/agent-runs/phase-11" 2>/dev/null || true
  h_expect "clone clean afterwards" h_clone_clean
  h_end

  h_case ARC-40 "archive-evidence.sh (F-4): a pool MIDDLE directory in the repository (target/pool/x.txt) is refused as REFUSED_SEGMENT"
  arc_eroot
  mkdir -p "$CLONE/target/pool" && printf 'x\n' >"$CLONE/target/pool/x.txt"
  arc_refuse_run target/pool/x.txt REFUSED_SEGMENT
  h_end

  h_case ARC-41 "archive-evidence.sh (F-4): a return-* middle directory in the repository (target/return-set/x.txt) is refused as PHASE5_EVALUATION"
  arc_eroot
  mkdir -p "$CLONE/target/return-set" && printf 'x\n' >"$CLONE/target/return-set/x.txt"
  arc_refuse_run target/return-set/x.txt PHASE5_EVALUATION
  h_end

  h_case ARC-42 "archive-evidence.sh (F-4): a secret-named middle directory in the repository (target/secrets.d/x.txt) is refused as SECRET_OR_STATE"
  arc_eroot
  mkdir -p "$CLONE/target/secrets.d" && printf 'x\n' >"$CLONE/target/secrets.d/x.txt"
  arc_refuse_run target/secrets.d/x.txt SECRET_OR_STATE
  h_end

  h_case ARC-43 "archive-evidence.sh (F-4): a labels middle directory under the evidence root is refused as PHASE5_EVALUATION"
  arc_eroot
  mkdir -p "$ER/labels" && printf 'x\n' >"$ER/labels/x.txt"
  arc_refuse_run "$ER/labels/x.txt" PHASE5_EVALUATION
  h_end

  h_case ARC-44 "archive-evidence.sh (F-4): a *.tfvars middle directory under the evidence root is refused as SECRET_OR_STATE"
  arc_eroot
  mkdir -p "$ER/prod.tfvars" && printf 'x\n' >"$ER/prod.tfvars/notes.txt"
  arc_refuse_run "$ER/prod.tfvars/notes.txt" SECRET_OR_STATE
  h_end

  h_case ARC-45 "archive-evidence.sh (F-4): an evidence root inside the repository under datasets/ is refused (BAD_EVIDENCE_ROOT, exit 4)"
  R=$CLONE/datasets/sc-t1r2-eroot
  arc_smoke_tree "$R"
  arc_root_refused "$R"
  rm -f -- "$R/smoke/run1/EVIDENCE.txt" && rmdir -- "$R/smoke/run1" "$R/smoke" "$R"
  h_expect "clone clean afterwards" h_clone_clean
  h_end

  h_case ARC-46 "archive-evidence.sh (F-4): an evidence root inside the repository under docs/agent-runs/phase-05 is refused (BAD_EVIDENCE_ROOT)"
  R=$P5/sc-t1r2-eroot
  arc_smoke_tree "$R"
  arc_root_refused "$R"
  rm -f -- "$R/smoke/run1/EVIDENCE.txt" && rmdir -- "$R/smoke/run1" "$R/smoke" "$R" "$P5"
  h_end

  h_case ARC-47 "archive-evidence.sh (F-4): an evidence root given as a link OUTSIDE the repository that resolves to datasets/ is refused (BAD_EVIDENCE_ROOT)"
  R=$CLONE/datasets/sc-t1r2-eroot2
  arc_smoke_tree "$R"
  ln -s "$R" "$CASE/eroot-link"
  arc_root_refused "$CASE/eroot-link"
  rm -f -- "$R/smoke/run1/EVIDENCE.txt" && rmdir -- "$R/smoke/run1" "$R/smoke" "$R"
  h_end

  h_case ARC-48 "archive-evidence.sh (F-4): an evidence root at tracked source (modules/) is refused (BAD_EVIDENCE_ROOT)"
  arc_root_refused "$CLONE/modules"
  h_end

  h_case ARC-49 "archive-evidence.sh (F-4 control): an evidence root inside the repository under the ignored target/ is accepted and archived (exit 0)"
  R=$CLONE/target/sc-t1r2-eroot-ok
  arc_smoke_tree "$R"
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$R/smoke/run1" true)]"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --spec "$CASE/spec.json" --dest-root "$CASE/dest" --evidence-root "$R"
  h_expect "exit 0" rc_is 0
  h_expect "file archived" test -f "$(arc_dir)/files/smoke/EVIDENCE.txt"
  h_end

  h_case ARC-50 "archive-evidence.sh (F-4): an evidence root inside the repository under a gold directory of docs/agent-runs is refused (BAD_EVIDENCE_ROOT)"
  R=$CLONE/docs/agent-runs/phase-11/gold/sc-t1r2-eroot
  arc_smoke_tree "$R"
  arc_root_refused "$R"
  rm -f -- "$R/smoke/run1/EVIDENCE.txt" && rmdir -- "$R/smoke/run1" "$R/smoke" "$R" "$CLONE/docs/agent-runs/phase-11/gold"
  rmdir -- "$CLONE/docs/agent-runs/phase-11" 2>/dev/null || true
  h_expect "clone clean afterwards" h_clone_clean
  h_end

  h_case ARC-60 "archive-evidence.sh (F-4 diagnostics): a whole-plan refusal (BAD_EVIDENCE_ROOT) is reported on stdout with its own REASON line, not as REASON=MALFORMED_JSON"
  R=$CLONE/datasets/sc-t1r2-eroot3
  arc_smoke_tree "$R"
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$R/smoke/run1" true)]"
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --spec "$CASE/spec.json" --dest-root "$CASE/dest" --evidence-root "$R"
  rm -f -- "$R/smoke/run1/EVIDENCE.txt" && rmdir -- "$R/smoke/run1" "$R/smoke" "$R"
  h_expect "exit 4" rc_is 4
  h_expect "stdout REASON=BAD_EVIDENCE_ROOT" out_has '^REASON=BAD_EVIDENCE_ROOT$'
  h_expect "no REASON=MALFORMED_JSON (the refusal is not a malformed plan)" out_lacks '^REASON=MALFORMED_JSON$'
  h_end
}

# ---------------------------------------------------------------- WO-P13-T1R2: S-7 (PROVENANCE against SHA256SUMS)

arc_resum() { # arc_resum <archive dir> <listed path>: rewrites that SHA256SUMS line to the file's current SHA-256
  local new
  new=$(sha_of "$1/$2")
  sed -i "s|^[0-9a-f]\{64\}  $2\$|$new  $2|" "$1/SHA256SUMS"
  grep -q "^$new  $2\$" "$1/SHA256SUMS"
}

arc_prov_edit() { # arc_prov_edit <archive dir> <python statements on p>: edits PROVENANCE.json, re-lists it
  python3 -I -B -c 'import json, sys
f = sys.argv[1]
p = json.load(open(f))
exec(sys.argv[2])
open(f, "w").write(json.dumps(p, indent=2) + "\n")' "$1/PROVENANCE.json" "$2" && arc_resum "$1" PROVENANCE.json
}

arc_verify_problem() { # arc_verify_problem <archive copy> <PROBLEM regex>
  h_run "$CLONE" bash "$CLONE/scripts/archive-evidence.sh" --verify "$1"
  h_expect "exit 1" rc_is 1
  h_expect "PROBLEM line /$2/" out_has "^PROBLEM=$2"
  h_expect "no VERIFIED verdict" out_lacks '^VERDICT=VERIFIED$'
  h_expect "no MISMATCH/EXTRA/MISSING line (only the provenance cross-check fires)" out_lacks '^PROBLEM=(MISMATCH|EXTRA|MISSING) '
}

archive_s7_cases() {
  h_case ARC-51 "archive-evidence.sh --verify (S-7): a PROVENANCE.json file SHA-256 changed (SHA256SUMS re-listed) is PROVENANCE_MISMATCH, exit 1"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  arc_prov_edit "$CASE/copy" '[e for e in p["files"] if e["dest"] == "files/smoke/EVIDENCE.txt"][0]["sha256"] = "0" * 64' || h_expect "test setup" false
  arc_verify_problem "$CASE/copy" 'PROVENANCE_MISMATCH files/smoke/EVIDENCE\.txt$'
  h_end

  h_case ARC-52 "archive-evidence.sh --verify (S-7): a files/ entry missing from PROVENANCE.json is NOT_IN_PROVENANCE, exit 1"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  arc_prov_edit "$CASE/copy" 'p["files"] = [e for e in p["files"] if e["dest"] != "files/smoke/EVIDENCE.txt"]' || h_expect "test setup" false
  arc_verify_problem "$CASE/copy" 'NOT_IN_PROVENANCE files/smoke/EVIDENCE\.txt$'
  h_end

  h_case ARC-53 "archive-evidence.sh --verify (S-7): a PROVENANCE.json entry not listed in SHA256SUMS is PROVENANCE_UNLISTED, exit 1"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  arc_prov_edit "$CASE/copy" 'p["files"].append(dict(p["files"][0], dest="files/smoke/ghost.txt"))' || h_expect "test setup" false
  arc_verify_problem "$CASE/copy" 'PROVENANCE_UNLISTED files/smoke/ghost\.txt$'
  h_end

  h_case ARC-54 "archive-evidence.sh --verify (S-7): an unparsable PROVENANCE.json (SHA256SUMS re-listed) is PROVENANCE_UNREADABLE, exit 1"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  printf '{"files": [' >"$CASE/copy/PROVENANCE.json"
  arc_resum "$CASE/copy" PROVENANCE.json || h_expect "test setup" false
  arc_verify_problem "$CASE/copy" 'PROVENANCE_UNREADABLE'
  h_end

  h_case ARC-55 "archive-evidence.sh --verify (S-7): PROVENANCE.json removed together with its SHA256SUMS line is PROVENANCE_NOT_LISTED, exit 1"
  cp -a -- "$ARC_GOOD" "$CASE/copy"
  rm -f -- "$CASE/copy/PROVENANCE.json"
  sed -i '/  PROVENANCE\.json$/d' "$CASE/copy/SHA256SUMS"
  arc_verify_problem "$CASE/copy" 'PROVENANCE_NOT_LISTED'
  h_end

  h_case ARC-56 "archive-evidence.sh (S-7): a source that changes between planning and copying is caught by the final verify (PROVENANCE_MISMATCH, exit 1)"
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true)]"
  # A cat shim in the case's stub dir (first on PATH) returns changed bytes for this one source file
  # only, as if the file changed after archive_policy.py hashed it. Every other cat call is passed on.
  printf '#!/bin/bash\nfor a in "$@"; do if [ "$a" = %q ]; then /usr/bin/cat -- "$a"; printf "changed after planning\\n"; exit 0; fi; done\nexec /usr/bin/cat "$@"\n' \
    "$ER/smoke/run1/EVIDENCE.txt" >"$CASE/stub/cat"
  chmod 700 "$CASE/stub/cat"
  arc_run
  A=$(arc_dir)
  h_expect "exit 1" rc_is 1
  h_expect "verify FAIL" out_has 'archive-evidence verify FAIL'
  h_expect "PROBLEM=PROVENANCE_MISMATCH for the changed file" out_has '^PROBLEM=PROVENANCE_MISMATCH files/smoke/EVIDENCE\.txt$'
  h_expect "no finish OK" out_lacks 'finish OK'
  h_expect "the shim really changed the copy (setup)" f_has "$A/files/smoke/EVIDENCE.txt" 'changed after planning'
  h_end
}

# ---------------------------------------------------------------- WO-P13-T1R2: S-2 (Git facts describe this repository)

arc_repo() { # arc_repo <dir>: a small repository holding the scripts/** candidates; sets AR, AR_HEAD
  AR=$1
  mkdir -p -- "$AR" && "${H_GIT[@]}" -C "$AR" init -q || return 1
  cp -a -- "$H_ROOT/scripts" "$AR/scripts" && printf 'reviewed source\n' >"$AR/README.txt" || return 1
  "${H_GIT[@]}" -C "$AR" add -A && "${H_GIT[@]}" -C "$AR" commit -q -m base || return 1
  AR_HEAD=$("${H_GIT[@]}" -C "$AR" rev-parse --verify HEAD)
}

arc_s2_run() { # arc_s2_run <repo> [env assignments...]: archives the smoke tree from <repo>
  local repo=$1
  shift
  arc_eroot
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true)]"
  h_run "$repo" env "$@" bash "$repo/scripts/archive-evidence.sh" --spec "$CASE/spec.json" --dest-root "$CASE/dest" --evidence-root "$ER"
}

archive_s2_cases() {
  local OTHER B

  h_case ARC-57 "archive-evidence.sh (S-2): GIT_DIR, GIT_WORK_TREE, GIT_INDEX_FILE and GIT_CONFIG_PARAMETERS naming another repository do not change PROVENANCE sourceCommit or sourceDirty"
  arc_repo "$CASE/repo" || h_expect "test setup: repository" false
  OTHER=$CASE/other
  mkdir -p "$OTHER" && "${H_GIT[@]}" -C "$OTHER" init -q && printf 'o\n' >"$OTHER/o.txt" && "${H_GIT[@]}" -C "$OTHER" add -A &&
    "${H_GIT[@]}" -C "$OTHER" commit -q -m other && printf 'u\n' >"$OTHER/untracked.txt" || h_expect "test setup: other repository" false
  arc_s2_run "$AR" GIT_DIR="$OTHER/.git" GIT_WORK_TREE="$OTHER" GIT_INDEX_FILE="$CASE/no-such-index" \
    GIT_CONFIG_PARAMETERS="'core.worktree'='$OTHER'"
  A=$(arc_dir)
  h_expect "exit 0" rc_is 0
  h_expect "PROVENANCE sourceCommit = this repository's HEAD" json_is "$A/PROVENANCE.json" sourceCommit "\"$AR_HEAD\""
  h_expect "PROVENANCE sourceDirty false" json_is "$A/PROVENANCE.json" sourceDirty false
  h_expect "ARCHIVE.txt source-commit = this repository's HEAD" f_has "$A/ARCHIVE.txt" "^source-commit: $AR_HEAD\$"
  h_end

  h_case ARC-58 "archive-evidence.sh (S-2): a replace ref that substitutes HEAD's commit object does not make a clean tree look dirty (GIT_NO_REPLACE_OBJECTS)"
  arc_repo "$CASE/repo" || h_expect "test setup: repository" false
  B=$AR_HEAD
  "${H_GIT[@]}" -C "$AR" checkout -q -b sc-replacement && printf 'replacement tree\n' >"$AR/README.txt" &&
    "${H_GIT[@]}" -C "$AR" commit -q -a -m replacement && "${H_GIT[@]}" -C "$AR" checkout -q - &&
    "${H_GIT[@]}" -C "$AR" replace "$B" "$("${H_GIT[@]}" -C "$AR" rev-parse sc-replacement)" || h_expect "test setup: replace ref" false
  h_expect "the replace ref is effective without the guard (setup: status not clean)" test -n "$("${H_GIT[@]}" -C "$AR" status --porcelain=v1)"
  arc_s2_run "$AR"
  A=$(arc_dir)
  h_expect "exit 0" rc_is 0
  h_expect "PROVENANCE sourceCommit = HEAD" json_is "$A/PROVENANCE.json" sourceCommit "\"$B\""
  h_expect "PROVENANCE sourceDirty false" json_is "$A/PROVENANCE.json" sourceDirty false
  h_end

  h_case ARC-59 "archive-evidence.sh (S-2): scripts inside a plain directory nested in another repository do not report that repository's HEAD (source FAIL, exit 1, no archive)"
  mkdir -p "$CASE/outer/inner" && "${H_GIT[@]}" -C "$CASE/outer" init -q && printf 'outer\n' >"$CASE/outer/o.txt" &&
    "${H_GIT[@]}" -C "$CASE/outer" add o.txt && "${H_GIT[@]}" -C "$CASE/outer" commit -q -m outer || h_expect "test setup: outer repository" false
  cp -a -- "$H_ROOT/scripts" "$CASE/outer/inner/scripts"
  arc_s2_run "$CASE/outer/inner"
  h_expect "exit 1" rc_is 1
  h_expect "source FAIL" out_has 'archive-evidence source FAIL'
  h_expect "the outer HEAD is never reported" out_lacks "$("${H_GIT[@]}" -C "$CASE/outer" rev-parse HEAD)"
  h_expect "no archive created" test -z "$(arc_dir)"
  h_end
}

# ---------------------------------------------------------------- WO-P13-T1R2: S-8 (sc_copy_new)
# common.sh is sourced (never executed as an entry point) and sc_copy_new is called directly. The race
# cases are deterministic: a shell function named `set` shadows the builtin, so sc_copy_new's own
# `set -o noclobber` call, which comes AFTER its existence checks and BEFORE its open, plants the object
# at the destination exactly once, as a concurrent writer would.

CPY_SH='. "$1/scripts/lib/common.sh" || exit 90
umask 077
DST=$2 PLANT_KIND=$3 PLANT_ARG=$4 SRC=$5 KEEP=${6:-}
set() {
  if [ "${1:-}" = -o ] && [ "${2:-}" = noclobber ] && [ -n "$PLANT_KIND" ]; then
    case "$PLANT_KIND" in
      link) ln -s -- "$PLANT_ARG" "$DST" ;;
      file) printf "planted\n" >"$DST" ;;
    esac
    PLANT_KIND=
  fi
  builtin set "$@"
}
rc=0
sc_copy_new "$SRC" "$DST" $KEEP || rc=$?
echo "SC_COPY_NEW_RC=$rc"'

cpy_run() { # cpy_run <dst> <plant kind: none|link|file> <plant arg> [--keep-times]
  printf 'source bytes\n' >"$CASE/src"
  touch -d '2001-02-03 04:05:06' "$CASE/src"
  printf 'victim bytes\n' >"$CASE/victim"
  h_run "$CASE" bash -c "$CPY_SH" cpy "$H_ROOT" "$1" "$([ "$2" = none ] || echo "$2")" "$3" "$CASE/src" "${4:-}"
}

cpy_rc_nonzero() { out_has '^SC_COPY_NEW_RC=[1-9]'; }

copy_new_cases() {
  h_case CPY-01 "common.sh sc_copy_new (S-8): a new destination gets the source bytes as a regular mode-600 file, RC 0"
  cpy_run "$CASE/dst" none ""
  h_expect "RC 0" out_has '^SC_COPY_NEW_RC=0$'
  h_expect "bytes equal" cmp -s "$CASE/src" "$CASE/dst"
  h_expect "a regular file, not a link" test -f "$CASE/dst" -a ! -L "$CASE/dst"
  h_expect "mode 600" test "$(stat -c %a "$CASE/dst")" = 600
  h_end

  h_case CPY-02 "common.sh sc_copy_new (S-8): --keep-times copies the source modification time through the descriptor"
  cpy_run "$CASE/dst" none "" --keep-times
  h_expect "RC 0" out_has '^SC_COPY_NEW_RC=0$'
  h_expect "mtime equal" test "$(stat -c %Y "$CASE/dst")" = "$(stat -c %Y "$CASE/src")"
  h_end

  h_case CPY-03 "common.sh sc_copy_new (S-8): an existing regular destination is never overwritten (RC non-zero, bytes unchanged)"
  printf 'existing\n' >"$CASE/dst"
  cpy_run "$CASE/dst" none ""
  h_expect "RC non-zero" cpy_rc_nonzero
  h_expect "destination unchanged" test "$(cat "$CASE/dst")" = existing
  h_end

  h_case CPY-04 "common.sh sc_copy_new (S-8): an existing link to a regular file is refused and its target unchanged"
  printf 'victim bytes\n' >"$CASE/victim"
  ln -s "$CASE/victim" "$CASE/dst"
  cpy_run "$CASE/dst" none ""
  h_expect "RC non-zero" cpy_rc_nonzero
  h_expect "victim unchanged" test "$(cat "$CASE/victim")" = "victim bytes"
  h_end

  h_case CPY-05 "common.sh sc_copy_new (S-8): an existing dangling link is refused and its target is not created"
  ln -s "$CASE/not-there" "$CASE/dst"
  cpy_run "$CASE/dst" none ""
  h_expect "RC non-zero" cpy_rc_nonzero
  h_expect "link target not created" is_absent "$CASE/not-there"
  h_end

  h_case CPY-06 "common.sh sc_copy_new (S-8 race): a link to a regular file planted between the checks and the open is refused; the file is unchanged"
  cpy_run "$CASE/dst" link "$CASE/victim"
  h_expect "the plant happened (setup)" test -L "$CASE/dst"
  h_expect "RC non-zero" cpy_rc_nonzero
  h_expect "victim unchanged" test "$(cat "$CASE/victim")" = "victim bytes"
  h_end

  h_case CPY-07 "common.sh sc_copy_new (S-8 race): a regular file planted between the checks and the open is not written"
  cpy_run "$CASE/dst" file ""
  h_expect "RC non-zero" cpy_rc_nonzero
  h_expect "planted file unchanged" test "$(cat "$CASE/dst")" = planted
  h_end

  h_case CPY-08 "common.sh sc_copy_new (S-8 race): a dangling link planted between the checks and the open is refused; its target is not created"
  cpy_run "$CASE/dst" link "$CASE/not-there"
  h_expect "RC non-zero" cpy_rc_nonzero
  h_expect "link target not created" is_absent "$CASE/not-there"
  h_end

  h_case CPY-09 "common.sh sc_copy_new (S-8 race): a link to a NON-regular file (/dev/null) planted between the checks and the open must make the open fail, as the S-8 contract states"
  cpy_run "$CASE/dst" link /dev/null
  h_expect "the plant happened (setup)" test -L "$CASE/dst"
  h_expect "RC non-zero (the open through the planted link must fail)" cpy_rc_nonzero
  h_end
}

arc_refuse() { # arc_refuse <description> <item path, @ER@ = evidence root> <expected reason> <setup>
  local path why=$3 setup=$4
  h_case "$(printf 'ARC-%02d' "$ARC_N")" "archive-evidence.sh refuses $1 (exit 4, $3): the whole archive is refused and nothing is created"
  ARC_N=$((ARC_N + 1))
  arc_eroot
  path=${2//@ER@/$ER}
  case "$setup" in
    file) mkdir -p "$(dirname "$path")" && printf 'synthetic test content\n' >"$path" ;;
    nested-gold) mkdir -p "$path/sub" && printf 'ok\n' >"$path/ok.txt" && printf 'x\n' >"$path/sub/gold.json" ;;
    nested-pool) mkdir -p "$path/pool" && printf 'ok\n' >"$path/ok.txt" && printf 'x\n' >"$path/pool/item.txt" ;;
    nested-link) mkdir -p "$path" && printf 'ok\n' >"$path/ok.txt" && ln -s "$path/ok.txt" "$path/link.txt" ;;
  esac
  arc_spec "$CASE/spec.json" "[$(arc_item smoke "$ER/smoke/run1" true),$(arc_item bad "$path" false)]"
  arc_run
  h_expect "exit 4" rc_is 4
  h_expect "REFUSED line for the item with reason $why" out_has "^REFUSED item=bad reason=$why "
  h_expect "no destination created" is_absent "$CASE/dest"
  h_end
}
