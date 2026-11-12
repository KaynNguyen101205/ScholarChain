"""Runtime egress guard for the datasets tests (work orders 5A-DSE-A2-R3 to R6 and 5A-DSE-BC-R4-2; records 327, 330, 351,
358, 373, 378 and 502).

The syntax-tree checks in test_cli_and_offline (NetworkInspection) cannot be closed by enumeration: reflection, code in a
string, a pickle and a child process all reach a socket without naming one. This guard is the primary control instead. It
refuses, at run time and in the process itself, every socket operation whose destination is not the literal 127.0.0.1.

HOW IT IS INSTALLED, BEFORE ANY TEST MODULE'S CODE RUNS
- `python3 -B -m unittest discover -s datasets/tests` (with any pattern) imports this package before any test module:
  discovery imports every package directory of the start directory whatever the pattern, in sorted order, and nothing
  there that discovery would import sorts before "_egress_guard" (test_egress_guard pins both).
- Every module in datasets/tests imports it as its first statement after the docstring and any __future__ import, so
  running one module by name installs it before that module's own code (test_egress_guard pins that too).
- A Python child process of a guarded process installs it from child/sitecustomize.py: the guard puts child/ first on
  PYTHONPATH and sets PYTHONNOUSERSITE=1 in os.environ, and refuses a Python child that could run code before that hook
  (see the process policy). A failure to install in the child, or a module of this name already loaded, stops the child.
Installation is sys.addaudithook, which cannot be removed, plus Python-level wrappers that refuse before a host name is
resolved. A test module has no switch, argument or import order that turns it off.

THE POLICY IS CAPTURED AT INSTALLATION (record 351 finding 1). The audit hook, the socket wrappers, the fork_exec wrapper
and the reporting consult only values and functions created once by _install() and held in its closures: LOOPBACK, the
checks and the judging functions are not looked up as module attributes. The module attributes of the same names are
read-only copies: CHECKS is a read-only mapping, and assigning, patching or deleting any of them changes nothing the
guard does (installed() reports such a change). Only test_egress_guard may use more than the read-only names
(test_egress_guard.ReadOnlyGuardAccess checks every other datasets/tests module statically).

WHAT IT REFUSES (each refusal raises EgressRefused, a BaseException, so `except Exception` and `except OSError` do not
swallow it; one that is swallowed anyway is reported as a failure of the test that was running, and one outside any test
makes the process exit 3)
- socket connect, connect_ex, bind, sendto and sendmsg with an address other than ("127.0.0.1", <int port>);
- getaddrinfo and gethostbyname of anything but the string "127.0.0.1"; gethostbyaddr, getnameinfo and sethostname always;
- webbrowser.open always. A client library (http.client, urllib, ftplib, smtplib, ssl, logging, multiprocessing ...) is
  judged where it reaches a socket, by the destination it actually uses: a connection object may name one host and be
  routed to 127.0.0.1 by a test's own connection hook, so the host it names is not judged;
- a socket of a family other than AF_INET, AF_INET6 or AF_UNIX;
- every process except the four below. The program is resolved as the kernel will run it (record 351 finding 3): a
  relative executable or PATH entry against the child's cwd, Popen's search with the child's PATH, posix_spawn against
  this process's cwd and posix_spawnp with this process's PATH; every candidate the kernel could execute must be the
  same allowed program, and argv[0] must name it (git and Python read argv[0]).
  * this Python interpreter, with argv[0] its own path, with PYTHON* environment variables exactly those of this process
    after installation (so PYTHONPATH starts with child/ and PYTHONNOUSERSITE=1; no PYTHONUSERBASE, PYTHONHOME,
    PYTHONPLATLIBDIR or other change), without -I, -E or -S, and without a -W warning category naming a module (which
    Python imports before site runs) (record 351 finding 2); and with GIT_* environment variables that are each one this
    process had at installation, with that value: an added or changed GIT_* variable is refused, a removed one is
    allowed. The child takes its own GIT_* snapshot when its guard is installed, so that snapshot never holds a value
    this process added or changed (record 378 finding 1);
  * `openssl` with exactly the argument shape of test_openalex_venue_year_tls's certificate request (two file operands
    vary), or of one of the three commands of tests/datasets' TestPki (work order 5A-DSE-BC-R4-2, record 373's design:
    every file operand exactly <directory>/<its fixed basename>, absolute, normalized and not a symlink, one directory
    per command, that directory a real directory, not a symlink, directly in the system temporary directory captured at
    installation and named te14-pki-<8 of [a-z0-9_]>, and the caller sets no cwd), with no OPENSSL_* variable in its
    environment (record 351 finding 4);
  * `git -C <the repository root> show <hex commit>:<path>` (record 351 finding 4; only tests/datasets runs git,
    datasets/tests never does), whose GIT_* environment variables are each one this process had at installation, with
    that value: an added or changed GIT_* variable is refused, an inherited or removed one is allowed (record 358 D14a
    BC-R4-1);
  * `uname -p` (which platform.platform() runs).
  os.system, os.startfile and a shell are refused (a shell is not an allowed executable). _posixsubprocess.fork_exec
  runs only the exact (argv, executable list, cwd, environment) that subprocess.Popen's audited check has just allowed
  on the same thread, and that approval ends at the next audit event on that thread (record 351 finding 5);
- loading ctypes (native calls and raw memory no audit hook can see), the test C-API modules, and a subinterpreter (whose
  own audit hooks would be empty); re-importing _posixsubprocess.

OPERATIONAL SCOPE (record 358 D14b). This is a test-time guard, not a sandbox and not a production control. It is in place
only in a process that imports this package (a run of datasets/tests, any process importing one of its modules, such as
tests/datasets through test_network_inspection_probes) and in that process's guarded Python children. It does not apply to
the production scripts run as documented (`python3 -I -B datasets/scripts/...`), to other test trees, or to anything that
does not import it. The configuration a guarded process has when the guard is installed (its "startup" configuration here)
is trusted: its PYTHON* variables (after the guard's own two settings), its GIT_* variables, PATH and the tools found on
it, the system temporary directory, and the system, user and repository configuration files that openssl and git read.
Installation is the first import of this package in the process (record 378 finding 4): in a datasets/tests run, before
any test module's code; in a guarded Python child, from child/sitecustomize.py at start-up; in a process that imports it
later (tests/datasets, when test_network_inspection_probes imports test_cli_and_offline), at that import, so an
environment change made earlier in that process is startup configuration. A guarded Python child may start only with
GIT_* variables of this process's snapshot (above), so the trusted GIT_* configuration never grows down a chain of
guarded children.

WHAT IT CANNOT DO (the residual N5 to N12 of record 356, accepted by the human for this test guard in record 358 D14b)
- A process it allows is outside it once started: a guarded Python child is guarded the same way; openssl, git and uname
  are trusted with the forms above.
- N5: a test that writes into a directory on an allowed Python child's start-up path (`encodings` and other modules are
  imported from sys.path before site runs; child/ itself, this package, or an entry of this process's own PYTHONPATH), or
  that rewrites the guard's own files, can run code in that child before or instead of the guard.
- N6: dynamic-loader variables (LD_PRELOAD, LD_LIBRARY_PATH, LD_AUDIT and the like) in an allowed child's environment are
  not judged.
- N7: the guard reads an inherited environment through os.environ, so os.putenv or os.unsetenv called directly (bypassing
  os.environ) can give a child an environment it did not judge, and posix_spawnp a PATH it did not search.
- N8: a crafted .pyc that an allowed Python child loads through -X pycache_prefix.
- N9: the configuration files of the allowed tools (git: repository, user and system files; openssl: its default system
  configuration) are trusted, not judged.
- N10: races: a file, directory, cwd or environment changed by another thread between the guard's check and the exec.
- N11: deliberate interpreter-level subversion: a CPython memory-corruption technique (crafted bytecode through marshal or
  types.CodeType), or reflection on the guard's own objects (closure cells, function __code__, gc.get_referents or
  gc.get_objects) to change its captured policy or to call an original function it keeps (for example
  _posixsubprocess.fork_exec).
- N12: the static read-only rule covers datasets/tests only; tests/** modules are not checked by it.
- A deliberate call of the C-level socket method (_socket.socket.connect, connect_ex, bind, sendto, sendmsg) with a host
  NAME resolves that name through the system resolver before the audit hook refuses the operation itself: one lookup can
  leave the host. Every ordinary call goes through socket.socket and is refused before resolution (record 346).
"""
import atexit
import os
import re
import socket
import subprocess
import sys
import tempfile
import threading
import types
import unittest.result

