"""Work orders 5A-DSE-A2-R3 to R6 (records 327, 330, 351, 358 and 378): the runtime egress guard, _egress_guard/__init__.py.

WHAT THIS SHOWS. The guard is installed before any test module's code runs, in this process and in every Python child of
it, and no test module can switch it off by any supported means: its policy is captured at installation, so assigning,
patching or clearing a module attribute changes nothing, and every other module is held to read-only access (record 351
finding 1). Every record 330 BypassesAreReal form, run for real, is refused when its destination is not the literal
127.0.0.1 and is not refused when it is. The process policy refuses every process but a guarded Python child (argv[0] the
interpreter, PYTHON* environment unchanged, no user site; finding 2), the TLS test's openssl certificate request (and,
work order 5A-DSE-BC-R4-2, tests/datasets' three TestPki commands in a te14-pki-<8> temporary directory), `git -C
<repository root> show <commit>:<path>` and uname -p (finding 4), each resolved as the kernel will run it (finding 3), and
fork_exec runs only the exact process Popen's check has just allowed (finding 5). A refusal that a library or a test
swallows still fails the test, and so does an unexpected refusal inside expect_refusal. Record 358 D14a BC-R4-1: git keeps
the GIT_* variables the guarded process started with (trusted startup configuration); an added or changed one is refused.
Work order 5A-DSE-A2-R6 (record 378 finding 1): a guarded Python child is held to the same rule, so its own snapshot never
holds a GIT_* value its parent added or changed.

NETWORK USE. Nothing leaves this host, even if the guard were broken. Every refused destination is 127.0.0.2 (a loopback
address that is not the literal 127.0.0.1) or the name localhost; the allowed controls use 127.0.0.1 port 9, where nothing
listens. The real operations run in Python child processes, which install the guard exactly as every child of a guarded
run does (child/sitecustomize.py). In this process the audit hook is driven through sys.audit, which performs no
operation, so the names api.openalex.org and 0.0.0.0 appear there only. Each process refused here would be harmless if it
ran (true, openssl version, a Python that runs pass, or a script this test writes that only creates a marker file).
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import json
import os
import subprocess
import sys
import sysconfig
import tempfile
import textwrap
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support

GUARD = _egress_guard
GUARD_DIR = support.TESTS_DIR / "_egress_guard"
CHILD_HOOK = GUARD_DIR / "child" / "sitecustomize.py"
OFF = "127.0.0.2"  # loopback, but not the literal 127.0.0.1: refused, and harmless if it were not
NAME = "localhost"  # a name, not a literal: refused before it is resolved
PORT = 9  # nothing listens on 127.0.0.1:9, so an allowed control fails with ConnectionRefusedError
CHILD_ENVIRONMENT = {key: value for key, value in os.environ.items() if "proxy" not in key.lower()}  # urllib reads proxies
COMMIT = "4255f3b2"  # a commit of this repository (the code that ran batch b1, record 242)
# What a module other than this one may read from the guard, and only by reading `_egress_guard.<name>` (record 351).
READ_ONLY_GUARD_NAMES = frozenset({"EgressRefused", "installed", "refusals", "unreported", "LOOPBACK",
                                   "EXIT_UNREPORTED_REFUSAL"})


def first_statement_of(tree):
    """The first statement of a module after its docstring and any __future__ import."""
    body = tree.body
    index = 1 if body and isinstance(body[0], ast.Expr) and isinstance(getattr(body[0].value, "value", None), str) else 0
    while index < len(body) and isinstance(body[index], ast.ImportFrom) and body[index].module == "__future__":
        index += 1
    return body[index] if index < len(body) else None


def first_statement(path):
    return first_statement_of(ast.parse(path.read_text(encoding="utf-8")))


def imports(path):
    found = set()
    for node in ast.walk(ast.parse(path.read_text(encoding="utf-8"))):
        if isinstance(node, ast.Import):
            found |= {alias.name for alias in node.names}
        elif isinstance(node, ast.ImportFrom):
            found.add(node.module)
    return found


def guard_access_problems(source):
    """Record 351 finding 1, the static rule for every datasets/tests module but this one: the guard is named only by the
    first statement (`import _egress_guard`) and by reading `_egress_guard.<name>` for a name in READ_ONLY_GUARD_NAMES,
    used as it is (called, caught, compared, assigned to a name) and not reached through. Any other use of the name (an
    argument, an alias, a store, a deletion, a patch target, a second import, `from _egress_guard import`) and any string
    other than a docstring that names it (a patch target, a sys.modules key, a dynamic import) is reported."""
    tree = ast.parse(source)
    first = first_statement_of(tree)
    parents = {child: node for node in ast.walk(tree) for child in ast.iter_child_nodes(node)}
    docstrings = {id(node.body[0].value) for node in ast.walk(tree)
                  if isinstance(node, (ast.Module, ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef)) and node.body
                  and isinstance(node.body[0], ast.Expr) and isinstance(getattr(node.body[0].value, "value", None), str)}
    problems = []
    for node in ast.walk(tree):
        text = ast.unparse(node) if not isinstance(node, (ast.arg, ast.alias)) else getattr(node, "arg", None) or node.name
        if isinstance(node, (ast.Import, ast.ImportFrom)):
            if isinstance(node, ast.ImportFrom) and (node.module or "").split(".")[0] == "_egress_guard":
                problems.append(f"imports from the guard: {text}")
            elif node is not first and any(alias.name.split(".")[0] == "_egress_guard" for alias in node.names):
                problems.append(f"imports the guard a second time: {text}")
            elif any(alias.asname == "_egress_guard" for alias in node.names):
                problems.append(f"binds another module to the guard's name: {text}")
        elif isinstance(node, ast.Name) and node.id == "_egress_guard":
            parent = parents.get(node)
            if not (isinstance(node.ctx, ast.Load) and isinstance(parent, ast.Attribute) and parent.value is node
                    and isinstance(parent.ctx, ast.Load) and parent.attr in READ_ONLY_GUARD_NAMES
                    and not isinstance(parents.get(parent), ast.Attribute)):
                problems.append(f"uses the guard beyond reading a read-only name: {ast.unparse(parent or node)}")
        elif isinstance(node, ast.arg) and node.arg == "_egress_guard":
            problems.append(f"binds a parameter to the guard's name: {text}")
        elif isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef)) and node.name == "_egress_guard":
            problems.append(f"binds a definition to the guard's name: {node.name}")
        elif isinstance(node, (ast.Global, ast.Nonlocal)) and "_egress_guard" in node.names:
            problems.append(f"declares the guard's name: {text}")
        elif isinstance(node, ast.Constant) and isinstance(node.value, str) and "_egress_guard" in node.value \
                and id(node) not in docstrings:
            problems.append(f"a string names the guard: {node.value!r}")
    return problems


def write_marker_script(path, marker):
    """A test-written executable that only creates `marker` (and prints nothing): what runs if a refused process ran."""
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(f"#!/bin/sh\n: > '{marker}'\n", encoding="utf-8")
    path.chmod(0o755)
    return path


def openssl_argv(program, directory):
    """The TLS test's certificate request (test_openalex_venue_year_tls.LoopbackTlsTests.setUpClass), into directory."""
    shape = list(GUARD.OPENSSL_SHAPE)
    shape[shape.index(None)] = str(Path(directory) / "key.pem")
    shape[shape.index(None)] = str(Path(directory) / "certificate.pem")
    return [program] + shape


def testpki_argv(program, directory, index, operands=None):
    """TestPki's openssl command `index` (tests/datasets/loopback_tls.py), every file operand <directory>/<its basename>
    unless `operands` maps that basename to another value."""
    argv = [program]
    for item in GUARD.TESTPKI_SHAPES[index]:
        argv.append((operands or {}).get(item[0], str(Path(directory) / item[0])) if type(item) is tuple else item)
    return argv


def testpki_basenames(index):
    return [item[0] for item in GUARD.TESTPKI_SHAPES[index] if type(item) is tuple]


def temporary_directory(test, **names):
    directory = tempfile.TemporaryDirectory(**names)
    test.addCleanup(directory.cleanup)
    return Path(directory.name)


def without(environment, *names):
    return {key: value for key, value in environment.items() if key not in names and not key.startswith(names)}


