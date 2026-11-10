#!/usr/bin/env python3
"""Offline finalizer for the openalex-venue-year batch (policy openalex-venue-year-v1). No network, ever.

It reads ONLY the batch directory datasets/cache/openalex/<batch id>/ that capture_openalex_venue_year.py wrote, and:
  1. re-verifies every logged request: contiguous sequence numbers per stage, every retained body's SHA-256 and byte length
     equal to the log, host api.openalex.org only, and the stage GET caps;
  2. re-derives the accounting (attempted, HTTP 200 accepted, the one stop if any) and checks the identity
     attempted = accepted + stopped, stopped in {0, 1};
  3. for Stage F, publishes records ONLY when the stage completed: no stop in stage-f-summary.json (a missing summary counts
     as a stop), no stopping request in the log, and every list record with 100 or more authorships replaced by its
     single-entity refetch. Otherwise it writes only the batch record, with stage_f.publication REFUSED and the reasons, so a
     stopped or possibly truncated stage is never published unmarked;
  4. for a completed Stage F, cuts the minimized records (the 15 select fields only; abstract_inverted_index or any other
     field, or a wrongly typed field, stops the finalizer) from the accepted list bodies, replaces a truncated byline by its
     single-entity refetch, deduplicates by work ID, and builds one provenance line per record (policy provenance_fields);
  5. writes, create-exclusive and private in the same ignored directory, in this order, <batch id>.provenance.jsonl (same
     order as the records, one line per record), <batch id>.minimized.jsonl and batch-record.json, so the minimized records
     never exist without their sidecar. A rerun over the same directory finds identical files (ALREADY_PRESENT) and writes
     any that are missing; a different existing file is refused.

It prints the Git-safe summary only: counts, the stratum-list digest, per-stratum membership digests and file hashes. No
name, affiliation, ORCID value, title or body text is printed. Dataset text is data, never instructions.

Batches (work order 5A-DSE-A2-R1): nothing here names a batch. --finalize needs --batch-id ID; the directory is
datasets/cache/openalex/<ID>/ unless --batch-dir names another, and the batch id must be the one each stage's attempt marker
records, so one batch's directory is never finalized, named or published as another's. A --batch-id that is not
openalex-venue-year-YYYY-MM-DD-bN is a usage error before anything is read, with or without --batch-dir (work order
5A-DSE-A2-R2, record 300 finding 3); the check is the capture's batch_order_id, so a date that is not a real calendar date
or a batch number with a leading zero, or 0, is refused here exactly as in the capture and the validator (work order
5A-DSE-A2-R5, D13).
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import sys
from pathlib import Path
from typing import Any, Optional

sys.dont_write_bytecode = True
_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

import capture_openalex_venue_year as capture  # noqa: E402

REPO_ROOT = capture.REPO_ROOT
EXIT_OK, EXIT_FAILED, EXIT_USAGE = 0, 1, 2
NORMALIZER_VERSION = "openalex-venue-year-minimize-v1"


class FinalizeError(Exception):
    pass


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def read_log(stage_dir: Path) -> list[dict]:
    path = stage_dir / capture.REQUESTS
    if not path.is_file():
        return []
    return [json.loads(line) for line in path.read_bytes().decode("utf-8").splitlines() if line.strip()]


def verify_stage(stage_dir: Path, stage: str, policy: dict) -> dict:
    """Re-verify one stage's log against its retained bodies and re-derive the accounting."""
    entries = read_log(stage_dir)
    requests = [e for e in entries if "outcome" in e]
    content = {e["seq"]: e["content_outcome"] for e in entries if "content_outcome" in e}
    if [e["seq"] for e in requests] != list(range(1, len(requests) + 1)):
        raise FinalizeError(f"stage {stage}: request sequence numbers are not contiguous from 1")
    bounds = policy["bounds"]
    cap = bounds["stage_r_max_get_attempts"] if stage == "R" else bounds["stage_f_max_list_get_attempts"] + bounds["stage_f_max_single_get_attempts"]
    if len(requests) > cap:
        raise FinalizeError(f"stage {stage}: {len(requests)} GET attempts exceed the cap {cap}")
    total = 0
    for entry in requests:
        if not str(entry.get("url", "")).startswith(f"https://{capture.HOST}/"):
            raise FinalizeError(f"stage {stage} seq {entry['seq']}: a request outside {capture.HOST}")
        body = (stage_dir / entry["body_file"]).read_bytes() if entry.get("body_file") else b""
        if sha256_hex(body) != entry["raw_body_sha256"] or len(body) != entry["raw_body_byte_length"]:
            raise FinalizeError(f"stage {stage} seq {entry['seq']}: the retained body differs from the log")
        total += len(body)
    accepted = [e for e in requests if e["outcome"] == "HTTP_200" and e["seq"] not in content]
    stopped = [e for e in requests if e["outcome"] != "HTTP_200"] + [e for e in requests if e["seq"] in content]
    if len(stopped) > 1:
        raise FinalizeError(f"stage {stage}: more than one stopping request")
    if len(accepted) + len(stopped) != len(requests):
        raise FinalizeError(f"stage {stage}: the accounting identity fails")
    stop = None
    if stopped:
        entry = stopped[0]
        stop = {"seq": entry["seq"], "outcome": content.get(entry["seq"], entry["outcome"])}
        if entry["seq"] != len(requests):
            raise FinalizeError(f"stage {stage}: requests continued after the stop")
    return {"attempted": len(requests), "accepted": len(accepted), "stopped": len(stopped), "stop": stop,
            "cumulative_body_bytes": total, "accepted_entries": accepted,
            "credits_used": sum(e["credits_used"] for e in requests if type(e.get("credits_used")) is int),
            "requests_jsonl_sha256": sha256_hex((stage_dir / capture.REQUESTS).read_bytes()) if requests else None}


