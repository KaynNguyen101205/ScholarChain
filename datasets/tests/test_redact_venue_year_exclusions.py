"""Work order 5A-DS-REDACT (record 877): the keyed redaction of the venue-year policy's held-out pool-01 work pairs.

Synthetic IDs, a synthetic key, a temporary repository tree and a temporary private file outside it. The one exception,
CaptureGatePolicyPin, copies the tracked sanitized policy and its attestation (digests only, no raw value) into temporary
roots to exercise the capture gate (records 877/896). Never reads the real private input or datasets/cache, and never opens a
network connection.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import hashlib
import hmac
import io
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support  # noqa: F401  (puts datasets/scripts on sys.path)

import redact_venue_year_exclusions as rve
import validate_manifest as vm
import capture_openalex_venue_year as cap
import openalex_venue_year_states as states
import test_openalex_venue_year as base

LATER_DATE = "2026-11-11"  # an issuance date the b2 builder accepts (as in test_openalex_venue_year_b2)

SCRIPT = str(support.SCRIPTS_DIR / "redact_venue_year_exclusions.py")
KEY_HEX = "5eed" * 16  # synthetic key, 32 bytes
MARK = "ZQXJ7731"
PAIRS = [
    {"dblp_key": f"conf/zz/{MARK}A26", "openalex_work_id": "W9100000001"},
    {"dblp_key": f"conf/zz/{MARK}B26", "openalex_work_id": "W9100000002"},
    {"dblp_key": f"journals/zz/{MARK}C26", "openalex_work_id": "W9100000003"},
]
RAW_VALUES = [pair[field] for pair in PAIRS for field in ("dblp_key", "openalex_work_id")]

# Irregular spacing on purpose: the redaction must change no byte but the redacted values. The statements hold look-alike
# strings that contain a raw value as a substring and must stay untouched.
POLICY = ('{\n  "policy_version": "openalex-venue-year-v1",\n  "exclusions": {\n    "rule": "synthetic rule",\n'
          '    "pool_01_work_pairs": [\n'
          f'      {{"dblp_key":"{PAIRS[0]["dblp_key"]}" ,  "openalex_work_id" : "{PAIRS[0]["openalex_work_id"]}"}},\n'
          f'      {{"dblp_key": "{PAIRS[1]["dblp_key"]}", "openalex_work_id": "{PAIRS[1]["openalex_work_id"]}"}},\n'
          f'      {{"dblp_key": "{PAIRS[2]["dblp_key"]}",\n        "openalex_work_id": "{PAIRS[2]["openalex_work_id"]}"}}\n'
          '    ],\n    "pairs_derived_from": "DOI equality (synthetic)"\n  },\n'
          f'  "statements": ["{PAIRS[0]["dblp_key"]}x", "see W91000000010", "unicode \\u00e9 kept"]\n}}\n').encode("utf-8")

DBLP_XML = (f'<?xml version="1.0" encoding="utf-8"?>\n<dblp-real-sample>\n'
            f' <inproceedings key="{PAIRS[0]["dblp_key"]}"><ee>https://doi.org/10.9999/A</ee></inproceedings>\n'
            f' <inproceedings key="{PAIRS[1]["dblp_key"]}"><ee>https://doi.org/10.9999/b</ee><ee>http://x.example/</ee></inproceedings>\n'
            f' <article key="{PAIRS[2]["dblp_key"]}"><ee>https://doi.org/10.9999/C</ee></article>\n'
            f' <article key="journals/zz/Other1"><ee>https://doi.org/10.9999/none</ee></article>\n'
            f'</dblp-real-sample>\n').encode("utf-8")
OPENALEX_JSONL = "".join(json.dumps(record) + "\n" for record in (
    {"id": f"https://openalex.org/{PAIRS[0]['openalex_work_id']}", "doi": "https://doi.org/10.9999/a"},
    {"id": f"https://openalex.org/{PAIRS[1]['openalex_work_id']}", "doi": "https://doi.org/10.9999/B"},
    {"id": f"https://openalex.org/{PAIRS[2]['openalex_work_id']}", "doi": "https://doi.org/10.9999/c"},
    {"id": "https://openalex.org/W9100000099", "doi": None},
)).encode("utf-8")
# A raw U+2028 inside a JSON string: str.splitlines would split this record in two.
B2_JSONL = "".join(json.dumps(record, ensure_ascii=False) + "\n" for record in (
    {"id": f"https://openalex.org/{PAIRS[0]['openalex_work_id']}"},
    {"id": "https://openalex.org/W9100000077"},
    {"id": f"https://openalex.org/{PAIRS[2]['openalex_work_id']}"},
    {"id": "https://openalex.org/W91000000010", "title": "line\u2028separator inside a JSON string"},
)).encode("utf-8")

DBLP_REL = "datasets/samples/dblp-real/dblp-real-sample.xml"
OPENALEX_REL = "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
B2_REL = "datasets/cache/openalex/b2/b2.minimized.jsonl"


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def git_blob(data: bytes) -> str:
    return hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest()


class RedactionCase(unittest.TestCase):
    def setUp(self):
        repo, outside = tempfile.TemporaryDirectory(), tempfile.TemporaryDirectory()
        self.addCleanup(repo.cleanup)
        self.addCleanup(outside.cleanup)
        self.repo, self.outside = Path(repo.name), Path(outside.name)
        self.policy = self.repo / rve.POLICY_PATH
        self.attestation = self.repo / rve.ATTESTATION_PATH
        self.policy.parent.mkdir(parents=True)
        self.policy.write_bytes(POLICY)
        for rel, data in ((DBLP_REL, DBLP_XML), (OPENALEX_REL, OPENALEX_JSONL), (B2_REL, B2_JSONL)):
            (self.repo / rel).parent.mkdir(parents=True, exist_ok=True)
            (self.repo / rel).write_bytes(data)
        self.inputs = ((DBLP_REL, sha(DBLP_XML)), (OPENALEX_REL, sha(OPENALEX_JSONL)), (B2_REL, sha(B2_JSONL)))
        self.private = self.write_private(self.outside / "exclusions.private.json")

    def write_private(self, path: Path, mode: int = 0o600, **overrides) -> Path:
        document = {"schema": rve.PRIVATE_SCHEMA, "policyPath": rve.POLICY_PATH, "originalPolicySha256": sha(POLICY),
                    "originalPolicyGitBlob": git_blob(POLICY), "hmacKeyHex": KEY_HEX, "pairs": PAIRS}
        document.update(overrides)
        path.write_text(json.dumps(document), encoding="utf-8")
        os.chmod(path, mode)
        return path

    def run_main(self, command: str, private: Path = None, *extra: str) -> tuple[int, str, str]:
        out, err = io.StringIO(), io.StringIO()
        code = rve.main([command, "--private", str(private or self.private), "--repo-root", str(self.repo), *extra],
                        out=out, err=err, inputs=self.inputs)
        return code, out.getvalue(), err.getvalue()

    def assert_no_secret(self, text: str) -> None:
        for value in RAW_VALUES + [KEY_HEX]:
            self.assertNotIn(value, text)
        self.assertNotIn(MARK, text)

    def digest(self, value: str) -> str:
        return rve.digest(bytes.fromhex(KEY_HEX), value)

    def current_pins(self) -> dict:
        """The temporary tree's current policy and attestation as the reviewed pair (review 907 A-1)."""
        return {rve.POLICY_PATH: (sha(self.policy.read_bytes()), sha(self.attestation.read_bytes()))}

    def review_current(self) -> None:
        """Make the temporary tree's current pair the module's reviewed pair for the rest of the test."""
        patcher = mock.patch.object(rve, "REVIEWED_REDACTIONS", self.current_pins())
        patcher.start()
        self.addCleanup(patcher.stop)


