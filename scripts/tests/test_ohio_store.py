"""Offline tests for the Ohio store scripts. Run: python3 -m unittest scripts/tests/test_ohio_store.py
No AWS call is made: boto3 is replaced by a recording fake wherever a test goes near it.
Parquet tests are skipped unless pyarrow is installed and SCHOLARCHAIN_RUN06_GRAPH_DIR points at the
downloaded run-06 graph tables."""
import datetime
import decimal
import importlib.util
import io
import json
import math
import os
import shutil
import sys
import tempfile
import types
import unittest
from contextlib import redirect_stdout
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
import ohio_store_common as C  # noqa: E402


def load_script(name):
    spec = importlib.util.spec_from_file_location(name.replace("-", "_"),
                                                  os.path.join(os.path.dirname(HERE), name + ".py"))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


RUN = "run-test"
DEMO = "testrun01"
NAME = "scholarchain-demo-store-" + DEMO
O1_TABLE = "scholarchain-o1-count-run-ledger"
O1_BUCKET = "scholarchain-o1-count-123456789012-us-east-2"


def synth():
    w = "1973-2022"
    base = {"graphRunId": RUN, "mappingPolicyVersion": "researcher-resolution-v1",
            "mappingRunId": "m1", "evidenceClass": "SYNTHETIC", "metricVersion": "v1", "window": w}
    return {
        "researcher-metrics": [dict(base, researcherId="r1", works=2, distinctCoauthors=1,
                                    communityId="c1"),
                               dict(base, researcherId="r2", works=1, distinctCoauthors=1,
                                    communityId="c1")],
        "coauthor-edges": [dict(base, edgeId="e1", researcherA="r1", researcherB="r2", weight=1,
                                firstYear=2000, lastYear=2000, supportingWorkIds=["w1"])],
        "edge-evidence": [dict(base, edgeId="e1", researcherA="r1", researcherB="r2",
                               workId="w1", mentionIdA="m1", mentionIdB="m2", workYear=2000)],
        "community-summary": [dict(base, communityId="c1", communitySize=2, internalEdges=1,
                                   internalWeight=1, crossEdges=0, crossWeight=0)],
        "semantic-summaries": [dict(base, subjectKind="RESEARCHER_WINDOW", subjectId="r1",
                                    text="Researcher r1 summary text.")],
    }


def prepare_synth(tmp, tables=None):
    prep = load_script("ohio-store-prepare")
    src = os.path.join(tmp, "in")
    for t, rows in (tables or synth()).items():
        os.makedirs(os.path.join(src, t), exist_ok=True)
        with open(os.path.join(src, t, "p.ndjson"), "w") as fh:
            for r in rows:
                fh.write(json.dumps(r) + "\n")
    out = os.path.join(tmp, "out")
    with redirect_stdout(io.StringIO()):
        rc = prep.main(["--graph-dir", src, "--out-dir", out])
    assert rc == 0
    return out


def read_rows(path):
    with open(path) as fh:
        return [json.loads(line) for line in fh if line.strip()]


def read_json(path):
    with open(path) as fh:
        return json.load(fh)


def write_json(path, value):
    with open(path, "w") as fh:
        json.dump(value, fh)


class FakeClientError(Exception):
    def __init__(self, code):
        super().__init__(code)
        self.response = {"Error": {"Code": code}}


class FakeDynamo:
    def __init__(self):
        self.items, self.puts, self.conditions = {}, 0, set()

    def put_item(self, TableName, Item, ConditionExpression):
        self.conditions.add(ConditionExpression)
        k = (Item["pk"]["S"], Item["sk"]["S"])
        if k in self.items:
            raise FakeClientError("ConditionalCheckFailedException")
        self.items[k] = Item
        self.puts += 1

    def get_item(self, TableName, Key, ConsistentRead):
        k = (Key["pk"]["S"], Key["sk"]["S"])
        return {"Item": self.items[k]} if k in self.items else {}


class FakeVectors:
    def __init__(self):
        self.stored = {}          # index -> {key: metadata}
        self.put_batches = []     # (index, size)
        self.fail_index = None

    def get_vectors(self, vectorBucketName, indexName, keys, returnData, returnMetadata):
        have = self.stored.get(indexName, {})
        return {"vectors": [{"key": k, "metadata": have[k]} for k in keys if k in have]}

    def put_vectors(self, vectorBucketName, indexName, vectors):
        if indexName == self.fail_index:
            raise FakeClientError("InternalServerException")
        self.put_batches.append((indexName, len(vectors)))
        for v in vectors:
            self.stored.setdefault(indexName, {})[v["key"]] = v["metadata"]


