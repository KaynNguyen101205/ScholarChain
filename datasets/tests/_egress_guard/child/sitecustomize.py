"""Installs the datasets tests' egress guard in a Python child process of a guarded run (work orders 5A-DSE-A2-R3, R4).

The guard puts this directory first on PYTHONPATH, so a Python child imports this module at start-up, before its own code
runs, and the guard refuses a Python child that could run code before it (record 351 finding 2). site.py reports and
ignores an exception raised here; a child that cannot install the guard therefore stops itself instead of running
unguarded. Nothing has loaded a module named _egress_guard this early in a child the guard allowed, so one already loaded
was planted (for example by a .pth line) and also stops the child.
"""
import importlib.util
import os
import sys

_GUARD = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "__init__.py")

if "_egress_guard" in sys.modules:
    sys.stderr.write("egress guard: a module named _egress_guard was loaded before the guard; stopping\n")
    sys.stderr.flush()
    os._exit(3)
try:
    _spec = importlib.util.spec_from_file_location("_egress_guard", _GUARD,
                                                   submodule_search_locations=[os.path.dirname(_GUARD)])
    _module = importlib.util.module_from_spec(_spec)
    sys.modules["_egress_guard"] = _module
    _spec.loader.exec_module(_module)
except BaseException as error:  # noqa: B902 - any failure must stop the child
    sys.stderr.write(f"egress guard: could not be installed in this child process ({type(error).__name__}); stopping\n")
    sys.stderr.flush()
    os._exit(3)
