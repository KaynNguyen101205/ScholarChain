#!/usr/bin/env python3
"""R01-DEPS jar scan. Reads jars as zip data and never extracts or loads them. Stdout only.

Run with: python3 -I jarscan.py <raw-dir>

For the sparkAnalytics and hadoop Compile classpaths, it reports which jars hold the classes
named by the two Critical advisories, and which class files carry a constant-pool reference to
them. A reference found this way shows a class names the symbol. It does not show a call is made
at run time. A missing reference does not cover reflection or configuration-driven loading.
"""
import collections
import os
import re
import sys
import zipfile

raw = sys.argv[1]
lines = open(os.path.join(raw, "classpath-export.log"), encoding="utf-8", errors="replace").read().splitlines()
cps = [l.split("] ", 1)[-1] for l in lines if ".jar" in l and ":" in l and "loading" not in l]
names = ["sparkAnalytics/Compile", "sparkAnalytics/Runtime", "sparkAnalytics/Test", "hadoop/Compile", "hadoop/Runtime", "hadoop/Test"]
paths = {}
for n, cp in zip(names, cps):
    for p in cp.split(":"):
        if p.endswith(".jar"):
            paths.setdefault(p, set()).add(n)

# Class-file suffixes, matched on the full entry so a relocated copy is also found.
DEFINES = [
    "io/netty/handler/ssl/SslClientHelloHandler.class",
    "io/netty/handler/ssl/AbstractSniHandler.class",
    "io/netty/handler/ssl/SniHandler.class",
    "org/apache/zookeeper/server/quorum/QuorumPeerConfig.class",
    "org/apache/zookeeper/server/quorum/auth/SaslQuorumAuthServer.class",
    "org/apache/zookeeper/server/auth/SaslQuorumServerCallbackHandler.class",
    "org/apache/zookeeper/server/quorum/auth/SaslQuorumServerCallbackHandler.class",
]
REFS = {
    "netty SNI handler": re.compile(rb"(?:[\w/]*/)?io/netty/handler/ssl/(?:Sni|AbstractSni|SslClientHello)Handler"),
    "zookeeper QuorumPeer": re.compile(rb"org/apache/zookeeper/server/quorum/QuorumPeer"),
    "zookeeper any server class": re.compile(rb"org/apache/zookeeper/server/"),
    "zookeeper client class": re.compile(rb"org/apache/zookeeper/ZooKeeper\b"),
}

print("jars scanned", len(paths))
hits = collections.defaultdict(lambda: collections.Counter())
samples = collections.defaultdict(list)
for p in sorted(paths):
    base = os.path.basename(p)
    try:
        z = zipfile.ZipFile(p)
    except Exception as e:
        print("UNREADABLE", p, e)
        continue
    entries = z.namelist()
    for suffix in DEFINES:
        for e in entries:
            if e.endswith(suffix):
                print(f"DEFINES {base} {e} on {sorted(paths[p])}")
    for e in entries:
        if not e.endswith(".class"):
            continue
        try:
            data = z.read(e)
        except Exception:
            continue
        for label, rx in REFS.items():
            if rx.search(data):
                hits[label][base] += 1
                if len(samples[(label, base)]) < 8:
                    samples[(label, base)].append(e)

for label, counter in hits.items():
    print(f"\nREFERENCES {label}")
    for base, count in sorted(counter.items()):
        print(f"  {base}: {count} classes, sample {samples[(label, base)]}")
