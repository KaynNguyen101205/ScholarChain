"""Artifact bookkeeping and cache absence, tested on tiny synthetic files in temporary directories.

The default suite must pass in a clone that has no downloaded dump, so nothing here reads `datasets/cache/` of
the repository. Every file is a few made-up bytes in a temporary directory, with made-up digests. The same
comparison code (`datasets/scripts/audit_cache.py`) that the explicit integration check runs against the real
cache is exercised here: matching files, a size mismatch, a digest mismatch, a missing file, an extra file, an
oversized file that is only stat-ed, and an absent cache directory. The real cache is audited only when a person
runs that script on purpose.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import contextlib
import hashlib
import io
import re
import shutil
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import real_manifest, vm

import audit_cache

from test_closure_regressions import ARCHIVED_RESULT, CACHE_DIR

yaml = vm.yaml
DESTINATION = CACHE_DIR
LIMIT = 40  # the synthetic stand-in for audit_cache.HASH_LIMIT_BYTES: a larger file is only stat-ed
NAMES = {
    "dblp-gzip": ("dblp-2026-10-03.xml.gz", b"made-up-bytes-standing-in-for-a-large-file"),  # 42 bytes, over LIMIT
    "dblp-gzip-md5-sidecar": ("dblp-2026-10-03.xml.gz.md5", b"fake md5 text"),
    "dblp-dtd-2023-06-28": ("dblp-2023-06-28.dtd", b"<!-- fake dtd -->"),
    "dblp-dtd-md5-sidecar": ("dblp-2023-06-28.dtd.md5", b"fake"),
}
RESULT_BYTES = b'{"fixture": "not a real run record"}'


def sha(content):
    return hashlib.sha256(content).hexdigest()


class Fixture:
    """A temporary repository root: a manifest copy whose artifacts describe tiny made-up files, and the files."""

    def __init__(self, test, write_cache=True, write_manifest=True, write_archived=True):
        self.root = Path(tempfile.mkdtemp(prefix="cache-bookkeeping-"))
        test.addCleanup(shutil.rmtree, self.root, ignore_errors=True)
        self.cache = self.root / DESTINATION
        doc = real_manifest()
        self.records = doc["datasets"]["dblp"]["locally_acquired_artifacts"]
        by_id = {item["artifact_id"]: item for item in self.records}
        for artifact_id, (name, content) in NAMES.items():
            item = by_id[artifact_id]
            item["local_path"] = DESTINATION + name
            item["byte_size"] = len(content)
            item["file_sha256"] = sha(content)
            item["retrieval_evidence"] = ARCHIVED_RESULT
            item["retrieval_evidence_sha256"] = sha(RESULT_BYTES)
        self.doc = doc
        if write_manifest:
            target = self.root / "datasets" / "dataset-manifest.yaml"
            target.parent.mkdir(parents=True)
            target.write_text(yaml.safe_dump(doc), encoding="utf-8")
        if write_archived:
            archived = self.root / ARCHIVED_RESULT
            archived.parent.mkdir(parents=True)
            archived.write_bytes(RESULT_BYTES)
        if write_cache:
            self.cache.mkdir(parents=True)
            for name, content in NAMES.values():
                (self.cache / name).write_bytes(content)
            (self.cache / Path(ARCHIVED_RESULT).name).write_bytes(RESULT_BYTES)

    @property
    def extras(self):
        return {Path(ARCHIVED_RESULT).name: sha(RESULT_BYTES)}

    def audit(self):
        return audit_cache.audit_directory(self.cache, self.records, self.extras, LIMIT)

    def run(self, **kwargs):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = audit_cache.main([], repo_root=self.root, hash_limit=LIMIT, **kwargs)
        return code, out.getvalue(), err.getvalue()

    def listing(self):
        return sorted(p.relative_to(self.root).as_posix() for p in self.root.rglob("*"))


class DirectoryBookkeeping(unittest.TestCase):
    def test_recorded_files_that_match_leave_no_problem(self):
        problems, notes = Fixture(self).audit()
        self.assertEqual([], problems)
        self.assertEqual(5, len(notes))  # four recorded files and the run record copy

    def test_a_size_mismatch_is_reported(self):
        fixture = Fixture(self)
        (fixture.cache / NAMES["dblp-dtd-2023-06-28"][0]).write_bytes(b"<!-- fake dtd --> and more")
        problems, _ = fixture.audit()
        self.assertEqual(1, len(problems), problems)
        self.assertRegex(problems[0], r"dblp-dtd-2023-06-28 .*size on disk 26 differs from recorded 17")

    def test_a_recorded_size_that_differs_from_the_file_is_reported_either_way_around(self):
        fixture = Fixture(self)
        next(item for item in fixture.records if item["artifact_id"] == "dblp-gzip")["byte_size"] += 1
        problems, _ = fixture.audit()
        self.assertEqual(1, len(problems), problems)
        self.assertIn("size on disk 42 differs from recorded 43", problems[0])

    def test_a_digest_mismatch_with_the_same_size_is_reported(self):
        fixture = Fixture(self)
        content = NAMES["dblp-dtd-md5-sidecar"][1]
        (fixture.cache / NAMES["dblp-dtd-md5-sidecar"][0]).write_bytes(content[::-1])
        problems, _ = fixture.audit()
        self.assertEqual(1, len(problems), problems)
        self.assertIn(f"sha256 {sha(content[::-1])} differs from recorded {sha(content)}", problems[0])

    def test_a_missing_file_is_reported(self):
        fixture = Fixture(self)
        (fixture.cache / NAMES["dblp-gzip-md5-sidecar"][0]).unlink()
        problems, _ = fixture.audit()
        self.assertEqual(["dblp-gzip-md5-sidecar (dblp-2026-10-03.xml.gz.md5): file missing"], problems)

    def test_an_extra_file_is_reported(self):
        fixture = Fixture(self)
        (fixture.cache / "dblp-2026-10-03.xml").write_bytes(b"x")
        problems, _ = fixture.audit()
        self.assertEqual(["extra file not recorded: dblp-2026-10-03.xml"], problems)

    def test_the_run_record_copy_is_allowed_and_must_have_the_recorded_digest(self):
        fixture = Fixture(self)
        copy = fixture.cache / Path(ARCHIVED_RESULT).name
        copy.write_bytes(RESULT_BYTES.replace(b"not", b"NOT"))
        problems, _ = fixture.audit()
        self.assertEqual(1, len(problems), problems)
        self.assertIn("run record copy", problems[0])
        copy.unlink()
        self.assertEqual([f"run record copy missing: {copy.name}"], fixture.audit()[0])

    def test_every_difference_is_reported_together(self):
        fixture = Fixture(self)
        (fixture.cache / NAMES["dblp-gzip-md5-sidecar"][0]).unlink()
        (fixture.cache / NAMES["dblp-dtd-md5-sidecar"][0]).write_bytes(b"over")
        (fixture.cache / "stray").write_bytes(b"")
        problems, _ = fixture.audit()
        self.assertEqual(3, len(problems), problems)

    def test_an_oversized_file_is_only_stat_ed_never_read(self):
        fixture = Fixture(self)
        big = fixture.cache / NAMES["dblp-gzip"][0]
        big.write_bytes(b"X" * 42)  # same size, different bytes: a read would reveal it, a stat cannot
        reads = []
        original = Path.read_bytes

        def spy(path):
            reads.append(path.name)
            return original(path)

        with mock.patch.object(Path, "read_bytes", spy):
            problems, notes = fixture.audit()
        self.assertEqual([], problems)
        self.assertNotIn(big.name, reads)
        self.assertEqual(4, len(reads))  # the three small recorded files and the run record copy
        self.assertTrue(any("digest NOT recomputed" in note and "dblp-gzip " in note for note in notes))

    def test_an_absent_cache_directory_is_a_problem_not_a_pass(self):
        fixture = Fixture(self, write_cache=False)
        problems, notes = fixture.audit()
        self.assertEqual(1, len(problems))
        self.assertIn("absent", problems[0])
        self.assertEqual([], notes)
        self.assertFalse(fixture.cache.exists())  # the audit created nothing

    def test_a_cache_path_that_is_a_file_or_a_link_is_not_a_directory(self):
        fixture = Fixture(self, write_cache=False)
        fixture.cache.parent.mkdir(parents=True)
        fixture.cache.write_bytes(b"not a directory")
        self.assertIn("not a plain directory", fixture.audit()[0][0])
        fixture.cache.unlink()
        elsewhere = fixture.root / "elsewhere"
        elsewhere.mkdir()
        fixture.cache.symlink_to(elsewhere, target_is_directory=True)
        self.assertIn("not a plain directory", fixture.audit()[0][0])

    def test_a_recorded_file_that_is_a_link_or_a_directory_is_refused(self):
        fixture = Fixture(self)
        name = NAMES["dblp-dtd-2023-06-28"][0]
        (fixture.cache / name).unlink()
        (fixture.cache / name).symlink_to(fixture.cache / NAMES["dblp-dtd-md5-sidecar"][0])
        self.assertEqual(["dblp-dtd-2023-06-28 (dblp-2023-06-28.dtd): not a regular file"], fixture.audit()[0])
        (fixture.cache / name).unlink()
        (fixture.cache / name).mkdir()
        self.assertEqual(["dblp-dtd-2023-06-28 (dblp-2023-06-28.dtd): not a regular file"], fixture.audit()[0])

    def test_duplicate_recorded_names_are_reported(self):
        fixture = Fixture(self)
        fixture.records.append(dict(fixture.records[0]))
        self.assertTrue(any("recorded more than once" in item for item in fixture.audit()[0]))


class ExplicitAuditCommand(unittest.TestCase):
    """audit_cache.main on a synthetic repository root, which is what a person runs against the real checkout."""

    def test_a_matching_synthetic_cache_passes(self):
        code, out, err = Fixture(self).run()
        self.assertEqual((audit_cache.EXIT_OK, ""), (code, err))
        self.assertIn("AUDIT PASSED", out)
        self.assertIn("exactly the 4 recorded files", out)

    def test_requested_without_the_cache_it_fails_with_an_actionable_message(self):
        fixture = Fixture(self, write_cache=False)
        before = fixture.listing()
        code, out, err = fixture.run()
        self.assertEqual(audit_cache.EXIT_PREREQUISITE, code)
        self.assertEqual("", out)
        for text in (
            "PREREQUISITE MISSING",  # what is wrong
            DESTINATION,  # where it should be
            "git-ignored",  # why a clone lacks it
            "To proceed",  # how to go on
            "original checkout",
            "CONSUMED",  # and that downloading again is not the way
            "new human-issued work order",
        ):
            self.assertIn(text, err)
        self.assertEqual(before, fixture.listing())  # nothing was created

    def test_a_missing_manifest_or_run_record_is_a_missing_prerequisite(self):
        code, _, err = Fixture(self, write_manifest=False).run()
        self.assertEqual(audit_cache.EXIT_PREREQUISITE, code)
        self.assertIn("PREREQUISITE MISSING", err)
        code, _, err = Fixture(self, write_archived=False).run()
        self.assertEqual(audit_cache.EXIT_PREREQUISITE, code)
        self.assertIn("archived run record", err)

    def test_a_manifest_that_records_no_artifacts_is_a_missing_prerequisite(self):
        fixture = Fixture(self)
        fixture.doc["datasets"]["dblp"]["locally_acquired_artifacts"] = []
        (fixture.root / "datasets" / "dataset-manifest.yaml").write_text(yaml.safe_dump(fixture.doc), encoding="utf-8")
        code, _, err = fixture.run()
        self.assertEqual(audit_cache.EXIT_PREREQUISITE, code)
        self.assertIn("nothing to audit", err)

    def test_differences_fail_with_the_problems_listed(self):
        fixture = Fixture(self)
        (fixture.cache / NAMES["dblp-dtd-2023-06-28"][0]).write_bytes(b"<!-- fake dtd -->".upper())
        (fixture.cache / "stray.bin").write_bytes(b"s")
        code, out, err = fixture.run()
        self.assertEqual(audit_cache.EXIT_DIFFERENCES, code)
        self.assertIn("PROBLEM: dblp-dtd-2023-06-28", err)
        self.assertIn("PROBLEM: extra file not recorded: stray.bin", err)
        self.assertIn("AUDIT FAILED: 2 difference(s)", err)
        self.assertNotIn("AUDIT PASSED", out)

    def test_an_archived_record_with_the_wrong_digest_fails(self):
        fixture = Fixture(self)
        (fixture.root / ARCHIVED_RESULT).write_bytes(b"{}")
        code, _, err = fixture.run()
        self.assertEqual(audit_cache.EXIT_DIFFERENCES, code)
        self.assertIn("archived run record", err)

    def test_artifacts_naming_different_run_records_fail(self):
        fixture = Fixture(self)
        fixture.doc["datasets"]["dblp"]["locally_acquired_artifacts"][0]["retrieval_evidence_sha256"] = "0" * 64
        (fixture.root / "datasets" / "dataset-manifest.yaml").write_text(yaml.safe_dump(fixture.doc), encoding="utf-8")
        code, _, err = fixture.run()
        self.assertEqual(audit_cache.EXIT_DIFFERENCES, code)
        self.assertIn("one archived run record", err)

    def test_the_command_takes_no_argument_that_could_widen_it(self):
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit) as caught:
            audit_cache.main(["--decompress"], repo_root=Path(tempfile.gettempdir()))
        self.assertEqual(2, caught.exception.code)


class AuditStaysMetadataOnly(unittest.TestCase):
    SCRIPT = support.SCRIPTS_DIR / "audit_cache.py"

    def test_the_audit_imports_nothing_that_decompresses_parses_or_runs_programs(self):
        tree = ast.parse(self.SCRIPT.read_text(encoding="utf-8"))
        imported = set()
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                imported |= {alias.name.split(".")[0] for alias in node.names}
            elif isinstance(node, ast.ImportFrom) and node.module:
                imported.add(node.module.split(".")[0])
        banned = {"gzip", "zlib", "bz2", "lzma", "tarfile", "zipfile", "shutil", "subprocess", "socket", "ssl", "urllib", "http", "xml", "lxml", "importlib"}
        self.assertEqual(set(), imported & banned)

    def test_the_audit_never_writes_opens_or_runs_gzip_t(self):
        source = self.SCRIPT.read_text(encoding="utf-8")
        tree = ast.parse(source)
        attributes = {node.attr for node in ast.walk(tree) if isinstance(node, ast.Attribute)}
        names = {node.id for node in ast.walk(tree) if isinstance(node, ast.Name)}
        self.assertEqual(set(), attributes & {"write_text", "write_bytes", "mkdir", "unlink", "open", "rename", "replace", "system", "popen"})
        self.assertNotIn("open", names)
        self.assertNotIn("os.system", source.replace("`os.system`", ""))
        self.assertNotIn("gzip.open", source)

    def test_the_default_hash_limit_keeps_the_dump_stat_only_and_reads_the_small_files(self):
        self.assertLess(13134, audit_cache.HASH_LIMIT_BYTES)  # the recorded DTD is hashed
        self.assertGreater(1107081001, audit_cache.HASH_LIMIT_BYTES)  # the recorded gzip is not


class DefaultSuiteDoesNotReadTheRealCache(unittest.TestCase):
    """A static guard: no default test module may join the repository root with the repository's own datasets/cache."""

    ROOT_NAME = r"(?<![A-Za-z_])(?:REPO_)?ROOT"
    PATTERNS = (
        ROOT_NAME + r"\s*/\s*CACHE_DIR",
        ROOT_NAME + r"\s*/\s*[\"']datasets/cache",
        ROOT_NAME + r"\s*/\s*[\"']datasets[\"']\s*/\s*[\"']cache",
    )

    def test_no_test_module_joins_the_repository_root_with_the_cache_directory(self):
        # Fixtures join a TEMPORARY root (env.tmp, self.root, fixture.root), which these patterns do not match.
        for path in sorted(support.TESTS_DIR.glob("*.py")):
            source = path.read_text(encoding="utf-8")
            for pattern in self.PATTERNS:
                with self.subTest(path=path.name, pattern=pattern):
                    if path.name == Path(__file__).name:
                        continue  # this file spells the patterns as strings
                    self.assertEqual([], [m.group(0) for m in re.finditer(pattern, source)])

    def test_the_guard_matches_the_forms_it_exists_to_catch(self):
        for text in ('ROOT / CACHE_DIR / name', 'ROOT / "datasets/cache/dblp"', 'REPO_ROOT / "datasets" / "cache"'):
            with self.subTest(text=text):
                self.assertTrue(any(re.search(pattern, text) for pattern in self.PATTERNS))
        for text in ("env.tmp / CACHE_DIR", 'self.root / "datasets" / "cache"', "fixture.root / DESTINATION"):
            with self.subTest(text=text):
                self.assertFalse(any(re.search(pattern, text) for pattern in self.PATTERNS))


if __name__ == "__main__":
    unittest.main()
