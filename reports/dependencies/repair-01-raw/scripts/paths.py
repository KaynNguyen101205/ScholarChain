#!/usr/bin/env python3
"""R01-DEPS path reader. Prints root-to-module chains from dependency-tree.log and classpath
membership from classpath-export.log. Stdout only. Run with: python3 -I paths.py <raw-dir>"""
import os
import re
import sys

raw = sys.argv[1]
tree = open(os.path.join(raw, "dependency-tree.log"), encoding="utf-8", errors="replace").read().splitlines()
SECTIONS = ["sparkAnalytics/Compile", "sparkAnalytics/Test", "sparkAnalytics/Runtime", "hadoop/Compile", "hadoop/Test", "hadoop/Runtime"]

sections, cur = [], []
for line in tree:
    if "[success]" in line:
        sections.append(cur)
        cur = []
    else:
        cur.append(line)

# Line shape: [info]   | | +-org:name:rev [S] (evicted by: x)
NODE = re.compile(r"^\[info\] ([ |]*)(\+-)?([A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-]+:[A-Za-z0-9_.+\-]+)( \[S\])?( \(evicted by: ([^)]+)\))?")


def parse(lines):
    stack, out = [], []
    for line in lines:
        m = NODE.match(line)
        if not m:
            continue
        depth = (len(m.group(1)) // 2) if m.group(2) else 0
        coord = m.group(3)
        evicted = m.group(6)
        stack = stack[:depth]
        stack.append(coord)
        out.append((list(stack), evicted))
    return out


parsed = {name: parse(lines) for name, lines in zip(SECTIONS, sections)}

print("== section sizes and direct children of the project root")
for name, rows in parsed.items():
    kids = sorted({c[1] for c, _ in rows if len(c) == 2})
    all_mods = {c[-1] for c, ev in rows if not ev}
    print(name, "rows", len(rows), "distinct live modules", len(all_mods), "direct", kids)

TARGETS = """
io.netty:netty-handler:4.1.96.Final
org.apache.zookeeper:zookeeper:3.6.3
com.fasterxml.jackson.core:jackson-core:2.15.2
com.fasterxml.jackson.core:jackson-databind:2.15.2
com.google.guava:guava:16.0.1
com.google.protobuf:protobuf-java:3.19.6
io.airlift:aircompressor:0.27
io.netty:netty-codec:4.1.96.Final
io.netty:netty-codec-http:4.1.96.Final
io.netty:netty-codec-http2:4.1.96.Final
org.apache.ivy:ivy:2.5.1
org.lz4:lz4-java:1.8.0
org.xerial.snappy:snappy-java:1.1.10.4
org.xerial.snappy:snappy-java:1.1.10.5
org.apache.hadoop:hadoop-client-runtime:3.3.4
org.apache.hadoop:hadoop-client-runtime:3.4.2
org.apache.hadoop:hadoop-client-api:3.3.4
org.apache.spark:spark-core_2.12:3.5.8
""".split()

for name in ("sparkAnalytics/Compile", "hadoop/Compile"):
    print(f"\n== chains in {name}")
    rows = parsed[name]
    for t in TARGETS:
        chains = [c for c, ev in rows if c[-1] == t and not ev]
        if not chains:
            print(f"\n{t}: absent as a live node")
            continue
        parents = sorted({c[-2] for c in chains if len(c) > 1})
        chains.sort(key=lambda c: (len(c), c))
        seen, kept = set(), []
        for c in chains:
            if c[-2] not in seen:
                seen.add(c[-2])
                kept.append(c)
        print(f"\n{t}: {len(chains)} tree occurrences, {len(parents)} direct parents")
        for c in kept[:8]:
            print("   " + " -> ".join(c))

print("\n== classpath membership, from export")
export_file = os.path.join(raw, "classpath-export.log")
if os.path.exists(export_file):
    names = ["sparkAnalytics/Compile", "sparkAnalytics/Runtime", "sparkAnalytics/Test", "hadoop/Compile", "hadoop/Runtime", "hadoop/Test"]
    cps = [l.split("] ", 1)[-1] for l in open(export_file, encoding="utf-8", errors="replace").read().splitlines() if ".jar" in l and ":" in l and "loading" not in l]
    print("exported classpaths", len(cps))
    pats = {
        "netty-handler-4.1.96": r"netty-handler-4\.1\.96", "zookeeper-3.6.3": r"/zookeeper-3\.6\.3", "jackson-core-2.15.2": r"jackson-core-2\.15\.2",
        "jackson-databind-2.15.2": r"jackson-databind-2\.15\.2", "guava-16.0.1": r"guava-16\.0\.1", "protobuf-java-3.19.6": r"protobuf-java-3\.19\.6",
        "aircompressor-0.27": r"aircompressor-0\.27", "netty-codec-4.1.96": r"netty-codec-4\.1\.96", "netty-codec-http-4.1.96": r"netty-codec-http-4\.1\.96",
        "netty-codec-http2-4.1.96": r"netty-codec-http2-4\.1\.96", "ivy-2.5.1": r"/ivy-2\.5\.1", "lz4-java-1.8.0": r"lz4-java-1\.8\.0",
        "snappy-java-1.1.10.4": r"snappy-java-1\.1\.10\.4", "snappy-java-1.1.10.5": r"snappy-java-1\.1\.10\.5",
        "hadoop-client-runtime-3.3.4": r"hadoop-client-runtime-3\.3\.4", "hadoop-client-runtime-3.4.2": r"hadoop-client-runtime-3\.4\.2",
        "spark-core_2.12-3.5.8": r"spark-core_2\.12-3\.5\.8",
    }
    print("label\t" + "\t".join(names))
    for label, p in pats.items():
        cells = []
        for cp in cps:
            cells.append("yes" if re.search(p, cp) else "no")
        print(label + "\t" + "\t".join(cells))
    for n, cp in zip(names, cps):
        print(n, "entries", len(cp.split(":")))