class FakeSession:
    def __init__(self, ddb, vec):
        self.ddb, self.vec = ddb, vec

    def client(self, name):
        return {"dynamodb": self.ddb, "s3vectors": self.vec}[name]


def fake_boto3(account="123456789012"):
    mod = types.ModuleType("boto3")
    mod.sessions = []

    class Session:
        def __init__(self, **kw):
            mod.sessions.append(kw)

        def client(self, name):
            sts = types.SimpleNamespace(get_caller_identity=lambda: {"Account": account})
            return sts
    mod.Session = Session
    return mod


class Embedding(unittest.TestCase):
    def test_shape_unit_deterministic_text_sensitive(self):
        a = C.embed("alpha")
        self.assertEqual(len(a), 512)
        self.assertAlmostEqual(math.sqrt(sum(x * x for x in a)), 1.0, places=5)
        self.assertEqual(a, C.embed("alpha"))
        self.assertNotEqual(a, C.embed("alphb"))
        self.assertTrue(all(math.isfinite(x) for x in a))

    def test_pinned_prefix_regression(self):
        # Pins the current Python algorithm. Equality with the Scala GraphVectors is NOT tested.
        self.assertEqual([round(x, 6) for x in C.embed("alpha")[:3]],
                         [-0.063368, 0.021989, 0.034156])


class Conversion(unittest.TestCase):
    def test_key_design_and_counts(self):
        out = C.convert(synth(), RUN, None)
        self.assertEqual(out["rejected"], [])
        keys = {(i["pk"]["S"], i["sk"]["S"]) for i in out["items"]}
        self.assertIn(("RESEARCHER#run-test#r1", "METRICS#1973-2022"), keys)
        self.assertIn(("EDGE#run-test#e1", "SUMMARY#1973-2022"), keys)
        self.assertIn(("EDGE#run-test#e1", "EVIDENCE#1973-2022#w1#m1#m2"), keys)
        self.assertIn(("COMMUNITY#run-test#c1", "SUMMARY#1973-2022"), keys)
        self.assertIn(("RESEARCHER#run-test#r1", "COAUTHOR#1973-2022#r2"), keys)
        self.assertIn(("RESEARCHER#run-test#r2", "COAUTHOR#1973-2022#r1"), keys)
        self.assertEqual(len(out["items"]), 7)
        self.assertEqual((len(out["vectors_researcher"]), len(out["vectors_community"])), (2, 1))
        for i in out["items"]:
            for col in ("graphRunId", "mappingPolicyVersion", "contentHash", "loaderVersion"):
                self.assertIn(col, i)

    def test_missing_provenance_and_wrong_run_rejected(self):
        t = synth()
        del t["researcher-metrics"][0]["mappingPolicyVersion"]
        t["coauthor-edges"][0]["graphRunId"] = "run-other"
        out = C.convert(t, RUN, None)
        self.assertTrue(any("mappingPolicyVersion" in r for r in out["rejected"]))
        self.assertTrue(any("run-other" in r for r in out["rejected"]))
        got = {(i["pk"]["S"], i["sk"]["S"]) for i in out["items"]}
        self.assertNotIn(("RESEARCHER#run-test#r1", "METRICS#1973-2022"), got)
        self.assertFalse(any(k[0].startswith("EDGE#run-other") for k in got))

    def test_vector_level_provenance(self):
        for bad in (None, ""):
            t = synth()
            t["researcher-metrics"][0]["graphRunId"] = bad
            out = C.convert(t, RUN, None)
            self.assertEqual(len(out["vectors_researcher"]), 1)
            self.assertTrue(any("researcher-metrics vector" in r for r in out["rejected"]))
        t = synth()
        t["researcher-metrics"].append(dict(t["researcher-metrics"][0]))  # duplicate r1 row
        out = C.convert(t, RUN, None)
        self.assertTrue(any("duplicate vector id" in r for r in out["rejected"]))
        self.assertTrue(any("duplicate item key" in r for r in out["rejected"]))

    def test_vector_metadata_label_and_optional_text_uri(self):
        out = C.convert(synth(), RUN, None)
        m = out["vectors_researcher"][0]["metadata"]
        self.assertEqual(m["embeddingModel"], "deterministic-fixture-v1")
        self.assertEqual(m["metadataSchema"], "storage-vector-metadata-v1")
        self.assertEqual((m["windowStartYear"], m["windowEndYear"]), (1973, 2022))
        self.assertNotIn("textS3Uri", m)
        out2 = C.convert(synth(), RUN, "s3://real-bucket/p")
        self.assertTrue(out2["vectors_researcher"][0]["metadata"]["textS3Uri"]
                        .startswith("s3://real-bucket/p/"))

    def test_summary_text_used_when_present(self):
        out = C.convert(synth(), RUN, None)
        texts = {t["vectorId"]: t["text"] for t in out["texts"]}
        self.assertEqual(texts["researcher/run-test/r1/1973-2022"], "Researcher r1 summary text.")
        self.assertTrue(texts["researcher/run-test/r2/1973-2022"].startswith("Researcher r2"))

    def test_attr_roundtrip(self):
        row = {"a": 1, "b": 2.5, "c": True, "d": None, "e": ["x", "y"], "f": "s"}
        self.assertEqual({k: C.from_attr(C.to_attr(v)) for k, v in row.items()}, row)

    def test_bad_values_are_rejected_rows_not_crashes(self):
        cases = {
            "nan": float("nan"), "inf": float("inf"), "decimal": decimal.Decimal("1.5"),
            "datetime": datetime.datetime(2026, 1, 1), "bytes": b"x", "huge int": 10 ** 40,
            "tiny float": 1e-200, "huge float": 1e200, "tuple of set": [{1, 2}],
            "non-str map key": {1: "a"},
        }
        for name, bad in cases.items():
            t = synth()
            t["researcher-metrics"][0]["extra"] = bad
            out = C.convert(t, RUN, None)          # must not raise
            self.assertTrue(any(r.startswith("researcher-metrics:") for r in out["rejected"]),
                            name)
            self.assertEqual(len(out["items"]), 6, name)

    def test_reserved_columns_rejected(self):
        for col in C.RESERVED_COLUMNS:
            t = synth()
            t["community-summary"][0][col] = "x"
            out = C.convert(t, RUN, None)
            self.assertTrue(any("reserved column" in r and col in r for r in out["rejected"]), col)


