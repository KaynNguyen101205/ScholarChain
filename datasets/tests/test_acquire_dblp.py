"""Phase 3D: the bounded DBLP downloader, tested with an injected fake transport only.

No test builds or calls the real transport, opens a socket, or writes outside a temporary
directory. Every digest and size in a result record comes from fake bytes, and the record says so.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import contextlib
import hashlib
import io
import itertools
import os
import sys
import tempfile
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import manifest, route, validate, vm

import acquire_dblp as acquire
import plan_acquisition as planner

from test_cli_and_offline import PLANNER, REFUSAL_FLAGS, run

yaml = vm.yaml
FAKE_GZ = bytes(range(256)) * 20
FAKE_DTD = b"<!-- fake dtd for a test -->\n" * 12
FAKE_ETAG = '"fake-etag-1"'
ORDER_REL = "datasets/acquisition-orders/dblp-test-order.yaml"
EVIDENCE_REL = "docs/agent-runs/phase-03/phase-3z-test/execution-order.txt"


def md5(data):
    return hashlib.md5(data, usedforsecurity=False).hexdigest()


def sidecar(data, name):
    return f"{md5(data)}  {name}\n".encode("ascii")


class FakeResponse:
    """Serves bytes only through read(n), never more than n, and records every request size."""

    def __init__(self, status=200, headers=None, chunks=(), fail_after=False, on_chunk=None, fail_with=None):
        self.status = status
        self.headers = dict(headers or {})
        self._chunks = [bytes(chunk) for chunk in chunks]
        self._fail = fail_with if fail_with is not None else (ConnectionError("simulated reset") if fail_after else None)
        self._on_chunk = on_chunk
        self._index = 0
        self.closed = False
        self.read_sizes = []
        self.bytes_returned = 0

    def read(self, size):
        self.read_sizes.append(size)
        if self._chunks:
            if self._on_chunk:
                self._on_chunk(self._index)
            self._index += 1
            head = self._chunks[0]
            piece, rest = head[:size], head[size:]
            if rest:
                self._chunks[0] = rest
            else:
                self._chunks.pop(0)
            self.bytes_returned += len(piece)
            return piece
        if self._fail is not None:
            raise self._fail
        return b""

    def close(self):
        self.closed = True


class FakeTransport:
    """Serves canned responses. Anything not listed raises, like an unreachable host."""

    def __init__(self, responses):
        self.responses = dict(responses)
        self.calls = []

    def request(self, method, url, timeout):
        self.calls.append((method, url))
        self.last = self.responses[(method, url)]()
        return self.last

    @property
    def closed_last(self):
        return self.last.closed


def assert_clamped(test, response, allowance, piece=1000):
    """Every read asked for exactly the allowance still left, and no read followed exhaustion."""
    left = allowance
    for size in response.read_sizes:
        test.assertEqual(left, size)
        left -= min(size, piece)
    test.assertEqual(0, left)


def pieces(data, size=1000):
    return [data[i : i + size] for i in range(0, len(data), size)] or [b""]


def respond(data=b"", status=200, etag=None, length=True, chunk=1000, **extra):
    headers = {}
    if length is True:
        headers["Content-Length"] = str(len(data))
    elif length is not False:
        headers["Content-Length"] = str(length)
    if etag:
        headers["ETag"] = etag
    return lambda: FakeResponse(status, headers, pieces(data, chunk) if data else [], **extra)


def head(length, etag=None, status=200):
    headers = {"Content-Length": str(length)}
    if etag:
        headers["ETag"] = etag
    return lambda: FakeResponse(status, headers, [])


class Env:
    """A temporary repository root, a fake-bytes profile, and the standard good responses."""

    def __init__(self, test, gz=FAKE_GZ, dtd=FAKE_DTD):
        self.gz, self.dtd = gz, dtd
        self.tmp = Path(tempfile.mkdtemp(prefix="dblp-acquire-test-"))
        test.addCleanup(self.cleanup)
        (self.tmp / ".gitignore").write_text("/datasets/cache/\n", encoding="utf-8")
        doc = manifest()
        objects = route(doc, "dblp", "bulk_extract")["proposed_first_execution_profile"]["fixed_objects"]
        objects[0].update(expected_size_bytes=len(gz), expected_md5=md5(gz), expected_etag=FAKE_ETAG)
        objects[2].update(expected_size_bytes=len(dtd), reported_md5=md5(dtd))
        self.doc = doc
        self.profile = acquire.load_profile(doc)
        self.urls = {item.id: item.url for item in self.profile.objects}
        self.names = {item.id: item.filename for item in self.profile.objects}
        self.dest = self.tmp / self.profile.destination
        self.order = acquire.WorkOrder("test-order", 4, 4, 5_000_000, EVIDENCE_REL, "0" * 64)
        self.ticks = itertools.count()

    def cleanup(self):
        import shutil

        shutil.rmtree(self.tmp, ignore_errors=True)

    def clock(self):
        return datetime(2030, 1, 1, tzinfo=timezone.utc) + timedelta(seconds=next(self.ticks))

    def good(self, **override):
        u, n = self.urls, self.names
        table = {
            ("HEAD", u["gzip-md5-sidecar"]): head(len(sidecar(self.gz, n["gzip"]))),
            ("HEAD", u["dtd-md5-sidecar"]): head(len(sidecar(self.dtd, n["dtd-2023-06-28"]))),
            ("GET", u["gzip-md5-sidecar"]): respond(sidecar(self.gz, n["gzip"])),
            ("GET", u["dtd-md5-sidecar"]): respond(sidecar(self.dtd, n["dtd-2023-06-28"])),
            ("HEAD", u["gzip"]): head(len(self.gz), FAKE_ETAG),
            ("HEAD", u["dtd-2023-06-28"]): head(len(self.dtd), '"fake-dtd-etag"'),
            ("GET", u["dtd-2023-06-28"]): respond(self.dtd, etag='"fake-dtd-etag"'),
            ("GET", u["gzip"]): respond(self.gz, etag=FAKE_ETAG),
        }
        for key, value in override.items():
            method, object_id = key.split("_", 1)
            table[(method.upper(), u[object_id.replace("_", "-")])] = value
        return FakeTransport(table)

    def acquisition(self, transport, order=None):
        return acquire.Acquisition(self.profile, order or self.order, transport, self.dest, clock=self.clock)

    def acquisition_with(self, transport, random_source):
        return acquire.Acquisition(self.profile, self.order, transport, self.dest, clock=self.clock, random_source=random_source)

    def listing(self):
        return sorted(p.name for p in self.dest.iterdir()) if self.dest.exists() else []

    def records(self):
        return sorted(self.dest.glob("acquisition-result-*.json"))


def without_records(names):
    return [name for name in names if not name.startswith("acquisition-result-")]


class DefaultAndRefusal(unittest.TestCase):
    def test_default_is_a_dry_run_that_never_builds_a_transport_or_writes(self):
        env = Env(self)
        factory = mock.Mock(side_effect=AssertionError("transport built"))
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = acquire.main([], repo_root=env.tmp, transport_factory=factory)
        self.assertEqual(0, code)
        factory.assert_not_called()
        text = out.getvalue()
        self.assertIn("DRY RUN", text)
        self.assertIn("NOT GRANTED", text)
        self.assertIn("Execution would be REFUSED before any network use", text)
        self.assertIn("datasets/cache/dblp/2026-10-03/", text)
        self.assertIn("at most 4 HEAD and 4 GET", text)
        self.assertEqual([".gitignore"], sorted(p.name for p in env.tmp.iterdir()))

    def test_default_with_the_real_manifest_prints_the_fixed_objects_and_refusal_reasons(self):
        result = run(str(support.SCRIPTS_DIR / "acquire_dblp.py"))
        self.assertEqual(0, result.returncode, result.stderr)
        for text in (
            "dblp-2026-10-03.xml.gz.md5",
            "dblp-2023-06-28.dtd.md5",
            "Route readiness: BLOCKED",
            "no execution work-order record was supplied",
        ):
            self.assertIn(text, result.stdout)
        # After the Phase 3E closure the reopened SP-ACQUISITION-WORK-ORDER blocks the route, and a bare run says so.
        self.assertIn("SP-ACQUISITION-WORK-ORDER", result.stdout)
        self.assertNotIn("bulk_extract/download_rate_limits", result.stdout)
        # Phase 3E recorded positive stage limits, so that reason no longer applies.
        self.assertNotIn("stage.authorized_limits are not positive", result.stdout)

    def test_execution_is_refused_today_before_any_transport(self):
        env = Env(self)
        factory = mock.Mock(side_effect=AssertionError("transport built"))
        err = io.StringIO()
        with contextlib.redirect_stderr(err):
            code = acquire.main(["--execute"], repo_root=env.tmp, transport_factory=factory)
        self.assertEqual(4, code)
        factory.assert_not_called()
        self.assertIn("REFUSED", err.getvalue())
        self.assertIn("No network request was made", err.getvalue())

    def test_a_valid_work_order_cannot_make_a_blocked_route_run(self):
        env = Env(self)
        # The real manifest with only the pre-supplement retrieval state restored. The Env profile holds fake
        # sizes that would (rightly) conflict with the recorded DTD HEAD length, so it is not used here.
        blocked_doc = manifest()
        route(blocked_doc, "dblp", "bulk_extract")["retrieval"]["status"] = "CODE_PRESENT_NOT_AUTHORIZED"
        blocked_doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        manifest_path = env.tmp / "blocked-manifest.yaml"
        manifest_path.write_text(yaml.safe_dump(blocked_doc), encoding="utf-8")
        write_order(env)
        factory = mock.Mock(side_effect=AssertionError("transport built"))
        with contextlib.redirect_stderr(io.StringIO()) as err:
            code = acquire.main(
                ["--manifest", str(manifest_path), "--execute", "--work-order", ORDER_REL],
                repo_root=env.tmp,
                transport_factory=factory,
            )
        self.assertEqual(4, code)
        factory.assert_not_called()
        self.assertIn("not READY", err.getvalue())

    def test_the_real_transport_module_is_never_loaded_by_refusals(self):
        env = Env(self)
        # Another test module may have imported the transport already, so start from a clean slate.
        with mock.patch.dict(sys.modules):
            sys.modules.pop("dblp_http_transport", None)
            with contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(4, acquire.main(["--execute"], repo_root=env.tmp))
            with mock.patch.object(acquire, "build_real_transport", side_effect=AssertionError("real transport")):
                with contextlib.redirect_stderr(io.StringIO()):
                    self.assertEqual(4, acquire.main(["--execute"], repo_root=env.tmp))
            self.assertNotIn("dblp_http_transport", sys.modules)

    def test_usage_errors(self):
        env = Env(self)
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(2, acquire.main(["--dry-run", "--execute"], repo_root=env.tmp))
            self.assertEqual(2, acquire.main(["--manifest", "/nonexistent/manifest.yaml"], repo_root=env.tmp))
            with self.assertRaises(SystemExit):
                acquire.main(["--url", "https://example.invalid/x"])
            with self.assertRaises(SystemExit):
                acquire.main(["--exec"])

    def test_planner_refusals_are_unchanged(self):
        for flag in REFUSAL_FLAGS:
            with self.subTest(flag=flag):
                result = run(PLANNER, flag, "--manifest", "/nonexistent/manifest.yaml")
                self.assertEqual(4, result.returncode)
                self.assertEqual("", result.stdout)
                self.assertIn("acquisition execution is NOT IMPLEMENTED in this stage", result.stderr)
        with mock.patch.object(Path, "read_text", side_effect=AssertionError("read")):
            with contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(planner.EXIT_REFUSED, planner.main(["--execute"]))


def write_order(env, **override):
    evidence = env.tmp / EVIDENCE_REL
    evidence.parent.mkdir(parents=True, exist_ok=True)
    evidence.write_text("A human issued this execution order in a test.\n", encoding="utf-8")
    body = {
        "order_schema_version": acquire.ORDER_SCHEMA,
        "order_id": "test-order",
        "source": "dblp",
        "mode": "bulk_extract",
        "release_id": acquire.RELEASE_ID,
        "destination": "datasets/cache/dblp/2026-10-03/",
        "issued_by": "human",
        "order_status": "ISSUED",
        "authorized": {"max_head_requests": 4, "max_get_requests": 4, "max_body_bytes": 5_000_000},
        "authorization_evidence": {"path": EVIDENCE_REL, "sha256": hashlib.sha256(evidence.read_bytes()).hexdigest()},
    }
    body.update(override)
    target = env.tmp / ORDER_REL
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(yaml.safe_dump(body), encoding="utf-8")
    return target


def ready_manifest(env):
    """A test-only READY manifest. Every input is a stand-in, and only stubbed paths pass it."""
    doc = support.stub_every_readiness_input(env.doc)
    doc["stage"]["authorized_limits"] = {"network_requests": 8, "payload_bytes": 1107094320}
    path = env.tmp / "ready-manifest.yaml"
    path.write_text(yaml.safe_dump(doc), encoding="utf-8")
    return path


class ExecutionGates(unittest.TestCase):
    def gates(self, env, order=ORDER_REL):
        text = (env.tmp / "ready-manifest.yaml").read_text(encoding="utf-8")
        return acquire.evaluate_gates(text, env.tmp, order, support.stub_path_exists)

    def ready_env(self):
        env = Env(self)
        ready_manifest(env)
        write_order(env)
        return env

    def test_every_gate_clear_means_no_reasons_and_the_injected_transport_runs_once(self):
        env = self.ready_env()
        self.assertEqual([], self.gates(env)["reasons"])
        transport = env.good()
        factory = mock.Mock(return_value=transport)
        with contextlib.redirect_stdout(io.StringIO()) as out:
            code = acquire.main(
                ["--manifest", str(env.tmp / "ready-manifest.yaml"), "--execute", "--work-order", ORDER_REL],
                repo_root=env.tmp,
                transport_factory=factory,
                path_exists=support.stub_path_exists,
                clock=env.clock,
            )
        self.assertEqual(0, code)
        factory.assert_called_once_with()
        self.assertEqual(8, len(transport.calls))
        self.assertIn(acquire.EVIDENCE_FAKE, out.getvalue())

    def test_each_gate_blocks_alone_and_names_its_reason(self):
        cases = {
            "no order": (lambda env: None, "no execution work-order record", None),
            "order outside the order directory": (lambda env: None, "work-order path must be", "docs/x.yaml"),
            "order file missing": (lambda env: (env.tmp / ORDER_REL).unlink(), "not a regular file", ORDER_REL),
            "head bound above profile": (lambda env: write_order(env, authorized={"max_head_requests": 5, "max_get_requests": 4, "max_body_bytes": 10}), "exceeds the profile bound 4", ORDER_REL),
            "get bound above profile": (lambda env: write_order(env, authorized={"max_head_requests": 4, "max_get_requests": 9, "max_body_bytes": 10}), "exceeds the profile bound 4", ORDER_REL),
            "bytes above profile": (lambda env: write_order(env, authorized={"max_head_requests": 4, "max_get_requests": 4, "max_body_bytes": 1107094321}), "exceeds the profile bound 1107094320", ORDER_REL),
            "bytes above stage limit": (lambda env: write_order(env, authorized={"max_head_requests": 4, "max_get_requests": 4, "max_body_bytes": 1107094320}), "exceeds stage.authorized_limits.payload_bytes", ORDER_REL),
            "zero bound": (lambda env: write_order(env, authorized={"max_head_requests": 0, "max_get_requests": 4, "max_body_bytes": 10}), "positive integer", ORDER_REL),
            "bool bound": (lambda env: write_order(env, authorized={"max_head_requests": True, "max_get_requests": 4, "max_body_bytes": 10}), "positive integer", ORDER_REL),
            "not issued by a human": (lambda env: write_order(env, issued_by="agent"), "issued_by must be", ORDER_REL),
            "wrong release": (lambda env: write_order(env, release_id="10.4230/dblp.xml.2026-11-01"), "release_id must be", ORDER_REL),
            "bad evidence digest": (lambda env: write_order(env, authorization_evidence={"path": EVIDENCE_REL, "sha256": "0" * 64}), "does not match the cited file", ORDER_REL),
            "evidence from the preparation phase": (lambda env: write_order(env, authorization_evidence={"path": "docs/agent-runs/phase-03/phase-3d/00-work-order.txt", "sha256": "0" * 64}), "cannot authorize acquisition", ORDER_REL),
            "evidence outside docs": (lambda env: write_order(env, authorization_evidence={"path": "datasets/README.md", "sha256": "0" * 64}), "under docs/agent-runs/", ORDER_REL),
            "ignore rule absent": (lambda env: (env.tmp / ".gitignore").write_text("*.pyc\n"), "no /datasets/cache/ rule", ORDER_REL),
        }
        for name, (mutate, expected, order) in cases.items():
            with self.subTest(name=name):
                env = self.ready_env()
                if name == "bytes above stage limit":
                    doc = yaml.safe_load((env.tmp / "ready-manifest.yaml").read_text(encoding="utf-8"))
                    doc["stage"]["authorized_limits"]["payload_bytes"] = 1000
                    (env.tmp / "ready-manifest.yaml").write_text(yaml.safe_dump(doc), encoding="utf-8")
                mutate(env)
                reasons = self.gates(env, order)["reasons"]
                self.assertTrue(any(expected in reason for reason in reasons), reasons)
                self.assertNotEqual([], reasons)

    def test_code_present_never_computes_ready_even_with_every_other_input_stubbed(self):
        env = Env(self)
        doc = support.stub_every_readiness_input(env.doc)
        doc["stage"]["authorized_limits"] = {"network_requests": 8, "payload_bytes": 1107094320}
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        route(doc, "dblp", "bulk_extract")["retrieval"] = {
            "status": "CODE_PRESENT_NOT_AUTHORIZED",
            "script": support.STUB_RETRIEVAL_SCRIPT,
            "next_step": "x",
        }
        result = support.validate_stubbed(doc)
        self.assertEqual([], result.issues)
        self.assertEqual("BLOCKED", result.readiness["dblp"].state)
        kinds = {item.kind for item in result.readiness["dblp"].route_blockers}
        self.assertIn("NOT_AUTHORIZED", kinds)

    def test_a_destination_with_a_symbolic_link_is_refused(self):
        env = Env(self)
        outside = Path(tempfile.mkdtemp(prefix="dblp-outside-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(outside, ignore_errors=True))
        (env.tmp / "datasets").mkdir()
        (env.tmp / "datasets" / "cache").symlink_to(outside, target_is_directory=True)
        with self.assertRaises(acquire.Refusal):
            acquire.resolve_destination(env.tmp, "datasets/cache/dblp/2026-10-03/")
        env2 = Env(self)
        (env2.tmp / "datasets" / "cache" / "dblp").mkdir(parents=True)
        (env2.tmp / "datasets" / "cache" / "dblp" / "2026-10-03").symlink_to(outside, target_is_directory=True)
        with self.assertRaises(acquire.Refusal):
            acquire.resolve_destination(env2.tmp, "datasets/cache/dblp/2026-10-03/")

    def test_unsafe_destination_paths_are_refused(self):
        env = Env(self)
        for bad in ("datasets/cache/../x/", "/datasets/cache/dblp/2026-10-03/", "datasets/samples/dblp/", "datasets/cache/dblp/2026-10-03"):
            with self.subTest(path=bad):
                with self.assertRaises(acquire.Refusal):
                    acquire.resolve_destination(env.tmp, bad)


class FixedProfile(unittest.TestCase):
    def profile_doc(self):
        return manifest()

    def objects(self, doc):
        return route(doc, "dblp", "bulk_extract")["proposed_first_execution_profile"]["fixed_objects"]

    def test_the_real_manifest_yields_exactly_the_four_pinned_objects(self):
        profile = acquire.load_profile(manifest())
        self.assertEqual(acquire.OBJECT_IDS, tuple(item.id for item in profile.objects))
        self.assertEqual((4, 4, 1107094320), (profile.max_head, profile.max_get, profile.body_cap))
        gzip = profile.get("gzip")
        self.assertEqual((1107081001, "cbd329100ea1bbb2873fa2f6d414ea00", '"41fcb729-65d1396c59225"'), (gzip.expected_size, gzip.expected_md5, gzip.expected_etag))
        dtd = profile.get("dtd-2023-06-28")
        self.assertEqual((13134, "96e4283e71886dec2173718957293648"), (dtd.expected_size, dtd.expected_md5))
        for item in profile.objects:
            self.assertRegex(item.url, r"^https://drops\.dagstuhl\.de/storage/artifacts/dblp/xml/\d{4}/[A-Za-z0-9_.-]+$")
        self.assertEqual(profile.get("gzip").url + ".md5", profile.get("gzip-md5-sidecar").url)
        self.assertEqual(profile.get("dtd-2023-06-28").url + ".md5", profile.get("dtd-md5-sidecar").url)

    def test_urls_and_hosts_cannot_be_freed(self):
        bad_urls = (
            "http://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/dblp-2026-10-03.xml.gz",
            "https://dblp.org/xml/dblp.xml.gz",
            "https://drops.dagstuhl.de.evil.invalid/storage/artifacts/dblp/xml/2026/x.gz",
            "https://user@drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/x.gz",
            "https://drops.dagstuhl.de:8443/storage/artifacts/dblp/xml/2026/x.gz",
            "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/x.gz?next=http://evil.invalid",
            "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/../../x.gz",
            "https://drops.dagstuhl.de/other/x.gz",
        )
        for url in bad_urls:
            with self.subTest(url=url):
                doc = self.profile_doc()
                self.objects(doc)[0]["url"] = url
                with self.assertRaises(acquire.Refusal):
                    acquire.load_profile(doc)

    def test_the_profile_cannot_loosen_budgets_or_policy(self):
        edits = (
            ("max_head_requests", 5),
            ("max_get_requests", 5),
            ("max_head_requests", 0),
            ("http_response_body_cap_bytes", 1107094321),
            ("automatic_retries", 1),
            ("resume", True),
            ("decompressed_xml_materialization", "ALLOWED"),
            ("allowed_host", "dblp.org"),
            ("scheme", "http"),
        )
        for key, value in edits:
            with self.subTest(key=key, value=value):
                doc = self.profile_doc()
                route(doc, "dblp", "bulk_extract")["proposed_first_execution_profile"][key] = value
                with self.assertRaises(acquire.Refusal):
                    acquire.load_profile(doc)

    def test_object_set_order_sidecar_urls_and_destination_are_fixed(self):
        doc = self.profile_doc()
        self.objects(doc).pop()
        with self.assertRaises(acquire.Refusal):
            acquire.load_profile(doc)
        doc = self.profile_doc()
        self.objects(doc)[1]["url"] = self.objects(doc)[3]["url"]
        with self.assertRaises(acquire.Refusal):
            acquire.load_profile(doc)
        doc = self.profile_doc()
        self.objects(doc)[0]["expected_md5"] = "nothex"
        with self.assertRaises(acquire.Refusal):
            acquire.load_profile(doc)
        doc = self.profile_doc()
        route(doc, "dblp", "bulk_extract")["acquisition_destination"]["path"] = "datasets/cache/dblp/other/"
        with self.assertRaises(acquire.Refusal):
            acquire.load_profile(doc)
        doc = self.profile_doc()
        route(doc, "dblp", "bulk_extract")["acquisition_destination"] = {"kind": "S3", "status": "PROPOSED", "next_step": "x"}
        with self.assertRaises(acquire.Refusal):
            acquire.load_profile(doc)

    def test_only_the_four_pinned_urls_are_ever_requested(self):
        env = Env(self)
        transport = env.good()
        env.acquisition(transport).run()
        self.assertEqual(set(env.urls.values()), {url for _, url in transport.calls})
        self.assertTrue(all(url.startswith("https://drops.dagstuhl.de/") for _, url in transport.calls))

    def test_no_url_option_exists_on_the_command_line(self):
        source = (support.SCRIPTS_DIR / "acquire_dblp.py").read_text(encoding="utf-8")
        flags = [node.args[0].value for node in ast.walk(ast.parse(source)) if isinstance(node, ast.Call) and getattr(node.func, "attr", "") == "add_argument"]
        self.assertEqual(["--manifest", "--dry-run", "--execute", "--work-order"], flags)


class Accounting(unittest.TestCase):
    def test_a_clean_run_uses_exactly_four_head_and_four_get_and_counts_every_byte(self):
        env = Env(self)
        transport = env.good()
        record = env.acquisition(transport).run()
        self.assertEqual("COMPLETE", record["status"])
        self.assertEqual(4, [method for method, _ in transport.calls].count("HEAD"))
        self.assertEqual(4, [method for method, _ in transport.calls].count("GET"))
        expected = len(env.gz) + len(env.dtd) + len(sidecar(env.gz, env.names["gzip"])) + len(sidecar(env.dtd, env.names["dtd-2023-06-28"]))
        self.assertEqual(expected, record["budget"]["body_bytes_received"])
        self.assertEqual((4, 4), (record["budget"]["head_attempted"], record["budget"]["get_attempted"]))

    def test_request_order_is_sidecars_then_heads_then_dtd_then_gzip(self):
        env = Env(self)
        transport = env.good()
        env.acquisition(transport).run()
        ids = {url: object_id for object_id, url in env.urls.items()}
        self.assertEqual(
            [
                ("HEAD", "gzip-md5-sidecar"),
                ("HEAD", "dtd-md5-sidecar"),
                ("GET", "gzip-md5-sidecar"),
                ("GET", "dtd-md5-sidecar"),
                ("HEAD", "gzip"),
                ("HEAD", "dtd-2023-06-28"),
                ("GET", "dtd-2023-06-28"),
                ("GET", "gzip"),
            ],
            [(method, ids[url]) for method, url in transport.calls],
        )

    def test_a_failed_attempt_counts_against_the_budget(self):
        env = Env(self)
        transport = FakeTransport({})  # every request raises
        record = env.acquisition(transport).run()
        self.assertEqual("TRANSPORT_ERROR", record["failure"]["code"])
        self.assertEqual(1, record["budget"]["head_attempted"])
        self.assertEqual(1, len(record["requests"]))
        self.assertEqual("TRANSPORT_ERROR", record["requests"][0]["outcome"])

    def test_the_request_budget_stops_the_run_and_the_refused_request_is_not_made(self):
        env = Env(self)
        transport = env.good()
        order = acquire.WorkOrder("t", 2, 4, 5_000_000, EVIDENCE_REL, "0" * 64)
        record = env.acquisition(transport, order).run()
        self.assertEqual("REQUEST_BUDGET_EXCEEDED", record["failure"]["code"])
        self.assertEqual(2, record["budget"]["head_attempted"])
        self.assertEqual(["HEAD", "HEAD", "GET", "GET"], [method for method, _ in transport.calls])
        order = acquire.WorkOrder("t", 4, 3, 5_000_000, EVIDENCE_REL, "0" * 64)
        env2 = Env(self)
        transport = env2.good()
        record = env2.acquisition(transport, order).run()
        self.assertEqual("REQUEST_BUDGET_EXCEEDED", record["failure"]["code"])
        self.assertEqual(3, record["budget"]["get_attempted"])
        self.assertEqual(7, len(transport.calls))

    def test_code_ceilings_hold_even_if_a_caller_passes_larger_bounds(self):
        env = Env(self)
        order = acquire.WorkOrder("t", 99, 99, 10**12, EVIDENCE_REL, "0" * 64)
        budget = env.acquisition(env.good(), order).budget
        self.assertEqual((4, 4, 1107094320), (budget.max_head, budget.max_get, budget.max_bytes))

    def test_redirects_are_rejected_and_never_followed(self):
        for status in (301, 302, 303, 307, 308):
            for method, object_id in (("HEAD", "gzip-md5-sidecar"), ("GET", "gzip")):
                with self.subTest(status=status, method=method, object_id=object_id):
                    env = Env(self)
                    redirect = lambda: FakeResponse(status, {"Location": "https://evil.invalid/x"}, [b"moved"])
                    transport = env.good(**{f"{method.lower()}_{object_id}": redirect})
                    record = env.acquisition(transport).run()
                    self.assertEqual("REDIRECT_REJECTED", record["failure"]["code"])
                    self.assertNotIn("evil.invalid", " ".join(url for _, url in transport.calls))
                    self.assertTrue(all("drops.dagstuhl.de" in url for _, url in transport.calls))
                    self.assertEqual(status, record["requests"][-1]["status"])
                    self.assertEqual(5, record["requests"][-1]["body_bytes_received"])
                    self.assertEqual(len(transport.calls), len(record["requests"]))

    def test_a_non_200_status_fails_without_retry_and_its_body_is_counted(self):
        env = Env(self)
        transport = env.good(get_gzip=lambda: FakeResponse(404, {}, [b"not found"]))
        record = env.acquisition(transport).run()
        self.assertEqual("HTTP_STATUS", record["failure"]["code"])
        self.assertEqual(1, [m for m, u in transport.calls if u == env.urls["gzip"]].count("GET"))
        self.assertEqual(9, record["requests"][-1]["body_bytes_received"])

    def test_a_head_response_is_never_read_even_if_it_carries_bytes(self):
        env = Env(self)
        responses = []

        def noisy():
            responses.append(FakeResponse(200, {"Content-Length": str(len(sidecar(env.gz, env.names["gzip"])))}, [b"abc"]))
            return responses[-1]

        transport = env.good(head_gzip_md5_sidecar=noisy, head_dtd_md5_sidecar=noisy)
        record = env.acquisition(transport).run()
        self.assertEqual(2, len(responses))
        self.assertEqual([[], []], [response.read_sizes for response in responses])
        self.assertTrue(all(response.closed for response in responses))
        self.assertEqual(0, record["requests"][0]["body_bytes_received"])

    def test_oversize_gzip_stops_exactly_at_the_cap_and_the_part_is_kept(self):
        env = Env(self)
        big = env.gz + b"\0" * 1500
        made = []

        def oversize():
            made.append(respond(big, etag=FAKE_ETAG, length=False)())
            return made[-1]

        transport = env.good(get_gzip=oversize)
        record = env.acquisition(transport).run()
        self.assertEqual("OBJECT_CAP_REACHED", record["failure"]["code"])
        prior = len(sidecar(env.gz, env.names["gzip"])) + len(sidecar(env.dtd, env.names["dtd-2023-06-28"])) + len(env.dtd)
        self.assertEqual(prior + len(env.gz), record["budget"]["body_bytes_received"])
        self.assertEqual(len(env.gz), record["requests"][-1]["body_bytes_received"])
        self.assertEqual(len(env.gz), made[0].bytes_returned)
        assert_clamped(self, made[0], len(env.gz))  # never asked for a byte beyond the allowance
        part = env.dest / (env.names["gzip"] + ".part")
        self.assertEqual(env.gz, part.read_bytes())
        self.assertNotIn(env.names["gzip"], env.listing())

    def test_the_cumulative_cap_is_never_exceeded_and_zero_reads_follow_exhaustion(self):
        env = Env(self)
        order = acquire.WorkOrder("t", 4, 4, 4000, EVIDENCE_REL, "0" * 64)
        made = []

        def gz():
            made.append(respond(env.gz, etag=FAKE_ETAG)())
            return made[-1]

        transport = env.good(get_gzip=gz)
        record = env.acquisition(transport, order).run()
        self.assertEqual("CUMULATIVE_CAP_REACHED", record["failure"]["code"])
        self.assertEqual(4000, record["budget"]["body_bytes_received"])
        prior = len(sidecar(env.gz, env.names["gzip"])) + len(sidecar(env.dtd, env.names["dtd-2023-06-28"])) + len(env.dtd)
        gzip_got = made[0].bytes_returned
        self.assertEqual(4000 - prior, gzip_got)
        assert_clamped(self, made[0], 4000 - prior)
        part = env.dest / (env.names["gzip"] + ".part")
        self.assertEqual(gzip_got, len(part.read_bytes()))

    def test_a_declared_length_equal_to_the_allowance_completes_without_a_further_read(self):
        env = Env(self)
        made = []

        def gz():
            made.append(respond(env.gz, etag=FAKE_ETAG)())
            return made[-1]

        record = env.acquisition(env.good(get_gzip=gz)).run()
        self.assertEqual("COMPLETE", record["status"])
        assert_clamped(self, made[0], len(env.gz))  # allowance 0 after the last byte: no probe read

    def test_a_full_length_body_without_a_declared_length_is_not_complete_at_the_cap(self):
        env = Env(self)
        transport = env.good(get_gzip=respond(env.gz, etag=FAKE_ETAG, length=False))
        record = env.acquisition(transport).run()
        self.assertEqual("FAILED", record["status"])
        self.assertEqual("OBJECT_CAP_REACHED", record["failure"]["code"])
        self.assertNotIn(env.names["gzip"], env.listing())
        self.assertEqual(env.gz, (env.dest / (env.names["gzip"] + ".part")).read_bytes())

    def test_an_incomplete_body_is_counted_kept_and_never_finalized(self):
        env = Env(self)
        short = env.gz[:2500]
        transport = env.good(get_gzip=respond(short, etag=FAKE_ETAG, length=False))
        record = env.acquisition(transport).run()
        self.assertEqual("INCOMPLETE_BODY", record["failure"]["code"])
        self.assertEqual(2500, record["requests"][-1]["body_bytes_received"])
        self.assertEqual(short, (env.dest / (env.names["gzip"] + ".part")).read_bytes())
        self.assertNotIn(env.names["gzip"], env.listing())

    def test_a_connection_reset_mid_body_is_counted_and_the_partial_is_kept(self):
        env = Env(self)
        transport = env.good(get_gzip=respond(env.gz[:2000], etag=FAKE_ETAG, length=False, fail_after=True))
        record = env.acquisition(transport).run()
        self.assertEqual("TRANSPORT_ERROR_MID_BODY", record["failure"]["code"])
        self.assertEqual(2000, record["requests"][-1]["body_bytes_received"])
        self.assertEqual(env.gz[:2000], (env.dest / (env.names["gzip"] + ".part")).read_bytes())

    def test_partial_bytes_carried_by_a_read_failure_are_counted_and_kept(self):
        class PartialRead(Exception):
            def __init__(self, partial):
                super().__init__("partial")
                self.partial = partial

        env = Env(self)
        made = []

        def gz():
            made.append(FakeResponse(200, {"ETag": FAKE_ETAG}, [env.gz[:2000]], fail_with=PartialRead(env.gz[2000:2700])))
            return made[-1]

        record = env.acquisition(env.good(get_gzip=gz)).run()
        self.assertEqual("TRANSPORT_ERROR_MID_BODY", record["failure"]["code"])
        self.assertEqual(2700, record["requests"][-1]["body_bytes_received"])
        self.assertEqual(env.gz[:2700], (env.dest / (env.names["gzip"] + ".part")).read_bytes())
        self.assertNotIn(env.names["gzip"], env.listing())
        self.assertTrue(made[0].closed)

    def test_partial_bytes_beyond_the_remaining_allowance_are_never_accounted(self):
        class PartialRead(Exception):
            def __init__(self, partial):
                super().__init__("partial")
                self.partial = partial

        env = Env(self)
        order = acquire.WorkOrder("t", 4, 4, 4000, EVIDENCE_REL, "0" * 64)
        gz = lambda: FakeResponse(200, {"ETag": FAKE_ETAG}, [], fail_with=PartialRead(b"x" * 100000))
        record = env.acquisition(env.good(get_gzip=gz), order).run()
        self.assertEqual("TRANSPORT_ERROR_MID_BODY", record["failure"]["code"])
        self.assertLessEqual(record["budget"]["body_bytes_received"], 4000)

    def test_a_read_that_returns_more_than_requested_is_clamped_and_fails(self):
        env = Env(self)

        class Greedy(FakeResponse):
            def read(self, size):
                self.read_sizes.append(size)
                return b"y" * (size + 50)

        record = env.acquisition(env.good(get_gzip=lambda: Greedy(200, {"ETag": FAKE_ETAG}, []))).run()
        self.assertEqual("TRANSPORT_ERROR_MID_BODY", record["failure"]["code"])
        self.assertEqual(len(env.gz), record["requests"][-1]["body_bytes_received"])

    def test_a_declared_length_that_disagrees_aborts_before_any_body_byte(self):
        env = Env(self)
        transport = env.good(get_gzip=respond(env.gz, etag=FAKE_ETAG, length=len(env.gz) + 1))
        record = env.acquisition(transport).run()
        self.assertEqual("SIZE_MISMATCH", record["failure"]["code"])
        self.assertEqual(0, record["requests"][-1]["body_bytes_received"])
        self.assertTrue(transport.closed_last)

    def test_a_head_size_or_etag_change_aborts_before_any_gzip_get(self):
        env = Env(self)
        transport = env.good(head_gzip=head(len(env.gz) + 1, FAKE_ETAG))
        record = env.acquisition(transport).run()
        self.assertEqual("SIZE_MISMATCH", record["failure"]["code"])
        self.assertNotIn(("GET", env.urls["gzip"]), transport.calls)
        env = Env(self)
        transport = env.good(head_gzip=head(len(env.gz), '"changed"'))
        record = env.acquisition(transport).run()
        self.assertEqual("ETAG_CHANGED", record["failure"]["code"])
        self.assertNotIn(("GET", env.urls["gzip"]), transport.calls)
        env = Env(self)
        transport = env.good(head_gzip=head(len(env.gz)))
        self.assertEqual("ETAG_CHANGED", env.acquisition(transport).run()["failure"]["code"])

    def test_a_get_etag_that_differs_from_the_head_etag_aborts(self):
        env = Env(self)
        transport = env.good(get_gzip=respond(env.gz, etag='"other"'))
        self.assertEqual("ETAG_CHANGED", env.acquisition(transport).run()["failure"]["code"])


class Integrity(unittest.TestCase):
    def test_md5_mismatch_keeps_the_part_and_never_finalizes(self):
        env = Env(self)
        bad = bytes(reversed(env.gz))
        transport = env.good(get_gzip=respond(bad, etag=FAKE_ETAG))
        record = env.acquisition(transport).run()
        self.assertEqual("MD5_MISMATCH", record["failure"]["code"])
        self.assertEqual(bad, (env.dest / (env.names["gzip"] + ".part")).read_bytes())
        self.assertNotIn(env.names["gzip"], env.listing())

    def test_a_matching_etag_never_stands_in_for_a_matching_md5(self):
        env = Env(self)
        transport = env.good(get_gzip=respond(b"\1" * len(env.gz), etag=FAKE_ETAG))
        self.assertEqual("MD5_MISMATCH", env.acquisition(transport).run()["failure"]["code"])

    def test_a_sidecar_that_disagrees_with_the_pin_stops_before_the_data_requests(self):
        env = Env(self)
        wrong = f"{'a' * 32}  {env.names['gzip']}\n".encode()
        transport = env.good(get_gzip_md5_sidecar=respond(wrong))
        record = env.acquisition(transport).run()
        self.assertEqual("MD5_MISMATCH", record["failure"]["code"])
        self.assertNotIn(("GET", env.urls["gzip"]), transport.calls)
        self.assertNotIn(("HEAD", env.urls["gzip"]), transport.calls)
        self.assertTrue((env.dest / (env.names["gzip-md5-sidecar"] + ".part")).exists())
        self.assertNotIn(env.names["gzip-md5-sidecar"], env.listing())

    def test_malformed_or_foreign_sidecars_are_rejected(self):
        name = "dblp-2026-10-03.xml.gz"
        good = "a" * 32
        for content in (b"", b"\n", b"zz\n", f"{good}  other.gz\n".encode(), f"{good}\n{good}\n".encode(), "é".encode(), f"{good} {name} extra\n".encode()):
            with self.subTest(content=content):
                with self.assertRaises(acquire.AcquisitionError):
                    acquire.parse_sidecar(content, name)
        self.assertEqual(good, acquire.parse_sidecar(f"{good.upper()}  *{name}\n".encode(), name))
        self.assertEqual(good, acquire.parse_sidecar(f"{good}\n".encode(), name))

    def test_a_wrong_dtd_aborts_after_the_dtd_get_and_before_the_gzip_get(self):
        env = Env(self)
        transport = env.good(get_dtd_2023_06_28=respond(b"x" * len(env.dtd), etag='"fake-dtd-etag"'))
        record = env.acquisition(transport).run()
        self.assertEqual("MD5_MISMATCH", record["failure"]["code"])
        self.assertNotIn(("GET", env.urls["gzip"]), transport.calls)


class Files(unittest.TestCase):
    def test_success_renames_the_part_without_duplicating_it(self):
        env = Env(self)
        inodes = {}

        def watch(index):
            part = env.dest / (env.names["gzip"] + ".part")
            inodes["part"] = os.stat(part).st_ino

        transport = env.good(get_gzip=respond(env.gz, etag=FAKE_ETAG, on_chunk=watch))
        record = env.acquisition(transport).run()
        self.assertEqual("COMPLETE", record["status"])
        names = env.listing()
        self.assertEqual(sorted(env.names.values()), without_records(names))
        self.assertFalse(any(name.endswith(".part") for name in names))
        self.assertEqual(inodes["part"], os.stat(env.dest / env.names["gzip"]).st_ino)
        self.assertEqual(env.gz, (env.dest / env.names["gzip"]).read_bytes())
        self.assertEqual(1, len(env.records()))

    def test_an_existing_part_is_refused_before_the_network_and_left_untouched(self):
        env = Env(self)
        env.dest.mkdir(parents=True)
        part = env.dest / (env.names["gzip"] + ".part")
        part.write_bytes(b"earlier partial evidence")
        transport = env.good()
        with self.assertRaises(acquire.Refusal) as caught:
            env.acquisition(transport).run()
        self.assertIn("partial evidence", str(caught.exception))
        self.assertEqual([], transport.calls)
        self.assertEqual(b"earlier partial evidence", part.read_bytes())

    def test_an_unknown_existing_final_file_is_refused_and_not_overwritten(self):
        env = Env(self)
        env.dest.mkdir(parents=True)
        final = env.dest / env.names["gzip"]
        final.write_bytes(b"something else")
        transport = env.good()
        with self.assertRaises(acquire.Refusal):
            env.acquisition(transport).run()
        self.assertEqual([], transport.calls)
        self.assertEqual(b"something else", final.read_bytes())

    def test_a_symlinked_final_is_refused(self):
        env = Env(self)
        env.dest.mkdir(parents=True)
        target = env.tmp / "elsewhere.bin"
        target.write_bytes(env.gz)
        (env.dest / env.names["gzip"]).symlink_to(target)
        with self.assertRaises(acquire.Refusal):
            env.acquisition(env.good()).run()

    def test_a_verified_final_is_reused_and_its_requests_are_skipped(self):
        env = Env(self)
        env.dest.mkdir(parents=True)
        (env.dest / env.names["gzip"]).write_bytes(env.gz)
        transport = env.good()
        record = env.acquisition(transport).run()
        self.assertEqual("COMPLETE", record["status"])
        self.assertNotIn(("HEAD", env.urls["gzip"]), transport.calls)
        self.assertNotIn(("GET", env.urls["gzip"]), transport.calls)
        self.assertEqual("reused_after_verification", record["objects"]["gzip"]["source"])
        self.assertEqual(hashlib.sha256(env.gz).hexdigest(), record["objects"]["gzip"]["sha256"])
        self.assertEqual(6, len(transport.calls))

    def test_a_fully_verified_cache_needs_no_request_at_all(self):
        env = Env(self)
        env.acquisition(env.good()).run()
        transport = env.good()
        record = env.acquisition(transport).run()
        self.assertEqual("COMPLETE", record["status"])
        self.assertEqual([], transport.calls)
        self.assertEqual((0, 0, 0), (record["budget"]["head_attempted"], record["budget"]["get_attempted"], record["budget"]["body_bytes_received"]))
        self.assertEqual(2, len(env.records()))

    def test_a_failed_run_keeps_earlier_verified_files_and_a_rerun_refuses_on_the_part(self):
        env = Env(self)
        short = env.gz[:100]
        record = env.acquisition(env.good(get_gzip=respond(short, etag=FAKE_ETAG, length=False))).run()
        self.assertEqual("INCOMPLETE_BODY", record["failure"]["code"])
        self.assertTrue(
            {env.names["gzip-md5-sidecar"], env.names["dtd-md5-sidecar"], env.names["dtd-2023-06-28"]} <= set(env.listing())
        )
        transport = env.good()
        with self.assertRaises(acquire.Refusal):
            env.acquisition(transport).run()
        self.assertEqual([], transport.calls)
        self.assertEqual(short, (env.dest / (env.names["gzip"] + ".part")).read_bytes())

    def test_no_decompressed_file_is_ever_written(self):
        env = Env(self)
        env.acquisition(env.good()).run()
        self.assertFalse([n for n in env.listing() if n.endswith(".xml")])
        source = (support.SCRIPTS_DIR / "acquire_dblp.py").read_text(encoding="utf-8")
        for banned in ("import gzip", "import zlib", "gunzip", "zipfile", "tarfile"):
            self.assertNotIn(banned, source)


class ResultRecord(unittest.TestCase):
    def test_metadata_comes_only_from_the_fake_bytes_and_is_flagged_as_a_test(self):
        import json

        env = Env(self)
        before = support.manifest_text()
        record = env.acquisition(env.good()).run()
        written = json.loads(env.records()[0].read_text(encoding="utf-8"))
        self.assertEqual(record, written)
        self.assertEqual(acquire.EVIDENCE_FAKE, written["evidence_class"])
        self.assertIs(False, written["transport"]["is_real_network_transport"])
        gz = written["objects"]["gzip"]
        self.assertEqual(hashlib.sha256(env.gz).hexdigest(), gz["sha256"])
        self.assertEqual((len(env.gz), md5(env.gz), "downloaded", FAKE_ETAG), (gz["size_bytes"], gz["md5"], gz["source"], gz["etag_seen"]))
        self.assertEqual(8, len(written["requests"]))
        self.assertEqual({"HEAD": 4, "GET": 4}, {m: sum(1 for r in written["requests"] if r["method"] == m) for m in ("HEAD", "GET")})
        self.assertTrue(all(r["status"] == 200 and r["outcome"] == "OK" for r in written["requests"]))
        self.assertRegex(written["started_at"], r"^2030-01-01T00:00:0\dZ$")
        self.assertEqual(before, support.manifest_text())
        self.assertEqual(support.MANIFEST_PATH.read_text(encoding="utf-8"), before)

    def test_a_failure_also_leaves_a_truthful_record_and_two_runs_never_overwrite(self):
        env = Env(self)
        first = env.acquisition(FakeTransport({})).run()
        self.assertEqual("FAILED", first["status"])
        self.assertEqual(acquire.EVIDENCE_FAKE, first["evidence_class"])
        self.assertEqual({}, first["objects"])
        fixed = lambda: datetime(2031, 1, 1, tzinfo=timezone.utc)
        for _ in range(2):
            acquire.Acquisition(env.profile, env.order, FakeTransport({}), env.dest, clock=fixed).run()
        self.assertEqual(3, len(env.records()))

    def test_run_ids_have_the_exact_format_and_do_not_depend_on_the_clock(self):
        """Deterministic: every assertion uses an injected random source, never a random draw."""
        import json
        import re

        def run(random_bytes, moment):
            env = Env(self)
            acquisition = acquire.Acquisition(
                env.profile,
                env.order,
                FakeTransport({}),
                env.dest,
                clock=lambda: moment,
                random_source=lambda count: random_bytes,
            )
            return env, acquisition.run()

        early = datetime(2031, 1, 1, tzinfo=timezone.utc)
        late = datetime(2044, 12, 31, 23, 59, 59, tzinfo=timezone.utc)
        same, other = bytes(range(16)), bytes(range(16, 32))
        env_a, record_a = run(same, early)
        env_b, record_b = run(same, late)
        _, record_c = run(other, early)
        for record in (record_a, record_b, record_c):
            self.assertEqual(acquire.RUN_ID_SCHEME, record["run_id_scheme"])
            self.assertEqual("random-128bit-hex-v1", record["run_id_scheme"])
            self.assertRegex(record["run_id"], r"^dblp-run-[0-9a-f]{32}$")
            self.assertIsNone(re.search(r"[0-9]{8}T[0-9]{6}Z", record["run_id"]))
            self.assertIsNone(re.search(r"T[0-9]{2}.?[0-9]{2}.?[0-9]{2}Z", record["run_id"]))
        # Different clocks, same random source: same id. The id is not derived from the time.
        self.assertEqual("2031-01-01T00:00:00Z", record_a["started_at"])
        self.assertEqual("2044-12-31T23:59:59Z", record_b["started_at"])
        self.assertEqual("dblp-run-" + same.hex(), record_a["run_id"])
        self.assertEqual(record_a["run_id"], record_b["run_id"])
        # Same clock, different random source: different id.
        self.assertEqual("dblp-run-" + other.hex(), record_c["run_id"])
        self.assertNotEqual(record_a["run_id"], record_c["run_id"])
        # The result file is named by the id and holds the same id.
        for env, record in ((env_a, record_a), (env_b, record_b)):
            paths = env.records()
            self.assertEqual([f"acquisition-result-{record['run_id']}.json"], [path.name for path in paths])
            written = json.loads(paths[0].read_text(encoding="utf-8"))
            self.assertEqual(record["run_id"], written["run_id"])

    def test_an_injected_random_source_makes_the_id_deterministic_and_one_id_serves_the_whole_run(self):
        env = Env(self)
        calls = []

        def source(count):
            calls.append(count)
            return bytes(range(16))

        record = env.acquisition_with(FakeTransport({}), source).run()
        self.assertEqual("dblp-run-" + bytes(range(16)).hex(), record["run_id"])
        self.assertEqual([16], calls)  # drawn once per run
        self.assertEqual(["acquisition-result-dblp-run-000102030405060708090a0b0c0d0e0f.json"], [path.name for path in env.records()])

    def test_the_same_id_appears_in_the_record_the_file_name_and_stdout(self):
        import json

        env = Env(self)
        ready_manifest(env)
        write_order(env)
        with contextlib.redirect_stdout(io.StringIO()) as out:
            code = acquire.main(
                ["--manifest", str(env.tmp / "ready-manifest.yaml"), "--execute", "--work-order", ORDER_REL],
                repo_root=env.tmp,
                transport_factory=lambda: env.good(),
                path_exists=support.stub_path_exists,
                clock=env.clock,
            )
        self.assertEqual(0, code)
        (path,) = env.records()
        written = json.loads(path.read_text(encoding="utf-8"))
        self.assertIn(f"run {written['run_id']},", out.getvalue())
        self.assertEqual(f"acquisition-result-{written['run_id']}.json", path.name)

    def test_the_pre_closure_fixture_stays_pending_and_records_nothing_acquired(self):
        # Historical: the state before the closure. The current tracked state is tested in test_closure_regressions.py.
        doc = manifest()
        dblp = doc["datasets"]["dblp"]
        self.assertEqual("PENDING_ACQUISITION", dblp["observed_downloaded_size"]["status"])
        self.assertEqual("PENDING_ACQUISITION", dblp["integrity"]["local_sha256"]["status"])
        self.assertEqual([], dblp["locally_acquired_artifacts"])
        self.assertEqual([], doc["real_samples"])  # the derived real subset needs the acquired gzip this fixture lacks
        # Phase 3E: the human's work order authorizes ONE acquisition, so the stage limits are its bounds.
        self.assertEqual({"network_requests": 8, "payload_bytes": 1107094320}, doc["stage"]["authorized_limits"])

    def test_real_transport_is_never_flagged_by_a_fake(self):
        env = Env(self)

        class Impostor(FakeTransport):
            is_real_network_transport = "yes"

        record = env.acquisition(Impostor({})).run()
        self.assertEqual(acquire.EVIDENCE_FAKE, record["evidence_class"])


class StaticChecks(unittest.TestCase):
    def imports(self, name):
        tree = ast.parse((support.SCRIPTS_DIR / name).read_text(encoding="utf-8"))
        found = set()
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                found |= {alias.name for alias in node.names}
            elif isinstance(node, ast.ImportFrom):
                found.add(node.module or "")
        return found

    def test_the_transport_module_imports_only_http_client_and_ssl_for_the_network(self):
        found = self.imports("dblp_http_transport.py")
        self.assertEqual({"__future__", "http.client", "re", "ssl"}, found)
        source = (support.SCRIPTS_DIR / "dblp_http_transport.py").read_text(encoding="utf-8")
        for banned in ("CERT_NONE", "check_hostname = False", "_create_unverified_context", "verify=False", "urllib", "socket", "HTTPConnection("):
            self.assertNotIn(banned, source)
        self.assertIn("ssl.create_default_context()", source)
        self.assertIn('ALLOWED_HOST = "drops.dagstuhl.de"', source)

    def test_the_downloader_core_has_no_network_import_and_reaches_transport_lazily(self):
        found = self.imports("acquire_dblp.py")
        self.assertFalse({"http", "http.client", "ssl", "socket", "urllib", "urllib.request", "urllib.parse", "requests"} & found)
        self.assertIn("dblp_http_transport", found)
        tree = ast.parse((support.SCRIPTS_DIR / "acquire_dblp.py").read_text(encoding="utf-8"))
        top = {node.names[0].name for node in tree.body if isinstance(node, ast.Import)}
        self.assertNotIn("dblp_http_transport", top)

    def test_no_test_in_this_module_constructs_the_real_transport(self):
        source = Path(__file__).read_text(encoding="utf-8")
        self.assertNotIn("HttpsTransport(", source.replace('"HttpsTransport("', ""))
        self.assertNotIn("import dblp_http_transport", source.replace('"import dblp_http_transport"', ""))


class ManifestAlignment(unittest.TestCase):
    def test_the_pre_closure_fixture_validates_dblp_is_ready_and_the_others_stay_blocked(self):
        # Historical: the state before the Phase 3E closure, rebuilt in memory by pre_closure_manifest().
        result = validate(manifest())
        self.assertEqual([], result.issues)
        self.assertEqual("READY", result.readiness["dblp"].state)
        for source in ("openalex", "crossref", "orcid"):
            self.assertEqual("BLOCKED", result.readiness[source].state)

    def test_code_present_not_authorized_still_blocks_with_the_not_authorized_kind(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["retrieval"]["status"] = "CODE_PRESENT_NOT_AUTHORIZED"
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        result = validate(doc)
        self.assertEqual([], result.issues)
        kinds = {item.kind for item in result.readiness["dblp"].route_blockers if item.identifier.endswith("retrieval")}
        self.assertEqual({"NOT_AUTHORIZED"}, kinds)

    def test_code_present_needs_a_real_script_and_a_next_step(self):
        for mutate, code in (
            (lambda r: r.pop("script"), "MISSING_FIELD"),
            (lambda r: r.__setitem__("script", "datasets/scripts/missing_downloader.py"), "MISSING_FILE"),
            (lambda r: r.__setitem__("script", "datasets/scripts/plan_acquisition.py"), "RETRIEVAL_IS_DRY_RUN"),
            (lambda r: r.pop("next_step"), "MISSING_NEXT_STEP"),
        ):
            with self.subTest(code=code):
                doc = manifest()
                route(doc, "dblp", "bulk_extract")["retrieval"]["status"] = "CODE_PRESENT_NOT_AUTHORIZED"
                mutate(route(doc, "dblp", "bulk_extract")["retrieval"])
                self.assertIn(code, validate(doc).codes)

    def test_authorization_claims_are_still_rejected(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["proposed_first_execution_profile"]["status"] = "APPROVED"
        self.assertTrue(validate(doc).codes & {"BAD_STATUS", "MISSING_EVIDENCE"})
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"
        self.assertIn("STAGE_LIMIT_BREACH", validate(doc).codes)
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "CODE_PRESENT_NOT_AUTHORIZED"
        self.assertIn("BAD_STATUS", validate(doc).codes)

    def test_the_dtd_routes_are_the_versioned_advisory_ones_with_http_metadata_only_and_the_live_observation_stays(self):
        bulk = route(manifest(), "dblp", "bulk_extract")
        by_id = {item["route_id"]: item for item in bulk["distribution_routes"]}
        dtd = by_id["dblp-dtd"]
        self.assertEqual("https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2023/dblp-2023-06-28.dtd", dtd["proposed_url"])
        # The HEAD observation clears the location only as HTTP metadata, never as a document read or local bytes.
        self.assertEqual("OBSERVED_HTTP_METADATA", dtd["status"])
        self.assertEqual("HUMAN_SUPPLIED_CURSOR_ADVISORY", dtd["advisory_source"])
        self.assertEqual("OBSERVED_HTTP_METADATA", by_id["dblp-dtd-md5-sidecar"]["status"])
        for item in (dtd, by_id["dblp-dtd-md5-sidecar"]):
            self.assertEqual("HTTP_METADATA", item["evidence"]["evidence_kind"])
            self.assertIs(False, item["http_metadata"]["body_verified"])
            self.assertIs(False, item["http_metadata"]["checksum_verified"])
        profile = bulk["proposed_first_execution_profile"]["fixed_objects"]
        self.assertEqual(dtd["proposed_url"], profile[2]["url"])
        dblp = manifest()["datasets"]["dblp"]
        self.assertIn("https://dblp.org/xml/dblp.dtd", dblp["official_links"]["documentation"])
        live = [
            item
            for item in dblp["documented_upstream_release"]["other_documented_artifacts"]
            if "https://dblp.org/xml/dblp.dtd" in item["value"]
        ]
        self.assertEqual(1, len(live))
        self.assertEqual("OBSERVED_INHERITED", live[0]["status"])
        self.assertEqual(vm.INHERITED, live[0]["evidence"]["verification"])
        for item in bulk["distribution_routes"]:
            if item["route_id"].startswith("dblp-dtd"):
                self.assertNotIn(item["status"], ("OBSERVED_INHERITED", "OBSERVED_DOCUMENTED", "OBSERVED_LOCALLY"))

    def test_the_cache_ignore_prerequisite_is_a_working_tree_note_not_a_commit_requirement(self):
        item = next(i for i in manifest()["shared_prerequisites"] if i["id"] == "SP-LOCAL-CACHE-IGNORE-RULE")
        self.assertEqual("SATISFIED", item["status"])
        self.assertIn(".gitignore:104:/datasets/cache/", item["statement"])
        self.assertIn("git check-ignore -v datasets/cache/dblp/2026-10-03/dblp-2026-10-03.xml.gz", item["statement"])
        self.assertIn("2026-11-01", item["statement"])
        self.assertNotIn("committed", item["statement"].lower().replace("not a commit requirement", ""))
        self.assertNotIn("unprotected", item["statement"])
        self.assertNotIn("next_step", item)
        doc = manifest()
        next(i for i in doc["shared_prerequisites"] if i["id"] == "SP-LOCAL-CACHE-IGNORE-RULE").pop("evidence")
        self.assertIn("MISSING_EVIDENCE", validate(doc).codes)

    def test_the_planner_separates_code_present_from_authorized(self):
        out = run(PLANNER, "--source", "dblp", "--mode", "bulk_extract").stdout
        self.assertIn("\n  retrieval status: IMPLEMENTED", out)
        self.assertIn("downloader code: PRESENT at datasets/scripts/acquire_dblp.py. Code present is not authorization", out)
        self.assertIn("dblp-dtd: https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2023/dblp-2023-06-28.dtd [OBSERVED_HTTP_METADATA]", out)
        self.assertNotIn("\n  execution: NOT IMPLEMENTED", out)
        self.assertNotIn("separate execution work order is recorded", out)
        other = run(PLANNER, "--source", "openalex", "--mode", "bulk_extract").stdout
        self.assertIn("\n  execution: NOT IMPLEMENTED", other)


if __name__ == "__main__":
    unittest.main()
