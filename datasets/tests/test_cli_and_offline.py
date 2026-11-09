"""Exit codes, planner refusal, and proof that the scripts cannot reach the network."""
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


def run(script, *args):
    environment = dict(os.environ, PYTHONDONTWRITEBYTECODE="1")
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
# private DBLP export read cached or tracked files only and hold no network or process import.
VENUE_YEAR_CORE = "capture_openalex_venue_year.py"
VENUE_YEAR_TRANSPORT = "openalex_venue_year_transport.py"
VENUE_YEAR_OFFLINE = ("finalize_openalex_venue_year.py", "export_dblp_private_reserialized.py")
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
    ] + [support.SCRIPTS_DIR / name for name in RAW_EVIDENCE_TOOLS + ORCID_WORKS_OFFLINE + ORCID_ANCHOR_OFFLINE + VENUE_YEAR_OFFLINE]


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
