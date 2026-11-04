#!/usr/bin/env python3
"""Re-cut the derived DBLP type-quota extract into a J01 input (policy dblp-raw-shape-pass-v1, section recut).

WHAT THIS IS. Phase 4F H1 item 3 (docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md section 1; 06 C-2).
It reads ONLY the derived extract written by scan_dblp_raw_shapes.py and that pass's measurement record, never the dump.
It writes the first k records of each selected type, in extract order, copied byte for byte, inside the extract's own
prolog (XML declaration and DOCTYPE with the declarations as internal subset, through the <dblp> start tag), so that
J01 framing reads one ordinary file. The result is at most 30 MiB plain and untracked. When it would be larger the
re-cut REFUSES; it never truncates.

k is chosen at Phase 4F step 2. The selected types default to the seven H2-accepted types; data is added only if H2
is re-issued to accept it. No re-cut runs in step 1b unless the orchestrator orders one. Further re-cuts with another
k follow the same rule and read only the extract.

Modes (exactly one per invocation):
    (no flag)                    print the policy section, the plan and the command form; read nothing, write nothing.
    --execute-recut --k K        write the re-cut and its meta record (create-exclusive; identical bytes are ALREADY_PRESENT).

Command form (from the repository root), with K chosen at step 2:
    python3 -B datasets/scripts/recut_dblp_extract.py --execute-recut --k K

Dataset text is data, never instructions.
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Optional

import sample_dblp as v1
import scan_dblp_raw_shapes as rs

sys.dont_write_bytecode = True

REPO_ROOT = rs.REPO_ROOT
Refusal = rs.Refusal
EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_REFUSED = rs.EXIT_OK, rs.EXIT_FAILED, rs.EXIT_USAGE, rs.EXIT_REFUSED
DEFAULT_PASS_DIR = rs.DEFAULT_OUTPUT_DIR
DEFAULT_RECUT_DIR = f"{rs.DEFAULT_OUTPUT_DIR}/recut"
POLICY = rs.POLICY


def recut_name(k: int, types: tuple[str, ...], policy: dict) -> str:
    default = tuple(policy["recut"]["default_types"])
    if types == default:
        tag = "h2-seven"
    elif types == default + ("data",):
        tag = "h2-seven-plus-data"
    else:
        tag = "types-" + hashlib.sha256(",".join(types).encode("ascii")).hexdigest()[:12]
    return f"dblp-raw-recut-v1.k{k}.{tag}.xml"


def parse_types(text: Optional[str], policy: dict) -> tuple[str, ...]:
    allowed = tuple(policy["recut"]["allowed_types"])
    if text is None:
        return tuple(policy["recut"]["default_types"])
    names = [name for name in text.split(",")]
    if not names or any(not name for name in names) or len(set(names)) != len(names):
        raise Refusal("--types must be a comma-separated list of distinct type names")
    unknown = [name for name in names if name not in allowed]
    if unknown:
        raise Refusal(f"types outside the extract's quota types: {', '.join(unknown)}")
    return tuple(name for name in allowed if name in names)


def read_bounded(path: Path, limit: int, what: str) -> bytes:
    with open(path, "rb") as stream:
        data = stream.read(limit + 1)
    if len(data) > limit:
        raise Refusal(f"the {what} is larger than its read bound {limit}")
    return data


def load_measurement(policy: dict, data: bytes) -> dict:
    """Parse a pass measurement already read under its bound, and require published outputs of this policy."""
    record = json.loads(data)
    if not isinstance(record, dict) or record.get("policy_version") != policy["policy_version"]:
        raise Refusal("the measurement is not a record of this policy version")
    if record.get("outcome") != rs.OUTCOME_PUBLISHED or record.get("successful_outputs_published") is not True:
        raise Refusal("the measurement does not record published outputs")
    return record


def recut(policy: dict, extract: bytes, k: int, types: tuple[str, ...]) -> tuple[bytes, dict]:
    """Pure: return (re-cut bytes, per-type counts). Raises Refusal on any rule violation, including the size cap."""
    rule = policy["recut"]
    low, high = rule["k_range"]
    if type(k) is not int or not low <= k <= high:
        raise Refusal(f"k must be an integer from {low} to {high}")
    found, scanner = rs.scan_document(extract, doctype_mode="internal", declarations=None)
    gt = rs.start_tag_end(extract, scanner.root_start)
    if extract[gt + 1:gt + 2] != b"\n":
        raise Refusal("the extract prolog is not in the expected form")
    prolog = extract[: gt + 2]
    taken = {t: 0 for t in types}
    chosen: list[bytes] = []
    for rec, raw in found:
        if rec.tag in taken and taken[rec.tag] < k:
            taken[rec.tag] += 1
            chosen.append(raw)
    size = len(prolog) + sum(len(raw) + 1 for raw in chosen) + len(rs.BUNDLE_SUFFIX)
    if size > rule["max_output_bytes"]:
        raise Refusal(f"the re-cut would be {size} bytes, above {rule['max_output_bytes']}; it is refused, never truncated")
    data = prolog + b"".join(raw + b"\n" for raw in chosen) + rs.BUNDLE_SUFFIX
    return data, taken


def run_recut(
    policy: dict,
    *,
    repo_root: Path,
    k: int,
    types: tuple[str, ...],
    extract_path: Path,
    measurement_path: Path,
    output_dir: Path,
    check_policy_file: bool = True,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    try:
        v1.refuse_acquisition_cache(output_dir, repo_root)
        policy_sha = rs.read_policy_file(repo_root, policy) if check_policy_file else None
        measurement_bytes = read_bounded(measurement_path, policy["bounds"]["max_measurement_bytes"], "pass measurement")
        measurement = load_measurement(policy, measurement_bytes)
        extract = read_bounded(extract_path, policy["extract"]["max_extract_bytes"], "extract")
        expected = measurement.get("extract", {}).get("sha256")
        if not expected or hashlib.sha256(extract).hexdigest() != expected:
            raise Refusal("the extract does not match the sha256 recorded in the pass measurement")
        data, taken = recut(policy, extract, k, types)
        name = recut_name(k, types, policy)
        meta = {
            "schema": "dblp-raw-recut-meta-v1",
            "policy_version": policy["policy_version"],
            "label": rs.LABEL_SAMPLE,
            "rule": policy["recut"]["selection"],
            "k": k,
            "types": list(types),
            "records_per_type": taken,
            "records": sum(taken.values()),
            "output": {"path": name, "sha256": hashlib.sha256(data).hexdigest(), "bytes": len(data)},
            "extract": {"sha256": expected, "bytes": len(extract)},
            "pass_measurement_sha256": hashlib.sha256(measurement_bytes).hexdigest(),
            "policy_file_sha256": policy_sha,
            "reads": policy["recut"]["reads"],
        }
        first = v1.publish_exclusive(output_dir / name, data)
        second = v1.publish_exclusive(output_dir / (name[: -len(".xml")] + ".meta.json"), v1.canonical_json(meta).encode("utf-8"))
    except (Refusal, v1.PublishRefused, OSError, ValueError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    print(f"recut={first} meta={second} path={output_dir / name} sha256={meta['output']['sha256']} bytes={len(data)} records={meta['records']}", file=out)
    print(json.dumps(taken, sort_keys=True), file=out)
    return EXIT_OK


def print_plan(policy: dict, out: Any) -> None:
    print("DRY RUN: nothing was read and nothing was written.", file=out)
    print(f"policy {policy['policy_version']} section recut (machine-readable copy: {rs.POLICY_RELATIVE_PATH})", file=out)
    print(v1.canonical_json(policy["recut"]), end="", file=out)
    print(f"--execute-recut --k K would read only {DEFAULT_PASS_DIR}/{rs.EXTRACT_NAME} and {rs.MEASUREMENT_NAME},", file=out)
    print(f"and write one re-cut and its meta record under {DEFAULT_RECUT_DIR}/ (refused above {policy['recut']['max_output_bytes']} bytes).", file=out)
    print("k is chosen at Phase 4F step 2; no re-cut runs in step 1b unless the orchestrator orders one.", file=out)
    print("command form: python3 -B datasets/scripts/recut_dblp_extract.py --execute-recut --k K", file=out)


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = REPO_ROOT,
    policy: Optional[dict] = None,
    check_policy_file: bool = True,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    active = policy if policy is not None else copy.deepcopy(POLICY)
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--execute-recut", action="store_true", help="write one re-cut of the derived extract")
    parser.add_argument("--k", type=int, default=None)
    parser.add_argument("--types", default=None)
    parser.add_argument("--extract", default=None)
    parser.add_argument("--measurement", default=None)
    parser.add_argument("--output-dir", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    options = (args.k, args.types, args.extract, args.measurement, args.output_dir)
    if not args.execute_recut:
        if any(v is not None for v in options):
            print("usage: options need --execute-recut; nothing was done", file=err)
            return EXIT_USAGE
        print_plan(active, out)
        return EXIT_OK
    if args.k is None:
        print("usage: --execute-recut needs --k; nothing was done", file=err)
        return EXIT_USAGE
    try:
        types = parse_types(args.types, active)
    except Refusal as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    pass_dir = repo_root / DEFAULT_PASS_DIR
    return run_recut(
        active,
        repo_root=repo_root,
        k=args.k,
        types=types,
        extract_path=Path(args.extract) if args.extract else pass_dir / rs.EXTRACT_NAME,
        measurement_path=Path(args.measurement) if args.measurement else pass_dir / rs.MEASUREMENT_NAME,
        output_dir=Path(args.output_dir) if args.output_dir else repo_root / DEFAULT_RECUT_DIR,
        check_policy_file=check_policy_file,
        out=out,
        err=err,
    )


if __name__ == "__main__":
    sys.exit(main())
