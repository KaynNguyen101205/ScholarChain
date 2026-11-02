#!/usr/bin/env python3
"""Bounded offline prefix sampler, attempt 2 (policy dblp-prefix-sample-v2) for the held DBLP dump.

WHAT THIS IS. Attempt 1 (policy dblp-prefix-sample-v1, datasets/scripts/sample_dblp.py) stopped by RECORD_LIMIT
after 20,000 completed top-level records, all of them incollection/book/proceedings, so it selected nothing:
a correct bounded EMPTY_SELECTION outcome, not a parser failure. Its record bound counted ineligible kinds.
This script changes ONLY the stopping rule. Everything else (eligible kinds article and inproceedings, the
four strata, hash ranking, the 50-per-stratum quota, tie-break, per-record bounds, 200 selected, 2.5 MiB
bundle, 20-record / 64 KiB tracked subset, export rules, DOI-URL rule, parser safety, create-exclusive
outputs, refusal inside the acquisition cache) is the v1 code, imported unchanged from sample_dblp.py.

The rank input uses the v2 policy version string (see rank_digest framing). That is intended: v2 ranks differ
from v1 ranks and a v2 bundle is not interchangeable with a v1 bundle.

Stopping rule (the only change). A scan stops at the first of:
    ELIGIBLE_RECORD_LIMIT        20,000 completed ELIGIBLE records considered
    COMPRESSED_BYTES_LIMIT       64 MiB compressed bytes delivered by wrapped reads
    DECOMPRESSED_BYTES_LIMIT     512 MiB decompressed bytes delivered to the parser
    EOF                          the dump ends
Those four are bounded stops. PARSE_ERROR, DECODE_ERROR, WALL_CLOCK_ABORT (120 s), MEMORY_ABORT,
EXTERNAL_RESOURCE_REJECTED, OUTPUT_LIMIT, INPUT_REFUSED and INTERNAL_ERROR are failures: no sample is published.
The address-space limit is 512 MiB (RLIMIT_AS).

"Eligible record considered" means: a COMPLETED top-level child of <dblp> whose tag is article or
inproceedings, counted when its end tag is processed, whether it is then selected, ranked and later displaced,
or skipped for a documented reason (oversized, too many authors, no key, duplicate key, ...). Every completed
article or inproceedings record counts exactly once. A record cut off by a byte bound or EOF is not completed and
is not counted. When the count reaches 20,000 the scan stops immediately, so record 20,001 is never considered.
Ineligible kinds (incollection, book, proceedings, www, ...) never consume this allowance, but their bytes and
the elapsed time still consume the byte and time budgets.

Counters kept separately: all completed top-level records scanned (by tag), eligible records considered,
selected records. Zero selected records is labelled outcome EMPTY_SELECTION in the measurement and on the CLI,
and the export step refuses such a bundle. Ratios with a zero denominator are "N/A", never 0.0. Zero eligible
records do not establish absence of DOI URLs or authors in ineligible records, which this run never inspects.

Modes (exactly one per invocation):
    (no flag)           print the policy, plan and exact command; read nothing, write nothing.
    --execute-sampling  scan the held dump prefix once and write the v2 derived bundle and measurement.
    --export-subset     read ONLY the v2 derived bundle (never the dump); refuses an empty selection.

Exact command for the single real execution (from the repository root):
    python3 -B datasets/scripts/sample_dblp_v2.py --execute-sampling

Once the dump has been opened the execution is consumed, whatever the exit code: there is no retry, resume,
offset seeking or second attempt. Limits are delivered-byte and limit enforcement inside this process, not
physical disk-I/O limits. Not a validating parser; no DTD validation is claimed.
"""
from __future__ import annotations

import argparse
import copy
import gzip
import json
import os
import sys
import time
import zlib
from pathlib import Path
from typing import Any, Callable, Optional
from xml.parsers import expat

import sample_dblp as v1  # unchanged attempt-1 code; its sha256 is recorded in every v2 measurement

