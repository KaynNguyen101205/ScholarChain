"""Shared fakes, workspaces and SYNTHETIC bodies for the Phase 4K ORCID anchor-batch tests. No socket, no real cache, no network.

SYNTHETIC: every works-summary body built here is invented. The shapes follow ONLY the documented ORCID v3.0 schema and the key
names of the official JSON read sample record-full-3.0.json, as recorded in docs/agent-runs/phase-04/phase-4i/06-documentation-
evidence-2.md section Q5 (works container last-modified-date, group, path; work-group last-modified-date, external-ids,
work-summary; external-id external-id-type, external-id-value, external-id-normalized {value, transient},
external-id-normalized-error, external-id-url {value}, external-id-relationship; work-summary put-code, created-date,
last-modified-date, source, title, external-ids, url, type, publication-date, journal-title, visibility, path, display-index;
source source-orcid / source-client-id, source-name, assertion-origin-orcid / assertion-origin-client-id, assertion-origin-name).
Nothing here uses, reconstructs or infers from the deleted 4I/I6 material, and no retrieved body exists in this repository.

Synthetic iDs are built at run time from the 0000-0000-0000-00xx block (never the sentinel). Synthetic DOIs use the 10.5555
prefix. Real cohort iDs are recomputed in memory from the tracked samples only for the capture workspace, and are never printed.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import hashlib
import io
import json
import shutil
import tempfile
from pathlib import Path
from unittest import mock

import dataset_test_support as support
import yaml
from dataset_test_support import vm

import capture_orcid_anchor_batch as cap
import orcid_works_fixtures as fx
import select_orcid_anchor_cohort as cohort_rules

REAL = support.REPO_ROOT
BATCH = cap.BATCH_ID
SYNTHETIC_ISSUING_ORDER = "docs/agent-runs/test-stub/synthetic-issuing-order.txt"
# 4K-ISSUE-DSE-7: the REAL issuance pins of the tracked tree (human order 11 item 5; the HUMAN_RULING resolution record 12).
ISSUING_ORDER = {"path": "docs/agent-runs/phase-04/phase-4k/11-order-rulings-and-issuance.txt",
                 "sha256": "ebeb56b565f28452b2f1a3be112005d56411034112252407273b6cfe41881dfc"}
RULING_RECORD = {"path": "docs/agent-runs/phase-04/phase-4k/12-human-ruling-d1-d6-and-issuance.md",
                 "sha256": "664eedfac7983d25e4ad031b4721732a4c5252acd5c6046c3c2fd35df73e798f"}

COPIED = (
    "datasets/dataset-manifest.yaml",
    ".gitignore",
    cap.ORDER_PATH,
    cap.AUTHORIZATION["path"],
    cap.PREPARATION["path"],
    cap.DECISION_RECORD["path"],
    "datasets/scripts/capture_orcid_anchor_batch.py",
    "datasets/scripts/capture_orcid_works_pilot.py",
    "datasets/scripts/orcid_works_transport.py",
    "datasets/scripts/orcid_works_body.py",
    "datasets/scripts/select_orcid_anchor_cohort.py",
    "datasets/scripts/select_orcid_works_cohort.py",
) + tuple(pin.path for pin in cohort_rules.base.INPUTS)

_SELECTION = None
_VALIDATOR_INPUTS = None


def validator_inputs() -> tuple[str, ...]:
    """4K-CAP-DSE-6: every tracked file the manifest validator reads for the tracked manifest, besides the samples tree.

    Found once by recording the validator's repository-path helpers (default_path_exists, repo_file_sha256, _repo_yaml and,
    records 877/896, _repo_bytes, which reads a redacted policy and its attestation)
    while it validates the tracked manifest on the real tree. A datasets/cache path is refused BEFORE the helper runs, so this
    never stats or reads the cache. The capture's validator gate then sees, in a workspace, the same inputs as on the real tree."""
    global _VALIDATOR_INPUTS
    if _VALIDATOR_INPUTS is None:
        seen: set = set()

        def record(real):
            def inner(path, *args, **kwargs):
                if isinstance(path, str) and path.startswith("datasets/cache"):
                    raise AssertionError("the validator asked for a datasets/cache path")
                seen.add(path)
                return real(path, *args, **kwargs)
            return inner

        with mock.patch.object(vm, "default_path_exists", record(vm.default_path_exists)), \
                mock.patch.object(vm, "repo_file_sha256", record(vm.repo_file_sha256)), \
                mock.patch.object(vm, "_repo_yaml", record(vm._repo_yaml)), \
                mock.patch.object(vm, "_repo_bytes", record(vm._repo_bytes)):
            result = vm.validate_text(support.manifest_text(), vm.load_sample_tree(REAL))
        if not result.structural_pass:
            raise AssertionError("the tracked manifest does not pass structural validation")
        _VALIDATOR_INPUTS = tuple(sorted(path for path in seen if isinstance(path, str) and vm.is_canonical_repo_path(path)
                                         and not (REAL / path).is_symlink() and (REAL / path).is_file()))
    return _VALIDATOR_INPUTS


