#!/usr/bin/env python3
"""Offline summary of an elasticity evidence directory written by collect-evidence.sh.

    python3 -I summarize-evidence.py EVIDENCE_DIR

Reads only files in EVIDENCE_DIR (no AWS call). It prints a Markdown table of the minimum and maximum of each node metric in
each phase window (A: before the resize, B: after the scale-out, C: after the scale-in) and states, per check, whether the
data shows it. A metric with no data points in a window is reported as "no data", never as zero. The phase times come from
the marker files the runbook writes (A-start.txt, B-start.txt, C-start.txt, END.txt), one ISO-8601 UTC time each.
"""
import datetime as dt
import json
import pathlib
import sys

FMT = "%Y-%m-%dT%H:%M:%SZ"
METRICS = ["MRTotalNodes", "MRActiveNodes", "CoreNodesRunning", "TaskNodesRunning", "ContainerAllocated", "ContainerPending", "AppsRunning"]


def when(path):
    return dt.datetime.strptime(path.read_text().strip(), FMT)


def points(d, name):
    f = d / f"metric-{name}.json"
    if not f.exists():
        return []
    out = []
    for p in json.loads(f.read_text()):
        # the AWS CLI prints local time with an offset (for example 2026-11-29T20:16:00-06:00); convert to naive UTC
        t = dt.datetime.fromisoformat(p["Timestamp"].replace("Z", "+00:00"))
        if t.tzinfo is not None:
            t = t.astimezone(dt.timezone.utc).replace(tzinfo=None)
        out.append((t, p.get("Maximum")))
    return out


def window(pts, lo, hi):
    return [v for t, v in pts if lo <= t < hi and v is not None]


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    d = pathlib.Path(argv[1])
    a, b, c, end = (when(d / n) for n in ("A-start.txt", "B-start.txt", "C-start.txt", "END.txt"))
    if not (a < b < c < end):
        print("phase markers are not in order A < B < C < END; check the marker files")
        return 1
    phases = [("A (1 task node)", a, b), ("B (scaled out)", b, c), ("C (scaled in)", c, end)]
    print("| metric | " + " | ".join(p[0] for p in phases) + " |")
    print("|---|" + "---|" * len(phases))
    data = {}
    for m in METRICS:
        pts = points(d, m)
        row = []
        for _, lo, hi in phases:
            w = window(pts, lo, hi)
            data[(m, lo)] = w
            row.append(f"{min(w):g} to {max(w):g} ({len(w)} points)" if w else "no data")
        print(f"| {m} | " + " | ".join(row) + " |")
    print()
    task = {lo: data[("TaskNodesRunning", lo)] for _, lo, _ in phases}
    mr = {lo: data[("MRTotalNodes", lo)] for _, lo, _ in phases}

    def mx(w):
        return max(w) if w else None

    checks = []
    for label, series in (("TaskNodesRunning", task), ("MRTotalNodes", mr)):
        ma, mb, mc = (mx(series[lo]) for _, lo, _ in phases)
        if None in (ma, mb, mc):
            checks.append(f"{label}: at least one phase has no data, so scale-out and scale-in are NOT shown by this metric")
            continue
        out_ok = mb > ma
        in_ok = mc < mb
        checks.append(f"{label}: maximum A={ma:g}, B={mb:g}, C={mc:g}; scale-out visible: {out_ok}; scale-in visible: {in_ok}")
    print("Checks (a scale event counts only if the metric itself changed):")
    for line in checks:
        print("- " + line)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