sys.dont_write_bytecode = True

REPO_ROOT = v1.REPO_ROOT
MIB, KIB = v1.MIB, v1.KIB
Refusal = v1.Refusal
LimitedReader = v1.LimitedReader

POLICY_VERSION = "dblp-prefix-sample-v2"
POLICY_RELATIVE_PATH = "datasets/sampling-policy/dblp-prefix-sample-v2.json"
DEFAULT_INPUT = v1.DEFAULT_INPUT
DEFAULT_DTD = v1.DEFAULT_DTD
DEFAULT_OUTPUT_DIR = "datasets/cache/derived/dblp/2026-10-03-policy-v2"
DEFAULT_SUBSET_DIR = v1.DEFAULT_SUBSET_DIR
ELIGIBLE_RECORD_LIMIT = 20000

BUNDLE_NAME = "dblp-prefix-sample-v2.sample.jsonl"
MEASUREMENT_NAME = "dblp-prefix-sample-v2.measurement.json"
FAILURE_NAME = "dblp-prefix-sample-v2.failure.json"
PROBE_NAME = ".dblp-prefix-sample-v2.write-probe"

BOUNDED_STOPS = ("ELIGIBLE_RECORD_LIMIT", "COMPRESSED_BYTES_LIMIT", "DECOMPRESSED_BYTES_LIMIT", "EOF")
FAILURE_STOPS = (
    "PARSE_ERROR", "DECODE_ERROR", "WALL_CLOCK_ABORT", "MEMORY_ABORT", "EXTERNAL_RESOURCE_REJECTED",
    "OUTPUT_LIMIT", "INPUT_REFUSED", "INTERNAL_ERROR",
)
EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_REFUSED = v1.EXIT_OK, v1.EXIT_FAILED, v1.EXIT_USAGE, v1.EXIT_REFUSED

OUTCOME_EMPTY, OUTCOME_UNDERFILLED, OUTCOME_FULL, OUTCOME_FAILED = "EMPTY_SELECTION", "UNDERFILLED", "FULL", "FAILED_NO_SAMPLE"

ELIGIBLE_DEFINITION = (
    "a completed top-level article or inproceedings record, counted once when its end tag is processed, "
    "whether selected, displaced after ranking, or skipped for a documented reason; incomplete trailing "
    "records and ineligible kinds are not counted"
)

POLICY: dict[str, Any] = copy.deepcopy(v1.POLICY)
POLICY["policy_version"] = POLICY_VERSION
POLICY["supersedes_note"] = (
    "Attempt 1, policy dblp-prefix-sample-v1, produced an EMPTY_SELECTION outcome (stop RECORD_LIMIT after 20,000 "
    "records: incollection 19,907, book 91, proceedings 2; zero eligible). Its record bound counted ineligible kinds. "
    "That outcome is preserved and valid; it was not a parser failure. v2 changes only the stopping rule."
)
POLICY["rank_note"] = "the rank framing hashes the policy version string, so v2 ranks intentionally differ from v1 ranks"
del POLICY["bounds"]["max_completed_records"]
POLICY["bounds"].update(
    {
        "max_eligible_records_considered": ELIGIBLE_RECORD_LIMIT,
        "max_compressed_bytes": 64 * MIB,
        "max_decompressed_bytes": 512 * MIB,
    }
)
POLICY["stopping_rule"] = {
    "eligible_record_considered": ELIGIBLE_DEFINITION,
    "ineligible_kinds_consume_eligible_allowance": False,
    "ineligible_kinds_consume_byte_and_time_budgets": True,
    "bounded_stops": list(BOUNDED_STOPS),
    "failure_stops": list(FAILURE_STOPS),
    "counters": ["completed top-level records scanned by tag", "eligible records considered", "selected records"],
}
POLICY["outputs"] = {
    "default_output_dir": DEFAULT_OUTPUT_DIR,
    "bundle": BUNDLE_NAME,
    "measurement": MEASUREMENT_NAME,
    "failure": FAILURE_NAME,
    "outcome_labels": [OUTCOME_EMPTY, OUTCOME_UNDERFILLED, OUTCOME_FULL, OUTCOME_FAILED],
    "export_refuses_empty_selection": True,
}
POLICY["metric_scopes"] = {
    "zero_denominator_ratio": "N/A (never 0.0)",
    "zero_eligible_note": "zero eligible records do not establish absence of DOI URLs or authors in ineligible records",
}


