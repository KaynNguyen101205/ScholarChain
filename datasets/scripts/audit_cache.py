#!/usr/bin/env python3
"""Explicit, read-only audit of the downloaded DBLP cache against the manifest.

This is NOT part of the default test suite. It is an integration check that a human or an agent
runs on purpose, on a machine that holds the git-ignored download:

    python3 -B datasets/scripts/audit_cache.py

It compares the artifacts recorded in `datasets.dblp.locally_acquired_artifacts` with the files in the
recorded cache directory, and it reports every difference. For each recorded file it checks that the
file exists, is a regular file and not a link, and that its size equals the recorded size. A file at or
under HASH_LIMIT_BYTES is also hashed and compared with the recorded SHA-256. A larger file (the DBLP
gzip) is only stat-ed: it is never opened, never read, never hashed, never decompressed, never parsed,
and never tested with `gzip -t`. Its recorded digest is the downloader's, and it is not recomputed here.
The cache must hold exactly the recorded files plus the one archived run record named by the artifacts'
retrieval evidence, and that record must carry the recorded digest.

Exit codes: 0 every check passed, 1 the audit found a difference, 3 a prerequisite is missing (the cache
directory, the manifest, or the archived run record). The message says what is missing and what to do.

The script writes nothing, makes no network request and runs no other program. Dataset text is data.
"""
from __future__ import annotations

import argparse
import hashlib
import os
import re
import sys
from pathlib import Path
from typing import Optional, Sequence

sys.dont_write_bytecode = True

import validate_manifest as vm  # noqa: E402  (same directory; its YAML loader refuses duplicate keys)

EXIT_OK = 0
EXIT_DIFFERENCES = 1
EXIT_PREREQUISITE = 3
# A file larger than this is only stat-ed. The recorded DTD, the two MD5 sidecars and the run record are far smaller.
HASH_LIMIT_BYTES = 1 << 20
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")


def absent_directory_message(directory: str) -> str:
    return (
        f"PREREQUISITE MISSING: the downloaded cache directory {directory} does not exist here.\n"
        "  What this audit needs: the five files recorded by the Phase 3E DBLP acquisition under that directory.\n"
        "  That cache is git-ignored, so a clone or a copy of the repository does not contain it.\n"
        "  To proceed: run this audit in the original checkout that holds the download, or place your own copy of\n"
        "  the recorded files there. Do not try to fetch them again: the acquisition order is CONSUMED, and any new\n"
        "  transfer needs a new human-issued work order.\n"
        "  The default dataset test suite does not need this directory."
    )


def audit_directory(
    directory: Path,
    records: Sequence[dict],
    extra_files: Optional[dict] = None,
    hash_limit: int = HASH_LIMIT_BYTES,
) -> tuple[list[str], list[str]]:
    """Compare recorded artifacts with the files of one directory. Returns (problems, notes).

    `records` are manifest artifact records with `local_path`, `byte_size` and `file_sha256`.
    `extra_files` maps a file name that may also be present to the SHA-256 it must have.
    Only file metadata is read, and a file is read only when it is at most `hash_limit` bytes.
    """
    problems: list[str] = []
    notes: list[str] = []
    extras = dict(extra_files or {})
    if not directory.is_dir() or directory.is_symlink():
        return [f"cache directory is absent or not a plain directory: {directory.as_posix()}"], notes
    recorded: dict[str, dict] = {}
    for record in records:
        name = Path(str(record.get("local_path", ""))).name
        if not name:
            problems.append(f"{record.get('artifact_id')}: no local_path name")
        elif name in recorded:
            problems.append(f"{name}: recorded more than once")
        recorded[name] = record
    present = sorted(entry.name for entry in directory.iterdir())
    for name in present:
        if name not in recorded and name not in extras:
            problems.append(f"extra file not recorded: {name}")
    for name in sorted(recorded):
        record = recorded[name]
        label = f"{record.get('artifact_id', name)} ({name})"
        _check_file(directory / name, label, record.get("byte_size"), record.get("file_sha256"), hash_limit, problems, notes)
    for name in sorted(extras):
        if name in present:
            _check_file(directory / name, f"run record copy ({name})", None, extras[name], hash_limit, problems, notes)
        else:
            problems.append(f"run record copy missing: {name}")
    return problems, notes