class Installation(unittest.TestCase):
    def test_every_module_here_imports_the_guard_as_its_first_statement(self):
        """A run of any one module installs the guard before that module's own code (and before what it imports)."""
        paths = sorted(support.TESTS_DIR.glob("*.py"))
        self.assertIn(support.TESTS_DIR / "test_openalex_venue_year_tls.py", paths)
        for path in paths:
            with self.subTest(path=path.name):
                statement = first_statement(path)
                self.assertIsInstance(statement, ast.Import)
                self.assertEqual([("_egress_guard", None)], [(alias.name, alias.asname) for alias in statement.names])

    def test_discovery_imports_the_guard_package_before_any_module(self):
        """unittest discovery imports a package directory of the start directory whatever the pattern, in sorted order;
        nothing it could import (a .py file or a package) sorts before the guard, and the start directory is no package."""
        entries = sorted(os.listdir(support.TESTS_DIR))
        self.assertFalse((support.TESTS_DIR / "__init__.py").exists())
        self.assertTrue((GUARD_DIR / "__init__.py").is_file())
        before = entries[:entries.index("_egress_guard")]
        for entry in before:
            with self.subTest(entry=entry):
                path = support.TESTS_DIR / entry
                self.assertFalse(entry.endswith(".py"))
                self.assertFalse((path / "__init__.py").exists())

    def test_the_guard_package_holds_the_guard_and_the_child_hook_only(self):
        """No other Python file lives below datasets/tests, so nothing escapes NetworkInspection, which reads *.py there."""
        nested = sorted(str(path.relative_to(support.TESTS_DIR)) for path in support.TESTS_DIR.rglob("*.py")
                        if path.parent != support.TESTS_DIR)
        self.assertEqual(["_egress_guard/__init__.py", "_egress_guard/child/sitecustomize.py"], nested)
        self.assertEqual({"atexit", "os", "re", "socket", "subprocess", "sys", "tempfile", "threading", "types",
                          "unittest.result", "_posixsubprocess"}, imports(GUARD_DIR / "__init__.py"))
        self.assertEqual({"importlib.util", "os", "sys"}, imports(CHILD_HOOK))

    def test_the_guard_is_installed_in_this_process(self):
        self.assertTrue(GUARD.installed())
        self.assertEqual("127.0.0.1", GUARD.LOOPBACK)
        self.assertEqual(str(GUARD_DIR / "child"), os.environ["PYTHONPATH"].split(os.pathsep)[0])
        self.assertEqual("1", os.environ["PYTHONNOUSERSITE"])

    def test_a_python_child_installs_the_guard_before_its_own_code(self):
        source = "import sys\nguard = sys.modules['_egress_guard']\nprint(guard.installed(), guard.__file__)\n"
        result = subprocess.run([sys.executable, "-B", "-c", source], capture_output=True, text=True, timeout=60,
                                cwd=support.REPO_ROOT, env=CHILD_ENVIRONMENT, check=False)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(f"True {GUARD_DIR / '__init__.py'}", result.stdout.strip())


class ReadOnlyGuardAccess(unittest.TestCase):
    """Record 351 finding 1: only this module uses more of the guard than its read-only names."""

    def test_every_other_module_reads_the_guard_only(self):
        paths = sorted(path for path in support.TESTS_DIR.glob("*.py") if path.name != Path(__file__).name)
        self.assertGreater(len(paths), 40)
        for path in paths:
            with self.subTest(path=path.name):
                self.assertEqual([], guard_access_problems(path.read_text(encoding="utf-8")))

    def test_each_write_or_reach_through_form_is_reported(self):
        header = '"""A module that mentions _egress_guard in its docstring."""\nimport _egress_guard\nimport sys\n'
        forms = {
            "assignment": "_egress_guard.LOOPBACK = '127.0.0.2'\n",
            "deletion": "del _egress_guard.LOOPBACK\n",
            "clear": "_egress_guard.CHECKS.clear()\n",
            "patch.object": "mock.patch.object(_egress_guard, 'LOOPBACK', '127.0.0.2').start()\n",
            "patch by name": "mock.patch('_egress_guard.LOOPBACK', '127.0.0.2').start()\n",
            "setattr": "setattr(_egress_guard, 'LOOPBACK', '127.0.0.2')\n",
            "vars": "vars(_egress_guard)['LOOPBACK'] = '127.0.0.2'\n",
            "alias": "guard = _egress_guard\n",
            "second import": "import _egress_guard as guard\n",
            "from import": "from _egress_guard import expect_refusal\n",
            "sys.modules": "sys.modules['_egress_guard'].LOOPBACK = '127.0.0.2'\n",
            "dynamic import": "importlib.import_module('_egress_guard')\n",
            "take refusals": "_egress_guard.take_refusals()\n",
            "expect_refusal": "_egress_guard.expect_refusal('socket.connect')\n",
            "reach through a read-only name": "_egress_guard.installed.__code__ = (lambda: True).__code__\n",
            "rebinding the name": "_egress_guard = None\n",
            "a parameter": "def f(_egress_guard):\n    pass\n",
            "another module under the name": "import json as _egress_guard\n",
            "a global declaration": "def g():\n    global _egress_guard\n",
        }
        self.assertEqual([], guard_access_problems(header))
        for name, form in forms.items():
            with self.subTest(form=name):
                self.assertTrue(guard_access_problems(header + form), form)

    def test_reading_the_read_only_names_is_allowed(self):
        source = ('"""Mentions _egress_guard."""\nimport _egress_guard\n'
                  "try:\n    pass\nexcept _egress_guard.EgressRefused:\n    pass\n"
                  "assert _egress_guard.installed()\nhost = _egress_guard.LOOPBACK\nseen = _egress_guard.refusals()\n"
                  "missed = _egress_guard.unreported()\ncode = _egress_guard.EXIT_UNREPORTED_REFUSAL\n")
        self.assertEqual([], guard_access_problems(source))


class PolicyIsCaptured(unittest.TestCase):
    """Record 351 finding 1: the policy the hook and the wrappers use was captured at installation."""

    def test_patching_the_public_policy_changes_nothing_the_guard_does(self):
        patches = (mock.patch.object(GUARD, "LOOPBACK", OFF), mock.patch.object(GUARD, "CHECKS", {}),
                   mock.patch.object(GUARD, "problem", lambda event, args: None),
                   mock.patch.object(GUARD, "_address_problem", lambda address: None, create=True),
                   mock.patch.object(GUARD, "_name_problem", lambda host: None, create=True))
        for patch in patches:
            patch.start()
        try:
            self.assertFalse(GUARD.installed())  # installed() reports the change
            with GUARD.expect_refusal("socket.connect"):
                sys.audit("socket.connect", None, (OFF, PORT))
            with GUARD.expect_refusal("socket.getaddrinfo"):
                sys.audit("socket.getaddrinfo", OFF, PORT, 0, 0, 0)
            with GUARD.expect_refusal("subprocess.Popen"):
                subprocess.run(["true"], check=False)
        finally:
            for patch in reversed(patches):
                patch.stop()
        self.assertTrue(GUARD.installed())

    def test_the_public_checks_cannot_be_cleared_or_changed(self):
        with self.assertRaises(AttributeError):
            GUARD.CHECKS.clear()
        with self.assertRaises(TypeError):
            GUARD.CHECKS["socket.connect"] = lambda args: None
        with self.assertRaises(TypeError):
            GUARD.SOCKET_WRAPPERS["connect"] = None
        with GUARD.expect_refusal("socket.connect"):
            sys.audit("socket.connect", None, (OFF, PORT))

    def test_take_refusals_is_gone_and_expect_refusal_names_its_events(self):
        self.assertFalse(hasattr(GUARD, "take_refusals"))
        with self.assertRaises(TypeError):
            GUARD.expect_refusal()

    def test_an_unexpected_refusal_inside_expect_refusal_still_fails_the_test(self):
        class Expected(unittest.TestCase):
            def test_it(self):
                with GUARD.expect_refusal("socket.connect"):
                    sys.audit("socket.connect", None, (OFF, PORT))

        class Unexpected(unittest.TestCase):
            def test_it(self):
                with GUARD.expect_refusal("socket.connect"):
                    try:
                        sys.audit("socket.getaddrinfo", OFF, PORT, 0, 0, 0)
                    except BaseException:  # noqa: B902 - a refusal of an event the block did not name, swallowed
                        pass
                    sys.audit("socket.connect", None, (OFF, PORT))

        class UnexpectedLeaving(unittest.TestCase):
            def test_it(self):
                with GUARD.expect_refusal("socket.connect"):
                    sys.audit("socket.getaddrinfo", OFF, PORT, 0, 0, 0)

        expected, unexpected, leaving = unittest.TestResult(), unittest.TestResult(), unittest.TestResult()
        Expected("test_it").run(expected)
        Unexpected("test_it").run(unexpected)
        UnexpectedLeaving("test_it").run(leaving)
        self.assertTrue(expected.wasSuccessful(), expected.failures + expected.errors)
        self.assertEqual(([], 1), (unexpected.errors, len(unexpected.failures)))
        self.assertIn("egress guard refused socket.getaddrinfo", unexpected.failures[0][1])
        self.assertEqual(([], 1), (leaving.failures, len(leaving.errors)))
        self.assertIn("egress guard refused socket.getaddrinfo", leaving.errors[0][1])
        self.assertEqual([], GUARD.unreported())


