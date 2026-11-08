"""4K-POST-DSE-8 step 1: offline post-run verification of orcid-works-anchor-2026-11-06-b1. Harness only (git-ignored log dir).

Reads EXACTLY four private files by full path (batch-record.json, requests.jsonl, attempt-started.json, record-01.body) and
tracked files. Never lists the cache, never opens any record-02 path, writes nothing. Prints hashes, counts, kinds and field names
only: never a body, an iD, a title or a time of day.
"""
from __future__ import annotations

import hashlib
import json
import socket
import sys
from pathlib import Path

REPO = Path("/home/namkhanh/ScholarChain")
sys.path.insert(0, str(REPO / "datasets/scripts"))


def _blocked(*_a, **_k):
    raise RuntimeError("network is fail-hard in this harness")


socket.socket = _blocked  # type: ignore[assignment]
socket.create_connection = _blocked  # type: ignore[assignment]
socket.getaddrinfo = _blocked  # type: ignore[assignment]

import capture_orcid_anchor_batch as cap  # noqa: E402
import orcid_works_body as body_rules  # noqa: E402
import select_orcid_anchor_cohort as cohort_rules  # noqa: E402

BATCH_DIR = REPO / "datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1"
EXPLICIT = {name: BATCH_DIR / name for name in ("batch-record.json", "requests.jsonl", "attempt-started.json", "record-01.body")}
EXPECTED_BATCH_RECORD = "54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f"
EXPECTED_ORDER = "8bf5dcda14a059c30cbd2904f8a05b5185cca9fee8393c3581f5f0cdcbb45e6b"
EXPECTED_COHORT = "bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35"

failures: list[str] = []


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def check(label: str, ok: bool, shown: str = "") -> None:
    print(f"  [{'OK' if ok else 'MISMATCH'}] {label}{(': ' + shown) if shown else ''}")
    if not ok:
        failures.append(label)


def read(name: str) -> bytes:
    data = cap.pilot._regular_file_bytes(EXPLICIT[name])
    if data is None:
        failures.append(f"{name} unreadable or not a regular file")
        print(f"  [MISMATCH] {name} unreadable or not a regular file")
        sys.exit(1)
    return data


raw = {name: read(name) for name in EXPLICIT}
print("file sha256 and sizes (private files, values are hashes only):")
for name, data in raw.items():
    print(f"  {name}: sha256 {sha(data)} bytes {len(data)}")

print("\n(a) batch record hash")
check("batch-record.json sha256 equals the human-reported value", sha(raw["batch-record.json"]) == EXPECTED_BATCH_RECORD,
      sha(raw["batch-record.json"]))

batch = json.loads(raw["batch-record.json"].decode("utf-8"))
marker = json.loads(raw["attempt-started.json"].decode("utf-8"))
print(f"  batch-record top-level keys: {sorted(batch)}")
print(f"  marker keys: {sorted(marker)}")

print("\n(b) pins in the batch record and the marker against the tracked files")
tracked = {}
for key, name in cap.HASHED_SCRIPTS:
    rel = "datasets/scripts/capture_orcid_anchor_batch.py" if name is None else f"datasets/scripts/{name}"
    tracked[key] = sha((REPO / rel).read_bytes())
order_sha = sha((REPO / cap.ORDER_PATH).read_bytes())
check("tracked order sha256 equals the issued pin", order_sha == EXPECTED_ORDER, order_sha)
check("batch record order.sha256", batch.get("order", {}).get("sha256") == EXPECTED_ORDER == order_sha, str(batch.get("order", {}).get("sha256")))
check("batch record order.path", batch.get("order", {}).get("path") == cap.ORDER_PATH)
check("batch record cohort.sha256", batch.get("cohort", {}).get("sha256") == EXPECTED_COHORT, str(batch.get("cohort", {}).get("sha256")))
check("batch record cohort.size", batch.get("cohort", {}).get("size") == 12, str(batch.get("cohort", {}).get("size")))
for field, want in (("batchId", cap.BATCH_ID), ("batchKind", cap.BATCH_KIND), ("orderId", cap.ORDER_ID),
                    ("recordType", "orcid-works-anchor-batch-record-v1")):
    check(f"batch record {field}", batch.get(field) == want, str(batch.get(field)))
hashes = batch.get("scriptHashes") or {}
for key, _ in cap.HASHED_SCRIPTS:
    if key not in hashes:
        check(f"batch record scriptHashes.{key} present", False, "ABSENT")
    else:
        check(f"batch record scriptHashes.{key} equals the tracked file", hashes[key] == tracked[key], hashes[key])