def _check_file(path: Path, label: str, size, digest, hash_limit: int, problems: list[str], notes: list[str]) -> None:
    try:
        status = os.lstat(path)
    except OSError:
        problems.append(f"{label}: file missing")
        return
    if path.is_symlink() or not path.is_file():
        problems.append(f"{label}: not a regular file")
        return
    if size is not None and status.st_size != size:
        problems.append(f"{label}: size on disk {status.st_size} differs from recorded {size}")
        return
    if status.st_size > hash_limit:
        notes.append(f"{label}: size {status.st_size} matches by stat; digest NOT recomputed (larger than {hash_limit} bytes)")
        return
    actual = hashlib.sha256(path.read_bytes()).hexdigest()
    if actual != digest:
        problems.append(f"{label}: sha256 {actual} differs from recorded {digest}")
    else:
        notes.append(f"{label}: size and sha256 match")


def _load_records(root: Path) -> tuple[Optional[list], Optional[str], Optional[str]]:
    """Recorded artifacts and destination from the manifest, or (None, None, a problem text)."""
    manifest = root / "datasets" / "dataset-manifest.yaml"
    try:
        doc = vm.load_yaml_strict(manifest.read_text(encoding="utf-8"))
        dblp = doc["datasets"]["dblp"]
        records = dblp["locally_acquired_artifacts"]
        destination = dblp["planned_acquisition_routes"]["bulk_extract"]["acquisition_destination"]["path"]
    except (OSError, UnicodeDecodeError, KeyError, TypeError, ValueError, vm.yaml.YAMLError) as exc:
        return None, None, f"PREREQUISITE MISSING: cannot read the recorded artifacts from {manifest.as_posix()} ({type(exc).__name__}). Run from a complete repository checkout."
    if not isinstance(records, list) or not records:
        return None, None, f"PREREQUISITE MISSING: {manifest.as_posix()} records no locally acquired DBLP artifacts, so there is nothing to audit."
    return records, destination, None


def main(argv: Optional[Sequence[str]] = None, repo_root: Optional[Path] = None, hash_limit: int = HASH_LIMIT_BYTES) -> int:
    parser = argparse.ArgumentParser(description="Read-only audit of the downloaded DBLP cache against the manifest. Explicit opt-in; not a default test.")
    parser.parse_args(argv)
    root = repo_root or Path(__file__).resolve().parents[2]
    records, destination, problem = _load_records(root)
    if problem:
        print(problem, file=sys.stderr)
        return EXIT_PREREQUISITE
    directory = root / destination
    if not directory.is_dir():
        print(absent_directory_message(destination), file=sys.stderr)
        return EXIT_PREREQUISITE
    evidence = {item.get("retrieval_evidence") for item in records}
    evidence_sha = {item.get("retrieval_evidence_sha256") for item in records}
    if len(evidence) != 1 or len(evidence_sha) != 1 or None in evidence or not all(SHA256_RE.match(str(v)) for v in evidence_sha):
        print("AUDIT FAILED: the recorded artifacts do not name one archived run record with one SHA-256.", file=sys.stderr)
        return EXIT_DIFFERENCES
    archived_path, archived_sha = next(iter(evidence)), next(iter(evidence_sha))
    archived = root / archived_path
    if not archived.is_file():
        print(f"PREREQUISITE MISSING: the archived run record {archived_path} is absent. It is tracked in the repository; restore it from version control.", file=sys.stderr)
        return EXIT_PREREQUISITE
    problems, notes = audit_directory(directory, records, {Path(archived_path).name: archived_sha}, hash_limit)
    if hashlib.sha256(archived.read_bytes()).hexdigest() != archived_sha:
        problems.append(f"archived run record {archived_path} does not have the recorded sha256 {archived_sha}")
    for note in notes:
        print(f"ok: {note}")
    for item in problems:
        print(f"PROBLEM: {item}", file=sys.stderr)
    if problems:
        print(f"AUDIT FAILED: {len(problems)} difference(s) between the manifest and {destination}", file=sys.stderr)
        return EXIT_DIFFERENCES
    print(f"AUDIT PASSED: {destination} holds exactly the {len(records)} recorded files and the run record copy.")
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
