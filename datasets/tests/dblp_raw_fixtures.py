"""Synthetic fixtures for the Phase 4F DBLP raw-evidence tools. Everything is built in temporary directories.

Nothing here reads datasets/cache: guard_real_cache() makes any open of a path under the repository's own
datasets/cache fail the test. The DTD, the dump and every record are invented; the keys look like DBLP keys only so
that the validator's real-sample rules can be exercised, and they never leave a temporary directory.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import builtins
import copy
import gzip
import hashlib
import io
import os
from pathlib import Path
from unittest import mock

import dataset_test_support as support

import derive_dblp_declarations as dd
import scan_dblp_raw_shapes as rs

REAL_CACHE = support.REPO_ROOT.joinpath("datasets", "cache").resolve()  # used only to FAIL on access

SYNTH_DTD = (
    b"<!-- synthetic test DTD -->\n"
    b'<!ENTITY % field "author|editor|title|journal|ee">\n'
    b"<!ELEMENT dblp ANY>\n"
    b'<!ATTLIST article key CDATA #REQUIRED mdate CDATA #IMPLIED>\n'
    b'<!ENTITY eacute "&#233;">\n'
    b'<!ENTITY ouml "&#246;">\n'
    b'<!ENTITY uuml "&#252;">\n'
    b'<!ENTITY szlig "&#223;">\n'
)
SYNTH_DTD_SHA = hashlib.sha256(SYNTH_DTD).hexdigest()
HEADER = '<?xml version="1.0" encoding="ISO-8859-1"?>\n<!DOCTYPE dblp SYSTEM "dblp.dtd">\n<dblp>\n'
FOOTER = "</dblp>\n"


def guard_real_cache():
    """Patch open, io.open and os.open so that any access under the real datasets/cache raises."""
    patches = []

    def guard(real):
        def guarded(file, *args, **kwargs):
            if isinstance(file, (str, bytes, os.PathLike)):
                text = os.fsdecode(file)
                if text and Path(text).resolve().is_relative_to(REAL_CACHE):
                    raise AssertionError(f"the default suite must not touch the real cache: {text}")
            return real(file, *args, **kwargs)

        return guarded

    for target, real in (("builtins.open", builtins.open), ("io.open", io.open), ("os.open", os.open)):
        patcher = mock.patch(target, guard(real))
        patcher.start()
        patches.append(patcher)
    return patches


def decl_policy() -> dict:
    policy = copy.deepcopy(dd.POLICY)
    policy["dtd"]["sha256_recorded_in_manifest"] = None
    policy["dtd"]["byte_size_recorded_in_manifest"] = None
    return policy


def declarations_bytes(dtd: bytes = SYNTH_DTD) -> bytes:
    data, _ = dd.derive(decl_policy(), dtd)
    return data


def pass_policy(**sections) -> dict:
    """The shipped pass policy with the manifest-specific checks relaxed and any section values overridden."""
    policy = copy.deepcopy(rs.POLICY)
    policy["source"]["sha256_recorded_in_manifest"] = None
    policy["source"]["byte_size_recorded_in_manifest"] = None
    policy["declarations"]["dtd_sha256"] = SYNTH_DTD_SHA
    for section, values in sections.items():
        policy[section].update(values)
    return policy


def rec(tag, key, *, authors=(), editors=(), title="A Title", journal=None, ee=(), extra="", attrs=""):
    parts = [f'<{tag} key="{key}" mdate="2024-01-01"{attrs}>']
    parts += [a if a.startswith("<author") else f"<author>{a}</author>" for a in authors]
    parts += [f"<editor>{e}</editor>" for e in editors]
    if title is not None:
        parts.append(title if title.startswith("<title") else f"<title>{title}</title>")
    if journal is not None:
        parts.append(f"<journal>{journal}</journal>")
    parts += [e if e.startswith("<ee") else f"<ee>{e}</ee>" for e in ee]
    parts.append(extra)
    parts.append(f"</{tag}>")
    return "".join(parts)


def document(records, header=HEADER) -> bytes:
    return (header + "\n".join(records) + "\n" + FOOTER).encode("latin-1")


class FakeClock:
    def __init__(self, step=0.0):
        self.now = 1000.0
        self.step = step

    def __call__(self):
        self.now += self.step
        return self.now


class Workspace:
    """A temporary repository-shaped root with a synthetic DTD, declarations file and dump."""

    def __init__(self, root: Path):
        self.root = root
        self.dtd = root / "synthetic.dtd"
        self.dtd.write_bytes(SYNTH_DTD)
        self.declarations = root / dd.DEFAULT_OUTPUT
        self.declarations.parent.mkdir(parents=True, exist_ok=True)
        self.declarations.write_bytes(declarations_bytes())
        self.pass_dir = root / rs.DEFAULT_OUTPUT_DIR
        self.subset_dir = root / rs.SUBSET_DIR

    def dump(self, data: bytes, name="dump.xml.gz") -> Path:
        path = self.root / name
        path.write_bytes(gzip.compress(data, mtime=0))
        return path

    def run_pass(self, data: bytes, policy=None, *, output_dir=None, clock=None, gz_path=None):
        out, err = io.StringIO(), io.StringIO()
        code = rs.run_pass(
            policy or pass_policy(),
            repo_root=self.root,
            gz_path=gz_path or self.dump(data),
            declarations_path=self.declarations,
            output_dir=output_dir or self.pass_dir,
            clock=clock or FakeClock(),
            limiter=lambda limit: None,
            check_policy_file=False,
            out=out,
            err=err,
        )
        return code, out.getvalue(), err.getvalue()


def mixed_records(count=12):
    """A deterministic mix of every sampled type with authored, editor-only and neither records."""
    records = []
    for i in range(count):
        records.append(rec("article", f"journals/x/A{i}", authors=(f"Ann Author{i}", f"Bob M&ouml;ller{i}"), journal="J. Synth."))
        records.append(rec("inproceedings", f"conf/x/P{i}", authors=(f"Cy Writer{i}",), extra="<booktitle>Conf</booktitle>"))
        records.append(rec("proceedings", f"conf/x/{i}", editors=(f"Ed Itor{i}",), extra="<booktitle>Conf</booktitle>"))
        records.append(rec("book", f"books/x/B{i}", authors=(f"Dee Book{i}",)))
        records.append(rec("incollection", f"series/x/C{i}", authors=(f"Eve Chapter{i}",), extra="<crossref>books/x/B0</crossref>"))
        records.append(rec("phdthesis", f"phd/x/T{i}", authors=(f"Fay Doctor{i}",), extra="<school>U</school>"))
        records.append(rec("mastersthesis", f"ms/x/M{i}", authors=(f"Gus Master{i}",)))
        records.append(rec("www", f"homepages/x/{i}", authors=(f"Hal Person{i}",), title="Home Page", extra="<url>https://example.invalid/</url>"))
        records.append(rec("data", f"data/x/D{i}", authors=(f"Ivy Data{i}",) if i % 2 else (), ee=("https://doi.org/10.0000/x",), extra="<publisher>P</publisher><note>n</note>"))
    return records
