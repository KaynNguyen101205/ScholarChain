"""Unit tests for scale/make_c10k_bundle.py (no dataset, no AWS).   python3 -I -m unittest discover -s scale/tests"""
import hashlib
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import make_c10k_bundle as m  # noqa: E402


class Tests(unittest.TestCase):
    def test_maven_path_maps_and_refuses(self):
        self.assertEqual(str(m.maven_path("/o/maven2/a/b/1/b-1.jar", "/c")), "/c/a/b/1/b-1.jar")
        with self.assertRaises(m.BundleError):
            m.maven_path("/o/other/a.jar", "/c")
        with self.assertRaises(m.BundleError):
            m.maven_path("/o/maven2/../x.jar", "/c")

    def test_digest(self):
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "f"
            f.write_bytes(b"abc")
            self.assertEqual(m.digest(f), hashlib.sha256(b"abc").hexdigest())

    def test_tree_files_skips_scratch_and_refuses_links(self):
        with tempfile.TemporaryDirectory() as d:
            r = Path(d)
            (r / "a").write_text("1")
            (r / "hadoop-tmp").mkdir()
            (r / "hadoop-tmp" / "x").write_text("2")
            self.assertEqual([n for _, n in m.tree_files(r)], ["a"])
            (r / "l").symlink_to(r / "a")
            with self.assertRaises(m.BundleError):
                m.tree_files(r)

    def test_refuses_existing_or_relative_output(self):
        with tempfile.TemporaryDirectory() as d:
            self.assertEqual(m.main(["--output", d, "--scale-jar", "x", "--j01-run", "x", "--j02-run", "x", "--config-dir", "x"]), 2)
        self.assertEqual(m.main(["--output", "rel", "--scale-jar", "x", "--j01-run", "x", "--j02-run", "x", "--config-dir", "x"]), 2)

    def test_layout_check_is_what_refuses_a_plain_directory(self):
        with tempfile.TemporaryDirectory() as d:
            plain = Path(d) / "notarun"
            plain.mkdir()
            with self.assertRaises(m.BundleError):
                m.check_layout(plain)
            ok = Path(d) / "snapshot=s" / "run=r"
            ok.mkdir(parents=True)
            m.check_layout(ok)  # no exception

    def test_main_refuses_before_reading_jars_when_layout_is_wrong(self):
        with tempfile.TemporaryDirectory() as d:
            out = Path(d) / "new"
            jar = Path(d) / "x.jar"
            jar.write_bytes(b"x")
            bad = Path(d) / "notarun"
            bad.mkdir()
            err = []
            rc = m.main(["--output", str(out), "--scale-jar", str(jar), "--j01-run", str(bad), "--j02-run", str(bad),
                         "--config-dir", str(bad), "--maven-cache", str(bad)])
            self.assertEqual(rc, 3)
            self.assertFalse(out.exists())

    def test_expected_config_hashes_are_pinned(self):
        self.assertEqual(set(m.EXPECT), {"candidate-local-profile-v1.conf", "decision-local-profile-v1.conf", "researcher-resolution-v2.md"})


if __name__ == "__main__":
    unittest.main()
