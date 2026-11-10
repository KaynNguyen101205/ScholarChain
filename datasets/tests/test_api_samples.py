"""Phase 3H stage B: the exporter of minimized API samples, and the validator rules for the registered samples.

The exporter tests use small STAND-IN batch directories built in a temp dir with invented DOIs and names. They never
read datasets/cache. The validator tests read only the tracked manifest and the tracked sample files.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import hashlib
import importlib.util
import io
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import real_manifest, samples, validate

import capture_api_pilot as cap
import export_api_pilot_samples as exp

REPO = support.REPO_ROOT
BATCH = exp.BATCH_ID
OA_PATH = "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
OA_SIDE = "datasets/samples/api-pilot/openalex/openalex-works.minimized.meta.json"
CR_PATH = "datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl"
CR_SIDE = "datasets/samples/api-pilot/crossref/crossref-works.minimized.meta.json"
STAND_IN_DOIS = ["10.9999/stand-in.1", "10.9999/stand-in.2", "10.9999/stand-in.3"]


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


# ---------------------------------------------------------------------------------------------
# Stand-in batch directory
# ---------------------------------------------------------------------------------------------


def openalex_doc(doi, orcid=None, extra=None):
    doc = {
        "id": "https://openalex.org/W0000000001",
        "doi": "https://doi.org/" + doi.lower(),
        "title": "Stand-in title é",
        "display_name": "Stand-in title é",
        "type": "article",
        "publication_year": 2020,
        "publication_date": "2020-01-01",
        "ids": {"openalex": "https://openalex.org/W0000000001"},
        "authorships": [
            {"author_position": "first", "author": {"id": "https://openalex.org/A1", "display_name": "Stand In", "orcid": orcid}}
        ],
        "primary_location": {"license": None, "version": "publishedVersion"},
        "primary_topic": None,
        "topics": [],
        "biblio": {"volume": None},
        "created_date": "2020-01-01T00:00:00",
        "updated_date": "2026-10-01T00:00:00.000001",
    }
    if extra:
        doc.update(extra)
    return doc


def crossref_doc(doi, extra=None):
    item = {"indexed": {"date-parts": [[2026, 1, 1]]}, "publisher": "Stand-in Press", "DOI": doi, "type": "journal-article", "title": ["Stand-in"]}
    if extra:
        item.update(extra)
    return {
        "status": "ok",
        "message-type": "work-list",
        "message-version": "1.0.0",
        "message": {"facets": {}, "total-results": 1, "items": [item], "items-per-page": 1, "query": {"start-index": 0, "search-terms": None}},
    }


class StandInRepo:
    """A temp repository root holding capture-config stand-ins and one consumed batch directory."""

    def __init__(self, openalex_dois=None, crossref_dois=None, mutate_doc=None):
        self.tmp = tempfile.mkdtemp()
        self.root = Path(self.tmp)
        self.openalex_dois = STAND_IN_DOIS[:2] if openalex_dois is None else openalex_dois
        self.crossref_dois = STAND_IN_DOIS[:1] if crossref_dois is None else crossref_dois
        for rel, text in (
            (exp.SCRIPT_PATH, "stand-in capture script\n"),
            (exp.TRANSPORT_PATH, "stand-in transport\n"),
            (exp.POLICY_PATH, '{"stand_in": true}\n'),
            (exp.ORDER_PATH, "order_status: ISSUED\n"),
        ):
            target = self.root / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text, encoding="utf-8")
        self.batch_dir = self.root / exp.CACHE_ROOT / BATCH
        self.batch_dir.mkdir(parents=True)
        self.mutate_doc = mutate_doc or {}
        self.build()

    def cleanup(self):
        shutil.rmtree(self.tmp, True)

    def file_sha(self, rel):
        return sha((self.root / rel).read_bytes())

    def build(self):
        requests, bodies, seq = [], [], 0
        allowlist = list(dict.fromkeys(self.openalex_dois + self.crossref_dois + STAND_IN_DOIS))
        for provider, dois in (("openalex", self.openalex_dois), ("crossref", self.crossref_dois)):
            for number, doi in enumerate(dois, start=1):
                seq += 1
                if provider == "openalex":
                    doc = openalex_doc(doi, orcid="https://orcid.org/0000-0000-0000-0001" if number == 1 else None)
                else:
                    doc = crossref_doc(doi)
                doc = self.mutate_doc.get((provider, number), lambda d: d)(doc)
                body = (json.dumps(doc, ensure_ascii=False) + "\n").encode("utf-8")
                name = f"{seq:02d}-{provider}.body"
                (self.batch_dir / name).write_bytes(body)
                orcids = [doc["authorships"][0]["author"]["orcid"]] if provider == "openalex" and number == 1 else []
                requests.append(
                    {
                        "acquisitionMode": "LIVE_API",
                        "attempted": True,
                        "bodyFile": name,
                        "bodyRead": True,
                        "bodyStored": True,
                        "captureBatchId": BATCH,
                        "httpStatus": 200,
                        "linkageObservation": {"authorOrcidStrings": orcids, "doiEqualsRequest": True, "returnedDoi": doi},
                        "outcome": "OK_RECORDED",
                        "provider": provider,
                        "rawBodyByteLength": len(body),
                        "rawBodySha256": sha(body),
                        "requestDoi": doi,
                        "requestParams": {"select": ",".join(exp.SELECTS[provider])},
                        "responseHeaders": {"x-rate-limit-limit": "1", "x-rate-limit-interval": "1s"} if provider == "crossref" else {"x-ratelimit-limit": "1000"},
                        "retrievedAt": f"2026-11-02T10:00:{seq:02d}Z",
                        "seq": seq,
                        "sourceUpdated": {},
                        "url": f"https://stand-in.invalid/{doi}",
                    }
                )
                bodies.append({"file": name, "bytes": len(body), "sha256": sha(body)})
        seq += 1
        requests.append(
            {
                "acquisitionMode": "LIVE_API", "attempted": True, "bodyFile": None, "bodyRead": False, "bodyStored": False,
                "captureBatchId": BATCH, "httpStatus": 429, "outcome": "HTTP_429", "provider": "crossref",
                "rawBodyByteLength": None, "rawBodySha256": None, "requestDoi": STAND_IN_DOIS[2],
                "requestParams": {"select": ",".join(exp.SELECTS["crossref"])}, "responseHeaders": {"content-length": "0"},
                "retrievedAt": f"2026-11-02T10:00:{seq:02d}Z", "seq": seq, "url": "https://stand-in.invalid/429",
            }
        )
        jsonl = "".join(json.dumps(item, sort_keys=True) + "\n" for item in requests).encode("utf-8")
        (self.batch_dir / "requests.jsonl").write_bytes(jsonl)
        record = {
            "recordType": "api-pilot-batch-record-v1",
            "captureBatchId": BATCH,
            "orderId": exp.ORDER_ID,
            "status": "COMPLETE",
            "failure": None,
            "allowlist": allowlist,
            "scriptSha256": self.file_sha(exp.SCRIPT_PATH),
            "transportModuleSha256": self.file_sha(exp.TRANSPORT_PATH),
            "policySha256": self.file_sha(exp.POLICY_PATH),
            "workOrder": {"path": exp.WORK_ORDER_PATH, "sha256": "c" * 64},
            "requestHeadersSent": {"Accept": "application/json"},
            "requestsJsonl": {"file": "requests.jsonl", "sha256": sha(jsonl), "lines": len(requests)},
            "bodyFiles": bodies,
        }
        raw = (json.dumps(record, indent=2, sort_keys=True) + "\n").encode("utf-8")
        (self.batch_dir / "batch-record.json").write_bytes(raw)
        self.record_sha = sha(raw)

    def export(self, **kwargs):
        kwargs.setdefault("expected_record_sha256", self.record_sha)
        return exp.export_samples(self.root, **kwargs)

    def refuses(self, test, fragment=""):
        with test.assertRaises(exp.Refusal) as caught:
            self.export()
        test.assertIn(fragment, str(caught.exception))
        test.assertFalse((self.root / "datasets" / "samples").exists(), "a refusal must write nothing")


class ExporterCase(unittest.TestCase):
    def make(self, **kwargs):
        repo = StandInRepo(**kwargs)
        self.addCleanup(repo.cleanup)
        return repo


# ---------------------------------------------------------------------------------------------
# Defaults and constants
# ---------------------------------------------------------------------------------------------


class ExporterDefaults(ExporterCase):
    def test_the_default_invocation_prints_a_plan_and_touches_nothing(self):
        repo = self.make()
        out = io.StringIO()
        with mock.patch.object(exp, "export_samples", side_effect=AssertionError("must not export")) as export:
            self.assertEqual(exp.EXIT_OK, exp.main([], repo_root=repo.root, out=out))
        export.assert_not_called()
        self.assertIn("does nothing", out.getvalue())
        self.assertFalse((repo.root / "datasets" / "samples").exists())

    def test_the_default_invocation_reads_no_file(self):
        with mock.patch.object(Path, "read_bytes", side_effect=AssertionError("read")), mock.patch.object(
            Path, "read_text", side_effect=AssertionError("read")
        ), mock.patch("builtins.open", side_effect=AssertionError("open")):
            self.assertEqual(exp.EXIT_OK, exp.main([], out=io.StringIO()))

    def test_an_abbreviated_flag_is_not_a_way_in(self):
        repo = self.make()
        with mock.patch.object(exp, "export_samples", side_effect=AssertionError("must not export")):
            with mock.patch("sys.stderr", new=io.StringIO()):
                self.assertEqual(exp.EXIT_USAGE, exp.main(["--exp"], repo_root=repo.root, out=io.StringIO()))

    def test_export_flag_refuses_without_a_batch(self):
        empty = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, empty, True)
        out = io.StringIO()
        self.assertEqual(exp.EXIT_REFUSED, exp.main(["--export"], repo_root=Path(empty), out=out))
        self.assertIn("REFUSED", out.getvalue())
        self.assertFalse((Path(empty) / "datasets" / "samples").exists())

    def test_the_constants_repeat_the_capture_script(self):
        self.assertEqual(cap.BATCH_ID, exp.BATCH_ID)
        self.assertEqual(cap.ORDER_ID, exp.ORDER_ID)
        self.assertEqual(cap.POLICY_PATH, exp.POLICY_PATH)
        self.assertEqual(cap.ORDER_PATH, exp.ORDER_PATH)
        self.assertEqual(cap.WORK_ORDER_PATH, exp.WORK_ORDER_PATH)
        self.assertEqual(cap.OPENALEX_SELECT, exp.SELECTS["openalex"])
        self.assertEqual(cap.CROSSREF_SELECT, exp.SELECTS["crossref"])
        self.assertEqual(cap.TEMPLATES, exp.TEMPLATES)
        self.assertEqual(set(cap.FORBIDDEN_RESPONSE_KEYS), set(exp.FORBIDDEN_ANYWHERE))
        self.assertEqual(set(cap.FORBIDDEN_REQUEST_NAMES), set(exp.FORBIDDEN_TOP))
        self.assertEqual(5, exp.MAX_RECORDS)
        self.assertEqual(128 * 1024, exp.MAX_PROVIDER_BYTES)

    def test_the_validator_repeats_the_exporter_limits_and_forbidden_names(self):
        vm = support.vm
        self.assertEqual(exp.MAX_RECORDS, vm.API_SAMPLE_MAX_RECORDS)
        self.assertEqual(exp.MAX_PROVIDER_BYTES, vm.API_SAMPLE_MAX_BYTES)
        self.assertEqual(set(exp.FORBIDDEN_ANYWHERE), set(vm.API_SAMPLE_FORBIDDEN_ANYWHERE))
        self.assertEqual(set(exp.FORBIDDEN_TOP), set(vm.API_SAMPLE_FORBIDDEN_TOP))
        self.assertEqual(exp.LABEL, vm.API_SAMPLE_LABEL)
        self.assertEqual(exp.SIDECAR_SCHEMA, vm.API_SAMPLE_SIDECAR_SCHEMA)


# ---------------------------------------------------------------------------------------------
# Export and minimization
# ---------------------------------------------------------------------------------------------


class ExportAndMinimization(ExporterCase):
    def test_the_export_writes_two_files_per_provider_and_nothing_else(self):
        repo = self.make()
        written = repo.export()
        self.assertEqual({OA_PATH, OA_SIDE, CR_PATH, CR_SIDE}, set(written))
        found = {p.relative_to(repo.root).as_posix() for p in (repo.root / "datasets" / "samples").rglob("*") if p.is_file()}
        self.assertEqual(set(written), found)
        for rel, (digest, size) in written.items():
            data = (repo.root / rel).read_bytes()
            self.assertEqual((sha(data), str(len(data))), (digest, size))

    def test_openalex_records_are_kept_exactly_as_returned(self):
        repo = self.make()
        repo.export()
        lines = (repo.root / OA_PATH).read_bytes().decode("utf-8").split("\n")
        self.assertEqual("", lines.pop())
        self.assertEqual(2, len(lines))
        for line, doi in zip(lines, STAND_IN_DOIS):
            body = json.loads((repo.batch_dir / ("01-openalex.body" if doi == STAND_IN_DOIS[0] else "02-openalex.body")).read_text(encoding="utf-8"))
            self.assertEqual(body, json.loads(line))
            self.assertEqual(list(body), list(json.loads(line)), "source key order is kept")
            self.assertEqual(line, json.dumps(body, ensure_ascii=False, separators=(",", ":")))
        self.assertIn("é", lines[0], "non-ASCII text is kept, not escaped")

    def test_crossref_keeps_only_the_item_and_drops_the_envelope(self):
        repo = self.make()
        repo.export()
        line = (repo.root / CR_PATH).read_text(encoding="utf-8").strip()
        item = json.loads(line)
        body = json.loads((repo.batch_dir / "03-crossref.body").read_text(encoding="utf-8"))
        self.assertEqual(body["message"]["items"][0], item)
        for dropped in ("status", "message-type", "message-version", "message", "facets", "query", "total-results"):
            self.assertNotIn(dropped, item)
        sidecar = json.loads((repo.root / CR_SIDE).read_text(encoding="utf-8"))
        observed = sidecar["observed_response"]
        self.assertEqual("ok", observed["status"])
        self.assertEqual("work-list", observed["message-type"])
        self.assertEqual("1.0.0", observed["message-version"])
        self.assertEqual(1, observed["total-results"])
        self.assertEqual(sorted(item), observed["item_keys"])

    def test_nothing_is_added_to_a_record(self):
        repo = self.make()
        repo.export()
        for rel, select in ((OA_PATH, exp.SELECTS["openalex"]), (CR_PATH, exp.SELECTS["crossref"])):
            for line in (repo.root / rel).read_text(encoding="utf-8").splitlines():
                self.assertTrue(set(json.loads(line)) <= set(select))

    def test_orcid_strings_are_kept_verbatim_and_labelled_as_assertions(self):
        repo = self.make()
        repo.export()
        sidecar = json.loads((repo.root / OA_SIDE).read_text(encoding="utf-8"))
        first = sidecar["records"][0]
        self.assertEqual(["https://orcid.org/0000-0000-0000-0001"], first["author_orcid_strings_asserted_by_source"])
        self.assertEqual("source assertion, not ORCID evidence", sidecar["minimization"]["orcid_label"])
        self.assertIn("https://orcid.org/0000-0000-0000-0001", (repo.root / OA_PATH).read_text(encoding="utf-8"))

    def test_the_sidecar_traces_each_record_to_the_ignored_cache_body(self):
        repo = self.make()
        repo.export()
        sidecar = json.loads((repo.root / OA_SIDE).read_text(encoding="utf-8"))
        self.assertEqual("REAL_API_PILOT_MINIMIZED_SAMPLE", sidecar["label"])
        self.assertEqual("REAL_SOURCE_SAMPLE", sidecar["classification"])
        self.assertEqual("LIVE_API", sidecar["acquisition_mode"])
        self.assertEqual(BATCH, sidecar["capture_batch_id"])
        self.assertIs(False, sidecar["dblp_derived"])
        self.assertIs(False, sidecar["synthetic"])
        captured = sidecar["captured_with"]
        self.assertEqual(repo.file_sha(exp.ORDER_PATH), captured["order_sha256"])
        self.assertEqual(repo.file_sha(exp.POLICY_PATH), captured["policy_sha256"])
        self.assertEqual(repo.file_sha(exp.SCRIPT_PATH), captured["script_sha256"])
        self.assertEqual(repo.file_sha(exp.TRANSPORT_PATH), captured["transport_sha256"])
        self.assertEqual(repo.record_sha, captured["batch_record_sha256"])
        for index, entry in enumerate(sidecar["records"], start=1):
            body = (repo.batch_dir / f"{index:02d}-openalex.body").read_bytes()
            self.assertEqual(sha(body), entry["raw_body_sha256"])
            self.assertEqual(len(body), entry["raw_body_byte_length"])
            self.assertEqual(200, entry["http_status"])
            self.assertEqual(STAND_IN_DOIS[index - 1], entry["request_doi"])
            self.assertTrue(entry["doi_equals_request"])
            self.assertEqual(f"2026-11-02T10:00:{index:02d}Z", entry["retrieved_at"])
        self.assertEqual(sha(b"".join((line + "\n").encode("utf-8") for line in (repo.root / OA_PATH).read_text(encoding="utf-8").splitlines())), sidecar["sample"]["sha256"])

    def test_the_sidecar_states_the_required_statements(self):
        repo = self.make()
        repo.export()
        text = " ".join(json.loads((repo.root / OA_SIDE).read_text(encoding="utf-8"))["statements"])
        for fragment in (
            "Live API capture, NOT a bulk release",
            "No release or provider-snapshot attribution",
            "NOT DBLP-derived",
            "source-record linkage observation only",
            "not an evaluated researcher-identity decision",
            "Not representative",
        ):
            self.assertIn(fragment, text)

    def test_the_crossref_sidecar_states_the_partial_coverage_and_the_429(self):
        repo = self.make()
        repo.export()
        sidecar = json.loads((repo.root / CR_SIDE).read_text(encoding="utf-8"))
        coverage = sidecar["coverage"]
        self.assertEqual(1, coverage["records_in_sample"])
        self.assertEqual(2, coverage["requests_planned"])
        self.assertEqual("HTTP_429", coverage["not_covered"][0]["outcome"])
        text = " ".join(sidecar["statements"])
        self.assertIn("covers only 1 of 3 allowlisted DOIs", text)
        self.assertIn("HTTP_429", text)
        self.assertIn("x-rate-limit-limit 1", text)
        self.assertIn("x-rate-limit-interval 1s", text)

    def test_the_license_basis_is_recorded_per_provider(self):
        repo = self.make()
        repo.export()
        oa = json.loads((repo.root / OA_SIDE).read_text(encoding="utf-8"))
        cr = json.loads((repo.root / CR_SIDE).read_text(encoding="utf-8"))
        self.assertEqual("CC0-1.0", oa["license"]["spdx"])
        self.assertEqual("NOASSERTION", cr["license"]["spdx"])
        self.assertIn("abstracts", cr["license"]["basis"][0]["quote"])
        self.assertTrue(all("origin" in item for item in oa["license"]["basis"] + cr["license"]["basis"]))
        self.assertIn("Abstracts are not included", cr["attribution"])

    def test_a_second_run_refuses_and_changes_nothing(self):
        repo = self.make()
        written = repo.export()
        before = {rel: (repo.root / rel).read_bytes() for rel in written}
        with self.assertRaises(exp.Refusal) as caught:
            repo.export()
        self.assertIn("already exists", str(caught.exception))
        self.assertEqual(before, {rel: (repo.root / rel).read_bytes() for rel in written})

    def test_the_export_is_deterministic(self):
        first, second = self.make(), self.make()
        self.assertEqual(first.export(), second.export())

    def test_the_batch_directory_is_not_modified(self):
        repo = self.make()
        before = {p.name: p.read_bytes() for p in repo.batch_dir.iterdir()}
        repo.export()
        self.assertEqual(before, {p.name: p.read_bytes() for p in repo.batch_dir.iterdir()})


# ---------------------------------------------------------------------------------------------
# Refusals
# ---------------------------------------------------------------------------------------------


class ExporterRefusals(ExporterCase):
    def test_a_body_whose_hash_differs_is_refused(self):
        repo = self.make()
        body = repo.batch_dir / "01-openalex.body"
        body.write_bytes(body.read_bytes() + b" ")
        repo.refuses(self, "differs")

    def test_a_body_with_the_right_hash_but_a_wrong_length_in_requests_is_refused(self):
        repo = self.make()
        lines = (repo.batch_dir / "requests.jsonl").read_text(encoding="utf-8").splitlines()
        first = json.loads(lines[0])
        first["rawBodyByteLength"] += 1
        lines[0] = json.dumps(first, sort_keys=True)
        data = ("\n".join(lines) + "\n").encode("utf-8")
        (repo.batch_dir / "requests.jsonl").write_bytes(data)
        record = json.loads((repo.batch_dir / "batch-record.json").read_text(encoding="utf-8"))
        record["requestsJsonl"]["sha256"] = sha(data)
        raw = (json.dumps(record, indent=2, sort_keys=True) + "\n").encode("utf-8")
        (repo.batch_dir / "batch-record.json").write_bytes(raw)
        repo.record_sha = sha(raw)
        repo.refuses(self, "length differs")

    def test_a_requests_file_that_differs_from_the_record_is_refused(self):
        repo = self.make()
        with open(repo.batch_dir / "requests.jsonl", "ab") as handle:
            handle.write(b"{}\n")
        repo.refuses(self, "requests.jsonl differs")

    def test_a_record_that_is_not_the_expected_one_is_refused(self):
        repo = self.make()
        with self.assertRaises(exp.Refusal) as caught:
            exp.export_samples(repo.root, expected_record_sha256="0" * 64)
        self.assertIn("not the expected one", str(caught.exception))
        self.assertFalse((repo.root / "datasets" / "samples").exists())

    def test_the_pinned_record_hash_is_the_default(self):
        repo = self.make()
        with self.assertRaises(exp.Refusal) as caught:
            exp.export_samples(repo.root)
        self.assertIn("not the expected one", str(caught.exception))
        self.assertEqual("b9d5e19b3f9c31790bbf246ec4e21c84b399c9d77fc5b4b4bf0d22ca88fd4abb", exp.EXPECTED_RECORD_SHA256)

    def test_a_wrong_batch_is_refused(self):
        for field, value in (
            ("captureBatchId", "api-pilot-2099-01-01-b9"),
            ("orderId", "another-order"),
            ("status", "FAILED_INTERNAL"),
            ("recordType", "something-else"),
            ("failure", {"reason": "x"}),
        ):
            with self.subTest(field=field):
                repo = self.make()
                path = repo.batch_dir / "batch-record.json"
                record = json.loads(path.read_text(encoding="utf-8"))
                record[field] = value
                raw = (json.dumps(record, indent=2, sort_keys=True) + "\n").encode("utf-8")
                path.write_bytes(raw)
                repo.record_sha = sha(raw)
                repo.refuses(self)

    def test_a_missing_batch_directory_is_refused(self):
        repo = self.make()
        shutil.rmtree(repo.batch_dir)
        repo.refuses(self, "no consumed batch")

    def test_a_changed_capture_file_is_refused(self):
        for rel in (exp.SCRIPT_PATH, exp.TRANSPORT_PATH, exp.POLICY_PATH):
            with self.subTest(rel=rel):
                repo = self.make()
                (repo.root / rel).write_text("changed after the capture\n", encoding="utf-8")
                repo.refuses(self, "differs from the hash")

    def test_an_unnamed_file_in_the_batch_directory_is_refused(self):
        repo = self.make()
        (repo.batch_dir / "extra.txt").write_text("x", encoding="utf-8")
        repo.refuses(self, "does not name")

    def test_an_existing_output_file_is_refused_and_nothing_is_overwritten(self):
        repo = self.make()
        target = repo.root / CR_SIDE
        target.parent.mkdir(parents=True)
        target.write_text("keep me", encoding="utf-8")
        with self.assertRaises(exp.Refusal) as caught:
            repo.export()
        self.assertIn("already exists", str(caught.exception))
        self.assertEqual("keep me", target.read_text(encoding="utf-8"))
        self.assertFalse((repo.root / OA_PATH).exists(), "no output is written when any output exists")

    def test_more_than_five_records_is_refused(self):
        dois = [f"10.9999/stand-in.{n}" for n in range(1, 7)]
        repo = self.make(openalex_dois=dois, crossref_dois=dois[:1])
        repo.refuses(self, "over the limit 5")

    def test_exactly_five_records_pass(self):
        dois = [f"10.9999/stand-in.{n}" for n in range(1, 6)]
        repo = self.make(openalex_dois=dois, crossref_dois=dois[:1])
        written = repo.export()
        self.assertEqual(5, (repo.root / OA_PATH).read_text(encoding="utf-8").count("\n"))
        self.assertEqual(4, len(written))

    def test_a_byte_limit_breach_is_refused(self):
        repo = self.make()
        with mock.patch.object(exp, "MAX_PROVIDER_BYTES", 100):
            repo.refuses(self, "bytes, over the limit 100")

    def test_a_forbidden_field_anywhere_is_refused(self):
        for provider, key in (("openalex", "abstract_inverted_index"), ("openalex", "referenced_works"), ("crossref", "abstract"), ("crossref", "reference")):
            with self.subTest(provider=provider, key=key):
                if provider == "openalex":
                    mutate = {("openalex", 1): lambda d, key=key: d.update(**{key: []}) or d}
                else:
                    mutate = {("crossref", 1): lambda d, key=key: d["message"]["items"][0].update(**{key: "x"}) or d}
                repo = self.make(mutate_doc=mutate)
                repo.refuses(self, "forbidden field")

    def test_a_forbidden_field_nested_deep_is_refused(self):
        mutate = {("openalex", 2): lambda d: d["authorships"][0]["author"].update(abstract="nested") or d}
        repo = self.make(mutate_doc=mutate)
        repo.refuses(self, "forbidden field")

    def test_a_forbidden_top_level_name_is_refused_but_a_nested_license_is_not(self):
        repo = self.make(mutate_doc={("openalex", 1): lambda d: d.update(license="cc-by") or d})
        repo.refuses(self, "forbidden field")
        ok = self.make()
        ok.export()  # the stand-in primary_location already carries a nested "license" key

    def test_a_top_level_key_outside_the_select_list_is_refused(self):
        repo = self.make(mutate_doc={("openalex", 1): lambda d: d.update(cited_by_count=3) or d})
        repo.refuses(self, "outside the select list")
        repo = self.make(mutate_doc={("crossref", 1): lambda d: d["message"]["items"][0].update(score=1.0) or d})
        repo.refuses(self, "outside the select list")

    def test_a_returned_doi_that_is_not_the_requested_doi_is_refused(self):
        repo = self.make(mutate_doc={("openalex", 1): lambda d: d.update(doi="https://doi.org/10.9999/other") or d})
        repo.refuses(self, "returned DOI")

    def test_a_request_with_another_select_list_is_refused(self):
        repo = self.make()
        path = repo.batch_dir / "requests.jsonl"
        lines = path.read_text(encoding="utf-8").splitlines()
        first = json.loads(lines[0])
        first["requestParams"]["select"] += ",abstract_inverted_index"
        lines[0] = json.dumps(first, sort_keys=True)
        data = ("\n".join(lines) + "\n").encode("utf-8")
        path.write_bytes(data)
        record_path = repo.batch_dir / "batch-record.json"
        record = json.loads(record_path.read_text(encoding="utf-8"))
        record["requestsJsonl"]["sha256"] = sha(data)
        raw = (json.dumps(record, indent=2, sort_keys=True) + "\n").encode("utf-8")
        record_path.write_bytes(raw)
        repo.record_sha = sha(raw)
        repo.refuses(self, "select list")

    def test_a_doi_outside_the_allowlist_is_refused(self):
        repo = self.make()
        path = repo.batch_dir / "batch-record.json"
        record = json.loads(path.read_text(encoding="utf-8"))
        record["allowlist"] = ["10.9999/not-these"]
        raw = (json.dumps(record, indent=2, sort_keys=True) + "\n").encode("utf-8")
        path.write_bytes(raw)
        repo.record_sha = sha(raw)
        repo.refuses(self, "allowlist")

    def test_a_linkage_observation_that_disagrees_with_the_body_is_refused(self):
        repo = self.make()
        path = repo.batch_dir / "requests.jsonl"
        lines = path.read_text(encoding="utf-8").splitlines()
        first = json.loads(lines[0])
        first["linkageObservation"]["authorOrcidStrings"] = ["https://orcid.org/0000-0000-0000-0002"]
        lines[0] = json.dumps(first, sort_keys=True)
        data = ("\n".join(lines) + "\n").encode("utf-8")
        path.write_bytes(data)
        record_path = repo.batch_dir / "batch-record.json"
        record = json.loads(record_path.read_text(encoding="utf-8"))
        record["requestsJsonl"]["sha256"] = sha(data)
        raw = (json.dumps(record, indent=2, sort_keys=True) + "\n").encode("utf-8")
        record_path.write_bytes(raw)
        repo.record_sha = sha(raw)
        repo.refuses(self, "disagrees")

    def test_a_linked_body_is_refused(self):
        repo = self.make()
        target = repo.batch_dir / "01-openalex.body"
        data = target.read_bytes()
        outside = repo.root / "outside.body"
        outside.write_bytes(data)
        target.unlink()
        target.symlink_to(outside)
        repo.refuses(self, "not a regular file")


# ---------------------------------------------------------------------------------------------
# Validator: the registered samples and their rejections
# ---------------------------------------------------------------------------------------------


def _entry(doc, source):
    return [item for item in doc["real_samples"] if item.get("sample_kind") == support.vm.API_SAMPLE_KIND and item["source"] == source][0]


def _batch(doc):
    return doc["api_capture_batches"][0]


def _codes(doc, sample_map=None):
    return validate(doc, sample_map).codes


def _retarget(doc, sample_map, source, content):
    """Replace a sample's bytes and keep the manifest hash and size consistent, so only the rule under test fires."""
    entry = _entry(doc, source)
    updated = dict(sample_map)
    updated[entry["path"]] = content
    entry["provenance"]["sample_sha256"] = sha(content)
    entry["provenance"]["sample_bytes"] = len(content)
    return updated


