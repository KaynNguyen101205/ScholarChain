#!/usr/bin/env python3
"""R01-DEPS triage reader. Read-only over its inputs. Prints to stdout only.

Run with: python3 -I triage.py <repo-root>

Inputs: sbt update caches for each project, the archived OSV responses under
docs/agent-runs/phase-02/phase-2b/logs/deps, and the two job assemblies.
Advisory text is handled as data. Only ids, severities, and ranges are read.
"""
import collections
import glob
import json
import os
import re
import sys
import time
import zipfile

root = sys.argv[1]
DEPS = os.path.join(root, "docs/agent-runs/phase-02/phase-2b/logs/deps")

PROJECTS = {
    "core": "modules/core/target/scala-3.3.9/update/update_cache_3/output",
    "core212": ".variants/core212/target/scala-2.12/update/update_cache_2.12/output",
    "hadoop": "modules/hadoop/target/scala-3.3.9/update/update_cache_3/output",
    "entityResolution": "modules/entity-resolution/target/scala-3.3.9/update/update_cache_3/output",
    "sparkAnalytics": "modules/spark/target/scala-2.12/update/update_cache_2.12/output",
    "storage": "modules/storage/target/scala-3.3.9/update/update_cache_3/output",
    "rag": "modules/rag/target/scala-3.3.9/update/update_cache_3/output",
    "services": "modules/services/target/scala-3.3.9/update/update_cache_3/output",
    "contractTests": "tests/contracts/target/scala-3.3.9/update/update_cache_3/output",
}
# sbt classpaths resolve from the -internal configurations.
CLASSPATHS = {"Compile": "compile-internal", "Runtime": "runtime-internal", "Test": "test-internal"}

SEV_ORDER = ["CRITICAL", "HIGH", "MODERATE", "LOW", None]


def cfg_name(c):
    return c["configuration"]["name"] if isinstance(c["configuration"], dict) else c["configuration"]


def key(m):
    return f'{m["organization"]}:{m["name"]}:{m["revision"]}'


def load_project(path):
    d = json.load(open(os.path.join(root, path)))
    out = {}
    for c in d["configurations"]:
        mods = {}
        for r in c["modules"]:
            k = key(r["module"])
            parents = []
            for caller in r.get("callers", []):
                cm = caller.get("caller") or {}
                if cm:
                    parents.append(key(cm))
            mods[k] = {"evicted": r.get("evicted", False), "parents": sorted(set(parents))}
        out[cfg_name(c)] = mods
    return out


def advisories(directory):
    res = collections.defaultdict(dict)
    for f in glob.glob(os.path.join(DEPS, directory, "*.json")):
        base = os.path.basename(f)[: -len(".json")]
        parts = base.split("__")
        if len(parts) != 3:
            continue
        data = json.load(open(f))
        for v in data.get("vulns", []):
            sev = (v.get("database_specific") or {}).get("severity")
            fixed = sorted(
                {
                    e["fixed"]
                    for a in v.get("affected", [])
                    for r in a.get("ranges", [])
                    for e in r.get("events", [])
                    if "fixed" in e
                }
            )
            cves = [a for a in v.get("aliases", []) if a.startswith("CVE-")]
            res[":".join(parts)][v["id"]] = (sev, cves, fixed, v.get("summary", "")[:90])
    return res


def paths_to_root(mods, target, limit=6):
    """All distinct caller chains from a root (a module with no known parent, or the
    project module) down to target. Chains are returned root first."""
    found, stack = [], [(target, [target])]
    while stack and len(found) < 200:
        cur, chain = stack.pop()
        parents = [p for p in mods.get(cur, {}).get("parents", []) if p not in chain]
        if not parents:
            found.append(list(reversed(chain)))
            continue
        for p in parents:
            stack.append((p, chain + [p]))
    found.sort(key=lambda c: (len(c), c))
    return found[:limit], len(found)


projects = {p: load_project(f) for p, f in PROJECTS.items() if os.path.exists(os.path.join(root, f))}
print("== update caches")
for p, f in PROJECTS.items():
    full = os.path.join(root, f)
    if os.path.exists(full):
        print(p, time.strftime("%Y-%m-%dT%H:%M:%S%z", time.localtime(os.path.getmtime(full))), f)
    else:
        print(p, "MISSING", f)

resolved = advisories("osv-resolved")
shaded = advisories("osv-shaded")

print("\n== recount of archived OSV, resolved modules")
uniq = {}
for k, vs in resolved.items():
    uniq.update(vs)
print("modules with hits", len(resolved), "rows", sum(len(v) for v in resolved.values()), "unique", len(uniq))
print("unique by severity", collections.Counter(v[0] for v in uniq.values()))
print("rows by severity", collections.Counter(x[0] for v in resolved.values() for x in v.values()))
print("== recount, shaded")
suniq = {}
for k, vs in shaded.items():
    suniq.update(vs)
print("modules with hits", len(shaded), "rows", sum(len(v) for v in shaded.values()), "unique", len(suniq))
print("unique by severity", collections.Counter(v[0] for v in suniq.values()))
print("overlap of unique ids, resolved and shaded", len(set(uniq) & set(suniq)))

