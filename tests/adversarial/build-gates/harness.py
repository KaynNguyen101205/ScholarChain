#!/usr/bin/env python3
"""Bound negative cases for the build gates. Every mutation lands in an isolated copy.

Usage, from anywhere:
  python3 -I harness.py manifest              hash the active checkout, read only
  python3 -I harness.py prepare <copy>        create the copy, verify it, run the baseline check
  python3 -I harness.py cases <copy> [ids]    run the cases, all of them when no id is given
  python3 -I harness.py verify                compare the active checkout with the saved manifest

<copy> is a fresh directory name under tests/target/repair-01. This harness reads the active
checkout only to list and hash files. In a copy it may test, hash, and stat the marker, and only sbt
writes the marker.
"""
import dataclasses
import datetime
import hashlib
import os
import pathlib
import re
import shutil
import subprocess
import sys
import time
from typing import Callable, Dict, List, Optional, Tuple

ROOT = pathlib.Path(__file__).resolve().parents[3]
OUT = ROOT / "tests/target/repair-01"
LOGS = OUT / "logs"
MANIFEST = OUT / "implementation-manifest.sha256"
RESULTS = OUT / "results.tsv"
SYNTH = OUT / "synth-repo"
JDK = "/usr/lib/jvm/java-17-openjdk-amd64"
SCALAFMT = pathlib.Path.home() / ".local/bin/scalafmt"

# Relative to a copy. Joined to nothing else.
MARKER = ".claude/.last-test-run"

EXCLUDED_PREFIXES = (
    "docs/",
    ".claude/",
    "reports/dependencies/",
    "tests/adversarial/build-gates/",
)
EXCLUDED_FILES = {"CLAUDE.md", "README.md", ".mcp.json"}

# Generated in a copy by sbt or Spark. All of them are ignored by .gitignore. A file directly in
# .variants is not skipped, so a stray file there shows up as a difference.
GENERATED_DIRS = {"target", ".bsp", "spark-warehouse", "metastore_db"}
GENERATED_FILES = {"derby.log"}

CASE_SBT = "zz-case.sbt"
SYNTH_RESOLVER = (
    'val synthRepo = Def.setting((ThisBuild / baseDirectory).value.getParentFile / "synth-repo")\n'
    'ThisBuild / resolvers += "synth" at ("file://" + synthRepo.value)\n'
)

COLUMNS = [
    "case",
    "mutation",
    "command",
    "exit",
    "marker_before",
    "marker_after",
    "intended_error_observed",
    "restored",
    "only_mutated_paths",
    "formatting_ok",
    "markTestRun_absent",
    "verdict",
]