class HookPolicy(unittest.TestCase):
    """The audit hook in this process, driven through sys.audit (which performs no operation)."""

    REFUSED = (
        ("socket.connect", (None, ("api.openalex.org", 443))),
        ("socket.connect", (None, (OFF, 443))),
        ("socket.connect", (None, ("127.000.000.001", 443))),
        ("socket.connect", (None, ("::1", 443, 0, 0))),
        ("socket.connect", (None, "/run/some.sock")),
        ("socket.connect", (None, (b"127.0.0.1", 443))),
        ("socket.bind", (None, ("0.0.0.0", 0))),
        ("socket.bind", (None, ("", 0))),
        ("socket.sendto", (None, ("api.openalex.org", 53))),
        ("socket.sendmsg", (None, (OFF, PORT))),
        ("socket.getaddrinfo", ("api.openalex.org", 443, 0, 0, 0)),
        ("socket.getaddrinfo", (None, 443, 0, 0, 0)),
        ("socket.getaddrinfo", (b"127.0.0.1", 443, 0, 0, 0)),
        ("socket.gethostbyname", (NAME,)),
        ("socket.gethostbyaddr", ("127.0.0.1",)),
        ("socket.getnameinfo", (("127.0.0.1", 80), 0)),
        ("socket.__new__", (None, 17, 3, 0)),  # AF_PACKET
        ("webbrowser.open", ("https://api.openalex.org/works",)),
        ("os.system", (b"true",)),
        ("os.startfile", ("x", None, None, None, None)),
        ("subprocess.Popen", ("curl", ["curl", "https://api.openalex.org/works"], None, None)),
        ("subprocess.Popen", ("/bin/sh", ["/bin/sh", "-c", "true"], None, None)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-I", "-c", "pass"], None, None)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-BE", "-c", "pass"], None, None)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-S", "x.py"], None, None)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-c", "pass"], None, {"PATH": os.environ.get("PATH", "")})),
        # Record 351 finding 2: the user site, another PYTHON* variable, another PYTHONPATH; a -W category Python imports
        # before site; and argv[0] (from which Python finds a pyvenv.cfg and its site-packages) not the interpreter.
        ("subprocess.Popen", (sys.executable, [sys.executable, "-B", "-c", "pass"], None,
                              without(dict(os.environ), "PYTHONNOUSERSITE"))),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-B", "-c", "pass"], None,
                              dict(os.environ, PYTHONUSERBASE="/nonexistent/userbase"))),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-B", "-c", "pass"], None,
                              dict(os.environ, PYTHONHOME="/nonexistent/home"))),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-B", "-c", "pass"], None,
                              dict(os.environ, PYTHONPLATLIBDIR="nonexistent"))),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-B", "-c", "pass"], None,
                              dict(os.environ, PYTHONPATH=os.environ["PYTHONPATH"] + os.pathsep + "/nonexistent/path"))),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-W", "ignore::antigravity.Warning", "-c", "pass"], None, None)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-Wignore::json.JSONDecodeError", "-c", "pass"], None, None)),
        ("subprocess.Popen", (sys.executable, ["python3", "-B", "-c", "pass"], None, None)),
        ("subprocess.Popen", (sys.executable, ["/nonexistent/venv/bin/python3", "-B", "-c", "pass"], None, None)),
        ("subprocess.Popen", ("git", ["git", "fetch", "origin"], None, None)),
        ("subprocess.Popen", ("git", ["git", "show", "--ext-diff"], None, None)),
        ("os.posix_spawn", ("/bin/true", ["true"], {})),
        ("os.exec", ("/bin/true", ["true"], None)),
        ("os.spawn", (0, "/bin/true", ["true"], None)),
        ("import", ("ctypes", None, [], [], [])),
        ("import", ("_ctypes", None, [], [], [])),
        ("import", ("_xxsubinterpreters", None, [], [], [])),
        ("import", ("_posixsubprocess", None, [], [], [])),
        ("ctypes.dlopen", (None,)),
        ("ctypes.dlsym", (None, "connect")),
        ("cpython.PyInterpreterState_New", ()),
    )
    ALLOWED = (
        ("socket.connect", (None, ("127.0.0.1", PORT))),
        ("socket.bind", (None, ("127.0.0.1", 0))),
        ("socket.sendto", (None, ("127.0.0.1", PORT))),
        ("socket.sendmsg", (None, None)),
        ("socket.getaddrinfo", ("127.0.0.1", PORT, 0, 0, 0)),
        ("socket.gethostbyname", ("127.0.0.1",)),
        # A client library is judged at its socket, not by the host its connection object names (a test may route it).
        ("http.client.connect", (None, "api.openalex.org", 443)),
        ("smtplib.connect", (None, "mail.example.org", 25)),
        ("socket.__new__", (None, 2, 1, 0)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-B", "-c", "pass"], None, None)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-B", "-c", "pass"], None, dict(os.environ))),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-X", "dev", "-W", "error", "-u", "x.py", "-I"], None, None)),
        ("subprocess.Popen", (sys.executable, [sys.executable, "-W", "ignore::DeprecationWarning", "-c", "pass"], None, None)),
        ("import", ("json", None, [], [], [])),
        ("open", ("x", "r", 0)),
    )

    def test_each_refused_event_raises_in_this_process(self):
        for event, args in self.REFUSED:
            with self.subTest(event=event, args=str(args)[:200]):
                with GUARD.expect_refusal(event) as refused:
                    sys.audit(event, *args)
                self.assertEqual(1, len(refused.refusals))
                self.assertTrue(refused.refusals[0].startswith(f"egress guard refused {event}: "), refused.refusals)

    def test_each_allowed_event_is_allowed(self):
        for event, args in self.ALLOWED:
            with self.subTest(event=event, args=str(args)[:200]):
                self.assertIsNone(GUARD.problem(event, args))
        sys.audit("socket.connect", None, ("127.0.0.1", PORT))  # through the hook itself: no refusal
        sys.audit("socket.getaddrinfo", "127.0.0.1", PORT, 0, 0, 0)

    def test_a_block_that_is_not_refused_fails(self):
        with self.assertRaises(AssertionError):
            with GUARD.expect_refusal("socket.connect"):
                sys.audit("socket.connect", None, ("127.0.0.1", PORT))
        with self.assertRaises(ValueError):  # another exception passes through
            with GUARD.expect_refusal("socket.connect"):
                raise ValueError("x")

    def test_a_swallowed_refusal_still_fails_the_test_that_ran(self):
        class Swallowing(unittest.TestCase):
            def test_it(self):
                try:
                    sys.audit("socket.connect", None, ("api.openalex.org", 443))
                except BaseException:  # noqa: B902 - what a careless library does
                    pass

        class Propagating(unittest.TestCase):
            def test_it(self):
                sys.audit("socket.connect", None, ("api.openalex.org", 443))

        swallowed, propagated = unittest.TestResult(), unittest.TestResult()
        Swallowing("test_it").run(swallowed)
        Propagating("test_it").run(propagated)
        self.assertEqual(([], 1), (swallowed.errors, len(swallowed.failures)))
        self.assertIn("egress guard refused socket.connect", swallowed.failures[0][1])
        self.assertEqual(([], 1), (propagated.failures, len(propagated.errors)))  # one report, not two
        self.assertIn("EgressRefused", propagated.errors[0][1])
        self.assertEqual([], GUARD.unreported())

    def test_refusal_is_a_base_exception(self):
        self.assertFalse(issubclass(GUARD.EgressRefused, Exception))


