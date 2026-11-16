"""tests/scripts/mutation/mutate.py: applies ONE named mutation to a scratch copy's scripts/**.

Owner: test-engineer (WO-P13-T1R3 mutation check). Never run against this checkout:
run-mutations.sh passes a scratch copy, and this script refuses a root without the scratch marker.
Usage: python3 -I -B tests/scripts/mutation/mutate.py <scratch root> <mutation id>
Each replacement must match exactly once, or nothing is written and the exit is 1.
A target that is a symbolic link, or is reached through one, is refused (review P13-CR3 S-5).
"""
import os
import sys

ROOT, MID = sys.argv[1], sys.argv[2]
C = "scripts/lib/common.sh"
N = "scripts/lib/new_file.py"
T = "scripts/lib/tree_state.py"
K = "scripts/check.sh"
P = "scripts/package.sh"
B = "scripts/package-binding.sh"
BP = "scripts/lib/binding_package.py"

M = {
    # N-1: the allowlist inversion removed: ignore rules apply again to the untracked listing.
    "M1-inversion": [(C, "ls-files -z --others -- \\\n", "ls-files -z --others --exclude-standard -- \\\n")],
    # N-1: the allowlist itself removed (every generated output would count as dirty).
    "M1b-no-allowlist": [(C, '      "${SC_GIT_GENERATED[@]}" </dev/null || rc=$?', "      </dev/null || rc=$?")],
    # N-3: the tree_state comparison removed (always reports clean, no gitlink). WO-P13-T1R4:
    # re-anchored on the two-line call that passes --object-format (I1R6, CR3 S-1).
    "M2-tree-state": [(C, 'out=$(sc_py tree_state --root "$SC_ROOT" --head-list "$tmp/head.lst" --index-list "$tmp/index.lst" \\\n'
                          '      --object-format "$fmt") || rc=$?',
                       "out=$'TRACKED=clean\\nENTRIES=0\\nDIFFERENCES=0\\nGITLINKS=0'")],
    # N-4: the signal handlers removed.
    "M3-signals": [(N, "    for s in SIGNALS:\n        signal.signal(s, _on_signal)\n", "    pass\n")],
    # N-5: the scrub removed (no -u options); the verification stays and must fail closed.
    "M4-scrub": [(C, '      SC_SBT_ENV+=(-u "${kv%%=*}")\n', "")],
    # N-5: scrub and verification both removed.
    "M4b-scrub-and-verify": [(C, '      SC_SBT_ENV+=(-u "${kv%%=*}")\n', ""),
                             (C, '    case "$kv" in SCHOLARCHAIN_*) sc_die', '    case "$kv" in SCHOLARCHAIN_NEVER_*) sc_die')],
    # N-5: only the two verifications removed (the fail-closed cases must notice).
    "M4c-verify-only": [(C, '    case "$kv" in SCHOLARCHAIN_*) sc_die', '    case "$kv" in SCHOLARCHAIN_NEVER_*) sc_die'),
                        (C, '  [ "${#seen[@]}" -gt 0 ] || sc_die "$SC_EX_GATE" "internal: the environment could not be read"',
                         '  [ "${#seen[@]}" -ge 0 ] || sc_die "$SC_EX_GATE" "internal: the environment could not be read"')],
    # Blob-hash addendum: a wrong blob preimage header.
    "M5-preimage": [(T, 'h.update(b"blob %d\\0" % size)', 'h.update(b"blob %d \\0" % size)')],
    # Blob-hash addendum: links followed instead of read with lstat.
    "M6-follow-links": [(T, "st = os.stat(leaf, dir_fd=d, follow_symlinks=False)", "st = os.stat(leaf, dir_fd=d, follow_symlinks=True)")],
    # Blob-hash addendum: the execute-bit comparison removed.
    "M7-mode": [(T, 'if bool(st.st_mode & stat.S_IXUSR) != (mode == b"100755"):', "if False:")],
    # Blob-hash addendum: a 120000 entry accepts a regular file holding the link text.
    "M8-link-type": [(T, """            if not stat.S_ISLNK(st.st_mode):
                diffs.append(("type", path))
                continue
            target = os.readlink(leaf, dir_fd=d)""", """            if not stat.S_ISLNK(st.st_mode):
                with open(os.open(leaf, os.O_RDONLY, dir_fd=d), "rb") as fh:
                    target = fh.read()
            else:
                target = os.readlink(leaf, dir_fd=d)""")],
    # WO-P13-T1R4, N-6: sbt run in the caller's working directory again (check.sh only).
    "M9-sbt-cwd-check": [(K, 'sc_tee "$log" sc_in_root sc_timeout "$SBT_TIMEOUT"', 'sc_tee "$log" sc_timeout "$SBT_TIMEOUT"')],
    # WO-P13-T1R4, N-6: the same for package.sh (all four sbt calls share sbt_logged).
    "M9b-sbt-cwd-package": [(P, 'sc_tee "$log" sc_in_root sc_timeout "$SBT_TIMEOUT"', 'sc_tee "$log" sc_timeout "$SBT_TIMEOUT"')],
    # WO-P13-T1R4, N-6: the constitution gate no longer pins CLAUDE_PROJECT_DIR (check group, CHK-12).
    "M9d-constitution-unpinned": [(K, 'run_logged constitution 300 env CLAUDE_PROJECT_DIR="$SC_ROOT" bash', "run_logged constitution 300 bash")],
    # WO-P13-T1R4, N-6: shellcheck run in the caller's working directory again (check group, CHK-12).
    "M9e-shellcheck-cwd": [(K, 'sc_tee "$log" sc_in_root sc_timeout 300 shellcheck', 'sc_tee "$log" sc_timeout 300 shellcheck')],
    # WO-P13-T1R4, N-6: sc_in_root's physical-directory check removed (cd alone decides).
    "M9c-in-root-no-pwd-check": [(C, '    [ "$(pwd -P)" = "$SC_ROOT" ] || {', '    true || {')],
    # WO-P13-T1R4, S-1: tree_state's object-format checks removed (unsupported value and
    # ID-length disagreement both accepted).
    "M10-format-check": [(T, "if fmt is not None and fmt not in FORMATS:", "if False:"),
                         (T, "if fmt is not None and len(raw) != FORMATS[fmt]:", "if False:")],
    # WO-P13-T1R4, S-1: sc_git_dirty no longer passes --object-format (tree_state infers again).
    "M10b-format-not-passed": [(C, '--index-list "$tmp/index.lst" \\\n      --object-format "$fmt") || rc=$?',
                                '--index-list "$tmp/index.lst") || rc=$?')],
    # WO-P13-T1R4, S-2: rule 2 (git status) always skipped.
    "M11-rule2-never": [(C, '[ "$gitlinks" != 0 ]; then', "false; then")],
    # WO-P13-T1R4, S-2: rule 2 always run (the pre-I1R6 behaviour).
    "M12-rule2-always": [(C, '[ "$gitlinks" != 0 ]; then', "true; then")],
    # WO-P13-T1R4, N-7: the index-tag check removed (assume-unchanged and skip-worktree bits ignored).
    "M13-no-tag-check": [(T, 'if tag != b"H":', "if False:")],
    # ---- WO-P13-T1B: scripts/package-binding.sh and binding_package.py (run with MUT_GROUPS=binding).
    # sbt's own exit status no longer checked.
    "MB1-sbt-exit-unchecked": [(B, 'if [ "$rc" -ne 0 ]; then\n  fin "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" classpath "sbt-exit=$rc',
                                'if false; then\n  fin "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" classpath "sbt-exit=$rc')],
    # The validator's empty / whitespace-only classpath check removed.
    "MB2-empty-check-removed": [(BP, '    if not data.strip():\n        L.fail(L.EX_GATE, "CLASSPATH_EMPTY", "sbt printed an empty or whitespace-only classpath")\n', "")],
    # The shell's own empty-classpath check removed (defense in depth behind the validator).
    "MB2b-shell-empty-check-removed": [(B, '[ -n "${CP//[[:space:]]/}" ] || fin 1 classpath "classpath-empty', 'true || fin 1 classpath "classpath-empty')],
    # The read-back verify skipped: the receipt then rests on the initial verify only.
    "MB3-readback-verify-skipped": [(B, 'pb_cli verify-readback verify "$READBACK"\n'
                                        '[ "$PB_CLI_RC" -eq 0 ] || fin "$(cli_fail_exit "$PB_CLI_RC")" readback "p7-exit=$PB_CLI_RC" "P7 verify of the read-back member failed (exit $PB_CLI_RC); no receipt"\n'
                                        'rc=0\n'
                                        'pb_facts readback-report cli-report --command verify --path "$READBACK" --stdout "$SC_RUN_DIR/cli/verify-readback.stdout" --stderr "$SC_RUN_DIR/cli/verify-readback.stderr" || rc=$?\n'
                                        '[ "$rc" -eq 0 ] || fin 1 readback report-refused "the read-back verify report was refused; no receipt"\n'
                                        'sc_facts "$SC_RUN_DIR/facts/readback-report.facts" CLI_BYTES CLI_SHA256\n'
                                        'RB_BYTES=$SC_F_CLI_BYTES RB_SHA=$SC_F_CLI_SHA256\n',
                                     'RB_BYTES=$V_BYTES RB_SHA=$V_SHA\n')],
    # The receipt written before the read-back (and rewritten at the end).
    "MB4-receipt-early": [(B, "sc_step readback START\n", "printf 'HANDOFF_READY\\n' >\"$RECEIPT\"\nsc_step readback START\n"),
                          (B, 'pb_emit_new "$RECEIPT" pb_receipt ||', 'pb_receipt >"$RECEIPT" ||')],
    # The independent Python length/SHA-256 comparison with the CLI verify report removed.
    "MB5-cli-digest-unchecked": [(B, '[ "$SC_F_BYTES" = "$V_BYTES" ] && [ "$SC_F_SHA256" = "$V_SHA" ] ||\n  fin 1 verify digest-mismatch',
                                  'true ||\n  fin 1 verify digest-mismatch')],
    # The P12 preview no longer compared with the pinned blob.
    "MB6-p12-pin-unchecked": [(B, 'cmp -s -- "$PREVIEW_COPY" "$SC_RUN_DIR/inputs/p12-preview.git-blob" ||', "true ||")],
    # The P7 revision no longer compared.
    "MB7-p7-revision-unchecked": [(B, '[ "$head" = "$P7_REV" ] || fin 4', "true || fin 4")],
    # sbt stderr merged into the classpath capture.
    "MB8-sbt-stderr-merged": [(B, '>"$CPD/sbt.stdout" 2>"$CPD/sbt.stderr")', '>"$CPD/sbt.stdout" 2>&1)')],
    # archive-extract no longer checks the recorded archive digest.
    "MB9-archive-digest-unchecked": [(BP, '    if _sha(data) != exp_sha:\n        L.fail(L.EX_GATE, "ARCHIVE_DIGEST_MISMATCH"',
                                      '    if False:\n        L.fail(L.EX_GATE, "ARCHIVE_DIGEST_MISMATCH"')],
    # archive-extract no longer checks the member type.
    "MB10-member-type-unchecked": [(BP, "if m.type != tarfile.REGTYPE or not m.isreg() or m.islnk() or m.issym():", "if False:")],
    # The read-back cmp against the standalone copy removed.
    "MB11-readback-cmp-removed": [(B, 'cmp -- "$STANDALONE" "$READBACK" >>"$SC_RUN_DIR/readback/cmp.log" 2>&1 ||', "true ||")],
    # The P7 re-check after sbt removed.
    "MB12-p7-recheck-removed": [(B, "pb_p7_state p7-recheck\n", "true\n")],
    # archive-extract no longer checks the member name.
    "MB13-member-name-unchecked": [(BP, "if m.name != MEMBER:", "if False:")],
}

if not os.path.isfile(os.path.join(ROOT, ".git", "sc-p13-mutation-copy")):
    sys.exit("mutate.py: %s is not a scratch mutation copy" % ROOT)
if MID not in M:
    sys.exit("mutate.py: unknown mutation %s" % MID)
REAL_ROOT = os.path.realpath(ROOT)


def target(path):
    full = os.path.join(ROOT, path)
    if os.path.islink(full) or os.path.realpath(full) != os.path.join(REAL_ROOT, path):
        sys.exit("mutate.py: %s is a symbolic link or is reached through one; refusing" % path)
    return full


texts = {}
for path, old, new in M[MID]:
    s = texts.get(path)
    if s is None:
        with open(target(path)) as f:
            s = f.read()
    if s.count(old) != 1:
        sys.exit("mutate.py %s: pattern found %d times in %s" % (MID, s.count(old), path))
    texts[path] = s.replace(old, new)
for path, s in texts.items():
    with open(target(path), "w") as f:
        f.write(s)
print("applied %s" % MID)
