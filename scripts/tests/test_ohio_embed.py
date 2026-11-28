"""Offline tests for the embedding providers, loader and query script. No network, no AWS, no model.

Run from the repository root:  python3 scripts/tests/test_ohio_embed.py
"""
import hashlib
import importlib.util
import io
import json
import math
import os
import sys
import tempfile
import unittest
import urllib.error
from contextlib import redirect_stdout
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
SCRIPTS = os.path.dirname(HERE)
sys.path.insert(0, SCRIPTS)
import ohio_embed_providers as P  # noqa: E402
import ohio_store_common as C  # noqa: E402


def load_script(name):
    spec = importlib.util.spec_from_file_location(name.replace("-", "_"), os.path.join(SCRIPTS, name + ".py"))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


L = load_script("ohio-embed-load")
Q = load_script("ohio-embed-query")

KEY = "vk-SECRET-1234567890"
RUN = "run-test1234"
DEMO = "ohio-demo-test01"
BUCKET = "scholarchain-demo-store-" + DEMO
ENV = {"AWS_PROFILE": "scholarchain-ohio", "AWS_REGION": "us-east-2"}
WIN = "1973-2022"
TEXTS = {"researcher/%s/scr1:a/%s" % (RUN, WIN): "Researcher a with many coauthors.",
         "researcher/%s/scr1:b/%s" % (RUN, WIN): "Researcher b with one coauthor.",
         "community/%s/scr1:c/%s" % (RUN, WIN): "Community c of three researchers."}


def unit(dim, seed):
    v = [math.sin(seed * (i + 1)) for i in range(dim)]
    n = math.sqrt(sum(x * x for x in v))
    return [x / n for x in v]


def write_data(tmp, texts=None, run=RUN, tamper=False):
    texts = texts or TEXTS
    rows = [{"vectorId": k, "text": t, "textHash": C.text_hash(t), "sourceRunId": run,
             "mappingPolicyVersion": "researcher-resolution-v1"} for k, t in texts.items()]
    path = os.path.join(tmp, "texts.ndjson")
    with open(path, "w", encoding="utf-8") as fh:
        for r in rows:
            fh.write(json.dumps(r) + "\n")
    with open(path, "rb") as fh:
        sha = hashlib.sha256(fh.read()).hexdigest()
    with open(os.path.join(tmp, "load-report.json"), "w", encoding="utf-8") as fh:
        json.dump({"graphRunId": RUN, "rejected": [], "texts": len(rows),
                   "files": {"texts.ndjson": {"sha256": sha}}}, fh)
    if tamper:
        with open(path, "a", encoding="utf-8") as fh:
            fh.write("\n")
            fh.write(json.dumps(rows[0]) + "\n")
    return tmp


class FakeFlow:
    """Recording fake of boto3 session, s3vectors and dynamodb."""
    def __init__(self, dim=512, stored=None, index_ok=True):
        self.dim, self.stored, self.index_ok = dim, stored or {}, index_ok
        self.calls, self.puts, self.clients = [], [], []

    def client(self, name):
        self.clients.append(name)
        return self

    def get_index(self, **kw):
        self.calls.append(("get_index", kw["indexName"]))
        if not self.index_ok:
            err = Exception("nf")
            err.response = {"Error": {"Code": "NotFoundException"}}
            raise err
        return {"index": {"dimension": self.dim, "distanceMetric": "cosine", "dataType": "float32"}}

    def get_vectors(self, **kw):
        self.calls.append(("get_vectors", kw["indexName"]))
        return {"vectors": [{"key": k, "metadata": self.stored[k]} for k in kw["keys"] if k in self.stored]}

    def put_vectors(self, **kw):
        self.calls.append(("put_vectors", kw["indexName"]))
        self.puts.append(kw)

    def query_vectors(self, **kw):
        self.calls.append(("query_vectors", kw["indexName"]))
        return {"vectors": [{"key": "researcher/%s/scr1:a/%s" % (RUN, WIN), "distance": 0.12,
                             "metadata": {"runId": RUN, "embeddingModel": "voyage-4-lite",
                                          "embeddingProvider": "voyage", "researcherId": "scr1:a",
                                          "windowStartYear": 1973, "windowEndYear": 2022}}]}

    def get_item(self, **kw):
        self.calls.append(("get_item", kw["TableName"]))
        return {"Item": {"graphRunId": {"S": RUN}, "mappingPolicyVersion": {"S": "researcher-resolution-v1"}}}


