"""4K-POST-DSE-8: mutation check (harness only). Each new rule disabled in turn must make its tests fail."""
import sys, unittest, io
sys.path.insert(0, "/home/namkhanh/ScholarChain/datasets/tests")
sys.path.insert(0, "/home/namkhanh/ScholarChain/datasets/scripts")
from unittest import mock
import validate_manifest as vm
import test_orcid_anchor_post_run as t

cases = [
    ("_Checker.check_orcid_projection_content", "ProjectionSampleRules.test_content_breaking_the_retention_rules_is_refused"),
    ("_Checker.check_orcid_anchor_records", "ExecutedRecord.test_records_that_disagree_are_refused"),
    ("_Checker.check_orcid_anchor_accounting", "ExecutedRecord.test_an_accounting_violation_is_refused"),
    ("_Checker.check_orcid_projection_batch_agreement", "ProjectionSampleRules.test_disagreement_with_the_files_or_the_batch_is_refused"),
]
for target, test in cases:
    cls_name, method = test.split(".")
    owner, attr = target.split(".")
    with mock.patch.object(getattr(vm, owner), attr, lambda *a, **k: None):
        suite = unittest.TestSuite([getattr(t, cls_name)(method)])
        result = unittest.TextTestRunner(stream=io.StringIO(), verbosity=0).run(suite)
    print(f"{target} disabled -> {test}: {'FAILS (discriminates)' if not result.wasSuccessful() else 'STILL PASSES'}")
suite = unittest.TestSuite([getattr(t, c.split('.')[0])(c.split('.')[1]) for _, c in cases])
result = unittest.TextTestRunner(stream=io.StringIO(), verbosity=0).run(suite)
print(f"control, rules enabled: {'PASS' if result.wasSuccessful() else 'FAIL'}")