class Names(unittest.TestCase):
    def test_check_store_name(self):
        self.assertEqual(C.check_store_name(NAME), NAME)
        longest = C.NAME_PREFIX + "a" + "b" * 37 + "c"
        self.assertEqual(len(longest), 63)
        C.check_store_name(longest)
        near_miss = [O1_TABLE, O1_BUCKET, NAME.upper(), " " + NAME, NAME + " ", NAME + "\n",
                     "arn:aws:dynamodb:us-east-2:123456789012:table/" + NAME,
                     "scholarchain-demo-store-", "scholarchain-demo-store", C.NAME_PREFIX + "short",
                     C.NAME_PREFIX + "-leading", C.NAME_PREFIX + "trailing-",
                     C.NAME_PREFIX + "a" * 40, "x" + NAME, None, 5]
        for bad in near_miss:
            with self.assertRaises(SystemExit, msg=repr(bad)) as cm:
                C.check_store_name(bad)
            self.assertIn("refusing name", str(cm.exception))

    def test_store_name(self):
        self.assertEqual(C.store_name(DEMO), NAME)
        for bad in ("SHORT", "x" * 40, "ab", "Upper-case-id", "has space1", ""):
            with self.assertRaises(SystemExit):
                C.store_name(bad)

    def test_aws_session_checked_refusals_never_touch_boto3(self):
        fake = fake_boto3()
        env = {"AWS_PROFILE": "scholarchain-ohio", "AWS_REGION": "us-east-2"}
        with mock.patch.dict(sys.modules, {"boto3": fake}), mock.patch.dict(os.environ, env):
            with self.assertRaises(SystemExit) as cm:
                C.aws_session_checked(need_names=(O1_TABLE,))
            self.assertIn("refusing name '%s'" % O1_TABLE, str(cm.exception))
            self.assertEqual(fake.sessions, [])
        with mock.patch.dict(sys.modules, {"boto3": fake}), mock.patch.dict(os.environ, env):
            os.environ["AWS_REGION"] = "us-east-1"
            with self.assertRaises(SystemExit) as cm:
                C.aws_session_checked(need_names=(NAME,))
            self.assertIn("AWS_REGION must be us-east-2", str(cm.exception))
            self.assertEqual(fake.sessions, [])
        with mock.patch.dict(sys.modules, {"boto3": fake}):
            os.environ.pop("AWS_PROFILE", None)
            with mock.patch.dict(os.environ, {"AWS_REGION": "us-east-2"}):
                with self.assertRaises(SystemExit):
                    C.aws_session_checked(need_names=(NAME,))
            self.assertEqual(fake.sessions, [])

    def test_aws_session_checked_wrong_account_and_happy_path(self):
        env = {"AWS_PROFILE": "scholarchain-ohio", "AWS_REGION": "us-east-2"}
        with mock.patch.dict(sys.modules, {"boto3": fake_boto3("111111111111")}), \
                mock.patch.dict(os.environ, env):
            with self.assertRaises(SystemExit) as cm:
                C.aws_session_checked(need_names=(NAME,))
            self.assertIn("is not 123456789012", str(cm.exception))
        ok = fake_boto3()
        with mock.patch.dict(sys.modules, {"boto3": ok}), mock.patch.dict(os.environ, env):
            C.aws_session_checked(need_names=(NAME,))
            self.assertEqual(ok.sessions, [{"profile_name": "scholarchain-ohio",
                                            "region_name": "us-east-2"}])


