"""Phase 4K work order 4K-ISSUE-DSE-7 Part B: a static guard that no test runs the anchor capture's --execute on the REAL tree.

After issuance the tracked batch orcid-works-anchor-2026-11-06-b1 is ISSUED, so --execute on the real repository tree would pass
every offline gate, reach the cache gate under datasets/cache and then the transport. This module parses (never imports or runs)
every test source under datasets/tests/ and fails if any of them:
  R1  calls the anchor capture's main() with an argv that may hold --execute (a literal "--execute", or an argv that is not a
      literal list of strings) unless repo_root= is given and is a workspace root, an expression of the form <name>.root or
      self.<name>.root. A missing repo_root defaults to the validator's REPO_ROOT, the real tree, and is refused;
  R2  calls runpy.run_path or runpy.run_module in a function that may pass --execute through sys.argv (a literal "--execute", or a
      sys.argv patch whose value is not a literal list of strings, or no sys.argv patch at all) unless the call sits lexically
      inside a with-statement that roots the validator at a workspace (validator_rooted_at(<name>.root)). That re-rooting is what
      makes the CLI's default repo_root the workspace;
  R3  makes a subprocess or os.system call whose arguments mention --execute in a module that references the anchor capture.
A self-test feeds synthetic sources to the checker, so the guard is shown to catch each form; a coverage check shows it actually
inspected the --execute call sites of the anchor tests. Limits: static text analysis only. It does not follow aliases built at run
time, getattr, exec or indirection through other helpers' parameters; orcid_anchor_fixtures.run_capture also refuses the real root
at run time.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import unittest
from pathlib import Path

import dataset_test_support as support

ANCHOR_MODULE = "capture_orcid_anchor_batch"
ANCHOR_SCRIPT_NAME = "capture_orcid_anchor_batch.py"
EXECUTE = "--execute"


def _mentions_execute(node: ast.AST) -> bool:
    return any(isinstance(item, ast.Constant) and item.value == EXECUTE for item in ast.walk(node))


def _literal_strings(node: ast.AST) -> bool:
    return isinstance(node, (ast.List, ast.Tuple)) and all(isinstance(item, ast.Constant) and isinstance(item.value, str) for item in node.elts)


def _literal_sys_argv(node: ast.AST) -> bool:
    """A sys.argv value: element 0 is the program name (any expression); every later element is a string literal."""
    return isinstance(node, (ast.List, ast.Tuple)) and bool(node.elts) and all(
        isinstance(item, ast.Constant) and isinstance(item.value, str) for item in node.elts[1:])


def _may_execute(argv: ast.AST | None) -> bool:
    if argv is None:
        return True  # main() with no argv reads sys.argv: unknown, so conservative
    return _mentions_execute(argv) or not _literal_strings(argv)


def _is_workspace_root(node: ast.AST | None) -> bool:
    """<name>.root or self.<name>.root, e.g. ws.root, env.root, self.ws.root; never a real-root name."""
    if not (isinstance(node, ast.Attribute) and node.attr == "root"):
        return False
    base = node.value
    if isinstance(base, ast.Name):
        return base.id not in {"support", "vm", "cap", "afx", "fx", "self"}
    return isinstance(base, ast.Attribute) and isinstance(base.value, ast.Name) and base.value.id == "self"


def _call_name(node: ast.Call) -> tuple[str | None, str]:
    func = node.func
    if isinstance(func, ast.Attribute):
        return (func.value.id if isinstance(func.value, ast.Name) else None), func.attr
    if isinstance(func, ast.Name):
        return None, func.id
    return None, ""


def _is_reroot(item: ast.withitem) -> bool:
    call = item.context_expr
    if not isinstance(call, ast.Call):
        return False
    _owner, name = _call_name(call)
    return name == "validator_rooted_at" and bool(call.args) and _is_workspace_root(call.args[0])


def _argv_patches(function: ast.AST) -> list[ast.AST]:
    """The value of every mock.patch.object(sys, "argv", <value>) in the function."""
    found = []
    for node in ast.walk(function):
        if isinstance(node, ast.Call) and _call_name(node)[1] == "object" and len(node.args) >= 3:
            target, attr = node.args[0], node.args[1]
            if isinstance(target, ast.Name) and target.id == "sys" and isinstance(attr, ast.Constant) and attr.value == "argv":
                found.append(node.args[2])
    return found


class Finding:
    def __init__(self, rule: str, line: int, text: str):
        self.rule, self.line, self.text = rule, line, text

    def __repr__(self) -> str:
        return f"{self.rule} line {self.line}: {self.text}"


def check_source(source: str) -> tuple[list[Finding], dict]:
    """Every R1, R2 and R3 finding in one test source, and counts of the call sites inspected."""
    tree = ast.parse(source)
    aliases: set[str] = set()
    main_names: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            for alias in node.names:
                if alias.name == ANCHOR_MODULE:
                    aliases.add(alias.asname or alias.name)
        elif isinstance(node, ast.ImportFrom) and node.module == ANCHOR_MODULE:
            for alias in node.names:
                if alias.name == "main":
                    main_names.add(alias.asname or alias.name)
    references_anchor = bool(aliases or main_names) or ANCHOR_SCRIPT_NAME in source
    findings: list[Finding] = []
    counts = {"main_execute_sites": 0, "runpy_sites": 0}

    def visit(node: ast.AST, function: ast.AST | None, rerooted: bool) -> None:
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.Lambda)):
            function, rerooted = node, False
        if isinstance(node, (ast.With, ast.AsyncWith)) and any(_is_reroot(item) for item in node.items):
            for item in node.items:
                visit(item, function, rerooted)
            for child in node.body:
                visit(child, function, True)
            return
        if isinstance(node, ast.Call):
            owner, name = _call_name(node)
            is_anchor_main = (name == "main" and owner in aliases) or (owner is None and name in main_names)
            if is_anchor_main:
                argv = node.args[0] if node.args else next((k.value for k in node.keywords if k.arg == "argv"), None)
                if _may_execute(argv):
                    counts["main_execute_sites"] += 1
                    root = next((k.value for k in node.keywords if k.arg == "repo_root"), None)
                    if not _is_workspace_root(root):
                        findings.append(Finding("R1", node.lineno, "anchor main() may run --execute without a workspace repo_root"))
            if owner == "runpy" and name in ("run_path", "run_module"):
                counts["runpy_sites"] += 1
                scope = function if function is not None else tree
                patches = _argv_patches(scope)
                risky = _mentions_execute(scope) or not patches or any(not _literal_sys_argv(value) for value in patches)
                if risky and not rerooted:
                    findings.append(Finding("R2", node.lineno, "runpy may run --execute without validator_rooted_at(<workspace>.root)"))
            if references_anchor and ((owner == "subprocess") or (owner == "os" and name in ("system", "popen"))) and _mentions_execute(node):
                findings.append(Finding("R3", node.lineno, "a subprocess passes --execute in a module that references the anchor capture"))
        for child in ast.iter_child_nodes(node):
            visit(child, function, rerooted)

    visit(tree, None, False)
    return findings, counts


def _test_sources() -> list[Path]:
    return sorted(support.TESTS_DIR.glob("*.py"))


class NoRealTreeExecute(unittest.TestCase):
    def test_no_test_module_runs_the_anchor_execute_on_the_real_tree(self):
        offenders = {}
        for path in _test_sources():
            findings, _counts = check_source(path.read_text(encoding="utf-8"))
            if findings:
                offenders[path.name] = findings
        self.assertEqual({}, offenders)

    def test_the_guard_inspected_the_anchor_execute_sites(self):
        """Non-vacuous: the anchor test modules hold --execute call sites, and every one was inspected and is workspace-rooted."""
        totals = {"main_execute_sites": 0, "runpy_sites": 0}
        names = [path.name for path in _test_sources()]
        for name in ("orcid_anchor_fixtures.py", "test_orcid_anchor_capture_verdict.py", "test_orcid_anchor_validator.py",
                     "test_orcid_anchor_preserved_checks.py", "test_orcid_anchor_batch.py"):
            self.assertIn(name, names)
        for path in _test_sources():
            _findings, counts = check_source(path.read_text(encoding="utf-8"))
            for key in totals:
                totals[key] += counts[key]
        self.assertGreaterEqual(totals["main_execute_sites"], 1)  # orcid_anchor_fixtures.run_capture at least
        self.assertGreaterEqual(totals["runpy_sites"], 6)


class GuardSelfTest(unittest.TestCase):
    """Synthetic sources only: each forbidden form is caught, and each allowed form passes."""

    def rules(self, source: str) -> list[str]:
        return [finding.rule for finding in check_source(source)[0]]

    def test_forbidden_forms_are_caught(self):
        for label, source, rule in (
            ("main on the real root", 'import capture_orcid_anchor_batch as cap\ncap.main(["--execute", "--confirm-batch", "b"], repo_root=support.REPO_ROOT)\n', "R1"),
            ("main with no repo_root", 'import capture_orcid_anchor_batch as cap\ncap.main(["--execute"])\n', "R1"),
            ("main on vm.REPO_ROOT", 'import capture_orcid_anchor_batch as c\nc.main(["--execute"], repo_root=vm.REPO_ROOT)\n', "R1"),
            ("main on a REAL constant", 'import capture_orcid_anchor_batch as cap\ncap.main(["--execute"], repo_root=REAL)\n', "R1"),
            ("main on afx.REAL.root-like", 'import capture_orcid_anchor_batch as cap\ncap.main(["--execute"], repo_root=support.root)\n', "R1"),
            ("main with unknown argv", 'import capture_orcid_anchor_batch as cap\ncap.main(argv, repo_root=support.REPO_ROOT)\n', "R1"),
            ("from-import main", 'from capture_orcid_anchor_batch import main\nmain(["--execute"])\n', "R1"),
            ("runpy execute, not rerooted", 'import runpy\ndef t():\n    with mock.patch.object(sys, "argv", ["s", "--execute"]):\n        runpy.run_path("s")\n', "R2"),
            ("runpy with a computed flag", 'import runpy\ndef t():\n    with mock.patch.object(sys, "argv", ["s", flag]):\n        runpy.run_path("s")\n', "R2"),
            ("runpy with no argv patch", 'import runpy\ndef t():\n    runpy.run_path("s")\n', "R2"),
            ("runpy rerooted at the real tree", 'import runpy\ndef t():\n    with afx.validator_rooted_at(support.REPO_ROOT), mock.patch.object(sys, "argv", ["s", "--execute"]):\n        runpy.run_path("s")\n', "R2"),
            ("runpy reroot after the call", 'import runpy\ndef t():\n    with mock.patch.object(sys, "argv", ["s", "--execute"]):\n        runpy.run_path("s")\n    with afx.validator_rooted_at(ws.root):\n        pass\n', "R2"),
            ("subprocess execute", 'import subprocess\nS = "capture_orcid_anchor_batch.py"\nsubprocess.run(["python3", S, "--execute"])\n', "R3"),
        ):
            with self.subTest(case=label):
                self.assertIn(rule, self.rules(source))

    def test_allowed_forms_pass(self):
        for label, source in (
            ("main plan on the real root", 'import capture_orcid_anchor_batch as cap\ncap.main(["--plan"], repo_root=support.REPO_ROOT)\n'),
            ("main execute in a workspace", 'import capture_orcid_anchor_batch as cap\ncap.main(["--execute"], repo_root=ws.root)\n'),
            ("main execute in self.ws", 'import capture_orcid_anchor_batch as cap\ncap.main(argv or ["--execute"], repo_root=self.ws.root)\n'),
            ("runpy plan on the real tree", 'import runpy\ndef t():\n    with mock.patch.object(sys, "argv", ["s", "--plan"]):\n        runpy.run_path("s")\n'),
            ("runpy plan, computed program name", 'import runpy\ndef t():\n    with mock.patch.object(sys, "argv", [str(SCRIPT), "--plan"]):\n        runpy.run_path("s")\n'),
            ("runpy execute rerooted", 'import runpy\ndef t():\n    with afx.validator_rooted_at(ws.root), mock.patch.object(sys, "argv", ["s", "--execute"]):\n        runpy.run_path("s")\n'),
            ("runpy execute, nested reroot", 'import runpy\ndef t():\n    with afx.validator_rooted_at(ws.root):\n        with mock.patch.object(sys, "argv", ["s", "--execute"]):\n            runpy.run_path("s")\n'),
            ("another capture's main", 'import capture_orcid_works_pilot as cap\ncap.main(["--plan"])\n'),
            ("subprocess of another script", 'import subprocess\nsubprocess.run(["python3", "plan_acquisition.py", "--execute"])\n'),
        ):
            with self.subTest(case=label):
                self.assertEqual([], self.rules(source))


if __name__ == "__main__":
    unittest.main()
