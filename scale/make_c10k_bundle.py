#!/usr/bin/env python3
"""Builds the c10k scale-stage bundle: one deterministic tar with the scale jar, the 16 pinned runtime jars,
the verified J01 and J02 upstream runs and the five configuration/policy files, plus a SHA-256 manifest.

  python3 -I scale/make_c10k_bundle.py --output /absolute/NEW/dir --scale-jar JAR --j01-run DIR --j02-run DIR \
      --config-dir DIR [--maven-cache DIR]

Writes only inside --output (which must not exist). It reads no network and no credential. The tar is what scripts/emr-hadoop-scale.sh
fetches, hash-checks and unpacks on the node; the same script runs on a laptop for a rehearsal.
"""
import argparse
import hashlib
import json
import sys
import tarfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
CONFIG_FILES = ["candidate-local-profile-v1.conf", "decision-local-profile-v1.conf", "match-scoring-v1.md",
                "researcher-resolution-v2.md", "c10k-resolution-01.json"]
EXPECT = {  # sha256 pins of the configuration files used by the Phase 5 c10k stages
    "candidate-local-profile-v1.conf": "d658fa0a9a6310f228d7de95b8d92565ddf0cf0980306afdab4b03a41e3a4496",
    "decision-local-profile-v1.conf": "cf2427ff0c3e027bdc58f8f1b2850eae94f06425c2d990cd3fc1fef18ffbd9ba",
    "researcher-resolution-v2.md": "bbf358124370bf629ffae4ecdabb6b20a0a620d2bf2e5b158b16fd555d93f739",
}


class BundleError(Exception):
    pass


def digest(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def maven_path(lock_path, cache):
    marker = "/maven2/"
    if marker not in lock_path:
        raise BundleError("not a Maven cache path: " + lock_path)
    rel = Path(lock_path.split(marker, 1)[1])
    if rel.is_absolute() or ".." in rel.parts or not rel.parts:
        raise BundleError("unexpected lock path: " + lock_path)
    return Path(cache).joinpath(*rel.parts)


def check_layout(run):
    if run.name[:4] != "run=" or run.parent.name[:9] != "snapshot=":
        raise BundleError("run directory must look like snapshot=X/run=Y: " + str(run))


def tree_files(root):
    root = Path(root)
    out = []
    for p in sorted(root.rglob("*")):
        rel = p.relative_to(root)
        if "hadoop-tmp" in rel.parts:
            continue
        if p.is_symlink():
            raise BundleError("symbolic link refused: " + str(p))
        if p.is_file():
            out.append((p, rel.as_posix()))
    return out


def main(argv):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--output", required=True)
    ap.add_argument("--scale-jar", required=True)
    ap.add_argument("--j01-run", required=True)
    ap.add_argument("--j02-run", required=True)
    ap.add_argument("--config-dir", required=True)
    ap.add_argument("--maven-cache", default=str(Path.home() / ".cache/coursier/v1/https/repo1.maven.org/maven2"))
    a = ap.parse_args(argv)
    out = Path(a.output)
    if not out.is_absolute() or out.exists():
        print("--output must be a new absolute path", file=sys.stderr)
        return 2
    try:
        lock = json.loads((HERE / "provenance/INPUTS.json").read_text())
        for run in (a.j01_run, a.j02_run):
            check_layout(Path(run))
        members = []  # (source path, member name)
        jar = Path(a.scale_jar)
        if jar.is_symlink() or not jar.is_file():
            raise BundleError("the scale jar must be a regular file")
        members.append((jar, "bundle/jars/scholarchain-scale.jar"))
        for i, name in enumerate(lock["runtime"]):
            src = maven_path(name, a.maven_cache)
            want = lock["jars"][name]["sha256"]
            if not src.is_file() or digest(src) != want:
                raise BundleError("runtime jar missing or hash differs: " + str(src))
            members.append((src, "bundle/jars/runtime/%02d-%s" % (i, src.name)))
        for tag, run in (("dblp", a.j01_run), ("openalex", a.j02_run)):
            run = Path(run)
            check_layout(run)
            for src, rel in tree_files(run):
                members.append((src, "bundle/upstream/%s/%s/%s/%s" % (tag, run.parent.name, run.name, rel)))
        for name in CONFIG_FILES:
            src = Path(a.config_dir) / name
            if not src.is_file():
                raise BundleError("missing configuration file " + name)
            if name in EXPECT and digest(src) != EXPECT[name]:
                raise BundleError("configuration hash differs: " + name)
            members.append((src, "bundle/config/" + name))
        out.mkdir(parents=True)
        manifest = []
        tar_path = out / "scale-c10k-bundle.tar"
        with tarfile.open(tar_path, "x", format=tarfile.PAX_FORMAT) as tar:
            for src, name in sorted(members, key=lambda m: m[1]):
                info = tar.gettarinfo(str(src), arcname=name)
                info.uid = info.gid = 0
                info.uname = info.gname = ""
                info.mtime = 0
                info.mode = 0o644
                with open(src, "rb") as f:
                    tar.addfile(info, f)
                manifest.append("%s  %s" % (digest(src), name[len("bundle/"):]))
        (out / "MANIFEST.sha256").write_text("\n".join(sorted(manifest, key=lambda l: l.split("  ", 1)[1])) + "\n")
        record = {"tar": tar_path.name, "tarSha256": digest(tar_path), "tarBytes": tar_path.stat().st_size,
                  "members": len(manifest), "scaleJarSha256": digest(jar)}
        (out / "BUNDLE-RECORD.json").write_text(json.dumps(record, indent=2) + "\n")
        print(json.dumps(record))
        return 0
    except BundleError as e:
        print("REFUSED: " + str(e), file=sys.stderr)
        return 3


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
