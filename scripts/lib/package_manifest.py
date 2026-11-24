#!/usr/bin/env python3
"""package_manifest.py: PURE builder and validator of scholarchain-package-manifest-v1.

Subcommands:
  sbt-query --log F --root R
      Reads the captured output of ONE read-only sbt query run by package.sh:
        sbt -batch -no-colors "show hadoop/assembly/assemblyOutputPath"
            "show sparkAnalytics/assembly/assemblyOutputPath" "show services/Compile/mainClass"
      Prints HADOOP_JAR, SPARK_JAR (repository-relative) and SERVICES_MAIN_CLASS (NONE or a
      class name). The jar of each project is the single `[info] /abs/...jar` line under that
      project's base directory as declared in build.sbt: modules/hadoop (project hadoop, Scala 3,
      depends on core) and modules/spark (project sparkAnalytics, Scala 2.12, depends on
      core212). No path is guessed: zero or several candidates fail.
  build --root R --commit SHA --dirty true|false --created-at T --label L
        --hadoop-jar REL --spark-jar REL --services-main NONE|CLASS
        [--local-image-id sha256:HEX --image-tag TAG]
      Reads the two jars (size and SHA-256) and prints the manifest JSON.
  docker-alias --log F
      Reads the output of `sbt -batch -no-colors "show services/Docker/dockerAlias"` and prints
      IMAGE_REF (the local name:tag sbt-native-packager published). Only used when services has
      a single main class.
  validate --manifest F --head SHA --require-clean true|false [--root R]
      Checks the schema, that sourceCommit equals --head, that dirty is false when required,
      and, with --root, that every listed jar still has the recorded size and SHA-256.

A local image ID is recorded as LOCAL_IMAGE_ID. It is never a registry digest; registryDigest is
always null here (publication is Phase 14, D-13).

Exit codes: 0 ok, 1 gate failure, 2 usage or unreadable input, 3 pending, 4 refused.
"""

import os
import re
import sys

sys.dont_write_bytecode = True
import importlib.util as _ilu

_here = os.path.dirname(os.path.realpath(__file__))
L = sys.modules.get("sc__sclib")
if L is None:
    _spec = _ilu.spec_from_file_location("sc__sclib", os.path.join(_here, "_sclib.py"))
    L = _ilu.module_from_spec(_spec)
    sys.modules["sc__sclib"] = L
    _spec.loader.exec_module(L)

SCHEMA = "scholarchain-package-manifest-v1"
ANSI = re.compile(r"\x1b\[[0-9;]*[A-Za-z]")
INFO_JAR = re.compile(r"^\[info\] (/[^\s]+\.jar)$")
INFO_MAIN = re.compile(r"^\[info\] (None|Some\(([A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)*)\))$")
LOCAL_IMAGE = re.compile(r"^sha256:[0-9a-f]{64}$")
IMAGE_TAG = re.compile(r"^[a-z0-9][a-z0-9._/-]{0,127}:git-[0-9a-f]{40}$")
DOCKER_ALIAS = re.compile(r"^\[info\] ([a-z0-9][a-z0-9._/-]{0,127}:[A-Za-z0-9._-]{1,128})$")
CLASS_NAME = re.compile(r"^[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)*$")

# Facts from build.sbt at the P13 baseline: project -> (base directory, Scala line, core variant).
PROJECTS = {
    "hadoop": ("modules/hadoop", "3", "core"),
    "sparkAnalytics": ("modules/spark", "2.12", "core212"),
}


def sbt_query(log_path, root):
    root = os.path.realpath(root)
    text = L.read_bytes(log_path, 64 * 1024 * 1024, "sbt query log").decode("utf-8", "replace")
    jars = {p: [] for p in PROJECTS}
    mains = []
    for raw in text.splitlines():
        line = ANSI.sub("", raw).rstrip()
        m = INFO_JAR.match(line)
        if m:
            path = os.path.normpath(m.group(1))
            for proj, (base, _, _) in PROJECTS.items():
                if path.startswith(os.path.join(root, base) + os.sep):
                    jars[proj].append(path)
            continue
        m = INFO_MAIN.match(line)
        if m:
            mains.append(m.group(2) or "NONE")
    facts = []
    for proj in PROJECTS:
        found = sorted(set(jars[proj]))
        if len(found) != 1:
            L.fail(L.EX_GATE, "JAR_PATH_AMBIGUOUS", "expected exactly one assembly path for %s, found %d" % (proj, len(found)))
        if not os.path.isfile(found[0]) or os.path.islink(found[0]):
            L.fail(L.EX_GATE, "JAR_MISSING", "%s assembly is not a regular file: %s" % (proj, found[0]))
        facts.append(("HADOOP_JAR" if proj == "hadoop" else "SPARK_JAR", os.path.relpath(found[0], root)))
    if len(mains) != 1:
        L.fail(L.EX_GATE, "MAIN_CLASS_UNKNOWN", "expected exactly one services/Compile/mainClass line, found %d" % len(mains))
    facts.append(("SERVICES_MAIN_CLASS", mains[0]))
    return facts


