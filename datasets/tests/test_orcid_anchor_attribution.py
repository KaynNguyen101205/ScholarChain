"""Work order 4K-ATTR-DSE-9 task 1: the attribution of the ORCID anchor projection sample is the human's wording.

Authority: human order docs/agent-runs/phase-04/phase-4k/17-order-j02-and-d1.txt. The wording replaces the 4I policy wording
("used under the ORCID Terms of Use") for the real sample orcid-anchor-projection-2026-11-06-b1-record-01 only; the 4I pilot keeps
its own wording, which its finalizer and tests pin.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import unittest

import dataset_test_support as support

SAMPLE_ID = "orcid-anchor-projection-2026-11-06-b1-record-01"
HUMAN_ATTRIBUTION = (
    "Source: ORCID public works summary. The project retained this minimized projection under the owner’s recorded DEC-3 and "
    "K-3c(a) decisions. See the project’s scoped terms assessment."
)
OLD_PHRASE = "used under the ORCID Terms of Use"
LICENSES = support.REPO_ROOT / "datasets" / "LICENSES.md"
SAMPLES_README = support.REPO_ROOT / "datasets" / "samples" / "README.md"
FINALIZER = support.SCRIPTS_DIR / "finalize_orcid_works_pilot.py"


def _section(text: str, heading: str) -> str:
    """The body of a markdown section: from its heading line to the next heading line of the same or a higher level."""
    level = len(heading) - len(heading.lstrip("#"))
    lines = text.split("\n")
    start = lines.index(heading)
    body = []
    for line in lines[start + 1:]:
        hashes = len(line) - len(line.lstrip("#"))
        if 1 <= hashes <= level and line[hashes:hashes + 1] == " ":
            break
        body.append(line)
    return "\n".join(body)


class AnchorSampleAttribution(unittest.TestCase):
    def test_the_manifest_entry_carries_exactly_the_human_wording(self):
        entries = [e for e in support.real_manifest()["real_samples"] if e.get("sample_id") == SAMPLE_ID]
        self.assertEqual(1, len(entries))
        self.assertEqual(HUMAN_ATTRIBUTION, entries[0]["provenance"]["attribution"])

    def test_the_licenses_section_states_the_human_wording_and_not_the_old_phrase(self):
        section = _section(LICENSES.read_text(encoding="utf-8"), "### ORCID works anchor batch (Phase 4K), EXECUTED and CONSUMED")
        self.assertIn(HUMAN_ATTRIBUTION, section)
        self.assertNotIn(OLD_PHRASE, section)

    def test_the_samples_readme_section_states_the_human_wording_and_not_the_old_phrase(self):
        section = _section(SAMPLES_README.read_text(encoding="utf-8"), "### `orcid-anchor/` (Phase 4K, post-run registration)")
        self.assertIn(HUMAN_ATTRIBUTION, section)
        self.assertNotIn(OLD_PHRASE, section)

    def test_the_4i_pilot_wording_is_unchanged(self):
        self.assertIn(OLD_PHRASE, FINALIZER.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