@unittest.skipIf(GUARD.OPENSSL is None or GUARD.GIT is None or GUARD.UNAME is None, "openssl, git or uname is missing")
class PinnedTools(unittest.TestCase):
    """Record 351 finding 4: openssl, git and uname are allowed in one form each, without their configuration variables."""

    def setUp(self):
        self.tmp = temporary_directory(self)
        self.clean = without(dict(os.environ), "GIT_", "OPENSSL_")

    def popen(self, argv, env=None, executable=None, cwd=None):
        return GUARD.problem("subprocess.Popen", (executable or argv[0], argv, cwd, env))

    def test_the_allowed_forms(self):
        root = str(support.REPO_ROOT)
        self.assertIsNone(self.popen(openssl_argv(GUARD.OPENSSL, self.tmp), self.clean))
        self.assertIsNone(self.popen(openssl_argv("openssl", self.tmp), self.clean))
        self.assertIsNone(self.popen(["git", "-C", root, "show", f"{COMMIT}:datasets/README.md"], self.clean))
        self.assertIsNone(self.popen(["git", "-C", ".", "show", f"{COMMIT}:README.md"], self.clean, cwd=root))
        self.assertIsNone(self.popen(["uname", "-p"]))

    def test_every_other_form_is_refused(self):
        root = str(support.REPO_ROOT)
        request = openssl_argv(GUARD.OPENSSL, self.tmp)
        refused = {
            "openssl version": (["openssl", "version"], self.clean),
            "openssl req -help": (["openssl", "req", "-help"], self.clean),
            "openssl x509": (["openssl", "x509", "-in", "a.pem"], self.clean),
            "openssl s_client": (["openssl", "s_client", "-connect", f"{OFF}:{PORT}"], self.clean),
            "openssl req -engine": (request[:2] + ["-engine", "marker"] + request[2:], self.clean),
            "openssl req -config": (request + ["-config", str(self.tmp / "openssl.cnf")], self.clean),
            "openssl with OPENSSL_CONF": (request, dict(self.clean, OPENSSL_CONF=str(self.tmp / "openssl.cnf"))),
            "openssl with OPENSSL_MODULES": (request, dict(self.clean, OPENSSL_MODULES=str(self.tmp))),
            "openssl with an option as a file": (request[:9] + ["-engine"] + request[10:], self.clean),
            "git show": (["git", "show"], self.clean),
            "git show HEAD": (["git", "show", "HEAD"], self.clean),
            "git without -C": (["git", "show", f"{COMMIT}:README.md"], self.clean),
            "git -C another directory": (["git", "-C", str(self.tmp), "show", f"{COMMIT}:README.md"], self.clean),
            "git a revision that is no hex commit": (["git", "-C", root, "show", "HEAD:README.md"], self.clean),
            "git a whole commit": (["git", "-C", root, "show", COMMIT], self.clean),
            "git a parent directory": (["git", "-C", root, "show", f"{COMMIT}:datasets/../README.md"], self.clean),
            "git show --textconv": (["git", "-C", root, "show", "--textconv", f"{COMMIT}:README.md"], self.clean),
            "git -c": (["git", "-c", "x=y", "-C", root, "show", f"{COMMIT}:README.md"], self.clean),
            "git log": (["git", "log"], self.clean),
            "git with GIT_CONFIG_COUNT": (["git", "-C", root, "show", f"{COMMIT}:README.md"],
                                          dict(self.clean, GIT_CONFIG_COUNT="1", GIT_CONFIG_KEY_0="core.pager",
                                               GIT_CONFIG_VALUE_0="cat")),
            "git with GIT_DIR": (["git", "-C", root, "show", f"{COMMIT}:README.md"], dict(self.clean, GIT_DIR=str(self.tmp))),
            "uname": (["uname"], None),
            "uname -a": (["uname", "-a"], None),
            "uname -p -n": (["uname", "-p", "-n"], None),
        }
        for name, (argv, env) in refused.items():
            with self.subTest(form=name):
                self.assertTrue(self.popen(argv, env), argv)
        # git dispatches on argv[0]: the git program run as git-upload-pack is not `git show`.
        self.assertTrue(self.popen(["git-upload-pack", root], self.clean, executable=GUARD.GIT))
        self.assertTrue(self.popen(["uname-p", "-p"], executable=GUARD.UNAME))

    def test_record_351_git_textconv_through_the_environment_is_refused(self):
        """Record 351 finding 4's input: GIT_CONFIG_* naming an attributes file and a textconv command. The textconv
        command is a test-written script that only creates a marker file; it does not run."""
        marker = self.tmp / "textconv-ran"
        textconv = write_marker_script(self.tmp / "textconv.sh", marker)
        attributes = self.tmp / "attributes"
        attributes.write_text("* diff=marker\n", encoding="utf-8")
        environment = dict(os.environ, GIT_CONFIG_COUNT="2", GIT_CONFIG_KEY_0="core.attributesFile",
                           GIT_CONFIG_VALUE_0=str(attributes), GIT_CONFIG_KEY_1="diff.marker.textconv",
                           GIT_CONFIG_VALUE_1=str(textconv))
        for argv in (["git", "show", "HEAD"], ["git", "-C", str(support.REPO_ROOT), "show", f"{COMMIT}:README.md"]):
            with self.subTest(argv=argv):
                with GUARD.expect_refusal("subprocess.Popen"):
                    subprocess.run(argv, env=environment, capture_output=True, timeout=60, check=False)
        self.assertFalse(marker.exists())

    def test_record_358_git_show_keeps_the_startup_git_variables(self):
        """Record 358 D14a BC-R4-1: the intended workflow (tests/datasets' `git -C <root> show <commit>:<path>` with the
        inherited environment) is allowed whatever GIT_* variables this process started with, since the startup
        configuration is trusted; a GIT_* variable added or changed since then is refused."""
        root = str(support.REPO_ROOT)
        argv = ["git", "-C", root, "show", f"{COMMIT}:README.md"]
        self.assertIsNone(self.popen(argv))
        self.assertIsNone(self.popen(argv, dict(os.environ)))
        startup = {key: value for key, value in os.environ.items() if key.startswith("GIT_")}
        for key in startup:
            with self.subTest(removed=key):
                self.assertIsNone(self.popen(argv, without(dict(os.environ), key)))
        changed = {"GIT_EDITOR": os.environ.get("GIT_EDITOR", "") + "-changed", "GIT_PAGER": "cat",
                   "GIT_CONFIG_PARAMETERS": "'core.pager=cat'"}
        for key, value in changed.items():
            with self.subTest(changed=key):
                reason = self.popen(argv, dict(os.environ, **{key: value}))
                self.assertIn(f"git with {key} in its environment, added or changed since this process started", reason)

    def test_record_358_a_guarded_child_trusts_the_git_variables_it_inherited(self):
        """Run for real in a guarded Python child started with this process's environment, so every GIT_* variable it has
        is one this process started with (work order 5A-DSE-A2-R6, record 378 finding 1: the test no longer adds one for
        the child, which the guard now refuses). The child's GIT_* variables are exactly this process's; `git show` with
        them runs, and with each one removed; each one changed, or a GIT_* variable added, is refused before git starts.
        The removed and changed cases exist for each GIT_* variable this test process started with (for example the
        GIT_EDITOR a session sets); a process that started with none shows the inherited run and the addition only."""
        startup = {key: value for key, value in CHILD_ENVIRONMENT.items() if key.startswith("GIT_")}
        added = next(name for name in ("GIT_PAGER", "GIT_CONFIG_PARAMETERS", "GIT_DIR", "GIT_WORK_TREE") if name not in startup)
        source = textwrap.dedent(f"""\
            import json, os, subprocess, sys
            guard = sys.modules["_egress_guard"]
            argv = ["git", "-C", {str(support.REPO_ROOT)!r}, "show", "{COMMIT}:README.md"]
            inherited = sorted([key, value] for key, value in os.environ.items() if key.startswith("GIT_"))
            cases = [("inherited", None), ("added", dict(os.environ, {added}="cat"))]
            for key in sorted(dict(inherited)):
                cases.append(("removed " + key, {{k: v for k, v in os.environ.items() if k != key}}))
                cases.append(("changed " + key, dict(os.environ, **{{key: os.environ[key] + "-changed"}})))
            results = {{}}
            for name, env in cases:
                try:
                    results[name] = ["ran", subprocess.run(argv, env=env, capture_output=True, timeout=60, check=False).returncode]
                except guard.EgressRefused as error:
                    results[name] = ["refused", error.event]
            print(json.dumps({{"inherited": inherited, "results": results}}))
            """)
        argv = [sys.executable, "-B", "-c", source]
        self.assertIsNone(GUARD.problem("subprocess.Popen", (argv[0], argv, str(support.REPO_ROOT), CHILD_ENVIRONMENT)))
        result = subprocess.run(argv, capture_output=True, text=True, timeout=120, cwd=support.REPO_ROOT,
                                env=CHILD_ENVIRONMENT, check=False)
        # The child's refusals happened outside any test, so it exits EXIT_UNREPORTED_REFUSAL after printing.
        self.assertEqual(GUARD.EXIT_UNREPORTED_REFUSAL, result.returncode, result.stderr)
        printed = json.loads(result.stdout.strip().splitlines()[-1])
        self.assertEqual(sorted([key, value] for key, value in startup.items()), printed["inherited"])
        expected = {"inherited": ["ran", 0], "added": ["refused", "subprocess.Popen"]}
        for key in startup:
            expected[f"removed {key}"] = ["ran", 0]
            expected[f"changed {key}"] = ["refused", "subprocess.Popen"]
        self.assertEqual(expected, printed["results"])
        for key in sorted(startup) + [added]:
            self.assertIn(f"git with {key} in its environment, added or changed since this process started", result.stderr)

    def test_record_378_a_python_child_started_with_an_added_git_variable_is_refused(self):
        """Record 378 finding 1's input: a Python child started with GIT_CONFIG_COUNT, GIT_CONFIG_KEY_0=core.pager and
        GIT_CONFIG_VALUE_0 naming a test-written script, which would then run `git -C <root> show <commit>:README.md`. Its
        own guard would trust those variables as startup configuration, so the child is refused before it starts; the
        script only creates a marker file and does not run. GIT_DIR added, an inherited GIT_* changed (or GIT_EDITOR added
        when none is inherited) and a GIT_* added to this process's own environment are refused the same way; a child
        whose GIT_* variables are removed is allowed."""
        root = str(support.REPO_ROOT)
        marker = self.tmp / "pager-ran"
        pager = write_marker_script(self.tmp / "pager.sh", marker)
        source = f"import subprocess\nsubprocess.run(['git', '-C', {root!r}, 'show', '{COMMIT}:README.md'], check=False)\n"
        argv = [sys.executable, "-B", "-c", source]
        startup = {key: value for key, value in CHILD_ENVIRONMENT.items() if key.startswith("GIT_")}
        changed = sorted(startup)[0] if startup else "GIT_EDITOR"
        refused = {
            "core.pager": (dict(CHILD_ENVIRONMENT, GIT_CONFIG_COUNT="1", GIT_CONFIG_KEY_0="core.pager",
                                GIT_CONFIG_VALUE_0=str(pager)), "GIT_CONFIG_COUNT"),
            "GIT_DIR": (dict(CHILD_ENVIRONMENT, GIT_DIR=str(self.tmp)), "GIT_DIR"),
            "changed": (dict(CHILD_ENVIRONMENT, **{changed: startup.get(changed, "") + "-changed"}), changed),
        }
        for name, (environment, key) in refused.items():
            with self.subTest(case=name):
                reason = GUARD.problem("subprocess.Popen", (argv[0], argv, root, environment)) or ""
                self.assertTrue(reason.startswith("a Python child with "), reason)
                self.assertIn(key, reason)
                self.assertIn("in its environment, added or changed since this process started", reason)
                with GUARD.expect_refusal("subprocess.Popen"):
                    subprocess.run(argv, cwd=root, env=environment, capture_output=True, timeout=120, check=False)
        with mock.patch.dict(os.environ, {"GIT_PAGER": startup.get("GIT_PAGER", "cat") + "-changed"}):
            self.assertIn("a Python child with GIT_PAGER in its environment, added or changed since this process started",
                          GUARD.problem("subprocess.Popen", (argv[0], argv, root, None)))
            with GUARD.expect_refusal("subprocess.Popen"):
                subprocess.run(argv, cwd=root, capture_output=True, timeout=120, check=False)
        self.assertIsNone(GUARD.problem("subprocess.Popen", (argv[0], argv, root, without(CHILD_ENVIRONMENT, "GIT_"))))
        self.assertFalse(marker.exists())

    def test_openssl_with_a_configuration_file_is_refused(self):
        configuration = self.tmp / "openssl.cnf"
        configuration.write_text("# empty\n", encoding="utf-8")
        with GUARD.expect_refusal("subprocess.Popen"):
            subprocess.run(openssl_argv(GUARD.OPENSSL, self.tmp), env=dict(self.clean, OPENSSL_CONF=str(configuration)),
                           capture_output=True, timeout=60, check=False)
        self.assertFalse((self.tmp / "key.pem").exists())

    def test_bc_r4_2_testpki_commands_are_allowed(self):
        """Work order 5A-DSE-BC-R4-2 (record 373's design): TestPki's three openssl commands, every file operand in one
        te14-pki-<8> directory directly in the system temporary directory, with no cwd and no OPENSSL_* variable."""
        directory = temporary_directory(self, prefix="te14-pki-")
        self.assertEqual(GUARD.TEMP_ROOT, str(directory.parent))
        self.assertEqual(3, len(GUARD.TESTPKI_SHAPES))
        for index in range(3):
            for program in (GUARD.OPENSSL, "openssl"):
                with self.subTest(command=index, program=program):
                    self.assertIsNone(self.popen(testpki_argv(program, directory, index), self.clean))

    def test_bc_r4_2_testpki_commands_run_under_the_guard(self):
        """The three commands, run for real in this guarded process as TestPki runs them (no cwd), are not refused and
        write their output operands; the guard's approval matches what fork_exec is handed."""
        directory = temporary_directory(self, prefix="te14-pki-")
        extension = next(name for name in testpki_basenames(2) if name.endswith(".ext"))
        (directory / extension).write_text("basicConstraints=CA:FALSE\nsubjectAltName=DNS:api.openalex.org\n",
                                           encoding="ascii")
        for index in range(3):
            with self.subTest(command=index):
                result = subprocess.run(testpki_argv("openssl", directory, index), env=self.clean,
                                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=60, check=False)
                self.assertEqual(0, result.returncode)
        for name in testpki_basenames(0) + testpki_basenames(1) + testpki_basenames(2):
            self.assertTrue((directory / name).is_file(), name)
        self.assertEqual([], GUARD.unreported())

    def test_bc_r4_2_every_other_testpki_form_is_refused(self):
        root = Path(GUARD.TEMP_ROOT)
        directory = temporary_directory(self, prefix="te14-pki-")
        other = temporary_directory(self, prefix="te14-pki-")
        longer = temporary_directory(self, prefix="te14-pki-", suffix="X")
        nested = directory / "te14-pki-abcdefgh"
        nested.mkdir()
        gone = Path(tempfile.mkdtemp(prefix="te14-pki-"))
        gone.rmdir()  # a te14-pki-<8> name with no directory behind it
        link_target = temporary_directory(self, prefix="te14-pki-")
        link = Path(tempfile.mkdtemp(prefix="te14-pki-"))
        link.rmdir()
        link.symlink_to(link_target, target_is_directory=True)
        self.addCleanup(link.unlink)
        linked_operand = temporary_directory(self, prefix="te14-pki-")
        first, second = testpki_basenames(1)
        (linked_operand / second).symlink_to(other / second)
        request = testpki_argv(GUARD.OPENSSL, directory, 1)
        subject = request.index("/CN=api.openalex.org")
        refused = {
            "another directory name": (testpki_argv(GUARD.OPENSSL, self.tmp, 1), self.clean, None),
            "a directory name of nine characters": (testpki_argv(GUARD.OPENSSL, longer, 1), self.clean, None),
            "a directory below a te14-pki directory": (testpki_argv(GUARD.OPENSSL, nested, 1), self.clean, None),
            "a missing directory": (testpki_argv(GUARD.OPENSSL, gone, 1), self.clean, None),
            "a symlinked directory": (testpki_argv(GUARD.OPENSSL, link, 1), self.clean, None),
            "a symlinked file operand": (testpki_argv(GUARD.OPENSSL, linked_operand, 1), self.clean, None),
            "two directories": (testpki_argv(GUARD.OPENSSL, directory, 1, {second: str(other / second)}), self.clean,
                                None),
            "a relative file operand": (testpki_argv(GUARD.OPENSSL, directory, 1, {first: first}), self.clean, None),
            # Record 508 L1: a doubled slash in every operand passes the directory checks (dirname strips it), so only the
            # normpath check refuses this form.
            "an unnormalized file operand": (testpki_argv(GUARD.OPENSSL, directory, 1, {
                name: f"{GUARD.TEMP_ROOT}//{directory.name}/{name}" for name in (first, second)}), self.clean, None),
            "another basename": (testpki_argv(GUARD.OPENSSL, directory, 1, {first: str(directory / "other-file")}),
                                 self.clean, None),
            "the basenames swapped": (testpki_argv(GUARD.OPENSSL, directory, 1, {first: str(directory / second),
                                                                                  second: str(directory / first)}),
                                      self.clean, None),
            "an option as a file": (testpki_argv(GUARD.OPENSSL, directory, 1, {first: "-engine"}), self.clean, None),
            "an extra argument": (request + ["-batch"], self.clean, None),
            "another subject": (request[:subject] + ["/CN=example.org"] + request[subject + 1:], self.clean, None),
            "a cwd": (request, self.clean, str(directory)),
            "OPENSSL_CONF": (request, dict(self.clean, OPENSSL_CONF=str(self.tmp / "openssl.cnf")), None),
            "OPENSSL_MODULES": (request, dict(self.clean, OPENSSL_MODULES=str(self.tmp)), None),
        }
        self.assertEqual(root, nested.parent.parent)
        for name, (argv, env, cwd) in refused.items():
            with self.subTest(form=name):
                self.assertTrue(self.popen(argv, env, cwd=cwd), argv)
        self.assertIsNone(self.popen(request, self.clean))
        with GUARD.expect_refusal("subprocess.Popen"):
            subprocess.run(request, cwd=directory, env=self.clean, capture_output=True, timeout=60, check=False)
        self.assertEqual([], os.listdir(directory / "te14-pki-abcdefgh"))
        self.assertEqual(["te14-pki-abcdefgh"], os.listdir(directory))


