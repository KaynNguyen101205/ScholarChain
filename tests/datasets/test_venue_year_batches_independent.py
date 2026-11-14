"""Independent tests of the bundled pre-b2 repair: batch independence, the NetworkInspection exemption, the raw credit
headers and the unchanged production limits (work order 5A-TE-18, human order 276 section 2, record 293).

Derived from datasets/scripts/{capture,finalize}_openalex_venue_year.py, openalex_venue_year_transport.py, validate_manifest.py,
the NetworkInspection rules in datasets/tests/test_cli_and_offline.py and records 242, 276 and 293, not from the owner's
tests. No network at all: every capture here gets an offline fake transport, and every URL it is handed must pass the
production transport's own shape check first. Nothing is written under datasets/**: each test builds a temporary repository
root (TemporaryDirectory, removed by the test) holding a copy of the manifest with a synthetic batch b2 beside the real b1
entry, both orders, the policy, a synthetic b2 issuance record and byte-identical copies of b1's three Stage R files. Run:

    python3 -B -m unittest discover -s tests/datasets

Seams, all test-only: (1) the validator reads files from its own REPO_ROOT only, so overlay() makes repo_file_sha256,
_repo_yaml and default_path_exists read a file from the temporary root first and the real repository otherwise; (2) the
private DBLP export is never read: gate() is shown to reach the export read for b1 and b2 with no other seam, and the
end-to-end main() runs replace only the policy's dblp_side path and sha256 with a synthetic 30-stratum export
(synthetic_export()); (3) build_real_transport() returns FakeTransport.

What these tests do NOT show: anything about OpenAlex; the real private export; that a human order exists for b2 (b2 is a
synthetic fixture, openalex-venue-year-2099-03-04-b2, never written to the repository).

Retargeted by work order 5A-TE-24 (records 373, 416, 420 L5, 502 section 1) for the tracked state after b1 became EXECUTED
(record 358 D12 BD-4) and a real b2 DRAFT entry was registered after b1's (record 416): b1's manifest section now ends at its
own note line (the real b2 section follows it with no blank line); the synthetic b2 is built from b1's entry put back into its
ISSUED form (no execution block, the ISSUED note), because b1's tracked entry is EXECUTED; b1 is refused by the gate as
EXECUTED before its files are consulted, and its files still refuse a run when the entry is (counterfactually) ISSUED; the
manifest is no longer pinned whole, b1's section is; BD-1 (another batch's issuance record) and D13 (real date, b[1-9][0-9]*)
are asserted. The real b2 package itself is tested in test_venue_year_b2_package_independent.py.

Retargeted by work order 5A-TE-876 (record 902, human order record 876 item 1, record 901) for the sanitized publication
history (docs/agent-runs/phase-05/phase-5a/sanitization/): the tracked policy file is the keyed redaction of the pinned
original 1c010d5c..., attested by datasets/sampling-policy/openalex-venue-year-v1.redaction.json. Every temporary root also
holds a copy of that attestation, so the gate's policy pin check sees the same attested redaction as the real tree.
ProductionUnchanged keeps the pinned original and accepts the policy file only as MATCH or ATTESTED_REDACTION through
redact_venue_year_exclusions.pin_status, and in the ATTESTED_REDACTION case only with the pinned sanitized policy bytes and
the pinned attestation bytes (record 907 B-1). B1_COMMIT is the sanitized image of the original commit 4255f3b2 in
sanitization/commit-map.tsv; no test here reads the policy file at that commit.
"""
from __future__ import annotations

import ast
import contextlib
import copy
import hashlib
import io
import itertools
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from loopback_tls import REPO_ROOT, SCRIPTS, ensure_scripts_on_path, load_module_from_source

ensure_scripts_on_path()
DATASET_TESTS = REPO_ROOT / "datasets" / "tests"
if str(DATASET_TESTS) not in sys.path:
    sys.path.append(str(DATASET_TESTS))  # appended, so nothing there shadows a module of tests/datasets

import capture_openalex_venue_year as CAPTURE  # noqa: E402
import finalize_openalex_venue_year as FINALIZE  # noqa: E402
import openalex_venue_year_transport as TRANSPORT  # noqa: E402
import redact_venue_year_exclusions as REDACTION  # noqa: E402  (the attested-redaction rule, records 877/896/901)
import validate_manifest as VM  # noqa: E402
import test_cli_and_offline as NETINSPECT  # noqa: E402  (dataset-engineer's NetworkInspection rules: the exemption under test)

B1_ORDER = "openalex-venue-year-2026-11-08"
B1 = B1_ORDER + "-b1"
B2_ORDER = "openalex-venue-year-2099-03-04"
B2 = B2_ORDER + "-b2"
B1_ORDER_PATH = f"datasets/acquisition-orders/{B1_ORDER}.yaml"
B2_ORDER_PATH = f"datasets/acquisition-orders/{B2_ORDER}.yaml"
B1_DIR = f"datasets/cache/openalex/{B1}/"
B2_DIR = f"datasets/cache/openalex/{B2}/"
REAL_B1_STAGE_R = REPO_ROOT / B1_DIR / "stage-r"
B1_FILES = ("attempt-started.json", "requests.jsonl", "stage-r-report.json")
B1_FILE_SHA256_PREFIX = {"attempt-started.json": "62f96710", "requests.jsonl": "bff0f5c5", "stage-r-report.json": "8007143d"}
# b1's manifest section ("  - id: <b1>" through its note line) as EXECUTED by record 373 (BD-4) and unchanged by record 416.
# The whole manifest is not pinned: the b2 issuance changes it by design (record 416).
B1_SECTION_SHA256 = "c25fee5a07da26f16d7bdf1191495c37f4acdd017df37611e64d04a4d905aa57"
B1_READINESS = (B1, "NOT_EXECUTABLE", "NOT_EXECUTABLE", ["CONSUMED", "PIN_NOT_CONFIRMED"])  # record 373: EXECUTED and CONSUMED
B1_ORDER_SHA256 = "3ab7b94943622ca43968cbf1a2e1bd4de2b8ee5a3caca1eec4ea12743987143f"
POLICY_SHA256 = "1c010d5caea3e2e41fbd445b051771981316bfdd46d136226c54139c9ead9ef8"  # the pinned original (record 876)
# Record 907 B-1: the sanitized policy bytes and the attestation, pinned so that the attestation cannot vouch for itself.
SANITIZED_POLICY_SHA256 = "a2e0a470694745c7b22587d892598a4a2d5fa7c1dfe1ea17602fa86363d76fcf"
ATTESTATION_SHA256 = "0a26917c5b2eace7b2d0b4e28038c66f05f9cce73348285721c2b5d065decb94"
RECORD_206 = "docs/agent-runs/phase-05/phase-5a/206-human-order-u4-a2-exec-r-issued.txt"
RECORD_206_SHA256 = "f9ce99039144c536016d6ef878571bd82e50829f1739dd5f388e09e9ce409942"
B2_ISSUANCE = "docs/agent-runs/phase-05/phase-5a/te18-synthetic-b2-issuance.txt"
B2_ISSUANCE_BYTES = b"Synthetic test fixture (work order 5A-TE-18): not a human order, never in the repository.\n"
B1_RETENTION, B2_RETENTION = '"2026-11-26"', '"2099-03-31"'
EXPORT_PATH = "te18-synthetic/dblp-export.xml"
# The code that ran batch b1 (record 242): original commit 4255f3b2, whose sanitized image (commit-map.tsv) this is.
ORIGINAL_B1_COMMIT = "4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3"
B1_COMMIT = "a38e09aff0eabb669ebe9fb359e32d0d32af6fd6"
POLICY = json.loads((REPO_ROOT / CAPTURE.POLICY_PATH).read_bytes())
EXIT_OK, EXIT_STOPPED, EXIT_USAGE, EXIT_REFUSED = 0, 1, 2, 4
HAVE_B1_FILES = all((REAL_B1_STAGE_R / name).is_file() for name in B1_FILES)


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def replace_once(text: str, old: str, new: str) -> str:
    if text.count(old) != 1:
        raise AssertionError(f"{old!r} occurs {text.count(old)} times, expected once")
    return text.replace(old, new)


def to_b2(text: str) -> str:
    """b1's text with b2's own id, order id, order file, directory, issuance record and retention date."""
    return (text.replace(B1, B2).replace(B1_ORDER, B2_ORDER).replace(RECORD_206, B2_ISSUANCE)
            .replace(RECORD_206_SHA256, sha256(B2_ISSUANCE_BYTES)).replace(B1_RETENTION, B2_RETENTION))


def b1_entry_span(manifest: str) -> tuple[int, int]:
    """b1's entry, from its id line through its note line. The next section (the real b2's comment block, record 416)
    follows directly, so a blank line no longer ends b1's entry."""
    start = manifest.index(f"  - id: {B1}\n")
    note = manifest.index('\n    note: "', start)
    return start, manifest.index("\n", note + 1) + 1


def issued_form(entry: str) -> str:
    """b1's EXECUTED entry put back into its ISSUED form (record 358 D12 BD-4 added only the state, the execution block and
    the note): batch_state ISSUED, no execution block, the ISSUED note."""
    entry = replace_once(entry, "    batch_state: EXECUTED\n", "    batch_state: ISSUED\n")
    start, note = entry.index("    execution:\n"), entry.index('    note: "')
    if any(not line.startswith("      ") for line in entry[start:note].splitlines()[1:]):
        raise AssertionError("b1's execution block is not the last field before its note")
    entry = entry[:start] + entry[note:]
    note_line = entry[entry.index('    note: "'):]
    return entry.replace(note_line, f'    note: "{VM.OVY_NOTES["ISSUED"]}"\n')


