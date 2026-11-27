"""The Hadoop chain script gives SCHOLARCHAIN_HADOOP_FRAMEWORK only to a stage that runs on YARN.

Run 20 (2026-11-27) failed at stage `cand` with CONFIG_REFUSED because every stage, local ones too, received the variable and the
configuration loader refuses SCHOLARCHAIN_ variables it does not document. Offline: no network, no AWS.
"""
import os
import pathlib
import subprocess
import unittest

SCRIPT = pathlib.Path(__file__).resolve().parents[1] / "emr-hadoop-chain.sh"


class ChainFrameworkEnv(unittest.TestCase):
    def test_no_stage_gets_the_variable_unconditionally(self):
        text = SCRIPT.read_text(encoding="utf-8")
        self.assertNotIn('SCHOLARCHAIN_HADOOP_FRAMEWORK="$fw"', text)
        self.assertIn("fwenv=(SCHOLARCHAIN_HADOOP_FRAMEWORK=yarn)", text)

    def test_the_selection_logic_sets_it_only_for_a_listed_stage(self):
        text = SCRIPT.read_text(encoding="utf-8")
        line = next(l.strip() for l in text.splitlines() if l.strip().startswith("local fwenv=()"))
        probe = (
            "set -u; YARN_STAGES=j02,dec\n"
            "for n in j01 j02 cand dec; do\n"
            "  " + line + "\n"
            '  echo "$n:[$(env ${fwenv[@]+"${fwenv[@]}"} printenv SCHOLARCHAIN_HADOOP_FRAMEWORK || echo unset)]"\n'
            "done\n"
        )
        out = subprocess.run(["bash", "-c", probe], capture_output=True, text=True, check=True,
                             env={"PATH": os.environ["PATH"]}).stdout.split()
        self.assertEqual(out, ["j01:[unset]", "j02:[yarn]", "cand:[unset]", "dec:[yarn]"])


if __name__ == "__main__":
    unittest.main()