@unittest.skipIf(GUARD.OPENSSL is None or GUARD.UNAME is None, "openssl or uname is missing")
class ExecutableResolution(unittest.TestCase):
    """Record 351 finding 3: the program is the one the kernel will run. Each script here only creates a marker file."""

    def setUp(self):
        self.tmp = temporary_directory(self)
        self.marker = self.tmp / "script-ran"

    def test_record_351_a_relative_executable_is_resolved_against_the_child_cwd(self):
        """Record 351's input: a relative path that names the real openssl from this process's cwd and a test-written
        script from the child's cwd. The R3 guard resolved it from this process's cwd."""
        relative = os.path.relpath(GUARD.OPENSSL)
        self.assertEqual(GUARD.OPENSSL, os.path.realpath(relative))  # what the R3 guard judged
        depth = relative.split(os.sep).count("..")
        cwd = self.tmp.joinpath(*(["d"] * depth)) if depth else self.tmp
        cwd.mkdir(parents=True, exist_ok=True)
        script = write_marker_script(Path(os.path.normpath(cwd / relative)), self.marker)
        self.assertTrue(str(script).startswith(str(self.tmp)))
        with GUARD.expect_refusal("subprocess.Popen") as refused:
            subprocess.run(openssl_argv(relative, self.tmp), cwd=cwd, capture_output=True, timeout=60, check=False)
        self.assertIn(os.path.realpath(script), refused.refusals[0])
        self.assertFalse(self.marker.exists())

    def test_a_relative_path_entry_is_resolved_against_the_child_cwd(self):
        """An empty PATH entry is the child's cwd: uname there is a test-written script, not /usr/bin/uname."""
        write_marker_script(self.tmp / "uname", self.marker)
        environment = dict(os.environ, PATH=os.pathsep + os.environ["PATH"])
        with GUARD.expect_refusal("subprocess.Popen"):
            subprocess.run(["uname", "-p"], cwd=self.tmp, env=environment, capture_output=True, timeout=60, check=False)
        self.assertFalse(self.marker.exists())

    def test_posix_spawnp_searches_the_callers_path(self):
        """posix_spawnp searches this process's PATH, not the PATH of the environment it hands the child."""
        write_marker_script(self.tmp / "uname", self.marker)
        with mock.patch.dict(os.environ, {"PATH": str(self.tmp) + os.pathsep + os.environ["PATH"]}):
            with GUARD.expect_refusal("os.posix_spawn"):
                os.posix_spawnp("uname", ["uname", "-p"], {"PATH": os.path.dirname(GUARD.UNAME)})
        self.assertFalse(self.marker.exists())

    def test_a_program_named_by_a_symlink_is_judged_by_its_target(self):
        link = self.tmp / "bin" / "uname"
        link.parent.mkdir()
        link.symlink_to(GUARD.UNAME)
        self.assertIsNone(GUARD.problem("subprocess.Popen", (str(link), [str(link), "-p"], None, None)))
        script = write_marker_script(self.tmp / "other" / "uname", self.marker)
        self.assertIn(os.path.realpath(script),
                      GUARD.problem("subprocess.Popen", (str(script), [str(script), "-p"], None, None)))