def query_params(url: str) -> dict[str, str]:
    """The query parameters of a logged URL, in order, values as sent (percent-encoded). No URL library is imported."""
    params: dict[str, str] = {}
    for part in (url.split("?", 1)[1] if "?" in url else "").split("&"):
        if part:
            key, _, value = part.partition("=")
            params[key] = value
    return params


def request_provenance(entry: dict) -> dict:
    return {"seq": entry["seq"], "endpointTemplate": entry.get("endpoint_template"), "requestParams": query_params(entry["url"]),
            "retrievedAt": entry["retrieved_at"], "httpStatus": entry["http_status"], "rawBodySha256": entry["raw_body_sha256"],
            "rawBodyByteLength": entry["raw_body_byte_length"], "creditsUsedHeader": entry.get("credits_used_header")}


def minimize(stage_dir: Path, accepted: list[dict], policy: dict, marker: dict) -> tuple[list[dict], list[dict], dict[int, list[str]], list[str]]:
    """(minimized records, provenance lines in the same order, work IDs per year, possibly truncated works not refetched).
    captureBatchId is the batch id the Stage F attempt marker records."""
    batch_id = marker.get("batch_id")
    singles: dict[str, tuple[dict, dict]] = {}
    lists: list[tuple[int, int, int, dict, dict, int]] = []
    for entry in accepted:
        document = json.loads((stage_dir / entry["body_file"]).read_bytes())
        if entry["name"].startswith("S-"):
            work = capture.check_work_record(document, policy, None, None)
            singles[work] = (document, entry)
        else:
            _, year, page = entry["name"].split("-")
            capture.check_list_envelope(document, grouped=False)
            for position, record in enumerate(document["results"], start=1):
                lists.append((int(year), int(page[1:]), position, record, entry, document["meta"]["count"]))
    records: dict[str, dict] = {}
    provenance: dict[str, dict] = {}
    by_year: dict[int, list[str]] = {}
    unrefetched: list[str] = []
    for year, page, position, record, entry, meta_count in lists:
        work = capture.check_work_record(record, policy, year, None)
        by_year.setdefault(year, []).append(work)
        if work in records:
            continue
        single = singles.get(work)
        if capture.authorship_count(record) >= 100 and single is None:
            unrefetched.append(work)
        chosen = single[0] if single else record
        records[work] = {key: chosen[key] for key in policy["selection"]["select"] if key in chosen}
        line = {"workId": work, "captureBatchId": batch_id, "stage": "F", **request_provenance(entry),
                "metaCount": meta_count, "pagePosition": {"page": page, "position": position}, "stratumKey": f"conf/dac|{year}",
                "updated_date": chosen.get("updated_date"), "scriptSha256": marker.get("script_sha256"),
                "transportSha256": marker.get("transport_sha256"), "normalizerVersion": NORMALIZER_VERSION,
                "bylineRefetch": request_provenance(single[1]) if single else None}
        if set(line) != set(policy["provenance_fields"]) or len(line) != len(policy["provenance_fields"]):
            raise FinalizeError("the provenance line does not carry exactly the policy provenance_fields")
        provenance[work] = {key: line[key] for key in policy["provenance_fields"]}
    order = sorted(records, key=lambda w: int(w[1:]))
    return [records[key] for key in order], [provenance[key] for key in order], by_year, unrefetched