# ----------------------------------------------------------------------------------------------------------
# Scan (copy of v1.scan_prefix: it builds the Collector and maps exceptions, and both differ here)
# ----------------------------------------------------------------------------------------------------------


class Collector(v1.Collector):
    """v1 collector with the v2 stopping rule: the allowance counts eligible records, not all records."""

    def __init__(self, policy: dict, dtd_bytes: bytes, clock: Callable[[], float], start: float):
        inner = dict(policy)
        inner["bounds"] = {**policy["bounds"], "max_completed_records": sys.maxsize}  # v1 limit can never fire
        super().__init__(inner, dtd_bytes, clock, start)
        self.policy = policy
        self.eligible_limit = policy["bounds"]["max_eligible_records_considered"]
        self.eligible_considered = 0

    def _finish(self, rec: Any, tag: str) -> None:
        if rec is not None:  # rec is set exactly for article and inproceedings
            self.eligible_considered += 1
        super()._finish(rec, tag)

    def on_end(self, name: str) -> None:
        super().on_end(name)  # also runs the wall-clock check after each completed record
        if self.depth == 1 and self.eligible_considered >= self.eligible_limit and self.rec is None:
            if name in self.kinds:  # a top-level eligible record just completed
                raise v1._BoundedStop("ELIGIBLE_RECORD_LIMIT")


class ScanOutcome(v1.ScanOutcome):
    @property
    def ok(self) -> bool:
        return self.stop_reason in BOUNDED_STOPS


def scan_prefix(
    policy: dict,
    gz_path: Path,
    dtd_bytes: bytes,
    *,
    clock: Callable[[], float] = time.monotonic,
    opener: Callable[..., Any] = open,
) -> ScanOutcome:
    """Stream the bounded prefix. Returns a reason for every bound, parse error, abort or unexpected error.

    Failing to open the input raises Refusal (nothing was read). Anything after the open becomes a stop reason.
    """
    outcome = ScanOutcome()
    bounds = policy["bounds"]
    start = clock()
    collector = Collector(policy, dtd_bytes, clock, start)
    outcome.collector = collector
    comp: Optional[LimitedReader] = None
    dec: Optional[LimitedReader] = None
    try:
        handle = opener(gz_path, "rb")
    except OSError as error:
        raise Refusal(f"the input could not be opened: {error}")
    try:
        expected_size = policy["source"].get("byte_size_recorded_in_manifest")
        try:
            outcome.input_size = os.fstat(handle.fileno()).st_size
        except (AttributeError, OSError, ValueError):
            outcome.input_size = None
        if expected_size is not None and outcome.input_size is not None and outcome.input_size != expected_size:
            raise Refusal(f"input size {outcome.input_size} differs from the manifest value {expected_size}")
        comp = LimitedReader(handle, bounds["max_compressed_bytes"])
        gz = gzip.GzipFile(fileobj=comp, mode="rb")  # type: ignore[call-overload]
        dec = LimitedReader(gz, bounds["max_decompressed_bytes"], prefer_read1=True)
        parser = expat.ParserCreate()
        collector.attach(parser)
        chunk = bounds["read_chunk_bytes"]
        while True:
            collector.check_clock()
            if dec.remaining() <= 0:
                raise v1._BoundedStop("DECOMPRESSED_BYTES_LIMIT")
            try:
                data = dec.read(chunk)
            except (EOFError, OSError, zlib.error) as error:
                if comp.exhausted:
                    raise v1._BoundedStop("COMPRESSED_BYTES_LIMIT")
                raise v1._Abort("DECODE_ERROR", type(error).__name__)
            if not data:
                if comp.exhausted:
                    raise v1._BoundedStop("COMPRESSED_BYTES_LIMIT")
                parser.Parse(b"", True)
                raise v1._BoundedStop("EOF")
            parser.Parse(data, False)
    except v1._BoundedStop as stop:
        outcome.stop_reason = stop.reason
    except v1._Abort as abort:
        outcome.stop_reason, outcome.detail = abort.reason, abort.detail
    except expat.ExpatError as error:
        outcome.stop_reason, outcome.detail = "PARSE_ERROR", f"{expat.ErrorString(error.code)} at line {error.lineno}"
    except MemoryError:
        outcome.stop_reason, outcome.detail = "MEMORY_ABORT", "MemoryError"
    except Refusal as refusal:  # after the open: the execution is consumed, so it is a recorded failure (F1)
        outcome.stop_reason, outcome.detail = "INPUT_REFUSED", str(refusal)
    except Exception as error:  # anything outside the expected set is a failure, never a traceback (F1)
        outcome.stop_reason, outcome.detail = "INTERNAL_ERROR", f"{type(error).__name__}: {error}"[:300]
    finally:
        if hasattr(handle, "close"):
            handle.close()
    outcome.compressed_delivered = comp.delivered if comp else 0
    outcome.decompressed_delivered = dec.delivered if dec else 0
    outcome.duration = clock() - start
    return outcome


