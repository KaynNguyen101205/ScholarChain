"""Every required section, fed every wrong type. This class of defect must not recur."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import unittest

import dataset_test_support as support
from dataset_test_support import manifest, route, samples, validate, vm

WRONG_VALUES = ("x", 0, 1, True, 1.5, None, [], ["x"], [["x"]], {}, {"x": 1}, {"status": ["x"]}, [{"status": ["x"]}])
QUICK_VALUES = ("x", 0, ["x"], {"x": 1})
ACTIVE_ROUTES = (
    ("dblp", "bulk_extract"),
    ("openalex", "bulk_extract"),
    ("openalex", "live_api"),
    ("crossref", "bulk_extract"),
    ("crossref", "live_api"),
    ("orcid", "bulk_extract"),
    ("orcid", "live_api"),
)
SAMPLE_MAP = samples()


def _set(owner, dotted, value):
    parts = dotted.split(".")
    for part in parts[:-1]:
        owner = owner[part]
    owner[parts[-1]] = value


def _get(owner, dotted):
    for part in dotted.split("."):
        owner = owner[part]
    return owner


def _is_right_type(value, expected):
    return isinstance(value, expected) and not (isinstance(value, bool) and expected is not bool)


class WrongTypes(unittest.TestCase):
    def assert_rejected(self, doc, label):
        result = validate(doc, SAMPLE_MAP)
        self.assertFalse(result.structural_pass, label)
        self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code, label)
        self.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes, label)

    def sweep(self, owner_of, table, values=WRONG_VALUES):
        """Mutate in place and restore, because copying the manifest per case is slow."""
        doc = copy.deepcopy(BASE)
        for dotted, expected in table.items():
            original = _get(owner_of(doc), dotted)
            for value in values:
                if _is_right_type(value, expected) and (value not in ([], {}) or dotted == "real_samples"):
                    continue
                with self.subTest(path=dotted, value=value):
                    _set(owner_of(doc), dotted, value)
                    self.assert_rejected(doc, f"{dotted}={value!r}")
            _set(owner_of(doc), dotted, original)

    def test_top_level_sections(self):
        self.sweep(lambda doc: doc, {**vm.TOP_LEVEL_TYPES, **vm.NESTED_TOP_LEVEL_TYPES})

    def test_dataset_sections_for_each_source(self):
        table = dict(vm.DATASET_TYPES)
        for name in ("locally_acquired_artifacts", "prerequisites"):
            del table[name]  # An empty list is valid for these, so they are swept below.
        for source in support.SOURCES:
            with self.subTest(source=source):
                values = WRONG_VALUES if source == "orcid" else QUICK_VALUES
                self.sweep(lambda doc: doc["datasets"][source], table, values)

    def test_lists_that_may_be_empty_still_reject_other_types(self):
        for name in ("locally_acquired_artifacts", "prerequisites"):
            for value in ("x", 0, True, {"x": 1}, ["x"]):
                with self.subTest(name=name, value=value):
                    doc = copy.deepcopy(BASE)
                    doc["datasets"]["dblp"][name] = value
                    self.assert_rejected(doc, name)

    def test_status_bearing_dataset_fields_reject_every_non_mapping(self):
        table = {dotted: dict for dotted in vm.DATASET_STATUS_FIELDS}
        for source in support.SOURCES:
            self.sweep(lambda doc: doc["datasets"][source], table, QUICK_VALUES + ("2.0", 1107081001, True, None))

    def test_route_fields_for_each_active_route(self):
        table = {name: kind for name, kind in vm.ROUTE_TYPES.items() if name not in ("prerequisites", "decision_refs")}
        for source, mode in ACTIVE_ROUTES:
            with self.subTest(source=source, mode=mode):
                values = WRONG_VALUES if (source, mode) == ("orcid", "live_api") else QUICK_VALUES
                self.sweep(lambda doc: route(doc, source, mode), table, values)

    def test_status_bearing_route_fields_reject_every_non_mapping(self):
        table = {name: dict for name in vm.ROUTE_STATUS_FIELDS}
        for source, mode in ACTIVE_ROUTES:
            self.sweep(lambda doc: route(doc, source, mode), table, QUICK_VALUES + ("2026-11-01", True, None))

    def test_route_lists_that_may_be_empty_reject_other_types(self):
        for name in ("prerequisites", "decision_refs"):
            for value in ("x", 0, True, {"x": 1}):
                with self.subTest(name=name, value=value):
                    doc = copy.deepcopy(BASE)
                    route(doc, "orcid", "live_api")[name] = value
                    self.assert_rejected(doc, name)

    def test_mode_specific_mappings(self):
        for value in ("x", 0, ["x"]):
            with self.subTest(value=value):
                doc = copy.deepcopy(BASE)
                route(doc, "dblp", "bulk_extract")["release_binding"] = value
                self.assert_rejected(doc, "release_binding")
                doc = copy.deepcopy(BASE)
                route(doc, "orcid", "live_api")["capture_identity"] = value
                self.assert_rejected(doc, "capture_identity")

    def test_a_route_or_dataset_replaced_by_a_scalar(self):
        for value in ("x", 0, ["x"]):
            with self.subTest(value=value):
                doc = copy.deepcopy(BASE)
                doc["datasets"]["dblp"]["planned_acquisition_routes"]["bulk_extract"] = value
                self.assert_rejected(doc, "route")
                doc = copy.deepcopy(BASE)
                doc["datasets"]["orcid"] = value
                self.assert_rejected(doc, "dataset")

    def test_list_items_of_the_wrong_type(self):
        paths = (
            ("linkage_fields",),
            ("privacy",),
            ("known_limitations",),
            ("validation_commands",),
            ("license_or_reuse_terms", "bulk_data_terms"),
            ("license_or_reuse_terms", "api_service_terms"),
            ("license_or_reuse_terms", "unresolved_questions"),
        )
        for keys in paths:
            for value in ("x", 0, {"x": 1}, ["x"]):
                with self.subTest(keys=keys, value=value):
                    doc = copy.deepcopy(BASE)
                    owner = doc["datasets"]["openalex"]
                    for key in keys[:-1]:
                        owner = owner[key]
                    owner[keys[-1]] = [value]
                    self.assert_rejected(doc, str(keys))

    def test_unhashable_values_never_raise(self):
        unhashable = ["x"]
        paths = (
            lambda doc: doc["datasets"]["dblp"]["schema_version"].__setitem__("status", unhashable),
            lambda doc: doc["shared_prerequisites"][0].__setitem__("status", unhashable),
            lambda doc: doc["shared_prerequisites"][0].__setitem__("id", unhashable),
            lambda doc: doc["shared_prerequisites"][0].__setitem__("applies_to", [unhashable]),
            lambda doc: doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"].__setitem__("status", unhashable),
            lambda doc: route(doc, "orcid", "live_api").__setitem__("status", unhashable),
            lambda doc: route(doc, "orcid", "live_api").__setitem__("decision_refs", [unhashable]),
            lambda doc: route(doc, "orcid", "live_api")["required_acquisition_evidence"][0].__setitem__("status", unhashable),
            lambda doc: doc["datasets"]["dblp"]["schema_version"]["evidence"].__setitem__("verification", unhashable),
            lambda doc: doc["synthetic_fixtures"][0].__setitem__("id", unhashable),
            lambda doc: doc["synthetic_fixtures"][0].__setitem__("source", unhashable),
            lambda doc: doc["candidate_scope"].__setitem__("sources", [unhashable]),
            lambda doc: doc["real_samples"].append({"source": unhashable, "path": unhashable}),
            lambda doc: doc["datasets"]["dblp"]["observed_downloaded_size"].update(status="OBSERVED_LOCALLY", artifact_id=unhashable),
        )
        for index, mutate in enumerate(paths):
            with self.subTest(index=index):
                doc = copy.deepcopy(BASE)
                mutate(doc)
                self.assert_rejected(doc, str(index))

    def test_wrong_typed_sidecar_entries_never_raise(self):
        def bad_id(sidecar):
            sidecar["fixtures"][0]["id"] = ["x"]

        def scalar_entry(sidecar):
            sidecar["fixtures"][0] = "x"

        def scalar_identifiers(sidecar):
            sidecar["fixtures"][0]["format_only_external_ids"] = "x"

        def scalar_item(sidecar):
            sidecar["fixtures"][0]["format_only_external_ids"][0] = "x"

        for mutate in (bad_id, scalar_entry, scalar_identifiers, scalar_item):
            with self.subTest(mutate=mutate.__name__):
                result = validate(copy.deepcopy(BASE), support.with_sidecar(SAMPLE_MAP, mutate))
                self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)
                self.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes)

    def test_a_non_mapping_manifest_exits_one(self):
        for text in ("x", "[]", "0", "null", ""):
            with self.subTest(text=text):
                result = vm.validate_text(text, SAMPLE_MAP)
                self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)


BASE = manifest()

if __name__ == "__main__":
    unittest.main()