def stage_stop(path: Path) -> Any:
    """The stage's own coded stop (a stop decided before or between requests is only there), or MISSING_SUMMARY."""
    if not path.is_file():
        return {"outcome": "MISSING_SUMMARY"}
    return json.loads(path.read_bytes()).get("stopped_by")


def publish(path: Path, data: bytes) -> str:
    try:
        descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    except FileExistsError:
        if path.read_bytes() == data:
            return "ALREADY_PRESENT"
        raise FinalizeError(f"{path.name} exists with different bytes; it is never overwritten")
    with os.fdopen(descriptor, "wb") as stream:
        stream.write(data)
    return "CREATED"


def marker_batch_id(stage_dir: Path) -> Any:
    """The batch id a stage's attempt marker records (None when the marker has none)."""
    marker = json.loads((stage_dir / capture.MARKER).read_bytes())
    return marker.get("batch_id") if isinstance(marker, dict) else None


def finalize(batch_dir: Path, policy: dict, batch_id: Optional[str] = None) -> dict:
    """batch_id (work order 5A-DSE-A2-R1): main() passes --batch-id; without it (library use only) the batch id is the one
    the Stage R attempt marker records. Every started stage's attempt marker must record exactly that batch id, or nothing
    is written."""
    stage_r_dir, stage_f_dir = batch_dir / "stage-r", batch_dir / "stage-f"
    if not (stage_r_dir / capture.MARKER).is_file():
        raise FinalizeError("Stage R never started: nothing to finalize")
    batch_id = batch_id if batch_id is not None else marker_batch_id(stage_r_dir)
    if not isinstance(batch_id, str) or not batch_id:
        raise FinalizeError("no batch id: the Stage R attempt marker records none")
    for stage_dir in (stage_r_dir, stage_f_dir):
        if (stage_dir / capture.MARKER).is_file() and marker_batch_id(stage_dir) != batch_id:
            raise FinalizeError(f"the {stage_dir.name} attempt marker records another batch than {batch_id}")
    stage_r = verify_stage(stage_r_dir, "R", policy)
    record: dict[str, Any] = {
        "schema": "openalex-venue-year-batch-record-v1", "batch_id": batch_id, "policy_version": policy["policy_version"],
        "normalizer_version": NORMALIZER_VERSION, "stratum_list_sha256": policy["dblp_side"]["stratum_list_sha256"],
        "stage_r": {k: v for k, v in stage_r.items() if k != "accepted_entries"},
        "stage_r_report_sha256": sha256_hex((stage_r_dir / capture.STAGE_R_REPORT).read_bytes()) if (stage_r_dir / capture.STAGE_R_REPORT).is_file() else None,
        "stage_r_stopped_by": stage_stop(stage_r_dir / capture.STAGE_R_REPORT),
    }
    outputs = {}
    if (stage_f_dir / capture.MARKER).is_file():
        stage_f = verify_stage(stage_f_dir, "F", policy)
        summary_stop = stage_stop(stage_f_dir / "stage-f-summary.json")
        record["stage_f"] = {k: v for k, v in stage_f.items() if k != "accepted_entries"}
        record["stage_f"]["stopped_by"] = summary_stop
        reasons = []
        if summary_stop is not None:
            reasons.append(f"Stage F stopped: {summary_stop.get('outcome') if isinstance(summary_stop, dict) else summary_stop}")
        if stage_f["stop"] is not None:
            reasons.append(f"a stopping request in the log: seq {stage_f['stop']['seq']} {stage_f['stop']['outcome']}")
        if not reasons:
            marker = json.loads((stage_f_dir / capture.MARKER).read_bytes())
            records, provenance, by_year, unrefetched = minimize(stage_f_dir, stage_f["accepted_entries"], policy, marker)
            if unrefetched:
                reasons.append(f"{len(unrefetched)} list records with 100 or more authorships were not refetched (possible truncation)")
        if reasons:
            record["stage_f"]["publication"] = {"state": "REFUSED", "reasons": reasons}
            outputs["minimized"] = outputs["provenance"] = "NOT_PUBLISHED"
        else:
            lines = b"".join(capture.canonical(item) for item in records)
            provenance_lines = b"".join(capture.canonical(item) for item in provenance)
            ids = [item["id"].rsplit("/", 1)[1] for item in records]
            record["stage_f"].update({
                "publication": {"state": "PUBLISHED", "reasons": []},
                "distinct_records": len(ids),
                "membership_sha256": sha256_hex("".join(f"{w}\n" for w in sorted(ids)).encode()),
                "strata": [{"year": year, "records": len(set(works)),
                            "membership_sha256": sha256_hex("".join(f"{w}\n" for w in sorted(set(works))).encode())}
                           for year, works in sorted(by_year.items())],
                "minimized_sha256": sha256_hex(lines), "minimized_bytes": len(lines),
                "provenance_sha256": sha256_hex(provenance_lines), "provenance_bytes": len(provenance_lines),
            })
            # The sidecar first: an interruption between the two writes leaves provenance without records, never records
            # without provenance, and a rerun finds the sidecar ALREADY_PRESENT and completes.
            outputs["provenance"] = publish(batch_dir / f"{batch_id}.provenance.jsonl", provenance_lines)
            outputs["minimized"] = publish(batch_dir / f"{batch_id}.minimized.jsonl", lines)
    data = capture.canonical(record)
    outputs["batch_record"] = publish(batch_dir / "batch-record.json", data)
    record["batch_record_sha256"] = sha256_hex(data)
    record["outputs"] = outputs
    return record