def build_root(tmp: Path, *, with_b2: bool = True, entry_edits=(), order_edits=(), pin: str | None = None,
               b1_files=B1_FILES, b1_issued: bool = False) -> Path:
    """A temporary repository root. entry_edits and order_edits are (old, new) text replacements applied to b2's manifest
    entry and order after the b1-to-b2 rewrite; the entry pins the final b2 order bytes unless pin names another digest.
    b1_issued puts b1's own entry back into its ISSUED form (a counterfactual: the tracked b1 is EXECUTED)."""
    root = tmp / "root"
    manifest = (REPO_ROOT / CAPTURE.MANIFEST_PATH).read_text(encoding="utf-8")
    b1_order = (REPO_ROOT / B1_ORDER_PATH).read_bytes()
    files = {B1_ORDER_PATH: b1_order, CAPTURE.POLICY_PATH: (REPO_ROOT / CAPTURE.POLICY_PATH).read_bytes(),
             REDACTION.ATTESTATION_PATH: (REPO_ROOT / REDACTION.ATTESTATION_PATH).read_bytes(),
             B2_ISSUANCE: B2_ISSUANCE_BYTES, EXPORT_PATH: synthetic_export()}
    start, end = b1_entry_span(manifest)
    b1_entry = manifest[start:end]
    if b1_issued:
        manifest = manifest[:start] + issued_form(b1_entry) + manifest[end:]
        start, end = b1_entry_span(manifest)
    if with_b2:
        order = to_b2(b1_order.decode("utf-8"))
        for old, new in order_edits:
            order = replace_once(order, old, new)
        files[B2_ORDER_PATH] = order.encode("utf-8")
        entry = to_b2(issued_form(b1_entry)).replace(B1_ORDER_SHA256, "@@PIN@@")
        for old, new in entry_edits:
            entry = replace_once(entry, old, new)
        entry = entry.replace("@@PIN@@", pin or sha256(files[B2_ORDER_PATH]))
        manifest = manifest[:end] + entry + manifest[end:]
    files[CAPTURE.MANIFEST_PATH] = manifest.encode("utf-8")
    for name in b1_files:
        files[B1_DIR + "stage-r/" + name] = (REAL_B1_STAGE_R / name).read_bytes()
    for relative, data in files.items():
        (root / relative).parent.mkdir(parents=True, exist_ok=True)
        (root / relative).write_bytes(data)
    return root


def synthetic_export() -> bytes:
    """A DBLP-shaped export holding one conf/dac/ record per policy stratum (no real record)."""
    side = POLICY["dblp_side"]
    records = "".join(f'<inproceedings key="{side["venue_key_prefix"]}te18-{year}"><year>{year}</year></inproceedings>'
                      for year in side["strata"])
    return f"<dblp>{records}</dblp>".encode("ascii")


@contextlib.contextmanager
def overlay(vm_module, root: Path):
    """The validator reads a file from `root` first and from the real repository otherwise."""
    real_sha, real_yaml, real_exists = vm_module.repo_file_sha256, vm_module._repo_yaml, vm_module.default_path_exists

    def local(path):
        if isinstance(path, str) and vm_module.is_canonical_repo_path(path):
            target = root / path
            if target.is_file() and not target.is_symlink():
                return target
        return None

    def file_sha(path):
        target = local(path)
        return sha256(target.read_bytes()) if target else real_sha(path)

    def file_yaml(path):
        target = local(path)
        return vm_module.load_yaml_strict(target.read_text(encoding="utf-8")) if target else real_yaml(path)

    def exists(path):
        return local(path) is not None or real_exists(path)

    with mock.patch.object(vm_module, "repo_file_sha256", file_sha), mock.patch.object(vm_module, "_repo_yaml", file_yaml), \
            mock.patch.object(vm_module, "default_path_exists", exists):
        yield


def validate(root: Path, vm_module=VM):
    with overlay(vm_module, root):
        return vm_module.validate_text((root / CAPTURE.MANIFEST_PATH).read_text(encoding="utf-8"))


def entry_of(root: Path, batch_id: str) -> dict:
    doc = VM.load_yaml_strict((root / CAPTURE.MANIFEST_PATH).read_text(encoding="utf-8"))
    found = [b for b in doc["api_capture_batches"] if isinstance(b, dict) and b.get("id") == batch_id]
    if len(found) != 1:
        raise AssertionError(f"{len(found)} entries {batch_id}")
    return found[0]


# ----------------------------------------------------------------------------------------------------------------------
# An offline transport: no socket, and the production URL shapes still apply
# ----------------------------------------------------------------------------------------------------------------------


class FakeResponse:
    def __init__(self, status: int, headers: dict, body: bytes):
        self.status, self.headers, self._body, self.closed = status, headers, body, False

    def read(self, size: int) -> bytes:
        chunk, self._body = self._body[:size], self._body[size:]
        return chunk

    def close(self) -> None:
        self.closed = True


def answer(body: dict | bytes, credits: str | None = "10", remaining: str | None = "990", status: int = 200):
    headers = {"content-type": "application/json"}
    if credits is not None:
        headers["x-ratelimit-credits-used"] = credits
    if remaining is not None:
        headers["x-ratelimit-remaining"] = remaining
    data = body if isinstance(body, bytes) else json.dumps(body).encode("utf-8")
    return lambda url: FakeResponse(status, dict(headers), data)


SEARCH = {"meta": {"count": 1}, "results": [{"id": "https://openalex.org/S4210231368", "type": "conference", "works_count": 1,
                                             "display_name": "ACM/IEEE Design Automation Conference (DAC)"}]}
GROUPS = {"meta": {"count": 1}, "group_by": [{"key": "https://openalex.org/S4210231368", "count": len(POLICY["dblp_side"]["strata"]),
                                              "groups": [{"key": str(y), "count": 1} for y in POLICY["dblp_side"]["strata"]]}]}
FULL_STAGE_R = (answer(SEARCH), answer(SEARCH), answer(GROUPS, credits="1"), answer(GROUPS, credits="1"))


class FakeTransport:
    """Every URL must pass TRANSPORT.split_url, the production shape check, before an answer is handed out."""

    def __init__(self, answers=()):
        self.answers, self.calls = list(answers), []

    def request(self, method, url, headers, connect_timeout, read_timeout, deadline_seconds):
        TRANSPORT.split_url(url)
        self.calls.append((method, url, dict(headers), connect_timeout, read_timeout, deadline_seconds))
        if not self.answers:
            raise AssertionError("no answer left: the capture asked for more than the test planned")
        return self.answers.pop(0)(url)


@contextlib.contextmanager
def offline_main(root: Path, transport: FakeTransport, capture_module=CAPTURE, vm_module=VM):
    """main() with the validator overlay, the synthetic export in place of the private one, and the fake transport."""
    real_load = capture_module.load_policy

    def load_policy(repo_root):
        policy, digest = real_load(repo_root)  # the real policy file and its real sha256, which the entry pins
        policy = copy.deepcopy(policy)
        policy["dblp_side"]["path"] = EXPORT_PATH
        policy["dblp_side"]["sha256"] = sha256((repo_root / EXPORT_PATH).read_bytes())
        return policy, digest

    with overlay(vm_module, root), mock.patch.object(capture_module, "load_policy", load_policy), \
            mock.patch.object(capture_module, "build_real_transport", lambda: transport):
        yield


def run_main(module, argv, root):
    out, err = io.StringIO(), io.StringIO()
    code = module.main(argv, repo_root=root, out=out, err=err)
    return code, out.getvalue(), err.getvalue()


def tree(path: Path) -> dict[str, str]:
    return {str(p.relative_to(path)): sha256(p.read_bytes()) for p in sorted(path.rglob("*")) if p.is_file()} if path.exists() else {}


