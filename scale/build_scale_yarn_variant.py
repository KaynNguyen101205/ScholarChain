#!/usr/bin/env python3
"""Rebuild the ScholarChain scale jar from the packaged sources, without reading any dataset.

What it does, in this order (it never overwrites anything and refuses an output directory that exists):
  1. verifies the pinned inputs: the dependency lock, the source archive and each of its members,
     every compiler and runtime jar, and optionally the JDK files;
  2. compiles the 153 Scala sources of the archive with the Scala 3.3.9 compiler (the "base" build, same
     flags as provenance/build_scale.py.orig) and packages them with fixed ZIP metadata;
  3. compiles the capacity entry ScaleRawErMain (sources/ScaleRawErMain.capacity-05.scala) against the
     base jar (same flags as provenance/build_capacity.py.orig) and replaces the three ScaleRawErMain
     members of the base jar;
  4. writes BUILD-RECORD.json (commands, tool versions, exit codes, hashes) and, with --reference-jar,
     JAR-COMPARISON.json (member names, member bytes and ZIP metadata compared one by one).

The build is local: it runs a compiler and nothing else. A successful build is not evidence that the jar
was run on EMR or YARN.

Run it from anywhere:
  python3 -I scale/build_scale_bundle.py --output /absolute/new/dir [--maven-cache DIR] [--java-home DIR]
                                         [--reference-jar JAR] [--strict-jdk]
"""
import argparse
import hashlib
import json
import os
import platform
import subprocess
import sys
import time
from pathlib import Path, PurePosixPath
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

HERE = Path(__file__).resolve().parent
LOCK_SHA256 = "428f30e805e59d490a15b9eb0766cdc695b6254210fa9f9c3a1722ea72094945"
CAPACITY_SOURCE_SHA256 = "c4cd65fe3b0f2bc0cf423394b50652234a9730bea7e70a68f73cf6a5b4482beb"
# Values recorded by the original builds; compared and reported, never enforced.
RECORDED_BASE_JAR_SHA256 = "171f5ada998866bc67037c8ec88171ca9527cca71860627c4d3fa882453613c0"
RECORDED_CAPACITY_JAR_SHA256 = "db5018d24b283e74d3446da40c23043d5eec82c082f87466b37d14297443fca4"
PUBLIC_ENTRIES = ["DblpLocalMain", "GraphExportLocalMain", "ScalePreparationHandoffMain", "ScaleRawErMain"]
FIXED_DATE = (1980, 1, 1, 0, 0, 0)
DEFAULT_CACHE = Path.home() / ".cache/coursier/v1/https/repo1.maven.org/maven2"
DEFAULT_JAVA_HOME = Path(os.environ.get("JAVA_HOME") or "/usr/lib/jvm/java-17-openjdk-amd64")


class BuildError(Exception):
    pass


def digest(path):
    h = hashlib.sha256()
    with Path(path).open("rb") as stream:
        while block := stream.read(1024 * 1024):
            h.update(block)
    return h.hexdigest()


def verified(path, expected):
    path = Path(path)
    if not path.is_file():
        raise BuildError("missing file: " + str(path))
    if digest(path) != expected:
        raise BuildError("digest differs: " + str(path))
    return path


def maven_path(lock_path, cache):
    """Maps a lock entry (an absolute path inside a Maven cache on the original machine) to this machine's cache."""
    marker = "/maven2/"
    if marker not in lock_path:
        raise BuildError("lock entry is not a Maven cache path: " + lock_path)
    rel = PurePosixPath(lock_path.split(marker, 1)[1])
    if rel.is_absolute() or ".." in rel.parts or not rel.parts:
        raise BuildError("unexpected lock path: " + lock_path)
    return Path(cache).joinpath(*rel.parts)


def safe_member(name):
    path = PurePosixPath(name)
    if path.is_absolute() or any(part in ("", ".", "..") for part in name.split("/")):
        raise BuildError("unexpected archive path: " + name)
    return path


def write_member(root, name, data):
    dest = root / safe_member(name)
    dest.parent.mkdir(parents=True, exist_ok=True)
    with dest.open("xb") as out:
        out.write(data)
    return dest


