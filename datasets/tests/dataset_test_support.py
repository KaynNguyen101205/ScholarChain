"""Shared helpers for the dataset tests. Negative cases are built in memory."""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import hashlib
import sys
from pathlib import Path

sys.dont_write_bytecode = True

REPO_ROOT = Path(__file__).resolve().parents[2]
SCRIPTS_DIR = REPO_ROOT / "datasets" / "scripts"
TESTS_DIR = REPO_ROOT / "datasets" / "tests"
MANIFEST_PATH = REPO_ROOT / "datasets" / "dataset-manifest.yaml"
SIDECAR_PATH = "datasets/samples/fixtures/fixtures.meta.yaml"
REAL_SUBSET_DIR = "datasets/samples/dblp-real/"
API_SAMPLES_DIR = "datasets/samples/api-pilot/"
ORCID_SAMPLES_DIR = "datasets/samples/orcid-csv/"
RAW_SAMPLES_DIR = "datasets/samples/dblp-raw/"
CROSSREF_COHORT_SAMPLES_DIR = "datasets/samples/crossref-doi-cohort/"
ORCID_ANCHOR_SAMPLES_DIR = "datasets/samples/orcid-anchor/"
SOURCES = ("dblp", "openalex", "crossref", "orcid")

if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import yaml  # noqa: E402

import validate_manifest as vm  # noqa: E402

_MANIFEST_TEXT = MANIFEST_PATH.read_text(encoding="utf-8")
_MANIFEST = vm.load_yaml_strict(_MANIFEST_TEXT)
_SAMPLES = vm.load_sample_tree(REPO_ROOT)

INHERITED_EVIDENCE = {
    "path": "docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md",
    "section": "test",
    "observed_at": "2026-11-01",
    "verification": vm.INHERITED,
}
# Test-only stand-ins. Neither file exists, so only stub_path_exists accepts them.
STUB_AUTHORIZATION_PATH = "docs/agent-runs/test-stub/stub-authorization.txt"
STUB_RETRIEVAL_SCRIPT = "datasets/scripts/stub_bounded_fetch.py"
GATE_EVIDENCE = {
    "path": STUB_AUTHORIZATION_PATH,
    "section": "test",
    "observed_at": "2026-11-01",
    "verification": "RECORDED_GATE_EVIDENCE",
}


def manifest_text() -> str:
    return _MANIFEST_TEXT


def real_manifest() -> dict:
    """A deep copy of the tracked manifest exactly as recorded now, after the Phase 3E closure."""
    return copy.deepcopy(_MANIFEST)


def pre_closure_manifest() -> dict:
    """The tracked manifest with the Phase 3E closure reversed in memory.

    This is the state before the closure: the DBLP route computes READY, no artifact is recorded, and
    the observed size, local SHA-256 and retrieval date are pending. It is the base for the historical
    validation and readiness tests, which probe validator logic on that state. It is a test fixture
    only. It is never written, and it records no authorization.
    """
    doc = copy.deepcopy(_MANIFEST)
    for item in doc["shared_prerequisites"]:
        if item["id"] == "SP-ACQUISITION-WORK-ORDER":
            item["status"] = "SATISFIED"
            item.pop("next_step", None)
    dblp = doc["datasets"]["dblp"]
    dblp["locally_acquired_artifacts"] = []
    dblp["known_limitations"] = [item for item in dblp["known_limitations"] if "artifact_id" not in item]
    dblp["observed_downloaded_size"] = {"status": "PENDING_ACQUISITION", "next_step": "pre-closure fixture"}
    dblp["integrity"]["local_sha256"] = {"status": "PENDING_ACQUISITION", "next_step": "pre-closure fixture"}
    dblp["planned_acquisition_routes"]["bulk_extract"]["retrieval_date"] = {
        "status": "PENDING_ACQUISITION",
        "next_step": "pre-closure fixture",
    }
    dblp["acquisition_readiness"]["declared"] = "READY"
    # The derived prefix sample was exported from the acquired gzip. A state with no acquired gzip cannot hold it.
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.PREFIX_SAMPLE_KIND]
    # Phase 3H: the API pilot batch takes its DOI allowlist from that derived sample, so a state without the sample holds no batch.
    doc.pop(vm.API_BATCH_KEY, None)
    # Phase 3I: the ORCID CSV lookup takes its input iD from the same derived sample, so a state without the sample holds no lookup.
    doc.pop(vm.ORCID_LOOKUP_KEY, None)
    # Phase 3H stage B: the minimized API samples are cut from that batch, so a state without the batch holds no such sample.
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.API_SAMPLE_KIND]
    # Phase 3I post-lookup: the ORCID CSV sample is cut from the lookup, so a state without the lookup holds no such sample.
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.ORCID_SAMPLE_KIND]
    # Phase 4F: a verbatim raw DBLP subset is derived from the acquired gzip, so a state without it holds no such sample.
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.RAW_SAMPLE_KIND]
    # Phase 4G: a Crossref DOI-cohort sample is cut from a crossref-doi-cohort batch (dropped with api_capture_batches above).
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.CR_SAMPLE_KIND]
    # 4K-POST-DSE-8: the ORCID anchor projection fixture is cut from the executed orcid-works-anchor batch (dropped with
    # api_capture_batches above), so a state without the batch holds no such sample.
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.OP_SAMPLE_KIND]
    return doc