def _resync_sidecar(doc, sample_map, source, mutate):
    """Rewrite a sidecar through `mutate` and keep its manifest hash, so only the rule under test fires."""
    entry = _entry(doc, source)
    sidecar = json.loads(sample_map[entry["sidecar_path"]].decode("utf-8"))
    mutate(sidecar)
    raw = (json.dumps(sidecar, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8")
    updated = dict(sample_map)
    updated[entry["sidecar_path"]] = raw
    entry["provenance"]["sidecar_sha256"] = sha(raw)
    return updated


class RegisteredApiSamples(unittest.TestCase):
    def test_the_tracked_state_validates_with_both_samples_registered(self):
        result = validate(real_manifest())
        self.assertEqual([], [str(issue) for issue in result.issues])
        self.assertTrue(result.structural_pass)

    def test_both_samples_are_real_live_api_and_distinct_from_fixtures_and_the_dblp_subset(self):
        doc = real_manifest()
        kinds = [item.get("sample_kind") for item in doc["real_samples"]]
        self.assertEqual(1, kinds.count("BOUNDED_SOURCE_ORDER_PREFIX_SAMPLE"))
        self.assertEqual(2, kinds.count(support.vm.API_SAMPLE_KIND))
        fixture_paths = {item["path"] for item in doc["synthetic_fixtures"]}
        for source, path in (("openalex", OA_PATH), ("crossref", CR_PATH)):
            entry = _entry(doc, source)
            self.assertEqual(path, entry["path"])
            self.assertNotIn(path, fixture_paths)
            self.assertEqual("REAL_SOURCE_SAMPLE", entry["classification"])
            self.assertEqual("LIVE_API", entry["acquisition_mode"])
            self.assertEqual("REAL_API_PILOT_MINIMIZED_SAMPLE", entry["label"])
            for flag in ("synthetic", "representative", "counts_as_real_linkage", "counts_as_acquisition_traffic", "dblp_derived"):
                self.assertIs(False, entry[flag], flag)
            self.assertNotIn("source_artifact_id", entry["provenance"])
        self.assertTrue(all(item["counts_as_real_linkage"] is False for item in doc["synthetic_fixtures"]))

    def test_the_counts_and_limits_match_the_files(self):
        doc = real_manifest()
        sample_map = samples()
        for source, path, side, count in (("openalex", OA_PATH, OA_SIDE, 5), ("crossref", CR_PATH, CR_SIDE, 1)):
            entry = _entry(doc, source)
            provenance = entry["provenance"]
            data = sample_map[path]
            self.assertEqual(count, provenance["sample_records"])
            self.assertEqual(count, len([line for line in data.decode("utf-8").split("\n") if line]))
            self.assertEqual(sha(data), provenance["sample_sha256"])
            self.assertEqual(len(data), provenance["sample_bytes"])
            self.assertEqual(sha(sample_map[side]), provenance["sidecar_sha256"])
            self.assertLessEqual(len(data) + len(sample_map[side]), 128 * 1024)
            self.assertEqual(count, len(provenance["records"]))

    def test_the_manifest_agrees_with_the_sidecars(self):
        doc = real_manifest()
        sample_map = samples()
        for source, side in (("openalex", OA_SIDE), ("crossref", CR_SIDE)):
            sidecar = json.loads(sample_map[side])
            provenance = _entry(doc, source)["provenance"]
            self.assertEqual(provenance["attribution"], sidecar["attribution"])
            self.assertEqual(provenance["license_spdx"], sidecar["license"]["spdx"])
            self.assertEqual(provenance["capture_batch_id"], sidecar["capture_batch_id"])
            self.assertEqual([r["raw_body_sha256"] for r in provenance["records"]], [r["raw_body_sha256"] for r in sidecar["records"]])

    def test_the_sample_files_hold_no_forbidden_field_and_no_release_key(self):
        sample_map = samples()
        vm = support.vm
        for path in (OA_PATH, CR_PATH):
            for line in sample_map[path].decode("utf-8").splitlines():
                found, releases = set(), set()
                checker = vm._Checker({}, {}, lambda _: True)
                checker.api_walk_keys(json.loads(line), found, releases)
                self.assertEqual((set(), set()), (found, releases), path)
                exp._walk_forbidden(json.loads(line), found)
                self.assertEqual(set(), found, path)

    def test_crossref_covers_one_of_five_and_says_why(self):
        doc = real_manifest()
        coverage = _entry(doc, "crossref")["provenance"]["coverage"]
        self.assertEqual({"allowlisted_dois": 5, "records_in_sample": 1}, {k: coverage[k] for k in ("allowlisted_dois", "records_in_sample")})
        text = json.dumps(coverage) + " ".join(json.loads(samples()[CR_SIDE])["statements"])
        self.assertIn("429", text)
        self.assertIn("1s", text)

    def test_the_batch_is_executed_consumed_and_changes_no_stage_limit_or_readiness(self):
        doc = real_manifest()
        batch = _batch(doc)
        self.assertEqual("EXECUTED", batch["batch_state"])
        self.assertEqual("CONSUMED", batch["execution"]["consumed_state"])
        self.assertEqual(7, batch["execution"]["get_attempts"])
        self.assertEqual(33993, batch["execution"]["cumulative_body_bytes"])
        providers = batch["execution"]["providers"]
        self.assertEqual(("COMPLETE", 5, 5), (providers["openalex"]["state"], providers["openalex"]["attempted"], providers["openalex"]["ok_recorded"]))
        self.assertEqual("STOPPED", providers["crossref"]["state"])
        self.assertEqual({"outcome": "HTTP_429", "seq": 7}, providers["crossref"]["stopped_by"])
        self.assertEqual((2, 1, 3), (providers["crossref"]["attempted"], providers["crossref"]["ok_recorded"], providers["crossref"]["skipped"]))
        self.assertEqual(("BLOCKED", 0), (providers["orcid"]["state"], providers["orcid"]["attempted"]))
        self.assertEqual("BLOCKED", batch["orcid"]["state"])
        self.assertEqual("IMPLEMENTED", doc["stage"]["acquisition_execution"])
        self.assertEqual({"network_requests": 8, "payload_bytes": 1107094320}, doc["stage"]["authorized_limits"])
        prerequisite = [p for p in doc["shared_prerequisites"] if p["id"] == "SP-ACQUISITION-WORK-ORDER"][0]
        self.assertEqual("OPEN", prerequisite["status"])
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["status"])  # Phase 4K; clears nothing
        self.assertEqual({"BLOCKED"}, {item.state for item in validate(doc).readiness.values()})

    def test_the_default_check_does_not_read_the_ignored_cache(self):
        real_open = Path.read_bytes

        def guard(self, *args, **kwargs):
            if "datasets/cache" in self.as_posix():
                raise AssertionError(f"read of the ignored cache: {self}")
            return real_open(self, *args, **kwargs)

        with mock.patch.object(Path, "read_bytes", guard):
            doc = real_manifest()
            result = support.vm.validate_document(doc, samples())
        self.assertEqual([], [str(issue) for issue in result.issues if "datasets/cache" in str(issue) and "absent" in str(issue)])
        self.assertEqual("datasets/cache/api-pilot/api-pilot-2026-11-02-b1/batch-record.json", _batch(doc)["batch_record"]["path"])


class ApiSampleRejections(unittest.TestCase):
    def test_an_empty_sample_file_is_rejected(self):
        doc = real_manifest()
        sample_map = _retarget(doc, samples(), "openalex", b"")
        self.assertIn("EMPTY_REAL_SAMPLE", _codes(doc, sample_map))

    def test_a_sample_with_no_record_or_a_blank_line_is_rejected(self):
        for content in (b"\n", b'{"id":"x"}\n\n{"id":"y"}\n'):
            doc = real_manifest()
            sample_map = _retarget(doc, samples(), "crossref", content)
            self.assertIn("EMPTY_REAL_SAMPLE", _codes(doc, sample_map))

    def test_zero_counts_in_provenance_are_rejected(self):
        for name in ("sample_records", "sample_bytes"):
            doc = real_manifest()
            _entry(doc, "openalex")["provenance"][name] = 0
            self.assertIn("EMPTY_REAL_SAMPLE", _codes(doc), name)

    def test_a_synthetic_fixture_cannot_pass_as_an_api_sample(self):
        doc = real_manifest()
        fixture = samples()["datasets/samples/fixtures/openalex-works.synthetic.jsonl"]
        sample_map = _retarget(doc, samples(), "openalex", fixture)
        self.assertIn("SYNTHETIC_LABELLED_REAL", _codes(doc, sample_map))

    def test_a_synthetic_label_is_rejected(self):
        for name in ("synthetic",):
            doc = real_manifest()
            _entry(doc, "openalex")[name] = True
            codes = _codes(doc)
            self.assertIn("SYNTHETIC_LABELLED_REAL", codes)
            self.assertIn("API_SAMPLE_MISLABELLED", codes)

    def test_a_fixture_label_or_path_is_rejected(self):
        doc = real_manifest()
        _entry(doc, "crossref")["classification"] = "SYNTHETIC_FIXTURE"
        self.assertIn("REAL_SAMPLE_MISLABELLED", _codes(doc))
        doc = real_manifest()
        _entry(doc, "crossref")["path"] = "datasets/samples/fixtures/crossref-works.synthetic.jsonl"
        codes = _codes(doc)
        self.assertIn("REAL_SAMPLE_MISLABELLED", codes)
        self.assertIn("API_SAMPLE_BAD_PATH", codes)

    def test_flags_that_must_be_false_are_enforced(self):
        for name in ("representative", "counts_as_real_linkage", "counts_as_acquisition_traffic"):
            doc = real_manifest()
            _entry(doc, "openalex")[name] = True
            self.assertIn("API_SAMPLE_MISLABELLED", _codes(doc), name)

    def test_dblp_derived_labelling_is_rejected(self):
        doc = real_manifest()
        _entry(doc, "openalex")["dblp_derived"] = True
        self.assertIn("API_SAMPLE_DBLP_DERIVED", _codes(doc))
        doc = real_manifest()
        _entry(doc, "openalex")["source"] = "dblp"
        self.assertIn("API_SAMPLE_DBLP_DERIVED", _codes(doc))
        for name in ("source_artifact_id", "sampler_sha256", "bundle_sha256", "subset_sha256"):
            doc = real_manifest()
            _entry(doc, "openalex")["provenance"][name] = "dblp-gzip" if name == "source_artifact_id" else "a" * 64
            self.assertIn("API_SAMPLE_DBLP_DERIVED", _codes(doc), name)

    def test_the_dblp_label_or_kind_cannot_stand_in_for_the_api_one(self):
        doc = real_manifest()
        _entry(doc, "openalex")["label"] = "REAL_DBLP_SUBSET"
        self.assertIn("API_SAMPLE_MISLABELLED", _codes(doc))
        doc = real_manifest()
        _entry(doc, "openalex")["acquisition_mode"] = "BULK_EXTRACT"
        codes = _codes(doc)
        self.assertIn("API_SAMPLE_MISLABELLED", codes)

    def test_dropping_the_kind_does_not_hide_an_api_sample(self):
        doc = real_manifest()
        _entry(doc, "openalex").pop("sample_kind")
        self.assertIn("API_SAMPLE_MISLABELLED", _codes(doc))

    def test_release_and_snapshot_attribution_is_rejected(self):
        mutations = (
            lambda e: e["provenance"].update(release_id="10.4230/dblp.xml.2026-10-03"),
            lambda e: e["provenance"].update(snapshot_date="2026-10-14"),
            lambda e: e.update(note="stored under snapshot=2026-10-14"),
            lambda e: e["provenance"].update(attribution="from 10.4230/dblp.xml.2026-10-03"),
            lambda e: e["provenance"]["coverage"].update(partition="2026-annual"),
        )
        for index, mutate in enumerate(mutations):
            with self.subTest(index=index):
                doc = real_manifest()
                mutate(_entry(doc, "openalex"))
                self.assertIn("API_RELEASE_ATTRIBUTION", _codes(doc))

    def test_release_attribution_in_a_sidecar_or_a_record_is_rejected(self):
        doc = real_manifest()
        sample_map = _resync_sidecar(doc, samples(), "openalex", lambda s: s.update(snapshot_date="2026-10-14"))
        self.assertIn("API_SAMPLE_RELEASE_ATTRIBUTION", _codes(doc, sample_map))
        doc = real_manifest()
        sample_map = _resync_sidecar(doc, samples(), "openalex", lambda s: s["statements"].append("stored under snapshot=2026-10-14"))
        self.assertIn("API_SAMPLE_RELEASE_ATTRIBUTION", _codes(doc, sample_map))
        doc = real_manifest()
        lines = samples()[CR_PATH].decode("utf-8").splitlines()
        record = json.loads(lines[0])
        record["release_note"] = "x"
        sample_map = _retarget(doc, samples(), "crossref", (json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8"))
        codes = _codes(doc, sample_map)
        self.assertIn("API_SAMPLE_RELEASE_ATTRIBUTION", codes)
        self.assertIn("API_SAMPLE_UNEXPECTED_FIELD", codes)

    def test_over_limit_is_rejected(self):
        doc = real_manifest()
        lines = samples()[OA_PATH].decode("utf-8").splitlines()
        six = ("\n".join(lines + lines[:1]) + "\n").encode("utf-8")
        sample_map = _retarget(doc, samples(), "openalex", six)
        _entry(doc, "openalex")["provenance"]["sample_records"] = 6
        self.assertIn("API_SAMPLE_LIMIT", _codes(doc, sample_map))
        doc = real_manifest()
        big = dict(samples())
        side_path = _entry(doc, "openalex")["sidecar_path"]
        big = _resync_sidecar(doc, big, "openalex", lambda s: s.update(padding="x" * (128 * 1024)))
        codes = _codes(doc, big)
        self.assertIn("API_SAMPLE_LIMIT", codes)
        self.assertNotEqual(side_path, OA_PATH)

    def test_exactly_at_the_record_limit_passes_the_count_rule(self):
        self.assertNotIn("API_SAMPLE_LIMIT", _codes(real_manifest()))

    def test_a_forbidden_field_in_a_sample_is_rejected(self):
        doc = real_manifest()
        lines = samples()[CR_PATH].decode("utf-8").splitlines()
        record = json.loads(lines[0])
        record["abstract"] = "text"
        sample_map = _retarget(doc, samples(), "crossref", (json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8"))
        self.assertIn("API_SAMPLE_FORBIDDEN_FIELD", _codes(doc, sample_map))
        doc = real_manifest()
        record = json.loads(samples()[OA_PATH].decode("utf-8").splitlines()[0])
        record["authorships"][0]["author"]["abstract_inverted_index"] = {}
        rest = samples()[OA_PATH].decode("utf-8").splitlines()[1:]
        content = ("\n".join([json.dumps(record, ensure_ascii=False, separators=(",", ":"))] + rest) + "\n").encode("utf-8")
        sample_map = _retarget(doc, samples(), "openalex", content)
        self.assertIn("API_SAMPLE_FORBIDDEN_FIELD", _codes(doc, sample_map))
        doc = real_manifest()
        record = json.loads(samples()[OA_PATH].decode("utf-8").splitlines()[0])
        record["locations"] = []
        content = ("\n".join([json.dumps(record, ensure_ascii=False, separators=(",", ":"))] + rest) + "\n").encode("utf-8")
        self.assertIn("API_SAMPLE_FORBIDDEN_FIELD", _codes(doc, _retarget(doc, samples(), "openalex", content)))

    def test_a_missing_sample_or_sidecar_is_rejected(self):
        doc = real_manifest()
        sample_map = samples()
        del sample_map[OA_SIDE]
        self.assertIn("MISSING_FILE", _codes(doc, sample_map))
        sample_map = samples()
        del sample_map[CR_PATH]
        self.assertIn("MISSING_FILE", _codes(real_manifest(), sample_map))

    def test_a_sidecar_path_that_is_not_registered_is_rejected(self):
        doc = real_manifest()
        del _entry(doc, "openalex")["sidecar_path"]
        codes = _codes(doc)
        self.assertIn("MISSING_FIELD", codes)
        self.assertIn("UNREGISTERED_SAMPLE_FILE", codes)

    def test_mismatched_hashes_are_rejected(self):
        for name in ("sample_sha256", "sidecar_sha256"):
            doc = real_manifest()
            _entry(doc, "openalex")["provenance"][name] = "0" * 64
            self.assertIn("API_SAMPLE_HASH_MISMATCH", _codes(doc), name)
        doc = real_manifest()
        _entry(doc, "openalex")["provenance"]["sample_bytes"] += 1
        self.assertIn("API_SAMPLE_HASH_MISMATCH", _codes(doc))
        for name in support.vm.API_SAMPLE_DIGESTS:
            doc = real_manifest()
            _entry(doc, "crossref")["provenance"][name] = "abc"
            self.assertIn("MALFORMED_INTEGRITY", _codes(doc), name)
        doc = real_manifest()
        _entry(doc, "crossref")["provenance"]["records"][0]["raw_body_sha256"] = "xyz"
        self.assertIn("MALFORMED_INTEGRITY", _codes(doc))

    def test_a_manifest_that_disagrees_with_the_sidecar_is_rejected(self):
        for name, value in (("attribution", "other"), ("license_spdx", "CC-BY-4.0"), ("endpoint_template", "https://api.openalex.org/other")):
            doc = real_manifest()
            _entry(doc, "openalex")["provenance"][name] = value
            codes = _codes(doc)
            self.assertIn("PROVENANCE_DISAGREES_WITH_SIDECAR", codes, name)
        doc = real_manifest()
        _entry(doc, "openalex")["provenance"]["records"][0]["retrieved_at"] = "2026-11-02T00:00:00Z"
        self.assertIn("PROVENANCE_DISAGREES_WITH_SIDECAR", _codes(doc))

    def test_a_batch_that_disagrees_with_the_sample_provenance_is_rejected(self):
        for name in ("batch_record_sha256", "order_sha256", "policy_sha256", "script_sha256", "transport_sha256"):
            doc = real_manifest()
            _entry(doc, "crossref")["provenance"][name] = "1" * 64
            self.assertIn("API_SAMPLE_BATCH_DISAGREES", _codes(doc), name)

    def test_the_capture_batch_reference_must_resolve_to_an_executed_batch(self):
        doc = real_manifest()
        _entry(doc, "openalex")["provenance"]["capture_batch_id"] = "api-pilot-2099-01-01-b1"
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))
        doc = real_manifest()
        _batch(doc)["batch_state"] = "PLANNED"
        del _batch(doc)["batch_record"]
        del _batch(doc)["execution"]
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))
        doc = real_manifest()
        del _batch(doc)["execution"]
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))
        doc = real_manifest()
        del doc["api_capture_batches"]
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))

    def test_the_request_doi_must_be_allowlisted_and_match_the_record(self):
        doc = real_manifest()
        _entry(doc, "crossref")["provenance"]["records"][0]["request_doi"] = "10.9999/not-on-the-list"
        codes = _codes(doc)
        self.assertIn("API_SAMPLE_DISAGREES", codes)
        doc = real_manifest()
        _entry(doc, "openalex")["provenance"]["records"].pop()
        _entry(doc, "openalex")["provenance"]["sample_records"] = 4
        self.assertIn("API_SAMPLE_HASH_MISMATCH", _codes(doc))

    def test_a_non_200_or_unsupported_record_is_rejected(self):
        doc = real_manifest()
        _entry(doc, "crossref")["provenance"]["records"][0]["http_status"] = 429
        self.assertIn("API_SAMPLE_DISAGREES", _codes(doc))

    def test_sample_records_cannot_exceed_the_ok_responses_of_the_batch(self):
        doc = real_manifest()
        _batch(doc)["execution"]["providers"]["crossref"]["ok_recorded"] = 0
        _batch(doc)["execution"]["providers"]["crossref"]["attempted"] = 1
        _batch(doc)["execution"]["get_attempts"] = 6
        self.assertIn("API_SAMPLE_BATCH_DISAGREES", _codes(doc))

    def test_the_sidecar_needs_its_labels_and_statements(self):
        doc = real_manifest()
        sample_map = _resync_sidecar(doc, samples(), "openalex", lambda s: s.update(label="REAL_DBLP_SUBSET"))
        self.assertIn("API_SAMPLE_MISLABELLED", _codes(doc, sample_map))
        doc = real_manifest()
        sample_map = _resync_sidecar(doc, samples(), "openalex", lambda s: s.update(statements=[]))
        self.assertIn("MISSING_FIELD", _codes(doc, sample_map))
        doc = real_manifest()
        sample_map = _resync_sidecar(doc, samples(), "openalex", lambda s: s.update(sidecar_schema="other"))
        self.assertIn("BAD_SIDECAR", _codes(doc, sample_map))

    def test_a_sidecar_that_is_not_json_is_rejected(self):
        doc = real_manifest()
        sample_map = dict(samples())
        sample_map[_entry(doc, "crossref")["sidecar_path"]] = b"not json"
        _entry(doc, "crossref")["provenance"]["sidecar_sha256"] = sha(b"not json")
        self.assertIn("BAD_SIDECAR", _codes(doc, sample_map))

    def test_the_redistribution_review_must_be_decided(self):
        doc = real_manifest()
        _entry(doc, "crossref")["redistribution_review"] = {"status": "PENDING", "next_step": "Human decides."}
        self.assertIn("MISSING_EVIDENCE", _codes(doc))


