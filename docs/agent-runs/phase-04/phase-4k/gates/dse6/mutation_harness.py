"""4K-CAP-DSE-6 mutation check (ignored log path; not a tracked artifact). Removes ONLY the decision 3(i) gate call from the
capture's evaluate_gates, in memory and in an ignored mutant copy used by the runpy tests, then runs the anchor test modules.
The tracked capture script is never modified. Offline: the tests' own fail-hard network guards apply.

Usage: python3 -I -B mutation_harness.py <repo_root> <mutant_dir> [remove-call|drop-reasons]
  remove-call   (default) deletes the gate call and its reasons line;
  drop-reasons  keeps the call (the plan summary is still computed) but never adds its refusal reasons.
"""
import shutil
import sys
import types
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
repo = Path(sys.argv[1]).resolve()
mutant_dir = Path(sys.argv[2]).resolve()
scripts = repo / "datasets/scripts"
tests = repo / "datasets/tests"
sys.path[:0] = [str(tests), str(scripts)]

# The real dependencies first, so the mutant copy's sys.path insertion cannot shadow them.
import validate_manifest  # noqa: E402,F401
import capture_orcid_works_pilot  # noqa: E402,F401
import select_orcid_anchor_cohort  # noqa: E402,F401

GATE = '    problems, gates["validator"] = validator_verdict(repo_root)\n    reasons += problems\n'
source = (scripts / "capture_orcid_anchor_batch.py").read_text(encoding="utf-8")
assert source.count(GATE) == 1, "the gate call is not found exactly once"
variant = sys.argv[3] if len(sys.argv) > 3 else "remove-call"
replacement = {"remove-call": "", "drop-reasons": '    problems, gates["validator"] = validator_verdict(repo_root)\n'}[variant]
mutated = source.replace(GATE, replacement)
print("VARIANT:", variant)
mutant_dir.mkdir(parents=True, exist_ok=True)
mutant = mutant_dir / "capture_orcid_anchor_batch.py"
mutant.write_text(mutated, encoding="utf-8")
for name in ("orcid_works_transport.py", "orcid_works_body.py", "capture_orcid_works_pilot.py", "select_orcid_anchor_cohort.py",
             "select_orcid_works_cohort.py"):
    shutil.copyfile(scripts / name, mutant_dir / name)  # only hashed by the mutant's runpy path, never imported

module = types.ModuleType("capture_orcid_anchor_batch")
module.__file__ = str(mutant)
sys.modules["capture_orcid_anchor_batch"] = module
exec(compile(mutated, str(mutant), "exec"), module.__dict__)
print("MUTANT: gate call removed; validator_verdict still defined:", hasattr(module, "validator_verdict"))

import test_orcid_anchor_capture_verdict as verdict_tests  # noqa: E402

verdict_tests.SCRIPT = mutant  # the runpy tests of the new module run the mutant file
loader = unittest.defaultTestLoader
suite = unittest.TestSuite(loader.loadTestsFromName(name) for name in (
    "test_orcid_anchor_capture_verdict", "test_orcid_anchor_validator", "test_orcid_anchor_batch"))
result = unittest.TextTestRunner(verbosity=2, stream=sys.stdout).run(suite)
red = sorted({test.id() for test, _ in result.failures + result.errors})
print(f"MUTATION SUMMARY: ran {result.testsRun}; red {len(red)} (failures {len(result.failures)}, errors {len(result.errors)})")
for test_id in red:
    print("RED", test_id)