def manifest() -> dict:
    """Base for the historical what-if tests: the pre-closure state. Use real_manifest() for the current one."""
    return pre_closure_manifest()


def samples() -> dict[str, bytes]:
    return dict(_SAMPLES)


def validate(doc: dict, sample_map: dict[str, bytes] | None = None) -> vm.ValidationResult:
    return vm.validate_document(doc, samples() if sample_map is None else sample_map)


def stub_path_exists(path: str) -> bool:
    return path in (STUB_AUTHORIZATION_PATH, STUB_RETRIEVAL_SCRIPT) or vm.default_path_exists(path)


def validate_stubbed(doc: dict, sample_map: dict[str, bytes] | None = None) -> vm.ValidationResult:
    """Validate while treating the two test-only stub paths as existing files."""
    return vm.validate_document(doc, samples() if sample_map is None else sample_map, stub_path_exists)


def route(doc: dict, source: str, mode: str) -> dict:
    return doc["datasets"][source]["planned_acquisition_routes"][mode]


def resync_sidecar(sample_map: dict[str, bytes], path: str) -> dict[str, bytes]:
    """Update a fixture's sidecar hash and size, so only the rule under test can fire."""
    content = sample_map[path]

    def mutate(sidecar: dict) -> None:
        for fixture in sidecar["fixtures"]:
            if fixture["path"] == path:
                fixture["sha256"] = hashlib.sha256(content).hexdigest()
                fixture["byte_size"] = len(content)

    return with_sidecar(sample_map, mutate)


def with_sidecar(sample_map: dict[str, bytes], mutate) -> dict[str, bytes]:
    """Apply a mutation to a copy of the sidecar and return the new sample map."""
    sidecar = yaml.safe_load(sample_map[SIDECAR_PATH].decode("utf-8"))
    mutate(sidecar)
    updated = dict(sample_map)
    updated[SIDECAR_PATH] = yaml.safe_dump(sidecar).encode("utf-8")
    return updated


READER = {"kind": "agent_tool", "identity": "stub reader", "read_by_claude": False, "read_by_human": False}
DOCUMENTED_STUB_EVIDENCE = dict(
    GATE_EVIDENCE, verification="RECORDED_DOCUMENTATION_READ", evidence_kind="SUPPLIED_SUMMARY", reader=dict(READER)
)


def _clear_prerequisites(items: list) -> None:
    for item in items:
        item["status"] = "SATISFIED"
        item["evidence"] = dict(GATE_EVIDENCE)
        if "scope" in item:
            # Test-only stand-in: the stub path to READY covers every source, route, and destination.
            item["scope"] = {"sources": list(SOURCES), "routes": list(vm.MODES), "destination_kinds": list(vm.DESTINATION_KINDS)}


def stub_every_readiness_input(doc: dict) -> dict:
    """Overwrite every readiness input in a test-only copy with stand-in values.

    This takes the documented path to READY: open facts become OBSERVED_DOCUMENTED
    with a non-3A citation, and acquisition-time facts stay RESOLVED_AT_ACQUISITION.
    It proves the READY branch is reachable by that path, and nothing else. The
    stand-ins are invented, cite files that do not exist, and pass only through
    validate_stubbed, so no real source is shown to meet these conditions.
    """
    doc["stage"]["acquisition_execution"] = "IMPLEMENTED"
    doc["stage"]["authorized_limits"] = {"network_requests": 1, "payload_bytes": 1}
    _clear_prerequisites(doc["shared_prerequisites"])
    for identifier, decision in doc["human_decisions"].items():
        if identifier != vm.SCOPE_DECISION:
            decision["status"] = "DECIDED"
            decision["evidence"] = dict(GATE_EVIDENCE)
    for entry in doc["datasets"].values():
        entry["acquisition_readiness"]["declared"] = "READY"
        for question in entry["license_or_reuse_terms"]["unresolved_questions"]:
            question["status"] = "DECIDED"
            question["evidence"] = dict(GATE_EVIDENCE)
        _stub_fact(entry["schema_version"])
        for name in ("selected_subset_rule", "incremental_update_strategy"):
            entry[name]["status"] = "DECIDED"
            entry[name]["evidence"] = dict(GATE_EVIDENCE)
        for item in entry["planned_acquisition_routes"].values():
            if item["status"] == "NOT_PLANNED":
                continue
            item["status"] = "APPROVED"
            item["evidence"] = dict(GATE_EVIDENCE)
            item["retrieval"] = {"status": "IMPLEMENTED", "script": STUB_RETRIEVAL_SCRIPT}
            _clear_prerequisites(item["prerequisites"])
            if "acquisition_destination" in item:
                item["acquisition_destination"]["status"] = "DECIDED"
                item["acquisition_destination"]["evidence"] = dict(GATE_EVIDENCE)
            for name in ("selected_subset_rule", "proposed_limits"):
                item[name]["status"] = "DECIDED"
                item[name]["evidence"] = dict(GATE_EVIDENCE)
            _stub_fact(item["expected_transfer_size"])
            for evidence_item in item["required_acquisition_evidence"] + item["distribution_routes"]:
                _stub_fact(evidence_item)
    return doc