def validator_rooted_at(root: Path):
    """4K-CAP-DSE-6: root the in-process validator at a workspace, as the real CLI is rooted at the repository. The capture's
    validator gate refuses when its repo_root and the validator's root differ, so a workspace capture needs this."""
    return mock.patch.object(vm, "REPO_ROOT", Path(root))


def selection() -> cohort_rules.AnchorSelection:
    """The real 4K cohort, recomputed once from the tracked samples. Members stay in memory only."""
    global _SELECTION
    if _SELECTION is None:
        _SELECTION = cohort_rules.select(REAL)
    return _SELECTION


def _sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def dump_yaml(doc) -> str:
    return yaml.safe_dump(doc, sort_keys=False, allow_unicode=True, width=100000)


class Workspace:
    """A temporary repository root holding copies of exactly the tracked files the capture reads. Removed by close().

    issued=False sets the full DRAFT form IN THIS WORKSPACE ONLY (4K-ISSUE-DSE-7: the tracked tree is ISSUED, so the DRAFT form is
    no longer a copy of it): the order DRAFT with no issuance block and its documentation items OPEN with no resolution, the entry
    DRAFT with the DRAFT note, no issuance block and items OPEN, and DEC-3's new_batch DRAFT, with the order re-pinned. issued=True
    moves the order, the manifest entry and DEC-3 to the full ISSUED form with a SYNTHETIC issuing order (also standing in as the
    documentation-items ruling record), IN THIS WORKSPACE ONLY, so the validator reports STRUCTURAL PASS and NO_VALIDATOR_BLOCKER
    and the remaining gates can be tested one at a time.

    4K-CAP-DSE-6: the workspace also holds copies of every file the manifest validator reads (validator_inputs()) and the samples
    tree, so the capture's in-process validator gate judges this workspace exactly as it judges the real tree.

    4K-POST-DSE-8: the tracked tree is EXECUTED and CONSUMED, with the execution record, the batch-record pin and the registered
    projection fixture. issued=True and the DRAFT default are PRE-RUN forms, so they also remove those three (the fixture files
    and their real_samples entry included), IN THIS WORKSPACE ONLY. executed=True keeps the tracked EXECUTED form unchanged."""

    def __init__(self, issued: bool = False, executed: bool = False):
        self.root = Path(tempfile.mkdtemp(prefix="orcid-anchor-test-"))
        for rel in dict.fromkeys(COPIED + validator_inputs() + tuple(vm.load_sample_tree(REAL))):
            target = self.root / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(REAL / rel, target)
        self.script = self.root / "datasets/scripts/capture_orcid_anchor_batch.py"
        self.batch_dir = self.root / cap.BATCH_DIR_REL
        if executed:
            if issued:
                raise AssertionError("a workspace is either the tracked EXECUTED form or a pre-run form")
        elif issued:
            self.issue()
        else:
            self.draft()

    def close(self) -> None:
        shutil.rmtree(self.root, ignore_errors=True)

    def read_yaml(self, rel: str):
        return vm.load_yaml_strict((self.root / rel).read_text(encoding="utf-8"))

    def write_yaml(self, rel: str, doc) -> None:
        (self.root / rel).write_text(dump_yaml(doc), encoding="utf-8")

    def order_sha(self) -> str:
        return _sha((self.root / cap.ORDER_PATH).read_bytes())

    def edit_order(self, mutate, repin: bool = True) -> None:
        doc = self.read_yaml(cap.ORDER_PATH)
        mutate(doc)
        self.write_yaml(cap.ORDER_PATH, doc)
        if repin:
            self.edit_manifest(lambda m: [e.__setitem__("order", {"path": cap.ORDER_PATH, "sha256": self.order_sha()})
                                          for e in m.get(vm.API_BATCH_KEY, []) if e.get("id") == BATCH])

    def edit_manifest(self, mutate) -> None:
        doc = self.read_yaml("datasets/dataset-manifest.yaml")
        mutate(doc)
        self.write_yaml("datasets/dataset-manifest.yaml", doc)

    def strip_post_run(self, manifest) -> None:
        """4K-POST-DSE-8: the pre-run form has no execution record, no batch-record pin, no new_batch.batch_state and no projection
        fixture (its files and its real_samples entries are removed from this workspace)."""
        for entry in manifest.get(vm.API_BATCH_KEY, []):
            if entry.get("id") == BATCH:
                entry.pop("execution", None)
                entry.pop("batch_record", None)
                # 4K-RET-DSE-12: the deletion block exists only on an EXECUTED entry, so a pre-run form has none.
                entry.pop("deletion", None)
        manifest["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["scoped_choice"]["k3_decision"]["new_batch"].pop("batch_state", None)
        manifest["real_samples"] = [item for item in manifest.get("real_samples", []) if item.get("sample_kind") != vm.OP_SAMPLE_KIND]
        shutil.rmtree(self.root / vm.OP_SAMPLES_PREFIX, ignore_errors=True)

    def issue(self) -> None:
        target = self.root / SYNTHETIC_ISSUING_ORDER
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text("SYNTHETIC test-only issuing order. Not a human order. Authorizes nothing.\n", encoding="utf-8")
        reference = {"path": SYNTHETIC_ISSUING_ORDER, "sha256": _sha(target.read_bytes())}

        def set_issued(doc):
            doc["order_status"] = "ISSUED"
            doc["issuance"] = {"human_order": reference}
            doc["open_documentation_items"]["status"] = "HUMAN_RULING"
            doc["open_documentation_items"]["resolution"] = dict(reference)

        self.edit_order(set_issued, repin=False)
        pin = {"path": cap.ORDER_PATH, "sha256": self.order_sha()}

        def promote(manifest):
            # 4K-VAL-DSE-5: the tracked manifest holds the DRAFT entry, so it is promoted in place (never duplicated).
            # 4K-CAP-DSE-6: the capture now runs the validator, so the whole ISSUED form is set: the entry (state, note,
            # issuance, ruled documentation items), DEC-3's new_batch.order_status and, above, the order. SYNTHETIC records only.
            found = [entry for entry in manifest.get(vm.API_BATCH_KEY, []) if entry.get("id") == BATCH]
            if len(found) != 1:
                raise AssertionError("the tracked manifest does not hold exactly one entry for this batch")
            found[0].update(batch_state="ISSUED", order=pin, note=vm.OA_NOTES["ISSUED"], issuance={"human_order": reference})
            found[0]["open_documentation_items"].update(items_state="HUMAN_RULING", resolution=dict(reference))
            decision = manifest["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
            decision["scoped_choice"]["k3_decision"]["new_batch"]["order_status"] = "ISSUED"
            self.strip_post_run(manifest)

        self.edit_manifest(promote)

    def draft(self) -> None:
        """4K-ISSUE-DSE-7: the DRAFT form of order, entry and DEC-3, in this workspace only (the inverse of issue())."""
        def set_draft(doc):
            doc["order_status"] = "DRAFT"
            doc.pop("issuance", None)
            doc["open_documentation_items"]["status"] = "OPEN"
            doc["open_documentation_items"].pop("resolution", None)

        self.edit_order(set_draft, repin=False)
        pin = {"path": cap.ORDER_PATH, "sha256": self.order_sha()}

        def demote(manifest):
            found = [entry for entry in manifest.get(vm.API_BATCH_KEY, []) if entry.get("id") == BATCH]
            if len(found) != 1:
                raise AssertionError("the tracked manifest does not hold exactly one entry for this batch")
            found[0].update(batch_state="DRAFT", order=pin, note=vm.OA_NOTES["DRAFT"])
            found[0].pop("issuance", None)
            found[0]["open_documentation_items"]["items_state"] = "OPEN"
            found[0]["open_documentation_items"].pop("resolution", None)
            manifest["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["scoped_choice"]["k3_decision"]["new_batch"]["order_status"] = "DRAFT"
            self.strip_post_run(manifest)

        self.edit_manifest(demote)

    def verdict(self) -> "vm.ValidationResult":
        """The validator's result for THIS workspace, computed as the capture's gate computes it."""
        with validator_rooted_at(self.root):
            text = (self.root / "datasets/dataset-manifest.yaml").read_text(encoding="utf-8")
            return vm.validate_text(text, vm.load_sample_tree(self.root))

    def gates(self) -> dict:
        """The capture's offline gates for THIS workspace, with the validator rooted here."""
        with validator_rooted_at(self.root):
            return cap.evaluate_gates(self.root, self.script)


class CountingFactory:
    """A transport factory that records whether it was called; the transport records every request."""

    def __init__(self, transport):
        self.transport = transport
        self.calls = 0

    def __call__(self):
        self.calls += 1
        return self.transport


def run_capture(ws: Workspace, transport, argv=None, clock=None, root_validator: bool = True):
    """The real main() against a workspace. root_validator=False leaves the validator rooted at the real tree (a root mismatch).

    4K-ISSUE-DSE-7: never the real tree. The tracked batch is ISSUED, so --execute there would reach the cache gate and then the
    transport; a workspace rooted at the real repository fails hard here, before main() is called."""
    if Path(ws.root).resolve() == REAL.resolve():
        raise AssertionError("run_capture refuses the real repository tree")
    clock = clock or transport.clock or fx.FakeClock()
    factory = CountingFactory(transport)
    out, err = io.StringIO(), io.StringIO()
    rooted = validator_rooted_at(ws.root) if root_validator else contextlib.nullcontext()
    with rooted, contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        code = cap.main(argv or ["--execute", "--confirm-batch", BATCH], repo_root=ws.root, transport_factory=factory,
                        clock=clock, sleeper=clock.sleep, now=fx.fake_now(clock), script_path=ws.script)
    return code, out.getvalue(), err.getvalue(), factory


# ---------------------------------------------------------------------------------------------
# SYNTHETIC works-summary bodies (documented-shape keys only; every value invented)
# ---------------------------------------------------------------------------------------------

SYNTHETIC_ANCHOR = "10.5555/synthetic.anchor.one"
SYNTHETIC_ANCHOR_TWO = "10.5555/synthetic.anchor.two"
SYNTHETIC_ANCHORS = frozenset({SYNTHETIC_ANCHOR, SYNTHETIC_ANCHOR_TWO})
EPOCH_MS = 1559917017189  # the timestamp value of the official sample's shape; any integer would do


def holder(digit: int = 2) -> str:
    return fx.synthetic_id(digit)


def ext(value, relationship="self", id_type="doi", normalized=None, url=True):
    item = {"external-id-type": id_type, "external-id-value": value}
    item["external-id-normalized"] = None if normalized is None else {"value": normalized, "transient": True}
    item["external-id-normalized-error"] = None
    item["external-id-url"] = {"value": "https://doi.org/" + value} if url else None
    if relationship is not None:
        item["external-id-relationship"] = relationship
    return item


def summary(record_holder: str, ids: list, put_code: int, source: dict = None, title: str = "SYNTHETIC title",
            visibility: str = "public", **extra) -> dict:
    item = fx.work_summary(record_holder, ids, put_code=put_code, source=source, visibility=visibility)
    item["title"] = {"title": {"value": title}, "subtitle": None, "translated-title": None}
    item.update(extra)
    return item


def group(summaries: list, group_ids: list = None) -> dict:
    return {"last-modified-date": {"value": EPOCH_MS}, "external-ids": {"external-id": group_ids or []}, "work-summary": summaries}


def works(record_holder: str, groups: list) -> dict:
    return {"last-modified-date": {"value": EPOCH_MS}, "group": groups, "path": f"/{record_holder}/works"}


def other_person_source(record_holder: str, other: str) -> dict:
    """SYNTHETIC: another person's iD is the source; the holder is the assertion origin."""
    return {
        "source-orcid": {"uri": "https://orcid.org/" + other, "path": other, "host": "orcid.org"},
        "source-client-id": None,
        "source-name": {"value": "SYNTHETIC other person name"},
        "assertion-origin-orcid": {"uri": "https://orcid.org/" + record_holder, "path": record_holder, "host": "orcid.org"},
        "assertion-origin-client-id": None,
        "assertion-origin-name": {"value": "SYNTHETIC holder name"},
    }


def string_leaves(node, path="$"):
    if isinstance(node, dict):
        for key, child in node.items():
            yield from string_leaves(child, f"{path}.{key}")
    elif isinstance(node, list):
        for index, child in enumerate(node):
            yield from string_leaves(child, f"{path}[{index}]")
    elif isinstance(node, str):
        yield path, node


def int_leaves(node, path="$"):
    if isinstance(node, dict):
        for key, child in node.items():
            yield from int_leaves(child, f"{path}.{key}")
    elif isinstance(node, list):
        for index, child in enumerate(node):
            yield from int_leaves(child, f"{path}[{index}]")
    elif type(node) is int:
        yield path, node


def encode(document) -> bytes:
    return json.dumps(document).encode("utf-8")