class FakeProvider(P.Provider):
    name = "voyage"

    def __init__(self, dim=512, fail=None):
        super().__init__("voyage-4-lite", dim, "voyage4lite", 0.02)
        self.fail = fail
        self.seen = []

    def _embed(self, texts, input_type):
        if self.fail:
            raise self.fail
        self.seen.append((list(texts), input_type))
        self.calls += 1
        self.tokens += 10 * len(texts)
        return [unit(self.dimension, 1 + i) for i in range(len(texts))]


def run_main(mod, argv, **kw):
    buf = io.StringIO()
    with mock.patch.dict(os.environ, ENV), redirect_stdout(buf):
        rc = mod.main(argv, **kw)
    return rc, buf.getvalue()


def load_argv(d, apply=False, provider="voyage", bucket=BUCKET):
    base = ["--data-dir", d, "--vector-bucket", bucket, "--provider", provider,
            "--expect-run", DEMO, "--expect-graph-run", RUN]
    return base + (["--apply"] if apply else [])


def ok_response(vecs, tokens=7):
    return 200, json.dumps({"object": "list", "data": [{"object": "embedding", "embedding": v, "index": i}
                                                        for i, v in enumerate(vecs)],
                            "model": "voyage-4-lite", "usage": {"total_tokens": tokens}}).encode()