extra = sorted(set(hashes) - {key for key, _ in cap.HASHED_SCRIPTS})
check("batch record scriptHashes has no unexpected key", not extra, str(extra))
for field, want in (("recordType", "orcid-works-anchor-attempt-marker-v1"), ("batchId", cap.BATCH_ID),
                    ("orderSha256", EXPECTED_ORDER), ("cohortSha256", EXPECTED_COHORT),
                    ("scriptSha256", tracked["script"]), ("transportSha256", tracked["transport"])):
    if field not in marker:
        check(f"marker {field} present", False, "ABSENT")
    else:
        check(f"marker {field}", marker[field] == want, str(marker[field]) if "Sha" in field else str(marker[field]))
for field in ("bodyRulesSha256", "pilotCaptureSha256", "selectorSha256"):
    print(f"  [INFO] marker {field}: {'present' if field in marker else 'ABSENT (the marker form does not carry it)'}")
check("batch record attemptMarker.sha256 equals the marker file", batch.get("attemptMarker", {}).get("sha256") == sha(raw["attempt-started.json"]))
check("batch record attemptMarker.file", batch.get("attemptMarker", {}).get("file") == "attempt-started.json")
check("marker createdAt equals batch startedAt", marker.get("createdAt") == batch.get("startedAt"))
print(f"  [INFO] batch startedAt UTC date {str(batch.get('startedAt'))[:10]}; finishedAt UTC date {str(batch.get('finishedAt'))[:10]}")

print("\n(c) accounting")
acc = batch.get("accounting") or {}
print(f"  accounting: {json.dumps(acc, sort_keys=True)}")
check("identity OK + TCE + STOPPED + SKIPPED = 12",
      acc.get("ok_recorded", 0) + acc.get("tracked_cap_excluded", 0) + acc.get("stopped", 0) + acc.get("skipped", 0) == 12 == acc.get("n"))
check("1 + 0 + 1 + 10 as reported", (acc.get("ok_recorded"), acc.get("tracked_cap_excluded"), acc.get("stopped"), acc.get("skipped")) == (1, 0, 1, 10))
check("attempted = 2", acc.get("attempted") == 2)
check("accountingProblems empty", batch.get("accountingProblems") == [], str(batch.get("accountingProblems")))
check("runState STOPPED", batch.get("runState") == "STOPPED", str(batch.get("runState")))
check("endedBy BODY_OVER_CAP", batch.get("endedBy") == "BODY_OVER_CAP", str(batch.get("endedBy")))
check("failure null", batch.get("failure") is None, str(batch.get("failure")))
check("authenticationRefusal false", batch.get("authenticationRefusal") is False)
records = batch.get("records") or []
check("12 per-record entries", len(records) == 12, str(len(records)))
by_slot = {item.get("slot"): item for item in records}
check("slots 01..12 in order", [item.get("slot") for item in records] == [f"{k:02d}" for k in range(1, 13)])
r1, r2 = by_slot.get("01", {}), by_slot.get("02", {})
check("record 01 event outcome, OK_RECORDED, attempted", (r1.get("event"), r1.get("outcome"), r1.get("attempted")) == ("outcome", "OK_RECORDED", True))
check("record 01 bodyFile record-01.body", r1.get("bodyFile") == "record-01.body")
print(f"  [INFO] record 01 httpStatus {r1.get('httpStatus')} contentType-kind {'vnd.orcid+json' if body_rules.media_type_ok(r1.get('contentType')) else 'OTHER'} "
      f"emptyWorksList {r1.get('emptyWorksList')} unexpectedTopLevelKeyCount {r1.get('unexpectedTopLevelKeyCount')} offendingKeys {len(r1.get('offendingKeys') or [])}")
check("record 02 event outcome, BODY_OVER_CAP, attempted", (r2.get("event"), r2.get("outcome"), r2.get("attempted")) == ("outcome", "BODY_OVER_CAP", True),
      f"{r2.get('event')}/{r2.get('outcome')}/{r2.get('attempted')}")
check("record 02 has no stored body (bodyFile, rawBodySha256 and rawBodyByteLength null)",
      r2.get("bodyFile") is None and r2.get("rawBodySha256") is None and r2.get("rawBodyByteLength") is None)
print(f"  [INFO] record 02 httpStatus {r2.get('httpStatus')} bodyBytesCounted {r2.get('bodyBytesCounted')} detail-kind "
      f"{'declared Content-Length over cap' if 'declared Content-Length' in str(r2.get('detail')) else 'allowance filled' if 'allowance' in str(r2.get('detail')) else 'OTHER'}")
for k in range(3, 13):
    item = by_slot.get(f"{k:02d}", {})
    check(f"record {k:02d} SKIPPED AFTER_STOP, not attempted",
          (item.get("event"), item.get("reason"), item.get("attempted"), item.get("outcome")) == ("skip", "AFTER_STOP", False, None))