def run(cmd, log_path, env, cwd=None):
    started = time.monotonic()
    with open(log_path, "xb") as log:
        result = subprocess.run(cmd, stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT, env=env, cwd=cwd,
                                check=False)
    return result.returncode, round(time.monotonic() - started, 3)


def pack(entries, target):
    """entries: sorted (name, bytes). Fixed ZIP metadata so that the same bytes give the same jar."""
    with ZipFile(target, "x", ZIP_DEFLATED) as z:
        for name, data in entries:
            info = ZipInfo(name, FIXED_DATE)
            info.external_attr = 0o100644 << 16
            info.create_system = 3
            z.writestr(info, data, compress_type=ZIP_DEFLATED)


def compare_jars(new_jar, ref_jar):
    """Member names, member bytes and ZIP metadata, one member at a time. Classifies; does not judge behaviour."""
    with ZipFile(new_jar) as a, ZipFile(ref_jar) as b:
        ai = {i.filename: i for i in a.infolist()}
        bi = {i.filename: i for i in b.infolist()}
        only_new = sorted(set(ai) - set(bi))
        only_ref = sorted(set(bi) - set(ai))
        content = []
        meta = {}
        for name in sorted(set(ai) & set(bi)):
            if a.read(name) != b.read(name):
                content.append(name)
            for field in ("date_time", "compress_type", "external_attr", "create_system", "flag_bits", "extra", "comment"):
                if getattr(ai[name], field) != getattr(bi[name], field):
                    meta.setdefault(field, []).append(name)
        order_same = [i.filename for i in a.infolist()] == [i.filename for i in b.infolist()]
    if only_new or only_ref:
        verdict = "MEMBER_SET_DIFFERS"
    elif content:
        verdict = "MEMBER_BYTES_DIFFER"
    elif meta or not order_same:
        verdict = "ZIP_METADATA_OR_ORDER_ONLY"
    else:
        verdict = "IDENTICAL_ZIP_STRUCTURE"
    return {
        "verdict": verdict,
        "newJarSha256": digest(new_jar),
        "referenceJarSha256": digest(ref_jar),
        "membersNew": len(ai), "membersReference": len(bi),
        "onlyInNew": only_new, "onlyInReference": only_ref,
        "membersWithDifferentBytes": content,
        "metadataDifferences": {k: {"members": len(v), "sample": v[:5]} for k, v in meta.items()},
        "memberOrderIdentical": order_same,
        "note": "A classification of the files only. It does not claim the two jars behave the same.",
    }


def tool_versions(java):
    out = subprocess.run([str(java), "-version"], capture_output=True, text=True, check=False)
    return (out.stderr or out.stdout).strip().splitlines()


