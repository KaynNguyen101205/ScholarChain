"""4K-ISSUE-DSE-7 Part A mutation harness (not a test module; never committed). In memory only: neutralizes the preserved
checks of the capture and runs the Part A tests, which must then fail. Workspace-only; the stub transport; the network guard."""
import sys
import unittest
from unittest import mock

ROOT = "/home/namkhanh/ScholarChain"
sys.path[:0] = [f"{ROOT}/datasets/tests", f"{ROOT}/datasets/scripts"]
import capture_orcid_anchor_batch as cap  # noqa: E402
import test_orcid_anchor_preserved_checks as partA  # noqa: E402

real_manifest_problems = cap.manifest_problems
PRESERVED = (partA.EXECUTED_REASON, partA.STALE_PIN_REASON)


def weakened_manifest_problems(repo_root, order_sha256):
    return [p for p in real_manifest_problems(repo_root, order_sha256) if p not in PRESERVED]


mutation = sys.argv[1]
patches = {
    "no-cache-gate": [mock.patch.object(cap, "cache_gate_problems", return_value=[])],
    "no-manifest-preserved": [mock.patch.object(cap, "manifest_problems", side_effect=weakened_manifest_problems)],
    # Reaches the runpy namespace too: the cache gate's existence test reports the WORKSPACE batch directory as absent.
    "no-cache-gate-lexists": [mock.patch("os.path.lexists", side_effect=lambda path, _real=__import__("os").path.lexists:
                                         False if str(path).rstrip("/").endswith(cap.BATCH_ID) else _real(path))],
}[mutation]
for p in patches:
    p.start()
suite = unittest.defaultTestLoader.loadTestsFromModule(partA)
result = unittest.TextTestRunner(verbosity=2, stream=sys.stdout).run(suite)
print(f"MUTATION {mutation}: ran {result.testsRun}, failures {len(result.failures)}, errors {len(result.errors)}")