def sha256(path: pathlib.Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def excluded(path: str) -> bool:
    return path in EXCLUDED_FILES or path.startswith(EXCLUDED_PREFIXES)


def active_manifest() -> Dict[str, str]:
    listed = subprocess.run(
        ["git", "ls-files", "-co", "--exclude-standard", "-z"],
        cwd=ROOT,
        check=True,
        stdout=subprocess.PIPE,
    ).stdout.decode()
    paths = sorted(set(p for p in listed.split("\0") if p and not excluded(p)))
    return {p: sha256(ROOT / p) for p in paths if (ROOT / p).is_file()}


def render_manifest(manifest: Dict[str, str]) -> str:
    return "".join(f"{digest}  {path}\n" for path, digest in sorted(manifest.items()))


def load_manifest() -> Dict[str, str]:
    lines = MANIFEST.read_text().splitlines()
    return {line[66:]: line[:64] for line in lines}


def copy_listing(copy: pathlib.Path) -> Dict[str, str]:
    found = {}
    for here, dirs, files in os.walk(copy):
        relative = pathlib.Path(here).relative_to(copy)
        dirs[:] = [
            d
            for d in dirs
            if d not in GENERATED_DIRS
            and not (relative == pathlib.Path(".") and d == ".claude")
            and not (relative == pathlib.Path("project") and d == "project")
        ]
        for name in files:
            if name not in GENERATED_FILES:
                path = pathlib.Path(here) / name
                found[str(path.relative_to(copy))] = sha256(path)
    return found


def differing(listing: Dict[str, str], manifest: Dict[str, str]) -> List[str]:
    keys = set(listing) | set(manifest)
    return sorted(k for k in keys if listing.get(k) != manifest.get(k))


def checked_copy(name: str) -> pathlib.Path:
    if not re.fullmatch(r"copy-[0-9a-z-]+", name):
        sys.exit(f"copy name must look like copy-1: {name}")
    return OUT / name


def observe(copy: pathlib.Path) -> str:
    marker = copy / MARKER
    if not marker.is_file():
        return "absent"
    stat = marker.stat()
    stamp = datetime.datetime.fromtimestamp(stat.st_mtime).isoformat()
    return f"present sha256={sha256(marker)} mtime_ns={stat.st_mtime_ns} mtime={stamp}"


def sbt(copy: pathlib.Path, label: str, args: List[str]) -> Tuple[int, str]:
    log = LOGS / f"{label}.log"
    command = ["timeout", "480", "sbt", "-java-home", JDK, "-Dsbt.supershell=false"]
    command += ["-Dsbt.color=false", *args]
    with log.open("w") as out:
        rc = subprocess.run(
            command, cwd=copy, stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT
        ).returncode
    return rc, log.read_text(errors="replace")


def formatted(copy: pathlib.Path, paths: List[str]) -> bool:
    """True when the standalone pinned scalafmt finds every mutated Scala or sbt file formatted."""
    targets = [str(copy / p) for p in paths if p.endswith((".scala", ".sbt"))]
    if not targets:
        return True
    rc = subprocess.run(
        [str(SCALAFMT), "--non-interactive", "--test", "--config", str(copy / ".scalafmt.conf")]
        + targets,
        cwd=copy,
        stdin=subprocess.DEVNULL,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    ).returncode
    return rc == 0


# Mutations. Each returns the bytes needed to undo it: path -> original bytes, or None for a new
# file. A failed precondition raises before anything is written.


def replace(copy: pathlib.Path, path: str, old: str, new: str) -> Dict[str, Optional[bytes]]:
    file = copy / path
    original = file.read_bytes()
    text = original.decode()
    if text.count(old) != 1:
        raise RuntimeError(f"{path}: expected one occurrence of {old!r}")
    file.write_text(text.replace(old, new))
    return {path: original}


def add(copy: pathlib.Path, path: str, text: str) -> Dict[str, Optional[bytes]]:
    file = copy / path
    if file.exists():
        raise RuntimeError(f"{path} already exists")
    file.write_text(text)
    return {path: None}


def restore(copy: pathlib.Path, undo: Dict[str, Optional[bytes]]) -> None:
    for path, original in undo.items():
        file = copy / path
        if original is None:
            file.unlink()
        else:
            file.write_bytes(original)


def edit_build(old: str, new: str) -> Callable:
    return lambda copy: replace(copy, "build.sbt", old, new)


def dependency(project: str, *artifacts: str) -> Callable:
    lines = [
        f'LocalProject("{project}") / libraryDependencies += "org.synth" % "{a}" % "1.0"\n'
        for a in artifacts
    ]
    return lambda copy: add(copy, CASE_SBT, SYNTH_RESOLVER + "".join(lines))


STRAY = "package stray\n\nobject Stray {\n  def broken( = ???\n"
STRAY_PATHS = [".variants/core212/Stray.scala", "modules/core/Stray.scala"]


def strays(copy: pathlib.Path) -> Dict[str, Optional[bytes]]:
    undo: Dict[str, Optional[bytes]] = {}
    for path in STRAY_PATHS:
        undo.update(add(copy, path, STRAY))
    return undo


def strays_with_base_sources(copy: pathlib.Path) -> Dict[str, Optional[bytes]]:
    undo = strays(copy)
    undo.update(
        replace(copy, "build.sbt", "Seq(sourcesInBase := false) ++ wire", "Seq(sourcesInBase := true) ++ wire")
    )
    return undo


def lockstep_count(copy: pathlib.Path) -> Dict[str, Optional[bytes]]:
    undo = replace(
        copy,
        "modules/core/src/test/scala/scholarchain/compat/CompatFixture.scala",
        "count = 2147483647,",
        "count = 2147483646,",
    )
    for path in (
        "modules/core/src/test/resources/compat/compat-fixture.golden.json",
        "tests/contracts/src/test/resources/contracts/compat-wire-contract.json",
    ):
        undo.update(replace(copy, path, '"count":2147483647,', '"count":2147483646,'))
    return undo


HADOOP_EDGE = '.in(file("modules/hadoop"))\n  .dependsOn(core)'
SPARK_EDGE = '.dependsOn(core212 % "compile->compile;test->test")'
RUNTIME_DEP = '"hadoop-client-runtime" % ledger.value("hadoop") % Provided'
HADOOP_SETTINGS = HADOOP_EDGE + "\n  .settings(\n    scala3Project,"


@dataclasses.dataclass
class Case:
    id: str
    mutation: str
    apply: Callable
    paths: List[str]
    args: List[str]
    expected_exit: int
    required: List[str]
    boundary_stop: bool = True
    # Commands of the alias that must succeed before the boundary stops it.
    successes_before_stop: int = 4
    before_run: Optional[List[str]] = None
    extra: Optional[Callable] = None


def no_assembly_jar(copy: pathlib.Path, log: str) -> List[str]:
    jars = [str(p) for p in copy.rglob("*.jar") if "assembly" in p.name]
    return [f"assembly jar produced: {jars}"] if jars else []


def compiled_strays_absent(copy: pathlib.Path, log: str, started: float) -> List[str]:
    problems = []
    if "Stray" in log:
        problems.append("the log names Stray")
    allowed = {copy / p for p in STRAY_PATHS}
    extra = [str(p) for p in copy.rglob("*Stray*") if p not in allowed]
    if extra:
        problems.append(f"Stray output: {extra}")
    classes = "scholarchain/compat"
    for tree, names in (
        (
            "modules/core/target/scala-3.3.9/test-classes",
            ["CompatFixture.class", "VariantMarker.class", "VariantMarker.tasty"],
        ),
        (
            ".variants/core212/target/scala-2.12/test-classes",
            ["CompatFixture.class", "VariantMarker.class"],
        ),
    ):
        for name in names:
            path = copy / tree / classes / name
            if not path.is_file():
                problems.append(f"missing {path}")
            elif path.stat().st_mtime < started:
                problems.append(f"not compiled by this run: {path}")
    return problems


def cases() -> List[Case]:
    core212_classes = (
        HADOOP_EDGE
        + "\n  .settings(\n    Compile / unmanagedClasspath +=\n"
        + '      (ThisBuild / baseDirectory).value / ".variants/core212/target/scala-2.12/classes",'
        + "\n    scala3Project,"
    )
    n1 = dependency("sparkAnalytics", "foo_3.3.9")
    n1_error = (
        "sparkAnalytics / Compile: artifact org.synth:foo_3.3.9:1.0: "
        "full-cross suffix _3.3.9 on a _2.12 project"
    )
    return [
        Case(
            "B1",
            "build.sbt: hadoop .dependsOn(core) became .dependsOn(core212)",
            edit_build(HADOOP_EDGE, HADOOP_EDGE.replace("(core)", "(core212)")),
            ["build.sbt"],
            ["check"],
            1,
            [
                "hadoop: dependency on core212 (compile) is not ratified",
                "hadoop: ratified dependency on core (compile) is missing",
            ],
        ),
        Case(
            "B2",
            "build.sbt: sparkAnalytics dependsOn core212 became core, same mapping",
            edit_build(SPARK_EDGE, SPARK_EDGE.replace("core212", "core")),
            ["build.sbt"],
            ["check"],
            1,
            [
                "sparkAnalytics: dependency on core (compile->compile;test->test) is not ratified",
                "sparkAnalytics: ratified dependency on core212 "
                "(compile->compile;test->test) is missing",
            ],
        ),
        Case(
            "B3",
            f"{CASE_SBT}: org.synth:foo_2.12:1.0 on storage",
            dependency("storage", "foo_2.12"),
            [CASE_SBT],
            ["check"],
            1,
            [
                "storage / Compile: artifact org.synth:foo_2.12:1.0: "
                "cross-version suffix _2.12 on a _3 project"
            ],
        ),
        Case(
            "B4",
            f"{CASE_SBT}: org.synth:foo_3:1.0 on sparkAnalytics",
            dependency("sparkAnalytics", "foo_3"),
            [CASE_SBT],
            ["check"],
            1,
            [
                "sparkAnalytics / Compile: artifact org.synth:foo_3:1.0: "
                "cross-version suffix _3 on a _2.12 project"
            ],
        ),
        Case(
            "B5",
            "build.sbt: hadoop Compile / unmanagedClasspath += core212 classes, graph unchanged",
            edit_build(HADOOP_SETTINGS, core212_classes),
            ["build.sbt"],
            ["check"],
            1,
            ["hadoop / Compile: unexpected output of core212"],
        ),
        Case(
            "B6",
            "build.sbt: hadoop-client-runtime lost % Provided, so it is Compile scope",
            edit_build(RUNTIME_DEP, RUNTIME_DEP.replace(" % Provided", "")),
            ["build.sbt"],
            ["check"],
            1,
            [
                "hadoop / Runtime: artifact org.apache.hadoop:hadoop-client-runtime:3.4.2: "
                "Provided artifact on the Runtime classpath"
            ],
        ),
        Case(
            "N1",
            f"{CASE_SBT}: full cross org.synth:foo_3.3.9:1.0 on sparkAnalytics",
            n1,
            [CASE_SBT],
            ["check"],
            1,
            [n1_error],
        ),
        Case(
            "N2",
            f"{CASE_SBT}: org.synth:plain-wrapper:1.0 on sparkAnalytics, transitive foo_3.3.9",
            dependency("sparkAnalytics", "plain-wrapper"),
            [CASE_SBT],
            ["check"],
            1,
            [n1_error],
        ),
        Case(
            "N3",
            f"{CASE_SBT}: full-cross mismatch org.synth:foo_2.12.17:1.0 on sparkAnalytics",
            dependency("sparkAnalytics", "foo_2.12.17"),
            [CASE_SBT],
            ["check"],
            1,
            [
                "sparkAnalytics / Compile: artifact org.synth:foo_2.12.17:1.0: "
                "full-cross suffix _2.12.17 does not match this project's Scala 2.12.18"
            ],
        ),
        Case(
            "N4",
            f"{CASE_SBT}: platform org.synth:foo_sjs1_3:1.0 on hadoop",
            dependency("hadoop", "foo_sjs1_3"),
            [CASE_SBT],
            ["check"],
            1,
            [
                "hadoop / Compile: artifact org.synth:foo_sjs1_3:1.0: "
                "non-JVM platform suffix _sjs1_3 on a JVM project"
            ],
        ),
        Case(
            "N5",
            f"{CASE_SBT}: sbt plugin style org.synth:foo_2.12_1.0:1.0 on hadoop",
            dependency("hadoop", "foo_2.12_1.0"),
            [CASE_SBT],
            ["check"],
            1,
            [
                "hadoop / Compile: artifact org.synth:foo_2.12_1.0:1.0: "
                "sbt plugin suffix _2.12_1.0 on an application classpath"
            ],
        ),
        Case(
            "P1",
            f"{CASE_SBT}: the N1 mutation, run through packageJobs",
            n1,
            [CASE_SBT],
            ["packageJobs"],
            1,
            [n1_error],
            successes_before_stop=2,
            extra=no_assembly_jar,
        ),
        Case(
            "F9-A",
            "stray syntax-error Scala file in both base directories, core outputs cleaned first",
            strays,
            STRAY_PATHS,
            ["Test/compile"],
            0,
            [],
            boundary_stop=False,
            before_run=["core/clean", "core212/clean"],
            extra=compiled_strays_absent,
        ),
        Case(
            "F9-CTRL",
            "the F9-A strays with sourcesInBase := true, proving F9-A can fail",
            strays_with_base_sources,
            STRAY_PATHS + ["build.sbt"],
            ["Test/compile"],
            1,
            ["Stray.scala"],
            boundary_stop=False,
        ),
        Case(
            "C1",
            f"{CASE_SBT}: unrelated names org.synth:foo_3d:1.0, lib_3_core:1.0 on sparkAnalytics",
            dependency("sparkAnalytics", "foo_3d", "lib_3_core"),
            [CASE_SBT],
            ["checkScalaBoundary", "export sparkAnalytics/Compile/dependencyClasspath"],
            0,
            [
                "checkScalaBoundary: 9 projects, 27 classpaths, clean",
                "foo_3d-1.0.jar",
                "lib_3_core-1.0.jar",
            ],
            boundary_stop=False,
        ),
        Case(
            "R1",
            "fixture count, golden, and contract copy moved together from 2147483647 to 2147483646",
            lockstep_count,
            [
                "modules/core/src/test/scala/scholarchain/compat/CompatFixture.scala",
                "modules/core/src/test/resources/compat/compat-fixture.golden.json",
                "tests/contracts/src/test/resources/contracts/compat-wire-contract.json",
            ],
            ["contractTests/test"],
            1,
            [
                "- this fixture writes its Int at Int.MaxValue as a bare JSON number *** FAILED ***",
                "Tests: succeeded 16, failed 1,",
            ],
            boundary_stop=False,
        ),
    ]


def boundary_checks(case: Case, log: str) -> List[str]:
    problems = []
    failure = log.find("Scala boundary check failed")
    if failure < 0:
        return ["the boundary failure message is absent"]
    success_lines = [m.start() for m in re.finditer(r"^\[success\]", log, re.M)]
    if len(success_lines) != case.successes_before_stop:
        problems.append(f"{len(success_lines)} commands succeeded")
    if any(position > failure for position in success_lines):
        problems.append("a command succeeded after the boundary failure")
    failed_tasks = set(re.findall(r"^\[error\] \(([^)]+)\)", log, re.M))
    if failed_tasks != {"checkScalaBoundary"}:
        problems.append(f"failed tasks: {sorted(failed_tasks)}")
    return problems


def run_case(copy: pathlib.Path, manifest: Dict[str, str], case: Case) -> Dict[str, str]:
    command = "sbt " + " ".join(case.args)
    row = {name: "" for name in COLUMNS}
    row.update(case=case.id, mutation=case.mutation, command=command)

    start = differing(copy_listing(copy), manifest)
    if start:
        row.update(verdict=f"NOT-RUN copy differs before the case: {start}")
        return row

    undo = case.apply(copy)
    changed = differing(copy_listing(copy), manifest)
    only_paths = changed == sorted(case.paths)
    fmt_ok = formatted(copy, case.paths) if case.id not in ("F9-A", "F9-CTRL") else True

    before = observe(copy)
    if case.before_run:
        sbt(copy, f"c-{case.id}-before", case.before_run)
    started = time.time() - 2
    rc, log = sbt(copy, f"c-{case.id}", case.args)
    after = observe(copy)

    problems = [f"missing text: {text}" for text in case.required if text not in log]
    if case.boundary_stop:
        problems += boundary_checks(case, log)
    if case.extra is not None:
        arguments = (copy, log, started) if case.id == "F9-A" else (copy, log)
        problems += case.extra(*arguments)
    mark_absent = "markTestRun" not in log
    if case.boundary_stop and case.args == ["check"]:
        fmt_ok = fmt_ok and "isn't formatted properly" not in log

    restore(copy, undo)
    restored = not differing(copy_listing(copy), manifest)

    passed = (
        rc == case.expected_exit
        and not problems
        and before == after
        and restored
        and only_paths
        and fmt_ok
        and mark_absent
    )
    row.update(
        exit=str(rc),
        marker_before=before,
        marker_after=after,
        intended_error_observed="yes" if not problems else "NO: " + "; ".join(problems),
        restored="restored" if restored else "NOT-RESTORED",
        only_mutated_paths="yes" if only_paths else f"NO: {changed}",
        formatting_ok="yes" if fmt_ok else "NO",
        markTestRun_absent="yes" if mark_absent else "NO",
        verdict="PASS" if passed else "FAIL",
    )
    return row


def command_manifest() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    MANIFEST.write_text(render_manifest(active_manifest()))
    digest = sha256(MANIFEST)
    (OUT / "implementation-manifest.sha256.sha256").write_text(f"{digest}  {MANIFEST.name}\n")
    print(f"manifest: {len(load_manifest())} files, sha256 {digest}")


def command_prepare(name: str) -> int:
    copy = checked_copy(name)
    if copy.exists():
        sys.exit(f"pick a fresh copy name: {copy}")
    manifest = load_manifest()
    if active_manifest() != manifest:
        sys.exit("the active checkout no longer matches the saved manifest")
    for path in manifest:
        target = copy / path
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / path, target)
    (copy / ".claude").mkdir()
    if any((copy / ".claude").iterdir()):
        sys.exit("the copy's .claude directory is not bare")

    subprocess.run(
        [sys.executable, "-I", str(pathlib.Path(__file__).with_name("synth_repo.py")), str(SYNTH)],
        check=True,
    )
    diff = differing(copy_listing(copy), manifest)
    print(f"copy against manifest before baseline: {len(manifest)} files, differences {diff}")
    before = observe(copy)
    rc, log = sbt(copy, "c-baseline", ["check"])
    after = observe(copy)
    diff_after = differing(copy_listing(copy), manifest)
    print(f"baseline exit={rc}\nmarker before: {before}\nmarker after: {after}")
    print(f"copy against manifest after baseline: differences {diff_after}")
    for line in re.findall(r"^\[info\] markTestRun: .*$", log, re.M):
        print(line)
    ok = rc == 0 and before == "absent" and after.startswith("present") and not diff and not diff_after
    print("baseline " + ("PASS" if ok else "FAIL"))
    return 0 if ok else 1


