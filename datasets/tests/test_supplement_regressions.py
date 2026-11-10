"""Phase 3E supplement: scoped rate-limit decision, licensing review, provenance fields, HTTP metadata,
machine-readable scope, planner wording, and HTTP 429 handling.

Every case mutates an in-memory copy of the manifest or uses an injected fake transport. Nothing here
opens a socket, runs a downloader against the network, or writes outside a temporary directory.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import hashlib
import io
import shutil
import tempfile
import unittest
from pathlib import Path

import dataset_test_support as support
from dataset_test_support import manifest, route, validate, validate_stubbed, vm

import acquire_dblp as acquire
import plan_acquisition as planner

from test_acquire_dblp import Env, FakeResponse, ready_manifest, respond, sidecar, write_order

yaml = vm.yaml
REAL_ORDER = "datasets/acquisition-orders/dblp-2026-10-03.yaml"
# The exact order bytes before the Phase 3E closure edit (status ISSUED). The live order is now CONSUMED.
PRE_CLOSURE_ORDER = "docs/agent-runs/phase-03/phase-3e-closure/01-pre-closure-execution-order.yaml"
PRE_CLOSURE_ORDER_SHA = "ca7305f2bedb679321b9c08d9fe15da8bbb09552a7019662357d591831868aed"
SUPPLEMENT_ORDER = "docs/agent-runs/phase-03/phase-3e-supplement/00-work-order.txt"
SUPPLEMENT_ORDER_SHA = "b6e893175b4361e22f78d7a136101b953ffdf49212ce889984dadbd6f4b896e7"
EXECUTION_ORDER_EVIDENCE = "docs/agent-runs/phase-03/phase-3e/00-work-order.txt"
EXECUTION_ORDER_EVIDENCE_SHA = "bc337652dd0b915faa33677f4b10e36751b49ae63ccc75893bc315a6318defcf"
SCOPED = ("SP-EXECUTION-PATH", "SP-ACQUISITION-WORK-ORDER", "SP-PERSONAL-DATA-POSITION")
OTHERS = ("openalex", "crossref", "orcid")


def bulk(doc, source="dblp"):
    return route(doc, source, "bulk_extract")


def evidence_item(doc, name, source="dblp"):
    return next(item for item in bulk(doc, source)["required_acquisition_evidence"] if item["item"] == name)


def distribution(doc, route_id):
    return next(item for item in bulk(doc)["distribution_routes"] if item["route_id"] == route_id)


def shared(doc, identifier):
    return next(item for item in doc["shared_prerequisites"] if item["id"] == identifier)


def route_blocker_ids(doc, source="dblp"):
    return [item.identifier for item in vm.compute_readiness(doc)[source].route_blockers]


def source_blocker_ids(doc, source):
    return [item.identifier for item in vm.compute_readiness(doc)[source].blockers]


def sha256_of(relative):
    return hashlib.sha256((support.REPO_ROOT / relative).read_bytes()).hexdigest()


def declared_ready_for_dblp(doc):
    doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "READY"
    return doc


class RealManifestState(unittest.TestCase):
    def test_pre_closure_fixture_dblp_computes_ready_with_no_blocker_and_the_others_are_not_authorized_by_the_dblp_records(self):
        doc = manifest()
        result = validate(doc)
        self.assertEqual([], result.issues)
        self.assertEqual("READY", result.readiness["dblp"].state)
        self.assertEqual([], result.readiness["dblp"].blockers + result.readiness["dblp"].route_blockers)
        for source in OTHERS:
            self.assertEqual("BLOCKED", result.readiness[source].state)
            for identifier in SCOPED:
                self.assertIn(identifier, source_blocker_ids(doc, source), (source, identifier))

    def test_the_delegated_approvals_carry_a_dblp_only_machine_readable_scope(self):
        doc = manifest()
        for identifier in SCOPED:
            record = shared(doc, identifier)
            self.assertEqual("SATISFIED", record["status"])
            self.assertEqual({"sources": ["dblp"], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]}, record["scope"])

    def test_the_new_statuses_clear_nothing_by_themselves(self):
        for status in (vm.PROJECT_RISK_STATUS, vm.HTTP_METADATA_STATUS):
            for table in (vm.EVIDENCE_CLEARED, vm.ACQUISITION_CLEARED, vm.POLICY_CLEARED, vm.CLEARANCE_STATUSES):
                self.assertNotIn(status, table)
        self.assertNotIn("DECIDED", vm.EVIDENCE_CLEARED)
        self.assertNotIn("DECIDED", vm.ACQUISITION_CLEARED)

    def test_pre_closure_fixture_records_nothing_as_acquired_and_local_facts_stay_pending(self):
        doc = manifest()
        entry = doc["datasets"]["dblp"]
        self.assertEqual("PENDING_ACQUISITION", entry["observed_downloaded_size"]["status"])
        self.assertEqual("PENDING_ACQUISITION", entry["integrity"]["local_sha256"]["status"])
        self.assertEqual([], entry["locally_acquired_artifacts"])
        statuses = [item["status"] for item in bulk(doc)["distribution_routes"]]
        self.assertNotIn("OBSERVED_LOCALLY", statuses)
        self.assertEqual("IMPLEMENTED", bulk(doc)["retrieval"]["status"])

    def test_pinned_digests_match_the_files_they_name_and_the_execution_order_is_unchanged(self):
        self.assertEqual(SUPPLEMENT_ORDER_SHA, sha256_of(SUPPLEMENT_ORDER))
        self.assertEqual(SUPPLEMENT_ORDER_SHA, vm.RATE_DECISION_EVIDENCE_SHA256)
        self.assertEqual(SUPPLEMENT_ORDER, vm.RATE_DECISION_EVIDENCE_PATH)
        self.assertEqual(PRE_CLOSURE_ORDER_SHA, sha256_of(PRE_CLOSURE_ORDER))  # the pre-run order bytes, preserved
        order = yaml.safe_load((support.REPO_ROOT / REAL_ORDER).read_text(encoding="utf-8"))
        self.assertEqual({"path": EXECUTION_ORDER_EVIDENCE, "sha256": EXECUTION_ORDER_EVIDENCE_SHA}, order["authorization_evidence"])
        self.assertEqual(EXECUTION_ORDER_EVIDENCE_SHA, sha256_of(EXECUTION_ORDER_EVIDENCE))

    def test_validator_cap_constants_mirror_the_downloader_and_the_profile(self):
        self.assertEqual(acquire.HARD_MAX_HEAD_REQUESTS, vm.RATE_MAX_HEAD)
        self.assertEqual(acquire.HARD_MAX_GET_REQUESTS, vm.RATE_MAX_GET)
        self.assertEqual(acquire.HARD_BODY_CAP_BYTES, vm.RATE_BODY_CAP_BYTES)
        self.assertEqual(acquire.ALLOWED_HOST, vm.RATE_MITIGATIONS["allowed_host"])
        profile = acquire.load_profile(manifest())
        self.assertEqual(vm.RATE_FIXED_URLS, tuple(item.url for item in profile.objects))
        self.assertEqual(vm.RATE_DESTINATION_PATH, profile.destination)


RATE_MUTATIONS = {
    "provider state none": lambda item, doc: item.__setitem__("provider_limit_state", "NONE"),
    "provider state unlimited": lambda item, doc: item.__setitem__("provider_limit_state", "UNLIMITED"),
    "provider state missing": lambda item, doc: item.pop("provider_limit_state"),
    "provider statement missing": lambda item, doc: item.pop("provider_limit_statement"),
    "no reviewed sources": lambda item, doc: item.pop("reviewed_sources"),
    "empty reviewed sources": lambda item, doc: item.__setitem__("reviewed_sources", []),
    "a reviewed source is dropped": lambda item, doc: item["reviewed_sources"].pop(0),
    "a limitation is blank": lambda item, doc: item["reviewed_sources"][0].__setitem__("limitation", " "),
    "a numeric limit was found": lambda item, doc: item["reviewed_sources"][1].__setitem__("numeric_limit_found", True),
    "headers digest altered": lambda item, doc: item["reviewed_sources"][1].__setitem__("evidence_sha256", "0" * 64),
    "decision missing": lambda item, doc: item.pop("decision"),
    "decision kind wrong": lambda item, doc: item["decision"].__setitem__("kind", "DECIDED"),
    "evidence digest missing": lambda item, doc: item["evidence"].pop("sha256"),
    "evidence digest altered": lambda item, doc: item["evidence"].__setitem__("sha256", "0" * 64),
    "evidence path another record": lambda item, doc: item["evidence"].__setitem__("path", EXECUTION_ORDER_EVIDENCE),
    "evidence verification not a work order": lambda item, doc: item["evidence"].__setitem__("verification", "RECORDED_GATE_EVIDENCE"),
    "evidence missing": lambda item, doc: item.pop("evidence"),
    "risk flag true": lambda item, doc: item["risk_flags"].__setitem__("means_unlimited", True),
    "risk flag missing": lambda item, doc: item["risk_flags"].pop("means_no_limit_exists"),
    "risk flags missing": lambda item, doc: item.pop("risk_flags"),
    "risk statement missing": lambda item, doc: item.pop("risk_statement"),
    "mitigations missing": lambda item, doc: item.pop("mitigations"),
    "mitigation head cap raised": lambda item, doc: item["mitigations"].__setitem__("max_head_requests", 5),
    "mitigation body cap raised": lambda item, doc: item["mitigations"].__setitem__("http_response_body_cap_bytes", 1107094321),
    "mitigation retries": lambda item, doc: item["mitigations"].__setitem__("automatic_retries", 1),
    "mitigation retries as a bool": lambda item, doc: item["mitigations"].__setitem__("automatic_retries", False),
    "mitigation redirects": lambda item, doc: item["mitigations"].__setitem__("redirects", "FOLLOWED"),
    "mitigation 429 dropped": lambda item, doc: item["mitigations"].pop("http_429"),
    "mitigation sequential off": lambda item, doc: item["mitigations"].__setitem__("sequential_requests", False),
    "extra mitigation": lambda item, doc: item["mitigations"].__setitem__("rate_limit_per_second", 1000),
    "a value is attached": lambda item, doc: item.__setitem__("value", "10 requests per second"),
    "an unknown key is attached": lambda item, doc: item.__setitem__("quietly", "yes"),
    "wrong item name": lambda item, doc: item.__setitem__("item", "anonymous_payload_get"),
    "profile cap raised": lambda item, doc: bulk(doc)["proposed_first_execution_profile"].__setitem__("http_response_body_cap_bytes", 1107094321),
    "profile head cap raised": lambda item, doc: bulk(doc)["proposed_first_execution_profile"].__setitem__("max_head_requests", 5),
    "profile retries": lambda item, doc: bulk(doc)["proposed_first_execution_profile"].__setitem__("automatic_retries", 1),
    "profile resume": lambda item, doc: bulk(doc)["proposed_first_execution_profile"].__setitem__("resume", True),
    "profile host": lambda item, doc: bulk(doc)["proposed_first_execution_profile"].__setitem__("allowed_host", "example.invalid"),
    "profile url altered": lambda item, doc: bulk(doc)["proposed_first_execution_profile"]["fixed_objects"][0].__setitem__(
        "url", "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/other.xml.gz"
    ),
    "profile url dropped": lambda item, doc: bulk(doc)["proposed_first_execution_profile"]["fixed_objects"].pop(),
    "destination moved": lambda item, doc: bulk(doc)["acquisition_destination"].update(kind="S3", status="PROPOSED", next_step="x") or bulk(doc)["acquisition_destination"].pop("path"),
    "destination path changed": lambda item, doc: bulk(doc)["acquisition_destination"].__setitem__("path", "datasets/cache/dblp/other/"),
    "stage requests raised": lambda item, doc: doc["stage"]["authorized_limits"].__setitem__("network_requests", 9),
    "stage bytes raised": lambda item, doc: doc["stage"]["authorized_limits"].__setitem__("payload_bytes", 1107094321),
}


class UnknownRateLimitDecision(unittest.TestCase):
    def test_without_the_scoped_decision_an_unknown_limit_blocks(self):
        for status, extra in (
            ("UNVERIFIED", {"next_step": "GAP"}),
            ("PENDING_DECISION", {"next_step": "decide"}),
            ("DECIDED", {"evidence": dict(support.GATE_EVIDENCE)}),
        ):
            with self.subTest(status=status):
                doc = manifest()
                item = evidence_item(doc, "download_rate_limits")
                item.clear()
                item.update(item="download_rate_limits", status=status, **extra)
                self.assertIn("bulk_extract/download_rate_limits", route_blocker_ids(doc))
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)

    def test_a_valid_decision_is_structurally_clean_and_clears_only_that_item(self):
        doc = manifest()
        item = evidence_item(doc, "download_rate_limits")
        self.assertEqual(vm.PROJECT_RISK_STATUS, item["status"])
        self.assertEqual([], vm.rate_decision_problems(doc, "dblp", "bulk_extract", bulk(doc), item))
        self.assertEqual("UNKNOWN_UNVERIFIED", item["provider_limit_state"])
        self.assertEqual(["UNKNOWN_UNVERIFIED"], [item["provider_limit_state"]])
        self.assertFalse(any(key in item for key in vm.VALUE_KEYS))
        self.assertEqual({False}, set(item["risk_flags"].values()))
        self.assertEqual(SUPPLEMENT_ORDER, item["evidence"]["path"])
        self.assertEqual(SUPPLEMENT_ORDER_SHA, item["evidence"]["sha256"])
        self.assertEqual("HUMAN_WORK_ORDER", item["evidence"]["verification"])
        text = " ".join(str(item[key]) for key in ("provider_limit_statement", "risk_statement")) + item["decision"]["statement"]
        for phrase in ("not a verified provider limit", "does not mean no limit exists", "does not mean unlimited", "does not override any known upstream restriction"):
            self.assertIn(phrase, text)

    def test_every_structural_alteration_is_rejected_and_the_item_blocks_again(self):
        for label, mutate in RATE_MUTATIONS.items():
            with self.subTest(alteration=label):
                doc = manifest()
                mutate(evidence_item(doc, "download_rate_limits"), doc)
                decisions = [
                    entry
                    for entry in bulk(doc)["required_acquisition_evidence"]
                    if isinstance(entry, dict) and entry.get("status") == vm.PROJECT_RISK_STATUS
                ]
                self.assertEqual(1, len(decisions))
                self.assertTrue(vm.rate_decision_problems(doc, "dblp", "bulk_extract", bulk(doc), decisions[0]), label)
                kinds = {item.kind for item in vm.compute_readiness(doc)["dblp"].route_blockers}
                self.assertIn("UNVERIFIED_EVIDENCE", kinds, label)
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state, label)

    def test_alterations_also_fail_structural_validation(self):
        for label in ("provider state unlimited", "evidence digest altered", "mitigation body cap raised", "a numeric limit was found", "profile url dropped"):
            with self.subTest(alteration=label):
                doc = manifest()
                RATE_MUTATIONS[label](evidence_item(doc, "download_rate_limits"), doc)
                self.assertIn("BAD_SPECIAL_STATUS", validate(doc).codes)

    def test_the_decision_is_rejected_on_another_source_route_destination_or_item(self):
        decision = evidence_item(manifest(), "download_rate_limits")
        for source in OTHERS:
            with self.subTest(source=source):
                doc = manifest()
                bulk(doc, source)["required_acquisition_evidence"].append(copy.deepcopy(decision))
                result = validate(doc)
                self.assertTrue(result.codes & {"MISPLACED_STATUS", "BAD_SPECIAL_STATUS"})
                self.assertIn("MISPLACED_STATUS", result.codes)
                self.assertIn("BAD_SPECIAL_STATUS", result.codes)
                self.assertIn("bulk_extract/download_rate_limits", route_blocker_ids(doc, source))
                self.assertEqual("BLOCKED", result.readiness[source].state)
            with self.subTest(source=source, route="live_api"):
                doc = manifest()
                api = route(doc, source, "live_api")
                api["required_acquisition_evidence"].append(copy.deepcopy(decision))
                self.assertIn("BAD_SPECIAL_STATUS", validate(doc).codes)
                self.assertIn("live_api/download_rate_limits", route_blocker_ids(doc, source))
        doc = manifest()
        bulk(doc)["distribution_routes"][0] = dict(copy.deepcopy(decision), route_id="x")
        self.assertIn("MISPLACED_STATUS", validate(doc).codes)
        doc = manifest()
        other = evidence_item(doc, "pinned_artifact_location")
        other.clear()
        other.update(copy.deepcopy(decision), item="pinned_artifact_location")
        self.assertIn("BAD_SPECIAL_STATUS", validate(doc).codes)
        self.assertIn("bulk_extract/pinned_artifact_location", route_blocker_ids(doc))

    def test_the_decision_does_not_clear_other_unverified_evidence(self):
        doc = manifest()
        bulk(doc)["required_acquisition_evidence"].append({"item": "another_unverified_fact", "status": "UNVERIFIED", "next_step": "x"})
        self.assertIn("bulk_extract/another_unverified_fact", route_blocker_ids(doc))
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)
        for status in ("PROPOSED", "PENDING_DECISION", "NONE_OBSERVED"):
            doc = manifest()
            bulk(doc)["required_acquisition_evidence"].append({"item": "another_fact", "status": status, "next_step": "x"})
            self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state, status)

    def test_other_routes_and_sources_gain_no_exemption_for_their_own_unverified_items(self):
        before = {source: [b.identifier for b in item.route_blockers] for source, item in vm.compute_readiness(manifest()).items()}
        for source in OTHERS:
            self.assertTrue(before[source], source)
            self.assertFalse(any(name.endswith("download_rate_limits") for name in before[source]), source)
        doc = manifest()
        unverified = [i for i in bulk(doc, "orcid")["required_acquisition_evidence"] if i["status"] == "UNVERIFIED"]
        self.assertTrue(unverified)
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["orcid"].state)

    def test_a_decided_status_is_not_a_factual_clearance_for_required_evidence(self):
        doc = manifest()
        item = evidence_item(doc, "pinned_artifact_location")
        item.clear()
        item.update(item="pinned_artifact_location", status="DECIDED", evidence=dict(support.GATE_EVIDENCE))
        self.assertIn("bulk_extract/pinned_artifact_location", route_blocker_ids(doc))

    def test_downloader_gate_reports_the_rate_item_when_the_decision_is_altered(self):
        doc = manifest()
        evidence_item(doc, "download_rate_limits")["evidence"]["sha256"] = "0" * 64
        text = yaml.safe_dump(doc)
        gates = acquire.evaluate_gates(text, support.REPO_ROOT, REAL_ORDER)
        self.assertIsNotNone(gates["invalid"])  # a structural failure refuses before any plan


class LicensingReview(unittest.TestCase):
    def test_the_requirement_was_renamed_and_holds_a_source_linked_review(self):
        doc = manifest()
        names = [item["item"] for item in bulk(doc)["required_acquisition_evidence"]]
        self.assertNotIn("dblp_copyright_page_text", names)
        self.assertIn("dblp_licensing_review", names)
        text = (support.REPO_ROOT / "datasets" / "dataset-manifest.yaml").read_text(encoding="utf-8")
        self.assertNotIn("item: dblp_copyright_page_text", text)
        item = evidence_item(doc, "dblp_licensing_review")
        self.assertEqual("OBSERVED_DOCUMENTED", item["status"])
        self.assertEqual("https://dblp.org/db/about/copyright.html", item["page_url"])
        self.assertEqual("is released under the CC0 1.0 Public Domain Dedication license.", item["quote"])
        self.assertEqual("SUPPLIED_SUMMARY", item["evidence"]["evidence_kind"])
        self.assertEqual("agent_tool", item["evidence"]["reader"]["kind"])
        self.assertIn("ChatGPT", item["evidence"]["reader"]["identity"])
        self.assertIs(False, item["evidence"]["reader"]["read_by_human"])
        self.assertIs(False, item["evidence"]["reader"]["read_by_claude"])
        summary = item["statement"]
        for phrase in ("XML and other export formats", "ODC-BY", "errors and omissions", "third-party"):
            self.assertIn(phrase, summary)
        for phrase in ("Not a full page capture", "No local fetch", "no human read", "no legal conclusion"):
            self.assertIn(phrase, item["limitations"])
        self.assertEqual("docs/agent-runs/phase-03/phase-3e-supplement/01-supplied-external-research-addendum.md", item["evidence"]["path"])

    def test_a_hollow_or_misattributed_review_is_rejected(self):
        for label, mutate in (
            ("paraphrased excerpt", lambda i: i.__setitem__("quote", "DBLP is CC0.")),
            ("wrong page", lambda i: i.__setitem__("page_url", "https://dblp.org/xml/")),
            ("no limitations", lambda i: i.pop("limitations")),
            ("no summary", lambda i: i.pop("statement")),
            ("no evidence kind", lambda i: i["evidence"].pop("evidence_kind")),
            ("body-like kind", lambda i: i["evidence"].__setitem__("evidence_kind", "LOCALLY_ACQUIRED_BYTES")),
            ("no reader", lambda i: i["evidence"].pop("reader")),
        ):
            with self.subTest(label):
                doc = manifest()
                mutate(evidence_item(doc, "dblp_licensing_review"))
                self.assertTrue(validate(doc).codes & {"BAD_LICENSING_REVIEW", "BAD_EVIDENCE_KIND", "BAD_READER"}, label)

    def test_an_unverified_review_still_blocks(self):
        doc = manifest()
        item = evidence_item(doc, "dblp_licensing_review")
        item.clear()
        item.update(item="dblp_licensing_review", status="UNVERIFIED", next_step="read the page")
        self.assertIn("bulk_extract/dblp_licensing_review", route_blocker_ids(doc))

    def test_the_privacy_page_stays_an_abridged_non_binding_summary_and_the_question_stays_decided(self):
        entry = manifest()["datasets"]["dblp"]
        privacy = [p for p in entry["privacy"] if p["status"] == "OBSERVED_DOCUMENTED"][0]
        self.assertIn("abridged, legally non-binding", privacy["statement"])
        question = entry["license_or_reuse_terms"]["unresolved_questions"][0]
        self.assertEqual("DECIDED", question["status"])
        self.assertIn("dblp_licensing_review", question["residual_gap"])
        self.assertNotIn("dblp_copyright_page_text", question["residual_gap"])


class ReaderAndEvidenceKind(unittest.TestCase):
    def documented(self, doc):
        found = []

        def visit(node):
            if isinstance(node, dict):
                if node.get("verification") == vm.DOCUMENTED_VERIFICATION:
                    found.append(node)
                for child in node.values():
                    visit(child)
            elif isinstance(node, list):
                for child in node:
                    visit(child)

        visit(doc)
        return found

    def test_every_recorded_documentation_read_names_an_agent_reader_and_never_a_human(self):
        records = self.documented(manifest())
        self.assertGreaterEqual(len(records), 7)
        for record in records:
            self.assertEqual("agent_tool", record["reader"]["kind"], record["path"])
            self.assertIn("ChatGPT", record["reader"]["identity"])
            self.assertIs(False, record["reader"]["read_by_human"])
            self.assertIs(False, record["reader"]["read_by_claude"])
            self.assertEqual("SUPPLIED_SUMMARY", record["evidence_kind"])

    def test_reader_fields_are_required_and_checked(self):
        cases = {
            "reader removed": lambda r: r.pop("reader"),
            "reader not a mapping": lambda r: r.__setitem__("reader", "ChatGPT"),
            "unknown reader kind": lambda r: r["reader"].__setitem__("kind", "robot"),
            "identity blank": lambda r: r["reader"].__setitem__("identity", " "),
            "identity missing": lambda r: r["reader"].pop("identity"),
            "claude flag missing": lambda r: r["reader"].pop("read_by_claude"),
            "claude flag not a bool": lambda r: r["reader"].__setitem__("read_by_claude", "no"),
            "agent recorded as a human read": lambda r: r["reader"].__setitem__("read_by_human", True),
            "human reader without a human read": lambda r: r["reader"].update(kind="human", read_by_human=False),
            "extra reader field": lambda r: r["reader"].__setitem__("trust", "high"),
        }
        for label, mutate in cases.items():
            with self.subTest(label):
                doc = manifest()
                mutate(self.documented(doc)[0])
                self.assertIn("BAD_READER", validate(doc).codes, label)

    def test_a_human_reader_is_accepted_only_when_recorded_as_a_human_read(self):
        doc = manifest()
        record = self.documented(doc)[0]
        record["reader"] = {"kind": "human", "identity": "a named person", "read_by_claude": False, "read_by_human": True}
        self.assertEqual([], validate(doc).issues)

    def test_evidence_kind_vocabulary_is_enforced(self):
        for label, mutate, code in (
            ("unknown kind", lambda r: r.__setitem__("evidence_kind", "VIBES"), "BAD_EVIDENCE_KIND"),
            ("missing kind", lambda r: r.pop("evidence_kind"), "BAD_EVIDENCE_KIND"),
            ("http kind on a documentation read", lambda r: r.__setitem__("evidence_kind", "HTTP_METADATA"), "BAD_EVIDENCE_KIND"),
            ("local bytes kind on a documentation read", lambda r: r.__setitem__("evidence_kind", "LOCALLY_ACQUIRED_BYTES"), "BAD_EVIDENCE_KIND"),
        ):
            with self.subTest(label):
                doc = manifest()
                mutate(self.documented(doc)[0])
                self.assertIn(code, validate(doc).codes, label)
        self.assertEqual(
            {"SUPPLIED_SUMMARY", "EXTRACTED_PAGE_TEXT", "HTTP_METADATA", "LOCALLY_ACQUIRED_BYTES"}, set(vm.EVIDENCE_KINDS)
        )

    def test_a_reader_or_kind_on_the_wrong_verification_is_rejected(self):
        doc = manifest()
        evidence = shared(doc, "SP-EXECUTION-PATH")["evidence"]
        evidence["reader"] = {"kind": "agent_tool", "identity": "x", "read_by_claude": False, "read_by_human": False}
        self.assertIn("BAD_READER", validate(doc).codes)
        doc = manifest()
        shared(doc, "SP-EXECUTION-PATH")["evidence"]["evidence_kind"] = "SUPPLIED_SUMMARY"
        self.assertIn("BAD_EVIDENCE_KIND", validate(doc).codes)

    def test_supplied_sidecar_text_is_recorded_additively_and_not_as_a_local_capture(self):
        doc = manifest()
        item = next(
            entry
            for entry in doc["datasets"]["dblp"]["integrity"]["published_source_metadata"]
            if entry.get("kind") == "MD5" and entry.get("value") == "96e4283e71886dec2173718957293648"
        )
        extra = item["additional_evidence"][0]
        self.assertEqual("SUPPLIED_SUMMARY", extra["evidence_kind"])
        self.assertIn("web extraction tool", extra["reader"]["identity"])
        self.assertIn("not a local curl capture", item["source_attribution"])


def head_metadata(doc, route_id):
    return distribution(doc, route_id)["http_metadata"]


class HttpMetadataObservations(unittest.TestCase):
    def test_both_dtd_routes_record_head_metadata_only(self):
        doc = manifest()
        dtd = distribution(doc, "dblp-dtd")
        sidecar = distribution(doc, "dblp-dtd-md5-sidecar")
        for item in (dtd, sidecar):
            self.assertEqual("OBSERVED_HTTP_METADATA", item["status"])
            self.assertEqual("RECORDED_HTTP_HEAD_OBSERVATION", item["evidence"]["verification"])
            self.assertEqual("HTTP_METADATA", item["evidence"]["evidence_kind"])
            meta = item["http_metadata"]
            self.assertEqual(("HEAD", 200, 0), (meta["method"], meta["http_status"], meta["exit_code"]))
            self.assertEqual((False, False, False), (meta["redirects_followed"], meta["body_verified"], meta["checksum_verified"]))
        self.assertEqual("2026-11-02T01:17:53Z", head_metadata(doc, "dblp-dtd")["observed_at_utc"])
        self.assertEqual("2026-11-02T01:17:54Z", head_metadata(doc, "dblp-dtd-md5-sidecar")["observed_at_utc"])
        self.assertEqual(13134, head_metadata(doc, "dblp-dtd")["observed_headers"]["content-length"])
        self.assertEqual('"334e-5ff31445d5140"', head_metadata(doc, "dblp-dtd")["observed_headers"]["etag"])
        self.assertEqual(["content-length", "etag"], head_metadata(doc, "dblp-dtd-md5-sidecar")["absent_headers"])
        self.assertNotIn("content-length", head_metadata(doc, "dblp-dtd-md5-sidecar")["observed_headers"])
        self.assertIn("does NOT show the two bodies are identical", head_metadata(doc, "dblp-dtd")["does_not_establish"])
        self.assertIn("NO Content-Length and NO ETag", head_metadata(doc, "dblp-dtd-md5-sidecar")["does_not_establish"])
        self.assertIn("96e4283e71886dec2173718957293648", head_metadata(doc, "dblp-dtd-md5-sidecar")["does_not_establish"])

    def test_every_archived_file_digest_matches_the_file(self):
        doc = manifest()
        for route_id in ("dblp-dtd", "dblp-dtd-md5-sidecar"):
            for artifact in head_metadata(doc, route_id)["artifacts"]:
                self.assertEqual(sha256_of(artifact["path"]), artifact["sha256"], artifact["path"])

    def test_the_recorded_header_values_agree_with_the_archived_header_files(self):
        base = support.REPO_ROOT / "docs/agent-runs/phase-03/phase-3e-supplement/head-check"
        dtd = (base / "dtd.headers.redacted.txt").read_text(encoding="utf-8")
        self.assertIn("Content-Length: 13134", dtd)
        self.assertIn('ETag: "334e-5ff31445d5140"', dtd)
        md5 = (base / "dtd-md5.headers.redacted.txt").read_text(encoding="utf-8")
        self.assertNotIn("Content-Length", md5)
        self.assertNotIn("ETag", md5)
        self.assertEqual(2, md5.count("Set-Cookie"))
        self.assertEqual(2, md5.count("[REDACTED-by-orchestrator]"))

    def test_alterations_are_rejected_and_the_route_is_unresolved_again(self):
        cases = {
            "status not 200": lambda d: head_metadata(d, "dblp-dtd").__setitem__("http_status", 404),
            "status as a string": lambda d: head_metadata(d, "dblp-dtd").__setitem__("http_status", "200"),
            "exit code": lambda d: head_metadata(d, "dblp-dtd").__setitem__("exit_code", 1),
            "method GET": lambda d: head_metadata(d, "dblp-dtd").__setitem__("method", "GET"),
            "other url": lambda d: head_metadata(d, "dblp-dtd").__setitem__("url", "https://example.invalid/x.dtd"),
            "value changed": lambda d: distribution(d, "dblp-dtd").__setitem__("value", "https://example.invalid/x.dtd"),
            "time shape": lambda d: head_metadata(d, "dblp-dtd").__setitem__("observed_at_utc", "yesterday"),
            "redirect followed": lambda d: head_metadata(d, "dblp-dtd").__setitem__("redirects_followed", True),
            "body claimed verified": lambda d: head_metadata(d, "dblp-dtd").__setitem__("body_verified", True),
            "sidecar checksum claimed verified": lambda d: head_metadata(d, "dblp-dtd-md5-sidecar").__setitem__("checksum_verified", True),
            "length conflicts with the pinned size": lambda d: head_metadata(d, "dblp-dtd")["observed_headers"].__setitem__("content-length", 13135),
            "sidecar length above its cap": lambda d: head_metadata(d, "dblp-dtd-md5-sidecar")["observed_headers"].__setitem__("content-length", 4096),
            "artifact digest altered": lambda d: head_metadata(d, "dblp-dtd")["artifacts"][1].__setitem__("sha256", "0" * 64),
            "artifact outside the head-check directory": lambda d: head_metadata(d, "dblp-dtd")["artifacts"][0].__setitem__("path", "docs/agent-runs/phase-03/phase-3e/00-work-order.txt"),
            "artifacts removed": lambda d: head_metadata(d, "dblp-dtd").pop("artifacts"),
            "limits statement removed": lambda d: head_metadata(d, "dblp-dtd").pop("does_not_establish"),
            "wrong verification": lambda d: distribution(d, "dblp-dtd")["evidence"].__setitem__("verification", "RECORDED_DOCUMENTATION_READ"),
            "wrong evidence kind": lambda d: distribution(d, "dblp-dtd")["evidence"].__setitem__("evidence_kind", "SUPPLIED_SUMMARY"),
            "unknown key": lambda d: distribution(d, "dblp-dtd").__setitem__("downloaded_bytes", 13134),
        }
        for label, mutate in cases.items():
            with self.subTest(label):
                doc = manifest()
                mutate(doc)
                route_id = "dblp-dtd-md5-sidecar" if "sidecar" in label else "dblp-dtd"
                problems = vm.http_metadata_problems(doc, "dblp", "bulk_extract", bulk(doc), distribution(doc, route_id))
                self.assertTrue(problems, label)
                self.assertIn("BAD_SPECIAL_STATUS", validate(doc).codes, label)
                self.assertIn(f"bulk_extract/{route_id}", route_blocker_ids(doc), label)
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state, label)

    def test_the_status_is_rejected_on_other_routes_sources_and_modes(self):
        template = distribution(manifest(), "dblp-dtd")
        for route_id in ("dblp-drops-pinned-gzip", "dblp-drops-md5-sidecar"):
            with self.subTest(route_id=route_id):
                doc = manifest()
                distribution(doc, route_id).update(status="OBSERVED_HTTP_METADATA", evidence=copy.deepcopy(template["evidence"]), http_metadata=copy.deepcopy(template["http_metadata"]))
                self.assertIn("BAD_SPECIAL_STATUS", validate(doc).codes)
        for source in OTHERS:
            with self.subTest(source=source):
                doc = manifest()
                bulk(doc, source)["distribution_routes"][0] = copy.deepcopy(template)
                result = validate(doc)
                self.assertIn("MISPLACED_STATUS", result.codes)
                self.assertTrue(any("distribution_routes" in i.path for i in result.issues))
                self.assertEqual("BLOCKED", result.readiness[source].state)
        doc = manifest()
        route(doc, "crossref", "live_api")["distribution_routes"].append(copy.deepcopy(template))
        self.assertIn("MISPLACED_STATUS", validate(doc).codes)

    def test_the_status_cannot_be_used_where_it_was_not_granted_as_evidence_or_a_fact(self):
        doc = manifest()
        entry = doc["datasets"]["dblp"]["documented_upstream_release"]["release_id"]
        entry["status"] = "OBSERVED_HTTP_METADATA"
        self.assertIn("MISPLACED_STATUS", validate(doc).codes)
        doc = manifest()
        doc["datasets"]["dblp"]["schema_version"]["status"] = "PROJECT_RISK_DECISION"
        self.assertIn("MISPLACED_STATUS", validate(doc).codes)

    def test_http_verification_and_local_bytes_kind_cannot_be_borrowed(self):
        doc = manifest()
        shared(doc, "SP-EXECUTION-PATH")["evidence"]["verification"] = "RECORDED_HTTP_HEAD_OBSERVATION"
        self.assertIn("BAD_EVIDENCE_KIND", validate(doc).codes)
        doc = manifest()
        distribution(doc, "dblp-dtd")["evidence"]["evidence_kind"] = "LOCALLY_ACQUIRED_BYTES"
        self.assertIn("BAD_EVIDENCE_KIND", validate(doc).codes)


class MachineReadableScope(unittest.TestCase):
    def test_scoped_records_do_not_authorize_the_other_sources_even_when_everything_else_is_stubbed_clear(self):
        doc = support.stub_every_readiness_input(manifest())
        for identifier in SCOPED:
            shared(doc, identifier)["scope"] = {"sources": ["dblp"], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]}
        result = validate_stubbed(doc)
        self.assertEqual("READY", result.readiness["dblp"].state)
        for source in OTHERS:
            with self.subTest(source=source):
                self.assertEqual("BLOCKED", result.readiness[source].state)
                names = [item.identifier for item in result.readiness[source].blockers if item.kind == "SHARED_PREREQUISITE"]
                for identifier in SCOPED:
                    self.assertIn(identifier, names)

    def test_a_satisfied_authorization_record_without_scope_is_rejected_and_covers_nothing(self):
        for identifier in SCOPED:
            with self.subTest(identifier=identifier):
                doc = manifest()
                shared(doc, identifier).pop("scope")
                result = validate(doc)
                self.assertIn("MISSING_SCOPE", result.codes)
                self.assertIn(identifier, source_blocker_ids(doc, "dblp"))
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)

    def test_route_and_destination_scope_are_enforced_for_dblp_itself(self):
        for label, scope in (
            ("another route", {"sources": ["dblp"], "routes": ["live_api"], "destination_kinds": ["LOCAL_CACHE"]}),
            ("another destination", {"sources": ["dblp"], "routes": ["bulk_extract"], "destination_kinds": ["S3"]}),
        ):
            with self.subTest(label):
                doc = manifest()
                shared(doc, "SP-EXECUTION-PATH")["scope"] = scope
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)
                self.assertIn("bulk_extract/SP-EXECUTION-PATH", route_blocker_ids(doc))

    def test_a_scope_that_excludes_dblp_blocks_dblp(self):
        doc = manifest()
        shared(doc, "SP-PERSONAL-DATA-POSITION")["scope"] = {"sources": ["openalex"], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]}
        self.assertIn("SP-PERSONAL-DATA-POSITION", source_blocker_ids(doc, "dblp"))

    def test_malformed_scopes_fail_structurally_and_cover_nothing(self):
        cases = {
            "not a mapping": "dblp",
            "empty sources": {"sources": [], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]},
            "unknown source": {"sources": ["arxiv"], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]},
            "unknown route": {"sources": ["dblp"], "routes": ["torrent"], "destination_kinds": ["LOCAL_CACHE"]},
            "unknown destination": {"sources": ["dblp"], "routes": ["bulk_extract"], "destination_kinds": ["TAPE"]},
            "missing key": {"sources": ["dblp"], "routes": ["bulk_extract"]},
            "extra key": {"sources": ["dblp"], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"], "everything": True},
            "scalar sources": {"sources": "dblp", "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]},
        }
        for label, scope in cases.items():
            with self.subTest(label):
                doc = manifest()
                shared(doc, "SP-EXECUTION-PATH")["scope"] = scope
                self.assertTrue(validate(doc).codes & {"BAD_SCOPE", "WRONG_TYPE", "UNKNOWN_KEY"}, label)
                covered = source_blocker_ids(doc, "dblp") + route_blocker_ids(doc)
                self.assertTrue(any(name.endswith("SP-EXECUTION-PATH") for name in covered), label)
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state, label)

    def test_scope_problem_unit_cases(self):
        item = {"id": "SP-EXECUTION-PATH", "scope": {"sources": ["dblp"], "routes": ["bulk_extract"], "destination_kinds": ["LOCAL_CACHE"]}}
        self.assertIsNone(vm.scope_problem(item, "dblp", "bulk_extract", "LOCAL_CACHE"))
        self.assertIsNotNone(vm.scope_problem(item, "openalex"))
        self.assertIsNotNone(vm.scope_problem(item, "dblp", "live_api"))
        self.assertIsNotNone(vm.scope_problem(item, "dblp", "bulk_extract", "S3"))
        self.assertIsNotNone(vm.scope_problem({"id": "SP-EXECUTION-PATH"}, "dblp"))
        self.assertIsNone(vm.scope_problem({"id": "SP-RAW-BUCKET"}, "openalex"))
        self.assertIsNotNone(vm.scope_problem("not a mapping", "dblp"))

    def test_an_unscoped_non_authorization_record_still_applies_everywhere(self):
        doc = manifest()
        self.assertNotIn("scope", shared(doc, "SP-LOCAL-CACHE-IGNORE-RULE"))
        self.assertNotIn("SP-LOCAL-CACHE-IGNORE-RULE", source_blocker_ids(doc, "openalex"))


def run_planner(argv):
    out, err = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        code = planner.main(argv)
    return code, out.getvalue(), err.getvalue()


class PlannerStates(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="planner-supplement-"))
        self.addCleanup(shutil.rmtree, self.tmp, ignore_errors=True)

    def plan(self, doc):
        path = self.tmp / "manifest.yaml"
        path.write_text(yaml.safe_dump(doc), encoding="utf-8")
        return run_planner(["--manifest", str(path), "--source", "dblp", "--mode", "bulk_extract"])

    def test_the_real_state_is_reported_as_implemented_code_a_consumed_order_and_computed_blocked(self):
        # Post-closure truth: code present, order CONSUMED, current-order prerequisite OPEN, route BLOCKED, artifacts recorded.
        code, out, err = run_planner(["--source", "dblp", "--mode", "bulk_extract"])
        self.assertEqual(0, code, err)
        for text in (
            "Stage acquisition_execution: IMPLEMENTED",
            "Authorized limits this stage: network_requests=8 payload_bytes=1107094320",
            "HISTORICAL ceilings of the consumed Phase 3E authorization",
            "not reusable permission",
            "retrieval status: IMPLEMENTED",
            "downloader code: PRESENT at datasets/scripts/acquire_dblp.py",
            "execution order record: order_status CONSUMED",
            "current-order prerequisite SP-ACQUISITION-WORK-ORDER: OPEN",
            "acquired artifacts recorded: 4",
            "execution work order: NONE VALID",
            "computed route readiness: BLOCKED",
            "execution would be REFUSED before any network use",
            "a new human work order",
        ):
            self.assertIn(text, out)
        for stale in (
            "Acquisition execution: NOT IMPLEMENTED",
            "execution: NOT IMPLEMENTED",
            "separate execution work order is recorded",
            "NOT AUTHORIZED.",
            "execution work order: VALID",
            "computed route readiness: READY",
            "downloader execution gates: all CLEAR",
            "before the ONE execution",
        ):
            self.assertNotIn(stale, out)

    def test_code_present_but_not_authorized_is_reported_as_blocked(self):
        doc = manifest()
        bulk(doc)["retrieval"]["status"] = "CODE_PRESENT_NOT_AUTHORIZED"
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        code, out, err = self.plan(doc)
        self.assertEqual(0, code, err)
        self.assertIn("retrieval status: CODE_PRESENT_NOT_AUTHORIZED", out)
        self.assertIn("downloader code: PRESENT", out)
        self.assertIn("computed route readiness: BLOCKED", out)
        self.assertIn("execution would be REFUSED before any network use", out)
        self.assertIn("the dblp bulk_extract route is BLOCKED, not READY", out)
        self.assertNotIn("execution: NOT IMPLEMENTED", out)

    def test_a_missing_work_order_is_reported_even_when_the_route_is_ready(self):
        doc = manifest()
        bulk(doc)["retrieval"]["downloader_execute_command"] = "python3 -B datasets/scripts/acquire_dblp.py --execute --work-order datasets/acquisition-orders/missing.yaml"
        code, out, err = self.plan(doc)
        self.assertEqual(0, code, err)
        self.assertIn("computed route readiness: READY", out)
        self.assertIn("execution work order: NONE VALID", out)
        self.assertIn("not a regular file", out)
        self.assertNotIn("all CLEAR", out)

    def test_no_work_order_argument_is_reported_as_none_valid(self):
        doc = manifest()
        bulk(doc)["retrieval"]["downloader_execute_command"] = "python3 -B datasets/scripts/acquire_dblp.py --execute"
        code, out, err = self.plan(doc)
        self.assertEqual(0, code, err)
        self.assertIn("execution work order: NONE VALID", out)
        self.assertIn("no execution work-order record was supplied", out)

    def test_a_stage_that_is_not_implemented_is_printed_as_such(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"
        doc["stage"]["authorized_limits"] = {"network_requests": 0, "payload_bytes": 0}
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        # A stage that executed nothing has no source artifact, so the derived real subset cannot exist in it.
        doc["real_samples"] = []
        code, out, err = self.plan(doc)
        self.assertEqual(0, code, err)
        self.assertIn("Stage acquisition_execution: NOT_IMPLEMENTED", out)
        self.assertIn("network_requests=0 payload_bytes=0", out)
        self.assertIn("computed route readiness: BLOCKED", out)

    def test_a_route_without_downloader_code_says_so(self):
        code, out, err = run_planner(["--source", "openalex", "--mode", "bulk_extract"])
        self.assertEqual(0, code, err)
        self.assertIn("retrieval status: NOT_IMPLEMENTED", out)
        self.assertIn("downloader code: NOT IMPLEMENTED for this route", out)
        self.assertNotIn("work order: VALID", out)

    def test_execution_flags_are_still_refused_before_the_manifest_is_read(self):
        for flag in ("--execute", "--download", "--allow-download"):
            code, out, err = run_planner([flag, "--manifest", "/nonexistent/manifest.yaml"])
            self.assertEqual(4, code)
            self.assertEqual("", out)
            self.assertIn("acquisition execution is NOT IMPLEMENTED in this stage", err)


class DownloaderGatesOnTheRealManifest(unittest.TestCase):
    """Historical gates, on the PRE-CLOSURE state. Gate evaluation reads local files only. A temporary root holds a copy
    of the pre-closure order (status ISSUED, from PRE_CLOSURE_ORDER) and its evidence. The current state is tested in
    test_closure_regressions.py."""

    def setUp(self):
        self.root = Path(tempfile.mkdtemp(prefix="gates-supplement-"))
        self.addCleanup(shutil.rmtree, self.root, ignore_errors=True)
        (self.root / ".gitignore").write_text("/datasets/cache/\n", encoding="utf-8")
        for source, relative in ((PRE_CLOSURE_ORDER, REAL_ORDER), (EXECUTION_ORDER_EVIDENCE, EXECUTION_ORDER_EVIDENCE)):
            target = self.root / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(support.REPO_ROOT / source, target)
        self.text = yaml.safe_dump(support.pre_closure_manifest())

    def gates(self, text=None, order=REAL_ORDER):
        return acquire.evaluate_gates(text or self.text, self.root, order)

    def test_the_pre_closure_configuration_cleared_every_downloader_gate(self):
        gates = self.gates()
        self.assertEqual([], gates["reasons"])
        self.assertEqual("READY", gates["readiness"])
        self.assertEqual((4, 4, 1107094320), (gates["order"].max_head, gates["order"].max_get, gates["order"].max_body_bytes))

    def test_missing_or_invalid_authorization_blocks(self):
        self.assertTrue(any("no execution work-order record" in r for r in self.gates(order=None)["reasons"]))
        (self.root / REAL_ORDER).unlink()
        self.assertTrue(any("not a regular file" in r for r in self.gates()["reasons"]))

    def test_an_evidence_digest_mismatch_blocks(self):
        path = self.root / REAL_ORDER
        path.write_text(path.read_text(encoding="utf-8").replace(EXECUTION_ORDER_EVIDENCE_SHA, "a" * 64), encoding="utf-8")
        self.assertTrue(any("sha256 does not match" in r for r in self.gates()["reasons"]))
        shutil.copyfile(support.REPO_ROOT / PRE_CLOSURE_ORDER, path)
        (self.root / EXECUTION_ORDER_EVIDENCE).write_text("altered\n", encoding="utf-8")
        self.assertTrue(any("sha256 does not match" in r for r in self.gates()["reasons"]))

    def test_invalid_budgets_block(self):
        base = yaml.safe_load((support.REPO_ROOT / PRE_CLOSURE_ORDER).read_text(encoding="utf-8"))
        for key, value in (("max_head_requests", 5), ("max_get_requests", 5), ("max_body_bytes", 1107094321), ("max_head_requests", 0)):
            with self.subTest(key=key, value=value):
                doc = copy.deepcopy(base)
                doc["authorized"][key] = value
                (self.root / REAL_ORDER).write_text(yaml.safe_dump(doc), encoding="utf-8")
                reasons = self.gates()["reasons"]
                self.assertTrue(any(key in r for r in reasons), reasons)

    def test_unresolved_url_evidence_blocks_through_readiness(self):
        for route_id in ("dblp-dtd", "dblp-dtd-md5-sidecar"):
            with self.subTest(route_id=route_id):
                doc = manifest()
                item = distribution(doc, route_id)
                for key in ("http_metadata", "evidence", "value", "prior_status"):
                    item.pop(key)
                item.update(status="PROPOSED", next_step="a human records an observation")
                declared_blocked = doc["datasets"]["dblp"]["acquisition_readiness"]
                declared_blocked["declared"] = "BLOCKED"
                gates = self.gates(yaml.safe_dump(doc))
                self.assertEqual("BLOCKED", gates["readiness"])
                self.assertTrue(any("not READY" in r and route_id in r for r in gates["reasons"]), gates["reasons"])

    def test_unknown_rate_information_without_the_decision_blocks_the_downloader_gate(self):
        doc = manifest()
        item = evidence_item(doc, "download_rate_limits")
        item.clear()
        item.update(item="download_rate_limits", status="UNVERIFIED", next_step="GAP")
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        gates = self.gates(yaml.safe_dump(doc))
        self.assertEqual("BLOCKED", gates["readiness"])
        self.assertTrue(any("download_rate_limits" in r for r in gates["reasons"]), gates["reasons"])


class HttpTooManyRequestsStopsTheRun(unittest.TestCase):
    def stop_at(self, env, key, response):
        transport = env.good(**{key: response})
        acquisition = env.acquisition(transport)
        return transport, acquisition, acquisition.run()

    def test_a_429_on_the_dtd_get_fails_the_run_counts_the_request_and_keeps_earlier_evidence(self):
        env = Env(self)
        slow = lambda: FakeResponse(429, {"Retry-After": "120"}, [b"slow down"])
        transport, acquisition, record = self.stop_at(env, "get_dtd_2023_06_28", slow)
        self.assertEqual("FAILED", record["status"])
        self.assertEqual("HTTP_STATUS", record["failure"]["code"])
        self.assertIn("HTTP 429", record["failure"]["detail"])
        urls = [url for method, url in transport.calls if method == "GET"]
        self.assertEqual(1, urls.count(env.urls["dtd-2023-06-28"]))  # not retried
        self.assertNotIn(env.urls["gzip"], urls)  # nothing after the failure runs
        self.assertEqual(429, record["requests"][-1]["status"])
        self.assertEqual("HTTP_STATUS", record["requests"][-1]["outcome"])
        self.assertEqual(9, record["requests"][-1]["body_bytes_received"])
        self.assertEqual(len(transport.calls), len(record["requests"]))
        self.assertEqual(len(transport.calls), record["budget"]["head_attempted"] + record["budget"]["get_attempted"])
        self.assertEqual(1, len(env.records()))
        listing = env.listing()
        self.assertIn(env.names["gzip-md5-sidecar"], listing)  # earlier verified sidecars are preserved
        self.assertIn(env.names["dtd-md5-sidecar"], listing)
        self.assertNotIn(env.names["dtd-2023-06-28"], listing)
        self.assertEqual("FAKE_TRANSPORT_TEST_NOT_ACQUISITION_EVIDENCE", record["evidence_class"])

    def test_a_429_on_the_first_head_stops_everything_after_one_request(self):
        env = Env(self)
        transport, acquisition, record = self.stop_at(env, "head_gzip_md5_sidecar", lambda: FakeResponse(429, {}, []))
        self.assertEqual("HTTP_STATUS", record["failure"]["code"])
        self.assertEqual([("HEAD", env.urls["gzip-md5-sidecar"])], transport.calls)
        self.assertEqual(1, record["budget"]["head_attempted"])
        self.assertEqual(0, record["budget"]["get_attempted"])
        self.assertEqual(1, len(env.records()))

    def test_a_429_on_the_large_gzip_get_keeps_the_dtd_and_writes_no_part(self):
        env = Env(self)
        transport, acquisition, record = self.stop_at(env, "get_gzip", lambda: FakeResponse(429, {"Retry-After": "5"}, [b"x" * 50]))
        self.assertEqual("HTTP_STATUS", record["failure"]["code"])
        self.assertEqual(1, [u for m, u in transport.calls if m == "GET"].count(env.urls["gzip"]))
        self.assertIn(env.names["dtd-2023-06-28"], env.listing())
        self.assertNotIn(env.names["gzip"] + ".part", env.listing())
        self.assertEqual(50, record["requests"][-1]["body_bytes_received"])

    def test_a_429_through_main_exits_five_and_names_the_failure(self):
        env = Env(self)
        ready_manifest(env)
        write_order(env)
        transport = env.good(get_dtd_2023_06_28=lambda: FakeResponse(429, {}, [b"no"]))
        err = io.StringIO()
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(err):
            code = acquire.main(
                ["--manifest", str(env.tmp / "ready-manifest.yaml"), "--execute", "--work-order", "datasets/acquisition-orders/dblp-test-order.yaml"],
                repo_root=env.tmp,
                transport_factory=lambda: transport,
                path_exists=support.stub_path_exists,
                clock=env.clock,
            )
        self.assertEqual(5, code)
        self.assertIn("HTTP_STATUS", err.getvalue())
        self.assertIn("HTTP 429", err.getvalue())
        self.assertEqual(1, len(env.records()))


class SidecarResponseShapes(unittest.TestCase):
    """The analysed 2026-11-02 sidecar HEAD shape: 200, text/plain, no Content-Length, no ETag, Set-Cookie."""

    def test_a_sidecar_without_length_or_etag_and_with_cookies_is_accepted(self):
        env = Env(self)
        cookies = {"Content-Type": "text/plain; charset=us-ascii", "Cache-Control": "no-cache, private", "Set-Cookie": "XSRF-TOKEN=x; secure"}
        transport = env.good(
            head_gzip_md5_sidecar=lambda: FakeResponse(200, dict(cookies), []),
            head_dtd_md5_sidecar=lambda: FakeResponse(200, dict(cookies), []),
        )
        record = env.acquisition(transport).run()
        self.assertEqual("COMPLETE", record["status"], record["failure"])
        self.assertEqual(8, len(record["requests"]))
        heads = [r for r in record["requests"] if r["method"] == "HEAD" and r["object_id"].endswith("sidecar")]
        self.assertEqual([None, None], [r["content_length_header"] for r in heads])
        self.assertEqual([None, None], [r["etag_seen"] for r in heads])

    def test_a_sidecar_get_without_a_declared_length_completes_when_its_end_arrives(self):
        env = Env(self)
        transport = env.good(
            get_dtd_md5_sidecar=respond(sidecar(env.dtd, env.names["dtd-2023-06-28"]), length=False),
            get_gzip_md5_sidecar=respond(sidecar(env.gz, env.names["gzip"]), length=False),
        )
        record = env.acquisition(transport).run()
        self.assertEqual("COMPLETE", record["status"], record["failure"])


if __name__ == "__main__":
    unittest.main()