def build(a):
    root = os.path.realpath(a.need("root"))
    label = a.need("label")
    if label not in L.LABELS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--label must be one of %s" % ", ".join(L.LABELS))
    created = a.need("created-at")
    L.parse_ts(created, "--created-at")
    arts = []
    for proj, arg in (("hadoop", "hadoop-jar"), ("sparkAnalytics", "spark-jar")):
        rel = L.safe_repo_relative(a.need(arg), "--" + arg)
        base, scala, variant = PROJECTS[proj]
        if not rel.startswith(base + "/") or not rel.endswith(".jar"):
            L.fail(L.EX_REFUSED, "BAD_PATH", "--%s must be a jar under %s" % (arg, base))
        full = os.path.join(root, rel)
        if os.path.islink(full) or not os.path.isfile(full):
            L.fail(L.EX_GATE, "JAR_MISSING", "%s is not a regular file" % rel)
        arts.append(
            {
                "name": proj,
                "sbtProject": proj,
                "scala": scala,
                "coreVariant": variant,
                "path": rel,
                "sizeBytes": os.path.getsize(full),
                "sha256": L.sha256_file(full),
            }
        )
    main = a.need("services-main")
    if main != "NONE" and not CLASS_NAME.match(main):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--services-main must be NONE or a class name")
    image_id = a.get("local-image-id")
    if main == "NONE":
        if image_id:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "an image ID without a services main class is impossible")
        image = {
            "status": "PENDING",
            "dependency": "D-12",
            "reason": "services has no single Compile/mainClass, so dockerLocal would build no entrypoint. P10-L1 (632801a, local only, unmerged) has several main classes and its own D-PKG gap.",
            "localImageId": None,
            "tag": None,
            "registryDigest": None,
        }
    else:
        if not image_id:
            image = {"status": "PENDING", "dependency": "D-12", "reason": "dockerLocal did not record an image", "localImageId": None, "tag": None, "registryDigest": None}
        else:
            L.expect_str(image_id, "--local-image-id", LOCAL_IMAGE, 71)
            tag = L.expect_str(a.need("image-tag"), "--image-tag", IMAGE_TAG, 180)
            if not tag.endswith(a.need("commit")):
                L.fail(L.EX_REFUSED, "TAG_NOT_FROM_COMMIT", "the image tag must derive from the source commit")
            image = {
                "status": "LOCAL_IMAGE",
                "mainClass": main,
                "localImageId": image_id,
                "localImageIdKind": "LOCAL_IMAGE_ID (not a registry digest)",
                "tag": tag,
                "registryDigest": None,
                "registryDependency": "D-13",
            }
    return {
        "schemaVersion": SCHEMA,
        "evidenceLabel": label,
        "sourceCommit": L.expect_str(a.need("commit"), "--commit", L.SHA40, 40),
        "dirty": L.bool_arg(a.need("dirty"), "--dirty"),
        "createdAt": created,
        "builder": {"sbtAlias": "packageJobs", "pathQuery": "show <project>/assembly/assemblyOutputPath"},
        "artifacts": arts,
        "serviceImage": image,
    }