def command_cases(name: str, wanted: List[str]) -> int:
    copy = checked_copy(name)
    manifest = load_manifest()
    chosen = [case for case in cases() if not wanted or case.id in wanted]
    new_file = not RESULTS.exists()
    with RESULTS.open("a") as out:
        if new_file:
            out.write("\t".join(COLUMNS) + "\n")
        failed = 0
        for case in chosen:
            row = run_case(copy, manifest, case)
            out.write("\t".join(row[name_] for name_ in COLUMNS) + "\n")
            out.flush()
            print(f"{case.id}: {row['verdict']} exit={row['exit']}", flush=True)
            failed += row["verdict"] != "PASS"
    print(f"cases: {len(chosen)} run, {len(chosen) - failed} passed, {failed} failed")
    return 1 if failed else 0


def command_verify() -> int:
    diff = differing(active_manifest(), load_manifest())
    print(f"active checkout against manifest: differences {diff}")
    return 1 if diff else 0


def main() -> int:
    arguments = sys.argv[1:]
    if not arguments:
        sys.exit(__doc__)
    LOGS.mkdir(parents=True, exist_ok=True)
    stage = arguments[0]
    if stage == "manifest":
        command_manifest()
        return 0
    if stage == "prepare":
        return command_prepare(arguments[1])
    if stage == "cases":
        return command_cases(arguments[1], arguments[2:])
    if stage == "verify":
        return command_verify()
    sys.exit(__doc__)


if __name__ == "__main__":
    sys.exit(main())