import _posixsubprocess


class EgressRefused(BaseException):
    """An operation the egress guard refused. A BaseException, so library and test `except Exception` clauses pass it on.
    `event` names the audit event (or wrapper) refused."""

    def __init__(self, message, event=None):
        super().__init__(message)
        self.event = event


def _install():
    """Install the guard once and return its public (name, value) pairs. Everything the guard consults later is created
    here and held only by the closures below."""
    refused_class = EgressRefused
    loopback = "127.0.0.1"
    probe_destination = ("127.0.0.2", 9)  # installed() drives the hook with it through sys.audit, which performs nothing
    package_dir = os.path.dirname(os.path.abspath(__file__))
    child_dir = os.path.join(package_dir, "child")
    repo_root = os.path.realpath(os.path.dirname(os.path.dirname(os.path.dirname(package_dir))))
    exit_unreported = 3
    lock = threading.Lock()
    log = []  # (thread ident, event, message) for every refusal, in order
    unreported = []  # indices into log not yet reported to a test or consumed by expect_refusal
    local = threading.local()  # .approved: what fork_exec may start on this thread; .probing: installed() is probing

    # --- the environment every Python child inherits ---------------------------------------------------------------------
    path = os.environ.get("PYTHONPATH", "")
    if path.split(os.pathsep)[0] != child_dir:
        os.environ["PYTHONPATH"] = child_dir + (os.pathsep + path if path else "")
    os.environ["PYTHONNOUSERSITE"] = "1"
    python_items = frozenset((key, value) for key, value in os.environ.items() if key.startswith("PYTHON"))
    # Work order 5A-DSE-A2-R5 (human order record 358, D14a BC-R4-1): the GIT_* variables this process has at installation
    # are trusted configuration. A git child may keep any of them with that value; an added or changed one is refused.
    # Work order 5A-DSE-A2-R6 (record 378 finding 1): a Python child is held to the same subset rule, because its own
    # guard takes this snapshot from the environment it is started with.
    git_items = frozenset((key, value) for key, value in os.environ.items() if key.startswith("GIT_"))

    def describe(value):
        if value is None or type(value) in (str, bytes, int, tuple):
            text = repr(value)
            return text if len(text) <= 120 else text[:117] + "..."
        return f"<{type(value).__name__}>"

    def refuse(event, problem):
        message = f"egress guard refused {event}: {problem}"
        if not getattr(local, "probing", False):
            with lock:
                unreported.append(len(log))
                log.append((threading.get_ident(), event, message))
        raise refused_class(message, event)

    # --- the socket policy -------------------------------------------------------------------------------------------------

    def address_problem(address):
        if type(address) is tuple and len(address) == 2 and type(address[0]) is str and address[0] == loopback \
                and type(address[1]) is int:
            return None
        return f"the destination {describe(address)} is not ({loopback!r}, <port>)"

    def name_problem(host):
        if type(host) is str and host == loopback:
            return None
        return f"the name {describe(host)} is not the literal {loopback!r}"

    # --- the process policy ------------------------------------------------------------------------------------------------

    def find(name):
        for directory in os.get_exec_path():
            candidate = os.path.join(directory, name)
            if os.path.isabs(directory) and os.path.isfile(candidate) and os.access(candidate, os.X_OK):
                return os.path.realpath(candidate)
        return None

    python = os.path.realpath(sys.executable)
    python_paths = frozenset({sys.executable, python})
    openssl, git, uname = find("openssl"), find("git"), find("uname")  # uname: platform.platform() runs `uname -p`
    # test_openalex_venue_year_tls's throwaway certificate request; None marks a file operand (any value but an option).
    openssl_shape = ("req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes", "-keyout", None,
                     "-out", None, "-days", "1", "-subj", "/CN=scholarchain-loopback-test", "-addext",
                     "subjectAltName=IP:127.0.0.1", "-batch")
    git_object = re.compile(r"[0-9a-f]{7,40}:[A-Za-z0-9_][A-Za-z0-9_./-]*")
    # Work order 5A-DSE-BC-R4-2 (record 502 section 1, design of record 373): tests/datasets' TestPki
    # (tests/datasets/loopback_tls.py) makes its throwaway CA and leaf with these three openssl commands, every file in one
    # tempfile.TemporaryDirectory(prefix="te14-pki-"). A 1-tuple marks a file operand: exactly <that directory>/<basename>.
    temp_root = tempfile.gettempdir()  # the system temporary directory, startup configuration captured here
    testpki_directory = re.compile(r"te14-pki-[a-z0-9_]{8}")
    testpki_shapes = (
        ("req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes", "-days", "2", "-subj",
         "/CN=te14 loopback test CA", "-keyout", ("ca-secret.pem",), "-out", ("ca-cert.pem",), "-addext",
         "basicConstraints=critical,CA:TRUE", "-addext", "keyUsage=critical,keyCertSign,cRLSign"),
        ("req", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes", "-subj", "/CN=api.openalex.org",
         "-keyout", ("leaf-secret.pem",), "-out", ("leaf.csr",)),
        ("x509", "-req", "-in", ("leaf.csr",), "-CA", ("ca-cert.pem",), "-CAkey", ("ca-secret.pem",), "-CAcreateserial",
         "-days", "2", "-extfile", ("leaf.ext",), "-out", ("leaf-cert.pem",)),
    )

    def fs(value):
        return os.fsdecode(value)

    def argv_of(args):
        if isinstance(args, (str, bytes, os.PathLike)):
            return [fs(args)]
        return [fs(arg) for arg in args]

    def environment(env):
        return {fs(key): fs(value) for key, value in (os.environ if env is None else env).items()}

    def programs(names, base):
        """The real path of every candidate the kernel could execute (a regular file the caller may execute), in order. A
        relative candidate is taken against base, the directory the child runs in."""
        found = []
        for name in names:
            candidate = os.path.join(base, fs(name))
            if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
                found.append(os.path.realpath(candidate))
        return found

    def git_added(env):
        """The GIT_* names in env that this process did not have at installation with the same value."""
        items = frozenset((key, value) for key, value in environment(env).items() if key.startswith("GIT_"))
        return sorted({key for key, _ in items - git_items})

    def python_problem(argv, env):
        if argv[0] not in python_paths:
            return (f"a Python child whose argv[0] {describe(argv[0])} is not this interpreter's path (Python finds its "
                    "prefix, a pyvenv.cfg and site-packages from argv[0])")
        items = frozenset((key, value) for key, value in environment(env).items() if key.startswith("PYTHON"))
        if items != python_items:
            names = ", ".join(sorted({key for key, _ in items ^ python_items}))
            return f"a Python child whose PYTHON* environment differs from the guarded process's: {names}"
        names = git_added(env)
        if names:
            return (f"a Python child with {', '.join(names)} in its environment, added or changed since this process "
                    "started (the child's guard would trust it as startup configuration)")
        arguments = iter(argv[1:])
        for argument in arguments:
            if argument in ("-", "--") or not argument.startswith("-"):
                return None
            if argument.startswith("--"):
                if argument == "--check-hash-based-pycs":
                    next(arguments, None)
                continue
            cluster = argument[1:]
            for position, option in enumerate(cluster):
                if option in "IES":
                    return f"a Python child with option -{option}, which would skip the guard"
                if option in "cm":
                    return None
                if option in "WX":
                    value = cluster[position + 1:] or next(arguments, "")
                    fields = value.split(":")
                    if option == "W" and len(fields) > 2 and "." in fields[2]:
                        return f"a Python child with -W {value!r}, whose category is a module Python imports before the guard"
                    break
        return None

    def testpki_problem(rest, cwd_given):
        """None when rest is one of TestPki's three commands, every file operand exactly <directory>/<its basename>
        (absolute, normalized, not a symlink, one directory per command), the directory a real directory, not a symlink,
        directly in the system temporary directory and named te14-pki-<8 of [a-z0-9_]>, and the caller set no cwd."""
        for shape in testpki_shapes:
            if len(rest) != len(shape) or any(type(expected) is str and given != expected
                                              for expected, given in zip(shape, rest)):
                continue
            operands = [(expected[0], given) for expected, given in zip(shape, rest) if type(expected) is tuple]
            directory = os.path.dirname(operands[0][1])
            for basename, given in operands:
                if not os.path.isabs(given) or os.path.normpath(given) != given \
                        or given != os.path.join(directory, basename) or os.path.islink(given):
                    return (f"TestPki's openssl command with the file operand {describe(given)}, which is not "
                            f"<one directory>/{basename} (absolute, normalized, not a symlink)")
            if os.path.dirname(directory) != temp_root or not testpki_directory.fullmatch(os.path.basename(directory)) \
                    or os.path.islink(directory) or not os.path.isdir(directory):
                return (f"TestPki's openssl command in {describe(directory)}, which is not a real te14-pki-<8> directory "
                        f"directly in {temp_root}")
            if cwd_given:
                return "TestPki's openssl command with a cwd (its caller sets none)"
            return None
        return "an openssl command other than the loopback TLS tests' certificate requests"

    def openssl_problem(argv, env, cwd_given):
        rest = argv[1:]
        if len(rest) != len(openssl_shape) or any(
                given != expected if expected is not None else (not given or given.startswith("-"))
                for expected, given in zip(openssl_shape, rest)):
            reason = testpki_problem(rest, cwd_given)
            if reason is not None:
                return reason
        names = sorted(key for key in environment(env) if key.startswith("OPENSSL_"))
        if names:
            return f"openssl with {', '.join(names)} in its environment (a configuration or module path loads code)"
        return None

    def git_problem(argv, env, base):
        if len(argv) != 5 or argv[1] != "-C" or argv[3] != "show" or not git_object.fullmatch(argv[4]) \
                or ".." in argv[4].split(":", 1)[1].split("/"):
            return "a git command other than `git -C <repository root> show <hex commit>:<path>`"
        if os.path.realpath(os.path.join(base, argv[2])) != repo_root:
            return f"git -C {describe(argv[2])}, which is not the repository root"
        names = git_added(env)
        if names:
            return f"git with {', '.join(names)} in its environment, added or changed since this process started"
        return None

    def program_problem(names, argv, env, base, cwd_given=False):
        if not argv:
            return "a process without arguments"
        found = programs(names, base)
        if not found:
            return f"an executable that does not resolve: {describe(fs(names[0]) if names else argv[0])}"
        if len(set(found)) != 1:
            return f"an executable that could resolve to more than one program: {sorted(set(found))}"
        program, tool = found[0], os.path.basename(argv[0])
        if program == python:
            return python_problem(argv, env)
        if openssl is not None and program == openssl and tool == "openssl":
            return openssl_problem(argv, env, cwd_given)
        if git is not None and program == git and tool == "git":
            return git_problem(argv, env, base)
        if uname is not None and program == uname and tool == "uname" and argv[1:] == ["-p"]:
            return None
        subcommand = f" {describe(argv[1])}" if len(argv) > 1 else ""
        return f"a process that is not an allowed one: {program} (argv[0] {describe(argv[0])}){subcommand}"

    def child_base(cwd):
        return os.getcwd() if cwd is None else os.path.join(os.getcwd(), fs(cwd))

    def popen_plan(executable, args, cwd, env):
        """What subprocess.Popen hands fork_exec for these audit arguments, computed as Popen computes it."""
        argv = argv_of(args)
        name = os.fsencode(executable if executable is not None else argv[0])
        names = (name,) if os.path.dirname(name) else tuple(
            os.path.join(os.fsencode(directory), name) for directory in os.get_exec_path(env))
        env_list = None if env is None else [os.fsencode(key) + b"=" + os.fsencode(value) for key, value in env.items()]
        return argv, names, None if cwd is None else fs(cwd), env_list

    def popen_problem(args):
        argv, names, cwd, _ = popen_plan(args[0], args[1], args[2], args[3])
        return program_problem(names, argv, args[3], child_base(cwd), cwd is not None)

    def spawn_problem(path, args, env):
        # posix_spawn runs a bare name from this process's cwd and posix_spawnp searches this process's PATH; the audit
        # event does not say which, so both must be the same allowed program.
        name = fs(path)
        names = (name,) if os.sep in name else (name,) + tuple(os.path.join(d, name) for d in os.get_exec_path())
        return program_problem(names, argv_of(args), env, os.getcwd())

    def exec_problem(path, args, env):
        return program_problem((fs(path),), argv_of(args), env, os.getcwd())  # execv takes the path as given

    refused_imports = ("ctypes", "_ctypes", "_ctypes_test", "_testcapi", "_testinternalcapi", "_testbuffer",
                       "_testmultiphase", "_testsinglephase", "_xxsubinterpreters", "_xxinterpchannels", "_interpreters",
                       "_interpchannels", "_posixsubprocess")

    def import_problem(args):
        name = args[0] if args and type(args[0]) is str else ""
        for refused in refused_imports:
            if name == refused or name.startswith(refused + "."):
                return f"the module {name} is not loaded under the guard"
        return None

    allowed_families = frozenset({int(socket.AF_INET), int(socket.AF_INET6), int(socket.AF_UNIX), -1})

    def always(reason):
        return lambda args: reason

    checks = {
        "socket.connect": lambda args: address_problem(args[1]),
        "socket.bind": lambda args: address_problem(args[1]),
        "socket.sendto": lambda args: address_problem(args[1]),
        "socket.sendmsg": lambda args: None if args[1] is None else address_problem(args[1]),
        "socket.getaddrinfo": lambda args: name_problem(args[0]),
        "socket.gethostbyname": lambda args: name_problem(args[0]),
        "socket.gethostbyaddr": always("a reverse lookup can query the network"),
        "socket.getnameinfo": always("a reverse lookup can query the network"),
        "socket.sethostname": always("the host name is not changed by a test"),
        "socket.__new__": lambda args: None if args[1] in allowed_families else f"socket family {describe(args[1])}",
        "webbrowser.open": always("a browser is a network client"),
        "subprocess.Popen": popen_problem,
        "os.posix_spawn": lambda args: spawn_problem(args[0], args[1], args[2]),
        "os.exec": lambda args: exec_problem(args[0], args[1], args[2]),
        "os.spawn": lambda args: spawn_problem(args[1], args[2], args[3]),
        "os.system": always("a shell command"),
        "os.startfile": always("a shell action"),
        "import": import_problem,
        "cpython.PyInterpreterState_New": always("a subinterpreter has none of this interpreter's audit hooks"),
    }
    ctypes_reason = "ctypes reaches native code and raw memory that no audit hook sees"

    def judged(check, args):
        try:
            return check(args)
        except Exception as error:  # noqa: BLE001 - an argument the policy cannot judge is refused, not allowed
            return f"the guard could not judge its arguments ({type(error).__name__})"

    def problem(event, args):
        """The reason the guard refuses an audit event with these arguments, or None when it allows it."""
        check = checks.get(event)
        if check is not None:
            return judged(check, args)
        return ctypes_reason if event.startswith("ctypes.") else None

    def hook(event, args):
        local.approved = None  # a fork_exec approval lasts until the next audit event on this thread
        check = checks.get(event)
        if check is None:
            if event.startswith("ctypes."):
                refuse(event, ctypes_reason)
            return
        reason = judged(check, args)
        if reason is not None:
            refuse(event, reason)
        if event == "subprocess.Popen":
            local.approved = popen_plan(args[0], args[1], args[2], args[3])

    # --- wrappers that refuse before a host name is resolved ---------------------------------------------------------------

    real_methods = types.MappingProxyType({name: getattr(socket.socket, name)
                                           for name in ("connect", "connect_ex", "bind", "sendto", "sendmsg")})

    def checked(name, address):
        reason = address_problem(address)
        if reason is not None:
            refuse(f"socket.socket.{name}", reason)

    def connect(self, *args):
        if len(args) == 1:
            checked("connect", args[0])
        return real_methods["connect"](self, *args)

    def connect_ex(self, *args):
        if len(args) == 1:
            checked("connect_ex", args[0])
        return real_methods["connect_ex"](self, *args)

    def bind(self, *args):
        if len(args) == 1:
            checked("bind", args[0])
        return real_methods["bind"](self, *args)

    def sendto(self, *args):
        if len(args) in (2, 3):
            checked("sendto", args[-1])
        return real_methods["sendto"](self, *args)

    def sendmsg(self, *args):
        if len(args) >= 4 and args[3] is not None:
            checked("sendmsg", args[3])
        return real_methods["sendmsg"](self, *args)

    wrappers = types.MappingProxyType({"connect": connect, "connect_ex": connect_ex, "bind": bind, "sendto": sendto,
                                       "sendmsg": sendmsg})
    real_fork_exec = _posixsubprocess.fork_exec

    def fork_exec(*arguments):
        approved, local.approved = getattr(local, "approved", None), None
        if approved is None:
            refuse("_posixsubprocess.fork_exec", "a process started without subprocess.Popen's audited check just before")
        try:
            actual = (argv_of(arguments[0]), tuple(arguments[1]), None if arguments[4] is None else fs(arguments[4]),
                      None if arguments[5] is None else list(arguments[5]))
        except Exception:  # noqa: BLE001 - arguments fork_exec does not take are refused
            actual = None
        if actual != approved:
            refuse("_posixsubprocess.fork_exec", "an argv, executable list, cwd or environment other than the ones "
                                                 "subprocess.Popen's audited check allowed")
        return real_fork_exec(*arguments)

    # --- reporting ---------------------------------------------------------------------------------------------------------

    def take():
        with lock:
            taken = [log[index][2] for index in unreported]
            unreported.clear()
        return taken

    def refusals():
        """Every refusal so far, in order. Reading them reports nothing: an unreported one still fails its test."""
        with lock:
            return [entry[2] for entry in log]

    def unreported_refusals():
        """The refusals not yet reported to a test (reading them reports nothing)."""
        with lock:
            return [log[index][2] for index in unreported]

    class expect_refusal:
        """A block that must be refused, naming the events it expects (at least one). It passes only when the guard refused
        one of those events on this thread inside it, and it consumes only those refusals (and an EgressRefused of one of
        them leaving the block). Any other refusal inside it stays unreported, so it still fails the running test, and any
        other exception passes through. `refusals` lists the refusals it consumed."""

        def __init__(self, *events):
            if not events or not all(type(event) is str and event for event in events):
                raise TypeError("expect_refusal names the events it expects to be refused")
            self._events = frozenset(events)
            self.refusals = []

        def __enter__(self):
            with lock:
                self._start = len(log)
            self._thread = threading.get_ident()
            return self

        def __exit__(self, kind, value, traceback):
            with lock:
                mine = [index for index in unreported if index >= self._start and log[index][0] == self._thread
                        and log[index][1] in self._events]
                unreported[:] = [index for index in unreported if index not in mine]
                self.refusals = [log[index][2] for index in mine]
            if kind is not None:
                return isinstance(value, refused_class) and value.event in self._events and bool(mine)
            if not mine:
                raise AssertionError(f"the egress guard refused none of {sorted(self._events)} in this block")
            return False

    real_stop_test = unittest.result.TestResult.stopTest

    def already_failed(result, test):
        return any(case is test or getattr(case, "test_case", None) is test for case, _ in result.errors + result.failures)

    def stop_test(self, test):
        missed = take()
        if missed and not already_failed(self, test):
            try:
                raise refused_class("refused while this test ran (the refusal was caught before it reached the test): "
                                    + " | ".join(missed))
            except refused_class:
                self.addFailure(test, sys.exc_info())
        real_stop_test(self, test)

    def at_exit():
        missed = take()
        if missed:
            sys.stdout.flush()
            sys.stderr.write("egress guard: refused outside any test, or never reported:\n" + "\n".join(missed) + "\n")
            sys.stderr.flush()
            os._exit(exit_unreported)

    # --- installation --------------------------------------------------------------------------------------------------

    public = (
        ("LOOPBACK", loopback), ("PACKAGE_DIR", package_dir), ("CHILD_DIR", child_dir), ("REPO_ROOT", repo_root),
        ("EXIT_UNREPORTED_REFUSAL", exit_unreported), ("PYTHON", python), ("OPENSSL", openssl), ("GIT", git),
        ("UNAME", uname), ("OPENSSL_SHAPE", openssl_shape), ("TESTPKI_SHAPES", testpki_shapes),
        ("TEMP_ROOT", temp_root), ("CHECKS", types.MappingProxyType(checks)),
        ("SOCKET_WRAPPERS", wrappers), ("EgressRefused", refused_class), ("problem", problem),
        ("refusals", refusals), ("unreported", unreported_refusals), ("expect_refusal", expect_refusal),
    )

    def probe():
        """The hook itself, driven through sys.audit (which performs no operation): an off-literal destination refused,
        the literal allowed. Refusals while probing are not logged."""
        local.probing = True
        try:
            try:
                sys.audit("socket.connect", None, probe_destination)
                return False
            except refused_class:
                pass
            try:
                sys.audit("socket.connect", None, (loopback, 9))
                sys.audit("socket.getaddrinfo", loopback, 9, 0, 0, 0)
            except refused_class:
                return False
            return True
        finally:
            local.probing = False

    def installed():
        """Whether the guard is in place in this process: its audit hook registered and still judging with the captured
        policy (probed), every wrapper it installs still in place, and every public name still bound to what the guard
        captured. A module attribute assigned or patched after installation changes nothing the guard does, but makes
        this False while it lasts."""
        namespace = globals()
        return registered[0] \
            and all(socket.socket.__dict__.get(name) is wrapper for name, wrapper in wrappers.items()) \
            and subprocess._fork_exec is fork_exec and _posixsubprocess.fork_exec is fork_exec \
            and unittest.result.TestResult.stopTest is stop_test \
            and all(namespace.get(name) is value for name, value in public + (("installed", installed),)) \
            and probe()

    registered = [False]
    sys.addaudithook(hook)
    registered[0] = True
    for name, wrapper in wrappers.items():
        setattr(socket.socket, name, wrapper)
    subprocess._fork_exec = fork_exec
    _posixsubprocess.fork_exec = fork_exec
    unittest.result.TestResult.stopTest = stop_test
    atexit.register(at_exit)
    return public + (("installed", installed),)


for _name, _value in _install():
    globals()[_name] = _value
del _name, _value