# ----------------------------------------------------------------------------------------------------------
# Measurement
# ----------------------------------------------------------------------------------------------------------

NEW_UNMEASURED = [
    "DOI-URL presence and authors of ineligible kinds (incollection, book, proceedings, www, ...), which are counted by tag only",
]
NEW_CAVEATS = [
    "Zero eligible records would not establish absence of DOI URLs or authors in ineligible records.",
    "Ratios with a zero denominator are N/A, never 0.0.",
    "v2 ranks use the v2 policy version string and differ from v1 ranks.",
]


def mark_na(node: Any) -> None:
    """Replace a null ratio whose total is zero by the string N/A, everywhere in the results."""
    if isinstance(node, dict):
        if "ratio" in node and node.get("total") == 0:
            node["ratio"] = "N/A"
        for value in node.values():
            mark_na(value)


def outcome_label(selected: int, strata: dict) -> str:
    if selected == 0:
        return OUTCOME_EMPTY
    return OUTCOME_UNDERFILLED if any(s["underfilled"] for s in strata.values()) else OUTCOME_FULL


def run_summary(policy: dict, outcome: ScanOutcome, rows: list[dict]) -> dict:
    c = outcome.collector
    assert c is not None
    results = v1.summarize(policy, outcome, rows)
    mark_na(results)
    results["counters"] = {
        "completed_top_level_records_scanned": c.scanned_total,
        "completed_top_level_records_by_tag": dict(sorted(c.by_tag.items())),
        "eligible_records_considered": c.eligible_considered,
        "eligible_records_considered_by_kind": dict(sorted(c.kind_scanned.items())),
        "selected_records": len(rows),
        "eligible_record_definition": ELIGIBLE_DEFINITION,
    }
    results["outcome"] = outcome_label(len(rows), results["candidates_by_stratum"]) if outcome.ok else OUTCOME_FAILED
    return {
        "schema": "dblp-prefix-sample-measurement-v2",
        "policy_version": policy["policy_version"],
        "release": policy["release"],
        "policy": policy,
        "stop_reason": outcome.stop_reason,
        "stop_detail": outcome.detail,
        "outcome": results["outcome"],
        "bytes": {
            "compressed_delivered_by_wrapped_reads": outcome.compressed_delivered,
            "decompressed_delivered_to_parser": outcome.decompressed_delivered,
            "input_file_size_observed": outcome.input_size,
        },
        "duration_seconds": round(outcome.duration, 3),
        "results": results,
        "unmeasured": v1.UNMEASURED + NEW_UNMEASURED,
        "caveats": v1.CAVEATS + NEW_CAVEATS,
    }


