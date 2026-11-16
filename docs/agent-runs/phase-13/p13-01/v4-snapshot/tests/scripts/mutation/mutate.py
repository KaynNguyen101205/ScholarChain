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