class ExecutedBatchRules(unittest.TestCase):
    def test_a_bare_executed_batch_with_only_its_record_is_rejected(self):
        # Phase 3I (F1): the execution block is required on an EXECUTED batch. This replaces the earlier "optional" pin.
        doc = real_manifest()
        del _batch(doc)["execution"]
        codes = {code for code in _codes(doc) if code.startswith("API_BATCH")}
        self.assertEqual({"API_BATCH_EXECUTION_MISSING"}, codes)

    def test_a_malformed_execution_block_is_rejected_on_an_executed_batch(self):
        cases = (
            ("wrong consumed_state", lambda e: e.update(consumed_state="OPEN"), "API_BATCH_BAD_STATE"),
            ("consumed_state missing", lambda e: e.pop("consumed_state"), "API_BATCH_BAD_STATE"),
            ("attempts disagree with providers", lambda e: e.update(get_attempts=6), "API_BATCH_EXECUTION_INCONSISTENT"),
            ("provider counts disagree", lambda e: e["providers"]["openalex"].update(ok_recorded=4), "API_BATCH_EXECUTION_INCONSISTENT"),
            ("attempts ceiling missing", lambda e: e.pop("get_attempts"), "API_BATCH_BOUND_MISSING"),
            ("bytes ceiling missing", lambda e: e.pop("cumulative_body_bytes"), "API_BATCH_BOUND_MISSING"),
            ("attempts wrong type", lambda e: e.update(get_attempts="7"), "API_BATCH_BOUND_MISSING"),
            ("bytes wrong type", lambda e: e.update(cumulative_body_bytes=33993.0), "API_BATCH_BOUND_MISSING"),
            ("bool counts as wrong type", lambda e: e.update(get_attempts=True), "API_BATCH_BOUND_MISSING"),
            ("providers missing", lambda e: e.pop("providers"), "MISSING_FIELD"),
            ("provider count wrong type", lambda e: e["providers"]["crossref"].update(skipped="3"), "API_BATCH_EXECUTION_INCONSISTENT"),
            ("unit missing", lambda e: e.pop("body_bytes_unit"), "MISSING_FIELD"),
        )
        for label, mutate, code in cases:
            with self.subTest(label=label):
                doc = real_manifest()
                mutate(_batch(doc)["execution"])
                self.assertIn(code, _codes(doc))
        for label, value in (("execution is a list", []), ("execution is a string", "done"), ("execution is None", None)):
            with self.subTest(label=label):
                doc = real_manifest()
                _batch(doc)["execution"] = value
                self.assertIn("WRONG_TYPE", _codes(doc))

    def test_execution_outcomes_are_checked_for_consistency(self):
        cases = (
            (lambda e: e.update(get_attempts=8), "API_BATCH_EXECUTION_INCONSISTENT"),
            (lambda e: e.update(get_attempts=23), "API_BATCH_BOUND_OVER_CEILING"),
            (lambda e: e.update(cumulative_body_bytes=23068673), "API_BATCH_BOUND_OVER_CEILING"),
            (lambda e: e.update(consumed_state="OPEN"), "API_BATCH_BAD_STATE"),
            (lambda e: e["providers"]["crossref"].update(skipped=2), "API_BATCH_EXECUTION_INCONSISTENT"),
            (lambda e: e["providers"]["crossref"].pop("stopped_by"), "API_BATCH_EXECUTION_INCONSISTENT"),
            (lambda e: e["providers"]["openalex"].update(stopped_by={"outcome": "HTTP_429", "seq": 1}), "API_BATCH_EXECUTION_INCONSISTENT"),
            (lambda e: e["providers"]["openalex"].update(planned=4), "API_BATCH_EXECUTION_INCONSISTENT"),
            (lambda e: e["providers"]["openalex"].update(state="READY"), "API_BATCH_BAD_STATE"),
            (lambda e: e["providers"]["orcid"].update(attempted=1), "API_BATCH_ORCID_REQUESTED"),
            (lambda e: e["providers"]["orcid"].update(state="READY"), "API_BATCH_ORCID_REQUESTED"),
            (lambda e: e["providers"].update(example={"state": "COMPLETE"}), "API_BATCH_BAD_PROVIDER"),
            (lambda e: e.update(script_sha256="xyz"), "MALFORMED_INTEGRITY"),
            (lambda e: e.update(finished_at="yesterday"), "BAD_EVIDENCE"),
            (lambda e: e.update(unknown_key=1), "API_BATCH_UNKNOWN_KEY"),
            (lambda e: e.update(release_id="x"), "API_BATCH_RELEASE_ATTRIBUTION"),
        )
        for index, (mutate, code) in enumerate(cases):
            with self.subTest(index=index, code=code):
                doc = real_manifest()
                mutate(_batch(doc)["execution"])
                self.assertIn(code, _codes(doc))

    def test_execution_on_a_planned_batch_is_rejected(self):
        doc = real_manifest()
        _batch(doc)["batch_state"] = "PLANNED"
        del _batch(doc)["batch_record"]
        self.assertIn("API_BATCH_BAD_STATE", _codes(doc))

    def test_the_orcid_state_stays_blocked_and_unrequested(self):
        doc = real_manifest()
        _batch(doc)["orcid"]["state"] = "READY"
        self.assertIn("API_BATCH_ORCID_NOT_BLOCKED", _codes(doc))
        doc = real_manifest()
        self.assertEqual("BLOCKED", doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["scoped_choice"]["access_state"])

    def test_the_consumed_batch_does_not_become_reusable_permission(self):
        doc = real_manifest()
        self.assertFalse(_batch(doc)["counts_against_stage_authorized_limits"])
        self.assertIn("no second batch", _batch(doc)["execution"]["note"].lower())


