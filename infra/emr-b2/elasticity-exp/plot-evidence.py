#!/usr/bin/env python3
"""Offline plot of an elasticity evidence directory, written as a plain SVG file (no plotting library needed).

    python3 -I plot-evidence.py METRICS_DIR MARKERS_DIR OUT.svg

METRICS_DIR holds the metric-*.json files written by collect-evidence.sh; MARKERS_DIR holds the marker files (any of
START.txt, A-start.txt, B-start.txt, C-start.txt, C-reached1.txt, F-start.txt, F-recovered.txt, END.txt; missing ones are skipped).
It reads only those files and makes no AWS call. Times are UTC. Each point is the maximum of a 5-minute CloudWatch window and is
drawn at the start of its window. The node panel is a step line; nothing is smoothed or interpolated beyond straight segments
between points.
"""
import datetime as dt
import json
import pathlib
import sys

FMT = "%Y-%m-%dT%H:%M:%SZ"
NODE = [("TaskNodesRunning", "#d62728"), ("MRActiveNodes", "#ff7f0e"), ("MRTotalNodes", "#1f77b4"), ("CoreNodesRunning", "#2ca02c")]
LOAD = [("ContainerAllocated", "#ff7f0e"), ("ContainerPending", "#2ca02c"), ("AppsRunning", "#1f77b4")]
MARKS = [("START", "START.txt"), ("A", "A-start.txt"), ("B", "B-start.txt"), ("F", "F-start.txt"), ("F ok", "F-recovered.txt"),
         ("C", "C-start.txt"), ("C=1", "C-reached1.txt"), ("END", "END.txt")]


def points(d, name):
    f = d / f"metric-{name}.json"
    out = []
    if f.exists():
        for p in json.loads(f.read_text()):
            t = dt.datetime.fromisoformat(p["Timestamp"].replace("Z", "+00:00"))
            if t.tzinfo is not None:
                t = t.astimezone(dt.timezone.utc).replace(tzinfo=None)
            if p.get("Maximum") is not None:
                out.append((t, float(p["Maximum"])))
    return sorted(out)


def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;")


def panel(svg, x0, y0, w, h, title, series, data, marks, t0, t1):
    ymax = max([v for s, _ in series for _, v in data[s]] + [1.0])
    ymax = float(int(ymax) + 1) if ymax == int(ymax) else float(int(ymax) + 1)
    px = lambda t: x0 + (t - t0).total_seconds() / (t1 - t0).total_seconds() * w
    py = lambda v: y0 + h - v / ymax * h
    svg.append(f'<text x="{x0}" y="{y0 - 10}" font-size="14" font-weight="bold" fill="#222">{esc(title)}</text>')
    svg.append(f'<rect x="{x0}" y="{y0}" width="{w}" height="{h}" fill="none" stroke="#999"/>')
    v = 0.0
    while v <= ymax + 1e-9:
        svg.append(f'<line x1="{x0}" y1="{py(v):.1f}" x2="{x0 + w}" y2="{py(v):.1f}" stroke="#eee"/>')
        svg.append(f'<text x="{x0 - 6}" y="{py(v) + 4:.1f}" font-size="11" text-anchor="end" fill="#444">{v:g}</text>')
        v += max(1.0, round(ymax / 5))
    t = t0.replace(minute=(t0.minute // 10) * 10, second=0)
    while t <= t1:
        if t >= t0:
            svg.append(f'<line x1="{px(t):.1f}" y1="{y0 + h}" x2="{px(t):.1f}" y2="{y0 + h + 4}" stroke="#444"/>')
            svg.append(f'<text x="{px(t):.1f}" y="{y0 + h + 17}" font-size="11" text-anchor="middle" fill="#444">{t:%H:%M}</text>')
        t += dt.timedelta(minutes=10)
    for i, (label, tm) in enumerate(m for m in marks if t0 <= m[1] <= t1):
        svg.append(f'<line x1="{px(tm):.1f}" y1="{y0}" x2="{px(tm):.1f}" y2="{y0 + h}" stroke="#555" stroke-dasharray="4 3"/>')
        svg.append(f'<text x="{px(tm) + 3:.1f}" y="{y0 + 12 + 13 * (i % 4)}" font-size="11" fill="#333">{esc(label)} {tm:%H:%M:%S}</text>')
    for (name, color) in series:
        pts = data[name]
        if not pts:
            continue
        d = " ".join(f"{'M' if i == 0 else 'L'}{px(t):.1f},{py(v):.1f}" for i, (t, v) in enumerate(pts))
        svg.append(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="2"/>')
        for t, v in pts:
            svg.append(f'<circle cx="{px(t):.1f}" cy="{py(v):.1f}" r="2.5" fill="{color}"/>')
    lx = x0
    for (name, color) in series:
        n = len(data[name])
        txt = f"{name}" + ("" if n else " (no data)")
        svg.append(f'<rect x="{lx}" y="{y0 + h + 28}" width="12" height="4" fill="{color}"/>')
        svg.append(f'<text x="{lx + 16}" y="{y0 + h + 34}" font-size="11" fill="#333">{esc(txt)}</text>')
        lx += 18 + 7 * len(txt) + 14


def main(argv):
    if len(argv) != 4:
        print(__doc__)
        return 2
    md, kd, out = pathlib.Path(argv[1]), pathlib.Path(argv[2]), pathlib.Path(argv[3])
    data = {n: points(md, n) for n, _ in NODE + LOAD}
    allp = [t for s in data.values() for t, _ in s]
    if not allp:
        print("no metric points found")
        return 1
    marks = []
    for label, fn in MARKS:
        f = kd / fn
        if f.exists():
            marks.append((label, dt.datetime.strptime(f.read_text().strip(), FMT)))
    t0 = min(allp) - dt.timedelta(minutes=3)
    t1 = max(allp + [t for _, t in marks]) + dt.timedelta(minutes=8)
    W, H = 1000, 640
    svg = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Helvetica, Arial, sans-serif">',
           f'<rect width="{W}" height="{H}" fill="white"/>',
           f'<text x="60" y="26" font-size="16" font-weight="bold" fill="#111">EMR elasticity run: nodes and YARN load (UTC)</text>',
           '<text x="60" y="44" font-size="11" fill="#555">Drawn by plot-evidence.py from the raw CloudWatch JSON files; each point = maximum of a 5-minute window, drawn at its start. Dashed lines = marker files.</text>']
    panel(svg, 60, 80, 900, 210, "Nodes", NODE, data, marks, t0, t1)
    panel(svg, 60, 370, 900, 190, "YARN containers and applications", LOAD, data, marks, t0, t1)
    svg.append("</svg>")
    out.write_text("\n".join(svg) + "\n", encoding="utf-8")
    print(f"wrote {out} ({sum(len(v) for v in data.values())} points, {len(marks)} markers)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