class LoadScript(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.tmp, True)
        self.out = prepare_synth(self.tmp)
        self.load = load_script("ohio-store-load")
        self.ddb, self.vec = FakeDynamo(), FakeVectors()
        self.session = FakeSession(self.ddb, self.vec)

    def run_load(self, *extra, table=NAME, bucket=NAME):
        argv = ["--data-dir", self.out, "--table", table, "--vector-bucket", bucket, *extra]
        buf = io.StringIO()
        with redirect_stdout(buf):
            rc = self.load.main(argv)
        return rc, buf.getvalue()

    def apply_args(self):
        return ["--apply", "--expect-run", DEMO, "--expect-graph-run", RUN]

    def apply(self):
        with mock.patch.object(C, "aws_session_checked", return_value=self.session):
            return self.run_load(*self.apply_args())

    def test_dry_run_makes_no_aws_call_and_never_imports_boto3(self):
        fake = fake_boto3()
        with mock.patch.dict(sys.modules, {"boto3": fake}):
            rc, text = self.run_load()
        self.assertEqual(rc, 0)
        self.assertIn("DRY RUN: nothing was written", text)
        self.assertIn('"dynamodbItems": 7', text)
        self.assertEqual(fake.sessions, [])

    def test_o1_names_refused_with_exact_message_on_nonempty_fixtures(self):
        self.assertTrue(os.path.getsize(os.path.join(self.out, "dynamodb-items.ndjson")) > 0)
        fake = fake_boto3()
        with mock.patch.dict(sys.modules, {"boto3": fake}):
            for table, bucket, bad in ((O1_TABLE, NAME, O1_TABLE), (NAME, O1_BUCKET, O1_BUCKET)):
                for extra in ((), tuple(self.apply_args())):
                    with self.assertRaises(SystemExit) as cm:
                        self.run_load(*extra, table=table, bucket=bucket)
                    self.assertEqual(str(cm.exception),
                                     "refusing name %r: must be scholarchain-demo-store-<run id> "
                                     "matching ^scholarchain-demo-store-[a-z0-9][a-z0-9-]{6,37}"
                                     "[a-z0-9]$" % bad)
        self.assertEqual(fake.sessions, [])

    def test_apply_requires_expectations_and_exact_derived_names(self):
        with mock.patch.object(C, "aws_session_checked") as sess:
            with self.assertRaises(SystemExit) as cm:
                self.run_load("--apply")
            self.assertIn("requires --expect-run and --expect-graph-run", str(cm.exception))
            other = "scholarchain-demo-store-otherrun1"
            with self.assertRaises(SystemExit) as cm:
                self.run_load(*self.apply_args(), table=other, bucket=other)
            self.assertIn("must both be exactly " + NAME, str(cm.exception))
            with self.assertRaises(SystemExit) as cm:
                self.run_load("--apply", "--expect-run", DEMO, "--expect-graph-run", "run-other",
                              table=NAME, bucket=NAME)
            self.assertIn("differs from load-report.json", str(cm.exception))
            sess.assert_not_called()

    def test_tampered_or_invalid_inputs_refused(self):
        path = os.path.join(self.out, "dynamodb-items.ndjson")
        with open(path, "a") as fh:
            fh.write("\n")
        with self.assertRaises(SystemExit) as cm:
            self.run_load()
        self.assertIn("sha256 of dynamodb-items.ndjson differs", str(cm.exception))

    def test_nonfinite_or_short_vector_refused(self):
        for mutate, msg in ((lambda v: v["data"]["float32"].__setitem__(0, float("nan")),
                             "non-finite"),
                            (lambda v: v["data"]["float32"].pop(), "not dimension 512")):
            tmp = tempfile.mkdtemp()
            self.addCleanup(shutil.rmtree, tmp, True)
            out = prepare_synth(tmp)
            p = os.path.join(out, "vectors-researcher.ndjson")
            rows = read_rows(p)
            mutate(rows[0])
            with open(p, "w") as fh:
                for r in rows:
                    fh.write(json.dumps(r) + "\n")
            rep = read_json(os.path.join(out, "load-report.json"))
            rep["files"]["vectors-researcher.ndjson"]["sha256"] = C.file_sha256(p)
            write_json(os.path.join(out, "load-report.json"), rep)
            self.out = out
            with self.assertRaises(SystemExit) as cm:
                self.run_load()
            self.assertIn(msg, str(cm.exception))

    def test_apply_fresh_load_counts_conditions_and_batches(self):
        rc, text = self.apply()
        self.assertEqual(rc, 0)
        self.assertEqual(self.ddb.puts, 7)
        self.assertEqual(self.ddb.conditions,
                         {"attribute_not_exists(pk) AND attribute_not_exists(sk)"})
        self.assertEqual(sorted(self.vec.put_batches),
                         [(C.INDEX_COMMUNITY, 1), (C.INDEX_RESEARCHER, 2)])
        self.assertTrue(all(n <= self.load.VECTOR_BATCH for _, n in self.vec.put_batches))
        self.assertIn("DynamoDB: 7 written, 0 already equal", text)

    def test_vector_batches_never_exceed_limit(self):
        many = synth()
        many["researcher-metrics"] = [dict(many["researcher-metrics"][0], researcherId="r%d" % i)
                                      for i in range(60)]
        many["coauthor-edges"], many["edge-evidence"] = [], []
        tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, tmp, True)
        self.out = prepare_synth(tmp, many)
        self.apply()
        sizes = [n for i, n in self.vec.put_batches if i == C.INDEX_RESEARCHER]
        self.assertEqual(sum(sizes), 60)
        self.assertEqual(max(sizes), 25)

    def test_rerun_is_idempotent(self):
        self.apply()
        puts, batches = self.ddb.puts, list(self.vec.put_batches)
        rc, text = self.apply()
        self.assertEqual(rc, 0)
        self.assertEqual(self.ddb.puts, puts)                  # nothing new written
        self.assertEqual(self.vec.put_batches, batches)        # no vector rewritten
        self.assertIn("DynamoDB: 0 written, 7 already equal", text)
        self.assertIn("vectors already stored and equal: 2 researcher, 1 community", text)

    def test_different_existing_item_aborts(self):
        self.apply()
        key = next(iter(self.ddb.items))
        self.ddb.items[key] = dict(self.ddb.items[key], contentHash={"S": "sha256:other"})
        with self.assertRaises(SystemExit) as cm:
            self.apply()
        self.assertIn("exists with a different contentHash", str(cm.exception))

    def test_different_existing_vector_aborts_before_any_write(self):
        first = read_rows(os.path.join(self.out, "vectors-researcher.ndjson"))[0]
        self.vec.stored[C.INDEX_RESEARCHER] = {first["key"]: dict(first["metadata"],
                                                                   textHash="sha256:different")}
        with self.assertRaises(SystemExit) as cm:
            self.apply()
        self.assertIn("different textHash or runId", str(cm.exception))
        self.assertEqual(self.ddb.puts, 0)
        self.assertEqual(self.vec.put_batches, [])

    def test_existing_equal_vector_is_skipped_others_written(self):
        first = read_rows(os.path.join(self.out, "vectors-researcher.ndjson"))[0]
        self.vec.stored[C.INDEX_RESEARCHER] = {first["key"]: first["metadata"]}
        self.apply()
        self.assertEqual(sorted(self.vec.put_batches),
                         [(C.INDEX_COMMUNITY, 1), (C.INDEX_RESEARCHER, 1)])

    def test_partial_failure_recovery(self):
        self.vec.fail_index = C.INDEX_COMMUNITY          # index 1 written, index 2 fails
        with self.assertRaises(FakeClientError):
            self.apply()
        self.assertEqual(len(self.vec.stored[C.INDEX_RESEARCHER]), 2)
        self.assertNotIn(C.INDEX_COMMUNITY, self.vec.stored)
        self.vec.fail_index = None
        rc, text = self.apply()                           # same command again
        self.assertEqual(rc, 0)
        self.assertIn("vectors already stored and equal: 2 researcher, 0 community", text)
        self.assertEqual(len(self.vec.stored[C.INDEX_COMMUNITY]), 1)
        self.assertEqual(self.ddb.puts, 7)