def _stub_fact(node: dict) -> None:
    if node["status"] not in ("OBSERVED_INHERITED", "RESOLVED_AT_ACQUISITION"):
        node["status"] = "OBSERVED_DOCUMENTED"
        node["value"] = "stub value"
        node["evidence"] = copy.deepcopy(DOCUMENTED_STUB_EVIDENCE)


def _without_underived_real_subset(real_validate_document):
    """Wrap the validator so a document with no derived real-subset entry sees none of that subset's files.

    The pre-closure fixture has no acquired gzip, so it cannot hold the derived sample made from it, and the
    sample's files would otherwise surface as unregistered. Documents that do register the subset see every file.
    The wrapper is test-only. It never changes the validator's own rules or its default tree.

    Phase 3H stage B adds one more hiding rule, for the same reason. A document that registers no real sample of kind
    vm.API_SAMPLE_KIND sees none of the files under datasets/samples/api-pilot/, because the pre-closure fixture has no
    executed API batch for them to belong to. Nothing else is hidden: fixtures, dblp-real (by the rule above) and every
    other path stay visible, and a document that registers an API sample sees every api-pilot file. Tests of the API
    samples' own rejection rules use a document that registers them, or the production validator copy that has no wrapper.

    Phase 3I post-lookup registration adds exactly one more hiding rule, only for the pre-closure fixture. A document that
    registers no real sample of kind vm.ORCID_SAMPLE_KIND sees none of the files under datasets/samples/orcid-csv/, because
    the pre-closure fixture has no executed ORCID lookup (it is dropped with the DBLP subset it takes its iD from) for them to
    belong to. Nothing else is hidden. A document that registers the ORCID sample (real_manifest and its copies) sees every
    orcid-csv file, and the production validator copy without this wrapper reports an unregistered orcid-csv file
    (test_orcid_sample.py checks that path).

    Phase 4F adds one more hiding rule of the same form. A document that registers no real sample of kind
    vm.RAW_SAMPLE_KIND sees none of the files under datasets/samples/dblp-raw/ (the verbatim raw subset and its
    declarations file are derived from the acquired gzip, which the pre-closure fixture does not hold). Nothing else is
    hidden, and a document that registers the raw subset sees every dblp-raw file.

    Phase 4G adds one more hiding rule of the same form. A document that registers no real sample of kind vm.CR_SAMPLE_KIND sees
    none of the files under datasets/samples/crossref-doi-cohort/ (none exist before the 4G-A capture is finalized). Nothing else is
    hidden, and a document that registers such a sample sees every file there.

    4K-POST-DSE-8 adds one more hiding rule of the same form. A document that registers no real sample of kind vm.OP_SAMPLE_KIND
    sees none of the files under datasets/samples/orcid-anchor/ (the projection fixture exists only after the executed
    orcid-works-anchor batch). Nothing else is hidden, and a document that registers such a sample sees every file there.
    """

    def wrapper(doc, samples=None, path_exists=None):
        if samples is None:
            samples = vm.load_sample_tree()
        items = doc.get("real_samples") if isinstance(doc, dict) else None
        kinds = [item.get("sample_kind") for item in items if isinstance(item, dict)] if isinstance(items, list) else []
        if vm.PREFIX_SAMPLE_KIND not in kinds:
            samples = {key: value for key, value in samples.items() if not key.startswith(REAL_SUBSET_DIR)}
        if vm.API_SAMPLE_KIND not in kinds:
            samples = {key: value for key, value in samples.items() if not key.startswith(API_SAMPLES_DIR)}
        if vm.ORCID_SAMPLE_KIND not in kinds:
            samples = {key: value for key, value in samples.items() if not key.startswith(ORCID_SAMPLES_DIR)}
        if vm.RAW_SAMPLE_KIND not in kinds:
            samples = {key: value for key, value in samples.items() if not key.startswith(RAW_SAMPLES_DIR)}
        if vm.CR_SAMPLE_KIND not in kinds:
            samples = {key: value for key, value in samples.items() if not key.startswith(CROSSREF_COHORT_SAMPLES_DIR)}
        if vm.OP_SAMPLE_KIND not in kinds:
            samples = {key: value for key, value in samples.items() if not key.startswith(ORCID_ANCHOR_SAMPLES_DIR)}
        return real_validate_document(doc, samples, path_exists)

    return wrapper


if not getattr(vm.validate_document, "_dataset_test_wrapped", False):
    vm.validate_document = _without_underived_real_subset(vm.validate_document)
    vm.validate_document._dataset_test_wrapped = True