class VoyageTests(unittest.TestCase):
    def test_request_shape_and_response_parsing(self):
        seen = {}

        def post(url, headers, body, timeout):
            seen.update(url=url, headers=headers, body=json.loads(body))
            return ok_response([[3.0] + [0.0] * 511, [0.0, 4.0] + [0.0] * 510], tokens=11)
        p = P.VoyageProvider(dimension=512, env={"VOYAGE_API_KEY": KEY}, post=post, sleep=lambda s: None)
        out = p.embed(["a", "b"], "query")
        self.assertEqual(seen["url"], "https://api.voyageai.com/v1/embeddings")
        self.assertEqual(seen["body"], {"input": ["a", "b"], "model": "voyage-4-lite", "input_type": "query",
                                        "output_dimension": 512, "output_dtype": "float", "truncation": True})
        self.assertEqual(seen["headers"]["Authorization"], "Bearer " + KEY)
        self.assertAlmostEqual(out[0][0], 1.0)
        self.assertAlmostEqual(out[1][1], 1.0)
        rec = p.cost_record()
        self.assertEqual((rec["calls"], rec["tokens"], rec["tokensEstimated"]), (1, 11, False))
        self.assertAlmostEqual(rec["estimatedUsdAtListPrice"], 11 * 0.02 / 1e6)
        self.assertNotIn(KEY, json.dumps(rec))

    def test_429_then_success_retries_with_backoff(self):
        sleeps, n = [], {"i": 0}

        def post(url, headers, body, timeout):
            n["i"] += 1
            return (429, b'{"detail":"rate"}') if n["i"] < 3 else ok_response([[1.0] + [0.0] * 511])
        p = P.VoyageProvider(dimension=512, env={"VOYAGE_API_KEY": KEY}, post=post, sleep=sleeps.append)
        self.assertEqual(len(p.embed(["x"])[0]), 512)
        self.assertEqual(n["i"], 3)
        self.assertEqual(sleeps, [1, 2])

    def test_gives_up_after_five_attempts_and_error_has_no_key(self):
        def post(url, headers, body, timeout):
            return 503, ("overloaded " + KEY).encode()
        p = P.VoyageProvider(dimension=512, env={"VOYAGE_API_KEY": KEY}, post=post, sleep=lambda s: None)
        with self.assertRaises(P.EmbedError) as cm:
            p.embed(["x"])
        self.assertNotIn(KEY, str(cm.exception))
        self.assertIn("5 attempts", str(cm.exception))

    def test_network_error_is_retried_and_then_reported_without_key(self):
        calls = {"n": 0}

        def post(url, headers, body, timeout):
            calls["n"] += 1
            raise urllib.error.URLError("boom " + KEY)
        p = P.VoyageProvider(dimension=512, env={"VOYAGE_API_KEY": KEY}, post=post, sleep=lambda s: None)
        with self.assertRaises(P.EmbedError) as cm:
            p.embed(["x"])
        self.assertEqual(calls["n"], 5)
        self.assertNotIn(KEY, str(cm.exception))

    def test_client_error_is_not_retried_and_detail_is_redacted(self):
        calls = {"n": 0}

        def post(url, headers, body, timeout):
            calls["n"] += 1
            return 401, json.dumps({"detail": "Provided API key is invalid: " + KEY}).encode()
        p = P.VoyageProvider(dimension=512, env={"VOYAGE_API_KEY": KEY}, post=post, sleep=lambda s: None)
        with self.assertRaises(P.EmbedError) as cm:
            p.embed(["x"])
        self.assertEqual(calls["n"], 1)
        self.assertNotIn(KEY, str(cm.exception))
        self.assertIn("[redacted]", str(cm.exception))
        self.assertNotIn(KEY, repr(p))

    def test_missing_or_short_key_refused_and_dimension_checked(self):
        for env in ({}, {"VOYAGE_API_KEY": ""}, {"VOYAGE_API_KEY": "abc"}, {"VOYAGE_API_KEY": "has space 12345"}):
            with self.assertRaises(P.EmbedError):
                P.VoyageProvider(env=env)
        with self.assertRaises(P.EmbedError):
            P.VoyageProvider(dimension=300, env={"VOYAGE_API_KEY": KEY})

    def test_batches_split_at_the_batch_size_pace_requests_and_estimate_tokens_when_usage_missing(self):
        sizes, gaps = [], []

        def post(url, headers, body, timeout):
            batch = json.loads(body)["input"]
            sizes.append(len(batch))
            return 200, json.dumps({"data": [{"embedding": [1.0] + [0.0] * 511, "index": i}
                                             for i in range(len(batch))]}).encode()
        p = P.VoyageProvider(dimension=512, env={"VOYAGE_API_KEY": KEY}, post=post, sleep=gaps.append)
        out = p.embed(["t%d" % i for i in range(300)])
        b = P.VOYAGE_BATCH
        self.assertEqual(sizes, [b] * (300 // b) + ([300 % b] if 300 % b else []))
        self.assertEqual(gaps, [P.VOYAGE_GAP_S] * (len(sizes) - 1))  # one pause between requests, none before the first or after the last
        self.assertEqual(len(out), 300)
        rec = p.cost_record()
        self.assertTrue(rec["tokensEstimated"])
        self.assertEqual(rec["calls"], len(sizes))

    def test_wrong_count_dimension_or_nonfinite_is_refused(self):
        def short(url, headers, body, timeout):
            return ok_response([[1.0] * 512])
        p = P.VoyageProvider(dimension=512, env={"VOYAGE_API_KEY": KEY}, post=short, sleep=lambda s: None)
        with self.assertRaises(P.EmbedError):
            p.embed(["a", "b"])

        def wrongdim(url, headers, body, timeout):
            return ok_response([[1.0] * 100])
        p._post = wrongdim
        with self.assertRaises(P.EmbedError):
            p.embed(["a"])

        def nan(url, headers, body, timeout):
            return 200, b'{"data":[{"index":0,"embedding":[' + b"1," * 511 + b'NaN]}],"usage":{"total_tokens":1}}'
        p._post = nan
        with self.assertRaises(P.EmbedError):
            p.embed(["a"])


class OtherProviderTests(unittest.TestCase):
    def test_check_vectors_and_normalisation(self):
        with self.assertRaises(P.EmbedError):
            P.check_vectors([[1.0, float("inf")]], 1, 2)
        with self.assertRaises(P.EmbedError):
            P.check_vectors([[True, 1.0]], 1, 2)
        with self.assertRaises(P.EmbedError):
            P.l2_normalize([0.0, 0.0])
        n = P.l2_normalize([3.0, 4.0])
        self.assertAlmostEqual(math.sqrt(sum(x * x for x in n)), 1.0)

    def test_bedrock_titan_request_and_throttling_surfaced_cleanly(self):
        calls = []

        class Body:
            def read(self):
                return json.dumps({"embedding": [1.0] + [0.0] * 511, "inputTextTokenCount": 6}).encode()

        class Client:
            def invoke_model(self, **kw):
                calls.append(kw)
                return {"body": Body()}
        p = P.BedrockProvider(client=Client())
        self.assertEqual(len(p.embed(["a", "b"])), 2)
        sent = json.loads(calls[0]["body"])
        self.assertEqual(sent, {"inputText": "a", "dimensions": 512, "normalize": True})
        self.assertEqual(calls[0]["modelId"], "amazon.titan-embed-text-v2:0")
        self.assertEqual((p.calls, p.tokens), (2, 12))

        class Throttled:
            def invoke_model(self, **kw):
                e = Exception("An error occurred (ThrottlingException): Too many requests, please wait")
                e.response = {"Error": {"Code": "ThrottlingException", "Message": "Too many requests"}}
                raise e
        with self.assertRaises(P.EmbedError) as cm:
            P.BedrockProvider(client=Throttled()).embed(["a"])
        self.assertIn("ThrottlingException", str(cm.exception))
        self.assertIn("quota", str(cm.exception))

    def test_bedrock_cohere_request_shape_and_both_response_forms(self):
        calls = []

        def client(resp):
            class Body:
                def read(self):
                    return json.dumps(resp).encode()

            class C_:
                def invoke_model(self, **kw):
                    calls.append(json.loads(kw["body"]))
                    return {"body": Body()}
            return C_()
        flat = P.BedrockProvider(P.COHERE_MODEL, 512, client=client({"embeddings": [[1.0] + [0.0] * 511]}))
        self.assertEqual(len(flat.embed(["q"], "query")[0]), 512)
        by_type = P.BedrockProvider(P.COHERE_MODEL, 512,
                                    client=client({"embeddings": {"float": [[1.0] + [0.0] * 511]}}))
        self.assertEqual(len(by_type.embed(["d"])[0]), 512)
        self.assertEqual(calls[0], {"input_type": "search_query", "texts": ["q"],
                                    "embedding_types": ["float"], "output_dimension": 512})
        self.assertEqual(calls[1]["input_type"], "search_document")
        with self.assertRaises(P.EmbedError):
            P.BedrockProvider(P.COHERE_MODEL, 300)

    def test_local_provider_uses_query_embed_and_fixed_dimension(self):
        class Engine:
            def __init__(self):
                self.used = []

            def embed(self, texts):
                self.used.append("embed")
                return iter([[0.5] * 384 for _ in texts])

            def query_embed(self, texts):
                self.used.append("query_embed")
                return iter([[0.25] * 384 for _ in texts])
        eng = Engine()
        p = P.LocalProvider(engine=eng)
        self.assertEqual((p.dimension, p.tag, p.name), (384, "bgesmall", "local"))
        p.embed(["x"], "document")
        p.embed(["x"], "query")
        self.assertEqual(eng.used, ["embed", "query_embed"])
        with self.assertRaises(P.EmbedError):
            P.LocalProvider(dimension=512)
        with self.assertRaises(P.EmbedError):
            P.LocalProvider(model="nope/nope")
        self.assertEqual(p.cost_record()["estimatedUsdAtListPrice"], 0.0)

    def test_describe_makes_no_call_and_input_is_validated(self):
        self.assertEqual(P.describe_provider("voyage"), ("voyage-4-lite", 512, "voyage4lite"))
        self.assertEqual(P.describe_provider("local"), ("BAAI/bge-small-en-v1.5", 384, "bgesmall"))
        self.assertEqual(P.describe_provider("bedrock")[2], "titanv2")
        with self.assertRaises(P.EmbedError):
            P.describe_provider("openai")
        p = FakeProvider(dim=4)
        for bad in ([], [""], ["  "], "text", [1], ["x" * (P.MAX_TEXT_CHARS + 1)]):
            with self.assertRaises(P.EmbedError):
                p.embed(bad)
        with self.assertRaises(P.EmbedError):
            p.embed(["x"], "classification")
        norm = math.sqrt(sum(x * x for x in p.embed(["x"])[0]))
        self.assertAlmostEqual(norm, 1.0)

    def test_deterministic_provider_matches_the_fixture(self):
        p = P.build_provider("deterministic")
        got = p.embed(["hello"])[0]
        want = C.embed("hello")
        self.assertEqual(len(got), 512)
        self.assertAlmostEqual(sum(a * b for a, b in zip(got, want)), 1.0, places=5)


class LoaderTests(unittest.TestCase):
    def setUp(self):
        self.tmp = write_data(tempfile.mkdtemp())

    def test_dry_run_makes_no_call_of_any_kind(self):
        def boom(*a, **k):
            raise AssertionError("must not be called")
        rc, out = run_main(L, load_argv(self.tmp), provider_factory=boom, session_factory=boom)
        self.assertEqual(rc, 0)
        self.assertIn("DRY RUN", out)
        self.assertIn("voyage4lite", out)
        self.assertIn("texts are sent to api.voyageai.com", out)

    def test_bad_names_and_missing_expects_refused(self):
        for bad in ("scholarchain-o1-run-ledger", "scholarchain-demo-store-", BUCKET.upper(), BUCKET + " "):
            with self.assertRaises(SystemExit, msg=bad):
                run_main(L, load_argv(self.tmp, bucket=bad))
        with self.assertRaises(SystemExit):
            run_main(L, ["--data-dir", self.tmp, "--vector-bucket", BUCKET, "--provider", "voyage", "--apply"])
        with self.assertRaises(SystemExit):
            run_main(L, load_argv(self.tmp, apply=True, bucket="scholarchain-demo-store-otherrun01"))
        with self.assertRaises(SystemExit):
            run_main(L, load_argv(self.tmp, provider="deterministic"))

    def test_input_checks(self):
        bad = write_data(tempfile.mkdtemp(), tamper=True)
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(bad))
        self.assertIn("differs", str(cm.exception))
        foreign = write_data(tempfile.mkdtemp(), run="run-other")
        with self.assertRaises(SystemExit):
            run_main(L, load_argv(foreign))

    def test_apply_embeds_after_index_check_and_writes_metadata_and_report(self):
        flow, prov = FakeFlow(), FakeProvider()
        report = os.path.join(self.tmp, "r.json")
        rc, out = run_main(L, load_argv(self.tmp, apply=True) + ["--report-file", report],
                           provider_factory=lambda n, m, d: prov, session_factory=lambda **kw: flow)
        self.assertEqual(rc, 0, out)
        names = [c[0] for c in flow.calls]
        self.assertEqual(names[:2], ["get_index", "get_index"])           # indexes checked first
        self.assertEqual(prov.seen[0][1], "document")
        self.assertEqual(len(prov.seen[0][0]), 3)
        put = {p["indexName"]: p["vectors"] for p in flow.puts}
        self.assertEqual(sorted(put), ["collaboration-community-voyage4lite-v1", "researcher-profile-voyage4lite-v1"])
        v = put["researcher-profile-voyage4lite-v1"][0]
        self.assertEqual(len(v["data"]["float32"]), 512)
        md = v["metadata"]
        self.assertEqual((md["embeddingProvider"], md["embeddingModel"], md["runId"], md["dimension"]),
                         ("voyage", "voyage-4-lite", RUN, 512))
        self.assertTrue(md["textHash"].startswith("sha256:"))
        self.assertEqual((md["windowStartYear"], md["windowEndYear"]), (1973, 2022))
        with open(report, encoding="utf-8") as fh:
            rec = json.load(fh)
        self.assertEqual((rec["provider"], rec["model"], rec["calls"], rec["tokens"], rec["texts"]),
                         ("voyage", "voyage-4-lite", 1, 30, 3))
        self.assertAlmostEqual(rec["estimatedUsdAtListPrice"], 30 * 0.02 / 1e6)

    def test_missing_index_stops_before_embedding(self):
        flow, prov = FakeFlow(index_ok=False), FakeProvider()
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp, apply=True), provider_factory=lambda n, m, d: prov,
                     session_factory=lambda **kw: flow)
        self.assertIn("demo-embed", str(cm.exception))
        self.assertEqual(prov.seen, [])
        wrong = FakeFlow(dim=384)
        with self.assertRaises(SystemExit):
            run_main(L, load_argv(self.tmp, apply=True), provider_factory=lambda n, m, d: FakeProvider(),
                     session_factory=lambda **kw: wrong)

    def test_rerun_skips_equal_and_aborts_on_difference_without_writing(self):
        key = "researcher/%s/scr1:a/%s" % (RUN, WIN)
        same = {key: {"textHash": C.text_hash(TEXTS[key]), "runId": RUN, "embeddingModel": "voyage-4-lite"}}
        flow = FakeFlow(stored=same)
        rc, out = run_main(L, load_argv(self.tmp, apply=True), provider_factory=lambda n, m, d: FakeProvider(),
                           session_factory=lambda **kw: flow)
        self.assertEqual(rc, 0)
        written = [v["key"] for p in flow.puts for v in p["vectors"]]
        self.assertNotIn(key, written)
        self.assertEqual(len(written), 2)
        diff = FakeFlow(stored={key: {"textHash": "sha256:other", "runId": RUN, "embeddingModel": "voyage-4-lite"}})
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp, apply=True), provider_factory=lambda n, m, d: FakeProvider(),
                     session_factory=lambda **kw: diff)
        self.assertIn("abort", str(cm.exception))
        self.assertEqual(diff.puts, [])

    def test_provider_failure_is_a_clean_exit_with_no_write(self):
        flow = FakeFlow()
        prov = FakeProvider(fail=P.EmbedError("bedrock ThrottlingException: quota"))
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp, apply=True, provider="bedrock"),
                     provider_factory=lambda n, m, d: prov, session_factory=lambda **kw: flow)
        self.assertIn("ThrottlingException", str(cm.exception))
        self.assertEqual(flow.puts, [])