class QueryScript(unittest.TestCase):
    def setUp(self):
        self.q = load_script("ohio-store-query")

    def argv(self, *extra, table=NAME, bucket=NAME):
        return ["--table", table, "--vector-bucket", bucket, "--run-id", RUN, *extra]

    def test_plan_only_makes_no_aws_call(self):
        fake = fake_boto3()
        buf = io.StringIO()
        with mock.patch.dict(sys.modules, {"boto3": fake}), redirect_stdout(buf):
            rc = self.q.main(self.argv("--sample", "--researcher", "r1", "--edge", "e1",
                                       "--similar-text", "hello"))
        self.assertEqual(rc, 0)
        self.assertIn("PLAN ONLY", buf.getvalue())
        self.assertEqual(fake.sessions, [])

    def test_foreign_names_refused(self):
        fake = fake_boto3()
        with mock.patch.dict(sys.modules, {"boto3": fake}):
            for table, bucket in ((O1_TABLE, NAME), (NAME, O1_BUCKET), (NAME.upper(), NAME),
                                  (NAME + " ", NAME), ("scholarchain-demo-store-", NAME)):
                with self.assertRaises(SystemExit) as cm:
                    self.q.main(self.argv("--sample", "--run", table=table, bucket=bucket))
                self.assertIn("refusing name", str(cm.exception))
        self.assertEqual(fake.sessions, [])

    def test_top_k_and_index_validation(self):
        for bad in ("0", "31", "-1", "abc"):
            with self.assertRaises(SystemExit):
                with mock.patch("sys.stderr", io.StringIO()):
                    self.q.main(self.argv("--similar-text", "x", "--top-k", bad))
        with self.assertRaises(SystemExit):
            with mock.patch("sys.stderr", io.StringIO()):
                self.q.main(self.argv("--similar-text", "x", "--index", "someone-elses-index"))
        with redirect_stdout(io.StringIO()):
            self.assertEqual(self.q.main(self.argv("--similar-text", "x", "--top-k", "30",
                                                   "--index", C.INDEX_COMMUNITY)), 0)

    def test_show_always_prints_provenance(self):
        item = {"pk": {"S": "p"}, "sk": {"S": "s"}, "graphRunId": {"S": RUN}}
        shown = self.q.show(item)
        self.assertEqual(shown["graphRunId"], RUN)
        self.assertEqual(shown["mappingPolicyVersion"], "absent")
        self.assertEqual(shown["evidenceClass"], "absent")


class RealTables(unittest.TestCase):
    D = os.environ.get("SCHOLARCHAIN_RUN06_GRAPH_DIR", "")

    @unittest.skipUnless(D and os.path.isdir(D), "set SCHOLARCHAIN_RUN06_GRAPH_DIR to the run-06 tables")
    def test_real_counts(self):
        try:
            import pyarrow  # noqa: F401
        except ImportError:
            self.skipTest("pyarrow missing")
        prep = load_script("ohio-store-prepare")
        out = C.convert(prep.read_tables(self.D), "run-941471ea7036c3e89b70294d35e29fe3", None)
        self.assertEqual(out["rejected"], [])
        self.assertEqual((len(out["items"]), len(out["vectors_researcher"]),
                          len(out["vectors_community"])), (73, 12, 5))


if __name__ == "__main__":
    unittest.main()