def validate(m, head, require_clean, root=None):
    L.expect_keys(m, "manifest", ("schemaVersion", "evidenceLabel", "sourceCommit", "dirty", "createdAt", "builder", "artifacts", "serviceImage"))
    if m["schemaVersion"] != SCHEMA:
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "schemaVersion must be %s" % SCHEMA)
    if m["evidenceLabel"] not in L.LABELS:
        L.fail(L.EX_REFUSED, "BAD_VALUE", "evidenceLabel is not a known label")
    L.expect_str(m["sourceCommit"], "sourceCommit", L.SHA40, 40)
    L.expect_bool(m["dirty"], "dirty")
    L.parse_ts(m["createdAt"], "createdAt")
    if m["sourceCommit"] != head:
        L.fail(L.EX_REFUSED, "PACKAGE_COMMIT_MISMATCH", "the package was built from %s, not the expected commit %s" % (m["sourceCommit"], head))
    if require_clean and m["dirty"]:
        L.fail(L.EX_REFUSED, "PACKAGE_DIRTY", "the package was built from a dirty tree")
    arts = L.expect_list(m["artifacts"], "artifacts", 2, 2)
    names = sorted(x.get("name") for x in arts if isinstance(x, dict))
    if names != sorted(PROJECTS):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "artifacts must be exactly hadoop and sparkAnalytics")
    for x in arts:
        L.expect_keys(x, "artifact", ("name", "sbtProject", "scala", "coreVariant", "path", "sizeBytes", "sha256"))
        base, scala, variant = PROJECTS[x["name"]]
        if x["scala"] != scala or x["coreVariant"] != variant or x["sbtProject"] != x["name"]:
            L.fail(L.EX_REFUSED, "SCALA_BOUNDARY", "%s must be Scala %s on %s" % (x["name"], scala, variant))
        L.safe_repo_relative(x["path"], "artifact.path")
        L.expect_str(x["sha256"], "artifact.sha256", L.SHA256, 64)
        L.expect_int(x["sizeBytes"], "artifact.sizeBytes", 1, 4 * 1024 * 1024 * 1024)
        if root is not None:
            full = os.path.join(os.path.realpath(root), x["path"])
            if not os.path.isfile(full) or os.path.getsize(full) != x["sizeBytes"] or L.sha256_file(full) != x["sha256"]:
                L.fail(L.EX_GATE, "ARTIFACT_CHANGED", "%s no longer matches the manifest" % x["path"])
    img = m["serviceImage"]
    if not isinstance(img, dict) or img.get("status") not in ("PENDING", "LOCAL_IMAGE"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "serviceImage.status must be PENDING or LOCAL_IMAGE")
    if img.get("registryDigest") is not None:
        L.fail(L.EX_REFUSED, "UNEXPECTED_DIGEST", "package.sh never records a registry digest")
    return img["status"]


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd == "sbt-query":
        a = L.Args(rest, ("log", "root"))
        L.emit("PATHS_RESOLVED", sbt_query(a.need("log"), a.need("root")))
        return L.EX_OK
    if cmd == "docker-alias":
        a = L.Args(rest, ("log",))
        text = L.read_bytes(a.need("log"), 16 * 1024 * 1024, "sbt alias log").decode("utf-8", "replace")
        refs = []
        for raw in text.splitlines():
            m = DOCKER_ALIAS.match(ANSI.sub("", raw).rstrip())
            if m:
                refs.append(m.group(1))
        if len(refs) != 1:
            L.fail(L.EX_GATE, "IMAGE_REF_AMBIGUOUS", "expected one services/Docker/dockerAlias line, found %d" % len(refs))
        L.emit("IMAGE_REF_RESOLVED", [("IMAGE_REF", refs[0])])
        return L.EX_OK
    if cmd == "build":
        a = L.Args(rest, ("root", "commit", "dirty", "created-at", "label", "hadoop-jar", "spark-jar", "services-main", "local-image-id", "image-tag"))
        L.dump_json(build(a))
        return L.EX_OK
    if cmd == "validate":
        a = L.Args(rest, ("manifest", "head", "require-clean", "root"))
        m = L.load_json(a.need("manifest"), "package manifest", 1024 * 1024)
        head = L.expect_str(a.need("head"), "--head", L.SHA40, 40)
        status = validate(m, head, L.bool_arg(a.need("require-clean"), "--require-clean"), a.get("root"))
        L.emit("MANIFEST_VALID", [("SERVICE_IMAGE", status), ("SOURCE_COMMIT", m["sourceCommit"]), ("DIRTY", str(m["dirty"]).lower())])
        return L.EX_OK
    L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)


if __name__ == "__main__":
    L.main_guard(main)
