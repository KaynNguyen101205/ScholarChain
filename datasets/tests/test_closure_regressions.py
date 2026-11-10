"""Phase 3E closure: the recorded DBLP acquisition and the consumed execution order, tested offline.

Nothing here opens a network connection. Every test that builds or runs downloader code does so inside
`no_network()`, which makes socket creation, name resolution, TLS wrapping, http.client connections and the
real transport factory raise. The real `--execute` command is never started: refusal is shown through
function calls, with an injected transport factory that fails if it is called, and temporary directories.

Nothing here touches the git-ignored download in `datasets/cache/`. The recorded artifacts are compared with the
archived run record, a small tracked JSON file, so this module passes in a clone that has no dump. Whether the
recorded files on disk match the manifest is a separate, explicitly requested integration check:
`python3 -B datasets/scripts/audit_cache.py`. Its comparison logic is tested on tiny synthetic fixtures in
`test_cache_bookkeeping.py`, which also tests the cache-absent case.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import hashlib
import io
import json
import os
import re
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import real_manifest, route, validate, vm

import acquire_dblp as acquire
import plan_acquisition as planner

from test_acquire_dblp import EVIDENCE_REL, ORDER_REL, Env, ready_manifest, write_order

yaml = vm.yaml
ROOT = support.REPO_ROOT
RUN_ID = "dblp-run-f3c69bf9d717179dd8ab1cbe0b1b634f"
ORDER_ID = "dblp-2026-10-03-phase-3e"
RESULT_NAME = f"acquisition-result-{RUN_ID}.json"
ARCHIVED_RESULT = f"docs/agent-runs/phase-03/phase-3e-supplement/execution/{RESULT_NAME}"
LIVE_ORDER = "datasets/acquisition-orders/dblp-2026-10-03.yaml"
PRE_CLOSURE_ORDER = "docs/agent-runs/phase-03/phase-3e-closure/01-pre-closure-execution-order.yaml"
PRE_CLOSURE_ORDER_SHA = "ca7305f2bedb679321b9c08d9fe15da8bbb09552a7019662357d591831868aed"
ORIGINAL_EVIDENCE = "docs/agent-runs/phase-03/phase-3e/00-work-order.txt"
RESULT_SHA = "a70aa9ff52d9f1667c05dc5af059210c819f06bf1b3033b12ff8a04137c2564f"
GZIP_SHA = "20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969"
GZIP_SIZE = 1107081001
AGGREGATE_BODY_BYTES = 1107094224
# Values from the run record and the orchestrator's independent checks, held as constants so a test can compare them.
EXPECTED = {
    "dblp-gzip": ("dblp-2026-10-03.xml.gz", GZIP_SIZE, GZIP_SHA, "gzip"),
    "dblp-gzip-md5-sidecar": ("dblp-2026-10-03.xml.gz.md5", 57, "734efca78cc97b974c8414ce7a0f4d93209d16c20e006504b053c8b413334254", "gzip-md5-sidecar"),
    "dblp-dtd-2023-06-28": ("dblp-2023-06-28.dtd", 13134, "03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d", "dtd-2023-06-28"),
    "dblp-dtd-md5-sidecar": ("dblp-2023-06-28.dtd.md5", 32, "d0627bfe2aff5f688d2eb3924b79522ea7642eff1dc52ef361318ffa997bbf53", "dtd-md5-sidecar"),
}
# The recorded location of the cache. Used only as the string the manifest must record, never to open anything.
CACHE_DIR = "datasets/cache/dblp/2026-10-03/"


class NetworkAttempt(AssertionError):
    pass


def _refuse(*args, **kwargs):
    raise NetworkAttempt("a network operation was attempted")


@contextlib.contextmanager
def no_network():
    """Every route to the network raises. A test run inside it proves none was used."""
    # Targets are named by string, so this module imports no network module itself (the repository's import guard stays whole).
    targets = (
        "socket.socket",
        "socket.create_connection",
        "socket.getaddrinfo",
        "socket.gethostbyname",
        "ssl.SSLContext.wrap_socket",
        "ssl.create_default_context",
        "http.client.HTTPSConnection",
        "http.client.HTTPConnection",
    )
    patches = [mock.patch(target, side_effect=_refuse) for target in targets]
    patches.append(mock.patch.object(acquire, "build_real_transport", side_effect=_refuse))
    with contextlib.ExitStack() as stack:
        for item in patches:
            stack.enter_context(item)
        yield


def sha256_file(relative):
    return hashlib.sha256((ROOT / relative).read_bytes()).hexdigest()


def artifacts(doc):
    return {item.get("artifact_id", f"(no id {index})"): item for index, item in enumerate(doc["datasets"]["dblp"]["locally_acquired_artifacts"])}


def result_record():
    """The archived result record, a small JSON file. It is read, never the gzip."""
    return json.loads((ROOT / ARCHIVED_RESULT).read_text(encoding="utf-8"))


def closure_problems(doc):
    """Consistency of the recorded artifacts with the held constants and the archived run record. Returns every problem found.

    The validator checks structure (types, shapes, release identity, evidence path existence). Whether a recorded
    size or digest equals the run record is checked here. No file under datasets/cache is touched: the comparison
    with the files on disk is the explicit audit (datasets/scripts/audit_cache.py).
    """
    problems = []
    record = result_record()
    found = artifacts(doc)
    if set(found) != set(EXPECTED):
        problems.append(f"artifact ids {sorted(found)}")
    dblp = doc["datasets"]["dblp"]
    for artifact_id, (name, size, sha, object_id) in EXPECTED.items():
        item = found.get(artifact_id)
        if item is None:
            continue
        if item.get("local_path") != CACHE_DIR + name:
            problems.append(f"{artifact_id} path")
        if item.get("byte_size") != size:
            problems.append(f"{artifact_id} size")
        if record["objects"][object_id]["size_bytes"] != item.get("byte_size"):
            problems.append(f"{artifact_id} size differs from the run record")
        if item.get("file_sha256") != sha or record["objects"][object_id]["sha256"] != item.get("file_sha256"):
            problems.append(f"{artifact_id} sha256 differs from the run record")
        if item.get("retrieval_evidence") != ARCHIVED_RESULT or item.get("retrieval_evidence_sha256") != RESULT_SHA:
            problems.append(f"{artifact_id} retrieval evidence")
        if item.get("evidence_kind") != "LOCALLY_ACQUIRED_BYTES":
            problems.append(f"{artifact_id} evidence kind")
        if item.get("run_id") != RUN_ID or item.get("order_id") != ORDER_ID:
            problems.append(f"{artifact_id} run or order id")
        if re.match(r"^[0-9a-f]{32}$", str(item.get("file_sha256"))):
            problems.append(f"{artifact_id} stores an MD5 as a SHA-256")
    dtd = found.get("dblp-dtd-2023-06-28", {})
    if "2023-06-28" not in str(dtd.get("upstream_version")) or "2026" in str(dtd.get("upstream_version")) or "/2023/" not in str(dtd.get("upstream_url")):
        problems.append("the DTD lost its 2023-06-28 version")
    size = dblp["observed_downloaded_size"]
    if size.get("status") != "OBSERVED_LOCALLY" or size.get("artifact_id") != "dblp-gzip" or size.get("value_bytes") != GZIP_SIZE:
        problems.append("observed_downloaded_size")
    local = dblp["integrity"]["local_sha256"]
    if local.get("status") != "COMPUTED_LOCALLY" or local.get("artifact_id") != "dblp-gzip" or local.get("value") != GZIP_SHA:
        problems.append("integrity.local_sha256")
    return problems


def rejected(doc):
    """Validator issues plus closure consistency problems for a mutated manifest."""
    return [str(issue) for issue in validate(doc).issues] + closure_problems(doc)


class ArtifactReferencesAndProvenance(unittest.TestCase):
    def test_the_real_manifest_is_consistent_with_the_run_record(self):
        self.assertEqual([], closure_problems(real_manifest()))

    def test_the_archived_result_has_the_recorded_digest_and_size(self):
        # The byte-identity of the cache copy is checked by the explicit audit (audit_cache.py), not here.
        self.assertEqual(RESULT_SHA, sha256_file(ARCHIVED_RESULT))
        self.assertEqual(5264, os.stat(ROOT / ARCHIVED_RESULT).st_size)
        self.assertEqual(RESULT_NAME, Path(ARCHIVED_RESULT).name)

    def test_the_run_record_matches_the_expected_outcome(self):
        record = result_record()
        self.assertEqual(RUN_ID, record["run_id"])
        self.assertEqual(ORDER_ID, record["work_order_id"])
        self.assertEqual("COMPLETE", record["status"])
        self.assertEqual("ACQUIRED_BYTES", record["evidence_class"])
        self.assertTrue(record["transport"]["is_real_network_transport"])
        methods = [item["method"] for item in record["requests"]]
        self.assertEqual((4, 4), (methods.count("HEAD"), methods.count("GET")))
        self.assertEqual(AGGREGATE_BODY_BYTES, record["budget"]["body_bytes_received"])
        self.assertTrue(all(item["status"] == 200 for item in record["requests"]))

    def test_the_gzip_size_is_not_confused_with_the_aggregate_body_bytes(self):
        found = artifacts(real_manifest())
        self.assertEqual(GZIP_SIZE, found["dblp-gzip"]["byte_size"])
        self.assertNotEqual(AGGREGATE_BODY_BYTES, found["dblp-gzip"]["byte_size"])
        self.assertEqual(AGGREGATE_BODY_BYTES, sum(item["byte_size"] for item in found.values()))
        self.assertEqual(AGGREGATE_BODY_BYTES, result_record()["budget"]["body_bytes_received"])
        self.assertEqual(GZIP_SIZE, real_manifest()["datasets"]["dblp"]["observed_downloaded_size"]["value_bytes"])
        self.assertLessEqual(AGGREGATE_BODY_BYTES, real_manifest()["stage"]["authorized_limits"]["payload_bytes"])

    def test_the_result_file_is_not_registered_as_a_source_artifact(self):
        for item in artifacts(real_manifest()).values():
            self.assertFalse(item["local_path"].endswith(".json"))
            self.assertNotIn("acquisition-result", item["local_path"])
            self.assertIn("not a source artifact", item["retrieval_evidence_role"])

    def test_the_gzip_digest_is_the_recorded_one_from_the_run_record(self):
        found = artifacts(real_manifest())["dblp-gzip"]
        self.assertEqual(GZIP_SIZE, found["byte_size"])
        self.assertEqual(result_record()["objects"]["gzip"]["sha256"], found["file_sha256"])
        self.assertEqual(GZIP_SHA, real_manifest()["datasets"]["dblp"]["integrity"]["local_sha256"]["value"])
        self.assertIn("NOT recomputed", real_manifest()["datasets"]["dblp"]["integrity"]["local_sha256"]["note"])

    def test_publisher_md5_values_stay_separate_from_sha256_values(self):
        found = artifacts(real_manifest())
        self.assertEqual("cbd329100ea1bbb2873fa2f6d414ea00", found["dblp-gzip"]["publisher_md5"])
        self.assertEqual("96e4283e71886dec2173718957293648", found["dblp-dtd-2023-06-28"]["publisher_md5"])
        md5s = {item["publisher_md5"] for item in found.values() if "publisher_md5" in item}
        shas = {item["file_sha256"] for item in found.values()}
        self.assertFalse(md5s & shas)
        for item in found.values():
            self.assertRegex(item["file_sha256"], r"^[0-9a-f]{64}$")
            self.assertNotIn("sha256", {key for key in item if "md5" in key})
        published = real_manifest()["datasets"]["dblp"]["integrity"]["published_source_metadata"]
        self.assertTrue(all(entry["kind"] in ("MD5", "ETAG") for entry in published))  # no publisher SHA-256 invented

    def test_the_dtd_keeps_its_own_2023_version_and_is_not_relabelled(self):
        found = artifacts(real_manifest())
        dtd, dtd_md5, gzip = found["dblp-dtd-2023-06-28"], found["dblp-dtd-md5-sidecar"], found["dblp-gzip"]
        for item in (dtd, dtd_md5):
            self.assertIn("2023-06-28", item["upstream_version"])
            self.assertIn("/xml/2023/dblp-2023-06-28.dtd", item["upstream_url"])
        self.assertIn("2026-10-03", gzip["upstream_version"])
        self.assertNotIn("2026", dtd["upstream_version"])
        self.assertIn("NOT the 2026-10-03 release", dtd["upstream_version_note"])
        self.assertIn("release_id_meaning", dtd)

    def test_sidecar_texts_and_etags_are_recorded_as_observed(self):
        found = artifacts(real_manifest())
        self.assertEqual("cbd329100ea1bbb2873fa2f6d414ea00  dblp-2026-10-03.xml.gz", found["dblp-gzip-md5-sidecar"]["sidecar_text"])
        self.assertEqual("96e4283e71886dec2173718957293648", found["dblp-dtd-md5-sidecar"]["sidecar_text"])
        self.assertNotIn("etag_seen", found["dblp-dtd-md5-sidecar"])  # none was seen
        for item in found.values():
            if "etag_seen" in item:
                self.assertIs(False, item["etag_is_content_checksum"])

    def test_activity_is_recorded_separately_by_authorization_and_the_disclosure_is_verbatim(self):
        text = (ROOT / "datasets" / "dataset-manifest.yaml").read_text(encoding="utf-8")
        self.assertIn("4 HEAD and 4 GET requests", text)
        self.assertIn("2 metadata HEAD requests under the supplementary order", text)
        self.assertIn("6 HEAD and 4 GET", text)
        self.assertIn("request seq 3 has attempted_at 2026-11-02T01:47:00Z while seq 4 has 2026-11-02T01:46:59Z; cause not established", text)
        record = result_record()
        by_seq = {item["seq"]: item["attempted_at"] for item in record["requests"]}
        self.assertEqual(("2026-11-02T01:47:00Z", "2026-11-02T01:46:59Z"), (by_seq[3], by_seq[4]))  # raw, unrewritten

    def test_unmeasured_facts_are_not_marked_verified_and_nothing_else_is_acquired(self):
        doc = real_manifest()
        dblp = doc["datasets"]["dblp"]
        self.assertEqual("UNVERIFIED", dblp["documented_upstream_release"]["record_count"]["status"])
        self.assertEqual("OBSERVED_INHERITED", dblp["schema_version"]["status"])
        # Phase 3G: the one derived DBLP real subset. Phase 3H stage B adds two minimized LIVE_API samples cut from the executed API batch.
        # Phase 4F step 1b adds the verbatim raw DBLP subset exported from the one full-stream pass.
        # Phase 4G A4 adds the one part of minimized Crossref records cut from the executed crossref-doi-cohort batch (LIVE_API).
        # 4K-POST-DSE-8 adds the K-3c (a) projection fixture of record 01 of the executed orcid-works-anchor batch (LIVE_API).
        self.assertEqual(
            ["dblp-real-prefix-subset-v2", "api-pilot-openalex-minimized-2026-11-02-b1", "api-pilot-crossref-minimized-2026-11-02-b1", "orcid-csv-lookup-2026-11-02-b1", "dblp-raw-verbatim-subset-v1",
             "crossref-doi-cohort-2026-11-04-b1-part-01", "orcid-anchor-projection-2026-11-06-b1-record-01"],
            [item["sample_id"] for item in doc["real_samples"]],
        )
        for source in ("openalex", "crossref", "orcid"):
            entry = doc["datasets"][source]
            self.assertEqual([], entry["locally_acquired_artifacts"])
            self.assertEqual("PENDING_ACQUISITION", entry["observed_downloaded_size"]["status"])
            self.assertEqual("PENDING_ACQUISITION", entry["integrity"]["local_sha256"]["status"])
        for command in dblp["validation_commands"]:
            self.assertEqual("NOT_YET_RUN", command["run_status"])
        unverified = [item for item in dblp["known_limitations"] if item.get("status") == "UNVERIFIED"]
        self.assertTrue(unverified)  # DOI coverage, edge yield and homonym conventions stay open


class ManifestStructureAndMutations(unittest.TestCase):
    def test_the_real_manifest_is_structurally_valid_with_the_acquired_facts_present(self):
        result = validate(real_manifest())
        self.assertEqual([], result.issues)
        self.assertTrue(result.structural_pass)
        self.assertEqual(4, len(real_manifest()["datasets"]["dblp"]["locally_acquired_artifacts"]))

    def mutate(self, change):
        doc = real_manifest()
        change(doc)
        return rejected(doc)

    def test_a_wrong_size_is_rejected(self):
        for value in (1107081002, 0, -5, "1107081001", True):
            with self.subTest(value=value):
                self.assertTrue(self.mutate(lambda d: artifacts(d)["dblp-gzip"].__setitem__("byte_size", value)))
        self.assertTrue(self.mutate(lambda d: artifacts(d)["dblp-dtd-2023-06-28"].__setitem__("byte_size", 13135)))
        self.assertTrue(self.mutate(lambda d: d["datasets"]["dblp"]["observed_downloaded_size"].__setitem__("value_bytes", AGGREGATE_BODY_BYTES)))

    def test_a_total_above_the_stage_ceiling_is_rejected_by_the_validator(self):
        problems = [str(i) for i in validate(self._with(lambda d: d["stage"]["authorized_limits"].__setitem__("payload_bytes", AGGREGATE_BODY_BYTES - 1))).issues]
        self.assertTrue(any("ARTIFACT_EXCEEDS_LIMIT" in item for item in problems), problems)

    def _with(self, change):
        doc = real_manifest()
        change(doc)
        return doc

    def test_a_malformed_sha256_is_rejected(self):
        for value in ("abc", "G" * 64, GZIP_SHA.upper(), GZIP_SHA[:-1]):
            with self.subTest(value=value):
                doc = self._with(lambda d: artifacts(d)["dblp-gzip"].__setitem__("file_sha256", value))
                self.assertTrue(any("MALFORMED_INTEGRITY" in str(i) for i in validate(doc).issues))
                doc = self._with(lambda d: d["datasets"]["dblp"]["integrity"]["local_sha256"].__setitem__("value", value))
                self.assertTrue(any("MALFORMED_INTEGRITY" in str(i) for i in validate(doc).issues))

    def test_an_md5_stored_as_a_sha256_is_rejected(self):
        md5 = "cbd329100ea1bbb2873fa2f6d414ea00"
        doc = self._with(lambda d: artifacts(d)["dblp-gzip"].__setitem__("file_sha256", md5))
        self.assertTrue(any("MALFORMED_INTEGRITY" in str(i) for i in validate(doc).issues))
        doc = self._with(lambda d: d["datasets"]["dblp"]["integrity"]["local_sha256"].__setitem__("value", md5))
        self.assertTrue(any("MALFORMED_INTEGRITY" in str(i) for i in validate(doc).issues))
        doc = self._with(lambda d: d["datasets"]["dblp"]["integrity"]["published_source_metadata"].append(
            {"artifact": "x", "kind": "SHA256", "value": md5, "status": "OBSERVED_DOCUMENTED"}))
        self.assertTrue(any("MALFORMED_INTEGRITY" in str(i) for i in validate(doc).issues))

    def test_a_digest_that_differs_from_the_run_record_is_rejected(self):
        other = "0" * 64
        self.assertIn("dblp-gzip sha256 differs from the run record", self.mutate(lambda d: artifacts(d)["dblp-gzip"].__setitem__("file_sha256", other)))
        self.assertIn("dblp-dtd-2023-06-28 sha256 differs from the run record", self.mutate(lambda d: artifacts(d)["dblp-dtd-2023-06-28"].__setitem__("file_sha256", other)))
        # A difference from the file on disk is tested on synthetic files in test_cache_bookkeeping.py.

    def test_missing_or_wrong_evidence_is_rejected(self):
        for field in ("retrieval_evidence", "retrieved_at", "byte_size", "release_id", "file_sha256", "artifact_id"):
            with self.subTest(field=field):
                self.assertTrue(self.mutate(lambda d: artifacts(d)["dblp-gzip"].pop(field)))
        doc = self._with(lambda d: artifacts(d)["dblp-gzip"].__setitem__("retrieval_evidence", "docs/agent-runs/phase-03/phase-3e-supplement/execution/missing.json"))
        self.assertTrue(any("BAD_EVIDENCE" in str(i) for i in validate(doc).issues))
        self.assertTrue(self.mutate(lambda d: artifacts(d)["dblp-gzip"].__setitem__("retrieval_evidence_sha256", "0" * 64)))
        self.assertTrue(self.mutate(lambda d: artifacts(d)["dblp-gzip"].__setitem__("evidence_kind", "SUPPLIED_SUMMARY")))

    def test_a_dtd_relabelled_as_the_2026_release_is_rejected(self):
        relabel = lambda d: artifacts(d)["dblp-dtd-2023-06-28"].__setitem__("upstream_version", "DBLP monthly release 2026-10-03")
        self.assertIn("the DTD lost its 2023-06-28 version", self.mutate(relabel))
        url = lambda d: artifacts(d)["dblp-dtd-2023-06-28"].__setitem__("upstream_url", "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/dblp-2026-10-03.dtd")
        self.assertTrue(self.mutate(url))
        wrong_release = lambda d: artifacts(d)["dblp-dtd-2023-06-28"].__setitem__("release_id", "10.4230/dblp.xml.dtd.2023-06-28")
        self.assertTrue(any("BULK_RELEASE_MISMATCH" in str(i) for i in validate(self._with(wrong_release)).issues))

    def test_a_local_claim_without_an_artifact_is_rejected(self):
        doc = self._with(lambda d: d["datasets"]["dblp"].__setitem__("locally_acquired_artifacts", []))
        self.assertTrue(any("FABRICATED_LOCAL_CLAIM" in str(i) for i in validate(doc).issues))
        doc = self._with(lambda d: d["datasets"]["dblp"]["observed_downloaded_size"].__setitem__("artifact_id", "no-such-artifact"))
        self.assertTrue(any("FABRICATED_LOCAL_CLAIM" in str(i) for i in validate(doc).issues))
        doc = self._with(lambda d: d["datasets"]["openalex"]["observed_downloaded_size"].update(status="OBSERVED_LOCALLY", value_bytes=1))
        self.assertTrue(any("FABRICATED_LOCAL_CLAIM" in str(i) for i in validate(doc).issues))

    def test_an_artifact_is_rejected_when_execution_is_not_implemented(self):
        doc = self._with(lambda d: d["stage"].update(acquisition_execution="NOT_IMPLEMENTED", authorized_limits={"network_requests": 0, "payload_bytes": 0}))
        self.assertTrue(any("ARTIFACT_BEFORE_EXECUTION" in str(i) for i in validate(doc).issues))

    def test_a_readiness_declaration_that_contradicts_the_computed_state_is_rejected(self):
        doc = self._with(lambda d: d["datasets"]["dblp"]["acquisition_readiness"].__setitem__("declared", "READY"))
        self.assertTrue(any("READINESS_CONTRADICTION" in str(i) for i in validate(doc).issues))


class AnotherExecutionIsBlocked(unittest.TestCase):
    """The real manifest and the real consumed order. A temporary root holds copies, so nothing in the repository changes."""

    def setUp(self):
        self.root = Path(tempfile.mkdtemp(prefix="closure-gates-"))
        self.addCleanup(shutil.rmtree, self.root, ignore_errors=True)
        (self.root / ".gitignore").write_text("/datasets/cache/\n", encoding="utf-8")
        for relative in (LIVE_ORDER, ORIGINAL_EVIDENCE):
            target = self.root / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / relative, target)
        self.text = support.manifest_text()

    def gates(self, text=None, order=LIVE_ORDER):
        with no_network():
            return acquire.evaluate_gates(text or self.text, self.root, order)

    def test_the_consumed_order_and_the_reopened_prerequisite_both_refuse_another_execution(self):
        gates = self.gates()
        reasons = " | ".join(gates["reasons"])
        self.assertEqual("BLOCKED", gates["readiness"])
        self.assertIsNone(gates["order"])
        self.assertIn("SP-ACQUISITION-WORK-ORDER", reasons)
        self.assertIn("order_status must be 'ISSUED'", reasons)
        self.assertEqual(2, len(gates["reasons"]), gates["reasons"])

    def test_the_live_order_is_consumed_and_keeps_its_original_authorization_and_links(self):
        order = yaml.safe_load((ROOT / LIVE_ORDER).read_text(encoding="utf-8"))
        before = yaml.safe_load((ROOT / PRE_CLOSURE_ORDER).read_text(encoding="utf-8"))
        self.assertEqual(PRE_CLOSURE_ORDER_SHA, sha256_file(PRE_CLOSURE_ORDER))
        self.assertEqual("ISSUED", before["order_status"])
        self.assertEqual("CONSUMED", order["order_status"])
        for key, value in before.items():
            if key != "order_status":
                self.assertEqual(value, order[key], key)  # nothing was erased or changed
        self.assertEqual({"max_head_requests": 4, "max_get_requests": 4, "max_body_bytes": 1107094320}, order["authorized"])
        self.assertEqual("bc337652dd0b915faa33677f4b10e36751b49ae63ccc75893bc315a6318defcf", order["authorization_evidence"]["sha256"])
        closure = order["closure"]
        self.assertEqual((ORDER_ID, RUN_ID, "ISSUED"), (closure["consumed_order_id"], closure["consumed_by_run_id"], closure["previous_order_status"]))
        self.assertEqual({"path": ARCHIVED_RESULT, "sha256": RESULT_SHA}, closure["result_evidence"])
        self.assertEqual(PRE_CLOSURE_ORDER_SHA, closure["pre_closure_order_bytes"]["sha256"])

    def test_the_pre_closure_bytes_differ_from_the_live_order_only_by_status_and_the_closure_additions(self):
        before = (ROOT / PRE_CLOSURE_ORDER).read_text(encoding="utf-8").splitlines()
        after = (ROOT / LIVE_ORDER).read_text(encoding="utf-8").splitlines()
        self.assertEqual([line for line in before if not line.startswith("order_status")], [line for line in after if line in before and not line.startswith("order_status")])

    def test_the_stage_still_holds_the_historical_ceilings_so_the_retained_artifacts_stay_valid(self):
        doc = real_manifest()
        self.assertEqual("IMPLEMENTED", doc["stage"]["acquisition_execution"])
        self.assertEqual({"network_requests": 8, "payload_bytes": 1107094320}, doc["stage"]["authorized_limits"])
        self.assertIn("HISTORICAL CEILINGS", doc["stage"]["note"])
        self.assertIn("NOT reusable permission", doc["stage"]["note"])
        reopened = next(item for item in doc["shared_prerequisites"] if item["id"] == "SP-ACQUISITION-WORK-ORDER")
        self.assertEqual("OPEN", reopened["status"])
        self.assertEqual({"sources": ["dblp"], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]}, reopened["scope"])
        self.assertIn("New human authorization is required", reopened["statement"])

    def test_the_other_scoped_records_and_the_decision_are_unchanged(self):
        doc = real_manifest()
        for identifier in ("SP-EXECUTION-PATH", "SP-PERSONAL-DATA-POSITION", "SP-LOCAL-CACHE-IGNORE-RULE"):
            self.assertEqual("SATISFIED", next(i for i in doc["shared_prerequisites"] if i["id"] == identifier)["status"])
        self.assertEqual("DECIDED", doc["human_decisions"]["DEC-2-DBLP-FULL-DUMP-PLAN"]["status"])
        self.assertEqual("OBSERVED_DOCUMENTED", next(i for i in doc["datasets"]["dblp"]["planned_acquisition_routes"]["bulk_extract"]["required_acquisition_evidence"] if i["item"] == "dblp_licensing_review")["status"])

    def test_a_fresh_order_inside_the_retained_ceilings_is_still_refused_without_the_current_order_prerequisite(self):
        order = yaml.safe_load((ROOT / PRE_CLOSURE_ORDER).read_text(encoding="utf-8"))  # ISSUED, within 4/4/1107094320
        (self.root / LIVE_ORDER).write_text(yaml.safe_dump(order), encoding="utf-8")
        gates = self.gates()
        self.assertEqual("ISSUED", order["order_status"])
        self.assertIsNotNone(gates["order"])  # the order itself is valid ...
        self.assertEqual(1, len(gates["reasons"]), gates["reasons"])  # ... and the open prerequisite alone refuses
        self.assertIn("SP-ACQUISITION-WORK-ORDER", gates["reasons"][0])
        self.assertEqual("BLOCKED", gates["readiness"])
        # Only a reviewed, human-authorized change to the prerequisite clears it. Simulated in memory here.
        doc = real_manifest()
        next(i for i in doc["shared_prerequisites"] if i["id"] == "SP-ACQUISITION-WORK-ORDER")["status"] = "SATISFIED"
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "READY"
        self.assertEqual([], self.gates(yaml.safe_dump(doc))["reasons"])

    def test_main_refuses_the_consumed_order_before_any_transport_and_makes_no_request(self):
        factory = mock.Mock(side_effect=AssertionError("the transport factory was called"))
        err = io.StringIO()
        before = sorted(p.relative_to(self.root).as_posix() for p in self.root.rglob("*"))
        with no_network(), mock.patch.object(acquire, "Acquisition", side_effect=AssertionError("Acquisition was built")), contextlib.redirect_stderr(err):
            code = acquire.main(["--execute", "--work-order", LIVE_ORDER], repo_root=self.root, transport_factory=factory)
        self.assertEqual(acquire.EXIT_REFUSED, code)
        factory.assert_not_called()
        self.assertIn("execution is not authorized", err.getvalue())
        self.assertIn("order_status must be 'ISSUED'", err.getvalue())
        self.assertIn("SP-ACQUISITION-WORK-ORDER", err.getvalue())
        self.assertEqual(before, sorted(p.relative_to(self.root).as_posix() for p in self.root.rglob("*")))  # nothing written

    def test_the_dry_run_prints_the_true_state_and_makes_no_request(self):
        out = io.StringIO()
        with no_network(), contextlib.redirect_stdout(out):
            code = acquire.main(["--work-order", LIVE_ORDER], repo_root=self.root)
        text = out.getvalue()
        self.assertEqual(0, code)
        for item in ("Route readiness: BLOCKED", "Work order: none valid", "order_status must be 'ISSUED'", "Execution would be REFUSED before any network use"):
            self.assertIn(item, text)
        self.assertNotIn("All gates are clear", text)

    def test_the_planner_reports_the_post_closure_state_and_still_refuses_execution_flags(self):
        with no_network():
            result = validate(real_manifest())
            doc = real_manifest()
            gates = planner._dblp_gates(doc, support.manifest_text())
            lines = "\n".join(planner.render_plan(doc, result, "dblp", "bulk_extract", gates))
            for flag in ("--execute", "--download", "--allow-download"):
                with contextlib.redirect_stderr(io.StringIO()):
                    self.assertEqual(planner.EXIT_REFUSED, planner.main([flag]))
        for item in ("order_status CONSUMED", "SP-ACQUISITION-WORK-ORDER: OPEN", "acquired artifacts recorded: 4", "computed route readiness: BLOCKED", "retrieval status: IMPLEMENTED", "not reusable permission"):
            self.assertIn(item, lines)
        self.assertNotIn("all CLEAR", lines)

    def test_no_source_is_ready_and_the_other_three_stay_blocked_by_their_own_gates(self):
        result = validate(real_manifest())
        for source in support.SOURCES:
            self.assertEqual("BLOCKED", result.readiness[source].state, source)
        for source in ("openalex", "crossref", "orcid"):
            ids = [item.identifier for item in result.readiness[source].blockers]
            for identifier in ("SP-EXECUTION-PATH", "SP-PERSONAL-DATA-POSITION", "SP-ACQUISITION-WORK-ORDER"):
                self.assertIn(identifier, ids)
            self.assertNotEqual("IMPLEMENTED", route(real_manifest(), source, "bulk_extract")["retrieval"]["status"])


class ConsumedOrdersAreRejectedEvenWhenEveryOtherGatePasses(unittest.TestCase):
    """A test-only READY manifest, valid budgets, an ignore rule and a destination. Only the order status varies."""

    def setUp(self):
        self.env = Env(self)
        ready_manifest(self.env)
        self.text = (self.env.tmp / "ready-manifest.yaml").read_text(encoding="utf-8")

    def gates(self, **override):
        write_order(self.env, **override)
        with no_network():
            return acquire.evaluate_gates(self.text, self.env.tmp, ORDER_REL, support.stub_path_exists)

    def test_the_control_passes_with_issued(self):
        gates = self.gates()
        self.assertEqual([], gates["reasons"])
        self.assertEqual("READY", gates["readiness"])
        self.assertIsNotNone(gates["order"])

    def test_consumed_is_rejected_and_is_the_only_reason(self):
        gates = self.gates(order_status="CONSUMED")
        self.assertEqual(["work order: order_status must be 'ISSUED'"], gates["reasons"])
        self.assertEqual("READY", gates["readiness"])  # every other gate passed
        self.assertIsNone(gates["order"])

    def test_issued_is_the_only_execution_eligible_state(self):
        for status in ("CONSUMED", "COMPLETE", "COMPLETED", "USED", "CLOSED", "REVOKED", "PENDING", "issued", "Issued", " ISSUED", "ISSUED ", "", None, 1, True, ["ISSUED"]):
            with self.subTest(status=status):
                gates = self.gates(order_status=status)
                self.assertIsNone(gates["order"])
                self.assertEqual(["work order: order_status must be 'ISSUED'"], gates["reasons"])
        self.assertIsNotNone(self.gates(order_status="ISSUED")["order"])

    def test_a_consumed_order_without_a_status_key_is_also_refused(self):
        write_order(self.env)
        path = self.env.tmp / ORDER_REL
        body = yaml.safe_load(path.read_text(encoding="utf-8"))
        del body["order_status"]
        path.write_text(yaml.safe_dump(body), encoding="utf-8")
        with no_network():
            gates = acquire.evaluate_gates(self.text, self.env.tmp, ORDER_REL, support.stub_path_exists)
        self.assertEqual(["work order: order_status must be 'ISSUED'"], gates["reasons"])

    def test_refusal_happens_before_any_transport_is_constructed(self):
        write_order(self.env, order_status="CONSUMED")
        factory = mock.Mock(side_effect=AssertionError("the transport factory was called"))
        err = io.StringIO()
        arguments = ["--manifest", str(self.env.tmp / "ready-manifest.yaml"), "--execute", "--work-order", ORDER_REL]
        with no_network(), mock.patch.object(acquire, "Acquisition", side_effect=AssertionError("Acquisition was built")), contextlib.redirect_stderr(err):
            code = acquire.main(arguments, repo_root=self.env.tmp, transport_factory=factory, path_exists=support.stub_path_exists)
        self.assertEqual(acquire.EXIT_REFUSED, code)
        factory.assert_not_called()
        self.assertIn("order_status must be 'ISSUED'", err.getvalue())
        self.assertFalse((self.env.tmp / "datasets" / "cache").exists())
        self.assertEqual([], self.env.listing())

    def test_the_same_fixture_with_issued_reaches_the_transport_factory_which_proves_the_ordering(self):
        # The control for the test above: with ISSUED the factory IS reached, so the refusal above is the status, not the setup.
        write_order(self.env)
        factory = mock.Mock(side_effect=NetworkAttempt("the injected factory was reached"))
        arguments = ["--manifest", str(self.env.tmp / "ready-manifest.yaml"), "--execute", "--work-order", ORDER_REL]
        with no_network(), contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(NetworkAttempt):
                acquire.main(arguments, repo_root=self.env.tmp, transport_factory=factory, path_exists=support.stub_path_exists)
        factory.assert_called_once()

    def test_load_work_order_refuses_a_consumed_record_directly(self):
        write_order(self.env, order_status="CONSUMED")
        profile = acquire.load_profile(self.env.doc)
        order, problems = acquire.load_work_order(self.env.tmp, ORDER_REL, profile, {"network_requests": 8, "payload_bytes": 1107094320})
        self.assertIsNone(order)
        self.assertEqual(["order_status must be 'ISSUED'"], problems)

    def test_other_sources_are_not_executable_through_the_dblp_order(self):
        for source in ("openalex", "crossref", "orcid"):
            with self.subTest(source=source):
                gates = self.gates(source=source)
                self.assertIsNone(gates["order"])
                self.assertIn("source must be 'dblp'", " ".join(gates["reasons"]))


class NoRealExecutionAndNoNetwork(unittest.TestCase):
    def test_the_no_network_guard_actually_fails_hard(self):
        with no_network():
            sock, tls = sys.modules["socket"], sys.modules["ssl"]  # already loaded by the patch targets above
            for call in (
                lambda: sock.socket(),
                lambda: sock.create_connection(("example.invalid", 443)),
                lambda: sock.getaddrinfo("example.invalid", 443),
                lambda: tls.create_default_context(),
                lambda: acquire.build_real_transport(),
            ):
                with self.assertRaises(NetworkAttempt):
                    call()

    def test_this_module_never_starts_the_downloader_entry_point_with_execute(self):
        source = Path(__file__).read_text(encoding="utf-8")
        for banned in ("import " + "subprocess", "os." + "system", "os." + "popen", "Pop" + "en("):
            self.assertNotIn(banned, source)

    def test_the_downloader_and_transport_sources_are_unchanged_by_the_closure(self):
        # Pinned by hash so the closure cannot silently alter the executing code. A deliberate change updates these.
        self.assertEqual("638de0e6da06468c91e303f4073585737d21379ceb8d2b5f54864adb26018ba5", sha256_file("datasets/scripts/acquire_dblp.py"))
        self.assertEqual("f4c7eda896bf68e49881466f590e4cbec005cdff0ae318cee682e40893e26667", sha256_file("datasets/scripts/dblp_http_transport.py"))


if __name__ == "__main__":
    unittest.main()