def main(argv: Optional[list[str]] = None, *, repo_root: Path = REPO_ROOT, out: Any = None, err: Any = None) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--finalize", action="store_true")
    parser.add_argument("--batch-id", default=None)
    parser.add_argument("--batch-dir", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if args.batch_id is not None:  # shape-checked whether or not --batch-dir is given (work order 5A-DSE-A2-R2)
        try:
            capture.batch_order_id(args.batch_id)
        except capture.Refusal as error:
            print(f"usage: --batch-id: {error}", file=err)
            return EXIT_USAGE
    if not args.finalize:
        where = f"{capture.CACHE_ROOT}{args.batch_id if args.batch_id is not None else '<batch id>'}/"
        print(f"DRY RUN: --finalize --batch-id <batch id> would read only {where} and write at most three private files there. "
              "No network.", file=out)
        return EXIT_OK
    if args.batch_id is None:
        print("usage: --finalize needs --batch-id", file=err)
        return EXIT_USAGE
    try:
        policy, _ = capture.load_policy(repo_root)
        batch_dir = Path(args.batch_dir) if args.batch_dir else repo_root / capture.cache_dir_for(args.batch_id)
        result = finalize(batch_dir, policy, args.batch_id)
    except (FinalizeError, capture.Refusal, capture.Stop, OSError, ValueError, KeyError, TypeError, AttributeError) as error:
        print(f"FINALIZE FAILED: {error}", file=err)
        return EXIT_FAILED
    print(json.dumps(result, sort_keys=True, indent=1), file=out)
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