class QueryTests(unittest.TestCase):
    ARGS = ["--vector-bucket", BUCKET, "--run-id", RUN, "--provider", "voyage", "--question",
            "researchers with many coauthors"]

    def test_plan_only_makes_no_call(self):
        def boom(*a, **k):
            raise AssertionError("must not be called")
        rc, out = run_main(Q, self.ARGS, provider_factory=boom, session_factory=boom)
        self.assertEqual(rc, 0)
        self.assertIn("researcher-profile-voyage4lite-v1", out)
        self.assertIn("PLAN ONLY", out)

    def test_run_embeds_as_query_and_prints_provenance(self):
        flow, prov = FakeFlow(), FakeProvider()
        rc, out = run_main(Q, self.ARGS + ["--run", "--table", BUCKET],
                           provider_factory=lambda n, m, d: prov, session_factory=lambda **kw: flow)
        self.assertEqual(rc, 0)
        self.assertEqual(prov.seen, [(["researchers with many coauthors"], "query")])
        self.assertIn(("query_vectors", "researcher-profile-voyage4lite-v1"), flow.calls)
        row = json.loads([ln for ln in out.splitlines() if ln.startswith("{")][0])
        self.assertEqual((row["runId"], row["embeddingProvider"], row["graphRunId"],
                          row["mappingPolicyVersion"], row["evidenceClass"]),
                         (RUN, "voyage", RUN, "researcher-resolution-v1", "absent"))
        self.assertEqual(set(c[0] for c in flow.calls), {"query_vectors", "get_item"})   # read-only

    def test_bad_input_refused(self):
        with self.assertRaises(SystemExit):
            run_main(Q, ["--vector-bucket", "scholarchain-o1-x", "--run-id", RUN, "--provider", "voyage",
                         "--question", "q"])
        with self.assertRaises(SystemExit):
            run_main(Q, self.ARGS[:-1] + ["   "])
        with self.assertRaises(SystemExit):
            run_main(Q, self.ARGS + ["--top-k", "0"])


if __name__ == "__main__":
    unittest.main()