print("\n== per-module exposure, every module with a Critical or High advisory")
for mod in sorted(resolved):
    vs = resolved[mod]
    top = [i for i, v in vs.items() if v[0] in ("CRITICAL", "HIGH")]
    if not top:
        continue
    print(f"\n### {mod}")
    for i in sorted(top, key=lambda i: (SEV_ORDER.index(vs[i][0]), i)):
        print(f"  {vs[i][0]} {i} {','.join(vs[i][1])} fixed={vs[i][2]} {vs[i][3]}")
    for p, cfgs in projects.items():
        row, evicted = {}, []
        for label, c in CLASSPATHS.items():
            m = cfgs.get(c, {})
            if mod in m:
                if m[mod]["evicted"]:
                    evicted.append(label)
                else:
                    row[label] = True
        extra = [c for c in ("compile", "provided", "runtime", "test", "optional") if mod in cfgs.get(c, {}) and not cfgs[c][mod]["evicted"]]
        if row or evicted:
            print(f"  on {p}: classpaths={sorted(row)} evicted_in={evicted} sbt_configs={extra}")
            cfg = "provided" if "provided" in extra else CLASSPATHS[sorted(row)[0]] if row else None
            if cfg:
                chains, total = paths_to_root(cfgs[cfg], mod)
                print(f"    paths from {cfg}, {total} found, shortest {len(chains)}:")
                for ch in chains:
                    print("      " + " -> ".join(ch))

print("\n== same module at other versions, per project")
for mod in sorted(resolved):
    o, n, _ = mod.split(":")
    for p, cfgs in projects.items():
        seen = collections.defaultdict(set)
        for c, ms in cfgs.items():
            for k, m in ms.items():
                if k.startswith(f"{o}:{n}:"):
                    seen[k.split(":")[2]].add(("evicted:" if m["evicted"] else "") + c)
        if len(seen) > 1:
            print(mod, p, {k: sorted(v) for k, v in seen.items()})

print("\n== shaded Critical and High, by embedded coordinate")
for mod in sorted(shaded):
    for i, v in sorted(shaded[mod].items()):
        if v[0] in ("CRITICAL", "HIGH"):
            print(f"{mod} {v[0]} {i} {','.join(v[1])} fixed={v[2]} {v[3]}")

print("\n== hosts of shaded coordinates in the resolved modules, per project")
for host in ("org.apache.hadoop:hadoop-client-runtime", "org.apache.spark:spark-core_2.12"):
    for p, cfgs in projects.items():
        for c in ("provided", "compile-internal", "runtime-internal", "test-internal"):
            for k, m in cfgs.get(c, {}).items():
                if k.startswith(host + ":") and not m["evicted"]:
                    print(p, c, k)

print("\n== assembled jars")
PREFIXES = {
    "netty": ["io/netty/"], "jackson": ["com/fasterxml/jackson/"], "guava": ["com/google/common/", "com/google/thirdparty/"],
    "protobuf": ["com/google/protobuf/"], "aircompressor": ["io/airlift/compress/"], "ivy": ["org/apache/ivy/"],
    "log4j": ["org/apache/logging/log4j/"], "zookeeper": ["org/apache/zookeeper/", "org/apache/jute/"],
    "commons-lang3": ["org/apache/commons/lang3/"], "lz4": ["net/jpountz/"], "snappy": ["org/xerial/snappy/"],
    "jetty": ["org/eclipse/jetty/", "org/sparkproject/jetty/"], "jline": ["org/jline/"], "nimbus": ["com/nimbusds/"],
    "commons-configuration2": ["org/apache/commons/configuration2/"], "hadoop": ["org/apache/hadoop/"], "spark": ["org/apache/spark/"],
    "curator": ["org/apache/curator/"],
}
for pattern in ("modules/hadoop/target/scala-3.3.9/hadoop-assembly-*.jar", "modules/spark/target/scala-2.12/sparkAnalytics-assembly-*.jar"):
    for j in sorted(glob.glob(os.path.join(root, pattern))):
        st = os.stat(j)
        z = zipfile.ZipFile(j)
        names = z.namelist()
        print("\n" + os.path.relpath(j, root), "size", st.st_size, "mtime", time.strftime("%Y-%m-%dT%H:%M:%S%z", time.localtime(st.st_mtime)), "entries", len(names))
        for label, ps in PREFIXES.items():
            print(f"  {label}: {sum(1 for n in names if any(n.startswith(p) for p in ps))}")
        print("  nested jars:", [n for n in names if n.endswith((".jar", ".war"))][:10])
        print("  native libs:", [n for n in names if n.endswith((".so", ".dll", ".dylib", ".jnilib"))][:10])
        print("  pom.properties:", [n for n in names if n.endswith("pom.properties")][:40])
        tops = collections.Counter("/".join(n.split("/")[:2]) for n in names if n.endswith(".class"))
        print("  class roots:", dict(tops.most_common(30)))