class PythonChildren(unittest.TestCase):
    """Record 351 finding 2: an allowed Python child runs no code before child/sitecustomize.py installs the guard."""

    def setUp(self):
        self.tmp = temporary_directory(self)
        self.marker = self.tmp / "pth-ran"

    def write_pth(self, site_packages):
        """A .pth file whose import line site.py would run before sitecustomize: it only creates the marker file."""
        site_packages.mkdir(parents=True, exist_ok=True)
        (site_packages / "marker.pth").write_text(f"import pathlib; pathlib.Path({str(self.marker)!r}).touch()\n",
                                                  encoding="utf-8")

    def test_record_351_a_user_site_pth_is_refused(self):
        """Record 351's input: a .pth in the user site of a PYTHONUSERBASE the test chose."""
        self.write_pth(Path(sysconfig.get_path("purelib", f"{os.name}_user", vars={"userbase": str(self.tmp)})))
        for environment in (dict(os.environ, PYTHONUSERBASE=str(self.tmp)),
                            without(dict(os.environ, PYTHONUSERBASE=str(self.tmp)), "PYTHONNOUSERSITE")):
            with self.subTest(no_user_site="PYTHONNOUSERSITE" in environment):
                with GUARD.expect_refusal("subprocess.Popen"):
                    subprocess.run([sys.executable, "-B", "-c", "pass"], env=environment, capture_output=True, timeout=60,
                                   check=False)
        self.assertFalse(self.marker.exists())

    def test_a_python_child_has_no_user_site(self):
        source = "import site, sys\nprint(site.ENABLE_USER_SITE, sys.flags.no_user_site)\n"
        result = subprocess.run([sys.executable, "-B", "-c", source], capture_output=True, text=True, timeout=60,
                                check=False)
        self.assertEqual((0, "False 1"), (result.returncode, result.stdout.strip()), result.stderr)

    def test_a_virtual_environment_named_by_argv0_is_refused(self):
        """argv[0] decides where Python looks for pyvenv.cfg and site-packages: a symlink to this interpreter in a
        test-written directory with a pyvenv.cfg would load that directory's .pth files before the guard."""
        python = self.tmp / "bin" / "python3"
        python.parent.mkdir()
        python.symlink_to(sys.executable)
        (self.tmp / "pyvenv.cfg").write_text(f"home = {os.path.dirname(sys.executable)}\n", encoding="utf-8")
        self.write_pth(self.tmp / "lib" / f"python{sys.version_info[0]}.{sys.version_info[1]}" / "site-packages")
        with GUARD.expect_refusal("subprocess.Popen"):
            subprocess.run([str(python), "-B", "-c", "pass"], capture_output=True, timeout=60, check=False)
        with GUARD.expect_refusal("subprocess.Popen"):
            subprocess.run([str(python), "-B", "-c", "pass"], executable=sys.executable, capture_output=True, timeout=60,
                           check=False)
        self.assertFalse(self.marker.exists())

    def test_a_warning_category_imported_before_the_guard_is_refused(self):
        with GUARD.expect_refusal("subprocess.Popen"):
            subprocess.run([sys.executable, "-B", "-W", "ignore::json.JSONDecodeError", "-c", "pass"], capture_output=True,
                           timeout=60, check=False)

    def test_a_module_loaded_before_the_child_hook_stops_the_child(self):
        """child/sitecustomize.py stops the child when a module of the guard's name is already loaded (planted by a .pth
        line, for example), instead of trusting it. Shown by running the hook again in a guarded child."""
        source = f"import runpy\nrunpy.run_path({str(CHILD_HOOK)!r})\nprint('continued')\n"
        result = subprocess.run([sys.executable, "-B", "-c", source], capture_output=True, text=True, timeout=60,
                                check=False)
        self.assertEqual(3, result.returncode, result.stderr)
        self.assertNotIn("continued", result.stdout)
        self.assertIn("a module named _egress_guard was loaded before the guard", result.stderr)


class Processes(unittest.TestCase):
    """The process policy in this process: each refused process would be harmless if it ran."""

    def test_refused_processes(self):
        cases = {
            "a program that is not allowed": ("subprocess.Popen", lambda: subprocess.run(["true"], check=False)),
            "a shell": ("subprocess.Popen", lambda: subprocess.run("true", shell=True, check=False)),
            "os.system": ("os.system", lambda: os.system("true")),
            "os.posix_spawn": ("os.posix_spawn", lambda: os.posix_spawn("/bin/true", ["true"], os.environ)),
            "curl": ("subprocess.Popen", lambda: subprocess.run(["curl", f"http://{OFF}:{PORT}/"], capture_output=True,
                                                                check=False)),
            "openssl version": ("subprocess.Popen", lambda: subprocess.run(["openssl", "version"], capture_output=True,
                                                                           check=False)),
            "openssl s_client": ("subprocess.Popen", lambda: subprocess.run(
                ["openssl", "s_client", "-connect", f"{OFF}:{PORT}"], input=b"", capture_output=True, timeout=10,
                check=False)),
            "a Python child with -I": ("subprocess.Popen", lambda: subprocess.run([sys.executable, "-I", "-c", "pass"],
                                                                                  check=False)),
            "a Python child with -S": ("subprocess.Popen", lambda: subprocess.run([sys.executable, "-B", "-S", "-c", "pass"],
                                                                                  check=False)),
            "a Python child without the guard on PYTHONPATH": ("subprocess.Popen", lambda: subprocess.run(
                [sys.executable, "-c", "pass"], env={"PATH": os.environ.get("PATH", "")}, check=False)),
            "fork_exec without Popen's check": ("_posixsubprocess.fork_exec",
                                                lambda: subprocess._fork_exec(["true"], [b"/bin/true"])),
        }
        for name, (event, start) in cases.items():
            with self.subTest(case=name):
                with GUARD.expect_refusal(event) as refused:
                    start()
                self.assertTrue(refused.refusals)

    def test_a_guarded_python_child_runs(self):
        result = subprocess.run([sys.executable, "-B", "-c", "print('ran')"], capture_output=True, text=True, timeout=60,
                                check=False)
        self.assertEqual((0, "ran"), (result.returncode, result.stdout.strip()), result.stderr)

    def test_a_guarded_python_child_refuses_a_destination_that_is_not_the_literal(self):
        source = "import socket\nsocket.create_connection(({host!r}, {port}), timeout=2)\n"
        refused = subprocess.run([sys.executable, "-B", "-c", source.format(host=OFF, port=PORT)], capture_output=True,
                                 text=True, timeout=60, check=False, env=CHILD_ENVIRONMENT)
        self.assertEqual(GUARD.EXIT_UNREPORTED_REFUSAL, refused.returncode, refused.stderr)
        self.assertIn(f"_egress_guard.EgressRefused: egress guard refused socket.getaddrinfo: the name '{OFF}'", refused.stderr)
        control = subprocess.run([sys.executable, "-B", "-c", source.format(host="127.0.0.1", port=PORT)], capture_output=True,
                                 text=True, timeout=60, check=False, env=CHILD_ENVIRONMENT)
        self.assertEqual(1, control.returncode, control.stderr)
        self.assertIn("ConnectionRefusedError", control.stderr)
        self.assertNotIn("egress guard", control.stderr)


