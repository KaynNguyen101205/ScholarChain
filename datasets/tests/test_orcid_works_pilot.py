"""Phase 4I I1-DS item 8: the ORCID works-pilot package, tested with fake transports only. No socket, no real cache, no network.

Labels (by test-name prefix):
  test_documented_*  DOCUMENTED-SHAPE: the body shape comes from the official ORCID v3.0 XSDs or read samples (phase-4i/06 Q5).
  test_defensive_*   DEFENSIVE: a case no official source shows (nothing is OBSERVED: no test reads or derives from a retrieved
                     cohort body, which stays outside Git under D-8, and the non-cohort diagnostic is not an input).
  every other test   PROCESS: cohort, gates, outcomes, accounting, storage, Git surface and validator rules (no body shape).
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import io
import json
import os
import re
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import vm

import capture_orcid_works_pilot as cap
import finalize_orcid_works_pilot as fin
import orcid_works_body as rules
import orcid_works_transport as transport_module
import select_orcid_works_cohort as selector
import orcid_works_fixtures as fx

ORCID_SHAPE = re.compile(r"\d{4}-\d{4}-\d{4}-\d{3}[\dX]")
RATIFIED = "bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe"
# SHA-256 of the two slot hash prefixes, each followed by LF, in slot order (review 4I-I2 F1: no prefix literal is tracked).
SLOT_PREFIX_LIST_SHA256 = "c6e703189e4577925e7e555a4e31a66bdeb97165350b926a20b9d210a8f60d13"
ANCHOR = "10.5555/synthetic.anchor"
EXECUTED_REASON = "the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)"
PLAN_REFUSAL_HEADER = "--execute would be REFUSED before anything is created, because:"
NEW_TRACKED_FILES = (
    "datasets/scripts/select_orcid_works_cohort.py",
    "datasets/scripts/capture_orcid_works_pilot.py",
    "datasets/scripts/orcid_works_transport.py",
    "datasets/scripts/orcid_works_body.py",
    "datasets/scripts/finalize_orcid_works_pilot.py",
    "datasets/sampling-policy/orcid-works-pilot-v1.json",
    "datasets/acquisition-orders/orcid-works-pilot-2026-11-05.yaml",
    "datasets/tests/orcid_works_fixtures.py",
    "datasets/tests/test_orcid_works_pilot.py",
)


class Guarded(unittest.TestCase):
    """Every test runs under the fail-hard network guard."""

    def setUp(self):
        self._guard = fx.start_network_guard()
        self.addCleanup(fx.stop_network_guard, self._guard)


# ---------------------------------------------------------------------------------------------
# Cohort recomputation (item 3)
# ---------------------------------------------------------------------------------------------


class Cohort(Guarded):
    def test_recomputes_the_ratified_digest_and_the_consult_funnel(self):
        selection = fx.cohort()
        self.assertEqual(RATIFIED, selection.cohort_sha256)
        selector.verify(selection)
        funnel = selection.funnel
        self.assertEqual(57, funnel["distinct_ids"])
        self.assertEqual({"dblp": 39, "crossref": 2, "openalex": 19}, funnel["distinct_by_source"])
        self.assertEqual(14, funnel["eligible"])
        self.assertEqual({"T1": 2, "T2": 1, "T3-B": 6, "T3-B2": 5}, funnel["tiers"])
        excluded = funnel["excluded_by_reason"]
        self.assertEqual(7, excluded["EDITOR_ONLY"])
        self.assertEqual(18, excluded["NON_ACCEPTED_RECORD_TYPE"])
        self.assertEqual(18, excluded["MULTI_CANDIDATE_AUTHOR"] + excluded["POSITION_CONFLICT"] + excluded["NO_DBLP_ASSERTION"])
        self.assertEqual(10, excluded["MULTI_CANDIDATE_AUTHOR"])
        # Review 4I-I2 F1: no cohort iD hash prefix in a tracked file; the slot prefixes are checked through one opaque digest.
        prefixes = "".join(slot["id_prefix"] + "\n" for slot in selection.slots).encode("ascii")
        self.assertEqual(SLOT_PREFIX_LIST_SHA256, selector.sha256_hex(prefixes))
        self.assertEqual(["T1", "T3-B"], [slot["tier"] for slot in selection.slots])

    def test_cohort_file_construction_matches_a12(self):
        selection = fx.cohort()
        text = selector.cohort_text(selection.members)
        self.assertTrue(text.endswith(b"\n") and text.count(b"\n") == 2)
        self.assertEqual(RATIFIED, selector.sha256_hex(text))

    def run_selector(self, argv):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = selector.main(argv)
        return code, out.getvalue()

    def assert_no_cohort_detail(self, text):
        for member, slot in zip(fx.cohort().members, fx.cohort().slots):
            self.assertFalse(member in text, "a raw iD was printed")
            self.assertFalse(slot["id_sha256"] in text or slot["id_prefix"] in text, "an iD hash was printed")
            self.assertFalse(slot["anchor_work"] in text or slot["anchor_doi"] in text, "a work key or DOI was printed")
        self.assertIsNone(ORCID_SHAPE.search(text))

    def test_main_default_prints_only_the_digests_and_match(self):
        code, text = self.run_selector([])
        self.assertEqual(0, code)
        self.assertEqual([
            "ORCID WORKS-PILOT COHORT (offline recomputation). No socket, no name resolution, nothing under datasets/cache/ read or written.",
            f"Recomputed cohort SHA-256 {RATIFIED}",
            f"Ratified cohort SHA-256 {RATIFIED}",
            "MATCH: the recomputed cohort SHA-256 equals the ratified digest.",
        ], text.splitlines())
        self.assert_no_cohort_detail(text)

    def test_main_json_has_no_id_hash_work_key_doi_position_or_line(self):
        code, text = self.run_selector(["--json"])
        self.assertEqual(0, code)
        document = json.loads(text)
        self.assertEqual({"cohort_sha256", "funnel", "match", "slots"}, set(document))
        self.assertEqual([{"slot": "A", "tier": "T1"}, {"slot": "B", "tier": "T3-B"}], document["slots"])
        self.assertTrue(document["match"])
        self.assertNotIn("line", text)
        self.assertNotIn("position", text)
        self.assert_no_cohort_detail(text)

    def test_private_detail_is_explicit_and_labelled_human_terminal_only(self):
        code, text = self.run_selector(["--private-detail"])
        self.assertEqual(0, code)
        self.assertTrue(text.startswith("PRIVATE DETAIL: for the human's terminal only."))
        self.assertTrue(all(slot["id_prefix"] in text for slot in fx.cohort().slots))
        for member in fx.cohort().members:
            self.assertFalse(member in text, "a raw iD was printed")

    def test_refuses_when_the_ratified_digest_differs(self):
        with mock.patch.object(selector, "RATIFIED_COHORT_SHA256", "0" * 64), contextlib.redirect_stdout(io.StringIO()), \
                contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(4, selector.main([]))
        with mock.patch.object(selector, "RATIFIED_COHORT_SHA256", "0" * 64):
            with self.assertRaises(selector.Refusal):
                selector.recompute_and_verify(support.REPO_ROOT)

    def test_refuses_on_an_input_hash_difference(self):
        ws = fx.Workspace(issued=False)
        self.addCleanup(ws.close)
        target = ws.root / selector.INPUTS[1].path
        target.write_bytes(target.read_bytes() + b"\n")
        with self.assertRaises(selector.Refusal) as caught:
            selector.select(ws.root)
        self.assertTrue(any("does not hash to its pin" in reason for reason in caught.exception.reasons))

    def test_refuses_on_a_manifest_pin_difference(self):
        ws = fx.Workspace(issued=False)
        self.addCleanup(ws.close)

        def mutate(doc):
            for item in doc["real_samples"]:
                if item["sample_id"] == selector.INPUTS[0].sample_id:
                    item["provenance"][selector.INPUTS[0].manifest_key] = "f" * 64

        ws.edit_manifest(mutate)
        with self.assertRaises(selector.Refusal):
            selector.select(ws.root)

    def test_refuses_on_an_empty_slot_tier(self):
        with mock.patch.object(selector, "SLOT_TIERS", {"A": "T1", "B": "NO-SUCH-TIER"}):
            with self.assertRaises(selector.Refusal) as caught:
                selector.select(support.REPO_ROOT)
        self.assertTrue(any("is empty" in reason for reason in caught.exception.reasons))

    def test_id_shape_is_ascii_and_fullmatch_only(self):
        value = fx.synthetic_id(3)
        self.assertIsNone(selector.normalize_attribute(value + "\n"))
        arabic = value[:-2] + "\u0663" + value[-1]
        self.assertIsNone(selector.normalize_attribute(arabic))
        self.assertFalse(selector.mod11_2_valid(arabic))
        with self.assertRaises(cap.Refusal):
            cap.build_url(value + "\n")

    def test_mod11_and_synthetic_ids(self):
        for digit in range(10):
            value = fx.synthetic_id(digit)
            self.assertTrue(selector.mod11_2_valid(value))
            self.assertTrue(selector.is_non_cohort_value(value))
        broken = fx.synthetic_id(3)[:-1] + ("0" if fx.synthetic_id(3)[-1] != "0" else "1")
        self.assertFalse(selector.mod11_2_valid(broken))


# ---------------------------------------------------------------------------------------------
# Body rules (item 5 (i) and (iii)); the classification order after BODY_OVER_CAP
# ---------------------------------------------------------------------------------------------

CT = "application/vnd.orcid+json;charset=UTF-8"


class BodyRules(unittest.TestCase):
    def setUp(self):
        self.oid = fx.synthetic_id(1)

    def classify(self, document, content_type=CT, raw=None):
        return rules.classify_body(raw if raw is not None else fx.encode(document), content_type, self.oid)["outcome"]

    def test_documented_valid_non_empty_works(self):
        doc = fx.works(self.oid, [fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR)])])])
        self.assertEqual("OK_RECORDED", self.classify(doc))

    def test_defensive_valid_empty_works_list(self):
        result = rules.classify_body(fx.encode(fx.works(self.oid, [])), CT, self.oid)
        self.assertEqual("OK_RECORDED", result["outcome"])
        self.assertTrue(result["emptyWorksList"])

    def test_defensive_absent_group_is_a_valid_empty_works_list(self):
        doc = fx.works(self.oid)
        del doc["group"]
        self.assertEqual("OK_RECORDED", self.classify(doc))

    def test_bare_media_type_is_allowed(self):
        self.assertEqual("OK_RECORDED", self.classify(fx.works(self.oid), content_type="application/vnd.orcid+json"))

    def test_documented_non_public_visibility_values_are_forbidden(self):
        for value in ("private", "limited", "registered-only"):
            doc = fx.works(self.oid, [fx.group([fx.work_summary(self.oid, [], visibility=value)])])
            self.assertEqual("FORBIDDEN_KEY", self.classify(doc), value)

    def test_documented_record_only_top_level_keys_are_forbidden(self):
        for key in sorted(rules.RECORD_ONLY_TOP_LEVEL_KEYS):
            self.assertEqual("FORBIDDEN_KEY", self.classify(fx.works(self.oid, **{key: {}})), key)

    def test_documented_path_echo_of_another_id_is_id_mismatch(self):
        other = fx.synthetic_id(2)
        self.assertEqual("ID_MISMATCH", self.classify(fx.works(other)))

    def test_defensive_null_group_is_not_a_valid_works_response(self):
        self.assertEqual("ERROR_ENVELOPE", self.classify(fx.works(self.oid, group=None) | {"group": None}))

    def test_defensive_json_error_with_documented_error_fields(self):
        for doc in ({"response-code": 404, "developer-message": "x", "user-message": "y", "error-code": 9404, "more-info": "u"},
                    {"developer-message": "x"}, {"response-code": 409}):
            self.assertEqual("ERROR_ENVELOPE", self.classify(doc))

    def test_defensive_error_fields_win_over_a_works_shape(self):
        self.assertEqual("ERROR_ENVELOPE", self.classify(fx.works(fx.synthetic_id(2), **{"developer-message": "x"})))

    def test_defensive_unknown_shapes_fail_closed(self):
        for doc in ({}, {"error": "invalid_token", "error_description": "x"}, {"path": 5}, {"path": f"/{self.oid}/record"},
                    {"path": f"/{self.oid}/works", "group": {}}, {"path": "/works"}):
            self.assertEqual("ERROR_ENVELOPE", self.classify(doc), doc)

    def test_defensive_wrong_media_types(self):
        for content_type in (None, "application/json", "text/html", "application/vnd.orcid+xml", "application/vnd.orcid+json; charset=latin-1",
                             "application/vnd.orcid+json; q=1"):
            self.assertEqual("WRONG_MEDIA_TYPE", self.classify(fx.works(self.oid), content_type=content_type), content_type)

    def test_defensive_wrong_media_type_wins_over_malformed_json(self):
        self.assertEqual("WRONG_MEDIA_TYPE", self.classify(None, content_type="text/html", raw=b"<html>"))

    def test_defensive_malformed_json(self):
        for raw in (b"{", b'{"a":1,"a":2}', b'{"a":NaN}', b"\xff\xfe", b'{"a":"\\ud800"}', b"[" * 300 + b"]" * 300):
            self.assertEqual("MALFORMED_JSON", self.classify(None, raw=raw), raw[:20])

    def test_defensive_non_object_top_level(self):
        for raw in (b"[]", b"1", b'"x"', b"null"):
            self.assertEqual("NON_OBJECT_TOP_LEVEL", self.classify(None, raw=raw))

    def test_defensive_credential_and_person_section_keys_anywhere(self):
        summary = fx.work_summary(self.oid, [])
        for key in ("access_token", "Authorization", "client_secret", "biography", "emails", "credit-name"):
            doc = fx.works(self.oid, [fx.group([dict(summary, **{key: "x"})])])
            self.assertEqual("FORBIDDEN_KEY", self.classify(doc), key)

    def test_defensive_unknown_visibility_value_is_forbidden(self):
        for value in (None, "PUBLIC", "everyone", 1):
            doc = fx.works(self.oid, [fx.group([dict(fx.work_summary(self.oid, []), visibility=value)])])
            self.assertEqual("FORBIDDEN_KEY", self.classify(doc), value)

    def test_defensive_id_mismatch_wins_over_forbidden_key(self):
        other = fx.synthetic_id(4)
        self.assertEqual("ID_MISMATCH", self.classify(fx.works(other, person={})))

    def test_defensive_unexpected_top_level_keys_are_counted_never_named(self):
        result = rules.classify_body(fx.encode(fx.works(self.oid, **{"undocumented-key": {}})), CT, self.oid)
        self.assertEqual("OK_RECORDED", result["outcome"])
        self.assertEqual(1, result["unexpectedTopLevelKeyCount"])
        self.assertNotIn("undocumented-key", json.dumps(result))

    def test_defensive_path_echo_with_a_final_newline_or_non_ascii_digits(self):
        doc = fx.works(self.oid)
        self.assertEqual("ERROR_ENVELOPE", self.classify(dict(doc, path=doc["path"] + "\n")))
        arabic = self.oid[:-2] + "\u0663" + self.oid[-1]
        self.assertEqual("ERROR_ENVELOPE", self.classify(dict(doc, path=f"/{arabic}/works")))


# ---------------------------------------------------------------------------------------------
# DOI normalization (policy section 5.4, every normative vector) and the listing evaluation (policy sections 4, 6, 7)
# ---------------------------------------------------------------------------------------------

VECTORS = (
    ("10.5555/example.1", "10.5555/example.1"),
    ("10.5555/Example.1", "10.5555/example.1"),
    ("https://doi.org/10.5555/example.1", "10.5555/example.1"),
    ("HTTPS://DOI.ORG/10.5555/EXAMPLE.1", "10.5555/example.1"),
    ("http://dx.doi.org/10.5555/example.1", "10.5555/example.1"),
    ("doi:10.5555/example.1", "10.5555/example.1"),
    (" 10.5555/example.1 ", "10.5555/example.1"),
    ("10.5555/café", "10.5555/café"),
    ("10.5555/example.1.", "10.5555/example.1."),
    ("10.5555%2Fexample.1", None),
    ("https://doi.org/doi:10.5555/example.1", None),
    ("https://www.doi.org/10.5555/example.1", None),
    ("10.5555/ex ample.1", None),
    ("10.5555/", None),
    ("work:doi", None),
)


class Normalization(unittest.TestCase):
    def test_every_policy_section_5_4_vector(self):
        self.assertEqual(15, len(VECTORS))
        for raw, expected in VECTORS:
            self.assertEqual(expected, fin.normalize_doi(raw), repr(raw))
        self.assertNotEqual(fin.normalize_doi("10.5555/example.1."), fin.normalize_doi("10.5555/example.1"))

    def test_the_512_limit_counts_utf16_code_units(self):
        astral = "\U0001F600"
        at_limit = "10.1/" + astral * 253 + "a"  # 5 + 506 + 1 = 512 units
        over = "10.1/" + astral * 254  # 5 + 508 = 513 units, but only 259 code points
        self.assertIsNotNone(fin.normalize_doi(at_limit))
        self.assertIsNone(fin.normalize_doi(over))

    def test_wrapper_matching_folds_ascii_letters_only(self):
        self.assertEqual("10.1/x", fin.normalize_doi("DOI:10.1/x"))
        self.assertIsNone(fin.normalize_doi("doİ:10.1/x"))  # U+0130 is not an ASCII I
        self.assertIsNone(fin.normalize_doi("https://doı.org/10.1/x"))  # U+0131 dotless i

    def test_whitespace_and_controls(self):
        self.assertEqual("10.1/x", fin.normalize_doi(" 10.1/x　"))
        self.assertIsNone(fin.normalize_doi("10.1/x\u001fy"))
        self.assertIsNone(fin.normalize_doi("10.1/x\u0085y"))
        self.assertIsNone(fin.normalize_doi("10.1/x\ud800"))
        self.assertIsNone(fin.normalize_doi(None))


class Listing(unittest.TestCase):
    def setUp(self):
        self.oid = fx.synthetic_id(5)

    def evaluate(self, groups):
        return fin.evaluate_slot(fx.works(self.oid, groups), self.oid, ANCHOR)

    def test_documented_self_doi_at_work_summary_level_is_listed_as_own(self):
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR)])])])
        self.assertEqual(fin.LISTED_AS_OWN_DOI, result["class"])
        self.assertEqual(1, result["listingItemCount"])
        self.assertEqual(["NORMALIZED_PRESENT"], result["listingItems"][0]["anchorCarriers"])

    def test_documented_part_of_doi_only_is_never_the_own_doi(self):
        # works-3.0.xml: the group's external-ids are empty and the work summary carries a part-of DOI.
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR, "part-of")])], group_ids=[])])
        self.assertEqual(fin.LISTED_ONLY_AS_RELATED_DOI, result["class"])
        for relationship in ("version-of", "funded-by"):
            result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR, relationship)])])])
            self.assertEqual(fin.LISTED_ONLY_AS_RELATED_DOI, result["class"], relationship)

    def test_documented_group_level_only_doi_is_informational(self):
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [])], group_ids=[fx.external_id(ANCHOR)])])
        self.assertEqual(fin.RETRIEVED_DOI_NOT_LISTED, result["class"])
        self.assertEqual(["ANCHOR_AT_GROUP_LEVEL"], result["qualifiers"])

    def test_defensive_absent_relationship_is_unspecified_and_not_own(self):
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR, relationship=None)])])])
        self.assertEqual(fin.RETRIEVED_DOI_NOT_LISTED, result["class"])
        self.assertIn("ANCHOR_RELATIONSHIP_UNSPECIFIED", result["qualifiers"])

    def test_defensive_valid_empty_list(self):
        result = self.evaluate([])
        self.assertEqual(fin.RETRIEVED_DOI_NOT_LISTED, result["class"])
        self.assertEqual(["EMPTY_WORKS_LIST"], result["qualifiers"])
        self.assertEqual(0, result["c4"]["workItems"])

    def test_documented_non_doi_shaped_self_value_counts_as_not_normalized(self):
        # record-full-3.0.json carries external-id-value "work:doi" with relationship self.
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id("work:doi")])])])
        self.assertEqual(fin.RETRIEVED_DOI_NOT_LISTED, result["class"])
        self.assertEqual(1, result["diagnostics"]["notNormalized"])

    def test_documented_client_source_with_holder_assertion_origin(self):
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR)], source=fx.client_source(self.oid))])])
        item = result["listingItems"][0]
        self.assertEqual(("CLIENT_SOURCED", "UNKNOWN_CLIENT", "RECORD_HOLDER_SOURCED", False),
                         (item["sourceClass"], item["clientIdentification"], item["assertionOriginClass"], item["assertionOriginImplied"]))

    def test_documented_holder_source_implies_assertion_origin(self):
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR, normalized=False)], source=fx.holder_source(self.oid))])])
        item = result["listingItems"][0]
        self.assertEqual(("RECORD_HOLDER_SOURCED", None, "RECORD_HOLDER_SOURCED", True),
                         (item["sourceClass"], item["clientIdentification"], item["assertionOriginClass"], item["assertionOriginImplied"]))
        self.assertEqual(["NORMALIZED_ABSENT"], item["anchorCarriers"])

    def test_defensive_wrapped_and_case_variant_anchor_values_match_by_normalization(self):
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id("https://doi.org/" + ANCHOR.upper())])])])
        self.assertEqual(fin.LISTED_AS_OWN_DOI, result["class"])

    def test_defensive_own_and_related_together(self):
        summaries = [fx.work_summary(self.oid, [fx.external_id(ANCHOR)], 1), fx.work_summary(self.oid, [fx.external_id(ANCHOR, "part-of")], 2)]
        result = self.evaluate([fx.group(summaries[:1]), fx.group(summaries[1:])])
        self.assertEqual(fin.LISTED_AS_OWN_DOI, result["class"])
        self.assertIn("ALSO_LISTED_AS_RELATED", result["qualifiers"])
        self.assertEqual(1, result["listingItemCount"])

    def test_defensive_undocumented_relationship_and_type_variants(self):
        result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR, "Self"), fx.external_id(ANCHOR, "self", id_type="DOI")])])])
        self.assertEqual(fin.RETRIEVED_DOI_NOT_LISTED, result["class"])
        self.assertEqual(["ANCHOR_RELATIONSHIP_UNDOCUMENTED", "ANCHOR_UNDER_OTHER_TYPE"], result["qualifiers"])

    def test_defensive_other_orcid_and_unknown_sources(self):
        other = fx.synthetic_id(6)
        for source, expected in ((fx.holder_source(other), "OTHER_ORCID_SOURCED"),
                                 (dict(fx.client_source(self.oid), **{"source-orcid": fx.holder_source(self.oid)["source-orcid"]}), "UNKNOWN"),
                                 ({"source-orcid": {"path": "not-an-id"}}, "UNKNOWN"), ("text", "UNKNOWN")):
            result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR)], source=source)])])
            self.assertEqual(expected, result["listingItems"][0]["sourceClass"])

    def test_defensive_null_group_is_r5_in_the_evaluator(self):
        with self.assertRaises(fin.PolicyRefusal) as caught:
            fin.evaluate_slot(dict(fx.works(self.oid), group=None), self.oid, ANCHOR)
        self.assertEqual("R-5", caught.exception.rule)

    def test_defensive_source_path_with_final_newline_or_non_ascii_digit_is_unknown(self):
        for path in (self.oid + "\n", self.oid[:-2] + "\u0663" + self.oid[-1]):
            source = fx.holder_source(self.oid)
            source["source-orcid"] = dict(source["source-orcid"], path=path)
            result = self.evaluate([fx.group([fx.work_summary(self.oid, [fx.external_id(ANCHOR)], source=source)])])
            self.assertEqual("UNKNOWN", result["listingItems"][0]["sourceClass"])

    def item_classes(self, source):
        summary = fx.work_summary(self.oid, [fx.external_id(ANCHOR)])
        summary["source"] = source  # set directly, so that None means a null source member
        result = self.evaluate([fx.group([summary])])
        return result["listingItems"][0]

    def test_documented_client_path_is_recorded_verbatim_outside_git(self):
        item = self.item_classes(fx.client_source(self.oid))
        self.assertEqual("APP-SYNTHETIC0000000", item["sourceClientPath"])
        self.assertIsNone(item["assertionOriginClientPath"])  # the assertion origin is the holder's own iD: kind only

    def test_defensive_absent_source_members_are_absent_not_unknown(self):
        empty = {key: None for key in ("source-orcid", "source-client-id", "source-name", "assertion-origin-orcid",
                                       "assertion-origin-client-id", "assertion-origin-name")}
        for source in (None, empty):
            item = self.item_classes(source)
            self.assertEqual(("ABSENT", "ABSENT", True, None, None),
                             (item["sourceClass"], item["assertionOriginClass"], item["assertionOriginImplied"],
                              item["sourceClientPath"], item["clientIdentification"]))
        item = self.item_classes(["not", "an", "object"])
        self.assertEqual(("UNKNOWN", "UNKNOWN"), (item["sourceClass"], item["assertionOriginClass"]))

    def test_defensive_id_shaped_client_paths_are_withheld_and_the_kind_is_unchanged(self):
        other = fx.synthetic_id(9)
        for path in (other, other[:-1] + "x", other[:-1] + "X"):
            source = fx.client_source(self.oid)
            source["source-client-id"] = dict(source["source-client-id"], path=path)
            source["assertion-origin-orcid"] = None
            source["assertion-origin-client-id"] = {"path": path}
            item = self.item_classes(source)
            self.assertEqual(("CLIENT_SOURCED", "UNKNOWN_CLIENT", "CLIENT_SOURCED"),
                             (item["sourceClass"], item["clientIdentification"], item["assertionOriginClass"]))
            self.assertEqual(fin.CLIENT_ID_WITHHELD_ID_SHAPED, item["sourceClientPath"])
            self.assertEqual(fin.CLIENT_ID_WITHHELD_ID_SHAPED, item["assertionOriginClientPath"])
            self.assertFalse(path in json.dumps(item), "an iD-shaped client path was recorded")

    def test_defensive_near_id_shaped_client_paths_are_recorded(self):
        other = fx.synthetic_id(9)
        for path in (other + "\n", "APP-" + other, other[:-2] + "\u0663" + other[-1]):
            source = fx.client_source(self.oid)
            source["source-client-id"] = dict(source["source-client-id"], path=path)
            self.assertEqual(path, self.item_classes(source)["sourceClientPath"])

    def test_defensive_client_member_without_string_path_is_not_available(self):
        for client in ({"uri": "x"}, {"path": 5}, "APP-TEXT", 7):
            source = fx.client_source(self.oid)
            source["source-client-id"] = client
            item = self.item_classes(source)
            self.assertEqual(fin.CLIENT_PATH_NOT_AVAILABLE, item["sourceClientPath"])
            expected = "CLIENT_SOURCED" if isinstance(client, dict) else "UNKNOWN"
            self.assertEqual(expected, item["sourceClass"])

    def test_defensive_listing_path_type_anomaly_refuses(self):
        bad = fx.work_summary(self.oid, [])
        bad["external-ids"] = {"external-id": {"not": "a list"}}
        with self.assertRaises(fin.PolicyRefusal) as caught:
            self.evaluate([fx.group([bad])])
        self.assertEqual("R-5", caught.exception.rule)
        with self.assertRaises(fin.PolicyRefusal):
            self.evaluate([fx.group([fx.work_summary(self.oid, [dict(fx.external_id(ANCHOR), **{"external-id-value": 5})])])])

    def test_filled_report_has_the_exact_section_8_2_layout(self):
        slots = [
            {"slot": "B", "class": "NOT_RETRIEVED(AFTER_STOP)", "retrievalDate": None, "outcome": "AFTER_STOP", "qualifiers": []},
            {"slot": "A", "class": fin.RETRIEVED_DOI_NOT_LISTED, "retrievalDate": "2026-11-05", "outcome": "OK_RECORDED",
             "qualifiers": ["ANCHOR_AT_GROUP_LEVEL", "ANCHOR_RELATIONSHIP_UNSPECIFIED"]},
        ]
        expected = (
            "ORCID public works listing (measurement-only, label `orcid-works-listing-v1`): "
            "For cohort slot A, the ORCID Registry public works summary retrieved on 2026-11-05 did not contain a work whose own DOI "
            "or documented related DOI equals the selected DOI under the policy's exact DOI normalization. This is UNRESOLVED, never "
            "CONFLICT. Qualifiers: ANCHOR_AT_GROUP_LEVEL, ANCHOR_RELATIONSHIP_UNSPECIFIED. "
            "For cohort slot B, no ORCID public works summary was retrieved (AFTER_STOP), so nothing is stated about its works list. "
            "Where listed, the listing item's source is reported only as the provider-stated source class (from ORCID's source and "
            "assertion-origin fields), without names. "
            "This describes the content of that iD's public works list at retrieval time only; it does not state that the iD holder "
            "authored the work, that any DBLP or Crossref author is the iD holder, or that the link was verified or authenticated. "
            "Absence from the list does not indicate non-authorship (RETRIEVED_DOI_NOT_LISTED is UNRESOLVED, never CONFLICT). "
            "Data source: ORCID Registry public data, used under the ORCID Terms of Use; ORCID does not endorse and is not affiliated with this project."
        )
        report = fin.filled_report(slots)
        self.assertEqual(expected, report)
        self.assertEqual(1, report.count("ORCID public works listing (measurement-only"))
        self.assertNotIn("For the selected ORCID iD", report)
        self.assertNotIn("terms reading per D-5a", report)
        self.assertTrue(report.endswith("used under the ORCID Terms of Use; ORCID does not endorse and is not affiliated with this project."))


# ---------------------------------------------------------------------------------------------
# The capture loop: every outcome, the precedence, skipped reasons, accounting and no-store rules (fake transport)
# ---------------------------------------------------------------------------------------------


class CaptureLoop(Guarded):
    def setUp(self):
        super().setUp()
        self.ws = fx.Workspace(issued=False)
        self.addCleanup(self.ws.close)
        (self.ws.root / cap.CACHE_ROOT).mkdir(parents=True)
        self.files = cap.BatchFiles(self.ws.root)
        self.files.create({"recordType": "test"})
        self.clock = fx.FakeClock()

    def run_loop(self, answers=None, before_connect=None, sleeper=None):
        transport = fx.FakeTransport(answers, before_connect=before_connect, clock=self.clock)
        capture = cap.Capture(fx.cohort().members, transport, self.files, self.clock, sleeper or self.clock.sleep, fx.fake_now(self.clock))
        capture.run()
        return capture, transport

    def outcomes(self, capture):
        return [item.get("outcome") or item.get("reason") for item in capture.results]

    def assert_identity(self, capture, ok, stopped, skipped):
        accounting = capture.accounting()
        self.assertEqual((ok, stopped, skipped, ok + stopped), (accounting["ok_recorded"], accounting["stopped"], accounting["skipped"], accounting["attempted"]))
        self.assertEqual([], cap.accounting_problems(accounting))

    def test_documented_two_ok_records_spaced_at_least_five_seconds(self):
        capture, transport = self.run_loop()
        self.assertEqual(["OK_RECORDED", "OK_RECORDED"], self.outcomes(capture))
        self.assert_identity(capture, 2, 0, 0)
        self.assertGreaterEqual(transport.calls[1]["at"] - transport.calls[0]["at"], 5.0)
        self.assertEqual([cap.REQUEST_HEADERS] * 2, [call["headers"] for call in transport.calls])
        self.assertTrue(all(call["connect"] == 15.0 and call["read"] == 30.0 for call in transport.calls))
        self.assertEqual(["slot-A.body", "slot-B.body"], sorted(p.name for p in self.files.dir.glob("*.body")))

    def test_defensive_each_attempted_stop_outcome_on_request_one(self):
        oid_body = lambda requested: fx.encode(fx.works(requested))
        cases = {
            "DNS_FAILED": transport_module.ConnectStageError("DNS_FAILED", "x"),
            "CONNECT_FAILED": transport_module.ConnectStageError("CONNECT_FAILED", "x"),
            "CONNECT_TIMEOUT": transport_module.ConnectStageError("CONNECT_TIMEOUT", "x"),
            "TLS_VERIFY_FAILED": transport_module.ConnectStageError("TLS_VERIFY_FAILED", "x"),
            "INTERRUPTED": KeyboardInterrupt(),
            "INTERNAL_ERROR": RuntimeError("bug"),
            "TIMEOUT": lambda r: fx.FakeResponse(200, oid_body(r), read_error=TimeoutError()),
            "PROTOCOL_ERROR": lambda r: fx.FakeResponse(200, oid_body(r), content_length="12a"),
            "TRUNCATED_BODY": lambda r: fx.FakeResponse(200, oid_body(r), content_length=len(oid_body(r)) + 10),
            "HTTP_STATUS_STOP": fx.FakeResponse(404, b""),
            "BODY_OVER_CAP": lambda r: fx.FakeResponse(200, b"", content_length=cap.MAX_BODY_BYTES + 1),
            "WRONG_MEDIA_TYPE": lambda r: fx.FakeResponse(200, oid_body(r), content_type="application/json"),
            "MALFORMED_JSON": fx.FakeResponse(200, b"{"),
            "NON_OBJECT_TOP_LEVEL": fx.FakeResponse(200, b"[]"),
            "ERROR_ENVELOPE": fx.FakeResponse(200, fx.encode({"response-code": 404, "developer-message": "x"})),
            "ID_MISMATCH": lambda r: fx.FakeResponse(200, fx.encode(fx.works(fx.synthetic_id(7)))),
            "FORBIDDEN_KEY": lambda r: fx.FakeResponse(200, fx.encode(fx.works(r, person={}))),
        }
        self.assertEqual(set(cap.STOP_PRECEDENCE), set(cases))
        for outcome, answer in cases.items():
            with self.subTest(outcome=outcome):
                self.setUp()
                capture, transport = self.run_loop([answer])
                self.assertEqual([outcome, "AFTER_STOP"], self.outcomes(capture))
                self.assert_identity(capture, 0, 1, 1)
                self.assertEqual(1, len(transport.calls), "request 2 must not be sent")
                self.assertEqual([], list(self.files.dir.glob("*.body")), "a stopped body is never stored")
                self.assertIsNone(capture.results[0]["rawBodySha256"])

    def test_defensive_401_and_403_are_authentication_refusals(self):
        for status in (401, 403):
            with self.subTest(status=status):
                self.setUp()
                capture, _ = self.run_loop([fx.FakeResponse(status, b"")])
                self.assertEqual("HTTP_STATUS_STOP", capture.results[0]["outcome"])
                self.assertTrue(capture.results[0]["authenticationRefusal"])
        for status in (301, 302, 404, 409, 410, 429, 500, 503, 204):
            with self.subTest(status=status):
                self.setUp()
                capture, _ = self.run_loop([fx.FakeResponse(status, b"")])
                self.assertEqual("HTTP_STATUS_STOP", capture.results[0]["outcome"])
                self.assertFalse(capture.results[0]["authenticationRefusal"])

    def test_defensive_precedence_between_stage_outcomes(self):
        too_big = b"x" * (cap.MAX_BODY_BYTES + 1)
        cases = (
            (fx.FakeResponse(404, b"{", content_type="text/html"), "HTTP_STATUS_STOP"),
            (fx.FakeResponse(200, too_big, content_type="text/html", content_length=False), "BODY_OVER_CAP"),
            (fx.FakeResponse(200, b"{", content_type="text/html"), "WRONG_MEDIA_TYPE"),
            (fx.FakeResponse(200, b"{", content_type="application/json", read_error=TimeoutError()), "TIMEOUT"),
            (fx.FakeResponse(200, b"x", headers={"Content-Encoding": "gzip"}), "PROTOCOL_ERROR"),
        )
        for answer, expected in cases:
            with self.subTest(expected=expected):
                self.setUp()
                capture, _ = self.run_loop([answer])
                self.assertEqual(expected, capture.results[0]["outcome"])

    def test_defensive_stop_on_request_two(self):
        capture, _ = self.run_loop([None, fx.FakeResponse(500, b"")])
        self.assertEqual(["OK_RECORDED", "HTTP_STATUS_STOP"], self.outcomes(capture))
        self.assert_identity(capture, 1, 1, 0)

    def test_defensive_reset_or_ssl_error_during_the_body_is_protocol_error(self):
        body = lambda r: fx.encode(fx.works(r))
        for error in (ConnectionResetError("reset"), OSError("ssl failure")):
            with self.subTest(error=type(error).__name__):
                self.setUp()
                capture, _ = self.run_loop([lambda r, e=error: fx.FakeResponse(200, body(r), read_error=e)])
                self.assertEqual("PROTOCOL_ERROR", capture.results[0]["outcome"])
        self.setUp()
        capture, _ = self.run_loop([lambda r: fx.FakeResponse(200, body(r), read_error=transport_module.IncompleteBody("IncompleteRead", b""))])
        self.assertEqual("TRUNCATED_BODY", capture.results[0]["outcome"])

    def test_the_deadline_is_passed_to_the_transport(self):
        _, transport = self.run_loop()
        self.assertEqual([cap.REQUEST_DEADLINE_SECONDS] * 2, [call["deadline"] for call in transport.calls])

    def test_a_failed_body_write_leaves_no_partial_file(self):
        def partial_then_fail(path, data):
            Path(path).write_bytes(data[:3])
            raise OSError("disk full")

        with mock.patch.object(cap, "_create_exclusive", side_effect=partial_then_fail):
            capture, _ = self.run_loop()
        self.assertEqual(["INTERNAL_ERROR", "AFTER_STOP"], self.outcomes(capture))
        self.assertEqual([], list(self.files.dir.glob("*.body")))
        self.assertIsNone(capture.results[0]["rawBodySha256"])

    def test_pre_connect_internal_error_is_skipped_not_stopped(self):
        # 07 E-2 example: request 1 INTERNAL_ERROR_BEFORE_CONNECT, request 2 AFTER_STOP; 0 + 0 + 2 = 2, attempted 0.
        capture, _ = self.run_loop(before_connect=transport_module.TransportRefused("refused"))
        self.assertEqual(["INTERNAL_ERROR_BEFORE_CONNECT", "AFTER_STOP"], self.outcomes(capture))
        self.assert_identity(capture, 0, 0, 2)

    def test_pre_connect_interrupt_is_skipped_not_stopped(self):
        capture, _ = self.run_loop(before_connect=KeyboardInterrupt())
        self.assertEqual(["INTERRUPTED_BEFORE_CONNECT", "AFTER_STOP"], self.outcomes(capture))
        self.assert_identity(capture, 0, 0, 2)

    def test_interrupt_while_spacing_skips_request_two(self):
        def sleeper(seconds):
            raise KeyboardInterrupt()

        capture, transport = self.run_loop(sleeper=sleeper)
        self.assertEqual(["OK_RECORDED", "INTERRUPTED_BEFORE_CONNECT"], self.outcomes(capture))
        self.assert_identity(capture, 1, 0, 1)
        self.assertEqual(1, len(transport.calls))

    def test_cumulative_cap_precheck_skips_with_stopped_zero(self):
        with mock.patch.object(cap, "MAX_CUMULATIVE_BYTES", cap.MAX_BODY_BYTES + 10):
            capture, transport = self.run_loop()
        self.assertEqual(["OK_RECORDED", "CUMULATIVE_CAP_PRECHECK"], self.outcomes(capture))
        self.assert_identity(capture, 1, 0, 1)
        self.assertEqual(1, len(transport.calls))

    def test_defensive_undeclared_body_over_the_cap_is_never_read_past_the_cap(self):
        response = fx.FakeResponse(200, b"x" * (cap.MAX_BODY_BYTES + 1), content_length=False)
        capture, _ = self.run_loop([response])
        self.assertEqual("BODY_OVER_CAP", capture.results[0]["outcome"])
        self.assertLessEqual(capture.cumulative, cap.MAX_BODY_BYTES)
        self.assertTrue(all(size <= cap.READ_CHUNK_BYTES for size in response.reads))

    def test_the_capture_runs_only_the_ratified_cohort(self):
        with self.assertRaises(cap.Refusal):
            cap.Capture([fx.synthetic_id(1), fx.synthetic_id(2)], None, self.files)


# ---------------------------------------------------------------------------------------------
# The command line: pre-flight refusals, one execution, Git-safe output (fake transport)
# ---------------------------------------------------------------------------------------------


class Execute(Guarded):
    def workspace(self, issued=True):
        ws = fx.Workspace(issued=issued)
        self.addCleanup(ws.close)
        return ws

    def assert_refused_with_nothing_created(self, ws, transport, fragment):
        code, out, err = fx.run_capture(ws, transport)
        self.assertEqual(4, code, err)
        self.assertIn(fragment, err)
        self.assertFalse(os.path.lexists(ws.batch_dir))
        self.assertEqual([], transport.calls)

    def test_plan_opens_no_socket_and_prints_no_raw_id(self):
        ws = self.workspace(issued=False)
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = cap.main([], repo_root=ws.root, script_path=ws.script)
        self.assertEqual(0, code)
        text = out.getvalue()
        self.assertIn("order order_status is not ISSUED", text)
        self.assertIsNone(ORCID_SHAPE.search(text))
        self.assertFalse(os.path.lexists(ws.root / "datasets/cache"))

    def test_the_tracked_prepared_order_refuses(self):
        self.assert_refused_with_nothing_created(self.workspace(issued=False), fx.FakeTransport(), "order_status is not ISSUED")

    def test_unset_retention_refuses_even_when_issued(self):
        ws = self.workspace()
        ws.edit_order(lambda doc: doc["retention"].__setitem__("period", None))
        self.assert_refused_with_nothing_created(ws, fx.FakeTransport(), "retention.period is not set")

    def test_retention_decision_record_must_match_its_hash(self):
        ws = self.workspace()
        (ws.root / fx.DECISION_RECORD).write_text("changed\n", encoding="utf-8")
        self.assert_refused_with_nothing_created(ws, fx.FakeTransport(), "decision_record is missing or does not hash")

    def test_manifest_entry_must_be_issued_and_pin_the_order(self):
        ws = self.workspace()
        ws.edit_manifest(lambda doc: ws.batch_entry(doc).__setitem__("batch_state", "PREPARED"))
        self.assert_refused_with_nothing_created(ws, fx.FakeTransport(), "is not ISSUED")
        ws = self.workspace()
        ws.edit_manifest(lambda doc: ws.batch_entry(doc)["order"].__setitem__("sha256", "0" * 64))
        self.assert_refused_with_nothing_created(ws, fx.FakeTransport(), "does not pin this order")

    def test_a_changed_policy_refuses(self):
        ws = self.workspace()
        path = ws.root / cap.POLICY_PATH
        policy = json.loads(path.read_text(encoding="utf-8"))
        policy["bounds"]["max_get_attempts"] = 3
        path.write_text(json.dumps(policy), encoding="utf-8")
        self.assert_refused_with_nothing_created(ws, fx.FakeTransport(), "does not equal the values fixed in the script")

    def test_a_cohort_mismatch_refuses_before_any_request(self):
        ws = self.workspace()
        with mock.patch.object(selector, "RATIFIED_COHORT_SHA256", "1" * 64):
            self.assert_refused_with_nothing_created(ws, fx.FakeTransport(), "cohort:")

    def test_usage_needs_the_batch_confirmation(self):
        ws = self.workspace()
        code, _, _ = fx.run_capture(ws, fx.FakeTransport(), argv=["--execute"])
        self.assertEqual(2, code)

    def test_one_execution_then_refusal_and_git_safe_output(self):
        ws = self.workspace()
        transport = fx.FakeTransport()
        code, out, _ = fx.run_capture(ws, transport)
        self.assertEqual(0, code)
        record = fx.batch_record(ws)
        self.assertRegex(record["nonce"], r"^[0-9a-f]{32}$")
        self.assertEqual({"n": 2, "ok_recorded": 2, "stopped": 0, "skipped": 0, "attempted": 2}, record["accounting"])
        self.assertEqual(2, len(record["bodyPins"]))
        self.assertEqual({"A", "B"}, {pin["slot"] for pin in record["bodyPins"]})
        members = fx.cohort().members
        texts = [out] + [data.decode("utf-8") for data in ws.non_body_files().values()] + ws.all_names()
        for text in texts:
            for member in members:
                self.assertFalse(member in text, "a raw iD reached stdout, a cache file name or a non-body cache file")
            self.assertIsNone(ORCID_SHAPE.search(text))
            for slot in fx.cohort().slots:
                self.assertFalse(slot["id_sha256"] in text or slot["id_prefix"] in text, "an iD hash reached the cache")
        transport2 = fx.FakeTransport()
        code, _, err = fx.run_capture(ws, transport2)
        self.assertEqual(4, code)
        self.assertIn("CONSUMED", err)
        self.assertEqual([], transport2.calls)

    def test_an_existing_marker_alone_refuses(self):
        ws = self.workspace()
        ws.batch_dir.mkdir(parents=True)
        (ws.batch_dir / cap.MARKER_NAME).write_text("{}", encoding="utf-8")
        self.assert_refused_with_nothing_created_dir_kept(ws)

    def assert_refused_with_nothing_created_dir_kept(self, ws):
        transport = fx.FakeTransport()
        code, _, err = fx.run_capture(ws, transport)
        self.assertEqual(4, code)
        self.assertEqual([], transport.calls)
        self.assertEqual([cap.MARKER_NAME], sorted(p.name for p in ws.batch_dir.iterdir()))

    def test_capture_warns_before_per_slot_lines(self):
        ws = self.workspace()
        code, out, _ = fx.run_capture(ws, fx.FakeTransport())
        self.assertEqual(0, code)
        lines = out.splitlines()
        self.assertEqual(cap.PER_SLOT_WARNING, lines[0], "the warning precedes the run-state line and every per-slot line")
        self.assertTrue(lines[1].startswith(f"ORCID works pilot {fx.BATCH}: run "))

    def test_pre_connect_refusal_exits_5_not_8(self):
        ws = self.workspace()
        code, _, _ = fx.run_capture(ws, fx.FakeTransport(before_connect=transport_module.TransportRefused("refused")))
        self.assertEqual(5, code)

    def test_an_executed_or_consumed_manifest_entry_refuses(self):
        for mutate in (lambda e: e.__setitem__("batch_state", "EXECUTED"),
                       lambda e: e.__setitem__("execution", {"date": "2026-11-06", "consumed_state": "CONSUMED", "closure_note": "x"})):
            ws = self.workspace()
            ws.edit_manifest(lambda doc: mutate(ws.batch_entry(doc)))
            self.assert_refused_with_nothing_created(ws, fx.FakeTransport(), "EXECUTED or CONSUMED")

    def test_the_tracked_executed_entry_refuses_plan_and_execute(self):
        """4I post-run: a workspace copy of the tracked EXECUTED and CONSUMED entry, with no batch directory, so the manifest
        state alone refuses. --plan names the refusal; --execute creates nothing and calls no transport."""
        ws = fx.Workspace(tracked=True)
        self.addCleanup(ws.close)
        entry = ws.batch_entry(ws.read_yaml("datasets/dataset-manifest.yaml"))
        self.assertEqual("EXECUTED", entry["batch_state"])
        self.assertEqual("CONSUMED", entry["execution"]["consumed_state"])
        self.assert_only_the_executed_refusal(ws)
        self.assertFalse(os.path.lexists(ws.root / "datasets/cache"))

    def assert_only_the_executed_refusal(self, ws):
        """--plan ends with the refusal header followed by exactly one reason, the EXECUTED or CONSUMED one, so no other gate
        refuses; --execute lists that one reason only, exits 4, creates no batch directory and calls no transport."""
        code, out, _ = fx.run_capture(ws, fx.FakeTransport(), argv=["--plan"])
        self.assertEqual(0, code)
        self.assertEqual([PLAN_REFUSAL_HEADER, f"  - {EXECUTED_REASON}"], out.splitlines()[-2:])
        self.assertNotIn("Offline gates are clear", out)
        transport = fx.FakeTransport()
        code, _, err = fx.run_capture(ws, transport)
        self.assertEqual(4, code, err)
        self.assertEqual([f"  - {EXECUTED_REASON}"], [line for line in err.splitlines() if line.startswith("  - ")])
        self.assertFalse(os.path.lexists(ws.batch_dir))
        self.assertEqual([], transport.calls)

    def test_the_real_entry_with_its_deletion_block_still_refuses_plan(self):
        """I6 recorded (human order 9): the real manifest entry, with its deletion block, still makes the real --plan refuse with
        exactly one reason, the EXECUTED or CONSUMED one. --plan is offline: it opens no socket and reads no cache file."""
        entry = _entry(support.real_manifest())
        self.assertEqual(entry["batch_record"]["sha256"], entry["deletion"]["batch_record_sha256"])
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = cap.main(["--plan"], script_path=support.SCRIPTS_DIR / "capture_orcid_works_pilot.py")
        self.assertEqual(0, code)
        self.assertEqual([PLAN_REFUSAL_HEADER, f"  - {EXECUTED_REASON}"], out.getvalue().splitlines()[-2:])
        self.assertNotIn("Offline gates are clear", out.getvalue())

    def test_i6_post_deletion_state_still_refuses_plan_and_execute(self):
        """I6 (human orders 6 and 9), fixture workspaces only; the real manifest and the real cache are never touched.

        After I6 the batch directory and its sibling review directory are gone, so the batch-directory gate can no longer refuse.
        The manifest entry stays EXECUTED and CONSUMED, with or without a valid deletion block, and that state alone must still
        refuse: --plan names the EXECUTED or CONSUMED reason, and --execute exits 4, creates nothing and calls no transport. The
        validator accepts each post-deletion entry shape. Variants: deletion block removed, or the tracked deletion block as
        copied; the datasets/cache/orcid/ parent absent or left behind empty.
        """
        for with_deletion in (False, True):
            for parent_left in (False, True):
                with self.subTest(deletion=with_deletion, empty_parent=parent_left):
                    ws = fx.Workspace(tracked=True)
                    self.addCleanup(ws.close)
                    if not with_deletion:
                        ws.edit_manifest(lambda doc: ws.batch_entry(doc).pop("deletion"))
                    if parent_left:
                        ws.batch_dir.parent.mkdir(parents=True)
                    doc = ws.read_yaml("datasets/dataset-manifest.yaml")
                    entry = ws.batch_entry(doc)
                    self.assertEqual("EXECUTED", entry["batch_state"])
                    self.assertEqual("CONSUMED", entry["execution"]["consumed_state"])
                    self.assertEqual(with_deletion, "deletion" in entry)
                    self.assertEqual([], _codes(doc), "the validator accepts the post-deletion entry shape")
                    self.assertFalse(os.path.lexists(ws.batch_dir))
                    before = sorted(ws.all_names())
                    self.assert_only_the_executed_refusal(ws)
                    self.assertEqual(before, sorted(ws.all_names()), "neither --plan nor --execute created anything")

    def test_sequencing_rule_is_in_the_policy_and_the_order(self):
        policy, _ = cap.load_policy(support.REPO_ROOT)
        order = vm.load_yaml_strict((support.REPO_ROOT / cap.ORDER_PATH).read_text(encoding="utf-8"))
        for rules_list in (policy["sequencing"], order["sequencing"]):
            self.assertTrue(any("EXECUTED" in rule and "BEFORE any stage I6 deletion" in rule for rule in rules_list))
        self.assertIn("pre-check only", policy["exit_codes"]["8"])
        self.assertIn("pre-connect refusal", policy["exit_codes"]["5"])

    def test_exit_codes_for_stops(self):
        for answers, expected in (([fx.FakeResponse(403, b"")], 7), ([fx.FakeResponse(500, b"")], 6), ([RuntimeError("x")], 5)):
            with self.subTest(expected=expected):
                ws = self.workspace()
                code, out, _ = fx.run_capture(ws, fx.FakeTransport(answers))
                self.assertEqual(expected, code)
                if expected == 7:
                    self.assertIn("AUTHENTICATION REFUSAL", out)
        ws = self.workspace()
        with mock.patch.object(cap.Capture, "run", lambda self: (self.skip("A", cap.SKIP_PRECHECK), self.skip("B", cap.SKIP_AFTER_STOP),
                                                                 setattr(self, "ended_by", cap.SKIP_PRECHECK))):
            code, _, _ = fx.run_capture(ws, fx.FakeTransport())
        self.assertEqual(8, code)

    def test_transport_build_failure_after_the_marker_is_consumed(self):
        ws = self.workspace()
        out, err = io.StringIO(), io.StringIO()

        def factory():
            raise RuntimeError("cannot build")

        clock = fx.FakeClock()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = cap.main(["--execute", "--confirm-batch", fx.BATCH], repo_root=ws.root, transport_factory=factory, clock=clock,
                            sleeper=clock.sleep, now=fx.fake_now(clock), script_path=ws.script)
        self.assertEqual(5, code)
        record = fx.batch_record(ws)
        self.assertEqual({"n": 2, "ok_recorded": 0, "stopped": 0, "skipped": 2, "attempted": 0}, record["accounting"])
        self.assertTrue((ws.batch_dir / cap.MARKER_NAME).exists())


class FakeSocket:
    """Records timeouts, connects and sends; never touches the network."""

    def __init__(self, send_error=None):
        self.timeouts: list[float] = []
        self.connects: list = []
        self.sent: list[bytes] = []
        self.send_error = send_error

    def settimeout(self, value):
        self.timeouts.append(value)

    def connect(self, address):
        self.connects.append(address)

    def sendall(self, data):
        if self.send_error is not None:
            raise self.send_error
        self.sent.append(data)

    def close(self):
        pass


class Transport(Guarded):
    def test_refusals_happen_before_any_name_resolution(self):
        good = "https://pub.orcid.org/v3.0/" + fx.synthetic_id(1) + "/works"
        headers = dict(cap.REQUEST_HEADERS)
        cases = (
            ("POST", good, headers),
            ("GET", good.replace("/works", "/record"), headers),
            ("GET", good.replace("pub.orcid.org", "api.orcid.org"), headers),
            ("GET", good.replace("https://", "http://"), headers),
            ("GET", good + "?x=1", headers),
            ("GET", good, dict(headers, Authorization="Bearer x")),
            ("GET", good, dict(headers, Accept="application/json")),
            ("GET", good, dict(headers, **{"Accept-Encoding": "gzip"})),
        )
        for method, url, sent in cases:
            progress = {"connect_started": False}
            with self.assertRaises(transport_module.TransportRefused):
                transport_module.HttpsTransport().request(method, url, sent, 15.0, 30.0, progress)
            self.assertFalse(progress["connect_started"])

    def test_dns_failure_is_attempted_and_classified(self):
        good = "https://pub.orcid.org/v3.0/" + fx.synthetic_id(1) + "/works"
        progress = {"connect_started": False}
        with mock.patch("socket.getaddrinfo", side_effect=OSError("no name")):
            with self.assertRaises(transport_module.ConnectStageError) as caught:
                transport_module.HttpsTransport().request("GET", good, dict(cap.REQUEST_HEADERS), 15.0, 30.0, progress)
        self.assertEqual("DNS_FAILED", caught.exception.outcome)
        self.assertTrue(progress["connect_started"])

    def deadline_transport(self, times, sock):
        clock = iter(times)
        return transport_module.HttpsTransport(clock=lambda: next(clock), socket_factory=lambda *a: sock)

    def test_a_deadline_spent_during_name_resolution_is_connect_timeout_without_a_connect(self):
        good = "https://pub.orcid.org/v3.0/" + fx.synthetic_id(1) + "/works"
        sock = FakeSocket()
        transport = self.deadline_transport([0.0, 61.0], sock)
        with mock.patch("socket.getaddrinfo", return_value=[(2, 1, 6, "", ("192.0.2.1", 443))]):
            with self.assertRaises(transport_module.ConnectStageError) as caught:
                transport.request("GET", good, dict(cap.REQUEST_HEADERS), 15.0, 30.0, {}, deadline_seconds=60.0)
        self.assertEqual("CONNECT_TIMEOUT", caught.exception.outcome)
        self.assertEqual([], sock.connects)

    def test_connect_and_tls_are_bounded_by_the_remaining_budget(self):
        good = "https://pub.orcid.org/v3.0/" + fx.synthetic_id(1) + "/works"
        sock = FakeSocket()
        transport = self.deadline_transport([0.0, 50.0, 50.0, 52.0, 55.0], sock)
        tls = FakeSocket()
        with mock.patch("socket.getaddrinfo", return_value=[(2, 1, 6, "", ("192.0.2.1", 443))]), \
                mock.patch("ssl.SSLContext.wrap_socket", return_value=tls), \
                mock.patch("http.client.HTTPConnection.request", side_effect=TimeoutError("send timed out")):
            with self.assertRaises(TimeoutError):
                transport.request("GET", good, dict(cap.REQUEST_HEADERS), 15.0, 30.0, {}, deadline_seconds=60.0)
        self.assertEqual([10.0, 8.0], sock.timeouts)  # connect min(15, 10); TLS handshake min(15, 8)
        self.assertEqual([5.0], tls.timeouts)  # before send: min(30, 5)

    def test_a_spent_budget_before_send_is_a_timeout(self):
        good = "https://pub.orcid.org/v3.0/" + fx.synthetic_id(1) + "/works"
        sock = FakeSocket()
        tls = FakeSocket()
        transport = self.deadline_transport([0.0, 1.0, 1.0, 2.0, 61.0], sock)
        with mock.patch("socket.getaddrinfo", return_value=[(2, 1, 6, "", ("192.0.2.1", 443))]), \
                mock.patch("ssl.SSLContext.wrap_socket", return_value=tls):
            with self.assertRaises(TimeoutError):
                transport.request("GET", good, dict(cap.REQUEST_HEADERS), 15.0, 30.0, {}, deadline_seconds=60.0)
        self.assertEqual([], tls.sent)

    def test_the_url_shape_rejects_a_final_newline_and_non_ascii_digits(self):
        good = "https://pub.orcid.org/v3.0/" + fx.synthetic_id(1) + "/works"
        arabic = good.replace(fx.synthetic_id(1), fx.synthetic_id(1)[:-2] + "\u0663" + fx.synthetic_id(1)[-1])
        for url in (good + "\n", arabic):
            with self.assertRaises(transport_module.TransportRefused):
                transport_module.split_url(url)

    def test_only_the_capture_imports_the_transport(self):
        for name in ("select_orcid_works_cohort.py", "orcid_works_body.py", "finalize_orcid_works_pilot.py"):
            text = (support.SCRIPTS_DIR / name).read_text(encoding="utf-8")
            self.assertNotIn("import orcid_works_transport", text, name)


# ---------------------------------------------------------------------------------------------
# The finalizer (item 5): R-1 to R-5 and the outside-Git listing record
# ---------------------------------------------------------------------------------------------


class Finalize(Guarded):
    def executed_workspace(self, answers=None):
        ws = fx.Workspace()
        self.addCleanup(ws.close)
        code, _, _ = fx.run_capture(ws, fx.FakeTransport(answers))
        return ws, code

    def finalize(self, ws):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = fin.main(["--confirm-batch", fx.BATCH], repo_root=ws.root, out=out)
        return code, out.getvalue(), err.getvalue()

    def test_documented_listing_record_is_written_outside_git_without_ids_or_hashes(self):
        anchor_a = fx.cohort().slots[0]["anchor_doi"]

        def own_a(requested):
            return fx.FakeResponse(200, fx.encode(fx.works(requested, [fx.group([fx.work_summary(requested, [fx.external_id(anchor_a)])])])))

        ws, code = self.executed_workspace([own_a, None])
        self.assertEqual(0, code)
        code, out, err = self.finalize(ws)
        self.assertEqual(0, code, err)
        self.assertIn(cap.PER_SLOT_WARNING, out)
        record = json.loads((ws.batch_dir / cap.LISTING_RECORD_NAME).read_text(encoding="utf-8"))
        self.assertEqual([fin.LISTED_AS_OWN_DOI, fin.RETRIEVED_DOI_NOT_LISTED], [slot["class"] for slot in record["slots"]])
        self.assertEqual(1, record["filledReport"].count("ORCID public works listing (measurement-only"))
        self.assertNotIn("wording", json.dumps(record["slots"]))
        self.assertEqual(cap.ER_POLICY["sha256"], record["erPolicySha256"])
        self.assertEqual(2, len([slot for slot in record["slots"] if slot["bodyPin"]]))
        text = json.dumps(record) + out
        for member, slot in zip(fx.cohort().members, fx.cohort().slots):
            self.assertFalse(member in text or slot["id_sha256"] in text or slot["id_prefix"] in text)
        self.assertIsNone(ORCID_SHAPE.search(text))
        self.assertNotIn("Synthetic client", text)
        self.assertNotIn("Synthetic holder", text)
        self.assertIn("APP-SYNTHETIC0000000", json.dumps(record["slots"][0]["listingItems"]))
        self.assertNotIn("Synthetic work", text)
        code, _, err = self.finalize(ws)
        self.assertEqual(4, code)

    def test_defensive_not_retrieved_slots(self):
        ws, code = self.executed_workspace([fx.FakeResponse(404, b"")])
        self.assertEqual(6, code)
        code, _, err = self.finalize(ws)
        self.assertEqual(0, code, err)
        record = json.loads((ws.batch_dir / cap.LISTING_RECORD_NAME).read_text(encoding="utf-8"))
        self.assertEqual(["NOT_RETRIEVED(HTTP_STATUS_STOP)", "NOT_RETRIEVED(AFTER_STOP)"], [slot["class"] for slot in record["slots"]])

    def test_r1_er_policy_hash_mismatch_refuses(self):
        ws, _ = self.executed_workspace()
        path = ws.root / cap.ER_POLICY["path"]
        path.write_bytes(path.read_bytes() + b"\n")
        code, _, err = self.finalize(ws)
        self.assertEqual(4, code)
        self.assertIn("R-1", err)
        self.assertFalse((ws.batch_dir / cap.LISTING_RECORD_NAME).exists())

    def test_r2_cohort_mismatch_refuses(self):
        ws, _ = self.executed_workspace()
        with mock.patch.object(selector, "RATIFIED_COHORT_SHA256", "2" * 64):
            code, _, err = self.finalize(ws)
        self.assertEqual(4, code)
        self.assertIn("R-2", err)

    def test_r4_tampered_body_refuses(self):
        ws, _ = self.executed_workspace()
        body = ws.batch_dir / "slot-A.body"
        os.chmod(body, 0o644)
        body.write_bytes(body.read_bytes() + b" ")
        code, _, err = self.finalize(ws)
        self.assertEqual(4, code)
        self.assertIn("R-4", err)

    def test_r4_missing_batch_record_refuses(self):
        ws = fx.Workspace()
        self.addCleanup(ws.close)
        code, _, err = self.finalize(ws)
        self.assertEqual(4, code)
        self.assertIn("R-4", err)

    def test_r3_anchor_must_be_a_fixed_point(self):
        with mock.patch.object(fin, "normalize_doi", lambda raw: None):
            ws, _ = self.executed_workspace()
            code, _, err = self.finalize(ws)
        self.assertEqual(4, code)
        self.assertIn("R-3", err)


# ---------------------------------------------------------------------------------------------
# Manifest, validator (item 6) and the tracked surfaces
# ---------------------------------------------------------------------------------------------


def _codes(doc) -> list[str]:
    return [issue.code for issue in support.validate(doc).issues]


def _entry(doc) -> dict:
    return next(item for item in doc[vm.API_BATCH_KEY] if item.get("batch_kind") == vm.OW_BATCH_KIND)


class Validator(unittest.TestCase):
    def test_the_tracked_manifest_is_structurally_valid_and_orcid_stays_blocked(self):
        doc = support.real_manifest()
        result = support.validate(doc)
        self.assertEqual([], [issue.code for issue in result.issues])
        readiness = vm.compute_readiness(doc)["orcid"]
        self.assertEqual("BLOCKED", readiness.state)
        self.assertEqual({"bulk_extract": "BLOCKED", "live_api": "BLOCKED"}, readiness.modes)
        self.assertEqual("EXECUTED", _entry(doc)["batch_state"])

    def test_the_tracked_entry_is_executed_and_consumed_with_c4_items_only(self):
        """4I post-run (order 5): the approved EXECUTED form. Checked on the tracked manifest only; the cache is never read."""
        entry = _entry(support.real_manifest())
        self.assertEqual("EXECUTED", entry["batch_state"])
        self.assertEqual(vm.OW_NOTES["EXECUTED"], entry["note"])
        self.assertEqual({"date": "2026-11-06", "consumed_state": "CONSUMED", "closure_note": vm.OW_CLOSURE_NOTE}, entry["execution"])
        record = entry["batch_record"]
        self.assertEqual({"path", "sha256"}, set(record))
        self.assertEqual(entry["cache_dir"] + "batch-record.json", record["path"])
        self.assertRegex(record["sha256"], r"^[0-9a-f]{64}$")
        # I6 (human order 9): the deletion block is exactly this, and its hash equals the batch-record hash.
        self.assertEqual({"date": "2026-11-06", "approver": "human project owner", "batch_record_sha256": record["sha256"]},
                         entry["deletion"])
        self.assertEqual(vm.OW_BATCH_KEYS, set(entry))
        self.assertEqual(list(vm.OW_STATEMENTS), entry["statements"])
        self.assertEqual(vm.OW_COHORT, entry["cohort"])
        self.assertEqual(vm.OW_REQUEST, entry["request"])
        self.assertEqual(vm.OW_BOUNDS, entry["bounds"])
        self.assertEqual(vm.OW_ER_POLICY, entry["er_policy"])
        self.assertEqual(cap.ORDER_PATH, entry["order"]["path"])
        self.assertEqual(cap.POLICY_PATH, entry["policy"]["path"])

    def test_the_validator_cli_exits_3_with_structural_pass(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = vm.main([])
        self.assertEqual(3, code)
        self.assertIn("STRUCTURAL VALIDITY: PASS", out.getvalue())

    def test_rejects_per_request_outcomes_raw_ids_names_hashes_and_times(self):
        oid = fx.synthetic_id(8)
        cases = (
            (lambda e: e.__setitem__("note", "slot A " + oid), "ORCID_WORKS_RAW_ID"),
            (lambda e: e.__setitem__("note", "slot A was OK_RECORDED"), "ORCID_WORKS_PER_REQUEST_FIELD"),
            (lambda e: e.__setitem__("note", "slot B LISTED_AS_OWN_DOI"), "ORCID_WORKS_PER_REQUEST_FIELD"),
            (lambda e: e["statements"].append("iD hash abcdef012345"), "ORCID_WORKS_HASH_NOT_ALLOWED"),
            (lambda e: e["statements"].append("body " + "a" * 64), "ORCID_WORKS_HASH_NOT_ALLOWED"),
            (lambda e: e.__setitem__("note", "ran at 12:30"), "ORCID_WORKS_TIME_IN_GIT"),
            (lambda e: e.__setitem__("source_name", "x"), "ORCID_WORKS_NAME_FIELD"),
            (lambda e: e.__setitem__("accounting", {"ok_recorded": 1}), "ORCID_WORKS_UNKNOWN_KEY"),
            (lambda e: e["bounds"].__setitem__("max_get_attempts", 3), "ORCID_WORKS_BAD_BOUNDS"),
            (lambda e: e["bounds"].__setitem__("min_seconds_between_request_starts", 5), "ORCID_WORKS_BAD_BOUNDS"),
            (lambda e: e["request"].__setitem__("credentials", True), "ORCID_WORKS_BAD_REQUEST"),
            (lambda e: e["cohort"].__setitem__("members", ["x"]), "ORCID_WORKS_BAD_COHORT"),
            (lambda e: e["er_policy"].__setitem__("label", "other-v1"), "ORCID_WORKS_BAD_ER_POLICY"),
            (lambda e: e.__setitem__("batch_state", "RUNNING"), "API_BATCH_BAD_STATE"),
            (lambda e: e.__setitem__("execution", {"date": "2026-11-06"}), "API_BATCH_BAD_STATE"),
            (lambda e: e.update(batch_state="ISSUED", note=vm.OW_NOTES["ISSUED"]), "API_BATCH_BAD_STATE"),
            (lambda e: e["execution"].__setitem__("consumed_state", "ISSUED"), "API_BATCH_BAD_STATE"),
            (lambda e: e.__setitem__("note", vm.OW_NOTES["ISSUED"]), "ORCID_WORKS_BAD_PROSE"),
            (lambda e: e.pop("batch_record"), "MISSING_FIELD"),
            (lambda e: e.__setitem__("source", "crossref"), "API_BATCH_BAD_PROVIDER"),
            (lambda e: e.__setitem__("dblp_derived", True), "API_BATCH_BAD_LABEL"),
            (lambda e: e.__setitem__("cache_dir", "datasets/cache/orcid/other/"), "BAD_PATH"),
            (lambda e: e.__setitem__("note", "PREPARED: no request has been made."), "ORCID_WORKS_BAD_PROSE"),
            (lambda e: e["statements"].append("An extra statement."), "ORCID_WORKS_BAD_PROSE"),
            (lambda e: e["statements"].__setitem__(0, "slot A returned 200 and slot B 404"), "ORCID_WORKS_PER_REQUEST_FIELD"),
            (lambda e: e["statements"].__setitem__(0, "the first request got HTTP 403"), "ORCID_WORKS_PER_REQUEST_FIELD"),
            (lambda e: e["statements"].__setitem__(0, "Slot B was skipped"), "ORCID_WORKS_PER_REQUEST_FIELD"),
            (lambda e: e["statements"].__setitem__(0, "the run took 3.2 s"), "ORCID_WORKS_TIME_IN_GIT"),
            (lambda e: e["statements"].__setitem__(0, "elapsed 2 Minutes"), "ORCID_WORKS_TIME_IN_GIT"),
            (lambda e: e["statements"].__setitem__(0, "prefix ABCDEF01234"), "ORCID_WORKS_HASH_NOT_ALLOWED"),
            (lambda e: e["statements"].__setitem__(0, "prefix abcdef01234"), "ORCID_WORKS_HASH_NOT_ALLOWED"),
        )
        for mutate, code in cases:
            with self.subTest(code=code):
                doc = support.real_manifest()
                mutate(_entry(doc))
                self.assertIn(code, _codes(doc))

    def test_executed_entry_holds_only_c4_items(self):
        doc = support.real_manifest()
        entry = _entry(doc)
        entry["batch_state"] = "EXECUTED"
        entry["execution"] = {"date": "2026-11-06", "consumed_state": "CONSUMED", "closure_note": vm.OW_CLOSURE_NOTE}
        entry["batch_record"] = {"path": entry["cache_dir"] + "batch-record.json", "sha256": "b" * 64}
        entry["deletion"] = {"date": "2026-12-01", "approver": "human", "batch_record_sha256": "b" * 64}
        entry["note"] = vm.OW_NOTES["EXECUTED"]
        self.assertEqual([], _codes(doc))
        for mutate, code in (
            (lambda e: e["execution"].__setitem__("get_attempts", 2), "ORCID_WORKS_PER_REQUEST_FIELD"),
            (lambda e: e["execution"].__setitem__("date", "2026-11-06T10:00:00Z"), "ORCID_WORKS_NOT_A_DATE"),
            (lambda e: e["execution"].__setitem__("closure_note", "G2-W closed"), "ORCID_WORKS_BAD_CLOSURE_NOTE"),
            (lambda e: e["batch_record"].__setitem__("body_sha256", "c" * 64), "MISSING_FIELD"),
            (lambda e: e["deletion"].__setitem__("batch_record_sha256", "d" * 64), "ORCID_WORKS_BAD_DELETION"),
            (lambda e: e.pop("execution"), "API_BATCH_EXECUTION_MISSING"),
            (lambda e: e.__setitem__("note", vm.OW_NOTES["PREPARED"]), "ORCID_WORKS_BAD_PROSE"),
            (lambda e: e["deletion"].__setitem__("approver", "human, 2 GETs, 1 stopped"), "MISSING_FIELD"),
        ):
            with self.subTest(code=code):
                changed = copy.deepcopy(doc)
                mutate(_entry(changed))
                self.assertIn(code, _codes(changed))

    # Human order 6: the fixed-vocabulary G2 closure status (D-G2, D-8; the disposition accepted in phase-4i/14).

    ACCEPTED_G2 = {"g2_w": "CLOSED_OBSERVED_SHAPE", "g2_r": "OPEN", "g2": "PARTIALLY_CLOSED"}

    def test_the_tracked_entry_records_the_accepted_g2_status(self):
        doc = support.real_manifest()
        self.assertEqual(self.ACCEPTED_G2, _entry(doc)["g2_status"])
        self.assertEqual([], _codes(doc))
        self.assertEqual({"g2_w", "g2_r", "g2"}, vm.OW_G2_KEYS)
        self.assertEqual(("OPEN", "CLOSED_OBSERVED_SHAPE"), vm.OW_G2_W_VALUES)
        self.assertEqual(("OPEN",), vm.OW_G2_R_VALUES, "this kind cannot close G2-R")
        self.assertEqual({("OPEN", "OPEN"): "OPEN", ("CLOSED_OBSERVED_SHAPE", "OPEN"): "PARTIALLY_CLOSED"}, vm.OW_G2_DERIVED)
        # The vocabulary passes the Git-surface scanners: none of it is a hash, result word, status code, slot or time.
        for word in set(vm.OW_G2_W_VALUES) | set(vm.OW_G2_R_VALUES) | set(vm.OW_G2_DERIVED.values()):
            for pattern in (vm.OW_HEX_RE, vm.OW_RESULT_WORDS, vm.OW_STATUS_RE, vm.OW_SLOT_PROSE_RE, vm.OW_TIME_RE, vm.ORCID_SHAPE_RE):
                self.assertIsNone(pattern.search(word), (word, pattern.pattern))
        self.assertIsNone(vm.OW_HASH_PATHS.search("api_capture_batches[2].g2_status.g2_w"), "no hash is allowed under g2_status")

    def test_the_all_open_g2_status_is_also_accepted(self):
        doc = support.real_manifest()
        _entry(doc)["g2_status"] = {"g2_w": "OPEN", "g2_r": "OPEN", "g2": "OPEN"}
        self.assertEqual([], _codes(doc))

    def test_rejects_an_invalid_g2_status(self):
        def g2(**changes):
            return lambda e: e["g2_status"].update(changes)

        cases = (
            ("g2_w unknown", g2(g2_w="CLOSED")),
            ("g2_w lower case", g2(g2_w="closed_observed_shape")),
            ("g2_w derived word", g2(g2_w="PARTIALLY_CLOSED")),
            ("g2_w empty", g2(g2_w="")),
            ("g2_r closed", g2(g2_r="CLOSED")),
            ("g2_r closed shape", g2(g2_r="CLOSED_OBSERVED_SHAPE")),
            ("g2_r closed with g2 closed", g2(g2_r="CLOSED", g2="CLOSED")),
            ("g2 unknown", g2(g2="CLOSED")),
            ("g2 inconsistent, w closed", g2(g2="OPEN")),
            ("g2 inconsistent, w open", g2(g2_w="OPEN")),
            ("missing g2", lambda e: e["g2_status"].pop("g2")),
            ("missing g2_r", lambda e: e["g2_status"].pop("g2_r")),
            ("extra key", g2(g2_note="x")),
            ("empty mapping", lambda e: e.__setitem__("g2_status", {})),
            ("string", lambda e: e.__setitem__("g2_status", "PARTIALLY_CLOSED")),
            ("list", lambda e: e.__setitem__("g2_status", ["CLOSED_OBSERVED_SHAPE", "OPEN", "PARTIALLY_CLOSED"])),
            ("null", lambda e: e.__setitem__("g2_status", None)),
            ("g2_w boolean", g2(g2_w=True)),
            ("g2_w list", g2(g2_w=["CLOSED_OBSERVED_SHAPE"])),
            ("g2_r integer", g2(g2_r=0)),
            ("g2 null", g2(g2=None)),
            ("absent on EXECUTED", lambda e: e.pop("g2_status")),
        )
        for label, mutate in cases:
            with self.subTest(label):
                doc = support.real_manifest()
                mutate(_entry(doc))
                self.assertIn("ORCID_WORKS_BAD_G2_STATUS", _codes(doc))

    def test_rejects_a_g2_status_on_an_issued_or_prepared_entry(self):
        for state in ("ISSUED", "PREPARED"):
            with self.subTest(state):
                doc = support.real_manifest()
                entry = _entry(doc)
                entry.update(batch_state=state, note=vm.OW_NOTES[state])
                for key in ("execution", "batch_record", "deletion"):
                    entry.pop(key, None)
                self.assertEqual(["ORCID_WORKS_BAD_G2_STATUS"], _codes(doc))
                entry.pop("g2_status")
                self.assertEqual([], _codes(doc), f"a {state} entry without g2_status is unchanged")

    def test_compatibility_g2_status_leaves_other_entries_kinds_and_readiness_unchanged(self):
        doc = support.real_manifest()
        readiness = {source: (r.state, r.modes) for source, r in vm.compute_readiness(doc).items()}
        changed = support.real_manifest()
        _entry(changed)["g2_status"] = {"g2_w": "OPEN", "g2_r": "OPEN", "g2": "OPEN"}
        self.assertEqual(readiness, {source: (r.state, r.modes) for source, r in vm.compute_readiness(changed).items()})
        # Every other existing entry still validates with no G2 status: without the works-pilot entry the manifest is clean.
        others = support.real_manifest()
        others[vm.API_BATCH_KEY] = [item for item in others[vm.API_BATCH_KEY] if item.get("batch_kind") != vm.OW_BATCH_KIND]
        # 4K-VAL-DSE-5: the orcid-works-anchor entry (ISSUED since 4K-ISSUE-DSE-7) is the third other entry; it too has no G2 status and
        # validates clean.
        # U4 A2 (work order 94): the openalex-venue-year entry (DRAFT, or ISSUED once the human issues it) is the fourth other
        # entry; it too validates clean. Work order 5A-DSE-A2-B2P: batch b2's openalex-venue-year entry (DRAFT) is the fifth.
        self.assertEqual([None, "crossref-doi-cohort", vm.OA_BATCH_KIND, vm.OVY_BATCH_KIND, vm.OVY_BATCH_KIND],
                         [item.get("batch_kind") for item in others[vm.API_BATCH_KEY]])
        self.assertTrue(all("g2_status" not in item for item in others[vm.API_BATCH_KEY]))
        self.assertEqual([], _codes(others))
        # Other kinds keep their own unknown-key rule: a g2_status there is unknown, never checked as a G2 status.
        for kind in (None, "crossref-doi-cohort"):
            with self.subTest(kind=kind):
                foreign = support.real_manifest()
                target = next(item for item in foreign[vm.API_BATCH_KEY] if item.get("batch_kind") == kind)
                target["g2_status"] = dict(self.ACCEPTED_G2)
                codes = _codes(foreign)
                self.assertIn("API_BATCH_UNKNOWN_KEY", codes)
                self.assertNotIn("ORCID_WORKS_BAD_G2_STATUS", codes)

    def test_preservation_orcid_lookup_second_request_unchanged(self):
        doc = support.real_manifest()
        second = copy.deepcopy(doc[vm.ORCID_LOOKUP_KEY][0])
        second["id"] = "orcid-csv-2026-11-05-b2"
        doc[vm.ORCID_LOOKUP_KEY].append(second)
        self.assertIn("ORCID_LOOKUP_SECOND_REQUEST", _codes(doc))
        doc = support.real_manifest()
        doc[vm.ORCID_LOOKUP_KEY][0]["execution"]["get_attempts"] = 2
        self.assertIn("ORCID_LOOKUP_SECOND_REQUEST", _codes(doc))

    def test_preservation_api_batch_orcid_requested_unchanged(self):
        doc = support.real_manifest()
        pilot = next(item for item in doc[vm.API_BATCH_KEY] if "batch_kind" not in item)
        pilot["orcid"]["planned_requests"] = 1
        self.assertIn("API_BATCH_ORCID_REQUESTED", _codes(doc))

    def test_preservation_the_orcid_works_entry_never_triggers_the_api_pilot_rules(self):
        self.assertNotIn("API_BATCH_ORCID_REQUESTED", _codes(support.real_manifest()))

    def test_dec3_records_the_route_selection_is_decided_batch_scope_only_and_stays_blocked(self):
        decision = support.real_manifest()["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", decision["status"])  # Phase 4K; clears nothing
        self.assertEqual("BLOCKED", decision["scoped_choice"]["access_state"])
        pilot = decision["scoped_choice"]["works_pilot"]
        self.assertIn("UNCONFIRMED", pilot["official_support"])
        self.assertTrue(pilot["authenticated"].startswith("No."))
        self.assertIn("D-1", pilot["scope_extension"])
        # 4I post-run (order 5): the batch is recorded EXECUTED and CONSUMED, with the G2 status per D-G2; readiness is unchanged.
        for text in (decision["statement"], pilot["batch"]):
            self.assertIn("EXECUTED and CONSUMED", text)
            self.assertIn("UTC retrieval date 2026-11-06", text)
            self.assertIn("n ≤ 2 retrieved records", text)
            self.assertIn("G2-R open", text)
            self.assertIn("G2 partially closed", text)
            self.assertNotIn("no cohort request has been sent", text)
            self.assertNotIn("batch is ISSUED", text)
        self.assertIn("no route becomes READY", pilot["effect_on_readiness"])

    def test_orcid_schema_rename(self):
        text = (support.REPO_ROOT / "datasets/schemas/orcid.md").read_text(encoding="utf-8")
        self.assertIn("| `ORCID_WORK_LISTED` | Provider-asserted listing", text)
        self.assertNotIn("| `ORCID_WORK_CONFIRMED` |", text)

    def test_no_orcid_shaped_literal_in_any_new_tracked_file(self):
        for rel in NEW_TRACKED_FILES:
            text = (support.REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIsNone(ORCID_SHAPE.search(text), rel)

    def test_policy_file_equals_the_coded_policy_and_pins_the_er_policy(self):
        policy, _ = cap.load_policy(support.REPO_ROOT)
        self.assertIsNone(policy["retention"])
        self.assertEqual(cap.ER_POLICY, policy["er_policy"])
        actual = (support.REPO_ROOT / cap.ER_POLICY["path"]).read_bytes()
        self.assertEqual(cap.ER_POLICY["sha256"], fin._sha256(actual))

    def test_tracked_order_is_issued_with_record_11_retention(self):
        order = vm.load_yaml_strict((support.REPO_ROOT / cap.ORDER_PATH).read_text(encoding="utf-8"))
        self.assertEqual("ISSUED", order["order_status"])
        self.assertEqual("human", order["issued_by"])
        retention = order["retention"]
        self.assertEqual([], cap.retention_problems(retention, support.REPO_ROOT))
        self.assertEqual(fx.DECISION_RECORD, retention["decision_record"]["path"])
        self.assertIn("2026-11-30 23:59 America/Chicago", retention["period"])
        self.assertIn("visibility change or deactivation", retention["deletion_trigger"])
        self.assertIn("no cleanup is authorized now", retention["deletion_trigger"])
        self.assertEqual("docs/agent-runs/phase-04/phase-4i/10-order-4.txt", order["issuance"]["human_order"]["path"])

    def test_the_tracked_package_plans_a_refusal_because_the_batch_is_executed(self):
        """Offline gates only (evaluate_gates reads tracked files, never the cache): the one remaining reason is the used batch."""
        gates = cap.evaluate_gates(support.REPO_ROOT, support.SCRIPTS_DIR / "capture_orcid_works_pilot.py")
        self.assertEqual([EXECUTED_REASON], gates["reasons"])
        self.assertEqual("EXECUTED", _entry(support.real_manifest())["batch_state"])


if __name__ == "__main__":
    unittest.main()