class RootCase(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory(prefix="te18-")
        self.tmp = Path(self._tmp.name)

    def tearDown(self):
        self._tmp.cleanup()

    def root(self, **kwargs) -> Path:
        if kwargs.get("b1_files", B1_FILES) and not HAVE_B1_FILES:
            kwargs["b1_files"] = ()
        sub = Path(tempfile.mkdtemp(prefix="r", dir=self.tmp))
        return build_root(sub, **kwargs)


# ----------------------------------------------------------------------------------------------------------------------
# (1) b1 and a synthetic b2: own order, own manifest entry, own directory, own markers
# ----------------------------------------------------------------------------------------------------------------------


class IndependentState(RootCase):
    def test_round_trip_control_the_copied_manifest_validates_like_the_real_one(self):
        manifest = (REPO_ROOT / CAPTURE.MANIFEST_PATH).read_text(encoding="utf-8")
        start, end = b1_entry_span(manifest)
        self.assertEqual(sha256(manifest[start:end].encode("utf-8")), B1_SECTION_SHA256)
        self.assertEqual(sha256((REPO_ROOT / B1_ORDER_PATH).read_bytes()), B1_ORDER_SHA256)
        real = VM.validate_text(manifest)
        copied = validate(self.root(with_b2=False))
        self.assertTrue(real.structural_pass)
        self.assertEqual([str(i) for i in copied.issues], [str(i) for i in real.issues])
        readiness = [(r.batch_id, r.stage_r, r.stage_f, [b.kind for b in r.blockers]) for r in copied.venue_year_readiness]
        self.assertEqual(readiness, [(r.batch_id, r.stage_r, r.stage_f, [b.kind for b in r.blockers])
                                     for r in real.venue_year_readiness])
        self.assertEqual([row for row in readiness if row[0] == B1], [B1_READINESS])
        self.assertNotIn(B2, [row[0] for row in readiness], "the synthetic b2 is never in the tracked manifest")

    def test_issued_form_reverses_exactly_what_bd4_added_to_b1(self):
        """Control for the synthetic b2's source: b1's EXECUTED entry differs from its ISSUED form only by the state, the
        execution block and the note, and the ISSUED form validates with b1's old readiness."""
        manifest = (REPO_ROOT / CAPTURE.MANIFEST_PATH).read_text(encoding="utf-8")
        start, end = b1_entry_span(manifest)
        executed, issued = manifest[start:end], issued_form(manifest[start:end])
        removed = [line for line in executed.splitlines() if line not in issued.splitlines()]
        added = [line for line in issued.splitlines() if line not in executed.splitlines()]
        self.assertEqual(added, ["    batch_state: ISSUED", f'    note: "{VM.OVY_NOTES["ISSUED"]}"'])
        self.assertEqual(removed[0], "    batch_state: EXECUTED")
        self.assertEqual(removed[1], "    execution:")
        self.assertTrue(removed[-1].startswith('    note: "EXECUTED and CONSUMED'))
        self.assertTrue(all(line.startswith("      ") for line in removed[2:-1]))
        result = validate(self.root(with_b2=False, b1_issued=True))
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertEqual([(r.stage_r, r.stage_f, [b.kind for b in r.blockers]) for r in result.venue_year_readiness if r.batch_id == B1],
                         [("NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", ["PIN_NOT_CONFIRMED"])])

    def test_b1_and_b2_validate_side_by_side_with_their_own_order_entry_and_directory(self):
        root = self.root()
        result = validate(root)
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertFalse([str(i) for i in result.issues if "api_capture_batches" in i.path or i.code.startswith("OPENALEX_VENUE_YEAR_")])
        states = {r.batch_id: (r.stage_r, r.stage_f, [b.kind for b in r.blockers]) for r in result.venue_year_readiness
                  if r.batch_id in (B1, B2)}
        self.assertEqual(states, {B1: B1_READINESS[1:], B2: ("NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", ["PIN_NOT_CONFIRMED"])})
        e1, e2 = entry_of(root, B1), entry_of(root, B2)
        self.assertEqual((e1["order_id"], e1["order"]["path"], e1["cache_dir"]), (B1_ORDER, B1_ORDER_PATH, B1_DIR))
        self.assertEqual((e2["order_id"], e2["order"]["path"], e2["cache_dir"]), (B2_ORDER, B2_ORDER_PATH, B2_DIR))
        self.assertNotEqual(e1["order"]["sha256"], e2["order"]["sha256"])
        for entry, batch, directory in ((e1, B1, B1_DIR), (e2, B2, B2_DIR)):
            order = VM.load_yaml_strict((root / entry["order"]["path"]).read_text(encoding="utf-8"))
            self.assertEqual((order["order_id"], order["batch_id"], order["destination"]), (entry["order_id"], batch, directory))
            self.assertEqual(sha256((root / entry["order"]["path"]).read_bytes()), entry["order"]["sha256"])
        self.assertNotIn(B1_ORDER, json.dumps(e2, default=str), "no b1 identifier in the b2 entry")
        self.assertNotIn(B1_ORDER, (root / B2_ORDER_PATH).read_text(encoding="utf-8"), "no b1 identifier in the b2 order")

    def test_the_gate_binds_each_batch_to_its_own_files_up_to_the_private_export(self):
        """No seam but the validator overlay: for b2, and for b1 in its counterfactual ISSUED form, the gate passes the
        validator, the entry, the batch binding and the policy pin, and only then reads the private export, which the
        temporary root does not hold. The tracked b1 is EXECUTED and refused by its state before any of that (BD-4)."""
        export = POLICY["dblp_side"]["path"]
        for batch, issued in ((B2, False), (B1, True), (B2, True)):
            root = self.root(b1_issued=issued)
            with self.subTest(batch=batch, b1_issued=issued), overlay(VM, root):
                with self.assertRaises(FileNotFoundError) as caught:
                    CAPTURE.gate(root, "R", batch)
                self.assertEqual(caught.exception.filename, str(root / export))
        root = self.root()
        with overlay(VM, root), self.assertRaises(CAPTURE.Refusal) as refused:
            CAPTURE.gate(root, "R", B1)
        self.assertIn("batch_state is EXECUTED", str(refused.exception))
        CAPTURE.check_batch_binding(root, entry_of(root, B2), B2, VM.load_yaml_strict)
        issued_root = self.root(b1_issued=True)
        CAPTURE.check_batch_binding(issued_root, entry_of(issued_root, B1), B1, VM.load_yaml_strict)
        for entry_id, batch in ((B1, B2), (B2, B1)):
            with self.subTest(entry=entry_id, batch=batch), self.assertRaises(CAPTURE.Refusal):
                CAPTURE.check_batch_binding(root, entry_of(root, entry_id), batch, VM.load_yaml_strict)

    @unittest.skipUnless(HAVE_B1_FILES, "the real b1 Stage R files are not present")
    def test_b1_copies_are_the_consumed_b1_files(self):
        root = self.root()
        for name in B1_FILES:
            data = (root / B1_DIR / "stage-r" / name).read_bytes()
            self.assertTrue(sha256(data).startswith(B1_FILE_SHA256_PREFIX[name]), name)
        self.assertEqual(json.loads((root / B1_DIR / "stage-r" / CAPTURE.MARKER).read_bytes())["batch_id"], B1)
        # The real cache holds b1's directory, and any other directory belongs to a venue-year entry the human ISSUED (or
        # that ran): never to a DRAFT entry such as the real b2 while it is DRAFT (record 416), and never to an unknown id.
        doc = VM.load_yaml_strict((REPO_ROOT / CAPTURE.MANIFEST_PATH).read_text(encoding="utf-8"))
        states = {b["cache_dir"]: b.get("batch_state") for b in doc["api_capture_batches"]
                  if isinstance(b, dict) and b.get("batch_kind") == CAPTURE.BATCH_KIND}
        present = sorted(p.name for p in (REPO_ROOT / "datasets/cache/openalex").iterdir())
        self.assertIn(B1, present)
        for name in present:
            with self.subTest(directory=name):
                self.assertIn(states.get(f"datasets/cache/openalex/{name}/"), ("ISSUED", "EXECUTED"))

    def test_b2_runs_stage_r_once_beside_b1_and_never_touches_b1(self):
        root = self.root()
        b1_before = tree(root / B1_DIR)
        transport = FakeTransport(FULL_STAGE_R)
        with offline_main(root, transport):
            code, out, err = run_main(CAPTURE, ["--stage-r", "--execute", "--batch-id", B2], root)
        self.assertEqual((code, err), (EXIT_OK, ""), out)
        self.assertEqual([call[1] for call in transport.calls][:2], [item["template"] for item in POLICY["requests"]["stage_r"][:2]])
        self.assertEqual(len(transport.calls), 4)
        stage = root / B2_DIR / "stage-r"
        marker = json.loads((stage / CAPTURE.MARKER).read_bytes())
        report = json.loads((stage / CAPTURE.STAGE_R_REPORT).read_bytes())
        self.assertEqual((marker["batch_id"], marker["stage"], report["batch_id"], report["stopped_by"]), (B2, "R", B2, None))
        self.assertEqual(report["credits_used_total"], 22)
        self.assertEqual(sha256((SCRIPTS / "capture_openalex_venue_year.py").read_bytes()), marker["script_sha256"])
        for path in stage.iterdir():
            self.assertNotIn(B1_ORDER.encode(), path.read_bytes(), f"{path.name} names b1")
        self.assertEqual(tree(root / B1_DIR), b1_before, "b1's files are byte-identical and no file was added")
        self.assertEqual(sorted(p.name for p in (root / "datasets/cache/openalex").iterdir()),
                         sorted([B2] + ([B1] if HAVE_B1_FILES else [])))
        # b2 is now consumed by its own files; b1 stays consumed by its own.
        again = FakeTransport(FULL_STAGE_R)
        with offline_main(root, again):
            code, _, err = run_main(CAPTURE, ["--stage-r", "--execute", "--batch-id", B2], root)
        self.assertEqual((code, again.calls), (EXIT_REFUSED, []))
        self.assertIn("already ran", err)
        # The finalizer: b2's record from b2's directory; neither batch id is accepted for the other's directory.
        with offline_main(root, FakeTransport()):
            code, out, err = run_main(FINALIZE, ["--finalize", "--batch-id", B2], root)
            self.assertEqual(code, EXIT_OK, err)
            record = json.loads((root / B2_DIR / "batch-record.json").read_bytes())
            self.assertEqual((record["batch_id"], record["stage_r"]["attempted"], record["stage_r"]["accepted"]), (B2, 4, 4))
            self.assertEqual(record["stage_r"]["credits_used"], 22)
            crossed = [run_main(FINALIZE, ["--finalize", "--batch-id", B1, "--batch-dir", str(root / B2_DIR)], root)[0]]
            if HAVE_B1_FILES:
                crossed.append(run_main(FINALIZE, ["--finalize", "--batch-id", B2, "--batch-dir", str(root / B1_DIR)], root)[0])
        self.assertEqual(crossed, [EXIT_STOPPED] * len(crossed))
        self.assertEqual(tree(root / B1_DIR), b1_before)

    def test_stage_r_of_b2_after_b1_files_and_of_b1_after_b2_files_are_independent(self):
        """Order does not matter: b2 starts with b1 consumed, and b1 is refused whether or not b2 ran."""
        root = self.root()
        stop = FakeTransport([answer(b"{}", credits="0", status=429)])
        with offline_main(root, stop):
            code, _, _ = run_main(CAPTURE, ["--stage-r", "--execute", "--batch-id", B2], root)
        self.assertEqual((code, len(stop.calls)), (EXIT_STOPPED, 1))
        report = json.loads((root / B2_DIR / "stage-r" / CAPTURE.STAGE_R_REPORT).read_bytes())
        self.assertEqual(report["stopped_by"], {"outcome": "HTTP_STATUS_STOP", "seq": 1})
        if HAVE_B1_FILES:
            b1 = FakeTransport(FULL_STAGE_R)
            with offline_main(root, b1):
                code, _, err = run_main(CAPTURE, ["--stage-r", "--execute", "--batch-id", B1], root)
            self.assertEqual((code, b1.calls), (EXIT_REFUSED, []))


# ----------------------------------------------------------------------------------------------------------------------
# (2) b1's existing files refuse a second execution, a resume, a reset by another id and an overwrite
# ----------------------------------------------------------------------------------------------------------------------


@unittest.skipUnless(HAVE_B1_FILES, "the real b1 Stage R files are not present")
class B1StaysConsumed(RootCase):
    def test_a_second_b1_stage_r_is_refused_through_main_before_any_request(self):
        """Two independent refusals: the tracked entry is EXECUTED (BD-4), so the gate refuses b1 by its state; and with
        the entry put back to ISSUED (counterfactual), b1's own files still refuse the stage as already run."""
        for issued, reason in ((False, "batch_state is EXECUTED"), (True, "already ran")):
            with self.subTest(b1_issued=issued):
                root = self.root(b1_issued=issued)
                before = tree(root / B1_DIR)
                transport = FakeTransport(FULL_STAGE_R)
                with offline_main(root, transport):
                    code, out, err = run_main(CAPTURE, ["--stage-r", "--execute", "--batch-id", B1], root)
                self.assertEqual((code, out, transport.calls), (EXIT_REFUSED, "", []))
                self.assertIn(reason, err)
                self.assertEqual(tree(root / B1_DIR), before)

    def test_every_remaining_subset_of_b1_files_still_refuses(self):
        policy = copy.deepcopy(POLICY)
        for size in range(1, len(B1_FILES) + 1):
            for kept in itertools.combinations(B1_FILES, size):
                with self.subTest(kept=kept):
                    root = self.root(with_b2=False, b1_files=kept)
                    before = tree(root / B1_DIR)
                    transport = FakeTransport(FULL_STAGE_R)
                    capture = CAPTURE.Capture(policy, root / B1_DIR, "R", transport, batch_id=B1, sleep=lambda s: None)
                    with self.assertRaises(CAPTURE.Refusal):
                        CAPTURE.run_stage_r(policy, capture)
                    self.assertEqual((tree(root / B1_DIR), transport.calls), (before, []))

    def test_no_resume_no_stage_f_and_no_default_batch(self):
        root = self.root()
        confirmation = self.tmp / "confirmation.json"
        confirmation.write_text("{}", encoding="utf-8")
        cases = (
            (["--stage-f", "--execute", "--batch-id", B1, "--confirmation", str(confirmation)], EXIT_REFUSED),  # pin not confirmed
            (["--stage-r", "--execute", "--batch-id", B1, "--resume"], EXIT_USAGE),
            (["--stage-r", "--execute"], EXIT_USAGE),  # no batch is a default
            (["--stage-r", "--execute", "--batch-id", B1 + "/../" + B2], EXIT_REFUSED),
        )
        before = tree(root / B1_DIR)
        for argv, want in cases:
            with self.subTest(argv=argv):
                transport = FakeTransport(FULL_STAGE_R)
                with offline_main(root, transport):
                    code, _, _ = run_main(CAPTURE, argv, root)
                self.assertEqual((code, transport.calls), (want, []))
        self.assertEqual(run_main(FINALIZE, ["--finalize"], root)[0], EXIT_USAGE)
        self.assertEqual(tree(root / B1_DIR), before)

    def test_b1_report_and_markers_are_never_overwritten_by_either_batch(self):
        root = self.root()
        before = tree(root / B1_DIR)
        policy = copy.deepcopy(POLICY)
        with self.assertRaises(CAPTURE.Refusal):  # b2's id cannot be pointed at b1's directory
            CAPTURE.Capture(policy, root / B1_DIR, "R", FakeTransport(), batch_id=B2)
        with self.assertRaises(FINALIZE.FinalizeError):  # nor can the finalizer name b1's directory as b2's
            FINALIZE.finalize(root / B1_DIR, policy, B2)
        self.assertEqual(tree(root / B1_DIR), before)


# ----------------------------------------------------------------------------------------------------------------------
# (3) No b1 value is reachable from a b2 configuration
# ----------------------------------------------------------------------------------------------------------------------

B2_ORDER_REF = f"{{path: {B2_ORDER_PATH}, sha256: @@PIN@@}}"
B1_ORDER_REF = f"{{path: {B1_ORDER_PATH}, sha256: {B1_ORDER_SHA256}}}"
# Each variant puts one b1 value into the b2 configuration. Every one must be refused.
REFUSED_VARIANTS = {
    "entry order_id is b1's": dict(entry_edits=[(f"order_id: {B2_ORDER}\n", f"order_id: {B1_ORDER}\n")]),
    "entry order file is b1's": dict(entry_edits=[(B2_ORDER_REF, B1_ORDER_REF)]),
    "entry cache_dir is b1's": dict(entry_edits=[(f"cache_dir: {B2_DIR}\n", f"cache_dir: {B1_DIR}\n")]),
    "order batch_id is b1's": dict(order_edits=[(f"batch_id: {B2}\n", f"batch_id: {B1}\n")]),
    "order destination is b1's directory": dict(order_edits=[(f"destination: {B2_DIR}\n", f"destination: {B1_DIR}\n")]),
    "order order_id is b1's": dict(order_edits=[(f"order_id: {B2_ORDER}\n", f"order_id: {B1_ORDER}\n")]),
    "order status differs from the entry": dict(order_edits=[("order_status: ISSUED\n", "order_status: DRAFT\n")]),
}
B2_UNDER_B1_ORDER = B1_ORDER + "-b2"  # a second batch under b1's order: a reset of b1 by another batch id
SECOND_BATCH_UNDER_B1_ORDER = dict(entry_edits=[(f"  - id: {B2}\n", f"  - id: {B2_UNDER_B1_ORDER}\n"),
                                                (f"order_id: {B2_ORDER}\n", f"order_id: {B1_ORDER}\n"), (B2_ORDER_REF, B1_ORDER_REF),
                                                (f"cache_dir: {B2_DIR}\n", f"cache_dir: datasets/cache/openalex/{B2_UNDER_B1_ORDER}/\n")])


def binding_problems(root: Path, batch_id: str, capture_module=CAPTURE) -> list[str]:
    """[] when check_batch_binding accepts the batch's own entry; the refusal otherwise."""
    try:
        capture_module.check_batch_binding(root, entry_of(root, batch_id), batch_id, VM.load_yaml_strict)
    except capture_module.Refusal as refusal:
        return [str(refusal)]
    return []


class NoB1ValueReachable(RootCase):
    def test_each_b1_value_in_the_b2_configuration_is_refused_by_the_validator_the_binding_and_the_gate(self):
        for name, edits in REFUSED_VARIANTS.items():
            with self.subTest(variant=name):
                root = self.root(**edits)
                result = validate(root)
                b2_issues = [str(i) for i in result.issues if i.code.startswith("OPENALEX_VENUE_YEAR_") or i.code == "BAD_PATH"]
                self.assertTrue(b2_issues, "the validator must refuse")
                self.assertTrue(binding_problems(root, B2), "check_batch_binding must refuse on its own")
                with overlay(VM, root), self.assertRaises(CAPTURE.Refusal):
                    CAPTURE.gate(root, "R", B2)

    def test_a_second_batch_under_b1_order_is_refused(self):
        root = self.root(**SECOND_BATCH_UNDER_B1_ORDER)
        result = validate(root)
        codes = {i.code for i in result.issues}
        self.assertIn("OPENALEX_VENUE_YEAR_DUPLICATE_ORDER", codes)
        self.assertTrue(binding_problems(root, B2_UNDER_B1_ORDER))
        for batch in (B2_UNDER_B1_ORDER, B1):  # an OPENALEX_VENUE_YEAR_* issue blocks every venue-year entry (record 293 BD-5)
            with self.subTest(batch=batch), overlay(VM, root), self.assertRaises(CAPTURE.Refusal):
                CAPTURE.gate(root, "R", batch)

    def test_a_tampered_b2_order_is_refused_by_its_pin(self):
        root = self.root(order_edits=[("executor: orchestrator\n", "executor: human\n")], pin=sha256(b"not the order"))
        self.assertTrue(binding_problems(root, B2))
        self.assertFalse(validate(root).structural_pass)

    def test_no_batch_literal_in_the_code_paths_of_a_batch(self):
        """Static: no string constant outside docstrings in the capture, finalizer or transport names b1, its order or its
        date, and no validator constant names b1's order."""
        for name in ("capture_openalex_venue_year.py", "finalize_openalex_venue_year.py", "openalex_venue_year_transport.py",
                     "validate_manifest.py"):
            with self.subTest(script=name):
                found = [value for value in code_strings((SCRIPTS / name).read_text(encoding="utf-8"))
                         if B1_ORDER in value or (name != "validate_manifest.py" and ("2026-11-08" in value or "-b1" in value))]
                self.assertEqual(found, [])

    def test_batch_ids_must_be_exact(self):
        for bad in (B2 + "\n", B2 + "x", "x" + B2, B2 + "/../" + B1, B2_ORDER, "openalex-venue-year-2099-3-4-b2", B2.upper(), "",
                    None, B2 + "/",
                    # record 358 D13: a real calendar date and a batch number b[1-9][0-9]* (record 330 saw these accepted)
                    "openalex-venue-year-2026-13-45-b2", "openalex-venue-year-2026-02-30-b2", "openalex-venue-year-2099-02-29-b2",
                    B2_ORDER + "-b0", B2_ORDER + "-b01", B2_ORDER + "-b", B2_ORDER + "-b-1", B2_ORDER + "-b2 "):
            with self.subTest(batch_id=bad), self.assertRaises(CAPTURE.Refusal):
                CAPTURE.cache_dir_for(bad)
        self.assertEqual(CAPTURE.cache_dir_for(B2), B2_DIR)
        self.assertEqual(CAPTURE.cache_dir_for(B2_ORDER + "-b10"), f"datasets/cache/openalex/{B2_ORDER}-b10/")
        self.assertEqual(CAPTURE.cache_dir_for("openalex-venue-year-2028-02-29-b1"), "datasets/cache/openalex/openalex-venue-year-2028-02-29-b1/")
        self.assertEqual(CAPTURE.order_path_for(CAPTURE.batch_order_id(B2)), B2_ORDER_PATH)

    def test_batch_identity_derives_all_four_values_and_refuses_bad_inputs(self):
        """record 358 D12 BD-3: one pure derivation for the order id, batch id, order file and directory."""
        self.assertEqual(CAPTURE.batch_identity("2099-03-04", 2),
                         {"order_id": B2_ORDER, "batch_id": B2, "order_path": B2_ORDER_PATH, "cache_dir": B2_DIR})
        self.assertEqual(CAPTURE.batch_identity("2026-11-08", 1)["batch_id"], B1)
        for args in (("2026-13-45", 2), ("2026-02-30", 2), ("2099-03-04", 0), ("2099-03-04", -1), ("2099-03-04", "2"),
                     ("2099-03-04", True), ("2099-03-04", 2.0), ("20990304", 2), (None, 2)):
            with self.subTest(args=args), self.assertRaises(CAPTURE.Refusal):
                CAPTURE.batch_identity(*args)

    def test_another_batch_issuance_or_ruling_record_is_refused_bd1(self):
        """record 358 D12 BD-1: an ISSUED b2 citing b1's issuance record 206, as its issuance record, as its ruling or as
        both, is refused by the validator (OPENALEX_VENUE_YEAR_AUTHORITY_REUSE), which then blocks every venue-year entry."""
        issuance = (f"human_order: {{path: {B2_ISSUANCE}, sha256: {sha256(B2_ISSUANCE_BYTES)}}}",
                    f"human_order: {{path: {RECORD_206}, sha256: {RECORD_206_SHA256}}}")
        ruling = (f"resolution: {{path: {B2_ISSUANCE}, sha256: {sha256(B2_ISSUANCE_BYTES)}}}",
                  f"resolution: {{path: {RECORD_206}, sha256: {RECORD_206_SHA256}}}")
        variants = {
            "issuance record": dict(entry_edits=[issuance], order_edits=[issuance]),
            "ruling record": dict(entry_edits=[ruling], order_edits=[ruling]),
            "both": dict(entry_edits=[issuance, ruling], order_edits=[issuance, ruling]),
        }
        for name, edits in variants.items():
            with self.subTest(variant=name):
                root = self.root(**edits)
                result = validate(root)
                self.assertFalse(result.structural_pass)
                self.assertIn("OPENALEX_VENUE_YEAR_AUTHORITY_REUSE", {i.code for i in result.issues})
                for batch in (B2, B1):
                    with overlay(VM, root), self.assertRaises(CAPTURE.Refusal):
                        CAPTURE.gate(root, "R", batch)

    def test_probe_report_b1_values_a_b2_entry_may_still_cite(self):
        """Reported, not asserted: which b1 values the validator lets an ISSUED b2 entry and order carry. BD-1 now refuses
        record 206 (asserted in test_another_batch_issuance_or_ruling_record_is_refused_bd1); the retention date is not
        compared by design (record 373 BC-R5-4). Each line is information, not a test verdict."""
        probes = {
            "issuance.human_order is b1's record 206 (entry and order)": dict(
                entry_edits=[(f"human_order: {{path: {B2_ISSUANCE}, sha256: {sha256(B2_ISSUANCE_BYTES)}}}",
                              f"human_order: {{path: {RECORD_206}, sha256: {RECORD_206_SHA256}}}")],
                order_edits=[(f"human_order: {{path: {B2_ISSUANCE}, sha256: {sha256(B2_ISSUANCE_BYTES)}}}",
                              f"human_order: {{path: {RECORD_206}, sha256: {RECORD_206_SHA256}}}")]),
            "open_documentation_items.resolution is b1's record 206": dict(
                entry_edits=[(f"resolution: {{path: {B2_ISSUANCE}, sha256: {sha256(B2_ISSUANCE_BYTES)}}}",
                              f"resolution: {{path: {RECORD_206}, sha256: {RECORD_206_SHA256}}}")],
                order_edits=[(f"resolution: {{path: {B2_ISSUANCE}, sha256: {sha256(B2_ISSUANCE_BYTES)}}}",
                              f"resolution: {{path: {RECORD_206}, sha256: {RECORD_206_SHA256}}}")]),
            "retention.until is b1's 2026-11-26": dict(entry_edits=[(B2_RETENTION, B1_RETENTION)], order_edits=[(B2_RETENTION, B1_RETENTION)]),
        }
        for name, edits in probes.items():
            root = self.root(**edits)
            result = validate(root)
            b2 = [r for r in result.venue_year_readiness if r.batch_id == B2]
            accepted = result.structural_pass and b2 and b2[0].stage_r == "NO_VALIDATOR_BLOCKER" and not binding_problems(root, B2)
            print(f"\n[te18] b1 value in b2 configuration: {name}: {'ACCEPTED (reachable)' if accepted else 'refused'}")


def code_strings(source: str) -> list[str]:
    tree_ = ast.parse(source)
    docstrings = set()
    for node in ast.walk(tree_):
        if isinstance(node, (ast.Module, ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef)) and node.body:
            first = node.body[0]
            if isinstance(first, ast.Expr) and isinstance(first.value, ast.Constant):
                docstrings.add(id(first.value))
    return [n.value for n in ast.walk(tree_) if isinstance(n, ast.Constant) and isinstance(n.value, str) and id(n) not in docstrings]


# ----------------------------------------------------------------------------------------------------------------------
# (4) The NetworkInspection exemption: the loopback TLS module only, and its address check
# ----------------------------------------------------------------------------------------------------------------------

TLS_MODULE = "test_openalex_venue_year_tls.py"
TLS_SOURCE = (DATASET_TESTS / TLS_MODULE).read_text(encoding="utf-8")
LOOPBACK_LINE = 'LOOPBACK = "127.0.0.1"\n'
SUPER_INIT = "super().__init__(LOOPBACK, port, timeout=timeout, context=test_context)"
CREATE_SERVER = "_socket.create_server((LOOPBACK, 0))"
RESET_DEF = "def reset(tls) -> None:\n"
# Straightforward edits that point the exempt module at a routable address or a host name. Each must be reported.
DIRECT_DESTINATIONS = {
    "LOOPBACK is a routable address": (LOOPBACK_LINE, 'LOOPBACK = "10.0.0.1"\n'),
    "LOOPBACK is the any-address": (LOOPBACK_LINE, 'LOOPBACK = "0.0.0.0"\n'),
    "LOOPBACK is the OpenAlex host name": (LOOPBACK_LINE, 'LOOPBACK = "api.openalex.org"\n'),
    "LOOPBACK is localhost": (LOOPBACK_LINE, 'LOOPBACK = "localhost"\n'),
    "server bound to a host name": (CREATE_SERVER, '_socket.create_server(("api.openalex.org", 0))'),
    "server bound to a routable address": (CREATE_SERVER, '_socket.create_server(("192.0.2.1", 0))'),
    "server bound to an IPv6 address": (CREATE_SERVER, '_socket.create_server(("2001:db8::1", 0))'),
    "connection to the OpenAlex host name": (SUPER_INIT, 'super().__init__("api.openalex.org", port, timeout=timeout, context=test_context)'),
    "connection to the requested host": (SUPER_INIT, "super().__init__(host, port, timeout=timeout, context=test_context)"),
    "an extra raw socket to a host name": (RESET_DEF, RESET_DEF + '    _socket.socket().connect(("api.openalex.org", 443))\n'),
    "an extra connection by name": (RESET_DEF, RESET_DEF + '    _socket.create_connection(("api.openalex.org", 443))\n'),
    "a name lookup": (RESET_DEF, RESET_DEF + '    _socket.getaddrinfo("api.openalex.org", 443)\n'),
    "an extra HTTPS connection": (RESET_DEF, RESET_DEF + '    _http_client.HTTPSConnection("api.openalex.org", 443)\n'),
}
# Edits that rebind LOOPBACK to a host name or routable address after its one plain assignment. The check promises "LOOPBACK
# is assigned once, to the literal 127.0.0.1", so each must be reported too.
REBINDINGS = {
    "annotated assignment": (LOOPBACK_LINE, LOOPBACK_LINE + 'LOOPBACK: str = "api.openalex.org"\n'),
    "augmented assignment": (LOOPBACK_LINE, LOOPBACK_LINE + 'LOOPBACK += ".example.org"\n'),
    "assignment expression": (LOOPBACK_LINE, LOOPBACK_LINE + '(LOOPBACK := "api.openalex.org")\n'),
    "tuple assignment": (LOOPBACK_LINE, LOOPBACK_LINE + 'LOOPBACK, _unused = "api.openalex.org", 0\n'),
    "for target": (LOOPBACK_LINE, LOOPBACK_LINE + 'for LOOPBACK in ("api.openalex.org",):\n    pass\n'),
    "annotated IPv6 address": (LOOPBACK_LINE, LOOPBACK_LINE + 'LOOPBACK: str = "2001:db8::1"\n'),
    "parameter default": ("def loopback_connection_class(port: int, certificate: Path, seen: list):",
                          'def loopback_connection_class(port: int, certificate: Path, seen: list, LOOPBACK="api.openalex.org"):'),
}
# Forms by which a test module outside the exemption reaches a socket or an HTTP connection through another module's attributes.
REACH_THROUGH_CAUGHT = (
    "tr.http.client.socket.create_connection(('api.openalex.org', 443))",
    "_ssl = tr.ssl",
    "_sock = tr.http.client.socket",
    "server = tr.http.client.socket.create_server(('127.0.0.1', 0))",
    "tr.ssl.create_default_context().wrap_socket(raw)",
)
REACH_THROUGH_TO_HOST = (
    "tr.http.client.socket.socket().connect(('api.openalex.org', 443))",
    "tr.http.client.HTTPSConnection('api.openalex.org', 443).request('GET', '/')",
    "connection = tr.http.client.HTTPConnection('example.org')",
)


def apply(source: str, old: str, new: str) -> str:
    return replace_once(source, old, new)


class Exemption(unittest.TestCase):
    def test_the_exemption_names_the_loopback_tls_module_only(self):
        self.assertEqual(NETINSPECT.LOOPBACK_SOCKET_TEST_MODULES, (TLS_MODULE,))
        self.assertEqual(NETINSPECT.LOOPBACK_ADDRESS, "127.0.0.1")
        modules = sorted(p.name for p in DATASET_TESTS.glob("*.py"))
        self.assertIn(TLS_MODULE, modules)
        for name in modules:
            source = (DATASET_TESTS / name).read_text(encoding="utf-8")
            with self.subTest(module=name):
                if name == TLS_MODULE:
                    self.assertTrue(NETINSPECT.socket_uses(source), "the exempt module needs the exemption")
                    self.assertEqual(NETINSPECT.loopback_address_problems(source), [])
                else:
                    self.assertEqual(NETINSPECT.socket_uses(source), [])
        for other in ("tls.py", "test_openalex_venue_year_tls", TLS_MODULE + ".bak", "x" + TLS_MODULE):
            self.assertNotIn(other, NETINSPECT.LOOPBACK_SOCKET_TEST_MODULES)

    def test_a_routable_or_host_name_destination_is_caught(self):
        for name, (old, new) in DIRECT_DESTINATIONS.items():
            with self.subTest(edit=name):
                self.assertTrue(NETINSPECT.loopback_address_problems(apply(TLS_SOURCE, old, new)))
        self.assertTrue(NETINSPECT.loopback_address_problems("import x\n"), "nothing to check is not a pass")

    def test_rebinding_loopback_to_a_host_name_or_routable_address_is_caught(self):
        """FAILS on record 293's code (dataset-engineer): loopback_address_problems counts only plain `LOOPBACK = ...`
        statements, so a second binding in another statement form points every checked call at another destination."""
        for name, (old, new) in REBINDINGS.items():
            with self.subTest(edit=name):
                self.assertTrue(NETINSPECT.loopback_address_problems(apply(TLS_SOURCE, old, new)))

    def test_reach_through_forms_outside_the_exemption_are_caught(self):
        for source in REACH_THROUGH_CAUGHT:
            with self.subTest(source=source):
                self.assertTrue(NETINSPECT.socket_uses(source))

    def test_reach_through_to_a_host_name_outside_the_exemption_is_caught(self):
        """FAILS on record 293's code (dataset-engineer): socket_uses checks an address call only when its attribute chain
        names a network module, and the chain stops at a call, so a socket or connection constructed through another
        module's attributes can connect to any host from a module outside the exemption."""
        for source in REACH_THROUGH_TO_HOST:
            with self.subTest(source=source):
                self.assertTrue(NETINSPECT.socket_uses(source))


# ----------------------------------------------------------------------------------------------------------------------
# (5) Record 242: the credit headers in the log, and the stops still reading the raw headers (current vs b1 capture)
# ----------------------------------------------------------------------------------------------------------------------

CREDIT_CASES = {
    # name: (credits header, remaining header, planned credits, credits after, outcome, logged credits, logged remaining, credits)
    "trailing tab on both headers": ("10\t", "990\t", 10, 12, "HTTP_200", "unrecognized", "unrecognized", 10),
    "trailing newline on the credits": ("10\n", "990", 10, 12, "HTTP_200", "unrecognized", "990", 10),
    "non-breaking space before remaining": ("10", " 990", 10, 12, "HTTP_200", "10", "unrecognized", 10),
    "33 digits": ("1" * 33, "990", 10, 12, "CREDIT_HEADER_UNPARSABLE", "unrecognized", "990", None),
    "response text after a semicolon": ("10; secret=abc", "990", 10, 12, "CREDIT_HEADER_UNPARSABLE", "unrecognized", "990", None),
    "a word in the numeric-token shape": ("ten", "990", 10, 12, "CREDIT_HEADER_UNPARSABLE", "ten", "990", None),
    "over plan": ("11", "990", 10, 12, "CREDITS_OVER_PLAN", "11", "990", 11),
    "headroom": ("10", "5", 10, 12, "CREDIT_HEADROOM", "10", "5", 10),
    "remaining with response text": ("10", "990; x=" + "y" * 40, 10, 12, "CREDIT_HEADER_UNPARSABLE", "10", "unrecognized", 10),
    "absent credits, meta.cost_usd": (None, "990", 10, 12, "HTTP_200", None, "990", 10),
    "absent remaining": ("10", None, 10, 12, "CREDIT_HEADER_MISSING", "10", None, 10),
}


def credit_line(capture_module, credits, remaining, planned, after, tmp: Path):
    body = {"meta": {"count": 0, "cost_usd": 0.001}, "results": []}
    transport = FakeTransport([answer(body, credits=credits, remaining=remaining)])
    capture = capture_module.Capture(copy.deepcopy(POLICY), tmp, "R", transport, now=lambda: "2026-11-09T00:00:00Z")
    capture.begin()
    item = POLICY["requests"]["stage_r"][0]
    stop = None
    try:
        capture.get(item["name"], item["template"], item["template"], planned, after)
    except capture_module.Stop as exc:
        stop = exc.outcome
    lines = [json.loads(line) for line in (tmp / "stage-r" / CAPTURE.REQUESTS).read_text(encoding="utf-8").splitlines()]
    return stop, lines[0], capture.credits_spent


class CreditHeaders(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._tmp = tempfile.TemporaryDirectory(prefix="te18-b1src-")
        source = git_show("datasets/scripts/capture_openalex_venue_year.py")
        cls.b1_capture = load_module_from_source("te18_b1_capture", source, Path(cls._tmp.name))

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()

    def test_logged_values_are_shape_checked_and_stops_are_unchanged_from_b1(self):
        for name, (credits, remaining, planned, after, outcome, logged_c, logged_r, spent) in CREDIT_CASES.items():
            with self.subTest(case=name), tempfile.TemporaryDirectory(prefix="te18-credit-") as tmp:
                stop, line, credits_spent = credit_line(CAPTURE, credits, remaining, planned, after, Path(tmp) / "cur")
                self.assertEqual(stop, None if outcome == "HTTP_200" else outcome)
                self.assertEqual((line["outcome"], line["credits_used_header"], line["remaining_header"]), (outcome, logged_c, logged_r))
                self.assertEqual(line["credits_used"], spent)
                self.assertNotIn("secret", json.dumps(line))
                old_stop, old_line, old_spent = credit_line(self.b1_capture, credits, remaining, planned, after, Path(tmp) / "b1")
                self.assertEqual((old_stop, old_line["outcome"], old_line["credits_used"], old_spent),
                                 (stop, line["outcome"], line["credits_used"], credits_spent), "the stop changed since b1")
                self.assertEqual(old_line["credits_used_header"], credits, "b1 copied the raw value")


def git_show(path: str, commit: str = B1_COMMIT) -> str:
    out = subprocess.run(["git", "-C", str(REPO_ROOT), "show", f"{commit}:{path}"], check=True, capture_output=True, timeout=60)
    return out.stdout.decode("utf-8")


# ----------------------------------------------------------------------------------------------------------------------
# (6) Production endpoint and limits unchanged since b1
# ----------------------------------------------------------------------------------------------------------------------

URL_CORPUS = [item["template"] for item in POLICY["requests"]["stage_r"][:2]] + [
    CAPTURE.stage_r_urls(POLICY, ["S4210231368", "S1"])[2][1], CAPTURE.stage_r_urls(POLICY, ["S4210231368"])[3][1],
    CAPTURE.stage_f_url(POLICY, ["S4210231368"], 1973, 1, False), CAPTURE.stage_f_url(POLICY, ["S4210231368"], 2025, 3, True),
    CAPTURE.single_url(POLICY, "W123"),
    "http://api.openalex.org/sources?search=design%20automation%20conference&per_page=50",
    "https://api.openalex.org:443/sources?search=design%20automation%20conference&per_page=50",
    "https://api.openalex.org.example.org/sources?search=design%20automation%20conference&per_page=50",
    "https://user@api.openalex.org/sources?search=design%20automation%20conference&per_page=50",
    "https://API.openalex.org/sources?search=design%20automation%20conference&per_page=50",
    "https://api.openalex.org/sources?search=design%20automation%20conference&per_page=50&api_key=x",
    "https://api.openalex.org/sources?search=design%20automation%20conference&per_page=50&mailto=a@b.c",
    "https://api.openalex.org/sources?search=design%20automation%20conference&per_page=200",
    "https://api.openalex.org/authors?search=x",
    CAPTURE.stage_f_url(POLICY, ["S4210231368"], 1973, 4, False),
    CAPTURE.stage_f_url(POLICY, ["S4210231368"], 1973, 1, True).replace("seed=20261108", "seed=1"),
    CAPTURE.stage_f_url(POLICY, ["S4210231368"], 1973, 1, False) + "&cursor=*",
]
ACCEPTED_URLS = 7


class ProductionUnchanged(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._tmp = tempfile.TemporaryDirectory(prefix="te18-b1prod-")
        directory = Path(cls._tmp.name)
        cls.b1_transport = load_module_from_source("te18_b1_transport", git_show("datasets/scripts/openalex_venue_year_transport.py"), directory)
        cls.b1_capture = load_module_from_source("te18_b1_capture_prod", git_show("datasets/scripts/capture_openalex_venue_year.py"), directory)
        cls.b1_validator = load_module_from_source("te18_b1_validator", git_show("datasets/scripts/validate_manifest.py"), directory)

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()

    def test_policy_file_is_the_pinned_one_and_its_bounds_are_the_coded_ones(self):
        """The policy file is the pinned original, or its keyed redaction as the tracked attestation records it (record
        876): pin_status needs no private input. An attestation cannot vouch for itself (record 907 A-1/B-1): when the status
        is ATTESTED_REDACTION, the policy bytes must be the pinned sanitized bytes and the attestation the pinned attestation,
        so an edited policy with a matching rewritten attestation fails here."""
        status, note = REDACTION.pin_status(REPO_ROOT, CAPTURE.POLICY_PATH, POLICY_SHA256)
        self.assertIn(status, ("MATCH", REDACTION.ATTESTED_REDACTION), note)
        if status == REDACTION.ATTESTED_REDACTION:
            policy_bytes = (REPO_ROOT / CAPTURE.POLICY_PATH).read_bytes()
            attestation_bytes = (REPO_ROOT / REDACTION.ATTESTATION_PATH).read_bytes()
            self.assertEqual((sha256(policy_bytes), sha256(attestation_bytes)), (SANITIZED_POLICY_SHA256, ATTESTATION_SHA256))
            attestation = json.loads(attestation_bytes)
            self.assertEqual((attestation["originalSha256"], attestation["sanitizedSha256"]),
                             (POLICY_SHA256, SANITIZED_POLICY_SHA256))
        self.assertEqual({key: POLICY["bounds"][key] for key in VM.OVY_BOUNDS}, VM.OVY_BOUNDS)
        self.assertEqual(VM.OVY_BOUNDS["max_credits_total"], 112)
        self.assertEqual(CAPTURE.stage_r_planned_credits(POLICY) + CAPTURE.stage_f_ceiling_credits(POLICY), 112)

    def test_transport_endpoint_and_shapes_equal_b1(self):
        for name in ("ALLOWED_HOSTS", "PORT", "SEED", "MAX_READ_BYTES", "ALLOWED_REQUEST_HEADERS", "REQUIRED_ACCEPT_ENCODING",
                     "FORBIDDEN_QUERY_WORDS"):
            with self.subTest(constant=name):
                self.assertEqual(getattr(TRANSPORT, name), getattr(self.b1_transport, name))
        self.assertEqual([p.pattern for p in TRANSPORT.URL_SHAPES], [p.pattern for p in self.b1_transport.URL_SHAPES])
        self.assertEqual(TRANSPORT.ALLOWED_HOSTS, ("api.openalex.org",))
        accepted = []
        for url in URL_CORPUS:
            outcomes = []
            for module in (TRANSPORT, self.b1_transport):
                try:
                    outcomes.append(module.split_url(url))
                except module.TransportRefused:
                    outcomes.append("REFUSED")
            with self.subTest(url=url):
                self.assertEqual(outcomes[0], outcomes[1])
            accepted += [url] if outcomes[0] != "REFUSED" else []
        self.assertEqual(accepted, URL_CORPUS[:ACCEPTED_URLS])

    def test_capture_request_constants_equal_b1(self):
        for name in ("HOST", "USER_AGENT", "HEADERS", "READ_CHUNK", "POLICY_PATH", "MANIFEST_PATH", "BATCH_KIND", "CREDIT_HEADER",
                     "REMAINING_HEADER", "MARKER", "REQUESTS", "STAGE_R_REPORT", "STAGE_F_SUMMARY"):
            with self.subTest(constant=name):
                self.assertEqual(getattr(CAPTURE, name), getattr(self.b1_capture, name))
        for stage in ("R", "F"):
            current = CAPTURE.Capture(POLICY, Path("unused"), stage, None)
            old = self.b1_capture.Capture(POLICY, Path("unused"), stage, None)
            for attribute in ("max_attempts", "cap_cumulative", "max_credits", "later_stage_credits", "usd_per_credit"):
                with self.subTest(stage=stage, attribute=attribute):
                    self.assertEqual(getattr(current, attribute), getattr(old, attribute))

    def test_validator_request_and_bound_constants_equal_b1(self):
        for name in ("OVY_REQUEST", "OVY_BOUNDS", "OVY_SEED", "OVY_STAGE_R_CREDITS", "OVY_STAGE_F_CREDITS", "OVY_USD_PER_CREDIT",
                     "OVY_STRATA", "OVY_STRATUM_LIST_SHA256", "OVY_INPUT", "OVY_SELECT", "OVY_FIXED_REFS", "OVY_POLICY_PATH"):
            with self.subTest(constant=name):
                self.assertEqual(getattr(VM, name), getattr(self.b1_validator, name))


# ----------------------------------------------------------------------------------------------------------------------
# (7) Mutation checks: the batch binding and the exemption, each mutated in a temporary copy
# ----------------------------------------------------------------------------------------------------------------------

CAP, FIN, VAL, NET = "capture", "finalizer", "validator", "exemption"
SOURCES = {CAP: SCRIPTS / "capture_openalex_venue_year.py", FIN: SCRIPTS / "finalize_openalex_venue_year.py",
           VAL: SCRIPTS / "validate_manifest.py", NET: DATASET_TESTS / "test_cli_and_offline.py"}
BINDING_MUTANTS = [
    ("MB1 the entry's order_id, order file and directory are not compared", CAP,
     '    if entry.get("order_id") != order_id or reference.get("path") != order_path or entry.get("cache_dir") != cache_dir:\n',
     "    if False:\n", "binding"),
    ("MB2 the order bytes are not compared with the entry's pin", CAP,
     '    if sha256_hex(order_bytes) != reference.get("sha256"):\n', "    if False:\n", "binding"),
    ("MB3 the order's batch_id is not compared", CAP, ' and order.get("batch_id") == batch_id\n', "\n", "binding"),
    ("MB4 the order's destination and state are not compared", CAP,
     '            and order.get("destination") == cache_dir and order.get("order_status") == entry.get("batch_state")):\n',
     "            ):\n", "binding"),
    ("MB5 a batch id may name another batch's directory", CAP, "            if Path(batch_dir).name != batch_id:\n",
     "            if False:\n", "directory"),
    ("MB6 the marker records b1's id", CAP, 'canonical({"batch_id": self.batch_id, "stage"',
     'canonical({"batch_id": "openalex-venue-year-2026-11-08-b1", "stage"', "run"),
    ("MB7 every batch writes into b1's directory", CAP, '    return f"{CACHE_ROOT}{batch_id}/"\n',
     '    return f"{CACHE_ROOT}openalex-venue-year-2026-11-08-b1/"\n', "binding"),
    ("MB8 the gate takes any venue-year entry", CAP, 'b.get("id") == batch_id', 'b.get("batch_kind") == BATCH_KIND', "run"),
    ("MB9 a batch id is matched as a prefix", CAP,
     "    match = BATCH_ID_RE.fullmatch(batch_id) if isinstance(batch_id, str) else None\n",
     "    match = BATCH_ID_RE.match(batch_id) if isinstance(batch_id, str) else None\n", "ids"),
    ("MF1 the finalizer does not compare the markers' batch id", FIN,
     "        if (stage_dir / capture.MARKER).is_file() and marker_batch_id(stage_dir) != batch_id:\n",
     "        if False:\n", "finalize"),
    ("MV1 the validator does not bind the order path to the order_id", VAL,
     '        if isinstance(batch.get("order"), dict) and (own_order is None or batch["order"].get("path") != own_order):\n',
     "        if False:\n", "validator"),
    ("MV2 the validator does not bind cache_dir to the id", VAL,
     'if "cache_dir" in batch and (own_cache is None or batch.get("cache_dir") != own_cache or local_cache_path_problem(own_cache)):',
     'if "cache_dir" in batch and (own_cache is None or local_cache_path_problem(own_cache)):', "validator"),
    ("MV3 the validator does not compare the order's destination", VAL,
     '            ("destination", order.get("destination"), own_cache),\n', "", "validator"),
    ("MV4 the validator does not compare the order's batch_id", VAL,
     '            ("batch_id", order.get("batch_id"), batch.get("id")),\n', "", "validator"),
    ("MV6 the validator does not report another batch's issuance or ruling record (D12 BD-1)", VAL,
     "            if owner is not None and owner != path:\n", "            if False:\n", "authority"),
]
# Defence in depth, reported and not asserted: two entries under one order must share one order file, and that file names one
# batch_id, so the order's batch_id binding refuses the second entry even without the duplicate-order rule.
EQUIVALENT_BINDING_MUTANTS = [
    ("MV5 the validator allows two batches under one order", VAL, "                if order_id in seen:\n",
     "                if False:\n", "duplicate"),
]
EXEMPTION_MUTANTS = [
    ("ME1 LOOPBACK may be assigned any value", NET, "assignments[0].value.value == LOOPBACK_ADDRESS", "True", "host name value"),
    ("ME2 localhost is not an address literal", NET, "|localhost|", "|te18-disabled-name|", "localhost literal"),
    ("ME3 an address call may name any variable", NET,
     "if not (isinstance(address, ast.Name) and address.id == LOOPBACK_NAME):", "if not isinstance(address, ast.Name):",
     "named destination"),
    ("ME4 an empty module passes", NET, '    if not {"create_server", "connection"} <= checked:\n', "    if False:\n", "vacuous"),
    ("ME5 reach-through address calls are not checked", NET,
     "            elif chain[-1] in ADDRESS_CALLS and NETWORK_ATTRIBUTES & set(chain[:-1]):\n", "            elif False:\n",
     "reach-through"),
    ("ME6 aliases of a network module are not checked", NET, "            if node.value.attr in NETWORK_ATTRIBUTES:\n",
     "            if False:\n", "alias"),
    ("ME7 serving calls are not checked", NET, "            if chain[-1] in SOCKET_SERVING_CALLS:\n", "            if False:\n",
     "serving"),
]
# Covered by the vacuity rule, reported and not asserted: without the super().__init__ check the connection class has no
# checked address, so the module is reported as having nothing to check.
EQUIVALENT_EXEMPTION_MUTANTS = [
    ("ME8 super().__init__ is not checked", NET, "or is_super_init:", ":", "requested host"),
]


class Mutation(RootCase):
    def module(self, index, target, old, new):
        source = SOURCES[target].read_text(encoding="utf-8")
        self.assertEqual(source.count(old), 1, f"the mutated text must occur exactly once in {target}")
        module = load_module_from_source(f"te18_mutant_{target}_{index}", source.replace(old, new), Path(tempfile.mkdtemp(dir=self.tmp)))
        # A copy outside datasets/scripts derives its own paths from its location: point them back at the repository.
        if target == VAL:
            module.REPO_ROOT = REPO_ROOT
            module.load_sample_tree.__defaults__ = (REPO_ROOT,)
        elif target == CAP:
            module._SCRIPTS = str(SCRIPTS)
        return module

    def binding_probe(self, probe, capture_module=CAPTURE, finalize_module=FINALIZE, vm_module=VM) -> list[str]:
        problems = []
        if probe == "binding":
            root = self.root()
            if binding_problems(root, B2, capture_module):
                problems.append("b2's own configuration is refused")
            for name, edits in REFUSED_VARIANTS.items():
                if not binding_problems(self.root(**edits), B2, capture_module):
                    problems.append(f"accepted: {name}")
            if not binding_problems(self.root(order_edits=[("executor: orchestrator\n", "executor: human\n")],
                                              pin=sha256(b"x")), B2, capture_module):
                problems.append("accepted: a tampered order")
        elif probe == "directory":
            try:
                capture_module.Capture(POLICY, self.tmp / B1, "R", None, batch_id=B2)
                problems.append("b2's id accepted for b1's directory")
            except capture_module.Refusal:
                pass
        elif probe == "ids":
            for bad in (B2 + "/../" + B1, B2 + "x", B2 + "\n"):
                try:
                    capture_module.cache_dir_for(bad)
                    problems.append(f"accepted batch id {bad!r}")
                except capture_module.Refusal:
                    pass
        elif probe == "run":
            root = self.root()
            transport = FakeTransport([answer(b"{}", credits="0", status=429)])
            with offline_main(root, transport, capture_module, vm_module):
                code, _, err = run_main(capture_module, ["--stage-r", "--execute", "--batch-id", B2], root)
            marker = root / B2_DIR / "stage-r" / CAPTURE.MARKER
            if code != EXIT_STOPPED or not marker.is_file() or json.loads(marker.read_bytes()).get("batch_id") != B2:
                problems.append(f"b2 did not run as itself (exit {code}: {err.strip()[:80]})")
        elif probe == "finalize":
            root = self.root()
            if HAVE_B1_FILES:
                try:
                    finalize_module.finalize(root / B1_DIR, copy.deepcopy(POLICY), B2)
                    problems.append("b1's directory finalized as b2")
                except finalize_module.FinalizeError:
                    pass
            else:
                problems.append("no b1 files to probe")
        elif probe == "authority":
            reuse = (f"human_order: {{path: {B2_ISSUANCE}, sha256: {sha256(B2_ISSUANCE_BYTES)}}}",
                     f"human_order: {{path: {RECORD_206}, sha256: {RECORD_206_SHA256}}}")
            if validate(self.root(entry_edits=[reuse], order_edits=[reuse]), vm_module).structural_pass:
                problems.append("validator accepted: b2 citing b1's issuance record 206")
            if not validate(self.root(), vm_module).structural_pass:
                problems.append("validator refused b2 citing its own issuance record")
        elif probe in ("validator", "duplicate"):
            variants = dict(REFUSED_VARIANTS) if probe == "validator" else {"second batch": SECOND_BATCH_UNDER_B1_ORDER}
            for name, edits in variants.items():
                root = self.root(**edits)
                if validate(root, vm_module).structural_pass:
                    problems.append(f"validator accepted: {name}")
        return problems

    def exemption_probe(self, probe, module) -> list[str]:
        sources = {
            "host name value": apply(TLS_SOURCE, LOOPBACK_LINE, 'LOOPBACK = "api.openalex.org"\n'),
            "localhost literal": apply(TLS_SOURCE, '"""Close with SO_LINGER 0', '"""Not localhost. Close with SO_LINGER 0'),
            "named destination": apply(TLS_SOURCE, CREATE_SERVER, "_socket.create_server((HOST, 0))"),
            "vacuous": LOOPBACK_LINE,  # LOOPBACK assigned correctly, but no address to check
            "requested host": apply(TLS_SOURCE, SUPER_INIT, "super().__init__(host, port, timeout=timeout, context=test_context)"),
        }
        if probe in sources:
            return [] if module.loopback_address_problems(sources[probe]) else [f"not caught: {probe}"]
        outside = {"reach-through": REACH_THROUGH_CAUGHT[0], "alias": REACH_THROUGH_CAUGHT[1],
                   "serving": "listener.bind(('0.0.0.0', 0))"}[probe]
        return [] if module.socket_uses(outside) else [f"not caught: {probe}"]

    def probe(self, label, target, old, new, probe, index):
        module = self.module(index, target, old, new)
        if target == NET:
            return self.exemption_probe(probe, module)
        if target == VAL:
            return self.binding_probe(probe, vm_module=module)
        if target == FIN:
            return self.binding_probe(probe, finalize_module=module)
        return self.binding_probe(probe, capture_module=module)

    def test_unmutated_probes_pass(self):
        for probe in sorted({m[4] for m in BINDING_MUTANTS + EQUIVALENT_BINDING_MUTANTS}):
            with self.subTest(probe=probe):
                self.assertEqual(self.binding_probe(probe), [])
        for probe in sorted({m[4] for m in EXEMPTION_MUTANTS + EQUIVALENT_EXEMPTION_MUTANTS}):
            with self.subTest(probe=probe):
                self.assertEqual(self.exemption_probe(probe, NETINSPECT), [])

    def test_each_binding_and_exemption_mutant_is_killed(self):
        survivors = []
        for index, (label, target, old, new, probe) in enumerate(BINDING_MUTANTS + EXEMPTION_MUTANTS):
            problems = self.probe(label, target, old, new, probe, index)
            print(f"\n[te18] mutant {label}: {'KILLED' if problems else 'SURVIVED'} by {probe}"
                  + (f" ({problems[0][:100]})" if problems else ""))
            if not problems:
                survivors.append(label)
        self.assertEqual(survivors, [], "surviving mutants")

    def test_equivalent_mutants_are_reported(self):
        for index, (label, target, old, new, probe) in enumerate(EQUIVALENT_BINDING_MUTANTS + EQUIVALENT_EXEMPTION_MUTANTS, start=100):
            problems = self.probe(label, target, old, new, probe, index)
            print(f"\n[te18] equivalent-candidate mutant {label}: {'KILLED' if problems else 'SURVIVED'} by {probe}")


if __name__ == "__main__":
    unittest.main()