class RoundTrip(RedactionCase):
    def test_git_blob_id_is_gits_construction(self):
        # Reference values from `git hash-object --stdin`.
        self.assertEqual(rve.git_blob_id(b"hello\n"), "ce013625030ba8dba906f756967f9e9ca394464a")
        self.assertEqual(rve.git_blob_id(b""), "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391")

    def test_digest_is_the_keyed_construction(self):
        expected = "hmac-sha256:" + hmac.new(bytes.fromhex(KEY_HEX), b"W9100000001", hashlib.sha256).hexdigest()
        self.assertEqual(self.digest("W9100000001"), expected)

    def test_redact_then_verify_is_byte_exact(self):
        code, out, err = self.run_main("redact")
        self.assertEqual((code, err), (0, ""))
        sanitized = self.policy.read_bytes()
        self.assertNotEqual(sanitized, POLICY)
        private = rve.load_private(self.private, self.repo)
        self.assertEqual(rve.restore_bytes(sanitized, private), POLICY)
        restored = sanitized
        for value in RAW_VALUES:
            restored = restored.replace(self.digest(value).encode(), value.encode())
        self.assertEqual(restored, POLICY)
        expected = json.loads(POLICY)
        for index, pair in enumerate(PAIRS):
            for field in ("dblp_key", "openalex_work_id"):
                expected["exclusions"]["pool_01_work_pairs"][index][field] = self.digest(pair[field])
        self.assertEqual(json.loads(sanitized), expected)
        self.assertIn(f'"{PAIRS[0]["dblp_key"]}x"'.encode(), sanitized)  # the look-alike statement is untouched
        attestation = json.loads(self.attestation.read_bytes())
        self.assertEqual(list(attestation), list(rve.ATTESTATION_MEMBERS))
        self.assertEqual((attestation["originalSha256"], attestation["originalGitBlob"], attestation["sanitizedSha256"]),
                         (sha(POLICY), git_blob(POLICY), sha(sanitized)))
        self.assertEqual(attestation["privateInputSha256"], sha(self.private.read_bytes()))
        self.assertEqual(attestation["redactedPointers"], [f"/exclusions/pool_01_work_pairs/{i}/{f}" for i in range(3)
                                                            for f in ("dblp_key", "openalex_work_id")])
        code, out, err = self.run_main("verify")
        self.assertEqual((code, err), (0, ""), out)
        self.assertIn("VERIFY PASS", out)
        self.assertNotIn("FAIL", out)

    def test_redact_is_idempotent(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        sanitized, attestation = self.policy.read_bytes(), self.attestation.read_bytes()
        code, out, err = self.run_main("redact")
        self.assertEqual((code, err), (0, ""))
        self.assertIn("ALREADY_REDACTED", out)
        self.assertEqual((self.policy.read_bytes(), self.attestation.read_bytes()), (sanitized, attestation))

    def test_original_file_with_an_agreeing_attestation_is_completed(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        sanitized = self.policy.read_bytes()
        self.policy.write_bytes(POLICY)  # e.g. a restored checkout with the attestation left in place
        self.assertEqual(self.run_main("redact")[0], 0)
        self.assertEqual(self.policy.read_bytes(), sanitized)


class Refusals(RedactionCase):
    def assert_untouched(self):
        self.assertEqual(self.policy.read_bytes(), POLICY)
        self.assertFalse(self.attestation.exists())

    def test_private_input_inside_the_repository_is_refused(self):
        inside = self.write_private(self.repo / "datasets" / "exclusions.private.json")
        for command in ("redact", "verify", "equivalence", "enumeration"):
            with self.subTest(command=command):
                code, out, err = self.run_main(command, inside)
                self.assertEqual(code, 2)
                self.assertIn("outside the repository", err)
        self.assert_untouched()

    def test_symlink_outside_pointing_inside_is_refused(self):
        inside = self.write_private(self.repo / "exclusions.private.json")
        link = self.outside / "link.json"
        link.symlink_to(inside)
        code, _, err = self.run_main("redact", link)
        self.assertEqual(code, 2)
        self.assertIn("outside the repository", err)
        self.assert_untouched()

    def test_a_path_inside_the_real_repository_is_refused_before_it_is_read(self):
        problem = rve.private_location_problem(support.REPO_ROOT / "datasets" / "target" / "absent.private.json",
                                               support.REPO_ROOT)
        self.assertEqual(problem, "the private input must lie outside the repository")

    def test_permissive_private_mode_is_refused(self):
        os.chmod(self.private, 0o644)
        code, _, err = self.run_main("redact")
        self.assertEqual(code, 2)
        self.assertIn("owner only", err)
        self.assert_untouched()

    def test_malformed_private_inputs_are_refused(self):
        cases = {
            "schema": {"schema": "other"},
            "policy path": {"policyPath": "datasets/sampling-policy/other.json"},
            "short key": {"hmacKeyHex": "ab" * 16},
            "duplicate values": {"pairs": [PAIRS[0], PAIRS[0]]},
            "pairs differ": {"pairs": PAIRS[:2]},
            "original differs": {"originalPolicySha256": "0" * 64},
        }
        for name, override in cases.items():
            with self.subTest(case=name):
                private = self.write_private(self.outside / f"{name.replace(' ', '-')}.json", **override)
                code, out, err = self.run_main("redact", private)
                self.assertEqual(code, 2)
                self.assert_no_secret(out + err)
                self.assert_untouched()

    def test_tampered_digest_fails_verify_and_redact_refuses(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        sanitized = self.policy.read_bytes()
        target = self.digest(PAIRS[1]["openalex_work_id"]).encode()
        tampered = target[:-1] + (b"0" if target[-1:] != b"0" else b"1")
        self.policy.write_bytes(sanitized.replace(target, tampered))
        code, out, err = self.run_main("verify")
        self.assertEqual(code, 1)
        self.assertIn("check sanitized_sha256: FAIL", out)
        self.assertIn("VERIFY FAIL", out)
        code, out, err = self.run_main("redact")
        self.assertEqual(code, 2)
        self.assertIn("REFUSED", err)
        self.assertEqual(self.policy.read_bytes(), sanitized.replace(target, tampered))

    def test_redacted_file_with_a_disagreeing_attestation_is_refused(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        attestation = json.loads(self.attestation.read_bytes())
        attestation["keyFingerprint"] = "0" * 64
        self.attestation.write_text(json.dumps(attestation, indent=2) + "\n", encoding="ascii")
        code, _, err = self.run_main("redact")
        self.assertEqual(code, 2)
        self.assertIn("attestation disagrees", err)
        code, out, _ = self.run_main("verify")
        self.assertEqual(code, 1)
        self.assertIn("check key_fingerprint: FAIL", out)

    def test_original_file_with_a_disagreeing_attestation_is_refused(self):
        self.attestation.write_text(json.dumps({"schema": "x"}) + "\n", encoding="ascii")
        code, _, err = self.run_main("redact")
        self.assertEqual(code, 2)
        self.assertIn("disagrees", err)
        self.assertEqual(self.policy.read_bytes(), POLICY)

    def test_a_value_that_occurs_twice_as_a_string_is_refused(self):
        self.policy.write_bytes(POLICY.replace(b'"see W91000000010"', f'"{PAIRS[2]["openalex_work_id"]}"'.encode()))
        private = self.write_private(self.outside / "dup.json", originalPolicySha256=sha(self.policy.read_bytes()),
                                     originalPolicyGitBlob=git_blob(self.policy.read_bytes()))
        code, _, err = self.run_main("redact", private)
        self.assertEqual(code, 2)
        self.assertIn("exactly once", err)
        self.assertFalse(self.attestation.exists())


class ConsumerPinStatus(RedactionCase):
    """The acceptance rule a consumer of the policy pin applies (pin_status). Review 907 A-1: an attestation is accepted only
    when the policy and attestation bytes are the reviewed pair; here the reviewed pair is the synthetic tree's own."""

    def test_unredacted_file_matches_its_pin(self):
        self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY))[0], "MATCH")

    def test_a_valid_attestation_is_accepted_as_an_informational_note(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        status, note = rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), self.current_pins())
        self.assertEqual(status, "ATTESTED_REDACTION")
        self.assertTrue(note.startswith("INFO "))
        self.assertIn(rve.ATTESTATION_PATH, note)
        self.assert_no_secret(note)

    def test_without_a_reviewed_pair_a_valid_attestation_is_refused(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), {})[0], "MISMATCH")
        # The default reviewed pair is the tracked one, which these synthetic bytes are not.
        self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY))[0], "MISMATCH")

    def test_an_edited_policy_with_a_matching_attestation_is_refused(self):
        """Review 907 A-1: the attestation cannot vouch for itself. Edit the policy outside the redacted pointers, set the
        attestation's sanitizedSha256 to match, and the reviewed pins still refuse it."""
        self.assertEqual(self.run_main("redact")[0], 0)
        reviewed = self.current_pins()
        edited = self.policy.read_bytes().replace(b'"rule": "synthetic rule"', b'"rule": "edited rule"')
        self.assertNotEqual(edited, self.policy.read_bytes())
        self.policy.write_bytes(edited)
        attestation = json.loads(self.attestation.read_bytes())
        attestation["sanitizedSha256"] = sha(edited)
        self.attestation.write_text(json.dumps(attestation, indent=2) + "\n", encoding="ascii")
        status, note = rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), reviewed)
        self.assertEqual((status, note), ("MISMATCH", f"{rve.POLICY_PATH} is not the reviewed sanitized file"))
        # Control: with the edited pair itself reviewed, the structural checks alone would pass it.
        self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), self.current_pins())[0], "ATTESTED_REDACTION")

    def test_a_reserialized_attestation_is_not_the_reviewed_one(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        reviewed = self.current_pins()
        self.attestation.write_text(json.dumps(json.loads(self.attestation.read_bytes()), indent=4) + "\n", encoding="ascii")
        status, note = rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), reviewed)
        self.assertEqual((status, note), ("MISMATCH", f"{rve.ATTESTATION_PATH} is not the reviewed attestation"))

    def test_a_wrong_attestation_is_refused(self):
        """Each structural check refuses on its own: the reviewed pair is taken from the changed bytes."""
        self.assertEqual(self.run_main("redact")[0], 0)
        self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, "f" * 64, self.current_pins())[0], "MISMATCH")
        good = self.attestation.read_bytes()
        for field, value in (("sanitizedSha256", "0" * 64), ("originalSha256", "0" * 64), ("policyPath", "x.json"),
                             ("schema", "other"), ("redactedPointers", ["/x"]), ("construction", "plain sha256")):
            with self.subTest(field=field):
                attestation = json.loads(good)
                attestation[field] = value
                self.attestation.write_text(json.dumps(attestation, indent=2) + "\n", encoding="ascii")
                self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), self.current_pins())[0], "MISMATCH")
        self.attestation.unlink()
        self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), {rve.POLICY_PATH: ("0" * 64, "0" * 64)})[0],
                         "MISMATCH")

    def test_a_raw_value_at_a_redacted_pointer_is_refused(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        changed = self.policy.read_bytes().replace(self.digest(RAW_VALUES[0]).encode(), b"not-a-digest")
        self.policy.write_bytes(changed)
        attestation = json.loads(self.attestation.read_bytes())
        attestation["sanitizedSha256"] = sha(changed)
        self.attestation.write_text(json.dumps(attestation, indent=2) + "\n", encoding="ascii")
        self.assertEqual(rve.pin_status(self.repo, rve.POLICY_PATH, sha(POLICY), self.current_pins())[0], "MISMATCH")


class EquivalenceAndEnumeration(RedactionCase):
    def setUp(self):
        super().setUp()
        self.assertEqual(self.run_main("redact")[0], 0)

    def test_the_same_exclusions_take_effect(self):
        code, out, err = self.run_main("equivalence")
        self.assertEqual((code, err), (0, ""), out)
        self.assertIn("pool-01 pairs derived by DOI equality: 3; policy digest pairs: 3;", out)
        self.assertIn("b2 minimized records: 4; matched by raw work ID: 2; matched by work-ID digest: 2; "
                      "per-record disagreements: 0; malformed lines: 0", out)
        self.assertIn("EQUIVALENCE PASS", out)

    def test_a_changed_digest_pair_fails_equivalence(self):
        sanitized = self.policy.read_bytes()
        self.policy.write_bytes(sanitized.replace(self.digest(PAIRS[2]["openalex_work_id"]).encode(),
                                                  self.digest("W9100000077").encode()))
        code, out, _ = self.run_main("equivalence")
        self.assertEqual(code, 1)
        self.assertIn("check derived_pairs_equal_policy_digest_pairs: FAIL", out)
        self.assertIn("check b2_digest_match_equals_raw_match: FAIL", out)

    def test_absent_b2_is_reported_and_a_changed_b2_fails(self):
        (self.repo / B2_REL).unlink()
        code, out, _ = self.run_main("equivalence")
        self.assertEqual(code, 0)
        self.assertIn("b2_minimized: ABSENT (not checked)", out)
        (self.repo / B2_REL).write_bytes(B2_JSONL + b"\n")
        code, out, _ = self.run_main("equivalence")
        self.assertEqual(code, 1)
        self.assertIn("check b2_minimized_sha256_pinned: FAIL", out)

    def test_plain_sha256_is_enumerable_and_the_keyed_digest_is_not(self):
        code, out, err = self.run_main("enumeration")
        self.assertEqual((code, err), (0, ""), out)
        self.assertIn("redacted values present among enumerated public IDs: 6/6", out)
        self.assertIn("recovered by plain SHA-256 (unkeyed construction): 6/6", out)
        self.assertIn("keyFingerprint matches: 0; recovered by HMAC without the key: 0/6", out)
        self.assertIn("control, recovered by HMAC with the real key: 6/6", out)

    def test_a_public_string_key_would_be_caught(self):
        private = self.write_private(self.outside / "weak.json", hmacKeyHex=hashlib.sha256(b"scholarchain").hexdigest())
        # Re-redact the original under the weak key in a fresh tree, then show enumeration flags it.
        self.policy.write_bytes(POLICY)
        self.attestation.unlink()
        self.assertEqual(self.run_main("redact", private)[0], 0)
        code, out, _ = self.run_main("enumeration", private)
        self.assertEqual(code, 1)
        self.assertIn("keyFingerprint matches: 1; recovered by HMAC without the key: 6/6", out)


class ValidatorConsumer(RedactionCase):
    """Records 877/896: validate_manifest accepts a pin mismatch on a sampling-policy file only through a matching
    attestation, and reports it as a NOTE, never silently. Synthetic tree: vm.REPO_ROOT points at the temporary root."""

    def setUp(self):
        super().setUp()
        patcher = mock.patch.object(vm, "REPO_ROOT", self.repo)
        patcher.start()
        self.addCleanup(patcher.stop)

    def check(self, pin: str) -> "vm._Checker":
        checker = vm._Checker({}, {}, lambda path: True)
        checker.check_api_file_ref({"path": rve.POLICY_PATH, "sha256": pin}, "api_capture_batches[9].policy",
                                   "datasets/sampling-policy/", suffix=".json")
        return checker

    def test_unredacted_file_equal_to_its_pin_gives_neither_issue_nor_note(self):
        checker = self.check(sha(POLICY))
        self.assertEqual((checker.issues, checker.notes), ([], []))

    def test_a_valid_attestation_turns_the_mismatch_into_a_note(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        self.review_current()
        checker = self.check(sha(POLICY))
        self.assertEqual(checker.issues, [])
        self.assertEqual(len(checker.notes), 1)
        self.assertTrue(checker.notes[0].startswith("api_capture_batches[9].policy.sha256: INFO "))
        self.assert_no_secret(checker.notes[0])

    def test_any_other_mismatch_stays_an_issue(self):
        self.assertEqual(self.run_main("redact")[0], 0)
        self.assertEqual([i.code for i in self.check("f" * 64).issues], ["API_BATCH_HASH_MISMATCH"])  # another original
        good = self.attestation.read_bytes()
        attestation = json.loads(good)
        attestation["sanitizedSha256"] = "0" * 64
        self.attestation.write_text(json.dumps(attestation, indent=2) + "\n", encoding="ascii")
        self.review_current()
        checker = self.check(sha(POLICY))
        self.assertEqual(([i.code for i in checker.issues], checker.notes), (["API_BATCH_HASH_MISMATCH"], []))
        self.attestation.unlink()
        checker = self.check(sha(POLICY))
        self.assertEqual(([i.code for i in checker.issues], checker.notes), (["API_BATCH_HASH_MISMATCH"], []))

    def test_only_sampling_policy_json_files_can_be_attested(self):
        self.assertIsNone(vm.attested_redaction_note("datasets/acquisition-orders/x.yaml", "0" * 64, "1" * 64))
        self.assertEqual(self.run_main("redact")[0], 0)
        self.review_current()
        actual = sha(self.policy.read_bytes())
        self.assertIsNotNone(vm.attested_redaction_note(rve.POLICY_PATH, sha(POLICY), actual))
        # The file's bytes must hash to the SHA-256 the caller observed, so a substituted copy is never accepted.
        self.assertIsNone(vm.attested_redaction_note(rve.POLICY_PATH, sha(POLICY), "2" * 64))

    def test_the_report_prints_every_note(self):
        result = vm.ValidationResult([], {}, notes=["x.sha256: INFO attested"])
        out = io.StringIO()
        vm.report(result, out)
        self.assertIn("  NOTE x.sha256: INFO attested\n", out.getvalue())
        self.assertEqual(vm.ValidationResult([], {}).notes, [])


RULE_ANCHOR = b'"rule": "Downstream, any new pair'  # the exclusions.rule value of the tracked policy, once


def tracked_edit() -> tuple[bytes, bytes]:
    """Review 907 A-1's attack on the tracked pair: the policy's exclusions.rule edited, and the attestation's sanitizedSha256
    set to the edited bytes' SHA-256. Returns (edited policy, matching attestation). Neither holds a raw value."""
    policy = (support.REPO_ROOT / rve.POLICY_PATH).read_bytes()
    if policy.count(RULE_ANCHOR) != 1:
        raise AssertionError("the exclusions.rule anchor is not unique in the tracked policy")
    edited = policy.replace(RULE_ANCHOR, RULE_ANCHOR.replace(b"Downstream", b"Edited downstream"))
    attestation = json.loads((support.REPO_ROOT / rve.ATTESTATION_PATH).read_bytes())
    attestation["sanitizedSha256"] = sha(edited)
    return edited, (json.dumps(attestation, indent=2, ensure_ascii=True) + "\n").encode("ascii")


@unittest.skipUnless((support.REPO_ROOT / rve.ATTESTATION_PATH).is_file(), "the tracked policy is not redacted")
class TrackedReviewedPair(unittest.TestCase):
    """Review 907 A-1 on copies of the tracked pair (digests only), with the module's real reviewed pins: the validator
    accepts the reviewed pair as a NOTE and keeps API_BATCH_HASH_MISMATCH for an edited policy whose attestation matches it."""

    PIN = "1c010d5caea3e2e41fbd445b051771981316bfdd46d136226c54139c9ead9ef8"  # the pinned original (manifest, orders)

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        for rel in (rve.POLICY_PATH, rve.ATTESTATION_PATH):
            (self.root / rel).parent.mkdir(parents=True, exist_ok=True)
            (self.root / rel).write_bytes((support.REPO_ROOT / rel).read_bytes())
        patcher = mock.patch.object(vm, "REPO_ROOT", self.root)
        patcher.start()
        self.addCleanup(patcher.stop)

    def check(self) -> "vm._Checker":
        checker = vm._Checker({}, {}, lambda path: True)
        checker.check_api_file_ref({"path": rve.POLICY_PATH, "sha256": self.PIN}, "api_capture_batches[4].policy",
                                   "datasets/sampling-policy/", suffix=".json")
        return checker

    def test_the_tracked_pair_is_the_reviewed_pair(self):
        self.assertEqual(rve.REVIEWED_REDACTIONS[rve.POLICY_PATH],
                         (sha((self.root / rve.POLICY_PATH).read_bytes()), sha((self.root / rve.ATTESTATION_PATH).read_bytes())))
        checker = self.check()
        self.assertEqual(([i.code for i in checker.issues], len(checker.notes)), ([], 1))

    def test_an_edited_rule_with_a_matching_attestation_stays_a_mismatch(self):
        edited, attestation = tracked_edit()
        (self.root / rve.POLICY_PATH).write_bytes(edited)
        (self.root / rve.ATTESTATION_PATH).write_bytes(attestation)
        # Without the reviewed pins the structural checks alone would accept it, which is the finding.
        self.assertEqual(rve.pin_status(self.root, rve.POLICY_PATH, self.PIN, {rve.POLICY_PATH: (sha(edited), sha(attestation))})[0],
                         rve.ATTESTED_REDACTION)
        self.assertEqual(rve.pin_status(self.root, rve.POLICY_PATH, self.PIN)[0], "MISMATCH")
        checker = self.check()
        self.assertEqual(([i.code for i in checker.issues], checker.notes), (["API_BATCH_HASH_MISMATCH"], []))


@unittest.skipUnless((support.REPO_ROOT / rve.ATTESTATION_PATH).is_file(), "the tracked policy is not redacted")
class CaptureGatePolicyPin(unittest.TestCase):
    """Records 877/896: the venue-year capture gate accepts the attested redaction of the pinned policy and nothing else.
    Uses the tracked (sanitized) policy and attestation, which hold no raw value, on temporary roots; no transport is built."""

    def stage_r_refusal(self, attestation: "bytes | None", policy: "bytes | None" = None) -> str:
        gate = base.GateTests()
        batch_id = cap.batch_identity(LATER_DATE, 2)["batch_id"]
        _path, _order, manifest, _licenses, files = states.b2_issued_files(LATER_DATE)
        with tempfile.TemporaryDirectory() as tmp:
            root = gate.copy_root(tmp, manifest, export=b"<dblp></dblp>", files=files)
            target = root / rve.ATTESTATION_PATH
            if policy is not None:
                (root / rve.POLICY_PATH).write_bytes(policy)
            if attestation is None:
                target.unlink()
            else:
                target.write_bytes(attestation)
            code, err, calls = gate.run_main(["--stage-r", "--execute", "--batch-id", batch_id], root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertFalse((root / cap.cache_dir_for(batch_id)).exists())
            return err

    def test_the_attested_policy_passes_the_pin_and_stops_at_the_private_export(self):
        err = self.stage_r_refusal((support.REPO_ROOT / rve.ATTESTATION_PATH).read_bytes())
        self.assertIn("the private DBLP export does not match its pinned sha256", err)

    def test_without_the_attestation_or_with_a_wrong_one_the_pin_refuses(self):
        attestation = json.loads((support.REPO_ROOT / rve.ATTESTATION_PATH).read_bytes())
        attestation["originalSha256"] = "0" * 64
        for name, data in (("absent", None), ("wrong original", (json.dumps(attestation, indent=2) + "\n").encode())):
            with self.subTest(attestation=name):
                self.assertIn("the policy file does not match the manifest pin", self.stage_r_refusal(data))

    def test_an_edited_rule_with_a_matching_attestation_is_refused(self):
        """Review 907 A-1: the capture gate refuses an edited policy even when its attestation was updated to match."""
        edited, attestation = tracked_edit()
        self.assertIn("the policy file does not match the manifest pin", self.stage_r_refusal(attestation, edited))


class NoRawValueInOutput(RedactionCase):
    def test_no_subcommand_or_refusal_prints_a_raw_value_or_the_key(self):
        outputs = []
        for command in ("redact", "redact", "verify", "equivalence", "enumeration"):
            outputs.append("".join(self.run_main(command)[1:]))
        self.policy.write_bytes(self.policy.read_bytes().replace(b"hmac-sha256:", b"hmac-sha256:0", 1))
        for command in ("redact", "verify", "equivalence", "enumeration"):
            outputs.append("".join(self.run_main(command)[1:]))
        self.assert_no_secret("\n".join(outputs))

    def test_command_line_runs_print_no_raw_value_and_write_none_to_the_tree(self):
        environment = dict(os.environ)
        texts = []
        for command in ("redact", "verify", "equivalence", "enumeration"):
            result = subprocess.run([sys.executable, "-B", SCRIPT, command, "--private", str(self.private), "--repo-root",
                                     str(self.repo)], capture_output=True, text=True, timeout=60, cwd=self.repo,
                                    env=environment, check=False)
            self.assertIn(result.returncode, (0, 1), result.stderr)
            texts.append(result.stdout + result.stderr)
        self.assert_no_secret("\n".join(texts))
        self.assertEqual(self.run_main("verify")[0], 0)
        for path in (self.policy, self.attestation):
            text = path.read_text(encoding="utf-8")
            self.assertNotIn(KEY_HEX, text)
            for value in RAW_VALUES:
                self.assertNotIn(f'"{value}"', text)
        private_bytes = self.private.read_bytes()
        for path in self.repo.rglob("*"):
            if path.is_file():
                self.assertNotEqual(path.read_bytes(), private_bytes)
                self.assertNotIn(KEY_HEX.encode(), path.read_bytes())


if __name__ == "__main__":
    unittest.main()
