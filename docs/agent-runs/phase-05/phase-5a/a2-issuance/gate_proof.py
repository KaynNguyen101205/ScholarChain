"""Scratch gate proof (work order 5A-DSE-8, git-ignored). No network: sockets are disabled for the whole process and the
transport builder is replaced by a failure, as test_main_refuses_the_draft_order_before_building_a_transport does.

Usage: python3 -I -B gate_proof.py <proof repo root>
Run A: Stage R through cap.main on the proof copy as is. The private DBLP export (datasets/cache/derived/...) is NOT copied
       into the proof (this order forbids reading datasets/cache beyond what tests do), so the gate is expected to pass every
       validator, state, pin and policy check and then refuse at the export read.
Run B: Stage R again, with cap.load_policy wrapped so that dblp_side.path and dblp_side.sha256 point at a synthetic export
       holding the policy's own 30 conf/dac years. The policy file, its sha256 pin and every validator check are the real
       ones. Expected: the gate passes and main reaches the (replaced) transport builder.
Run C: Stage F with a dummy --confirmation. Expected: refused for PIN_NOT_CONFIRMED before the confirmation is read.
"""
import hashlib
import io
import socket
import sys
from pathlib import Path

ROOT = Path(sys.argv[1]).resolve()
sys.path.insert(0, str(ROOT / "datasets" / "scripts"))


def _no_network(*_args, **_kwargs):
    raise RuntimeError("network disabled in the gate proof")


socket.socket = _no_network  # type: ignore[assignment]
socket.create_connection = _no_network  # type: ignore[assignment]
socket.getaddrinfo = _no_network  # type: ignore[assignment]

import capture_openalex_venue_year as cap  # noqa: E402
import validate_manifest as vm  # noqa: E402

print(f"capture module: {Path(cap.__file__).resolve()}")
print(f"cap.REPO_ROOT={cap.REPO_ROOT}  vm.REPO_ROOT={vm.REPO_ROOT}  proof root={ROOT}")
assert cap.REPO_ROOT == ROOT and vm.REPO_ROOT == ROOT, "the proof must run the proof copy's capture and validator"


class TransportBuildReached(Exception):
    """Raised by the replaced transport builder: the gate passed and main asked for a transport."""


reached = []


def fake_builder():
    reached.append(True)
    raise TransportBuildReached("transport builder reached (replaced; no transport is built)")


cap.build_real_transport = fake_builder
cache = ROOT / cap.CACHE_DIR


def run(label, argv):
    out, err = io.StringIO(), io.StringIO()
    before = len(reached)
    code = cap.main(argv, repo_root=ROOT, out=out, err=err)
    print(f"[{label}] argv={argv} exit={code} transport_builder_reached={len(reached) > before}")
    for line in (out.getvalue() + err.getvalue()).splitlines():
        print(f"[{label}]   {line}")
    return code


print(f"exit codes: OK={cap.EXIT_OK} STOPPED={cap.EXIT_STOPPED} USAGE={cap.EXIT_USAGE} REFUSED={cap.EXIT_REFUSED}")
code_a = run("A stage R, real policy, export absent", ["--stage-r", "--execute"])

real_load_policy = cap.load_policy
policy, policy_sha = real_load_policy(ROOT)
synthetic = "".join(f'<inproceedings key="conf/dac/Synthetic{year}"><year>{year}</year></inproceedings>'
                    for year in policy["dblp_side"]["strata"])
synthetic_bytes = f"<dblp>{synthetic}</dblp>".encode("ascii")
synthetic_rel = "synthetic/dac-strata-standin.xml"
(ROOT / "synthetic").mkdir(exist_ok=True)
(ROOT / synthetic_rel).write_bytes(synthetic_bytes)


def wrapped_load_policy(repo_root):
    loaded, sha = real_load_policy(repo_root)
    loaded["dblp_side"]["path"] = synthetic_rel
    loaded["dblp_side"]["sha256"] = hashlib.sha256(synthetic_bytes).hexdigest()
    return loaded, sha  # the real policy file's sha256, checked by the gate against the manifest pin


cap.load_policy = wrapped_load_policy
code_b = run("B stage R, synthetic export stand-in", ["--stage-r", "--execute"])
cap.load_policy = real_load_policy
code_c = run("C stage F", ["--stage-f", "--execute", "--confirmation", "x.json"])
print(f"policy sha256 (real file) {policy_sha}")
print(f"batch cache directory exists after the runs: {cache.exists()} ({cache})")
print(f"summary: A={code_a} B={code_b} C={code_c} transport_builder_calls={len(reached)}")