def build(args):
    os.umask(0o077)
    out = Path(args.output)
    if not out.is_absolute():
        raise BuildError("--output must be an absolute path")
    if out.exists():
        raise BuildError("output directory exists; give a new one: " + str(out))
    java_home = Path(args.java_home)
    java = java_home / "bin/java"
    cache = Path(args.maven_cache)
    lock_file = verified(HERE / "provenance/INPUTS.json", LOCK_SHA256)
    lock = json.loads(lock_file.read_bytes())
    archive = verified(HERE / "sources/production-sources.zip", lock["sourceZipSha256"])
    capacity_source = verified(HERE / "sources/ScaleRawErMain.capacity-05.scala", CAPACITY_SOURCE_SHA256)
    if not java.is_file():
        raise BuildError("no java at " + str(java))
    release = (java_home / "release").read_text()
    if 'JAVA_VERSION="17.' not in release:
        raise BuildError("JDK 17 required")
    jdk_pins = {}
    for name, pin in lock["jdk"].items():
        rel = name.split("/java-17-openjdk-amd64/", 1)[1]
        actual = digest(java_home / rel) if (java_home / rel).is_file() else None
        jdk_pins[rel] = {"pinned": pin, "actual": actual, "match": actual == pin}
        if args.strict_jdk and actual != pin:
            raise BuildError("JDK file differs from the lock: " + rel)
    compiler = [maven_path(p, cache) for p in lock["compiler"]]
    runtime = [maven_path(p, cache) for p in lock["runtime"]]
    for name, row in lock["jars"].items():
        verified(maven_path(name, cache), row["sha256"])
    out.mkdir(mode=0o700)
    src, classes, cap_classes = out / "src", out / "classes", out / "classes-capacity"
    classes.mkdir(), cap_classes.mkdir()
    env = {"PATH": "/usr/bin:/bin", "LANG": "C.UTF-8", "HOME": str(out)}

    sources, resources = [], []
    with ZipFile(archive) as z:
        if sorted(z.namelist()) != sorted(lock["sources"]):
            raise BuildError("source archive membership differs from the lock")
        for name in z.namelist():
            file = write_member(src, name, z.read(name))
            verified(file, lock["sources"][name]["sha256"])
            if name.endswith("/scholarchain/hadoop/JobSupport.scala"):
                file.write_bytes(Path(args.jobsupport).read_bytes())  # variant: replaced AFTER the pin check
            if name.endswith(".scala"):
                sources.append(str(file))
            else:
                resources.append((file, name.split("/src/main/resources/", 1)[1]))

    base_cmd = [str(java), "-Xmx2304m", "-XX:ActiveProcessorCount=4", "-Dfile.encoding=UTF-8",
                "-cp", os.pathsep.join(map(str, compiler)), "dotty.tools.dotc.Main", "-release", "17",
                "-encoding", "UTF-8", "-classpath", os.pathsep.join(map(str, runtime)), "-d", str(classes), *sorted(sources)]
    code, secs = run(base_cmd, out / "compiler-base.log", env)
    record = {"scope": "local build only; not evidence of an EMR or YARN run",
              "javaVersion": tool_versions(java), "jdkFiles": jdk_pins,
              "platform": platform.platform(), "python": sys.version.split()[0],
              "lockSha256": LOCK_SHA256, "sourceArchiveSha256": lock["sourceZipSha256"],
              "baseCompile": {"argv": base_cmd, "exit": code, "seconds": secs, "sourceFiles": len(sources)}}
    (out / "BUILD-RECORD.json").write_text(json.dumps(record, indent=2) + "\n")
    if code:
        raise BuildError("base compile failed with exit %d (see compiler-base.log)" % code)

    names = {}
    for path in sorted(classes.rglob("*")):
        if path.is_file():
            names[path.relative_to(classes).as_posix()] = path.read_bytes()
    for file, name in resources:
        names[name] = file.read_bytes()
    for entry in PUBLIC_ENTRIES:
        if "scholarchain/hadoop/" + entry + ".class" not in names:
            raise BuildError("compiled entry missing: " + entry)
    base_jar = out / "scholarchain-scale.base.jar"
    pack(sorted(names.items()), base_jar)
    record["baseJar"] = {"sha256": digest(base_jar), "recordedByOriginalBuild": RECORDED_BASE_JAR_SHA256,
                         "equalsRecorded": digest(base_jar) == RECORDED_BASE_JAR_SHA256, "members": len(names)}

    # The original build compiled the file under its real name, and the name ends up in the SourceFile attribute
    # (stack traces): the packaged copy carries a longer name, so it is copied back to ScaleRawErMain.scala first.
    cap_src = write_member(out / "src-capacity", "ScaleRawErMain.scala", capacity_source.read_bytes())
    cap_cmd = [str(java), "-Xmx1536m", "-XX:ActiveProcessorCount=2", "-Djava.io.tmpdir=" + str(out),
               "-cp", os.pathsep.join(map(str, compiler)), "dotty.tools.dotc.Main", "-release", "17", "-encoding", "UTF-8",
               "-classpath", os.pathsep.join([str(base_jar), *map(str, runtime)]), "-d", str(cap_classes), str(cap_src)]
    code, secs = run(cap_cmd, out / "compiler-capacity.log", env)
    record["capacityCompile"] = {"argv": cap_cmd, "exit": code, "seconds": secs, "sourceFiles": 1}
    (out / "BUILD-RECORD.json").write_text(json.dumps(record, indent=2) + "\n")
    if code:
        raise BuildError("capacity compile failed with exit %d (see compiler-capacity.log)" % code)
    additions = {p.relative_to(cap_classes).as_posix(): p.read_bytes() for p in cap_classes.rglob("*") if p.is_file()}
    if not additions or not all(n.startswith("scholarchain/hadoop/ScaleRawErMain") for n in additions):
        raise BuildError("unexpected capacity compile output: " + ", ".join(sorted(additions)))

    final = out / "scholarchain-scale.jar"
    with ZipFile(base_jar) as zin, ZipFile(final, "x", ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            if info.filename not in additions:
                zout.writestr(info, zin.read(info.filename))
        for name, data in sorted(additions.items()):
            info = ZipInfo(name, FIXED_DATE)  # the original build used the current time here
            info.external_attr = 0o100644 << 16
            info.create_system = 3
            zout.writestr(info, data, compress_type=ZIP_DEFLATED)
    fat = out / "scholarchain-scale-yarn.jar"
    with ZipFile(final) as zin, ZipFile(fat, "x", ZIP_DEFLATED) as zout:
        seen = set()
        for info in zin.infolist():
            zout.writestr(info, zin.read(info.filename)); seen.add(info.filename)
        for jar in runtime:
            if Path(jar).name.startswith("hadoop-client-"):
                continue
            with ZipFile(jar) as zj:
                for info in zj.infolist():
                    n = info.filename
                    if info.is_dir() or n in seen or n.startswith("META-INF/") or n.endswith("module-info.class"):
                        continue
                    ni = ZipInfo(n, FIXED_DATE); ni.external_attr = 0o100644 << 16; ni.create_system = 3
                    zout.writestr(ni, zj.read(n), compress_type=ZIP_DEFLATED); seen.add(n)
    record["yarnVariant"] = {"jar": "scholarchain-scale-yarn.jar", "sha256": digest(fat), "jobSupportSha256": digest(Path(args.jobsupport)),
                             "note": "variant jar; not the pinned scholarchain-scale.jar"}
    print("YARN_JAR_SHA256=" + digest(fat))
    record["finalJar"] = {"sha256": digest(final), "recordedByOriginalBuild": RECORDED_CAPACITY_JAR_SHA256,
                          "equalsRecorded": digest(final) == RECORDED_CAPACITY_JAR_SHA256,
                          "replacedMembers": sorted(additions),
                          "zipTimestampOfReplacedMembers": "fixed 1980-01-01 (the original build used the build time)"}
    if args.reference_jar:
        report = compare_jars(final, Path(args.reference_jar))
        (out / "JAR-COMPARISON.json").write_text(json.dumps(report, indent=2) + "\n")
        record["comparisonVerdict"] = report["verdict"]
    (out / "BUILD-RECORD.json").write_text(json.dumps(record, indent=2) + "\n")
    print("FINAL_JAR_SHA256=" + record["finalJar"]["sha256"])
    print("BASE_JAR_SHA256=" + record["baseJar"]["sha256"])
    if args.reference_jar:
        print("COMPARISON=" + record["comparisonVerdict"])
    return 0


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--output", required=True, type=Path, help="new absolute directory for the build; must not exist")
    p.add_argument("--maven-cache", type=Path, default=DEFAULT_CACHE, help="Maven repository cache holding the pinned jars")
    p.add_argument("--java-home", type=Path, default=DEFAULT_JAVA_HOME, help="JDK 17 home")
    p.add_argument("--reference-jar", type=Path, help="a jar to compare the result with, member by member")
    p.add_argument("--jobsupport", required=True, type=Path, help="JobSupport.scala with the YARN framework switch")
    p.add_argument("--strict-jdk", action="store_true", help="refuse unless the JDK files carry the pinned hashes")
    args = p.parse_args(argv)
    try:
        return build(args)
    except BuildError as e:
        print("REFUSED: " + str(e), file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