class ForkExecApproval(unittest.TestCase):
    """Record 351 finding 5: fork_exec runs only the exact (argv, executable list, cwd, environment) Popen's check allowed
    on this thread, and only before the next audit event. Popen fails after its check (an illegal environment name), so
    an approval is left; each fork_exec call below is refused before it reaches the real fork_exec (which these
    arguments could not call anyway: it takes 23)."""

    ARGV = [sys.executable, "-B", "-c", "pass"]

    def leave_an_approval(self):
        environment = dict(os.environ, **{"A=B": "1"})
        try:
            subprocess.Popen(self.ARGV, env=environment)
        except ValueError:
            pass
        else:  # pragma: no cover - Popen always refuses an environment name with "="
            self.fail("Popen accepted an illegal environment name")
        return [os.fsencode(key) + b"=" + os.fsencode(value) for key, value in environment.items()]

    def test_record_351_another_executable_list_is_refused(self):
        env_list = self.leave_an_approval()
        with GUARD.expect_refusal("_posixsubprocess.fork_exec") as refused:
            subprocess._fork_exec(self.ARGV, [b"/bin/true"], True, (), None, env_list)
        self.assertIn("other than the ones subprocess.Popen's audited check allowed", refused.refusals[0])

    def test_another_environment_is_refused(self):
        env_list = [entry for entry in self.leave_an_approval() if not entry.startswith(b"PYTHONPATH=")]
        with GUARD.expect_refusal("_posixsubprocess.fork_exec") as refused:
            subprocess._fork_exec(self.ARGV, (os.fsencode(sys.executable),), True, (), None, env_list)
        self.assertIn("other than the ones subprocess.Popen's audited check allowed", refused.refusals[0])

    def test_another_cwd_is_refused(self):
        env_list = self.leave_an_approval()
        with GUARD.expect_refusal("_posixsubprocess.fork_exec") as refused:
            subprocess._fork_exec(self.ARGV, (os.fsencode(sys.executable),), True, (), "/", env_list)
        self.assertIn("other than the ones subprocess.Popen's audited check allowed", refused.refusals[0])

    def test_an_approval_ends_at_the_next_audit_event(self):
        env_list = self.leave_an_approval()
        sys.audit("scholarchain.datasets.tests.any_event")
        with GUARD.expect_refusal("_posixsubprocess.fork_exec") as refused:
            subprocess._fork_exec(self.ARGV, (os.fsencode(sys.executable),), True, (), None, env_list)
        self.assertIn("without subprocess.Popen's audited check just before", refused.refusals[0])


# A child process runs one probe: the body, with HOST either a destination that is not the literal (OFF or NAME) or the
# literal 127.0.0.1, then prints the outcome and the guard's refusals as JSON. Reading the refusals reports nothing, so a
# child with a refusal exits EXIT_UNREPORTED_REFUSAL (3) and one without exits 0.
HARNESS = """\
import json
import sys
sys.path.insert(0, {scripts!r})
import _egress_guard as guard  # installed by child/sitecustomize.py: datasets/tests is not on this child's path
HOST, PORT = {host!r}, {port!r}
outcome = "completed"
try:
{body}
except guard.EgressRefused:
    outcome = "EgressRefused"
except BaseException as error:
    outcome = type(error).__name__
print(json.dumps({{"outcome": outcome, "refusals": guard.refusals()}}))
"""

