#!/usr/bin/env python3
"""Dry-run acquisition planner for datasets/dataset-manifest.yaml.

This script prints what an acquisition would involve and the recorded execution state: the
stage value and authorized limits, each route's retrieval status, whether a valid execution
work-order record exists, and the computed readiness. It makes no network calls, writes no
files, and downloads nothing. It never executes anything, and any execution or download flag
is refused before the manifest is read.

Exit codes:
  0  plan printed
  1  the manifest is structurally invalid, so no plan is printed
  2  usage error, or the manifest file cannot be read
  4  execution or download refused

A plan with blocked sources still exits 0, because printing a plan is not acquisition.

Run with Python's -B flag so that no bytecode is written:
  python3 -B datasets/scripts/plan_acquisition.py [--source NAME] [--mode NAME]
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path
from typing import Any, Optional

import acquire_dblp
from validate_manifest import (
    CODE_PRESENT_STATUS,
    DEFAULT_MANIFEST,
    MODES,
    Blocker,
    ValidationResult,
    load_yaml_strict,
    validate_text,
)

EXIT_PLANNED = 0
EXIT_INVALID_MANIFEST = 1
EXIT_USAGE = 2
EXIT_REFUSED = 4

ROUTE_PREFIXES = tuple(f"{mode}/" for mode in MODES)
ORDER_ARGUMENT_RE = re.compile(r"--work-order\s+(\S+)")

REFUSAL = (
    "REFUSED: acquisition execution is NOT IMPLEMENTED in this stage. "
    "No network request was made and nothing was downloaded. "
    "A future work order must authorize bounded acquisition and its execution path."
)


def _describe(item: Any) -> str:
    """Render a status mapping without inventing a value for an unknown one."""
    if not isinstance(item, dict):
        return str(item)
    status = item.get("status")
    scope = f" ({item['scope']})" if "scope" in item else ""
    if "value_bytes" in item:
        return f"{item['value_bytes']} bytes, {status}{scope}"
    if "publisher_figure" in item:
        return f"{item['publisher_figure']}, publisher figure, {status}{scope}"
    if "value" in item:
        return f"{item['value']}, {status}{scope}"
    return f"{status}. Next step: {item.get('next_step')}"


def _artifact_lines(doc: dict, source: str) -> list[str]:
    """Locally acquired artifacts recorded in the manifest. These are records of bytes held, not authorization."""
    entry = doc.get("datasets", {}).get(source)
    artifacts = entry.get("locally_acquired_artifacts") if isinstance(entry, dict) else None
    if not isinstance(artifacts, list) or not artifacts:
        return ["  acquired artifacts recorded: none"]
    lines = [f"  acquired artifacts recorded: {len(artifacts)}. Records of bytes held locally, not authorization:"]
    for item in artifacts:
        if isinstance(item, dict):
            lines.append(f"    - {item.get('artifact_id')}: {item.get('byte_size')} bytes, sha256 {item.get('file_sha256')}, run {item.get('run_id')}")
    return lines


def _prerequisite_line(doc: dict) -> str:
    for item in doc.get("shared_prerequisites", []):
        if isinstance(item, dict) and item.get("id") == "SP-ACQUISITION-WORK-ORDER":
            return f"  current-order prerequisite SP-ACQUISITION-WORK-ORDER: {item.get('status')} (SATISFIED means a current, unconsumed execution work order exists; OPEN means new human authorization is required before any transfer)"
    return "  current-order prerequisite SP-ACQUISITION-WORK-ORDER: not found"


def _execution_lines(
    source: str, mode: str, route: dict, state: str, gates: Optional[dict], doc: Optional[dict] = None
) -> list[str]:
    """What is recorded about running this route. Code present, authorization, and readiness are separate."""
    retrieval = route.get("retrieval")
    status = retrieval.get("status") if isinstance(retrieval, dict) else None
    lines = [f"  retrieval status: {status}"]
    if status not in (CODE_PRESENT_STATUS, "IMPLEMENTED"):
        lines.append("  downloader code: NOT IMPLEMENTED for this route")
        lines.append("  execution: NOT IMPLEMENTED for this route, so nothing here could run it")
        return lines
    script = retrieval.get("script")
    lines.append(f"  downloader code: PRESENT at {script}. Code present is not authorization")
    lines.append(f"  computed route readiness: {state}")
    if gates is None:
        lines.append("  execution work order and gates: not evaluated by this planner for this route")
    else:
        order = gates.get("order")
        record_status = gates.get("order_record_status")
        if record_status is not None:
            lines.append(
                f"  execution order record: order_status {record_status}. ISSUED is the only execution-eligible state, "
                "and CONSUMED is a terminal record state that the downloader refuses"
            )
        if doc is not None:
            lines.append(_prerequisite_line(doc))
            lines += _artifact_lines(doc, source)
        if order is not None:
            lines.append(
                f"  execution work order: VALID ({order.order_id}), bounds {order.max_head} HEAD, "
                f"{order.max_get} GET, {order.max_body_bytes} body bytes. A valid record is not a readiness result"
            )
        else:
            lines.append("  execution work order: NONE VALID")
        reasons = gates.get("reasons", [])
        if reasons:
            lines.append(f"  downloader execution gates: {len(reasons)} unmet, execution would be REFUSED before any network use:")
            lines += [f"    - {reason}" for reason in reasons]
        else:
            lines.append("  downloader execution gates: all CLEAR for the downloader's own checks")
        lines.append(
            "  any future execution needs a new human work order, a new order record with order_status ISSUED, "
            "a route that computes READY, and an official code-reviewer APPROVE. This planner never executes and refuses --execute"
        )
    lines.append(f"  downloader dry run: {retrieval.get('downloader_dry_run_command')}")
    return lines


def _route_lines(
    source: str,
    mode: str,
    route: dict,
    route_blockers: list[Blocker],
    state: str,
    gates: Optional[dict] = None,
    doc: Optional[dict] = None,
) -> list[str]:
    lines = [f"SOURCE {source} / MODE {mode}"]
    if route.get("status") == "NOT_PLANNED":
        lines.append(f"  route status: NOT_PLANNED. {route.get('reason')}")
        return lines
    lines.append(f"  acquisition mode: {route.get('mode')}")
    lines.append(f"  route status: {route.get('status')}")
    lines.append(f"  mode readiness: {state}")
    if mode == "bulk_extract":
        lines.append(f"  release identity: {route['release_binding']['release_id']}")
    else:
        lines.append(f"  capture identity: {route['capture_identity']['capture_id_field']}, no release identifier")
    lines.append("  proposed source:")
    for item in route.get("distribution_routes", []):
        lines.append(f"    - {item.get('route_id')}: {item.get('value') or item.get('proposed_url') or '(no location recorded)'} [{item.get('status')}]")
    destination = route.get("acquisition_destination")
    if isinstance(destination, dict) and destination.get("kind") == "LOCAL_CACHE":
        lines.append(
            f"  proposed destination: LOCAL_CACHE {destination.get('path')} "
            f"({destination.get('status')}; this planner creates nothing here)"
        )
        lines.append(f"  future cloud destination, not selected: {route.get('s3_raw_prefix')} (unresolved placeholder)")
    else:
        lines.append(f"  proposed destination: {route.get('s3_raw_prefix')} (unresolved placeholder)")
    profile = route.get("proposed_first_execution_profile")
    if isinstance(profile, dict):
        lines.append(f"  proposed first-execution profile, not authorization [{profile.get('status')}]:")
        lines.append(f"    - advisory source: {profile.get('advisory_source')}, not verified by Claude")
        for key in (
            "allowed_host",
            "max_head_requests",
            "max_get_requests",
            "automatic_retries",
            "resume",
            "http_response_body_cap_bytes",
            "decompressed_xml_materialization",
            "streaming_memory_bound_bytes",
        ):
            lines.append(f"    - {key}: {profile.get(key)}")
    lines.append(f"  expected transfer: {_describe(route.get('expected_transfer_size'))}")
    observed = route.get("observed_service_limits", [])
    if observed:
        lines.append("  observed service limits, inherited from Phase 3A and not re-checked:")
        for item in observed:
            lines.append(f"    - {item.get('quote')} [{item['evidence']['observed_at']}]")
    limits = route.get("proposed_limits", {})
    lines.append(f"  recorded limits [{limits.get('status')}], not an execution:")
    for limit in limits.get("limits", []):
        lines.append(f"    - {limit}")
    lines.append("  missing prerequisites for this mode:")
    prefix = f"{mode}/"
    mine = [item for item in route_blockers if item.identifier.startswith(prefix)]
    for item in mine:
        lines.append(f"    - {item.kind} {item.identifier[len(prefix):]}: {item.detail} Next step: {item.next_step}")
    if not mine:
        lines.append("    - none specific to this mode")
    deferred = route.get("deferred_downstream_requirements", [])
    if deferred:
        lines.append("  deferred to later stages, not prerequisites of retrieval:")
        for item in deferred:
            lines.append(f"    - {item.get('item')} [{item.get('status')}] ({item.get('applies_to_stage')})")
    lines += _execution_lines(source, mode, route, state, gates, doc)
    return lines


def render_plan(doc: dict, result: ValidationResult, source: str, mode: str, gates: Optional[dict] = None) -> list[str]:
    limits = doc["stage"]["authorized_limits"]
    execution = doc["stage"]["acquisition_execution"]
    lines = [
        "DRY RUN. No network request is made and nothing is downloaded.",
        f"Stage acquisition_execution: {execution}",
        f"Authorized limits this stage: network_requests={limits['network_requests']} payload_bytes={limits['payload_bytes']}",
        "These stage values are HISTORICAL ceilings of the consumed Phase 3E authorization, kept so the retained artifacts stay valid. They are not reusable permission, make no route READY, and run nothing. Readiness is computed per route below.",
        f"Structural validity: {'PASS' if result.structural_pass else 'FAIL'}",
        "",
    ]
    names = list(doc["datasets"]) if source == "all" else [source]
    for name in names:
        entry = doc["datasets"][name]
        readiness = result.readiness[name]
        lines.append(f"=== {name}: acquisition readiness {readiness.state} ===")
        general = [item for item in readiness.blockers if not item.identifier.startswith(ROUTE_PREFIXES)]
        lines.append("Missing prerequisites for every mode of this source:")
        for item in general:
            lines.append(f"  - {item.kind} {item.identifier}: {item.detail} Next step: {item.next_step}")
        if not general:
            lines.append("  - none")
        for route_mode in MODES if mode == "all" else [mode]:
            route = entry["planned_acquisition_routes"][route_mode]
            state = readiness.modes[route_mode]
            route_gates = gates if (name == acquire_dblp.SOURCE and route_mode == acquire_dblp.MODE) else None
            lines.extend(_route_lines(name, route_mode, route, readiness.route_blockers, state, route_gates, doc))
        lines.append("")
    return lines


def _dblp_gates(doc: dict, text: str) -> Optional[dict]:
    """The downloader's own gate evaluation for the DBLP route, with no network use.

    The work-order path is read from the recorded downloader command, and the downloader validates
    it strictly. Nothing is created, and nothing is requested.
    """
    try:
        command = doc["datasets"]["dblp"]["planned_acquisition_routes"]["bulk_extract"]["retrieval"]["downloader_execute_command"]
    except (KeyError, TypeError):
        return None
    match = ORDER_ARGUMENT_RE.search(command) if isinstance(command, str) else None
    order_path = match.group(1) if match else None
    gates = acquire_dblp.evaluate_gates(text, acquire_dblp.vm.REPO_ROOT, order_path)
    gates["order_record_status"] = _order_record_status(order_path)
    return gates


def _order_record_status(order_path: Optional[str]) -> Optional[str]:
    """The order_status written in the order record, read only for display. Validation stays in the downloader."""
    if not order_path:
        return None
    problem = acquire_dblp.check_order_path(acquire_dblp.vm.REPO_ROOT, order_path)
    if problem:
        return None
    try:
        record = load_yaml_strict((acquire_dblp.vm.REPO_ROOT / order_path).read_text(encoding="utf-8"))
    except Exception:  # display only: an unreadable record is simply not shown
        return None
    status = record.get("order_status") if isinstance(record, dict) else None
    return status if isinstance(status, str) else None


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(
        description="Print a dry-run acquisition plan with the recorded execution state. It never executes anything.",
        epilog="Exit codes: 0 plan printed; 1 invalid manifest; 2 usage or unreadable manifest; "
        "4 execution or download refused.",
        allow_abbrev=False,
    )
    parser.add_argument("--manifest", type=Path, default=DEFAULT_MANIFEST)
    parser.add_argument("--source", default="all", help="dblp, openalex, crossref, orcid, or all")
    parser.add_argument("--mode", default="all", help="bulk_extract, live_api, or all")
    parser.add_argument("--dry-run", action="store_true", help="the default and only supported behaviour")
    parser.add_argument("--execute", action="store_true", help="refused in this stage")
    parser.add_argument("--download", action="store_true", help="refused in this stage")
    parser.add_argument("--allow-download", action="store_true", help="refused in this stage")
    args = parser.parse_args(argv)

    if args.execute or args.download or args.allow_download:
        print(REFUSAL, file=sys.stderr)
        return EXIT_REFUSED

    if args.mode != "all" and args.mode not in MODES:
        print(f"ERROR: unknown mode {args.mode}", file=sys.stderr)
        return EXIT_USAGE
    try:
        text = args.manifest.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError) as exc:
        print(f"ERROR: cannot read manifest: {exc}", file=sys.stderr)
        return EXIT_USAGE
    result = validate_text(text)
    if not result.structural_pass:
        print("ERROR: the manifest is structurally invalid, so no plan is printed.", file=sys.stderr)
        for issue in result.issues:
            print(f"  {issue}", file=sys.stderr)
        return EXIT_INVALID_MANIFEST

    doc = load_yaml_strict(text)
    if args.source != "all" and args.source not in doc["datasets"]:
        print(f"ERROR: unknown source {args.source}", file=sys.stderr)
        return EXIT_USAGE
    print("\n".join(render_plan(doc, result, args.source, args.mode, _dblp_gates(doc, text))))
    return EXIT_PLANNED


if __name__ == "__main__":
    sys.exit(main())