pins = batch.get("bodyPins") or []
check("bodyPins holds exactly record 01", [(p.get("record"), p.get("file")) for p in pins] == [(1, "record-01.body")], str([(p.get("record"), p.get("file")) for p in pins]))
check("no record names a body for 02..12", all(by_slot.get(f"{k:02d}", {}).get("bodyFile") is None for k in range(2, 13)))
print(f"  [INFO] cumulativeBodyBytes {batch.get('cumulativeBodyBytes')}")

jsonl = raw["requests.jsonl"]
check("requests.jsonl sha256 equals batch record requestsJsonl.sha256", sha(jsonl) == batch.get("requestsJsonl", {}).get("sha256"), sha(jsonl))
lines = [json.loads(line) for line in jsonl.decode("ascii").splitlines()]
check("requests.jsonl line count equals requestsJsonl.lines", len(lines) == batch.get("requestsJsonl", {}).get("lines"), f"{len(lines)} lines")
events = [(line.get("event"), line.get("slot")) for line in lines]
expected_events = [("start", "01"), ("outcome", "01"), ("start", "02"), ("outcome", "02")] + [("skip", f"{k:02d}") for k in range(3, 13)]
check("requests.jsonl event sequence start/outcome 01, start/outcome 02, skip 03..12", events == expected_events)
check("every jsonl line names this batch", all(line.get("batchId") == cap.BATCH_ID for line in lines))
compare_keys = ("outcome", "reason", "attempted", "httpStatus", "authenticationRefusal", "contentType", "bodyFile", "rawBodySha256",
                "rawBodyByteLength", "bodyBytesCounted", "startedAt", "finishedAt", "detail", "offendingKeys", "unexpectedTopLevelKeyCount",
                "emptyWorksList")
for line in lines:
    if line.get("event") in ("outcome", "skip"):
        rec = by_slot.get(line.get("slot"), {})
        diff = [key for key in compare_keys if key in line and line.get(key) != rec.get(key)]
        check(f"jsonl {line.get('event')} {line.get('slot')} agrees with the batch record", not diff, f"differing fields {diff}" if diff else "")
starts = {line["slot"]: line.get("startedAt") for line in lines if line.get("event") == "start"}
check("jsonl start times equal the outcome startedAt", all(starts.get(s) == by_slot[s].get("startedAt") for s in ("01", "02")))
line_text = jsonl.decode("ascii")
import re  # noqa: E402
check("requests.jsonl holds no iD-shaped string", re.search(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", line_text) is None)
print(f"  [INFO] requests.jsonl 'http' substrings are key names only: {line_text.lower().count('http') == line_text.count('httpStatus')}")
check("requests.jsonl holds no URL", "://" not in line_text)

print("\n(d) body integrity and the approved classification")
body = raw["record-01.body"]
pin = pins[0] if pins else {}
check("record-01.body sha256 equals bodyPins", sha(body) == pin.get("sha256"), sha(body))
check("record-01.body length equals bodyPins", len(body) == pin.get("bytes"), str(len(body)))
check("record-01.body sha256 equals records[01].rawBodySha256", sha(body) == r1.get("rawBodySha256"))
check("record-01.body length equals records[01].rawBodyByteLength", len(body) == r1.get("rawBodyByteLength"))
j1 = next((line for line in lines if line.get("event") == "outcome" and line.get("slot") == "01"), {})
check("record-01.body sha256 and length equal requests.jsonl", (j1.get("rawBodySha256"), j1.get("rawBodyByteLength")) == (sha(body), len(body)))
check("record-01 body under the per-body cap", len(body) <= cap.MAX_BODY_BYTES)
selection = cohort_rules.recompute_and_verify(REPO, cap.COHORT_SHA256)
check("cohort recomputes to the frozen digest with 12 members", selection.cohort_sha256 == EXPECTED_COHORT and len(selection.members) == 12)
verdict = body_rules.classify_body(body, r1.get("contentType"), selection.members[0])
check("orcid_works_body.classify_body gives OK_RECORDED", verdict.get("outcome") == "OK_RECORDED", str(verdict.get("outcome")))
print(f"  [INFO] classification emptyWorksList {verdict.get('emptyWorksList')}; unexpectedTopLevelKeyCount {verdict.get('unexpectedTopLevelKeyCount')}")
check("re-classified emptyWorksList equals the recorded flag", verdict.get("emptyWorksList") == r1.get("emptyWorksList"))
check("re-classified unexpectedTopLevelKeyCount equals the recorded count", verdict.get("unexpectedTopLevelKeyCount") == r1.get("unexpectedTopLevelKeyCount"))
doc = json.loads(body.decode("utf-8"))
groups = doc.get("group") or []
print(f"  [INFO] record 01 group count {len(groups)}; work-summary count {sum(len(g.get('work-summary') or []) for g in groups)}")

print(f"\nRESULT: {'PASS' if not failures else 'FAIL'} ({len(failures)} mismatches)")
for item in failures:
    print(f"  mismatch: {item}")
sys.exit(0 if not failures else 1)