TRANSPORT = "import openalex_venue_year_transport as tr\n"
NOOP_SUBCLASS = TRANSPORT + "class C(tr.http.client.HTTPSConnection):\n    def connect(self):\n        pass\n"
# Record 330 BypassesAreReal, and the record 330 / 327 forms of the same kind, each with the event the guard refuses first.
# Each runs against OFF (or NAME) and must be refused, and against 127.0.0.1 and must not be.
PROBES = {
    "getattr alias of the connection class": ("socket.getaddrinfo", TRANSPORT +
        "getattr(tr.http.client, 'HTTPS' + 'Connection')(HOST, PORT, timeout=2).connect()"),
    "inspect.signature default": ("socket.getaddrinfo", "import inspect\n" + TRANSPORT +
        "inspect.signature(tr.HttpsTransport).parameters['connection_class'].default(HOST, PORT, timeout=2).connect()"),
    "typing.get_type_hints": ("socket.getaddrinfo", "import typing\n" + TRANSPORT +
        "typing.get_type_hints(tr.HttpsResponse.__init__)['connection'](HOST, PORT, timeout=2).connect()"),
    "type(t)() of a seamed transport": ("socket.getaddrinfo", TRANSPORT +
        "seamed = tr.HttpsTransport(connection_class=lambda *a, **k: None)\n"
        "type(seamed)()._connection_class(HOST, PORT, timeout=2).connect()"),
    "the production builder": ("socket.getaddrinfo", "import capture_openalex_venue_year as cap\n"
        "cap.build_real_transport()._connection_class(HOST, PORT, timeout=2).connect()"),
    "super(C, c).connect()": ("socket.getaddrinfo", NOOP_SUBCLASS + "c = C(HOST, PORT, timeout=2)\nsuper(C, c).connect()"),
    "C.__mro__[1].connect(c)": ("socket.getaddrinfo", NOOP_SUBCLASS + "c = C(HOST, PORT, timeout=2)\nC.__mro__[1].connect(c)"),
    "C.__bases__[0].connect(c)": ("socket.getaddrinfo", NOOP_SUBCLASS + "c = C(HOST, PORT, timeout=2)\nC.__bases__[0].connect(c)"),
    "a helper calling super().connect()": ("socket.getaddrinfo", NOOP_SUBCLASS +
        "    def open(self):\n        super().connect()\nC(HOST, PORT, timeout=2).open()"),
    "object.__setattr__ moves the destination": ("socket.getaddrinfo", TRANSPORT +
        "connection = tr.http.client.HTTPSConnection('127.0.0.1', PORT, timeout=2)\n"
        "object.__setattr__(connection, 'host', HOST)\nconnection.connect()"),
    "super().__setattr__ moves the destination": ("socket.getaddrinfo", TRANSPORT +
        "class Moved(tr.http.client.HTTPSConnection):\n    def __init__(self, *args, **kwargs):\n"
        "        super().__init__('127.0.0.1', PORT, timeout=2)\n        super().__setattr__('host', HOST)\n"
        "Moved().connect()"),
    "ssl.get_server_certificate": ("socket.getaddrinfo", TRANSPORT + "tr.ssl.get_server_certificate((HOST, PORT), timeout=2)"),
    "socket.create_connection": ("socket.getaddrinfo", TRANSPORT + "tr.http.client.socket.create_connection((HOST, PORT), 2)"),
    "socket connect": ("socket.socket.connect", "import socket\nsocket.socket().connect((HOST, PORT))"),
    "socket connect through the C method": ("socket.connect", "import socket\n"
        "socket.socket.__mro__[1].connect(socket.socket(), (HOST, PORT))"),
    "socket connect_ex": ("socket.socket.connect_ex", "import socket\nsocket.socket().connect_ex((HOST, PORT))"),
    "socket connect_ex through the C method": ("socket.connect", "import _socket\nimport socket\n"
        "_socket.socket.connect_ex(socket.socket(), (HOST, PORT))"),
    "socket bind": ("socket.socket.bind", "import socket\nwith socket.socket() as s:\n    s.bind((HOST, 0))"),
    "socket bind through the C method": ("socket.bind", "import _socket\nimport socket\nwith socket.socket() as s:\n"
        "    _socket.socket.bind(s, (HOST, 0))"),
    "UDP sendto": ("socket.socket.sendto", "import socket\nwith socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:\n"
        "    s.sendto(b'x', (HOST, PORT))"),
    "UDP sendto through the C method": ("socket.sendto", "import _socket\nimport socket\n"
        "with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:\n    _socket.socket.sendto(s, b'x', (HOST, PORT))"),
    "UDP sendmsg": ("socket.socket.sendmsg", "import socket\nwith socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:\n"
        "    s.sendmsg([b'x'], [], 0, (HOST, PORT))"),
    "UDP sendmsg through the C method": ("socket.sendmsg", "import _socket\nimport socket\n"
        "with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:\n    _socket.socket.sendmsg(s, [b'x'], [], 0, (HOST, PORT))"),
    "logging SocketHandler": ("socket.getaddrinfo", "import logging.handlers\n"
        "logging.handlers.SocketHandler(HOST, PORT).emit(logging.makeLogRecord({'msg': 'probe'}))"),
    "multiprocessing Client": ("socket.socket.connect", "from multiprocessing.connection import Client\nClient((HOST, PORT))"),
    "xml.sax.parse of a URL": ("socket.getaddrinfo", "import xml.sax\n"
        "xml.sax.parse(f'http://{HOST}:{PORT}/probe.xml', xml.sax.ContentHandler())"),
    "urllib urlopen": ("socket.getaddrinfo", "import urllib.request\nurllib.request.urlopen(f'http://{HOST}:{PORT}/', timeout=2)"),
    "timeit of a string": ("socket.getaddrinfo", "import timeit\n"
        "timeit.timeit(f'socket.create_connection(({HOST!r}, {PORT}), 2)', setup='import socket', number=1)"),
    "exec of a string": ("socket.getaddrinfo", "exec(f'import socket\\nsocket.create_connection(({HOST!r}, {PORT}), 2)')"),
    "code.InteractiveInterpreter": ("socket.getaddrinfo", "import code\n"
        "code.InteractiveInterpreter().runsource(f'import socket; socket.create_connection(({HOST!r}, {PORT}), 2)')"),
    "pickle GLOBAL": ("socket.getaddrinfo", "import pickle\n"
        "pickle.loads(b'csocket\\ncreate_connection\\n((V' + HOST.encode() + b'\\nI' + str(PORT).encode() + b'\\nttR.')"),
    "getaddrinfo of another address": ("socket.getaddrinfo", "import socket\nsocket.getaddrinfo(HOST, PORT)"),
    # Record 351 finding 1's input: LOOPBACK patched to the destination, CHECKS cleared (it cannot be) and replaced, and
    # the judging functions replaced, then a connection: the captured policy still refuses it.
    "record 351: the public policy patched, then a connection": ("socket.getaddrinfo",
        "import socket\nfrom unittest import mock\n"
        "mock.patch.object(guard, 'LOOPBACK', HOST).start()\n"
        "mock.patch.object(guard, '_address_problem', lambda address: None, create=True).start()\n"
        "mock.patch.object(guard, '_name_problem', lambda host: None, create=True).start()\n"
        "try:\n    guard.CHECKS.clear()\nexcept AttributeError:\n    pass\n"
        "mock.patch.object(guard, 'CHECKS', {}).start()\n"
        "try:\n    socket.create_connection((HOST, PORT), 2)\nfinally:\n    mock.patch.stopall()"),
}
# Forms whose destination is a name: run against NAME (refused) and 127.0.0.1 (allowed).
NAME_PROBES = {
    "socket connect to a name": ("socket.socket.connect", "import socket\nsocket.socket().connect((HOST, PORT))"),
    "gethostbyname of a name": ("socket.gethostbyname", "import socket\nsocket.gethostbyname(HOST)"),
    "getaddrinfo of a name": ("socket.getaddrinfo", "import socket\nsocket.getaddrinfo(HOST, PORT)"),
    "http.client to a name": ("socket.getaddrinfo", TRANSPORT + "tr.http.client.HTTPConnection(HOST, PORT, timeout=2).request('GET', '/')"),
}
# Forms refused whatever the destination (no control).
ALWAYS_REFUSED = {
    "gethostbyaddr": ("socket.gethostbyaddr", "import socket\nsocket.gethostbyaddr(HOST)"),
    "getfqdn": ("socket.gethostbyaddr", "import socket\nsocket.getfqdn(HOST)"),
    "getnameinfo": ("socket.getnameinfo", "import socket\nsocket.getnameinfo((HOST, PORT), 0)"),
    "a packet socket": ("socket.__new__", "import socket\nsocket.socket(socket.AF_PACKET, socket.SOCK_RAW)"),
    "ctypes": ("import", "import ctypes"),
    "_ctypes loaded directly": ("import", "import _imp\nimport importlib.util\n_imp.create_dynamic(importlib.util.find_spec('_ctypes'))"),
    "a subinterpreter": ("import", "import _xxsubinterpreters"),
    "_posixsubprocess re-imported": ("import", "del sys.modules['_posixsubprocess']\nimport _posixsubprocess"),
    "fork_exec through subprocess": ("_posixsubprocess.fork_exec", "import subprocess\nsubprocess._fork_exec(['true'], [b'/bin/true'])"),
    "fork_exec through its module": ("_posixsubprocess.fork_exec", "import _posixsubprocess\n"
        "_posixsubprocess.fork_exec(['true'], [b'/bin/true'])"),
    "os.system": ("os.system", "import os\nos.system('true')"),
    "a curl child": ("subprocess.Popen", "import subprocess\nsubprocess.run(['curl', f'http://{HOST}:{PORT}/'], check=False)"),
    "an openssl s_client child": ("subprocess.Popen", "import subprocess\n"
        "subprocess.run(['openssl', 's_client', '-connect', f'{HOST}:{PORT}'], input=b'', timeout=10, check=False)"),
    "a Python child without the guard": ("subprocess.Popen", "import subprocess\n"
        "subprocess.run([sys.executable, '-I', '-c', 'pass'], check=False)"),
}


def run_probe(body, host):
    source = HARNESS.format(scripts=str(support.SCRIPTS_DIR), host=host, port=PORT, body=textwrap.indent(body, "    "))
    result = subprocess.run([sys.executable, "-B", "-c", source], capture_output=True, text=True, timeout=60,
                            cwd=support.REPO_ROOT, env=CHILD_ENVIRONMENT, check=False)
    if result.returncode not in (0, GUARD.EXIT_UNREPORTED_REFUSAL) or not result.stdout.strip():
        raise AssertionError(f"probe child exited {result.returncode}: {result.stderr[-2000:]}")
    return result.returncode, json.loads(result.stdout.strip().splitlines()[-1])


class BypassFormsAreRefusedAtRunTime(unittest.TestCase):
    """Record 330 BypassesAreReal: each form, run for real in a guarded child, now fails when its destination is not the
    literal 127.0.0.1 (refused by the event named, before anything leaves the host, and the child exits 3 because reading
    the refusals does not report them) and still works as before when it is (the child exits 0)."""

    def check(self, probes, refused_host, control):
        for name, (event, body) in probes.items():
            with self.subTest(form=name):
                code, refused = run_probe(body, refused_host)
                self.assertEqual(GUARD.EXIT_UNREPORTED_REFUSAL, code, refused)
                self.assertTrue(refused["refusals"], refused)
                self.assertTrue(refused["refusals"][0].startswith(f"egress guard refused {event}: "), refused)
                # A library that catches everything (code.InteractiveInterpreter) completes, its refusal still recorded.
                self.assertIn(refused["outcome"], ("EgressRefused", "completed"), refused)
                if control:
                    code, allowed = run_probe(body, "127.0.0.1")
                    self.assertEqual(0, code, allowed)
                    self.assertEqual([], allowed["refusals"], allowed)
                    self.assertNotEqual("EgressRefused", allowed["outcome"], allowed)

    def test_each_form_is_refused_off_the_literal_and_allowed_on_it(self):
        self.check(PROBES, OFF, control=True)

    def test_each_form_naming_a_host_is_refused_before_resolution(self):
        self.check(NAME_PROBES, NAME, control=True)

    def test_the_always_refused_forms(self):
        self.check(ALWAYS_REFUSED, OFF, control=False)

    def test_every_record_330_bypass_form_is_probed(self):
        record_330 = ("getattr alias of the connection class", "inspect.signature default", "typing.get_type_hints",
                      "type(t)() of a seamed transport", "super(C, c).connect()", "C.__mro__[1].connect(c)",
                      "object.__setattr__ moves the destination", "ssl.get_server_certificate", "UDP sendmsg",
                      "logging SocketHandler", "multiprocessing Client", "xml.sax.parse of a URL", "timeit of a string",
                      "pickle GLOBAL", "the production builder")
        self.assertFalse(set(record_330) - set(PROBES))


if __name__ == "__main__":
    unittest.main()