# ---------------------------------------------------------------------------------------------
# Production detection of unregistered API sample files, and what the test wrapper hides
# ---------------------------------------------------------------------------------------------


def _production_validator():
    """A fresh copy of the validator, so the test-support wrapper that hides sample files is not in play."""
    path = REPO / "datasets" / "scripts" / "validate_manifest.py"
    spec = importlib.util.spec_from_file_location("vm_production_copy_api", path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


class UnregisteredApiSampleThroughProductionPath(unittest.TestCase):
    def setUp(self):
        self.vm = _production_validator()
        self.tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.tmp, True)
        root = Path(self.tmp)
        for name in ("fixtures", "dblp-real", "api-pilot", "orcid-csv", "dblp-raw", "crossref-doi-cohort", "orcid-anchor"):  # 4G A4, 4K-POST-DSE-8
            shutil.copytree(REPO / "datasets" / "samples" / name, root / "datasets" / "samples" / name)
        self.discovered = self.vm.load_sample_tree(root)

    def test_the_production_copy_is_not_the_wrapped_validator(self):
        self.assertFalse(getattr(self.vm.validate_document, "_dataset_test_wrapped", False))
        self.assertTrue(getattr(support.vm.validate_document, "_dataset_test_wrapped", False))

    def test_the_registered_files_have_no_unregistered_problem(self):
        self.assertIn(OA_PATH, self.discovered)
        result = self.vm.validate_document(real_manifest(), self.discovered)
        self.assertNotIn("UNREGISTERED_SAMPLE_FILE", result.codes)
        self.assertEqual([], [str(issue) for issue in result.issues])

    def test_removing_the_registration_makes_each_api_file_unregistered(self):
        doc = real_manifest()
        doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != self.vm.API_SAMPLE_KIND]
        result = self.vm.validate_document(doc, self.discovered)
        unregistered = {str(issue.path) for issue in result.issues if issue.code == "UNREGISTERED_SAMPLE_FILE"}
        self.assertEqual({OA_PATH, OA_SIDE, CR_PATH, CR_SIDE}, unregistered)

    def test_an_extra_unlisted_file_in_the_api_directory_is_unregistered(self):
        extra = "datasets/samples/api-pilot/openalex/extra.jsonl"
        discovered = dict(self.discovered)
        discovered[extra] = b'{"id":"x"}\n'
        result = self.vm.validate_document(real_manifest(), discovered)
        self.assertIn(extra, {str(issue.path) for issue in result.issues if issue.code == "UNREGISTERED_SAMPLE_FILE"})

    def test_a_sample_registered_without_its_batch_is_rejected_in_production(self):
        doc = real_manifest()
        del doc["api_capture_batches"]
        result = self.vm.validate_document(doc, self.discovered)
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", result.codes)


