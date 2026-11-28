"""Unit tests for scale/build_scale_bundle.py. They run no compiler and read no dataset.

  python3 -I -m unittest discover -s scale/tests
"""
import hashlib
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import build_scale_bundle as b  # noqa: E402


def make_jar(path, members):
    with ZipFile(path, "x", ZIP_DEFLATED) as z:
        for name, data, date in members:
            info = ZipInfo(name, date)
            info.external_attr = 0o100644 << 16
            z.writestr(info, data, compress_type=ZIP_DEFLATED)


class Tests(unittest.TestCase):
    def test_maven_path_maps_into_any_cache(self):
        p = b.maven_path("/x/y/maven2/org/scala-lang/a/1/a-1.jar", "/cache/m2")
        self.assertEqual(str(p), "/cache/m2/org/scala-lang/a/1/a-1.jar")

    def test_maven_path_refuses_other_roots_and_traversal(self):
        with self.assertRaises(b.BuildError):
            b.maven_path("/x/y/other/a.jar", "/c")
        with self.assertRaises(b.BuildError):
            b.maven_path("/x/maven2/../etc/passwd", "/c")

    def test_verified_checks_the_digest(self):
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "f"
            f.write_bytes(b"abc")
            good = hashlib.sha256(b"abc").hexdigest()
            self.assertEqual(b.verified(f, good), f)
            with self.assertRaises(b.BuildError):
                b.verified(f, "0" * 64)
            with self.assertRaises(b.BuildError):
                b.verified(Path(d) / "missing", good)

    def test_safe_member_refuses_traversal(self):
        for bad in ("/a", "a/../b", "a//b", "./a"):
            with self.assertRaises(b.BuildError):
                b.safe_member(bad)
        self.assertEqual(str(b.safe_member("a/b.scala")), "a/b.scala")

    def test_compare_identical_zip_structure(self):
        with tempfile.TemporaryDirectory() as d:
            x, y = Path(d) / "x.jar", Path(d) / "y.jar"
            make_jar(x, [("a", b"1", b.FIXED_DATE), ("b", b"2", b.FIXED_DATE)])
            make_jar(y, [("a", b"1", b.FIXED_DATE), ("b", b"2", b.FIXED_DATE)])
            self.assertEqual(b.compare_jars(x, y)["verdict"], "IDENTICAL_ZIP_STRUCTURE")

    def test_compare_metadata_only(self):
        with tempfile.TemporaryDirectory() as d:
            x, y = Path(d) / "x.jar", Path(d) / "y.jar"
            make_jar(x, [("a", b"1", b.FIXED_DATE)])
            make_jar(y, [("a", b"1", (2026, 11, 22, 10, 0, 0))])
            r = b.compare_jars(x, y)
            self.assertEqual(r["verdict"], "ZIP_METADATA_OR_ORDER_ONLY")
            self.assertIn("date_time", r["metadataDifferences"])
            self.assertEqual(r["membersWithDifferentBytes"], [])

    def test_compare_bytes_and_members_differ(self):
        with tempfile.TemporaryDirectory() as d:
            x, y, z = Path(d) / "x.jar", Path(d) / "y.jar", Path(d) / "z.jar"
            make_jar(x, [("a", b"1", b.FIXED_DATE)])
            make_jar(y, [("a", b"2", b.FIXED_DATE)])
            make_jar(z, [("a", b"1", b.FIXED_DATE), ("extra", b"", b.FIXED_DATE)])
            self.assertEqual(b.compare_jars(x, y)["verdict"], "MEMBER_BYTES_DIFFER")
            r = b.compare_jars(z, x)
            self.assertEqual(r["verdict"], "MEMBER_SET_DIFFERS")
            self.assertEqual(r["onlyInNew"], ["extra"])

    def test_build_refuses_existing_output_and_relative_output(self):
        with tempfile.TemporaryDirectory() as d:
            self.assertEqual(b.main(["--output", d]), 2)
        self.assertEqual(b.main(["--output", "relative/dir"]), 2)

    def test_packaged_inputs_match_the_pins(self):
        self.assertEqual(b.digest(b.HERE / "provenance/INPUTS.json"), b.LOCK_SHA256)
        self.assertEqual(b.digest(b.HERE / "sources/ScaleRawErMain.capacity-05.scala"), b.CAPACITY_SOURCE_SHA256)


if __name__ == "__main__":
    unittest.main()
