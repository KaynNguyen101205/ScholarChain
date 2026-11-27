"""Exit codes, planner refusal, and proof that the scripts cannot reach the network."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import contextlib
import io
import os
import re
import socket
import subprocess
import sys
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import vm

import plan_acquisition as planner

VALIDATOR = str(support.SCRIPTS_DIR / "validate_manifest.py")
PLANNER = str(support.SCRIPTS_DIR / "plan_acquisition.py")
REFUSAL_FLAGS = ("--execute", "--download", "--allow-download")
NETWORK_MODULES = {
    "aiohttp",
    "asyncio",
    "boto3",
    "botocore",
    "ftplib",
    "http",
    "httplib2",
    "httpx",
    "imaplib",
    "nntplib",
    "poplib",
    "pycurl",
    "requests",
    "smtplib",
    "_socket",
    "socket",
    "socketserver",
    "ssl",
    "telnetlib",
    "urllib",
    "urllib3",
    "webbrowser",
    "xmlrpc",
}
SCRIPT_ONLY_BANNED_MODULES = {"ctypes", "importlib", "multiprocessing", "subprocess"}
BANNED_CALLS = {"__import__", "eval", "exec", "compile"}
BANNED_OS_CALL_RE = re.compile(r"^(system|popen|exec|spawn|fork)")
DOWNLOADER_WORDS = ("curl", "wget", "urlopen", "urlretrieve")


# Record 241 finding 1 (work order 5A-DSE-A2-R1): the import rule alone does not see a test module that reaches socket, ssl
# or http.client through another module's attributes and opens real sockets. LOOPBACK_SOCKET_TEST_MODULES names, alone, the
# one test module allowed to do that (real TLS connections to a server it starts on the loopback address); it is checked
# instead by loopback_address_problems, which allows only the literal LOOPBACK_ADDRESS. Every other test module is checked by
# socket_uses and must neither serve, alias nor reach a socket through another module.
#
# Work order 5A-DSE-A2-R2 (record 300 finding 1; record 312 defects 1 and 2 and its observed gaps): both checks follow every
# binding form of LOOPBACK and every reach-through form below, and REPORT a form they cannot resolve (getattr with a computed
# name, globals(), vars(), __dict__, a dynamic import, a sys.modules lookup, a module loaded from an unresolved file) instead
# of passing it. In every test module, the exempt one included, each call of the venue-year HttpsTransport passes
# connection_class (the exempt module: its own loopback seam), and the venue-year build_real_transport() is never called.
#
# Work order 5A-DSE-A2-R3 (records 327 and 330): these syntax-tree checks are the SECONDARY layer. They follow the forms
# listed here and report some they cannot resolve, but reflection, code in a string, a pickle and a child process are
# open-ended, so they cannot be closed by enumeration. The primary control is the runtime egress guard
# (_egress_guard/__init__.py), installed before any test module's code runs, which refuses every socket operation whose
# destination is not the literal 127.0.0.1 (test_egress_guard proves it on each record 330 bypass form).
LOOPBACK_SOCKET_TEST_MODULES = ("test_openalex_venue_year_tls.py",)
LOOPBACK_ADDRESS = "127.0.0.1"
LOOPBACK_NAME = "LOOPBACK"
# Calls that bind, listen, accept or configure a real socket. Not one of them occurs in a test module outside the exemption.
SOCKET_SERVING_CALLS = {"create_server", "bind", "listen", "accept", "socketpair", "fromfd", "setsockopt", "wrap_socket"}
# Calls that take a network address (set_tunnel: the host a connection tunnels to).
ADDRESS_CALLS = {"create_server", "create_connection", "connect", "connect_ex", "bind", "sendto", "getaddrinfo", "gethostbyname",
                 "gethostbyname_ex", "set_tunnel"}
# Attribute names through which another module hands out a network module (tr.ssl, tr.http.client, tr.http.client.socket).
NETWORK_ATTRIBUTES = {"ssl", "socket", "_socket", "http", "client"}
CONNECTION_CLASSES = {"HTTPSConnection", "HTTPConnection"}
# An IPv4 literal, the name localhost, or the IPv6 loopback or any-address forms.
_ADDRESS_LITERAL_RE = re.compile(r"(?<![0-9])(?<![0-9]\.)(?:[0-9]{1,3}\.){3}[0-9]{1,3}(?![0-9])(?!\.[0-9])|localhost|\[::1?\]"
                                 r"|(?<![0-9A-Za-z:])::1?(?![0-9A-Za-z:])",
                                 re.IGNORECASE)
# A string that names LOOPBACK or the loopback seam as an attribute or patch target ("LOOPBACK", "module.LOOPBACK",
# ".LOOPBACK" in __name__ + ".LOOPBACK"): setattr, mock.patch and globals()["LOOPBACK"] rebind a name through such a string.
_LOOPBACK_REFERENCE_RE = re.compile(r"(?:\S*\.)?(?:LOOPBACK|loopback_connection_class)")
# The venue-year transport class, its seam, and the capture's builder of the real transport.
TRANSPORT_CLASS = "HttpsTransport"
SEAM_KEYWORD = "connection_class"
TRANSPORT_BUILDER = "build_real_transport"
LOOPBACK_SEAM = "loopback_connection_class"  # the exempt module's seam factory
# The other transports have no connection_class seam, and their captures build them: their test modules, written before
# this rule, rely on their own fail-hard network mocks. A call is judged as theirs only when its receiver is a name bound
# by an import of one of these modules and nothing else; any other receiver is judged as the venue-year one.
OTHER_TRANSPORT_MODULES = frozenset({"api_pilot_transport", "crossref_cohort_transport", "dblp_http_transport",
                                     "orcid_csv_transport", "orcid_works_transport"})
OTHER_CAPTURE_MODULES = frozenset({"acquire_dblp", "capture_api_pilot", "capture_crossref_cohort", "capture_orcid_anchor_batch",
                                   "capture_orcid_csv", "capture_orcid_works_pilot"})
# Names a network module hands out that open nothing: exception classes and constants. Reaching one of these through
# another module's attributes is allowed; reaching any other name that way is reported. Work order 5A-DSE-A2-R3 (record
# 330 false positives): reading, not calling, an all-capitals constant (tr.ssl.CERT_NONE) is allowed too.
SAFE_NETWORK_NAMES = frozenset({
    "BadStatusLine", "CERT_REQUIRED", "HTTPException", "IncompleteRead", "OPENSSL_VERSION", "OPENSSL_VERSION_INFO",
    "RemoteDisconnected", "SHUT_RDWR", "SOL_SOCKET", "SO_LINGER", "SSLCertVerificationError", "SSLEOFError", "SSLError",
    "SSLZeroReturnError", "responses", "timeout",
})
_CONSTANT_NAME_RE = re.compile(r"[A-Z][A-Z0-9_]*")
# Calls that only inspect their argument and never call it.
INTROSPECTION_CALLS = frozenset({"getsource", "getdoc", "signature", "isinstance", "issubclass", "assertIs", "assertIsNot",
                                 "assertIsInstance", "assertNotIsInstance"})
# Mock factories whose spec argument is only inspected (mock.Mock(spec=tr.http.client.HTTPResponse)).
MOCK_FACTORIES = frozenset({"Mock", "MagicMock", "NonCallableMock", "NonCallableMagicMock", "AsyncMock", "create_autospec"})
SPEC_KEYWORDS = frozenset({"spec", "spec_set"})
# A signature's own methods that call nothing (inspect.signature(f).bind(...) is not a socket bind).
SIGNATURE_METHODS = frozenset({"bind", "bind_partial"})
# Class attributes of the venue-year HttpsTransport that are plain values, so reading one is not a use of the class.
NON_CALLABLE_TRANSPORT_ATTRIBUTES = frozenset({"is_real_network_transport"})
EXEMPT_MODULE_NAME = "test_openalex_venue_year_tls"  # LOOPBACK_SOCKET_TEST_MODULES[0] as a module name
# Reflection the checks cannot follow: reported wherever it occurs (the exempt module also may not use setattr or delattr).
REFLECTION_BUILTINS = frozenset({"globals", "locals", "vars", "eval", "exec", "compile", "breakpoint"})
REFLECTION_CALLS = frozenset({"attrgetter", "methodcaller", "getmodule", "getmembers", "getmembers_static", "getattr_static",
                              "currentframe", "_getframe", "stack", "run_module", "SourceFileLoader", "SourcelessFileLoader",
                              "get_type_hints"})
REFLECTION_ATTRIBUTES = frozenset({"__dict__", "__globals__", "__builtins__", "__getattribute__", "__closure__",
                                   "__subclasses__", "__import__", "f_globals", "f_locals", "f_back", "__mro__", "__bases__",
                                   "__base__"})
IMPORT_CALLS = frozenset({"import_module", "__import__", "reload"})
# Calls that run or load a module from a file, with the position and keyword of their path argument. The path must resolve
# to a datasets/scripts module that is neither a transport nor the venue-year capture (_loaded_script).
FILE_LOAD_CALLS = {"spec_from_file_location": (1, "location"), "run_path": (0, "path_name")}
UNLOADABLE_SCRIPTS = frozenset({"capture_openalex_venue_year.py"})
MODULE_LOOKUP_CALLS = frozenset({"get", "pop", "setdefault", "__getitem__"})
# getattr may name none of these as a constant. Reading a connection's host is not among them (record 330 false positive
# getattr(x, 'host', None)); storing one is still reported in the exempt module, which may not call setattr at all.
CHECKED_NAMES = (NETWORK_ATTRIBUTES | CONNECTION_CLASSES | SOCKET_SERVING_CALLS | ADDRESS_CALLS | REFLECTION_BUILTINS
                 | REFLECTION_CALLS | REFLECTION_ATTRIBUTES | IMPORT_CALLS
                 | {TRANSPORT_CLASS, TRANSPORT_BUILDER, SEAM_KEYWORD, LOOPBACK_NAME, LOOPBACK_SEAM, "__init__",
                    "_create_connection", "modules", "getattr", "setattr"})
# Attribute stores that would move a connection off its address (the exempt module).
DESTINATION_ATTRIBUTES = frozenset({"host", "_tunnel_host", "_create_connection"})
# A module whose test makes a deliberate network attempt to prove its fail-hard mocks bite installs patches covering every
# one of these targets. Only then is a finding in FAIL_HARD_PROBES (each one exact, written before this rule) tolerated;
# test_fail_hard_probes_are_the_listed_ones_and_only_where_listed pins which module holds which.
FAIL_HARD_TARGETS = ("socket.socket.connect", "socket.create_connection", "socket.getaddrinfo", "ssl.SSLContext.wrap_socket",
                     "http.client.HTTPConnection.connect", "http.client.HTTPSConnection.connect")
FAIL_HARD_PROBES = frozenset({
    "imports a network module dynamically: importlib.import_module('socket')",
    "imports a network module dynamically: importlib.import_module('http.client')",
    "looks up a network or venue-year module in sys.modules: sys.modules['socket']",
    "looks up a network or venue-year module in sys.modules: sys.modules['ssl']",
    "reaches a network call through another module: transport_module.http.client.HTTPSConnection('pub.orcid.org', 443, "
    "timeout=1).connect()",
    "calls a network object reached through another module: transport_module.http.client.HTTPSConnection('pub.orcid.org', "
    "443, timeout=1)",
    # Work order 5A-DSE-A2-R3 (record 327 finding 1's class-name rule): the same probe in test_api_pilot, through the name
    # its importlib.import_module('http.client') call binds.
    "uses a connection class outside the exempt module: client.HTTPSConnection",
})
try:  # type parameters bind names too (Python 3.12)
    _TYPE_PARAMETER_NODES = (ast.TypeVar, ast.ParamSpec, ast.TypeVarTuple)
except AttributeError:  # pragma: no cover - older Python has no type parameters
    _TYPE_PARAMETER_NODES = ()


def _attribute_chain(node):
    """The attribute names of node, outermost last (a.b.c gives ["b", "c"]). It continues through a call or a subscript
    (a.b().c and a.b[0].c give ["b", "c"]) and stops at any other node."""
    names = []
    while isinstance(node, (ast.Attribute, ast.Call, ast.Subscript)):
        if isinstance(node, ast.Attribute):
            names.insert(0, node.attr)
            node = node.value
        else:
            node = node.func if isinstance(node, ast.Call) else node.value
    return names


def _leaf_name(node):
    """The name an expression ends in: a.b.c gives "c", f gives "f", anything else ""."""
    return node.attr if isinstance(node, ast.Attribute) else node.id if isinstance(node, ast.Name) else ""


def _parents(tree):
    parents = {}
    for node in ast.walk(tree):
        for child in ast.iter_child_nodes(node):
            parents[child] = node
    return parents


def _binding_nodes(tree, name):
    """Every node that binds or unbinds `name`, in any scope and statement form: assignment, annotated, augmented and
    tuple targets, :=, for and comprehension targets, with ... as, del, parameters (defaults included), def, class, import,
    except ... as, match captures, type parameters, and global or nonlocal declarations."""
    found = []
    for node in ast.walk(tree):
        if isinstance(node, ast.Name):
            bound = node.id == name and isinstance(node.ctx, (ast.Store, ast.Del))
        elif isinstance(node, ast.arg):
            bound = node.arg == name
        elif isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef, ast.ExceptHandler, ast.MatchAs,
                               ast.MatchStar) + _TYPE_PARAMETER_NODES):
            bound = node.name == name
        elif isinstance(node, ast.MatchMapping):
            bound = node.rest == name
        elif isinstance(node, ast.alias):
            bound = (node.asname or node.name.split(".")[0]) == name
        elif isinstance(node, (ast.Global, ast.Nonlocal)):
            bound = name in node.names
        else:
            bound = False
        if bound:
            found.append(node)
    return found


class _Module:
    """One parsed test module: its tree, parents, and the module each import-bound name names."""

    def __init__(self, source):
        self.tree = ast.parse(source)
        self.parents = _parents(self.tree)
        self._resolved = {}
        self._annotations = None

    def module_of(self, node):
        """The module a Name is bound to when every binding of it is an import of that one module; else None."""
        if not isinstance(node, ast.Name):
            return None
        if node.id not in self._resolved:
            bindings = _binding_nodes(self.tree, node.id)
            names = {binding.name if isinstance(binding, ast.alias) else None for binding in bindings}
            parents = {self.parents.get(binding).__class__ for binding in bindings}
            self._resolved[node.id] = (names.pop() if len(names) == 1 and bindings and None not in names
                                       and parents == {ast.Import} else None)
        return self._resolved[node.id]

    def inspected(self, node):
        """Whether node is an argument of a call that only inspects it (inspect.signature, isinstance, assertIs ...), or the
        spec of a mock factory (mock.Mock(spec=...), create_autospec(...))."""
        parent = self.parents.get(node)
        if isinstance(parent, ast.keyword) and parent.arg in SPEC_KEYWORDS:
            call = self.parents.get(parent)
            return isinstance(call, ast.Call) and _leaf_name(call.func) in MOCK_FACTORIES
        if isinstance(parent, ast.Call) and _leaf_name(parent.func) == "create_autospec" and parent.args and parent.args[0] is node:
            return True
        return isinstance(parent, ast.Call) and node is not parent.func and _leaf_name(parent.func) in INTROSPECTION_CALLS

    def signature_object(self, node):
        """Whether node is an inspect.signature(...) call, or a name bound only by one assignment of one."""
        if isinstance(node, ast.Name):
            function = self.enclosing_function(node)
            value = _single_assignment(function, node.id) if function is not None else None
            node = value if value is not None else _single_assignment(self.tree, node.id)
        return isinstance(node, ast.Call) and _leaf_name(node.func) == "signature"

    def patch_target(self, node):
        """Whether node is the object mock.patch.object patches (its first argument): patching opens nothing."""
        parent = self.parents.get(node)
        return (isinstance(parent, ast.Call) and parent.args and parent.args[0] is node and isinstance(parent.func, ast.Attribute)
                and parent.func.attr == "object" and _leaf_name(parent.func.value) == "patch")

    def annotation(self, node):
        """Whether node is part of an annotation (never called)."""
        if self._annotations is None:
            roots = [item.annotation for item in ast.walk(self.tree) if isinstance(item, (ast.arg, ast.AnnAssign)) and item.annotation]
            roots += [item.returns for item in ast.walk(self.tree) if isinstance(item, (ast.FunctionDef, ast.AsyncFunctionDef)) and item.returns]
            self._annotations = {id(sub) for root in roots for sub in ast.walk(root)}
        return id(node) in self._annotations

    def called(self, node):
        parent = self.parents.get(node)
        return isinstance(parent, ast.Call) and parent.func is node

    def enclosing_function(self, node):
        while node is not None and not isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
            node = self.parents.get(node)
        return node


def _string_constant(node):
    return node.value if isinstance(node, ast.Constant) and isinstance(node.value, str) else None


def _network_module_name(name):
    return name is not None and name.split(".")[0] in NETWORK_MODULES


def _venue_year_or_network(name):
    """A network module, a venue-year module, or the exempt loopback module (record 327 finding 1: another module that
    imports the exempt one inherits its network aliases, such as its _http_client)."""
    return _network_module_name(name) or name in ("openalex_venue_year_transport", "capture_openalex_venue_year",
                                                  EXEMPT_MODULE_NAME)


def _single_assignment(scope, name):
    """The value of the one assignment that binds name in scope, when nothing else binds it there; else None."""
    stores = [node for node in ast.walk(scope) if isinstance(node, ast.Assign) and len(node.targets) == 1
              and isinstance(node.targets[0], ast.Name) and node.targets[0].id == name]
    return stores[0].value if len(stores) == 1 and len(_binding_nodes(scope, name)) == 1 else None


def _loaded_script(module, call):
    """For a FILE_LOAD_CALLS call: the file name when its path resolves to a datasets/scripts module that is neither a
    transport nor in UNLOADABLE_SCRIPTS (a / "scripts" / "<name>.py", SCRIPTS_DIR / "<name>.py" or a / "datasets/scripts/
    <name>.py", possibly through str() and one variable of the function or the module); else None."""
    position, keyword = FILE_LOAD_CALLS[_leaf_name(call.func)]
    path = call.args[position] if len(call.args) > position else next((kw.value for kw in call.keywords if kw.arg == keyword), None)
    if isinstance(path, ast.Call) and _leaf_name(path.func) == "str" and len(path.args) == 1 and not path.keywords:
        path = path.args[0]
    if isinstance(path, ast.Name):
        function = module.enclosing_function(call)
        local = _single_assignment(function, path.id) if function is not None else None
        path = local if local is not None else _single_assignment(module.tree, path.id)
    parts = []
    while isinstance(path, ast.BinOp) and isinstance(path.op, ast.Div):
        parts[:0] = (_string_constant(path.right) or "\0").split("/")
        path = path.left
    name = parts[-1] if parts else None
    if {"..", "."} & set(parts):  # record 330: 'datasets/scripts/../tests/...' is not a scripts module
        return None
    in_scripts = "scripts" in parts[:-1] or (_leaf_name(path) == "SCRIPTS_DIR" and len(parts) == 1)
    if name and re.fullmatch(r"[a-z_]+\.py", name) and in_scripts and "transport" not in name and name not in UNLOADABLE_SCRIPTS:
        return name
    return None


class _Text:
    """The source text of a node, made only when a problem is reported."""

    def __init__(self, node):
        self.node = node

    def __format__(self, spec):
        return ast.unparse(self.node)


def _followable_seam(value):
    """Record 327 finding 3: outside the exempt module, the connection_class passed to the venue-year HttpsTransport is a
    lambda, a name, or a call of a name or of self.<name> / cls.<name> (every value the test modules pass), never an
    attribute or subscript chain such as inspect.signature(...).parameters[...].default."""
    if isinstance(value, (ast.Lambda, ast.Name)):
        return True
    if isinstance(value, ast.Call):
        func = value.func
        return isinstance(func, ast.Name) or (isinstance(func, ast.Attribute) and isinstance(func.value, ast.Name)
                                              and func.value.id in ("self", "cls"))
    return False


def _signature_used(module, node):
    """Record 327 finding 3: outside the exempt module, inspect.signature(...) of a checked name (the venue-year transport,
    its builder, a connection class or a network attribute) may stand alone, be inspected or bind arguments; any other use
    of its result (its parameters, their defaults, an assignment) hands out the real connection class."""
    mentions = {_leaf_name(sub) for argument in node.args for sub in ast.walk(argument)}
    if not mentions & ({TRANSPORT_CLASS, TRANSPORT_BUILDER} | CONNECTION_CLASSES | NETWORK_ATTRIBUTES):
        return False
    parent = module.parents.get(node)
    if isinstance(parent, ast.Attribute) and parent.attr in SIGNATURE_METHODS:
        return False
    top = node  # the whole chain read from the signature (.parameters['connection_class'].default) ...
    while isinstance(module.parents.get(top), (ast.Attribute, ast.Subscript)) and module.parents.get(top).value is top:
        top = module.parents.get(top)
    # ... may stand alone or be inspected (assertIs(real, inspect.signature(...).parameters[...].default)), never be
    # passed on, bound to a name or called.
    return not isinstance(module.parents.get(top), ast.Expr) and not module.inspected(top)


def _module_store_allowed(module, node):
    """A sys.modules store the checks allow: sys.modules[spec.name] = <a name bound once by module_from_spec(...)>, the form
    that registers a module loaded by path (whose path _loaded_script judges)."""
    parent = module.parents.get(node)
    if not (isinstance(node.ctx, ast.Store) and isinstance(node.slice, ast.Attribute) and node.slice.attr == "name"
            and isinstance(parent, ast.Assign) and parent.targets == [node] and isinstance(parent.value, ast.Name)):
        return False
    function = module.enclosing_function(node)
    value = _single_assignment(function, parent.value.id) if function is not None else None
    value = value if value is not None else _single_assignment(module.tree, parent.value.id)
    return isinstance(value, ast.Call) and _leaf_name(value.func) == "module_from_spec"


def _seam_problems(module, exempt):
    """Rules for every test module: the venue-year HttpsTransport is constructed with connection_class (the exempt module:
    connection_class=loopback_connection_class(...); any other module: a value _followable_seam accepts);
    build_real_transport() is never called; neither is referred to except to call it, inspect it, patch it as an object or
    read one of NON_CALLABLE_TRANSPORT_ATTRIBUTES; no reflection, dynamic import, module lookup or sys.modules store the
    checks cannot follow; and, outside the exempt module, no import of the exempt module and no use of the result of
    inspect.signature of a checked name (_signature_used)."""
    problems = []
    for node in ast.walk(module.tree):
        text = _Text(node)
        if isinstance(node, ast.Import):
            if not exempt and any(alias.name == EXEMPT_MODULE_NAME for alias in node.names):
                problems.append(f"imports the exempt loopback module: {text}")
        elif isinstance(node, ast.ImportFrom):
            names = {alias.name for alias in node.names}
            if "*" in names or names & CHECKED_NAMES:
                problems.append(f"imports a name the checks follow, or every name: {text}")
            if node.level == 0 and _venue_year_or_network(node.module):
                problems.append(f"imports from a venue-year or network module by name: {text}")
        elif isinstance(node, ast.Call):
            leaf = _leaf_name(node.func)
            receiver = node.func.value if isinstance(node.func, ast.Attribute) else None
            if leaf == TRANSPORT_CLASS:
                if not exempt and module.module_of(receiver) in OTHER_TRANSPORT_MODULES:
                    continue
                seams = [keyword for keyword in node.keywords if keyword.arg == SEAM_KEYWORD]
                unresolved = node.args or any(keyword.arg is None for keyword in node.keywords)
                if unresolved or len(seams) != 1:
                    problems.append(f"{TRANSPORT_CLASS} constructed without {SEAM_KEYWORD}: {text}")
                elif exempt and not (isinstance(seams[0].value, ast.Call) and isinstance(seams[0].value.func, ast.Name)
                                     and seams[0].value.func.id == LOOPBACK_SEAM):
                    problems.append(f"{TRANSPORT_CLASS} constructed without {SEAM_KEYWORD}={LOOPBACK_SEAM}(...): {text}")
                elif not exempt and not _followable_seam(seams[0].value):
                    problems.append(f"{TRANSPORT_CLASS} given a {SEAM_KEYWORD} the checks cannot follow: {text}")
            elif leaf == TRANSPORT_BUILDER:
                if exempt or module.module_of(receiver) not in OTHER_CAPTURE_MODULES:
                    problems.append(f"calls {TRANSPORT_BUILDER}: {text}")
            elif leaf == "getattr":
                name = _string_constant(node.args[1]) if len(node.args) > 1 else None
                if name is None:
                    problems.append(f"getattr with a name the checks cannot resolve: {text}")
                elif name in CHECKED_NAMES:
                    problems.append(f"getattr of a name the checks follow: {text}")
            elif (isinstance(node.func, ast.Name) and node.func.id in REFLECTION_BUILTINS) or leaf in REFLECTION_CALLS \
                    or (exempt and leaf in ("setattr", "delattr")):
                problems.append(f"reflection the checks cannot follow: {text}")
            elif leaf == "reload" and node.args and isinstance(node.args[0], ast.Name):
                # Record 330 false positive importlib.reload(cap): re-running a module bound by a plain import reaches
                # nothing new, except a network module, whose reload would drop the runtime guard's socket wrappers.
                name = module.module_of(node.args[0])
                if name is None:
                    problems.append(f"imports a module the checks cannot resolve: {text}")
                elif _network_module_name(name):
                    problems.append(f"imports a network module dynamically: {text}")
            elif leaf in IMPORT_CALLS:
                name = _string_constant(node.args[0]) if node.args else None
                if name is None:
                    problems.append(f"imports a module the checks cannot resolve: {text}")
                elif _network_module_name(name):
                    problems.append(f"imports a network module dynamically: {text}")
                elif _venue_year_or_network(name):
                    problems.append(f"imports a venue-year module dynamically: {text}")
            elif leaf in FILE_LOAD_CALLS:
                if _loaded_script(module, node) is None:
                    problems.append(f"loads a module from a file the checks cannot resolve: {text}")
            elif isinstance(node.func, ast.Attribute) and _leaf_name(receiver) == "modules" \
                    and (leaf == "update" or (leaf == "setdefault" and len(node.args) > 1)):
                problems.append(f"stores a module into sys.modules under a name the checks would trust: {text}")
            elif leaf in MODULE_LOOKUP_CALLS and isinstance(node.func, ast.Attribute) and _leaf_name(receiver) == "modules":
                name = _string_constant(node.args[0]) if node.args else None
                if name is None or _venue_year_or_network(name):
                    problems.append(f"looks up a network or venue-year module in sys.modules: {text}")
            elif leaf == "dict" and _leaf_name(receiver) == "patch" and node.args and _leaf_name(node.args[0]) == "modules" \
                    and (len(node.args) > 1 or any(keyword.arg != "clear" for keyword in node.keywords)):
                problems.append(f"stores a module into sys.modules under a name the checks would trust: {text}")
            elif leaf == "signature" and not exempt and _signature_used(module, node):
                problems.append(f"uses the signature of a checked name beyond inspecting it: {text}")
        elif isinstance(node, ast.Subscript) and _leaf_name(node.value) == "modules" and isinstance(node.ctx, ast.Load):
            name = _string_constant(node.slice)
            if not (isinstance(node.slice, ast.Name) and node.slice.id == "__name__") and (name is None or _venue_year_or_network(name)):
                problems.append(f"looks up a network or venue-year module in sys.modules: {text}")
        elif isinstance(node, ast.Subscript) and _leaf_name(node.value) == "modules" and not _module_store_allowed(module, node):
            # Record 330: a module stored under another module's name makes module_of trust an alias.
            problems.append(f"stores a module into sys.modules under a name the checks would trust: {text}")
        elif isinstance(node, ast.Attribute) and node.attr in REFLECTION_ATTRIBUTES:
            problems.append(f"reflection the checks cannot follow: {text}")
        if isinstance(node, (ast.Attribute, ast.Name)) and _leaf_name(node) in (TRANSPORT_CLASS, TRANSPORT_BUILDER) \
                and isinstance(node.ctx, ast.Load) and not module.called(node) and not module.inspected(node) \
                and not module.annotation(node) and not module.patch_target(node):
            parent = module.parents.get(node)
            if isinstance(parent, ast.Attribute) and parent.attr in NON_CALLABLE_TRANSPORT_ATTRIBUTES \
                    and not module.called(parent):
                continue  # record 330 false positive: tr.HttpsTransport.is_real_network_transport is a plain value
            receiver = node.value if isinstance(node, ast.Attribute) else None
            if exempt or module.module_of(receiver) not in OTHER_TRANSPORT_MODULES | OTHER_CAPTURE_MODULES:
                problems.append(f"refers to {_leaf_name(node)} without calling or inspecting it: {text}")
    return problems


def _connect_replaced(classdef):
    """Whether a connection subclass defines its own connect() that neither calls super() nor connects anything itself, so
    the inherited request() can never open a socket (http.client opens one only in connect()). Record 327 finding 4: the
    class defines connect() and nothing else (a docstring aside), with no decorator and no class keyword, so no other
    method of its own can call the base connect()."""
    body = classdef.body
    if body and isinstance(body[0], ast.Expr) and _string_constant(body[0].value) is not None:
        body = body[1:]
    if classdef.decorator_list or classdef.keywords or len(body) != 1 \
            or not (isinstance(body[0], ast.FunctionDef) and body[0].name == "connect" and not body[0].decorator_list):
        return False
    calls = [node for node in ast.walk(body[0]) if isinstance(node, ast.Call)]
    return not any(_leaf_name(call.func) in {"super", "_create_connection", "socket"} | ADDRESS_CALLS
                   | SOCKET_SERVING_CALLS for call in calls)


def _socket_findings(source):
    module = _Module(source)
    found = []
    for node in ast.walk(module.tree):
        if isinstance(node, ast.Call) and isinstance(node.func, ast.Attribute):
            chain = _attribute_chain(node.func)
            if isinstance(node.func.value, ast.Call) and _leaf_name(node.func.value.func) == "super" \
                    and chain[-1] in ADDRESS_CALLS | SOCKET_SERVING_CALLS:
                # Record 327 finding 4 and record 330: super().connect() or super(C, c).connect() reaches the base
                # connection's connect() whatever the subclass's own connect() does.
                found.append(f"calls a socket method through super(): {ast.unparse(node)}")
            if chain[-1] in SOCKET_SERVING_CALLS:
                # Record 330 false positive: inspect.signature(f).bind(...) binds arguments, not a socket.
                if not (chain[-1] in SIGNATURE_METHODS and module.signature_object(node.func.value)):
                    found.append(f"serves or configures a socket: {ast.unparse(node)}")
            elif chain[-1] in ADDRESS_CALLS and NETWORK_ATTRIBUTES & set(chain[:-1]):
                found.append(f"reaches a network call through another module: {ast.unparse(node)}")
            elif NETWORK_ATTRIBUTES & set(chain[:-1]) and chain[-1] not in SAFE_NETWORK_NAMES | ADDRESS_CALLS:
                # Not an address call (judged above): a socket, a connection class, a context or a request reached through
                # another module, whose own address calls or connection no rule here could follow.
                found.append(f"calls a network object reached through another module: {ast.unparse(node)}")
        elif isinstance(node, (ast.Assign, ast.AnnAssign)) and isinstance(node.value, ast.Attribute):
            if node.value.attr in NETWORK_ATTRIBUTES:
                found.append(f"aliases a network module reached through another module: {'.'.join(_attribute_chain(node.value))}")
        if isinstance(node, (ast.Attribute, ast.Name)) and _leaf_name(node) in CONNECTION_CLASSES \
                and isinstance(node.ctx, ast.Load) and not NETWORK_ATTRIBUTES & set(_attribute_chain(node)) \
                and not (module.patch_target(node) or module.inspected(node) or module.annotation(node)):
            # Record 327 finding 1: a connection class reached through a name that is no network attribute (an alias such
            # as the exempt module's _http_client, imported from it) is judged by the class name itself.
            parent = module.parents.get(node)
            if not (isinstance(parent, ast.ClassDef) and node in parent.bases and _connect_replaced(parent)):
                found.append(f"uses a connection class outside the exempt module: {ast.unparse(node)}")
        if isinstance(node, ast.Attribute) and not isinstance(module.parents.get(node), ast.Attribute) and not module.called(node):
            chain, parent = _attribute_chain(node), module.parents.get(node)
            if not NETWORK_ATTRIBUTES & set(chain) or chain[-1] in SAFE_NETWORK_NAMES or _CONSTANT_NAME_RE.fullmatch(chain[-1]):
                continue
            if isinstance(parent, (ast.Assign, ast.AnnAssign)) and parent.value is node and chain[-1] in NETWORK_ATTRIBUTES:
                continue  # an alias: judged above
            if module.patch_target(node) or module.inspected(node):
                continue
            if isinstance(parent, ast.ClassDef) and chain[-1] in CONNECTION_CLASSES and _connect_replaced(parent):
                continue
            found.append(f"uses a network object reached through another module: {ast.unparse(node)}")
    return found + _seam_problems(module, exempt=False), module


def installs_fail_hard_mocks(source):
    """Whether a module patches every FAIL_HARD_TARGETS target (by the target or a prefix of it, as a string constant that is
    not a docstring) and calls a patch function. A textual test: it does not show that the patches are active at a probe."""
    module = _Module(source)
    strings = {node.value for node in ast.walk(module.tree) if _string_constant(node) is not None
               and not isinstance(module.parents.get(node), ast.Expr)}
    patches = any(isinstance(node, ast.Call) and _leaf_name(node.func) == "patch" for node in ast.walk(module.tree))
    return patches and all(any(target == s or target.startswith(s + ".") for s in strings) for target in FAIL_HARD_TARGETS)


def tolerated_fail_hard_probes(source):
    """The findings of a module that socket_uses tolerates as FAIL_HARD_PROBES."""
    found, _ = _socket_findings(source)
    return sorted(set(found) & FAIL_HARD_PROBES) if installs_fail_hard_mocks(source) else []


def socket_uses(source):
    """Socket use a test module outside LOOPBACK_SOCKET_TEST_MODULES may not have: a call that serves or configures a socket;
    an assignment that aliases a network module reached through another module; an address call reached that way; any
    other call or use of a name reached that way except SAFE_NETWORK_NAMES (a connection subclass whose connect() opens
    nothing excepted); and every _seam_problems rule. A FAIL_HARD_PROBES finding is tolerated in a module that installs
    fail-hard mocks (installs_fail_hard_mocks)."""
    found, _ = _socket_findings(source)
    tolerated = set(tolerated_fail_hard_probes(source))
    return [finding for finding in found if finding not in tolerated]


def _address_argument(call):
    """The address a call names: its first positional argument, or the first element when that is a (host, port) tuple."""
    if not call.args:
        return None
    first = call.args[0]
    return first.elts[0] if isinstance(first, ast.Tuple) and first.elts else first


def _patch_problem(node):
    """Record 327 finding 2, in the exempt module: a mock.patch whose target, or a mock.patch.object whose attribute, is not
    a string constant (so the string rule cannot see whether it names LOOPBACK), and every mock.patch.multiple (keyword
    names) and mock.patch.dict (mapping keys). None when the call is no such patch."""
    func = node.func
    if isinstance(func, ast.Attribute) and func.attr in ("object", "multiple", "dict") and _leaf_name(func.value) == "patch":
        if func.attr != "object":
            return f"patch.{func.attr} names what it patches in a form the checks do not follow: {ast.unparse(node)}"
        attribute = node.args[1] if len(node.args) > 1 else next((kw.value for kw in node.keywords if kw.arg == "attribute"), None)
        if _string_constant(attribute) is None:
            return f"patch.object with an attribute that is not a string constant: {ast.unparse(node)}"
    elif _leaf_name(func) == "patch":
        target = node.args[0] if node.args else next((kw.value for kw in node.keywords if kw.arg == "target"), None)
        if _string_constant(target) is None:
            return f"patch with a target that is not a string constant: {ast.unparse(node)}"
    return None


def _exempt_module_problems(module):
    """The exempt module's own rules beyond the address calls: no reference to a checked call or connection class except
    by calling it, subclassing a connection class, or inspecting it; a connection subclass defines __init__ only and stores
    no attribute; no attribute store that moves a connection (host, _tunnel_host, _create_connection); no attribute store
    or string naming LOOPBACK or loopback_connection_class; no patch _patch_problem reports; and loopback_connection_class,
    when used, is bound once, by one module-level def."""
    problems = []
    checked = ADDRESS_CALLS | SOCKET_SERVING_CALLS | CONNECTION_CLASSES | {"__init__"}
    for node in ast.walk(module.tree):
        if isinstance(node, ast.Attribute):
            parent = module.parents.get(node)
            if isinstance(node.ctx, ast.Store) and node.attr in DESTINATION_ATTRIBUTES:
                problems.append(f"stores a connection destination: {ast.unparse(node)}")
            elif not isinstance(node.ctx, ast.Load) and node.attr in (LOOPBACK_NAME, LOOPBACK_SEAM):
                problems.append(f"rebinds {node.attr} as an attribute: {ast.unparse(node)}")
            elif node.attr in checked and isinstance(node.ctx, ast.Load) and not module.called(node) \
                    and not module.inspected(node) and not (isinstance(parent, ast.ClassDef) and node.attr in CONNECTION_CLASSES):
                problems.append(f"refers to {node.attr} without calling it, so its address cannot be checked: {ast.unparse(node)}")
        elif isinstance(node, ast.ClassDef) and any(_leaf_name(base) in CONNECTION_CLASSES for base in node.bases):
            for item in node.body:
                if isinstance(item, (ast.FunctionDef, ast.AsyncFunctionDef)) and item.name != "__init__":
                    problems.append(f"the connection subclass {node.name} defines {item.name}")
                elif not isinstance(item, (ast.FunctionDef, ast.Expr)):
                    problems.append(f"the connection subclass {node.name} has a statement other than __init__")
            if any(isinstance(sub, ast.Attribute) and isinstance(sub.ctx, (ast.Store, ast.Del)) for sub in ast.walk(node)):
                problems.append(f"the connection subclass {node.name} stores an attribute")
        elif _string_constant(node) is not None and _LOOPBACK_REFERENCE_RE.fullmatch(node.value):
            problems.append(f"a string names {LOOPBACK_NAME}: {node.value!r}")
        elif isinstance(node, ast.Call) and _patch_problem(node) is not None:
            problems.append(_patch_problem(node))
    if any(isinstance(node, ast.Call) and _leaf_name(node.func) == TRANSPORT_CLASS for node in ast.walk(module.tree)):
        seam = _binding_nodes(module.tree, LOOPBACK_SEAM)
        if len(seam) != 1 or not (isinstance(seam[0], ast.FunctionDef) and seam[0] in module.tree.body):
            problems.append(f"{LOOPBACK_SEAM} must be bound once, by one module-level def")
    return problems


def loopback_address_problems(source):
    """For a module in LOOPBACK_SOCKET_TEST_MODULES: LOOPBACK is bound once in any form, by one module-level assignment of
    the literal "127.0.0.1"; no other address literal appears in any string; and every address call, connection-class
    construction and super().__init__ of a connection class names LOOPBACK (any other __init__ call is reported). Returns
    the problems (none when the module connects to 127.0.0.1 only), and also a problem when it finds no create_server or
    connection-class address at all (so the check cannot pass vacuously). Also _exempt_module_problems and the
    _seam_problems rules for the exempt module."""
    module = _Module(source)
    tree = module.tree
    problems, checked = [], set()
    bindings = _binding_nodes(tree, LOOPBACK_NAME)
    assignments = [node for node in tree.body if isinstance(node, ast.Assign) and len(node.targets) == 1
                   and isinstance(node.targets[0], ast.Name) and node.targets[0].id == LOOPBACK_NAME]
    if len(bindings) != 1 or len(assignments) != 1 \
            or not (isinstance(assignments[0].value, ast.Constant) and assignments[0].value.value == LOOPBACK_ADDRESS):
        problems.append(f"{LOOPBACK_NAME} must be bound exactly once, by assigning the literal {LOOPBACK_ADDRESS!r}")
    for node in ast.walk(tree):
        if isinstance(node, ast.Constant) and isinstance(node.value, str):
            others = {literal for literal in _ADDRESS_LITERAL_RE.findall(node.value) if literal != LOOPBACK_ADDRESS}
            if others:
                problems.append(f"another address literal: {sorted(others)}")
        if not isinstance(node, ast.Call):
            continue
        func = node.func
        name = func.attr if isinstance(func, ast.Attribute) else func.id if isinstance(func, ast.Name) else ""
        is_super_init = (name == "__init__" and isinstance(func, ast.Attribute) and isinstance(func.value, ast.Call)
                         and isinstance(func.value.func, ast.Name) and func.value.func.id == "super")
        if name == "__init__" and not is_super_init:
            problems.append(f"__init__ at line {node.lineno} is not called through super(), so its address cannot be checked")
        if name in ADDRESS_CALLS or name in CONNECTION_CLASSES or is_super_init:
            address = _address_argument(node)
            if not (isinstance(address, ast.Name) and address.id == LOOPBACK_NAME):
                problems.append(f"{name} at line {node.lineno} does not name {LOOPBACK_NAME}")
            checked.add("connection" if is_super_init or name in CONNECTION_CLASSES else name)
    problems += _exempt_module_problems(module) + _seam_problems(module, exempt=True)
    if not {"create_server", "connection"} <= checked:
        problems.append("no create_server and connection-class address was found to check")
    return problems


def run(script, *args):
    # -B stops bytecode writes. The egress guard refuses a Python child whose PYTHON* environment differs from the
    # guarded process's (record 351 finding 2), so the child inherits this process's environment unchanged.
    environment = dict(os.environ)
    return subprocess.run(
        [sys.executable, "-B", script, *args],
        capture_output=True,
        text=True,
        timeout=60,
        cwd=support.REPO_ROOT,
        env=environment,
        check=False,
    )


def forbidden_uses(source, modules, strict=True):
    """Return every forbidden import or call found by walking a module's AST."""
    found = []
    for node in ast.walk(ast.parse(source)):
        if isinstance(node, ast.Import):
            found += [alias.name for alias in node.names if alias.name.split(".")[0] in modules]
        elif isinstance(node, ast.ImportFrom):
            if node.level == 0 and (node.module or "").split(".")[0] in modules:
                found.append(node.module)
        elif strict and isinstance(node, ast.Call):
            function = node.func
            if isinstance(function, ast.Name) and function.id in BANNED_CALLS:
                found.append(function.id)
            elif isinstance(function, ast.Attribute) and isinstance(function.value, ast.Name):
                if function.value.id == "os" and BANNED_OS_CALL_RE.match(function.attr):
                    found.append(f"{function.value.id}.{function.attr}")
        elif strict and isinstance(node, ast.Constant) and isinstance(node.value, str):
            lowered = node.value.lower()
            found += [word for word in DOWNLOADER_WORDS if word in lowered]
    return found


# The planner, validator and cache audit can neither reach the network nor write a file. The downloader core
# also holds no network import, but it writes cache files. Only the transport module may import
# http.client and ssl, and acquire_dblp.py reaches it through an injectable object.
DRY_RUN_SCRIPTS = ("audit_cache.py", "plan_acquisition.py", "validate_manifest.py")
DOWNLOADER_CORE = "acquire_dblp.py"
# The sampler reads the held dump and writes derived files, so like the downloader core it is not in the
# no-write category. It is network-free: it holds no network or process import.
SAMPLER = "sample_dblp.py"
SAMPLER_V2 = "sample_dblp_v2.py"  # attempt 2: imports SAMPLER unchanged; same network-free rule
TRANSPORT_MODULE = "dblp_http_transport.py"
# Phase 3H API pilot: the capture script is network-free like the downloader core and reaches the network only
# through an injectable object. Only its own transport module may import http.client and ssl.
API_PILOT_CORE = "capture_api_pilot.py"
API_PILOT_TRANSPORT = "api_pilot_transport.py"
# Phase 3H stage B: exports minimized samples from the consumed batch. It writes files and has no network code.
API_PILOT_EXPORT = "export_api_pilot_samples.py"
# Phase 3I: the ORCID CSV lookup script is network-free like the API pilot core and reaches the network only through an
# injectable object; only its own transport module may import http.client and ssl. The inventory script reads tracked files only.
ORCID_CSV_CORE = "capture_orcid_csv.py"
ORCID_CSV_TRANSPORT = "orcid_csv_transport.py"
ORCID_INVENTORY = "inventory_sample_orcids.py"
# Phase 4G: the Crossref DOI-cohort capture script is network-free like the API pilot core and reaches the network only through an
# injectable object built after the attempt marker exists; only its own transport module may import http.client and ssl.
CROSSREF_COHORT_CORE = "capture_crossref_cohort.py"
CROSSREF_COHORT_TRANSPORT = "crossref_cohort_transport.py"
# Phase 4I: the ORCID works-pilot capture script is network-free like the Crossref cohort core and reaches the network only
# through an injectable object built after the attempt marker exists; only its own transport module may import http.client,
# socket and ssl. The cohort selector, the body rules and the finalizer read tracked or cached files only.
ORCID_WORKS_CORE = "capture_orcid_works_pilot.py"
ORCID_WORKS_TRANSPORT = "orcid_works_transport.py"
ORCID_WORKS_OFFLINE = ("select_orcid_works_cohort.py", "orcid_works_body.py", "finalize_orcid_works_pilot.py")
# Phase 4K (4K-C-DSE-1): the anchor-batch capture is network-free like the 4I capture it extends and reaches the network only
# through the unchanged 4I transport, built after the attempt marker exists. The cohort selector and the projection tool read
# tracked files (and, for the projection, the private bodies when the human runs it) and hold no network or process import.
# 4K-ATTR-DSE-9: the pair counter reads the five pinned tracked inputs through the selector only.
ORCID_ANCHOR_CORE = "capture_orcid_anchor_batch.py"
ORCID_ANCHOR_OFFLINE = ("select_orcid_anchor_cohort.py", "project_orcid_anchor.py", "count_orcid_anchor_pairs.py")
# U4 option A2 (work order 94): the venue-year capture is network-free like the Crossref cohort core and reaches the network only
# through its own transport, built after every gate; only that transport may import http.client and ssl. The finalizer and the
# private DBLP export read cached or tracked files only and hold no network or process import. Work order 5A-DSE-A2-B2P: the
# b2 issuance package builder reads the tracked DRAFT files and writes only where it is told; no network or process import.
VENUE_YEAR_CORE = "capture_openalex_venue_year.py"
VENUE_YEAR_TRANSPORT = "openalex_venue_year_transport.py"
VENUE_YEAR_OFFLINE = ("finalize_openalex_venue_year.py", "export_dblp_private_reserialized.py", "build_openalex_venue_year_issuance.py")
# Work order 5A-DS-FIELDS (record 810): the counts-only field-presence counter reads tracked samples and pinned private
# files in the ignored cache, prints counts only and writes at most one --out file; no network or process import.
FIELD_PRESENCE_TOOLS = ("count_field_presence.py",)
# Work order 5A-DS-REDACT (record 877): the keyed redaction of the venue-year policy exclusions reads the policy, its
# attestation, pinned samples and a private input outside the repository, prints counts and digests only and writes the
# policy and attestation files alone; no network or process import.
REDACTION_TOOLS = ("redact_venue_year_exclusions.py",)
# Phase 4F: the DBLP raw-evidence tools read the held DTD or dump once (step 1b) or derived files only, and write derived
# or tracked sample files. Like the samplers they are network-free and hold no network or process import.
RAW_EVIDENCE_TOOLS = (
    "derive_dblp_declarations.py",
    "scan_dblp_raw_shapes.py",
    "recut_dblp_extract.py",
    "export_dblp_raw_subset.py",
    "report_dblp_raw_evidence.py",
)


def script_paths():
    return [support.SCRIPTS_DIR / name for name in DRY_RUN_SCRIPTS]


def network_free_script_paths():
    return script_paths() + [
        support.SCRIPTS_DIR / DOWNLOADER_CORE,
        support.SCRIPTS_DIR / SAMPLER,
        support.SCRIPTS_DIR / SAMPLER_V2,
        support.SCRIPTS_DIR / API_PILOT_CORE,
        support.SCRIPTS_DIR / API_PILOT_EXPORT,
        support.SCRIPTS_DIR / ORCID_CSV_CORE,
        support.SCRIPTS_DIR / ORCID_INVENTORY,
        support.SCRIPTS_DIR / CROSSREF_COHORT_CORE,
        support.SCRIPTS_DIR / ORCID_WORKS_CORE,
        support.SCRIPTS_DIR / ORCID_ANCHOR_CORE,
        support.SCRIPTS_DIR / VENUE_YEAR_CORE,
    ] + [support.SCRIPTS_DIR / name for name in RAW_EVIDENCE_TOOLS + ORCID_WORKS_OFFLINE + ORCID_ANCHOR_OFFLINE + VENUE_YEAR_OFFLINE + FIELD_PRESENCE_TOOLS
                                         + REDACTION_TOOLS]


class NetworkInspection(unittest.TestCase):
    def test_scripts_exist_to_inspect(self):
        self.assertEqual(
            sorted(
                (DOWNLOADER_CORE, SAMPLER, SAMPLER_V2, TRANSPORT_MODULE, API_PILOT_CORE, API_PILOT_TRANSPORT, API_PILOT_EXPORT,
                 ORCID_CSV_CORE, ORCID_CSV_TRANSPORT, ORCID_INVENTORY, CROSSREF_COHORT_CORE, CROSSREF_COHORT_TRANSPORT,
                 ORCID_WORKS_CORE, ORCID_WORKS_TRANSPORT, ORCID_ANCHOR_CORE, VENUE_YEAR_CORE, VENUE_YEAR_TRANSPORT)
                + DRY_RUN_SCRIPTS
                + VENUE_YEAR_OFFLINE
                + RAW_EVIDENCE_TOOLS
                + ORCID_WORKS_OFFLINE
                + ORCID_ANCHOR_OFFLINE
                + FIELD_PRESENCE_TOOLS
                + REDACTION_TOOLS
                + ("verify_retained_samples.py",)  # read-only check of the retained samples (2026-11-27)
            ),
            sorted(path.name for path in support.SCRIPTS_DIR.glob("*.py")),
        )

    def test_every_script_but_the_transport_is_free_of_network_and_process_use(self):
        for path in network_free_script_paths():
            with self.subTest(path=path.name):
                source = path.read_text(encoding="utf-8")
                modules = NETWORK_MODULES | SCRIPT_ONLY_BANNED_MODULES
                self.assertEqual([], forbidden_uses(source, modules))

    def test_every_test_module_is_free_of_network_imports(self):
        for path in sorted(support.TESTS_DIR.glob("*.py")):
            with self.subTest(path=path.name):
                source = path.read_text(encoding="utf-8")
                modules = NETWORK_MODULES - {"socket"} if path.name == Path(__file__).name else NETWORK_MODULES
                self.assertEqual([], forbidden_uses(source, modules, strict=False))

    def test_no_test_module_opens_a_socket_except_the_named_loopback_module(self):
        """Record 241 finding 1: every test module except LOOPBACK_SOCKET_TEST_MODULES neither serves, aliases nor reaches a
        socket through another module; the exempt module connects to the literal 127.0.0.1 only."""
        names = sorted(path.name for path in support.TESTS_DIR.glob("*.py"))
        for name in LOOPBACK_SOCKET_TEST_MODULES:
            self.assertIn(name, names)
        self.assertEqual(1, len(LOOPBACK_SOCKET_TEST_MODULES))
        for path in sorted(support.TESTS_DIR.glob("*.py")):
            with self.subTest(path=path.name):
                source = path.read_text(encoding="utf-8")
                if path.name in LOOPBACK_SOCKET_TEST_MODULES:
                    self.assertEqual([], loopback_address_problems(source))
                else:
                    self.assertEqual([], socket_uses(source))

    def test_the_exemption_is_needed_and_the_address_check_bites(self):
        """The exempt module fails the rule every other module is held to, and each change that would point it at another
        address fails its own check."""
        source = (support.TESTS_DIR / LOOPBACK_SOCKET_TEST_MODULES[0]).read_text(encoding="utf-8")
        self.assertTrue(socket_uses(source))  # without the exemption it would be refused
        self.assertIn(f'{LOOPBACK_NAME} = "{LOOPBACK_ADDRESS}"\n', source)
        mutations = {
            "another loopback value": (f'{LOOPBACK_NAME} = "{LOOPBACK_ADDRESS}"\n', f'{LOOPBACK_NAME} = "10.0.0.1"\n'),
            "server bound elsewhere": (f"create_server(({LOOPBACK_NAME}, 0))", 'create_server(("0.0.0.0", 0))'),
            "connection to the requested host": (f"super().__init__({LOOPBACK_NAME}, port,", "super().__init__(host, port,"),
            "a second address literal": ('"""Close with SO_LINGER 0', '"""Fallback 192.0.2.1. Close with SO_LINGER 0'),
            "an extra connection": ("def reset(tls) -> None:\n", "def reset(tls) -> None:\n    _socket.create_connection((host, 443))\n"),
        }
        for name, (old, new) in mutations.items():
            with self.subTest(mutation=name):
                self.assertEqual(1, source.count(old))
                self.assertTrue(loopback_address_problems(source.replace(old, new)))
        self.assertTrue(loopback_address_problems("import x\n"))  # nothing to check is not a pass

    def test_the_socket_rule_catches_reach_through_forms(self):
        cases = (
            "_ssl = tr.ssl",
            "_socket = tr.http.client.socket",
            "client = transport_module.http.client",
            "tr.http.client.socket.create_connection(('example.invalid', 443))",
            "server = anything.create_server(('127.0.0.1', 0))",
            "listener.bind(('0.0.0.0', 0))",
            "sock.setsockopt(1, 2, 3)",
            "context.wrap_socket(raw)",
        )
        for source in cases:
            with self.subTest(source=source):
                self.assertTrue(socket_uses(source))
        for source in ("IncompleteRead = transport_module.http.client.IncompleteRead", "transport.request('GET', url)",
                       "with mock.patch('socket.create_connection'): pass"):
            with self.subTest(source=source):
                self.assertEqual([], socket_uses(source))

    # --- work order 5A-DSE-A2-R2: record 300 finding 1 and record 312 ------------------------------------------------

    TLS_LOOPBACK_LINE = f'{LOOPBACK_NAME} = "{LOOPBACK_ADDRESS}"\n'
    TLS_RESET = "def reset(tls) -> None:\n"
    TLS_SEAM_CALL = "tr.HttpsTransport(connection_class=loopback_connection_class(server.port, self.certificate, self.seen))"
    TLS_CONNECTION = "    class LoopbackConnection(_http_client.HTTPSConnection):\n        def __init__(self, host, port_, timeout, context):\n"
    TLS_SEAM_DEF = "def loopback_connection_class(port: int, certificate: Path, seen: list):"

    def tls_source(self):
        source = (support.TESTS_DIR / LOOPBACK_SOCKET_TEST_MODULES[0]).read_text(encoding="utf-8")
        for anchor in (self.TLS_LOOPBACK_LINE, self.TLS_RESET, self.TLS_SEAM_CALL, self.TLS_CONNECTION, self.TLS_SEAM_DEF):
            self.assertEqual(1, source.count(anchor), anchor)
        self.assertEqual([], loopback_address_problems(source))
        return source

    def test_every_binding_form_of_loopback_is_caught(self):
        """Record 312 defect 1: LOOPBACK bound a second time, in any statement form, points every checked call elsewhere."""
        source = self.tls_source()
        after_line = {
            "annotated assignment": 'LOOPBACK: str = "api.openalex.org"\n',
            "annotation only": "LOOPBACK: str\n",
            "augmented assignment": 'LOOPBACK += ".example.org"\n',
            "assignment expression": '(LOOPBACK := "api.openalex.org")\n',
            "tuple assignment": 'LOOPBACK, _unused = "api.openalex.org", 0\n',
            "starred target": '*LOOPBACK, = ["api.openalex.org"]\n',
            "list target": '[LOOPBACK] = ["api.openalex.org"]\n',
            "chained assignment": 'LOOPBACK = _other = "127.0.0.1"\n',
            "same value again": 'LOOPBACK = "127.0.0.1"\n',
            "conditional assignment": 'if True:\n    LOOPBACK = "api.openalex.org"\n',
            "for target": 'for LOOPBACK in ("api.openalex.org",):\n    pass\n',
            "comprehension target": '_unused = [LOOPBACK for LOOPBACK in ("api.openalex.org",)]\n',
            "with target": 'with open(__file__) as LOOPBACK:\n    pass\n',
            "deletion": "del LOOPBACK\n",
            "global declaration": 'def _rebind():\n    global LOOPBACK\n    LOOPBACK = "api.openalex.org"\n',
            "nonlocal declaration": 'def _outer():\n    LOOPBACK = "x"\n    def _inner():\n        nonlocal LOOPBACK\n',
            "function name": "def LOOPBACK():\n    pass\n",
            "class name": "class LOOPBACK:\n    pass\n",
            "import as": "import json as LOOPBACK\n",
            "from import": "from json import LOOPBACK\n",
            "except as": "try:\n    pass\nexcept ValueError as LOOPBACK:\n    pass\n",
            "match capture": 'match "api.openalex.org":\n    case LOOPBACK:\n        pass\n',
            "lambda parameter": '_f = lambda LOOPBACK="api.openalex.org": LOOPBACK\n',
            "type alias": "type LOOPBACK = str\n",
            "globals item": 'globals()["LOOPBACK"] = "api.openalex.org"\n',
            "vars item": 'vars()["LOOPBACK"] = "api.openalex.org"\n',
            "setattr on the module": 'setattr(sys.modules[__name__], "LOOPBACK", "api.openalex.org")\n',
            "attribute on the module": 'sys.modules[__name__].LOOPBACK = "api.openalex.org"\n',
            "patch by name": 'mock.patch(__name__ + ".LOOPBACK", "api.openalex.org").start()\n',
            "patch.object by name": 'mock.patch.object(sys.modules[__name__], "LOOPBACK", "api.openalex.org").start()\n',
            "seam replaced by name": 'mock.patch.object(sys.modules[__name__], "loopback_connection_class", print).start()\n',
        }
        in_signature = {
            "parameter default": ", LOOPBACK=\"api.openalex.org\"):",
            "keyword-only parameter": ", *, LOOPBACK=\"api.openalex.org\"):",
            "star parameter": ", *LOOPBACK):",
            "double-star parameter": ", **LOOPBACK):",
        }
        cases = {name: source.replace(self.TLS_LOOPBACK_LINE, self.TLS_LOOPBACK_LINE + text) for name, text in after_line.items()}
        cases.update({name: source.replace(self.TLS_SEAM_DEF, self.TLS_SEAM_DEF[:-2] + text) for name, text in in_signature.items()})
        cases["type parameter"] = source.replace(self.TLS_SEAM_DEF, self.TLS_SEAM_DEF.replace("(port", "[LOOPBACK](port"))
        for name, mutated in cases.items():
            with self.subTest(form=name):
                self.assertNotEqual(source, mutated)
                ast.parse(mutated)
                self.assertTrue(loopback_address_problems(mutated))

    def test_unresolvable_or_seam_bypassing_forms_in_the_exempt_module_are_caught(self):
        """Record 300 finding 1 and record 312's gaps, in the exempt module: the default connection, a builder call, a computed
        name, a reference that is not a call, an unbound __init__, a moved destination, a tunnel and a connect() override."""
        source = self.tls_source()
        in_reset = {
            "the default connection": "tr.HttpsTransport().request('GET', R1_URL, dict(cap.HEADERS), 1.0, 1.0, 1.0)",
            "a clock only": "tr.HttpsTransport(clock=lambda: 0.0)",
            "keywords from a mapping": "tr.HttpsTransport(**{'connection_class': _http_client.HTTPSConnection})",
            "the real connection class as seam": "tr.HttpsTransport(connection_class=_http_client.HTTPSConnection)",
            "another seam factory": "tr.HttpsTransport(connection_class=lambda *a, **k: None)",
            "the real builder": "cap.build_real_transport()",
            "the builder by attribute chain": "cap.sys.modules['capture_openalex_venue_year'].build_real_transport()",
            "a class alias": "_T = tr.HttpsTransport",
            "getattr of a checked call": "getattr(_socket, 'create_connection')(('api.openalex.org', 443))",
            "getattr with a computed name": "getattr(_socket, 'create_' + 'connection')(('api.openalex.org', 443))",
            "an address call held, not called": "_open = _socket.create_connection",
            "an unbound __init__": "_http_client.HTTPSConnection.__init__(tls, 'api.openalex.org', 443)",
            "a tunnel": "_http_client.HTTPSConnection(LOOPBACK, 1).set_tunnel('api.openalex.org')",
            "globals": "globals()['_socket'].create_connection(('api.openalex.org', 443))",
            "__dict__": "_socket.__dict__['create_connection'](('api.openalex.org', 443))",
            "attrgetter": "operator.attrgetter('create_connection')(_socket)(('api.openalex.org', 443))",
            "eval": "eval('_socket.create_connection')(('api.openalex.org', 443))",
            "dynamic import": "importlib.import_module('socket')",
            "sys.modules lookup": "sys.modules['socket'].create_connection(('api.openalex.org', 443))",
            "a file loaded by path": "runpy.run_path(str(support.SCRIPTS_DIR / 'openalex_venue_year_transport.py'))",
        }
        cases = {name: source.replace(self.TLS_RESET, f"{self.TLS_RESET}    {text}\n") for name, text in in_reset.items()}
        cases["the seam call without the seam"] = source.replace(self.TLS_SEAM_CALL, "tr.HttpsTransport()")
        cases["the seam factory bound twice"] = source + "\n\ndef loopback_connection_class(*args):\n    return None\n"
        cases["a destination stored in the connection"] = source.replace(
            self.TLS_CONNECTION, self.TLS_CONNECTION + "            self.host = 'api.openalex.org'\n")
        cases["a connect() override"] = source.replace(
            self.TLS_CONNECTION, self.TLS_CONNECTION.replace("        def __init__", "        def connect(self):\n            pass\n\n"
                                                                                  "        def __init__"))
        cases["a star import"] = source.replace(self.TLS_RESET, "from capture_openalex_venue_year import *\n\n\n" + self.TLS_RESET)
        cases["the class by name"] = source.replace(self.TLS_RESET, "from openalex_venue_year_transport import HttpsTransport\n\n\n"
                                                    + self.TLS_RESET)
        for name, mutated in cases.items():
            with self.subTest(form=name):
                self.assertNotEqual(source, mutated)
                ast.parse(mutated)
                self.assertTrue(loopback_address_problems(mutated))

    def test_reach_through_and_unresolvable_forms_outside_the_exemption_are_caught(self):
        """Record 312 defect 2 and its observed gaps, record 300 finding 1: a chain through a call, a connection class
        constructed or used, a network object passed on in any binding form, the venue-year transport without its seam,
        the builder, computed names, reflection, dynamic imports, sys.modules and files loaded by path."""
        header = "import openalex_venue_year_transport as tr\nimport capture_openalex_venue_year as cap\n"
        cases = (
            "tr.http.client.socket.socket().connect(('api.openalex.org', 443))",
            "tr.http.client.HTTPSConnection('api.openalex.org', 443).request('GET', '/')",
            "connection = tr.http.client.HTTPConnection('example.org')",
            "sock = tr.http.client.socket.socket()\nsock.connect(('api.openalex.org', 443))",
            "Connection = tr.http.client.HTTPSConnection",
            "context = tr.ssl.create_default_context()",
            "tr.http.client.socket.socket()[0].connect(('x', 1))",
            "use(tr.ssl)",
            "(s := tr.ssl)",
            "s, t = tr.ssl, 1",
            "def f(s=tr.ssl):\n    pass",
            "for s in (tr.ssl,):\n    pass",
            "x = [tr.http.client][0]",
            "class C(tr.http.client.HTTPSConnection):\n    pass",
            "class C(tr.http.client.HTTPSConnection):\n    def connect(self):\n        super().connect()",
            "class C(tr.http.client.HTTPSConnection):\n    def connect(self):\n        self.sock = tr.http.client.socket.create_connection(('x', 1))",
            "tr.HttpsTransport().request('GET', url, {}, 1.0, 1.0, 1.0)",
            "tr.HttpsTransport(clock=lambda: 0.0)",
            "tr.HttpsTransport(**options)",
            "Transport = tr.HttpsTransport",
            "t = tr\nt.HttpsTransport()",
            "from openalex_venue_year_transport import HttpsTransport",
            "from openalex_venue_year_transport import http",
            "from capture_openalex_venue_year import *",
            "cap.build_real_transport()",
            "build = cap.build_real_transport",
            "fin.capture.build_real_transport()",
            "states.cap.build_real_transport()",
            "import api_pilot_transport as cap\ncap = None\ncap.build_real_transport()",
            "getattr(tr, 'ssl')",
            "getattr(tr.http.client, 'HTTPSConnection')('x')",
            "getattr(tr, name)",
            "getattr(cap, 'build_real_transport')()",
            "globals()['tr']",
            "vars(tr)['ssl']",
            "tr.__dict__['ssl']",
            "tr.HttpsTransport.request.__globals__['http']",
            "operator.attrgetter('ssl')(tr)",
            "eval('tr.ssl')",
            "exec('import socket')",
            "importlib.import_module('socket')",
            "importlib.import_module(name)",
            "__import__('ssl')",
            "importlib.import_module('openalex_venue_year_transport')",
            "sys.modules['socket']",
            "sys.modules.get('ssl')",
            "sys.modules[name]",
            "importlib.util.spec_from_file_location('t', SCRIPTS / 'openalex_venue_year_transport.py')",
            "importlib.util.spec_from_file_location('t', path)",
            "runpy.run_path(str(support.SCRIPTS_DIR / 'capture_openalex_venue_year.py'), run_name='__main__')",
            "runpy.run_path(path)",
        )
        for text in cases:
            with self.subTest(source=text):
                self.assertTrue(socket_uses(header + text))

    def test_the_forms_the_tests_rely_on_stay_allowed(self):
        """No false positives on the forms the test modules use: exception classes and constants reached through the
        transport, patch targets, the seam, a connection subclass whose connect() opens nothing, introspection, annotations,
        other transports (no seam exists; their modules hold fail-hard mocks) and validator copies loaded by path."""
        header = "import openalex_venue_year_transport as tr\nimport capture_openalex_venue_year as cap\n"
        cases = (
            "IncompleteRead = tr.http.client.IncompleteRead",
            "raise tr.ssl.SSLCertVerificationError('x')",
            "transport.request('GET', url)",
            "with mock.patch('socket.create_connection'):\n    pass",
            "with mock.patch.object(tr.http.client, 'HTTPSConnection', fake):\n    pass",
            "tr.HttpsTransport(clock=lambda: 0.0, connection_class=fake_connection(log))",
            "class C(tr.http.client.HTTPSConnection):\n    def connect(self):\n        self.sock = FakeSock()",
            "mock.patch.object(cap, 'build_real_transport', builder)",
            "self.assertIsInstance(built, tr.HttpsTransport)",
            "inspect.signature(tr.HttpsTransport)",
            "inspect.getsource(cap.build_real_transport)",
            "def f(transport: tr.HttpsTransport) -> tr.HttpsTransport:\n    pass",
            "getattr(self, 'runs', 0)",
            "sys.modules[__name__]",
            "module = importlib.util.module_from_spec(spec)\nsys.modules[spec.name] = module",  # the form the modules use
            "sys.modules.pop('dblp_http_transport', None)",
            "import api_pilot_transport as transport_module\ntransport_module.HttpsTransport().request('GET', u, {}, 1.0, 1.0)",
            "import acquire_dblp as acquire\nacquire.build_real_transport()",
            "path = REPO / 'datasets' / 'scripts' / 'validate_manifest.py'\n"
            "spec = importlib.util.spec_from_file_location('vm_copy', path)",
            "SCRIPT = support.SCRIPTS_DIR / 'capture_orcid_anchor_batch.py'\nrunpy.run_path(str(SCRIPT), run_name='__main__')",
            "script = support.REPO_ROOT / 'datasets/scripts/capture_orcid_anchor_batch.py'\nrunpy.run_path(str(script))",
        )
        for text in cases:
            with self.subTest(source=text):
                self.assertEqual([], socket_uses(header + text))

    # --- work order 5A-DSE-A2-R3: record 327 findings 1-4 and record 330 (the secondary, syntax-tree layer) -------------

    def test_record_327_findings_outside_the_exemption_are_caught(self):
        """Finding 1 (a connection class through an alias, or the exempt module imported), finding 3 (the real default as
        the seam), finding 4 (a no-op connect() beside a method that calls the base connect()) and the record 330 forms
        of the same kinds (super(C, c), __mro__, __bases__, get_type_hints, sys.modules stores, a '..' path)."""
        header = "import openalex_venue_year_transport as tr\nimport capture_openalex_venue_year as cap\n"
        noop = "class C(tr.http.client.HTTPSConnection):\n    def connect(self):\n        pass\n"
        cases = {
            "finding 1: the exempt module's alias": "from test_openalex_venue_year_tls import _http_client\n"
                                                    "_http_client.HTTPSConnection('api.openalex.org', 443).request('GET', '/')",
            "finding 1: the exempt module imported": "import test_openalex_venue_year_tls as tls\ntls.LOOPBACK",
            "finding 1: the exempt module imported dynamically": "importlib.import_module('test_openalex_venue_year_tls')",
            "finding 1: any alias of a connection class": "client = other.client_module\nclient.HTTPSConnection('x').connect()",
            "finding 1: a connection class by name": "HTTPConnection = alias\nHTTPConnection('example.org')",
            "finding 3: the default as the seam": "tr.HttpsTransport(connection_class=inspect.signature(tr.HttpsTransport)"
                                                  ".parameters['connection_class'].default).request('GET', url, {}, 1, 1, 1)",
            "finding 3: the signature kept": "signature = inspect.signature(tr.HttpsTransport)",
            "finding 3: its parameters kept": "parameters = inspect.signature(tr.HttpsTransport).parameters",
            "finding 3: its default passed on": "use(inspect.signature(tr.HttpsTransport).parameters['connection_class'].default)",
            "finding 3: a seam reached through attributes": "tr.HttpsTransport(connection_class=holder.real)",
            "finding 3: a seam reached through a subscript": "tr.HttpsTransport(connection_class=classes[0])",
            "record 330: get_type_hints": "typing.get_type_hints(tr.HttpsResponse.__init__)['connection']",
            "finding 4: a second method": noop + "    def open(self):\n        super().connect()\nC('api.openalex.org', 443).open()",
            "finding 4: a decorated connect": "class C(tr.http.client.HTTPSConnection):\n    @staticmethod\n"
                                              "    def connect():\n        pass",
            "record 330: super(C, c).connect()": noop + "c = C('x', 1)\nsuper(C, c).connect()",
            "record 330: a helper calling super().connect()": "def helper(self):\n    super().connect()",
            "record 330: __mro__": noop + "C.__mro__[1].connect(C('x', 1))",
            "record 330: __bases__": noop + "C.__bases__[0].connect(C('x', 1))",
            "record 330: a store into sys.modules": "sys.modules['api_pilot_transport'] = tr",
            "record 330: sys.modules.update": "sys.modules.update({'api_pilot_transport': tr})",
            "record 330: sys.modules.setdefault": "sys.modules.setdefault('api_pilot_transport', tr)",
            "record 330: patch.dict of sys.modules": "mock.patch.dict(sys.modules, {'api_pilot_transport': tr}).start()",
            "record 330: a store of another value under spec.name": "sys.modules[spec.name] = tr",
            "record 330: a deletion from sys.modules": "del sys.modules['socket']",
            "record 330: a path through ..": "runpy.run_path(str(support.REPO_ROOT / 'datasets/scripts/../tests/"
                                             "test_openalex_venue_year_tls.py'))",
            "record 330: a load through ..": "importlib.util.spec_from_file_location('t', support.SCRIPTS_DIR / '..' / "
                                             "'tests' / 'test_openalex_venue_year_tls.py')",
            "a network module reloaded": "import socket\nimportlib.reload(socket)",
            "a reload of an unresolved name": "module = pick()\nimportlib.reload(module)",
            "a plain value called": "tr.HttpsTransport.is_real_network_transport()",
            "a method read from the class": "request = tr.HttpsTransport.request",
            "a constant called": "tr.ssl.CERT_NONE()",
        }
        for name, text in cases.items():
            with self.subTest(form=name):
                ast.parse(header + text)
                self.assertTrue(socket_uses(header + text))

    def test_record_327_finding_2_patches_in_the_exempt_module_are_caught(self):
        """Finding 2: the exempt module may patch only by a constant target or attribute, never through patch.multiple or
        patch.dict, so a patch cannot rebind LOOPBACK or the seam under a name the string rule does not see."""
        source = self.tls_source()
        in_reset = {
            "patch.multiple": "mock.patch.multiple(sys.modules[__name__], LOOPBACK='api.openalex.org').start()",
            "patch.object with a computed attribute": "mock.patch.object(sys.modules[__name__], ''.join(('LOOP', 'BACK')), "
                                                      "'api.openalex.org').start()",
            "patch.object with the attribute keyword computed": "mock.patch.object(sys.modules[__name__], "
                                                                "attribute=str.upper('loopback'), new='x').start()",
            "patch with a computed target": "mock.patch(__name__ + '.LOOP' + 'BACK', 'api.openalex.org').start()",
            "patch with a target variable": "mock.patch(target, 'api.openalex.org').start()",
            "patch.dict of the module dictionary": "mock.patch.dict(sys.modules[__name__].__dict__, {'LOOPBACK': 'x'}).start()",
        }
        for name, text in in_reset.items():
            with self.subTest(form=name):
                mutated = source.replace(self.TLS_RESET, f"{self.TLS_RESET}    {text}\n")
                self.assertNotEqual(source, mutated)
                ast.parse(mutated)
                self.assertTrue(loopback_address_problems(mutated))
        allowed = source.replace(self.TLS_RESET, f"{self.TLS_RESET}    mock.patch.object(sys.modules[__name__], "
                                                 "'on_documented_build', return_value=True)\n")
        self.assertEqual([], loopback_address_problems(allowed))

    def test_record_330_false_positives_are_allowed(self):
        """The forms record 330 reported as false positives pass, and nothing they resemble is let through (see the
        previous two tests: a called constant, a method read, a reloaded network module and a kept signature still fail)."""
        header = "import openalex_venue_year_transport as tr\nimport capture_openalex_venue_year as cap\n"
        cases = (
            "with mock.patch.object(tr.HttpsTransport, 'request', fake):\n    pass",
            "mock.patch.object(cap, 'HttpsTransport', fake)",
            "inspect.signature(f).bind(1, 2)",
            "signature = inspect.signature(f)\nsignature.bind_partial(1)",
            "inspect.signature(tr.HttpsTransport).bind(clock=None)",
            "self.assertIs(tr.http.client.HTTPSConnection, inspect.signature(tr.HttpsTransport).parameters['connection_class']"
            ".default)",
            "response = mock.Mock(spec=tr.http.client.HTTPResponse)",
            "response = mock.MagicMock(spec_set=tr.http.client.HTTPResponse)",
            "fake = mock.create_autospec(tr.http.client.HTTPResponse)",
            "context.verify_mode = tr.ssl.CERT_NONE",
            "reason = tr.http.client.responses[404]",
            "self.assertTrue(tr.HttpsTransport.is_real_network_transport)",
            "inspect.getdoc(tr.HttpsTransport)",
            "getattr(x, 'host', None)",
            "importlib.reload(cap)",
        )
        for text in cases:
            with self.subTest(source=text):
                self.assertEqual([], socket_uses(header + text))

    EXPECTED_FAIL_HARD_PROBES = {
        "test_api_pilot.py": ("imports a network module dynamically: importlib.import_module('http.client')",
                              "imports a network module dynamically: importlib.import_module('socket')",
                              "uses a connection class outside the exempt module: client.HTTPSConnection"),
        "test_closure_regressions.py": ("looks up a network or venue-year module in sys.modules: sys.modules['socket']",
                                        "looks up a network or venue-year module in sys.modules: sys.modules['ssl']"),
        "test_orcid_csv.py": (
            "calls a network object reached through another module: transport_module.http.client.HTTPSConnection("
            "'pub.orcid.org', 443, timeout=1)",
            "reaches a network call through another module: transport_module.http.client.HTTPSConnection('pub.orcid.org', "
            "443, timeout=1).connect()"),
    }

    def test_fail_hard_probes_are_the_listed_ones_and_only_where_listed(self):
        """The deliberate network attempts that prove a module's fail-hard mocks bite are tolerated only in the modules that
        held them before this rule, only as those exact findings, and never in a venue-year module."""
        tolerated = {}
        for path in sorted(support.TESTS_DIR.glob("*.py")):
            probes = tolerated_fail_hard_probes(path.read_text(encoding="utf-8"))
            if probes:
                tolerated[path.name] = tuple(probes)
        self.assertEqual(self.EXPECTED_FAIL_HARD_PROBES, tolerated)
        self.assertEqual(FAIL_HARD_PROBES, {probe for probes in tolerated.values() for probe in probes})
        self.assertFalse({name for name in tolerated if "venue_year" in name})
        for name in tolerated:
            self.assertTrue(installs_fail_hard_mocks((support.TESTS_DIR / name).read_text(encoding="utf-8")))
        # The same probe in a module without fail-hard mocks, or with only some of them, is reported.
        probe = "import importlib\nsocket = importlib.import_module('socket')\n"
        self.assertTrue(socket_uses(probe))
        partial = "from unittest import mock\nmock.patch('socket.create_connection')\n"
        self.assertTrue(socket_uses(partial + probe))
        full = "from unittest import mock\nTARGETS = (" + ", ".join(repr(target) for target in FAIL_HARD_TARGETS) + ")\n" \
               "mock.patch(TARGETS[0])\n"
        self.assertEqual([], socket_uses(full + probe))
        self.assertTrue(socket_uses(full + "import importlib\nimportlib.import_module('ssl')\n"))  # not a listed probe

    def test_the_venue_year_seam_rules_cover_every_test_module(self):
        """Every venue-year HttpsTransport construction in the test modules passes connection_class, the exempt module's
        passes its loopback seam, and no test module calls the venue-year build_real_transport()."""
        constructions = 0
        for path in sorted(support.TESTS_DIR.glob("*.py")):
            module = _Module(path.read_text(encoding="utf-8"))
            for node in ast.walk(module.tree):
                if isinstance(node, ast.Call) and _leaf_name(node.func) == TRANSPORT_CLASS \
                        and module.module_of(node.func.value) == "openalex_venue_year_transport":
                    constructions += 1
                    with self.subTest(path=path.name, line=node.lineno):
                        self.assertEqual([SEAM_KEYWORD], [keyword.arg for keyword in node.keywords if keyword.arg == SEAM_KEYWORD])
                if isinstance(node, ast.Call) and _leaf_name(node.func) == TRANSPORT_BUILDER:
                    with self.subTest(path=path.name, line=node.lineno):
                        self.assertIn(module.module_of(node.func.value), OTHER_CAPTURE_MODULES)
        self.assertGreaterEqual(constructions, 8)  # the venue-year and TLS test modules construct it

    def test_the_scripts_directory_holds_only_python(self):
        extras = [path.name for path in support.SCRIPTS_DIR.iterdir() if path.suffix != ".py" and path.name != ".gitkeep"]
        self.assertEqual([], extras)

    def test_the_inspector_catches_forbidden_forms(self):
        cases = (
            "import urllib.request",
            "import socket as s",
            "from http import client",
            "from urllib.request import urlopen",
            "import requests",
            "import subprocess",
            "import importlib",
            "__import__('socket')",
            "import os\nos.system('x')",
            "import os\nos.execvp('x', [])",
            "import _socket",
            "eval('1')",
            "exec('1')",
            "x = 'curl https://example.invalid'",
        )
        modules = NETWORK_MODULES | SCRIPT_ONLY_BANNED_MODULES
        for source in cases:
            with self.subTest(source=source):
                self.assertTrue(forbidden_uses(source, modules))

    def test_the_inspector_allows_ordinary_imports(self):
        self.assertEqual([], forbidden_uses("import json\nfrom pathlib import Path\n", NETWORK_MODULES))


class PlannerRefusal(unittest.TestCase):
    def test_each_execution_flag_is_refused_with_a_clear_message(self):
        for flag in REFUSAL_FLAGS:
            with self.subTest(flag=flag):
                result = run(PLANNER, flag)
                self.assertEqual(4, result.returncode)
                self.assertIn("REFUSED", result.stderr)
                self.assertIn("NOT IMPLEMENTED", result.stderr)
                self.assertNotIn("SOURCE dblp", result.stdout)

    def test_refusal_in_process_returns_the_refused_code_before_any_read(self):
        for flag in REFUSAL_FLAGS:
            with self.subTest(flag=flag):
                with mock.patch.object(Path, "read_text", side_effect=AssertionError("read")) as read:
                    with contextlib.redirect_stderr(io.StringIO()):
                        self.assertEqual(planner.EXIT_REFUSED, planner.main([flag]))
                read.assert_not_called()

    def test_refusal_applies_with_a_named_source_and_mode(self):
        result = run(PLANNER, "--execute", "--source", "dblp", "--mode", "bulk_extract")
        self.assertEqual(4, result.returncode)

    def test_refusal_applies_alongside_dry_run(self):
        self.assertEqual(4, run(PLANNER, "--dry-run", "--download").returncode)

    def test_refusal_happens_before_the_manifest_is_read(self):
        self.assertEqual(4, run(PLANNER, "--execute", "--manifest", "/nonexistent/manifest.yaml").returncode)

    def test_an_abbreviated_flag_is_not_a_way_in(self):
        result = run(PLANNER, "--exec")
        self.assertEqual(2, result.returncode)
        self.assertNotIn("SOURCE dblp", result.stdout)

    def test_no_script_can_write_a_file(self):
        for path in script_paths():
            with self.subTest(path=path.name):
                tree = ast.parse(path.read_text(encoding="utf-8"))
                for node in ast.walk(tree):
                    if isinstance(node, ast.Attribute):
                        self.assertNotIn(node.attr, ("write_text", "write_bytes", "mkdir", "unlink", "open"))
                    if isinstance(node, ast.Name):
                        self.assertNotEqual("open", node.id)


class PlannerDryRun(unittest.TestCase):
    def test_all_sources_show_source_destination_mode_limits_and_prerequisites(self):
        result = run(PLANNER)
        self.assertEqual(0, result.returncode, result.stderr)
        output = result.stdout
        self.assertIn("DRY RUN", output)
        self.assertIn("network_requests=8 payload_bytes=1107094320", output)
        for source in support.SOURCES:
            state = "BLOCKED"  # after the Phase 3E closure the DBLP route is BLOCKED too
            self.assertIn(f"=== {source}: acquisition readiness {state} ===", output)
            self.assertIn(f"SOURCE {source} / MODE bulk_extract", output)
            self.assertIn(f"SOURCE {source} / MODE live_api", output)
        for text in (
            "proposed source:",
            "proposed destination: LOCAL_CACHE datasets/cache/dblp/2026-10-03/",
            "future cloud destination, not selected: s3://${RAW_BUCKET}/dblp/snapshot=2026-10-03/",
            "acquisition mode: BULK_EXTRACT",
            "acquisition mode: LIVE_API",
            "recorded limits [",
            "at most 4 HEAD and 4 GET",
            "SP-RAW-BUCKET",
            "DEC-3-ORCID-SAMPLE-ROUTE",
            "execution: NOT IMPLEMENTED",
        ):
            self.assertIn(text, output)

    def test_one_source_and_mode_can_be_selected(self):
        result = run(PLANNER, "--source", "orcid", "--mode", "live_api", "--dry-run")
        self.assertEqual(0, result.returncode)
        self.assertIn("SOURCE orcid / MODE live_api", result.stdout)
        self.assertNotIn("SOURCE orcid / MODE bulk_extract", result.stdout)
        self.assertNotIn("SOURCE dblp", result.stdout)

    def test_an_api_plan_has_no_release_and_no_invented_endpoint(self):
        output = run(PLANNER, "--source", "crossref", "--mode", "live_api").stdout
        self.assertIn("capture identity: captureBatchId, no release identifier", output)
        self.assertIn("(no location recorded) [UNVERIFIED]", output)
        self.assertNotIn("release identity:", output)

    def test_dblp_api_is_shown_as_not_planned(self):
        output = run(PLANNER, "--source", "dblp", "--mode", "live_api").stdout
        self.assertIn("route status: NOT_PLANNED", output)

    def test_planning_is_idempotent(self):
        self.assertEqual(run(PLANNER).stdout, run(PLANNER).stdout)

    def test_unknown_source_and_mode_are_usage_errors(self):
        self.assertEqual(2, run(PLANNER, "--source", "arxiv").returncode)
        self.assertEqual(2, run(PLANNER, "--mode", "torrent").returncode)

    def test_an_invalid_manifest_gives_no_plan(self):
        bad = support.manifest_text() + "\nmanifest_scope: AGAIN\n"
        stdout, stderr = io.StringIO(), io.StringIO()
        with mock.patch.object(Path, "read_text", return_value=bad):
            with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
                code = planner.main([])
        self.assertEqual(1, code)
        self.assertEqual("", stdout.getvalue())
        self.assertIn("DUPLICATE_KEY", stderr.getvalue())

    def test_no_socket_is_opened_during_a_plan_or_a_validation(self):
        with mock.patch.object(socket.socket, "connect", side_effect=AssertionError("network")) as connect:
            with mock.patch.object(socket, "create_connection", side_effect=AssertionError("network")) as create:
                with contextlib.redirect_stdout(io.StringIO()):
                    self.assertEqual(0, planner.main([]))
                    self.assertEqual(3, vm.main([]))
        connect.assert_not_called()
        create.assert_not_called()


class ValidatorExitCodes(unittest.TestCase):
    def test_real_manifest_exits_three_and_reports_both_outcomes(self):
        result = run(VALIDATOR)
        self.assertEqual(3, result.returncode, result.stderr)
        self.assertIn("STRUCTURAL VALIDITY: PASS", result.stdout)
        self.assertIn("ACQUISITION READINESS", result.stdout)
        self.assertIn("STAGE RECORD: stage.acquisition_execution=IMPLEMENTED authorized network_requests=8 payload_bytes=1107094320", result.stdout)
        self.assertNotIn("ACQUISITION EXECUTION: NOT IMPLEMENTED", result.stdout)
        self.assertIn("READY is not authorization", result.stdout)
        self.assertIn("  dblp: BLOCKED", result.stdout)  # Phase 3E closure: order consumed, current-order prerequisite OPEN
        self.assertNotIn("  dblp: READY", result.stdout)
        for source in ("openalex", "crossref", "orcid"):
            self.assertIn(f"  {source}: BLOCKED", result.stdout)

    def test_a_missing_manifest_is_a_usage_error(self):
        self.assertEqual(2, run(VALIDATOR, "/nonexistent/manifest.yaml").returncode)

    def test_a_structural_failure_exits_one(self):
        bad = support.manifest_text() + "\nmanifest_scope: AGAIN\n"
        with mock.patch.object(Path, "read_text", return_value=bad):
            with contextlib.redirect_stdout(io.StringIO()) as output:
                code = vm.main([])
        self.assertEqual(1, code)
        self.assertIn("STRUCTURAL VALIDITY: FAIL", output.getvalue())

    def test_exit_zero_is_reached_only_through_four_ready_sources(self):
        result = support.validate_stubbed(support.stub_every_readiness_input(support.manifest()))
        self.assertEqual(0, result.exit_code)
        del result.readiness["orcid"]
        self.assertEqual(1, result.exit_code)

    def test_a_result_with_nothing_evaluated_never_exits_zero(self):
        self.assertEqual(1, vm.ValidationResult([], {}).exit_code)

    def test_failed_structure_never_prints_the_assignment_field_count(self):
        stream = io.StringIO()
        vm.report(vm.validate_text("datasets: x\n", support.samples()), stream)
        self.assertNotIn("17 of 17", stream.getvalue())


if __name__ == "__main__":
    unittest.main()