def identity(policy_file_sha: str, sampler_path: Path) -> dict:
    info = v1.implementation_identity(policy_file_sha, sampler_path)
    info["imported_sample_dblp_py_sha256"] = v1.sha256_hex(Path(v1.__file__).read_bytes())
    return info


def read_policy_file(repo_root: Path, policy: dict) -> str:
    text = (repo_root / POLICY_RELATIVE_PATH).read_bytes()
    if json.loads(text) != policy:
        raise Refusal("the policy file differs from the policy constants in the v2 sampler")
    return v1.sha256_hex(text)


def check_output_limits(policy: dict, bundle: bytes, measurement: bytes, selected: int) -> None:
    v1.check_output_limits(policy, bundle, measurement, selected)


def ensure_output_dir(output_dir: Path) -> None:
    """Create the output directory and prove it is writable BEFORE the scan (F2), leaving no probe file behind."""
    output_dir.mkdir(parents=True, exist_ok=True)
    probe = output_dir / PROBE_NAME
    descriptor = os.open(probe, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    try:
        os.write(descriptor, b"x")
    finally:
        os.close(descriptor)
        probe.unlink()


def run_sampling(
    policy: dict,
    *,
    repo_root: Path,
    gz_path: Path,
    dtd_path: Path,
    output_dir: Path,
    clock: Callable[[], float] = time.monotonic,
    limiter: Callable[[int], Any] = v1.apply_address_space_limit,
    check_policy_file: bool = True,
    sampler_path: Optional[Path] = None,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    bundle_path = output_dir / BUNDLE_NAME
    measurement_path = output_dir / MEASUREMENT_NAME
    failure_path = output_dir / FAILURE_NAME
    try:
        v1.refuse_acquisition_cache(output_dir, repo_root)
        existing = [p.name for p in (bundle_path, measurement_path, failure_path) if os.path.lexists(p)]
        if existing:
            raise Refusal(f"a result record already exists ({', '.join(existing)}); not scanning again")
        limiter(policy["bounds"]["address_space_bytes"])
        policy_sha = read_policy_file(repo_root, policy) if check_policy_file else v1.sha256_hex(v1.canonical_json(policy).encode())
        dtd_limit = policy["dtd"]["max_read_bytes"]
        with open(dtd_path, "rb") as stream:
            dtd_bytes = stream.read(dtd_limit + 1)
        if len(dtd_bytes) > dtd_limit:
            raise Refusal("the DTD file is larger than its read bound")
        expected = policy["dtd"].get("sha256_recorded_in_manifest")
        if expected and v1.sha256_hex(dtd_bytes) != expected:
            raise Refusal("the DTD bytes differ from the sha256 recorded in the manifest")
        info = identity(policy_sha, sampler_path or Path(__file__).resolve())
        ensure_output_dir(output_dir)  # F2: before the dump is opened, so a write failure cannot lose a scan
        outcome = scan_prefix(policy, gz_path, dtd_bytes, clock=clock)
    except (Refusal, OSError, ValueError) as refusal:
        print(f"REFUSED: {refusal}", file=err)
        return EXIT_REFUSED

    def consumed(message: str) -> int:
        print(f"FAILED: {message}; the dump was opened, so this execution is consumed and no successful sample was published", file=err)
        return EXIT_FAILED

    def write_failure(reason: str, detail: str, record: Optional[dict]) -> int:
        record = record if record is not None else {"schema": "dblp-prefix-sample-measurement-v2", "policy_version": policy["policy_version"]}
        record.update(stop_reason=reason, stop_detail=detail, outcome=OUTCOME_FAILED, successful_sample_published=False)
        results = record.get("results")
        if isinstance(results, dict):
            results["selected_total"] = 0
            results["outcome"] = OUTCOME_FAILED
            for stratum in results.get("candidates_by_stratum", {}).values():
                stratum.pop("selected", None)
                stratum.pop("underfilled", None)
        try:
            v1.publish_exclusive(failure_path, v1.canonical_json(record).encode("utf-8"))
        except (v1.PublishRefused, OSError) as error:
            print(f"failure record not written: {error}", file=err)
        return consumed(f"stop_reason={reason} {detail}")

    record: Optional[dict] = None
    try:
        rows = outcome.collector.selected() if outcome.ok and outcome.collector else []
        record = run_summary(policy, outcome, rows)
        record["implementation"] = info
        record["recorded_at_utc"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
        if not outcome.ok:
            return write_failure(outcome.stop_reason, outcome.detail, record)
        bundle = v1.build_bundle(policy, rows)
        record["successful_sample_published"] = True
        record["outputs"] = {
            "bundle": {"path": BUNDLE_NAME, "sha256": v1.sha256_hex(bundle), "bytes": len(bundle), "records": len(rows)},
            "measurement": {"path": MEASUREMENT_NAME, "sha256": "not self-recorded: a file cannot contain its own hash"},
        }
        measurement = v1.canonical_json(record).encode("utf-8")
        try:
            check_output_limits(policy, bundle, measurement, len(rows))
        except v1.OutputLimitError as error:
            record["successful_sample_published"] = False
            record.pop("outputs", None)
            return write_failure("OUTPUT_LIMIT", str(error), record)
        first = v1.publish_exclusive(bundle_path, bundle)
        second = v1.publish_exclusive(measurement_path, measurement)
    except (v1.PublishRefused, OSError) as error:
        return write_failure("INTERNAL_ERROR", f"output write failed: {type(error).__name__}: {error}"[:300], record)
    except Exception as error:  # F1: never a bare traceback after the dump was opened
        return write_failure("INTERNAL_ERROR", f"{type(error).__name__}: {error}"[:300], record)
    print(f"outcome={record['outcome']} stop_reason={outcome.stop_reason} bundle={first} measurement={second}", file=out)
    counters = record["results"]["counters"]
    print(
        f"scanned_top_level={counters['completed_top_level_records_scanned']} eligible_considered={counters['eligible_records_considered']} selected={counters['selected_records']}",
        file=out,
    )
    print(f"bundle sha256={v1.sha256_hex(bundle)} bytes={len(bundle)} records={len(rows)}", file=out)
    if record["outcome"] == OUTCOME_EMPTY:
        print("EMPTY_SELECTION: no record was selected; this is a bounded outcome, not a representative sample, and it cannot be exported", file=out)
    return EXIT_OK


# ----------------------------------------------------------------------------------------------------------
# Export (reads only the v2 derived bundle; refuses an empty selection)
# ----------------------------------------------------------------------------------------------------------


def export_subset(policy: dict, *, repo_root: Path, bundle_path: Path, subset_dir: Path, out: Any = None, err: Any = None) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    try:
        v1.refuse_acquisition_cache(subset_dir, repo_root)
        limit = policy["bounds"]["max_bundle_bytes"]
        with open(bundle_path, "rb") as stream:
            data = stream.read(limit + 1)
        if len(data) > limit:
            raise Refusal("the bundle is larger than the bundle cap")
        if not data.strip():
            raise Refusal("the bundle has zero records (EMPTY_SELECTION); an empty selection is never exported as a representative real sample")
        if not v1.parse_bundle(policy, data):
            raise Refusal("the bundle has zero records; nothing is exported")
        with open(bundle_path.with_name(MEASUREMENT_NAME), "rb") as stream:
            measurement = json.loads(stream.read(limit + 1))
        if measurement.get("policy_version") != policy["policy_version"]:
            raise Refusal("the measurement is not for this policy version")
        if measurement.get("outcome") == OUTCOME_EMPTY or measurement.get("results", {}).get("selected_total") == 0:
            raise Refusal("the measurement says EMPTY_SELECTION; an empty selection is never exported as a representative real sample")
        if measurement.get("successful_sample_published") is not True:
            raise Refusal("the measurement does not record a successfully published sample")
        if measurement.get("outputs", {}).get("bundle", {}).get("sha256") != v1.sha256_hex(data):
            raise Refusal("the bundle does not match the checksum recorded in its measurement")
    except (Refusal, OSError, ValueError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    return v1.export_subset(policy, repo_root=repo_root, bundle_path=bundle_path, subset_dir=subset_dir, out=out, err=err)


# ----------------------------------------------------------------------------------------------------------
# CLI
# ----------------------------------------------------------------------------------------------------------


def print_plan(policy: dict, out: Any) -> None:
    print("DRY RUN: nothing was read and nothing was written.", file=out)
    print(f"policy {policy['policy_version']} (machine-readable copy: {POLICY_RELATIVE_PATH})", file=out)
    print(v1.canonical_json(policy), end="", file=out)
    print("Selection is from a bounded source-order PREFIX, not a representative estimate of the corpus.", file=out)
    print(f"--execute-sampling would read {DEFAULT_INPUT} and {DEFAULT_DTD} and write under {DEFAULT_OUTPUT_DIR}/", file=out)
    print(f"--export-subset would read only the v2 derived bundle (never when empty) and write under {DEFAULT_SUBSET_DIR}/", file=out)
    print("exact command: python3 -B datasets/scripts/sample_dblp_v2.py --execute-sampling", file=out)


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = REPO_ROOT,
    policy: Optional[dict] = None,
    check_policy_file: bool = True,
    clock: Callable[[], float] = time.monotonic,
    limiter: Callable[[int], Any] = v1.apply_address_space_limit,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    active = policy if policy is not None else copy.deepcopy(POLICY)
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--execute-sampling", action="store_true", help="scan the held dump prefix once")
    parser.add_argument("--export-subset", action="store_true", help="export the tracked real subset from a non-empty v2 bundle")
    parser.add_argument("--input", default=None)
    parser.add_argument("--dtd", default=None)
    parser.add_argument("--output-dir", default=None)
    parser.add_argument("--bundle", default=None)
    parser.add_argument("--subset-dir", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if args.execute_sampling and args.export_subset:
        print("usage: choose one of --execute-sampling and --export-subset", file=err)
        return EXIT_USAGE
    if not args.execute_sampling and not args.export_subset:
        if any(v is not None for v in (args.input, args.dtd, args.output_dir, args.bundle, args.subset_dir)):
            print("usage: path options need --execute-sampling or --export-subset; nothing was done", file=err)
            return EXIT_USAGE
        print_plan(active, out)
        return EXIT_OK
    if args.execute_sampling:
        return run_sampling(
            active,
            repo_root=repo_root,
            gz_path=Path(args.input) if args.input else repo_root / DEFAULT_INPUT,
            dtd_path=Path(args.dtd) if args.dtd else repo_root / DEFAULT_DTD,
            output_dir=Path(args.output_dir) if args.output_dir else repo_root / DEFAULT_OUTPUT_DIR,
            clock=clock,
            limiter=limiter,
            check_policy_file=check_policy_file,
            out=out,
            err=err,
        )
    return export_subset(
        active,
        repo_root=repo_root,
        bundle_path=Path(args.bundle) if args.bundle else repo_root / DEFAULT_OUTPUT_DIR / BUNDLE_NAME,
        subset_dir=Path(args.subset_dir) if args.subset_dir else repo_root / DEFAULT_SUBSET_DIR,
        out=out,
        err=err,
    )


if __name__ == "__main__":
    sys.exit(main())