class TestWrapperHidesOnlyTheApiDirectoryBeforeClosure(unittest.TestCase):
    """The wrapper hides datasets/samples/api-pilot/ only from a document that registers no API sample kind."""

    def test_a_pre_closure_document_sees_no_api_file_and_no_unregistered_problem(self):
        result = validate(support.pre_closure_manifest())
        self.assertNotIn("UNREGISTERED_SAMPLE_FILE", result.codes)
        self.assertNotIn(support.vm.API_SAMPLE_KIND, [item.get("sample_kind") for item in support.pre_closure_manifest()["real_samples"]])

    def test_the_same_pre_closure_document_through_the_production_copy_reports_them(self):
        production = _production_validator()
        result = production.validate_document(support.pre_closure_manifest(), production.load_sample_tree(REPO))
        paths = {str(issue.path) for issue in result.issues if issue.code == "UNREGISTERED_SAMPLE_FILE"}
        self.assertTrue({OA_PATH, OA_SIDE, CR_PATH, CR_SIDE} <= paths)

    def test_nothing_else_is_hidden_for_a_pre_closure_document(self):
        sample_map = dict(samples())
        sample_map["datasets/samples/stray.txt"] = b"x"
        self.assertIn("UNREGISTERED_SAMPLE_FILE", validate(support.pre_closure_manifest(), sample_map).codes)
        sample_map = dict(samples())
        sample_map["datasets/samples/fixtures/stray.txt"] = b"x"
        self.assertIn("UNREGISTERED_SAMPLE_FILE", validate(support.pre_closure_manifest(), sample_map).codes)

    def test_a_document_that_registers_the_api_samples_sees_every_api_file(self):
        sample_map = dict(samples())
        sample_map["datasets/samples/api-pilot/openalex/extra.jsonl"] = b'{"id":"x"}\n'
        self.assertIn("UNREGISTERED_SAMPLE_FILE", validate(real_manifest(), sample_map).codes)


if __name__ == "__main__":
    unittest.main()
